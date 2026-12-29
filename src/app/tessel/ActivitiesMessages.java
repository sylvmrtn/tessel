package app.tessel;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;

/**
 * The activity card's messages and calls: the reply field, the MMS voice message, the ringing call.
 * See ActivitiesBase.
 */
abstract class ActivitiesMessages extends ActivitiesApps {
    ActivitiesMessages(Home h) { super(h); }

    /** Unread conversations, the newest first, three at most. */
    final java.util.Map<String, StatusBarNotification> msgs = new java.util.LinkedHashMap<>();
    /** The conversation being answered in the card (its notification key): the card is not rebuilt under the field. */
    String replying;
    /** The signature of what the card was last built for. */
    String drawn;

    /**
     * An unread conversation: who, the last message (or only the app's name, Réglages › Personnalisation › Masquer le
     * contenu), then Read and Reply; the reply is written in the card, the keyboard lifting it, and sent as its own
     * notification would.
     */
    void drawMsg(boolean all) {
        if (!all) return;
        progress.setVisibility(GONE);
        StatusBarNotification m = sbnOf(front);
        Notification n = m.getNotification();
        CharSequence who = Badges.with(n);
        CharSequence last = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        android.os.Parcelable[] ms = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        int count = 1;
        if (ms != null) { // a conversation: its last messages, one a line, the newest at the bottom ("…" past what fits)
            List<Notification.MessagingStyle.Message> list = Notification.MessagingStyle.Message.getMessagesFromBundleArray(ms);
            count = Math.max(1, list.size());
            // Each message its own paragraph, a breath apart; the earlier ones dimmed, the newest in full: one reads as several.
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
            int from = Math.max(0, list.size() - 3), gap = Math.round(5 * home.getResources().getDisplayMetrics().density);
            for (int i = from; i < list.size(); i++) if (list.get(i).getText() != null) {
                int start = b.length();
                if (start > 0) b.append('\n');
                int at = b.length();
                b.append(list.get(i).getText());
                if (i < list.size() - 1) b.setSpan(new android.text.style.ForegroundColorSpan(Tile.mix(Tile.ink, Tile.bg, 0.6f)), at, b.length(), 0);
                if (start > 0) b.setSpan((android.text.style.LineHeightSpan) (text, st, en, spanstartv, v, fm) -> {
                    if (st == at) { fm.ascent -= gap; fm.top -= gap; } // the first line of a message: a little room above
                }, at, b.length(), android.text.Spanned.SPAN_PARAGRAPH);
            }
            if (b.length() > 0) last = b;
        }
        String app;
        try { app = String.valueOf(home.getPackageManager().getApplicationLabel(home.getPackageManager().getApplicationInfo(m.getPackageName(), 0))); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { app = ""; }
        if (TextUtils.isEmpty(who)) who = app;
        // Masked: by the setting, or by the app (secret). One-time codes Android already redacts for listeners like Tessel.
        boolean hide = prefs.getBoolean("act_msg_hide", false) || n.visibility == Notification.VISIBILITY_SECRET;
        leadPicture(m, true, count); // how many: the red badge, as on the app icons
        words(who, hide || TextUtils.isEmpty(last) ? (count > 1 ? count + L.t(" nouveaux messages · ") : L.t("Nouveau message · ")) + app : last);
        if (big != null) { // the message takes all the room left of the buttons, then ends in "…"
            big.setSingleLine(false);
            big.setMaxLines(opened ? 6 : 3);
            big.setEllipsize(TextUtils.TruncateAt.END);
            big.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
            big.setTextColor(Tile.ink);
            big = null; // not a time the tick moves
        }
        frame.setContentDescription((count > 1 ? count + L.t(" messages de ") : L.t("Message de ")) + who + (hide ? ", " + app : ", " + last));
        Notification.Action reply = null, read = null;
        if (n.actions != null) for (Notification.Action a : n.actions) {
            if (reply == null && a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) reply = a;
            else if (read == null) {
                String t = String.valueOf(a.title).toLowerCase(Locale.ROOT);
                if (t.contains("comme lu") || t.endsWith(" lu") || t.contains("read")) read = a; // not "plus"
            }
        }
        Notification.Action r = read, answer = reply;
        if (m.getKey().equals(replying) && answer != null) { field(namedRow(), answer, who, () -> read(r, m.getKey())); return; }
        // Read: the app's own action, else read in Tessel only (the hub's), the notification kept.
        if (voice(m, n)) voiceButton(m, n);
        button("check", L.t("Marquer comme lu"), 0, () -> read(r, m.getKey()));
        if (answer != null) button("reply", L.t("Répondre"), Tile.accentInk, () -> home.activitiesResized(() -> { replying = m.getKey(); draw(true); }));
    }

    /** The reply being written: a field and Send, in the card's second row. */
    // ---------- An MMS voice message, played in the card ----------

    private static android.media.MediaPlayer player;

    /** The SMS app's message says it holds audio ("Extrait audio"): its sound is in Android's MMS store. */
    private boolean voice(StatusBarNotification m, Notification n) {
        if (!m.getPackageName().equals(android.provider.Telephony.Sms.getDefaultSmsPackage(home))) return false;
        android.os.Parcelable[] ms = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        CharSequence said = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (ms != null && ms.length > 0) {
            List<Notification.MessagingStyle.Message> l = Notification.MessagingStyle.Message.getMessagesFromBundleArray(ms);
            if (!l.isEmpty()) said = l.get(l.size() - 1).getText();
        }
        String s = String.valueOf(said).toLowerCase(Locale.ROOT);
        return s.contains("audio") || s.contains("vocal") || s.contains("voice");
    }

    private void voiceButton(StatusBarNotification m, Notification n) {
        boolean on = m.getKey().equals(playing) && player != null && player.isPlaying();
        button(on ? "pause" : "play", on ? L.t("Arrêter le message vocal") : L.t("Écouter le message vocal"), 0, () -> {
            if (m.getKey().equals(playing) && player != null) { stopVoice(); return; }
            if (home.checkSelfPermission(android.Manifest.permission.READ_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                home.requestPermissions(new String[]{android.Manifest.permission.READ_SMS}, 7); // Android asks; tap again once allowed
                return;
            }
            long at = m.getPostTime();
            android.os.Parcelable[] ms = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (ms != null && ms.length > 0) {
                List<Notification.MessagingStyle.Message> l = Notification.MessagingStyle.Message.getMessagesFromBundleArray(ms);
                if (!l.isEmpty()) at = l.get(l.size() - 1).getTimestamp();
            }
            long since = at;
            new Thread(() -> {
                android.net.Uri part = audioPart(since);
                android.media.MediaPlayer p = null;
                if (part != null) try {
                    p = new android.media.MediaPlayer();
                    p.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
                    p.setDataSource(home, part);
                    p.prepare();
                } catch (Exception e) {
                    if (p != null) p.release();
                    p = null;
                }
                android.media.MediaPlayer ready = p;
                post(() -> {
                    if (ready == null) { home.toast(L.t("Message vocal introuvable")); return; }
                    stopVoice();
                    player = ready;
                    playing = m.getKey();
                    ready.setOnCompletionListener(x -> stopVoice());
                    ready.start();
                    drawn = null; // the button turns to pause
                    refresh();
                });
            }).start();
        });
    }

    private void stopVoice() {
        if (player != null) { player.release(); player = null; }
        playing = null;
        drawn = null;
        refresh();
    }

    /**
     * The audio of the newest MMS received about when the message came (its date is in seconds): content://mms/part/id,
     * or null. Read off the main thread.
     */
    private android.net.Uri audioPart(long at) {
        android.content.ContentResolver cr = home.getContentResolver();
        try (android.database.Cursor mms = cr.query(android.net.Uri.parse("content://mms/inbox"), new String[]{"_id"},
                "date >= ?", new String[]{String.valueOf(at / 1000 - 300)}, "date DESC")) {
            while (mms != null && mms.moveToNext()) {
                try (android.database.Cursor part = cr.query(android.net.Uri.parse("content://mms/part"), new String[]{"_id"},
                        "mid = ? AND ct LIKE 'audio/%'", new String[]{mms.getString(0)}, null)) {
                    if (part != null && part.moveToFirst()) return android.net.Uri.parse("content://mms/part/" + part.getString(0));
                }
            }
        } catch (RuntimeException e) {
            // no access, or a store laid out otherwise
        }
        return null;
    }

    /** Read: the app's own action, else read in Tessel only (the hub's), the notification kept. */
    private void read(Notification.Action r, String key) {
        if (r != null) send(r.actionIntent);
        else { Hub.read(home, key); refresh(); }
    }

    /** The reply being written; once sent, done() marks the conversation read, as ✓ would. */
    private void field(LinearLayout row, Notification.Action reply, CharSequence who, Runnable done) {
        android.widget.EditText f = new android.widget.EditText(getContext());
        f.setHint(L.t("Réponse à ") + who);
        f.setTextColor(Tile.ink);
        f.setHintTextColor(Tile.dim);
        f.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        f.setSingleLine();
        f.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        f.setBackground(Tile.outline(px(20), 0));
        f.setPadding(px(14), px(10), px(14), px(10));
        android.view.inputmethod.InputMethodManager ime = home.getSystemService(android.view.inputmethod.InputMethodManager.class);
        Runnable go = () -> {
            String t = f.getText().toString().trim();
            if (t.isEmpty()) return;
            android.content.Intent fill = new android.content.Intent();
            android.os.Bundle results = new android.os.Bundle();
            for (android.app.RemoteInput in : reply.getRemoteInputs()) results.putCharSequence(in.getResultKey(), t);
            android.app.RemoteInput.addResultsToIntent(reply.getRemoteInputs(), fill, results);
            try {
                reply.actionIntent.send(home, 0, fill);
                Ui.buzz(f, android.view.HapticFeedbackConstants.CONFIRM);
                home.toast(L.t("Envoyé à ") + who);
                postDelayed(done, 600); // answered is read: after the reply, so the app takes the reply before clearing its notification
            }
            catch (android.app.PendingIntent.CanceledException e) { Ui.buzz(f, android.view.HapticFeedbackConstants.REJECT); home.toast(L.t("Réponse non envoyée, ouvre l'appli")); }
            ime.hideSoftInputFromWindow(f.getWindowToken(), 0);
            replying = null;
            refresh();
        };
        f.setOnEditorActionListener((v, a, e) -> { go.run(); return true; });
        into = row;
        button("close", L.t("Annuler la réponse"), 0, () -> {
            ime.hideSoftInputFromWindow(f.getWindowToken(), 0);
            home.activitiesResized(() -> { replying = null; draw(true); });
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        fl.leftMargin = px(8);
        row.addView(f, fl);
        Today.Icon send = new Today.Icon(getContext(), "enter", false);
        send.tint = Color.WHITE;
        send.setPadding(px(13), px(13), px(13), px(13));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Tile.accentInk);
        send.setBackground(g);
        send.setContentDescription(L.t("Envoyer"));
        send.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(44), px(44));
        sl.leftMargin = px(8);
        row.addView(send, sl);
        f.requestFocus();
        f.post(() -> ime.showSoftInput(f, 0));
    }

    void drawCall(boolean all) {
        Notification n = call.getNotification();
        if (n.extras.getInt("android.callType", 0) == 1) { if (all) drawRinging(n); return; }
        long since = n.when > 0 ? System.currentTimeMillis() - n.when : -1;
        String time = since >= 0 && n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, n.when > 0) ? Island.clock(since) : "";
        if (!all && big != null) { big.setText(time.isEmpty() ? L.t("en cours") : L.t("en cours · ") + time); return; }
        if (!all) return;
        progress.setVisibility(GONE);
        Today.Icon ic = new Today.Icon(getContext(), "phone", true);
        ic.setPadding(px(11), px(11), px(11), px(11));
        GradientDrawable plate = new GradientDrawable();
        plate.setShape(GradientDrawable.OVAL);
        plate.setColor(Tile.line);
        ic.setBackground(plate);
        ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        lead(ic, 46);
        CharSequence who = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        words(TextUtils.isEmpty(who) ? L.t("Appel") : who, time.isEmpty() ? L.t("en cours") : L.t("en cours · ") + time);
        callText(call);
        Notification.Action hang = action(call, "raccroch", "hang", "terminer", "end");
        if (hang != null) {
            Ui.GlyphButton b = new Ui.GlyphButton(getContext(), "phonedown");
            GradientDrawable red = new GradientDrawable();
            red.setShape(GradientDrawable.OVAL);
            red.setColor(Tile.accentInk);
            b.setBackground(red);
            b.setContentDescription(L.t("Raccrocher"));
            b.setOnClickListener(v -> { Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM); send(hang.actionIntent); });
            into.addView(b, buttonLp());
        }
        frame.setContentDescription(L.t("Appel avec ") + (TextUtils.isEmpty(who) ? L.t("un numéro inconnu") : who) + ", " + time);
    }

