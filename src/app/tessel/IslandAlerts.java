package app.tessel;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The island's alerts: calls, messages, codes and the short notices, with their buttons. See IslandBase.
 */
abstract class IslandAlerts extends IslandTimer {
    android.graphics.drawable.Drawable noticeGlyph;
    int noticeW; // px: fits the text, and leaves the Control Center's + and power buttons clear
    final Runnable endNotice = () -> {
        notice = false;
        if (this.added) layoutWindow(false);
        update();
    };
    // A call or message banner: what the open island shows, as on iPhone.
    LinearLayout alertView, alertRow;
    /** The band around the camera, as iOS's notification header: the app on the left of the hole, when on its right. */
    TextView alertApp, alertWhen;
    LinearLayout alertLines;
    /** The banner row's height for its current words, measured when they change (not on every animation frame). */
    private int alertRowH;
    ImageView alertIcon;
    TextView alertTitle, alertText;
    View answerButton, declineButton;
    /** "Copier" on a banner whose text holds a one-time code (Calc.code); the code it copies. */
    Today.Icon codeButton;
    String code;
    /** The code leaves the clipboard a minute later, unless something else was copied since. */
    private final Runnable clearCode = this::clearCode;

    private void clearCode() {
        android.content.ClipboardManager cm = service.getSystemService(android.content.ClipboardManager.class);
        try {
            android.content.ClipDescription d = cm.getPrimaryClipDescription();
            if (d != null && CODE_LABEL.contentEquals(d.getLabel())) cm.clearPrimaryClip();
        } catch (RuntimeException ignored) {
        }
    }
    static final String CODE_LABEL = "Code (Tessel)"; // the hub's code plate copies under it too
    android.app.PendingIntent answer, decline;
    android.graphics.drawable.Drawable callIcon;
    final Runnable alertTimeout = () -> expand(false);
    // The open island (a banner) folds back by itself after this, a ringing call excepted; only a swipe up
    // closes it sooner. A touch on it starts the wait again.
    static final long ALERT_SHOWN = 8000, CODE_SHOWN = 20000; // a code stays long enough to go and paste it

    /** Android's own banners off or on again (the island once turned them off: it now leaves them to Android). */
    static void headsUp(boolean off) {
        if (Shell.ready()) Shell.run("settings put global heads_up_notifications_enabled " + (off ? 0 : 1), null);
    }
    int noticeTextW() { return Math.max(0, noticeW - (int) (58 * dp)); }

    /**
     * The banner as tall as its words need (Android's text size included): the camera's band, then the avatar or the
     * title and two lines, whichever is taller, and a margin.
     */
    int alertH() {
        // The row's own height (its photo, buttons or words, whichever is tallest): no padding added for a photo it lacks.
        return cameraPad() + alertRowH + (int) ((cameraPad() == 0 ? 22 : 4) * dp);
    }

