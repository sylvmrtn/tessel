package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Color;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import app.tessel.Island.Pill;

/**
 * The island, in layers (IslandBase, IslandPlayer, IslandTimer, IslandAlerts, then Island), each extending the one
 * before. This one holds what they share (the service, the camera hole's place, the colours) and, at the end, the methods
 * they call that are written in a layer above. Fields the constructor sets once are not final: they live in the layers.
 */
abstract class IslandBase {
    static final long LINGER = 10_000;

    AccessibilityService service;
    WindowManager wm;
    final Handler handler = new Handler(Looper.getMainLooper());
    float dp;
    int screenW, holeX, holeY;
    /** The camera hole's lower edge on screen (0 when unknown): the open banner's text starts below it. */
    int holeBottom, holeR;
    /** The screen's own corner radius in px (Pixel 10a: 115, a true arc), 0 when Android does not say. */
    int screenR;
    Pill pill;
    // A short notice (ringer mode, "no room left"…) in a widened compact pill, as iOS shows Silent Mode.
    static Island current;
    TextView noticeText;
    boolean notice;
    String foreground;
    boolean added, expanded, covered;
    android.service.notification.StatusBarNotification alert;
    // A call in progress (answered or outgoing): a compact pill with the caller and a green wave until it ends.
    android.service.notification.StatusBarNotification ongoing;
    /** Tessel's accent (Réglages › Style), on the island's black: the fill, and a version readable as text. */
    int accentFill() { return service.getSharedPreferences("tessel", 0).getInt("accent", 0xFFD71921); }
    int accentInk() { return Tile.readable(accentFill(), Color.BLACK); }
    /** Tessel's night ink, dim and plate: the island is black in either theme, like the camera it sits around. */
    static final int INK = 0xFFF2F2F2, DIM = 0xFF8A8A8A, PLATE = 0xFF242424;
    // iOS's island opens on a lively spring: a small overshoot, then it settles.
    static final android.view.animation.Interpolator JELLY = Ui.JELLY;

    /** How long ago a banner's notification came, as iOS says it: "maintenant", "il y a 4 min", else its time. */
    static String age(long posted) {
        long min = (System.currentTimeMillis() - posted) / 60_000;
        return min < 1 ? L.t("maintenant") : min < 60 ? String.format(L.locale(), L.t("il y a %d min"), min) : clock24(posted);
    }

    private static String clock24(long t) {
        return new java.text.SimpleDateFormat(Ui.hm(), java.util.Locale.FRANCE).format(new java.util.Date(t));
    }

    /** The band's right side: the group a message comes from, or how many are waiting; empty otherwise. */
    static CharSequence context(android.os.Bundle x) {
        CharSequence group = x.getCharSequence(android.app.Notification.EXTRA_CONVERSATION_TITLE);
        if (x.getBoolean(android.app.Notification.EXTRA_IS_GROUP_CONVERSATION) && !TextUtils.isEmpty(group)) return group;
        android.os.Parcelable[] m = x.getParcelableArray(android.app.Notification.EXTRA_MESSAGES);
        return m != null && m.length > 1 ? m.length + " messages" : "";
    }

    static android.app.Person person(android.app.Notification n) {
        Object p = n.extras.get("android.callPerson");
        return p instanceof android.app.Person && ((android.app.Person) p).getIcon() != null ? (android.app.Person) p : null;
    }

    private android.graphics.drawable.Drawable appIcon(String pkg) {
        try {
            return service.getPackageManager().getApplicationIcon(pkg);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** An app's name as the launcher shows it. */
    CharSequence appName(String pkg) {
        try {
            android.content.pm.PackageManager pm = service.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }
    static final float INSET = 10; // dp from the top and the sides when open, as on iPhone

    /** A round button of the home's cards: a line icon on a disc. */
    Today.Icon round(Context c, String icon, int fill, int ink) {
        Today.Icon b = new Today.Icon(c, icon, false);
        b.tint = ink;
        int in = (int) (14 * dp);
        b.setPadding(in, in, in, in);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(fill);
        b.setBackground(g);
        Ui.pressFade(b);
        return b;
    }

    int onAccent() { return Tile.luminance(accentFill()) > 0.4 ? 0xFF111111 : Color.WHITE; }

    // ---------- Called here, written in a part above ----------

    abstract android.graphics.drawable.Drawable line(String name, int color);
    abstract void start();
    abstract void stop();
    abstract void pick(List<MediaController> list);
    abstract CharSequence said(boolean callShown, boolean timerShown);
    abstract boolean onCard(String kind);
    abstract void update();
    abstract void expand(boolean open);
    abstract void holdOpen();
    abstract int bigW();
    abstract TextView band(Context c, int color);
    abstract LinearLayout cameraBand(Context c, int side, TextView left, TextView right);
    abstract int cameraPad();
    abstract void layoutWindow(boolean open);
    abstract void openApp();
    abstract void send(android.app.PendingIntent pi);
    abstract android.graphics.drawable.Drawable icon(android.service.notification.StatusBarNotification sbn);
}
