package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tessel's tools panel, in place of Android's shade: a pull from the top edge drops it over any app. A grid of tools
 * (four columns; each tool one, two or four wide) that the person arranges: "Modifier" (or a long press on a tool)
 * shows a remove badge on each (a tap changes its width), a drag reorders, and the tools not in use wait below to be added.
 * Closes with Back, a swipe up on its handle, or by opening something. Notifications live in the hub.
 */
final class Shade extends ShadeEdit {
    Shade(AccessibilityService s, WindowManager wm) {
        service = s;
        this.wm = wm;
        dp = s.getResources().getDisplayMetrics().density;
        CameraManager cm = s.getSystemService(CameraManager.class);
        try {
            for (String id : cm.getCameraIdList())
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { torchId = id; break; }
            cm.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override public void onTorchModeChanged(String id, boolean on) {
                    if (id.equals(torchId)) torch = on;
                }
            }, null);
        } catch (CameraAccessException | RuntimeException ignored) {
        }
    }

    boolean isOpen() { return open; }

    void show() {
        if (open) return;
        open = true;
        Today.learned(service, "panel");
        Tile.theme(service);
        if (ui == null) ui = new android.view.ContextThemeWrapper(service, R.style.Home);
        try {
            build();
        } catch (RuntimeException e) { // a panel bug must not take the island and the volume HUD down with it
            android.util.Log.e("Tessel", "panel", e);
            open = false;
            toast(L.t("Les outils n'ont pas pu s'ouvrir, réessaie"));
            return;
        }
        probe();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        wm.addView(root, lp);
        int h = service.getResources().getDisplayMetrics().heightPixels;
        root.setTranslationY(-h);
        sliding = true;
        Ui.settle(root, true, 0, 0, () -> { sliding = false; if (stale) later(); });
        if (onToggle != null) onToggle.run();
    }

    /** Redraws an open panel at once (the theme changed under it). */
    void reopen() {
        if (!open) return;
        if (root.getParent() != null) wm.removeView(root);
        open = false;
        show();
        Ui.stop(root);
        sliding = false;
        root.setTranslationY(0);
    }

    void hide() { hide(0); }

    /** velocity: the finger's (px/s, upward is negative) when a swipe closes it. */
    void hide(float velocity) {
        if (!open) return;
        open = false;
        editing = false;
        pop = null;
        sliding = false; // a slide cut short never calls its end
        View r = root;
        Ui.settle(r, true, -r.getHeight(), velocity, () -> { if (r.getParent() != null) wm.removeView(r); });
        if (onToggle != null) onToggle.run();
    }

    private void build() {
        int slop = android.view.ViewConfiguration.get(service).getScaledTouchSlop();
        root = new FrameLayout(ui) {
            private float y0;
            private boolean dragging, fromFoot;
            private android.view.VelocityTracker vt;

            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    if (pop != null) closePop(); else hide();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }

            // Swiped up (on the handle, or anywhere once the list is at its end): the panel follows and goes.
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (pop != null) return false; // the popup keeps its touches: no swipe closes the panel under it
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        y0 = e.getRawY();
                        dragging = false;
                        fromFoot = y0 > getHeight() - foot.getHeight();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (y0 - e.getRawY() > slop && (fromFoot || atEnd())) dragging = true;
                        break;
                }
                return dragging;
            }

            @Override public boolean onTouchEvent(MotionEvent e) {
                float dy = Math.min(0, e.getRawY() - y0);
                if (vt == null) vt = android.view.VelocityTracker.obtain();
                vt.addMovement(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        setTranslationY(dy);
                        if (dragging) Ui.detent(this, dy < -getHeight() * Ui.COMMIT);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        vt.computeCurrentVelocity(1000);
                        float v = vt.getYVelocity();
                        vt.recycle();
                        vt = null;
                        Ui.detentEnd(this);
                        if (!dragging) hide(); // a tap on the handle closes too
                        else if (dy < -getHeight() * Ui.COMMIT || v < -Ui.flick(this)) { Ui.done(this); hide(Math.min(0, v)); }
                        else Ui.settle(this, true, 0, v, null);
                        dragging = false;
                        break;
                }
                return true;
            }
        };
        root.setBackgroundColor(Tile.bg);
        int top = statusBar(), bottom = navBar();

        scroll = new android.widget.ScrollView(ui);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(px(16), top + px(10), px(16), px(40) + bottom);
        box = new LinearLayout(ui);
        box.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(box);
        root.addView(scroll);

        // The handle: a swipe up (or a tap) on it closes the panel.
        foot = new LinearLayout(ui);
        foot.setGravity(Gravity.CENTER);
        foot.setBackgroundColor(Tile.bg);
        foot.setPadding(0, px(14), 0, bottom + px(10));
        View grip = new View(ui);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.dim);
        g.setCornerRadius(px(3));
        grip.setBackground(g);
        foot.addView(grip, new LinearLayout.LayoutParams(px(44), px(5)));
        foot.setClickable(true); // its touches reach the root's onTouchEvent: a tap or a swipe up closes
        foot.setContentDescription(L.t("Fermer le panneau"));
        root.addView(foot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        redraw();
    }

    /** The list is at its end. (ScrollView.canScrollVertically leaves out its bottom padding, so it says so too early.) */
    private boolean atEnd() {
        int max = box.getHeight() + scroll.getPaddingTop() + scroll.getPaddingBottom() - scroll.getHeight();
        return scroll.getScrollY() >= max - 1;
    }

    private int statusBar() {
        int id = service.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? service.getResources().getDimensionPixelSize(id) : px(28);
    }

    private int navBar() {
        int id = service.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? service.getResources().getDimensionPixelSize(id) : px(24);
    }

    /** Rebuilds the panel's content, keeping where it was scrolled. */
    void redraw() {
        int y = scroll.getScrollY();
        box.removeAllViews();
        box.addView(header());
        java.util.List<String[]> list = tools();
        box.addView(grid(list));
        if (list.isEmpty() && !editing) {
            TextView t = text(L.t("Aucun outil"), 15, Tile.dim);
            t.setPadding(px(4), px(8), 0, 0);
            box.addView(t);
        }
        if (editing) box.addView(shelf(list));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    /** The status line (time, date; network, battery), then "outils" and on the right Modifier (a pencil) or Terminé (a check). */
    private View header() {
        LinearLayout head = new LinearLayout(ui);
        head.setOrientation(LinearLayout.VERTICAL);
        LinearLayout status = new LinearLayout(ui);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(px(4), 0, px(4), px(6));
        android.widget.TextClock clock = new android.widget.TextClock(ui);
        clock.setFormat24Hour(Ui.h24 ? "HH:mm" : "h:mm"); // as chosen in Personnalisation, whatever the phone says
        clock.setFormat12Hour(Ui.h24 ? "HH:mm" : "h:mm");
        clock.setTextColor(Tile.ink);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        clock.setTypeface(Ui.face(600));
        status.addView(clock);
        TextView date = text("  " + new java.text.SimpleDateFormat("EEE d MMM", L.locale()).format(new java.util.Date()).replace(".", ""), 15, Tile.dim);
        date.setSingleLine();
        status.addView(date); // the date keeps its room; the network name gives way
        String net = network(), power = battery();
        TextView right = text(net.isEmpty() ? power : net + " · " + power, 15, Tile.dim);
        right.setSingleLine();
        right.setEllipsize(android.text.TextUtils.TruncateAt.END);
        right.setGravity(Gravity.END);
        right.setPadding(px(12), 0, 0, 0);
        status.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(status);
        LinearLayout bar = new LinearLayout(ui);
        head.addView(bar);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(4), px(6), 0, px(16));
        TextView title = text(L.t("outils"), 34, Tile.ink);
        title.setTypeface(Ui.face(700));
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Today.Icon b = new Today.Icon(ui, editing ? "check" : "pencil", false);
        b.tint = editing ? Tile.onAccent : Tile.ink;
        b.setPadding(px(13), px(13), px(13), px(13));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(editing ? Tile.ACCENT : Tile.bg);
        if (!editing) bg.setStroke(Math.max(1, Math.round(dp)), Tile.line); // round controls: outlined, the accent when on
        b.setBackground(editing || !Tile.soft ? bg : Tile.outline(px(99), 0));
        b.setContentDescription(editing ? L.t("Terminer") : L.t("Modifier les outils"));
        b.setOnClickListener(v -> { editing = !editing; redraw(); });
        bar.addView(b, new LinearLayout.LayoutParams(px(48), px(48)));
        return head;
    }

    GradientDrawable panel() {
        return Tile.outline(px(18), 0);
    }
}
