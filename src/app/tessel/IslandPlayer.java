package app.tessel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The island's music: the media sessions, the small art and equalizer, and the open player with its scrubber. See
 * IslandBase.
 */
abstract class IslandPlayer extends IslandBase {
    ImageView artSmall;
    Equalizer eqSmall;
    MediaController media;
    ImageView bubbleArt;
    MediaSessionManager sessions;
    private CharSequence shownTitle;
    boolean leaving;
    // The player a long press opens away from the home (the activity card has it there): artwork, words, transport.
    LinearLayout playerView;
    private ImageView playerArt;
    private TextView playerTitle, playerArtist, playerApp;
    private Today.Icon playerPlay;
    private Scrubber scrubber;
    private TextView elapsed, remaining;
    final Runnable tick = new Runnable() { // the scrubber and times move while the player is open
        @Override public void run() {
            if (!expanded || !musicOpen) return;
            refreshTime();
            handler.postDelayed(this, 250);
        }
    };
    private int playerBodyH;
    boolean musicOpen;

    final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { update(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { update(); }
        @Override public void onSessionDestroyed() { pick(null); }
    };
    final MediaSessionManager.OnActiveSessionsChangedListener onSessions = this::pick;
    final Runnable recheck = this::update;

    ImageView art(Context c, int radiusDp) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(v, radiusDp, false);
        return v;
    }

    boolean playing() {
        PlaybackState s = media == null ? null : media.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    /** Compact: a window the size of the pill (touches around it reach the app). Open: the top of the screen. */
    /** The music in the compact pill (inPill), or in the bubble beside a timer: its artwork and equalizer. */
    void player(boolean on, boolean inPill) {
        MediaMetadata m = media.getMetadata();
        Bitmap art = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        // Tessel's music icon, not the cover: the kind in red, the dots in ink, whatever plays.
        android.graphics.drawable.Drawable pic = line("music", accentInk());
        if (inPill) artSmall.setImageDrawable(pic);
        else bubbleArt.setImageDrawable(pic);
        CharSequence t = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
        if (inPill && added && !expanded && !leaving && shownTitle != null && t != null && !t.toString().equals(shownTitle.toString())) {
            pill.setScaleX(1.08f); // new track: the island swells and settles
            pill.setScaleY(1.08f);
            pill.animate().scaleX(1f).scaleY(1f).setDuration(Ui.T_ISLAND).setInterpolator(JELLY);
        }
        shownTitle = t;
        if (inPill) { eqSmall.color = INK; eqSmall.setPlaying(on); }
    }

    static String clock(long ms) {
        long sec = ms / 1000, h = sec / 3600, m = sec / 60 % 60, ss = sec % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, ss)
                : String.format(java.util.Locale.ROOT, "%d:%02d", m, ss);
    }

    /** The open timer: the camera band (the Clock, its state), the time left in large orange digits, its buttons. */
    int playerH() { return cameraPad() + playerBodyH; }

