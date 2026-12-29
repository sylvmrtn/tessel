package app.tessel;

import android.graphics.Bitmap;
import android.graphics.Outline;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * The activity card's music: the media session, the player, its scrubber and the full player. See ActivitiesBase.
 */
abstract class ActivitiesMusic extends ActivitiesBase {
    ActivitiesMusic(Home h) { super(h); }

    MediaSessionManager sessions;
    MediaController media;
    android.view.VelocityTracker velocity;
    /** The setting behind opened, which only music follows. */
    boolean fullPlayer;
    /** The free height above the card (px, Home.fitRoom): what it may grow into without a touch and hold. */
    /** Folded with its second row (the seek bar, the named timer buttons): music and timers; a call stays one row. */
    boolean fuller;
    /** Folded, music and timers are this tall, whichever comes in front: the card does not jump from one to the next. */
    static final int FULLER_DP = 124;
    Scrub scrub;
    private TextView elapsed, remaining;
    long pausedPost, pausedLeft;
    /** The seek bar has the finger: the home must not take it for a swipe to the hub or the drawer. */
    boolean scrubbing;

    final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { refresh(); }
        @Override public void onMetadataChanged(MediaMetadata m) { refresh(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };
    final MediaSessionManager.OnActiveSessionsChangedListener onSessions = this::pick;

    /** A time that moves each second: a call, a timer, a stopwatch, a recording, music's seek bar. */
    boolean ticks() {
        return front != null && (CALL.equals(front) || TIMER.equals(front) || WATCH.equals(front) || REC.equals(front)
                || MUSIC.equals(front) && media != null && media.getPlaybackState() != null
                        && media.getPlaybackState().getState() == PlaybackState.STATE_PLAYING); // paused: the bar stands still
    }

    /** Music that plays, or paused but still there (its app keeps the session). */
    boolean musicOn() {
        if (media == null || media.getMetadata() == null) return false;
        PlaybackState s = media.getPlaybackState();
        if (s == null) return false;
        if (s.getState() == PlaybackState.STATE_PAUSED) {
            // Closed from the recents, a player often keeps its paused session alive: after a minute still, the card lets it go.
            long left = PAUSED_FOR - (android.os.SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime());
            handler.removeCallbacks(pausedOut);
            if (left <= 0) return false;
            handler.postDelayed(pausedOut, left + 500);
            return true;
        }
        return s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING;
    }

    private static final long PAUSED_FOR = 60_000;
    private final Runnable pausedOut = this::refresh;

    void drawMusic(boolean all) {
        MediaMetadata m = media.getMetadata();
        PlaybackState s = media.getPlaybackState();
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        long dur = m == null ? 0 : Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
        long pos = s == null ? 0 : s.getPosition() + (playing ? (long) ((android.os.SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed()) : 0);
        if (dur > 0) pos = Math.max(0, Math.min(pos, dur));
        float at = dur > 0 ? pos / (float) dur : 0;
        progress.setVisibility(GONE); // the seek bar under the controls says it
        progress.setScaleX(at);
        if (scrub != null && !scrub.held) {
            scrub.value = at;
            scrub.invalidate();
            elapsed.setText(dur > 0 ? Island.clock(pos) : "");
            remaining.setText(dur > 0 ? "\u2212" + Island.clock(dur - pos) : "");
        }
        if (!all) return;
        Bitmap art = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        tint = art != null && "art".equals(prefs.getString("act_color", "accent")) ? Island.vivid(art) : Tile.accentInk;
        progress.setBackgroundColor(tint);
        ImageView a = new ImageView(getContext());
        a.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (art != null) a.setImageBitmap(art);
        else try { a.setImageDrawable(home.getPackageManager().getApplicationIcon(media.getPackageName())); }
        catch (android.content.pm.PackageManager.NameNotFoundException ignored) { /* uninstalled meanwhile */ }
        a.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(opened ? 12 : 10)); }
        });
        a.setClipToOutline(true);
        a.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        lead(a, opened ? 58 : 46);
        CharSequence title = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
        CharSequence artist = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_ARTIST);
        scroll = playing; // paused, the title stays still: a marquee redraws the screen at every frame
        words(title, artist);
        scroll = false;
        MediaController.TransportControls t = media.getTransportControls();
        Runnable playPause = () -> { if (playing) t.pause(); else t.play(); };
        frame.setContentDescription(L.t("Musique, ") + (title == null ? "" : title) + (TextUtils.isEmpty(artist) ? "" : ", " + artist));
        if (!opened) {
            button("skip-prev", L.t("Précédent"), 0, t::skipToPrevious);
            button(playing ? "pause" : "play", playing ? L.t("Pause") : L.t("Lire"), 0, playPause);
            button("skip-next", L.t("Suivant"), 0, t::skipToNext);
            if (!fuller) return;
        }
        // Opened, or room enough: a seek bar with its times, then the player's own like, previous, play, next and the audio output.
        LinearLayout times = new LinearLayout(getContext());
        times.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = text("", 11.5f, Tile.dim);
        remaining = text("", 11.5f, Tile.dim);
        for (TextView x : new TextView[]{elapsed, remaining}) x.setFontFeatureSettings("tnum");
        remaining.setGravity(Gravity.END);
        scrub = new Scrub(dur);
        times.addView(elapsed, new LinearLayout.LayoutParams(px(44), LayoutParams.WRAP_CONTENT));
        times.addView(scrub, new LinearLayout.LayoutParams(0, px(32), 1));
        times.addView(remaining, new LinearLayout.LayoutParams(px(48), LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tl.topMargin = px(10);
        card.addView(times, tl);
        if (!opened) { draw(false); return; } // with room only: the seek bar under the controls
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER);
        into = row;
        PlaybackState.CustomAction like = custom(s, "j’aime", "j'aime", "favori", "like", "love");
        if (like != null) button("star", like.getName().toString(), liked(like) ? tint : 0,
                () -> t.sendCustomAction(like, like.getExtras()));
        button("skip-prev", L.t("Précédent"), 0, t::skipToPrevious);
        button(playing ? "pause" : "play", playing ? L.t("Pause") : L.t("Lire"), tint, playPause);
        button("skip-next", L.t("Suivant"), 0, t::skipToNext);
        button("speaker", L.t("Sortie audio"), 0, this::output);
        card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        draw(false); // the seek bar and times, now
    }

    /** The player's own action whose name holds one of the words (its like), or null. */
    private static PlaybackState.CustomAction custom(PlaybackState s, String... words) {
        if (s != null) for (PlaybackState.CustomAction a : s.getCustomActions()) {
            String n = String.valueOf(a.getName()).toLowerCase(Locale.ROOT);
            for (String w : words) if (n.contains(w)) return a;
        }
        return null;
    }

    /** A like already given: its action now takes it back. */
    private static boolean liked(PlaybackState.CustomAction a) {
        String n = String.valueOf(a.getName()).toLowerCase(Locale.ROOT);
        return n.contains("retirer") || n.contains("remove") || n.contains("unlike") || n.contains("ne plus");
    }

    /** Android's own picker (the phone, a headset, a speaker) for the playing app. */
    private void output() {
        home.sendBroadcast(new android.content.Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                .setPackage("com.android.systemui").putExtra("package_name", media.getPackageName()));
    }
    static String playing;

    /** The seek bar: a thin line in the card's colour, thicker under the finger; it seeks when let go. */
    private final class Scrub extends View {
        final long dur;
        float value;
        boolean held;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Scrub(long dur) {
            super(ActivitiesMusic.this.getContext());
            this.dur = dur;
            setContentDescription(L.t("Position dans le morceau"));
            setImportantForAccessibility(dur > 0 ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
            Ui.action(this, L.t("Avancer de 15 secondes"), () -> by(15000)); // TalkBack cannot drag it
            Ui.action(this, L.t("Reculer de 15 secondes"), () -> by(-15000));
        }

        private void by(long ms) {
            if (media == null || dur <= 0) return;
            long to = Math.max(0, Math.min(dur, (long) (value * dur) + ms));
            media.getTransportControls().seekTo(to);
            value = to / (float) dur;
            invalidate();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float h = px(held ? 8 : 4), y = getHeight() / 2f, l = px(6), r = getWidth() - px(6);
            p.setColor(Tile.line);
            c.drawRoundRect(l, y - h / 2, r, y + h / 2, h / 2, h / 2, p);
            p.setColor(tint);
            c.drawRoundRect(l, y - h / 2, l + (r - l) * value, y + h / 2, h / 2, h / 2, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (dur <= 0) return false;
            value = Math.max(0, Math.min(1, (e.getX() - px(6)) / (getWidth() - px(12))));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: held = scrubbing = true; getParent().requestDisallowInterceptTouchEvent(true); break;
                case MotionEvent.ACTION_UP: if (media != null) media.getTransportControls().seekTo((long) (value * dur)); // fall through
                case MotionEvent.ACTION_CANCEL: held = scrubbing = false; break;
            }
            elapsed.setText(Island.clock((long) (value * dur)));
            remaining.setText("\u2212" + Island.clock((long) ((1 - value) * dur)));
            invalidate();
            return true;
        }
    }

    void track(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (velocity != null) velocity.recycle();
            velocity = android.view.VelocityTracker.obtain();
        }
        if (velocity != null) velocity.addMovement(e);
    }
}