    /** A call ringing (CallStyle incoming): who, then Decline and Answer, under the thumb instead of the island. */
    private void drawRinging(Notification n) {
        progress.setVisibility(GONE);
        leadPicture(call, true);
        CharSequence who = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        words(TextUtils.isEmpty(who) ? L.t("Numéro inconnu") : who, L.t("Appel entrant"));
        callText(call);
        PendingIntent no = n.extras.getParcelable("android.declineIntent", PendingIntent.class);
        PendingIntent yes = n.extras.getParcelable("android.answerIntent", PendingIntent.class);
        if (no != null) into.addView(callButton("phonedown", L.t("Refuser"), Tile.accentInk, no), buttonLp());
        if (yes != null) into.addView(callButton("phone", L.t("Répondre"), 0xFF30D158, yes), buttonLp()); // green: the one colour every phone answers in
        frame.setContentDescription(L.t("Appel entrant de ") + (TextUtils.isEmpty(who) ? L.t("un numéro inconnu") : who));
    }

    /**
     * A call fills the window's height as the others do, at their sizes: the app it comes through on a line of its own,
     * the lines spaced a little more (a message window has three lines of text).
     */
    private void callText(StatusBarNotification sbn) {
        LinearLayout w = (LinearLayout) into.getChildAt(into.getChildCount() - 1);
        w.getChildAt(0).setPadding(0, 0, 0, px(3));
        String app;
        try { app = String.valueOf(home.getPackageManager().getApplicationLabel(home.getPackageManager().getApplicationInfo(sbn.getPackageName(), 0))); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return; }
        TextView via = text(app, 13, Tile.dim);
        via.setPadding(0, px(2), 0, 0);
        via.setSingleLine();
        w.addView(via);
    }

