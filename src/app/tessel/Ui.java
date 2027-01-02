package app.tessel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Opale's design kit, the part the island needs (springs, type, squircles, glyphs); the rules are in accueil/DESIGN.md. */
final class Ui {
    private Ui() {}

    // ---------- Color (DESIGN.md §2, dark appearance) ----------
    static final int LABEL = Color.WHITE;
    static final int FILL = Color.argb(61, 118, 118, 128);

    // ---------- Shape (DESIGN.md §4), in dp ----------
    static final int R_MENU = 16, R_WIDGET = 24, R_DOCK = 44, R_SHEET = 38;

    // ---------- Motion (DESIGN.md §7b) ----------
    // One table for all of Tessel. Two curves: SPRING moves everything (panels, sheets, pages, cards: decelerates both
    // in and out, no bounce, no speeding into the edge); JELLY is the island's only, which lives and bounces.
    // A gesture's release goes on at the finger's speed with settle() instead of a fixed duration.
    static final Interpolator SPRING = new Spring(1f), JELLY = new Spring(0.72f);
    static final int T_TOUCH = 100, T_FADE = 200, T_CLOSE = 220, T_OPEN = 280, T_ISLAND = 420;
    /** Between two blocks that rise one after the other (the settings' pages, the first home). */
    static final int T_STAGGER = 32;
    /** How quick a panel's spring is (SwiftUI's response, seconds): released, it settles in about this time. */
    static final float RESPONSE = 0.32f;
    /** A gesture commits past this share of its travel, or when flicked faster than FLICK_DP dp/s its way. */
    static final float COMMIT = 0.3f;
    static final int FLICK_DP = 400;

    private static final java.util.WeakHashMap<View, android.animation.ValueAnimator> springs = new java.util.WeakHashMap<>();

    /** A finger flick, in px/s, as fast as a commit needs. */
    static float flick(View v) { return FLICK_DP * v.getResources().getDisplayMetrics().density; }

    /** Android's touch slop: how far a finger moves before a touch becomes a gesture. */
    static int slop(View v) { return android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop(); }

    /**
     * Moves v's translation (X, or Y when vertical) to `to` on a spring that starts at the finger's velocity (px/s),
     * kept between where it is and where it goes so it never overshoots the edge. Cancels anything moving v first.
     */
    static void settle(View v, boolean vertical, float to, float velocity, Runnable end) {
        stop(v);
        float from = vertical ? v.getTranslationY() : v.getTranslationX();
        float lo = Math.min(from, to), hi = Math.max(from, to);
        springs.put(v, spring(from, to, velocity, RESPONSE, 1f, x -> {
            float c = Math.max(lo, Math.min(hi, x));
            if (vertical) v.setTranslationY(c); else v.setTranslationX(c);
        }, () -> { springs.remove(v); if (end != null) end.run(); }));
    }

    /** Stops whatever moves v (a settle or a property animation), where it is: a finger caught it. */
    static void stop(View v) {
        android.animation.ValueAnimator a = springs.remove(v);
        if (a != null) a.cancel();
        v.animate().cancel();
    }

    private static final java.util.WeakHashMap<View, Boolean> detents = new java.util.WeakHashMap<>();

