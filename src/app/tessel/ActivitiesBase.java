package app.tessel;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.session.MediaController;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The activity card, in layers (ActivitiesBase, ActivitiesMusic, ActivitiesClock, ActivitiesApps,
 * ActivitiesMessages, ActivitiesStack, then Activities), each extending the one before. This one holds what they share
 * (the card, its rows and buttons) and, at the end, the methods they call that are written in a layer above.
 */
abstract class ActivitiesBase extends FrameLayout {
    ActivitiesBase(Home h) { super(h); }

    static final String CALL = "call", TIMER = "timer", MUSIC = "music", ALARM = "alarm", WATCH = "watch", REC = "rec", NAV = "nav", MSG = "msg", TV = "tv";
    /** Most pressing first: a new one higher up comes to the front by itself. Messages are one window per conversation. */
    static final String[] ORDER = {CALL, ALARM, TIMER, NAV, REC, WATCH, MSG, TV, MUSIC};
    static final int HEIGHT_DP = 72;

    Home home;
    SharedPreferences prefs;
    float dp;
    LinearLayout card;
    FrameLayout frame;
    View progress;
    LinearLayout dots;
    final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    StatusBarNotification call, timer, alarm, watch, rec, nav, tv;
    List<String> shown = new ArrayList<>();
    String front;
    /** Tessel is not in front: nothing to redraw each second. */
    boolean paused;
    TextView big;
    /** The next title may scroll (music playing). */
    boolean scroll;
    /** Opened (a touch and hold): the whole player, or the timer's buttons with their names. */
    boolean opened;
    /** Where the views of the card's first row go: the card itself, or its top row when opened. */
    LinearLayout into;
    /** The card's colour: Tessel's accent, or the artwork's (Réglages › Personnalisation). */
    int tint;
    final Runnable tick = new Runnable() {
        @Override public void run() {
            handler.removeCallbacks(this);
            if (getVisibility() != VISIBLE || paused || !ticks()) return;
            draw(false);
            handler.postDelayed(this, 1000);
        }
    };

    int px(float v) { return Math.round(v * dp); }

    /** Whether the card holds something (covered or not): the home keeps its room. */
    boolean has() { return front != null; }

    void step(int by) {
        if (shown.size() < 2) return;
        int i = (shown.indexOf(front) + by + shown.size()) % shown.size();
        front = shown.get(i);
        draw(true);
        if (!paused) handler.post(tick); // a window with a time: it counts again
    }

    /** A row under the card's first row (the reply field). */
    LinearLayout namedRow() {
        LinearLayout row = new LinearLayout(getContext());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rl.topMargin = px(opened ? 12 : 8);
        card.addView(row, rl);
        return row;
    }

    /** The notification's picture (a person, a turn arrow), or its app's icon. */
    android.graphics.drawable.Drawable picture(StatusBarNotification sbn, android.graphics.drawable.Drawable own) {
        if (own != null) return own;
        try { return home.getPackageManager().getApplicationIcon(sbn.getPackageName()); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return null; }
    }

    /** The notification's own picture, or for a message the contact's; null without one. */
    android.graphics.drawable.Drawable own(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        android.graphics.drawable.Drawable d = Hub.picture(home, n.getLargeIcon());
        if (d != null) return d;
        if (Notification.CATEGORY_MESSAGE.equals(n.category) || n.extras.containsKey(Notification.EXTRA_MESSAGES)) { // an SMS app that sends no picture
            CharSequence who = Badges.with(n);
            d = Hub.picture(home, Hub.notificationPhoto(home, n, who == null ? null : who.toString()));
        }
        return d;
    }

    void lead(View v, int sizeDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(sizeDp), px(sizeDp));
        l.rightMargin = px(12);
        into.addView(v, l);
    }

    void words(CharSequence title, CharSequence sub) {
        LinearLayout w = new LinearLayout(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title == null ? "" : title, opened ? 17 : 15, Tile.ink);
        t.setTypeface(Ui.face(500));
        if (scroll && Setup.on(prefs, "act_marquee")) { // a title too long scrolls by, as on a car radio, three times a track
            t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
            t.setMarqueeRepeatLimit(3);
            t.setHorizontalFadingEdgeEnabled(true);
            t.setSelected(true);
        }
        w.addView(t);
        if (!TextUtils.isEmpty(sub)) {
            big = text(sub, 13, Tile.dim);
            w.addView(big);
        }
        into.addView(w, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    TextView text(CharSequence s, float sp, int color) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Ui.face(400));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** A 48 dp round button, at the thumb's side; tint 0: ink on the tile's grey. */
    void button(String icon, String say, int tint, Runnable go) {
        Today.Icon b = new Today.Icon(getContext(), icon, false);
        b.tint = tint != 0 ? Color.WHITE : Tile.ink;
        b.setPadding(px(14), px(14), px(14), px(14));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(tint != 0 ? tint : Tile.line);
        b.setBackground(g);
        b.setContentDescription(say);
        // Stopping something or marking it read is a decision: a firm confirm. Play, skip, lap: a light key tap.
        boolean decides = icon.equals("stop") || icon.equals("check");
        b.setOnClickListener(v -> {
            Ui.buzz(v, decides ? android.view.HapticFeedbackConstants.CONFIRM : android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            go.run();
        });
        into.addView(b, buttonLp());
    }

    LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(48), px(48));
        l.leftMargin = px(8);
        return l;
    }

    // ---------- Called here, written in a part above ----------

    abstract void start();
    abstract void stop();
    abstract void pick(List<MediaController> list);
    abstract void refresh();
    abstract boolean ticks();
    abstract void draw(boolean all);
    abstract void open();
    abstract void send(PendingIntent pi);
}
