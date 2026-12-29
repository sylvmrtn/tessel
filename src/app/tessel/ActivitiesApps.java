package app.tessel;

import android.app.Notification;
import android.graphics.Outline;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * The activity card's navigation and TV apps. See ActivitiesBase.
 */
abstract class ActivitiesApps extends ActivitiesClock {
    ActivitiesApps(Home h) { super(h); }

    /** Known navigation apps, for those that do not mark their notification as navigation. */
    static final java.util.Set<String> NAV_APPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "app.organicmaps", "app.comaps", "net.osmand", "net.osmand.plus", "com.generalmagic.magicearth"));
    /** Apps that say what is being watched: Trakt's check-in (title, "ends at", progress). */
    static final java.util.Set<String> TV_APPS = new java.util.HashSet<>(java.util.Arrays.asList("tv.trakt.trakt"));

    /** Navigation: the turn's arrow, the next manoeuvre large, the street under it, and its own stop. */
    void drawNav(boolean all) {
        if (!all) return;
        progress.setVisibility(GONE);
        Notification n = nav.getNotification();
        leadPicture(nav, false);
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), text = n.extras.getCharSequence(Notification.EXTRA_TEXT),
                sub = n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
        LinearLayout w = new LinearLayout(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title == null ? L.t("Navigation") : title, 19, Tile.ink);
        t.setTypeface(Ui.face(500));
        t.setSingleLine(false); // text() makes it one line: the instruction needs two
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        w.addView(t);
        String under = (text == null ? "" : text) + (TextUtils.isEmpty(sub) ? "" : (text == null ? "" : " · ") + sub);
        if (!under.isEmpty()) {
            TextView u = text(under, 15, Tile.dim); // the arrival time, read at a glance
            u.setSingleLine();
            u.setEllipsize(TextUtils.TruncateAt.END);
            w.addView(u);
        }
        into.addView(w, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        frame.setContentDescription(L.t("Navigation, ") + (title == null ? "" : title) + ", " + under);
        Notification.Action stop = action(nav, "arrêt", "stop", "terminer", "quitter", "fin"); // fr: matched
        if (stop != null) button("close", L.t("Arrêter la navigation"), 0, () -> send(stop.actionIntent));
    }

    /** A show being watched (Trakt): its picture, "En train de regarder", the show, the episode, and a ring for how far along. */
    void drawTv(boolean all) {
        Notification n = tv.getNotification();
        int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0), at = n.extras.getInt(Notification.EXTRA_PROGRESS, 0);
        float done = max > 0 ? Math.max(0f, Math.min(1f, at / (float) max)) : 0f;
        progress.setVisibility(GONE); // the ring says it
        if (!all) { if (tvRing != null) tvRing.set(done); return; }
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        String[] ep = episode(title);
        android.graphics.drawable.Icon big = n.getLargeIcon();
        if (big != null) { // the poster, upright as on the reference card
            ImageView p = new ImageView(getContext());
            p.setScaleType(ImageView.ScaleType.CENTER_CROP);
            p.setImageDrawable(big.loadDrawable(home));
            p.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(8)); }
            });
            p.setClipToOutline(true);
            p.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(50), px(72));
            l.rightMargin = px(14);
            into.addView(p, l);
        } else leadPicture(tv, false); // Trakt sends no poster: its icon
        LinearLayout w = new LinearLayout(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        TextView k = text(L.t("En train de regarder"), 13, Tile.dim);
        w.addView(k);
        TextView t = text(ep != null ? ep[0] : title == null ? "" : title, 19, Tile.ink);
        t.setTypeface(Ui.face(600));
        t.setEllipsize(TextUtils.TruncateAt.END);
        w.addView(t);
        String under = ep != null ? ep[1] + (TextUtils.isEmpty(text) ? "" : " · " + text) : TextUtils.isEmpty(text) ? "" : text.toString();
        if (!under.isEmpty()) {
            TextView u = text(under, 15, Tile.dim); // "S03E05 · Se termine à 17:21"
            u.setEllipsize(TextUtils.TruncateAt.END);
            w.addView(u);
        }
        into.addView(w, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        tvRing = new Ring(getContext());
        tvRing.set(done);
        tvRing.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(px(40), px(40));
        rl.leftMargin = px(10);
        into.addView(tvRing, rl);
        frame.setContentDescription(L.t("En train de regarder, ") + (ep != null ? ep[0] + ", " + ep[1] : title == null ? "" : title)
                + (TextUtils.isEmpty(text) ? "" : ", " + text) + (max > 0 ? ", " + Math.round(100 * done) + " %" : ""));
    }

    private Ring tvRing;

    /** Trakt's title, "Loups garous - S3 • E5", as {"Loups garous", "S03E05"}; null when it reads otherwise. */
    static String[] episode(CharSequence title) {
        if (title == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.+?)\\s+[-–]\\s+S(\\d+)\\s*•\\s*E(\\d+)\\s*$").matcher(title);
        if (!m.matches()) return null;
        return new String[]{m.group(1), String.format(Locale.ROOT, "S%02dE%02d", Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)))};
    }

    /** How far along, as a ring: a faint track and the part done in ink. */
    private static final class Ring extends View {
        private final android.graphics.Paint track = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG), arc;
        private final android.graphics.RectF box = new android.graphics.RectF();
        private float done;

        Ring(android.content.Context c) {
            super(c);
            float w = 3.5f * c.getResources().getDisplayMetrics().density;
            track.setStyle(android.graphics.Paint.Style.STROKE);
            track.setStrokeWidth(w);
            track.setColor(Tile.mix(Tile.ink, Tile.tile, 0.78f));
            arc = new android.graphics.Paint(track);
            arc.setColor(Tile.ink);
            arc.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }

        void set(float d) { if (d != done) { done = d; invalidate(); } }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float h = track.getStrokeWidth() / 2;
            box.set(h, h, getWidth() - h, getHeight() - h);
            c.drawOval(box, track);
            c.drawArc(box, -90, 360 * done, false, arc);
        }
    }
}
