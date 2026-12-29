package app.tessel;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Opale's alphabet, in Tessel's colours: letters down the right edge; sliding a finger along them jumps the list,
 * with a tick per letter, the letters around the finger swell and lean out in a wave, the picked one large beside it.
 */
final class Index extends View {
    private List<String> letters = new ArrayList<>();
    private final Consumer<String> jump;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float fingerY = -1, wave; // wave: 0 at rest, 1 while touched
    private int picked = -1;
    private int here = -1; // the letter of the rows at the top of the list, lit as it scrolls
    private ValueAnimator anim;

    Index(Context c, Consumer<String> jump) {
        super(c);
        this.jump = jump;
        dp = c.getResources().getDisplayMetrics().density;
        paint.setTextAlign(Paint.Align.CENTER);
        setContentDescription(L.t("Index alphabétique"));
    }

    void setLetters(List<String> l) {
        letters = l;
        spoken = 0;
        setImportantForAccessibility(l.isEmpty() ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES);
        invalidate();
    }

    private int spoken; // TalkBack's letter: swipe up or down on the index to move one letter and jump there

    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (letters.isEmpty()) return;
        info.setClassName(android.widget.SeekBar.class.getName());
        String at = letters.get(Math.min(spoken, letters.size() - 1));
        info.setStateDescription(at.equals(Home.FAV) ? "favoris" : L.t("lettre ") + at);
        info.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(
                android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, letters.size() - 1, spoken));
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        int to = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? spoken + 1
                : action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? spoken - 1 : -1;
        if (to < 0 || to >= letters.size()) return super.performAccessibilityAction(action, args);
        spoken = to;
        jump.accept(letters.get(to));
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
        return true;
    }

    /** The list scrolled: its top row's letter lights in the strip. */
    void follow(String letter) {
        int i = letters.indexOf(letter);
        if (i == here) return;
        // A light tick as each letter passes, not on the first one nor under the finger (which ticks on its own).
        if (here >= 0 && i >= 0 && picked < 0) Ui.buzz(this, HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
        here = i;
        invalidate();
    }

    private float step() {
        float room = getHeight() - getPaddingTop() - getPaddingBottom();
        return Math.min(18 * dp, (room - 16 * dp) / Math.max(1, letters.size()));
    }

    private float top() {
        float room = getHeight() - getPaddingTop() - getPaddingBottom();
        return getPaddingTop() + (room - step() * letters.size()) / 2f;
    }

    private float x0() { return getWidth() - 16 * dp; }

    @Override protected void onDraw(Canvas c) {
        float step = step(), top = top(), x = x0();
        paint.setTypeface(Ui.face(500));
        for (int i = 0; i < letters.size(); i++) {
            float y = top + step * (i + 0.5f);
            float d = fingerY < 0 ? 99 : Math.abs(y - fingerY) / step;
            float w = Math.max(0, 1 - d / 4f) * wave; // the wave spans about four letters each way
            float bump = (float) Math.sin(w * Math.PI / 2);
            paint.setTextSize(12 * dp * (1 + 0.8f * bump));
            boolean lit = picked >= 0 ? i == picked : i == here; // the finger's letter while touched, the list's otherwise
            paint.setFakeBoldText(lit);
            paint.setColor(lit ? Tile.ACCENT : bump > 0 ? Tile.ink : Tile.dim);
            c.drawText(letters.get(i), x - 46 * dp * bump, y + paint.getTextSize() * 0.35f, paint);
        }
        if (picked >= 0 && wave > 0) {
            paint.setTextSize(44 * dp);
            paint.setFakeBoldText(false);
            paint.setColor(Tile.ink);
            paint.setAlpha((int) (255 * Math.min(1, wave)));
            float y = Math.max(44 * dp, Math.min(getHeight() - 8 * dp, fingerY + 16 * dp));
            c.drawText(letters.get(picked), x - 104 * dp, y, paint);
            paint.setAlpha(255);
        }
    }

    private void animateWave(float to) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(wave, to).setDuration(to > 0 ? Ui.T_TOUCH : Ui.T_CLOSE);
        anim.setInterpolator(Ui.SPRING);
        anim.addUpdateListener(a -> {
            wave = (float) a.getAnimatedValue();
            if (to == 0 && wave == 0) {
                fingerY = -1;
                picked = -1;
            }
            invalidate();
        });
        anim.start();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (letters.isEmpty()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Only the strip takes a touch; the rest of this wide view lets the rows have it.
                if (e.getX() < x0() - 18 * dp) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                animateWave(1f);
                // fall through
            case MotionEvent.ACTION_MOVE:
                fingerY = e.getY();
                int i = Math.max(0, Math.min(letters.size() - 1, (int) ((fingerY - top()) / step())));
                if (i != picked) {
                    picked = i;
                    Ui.buzz(this, HapticFeedbackConstants.CLOCK_TICK);
                    jump.accept(letters.get(i));
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animateWave(0f);
                return true;
        }
        return true;
    }
}
