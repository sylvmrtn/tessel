package app.tessel;

import android.Manifest;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The home screen: the date, the weather, the day as a row of dots, what comes next (an event, a task,
 * missed calls), and twelve quick actions. The search bar stays below.
 */
final class Today extends LinearLayout {
    /** What a quick action does; Home decides. */
    interface Actions {
        void act(String what, View from);
    }

    static final String[][] QUICK = {
            {"note", "Note"}, {"calendar", "Événement"}, {"maps", "Maps"}, {"list", "Tâche"},
            {"phone", "Appel"}, {"message", "Message"}, {"camera", "Photo"}, {"music", "Musique"},
            {"mail", "Mail"}, {"pass", "Pass"}, {"drive", "Drive"}, {"files", "Fichiers"},
    };

    private final Home home;
    private final Actions actions;
    private final float dp;
    private final TextView greet, date, weather, sideBig, sideSub;
    private final LinearLayout side;
    private final Icon sideIcon;
    private final Icon sky;
    private final LinearLayout cards;

    Today(Home h, Actions actions) {
        super(h);
        home = h;
        this.actions = actions;
        dp = h.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);

        greet = new TextView(h); // "Bonjour, Camille": only once a first name is set in Réglages → Accueil
        greet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        greet.setTypeface(Ui.face(500));
        greet.setPadding(px(6), px(8), 0, 0);
        addView(greet);