    void buildPlayer(Context c) {
        playerView = new LinearLayout(c);
        playerView.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * dp);
        playerApp = band(c, DIM); // "Musique · Spotify", as the home's cards begin
        if (cameraPad() > 0) playerView.addView(cameraBand(c, pad, playerApp, band(c, DIM)), new LinearLayout.LayoutParams(-1, cameraPad()));
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, cameraPad() > 0 ? 0 : pad, pad, (int) (12 * dp));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        playerArt = art(c, 12);
        top.addView(playerArt, new LinearLayout.LayoutParams((int) (56 * dp), (int) (56 * dp)));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding((int) (16 * dp), 0, 0, 0);
        playerTitle = Ui.text(c, "", Ui.Style.HEADLINE, INK); // a card's title: 19 sp, 500
        playerTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19);
        playerTitle.setTypeface(Ui.face(500));
        playerTitle.setLetterSpacing(Ui.tracking(19));
        playerArtist = Ui.text(c, "", Ui.Style.SUBHEAD, DIM);
        for (TextView t : new TextView[]{playerTitle, playerArtist}) {
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(t);
        }
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(top);
        LinearLayout times = new LinearLayout(c);
        times.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = Ui.text(c, "", Ui.Style.CAPTION, DIM);
        remaining = Ui.text(c, "", Ui.Style.CAPTION, DIM);
        for (TextView t : new TextView[]{elapsed, remaining}) t.setFontFeatureSettings("tnum"); // digits don't jiggle
        scrubber = new Scrubber(c);
        elapsed.setGravity(Gravity.START);
        remaining.setGravity(Gravity.END);
        times.addView(elapsed, new LinearLayout.LayoutParams((int) (40 * dp), -2));
        times.addView(scrubber, new LinearLayout.LayoutParams(0, (int) (28 * dp), 1));
        times.addView(remaining, new LinearLayout.LayoutParams((int) (44 * dp), -2));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = (int) (12 * dp);
        body.addView(times, tp);
        LinearLayout controls = new LinearLayout(c);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        // Tessel's round buttons: previous and next on a plate, play the one red fill of the island.
        Today.Icon prev = round(c, "skip-prev", PLATE, INK), next = round(c, "skip-next", PLATE, INK);
        playerPlay = round(c, "pause", accentFill(), Tile.luminance(accentFill()) > 0.4 ? 0xFF111111 : Color.WHITE);
        prev.setContentDescription(L.t("Précédent"));
        next.setContentDescription(L.t("Suivant"));
        prev.setOnClickListener(v -> { if (media != null) media.getTransportControls().skipToPrevious(); });
        next.setOnClickListener(v -> { if (media != null) media.getTransportControls().skipToNext(); });
        playerPlay.setOnClickListener(v -> {
            if (media == null) return;
            Ui.buzz(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (playing()) media.getTransportControls().pause();
            else media.getTransportControls().play();
        });
        float[] sizes = {48, 56, 48}; // play the largest
        View[] row = {prev, playerPlay, next};
        controls.setGravity(Gravity.CENTER);
        for (int i = 0; i < row.length; i++) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams((int) (sizes[i] * dp), (int) (sizes[i] * dp));
            bl.setMarginStart(i == 0 ? 0 : (int) (24 * dp));
            controls.addView(row[i], bl);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = (int) (8 * dp);
        body.addView(controls, clp);
        playerView.addView(body, new LinearLayout.LayoutParams(-1, -2));
        playerView.setOnClickListener(v -> { openApp(); expand(false); });
        playerView.setAlpha(0f);
        playerView.setVisibility(View.INVISIBLE);
        body.measure(View.MeasureSpec.makeMeasureSpec(bigW(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        playerBodyH = body.getMeasuredHeight();
    }

    /** The open player shows what plays now. */
    void playerFill() {
        if (playerView == null || media == null) return;
        MediaMetadata m = media.getMetadata();
        Bitmap art = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        android.graphics.drawable.Drawable pic = null;
        if (art != null) pic = new android.graphics.drawable.BitmapDrawable(service.getResources(), art);
        else try { pic = service.getPackageManager().getApplicationIcon(media.getPackageName()); }
        catch (android.content.pm.PackageManager.NameNotFoundException ignored) { /* uninstalled meanwhile */ }
        playerArt.setImageDrawable(pic);
        playerTitle.setText(m == null ? "" : m.getText(MediaMetadata.METADATA_KEY_TITLE));
        playerArtist.setText(m == null ? "" : m.getText(MediaMetadata.METADATA_KEY_ARTIST));
        playerApp.setText(L.t("Musique · ") + appName(media.getPackageName()));
        boolean on = playing();
        playerPlay.name = on ? "pause" : "play";
        playerPlay.invalidate();
        playerPlay.setContentDescription(on ? L.t("Pause") : L.t("Lire"));
        refreshTime();
    }

    private long duration() {
        MediaMetadata m = media == null ? null : media.getMetadata();
        return m == null ? 0 : Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }

    /** Where playback is now: the last reported position, moved on by the time since while playing. */
    private long position() {
        PlaybackState st = media == null ? null : media.getPlaybackState();
        if (st == null) return 0;
        long p = st.getPosition();
        if (st.getState() == PlaybackState.STATE_PLAYING) {
            p += (long) ((android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        long d = duration();
        return Math.max(0, d > 0 ? Math.min(p, d) : p);
    }

    private void refreshTime() {
        if (scrubber == null) return;
        long d = duration(), p = scrubber.dragging ? (long) (scrubber.value * d) : position();
        if (!scrubber.dragging) scrubber.setValue(d > 0 ? p / (float) d : 0);
        scrubber.setEnabled(d > 0);
        elapsed.setText(d > 0 ? clock(p) : "");
        remaining.setText(d > 0 ? "\u2212" + clock(d - p) : "");
    }

    /** iOS scrubber: a thin grey capsule filled in white-grey; it thickens under the finger, and seeks on release. */
    private final class Scrubber extends View {
        float value;
        boolean dragging;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Scrubber(Context c) {
            super(c);
            setPadding((int) (10 * dp), 0, (int) (10 * dp), 0);
        }

        void setValue(float v) {
            value = Math.max(0, Math.min(1, v));
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float h = (dragging ? 8 : 4) * dp, cy = getHeight() / 2f; // the home card's seek bar: thin, red as it plays
            float l = getPaddingLeft(), w = getWidth() - getPaddingLeft() - getPaddingRight();
            r.set(l, cy - h / 2, l + w, cy + h / 2);
            paint.setColor(PLATE);
            c.drawRoundRect(r, h / 2, h / 2, paint);
            c.save();
            c.clipRect(l, 0, l + w * value, getHeight());
            paint.setColor(accentInk());
            c.drawRoundRect(r, h / 2, h / 2, paint);
            c.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false;
            float w = getWidth() - getPaddingLeft() - getPaddingRight();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true); // not a swipe-up close
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    setValue((e.getX() - getPaddingLeft()) / w);
                    refreshTime();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (media != null) media.getTransportControls().seekTo((long) (value * duration()));
                    // fall through
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    return true;
            }
            return true;
        }
    }

    static final class Equalizer extends View {
        int color = Color.WHITE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean playing;
        private final long start = System.currentTimeMillis();

        Equalizer(Context c) {
            super(c);
        }

        void setPlaying(boolean on) {
            playing = on;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            paint.setColor(color);
            // Four columns of dots, as Nothing's dot matrix: each lights from the middle out to its level.
            float w = getWidth(), h = getHeight(), dot = w / 7f, step = dot * 1.45f;
            int rows = Math.max(1, (int) ((h + step - dot) / step));
            double t = (System.currentTimeMillis() - start) / 1000.0;
            double[] speed = {5.1, 7.3, 4.2, 6.4}, phase = {0, 1.3, 2.1, 0.7};
            for (int i = 0; i < 4; i++) {
                float level = playing ? (float) (0.3 + 0.7 * Math.abs(Math.sin(t * speed[i] / 2 + phase[i]))) : 0f;
                int lit = Math.max(1, Math.round(level * rows));
                if (lit % 2 != rows % 2) lit = Math.min(rows, lit + 1); // symmetric about the middle row
                float x = i * dot * 2 + dot / 2, top = (h - (lit - 1) * step) / 2;
                for (int k = 0; k < lit; k++) c.drawCircle(x, top + k * step, dot / 2, paint);
            }
            if (!playing || getAlpha() == 0 || !isShown()) return;
            // Screen off or dozing (music still playing): no frames, just a look each second for the screen to wake.
            if (!getContext().getSystemService(android.os.PowerManager.class).isInteractive()) { postDelayed(wake, 1000); return; }
            postInvalidateDelayed(33); // about 30 frames a second: enough for four bars, a quarter of the screen's 120 Hz
        }

        private final Runnable wake = this::invalidate;
    }
}
