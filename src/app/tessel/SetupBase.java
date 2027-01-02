package app.tessel;

import android.widget.FrameLayout;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Tessel's settings, in layers (SetupBase, SetupSecurity, SetupScreenTime, SetupButtons, then Setup), each
 * extending the one before. This one holds the building blocks every page uses (rows, switches, choices, sections) and,
 * at the end, the methods they call that are written in a layer above.
 */
abstract class SetupBase extends LinearLayout {
    SetupBase(Home h) { super(h); }

    static final int[] ACCENTS = {0xFFD71921, 0xFFE8735A, 0xFFFF6A13, 0xFFF2C200, 0xFF2DBE60, 0xFF2F6BFF, 0xFF9B5CFF, 0xFFF2F2F2};

    /** The accent colours' names, for TalkBack, in ACCENTS' order. */
    static final String[] ACCENT_NAMES = {"Rouge", "Corail", "Orange", "Jaune", "Vert", "Bleu", "Violet", "Blanc"};

    Home home; // these six are set once, by Setup's constructor
    SharedPreferences prefs;
    float dp;
    LinearLayout head, box;
    ScrollView body;

    static boolean on(SharedPreferences p, String key) { return p.getBoolean(key, true); }

    /** The row just changed, by its label, and its top on screen: the rebuilt page puts it back under the finger,
     *  whatever grew or shrank above it (the home's preview, a row shown or hidden). Static: it outlives a recreate. */
    private static String anchor;
    private static int anchorY;
    private static long anchorAt;

    void hold(View row, String label) {
        for (android.view.ViewParent v = row.getParent(); v != box; v = v.getParent())
            if (!(v instanceof View)) { anchor = null; return; } // a row of a sheet, not of the page: the page keeps its scroll
        anchor = label;
        anchorY = top(row) - body.getScrollY();
        anchorAt = android.os.SystemClock.uptimeMillis();
    }

    private int top(View v) {
        int y = 0;
        for (; v != null && v != box; v = (View) v.getParent()) y += v.getTop();
        return y;
    }

