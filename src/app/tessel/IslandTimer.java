package app.tessel;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/**
 * The island's timers and app limits: the countdown, the chip, the controls and Android's clock read from its
 * notification. See IslandBase.
 */
abstract class IslandTimer extends IslandPlayer {
    private static final long NOTICE_SHOWN = 1800;
    long pausedAt;
    // A running countdown (the clock app's timer): an orange timer glyph and the time left, as iOS's Live Activity.
    android.service.notification.StatusBarNotification timer;
    private long timerEnd;
    /** A paused timer stays in the island, its time left frozen, so it can be resumed from there. */
    private boolean timerPaused;
    private long pausedLeft;
    /** The open timer (a touch-and-hold on its pill): the time left large, and the Clock's own buttons. */
    boolean timerOpen, timerRinging;
    /** The ringing thing is an alarm (the Clock's firing alarm), not a timer: its time and label instead of a countdown. */
    boolean timerAlarm;
    LinearLayout timerView, timerButtons;
    // An app limit running out in the app in front (Limits): its time left in the pill.
    String limitPkg;
    long limitEnd;
    final Runnable limitTick = new Runnable() {
        @Override public void run() {
            if (limitEnd <= 0) return;
            update();
            long left = limitEnd - System.currentTimeMillis();
            if (left > 0) handler.postDelayed(this, left > 120_000 ? 15_000 : 1000);
        }
    };
    private TextView timerBig, timerApp, timerState;
    private ImageView timerPlate;
    private int timerBodyH;
    private final Runnable timerTick = new Runnable() {
        @Override public void run() {
            if (timer == null) return;
            long left = timeLeft();
            if (!notice) noticeText.setText(clock(left + 999));
            if (timerBig != null) timerBig.setText(clock(left + 999));
            handler.postDelayed(this, left == 0 ? 1000 : left % 1000 + 20); // once a second, just after the shown second changes
        }
    };

    /** Time left in ms; shown rounded up (+ 999), as the Clock and the journal card count: 0:01 until it rings. */
    private long timeLeft() { return timerPaused ? pausedLeft : Math.max(0, timerEnd - System.currentTimeMillis()); }
    final java.util.Map<String, String> alerted = new java.util.HashMap<>(); // key -> text already shown

    /** Shows text (and a glyph, may be null) in the island for a moment; false when the island can't (then toast). */
    static boolean notice(String glyph, int color, String text) {
        Island i = current;
        if (i == null || i.alert != null || i.expanded) return false;
        if (glyph != null && Icons.has(glyph)) i.noticeGlyph = i.line(glyph, color); // Tessel's icon when it has one
        else {
            Glyph g = glyph == null ? null : new Glyph(glyph);
            if (g != null) g.color = color;
            i.noticeGlyph = g;
        }
        i.noticeText.setText(text);
        i.noticeText.setTextColor(INK);
        float need = i.noticeText.getPaint().measureText(text) + 60 * i.dp; // glyph, gaps and padding
        float max = i.screenW - (i.covered ? 160 : 40) * i.dp;
        if (need > max) return false; // too long for the island: Android's toast shows it whole instead of cut
        i.noticeW = (int) Math.max(176 * i.dp, Math.min(need, max));
        android.view.ViewGroup.LayoutParams tl = i.noticeText.getLayoutParams();
        tl.width = i.noticeTextW();
        i.noticeText.setLayoutParams(tl);
        i.notice = true;
        i.handler.removeCallbacks(i.endNotice);
        i.handler.postDelayed(i.endNotice, NOTICE_SHOWN);
        if (i.added) i.layoutWindow(false); // wider
        i.update();
        if (!i.added) return false; // landscape
        i.pill.setScaleX(1.06f);
        i.pill.setScaleY(1.06f);
        i.pill.animate().scaleX(1f).scaleY(1f).setDuration(Ui.T_ISLAND).setInterpolator(JELLY);
        return true;
    }

    /** An app limit's end in the app in front (pkg null: none); the pill shows what is left. */
    static void limit(String pkg, long end) {
        Island i = current;
        if (i == null) return;
        i.handler.removeCallbacks(i.limitTick);
        i.limitPkg = pkg;
        i.limitEnd = pkg == null ? 0 : end;
        if (pkg != null) i.limitTick.run(); else i.update();
    }

    boolean limitShown() {
        return limitEnd > System.currentTimeMillis() && limitPkg != null && limitPkg.equals(foreground) && ongoing == null && timer == null;
    }

    String limitText() {
        long left = Math.max(0, limitEnd - System.currentTimeMillis());
        return left < 60_000 ? (left + 999) / 1000 + " s" : (left + 59_999) / 60_000 + " min";
    }

