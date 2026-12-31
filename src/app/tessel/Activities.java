package app.tessel;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is going on (a call, a timer, music), as one card just above the bar, within the thumb's reach: a stack, as
 * iOS's widgets, a swipe up or down shows the next one, dots on its right edge tell how many there are.
 */
final class Activities extends ActivitiesStack {    /** Hidden while the drawer, the hub, a page or the search covers the home. */
    private boolean covered;

    Activities(Home h) {
        super(h);
        home = h;
        prefs = h.getSharedPreferences("tessel", 0);
        dp = h.getResources().getDisplayMetrics().density;
        frame = new FrameLayout(h);
        frame.setBackground(Tile.surface(px(24))); // as every surface floating over the home: the dock, the sheets
        card = new LinearLayout(h);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(px(HEIGHT_DP)); // a large font makes it taller rather than cut
        card.setPadding(px(12), px(8), px(10), px(8));
        frame.addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        progress = new View(h);
        progress.setBackgroundColor(Tile.accentInk);
        progress.setPivotX(0);
        LayoutParams pl = new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(2, px(2)), Gravity.BOTTOM);
        pl.setMargins(px(22), 0, px(22), px(5));
        frame.addView(progress, pl);
        dots = new LinearLayout(h);
        dots.setOrientation(LinearLayout.VERTICAL);
        dots.setGravity(Gravity.CENTER);
        LayoutParams dl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.END);
        dl.rightMargin = px(10);
        frame.addView(dots, dl);
        addView(frame, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        frame.setOnClickListener(v -> open());
        fullPlayer = prefs.getBoolean("act_open", false);
        Ui.action(frame, L.t("Activité suivante"), () -> step(1)); // on what TalkBack focuses: the card itself
        Ui.action(frame, L.t("Activité précédente"), () -> step(-1));
        setVisibility(GONE);
    }

    void start() {
        sessions = getContext().getSystemService(MediaSessionManager.class);
        try {
            ComponentName me = new ComponentName(getContext(), Badges.class);
            sessions.addOnActiveSessionsChangedListener(onSessions, me, handler);
            pick(sessions.getActiveSessions(me));
        } catch (SecurityException e) {
            refresh(); // no notification access: calls and timers only, once it is given
        }
    }

    void stop() {
        if (sessions != null) sessions.removeOnActiveSessionsChangedListener(onSessions);
        if (media != null) media.unregisterCallback(cb);
        handler.removeCallbacks(tick);
    }

    /** As the island: the player that plays, else the first one Android lists. */
    void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) for (MediaController m : list) {
            PlaybackState s = m.getPlaybackState();
            if (best == null || s != null && s.getState() == PlaybackState.STATE_PLAYING) best = m;
        }
        if (media != best) {
            if (media != null) media.unregisterCallback(cb);
            if (best != null) best.registerCallback(cb, handler);
        }
        media = best;
        refresh();
    }

    /** Home stopped or started: the second's tick stops with it, and picks up again where things are. */
    /** The home's card can be seen: Tessel in front, nothing over it (hub, search, a page). The island stands aside then. */
    static volatile boolean visible;

    private void seen() {
        boolean now = !paused && !covered;
        if (visible == now) return;
        visible = now;
        Island.cardChanged();
    }

    void setPaused(boolean on) {
        paused = on;
        seen();
        if (on) handler.removeCallbacks(tick);
        else refresh();
    }

    void setCovered(boolean on) {
        if (covered == on) return;
        covered = on;
        seen();
        refresh();
    }

    /** Reads what is going on, puts the most pressing new one in front, and shows the card or hides it. */
    void refresh() {
        call = timer = alarm = watch = rec = nav = tv = null;
        msgs.clear();
        List<StatusBarNotification> unread = new ArrayList<>();
        StatusBarNotification[] all = Badges.active();
        java.util.Set<String> seen = Hub.seen(home);
        if (all != null) for (StatusBarNotification sbn : all) {
            Notification n = sbn.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue; // the Clock's group summary has no buttons
            if (sbn.getPackageName().equals(home.getPackageName())) continue;
            boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            String pkg = sbn.getPackageName(), says = (n.extras.getCharSequence(Notification.EXTRA_TITLE) + " "
                    + n.extras.getCharSequence(Notification.EXTRA_TEXT)).toLowerCase(Locale.ROOT);
            if (call == null && (n.extras.getInt("android.callType", 0) == 2 || n.extras.getInt("android.callType", 0) == 1)) call = sbn; // ringing (1), answered or outgoing (2)
            else if (alarm == null && (Island.alarmRings(n) || String.valueOf(n.getChannelId()).toLowerCase(Locale.ROOT).contains("snooz"))) alarm = sbn; // ringing, or snoozed: Stop still at hand
            else if (timer == null && (Island.countdownEnd(home, sbn) != 0 || Island.rings(home, sbn))) timer = sbn;
            else if (watch == null && pkg.contains("clock") && (String.valueOf(n.getChannelId()).toLowerCase(Locale.ROOT).contains("stopwatch")
                    || action(sbn, "tour", "lap", "intervalle") != null)) watch = sbn;
            else if (nav == null && ongoing && (Notification.CATEGORY_NAVIGATION.equals(n.category) || NAV_APPS.contains(pkg))) nav = sbn;
            else if (tv == null && TV_APPS.contains(pkg) && n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) tv = sbn;
            else if (rec == null && ongoing && !pkg.contains("camera") && !Notification.CATEGORY_TRANSPORT.equals(n.category)
                    && (says.contains("enregistr") || says.contains("record"))
                    && (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || n.contentView != null)) rec = sbn; // a time that counts: not a backup "saving"
            else if (!ongoing && (Notification.CATEGORY_MESSAGE.equals(n.category) || n.extras.containsKey(Notification.EXTRA_MESSAGES))
                    && !seen.contains(sbn.getKey()) && !Hub.going(sbn.getKey()) && !Badges.fromMe(n)) unread.add(sbn); // read in the hub, with ✓, or answered: gone from the card
        }
        unread.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        for (StatusBarNotification m : unread) if (msgs.size() < 3) msgs.put(m.getKey(), m);
        if (stopping && timer != null) {
            Notification.Action reset = action(timer, "réinitialiser", "reset", "supprimer"); // fr: matched
            if (reset != null) { stopping = false; send(reset.actionIntent); }
        } else if (timer == null) stopping = false;
        List<String> now = new ArrayList<>();
        if (Setup.on(prefs, "show_activities")) for (String k : ORDER) {
            if (!Setup.on(prefs, "act_" + k)) continue;
            if (k.equals(MSG)) { for (String key : msgs.keySet()) now.add(MSG + ":" + key); continue; }
            if (k.equals(MUSIC) ? musicOn() : sbnOf(k) != null) now.add(k);
        }
        // Writing a reply: the card stays as it is under the field, whatever else comes or goes.
        if (replying != null && now.contains(MSG + ":" + replying) && (MSG + ":" + replying).equals(front)) { shown = now; return; }
        replying = null;
        for (String k : now) if (!shown.contains(k)) { front = k; break; } // new: to the front (they come in ORDER)
        if (!now.contains(front)) front = now.isEmpty() ? null : now.get(0);
        boolean had = !shown.isEmpty();
        shown = now;
        boolean on = front != null && !covered, rebuilt = false;
        if (on) {
            // Rebuilt only when what it shows changed: another app's notification (a download's progress) leaves it be.
            if (!signature().equals(drawn) || getVisibility() != VISIBLE) { draw(true); rebuilt = true; Health.cardBuilds++; }
            else Health.cardSkips++;
            if (!paused) handler.post(tick);
        }
        show(on);
        // The home makes room for the card, or takes it back; rebuilt, it may be taller (another app, a line more under its title).
        if (had != (front != null)) home.activitiesChanged();
        else if (rebuilt) home.activitiesRedrawn();
    }

    /** Comes up from the bar, or goes down into it, fading: on a page change, or when its last activity ends. */
    private void show(boolean on) {
        boolean visible = getVisibility() == VISIBLE && getTag() == null;
        if (on == visible) return;
        animate().cancel();
        if (on) {
            setTag(null);
            setTransitionAlpha(1f); frame.setTransitionAlpha(1f); card.setTransitionAlpha(1f); // a transition cut short leaves these below 1
            if (getVisibility() != VISIBLE) { setAlpha(0f); setTranslationY(px(16)); setScaleX(0.97f); setScaleY(0.97f); }
            setVisibility(VISIBLE);
            animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
        } else {
            setTag("leaving");
            animate().alpha(0f).translationY(px(12)).scaleX(0.97f).scaleY(0.97f).setDuration(Ui.T_CLOSE).setInterpolator(Ui.SPRING)
                    .withEndAction(() -> { setVisibility(GONE); setTag(null); }).start();
        }
    }

    /** Réglages › Lecteur complet: music shows its whole player; the other windows keep their fixed size. */
    void setOpened(boolean on) { home.activitiesResized(() -> { fullPlayer = on; if (front != null) draw(true); }); }

    /** What the card shows, as one string: the same one is not rebuilt (its marquee and seek bar keep their place). */
    private String signature() {
        StringBuilder b = new StringBuilder().append(front).append('|').append(fullPlayer).append('|').append(replying).append('|')
                .append(stopping).append('|').append(shown);
        b.append('|').append(prefs.getString("act_color", "")).append(prefs.getBoolean("act_msg_hide", false)).append(Setup.on(prefs, "act_marquee"));
        StatusBarNotification s = sbnOf(front);
        if (s != null) b.append('|').append(s.getKey()).append('@').append(s.getPostTime());
        else if (media != null) {
            MediaMetadata m = media.getMetadata();
            PlaybackState p = media.getPlaybackState();
            if (m != null) b.append('|').append(m.getText(MediaMetadata.METADATA_KEY_TITLE)).append('|').append(m.getText(MediaMetadata.METADATA_KEY_ARTIST))
                    .append('|').append(m.getLong(MediaMetadata.METADATA_KEY_DURATION));
            if (p != null) { b.append('|').append(p.getState()); for (PlaybackState.CustomAction a : p.getCustomActions()) b.append('|').append(a.getName()); }
        }
        return b.toString();
    }

    /** Builds the card for the front activity (all), or only moves its time and progress (each second). */
    void draw(boolean all) {
        if (front == null) return;
        if (all) {
            opened = fullPlayer && MUSIC.equals(front);
            drawn = signature();
            card.removeAllViews();
            // A second row under it: music's seek bar, a message's reply field; the others keep one row, icons beside.
            fuller = !opened && (MUSIC.equals(front) || front.equals(MSG + ":" + replying)); // the reply field below
            card.setMinimumHeight(px(!opened ? FULLER_DP : HEIGHT_DP)); // a call too: every window the same height
            boolean rows = opened || fuller;
            card.setOrientation(rows ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            card.setPadding(px(12), px(opened ? 12 : 8), px(shown.size() > 1 ? 26 : 10), px(opened ? 12 : rows ? 10 : 8)); // room for the dots
            into = card;
            if (rows) { into = new LinearLayout(getContext()); into.setGravity(Gravity.CENTER_VERTICAL); card.addView(into); }
            big = null;
            scrub = null;
            dots.removeAllViews();
            if (shown.size() > 1) for (String k : shown) {
                View d = new View(getContext());
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(k.equals(front) ? Tile.ink : Tile.dim);
                d.setBackground(g);
                d.setAlpha(k.equals(front) ? 1f : 0.5f);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(5), px(5));
                l.setMargins(0, px(2), 0, px(2));
                dots.addView(d, l);
            }
        }
        if (CALL.equals(front)) drawCall(all);
        else if (TIMER.equals(front)) drawTimer(all);
        else if (ALARM.equals(front)) drawAlarm(all);
        else if (WATCH.equals(front) || REC.equals(front)) drawCounter(all);
        else if (NAV.equals(front)) drawNav(all);
        else if (TV.equals(front)) drawTv(all);
        else if (front.startsWith(MSG + ":")) drawMsg(all);
        else drawMusic(all);
        if (all && shown.size() > 1) // the dots, said: where this one is in the stack
            frame.setContentDescription(frame.getContentDescription() + ", " + (shown.indexOf(front) + 1) + L.t(" sur ") + shown.size());
    }
}
