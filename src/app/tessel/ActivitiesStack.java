package app.tessel;

import android.view.MotionEvent;

/**
 * The activity card's stack: a swipe up or down shows the next one. See ActivitiesBase.
 */
abstract class ActivitiesStack extends ActivitiesMessages {
    ActivitiesStack(Home h) { super(h); }

    private float y0;
    private boolean swiping;
    private float x0;

    // ---------- The stack: a swipe up or down shows the next one ----------

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        track(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); swiping = false; }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && shown.size() > 1 && !swiping && !scrubbing) {
            float dy = e.getRawY() - y0, dx = e.getRawX() - x0;
            if (Math.abs(dy) > Ui.slop(this) && Math.abs(dy) > 1.5f * Math.abs(dx)) { swiping = true; Ui.stop(frame); y0 = e.getRawY(); }
        }
        return swiping;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        track(e);
        if (!swiping) return true;
        float dy = e.getRawY() - y0;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                frame.setTranslationY(dy * 0.6f);
                frame.setAlpha(1 - Math.min(0.6f, Math.abs(dy) / px(160)));
                Ui.detent(this, Math.abs(dy) > px(36));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                velocity.computeCurrentVelocity(1000);
                float v = velocity.getYVelocity();
                boolean go = e.getActionMasked() == MotionEvent.ACTION_UP && (Math.abs(dy) > px(36) || Math.abs(v) > 800 * dp);
                swiping = false;
                Ui.detentEnd(this);
                if (go) {
                    int by = (dy != 0 ? dy : v) < 0 ? 1 : -1; // up: the next one comes from below
                    step(by);
                    Ui.done(this);
                    frame.setTranslationY(by * px(24));
                }
                Ui.settle(frame, true, 0, v, null); // first: settle stops every animation of the frame, the fade below included
                frame.animate().alpha(1).setDuration(Ui.T_OPEN).start();
                break;
            }
        }
        return true;
    }
}