        date = new TextView(h);
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        date.setTypeface(Ui.face(500));
        date.setLineSpacing(0, 0.92f);
        date.setPadding(px(6), px(18), 0, px(10));
        // Right of the date, a choice in Réglages › Personnalisation: the weather (its line below then goes) or the battery.
        LinearLayout dateRow = new LinearLayout(h);
        dateRow.setGravity(Gravity.BOTTOM);
        dateRow.addView(date, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        side = new LinearLayout(h);
        side.setOrientation(VERTICAL);
        side.setGravity(Gravity.END);
        side.setPadding(0, 0, px(4), 0);

        LinearLayout big = new LinearLayout(h);
        big.setGravity(Gravity.CENTER_VERTICAL);
        sideIcon = new Icon(h, "sun", true);
        big.addView(sideIcon, new LayoutParams(px(26), px(26)));
        sideBig = new TextView(h);
        sideBig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        sideBig.setTypeface(Ui.face(400));
        sideBig.setIncludeFontPadding(false);
        sideBig.setPadding(px(8), 0, 0, 0);
        big.addView(sideBig);
        side.addView(big, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)); // matched, a short line under ("nuageux") cut the °
        sideSub = new TextView(h);
        sideSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sideSub.setSingleLine();
        sideSub.setEllipsize(TextUtils.TruncateAt.END);
        sideSub.setPadding(0, px(4), 0, 0);
        side.addView(sideSub, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)); // a vertical row's default (match) held it to the temperature's width
        dateRow.addView(side);
        // The town sits on the date's last line ("25 décembre"): the side's foot is lifted by the gap between the date's
        // last baseline and its bottom, less the town's own; measured once laid out, as the date changes size.
        date.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (date.getLayout() == null || sideSub.getHeight() == 0) return;
            int last = date.getTotalPaddingTop() + date.getLayout().getLineBaseline(date.getLineCount() - 1);
            int lift = Math.max(0, (date.getHeight() - last) - (sideSub.getHeight() - sideSub.getBaseline()));
            if (lift != side.getPaddingBottom()) side.post(() -> side.setPadding(0, 0, px(4), lift));
        });
        addView(dateRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)); // wrapped, the date took all and the side what was left

        LinearLayout sky = new LinearLayout(h);
        sky.setGravity(Gravity.CENTER_VERTICAL);
        sky.setPadding(px(6), 0, 0, 0);
        this.sky = new Icon(h, "sun", true);
        sky.addView(this.sky, new LayoutParams(px(20), px(20)));
        weather = new TextView(h);
        weather.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        weather.setPadding(px(8), 0, 0, 0);
        sky.addView(weather);
        sky.setOnClickListener(v -> {
            if (!Weather.online(home)) { home.toast(L.t("Pas d'accès à Internet, à autoriser dans Autorisations › Réseau")); home.start(Weather.networkSettings(home), v); }
            else if (!Weather.allowed(home)) home.askPermissions();
            else if (Double.isNaN(Weather.temp)) { Setup.tab = "Accueil"; home.openSetup(true); }
        });
        side.setOnClickListener(v -> sky.performClick()); // the same as the weather line: what is missing, or nothing
        android.content.SharedPreferences prefs = h.getSharedPreferences("tessel", 0);
        this.prefs = prefs;
        skyRow = sky;
        addView(sky);

        LayoutParams dots = new LayoutParams(LayoutParams.MATCH_PARENT, px(12));
        dots.topMargin = px(22);
        dots.bottomMargin = px(22);
        dayDots = new DayDots(h);
        addView(dayDots, dots);
        dotsGap = new View(h);
        addView(dotsGap, new LayoutParams(1, px(22)));

        cards = new LinearLayout(h);
        cards.setOrientation(VERTICAL);
        addView(cards);

        start = new LinearLayout(h); // "pour commencer": filled in refresh(), gone once Tessel has what it needs
        start.setOrientation(VERTICAL);
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sl.topMargin = px(14);
        addView(start, sl);

        quickBox = new LinearLayout(h); // filled in refresh(), once the apps a slot may name are known
        quickBox.setOrientation(VERTICAL);
        addView(quickBox);
        // The first days: the gestures nothing on screen shows, each gone once it has been made.
        gestures = new TextView(h);
        gestures.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        gestures.setGravity(Gravity.CENTER);
        gestures.setPadding(px(24), px(18), px(24), 0);
        addView(gestures);
        parts();
    }

    /** The small copy in Réglages › Accueil: the date and the cards only, never folded, its reads also redrawing the home. */
    boolean preview;
    /**
     * The settings' preview: the part of the home at (x, y), in this view's pixels, as {zone, its bounds, a button's
     * slot or -1}. The zones are "top" (greeting, date, weather, hours), "cards", "buttons" and "button" (one of them).
     */
    Object[] zone(float x, float y) {
        boolean buttons = quickBox.getVisibility() == VISIBLE && quickBox.getHeight() > 0, hasCards = cards.getVisibility() == VISIBLE && cards.getHeight() > 0;
        if (buttons && y >= quickBox.getTop()) {
            for (int i = 0; i < quickBox.getChildCount(); i++) {
                android.view.ViewGroup row = (android.view.ViewGroup) quickBox.getChildAt(i);
                for (int k = 0; k < row.getChildCount(); k++) {
                    View b = row.getChildAt(k);
                    int l = quickBox.getLeft() + row.getLeft() + b.getLeft(), t = quickBox.getTop() + row.getTop() + b.getTop();
                    if (x >= l && x < l + b.getWidth() && y >= t && y < t + b.getHeight() && b.getTag() instanceof Integer slot)
                        return new Object[]{"button", new android.graphics.Rect(l, t, l + b.getWidth(), t + b.getHeight()), slot};
                }
            }
            return new Object[]{"buttons", new android.graphics.Rect(quickBox.getLeft(), quickBox.getTop(), quickBox.getRight(), quickBox.getBottom()), -1};
        }
        if (hasCards && y >= cards.getTop()) return new Object[]{"cards", new android.graphics.Rect(cards.getLeft(), cards.getTop(), cards.getRight(), cards.getBottom()), -1};
        int end = hasCards ? cards.getTop() : buttons ? quickBox.getTop() : getHeight() - getPaddingBottom();
        return new Object[]{"top", new android.graphics.Rect(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), end), -1};
    }

    /** Off: no line above the date, neither the hello nor what waits in the hub. */
    static final String GREET = "show_greet";

    private final View skyRow, dayDots, dotsGap;
    private final TextView gestures;
    private final LinearLayout start;

    /** Welcome.state, asked of Android once per return home (Home.onResume empties it), not each minute. */
    boolean[] startState;

    /**
     * The first days: what Tessel needs, one tap each, every line gone once done. The card leaves when the first three
     * are done (the fourth is a plus), or when closed; Réglages › Autorisations keeps them all.
     */
    private void startCard() {
        start.removeAllViews();
        if (startState == null) startState = Welcome.state(home);
        boolean[] s = startState;
        boolean isHome = s[0], notes = s[1], day = s[2], extra = s[3];
        if (prefs.getBoolean("start_closed", false) || isHome && notes && day) { start.setVisibility(GONE); return; }
        start.setVisibility(VISIBLE);
        start.setBackground(panel(18));
        start.setPadding(px(16), px(12), px(8), px(8));
        LinearLayout head = new LinearLayout(home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = line(L.t("pour commencer"), Tile.ink, 16, 600);
        head.addView(title);
        int done = (isHome ? 1 : 0) + (notes ? 1 : 0) + (day ? 1 : 0) + (extra ? 1 : 0);
        TextView count = line(done + L.t(" sur 4"), Tile.dim, 13, 500);
        count.setPadding(px(8), 0, 0, 0);
        head.addView(count, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Icon close = new Icon(home, "close", false);
        close.tint = Tile.dim;
        close.setPadding(px(12), px(12), px(12), px(12));
        close.setContentDescription(L.t("Fermer, tout reste dans Réglages › Autorisations"));
        close.setOnClickListener(v -> { prefs.edit().putBoolean("start_closed", true).apply(); startCard(); });
        head.addView(close, new LayoutParams(px(44), px(44)));
        start.addView(head);
        if (!isHome) startRow("home", L.t("Tessel comme accueil"), L.t("le geste accueil ouvre Tessel"), v -> home.askHome());
        if (!notes) startRow("bell", L.t("Notifications"), L.t("pour remplir le hub et la carte d'activités"), v -> home.openNotificationAccess());
        if (!day) startRow("calendar", L.t("Ta journée"), L.t("agenda, appels, contacts et météo, en une fois"), v -> home.askPermissions());
        if (!extra) startRow("spark", IslandService.alive ? L.t("Panneau d'outils, avec Shizuku") : L.t("Île et panneau d'outils"),
                IslandService.alive ? L.t("facultatif, à relancer après chaque redémarrage") : L.t("facultatif, avec le service d'accessibilité"),
                v -> { if (IslandService.alive) home.askShizuku(); else home.start(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS), null); });
    }

    private void startRow(String icon, String label, String sub, OnClickListener open) {
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(56));
        Icon i = new Icon(home, icon, true);
        i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LayoutParams(px(22), px(22)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(VERTICAL);
        words.setPadding(px(14), 0, px(8), 0);
        words.addView(line(label, Tile.ink, 15, 500));
        TextView s = line(sub, Tile.dim, 13, 400);
        words.addView(s);
        r.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Icon go = new Icon(home, "next", false);
        go.tint = Tile.dim;
        go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(go, new LayoutParams(px(18), px(18)));
        LayoutParams gl = (LayoutParams) go.getLayoutParams();
        gl.rightMargin = px(8);
        r.setContentDescription(label + ", " + sub);
        r.setOnClickListener(open);
        Ui.pressFade(r);
        start.addView(r);
    }

    /** A gesture made once: its hint leaves the home. hub, drawer or panel. */
    static void learned(android.content.Context c, String gesture) {
        android.content.SharedPreferences p = c.getSharedPreferences("tessel", 0);
        if (!p.getBoolean("knows_" + gesture, false)) p.edit().putBoolean("knows_" + gesture, true).apply();
    }

    /** The hints still to show; an install from before them (settings already there) knows the gestures. */
    private String gestureHint() {
        if (!prefs.contains("knows_seeded")) {
            boolean old = prefs.getAll().size() > 3;
            prefs.edit().putBoolean("knows_seeded", true).putBoolean("knows_hub", old).putBoolean("knows_drawer", old)
                    .putBoolean("knows_panel", old).apply();
            if (old) return null;
        }
        java.util.List<String> left = new java.util.ArrayList<>();
        if (!prefs.getBoolean("knows_hub", false)) left.add(L.t("vers la droite pour le hub"));
        if (!prefs.getBoolean("knows_drawer", false)) left.add(L.t("vers la gauche pour tes applis"));
        if (!prefs.getBoolean("knows_panel", false)) left.add(L.t("depuis le haut pour les outils"));
        return left.isEmpty() ? null : L.t("glisse ") + String.join(", ", left);
    }

    /** Weather, day dots and buttons follow Réglages live: shown or gone, never rebuilt. */
    private void parts() {
        String beside = prefs.getString("date_side", "none");
        skyRow.setVisibility(Setup.on(prefs, "show_weather") && !"weather".equals(beside) ? VISIBLE : GONE);
        side.setVisibility("none".equals(beside) ? GONE : VISIBLE);
        boolean dots = Setup.on(prefs, "show_dots");
        dayDots.setVisibility(dots ? VISIBLE : GONE);
        int tall = px(DayDots.tall(home, DayDots.style(home), DayDots.written(home)));
        if (dayDots.getLayoutParams().height != tall) { dayDots.getLayoutParams().height = tall; dayDots.requestLayout(); }
        dotsGap.setVisibility(dots ? GONE : VISIBLE);
        quickBox.setVisibility(Setup.on(prefs, "show_quick") ? VISIBLE : GONE); // the preview too: what the buttons' switches do shows
    }

    private int px(float v) { return Math.round(v * dp); }

    private final android.content.SharedPreferences prefs;
    private final LinearLayout quickBox;

    /** The buttons' names, to give them all the size the longest one needed. */
    private final java.util.List<TextView> names = new java.util.ArrayList<>();

    /** What the buttons last drew from; null after a settings change (HomeSettings.quickChanged). */
    String quickSig;

    private void quickRows() {
        // The same twelve buttons each minute: rebuilt only when what they show changed (7 ms saved on the Pixel).
        StringBuilder sig = new StringBuilder().append(named()).append(prefs.getString("badge_style", "count")).append(corner(prefs));
        for (int i = 0; i < QUICK.length; i++) {
            if (Setup.hidden(prefs, i)) continue;
            String[] q = slot(i);
            String pkg = home.packageFor(q[0]);
            sig.append('|').append(i).append(q[0]).append(q[1]).append(q[2]).append(tint(prefs, i)).append(',').append(pkg == null ? 0 : Badges.count(pkg));
        }
        String now = sig.toString();
        if (!preview && now.equals(quickSig) && quickBox.getChildCount() > 0) return;
        quickSig = now;
        quickBox.removeAllViews();
        names.clear();
        // Hidden buttons leave no hole: the others close up, four to a row, and a short last row shares its width.
        java.util.List<Integer> shown = new java.util.ArrayList<>();
        for (int i = 0; i < QUICK.length; i++) if (!Setup.hidden(prefs, i)) shown.add(i);
        for (int r = 0; r * 4 < shown.size(); r++) {
            LinearLayout row = new LinearLayout(home);
            LayoutParams rl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rl.topMargin = px(r == 0 ? 14 : 10);
            for (int k = 0; k < 4 && r * 4 + k < shown.size(); k++) row.addView(quick(slot(shown.get(r * 4 + k)), shown.get(r * 4 + k)), cell(k));
            quickBox.addView(row, rl);
        }
        // Each name shrank on its own to fit; then all take the smallest, so the grid reads as one.
        quickBox.post(() -> {
            float least = Float.MAX_VALUE;
            for (TextView t : names) least = Math.min(least, t.getTextSize());
            if (least == Float.MAX_VALUE) return;
            for (TextView t : names) {
                t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, least);
            }
        });
    }

    private String[] slot(int i) { return slot(home, prefs, i); }

    /** A slot as {what, icon, label}: one of Tessel's actions, or an app with its line icon; the icon and name chosen in Réglages win. */
    static String[] slot(Home home, android.content.SharedPreferences prefs, int i) {
        String s = Setup.slot(prefs, i);
        String[] q;
        if (!s.startsWith("app:")) q = new String[]{s, s, Setup.actionLabel(s)};
        else {
            Home.App a = home.appFor(s);
            q = a == null ? new String[]{s, "folder", L.t("absente")} : new String[]{s, a.line() != null ? a.line() : "folder", a.label};
        }
        String icon = prefs.getString("quick_icon_" + i, null);
        if (icon != null && Icons.has(icon)) q[1] = icon;
        String label = prefs.getString("quick_label_" + i, null);
        if (label != null && !label.isEmpty()) q[2] = label;
        return q;
    }

    /** The buttons show their names: as chosen, unless the home is short of room (TalkBack still reads them). */
    private boolean named() { return Setup.on(prefs, "quick_names") && !bare; }

    private LayoutParams cell(int k) {
        LayoutParams lp = new LayoutParams(0, px(named() ? 96 : 64), 1); // icons alone: a third lower
        if (k > 0) lp.leftMargin = px(10);
        return lp;
    }

    /** Button k's own icon colour (a supporter's extra), 0 for the ink. */
    static int tint(android.content.SharedPreferences p, int k) {
        int c = Plus.has(p) ? p.getInt("quick_color_" + k, 0) : 0;
        return c == 0 ? 0 : Tile.readable(c, Tile.bg); // white or yellow on the light theme: darkened until it reads
    }

    /** The home buttons' corners, in dp: the shape chosen (a supporter's extra), else the rounded 18. */
    static float corner(android.content.SharedPreferences p) {
        if (!Plus.has(p)) return 18;
        switch (p.getString("tile_shape", "round")) {
            case "sharp": return 5;
            case "pill": return 48; // past half a button's height: its ends fully round
            default: return 18;
        }
    }

    private android.graphics.drawable.Drawable panel(float radius) {
        return Tile.surface(px(radius));
    }

    private View quick(String[] q, int i) {
        LinearLayout b = new LinearLayout(home);
        b.setTag(i); // its slot: the settings' preview edits the button touched
        b.setOrientation(VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(panel(corner(prefs)));
        Icon ic = new Icon(home, q[1], false);
        ic.tint = tint(prefs, i);
        b.addView(ic, new LayoutParams(px(26), px(26)));
        String pkg = home.packageFor(q[0]);
        int n = pkg == null ? 0 : Badges.count(pkg);
        b.setContentDescription(n > 0 ? q[2] + ", " + n + L.t(n > 1 ? " notifications" : " notification") : q[2]); // the name stays for TalkBack
        b.setOnClickListener(v -> actions.act(q[0], v));
        if (!preview) Ui.longClick(b, v -> { // a long press edits it: what it opens (an app too), its icon, its name
            SetupBase.tab = "Accueil";
            SetupBase.button = i;
            home.openSetup(true);
            return true;
        });
        if (!named()) return badged(b, n);
        TextView t = new TextView(home);
        t.setText(q[2]);
        t.setMaxLines(1); // shrinks to fit at large font sizes instead of "Événe…"
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Tile.ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setAutoSizeTextTypeUniformWithConfiguration(6, 13, 1, TypedValue.COMPLEX_UNIT_SP);
        names.add(t);
        t.setTypeface(Ui.face(500));
        t.setPadding(px(4), px(10), px(4), 0);
        // A height of its own (in dp, not sp): auto-size needs one to shrink the word, else it grows and is cut.
        b.addView(t, new LayoutParams(LayoutParams.MATCH_PARENT, px(10 + 20)));
        return badged(b, n);
    }

    /** The drawer's badge in the button's corner, when its app has notifications. */
    private View badged(LinearLayout b, int n) {
        if (n <= 0) return b;
        // The drawer's badge, in the button's corner: a dot or the count, as chosen in Réglages → Style.
        android.widget.FrameLayout f = new android.widget.FrameLayout(home);
        f.addView(b, new android.widget.FrameLayout.LayoutParams(-1, -1));
        boolean dot = "dot".equals(prefs.getString("badge_style", "count"));
        TextView pip = new TextView(home);
        pip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.ACCENT);
        g.setCornerRadius(px(10));
        pip.setBackground(g);
        android.widget.FrameLayout.LayoutParams pl;
        if (dot) pl = new android.widget.FrameLayout.LayoutParams(px(10), px(10), Gravity.TOP | Gravity.END);
        else {
            pip.setText(n > 99 ? "99+" : String.valueOf(n));
            pip.setTextColor(Tile.onAccent);
            pip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            pip.setTypeface(Ui.face(600));
            pip.setGravity(Gravity.CENTER);
            pip.setMinWidth(px(20));
            pip.setPadding(px(6), 0, px(6), 0);
            pl = new android.widget.FrameLayout.LayoutParams(-2, px(20), Gravity.TOP | Gravity.END);
        }
        pl.topMargin = px(dot ? 10 : 8);
        pl.rightMargin = px(dot ? 10 : 8);
        f.addView(pip, pl);
        return f;
    }

    /**
     * When the whole home would not fit on the screen: the one-line cards become chips side by side (icon and a short
     * word), the agenda lists fewer events and the last message stays folded. Decided at each refresh.
     */
    private boolean compact;

    /** The date on one line, the greeting hidden: the activity card opened needs the room. */
    private boolean tight;

    /** The later folds, each only when the one before was not enough: chips three to a row, the day dots closer, the buttons without their names. */
    private boolean trio, thin, bare;

    /** Where its last row ends: below it, the room left for the activity card. */
    int contentBottom() { return getChildCount() == 0 ? 0 : getChildAt(getChildCount() - 1).getBottom(); }
    private LinearLayout chips;

    /** The masonry tile added last: the next one is read after it. */
    private View lastTile;

    /** A masonry tile's longer words (the next tasks, a note's start, the day's events), in place of its one line. */
    private String detail;

    /** The pref of the cards' look: "auto", "two", "three" or "masonry". */
    static final String LOOK = "home_cards";

    private boolean tiles() { return !plain && !"auto".equals(prefs.getString(LOOK, "auto")); }

    /** The tiles do not fit (the activity card, music or a notification, opened under them): chips as in "auto" until it goes. */
    private boolean plain;

    /** One line of what comes next: a red icon, the text, and a count in a red pill; compact, a chip with brief. */
    private void card(String icon, String text, int count, String brief, OnClickListener open) { card(icon, text, count, brief, text, open); }

    /** sub: the chip's second line, under brief (the card's text when it says it best). */
    private void card(String icon, String text, int count, String brief, String sub, OnClickListener open) {
        if (compact) { chip(icon, brief, sub, text, open); return; }
        LinearLayout c = new LinearLayout(home);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(16), px(8), px(14), px(8));
        c.setBackground(panel(18));
        c.addView(new Icon(home, icon, true), new LayoutParams(px(20), px(20)));
        TextView t = new TextView(home);
        t.setText(text);
        t.setTextColor(Tile.ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Ui.face(500));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(px(14), 0, px(10), 0);
        c.addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        if (count > 0) {
            TextView n = new TextView(home);
            n.setText(String.valueOf(count));
            n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            n.setTextColor(Tile.onAccent);
            n.setGravity(Gravity.CENTER);
            n.setMinWidth(px(30));
            n.setPadding(px(9), px(3), px(9), px(3));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(Tile.ACCENT);
            pill.setCornerRadius(px(12));
            n.setBackground(pill);
            c.addView(n);
        }
        c.setOnClickListener(open);
        c.setMinimumHeight(px(58)); // at least: larger text makes it taller rather than cut
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(10);
        cards.addView(c, lp);
    }

    /**
     * A card as a tile, as a Metro tile: the icon at the top, the word (a time, a count) large at the bottom, what about it
     * under. Two or three to a row, all as tall; in "masonry", two columns, each tile as tall as its words (detail, up to
     * five lines) and put in the shorter column.
     */
    private void tile(String icon, String brief, String sub, String said, OnClickListener open) {
        String look = prefs.getString(LOOK, "auto");
        boolean free = "masonry".equals(look);
        int per = "three".equals(look) ? 3 : 2;
        if (chips == null || (!free && chips.getChildCount() == per)) {
            chips = new LinearLayout(home);
            if (free) {
                chips.setBaselineAligned(false);
                for (int i = 0; i < 2; i++) {
                    LinearLayout col = new LinearLayout(home);
                    col.setOrientation(VERTICAL);
                    LayoutParams cl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
                    if (i > 0) cl.leftMargin = px(8);
                    chips.addView(col, cl);
                }
            } else chips.setWeightSum(per); // a last tile keeps its share: the grid stays even
            LayoutParams rl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); // tiles at least 104 or 112 dp
            if (!free) rl.bottomMargin = px(10);
            cards.addView(chips, rl);
        }
        // Its gap stretches only to the height its row sets (the tiles of a row level): offered the room left on the
        // screen (the scroll view fills it), it took all of it and pushed the buttons off the screen.
        LinearLayout c = new LinearLayout(home) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? h : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
        };
        c.setOrientation(VERTICAL);
        c.setPadding(px(14), px(14), px(12), px(12));
        if (!free) c.setMinimumHeight(px(per == 3 ? 104 : 112));
        c.setBackground(panel(18));
        c.addView(new Icon(home, icon, true), new LayoutParams(px(20), px(20)));
        if (free) c.addView(new View(home), new LayoutParams(1, px(18)));
        else c.addView(new View(home), new LayoutParams(1, 0, 1));
        TextView t = line(brief, Tile.ink, per == 3 && !free ? 20 : 22, 600);
        t.setFontFeatureSettings("tnum");
        if (free) c.addView(t);
        else { // a third or half of the width: the word shrinks to stay whole ("0 pompes", "6:00 PM") rather than "0 pomp…"
            t.setEllipsize(null);
            t.setAutoSizeTextTypeUniformWithConfiguration(12, per == 3 ? 20 : 22, 1, TypedValue.COMPLEX_UNIT_SP);
            c.addView(t, new LayoutParams(LayoutParams.MATCH_PARENT, px(30))); // auto-size needs a height (dp: it shrinks, never cut)
        }
        String more = free && detail != null ? detail : sub;
        if (!TextUtils.isEmpty(more) && !more.equals(brief)) {
            TextView u = line(more, Tile.dim, free ? 13 : 12, 400);
            u.setSingleLine(!free); // line() makes it one line: masonry keeps its line breaks
            u.setMaxLines(free ? 5 : 1);
            u.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(u);
        }
        c.setContentDescription(said);
        c.setOnClickListener(open);
        if (free) {
            // The shorter column, measured at its width (the screen's, before the first layout).
            int w = (cards.getWidth() > 0 ? cards.getWidth() : getResources().getDisplayMetrics().widthPixels - getPaddingLeft() - getPaddingRight() - px(32)) / 2 - px(4);
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            LinearLayout a = (LinearLayout) chips.getChildAt(0), b = (LinearLayout) chips.getChildAt(1);
            LinearLayout col = height(b) < height(a) ? b : a;
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = px(8);
            c.setTag(c.getMeasuredHeight());
            c.setId(View.generateViewId()); // TalkBack reads the tiles in the cards' order, not a column then the other
            if (lastTile != null) c.setAccessibilityTraversalAfter(lastTile.getId());
            lastTile = c;
            col.addView(c, lp);
            return;
        }
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        if (chips.getChildCount() > 0) lp.leftMargin = px(8);
        chips.addView(c, lp);
    }

    /** A masonry column's height so far, from its tiles' measured heights. */
    private static int height(LinearLayout col) {
        int h = 0;
        for (int i = 0; i < col.getChildCount(); i++) h += (int) col.getChildAt(i).getTag();
        return h;
    }

    /** A card folded to a chip: in one row shared by all, each the same width; TalkBack reads the whole card. As tiles, see tile. */
    private void chip(String icon, String brief, String sub, String said, OnClickListener open) {
        if (tiles()) { tile(icon, brief, sub, said, open); return; }
        if (chips == null || chips.getChildCount() == (trio ? 3 : 2)) { // two to a row (three when short of room), a last one alone takes the width
            chips = new LinearLayout(home);
            LayoutParams rl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); // each chip at least 64 dp
            rl.bottomMargin = px(10);
            cards.addView(chips, rl);
        }
        LinearLayout c = new LinearLayout(home);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(12), px(8), px(10), px(8));
        c.setMinimumHeight(px(64));
        c.setBackground(panel(18));
        c.addView(new Icon(home, icon, true), new LayoutParams(px(18), px(18)));
        // What it is in a word (a time, a count), then what about it, smaller.
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(VERTICAL);
        words.setPadding(px(10), 0, 0, 0);
        TextView t = line(brief, Tile.ink, 15, 500);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(t);
        if (!TextUtils.isEmpty(sub) && !sub.equals(brief)) {
            TextView u = line(sub, Tile.dim, 12, 400);
            u.setSingleLine();
            u.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(u);
        }
        c.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        c.setContentDescription(said);
        c.setOnClickListener(open);
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        if (chips.getChildCount() > 0) lp.leftMargin = px(8);
        chips.addView(c, lp);
    }

    /**
     * The date as the clock style chosen (a supporter's extra, Réglages › Personnalisation): "date" the day over two
     * lines; "thin" the hour, fine and large, the date under it; "dots" the hour in Doto's dots; "big" the day's number.
     */
    /** 24 or 12 hours on the home's clock and its row: as chosen in Personnalisation, else as the phone. */
    static boolean h24(android.content.Context c) {
        String f = c.getSharedPreferences("tessel", 0).getString("hour_format", "auto");
        return f.equals("auto") ? android.text.format.DateFormat.is24HourFormat(c) : f.equals("24");
    }

    private static final java.util.Map<String, SimpleDateFormat> FORMATS = new java.util.HashMap<>();
    private static String formatsFor;

    /** A date format, made once per pattern, language and time zone (each keeps the zone it was made in): each costs about
     *  a millisecond, and the home redraws each minute. The main thread only (SimpleDateFormat is not thread-safe). */
    static SimpleDateFormat fmt(String pattern) {
        String key = L.locale() + "|" + java.util.TimeZone.getDefault().getID();
        if (!key.equals(formatsFor)) { FORMATS.clear(); formatsFor = key; }
        return FORMATS.computeIfAbsent(pattern, k -> new SimpleDateFormat(k, L.locale()));
    }

    /** A style pref as shown: the supporter's choice, else def, or the one style that is free. */
    static String styleOf(android.content.Context c, String key, String def, String free) {
        String st = c.getSharedPreferences("tessel", 0).getString(key, def);
        return Plus.has(c) || st.equals(free) ? st : def;
    }

    /** The clock style shown: the hands are free. */
    static String clockStyle(android.content.Context c) { return styleOf(c, "clock", "date", "hands"); }

    static CharSequence clock(android.content.Context c, String style, Date now) { return clock(c, style, now, false); }

    /**
     * The clock in the chosen style. Every style is one big value over a quiet 16 sp line, sized to the height of the date on
     * two lines, so a new style hardly moves the home; compact (the home full) keeps the style on one short line.
     */
    static CharSequence clock(android.content.Context c, String style, Date now, boolean compact) {
        String day = fmt("EEEE,").format(now), month = fmt("d MMMM").format(now);
        String plain = day.replace(",", "") + " " + month;
        if (style.equals("date")) return compact ? plain : day + "\n" + month;
        String hour = fmt(h24(c) ? "HH:mm" : "h:mm").format(now); // big: no am/pm
        String gap = compact ? "  " : "\n", brief = fmt("EEE d MMM").format(now).replace(".", ""); // compact: one line, whatever the month
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
        switch (style) {
            case "thin":
                put(s, hour, compact ? 40 : 52, Ui.face(300), Tile.ink);
                put(s, gap + (compact ? brief : plain), 16, Ui.face(400), Tile.dim);
                break;
            case "dots": {
                Typeface dots = Ui.doto();
                int at = s.length();
                put(s, hour, compact ? 38 : 50, dots, Tile.ink);
                int colon = hour.indexOf(':');
                if (colon >= 0) s.setSpan(new android.text.style.ForegroundColorSpan(Tile.ACCENT), at + colon, at + colon + 1, 0);
                put(s, gap + brief.toUpperCase(L.locale()), 16, dots, Tile.dim);
                break;
            }
            case "hands": { // the date as the date style sets it, the dial at its left, the height of its lines
                s.append(compact ? plain : day + "\n" + month);
                float d = c.getResources().getDisplayMetrics().density;
                s.setSpan(new DialMargin(new Dial(now), Math.round((compact ? 28 : 64) * d), Math.round((compact ? 10 : 16) * d)),
                        0, s.length(), android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE);
                break;
            }
            default: // big
                put(s, fmt("d").format(now), compact ? 40 : 54, Ui.face(600), Tile.ink);
                put(s, gap + (compact ? fmt("EEE").format(now).replace(".", "") : day.replace(",", "") + " · " + fmt("MMMM").format(now)) + " · " + hour,
                        16, Ui.face(400), Tile.dim);
        }
        return s;
    }

    /** Room at the start of each line of the date, the dial drawn once in it, centred on the lines' letters. */
    static final class DialMargin implements android.text.style.LeadingMarginSpan.LeadingMarginSpan2 {
        private final Dial dial;
        private final int side, gap;

        DialMargin(Dial dial, int side, int gap) { this.dial = dial; this.side = side; this.gap = gap; }

        @Override public int getLeadingMarginLineCount() { return 3; } // every line of each paragraph, a wrapped one too (large fonts)
        @Override public int getLeadingMargin(boolean first) { return first ? side + gap : 0; }

        @Override public void drawLeadingMargin(Canvas c, Paint p, int x, int dir, int top, int baseline, int bottom, CharSequence text,
                                                int start, int end, boolean first, android.text.Layout layout) {
            if (layout == null || layout.getLineForOffset(start) != 0) return;
            int last = layout.getLineCount() - 1;
            float capTop = layout.getLineBaseline(0) - p.getTextSize() * 0.72f; // from the top of the capitals to the last baseline
            float cy = (capTop + layout.getLineBaseline(last)) / 2f;
            c.save();
            c.translate(x, cy - side / 2f);
            dial.setBounds(0, 0, side, side);
            dial.draw(c);
            c.restore();
        }
    }

    /**
     * A clock face in the home's language: no rim, twelve marks (the quarters short strokes, the others dots), the hands
     * in ink with round ends, their pivot the one touch of the accent.
     */
    static final class Dial extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float hourA, minA;
        /** Its ink: the theme's, or the one a picture of the other theme gives it. */
        int ink = Tile.ink;

        Dial(Date now) {
            Calendar k = Calendar.getInstance();
            k.setTime(now);
            int m = k.get(Calendar.MINUTE);
            hourA = (k.get(Calendar.HOUR) + m / 60f) * 30f;
            minA = m * 6f;
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        private void hand(Canvas c, float cx, float cy, float deg, float from, float to, float w) {
            double a = Math.toRadians(deg);
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            p.setStrokeWidth(w);
            c.drawLine(cx + sx * from, cy + sy * from, cx + sx * to, cy + sy * to, p);
        }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float cx = b.exactCenterX(), cy = b.exactCenterY(), r = b.width() / 2f;
            p.setColor(ink);
            for (int i = 0; i < 12; i++) {
                if (i % 3 == 0) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setAlpha(255);
                    hand(c, cx, cy, i * 30, r * 0.8f, r * 0.96f, r * 0.075f);
                } else {
                    double a = Math.toRadians(i * 30);
                    p.setStyle(Paint.Style.FILL);
                    p.setAlpha(140);
                    c.drawCircle(cx + (float) Math.sin(a) * r * 0.9f, cy - (float) Math.cos(a) * r * 0.9f, r * 0.045f, p);
                }
            }
            p.setStyle(Paint.Style.STROKE);
            p.setAlpha(255);
            hand(c, cx, cy, hourA, 0, r * 0.5f, r * 0.11f);
            hand(c, cx, cy, minA, 0, r * 0.76f, r * 0.07f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Tile.ACCENT);
            c.drawCircle(cx, cy, r * 0.095f, p);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static void put(android.text.SpannableStringBuilder s, String t, int sp, Typeface f, int color) {
        int a = s.length();
        s.append(t);
        int b = s.length();
        s.setSpan(new android.text.style.AbsoluteSizeSpan(sp, true), a, b, 0);
        s.setSpan(new android.text.style.TypefaceSpan(f), a, b, 0);
        s.setSpan(new android.text.style.ForegroundColorSpan(color), a, b, 0);
    }

    void refresh() {
        Date now = new Date();
        String day = fmt("EEEE,").format(now);
        String month = fmt("d MMMM").format(now);
        date.setText(clock(getContext(), clockStyle(getContext()), now));
        date.setGravity(Gravity.BOTTOM | Gravity.START);
        date.setContentDescription(fmt(Ui.hm()).format(now) + ", " + day + " " + month); // Tessel's own hour choice, as on the cards
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        boolean wasTight = tight;
        tight = false;
        trio = thin = bare = false;
        dots(22);
        String who = prefs.getString("greet_name", "");
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        // What waits in the hub takes the greeting's line (no room taken from the rest), the greeting back once all is read.
        int waiting = Hub.waiting(home);
        boolean says = Setup.on(prefs, GREET) && (waiting > 0 || !who.isEmpty());
        greet.setVisibility(says ? VISIBLE : GONE);
        greet.setText(waiting > 0 ? waiting + L.t(waiting == 1 ? " notification en attente" : " notifications en attente")
                : L.t(hour >= 5 && hour < 18 ? "Bonjour, " : "Bonsoir, ") + who);
        greet.setTextColor(waiting > 0 ? Tile.accentInk : Tile.dim);
        greet.setOnClickListener(waiting > 0 ? v -> home.openHub() : null);
        greet.setClickable(waiting > 0);
        greet.setContentDescription(waiting > 0 ? greet.getText() + L.t(", ouvrir le hub") : null);
        date.setPadding(px(6), px(says ? 4 : 18), 0, px(10));
        date.setTextColor(Tile.ink);
        weather.setTextColor(Tile.dim);
        if (!Weather.online(home)) {
            sky.name = "sun";
            weather.setText(L.t("météo, réseau refusé"));
        } else if (!Weather.allowed(home)) {
            sky.name = "sun";
            weather.setText(L.t("météo, position à autoriser"));
        } else if (Double.isNaN(Weather.temp)) {
            weather.setText(Weather.noFix && Weather.city(home) == null ? L.t("météo, choisir une ville") : L.t("météo…"));
        } else {
            sky.name = Weather.icon();
            String where = Weather.city(home);
            if (where == null) where = Weather.place; // following the phone: the town it is in
            weather.setText((where != null ? where.split(",")[0] + " · " : "") + Weather.condition() + ", " + Math.round(Weather.temp) + "°");
        }
        sky.invalidate();
        sideBig.setTextColor(Tile.ink);
        sideSub.setTextColor(Tile.dim);
        if ("battery".equals(prefs.getString("date_side", "none"))) {
            android.content.Intent b = home.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            int level = b == null ? -1 : b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100));
            boolean charging = b != null && b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0;
            sideIcon.setVisibility(GONE);
            sideBig.setText(level < 0 ? "–" : level + " %");
            sideSub.setText(charging ? L.t("en charge") : L.t("batterie"));
        } else {
            sideIcon.setVisibility(VISIBLE);
            sideIcon.name = sky.name;
            sideIcon.invalidate();
            boolean known = !Double.isNaN(Weather.temp) && Weather.online(home) && Weather.allowed(home);
            sideBig.setText(known ? Math.round(Weather.temp) + "°" : "–");
            String where = Weather.city(home);
            if (where == null) where = Weather.place;
            sideSub.setText(known ? (where != null ? where.split(",")[0] : Weather.condition()) : weather.getText());
        }
        side.setContentDescription(sideBig.getText() + ", " + sideSub.getText());
        Weather.refresh(home, again());

        parts();
        startCard();
        quickRows();
        String hint = gestureHint();
        gestures.setVisibility(hint == null || preview ? GONE : VISIBLE);
        if (preview) start.setVisibility(GONE);
        gestures.setText(hint);
        gestures.setTextColor(Tile.dim);
        // As chosen in Réglages › Accueil: "auto" a line for one card, chips for several (the activity card keeps its size);
        // "two", "three" tiles to a row, or "masonry" two columns of tiles as tall as what they say.
        plain = false;
        boolean auto = !tiles();
        loadDay();
        fill(!auto);
        if (auto && cards.getChildCount() > 1) fill(true);
        View screen = preview ? null : (View) getParent();
        if (preview) { } // as the home shows it unfolded: what each switch adds stays readable
        else if (screen != null && screen.getHeight() > 0 && getWidth() > 0) {
            // Would scroll: fold, one step at a time, the ones that lose least first. Nothing essential goes: what waits
            // in the hub, the date, the next things and every button stay.
            if (over(screen)) fill(true); // the cards as chips
            if (over(screen) && !tiles()) { trio = true; fill(true); } // three chips to a row
            if (over(screen)) { // the date on one line; the greeting goes, what waits in the hub stays
                tight = true;
                if (Hub.waiting(home) == 0) greet.setVisibility(GONE);
                date.setText(clock(getContext(), clockStyle(getContext()), new Date(), true)); // the style kept, on one line
                date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
                date.setPadding(px(6), px(8), 0, px(6));
            }
            if (over(screen) && tiles()) { plain = true; fill(true); } // tiles still too tall: the chips', smaller
            if (over(screen) && !trio) { trio = true; fill(true); }
            if (over(screen)) { thin = true; dots(8); } // the day dots closer to what is around them
            if (over(screen)) { bare = true; quickRows(); } // the buttons' icons alone
        } else post(() -> { if (getHeight() > 0) refresh(); }); // not laid out yet: decide once it is
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).invalidate();
        if (tight != wasTight) { // the date changes size: it fades back in rather than jump
            date.setAlpha(0f);
            date.animate().alpha(1f).setStartDelay(Ui.T_OPEN / 3).setDuration(Ui.T_OPEN).start();
        }
    }

    /** Measured at the screen's width: taller than the screen, it would scroll. */
    private boolean over(View screen) {
        measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return getMeasuredHeight() > screen.getHeight();
    }

    private void dots(int gapDp) {
        LayoutParams l = (LayoutParams) dayDots.getLayoutParams();
        if (l.topMargin == px(gapDp)) return;
        l.topMargin = l.bottomMargin = px(gapDp);
        dayDots.setLayoutParams(l);
    }

    /**
     * Something under the home grew or shrank after it was built (the activity card's second message, a longer text):
     * it folds again, its parts sliding from where they were to where they go, rather than jumping or being covered.
     */
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (preview || reflowing || !(getParent() instanceof View screen) || screen.getHeight() == 0) return;
        if (getHeight() > screen.getHeight() && !bare && getHeight() != reflowedAt) { // once per height: a measure that disagrees with the layout cannot loop
            reflowedAt = getHeight();
            reflowing = true;
            post(this::reflow);
        }
    }

    private boolean reflowing;
    private int reflowedAt;

    /** refresh(), its parts moving from their old place to the new one (and the rebuilt ones fading in). */
    void reflow() {
        int n = getChildCount();
        int[] was = new int[n];
        for (int i = 0; i < n; i++) was[i] = getChildAt(i).getTop();
        refresh();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { reflowing = false; return; }
        getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                getViewTreeObserver().removeOnPreDrawListener(this);
                reflowing = false;
                for (int i = 0; i < Math.min(n, getChildCount()); i++) {
                    View v = getChildAt(i);
                    if (v.getVisibility() != VISIBLE) continue;
                    v.setTranslationY(was[i] - v.getTop());
                    if (v == cards || v == quickBox) v.setAlpha(0.35f); // rebuilt: its new rows come in
                    v.animate().translationY(0).alpha(1).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).withLayer().start();
                }
                return true;
            }
        });
    }

    /** What a background read calls once done: this card, and the home's too when this is the settings' copy. */
    private Runnable again() { return preview ? () -> { refresh(); home.today.refresh(); } : this::refresh; }

    private void fill(boolean compact) {
        this.compact = compact;
        chips = null;
        lastTile = null;
        cards.removeAllViews();
        if (Setup.on(prefs, "show_event")) event();
        if (Setup.on(prefs, "show_alarm")) alarm();
        if (Setup.on(prefs, "show_calls") && Home.missedCalls() > 0) {
            int m = Home.missedCalls();
            card("phone", m == 1 ? L.t("appel manqué") : L.t("appels manqués"), m, String.valueOf(m), v -> home.openHub());
        }
        boolean free = "masonry".equals(prefs.getString(LOOK, "auto"));
        if (free && !Home.tasks.isEmpty()) { // a masonry tile has the room: the next three tasks
            java.util.List<String> next = new java.util.ArrayList<>();
            for (int i = 0; i < Math.min(3, Home.tasks.size()); i++) next.add(Notebook.Entry.of(Home.tasks.get(i)).title);
            detail = TextUtils.join("\n", next);
        }
        if (Setup.on(prefs, "show_tasks")) card("list", Home.tasks.isEmpty() ? L.t("rien à faire") : Notebook.Entry.of(Home.tasks.get(0)).title, Home.tasks.size(),
                Home.tasks.isEmpty() ? L.t("0 tâche") : String.valueOf(Home.tasks.size()), v -> home.showTasks());
        detail = null;
        if (free && !Home.notes.isEmpty()) { // the last note's title and the start of its text
            Notebook.Entry n = Notebook.Entry.of(Home.notes.get(0));
            detail = TextUtils.isEmpty(n.body) ? n.title : n.title + "\n" + n.body;
        }
        if (Setup.on(prefs, "show_notes")) card("note", Home.notes.isEmpty() ? L.t("rien de noté") : Notebook.Entry.of(Home.notes.get(0)).title, Home.notes.size(),
                Home.notes.isEmpty() ? L.t("0 note") : String.valueOf(Home.notes.size()), v -> home.openNotebook(Notebook.NOTES));
        detail = null;
        // The owner's build's own card (personal/Mine): {its switch's pref, icon, text, brief, sub, what a tap does}.
        if (Home.mine("card", home) instanceof Object[] own && Setup.on(prefs, (String) own[0]))
            card((String) own[1], (String) own[2], 0, (String) own[3], (String) own[4], v -> ((Runnable) own[5]).run());
        Object[] b = Body.card(home);
        if (b != null) card((String) b[1], (String) b[2], 0, (String) b[3], (String) b[4], v -> ((Runnable) b[5]).run());
        boolean evening = Setup.on(prefs, "show_recap") && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 20;
        String[] spent = Setup.on(prefs, Limits.REPORT) || evening ? Limits.report(home, again()) : null; // read in the background, then here
        if (evening) recap(spent);
        else if (spent != null) card("clock", spent[0], 0, trio || tiles() ? spent[1].replace(L.t(" d'écran"), "") : spent[1], // narrow: the time whole
                trio ? L.t("d'écran") : tiles() ? L.t("d'écran, ") + spent[2] : spent[2],
                v -> { Setup.tab = L.t("Temps"); home.openSetup(true); });
    }

    /** From 20 h, in place of the screen time: what the day counted, the tasks ticked and the notes written with Tessel. */
    private void recap(String[] spent) {
        long midnight = Notebook.day(System.currentTimeMillis());
        int done = 0, notes = 0;
        for (org.json.JSONObject o : Journal.list(home)) {
            if (o.optLong("at") < midnight) continue;
            if (Journal.DONE.equals(o.optString("k"))) done++;
            else if (Journal.NOTE.equals(o.optString("k"))) notes++;
        }
        java.util.List<String> said = new java.util.ArrayList<>();
        // {the figure, what it counts}: read at a glance, the number first and large, as the clock above
        java.util.List<String[]> figures = new java.util.ArrayList<>();
        if (done > 0) { said.add(done + L.t(done == 1 ? " tâche faite" : " tâches faites")); figures.add(new String[]{String.valueOf(done), L.t(done == 1 ? "tâche faite" : "tâches faites")}); }
        if (notes > 0) { said.add(notes + L.t(notes == 1 ? " note" : " notes")); figures.add(new String[]{String.valueOf(notes), L.t(notes == 1 ? "note écrite" : "notes écrites")}); }
        if (spent != null) {
            said.add(spent[1]);
            String time = spent[1].replace(L.t(" d'écran"), "");
            figures.add(new String[]{time, spent[2].equals(L.t("aujourd'hui")) ? L.t("d'écran") : L.t("d'écran, ") + spent[2]});
        }
        if (said.isEmpty()) return; // nothing counted: no card
        String line = TextUtils.join(" · ", said);
        OnClickListener open = v -> { Setup.tab = L.t("Temps"); home.openSetup(true); };
        // Folded (the home is full), the figures stay, smaller and without the title: a row of their own.
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(VERTICAL);
        c.setPadding(px(18), px(compact ? 10 : 14), px(18), px(compact ? 10 : 16));
        c.setBackground(panel(18));
        c.setContentDescription(L.t("ta journée, ") + line);
        LinearLayout head = new LinearLayout(home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new Icon(home, "moon", true), new LayoutParams(px(16), px(16)));
        TextView title = line(L.t("ta journée"), Tile.dim, 13, 500);
        title.setPadding(px(8), 0, 0, 0);
        head.addView(title);
        if (!compact) c.addView(head);
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (!compact) row.setPadding(0, px(10), 0, 0);
        else row.addView(new Icon(home, "moon", true), new LayoutParams(px(18), px(18)));
        for (int i = 0; i < figures.size(); i++) {
            LinearLayout f = new LinearLayout(home);
            f.setOrientation(VERTICAL);
            TextView big = line(figures.get(i)[0], Tile.ink, compact ? 20 : 30, 600);
            big.setFontFeatureSettings("tnum");
            TextView what = line(figures.get(i)[1], Tile.dim, compact ? 12 : 13, 400);
            what.setSingleLine(compact);
            what.setMaxLines(compact ? 1 : 2);
            f.addView(big);
            f.addView(what);
            LayoutParams fl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
            if (compact && i == 0) fl.leftMargin = px(14);
            if (i > 0) { // a hairline between figures, as the columns of a ledger
                View rule = new View(home);
                rule.setBackgroundColor(Tile.line);
                LayoutParams rl = new LayoutParams(Math.max(1, px(1)), LayoutParams.MATCH_PARENT);
                rl.setMargins(0, px(6), px(14), px(6));
                row.addView(rule, rl);
            }
            row.addView(f, fl);
        }
        c.addView(row);
        c.setOnClickListener(open);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(10);
        cards.addView(c, lp);
    }

    /** The next alarm set in any clock app, when there is one: its time and day; a tap opens it in that app. */
    private void alarm() {
        android.app.AlarmManager.AlarmClockInfo next = home.getSystemService(android.app.AlarmManager.class).getNextAlarmClock();
        if (next == null) return;
        long at = next.getTriggerTime();
        String hm = fmt(Ui.hm()).format(new Date(at));
        String day = android.text.format.DateUtils.isToday(at) ? L.t("aujourd'hui")
                : android.text.format.DateUtils.isToday(at - android.text.format.DateUtils.DAY_IN_MILLIS) ? L.t("demain")
                : fmt("EEEE").format(new Date(at));
        android.app.PendingIntent show = next.getShowIntent();
        card("alarm", L.t("alarme · ") + day + " " + hm, 0, hm, L.t("alarme ") + day, v -> {
            try {
                if (show == null) throw new android.app.PendingIntent.CanceledException();
                show.send(home, 0, null, null, null, null, android.app.ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
            } catch (android.app.PendingIntent.CanceledException e) {
                home.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), v);
            }
        });
    }

    /** Today's agenda, as a small widget: every event of the day with its time, those over faded; a tap opens Duo. */
    private void event() {
        if (!home.granted(Manifest.permission.READ_CALENDAR)) {
            card("calendar", L.t("agenda à autoriser"), 0, "agenda", v -> home.askPermissions());
            return;
        }
        if (compact) { // among others: a chip with the next event's time
            long now = System.currentTimeMillis();
            String brief = null, sub = null, said = null;
            for (Object[] r : day) if ((boolean) r[3] || (long) r[2] > now) {
                String name = TextUtils.isEmpty((String) r[0]) ? L.t("événement") : (String) r[0];
                brief = (boolean) r[3] ? L.t("journée") : fmt(Ui.hm()).format(new Date((long) r[1]));
                said = L.t("Agenda, ") + brief + ", " + name;
                sub = name;
                break;
            }
            if (brief == null && soon != null) { // nothing left today: the next one, its day said so it can't pass for today's
                String name = TextUtils.isEmpty((String) soon[0]) ? L.t("événement") : (String) soon[0];
                brief = soonDay("EEE d");
                said = L.t("Agenda, prochain, ") + soonDay("EEEE d MMMM") + ", " + name;
                sub = name;
            }
            if (brief != null && "masonry".equals(prefs.getString(LOOK, "auto"))) { // the room for the next three: time, then name
                java.util.List<String> next = new java.util.ArrayList<>();
                for (Object[] r : day) if (next.size() < 3 && ((boolean) r[3] || (long) r[2] > now))
                    next.add(((boolean) r[3] ? L.t("journée") : fmt(Ui.hm()).format(new Date((long) r[1])))
                            + "  " + (TextUtils.isEmpty((String) r[0]) ? L.t("événement") : (String) r[0]));
                detail = TextUtils.join("\n", next);
            }
            if (brief != null) chip("calendar", brief, sub, said, v -> home.openCalendar(v)); // nothing planned: no chip, the others take its room
            detail = null;
            return;
        }
        long now = System.currentTimeMillis();
        LinearLayout w = new LinearLayout(home);
        w.setOrientation(VERTICAL);
        w.setPadding(px(16), px(14), px(16), px(12));
        w.setBackground(panel(18));
        LinearLayout head = new LinearLayout(home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new Icon(home, "calendar", true), new LayoutParams(px(20), px(20)));
        TextView title = line(L.t("Aujourd'hui"), Tile.ink, 16, 500);
        title.setPadding(px(14), 0, 0, 0);
        head.addView(title);
        w.addView(head);
        int shown = 0, more = 0;
        SimpleDateFormat hm = fmt(Ui.hm());
        {
            for (Object[] r : day) {
                if (shown == (compact ? 2 : 5)) { more++; continue; }
                boolean allDay = (boolean) r[3], over = !allDay && (long) r[2] <= now;
                String name = TextUtils.isEmpty((String) r[0]) ? L.t("événement") : (String) r[0];
                LinearLayout row = new LinearLayout(home);
                row.setPadding(0, px(8), 0, 0);
                TextView at = line(allDay ? L.t("journée") : hm.format(new Date((long) r[1])), over ? Tile.dim : Tile.accentInk, 14, 500);
                at.setMinWidth(px(64));
                row.addView(at);
                TextView t = line(name, over ? Tile.dim : Tile.ink, 15, 400);
                row.addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
                w.addView(row);
                shown++;
            }
        }
        boolean left = false;
        for (Object[] r : day) if ((boolean) r[3] || (long) r[2] > now) left = true;
        if (shown == 0) w.addView(pad(line(L.t("rien de prévu"), Tile.dim, 15, 400)));
        if (!left && soon != null) { // nothing left today: the next event, its day first, so it doesn't read as today's
            LinearLayout row = new LinearLayout(home);
            row.setPadding(0, px(8), 0, 0);
            boolean allDay = (boolean) soon[3];
            String name = TextUtils.isEmpty((String) soon[0]) ? L.t("événement") : (String) soon[0];
            TextView at = line(soonDay("EEE d"), Tile.accentInk, 14, 500);
            at.setMinWidth(px(64));
            row.addView(at);
            row.addView(line(allDay ? name : name + ", " + hm.format(new Date((long) soon[1])), Tile.ink, 15, 400),
                    new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            w.addView(pad(line(L.t("prochain"), Tile.dim, 12, 500)));
            w.addView(row);
        }
        if (more > 0) w.addView(pad(line("+ " + more + L.t(more > 1 ? " autres" : " autre"), Tile.dim, 13, 400)));
        w.setOnClickListener(v -> home.openCalendar(v));
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(10);
        cards.addView(w, lp);
    }

    private View rule() {
        View v = new View(home);
        v.setBackgroundColor(Tile.line);
        v.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        return v;
    }

    /** Today's events as {title, begin, end, allDay}, all-day first; read off the main thread, redrawn when they change. */
    private static java.util.List<Object[]> day = new java.util.ArrayList<>();
    /** The first event after today, within a month, as {title, begin, end, allDay}: shown once today has nothing left. */
    private static Object[] soon;
    private static String daySig = "";

    /** Once a redraw, not once a card built: the fold builds the cards up to six times, the chips too need the day. */
    private void loadDay() {
        if (!Setup.on(prefs, "show_event") || !home.granted(Manifest.permission.READ_CALENDAR)) return;
        Calendar day0 = Calendar.getInstance();
        day0.set(Calendar.HOUR_OF_DAY, 0);
        day0.set(Calendar.MINUTE, 0);
        day0.set(Calendar.SECOND, 0);
        long from = day0.getTimeInMillis();
        day0.add(Calendar.DAY_OF_MONTH, 1);
        long to = day0.getTimeInMillis();
        Home.io.execute(() -> {
            java.util.List<Object[]> rows = new java.util.ArrayList<>();
            StringBuilder sig = new StringBuilder();
            try (Cursor c = instances(home.getContentResolver(), new String[]{
                    CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY}, from, to)) {
                while (c != null && c.moveToNext()) rows.add(new Object[]{c.getString(0), c.getLong(1), c.getLong(2), c.getInt(3) == 1});
            } catch (RuntimeException ignored) {
            }
            Object[] next = null;
            try (Cursor c = instances(home.getContentResolver(), new String[]{
                    CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY}, to, to + 31L * 86_400_000)) {
                // an all-day event is a date stored at midnight UTC: its date, not its instant, must be tomorrow or later
                java.time.LocalDate tomorrow = java.time.Instant.ofEpochMilli(to).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                while (c != null && c.moveToNext()) {
                    boolean allDay = c.getInt(3) == 1;
                    if (allDay ? java.time.Instant.ofEpochMilli(c.getLong(1)).atZone(java.time.ZoneOffset.UTC).toLocalDate().isBefore(tomorrow) : c.getLong(1) < to) continue;
                    next = new Object[]{c.getString(0), c.getLong(1), c.getLong(2), allDay};
                    break;
                }
            } catch (RuntimeException ignored) {
            }
            rows.sort((x, y) -> Boolean.compare((boolean) y[3], (boolean) x[3]) != 0 ? Boolean.compare((boolean) y[3], (boolean) x[3])
                    : Long.compare((long) x[1], (long) y[1]));
            for (Object[] r : rows) sig.append(r[0]).append(r[1]).append(r[2]).append(r[3]).append('|');
            if (next != null) sig.append("next").append(next[0]).append(next[1]);
            String s = sig.toString();
            Object[] n = next;
            post(() -> {
                if (s.equals(daySig)) return;
                daySig = s;
                day = rows;
                soon = n;
                refresh();
            });
        });
    }

    /** The next event's day: an all-day one's date is read in UTC, where it is stored, or it shows the day before in America. */
    private static String soonDay(String pattern) {
        SimpleDateFormat f = fmt(pattern);
        if ((boolean) soon[3]) { f = new SimpleDateFormat(pattern, L.locale()); f.setTimeZone(java.util.TimeZone.getTimeZone("UTC")); } // not the shared one
        return f.format(new Date((long) soon[1]));
    }

    /** Instances between two times, without Duo's calendar named "partner": the user sees shared events and their own (home and hub). */
    static Cursor instances(android.content.ContentResolver r, String[] columns, long from, long to) {
        StringBuilder skip = new StringBuilder();
        try (Cursor c = r.query(CalendarContract.Calendars.CONTENT_URI, new String[]{CalendarContract.Calendars._ID},
                CalendarContract.Calendars.ACCOUNT_NAME + "='Duo' AND " + CalendarContract.Calendars.NAME + "='partner'", null, null)) {
            while (c != null && c.moveToNext()) skip.append(skip.length() == 0 ? "" : ",").append(c.getLong(0));
        }
        android.net.Uri.Builder range = CalendarContract.Instances.CONTENT_URI.buildUpon();
        android.content.ContentUris.appendId(range, from);
        android.content.ContentUris.appendId(range, to);
        return r.query(range.build(), columns, skip.length() == 0 ? null : CalendarContract.Instances.CALENDAR_ID + " NOT IN (" + skip + ")",
                null, CalendarContract.Instances.BEGIN);
    }

    private TextView line(String s, int color, float sp, int weight) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTypeface(Ui.face(weight));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private View pad(TextView t) {
        t.setPadding(0, px(8), 0, 0);
        return t;
    }

    /** A line icon; accent ones are drawn in Tessel's colour. */
    static final class Icon extends View {
        String name;
        private final boolean accent;
        /** A colour of its own (0: ink or accent), e.g. on a lit button. */
        int tint;
        /** How much of it is drawn, left to right: below 1 while it writes itself. */
        float reveal = 1f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Icon(Context c, String name, boolean accent) {
            super(c);
            this.name = name;
            this.accent = accent;
        }

        @Override protected void onDraw(Canvas c) {
            p.setColor(tint != 0 ? tint : accent ? Tile.ACCENT : Tile.ink);
            p.setStrokeWidth(1.6f * getResources().getDisplayMetrics().density);
            if (reveal < 1f) c.clipRect(0, 0, getWidth() * reveal, getHeight());
            Icons.draw(c, name, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth() - getPaddingLeft() - getPaddingRight(), getHeight() - getPaddingTop() - getPaddingBottom()), p);
        }
    }

    /** The first home after the first steps: its parts rise in one after another, as tiles do. Once. */
    void enter() {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() != VISIBLE) continue;
            v.setAlpha(0f);
            v.setTranslationY(14 * d); // the settings' rise: same distance, curve and step
            v.animate().alpha(1f).translationY(0).setStartDelay((long) Ui.T_STAGGER * i).setDuration(Ui.T_OPEN)
                    .setInterpolator(Ui.SPRING).withLayer().start();
        }
    }

    /**
     * The day as 24 marks (with the minutes, in four blocks of six, so no one has to count them): hours gone
     * in ink, this hour in the accent, the rest faint. "clock" adds a row under it, the hour's twelve 5-minute marks in
     * quarters, drawn right under it: a clock read at a glance (free, asked by a tester). Dots, ticks, squares and the line are a supporter's extra.
     */
    static final class DayDots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** null: the one in the settings; the settings' preview sets its own. */
        String style;
        /** The settings' preview: which hours are written, null as in the settings. */
        String written;

        /** The hours written under the row (a supporter's extra): "none", "some" (0, 6, 12, 18 h and now) or "all". */
        static String written(Context c) { return Plus.has(c) ? c.getSharedPreferences("tessel", 0).getString("hours_written", "none") : "none"; }

        /** The style shown: the supporter's choice, else dots, or the clock, which is free. */
        static String style(Context c) { return styleOf(c, "hours_style", "dots", "clock"); }

        /** Its height in dp: one row, or two with the clock, and room for the hours written under. */
        static int tall(Context c, String style, String written) {
            return (style.equals("clock") ? 28 : 12) + (written.equals("none") ? 0 : 18);
        }

        /** Mark i of n, in blocks of per with a gap between blocks, across w (h the mark's room at each end). */
        static float at(int i, int n, int per, float w, float h) {
            float gap = 0.9f, step = (w - h) / ((n - 1) + gap * (n / per - 1));
            return h / 2f + step * (i + gap * (i / per));
        }

        private int said = -1; // the hour TalkBack last got: told again only when it changes
        DayDots(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            Calendar now = Calendar.getInstance();
            int hour = now.get(Calendar.HOUR_OF_DAY);
            String st = style != null ? style : style(getContext());
            String which = written != null ? written : written(getContext());
            boolean words = !which.equals("none"), all = which.equals("all");
            float d = getResources().getDisplayMetrics().density;
            float h = 12 * d, r = h * 0.27f, y = h / 2f;
            int per = st.equals("clock") ? 6 : 24; // blocks of six only with the minutes, to read them; the other styles close together
            if (words) { // 0, 6, 12, 18 h and this hour, under where their marks stand
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize((all ? 9.5f : 11) * getResources().getDisplayMetrics().scaledDensity);
                boolean line = st.equals("line");
                for (int i = 0; i < 24; i++) {
                    if (!all && i % 6 != 0 && i != hour) continue;
                    if (!all && i != hour && Math.abs(i - hour) < 2) continue; // no two numbers on top of each other
                    float x = line ? h / 2f + (getWidth() - h) * i / 24f : at(i, 24, per, getWidth(), h);
                    p.setColor(i == hour ? Tile.ACCENT : Tile.ink);
                    p.setAlpha(i == hour ? 255 : 150);
                    p.setTypeface(Ui.face(i == hour ? 600 : 400));
                    int twelve = i % 12 == 0 ? 12 : i % 12;
                    String t = Ui.h24 ? (all ? String.valueOf(i) : i + " h") : all ? String.valueOf(twelve) : twelve + (i < 12 ? " am" : " pm");
                    float half = p.measureText(t) / 2f;
                    x = Math.max(half, Math.min(getWidth() - half, x)); // "0 h" kept whole at the edge
                    c.drawText(t, x, getHeight() - p.descent(), p);
                }
            }
            if (st.equals("line")) { // a hairline across the day, ink up to this minute, the accent dot riding on it
                float x0 = h / 2f, x1 = getWidth() - h / 2f, at = x0 + (x1 - x0) * (hour + now.get(Calendar.MINUTE) / 60f) / 24f;
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(h * 0.14f);
                p.setColor(Tile.ink); p.setAlpha(60); c.drawLine(at, y, x1, y, p);
                p.setAlpha(235); c.drawLine(x0, y, at, y, p);
                for (int i = 6; i < 24; i += 6) { float x = x0 + (x1 - x0) * i / 24f; p.setAlpha(i <= hour ? 235 : 90); c.drawCircle(x, y, h * 0.16f, p); }
                p.setColor(Tile.ACCENT); c.drawCircle(at, y, r * 1.15f, p);
            } else for (int i = 0; i < 24; i++) {
                p.setColor(i == hour ? Tile.ACCENT : Tile.ink);
                p.setAlpha(i == hour ? 255 : i < hour ? 235 : 60);
                float x = at(i, 24, per, getWidth(), h), k = i == hour ? 1.15f : i % 6 == 0 ? 1f : 0.78f; // 6 h, noon and 18 h a touch larger
                switch (st) {
                    case "ticks": case "clock": { float w = h * 0.12f, half = h * 0.42f * k; c.drawRoundRect(x - w, y - half, x + w, y + half, w, w, p); break; }
                    case "squares": { float s = r * k * 0.9f; c.drawRect(x - s, y - s, x + s, y + s, p); break; }
                    default: c.drawCircle(x, y, r * k, p);
                }
            }
            if (st.equals("clock")) { // the minutes as a zoom on this hour: twelve 5-minute ticks in quarters, right under its mark
                int slot = now.get(Calendar.MINUTE) / 5;
                float my = h + 10 * d, w = h * 0.1f, half = 4 * d;
                float hx = at(hour, 24, per, getWidth(), h), span = getWidth() / 3.4f; // room between the quarters: no barcode
                float x0 = Math.max(h / 2f, Math.min(getWidth() - h / 2f - span, hx - span / 2f));
                for (int i = 0; i < 12; i++) {
                    p.setColor(i == slot ? Tile.ACCENT : Tile.ink);
                    p.setAlpha(i == slot ? 255 : i < slot ? 235 : 60);
                    float x = x0 - h / 2f + at(i, 12, 3, span + h, h);
                    c.drawRoundRect(x - w, my - half, x + w, my + half, w, w, p);
                }
                String t = fmt(Ui.hm()).format(now.getTime()); // TalkBack hears the hour as the cards write it
                if (!t.equals(getContentDescription())) setContentDescription(t);
                return;
            }
            if (hour != said) { said = hour; setContentDescription(hour + L.t(" h, ") + (24 - hour) + L.t(" heures avant minuit")); }
        }
    }
}
