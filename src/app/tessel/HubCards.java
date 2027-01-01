package app.tessel;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The hub's cards: a notification opened, its actions, its reply box and the swipe that dismisses it. See HubBase.
 */
abstract class HubCards extends HubSources {
    HubCards(Context c) { super(c); }

    /** The first swipeable row's one-time hint, set by swipeAway; null when the hub shows none. */
    Runnable nudge;

    static TextView label(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        return t;
    }

    /** The card shared by the hub, the panel and the bar's summary of the day. */
    static LinearLayout card(Context c, String icon, String head, String big, String when, boolean open, boolean unread, boolean fold) {
        float d = c.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator px = v -> Math.round(v * d);
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px.applyAsInt(INSET_DP), px.applyAsInt(12), px.applyAsInt(8), px.applyAsInt(12));
        card.setBackground(Tile.outline(px.applyAsInt(18), 0)); // as the hub's rows: one plate for all

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new Today.Icon(c, icon, true), leadIcon(c));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px.applyAsInt(AFTER_LEAD_DP), 0, px.applyAsInt(6), 0);
        TextView h = label(c, head, 13, Tile.dim);
        h.setSingleLine();
        h.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(h);
        if (!TextUtils.isEmpty(big)) {
            TextView b = label(c, big, 18, Tile.ink); // as a row's name
            b.setTag("big");
            b.setTypeface(Ui.face(unread ? 700 : 500));
            b.setMaxLines(open ? 12 : 1);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(0, px.applyAsInt(2), 0, 0);
            words.addView(b);
        }
        top.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (when != null) top.addView(label(c, when, 13, Tile.dim));
        if (fold) {
            Today.Icon f = new Today.Icon(c, open ? "up" : "down", false);
            f.tint = Tile.dim;
            f.setPadding(px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12));
            top.addView(f, new LinearLayout.LayoutParams(px.applyAsInt(44), px.applyAsInt(44)));
        } else {
            top.setMinimumHeight(px.applyAsInt(44));
        }
        card.addView(top);
        return card;
    }

    /** A card's action: a dim word and ↗, 48dp tall to touch; `say` is read aloud. */
    static LinearLayout link(Context c, String text, String say, View.OnClickListener go) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout out = new LinearLayout(c);
        out.setGravity(Gravity.CENTER_VERTICAL);
        out.setMinimumHeight(Math.round(48 * d));
        TextView t = label(c, text, 15, Tile.dim);
        t.setSingleLine();
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        out.addView(t);
        Today.Icon arrow = new Today.Icon(c, "external", false);
        arrow.tint = Tile.dim;
        int p = Math.round(4 * d);
        arrow.setPadding(p, p, p, p);
        out.addView(arrow, new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d)));
        out.setContentDescription(say);
        out.setOnClickListener(go);
        return out;
    }

    /** The open card's foot: its actions on the right. */
    static LinearLayout actions(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout acts = new LinearLayout(c);
        acts.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        acts.setPadding(Math.round(38 * d), Math.round(6 * d), Math.round(8 * d), 0);
        return acts;
    }

    /** Every plate's inset, rows and cards alike. */
    static final int INSET_DP = 14;
    /**
     * A card's 24 dp icon, centred in the 50 dp column a row's avatar takes: with AFTER_LEAD_DP of room after it, every
     * plate's words start on the same line (14 + 50 + 14 dp from the plate's edge).
     */
    static LinearLayout.LayoutParams leadIcon(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(24 * d), Math.round(24 * d));
        lp.leftMargin = Math.round(13 * d);
        return lp;
    }
    static final int AFTER_LEAD_DP = 27;

    /** Every foot's button: 48 dp, the touch size, the same in rows and cards. */
    static final int BUTTON_DP = 48;

    /**
     * The foot of every open plate in the hub, the same everywhere: a hairline, then the secondary actions on the left and
     * the main one on the right, filled in ink so it reads first (Ignore and Delete stay secondary, never the main one).
     */
    static LinearLayout foot(Context c, java.util.List<View> secondary, View primary) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout out = new LinearLayout(c);
        out.setOrientation(LinearLayout.VERTICAL);
        View rule = new View(c);
        rule.setBackgroundColor(Tile.line);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(d)));
        rl.topMargin = Math.round(10 * d);
        out.addView(rule, rl);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Math.round(10 * d), 0, 0);
        for (View b : secondary) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bl.rightMargin = Math.round(4 * d);
            row.addView(b, bl);
        }
        row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        if (primary != null) {
            Today.Icon b = (Today.Icon) ((LinearLayout) primary).getChildAt(0);
            ((GradientDrawable) b.getBackground()).setColor(Tile.ink);
            b.tint = Tile.bg;
            row.addView(primary, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        out.addView(row);
        return out;
    }

    /** A round icon button for an open card, 44dp, with its word beneath ("Ajouter", "Notes"); `say` is read aloud. */
    static View action(Context c, String icon, String label, String say, View.OnClickListener click) {
        return action(c, icon, label, say, click, 44);
    }

    static View action(Context c, String icon, String label, String say, View.OnClickListener click, int sizeDp) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        Today.Icon b = new Today.Icon(c, icon, false);
        b.tint = Tile.ink;
        int pad = Math.round(sizeDp * 0.29f * d);
        b.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Tile.line);
        b.setBackground(bg);
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Math.round(sizeDp * d);
        box.addView(b, new LinearLayout.LayoutParams(size, size));
        if (!label.isEmpty()) {
            TextView t = label(c, label, 11, Tile.dim);
            t.setSingleLine();
            t.setPadding(0, Math.round(4 * d), 0, 0);
            t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            box.addView(t);
        }
        box.setMinimumWidth(Math.round(Math.max(56, sizeDp + 8) * d));
        box.setContentDescription(say);
        box.setClickable(true);
        box.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.round(6 * d);
        box.setLayoutParams(lp);
        return box;
    }

    /** Past this share of the width, a swipe to the right does its long action. */
    static final float LONG = 0.6f;

    /** A notification row slides to the right with the finger: past Ui.COMMIT of the width (or flicked) its short action,
     *  past LONG its long one; prefs "hub_swipe" (Setup) names the short one, the long does the other. To the left, the hub closes (HomeSearch). */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    void swipeAway(LinearLayout row, Item i) {
        Ui.action(row, L.t("Ignorer"), () -> dismiss(row, i)); // TalkBack: the swipe
        // "Plus tard" for a real notification only (calls, timers and events are not Android's to put off).
        boolean sleeps = !i.key.startsWith(CALL) && !pinned(i);
        boolean longLater = !"later".equals(getContext().getSharedPreferences("tessel", 0).getString("hub_swipe", "dismiss")); // the choice is the swipe's, short or flicked
        java.util.function.Function<Float, Boolean> later = dx -> sleeps && longLater == Math.abs(dx) > row.getWidth() * LONG; // what letting go here does
        java.util.List<Item> all = i.group != null && stacked(i) ? i.group : java.util.Collections.singletonList(i);
        if (sleeps) Ui.action(row, L.t("Plus tard"), () -> later(all, this::refresh));
        float[] start = new float[2];
        boolean[] sliding = new boolean[1];
        android.view.VelocityTracker[] vt = new android.view.VelocityTracker[1];
        // Behind the row as it slides, a bin on the side it uncovers (Google Messages): it grows once letting go would clear it.
        Today.Icon mark = new Today.Icon(getContext(), "trash", false);
        mark.tint = Tile.onAccent;
        GradientDrawable red = new GradientDrawable(); // red to ignore (left); to the right, a clock on a calm grey for "Plus tard"
        red.setColor(Tile.ACCENT);
        red.setCornerRadius(px(16));
        View under = new View(getContext()); // the red the row uncovers, as wide as it has moved: a view, so the tick draws over it
        under.setBackground(red);
        View shade = new View(getContext()); // the row's shadow on the red, at its edge: the red sits below the row
        int dark = 0x73000000;
        mark.setPadding(px(12), px(12), px(12), px(12));
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        android.view.ViewGroup[] host = new android.view.ViewGroup[1]; // where the red went: the row may be gone from it by the end (a redraw)
        java.util.function.Consumer<Float> reveal = dx -> {
            if (dx == 0) {
                if (host[0] != null) { host[0].getOverlay().remove(mark); host[0].getOverlay().remove(under); host[0].getOverlay().remove(shade); }
                host[0] = null;
                row.setScaleX(1); row.setScaleY(1);
                return;
            }
            android.view.ViewGroup g = (android.view.ViewGroup) row.getParent();
            if (g == null) return;
            if (host[0] != null && host[0] != g) { host[0].getOverlay().remove(mark); host[0].getOverlay().remove(under); host[0].getOverlay().remove(shade); }
            host[0] = g;
            int s = px(48), x = dx > 0 ? row.getLeft() + px(12) : row.getRight() - px(12) - s, y = row.getTop() + (row.getHeight() - s) / 2;
            boolean late = later.apply(dx); // the colour and the sign change as the finger passes LONG (iOS Mail)
            if (!mark.name.equals(late ? "clock" : "trash")) {
                mark.name = late ? "clock" : "trash";
                mark.tint = late ? Tile.bg : Tile.onAccent;
                red.setColor(late ? Tile.mix(Tile.ink, Tile.bg, 0.75f) : Tile.ACCENT);
                mark.invalidate();
                if (mark.getParent() != null) Ui.buzz(row, android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE); // the other action now
            }
            if (mark.getParent() == null) {
                g.getOverlay().add(under);
                g.getOverlay().add(shade);
                g.getOverlay().add(mark);
                float r = px(16); // rounded on the outer side only: at the row's edge it goes on beneath it
                red.setCornerRadii(dx > 0 ? new float[]{r, r, 0, 0, 0, 0, r, r} : new float[]{0, 0, r, r, r, r, 0, 0});
                shade.setBackground(new GradientDrawable(dx > 0 ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{dark, 0}));
                mark.measure(View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY));
            }
            mark.layout(x, y, x + s, y + s);
            int edge = Math.round(dx > 0 ? row.getLeft() + dx : row.getRight() + dx);
            int in = px(4), sh = Math.min(px(18), Math.abs(Math.round(dx))); // a little inset: further away than the row
            under.layout(dx > 0 ? row.getLeft() : edge, row.getTop() + in, dx > 0 ? edge : row.getRight(), row.getBottom() - in);
            shade.layout(dx > 0 ? edge - sh : edge, row.getTop() + in, dx > 0 ? edge : edge + sh, row.getBottom() - in);
            float lift = 1 + 0.02f * Math.min(1, Math.abs(dx) / px(40)); // the row rises as it leaves its place
            row.setScaleX(lift);
            row.setScaleY(lift);
            float k = Math.abs(dx) / (row.getWidth() * Ui.COMMIT); // 1 where the swipe would go through
            mark.setAlpha(Math.min(1, k));
            under.setAlpha(Math.min(1, 0.35f + 0.65f * k)); // deepens up to where it would go through
            float grow = k >= 1 ? 1.15f : 0.6f + 0.4f * Math.min(1, k);
            mark.setScaleX(grow);
            mark.setScaleY(grow);
        };
        if (nudge == null) nudge = () -> {
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(900);
            a.addUpdateListener(an -> {
                float x = (float) Math.sin(Math.PI * (float) an.getAnimatedValue()) * px(72); // out to the right and back
                row.setTranslationX(x);
                reveal.accept(x);
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    row.setTranslationX(0); reveal.accept(0f);
                    release();
                }
            });
            hold(1000);
            a.start();
        };
        row.setClickable(true); // so the row keeps the gesture after the first touch, even with nothing to open
        // The row's left edge is its swipe's start, not Android's back (which closed the hub). The system honours 200 dp
        // of these per edge, so the rows lower down may still go back from the very edge.
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, px(40), b - t))));
        Ui.hold(row, false, (v, e) -> { // the long press at iOS's 500 ms, as everywhere
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX();
                    start[1] = e.getRawY();
                    sliding[0] = false;
                    vt[0] = android.view.VelocityTracker.obtain();
                    vt[0].addMovement(e);
                    return false; // a tap still opens it
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (vt[0] != null) vt[0].addMovement(e);
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    if (pending.containsKey(i.key)) return false; // already on its "Rétablir" line
                    if (!sliding[0] && dx > Ui.slop(v) && dx > 1.5f * Math.abs(dy)) {
                        sliding[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.setPressed(false);
                        v.cancelLongPress();
                    }
                    if (!sliding[0]) return false;
                    hold(2000); // the finger is on it
                    dx = Math.max(0, dx); // the right only
                    v.setTranslationX(dx);
                    v.setAlpha(1 - Math.min(1, Math.abs(dx) / v.getWidth()));
                    reveal.accept(dx);
                    Ui.detent(v, Math.abs(dx) > v.getWidth() * Ui.COMMIT);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    if (!sliding[0]) return false;
                    sliding[0] = false;
                    Ui.detentEnd(v);
                    float dx = v.getTranslationX(), speed = 0;
                    if (vt[0] != null) { vt[0].computeCurrentVelocity(1000); speed = vt[0].getXVelocity(); vt[0].recycle(); vt[0] = null; }
                    boolean swiped = e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && (Math.abs(dx) > v.getWidth() * Ui.COMMIT || (Math.abs(speed) > Ui.flick(v) && Math.signum(speed) == Math.signum(dx)));
                    boolean late = swiped && later.apply(Math.abs(dx) > v.getWidth() * Ui.COMMIT ? dx : -v.getWidth() * Ui.COMMIT), // a flick: the short action
                            gone = swiped && !late; // "Plus tard": back in place, then when it should come back
                    // It goes on at the finger's speed, fading as it leaves (or comes back).
                    float w = v.getWidth(), to = gone ? Math.signum(dx) * w : 0;
                    if (gone || late) Ui.done(v);
                    Ui.stop(v);
                    hold(1800); // the spring's longest
                    float lo = Math.min(dx, to), hi = Math.max(dx, to);
                    Ui.spring(dx, to, speed, Ui.RESPONSE, 1f, x -> {
                        float c = Math.max(lo, Math.min(hi, x));
                        v.setTranslationX(c);
                        v.setAlpha(1 - Math.min(1, Math.abs(c) / w));
                        reveal.accept(c); // the red follows the row: back, it shrinks away with it; going, it fills to the edge
                    }, () -> {
                        reveal.accept(0f);
                        if (gone) dismiss(row, i); // its own refresh comes in four seconds
                        release();
                        if (late) later(all, HubCards.this::refresh);
                    });
                    return true;
                }
            }
            return false;
        });
    }

    /** The reply field under a message: Send (or the keyboard's Return) answers through the app. */
    void replyBox(LinearLayout body, Item i) {
        if (body.findViewWithTag("reply") != null) return;
        LinearLayout box = new LinearLayout(getContext());
        box.setTag("reply");
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(0, px(8), 0, 0);
        EditText field = new EditText(getContext());
        field.setHint(L.t("Réponse à ") + i.who);
        field.setTextColor(Tile.ink);
        field.setHintTextColor(Tile.dim);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        field.setSingleLine();
        field.setBackground(Tile.outline(px(12), 0));
        field.setPadding(px(12), px(10), px(12), px(10));
        Today.Icon sendButton = new Today.Icon(getContext(), "enter", false); // as the bar's own Return
        sendButton.tint = Tile.accentInk;
        sendButton.setPadding(px(12), px(12), px(12), px(12));
        sendButton.setContentDescription(L.t("Envoyer"));
        sendButton.setMinimumWidth(px(48));
        sendButton.setMinimumHeight(px(48));
        Runnable go = () -> {
            String t = field.getText().toString().trim();
            if (t.isEmpty()) return;
            send(i.reply, t);
            getContext().getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            requestFocus();
            body.removeView(box);
        };
        sendButton.setOnClickListener(v -> go.run());
        field.setOnEditorActionListener((v, a, e) -> { go.run(); return true; });
        box.addView(field, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        box.addView(sendButton, new LinearLayout.LayoutParams(px(48), px(48)));
        body.addView(box);
        field.requestFocus();
        getContext().getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(field, 0);
    }
}
