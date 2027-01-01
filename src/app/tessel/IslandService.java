package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

/**
 * Draws Tessel over every app (only an accessibility service may): the island, and a strip along the status bar
 * whose pull-down opens Tessel's notification panel in place of Android's. It reads nothing on screen but which app
 * is in front (the island hides inside the playing app, as on iOS). Turned on in Settings > Accessibility.
 */
public class IslandService extends AccessibilityService {
    private Island island;
    private Shade shade;
    private View strip;
    private WindowManager wm;
    /** Whether the service runs: while it doesn't, Android's pull-down must stay usable. */
    static volatile boolean alive;
    /** The running service, for Sender (it taps Send in Signal or WhatsApp); null when off. */
    static volatile IslandService self;

    /** Shizuku came up, or allowed Tessel: turn Android's pull-down off, Tessel's panel takes its place. */
    private final rikka.shizuku.Shizuku.OnBinderReceivedListener onShizuku = () -> {
        if (panelOn(this)) { Shell.run(Shell.BLOCK, null); own(true); }
    };
    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener onAllowed = (code, result) -> {
        if (result == android.content.pm.PackageManager.PERMISSION_GRANTED && panelOn(this)) { Shell.run(Shell.BLOCK, null); own(true); }
    };
    /** Shizuku went away: its guard (Shell.BLOCK) gives Android its pull-down back, so Tessel's strip steps aside. */
    private final rikka.shizuku.Shizuku.OnBinderDeadListener onShizukuDead = () -> own(false);
    /** Tessel's strip takes the pull-down: only while Shizuku keeps Android's off. */
    private boolean owned;

    /** Pref "tools_panel" (on by default): Réglages › Hub et notifications can give Android its pull-down back. */
    static boolean panelOn(android.content.Context c) {
        return c.getSharedPreferences("tessel", 0).getBoolean("tools_panel", true) && Shell.ready();
    }

    /** The switch in the settings, at once: Android's pull-down off and Tessel's strip, or the reverse. */
    void panel(boolean on) {
        if (!Shell.ready()) return;
        Shell.run(on ? Shell.BLOCK : Shell.RELEASE, null);
        own(on);
        if (!on && shade != null && shade.isOpen()) shade.hide();
    }

    private void own(boolean on) {
        owned = on;
        if (strip != null) strip.setVisibility(on && !shade.isOpen() ? View.VISIBLE : View.GONE);
    }

    @Override protected void onServiceConnected() {
        alive = true;
        Body.start(this); // the steps keep counting while the island runs
        self = this;
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS // Sender finds Send by its id
                | android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS; // Tessel's volume
        setServiceInfo(info);
        Ui.res = getResources();
        rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(onShizuku);
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(onAllowed);
        rikka.shizuku.Shizuku.addBinderDeadListener(onShizukuDead);
        wm = getSystemService(WindowManager.class);
        shade = new Shade(this, wm);
        shade.onToggle = () -> strip.setVisibility(owned && !shade.isOpen() ? View.VISIBLE : View.GONE);
        addStrip(); // before the island, so the island stays on top of it and keeps its taps
        own(panelOn(this)); // without Shizuku, or turned off, Android's own pull-down stays
        island = new Island(this, wm);
        island.start();
        volume = new Volume(this);
        volume.start();
    }

    private Volume volume;

    @Override protected boolean onKeyEvent(android.view.KeyEvent e) {
        return volume != null && volume.onKeyEvent(e);
    }

    /**
     * The status bar's height across the top. A pull of a few dp opens the panel; if Android's own shade also took
     * the gesture (it does when its pull-down isn't turned off), it is sent away so only Tessel's remains.
     */
    private void addStrip() {
        float dp = getResources().getDisplayMetrics().density;
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int h = id > 0 ? getResources().getDimensionPixelSize(id) : Math.round(28 * dp);
        strip = new View(this);
        strip.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            boolean opened;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        opened = false; // nothing slow here: a stall lets Android take the pull-down (ACTION_CANCEL)
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!opened && e.getRawY() - downY > 8 * dp) {
                            opened = true;
                            shade.show();
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        if (opened) v.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE), 150);
                        break;
                }
                return true;
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        wm.addView(strip, lp);
    }

    /**
     * Scroll events, asked for only while a limited app is in front (Limits): every app sends them to a service that
     * listens, so the rest of the time nobody pays for them.
     */
    void scrolls(boolean on) {
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int types = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | (on ? AccessibilityEvent.TYPE_VIEW_SCROLLED : 0);
        if (info.eventTypes == types) return;
        info.eventTypes = types;
        setServiceInfo(info);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) { Limits.scrolled(this, event.getPackageName()); return; }
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String front = frontApp();
        if (island != null) island.setForeground(front);
        Limits.front(this, front);
        if (front != null && Badges.count(front) > 0) Badges.opened(this, front);
    }

    /** The package of the app window in use (not the keyboard or a system panel), or null. */
    private String frontApp() {
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive()) continue;
            AccessibilityNodeInfo root = w.getRoot();
            return root == null ? null : String.valueOf(root.getPackageName());
        }
        return null;
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (island != null) island.onConfigurationChanged(); // hidden in landscape
        if (shade != null) shade.reopen(); // in the new theme or orientation
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(android.content.Intent intent) {
        release();
        return super.onUnbind(intent);
    }

    /** Gives Android its pull-down back (the service is going): otherwise the phone would have none. */
    private void release() {
        if (!alive) return;
        alive = false;
        rikka.shizuku.Shizuku.removeBinderReceivedListener(onShizuku);
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(onAllowed);
        rikka.shizuku.Shizuku.removeBinderDeadListener(onShizukuDead);
        if (Shell.ready()) Shell.run(Shell.RELEASE, null);
    }

    @Override public void onDestroy() {
        self = null;
        release();
        if (shade != null) shade.hide();
        if (strip != null && strip.getParent() != null) wm.removeView(strip);
        if (island != null) island.stop();
        island = null;
        if (volume != null) volume.stop();
        volume = null;
        super.onDestroy();
    }
}