    /**
     * While a finger drags: a soft notch as the gesture crosses the point where letting go would make it go through,
     * a softer one if it comes back (Android's own threshold effects). The first call of a gesture only notes where it starts.
     */
    static void detent(View v, boolean past) {
        Boolean was = detents.put(v, past);
        if (was != null && was != past && past) notched.put(v, android.os.SystemClock.uptimeMillis());
        if (was != null && was != past)
            buzz(v, past ? android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                    : android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
    }

    /** The finger is up: the next drag starts afresh. */
    static void detentEnd(View v) { detents.remove(v); }

    /** The light tick of a gesture that went through (a panel opened or closed, a card dismissed). */
    static void done(View v) {
        detentEnd(v);
        Long at = notched.remove(v);
        if (at != null && android.os.SystemClock.uptimeMillis() - at < 180) return; // a flick: the notch just ticked, one is enough
        buzz(v, android.view.HapticFeedbackConstants.GESTURE_END);
    }

    private static final java.util.WeakHashMap<View, Long> notched = new java.util.WeakHashMap<>();

    /**
     * A dialog whose card rises with Tessel's spring and goes back down the same way (Android's window slide had its own
     * curve and timing), the dim following it. A card already dragged off (a sheet pulled down) just goes.
     */
    static class Rising extends android.app.Dialog {
        View card;
        private float dim = 0.6f;
        private boolean leaving;

        /** The sheets showing now, for Home pressed on Tessel: it closes them with the page under them. */
        private static final java.util.Set<Rising> open = new java.util.LinkedHashSet<>();

        Rising(android.content.Context c, int theme) { super(c, theme); }

        /** Closes every sheet as a tap beside it would: what they were choosing goes back as it was. */
        static void cancelAll() { for (Rising d : new java.util.ArrayList<>(open)) d.cancel(); }

        @Override protected void onStop() { open.remove(this); super.onStop(); }

        private float away() {
            int[] at = new int[2];
            card.getLocationInWindow(at);
            return card.getRootView().getHeight() - (at[1] - card.getTranslationY());
        }

        private void dimTo(float f) {
            if (getWindow().getDecorView().isAttachedToWindow()) getWindow().setDimAmount(dim * f); // gone with a rebuilt page
        }

        @Override public void show() {
            getWindow().setWindowAnimations(0);
            leaving = false;
            super.show();
            open.add(this);
            if (card == null) return;
            card.setTranslationY(10000); // off until measured
            card.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    card.getViewTreeObserver().removeOnPreDrawListener(this);
                    float from = away();
                    card.setTranslationY(from);
                    dimTo(0);
                    card.animate().translationY(0).setDuration(T_OPEN).setInterpolator(SPRING)
                            .setUpdateListener(a -> dimTo(1 - card.getTranslationY() / from)).start();
                    return false;
                }
            });
        }

        @Override public void dismiss() {
            if (card == null || leaving || !isShowing() || card.getTranslationY() >= card.getHeight()) { super.dismiss(); return; }
            leaving = true;
            float to = away(), from = card.getTranslationY();
            card.animate().translationY(to).setDuration(T_CLOSE).setInterpolator(SPRING)
                    .setUpdateListener(a -> dimTo(1 - (card.getTranslationY() - from) / Math.max(1, to - from)))
                    .withEndAction(() -> {
                        card.setTranslationY(0);
                        if (getWindow().getDecorView().isAttachedToWindow()) Rising.super.dismiss();
                    }).start();
        }
    }

    /** Every tick of Tessel goes through here, so the "Vibrations" setting turns them all off at once. */
    static void buzz(View v, int kind) {
        if (!v.getContext().getSharedPreferences("tessel", 0).getBoolean("haptics", true)) return;
        v.performHapticFeedback(kind, android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING); // views have their own turned off
    }

    /** A long press with its one tick, through buzz: Android's own tick is turned off on the view, so it is never doubled. */
    static void longClick(View v, View.OnLongClickListener l) {
        v.setHapticFeedbackEnabled(false);
        v.setOnLongClickListener(x -> {
            View root = x.getRootView(); // the listener may rebuild the row away: the window still ticks
            boolean took = l.onLongClick(x);
            if (took) buzz(root, android.view.HapticFeedbackConstants.LONG_PRESS);
            return took;
        });
    }

    /**
     * What a swipe does, offered to TalkBack too (it takes swipes for itself): each label becomes an action in its
     * menu. Calling again with the same label replaces it.
     */
    static void action(View v, String label, Runnable run) {
        // Kept on the view's own delegate, not in a table: a run that holds its view (most do) must not keep it alive.
        Acts acts = v.getAccessibilityDelegate() instanceof Acts ? (Acts) v.getAccessibilityDelegate() : null;
        if (acts == null) v.setAccessibilityDelegate(acts = new Acts());
        if (run == null) acts.m.remove(label); // null takes the action away
        else acts.m.put(label, run);
    }

    private static final class Acts extends View.AccessibilityDelegate {
        final java.util.Map<String, Runnable> m = new java.util.LinkedHashMap<>();

        @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            int id = 0;
            for (String l : m.keySet()) info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(ACTION_BASE + id++, l));
        }

        @Override public boolean performAccessibilityAction(View host, int action, android.os.Bundle args) {
            int id = action - ACTION_BASE;
            if (id >= 0 && id < m.size()) { new java.util.ArrayList<>(m.values()).get(id).run(); return true; }
            return super.performAccessibilityAction(host, action, args);
        }
    }

    private static final int ACTION_BASE = 0x7e000001; // custom action ids, clear of Android's own

    /**
     * A damped spring as an interpolator: the motion from rest to rest, stretched over the animation's duration
     * (settled at its end). For a gesture's release with a velocity, see {@link #spring}.
     */
    static final class Spring implements Interpolator {
        private final float zeta, w; // damping fraction; stiffness in "per duration" units

        Spring(float dampingFraction) {
            zeta = dampingFraction;
            w = zeta >= 1 ? 9.2f : 7.5f / zeta; // the envelope falls to about 0.1 % at the end
        }

        @Override
        public float getInterpolation(float f) {
            if (f >= 1) return 1;
            return 1 - displacement(1, 0, w, zeta, f);
        }
    }

    /** Where a spring released at x0 (from its rest point) with velocity v0 is after t: SwiftUI's spring maths. */
    static float displacement(float x0, float v0, float w0, float zeta, float t) {
        if (zeta >= 1) return (float) ((x0 + (v0 + w0 * x0) * t) * Math.exp(-w0 * t));
        double wd = w0 * Math.sqrt(1 - zeta * zeta);
        return (float) (Math.exp(-zeta * w0 * t) * (x0 * Math.cos(wd * t) + (v0 + zeta * w0 * x0) / wd * Math.sin(wd * t)));
    }

    /**
     * iOS's gesture hand-off: a spring from `from` to `to` that starts at the finger's velocity (units per second),
     * so a quick flick leaves quickly and a slow release settles gently. response is SwiftUI's (seconds), damping its
     * dampingFraction. Returns the running animator: cancel it when a finger catches the motion again.
     */
    static android.animation.ValueAnimator spring(float from, float to, float velocity, float response, float damping,
                                                  java.util.function.Consumer<Float> update, Runnable end) {
        float w0 = (float) (2 * Math.PI / response), x0 = from - to;
        // Settles when what's left (position and the distance its speed would carry it) is under half a pixel.
        double reach = Math.abs(x0) + Math.abs(velocity) / w0 + 1;
        double secs = Math.min(1.6, Math.max(0.12, Math.log(reach / 0.5) / (Math.min(damping, 1f) * w0) * (damping >= 1 ? 1.25 : 1)));
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, (float) secs);
        a.setDuration((long) (secs * 1000));
        a.setInterpolator(null); // linear time: the spring is the curve
        a.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            update.accept(t >= secs ? to : to + displacement(x0, velocity, w0, damping, t));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator an) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (cancelled) return;
                update.accept(to); // the last frame's time is a float, a hair short of secs: rest exactly at the target
                if (end != null) end.run();
            }
        });
        a.start();
        return a;
    }

    // ---------- Type (DESIGN.md §3) ----------
    enum Style {
        LARGE_TITLE(34, 700), TITLE1(28, 700), TITLE3(20, 600), HEADLINE(17, 600), BODY(17, 400),
        SUBHEAD(15, 400), FOOTNOTE(13, 400), CAPTION(12, 400);
        final int sp, weight;
        Style(int sp, int weight) { this.sp = sp; this.weight = weight; }
    }

    /** Tessel's resources, for Geist; set by Home and the island service. Until then, the system font. */
    static android.content.res.Resources res;
    private static final android.util.SparseArray<Typeface> faces = new android.util.SparseArray<>();

    /** The typeface chosen in the settings (FONTS), and where its file is; Geist by default. */
    static String family = "geist";
    static android.content.res.AssetManager assets;
    /** The fonts to choose from: key, name. Geist in res/font; the others variable fonts in app-assets/fonts (SIL OFL). */
    static final String[][] FONTS = {{"geist", "Geist"}, {"geistmono", "Geist Mono"}, {"spacegrotesk", "Space Grotesk"},
            {"system", "Celle du téléphone"}};

    /** Switches the typeface; views made from now on use it. */
    static void family(String key, android.content.res.AssetManager a) {
        if (a != null) assets = a;
        boolean known = false; // a font no longer offered (Source Serif): Geist
        for (String[] f : FONTS) known |= f[0].equals(key);
        if (!known) key = "geist";
        if (key.equals(family)) return;
        family = key;
        faces.clear();
    }

    /** 24 h or 12 h, as chosen in Personnalisation (Today.h24): set with the theme. */
    static boolean h24 = true;

    /** The hour and minute pattern for that choice. */
    static String hm() { return h24 ? "HH:mm" : "h:mm a"; }

    private static Typeface doto;

    /** Doto (app-assets/fonts, SIL OFL), the dots of the "points" clock; Geist when it cannot load. */
    static Typeface doto() {
        if (doto == null && assets != null) {
            try { doto = new Typeface.Builder(assets, "fonts/doto.ttf").setFontVariationSettings("'wght' 700, 'ROND' 0").build(); }
            catch (RuntimeException e) { doto = null; }
        }
        return doto != null ? doto : face(600);
    }

    /** A font of FONTS at a weight, whichever is chosen: the settings show each in itself. */
    static Typeface faceOf(String key, int weight) {
        if (key.equals(family)) return face(weight);
        String was = family;
        android.util.SparseArray<Typeface> kept = faces.clone();
        family = key;
        faces.clear();
        Typeface f = face(weight);
        family = was;
        faces.clear();
        for (int i = 0; i < kept.size(); i++) faces.put(kept.keyAt(i), kept.valueAt(i));
        return f;
    }

    /** The chosen typeface at the nearest of five weights: 300, 400, 500, 600, 700. */
    static Typeface face(int weight) {
        int w = weight <= 350 ? 300 : weight <= 450 ? 400 : weight <= 550 ? 500 : weight <= 650 ? 600 : 700;
        Typeface f = faces.get(w);
        if (f != null) return f;
        if (family.equals("system")) f = Typeface.create(Typeface.DEFAULT, w, false);
        else if (!family.equals("geist") && assets != null) {
            try {
                f = new Typeface.Builder(assets, "fonts/" + family + ".ttf").setFontVariationSettings("'wght' " + w).build();
            } catch (RuntimeException e) {
                f = null;
            }
        }
        if (f != null) { faces.put(w, f); return f; }
        try {
            int id = w == 300 ? R.font.geist_light : w == 400 ? R.font.geist_regular : w == 500 ? R.font.geist_medium
                    : w == 600 ? R.font.geist_semibold : R.font.geist_bold;
            f = res == null ? null : res.getFont(id);
        } catch (RuntimeException e) {
            f = null;
        }
        if (f == null) return Typeface.create(Typeface.DEFAULT, w, false);
        faces.put(w, f);
        return f;
    }

    /**
     * The one search field (App Library, Spotlight): a THIN glass capsule, magnifier at the start, white 17 sp text
     * with a soft shadow, Go opens the first hit. Callers set the hint and the listeners.
     */

    static TextView text(Context c, CharSequence s, Style st, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, st.sp);
        t.setTypeface(face(st.weight));
        t.setLetterSpacing(tracking(st.sp));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Shrinks a one-line label from its size down to minSp before it gets cut, like iOS tile titles. */
    static void fit(TextView t, int sp, int minSp) {
        // 4 % spare: the ellipsis kicks in a little before the text's measured width.
        float w = (t.getWidth() - t.getPaddingLeft() - t.getPaddingRight()) * 0.96f, d = t.getResources().getDisplayMetrics().scaledDensity;
        if (w <= 0) return;
        Paint p = new Paint(t.getPaint());
        p.setTextSize(sp * d);
        float full = p.measureText(t.getText().toString()), px = full > w ? Math.max(minSp * d, sp * d * w / full) : sp * d;
        // Posted: a size set during layout isn't laid out again.
        if (Math.abs(px - t.getTextSize()) > 0.5f) t.post(() -> t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px));
    }

    /** Inter's own tracking for a size (em): tighter as text grows, the way Apple tracks SF Pro. */
    static float tracking(float sp) {
        return (float) (-0.0223 + 0.185 * Math.exp(-0.1745 * sp));
    }

    static float dp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    // ---------- Continuous corners ----------

    // One iOS continuous corner as (a, b) pairs: point = corner - u·a·r + v·b·r, from the incoming edge to the outgoing one.
    private static final float[] CORNER = {
            1.52866471f, 0f,
            1.08849323f, 0f, 0.86840689f, 0f, 0.66993427f, 0.06549600f,
            0.63149399f, 0.07491100f,
            0.37282392f, 0.16905899f, 0.16906013f, 0.37282401f, 0.07491176f, 0.63149399f,
            0.06549600f, 0.66993427f,
            0f, 0.86840689f, 0f, 1.08849323f, 0f, 1.52866471f,
    };

    static void squircle(Path p, RectF r, float radius) {
        squircle(p, r, radius, radius, radius, radius);
    }

    /** Rounded rectangle with iOS continuous corners (radii in px, clockwise from top-left). */
    static void squircle(Path p, RectF r, float tl, float tr, float br, float bl) {
        p.reset();
        float half = Math.min(r.width(), r.height()) / 2;
        if (Math.min(Math.min(tl, tr), Math.min(br, bl)) >= half - 0.5f) { // a capsule or a circle: iOS draws true arcs
            p.addRoundRect(r, half, half, Path.Direction.CW);
            return;
        }
        float max = half / 1.52866483f;
        corner(p, r.right, r.top, 1, 0, 0, 1, Math.min(tr, max), true);
        corner(p, r.right, r.bottom, 0, 1, -1, 0, Math.min(br, max), false);
        corner(p, r.left, r.bottom, -1, 0, 0, -1, Math.min(bl, max), false);
        corner(p, r.left, r.top, 0, -1, 1, 0, Math.min(tl, max), false);
        p.close();
    }

    private static void corner(Path p, float cx, float cy, float ux, float uy, float vx, float vy, float r, boolean first) {
        if (r <= 0) {
            if (first) p.moveTo(cx, cy);
            else p.lineTo(cx, cy);
            return;
        }
        float[] q = new float[CORNER.length];
        for (int i = 0; i < CORNER.length; i += 2) {
            q[i] = cx - ux * CORNER[i] * r + vx * CORNER[i + 1] * r;
            q[i + 1] = cy - uy * CORNER[i] * r + vy * CORNER[i + 1] * r;
        }
        if (first) p.moveTo(q[0], q[1]);
        else p.lineTo(q[0], q[1]);
        p.cubicTo(q[2], q[3], q[4], q[5], q[6], q[7]);
        p.lineTo(q[8], q[9]);
        p.cubicTo(q[10], q[11], q[12], q[13], q[14], q[15]);
        p.lineTo(q[16], q[17]);
        p.cubicTo(q[18], q[19], q[20], q[21], q[22], q[23]);
    }

    /** Clips a view (and its children) to continuous corners. */
    static void clip(View v, int radiusDp, boolean topOnly) {
        float r = dp(v.getContext(), radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                Path p = new Path();
                squircle(p, new RectF(0, 0, view.getWidth(), view.getHeight()), r, r, topOnly ? 0 : r, topOnly ? 0 : r);
                o.setPath(p);
            }
        });
        v.setClipToOutline(true);
    }

    private abstract static class ShapeDrawable extends Drawable {
        final Path path = new Path();
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Labels that shrink to fit, side by side, end at one size: the smallest any of them needed ("Ne pas déranger" next to
     * "Son"), read once they are laid out.
     */
    static void sameSize(java.util.List<android.widget.TextView> ts, View laidOut) {
        if (ts.size() < 2) return;
        java.util.List<android.widget.TextView> all = new java.util.ArrayList<>(ts);
        laidOut.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                float min = Float.MAX_VALUE;
                for (android.widget.TextView x : all) min = Math.min(min, x.getTextSize());
                float px = min;
                v.post(() -> { for (android.widget.TextView x : all) {
                    x.setAutoSizeTextTypeWithDefaults(android.widget.TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                    x.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px);
                } });
            }
        });
    }

    static void pressFade(View v) {
        hold(v, true);
    }

    /** iOS's touch and hold: 500 ms (Android's default is 400 ms, which opened menus while browsing). */
    static final int T_HOLD = 500;

    /**
     * Touch and hold as on iOS, for any view with an OnLongClickListener: it fires after T_HOLD, and any move past
     * the touch slop cancels it (Android only cancels once the finger leaves the view, so a slow page swipe started on
     * an icon opened its menu). Android's own timer is turned off; after the hold, the release doesn't also click.
     * fade: the view dims while pressed. Takes the view's OnTouchListener.
     */
    static void hold(View v, boolean fade) {
        hold(v, fade, null);
    }

    /** Same, also calling also (which keeps the event's outcome to us) first: a view that tracks the finger itself. */
    static void hold(View v, boolean fade, View.OnTouchListener also) {
        int slop = android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        float[] down = new float[2];
        boolean[] hasHold = new boolean[1], held = new boolean[1];
        Runnable fire = () -> {
            if (!v.performLongClick()) return;
            held[0] = true;
            MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
            v.onTouchEvent(cancel); // drops the press, so letting go doesn't click
            cancel.recycle();
            if (fade) v.animate().alpha(1f).setDuration(T_FADE);
        };
        v.setOnTouchListener((view, e) -> {
            boolean took = also != null && also.onTouch(view, e); // a swipe it tracks stays its own
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                held[0] = false;
                down[0] = e.getRawX();
                down[1] = e.getRawY();
                if (view.isLongClickable()) { // a listener was set (setOnLongClickListener turns this on): our timer instead
                    hasHold[0] = true;
                    view.setLongClickable(false);
                }
                if (hasHold[0]) view.postDelayed(fire, T_HOLD);
                if (fade) view.animate().alpha(0.55f).setDuration(T_TOUCH);
            } else if (a == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(e.getRawX() - down[0], e.getRawY() - down[1]) > slop) view.removeCallbacks(fire);
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                view.removeCallbacks(fire);
                if (fade) view.animate().alpha(1f).setDuration(T_FADE);
            }
            return held[0] || took; // after the hold, the rest of the gesture is ours
        });
    }

    /** A white glyph that fades when pressed (Opale's ControlCenter.GlyphButton). */
    static final class GlyphButton extends View {
        private Glyph glyph;

        GlyphButton(Context c, String name) {
            super(c);
            glyph = new Glyph(name);
            setClickable(true);
            pressFade(this);
        }

        @Override
        protected void onDraw(Canvas c) {
            int g = (int) (Math.min(getWidth(), getHeight()) * 0.62f);
            glyph.color = Color.WHITE;
            glyph.setBounds((getWidth() - g) / 2, (getHeight() - g) / 2, (getWidth() + g) / 2, (getHeight() + g) / 2);
            glyph.draw(c);
        }
    }
}