    /** Measures the banner row at the island's width; its view takes the new height. */
    void measureAlert() {
        alertRow.measure(View.MeasureSpec.makeMeasureSpec(bigW(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        alertRowH = alertRow.getMeasuredHeight();
        android.view.ViewGroup.LayoutParams l = alertView.getLayoutParams();
        if (l != null && l.height != alertH()) {
            l.height = alertH();
            alertView.setLayoutParams(l);
        }
    }

    /** Fires an app's PendingIntent from the background (an accessibility service may start activities). */
    void send(android.app.PendingIntent pi) {
        if (pi == null) return;
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            }
            pi.send(service, 0, null, null, null, null, o.toBundle());
        } catch (android.app.PendingIntent.CanceledException ignored) {
            // the app withdrew it
        }
    }

    /** A round green or red button with a white handset, as on iPhone's incoming call banner. */
    View callButton(Context c, String glyph, int color, String label, java.util.function.Supplier<android.app.PendingIntent> action) {
        Today.Icon b = round(c, "phone", color, Color.WHITE); // Tessel's phone line icon; hung up, turned down
        if (glyph.equals("phonedown")) b.setRotation(135);
        b.setContentDescription(label);
        b.setOnClickListener(v -> {
            send(action.get());
            expand(false);
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams((int) (48 * dp), (int) (48 * dp));
        l.setMarginStart((int) (8 * dp));
        alertRow.addView(b, l);
        return b;
    }

    /** A tap on the banner opens the conversation, the mail or the call screen. */
    void openAlert() {
        if (alert == null) return;
        android.app.Notification n = alert.getNotification();
        send(n.contentIntent);
        if ((n.flags & android.app.Notification.FLAG_AUTO_CANCEL) != 0) Badges.dismiss(alert.getKey());
        expand(false);
    }

    /**
     * A notification arrived (Notifs). A ringing call or any app's alerting notification opens the island as a banner, unless its
     * app is in front, Do Not Disturb holds it back, or (for messages) the phone is locked: no preview on the lock screen.
     */
    void onNotification(android.service.notification.StatusBarNotification sbn, boolean allowed) {
        android.app.Notification n = sbn.getNotification();
        android.os.Bundle x = n.extras;
        // GrapheneOS's Phone app gives its CallStyle no category: the call type says it too.
        boolean call = android.app.Notification.CATEGORY_CALL.equals(n.category) || x.getInt("android.callType", 0) != 0;
        android.app.PendingIntent yes = null, no = null;
        if (call) {
            if (x.getInt("android.callType", 0) == 1) { // Notification.CallStyle, incoming
                yes = x.getParcelable("android.answerIntent");
                no = x.getParcelable("android.declineIntent");
            }
            if (x.getInt("android.callType", 0) == 0 && n.actions != null) { // older dialers: plain actions
                for (android.app.Notification.Action a : n.actions) {
                    String t = String.valueOf(a.title).toLowerCase(java.util.Locale.ROOT);
                    if (t.contains("raccroch") || t.contains("hang")) continue; // an ongoing call's hang-up, not an answer
                    if (t.contains("pond") || t.contains("answer") || t.contains("accept") || t.contains("croch")) yes = a.actionIntent;
                    else if (t.contains("refus") || t.contains("decline") || t.contains("reject") || t.contains("ignor")) no = a.actionIntent;
                }
            }
        }
        // A countdown chronometer (a running timer): followed in the compact island until it's removed or paused.
        if (trackTimer(sbn)) return;
        boolean ringing = call && yes != null;
        boolean mine = alert != null && alert.getKey().equals(sbn.getKey());
        if (ringing && x.getInt("android.callType", 0) == 1 && onCard(Activities.CALL)) { // on the home: the card rings, with its buttons
            if (mine) onRemoved(sbn.getKey());
            return;
        }
        if (call && !ringing) { // answered, or an outgoing call: the banner goes, the call pill stays until it ends
            if (mine) onRemoved(sbn.getKey());
            ongoing = sbn;
            callIcon = icon(sbn);
            update();
            return;
        }
        // Every app's notification gets a banner unless Do Not Disturb holds it (allowed), but not the ones that stay
        // (music, downloads, services) nor media players.
        boolean message = !call && sbn.isClearable() && (n.flags & android.app.Notification.FLAG_ONGOING_EVENT) == 0
                && !x.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)
                && !android.app.Notification.CATEGORY_TRANSPORT.equals(n.category)
                && !android.app.Notification.CATEGORY_PROGRESS.equals(n.category)
                && !android.app.Notification.CATEGORY_SERVICE.equals(n.category);
        if (!ringing && !message || !allowed || (n.flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0
                || sbn.getPackageName().equals(foreground) || sbn.getPackageName().equals(service.getPackageName())
                || Badges.hidden(sbn.getPackageName())) return;
        if (message && service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) return;
        if (message && Badges.fromMe(n)) return; // the app showing back the reply just sent
        boolean chat = android.app.Notification.CATEGORY_MESSAGE.equals(n.category) || x.containsKey(android.app.Notification.EXTRA_MESSAGES);
        // On Tessel, a conversation goes to the activity card (with its reply), not to a banner over it.
        if (message && chat && onCard(Activities.MSG)) return;
        CharSequence title = x.getCharSequence(android.app.Notification.EXTRA_TITLE), text = x.getCharSequence(android.app.Notification.EXTRA_TEXT);
        String said = title + "\n" + text;
        if (message && !chat) { // a banner for a message or a code: every other notification is Android's own banner and the hub's
            CharSequence whole = x.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT);
            if (Calc.code(title + "\n" + (!TextUtils.isEmpty(whole) ? whole : text)) == null) return;
        }
        if (!ringing) { // an update of the same message (or one that asks to alert once) doesn't pop again
            String before = alerted.get(sbn.getKey());
            if (said.equals(before) || before != null && (n.flags & android.app.Notification.FLAG_ONLY_ALERT_ONCE) != 0) return;
        }
        alerted.put(sbn.getKey(), said);
        if (message && Hub.open && Calc.code(said) == null) return; // already in the hub before your eyes; a code still gets its Copier
        android.graphics.drawable.Drawable icon = icon(sbn);
        handler.removeCallbacks(alertTimeout);
        alert = sbn;
        if (ringing) { // swiped away while ringing, the call still shows as a pill (a tap opens the call screen)
            ongoing = sbn;
            callIcon = icon;
        }
        answer = ringing ? yes : null;
        decline = ringing ? no : null;
        // A photo (the contact's, the sender's) keeps its place; an app's own icon moves up, by its name, and the
        // words take the whole width.
        CharSequence big = x.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT); // the whole text, where the code may sit
        code = ringing ? null : Calc.code(title + "\n" + (!TextUtils.isEmpty(big) ? big : text));
        // As a card on Tessel's home: the kind's icon on a plate (or the caller's photo), the head line in the band
        // beside the camera, the one thing to read, round buttons.
        boolean photo = ringing && (person(n) != null || n.getLargeIcon() != null);
        if (photo) {
            alertIcon.setImageDrawable(icon);
            alertIcon.setBackground(null);
            alertIcon.setPadding(0, 0, 0, 0);
        } else {
            alertIcon.setImageDrawable(line(ringing ? "phone" : code == null ? "message" : "lock", accentInk()));
            android.graphics.drawable.GradientDrawable plate = new android.graphics.drawable.GradientDrawable();
            plate.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            plate.setColor(PLATE);
            alertIcon.setBackground(plate);
            int in = (int) (11 * dp);
            alertIcon.setPadding(in, in, in, in);
        }
        alertIcon.setVisibility(View.VISIBLE);
        alertLines.setPaddingRelative((int) (12 * dp), 0, (int) (8 * dp), 0);
        CharSequence app = appName(sbn.getPackageName());
        alertApp.setText(ringing ? L.t("Appel entrant · ") + app : code == null ? app : L.t("Code · ") + (TextUtils.isEmpty(title) ? app : title));
        alertApp.setCompoundDrawablesRelative(null, null, null, null);
        CharSequence group = context(x);
        alertWhen.setText(!ringing && !TextUtils.isEmpty(group) ? group : age(sbn.getPostTime()));
        if (code != null) { // the digits alone, large, grouped and even: the sender is in the head line
            alertTitle.setText(Calc.grouped(code));
            alertTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Ui.Style.LARGE_TITLE.sp);
            alertTitle.setTypeface(Ui.face(400));
            alertTitle.setFontFeatureSettings("tnum");
            alertTitle.setLetterSpacing(0.04f);
            alertText.setVisibility(View.GONE);
        } else { // a ringing call or a message: who, as a card's title; the app's own line only when it says more than "Appel entrant"
            alertTitle.setText(TextUtils.isEmpty(title) ? L.t("Numéro inconnu") : title);
            alertTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19);
            alertTitle.setTypeface(Ui.face(500));
            alertTitle.setFontFeatureSettings(null);
            alertTitle.setLetterSpacing(Ui.tracking(19));
            alertText.setText(text == null ? "" : text);
            alertText.setMaxLines(ringing ? 1 : 2);
            alertText.setVisibility(TextUtils.isEmpty(text) || "Appel entrant".contentEquals(text) ? View.GONE : View.VISIBLE);
        }
        codeButton.setVisibility(code != null ? View.VISIBLE : View.GONE);
        codeButton.name = "copy";
        codeButton.tint = INK;
        codeButton.invalidate();
        codeButton.setContentDescription(code != null ? L.t("Copier le code ") + code : null);
        if (code != null && service.getSharedPreferences("tessel", 0).getBoolean("otp_autocopy", false)) copyCode(code);
        answerButton.setVisibility(ringing ? View.VISIBLE : View.GONE);
        declineButton.setVisibility(ringing && no != null ? View.VISIBLE : View.GONE);
        measureAlert();
        String said2 = code != null ? "Code " + code + ", " + (title == null ? app : title)
                : ringing ? L.t("Appel entrant, ") + alertTitle.getText() : app + ", " + alertTitle.getText() + ", " + alertText.getText();
        pill.setContentDescription(said2);
        pill.announceForAccessibility(said2);
        update(); // adds the window if needed
        if (!added || alert == null || covered) {
            // No banner possible (landscape, a panel open): a call must still be answerable, so its full-screen screen.
            if (ringing) send(n.fullScreenIntent);
            return;
        }
        if (expanded) {
            layoutWindow(true); // already open (a ringing timer): the banner takes its place, in a window its size
            holdOpen();
        } else {
            expand(true);
        }
    }

    /** Puts the code on the clipboard, marked sensitive (Android hides it in its preview), for a minute. */
    void copyCode(String c) {
        android.content.ClipData d = android.content.ClipData.newPlainText(CODE_LABEL, c);
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
        d.getDescription().setExtras(extras);
        service.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(d);
        codeButton.name = "check";
        codeButton.tint = accentInk();
        codeButton.invalidate();
        Ui.buzz(codeButton, android.view.HapticFeedbackConstants.CONFIRM);
        codeButton.announceForAccessibility(L.t("Code copié"));
        handler.removeCallbacks(clearCode);
        handler.postDelayed(clearCode, 60_000);
    }
}
