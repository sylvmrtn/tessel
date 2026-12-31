package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Tessel's volume, from Opale's: a slim capsule by the volume keys in place of Android's panel, filled to the level,
 * that widens under the finger to slide the volume. Tessel's colours, no glass. Calls keep Android's panel.
 * Pref "volume_hud" (on by default).
 */
final class Volume {
    private static final long HIDE_AFTER = 1500;
    /** Centre of the Pixel 10a's volume keys, as a fraction of the screen height (right edge). */
    private static final float KEYS_AT = 0.36f;

    private final AccessibilityService service;
    private AudioManager audio;
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private Hud hud;
    private int stream = AudioManager.STREAM_MUSIC;
    private boolean shown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::hide;

    Volume(AccessibilityService service) {
        this.service = service;
    }

    static boolean enabled(Context c) {
        return c.getSharedPreferences("tessel", 0).getBoolean("volume_hud", true);
    }

    @SuppressLint("ClickableViewAccessibility")
    void start() {
        audio = service.getSystemService(AudioManager.class);
        wm = service.getSystemService(WindowManager.class);
        float dp = service.getResources().getDisplayMetrics().density;
        hud = new Hud(service);
        hud.setOnTouchListener((v, e) -> onTouch(e));
        hud.setVisibility(View.GONE);
        lp = new WindowManager.LayoutParams((int) (Hud.WINDOW_W * dp), (int) (Hud.WINDOW_H * dp),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.setFitInsetsTypes(0);
        lp.gravity = Gravity.END | Gravity.TOP;
        place();
        wm.addView(hud, lp);
        service.getContentResolver().registerContentObserver(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, newImage);
    }

    /** From IslandService.onKeyEvent: true when Tessel took the key. */
    boolean onKeyEvent(KeyEvent e) {
        if (hud == null || !enabled(service)) return false;
        int key = e.getKeyCode();
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        int mode = audio.getMode();
        if (mode == AudioManager.MODE_RINGTONE) return false; // ringing: Android's keys silence the ring
        boolean call = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        // Vibrate or silent stays as set: then the keys move media, not the ring. In a call: the voice.
        boolean ringerOn = audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
        stream = call ? AudioManager.STREAM_VOICE_CALL
                : audio.isMusicActive() || !ringerOn ? AudioManager.STREAM_MUSIC : AudioManager.STREAM_RING;
        int dir = key == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
        if (handler.hasCallbacks(lowerLater)) { // pressed again while waiting: no screenshot, both steps now
            if (e.getRepeatCount() > 0) return true;
            handler.removeCallbacks(lowerLater);
            lowerLater.run();
            adjust(dir);
            return true;
        }
        if (dir == AudioManager.ADJUST_LOWER && e.getRepeatCount() == 0 && !shown) {
            // Power + volume down is the screenshot: wait as Android does, so the capsule stays out of it.
            handler.postDelayed(lowerLater, CHORD_WAIT);
            return true;
        }
        return adjust(dir);
    }

    private boolean adjust(int dir) {
        try {
            audio.adjustStreamVolume(stream, dir, 0);
        } catch (SecurityException ex) {
            return false; // Do Not Disturb needs a permission Tessel lacks: Android does it
        }
        show();
        return true;
    }

    private static final long CHORD_WAIT = 250, SHOT_WINDOW = 700;
    private long shotAt = -SHOT_WINDOW, loweredAt = -SHOT_WINDOW;
    private final Runnable lowerLater = () -> {
        if (SystemClock.uptimeMillis() - shotAt < SHOT_WINDOW) return; // it was a screenshot
        if (adjust(AudioManager.ADJUST_LOWER)) loweredAt = SystemClock.uptimeMillis();
    };
    /** A screenshot being saved: a volume step taken just before was the chord's, so it is undone. */
    private final android.database.ContentObserver newImage = new android.database.ContentObserver(handler) {
        @Override public void onChange(boolean self) {
            long now = SystemClock.uptimeMillis();
            shotAt = now;
            handler.removeCallbacks(lowerLater);
            if (shown && now - loweredAt < SHOT_WINDOW) {
                loweredAt = -SHOT_WINDOW;
                try {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0);
                } catch (SecurityException ignored) {
                }
                handler.removeCallbacks(hide);
                hide();
            }
        }
    };