    int timerH() { return cameraPad() + timerBodyH; }

    void buildTimer(Context c) {
        timerView = new LinearLayout(c);
        timerView.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * dp);
        timerApp = band(c, DIM); // "Minuteur · Horloge", as the home's cards begin
        timerState = band(c, DIM);
        if (cameraPad() > 0) timerView.addView(cameraBand(c, pad, timerApp, timerState), new LinearLayout.LayoutParams(-1, cameraPad()));
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, cameraPad() > 0 ? 0 : pad, pad, (int) (16 * dp));
        timerBig = Ui.text(c, "0:00", Ui.Style.LARGE_TITLE, INK); // a big value: 48 sp, regular, tabular, in ink
        timerBig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 48);
        timerBig.setTypeface(Ui.face(400));
        timerBig.setLetterSpacing(Ui.tracking(48));
        timerBig.setFontFeatureSettings("tnum"); // digits don't jiggle
        // As a card: the kind's icon on a plate, then the time.
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        timerPlate = new ImageView(c);
        int ip = (int) (11 * dp);
        timerPlate.setPadding(ip, ip, ip, ip);
        timerPlate.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        android.graphics.drawable.GradientDrawable plate = new android.graphics.drawable.GradientDrawable();
        plate.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        plate.setColor(PLATE);
        timerPlate.setBackground(plate);
        row.addView(timerPlate, new LinearLayout.LayoutParams((int) (46 * dp), (int) (46 * dp)));
        LinearLayout.LayoutParams bigL = new LinearLayout.LayoutParams(0, -2, 1);
        bigL.setMarginStart((int) (14 * dp));
        row.addView(timerBig, bigL);
        body.addView(row);
        timerButtons = new LinearLayout(c);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, (int) (48 * dp));
        bl.topMargin = (int) (12 * dp);
        body.addView(timerButtons, bl);
        timerView.addView(body, new LinearLayout.LayoutParams(-1, -2));
        timerView.setOnClickListener(v -> { if (timer != null) { send(timer.getNotification().contentIntent); expand(false); } });
        timerView.setAlpha(0f);
        timerView.setVisibility(View.INVISIBLE);
        measureTimer();
    }

    private void measureTimer() {
        View body = (View) timerButtons.getParent();
        body.measure(View.MeasureSpec.makeMeasureSpec(bigW(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        timerBodyH = body.getMeasuredHeight();
        android.view.ViewGroup.LayoutParams l = timerView.getLayoutParams();
        if (l != null && l.height != timerH()) {
            l.height = timerH();
            timerView.setLayoutParams(l);
        }
    }

    /** The Clock's own actions (Interrompre, Ajouter 1 min, Reprendre…) as chips, in its words. */
    private void timerControls(android.service.notification.StatusBarNotification sbn) {
        if (timerButtons == null) return;
        android.app.Notification n = sbn.getNotification();
        timerButtons.removeAllViews();
        timerApp.setText((timerAlarm ? L.t("Alarme · ") : L.t("Minuteur · ")) + appName(sbn.getPackageName()));
        CharSequence label = n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
        timerState.setText(timerAlarm ? (TextUtils.isEmpty(label) ? L.t("alarme") : label) : timerRinging ? L.t("terminé") : timerPaused ? L.t("en pause") : "");
        timerBig.setText(timerText());
        timerPlate.setImageDrawable(line(timerAlarm ? "alarm" : "timer", accentInk()));
        if (n.actions != null) for (android.app.Notification.Action a : n.actions) {
            if (timerButtons.getChildCount() == 3) break;
            View.OnClickListener go = v -> {
                send(a.actionIntent);
                Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM);
                holdOpen();
            };
            String icon = Calc.actionIcon(String.valueOf(a.title));
            if (icon != null) { // the Clock's action as a round icon button; stopping is the one red fill
                boolean stop = icon.equals("stop");
                Today.Icon b = round(service, icon, stop ? accentFill() : PLATE, stop ? onAccent() : INK);
                b.setContentDescription(a.title);
                b.setOnClickListener(go);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams((int) (48 * dp), (int) (48 * dp));
                if (timerButtons.getChildCount() > 0) l.setMarginStart((int) (12 * dp));
                timerButtons.addView(b, l);
            } else timerButtons.addView(timerChip(String.valueOf(a.title), go), chipParams()); // words it can't say with an icon
        }
        measureTimer();
        if (timerOpen && expanded && alert == null && added) layoutWindow(true);
    }

    private TextView timerChip(String text, View.OnClickListener go) {
        TextView b = Ui.text(service, text, Ui.Style.SUBHEAD, INK);
        b.setTypeface(Ui.face(600));
        b.setGravity(Gravity.CENTER);
        b.setMaxLines(1);
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        android.graphics.drawable.GradientDrawable chip = new android.graphics.drawable.GradientDrawable();
        chip.setColor(PLATE);
        chip.setCornerRadius(24 * dp);
        b.setBackground(chip);
        Ui.pressFade(b);
        b.setOnClickListener(go);
        return b;
    }

    private LinearLayout.LayoutParams chipParams() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1);
        if (timerButtons.getChildCount() > 0) l.setMarginStart((int) (10 * dp));
        return l;
    }

    private void openTimer() {
        timerOpen = true;
        timerControls(timer);
        update(); // adds the window if the island was not up
        pill.animate().scaleX(1f).scaleY(1f).setDuration(Ui.T_ISLAND).setInterpolator(JELLY);
        expand(true);
    }

    /** Follows a running timer's notification; true when sbn is one (nothing else to do with it). */
    /**
     * When a running countdown (a timer) ends, in wall-clock ms; minus the time left when it is paused; 0 when n is not
     * one. The hub shows it too.
     */
    static long countdownEnd(Context c, android.service.notification.StatusBarNotification sbn) {
        android.app.Notification n = sbn.getNotification();
        android.os.Bundle x = n.extras;
        // Android 16's MetricStyle (the Clock app's timer): a metric counting down to value.zeroTime (wall clock).
        long end = n.when;
        boolean metric = false;
        Object metrics = x.get("android.metrics");
        if (metrics instanceof java.util.List) for (Object o : (java.util.List<?>) metrics) {
            android.os.Bundle v = o instanceof android.os.Bundle ? ((android.os.Bundle) o).getBundle("value") : null;
            if (v != null && v.getBoolean("countDown") && v.getLong("zeroTime") > 0) { metric = true; end = v.getLong("zeroTime"); break; }
        }
        boolean countdown = (metric || x.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER)
                && x.getBoolean(android.app.Notification.EXTRA_CHRONOMETER_COUNT_DOWN)) && end > System.currentTimeMillis();
        if (countdown) return end;
        long left = chronoLeft(c, sbn);
        if (left == NONE || left <= 0) return 0;
        return paused(n) ? -left : System.currentTimeMillis() + left;
    }

    /** A timer that has run out and is ringing (its countdown went past zero): the island offers the Clock's Stop. */
    static boolean rings(Context c, android.service.notification.StatusBarNotification sbn) {
        android.app.Notification n = sbn.getNotification();
        long left = chronoLeft(c, sbn);
        return left != NONE && left <= 0 && n.actions != null && !paused(n);
    }

    private static final long NONE = Long.MIN_VALUE;

    /** An alarm clock ringing (the Clock's alarm, full screen, with its Snooze and Dismiss buttons). */
    static boolean alarmRings(android.app.Notification n) {
        return android.app.Notification.CATEGORY_ALARM.equals(n.category) && n.fullScreenIntent != null
                && n.actions != null && (n.flags & android.app.Notification.FLAG_ONGOING_EVENT) != 0;
    }

    /** What the pill and the open island show: the countdown, or a ringing alarm's time. */
    String timerText() {
        if (timerAlarm && timer != null) { // the Clock writes it in its text ("mer. 20:19"); its when is not the alarm's
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{1,2}[:h]\\d{2}")
                    .matcher(String.valueOf(timer.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT)));
            return m.find() ? m.group().replace('h', ':')
                    : new java.text.SimpleDateFormat(Ui.hm(), L.locale()).format(new java.util.Date());
        }
        return clock(timeLeft() + 999);
    }

    /**
     * AOSP's Clock (GrapheneOS) draws its timer in its own view: the countdown is a Chronometer in there. Its time left
     * in ms (below zero once it rings), NONE when n has no such countdown.
     */
    private static long chronoLeft(Context c, android.service.notification.StatusBarNotification sbn) {
        android.app.Notification n = sbn.getNotification();
        String key = sbn.getKey() + "@" + sbn.getPostTime(); // a repost (pause, +1 min) gets a new post time
        if ((n.flags & android.app.Notification.FLAG_ONGOING_EVENT) == 0 || n.contentView == null
                || !n.extras.getBoolean("android.contains.customView")) return NONE;
        Long base;
        synchronized (BASES) { base = BASES.get(key); }
        if (base == null) { // the custom view is inflated once per posted notification, not at every redraw
            try {
                android.widget.Chronometer ch = chronometer(n.contentView.apply(c, null));
                base = ch == null || !ch.isCountDown() ? NONE : ch.getBase();
            } catch (RuntimeException e) {
                base = NONE;
            }
            synchronized (BASES) { BASES.put(key, base); }
        }
        return base == NONE ? NONE : base - android.os.SystemClock.elapsedRealtime();
    }

    /** Each posted notification's countdown base (elapsed time) or NONE, by key and post time; the last few kept. */
    private static final java.util.Map<String, Long> BASES = new java.util.LinkedHashMap<String, Long>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> e) { return size() > 32; }
    };

    static android.widget.Chronometer chronometer(View v) {
        if (v instanceof android.widget.Chronometer) return (android.widget.Chronometer) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.widget.Chronometer c = chronometer(((android.view.ViewGroup) v).getChildAt(i));
            if (c != null) return c;
        }
        return null;
    }

    /**
     * A paused timer offers to resume: Android hides the chronometer's own running state from apps.
     * shortcut: reads the clock's button words (French and English), for a clock app worded otherwise add its word here.
     */
    private static boolean paused(android.app.Notification n) {
        if (n.actions != null) for (android.app.Notification.Action a : n.actions) {
            String t = String.valueOf(a.title).toLowerCase(java.util.Locale.ROOT);
            if (t.contains("reprendre") || t.contains("resume") || t.contains("continuer") || t.contains("démarrer") || t.equals("start")) return true;
        }
        return false;
    }

    boolean trackTimer(android.service.notification.StatusBarNotification sbn) {
        boolean alarm = alarmRings(sbn.getNotification());
        if (alarm || rings(service, sbn)) { // a timer or an alarm rings: the island opens on its Stop and stays until it is stopped
            timer = sbn;
            timerRinging = true;
            timerAlarm = alarm;
            timerPaused = false;
            timerEnd = System.currentTimeMillis();
            handler.removeCallbacks(timerTick);
            if (alert == null) openTimer();
            else timerControls(sbn);
            return true;
        }
        if (timer != null && timer.getKey().equals(sbn.getKey())) timerRinging = timerAlarm = false;
        long end = countdownEnd(service, sbn);
        boolean countdown = end != 0;
        if (countdown) {
            timerPaused = end < 0;
            pausedLeft = -end;
        }
        if (countdown || timer != null && timer.getKey().equals(sbn.getKey())) {
            boolean was = timer != null;
            timer = countdown ? sbn : null;
            timerEnd = end;
            if (countdown) timerControls(sbn);
            handler.removeCallbacks(timerTick);
            if (countdown) handler.post(timerTick);
            if (was != countdown || countdown) update();
            return countdown;
        }
        return false;
    }

    /** Notifications already there when the island starts (Tessel restarted mid-timer or mid-call). */
    static void rescan() {
        Island i = current;
        if (i == null) return;
        android.service.notification.StatusBarNotification[] all = Badges.active();
        if (all != null) for (android.service.notification.StatusBarNotification sbn : all) {
            if (i.trackTimer(sbn)) continue;
            // A call already under way (answered or outgoing, CallStyle 2): its pill, without a banner.
            if (sbn.getNotification().extras.getInt("android.callType", 0) == 2) {
                i.ongoing = sbn;
                i.callIcon = i.icon(sbn);
                i.update();
            }
        }
    }

    /** The caller's photo, else the notification's picture, else the app's icon. */
    android.graphics.drawable.Drawable icon(android.service.notification.StatusBarNotification sbn) {
        android.app.Notification n = sbn.getNotification();
        android.os.Bundle x = n.extras;
        android.graphics.drawable.Drawable icon = null;
        Object person = x.get("android.callPerson");
        if (person instanceof android.app.Person && ((android.app.Person) person).getIcon() != null) {
            icon = ((android.app.Person) person).getIcon().loadDrawable(service);
        }
        if (icon == null && n.getLargeIcon() != null) icon = n.getLargeIcon().loadDrawable(service);
        if (icon == null) {
            try {
                icon = service.getPackageManager().getApplicationIcon(sbn.getPackageName());
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // uninstalled meanwhile
            }
        }
        return icon;
    }

    /** A notification went away: its banner too. */
    void onRemoved(String key) {
        alerted.remove(key);
        if (timer != null && timer.getKey().equals(key)) { // the timer was cancelled or went off
            timer = null;
            timerRinging = timerAlarm = false;
            if (timerOpen && expanded && alert == null) expand(false);
            handler.removeCallbacks(timerTick);
            update();
            if (added && !expanded) layoutWindow(false); // music again: its equalizer back, the time left gone
        }
        if (ongoing != null && ongoing.getKey().equals(key)) { // the call ended
            ongoing = null;
            update();
        }
        if (alert == null || !alert.getKey().equals(key)) return;
        if (expanded) expand(false);
        else {
            alert = null;
            update();
        }
    }
}
