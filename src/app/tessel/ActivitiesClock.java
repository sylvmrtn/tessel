package app.tessel;

import android.app.Notification;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * The activity card's timer, alarm and counter. See ActivitiesBase.
 */
abstract class ActivitiesClock extends ActivitiesMusic {
    ActivitiesClock(Home h) { super(h); }

    /** A stopwatch's or recorder's time read from its notification's own chronometer, once per post: key@post → ms at post. */
    private final java.util.Map<String, long[]> counted = new java.util.HashMap<>();
    /** Arrêter on a running timer: the Clock only resets a paused one, so it pauses first and resets on the next post. */
    boolean stopping;

    void drawTimer(boolean all) {
        long end = Island.countdownEnd(home, timer);
        boolean rings = end == 0 && Island.rings(home, timer);
        boolean paused = end < 0;
        // A paused timer's notification keeps its chronometer's base: its time left drifts, so it is read once per post.
        if (paused && timer.getPostTime() != pausedPost) { pausedPost = timer.getPostTime(); pausedLeft = -end; }
        long left = paused ? pausedLeft : Math.max(0, end - System.currentTimeMillis());
        String time = rings ? "0:00" : Island.clock(left + 999);
        progress.setVisibility(GONE); // the Clock does not say how long it was set for
        if (!all && big != null) { big.setText(time); return; }
        if (!all) return;
        LinearLayout w = new LinearLayout(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        CharSequence label = timer.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        // Several running: the Clock posts one notification for them all, the next to end counting, and a single action
        // that resets every one. The card says so and offers that, named; one at a time is the Clock's (a tap on the card).
        Notification.Action every = null;
        if (timer.getNotification().actions != null) for (Notification.Action a : timer.getNotification().actions) {
            String t = String.valueOf(a.title).toLowerCase(Locale.ROOT);
            if (t.contains("minuteurs") || t.contains("timers")) every = a;
        }
        TextView sub = text(every != null ? L.t("Minuteurs · prochain") : stopping ? L.t("Minuteur · arrêt…") : rings ? L.t("Minuteur · sonne")
                : paused ? L.t("Minuteur · en pause") : L.t("Minuteur"),
                13, rings ? Tile.accentInk : Tile.dim);
        w.addView(sub);
        big = text(time, 44, Tile.ink); // folded too: the card's height is for the time, its buttons beside it
        big.setTypeface(Ui.face(500));
        big.setFontFeatureSettings("tnum"); // the digits keep their width as they count
        big.setIncludeFontPadding(false);
        big.setSingleLine();
        big.setAutoSizeTextTypeUniformWithConfiguration(24, 44, 2, android.util.TypedValue.COMPLEX_UNIT_SP); // "1:04:57" shrinks rather than wrap
        w.addView(big, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, px(50)));
        into.addView(w, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Notification.Action stop = action(timer, "arrêt", "stop", "ignorer", "dismiss"); // fr: matched
        Notification.Action add = action(timer, "ajouter", "1 min", "+1");
        Notification.Action pause = action(timer, "pause", "suspendre", "interrompre");
        Notification.Action go = action(timer, "reprendre", "resume", "continuer", "démarrer", "start"); // fr: matched
        Notification.Action reset = action(timer, "réinitialiser", "reset", "supprimer"); // fr: matched
        frame.setContentDescription((TextUtils.isEmpty(label) ? L.t("Minuteur") : label) + ", " + time + (paused ? L.t(", en pause") : ""));
        Notification.Action p = paused ? go : pause;
        Runnable halt = () -> {
            if (reset != null) send(reset.actionIntent);
            else if (pause != null) { stopping = true; send(pause.actionIntent); } // reset once it shows paused (refresh)
            else home.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS), frame); // the Clock offers no way here
        };
        if (every != null) {
            Notification.Action reset_all = every;
            frame.setContentDescription(L.t("Plusieurs minuteurs, le prochain dans ") + time);
            button("timer", L.t("Voir tous les minuteurs"), 0, this::open);
            button("stop", L.t("Arrêter tous les minuteurs"), 0, () -> send(reset_all.actionIntent));
            return;
        }
        if (rings) { if (stop != null) button("stop", L.t("Arrêter"), Tile.accentInk, () -> send(stop.actionIntent)); }
        else { // beside the digits: one more minute, pause in the accent, stop
            if (add != null && !paused) button("plus", L.t("Ajouter une minute"), 0, () -> send(add.actionIntent));
            if (p != null) button(paused ? "play" : "pause", paused ? L.t("Reprendre") : L.t("Pause"), Tile.accentInk, () -> send(p.actionIntent));
            button("stop", L.t("Arrêter"), 0, halt);
        }
    }

    void leadPicture(StatusBarNotification sbn, boolean round) { leadPicture(sbn, round, 0); }

    /** count > 0: a red badge with the count on the picture's corner, drawn as the app icons' badge. */
    void leadPicture(StatusBarNotification sbn, boolean round, int count) {
        ImageView a = new ImageView(getContext());
        a.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.Drawable mine = own(sbn); // read once: the picture, then whether initials stand in for it
        a.setImageDrawable(picture(sbn, mine));
        a.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), round ? v.getWidth() / 2f : px(10));
            }
        });
        a.setClipToOutline(true);
        a.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (count <= 0) { lead(a, 46); return; }
        android.widget.FrameLayout box = new android.widget.FrameLayout(getContext());
        box.setClipChildren(false);
        box.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // A message, as in the hub: the person's picture, else their initials on their colour, and the app small on the corner.
        CharSequence who = Badges.with(sbn.getNotification());
        String initials = mine == null && who != null ? Hub.initials(who.toString()) : "";
        android.graphics.drawable.Drawable app = Hub.appIcon(home, sbn.getPackageName(), px(16));
        if (!initials.isEmpty()) {
            TextView t = text(initials, 17, Tile.ink);
            t.setTypeface(Ui.face(600));
            t.setGravity(android.view.Gravity.CENTER);
            t.setMaxLines(1);
            t.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1, android.util.TypedValue.COMPLEX_UNIT_SP); // large fonts: stays in its disc
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(Hub.tint(who.toString()));
            t.setBackground(disc);
            box.addView(t, new android.widget.FrameLayout.LayoutParams(px(46), px(46)));
        } else box.addView(a, new android.widget.FrameLayout.LayoutParams(px(46), px(46)));
        if (app != null && (mine != null || !initials.isEmpty())) {
            View c = Hub.appBadge(getContext(), app, Tile.bg); // as the count badge's ring, so the two match
            android.widget.FrameLayout.LayoutParams cl = new android.widget.FrameLayout.LayoutParams(px(20), px(20), android.view.Gravity.BOTTOM | android.view.Gravity.END);
            box.addView(c, cl);
            c.setTranslationX(px(3));
            c.setTranslationY(px(3));
        }
        TextView b = new TextView(getContext());
        b.setText(count > 99 ? "99+" : String.valueOf(count)); // always the number, whatever the icons' style: how many is the point
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f);
        b.setTypeface(Ui.face(600));
        b.setTextColor(Tile.onAccent);
        b.setGravity(android.view.Gravity.CENTER);
        b.setIncludeFontPadding(false);
        int h = px(18);
        b.setMinWidth(h);
        b.setPadding(px(5), 0, px(5), 0);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Tile.ACCENT);
        pill.setCornerRadius(h);
        pill.setStroke(px(1.5f), Tile.bg); // a ring of background so it reads over any picture
        b.setBackground(pill);
        android.widget.FrameLayout.LayoutParams bl = new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, h, android.view.Gravity.TOP | android.view.Gravity.END);
        box.addView(b, bl);
        b.setTranslationX(px(4.5f)); // hangs past the corner, as on the icons
        b.setTranslationY(-px(4.5f));
        lead(box, 46);
        into.setClipChildren(false); // the badge hangs past the picture
        into.setClipToPadding(false);
    }

    /** An alarm ringing: its label and time, Snooze and Stop named, under the thumb rather than full screen. */
    void drawAlarm(boolean all) {
        if (!all) return;
        progress.setVisibility(GONE);
        Notification n = alarm.getNotification();
        Today.Icon ic = new Today.Icon(getContext(), "alarm", true);
        ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        lead(ic, 30);
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        words(TextUtils.isEmpty(title) ? L.t("Alarme") : title, TextUtils.isEmpty(text) ? L.t("sonne") : text);
        boolean snoozed = String.valueOf(n.getChannelId()).toLowerCase(Locale.ROOT).contains("snooz");
        frame.setContentDescription((snoozed ? L.t("Alarme en répétition, ") : L.t("Alarme qui sonne, ")) + (title == null ? "" : title) + (snoozed && text != null ? ", " + text : ""));
        Notification.Action snooze = action(alarm, "répéter", "rappel", "snooze", "plus tard"); // fr: matched
        Notification.Action stop = action(alarm, "quitter", "arrêter", "ignorer", "dismiss", "stop", "désactiver"); // fr: matched, the Clock says Quitter
        if (snooze != null) button("moon", L.t("Répéter"), 0, () -> send(snooze.actionIntent));
        if (stop != null) button("stop", L.t("Arrêter l'alarme"), Tile.accentInk, () -> send(stop.actionIntent));
    }

    /**
     * A stopwatch or a recording: its time in large digits counting up, its own buttons beside them. The time is the
     * notification's chronometer: the standard one (when), or the one in its custom view, read once per post.
     */
    void drawCounter(boolean all) {
        boolean watching = WATCH.equals(front);
        StatusBarNotification sbn = watching ? watch : rec;
        Notification n = sbn.getNotification();
        Notification.Action pause = action(sbn, "pause", "suspendre", "interrompre");
        Notification.Action go = action(sbn, "reprendre", "resume", "continuer", "démarrer", "start"); // fr: matched
        boolean running = pause != null || go == null;
        long ms = counted(sbn, running);
        String time = ms < 0 ? "" : Island.clock(ms);
        if (!all && big != null) { big.setText(time); return; }
        if (!all) return;
        progress.setVisibility(GONE);
        LinearLayout w = new LinearLayout(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        String what = watching ? L.t("Chronomètre") : L.t("Enregistrement");
        w.addView(text(running ? what : what + L.t(" · en pause"), 13, !watching && running ? Tile.accentInk : Tile.dim));
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        big = text(time.isEmpty() ? (title == null ? what : title.toString()) : time, 44, Tile.ink);
        big.setTypeface(Ui.face(500));
        big.setFontFeatureSettings("tnum");
        big.setIncludeFontPadding(false);
        big.setSingleLine();
        big.setAutoSizeTextTypeUniformWithConfiguration(20, 44, 2, android.util.TypedValue.COMPLEX_UNIT_SP);
        w.addView(big, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, px(50)));
        into.addView(w, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        frame.setContentDescription(what + ", " + time + (running ? "" : L.t(", en pause")));
        if (watching) {
            Notification.Action lap = action(sbn, "tour", "lap", "intervalle");
            Notification.Action reset = action(sbn, "réinitialiser", "reset"); // fr: matched
            if (running && lap != null) button("plus", L.t("Nouveau tour"), 0, () -> send(lap.actionIntent)); // one more lap
            if (!running && reset != null) button("rotate", L.t("Réinitialiser"), 0, () -> send(reset.actionIntent));
            Notification.Action p = running ? pause : go;
            if (p != null) button(running ? "pause" : "play", running ? L.t("Pause") : L.t("Reprendre"), Tile.accentInk, () -> send(p.actionIntent));
        } else {
            Notification.Action stop = action(sbn, "arrêter", "stop", "terminer"); // fr: matched, never "enregistrer": another app's Save
            Notification.Action p = running ? pause : go;
            if (p != null) button(running ? "pause" : "play", running ? L.t("Pause") : L.t("Reprendre"), 0, () -> send(p.actionIntent));
            if (stop != null) button("stop", L.t("Arrêter l'enregistrement"), Tile.accentInk, () -> send(stop.actionIntent));
        }
    }

    /** Milliseconds counted so far, or -1: frozen at its post when paused. */
    private long counted(StatusBarNotification sbn, boolean running) {
        Notification n = sbn.getNotification();
        if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.when > 0 && !n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
            return running ? System.currentTimeMillis() - n.when : -1;
        String key = sbn.getKey() + "@" + sbn.getPostTime();
        long[] c = counted.get(key);
        if (c == null) {
            c = new long[]{-1};
            if (n.contentView != null) try {
                android.widget.Chronometer ch = Island.chronometer(n.contentView.apply(home, null));
                // Its base is elapsed time; what it showed when posted is now less the time since.
                if (ch != null) c[0] = Math.max(0, android.os.SystemClock.elapsedRealtime() - ch.getBase() - (System.currentTimeMillis() - sbn.getPostTime()));
            } catch (RuntimeException ignored) { /* a view this process cannot build: no time shown */ }
            if (counted.size() > 16) counted.clear();
            counted.put(key, c);
        }
        if (c[0] < 0) return -1;
        return c[0] + (running ? System.currentTimeMillis() - sbn.getPostTime() : 0);
    }

    /** The notification's button whose title holds one of the words, or null. */
    static Notification.Action action(StatusBarNotification sbn, String... words) {
        Notification.Action[] as = sbn.getNotification().actions;
        if (as != null) for (Notification.Action a : as) {
            String t = String.valueOf(a.title).toLowerCase(Locale.ROOT);
            // With several timers the Clock posts one summary whose action ("Réinit. minuteurs") resets them all: never ours.
            if (t.contains("minuteurs") || t.contains("timers")) continue;
            for (String w : words) if (t.contains(w)) return a;
        }
        return null;
    }
}