    private boolean onTouch(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (action == MotionEvent.ACTION_DOWN) hud.expand(true);
            int min = audio.getStreamMinVolume(stream), max = audio.getStreamMaxVolume(stream);
            int target = min + Math.round(hud.levelAt(e.getY()) * (max - min));
            if (target != audio.getStreamVolume(stream)) {
                Ui.buzz(hud, target == min || target == max ? android.view.HapticFeedbackConstants.SEGMENT_TICK
                        : android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK); // a notch per step, as the tools' sliders
                try {
                    audio.setStreamVolume(stream, target, 0);
                } catch (SecurityException ignored) {
                }
            }
            refresh();
            handler.removeCallbacks(hide);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handler.postDelayed(hide, HIDE_AFTER);
        }
        return true;
    }

    private void refresh() {
        hud.icon = stream == AudioManager.STREAM_VOICE_CALL ? "phone" : stream == AudioManager.STREAM_MUSIC ? "speaker" : "bell";
        int min = audio.getStreamMinVolume(stream), max = audio.getStreamMaxVolume(stream);
        hud.value = max == min ? 0f : (audio.getStreamVolume(stream) - min) / (float) (max - min);
        hud.setContentDescription(L.t("Volume ") + Math.round(hud.value * 100) + " %");
        hud.invalidate();
    }

    private void show() {
        refresh();
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, HIDE_AFTER);
        if (shown) return;
        shown = true;
        place();
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        wm.updateViewLayout(hud, lp);
        hud.animate().cancel();
        hud.expand = 0f;
        hud.setVisibility(View.VISIBLE);
        hud.setAlpha(0f);
        hud.setTranslationX(hud.slide());
        hud.animate().alpha(1f).translationX(0).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
    }

    /**
     * Where the capsule stands, read again at each showing (the phone may have turned): beside the keys in portrait;
     * in landscape, as Android's own, centred on the right edge, clear of the navigation bar and the camera's cutout.
     */
    private void place() {
        WindowMetrics m = wm.getCurrentWindowMetrics();
        android.graphics.Rect b = m.getBounds();
        android.graphics.Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
        float dp = service.getResources().getDisplayMetrics().density;
        boolean wide = b.width() > b.height();
        lp.x = in.right;
        lp.y = (int) ((wide ? b.height() * 0.5f : b.height() * KEYS_AT) - Hud.WINDOW_H * dp / 2);
    }

    private void hide() {
        if (!shown) return;
        shown = false;
        hud.expand(false);
        hud.animate().alpha(0f).translationX(hud.slide()).setDuration(Ui.T_CLOSE).setInterpolator(Ui.SPRING).withEndAction(() -> {
                    if (shown) return;
                    hud.setVisibility(View.GONE);
                    lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    wm.updateViewLayout(hud, lp);
                }).start();
    }

    void stop() {
        handler.removeCallbacks(hide);
        handler.removeCallbacks(lowerLater);
        service.getContentResolver().unregisterContentObserver(newImage);
        if (hud != null && hud.isAttachedToWindow()) wm.removeView(hud);
        hud = null;
    }

    /** The capsule: slim at rest, wide while touched; Tessel's tile with a hairline, filled in ink to the level. */
    private static final class Hud extends View {
        static final int WINDOW_W = 76, WINDOW_H = 196;
        private static final float EDGE = 10, SLIM = 12, WIDE = 48, BAR_H = 180;

        String icon = "speaker";
        float value, expand;
        private final float dp;
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                rim = new Paint(Paint.ANTI_ALIAS_FLAG), glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private final Path clip = new Path();
        private ValueAnimator anim;

        Hud(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1, dp));
            glyph.setStyle(Paint.Style.STROKE);
            glyph.setStrokeWidth(1.8f * dp);
            glyph.setStrokeCap(Paint.Cap.ROUND);
            glyph.setStrokeJoin(Paint.Join.ROUND);
        }

        float slide() { return (EDGE + WIDE) * dp; }

        void expand(boolean on) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(expand, on ? 1f : 0f);
            anim.setDuration(on ? Ui.T_OPEN : Ui.T_CLOSE);
            anim.setInterpolator(Ui.SPRING);
            anim.addUpdateListener(a -> { expand = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        /** 0..1 for a finger at y: the whole capsule is the track. */
        float levelAt(float y) { return Math.max(0f, Math.min(1f, (bar.bottom - y) / bar.height())); }

        @Override protected void onDraw(Canvas c) {
            float w = (SLIM + (WIDE - SLIM) * expand) * dp, edge = EDGE * dp, top = (getHeight() - BAR_H * dp) / 2;
            bar.set(getWidth() - edge - w, top, getWidth() - edge, top + BAR_H * dp);
            float rad = w / 2;
            back.setColor(Tile.tile);
            fill.setColor(Tile.ink);
            rim.setColor(Tile.line);
            c.drawRoundRect(bar, rad, rad, back);
            clip.reset();
            clip.addRoundRect(bar, rad, rad, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawRect(bar.left, bar.bottom - bar.height() * value, bar.right, bar.bottom, fill);
            c.restore();
            c.drawRoundRect(bar, rad, rad, rim);
            if (expand > 0.3f) { // the icon fits once the capsule widens; dark on the fill, light above it
                float cy = bar.bottom - WIDE * dp / 2;
                int ink = cy > bar.bottom - bar.height() * value ? Tile.bg : Tile.ink;
                glyph.setColor((ink & 0xFFFFFF) | ((int) (255 * Math.min(1f, (expand - 0.3f) / 0.5f)) << 24));
                Icons.draw(c, icon, bar.centerX(), cy, WIDE * dp * 0.42f, glyph);
            }
        }
    }
}
