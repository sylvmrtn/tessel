package app.tessel;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The search bar, Tessel's centre piece: a pill with a dot-matrix mark on the left that turns into the command being
 * typed (a red @, #, +…), the command's name in small caps on the right, and example commands drifting through the
 * hint while it waits.
 */
final class Bar extends LinearLayout {
    static final int HEIGHT_DP = 56;
    private static final String[] HINTS = {
            "Que veux-tu faire ?", "@marie on mange ensemble ?", "+10 minuteur", "-acheter du pain",
            "!une idée", "12 × 3 + 4", "?que voir à Bordeaux", "#maman", ":7h30 marche",
    };

    final EditText field;
    private final Mark mark;
    private final View os;
    private final TextView mode;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float focus; // 0 idle, 1 focused: the outline brightens
    private int hint;
    private android.graphics.drawable.Drawable face; // the full surface, kept while the size and theme hold
    private int faceBg;

    Bar(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(px(14), 0, px(10), 0);

        mark = new Mark(c); // shown only while a command is typed: at rest, a plain field
        mark.setVisibility(GONE);
        addView(mark, new LayoutParams(px(34), px(34)));

        // At rest, GrapheneOS's small mark where the command's sign goes: quiet, in the hint's grey.
        android.graphics.drawable.Drawable logo = AppIcon.grapheneLogo(c);
        os = new View(c);
        if (logo != null) {
            logo.setTint(Tile.dim);
            os.setBackground(logo);
        } else os.setVisibility(GONE);
        os.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams ol = new LayoutParams(px(24), px(24)); // matches the send arrow's drawn size (44dp less 2×10 padding)
        ol.leftMargin = px(1);
        addView(os, ol);

        field = new EditText(c);
        field.setHint(L.t(HINTS[0]));
        field.setSingleLine();
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); // the keyboard keeps nothing typed here
        field.setAccessibilityDelegate(new AccessibilityDelegate() { // one name for TalkBack, not the drifting examples
            @Override public void onInitializeAccessibilityNodeInfo(android.view.View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setHintText(L.t("Rechercher ou commander"));
            }
        });
        field.setTextColor(Tile.ink);
        field.setHintTextColor(Tile.dim);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        field.setBackground(null);
        field.setPadding(px(8), 0, px(8), 0);
        field.setEllipsize(TextUtils.TruncateAt.END);
        addView(field, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));

        // Clears what is typed, as iOS's field does: shown only while there is text.
        Today.Icon clear = new Today.Icon(c, "close", false);
        clear.tint = Tile.dim;
        clear.setPadding(px(12), px(12), px(12), px(12));
        clear.setContentDescription(L.t("Effacer"));
        clear.setVisibility(GONE);
        clear.setOnClickListener(v -> field.setText(""));
        addView(clear, new LayoutParams(px(44), px(44)));
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(android.text.Editable e) { clear.setVisibility(e.length() > 0 ? VISIBLE : GONE); }
        });

        mode = new TextView(c);
        mode.setTypeface(Ui.face(500));
        mode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13); // lowercase, as everywhere else in Tessel
        mode.setTextColor(Tile.dim); // the sign on the left is the red one
        addView(mode);

        // The return arrow: sends what is typed, as the keyboard's Go key does.
        Today.Icon enter = new Today.Icon(c, "enter", false);
        enter.tint = Tile.dim;
        enter.setPadding(px(10), px(10), px(10), px(10));
        enter.setContentDescription(L.t("Valider"));
        enter.setOnClickListener(v -> field.onEditorAction(EditorInfo.IME_ACTION_GO));
        addView(enter, new LayoutParams(px(44), px(44)));

        field.setOnFocusChangeListener(null); // Home sets its own; the outline follows through onFocus()
    }

    private int px(float v) { return Math.round(v * dp); }

    /** Home calls this from its focus listener: the outline brightens while typing. */
    void onFocus(boolean has) {
        ValueAnimator a = ValueAnimator.ofFloat(focus, has ? 1 : 0).setDuration(Ui.T_FADE);
        a.addUpdateListener(v -> {
            focus = (float) v.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    /** What the typed text is: its prefix glyph (0 for none) and its name, or none for a plain search. */
    void setMode(char glyph, String name) {
        mark.glyph = glyph;
        mark.setVisibility(glyph == 0 ? GONE : VISIBLE);
        if (os.getBackground() != null) os.setVisibility(glyph == 0 ? VISIBLE : GONE);
        mark.invalidate();
        mode.setText(name == null ? "" : name);
    }

    /** An example as the bar shows it: in the owner's signs, or the plain question when its command is gone. */
    private String shown(int i) {
        String e = Commands.example(getContext(), L.t(HINTS[i]));
        return e == null ? L.t(HINTS[0]) : e;
    }

    private final Runnable drift = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            // Examples only while the bar waits for a word, and not over Home's own hints ("Autre tâche"): the home at rest stays still.
            if (field.getText().length() == 0 && field.hasFocus() && java.util.stream.IntStream.range(0, HINTS.length).mapToObj(Bar.this::shown).anyMatch(String.valueOf(field.getHint())::equals)
                    && Setup.on(getContext().getSharedPreferences("tessel", 0), "bar_hints")) {
                hint = (hint + 1) % HINTS.length;
                // Only the hint's colour fades: the field's own alpha would draw it through an offscreen layer each frame.
                ValueAnimator out = ValueAnimator.ofFloat(1f, 0f).setDuration(Ui.T_FADE);
                out.addUpdateListener(v -> field.setHintTextColor(Tile.dim & 0x00FFFFFF | Math.round((Tile.dim >>> 24) * (float) v.getAnimatedValue()) << 24));
                // A slow fade needs no 120 Hz: asking for 30 lets the screen drop its rate while nothing else moves.
                boolean slow = android.os.Build.VERSION.SDK_INT >= 35; // the API exists from Android 15
                if (slow) field.setRequestedFrameRate(30f);
                out.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator x) {
                        field.setHint(shown(hint));
                        out.removeAllListeners();
                        out.addListener(new android.animation.AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(android.animation.Animator y) {
                                if (slow) field.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
                            }
                        });
                        out.setFloatValues(0f, 1f);
                        out.start();
                    }
                });
                out.start();
            }
            postDelayed(this, 3800);
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postDelayed(drift, 3800);
    }

    /** The examples drift only while the home shows: not behind an app, nor with the screen off. */
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        removeCallbacks(drift);
        if (visibility == VISIBLE) postDelayed(drift, 3800);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(drift);
        super.onDetachedFromWindow();
    }

    /** Back to the plain hint when the bar is used, so the example never reads as typed text. */
    void resetHint() {
        hint = 0;
        field.setHint(L.t(HINTS[0]));
        field.setAlpha(1f);
    }

    @Override protected void onDraw(Canvas c) {
        float r = getHeight() / 2f;
        rect.set(0, 0, getWidth(), getHeight());
        if (Tile.soft) { // full surfaces: the bar lit from above, as the buttons
            if (face == null || faceBg != Tile.bg || face.getBounds().width() != getWidth() || face.getBounds().height() != getHeight()) {
                face = Tile.outline(r, 0);
                faceBg = Tile.bg; // a theme change redraws it in the new colours
                face.setBounds(0, 0, getWidth(), getHeight());
            }
            face.draw(c);
        } else {
            paint.setStyle(Paint.Style.STROKE); // an outlined pill; a faint fill while typing
            paint.setStrokeWidth(1.5f * dp);
            paint.setColor(Tile.edge); // the launcher's main control: the marked edge, as what floats
            rect.inset(0.75f * dp, 0.75f * dp);
            c.drawRoundRect(rect, r, r, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        if (focus > 0) {
            paint.setColor(Tile.ink);
            paint.setAlpha((int) (255 * 0.05f * focus));
            c.drawRoundRect(rect, r, r, paint);
            paint.setAlpha(255);
        }
    }

    /** The mark: a magnifier line icon, or the command's sign in the accent. */
    private final class Mark extends View {
        char glyph;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Mark(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Tile.bg);
            c.drawCircle(cx, cy, s / 2, p);
            if (glyph != 0) {
                p.setColor(Tile.ACCENT);
                p.setTypeface(Ui.face(500));
                p.setTextSize(s * 0.48f);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(String.valueOf(glyph), cx, cy - (p.ascent() + p.descent()) / 2, p);
                return;
            }
            p.setColor(Tile.ink);
            p.setStrokeWidth(1.6f * dp);
            Icons.draw(c, "search", cx, cy, s * 0.5f, p);
        }
    }
}