    private View callButton(String glyph, String say, int color, PendingIntent go) {
        Ui.GlyphButton b = new Ui.GlyphButton(getContext(), glyph);
        GradientDrawable plate = new GradientDrawable();
        plate.setShape(GradientDrawable.OVAL);
        plate.setColor(color);
        b.setBackground(plate);
        b.setContentDescription(say);
        b.setOnClickListener(v -> { Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM); send(go); });
        return b;
    }

    /** Opens what the card shows: the player's app, the Clock, the call screen. */
    /** The notification behind a window (null for music). */
    StatusBarNotification sbnOf(String k) {
        if (k == null) return null;
        if (k.startsWith(MSG + ":")) return msgs.get(k.substring(MSG.length() + 1));
        switch (k) {
            case CALL: return call;
            case TIMER: return timer;
            case ALARM: return alarm;
            case WATCH: return watch;
            case REC: return rec;
            case NAV: return nav;
            case TV: return tv;
            default: return null;
        }
    }

    void open() {
        StatusBarNotification s = sbnOf(front);
        if (s != null) send(s.getNotification().contentIntent);
        else if (media != null) {
            if (media.getSessionActivity() != null) send(media.getSessionActivity());
            else {
                android.content.Intent i = home.getPackageManager().getLaunchIntentForPackage(media.getPackageName());
                if (i != null) home.start(i, this);
            }
        }
    }

    void send(PendingIntent pi) {
        if (pi == null) return;
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            pi.send(home, 0, null, null, null, null, o.toBundle());
        } catch (PendingIntent.CanceledException ignored) {
            // the app withdrew it
        }
    }
}