    private static void rows(View v, String label, java.util.List<View> out) {
        if (label.equals(v.getTag())) out.add(v);
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++)
            rows(((android.view.ViewGroup) v).getChildAt(i), label, out);
    }

    /** Once the rebuilt page is laid out: the held row where it stood, else the scroll y. */
    void keep(int y) {
        String a = android.os.SystemClock.uptimeMillis() - anchorAt < 3000 ? anchor : null; // older: not this change's
        int ay = anchorY;
        anchor = null;
        box.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                box.getViewTreeObserver().removeOnPreDrawListener(this);
                int to = y;
                if (a != null) {
                    java.util.List<View> found = new java.util.ArrayList<>();
                    rows(box, a, found);
                    int best = Integer.MAX_VALUE;
                    for (View r : found) { int t = top(r) - ay; if (Math.abs(t - y) < best) { best = Math.abs(t - y); to = t; } } // two "Style": the nearer
                }
                body.scrollTo(0, to);
                return true;
            }
        });
    }

    int px(float v) { return Math.round(v * dp); }

    /** The open category ("" for the list); kept across the rebuild a change causes. */
    static String tab = "";
    /** A home button long-pressed: its sheet opens over the settings, then this goes back to -1. */
    static int button = -1;

    /** Changes the quiet sub-line of a line made by value() (hidden when null). */
    static void sub(View line, String text) {
        TextView t = (TextView) ((LinearLayout) ((LinearLayout) line).getChildAt(0)).getChildAt(1);
        t.setText(text);
        t.setVisibility(text == null ? GONE : VISIBLE);
    }

    // ---------- Building blocks ----------

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        return t;
    }

    void section(String name) {
        TextView t = text(name, 15, Tile.ink);
        t.setTypeface(Ui.face(600));
        t.setAccessibilityHeading(true);
        // well apart from the card above, close to its own: the name belongs to what follows
        t.setPadding(px(16), box.getChildCount() == 0 ? px(8) : px(30), px(16), px(10)); // on the rows' text, not between it and the card's edge
        box.addView(t);
    }

    /** A picture of what the rows under it do, on top of their card: inside it, the section reads as one block. */
    /** The page is built again after a change: its pictures show at once, without playing in. */
    static boolean again;

    void picture(LinearLayout card, String kind, int heightDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(heightDp));
        l.topMargin = px(8);
        Scene sc = new Scene(home, kind);
        sc.shown = again;
        sc.playFor = 8000;
        card.addView(sc, l);
    }

    LinearLayout panel() {
        LinearLayout p = new LinearLayout(home);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Tile.outline(px(18), 0));
        p.setPadding(0, px(4), 0, px(4));
        box.addView(p);
        return p;
    }

    /** A line: label (and a quiet sub-line), then an action word in the accent on the right. */
    /** Words that only open a list or a page: a chevron says it, as on the settings list. */
    private static final java.util.Set<String> OPENS = new java.util.HashSet<>(java.util.Arrays.asList("Choisir", "Ouvrir", "Modifier", "Ajouter", "Créer"));

    /** A value line that also opens where it is changed: a chevron after the value, as the rows that open. */
    View opens(View line, Intent where) {
        LinearLayout r = (LinearLayout) line;
        Today.Icon go = new Today.Icon(home, "next", false);
        go.tint = Tile.dim;
        go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(18), px(18));
        l.leftMargin = px(6);
        r.addView(go, l);
        r.setOnClickListener(v -> home.start(where, v));
        Ui.pressFade(r);
        return r;
    }

    View row(String label, String sub, String action, OnClickListener click) {
        LinearLayout r = line(label, sub);
        if (action != null && OPENS.stream().map(L::t).anyMatch(action::equals)) {
            Today.Icon go = new Today.Icon(home, "next", false);
            go.tint = Tile.dim;
            go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(go, new LinearLayout.LayoutParams(px(18), px(18)));
            r.setContentDescription(label + (sub != null ? ", " + sub : "") + ", " + action.toLowerCase(L.locale()));
            r.setOnClickListener(click);
            Ui.pressFade(r);
        } else if (action != null && !action.isEmpty()) {
            // Red only where something waits on you (a permission, a feature off); every other action in ink.
            TextView a = text(action, 14, action.equals(L.t("Autoriser")) || action.equals(L.t("Activer")) ? Tile.accentInk : Tile.ink);
            a.setTypeface(Ui.face(500));
            a.setPaddingRelative(px(12), 0, 0, 0); // a long sub wraps before it instead of touching it
            r.addView(a);
            r.setOnClickListener(click);
        }
        return r;
    }

    /** The lit pill of a segmented choice slides to the part touched, then the pick (which may rebuild the page). */
    private void slide(LinearLayout seg, View to, Runnable then) {
        View from = null;
        for (int i = 0; i < seg.getChildCount(); i++) if (seg.getChildAt(i).getBackground() != null) from = seg.getChildAt(i);
        if (from == null) { then.run(); return; }
        android.graphics.drawable.Drawable pill = from.getBackground().getConstantState().newDrawable().mutate();
        from.setBackground(null);
        from.setPadding(px(13), 0, px(13), 0);
        ((TextView) from).setTextColor(Tile.dim);
        ((TextView) from).setTypeface(Ui.face(400));
        ((TextView) to).setTextColor(Tile.ink);
        ((TextView) to).setTypeface(Ui.face(600));
        android.graphics.drawable.Drawable plate = seg.getBackground(); // under the words, not over them: in the background
        android.graphics.drawable.LayerDrawable both = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{plate, pill});
        seg.setBackground(both);
        seg.setPadding(px(3), 0, px(3), 0); // a new background resets it
        int l0 = from.getLeft(), r0 = from.getRight(), l1 = to.getLeft(), r1 = to.getRight();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1).setDuration(Ui.T_OPEN);
        a.setInterpolator(Ui.SPRING);
        a.addUpdateListener(x -> {
            float f = (float) x.getAnimatedValue();
            pill.setBounds(Math.round(l0 + (l1 - l0) * f), 0, Math.round(r0 + (r1 - r0) * f), seg.getHeight()); // drawn as is by the layers
            seg.invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { then.run(); }
        });
        a.start();
    }

    LinearLayout line(String label, String sub) {
        LinearLayout r = new LinearLayout(home);
        r.setTag(label); // found again after a rebuild (hold)
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(54));
        r.setPadding(px(16), px(8), px(16), px(8));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView l = text(label, 16, Tile.ink);
        l.setMaxLines(2); // a large font wraps the label rather than cutting it
        l.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(l);
        if (sub != null) words.addView(text(sub, 13, Tile.dim));
        r.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(14));
        g.setSize(px(46), px(28));
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(dp * 1.2f)), stroke);
        return g;
    }

    private android.graphics.drawable.Drawable knob(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setSize(px(20), px(20));
        return new android.graphics.drawable.InsetDrawable(g, px(4)); // 28 dp, the track's height
    }

    View toggle(String label, String sub, boolean value, java.util.function.Consumer<Boolean> change) {
        LinearLayout r = line(label, sub);
        android.widget.Switch s = new android.widget.Switch(home);
        s.setChecked(value);
        // Android's switch (its semantics for TalkBack), drawn as Tessel's: a filled pill when on, an outline when off.
        int[] on = {android.R.attr.state_checked};
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable(), thumb = new android.graphics.drawable.StateListDrawable();
        track.addState(on, pill(Tile.ACCENT, 0));
        track.addState(new int[0], pill(0, (Tile.dim & 0x00FFFFFF) | 0x99000000));
        thumb.addState(on, knob(Tile.onAccent));
        thumb.addState(new int[0], knob(Tile.dim));
        s.setTrackDrawable(track);
        s.setThumbDrawable(thumb);
        s.setMinHeight(px(48));
        s.setOnCheckedChangeListener((b, v) -> {
            // The thumb slides first (Android's 250 ms), then the change, which may rebuild the page under it.
            home.getWindow().getDecorView().postDelayed(() -> { hold(r, label); change.accept(v); }, 260);
            if (label.equals(L.t("Vibrations"))) prefs.edit().putBoolean("haptics", v).apply(); // now: its own tick follows it
            Ui.buzz(b, v ? android.view.HapticFeedbackConstants.TOGGLE_ON : android.view.HapticFeedbackConstants.TOGGLE_OFF); // on and off feel different, as Android's own
        });
        // One TalkBack stop: the row speaks as the switch (label, sub-line, on or off); the switch itself is skipped.
        s.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(s.isChecked());
            }
        });
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }

    /** TalkBack hears v as a radio button, checked when on. */
    static void radio(View v, boolean on) {
        v.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(on);
            }
        });
    }

    /** A label and a segmented choice, the chosen part on a lighter plate (as the hub's tabs): red stays rare. */
    View choice(String label, String[] keys, String[] names, String current, java.util.function.Consumer<String> pick) {
        LinearLayout r = line(label, null);
        LinearLayout seg = new LinearLayout(home);
        seg.setBackground(Tile.outline(px(14), 0));
        seg.setPadding(px(3), 0, px(3), 0);
        seg.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            boolean on = k.equals(current);
            TextView t = text(names[i], 13, on ? Tile.ink : Tile.dim);
            if (on) t.setTypeface(Ui.face(600));
            // Each part is a full 48 dp target; the lit pill is drawn 6 dp inside it.
            t.setMinHeight(px(48));
            t.setGravity(Gravity.CENTER);
            if (on) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(Tile.mix(Tile.ink, Tile.tile, 0.14f));
                g.setCornerRadius(px(11));
                t.setBackground(new android.graphics.drawable.InsetDrawable(g, 0, px(6), 0, px(6)));
            }
            t.setPadding(px(13), 0, px(13), 0); // after the background, which would reset it
            radio(t, on);
            t.setOnClickListener(v -> {
                if (on) return;
                Ui.buzz(v, android.view.HapticFeedbackConstants.SEGMENT_TICK);
                slide(seg, v, () -> { hold(r, label); pick.accept(k); });
            });
            seg.addView(t);
        }
        if (getResources().getConfiguration().fontScale >= 1.3f || keys.length > 3) { // no room beside the label: under it, across
            r.setOrientation(LinearLayout.VERTICAL);
            r.setGravity(Gravity.START);
            r.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            for (int i = 0; i < seg.getChildCount(); i++) seg.getChildAt(i).setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            sl.topMargin = px(6);
            r.addView(seg, sl);
        } else r.addView(seg);
        return r;
    }

    /**
     * A style picked by its picture: a row of small cards, each the style drawn as it will look with its name under it,
     * scrolled sideways; the chosen one on the lighter plate, as in choice(). thumb draws a style at full size, shrunk here.
     */
    View looks(String label, String[] keys, String[] names, String current, java.util.function.Consumer<String> pick,
               java.util.function.Function<String, View> thumb) {
        LinearLayout r = line(label, null);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.START);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        r.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(home);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(px(16), 0, px(16), 0); // the cards run to the panel's edges, the first aligned with the label
        LinearLayout strip = new LinearLayout(home);
        View[] chosen = new View[1];
        float shrink = 0.3f; // a 260 × 150 dp drawing into an 88 × 48 dp card
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            boolean on = k.equals(current);
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(px(10), px(10), px(10), px(8));
            if (on) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(Tile.mix(Tile.ink, Tile.tile, 0.14f));
                g.setCornerRadius(px(14));
                cell.setBackground(g);
                chosen[0] = cell;
            } else cell.setBackground(Tile.outline(px(14), 0));
            android.widget.FrameLayout pic = new android.widget.FrameLayout(home);
            pic.setClipChildren(true);
            pic.setClipToOutline(true);
            pic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            View v = thumb.apply(k);
            v.setPivotX(0);
            v.setPivotY(0);
            v.setScaleX(shrink);
            v.setScaleY(shrink);
            pic.addView(v, new android.widget.FrameLayout.LayoutParams(px(260), px(150))); // drawn whole, then shrunk: never cut
            v.setTranslationY((px(48) - px(150) * shrink) / 2f);
            cell.addView(pic, new LinearLayout.LayoutParams(px(88), px(48)));
            TextView t = text(names[i], 12, on ? Tile.ink : Tile.dim);
            t.setTypeface(Ui.face(on ? 600 : 400));
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(0, px(6), 0, 0);
            cell.addView(t, new LinearLayout.LayoutParams(px(88), LinearLayout.LayoutParams.WRAP_CONTENT));
            cell.setContentDescription(names[i]);
            radio(cell, on);
            cell.setOnClickListener(x -> {
                if (on) return;
                Ui.buzz(x, android.view.HapticFeedbackConstants.SEGMENT_TICK);
                hold(r, label);
                pick.accept(k);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = px(8);
            strip.addView(cell, lp);
        }
        hs.addView(strip);
        hs.post(() -> { // the chosen card in view
            if (chosen[0] != null && chosen[0].getRight() > hs.getWidth() - px(16)) hs.scrollTo(chosen[0].getLeft() - px(16), 0);
        });
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hl.setMargins(-px(16), px(6), -px(16), 0);
        r.addView(hs, hl);
        return r;
    }

    /** The accent colours as dots; the chosen one ringed. */
    View accents() {
        LinearLayout r = line(L.t("Couleur d'accent"), null);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.START);
        r.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout dots = new LinearLayout(home);
        dots.setPadding(0, px(4), 0, 0);
        int current = prefs.getInt("accent", ACCENTS[0]); // shown to supporters only
        for (int at = 0; at < ACCENTS.length; at++) {
            int c = ACCENTS[at];
            View d = new View(home);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            if (c == current) g.setStroke(px(3), Tile.ink);
            else if (Math.abs(android.graphics.Color.luminance(c) - android.graphics.Color.luminance(Tile.bg)) < 0.2f)
                g.setStroke(Math.max(1, Math.round(dp)), Tile.dim);
            d.setBackground(g);
            d.setOnClickListener(v -> { prefs.edit().putInt("accent", c).apply(); apply(); });
            d.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(48), 1); // a 32 dp dot in a 48 dp target
            FrameWrap w = new FrameWrap(home, d, px(32));
            w.setContentDescription(L.t(ACCENT_NAMES[at]));
            w.setStateDescription(c == current ? "choisie" : null);
            dots.addView(w, lp);
        }
        // The ninth: a colour of one's own, typed as HEX; shown in it once chosen, else as a +
        boolean own = java.util.Arrays.stream(ACCENTS).noneMatch(x -> x == current);
        TextView mine = new TextView(home);
        mine.setGravity(Gravity.CENTER);
        mine.setText(own ? "" : "+");
        mine.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        mine.setTextColor(Tile.dim);
        GradientDrawable mg = new GradientDrawable();
        mg.setShape(GradientDrawable.OVAL);
        mg.setColor(own ? current : 0);
        mg.setStroke(own ? px(3) : Math.max(1, Math.round(dp)), own ? Tile.ink : Tile.dim);
        mine.setBackground(mg);
        mine.setOnClickListener(v -> ownAccent(own ? current : 0));
        mine.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameWrap mw = new FrameWrap(home, mine, px(32));
        mw.setContentDescription(L.t("Ta couleur, en code HEX"));
        mw.setStateDescription(own ? L.t("choisie") : null);
        dots.addView(mw, new LinearLayout.LayoutParams(0, px(48), 1));
        r.addView(dots, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return r;
    }

    /** Asks for a HEX colour, shown in a dot beside what is typed; one too dark for black is lifted, and said so. */
    private void ownAccent(int was) {
        android.widget.EditText e = Sheet.ask(home, L.t("Ta couleur"), "#3A7BFF", was == 0 ? "#" : String.format("#%06X", was & 0xFFFFFF), 7, L.t("Choisir"), typed -> {
            int c = Tile.hex(typed);
            if (c == 0) { home.toast(L.t("Code incompris, par exemple #3A7BFF")); return; }
            int shown = Tile.visible(c);
            if (shown != c) home.toast(L.t("Éclaircie pour se voir sur le noir"));
            prefs.edit().putInt("accent", shown).apply();
            apply();
        }, null, null);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.OVAL);
        swatch.setSize(px(22), px(22));
        swatch.setStroke(Math.max(1, Math.round(dp)), Tile.dim);
        e.setCompoundDrawablePadding(px(10));
        Runnable paint = () -> {
            int c = Tile.hex(e.getText().toString());
            swatch.setColor(c == 0 ? 0 : Tile.visible(c));
            e.setCompoundDrawablesRelativeWithIntrinsicBounds(swatch, null, null, null);
        };
        paint.run();
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable s) { paint.run(); }
        });
    }

    /** Centres a square view of size s in its cell. */
    private static final class FrameWrap extends android.widget.FrameLayout {
        FrameWrap(android.content.Context c, View v, int s) {
            super(c);
            addView(v, new LayoutParams(s, s, Gravity.CENTER));
            setOnClickListener(x -> v.performClick());
        }
    }

    // ---------- Called here, written in a part above ----------

    abstract void build();
    abstract View value(String label, String sub, String v);
    abstract View value(String label, String sub, String v, boolean warn);
    abstract View value(String label, String sub, String v, TextView t);
    abstract void apply();
}
