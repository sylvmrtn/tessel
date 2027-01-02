package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * App limits (Réglages > Temps d'écran), for the apps given a daily limit or put in a group: a pause before they open,
 * rest hours, a cap on opens and on one sitting, the daily time; past any of them a screen covers the app, offering home
 * or five minutes more (dearer each time). The island's accessibility service tells which app is in front.
 */
final class Limits {
    /** Daily limits one can pick, in minutes; 0 is none. */
    static final int[] CHOICES = {0, 15, 30, 45, 60, 90, 120};
    private static final long MORE = 5 * 60_000L, AGAIN = 60_000L; // back within a minute: the same sitting

    // The settings, with their defaults (Réglages > Temps d'écran > Blocage).
    static final String PAUSE = "lim_pause", PAUSE_S = "lim_pause_s", ISLAND = "lim_island", DEARER = "lim_dearer",
            NIGHT = "lim_night", NIGHT_FROM = "lim_from", NIGHT_TO = "lim_to", OPENS = "lim_opens", SESSION = "lim_session",
            REST = "lim_rest", SCROLLS = "lim_scrolls", DELAY = "lim_delay", REPORT = "lim_report", GOAL = "lim_goal";

    static boolean on(Context c, String k) {
        return prefs(c).getBoolean(k, !k.equals(NIGHT)); // all on but the rest hours, which need their hours chosen
    }

    static int num(Context c, String k) {
        int def;
        switch (k) {
            case PAUSE_S: def = 5; break;
            case NIGHT_FROM: def = 23; break;
            case NIGHT_TO: def = 7; break;
            case REST: def = 20; break;
            case GOAL: def = 120; break;
            default: def = 0; // OPENS, SESSION: none
        }
        return prefs(c).getInt(k, def);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static String front;
    private static View shown;
    private static boolean blocking; // the screen up is a block, not the pause
    private static Runnable check;
    private static final Map<String, Long> sitting = new HashMap<>(), passed = new HashMap<>(), gone = new HashMap<>();
    private static int scrolls = -1;
    private static long scrollDay;

    private Limits() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }

    // ---------- What is limited ----------

    static int minutes(Context c, String pkg) { return prefs(c).getInt("limit_" + pkg, 0); }

    static void set(Context c, String pkg, int min) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (min <= 0) e.remove("limit_" + pkg); else e.putInt("limit_" + pkg, min);
        e.apply();
    }

    /** The apps with their own limit, by package. */
    static Map<String, Integer> all(Context c) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet())
            if (e.getKey().startsWith("limit_") && e.getValue() instanceof Integer) out.put(e.getKey().substring(6), (Integer) e.getValue());
        return out;
    }

    /** Apps sharing one daily limit ("Réseaux": the time spent in any of them counts for all). */
    static final class Group {
        final String id;
        String name;
        Set<String> apps;
        int limit;

        Group(String id, String name, Set<String> apps, int limit) { this.id = id; this.name = name; this.apps = apps; this.limit = limit; }
    }

    static List<Group> groups(Context c) {
        SharedPreferences p = prefs(c);
        List<Group> out = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(p.getStringSet("groups", new HashSet<>())))
            out.add(new Group(id, p.getString("group_" + id + "_name", "Groupe"), new HashSet<>(p.getStringSet("group_" + id + "_apps", new HashSet<>())),
                    p.getInt("group_" + id + "_limit", 0)));
        return out;
    }

    static void save(Context c, Group g) {
        SharedPreferences p = prefs(c);
        Set<String> ids = new HashSet<>(p.getStringSet("groups", new HashSet<>()));
        ids.add(g.id);
        p.edit().putStringSet("groups", ids).putString("group_" + g.id + "_name", g.name).putStringSet("group_" + g.id + "_apps", g.apps)
                .putInt("group_" + g.id + "_limit", g.limit).apply();
    }

    static void delete(Context c, Group g) {
        SharedPreferences p = prefs(c);
        Set<String> ids = new HashSet<>(p.getStringSet("groups", new HashSet<>()));
        ids.remove(g.id);
        p.edit().putStringSet("groups", ids).remove("group_" + g.id + "_name").remove("group_" + g.id + "_apps").remove("group_" + g.id + "_limit").apply();
    }

    private static Group groupOf(Context c, String pkg) {
        for (Group g : groups(c)) if (g.apps.contains(pkg)) return g;
        return null;
    }

    /** An app the limits watch: a daily limit of its own, or a group. */
    static boolean limited(Context c, String pkg) { return minutes(c, pkg) > 0 || groupOf(c, pkg) != null; }

    static String label(int min) { return min <= 0 ? L.t("Aucune") : min % 60 == 0 ? min / 60 + " h" : Health.duration(min * 60_000L); }

    static long midnight() {
        java.util.Calendar d = java.util.Calendar.getInstance();
        d.set(java.util.Calendar.HOUR_OF_DAY, 0); d.set(java.util.Calendar.MINUTE, 0);
        d.set(java.util.Calendar.SECOND, 0); d.set(java.util.Calendar.MILLISECOND, 0);
        return d.getTimeInMillis();
    }

    /** A count kept for today only ("day:n"), zero on another day. */
    private static int today(Context c, String k) {
        String v = prefs(c).getString(k, "");
        int at = v.indexOf(':');
        return at > 0 && v.substring(0, at).equals(String.valueOf(midnight())) ? Integer.parseInt(v.substring(at + 1)) : 0;
    }

    private static void today(Context c, String k, int n) { prefs(c).edit().putString(k, midnight() + ":" + n).apply(); }

    private static boolean night(Context c) {
        if (!on(c, NIGHT)) return false;
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), a = num(c, NIGHT_FROM), b = num(c, NIGHT_TO);
        return a <= b ? h >= a && h < b : h >= a || h < b; // 23 h to 7 h goes over midnight
    }

    // ---------- Scrolls ----------

    /** Today's scrolls in limited apps, counted while one is in front. */
    static int scrolls(Context c) {
        if (scrolls < 0 || scrollDay != midnight()) { scrolls = today(c, "lim_scrolled"); scrollDay = midnight(); }
        return scrolls;
    }

    /** A scroll in the app in front (IslandService, only while a limited app is there). */
    static void scrolled(Context c, CharSequence pkg) {
        if (front == null || pkg == null || !front.contentEquals(pkg)) return;
        scrolls(c);
        scrolls++;
        if (scrolls % 25 == 0) today(c, "lim_scrolled", scrolls); // saved now and then, not at each one
    }

    // ---------- The app in front ----------

    /** The app in front changed (IslandService): its pause, its limits, then a check again when what is left runs out. */
    static void front(AccessibilityService s, String pkg) {
        if (pkg == null || pkg.equals(front)) return;
        long now = System.currentTimeMillis();
        if (front != null) gone.put(front, now);
        if (scrolls >= 0) today(s, "lim_scrolled", scrolls);
        front = pkg;
        if (check != null) main.removeCallbacks(check);
        check = null;
        Island.limit(null, 0);
        if (shown != null && !pkg.equals(shown.getTag())) hide(s);
        boolean watched = limited(s, pkg) && Health.usageAllowed(s);
        if (s instanceof IslandService) ((IslandService) s).scrolls(watched && on(s, SCROLLS));
        if (!watched) return;
        Long was = gone.get(pkg);
        boolean fresh = was == null || now - was > AGAIN; // not back from a share sheet or a quick look elsewhere
        if (fresh) {
            sitting.put(pkg, now);
            today(s, "lim_opened_" + pkg, today(s, "lim_opened_" + pkg) + 1);
        }
        judge(s, pkg, fresh);
    }

    /** Whether the app may stay, and for how long: blocks it, or pauses first, or waits for the next check. */
    private static void judge(AccessibilityService s, String pkg, boolean fresh) {
        long now = System.currentTimeMillis();
        long grace = prefs(s).getLong("lim_grace_" + pkg, 0);
        if (grace > now) { // five minutes more: nothing else counts until they are up
            if (on(s, ISLAND)) Island.limit(pkg, grace);
            later(s, pkg, grace - now + 500);
            return;
        }
        if (night(s)) { block(s, pkg, L.t("Heures de repos"), L.t("jusqu'à ") + num(s, NIGHT_TO) + " h"); return; }
        long rest = prefs(s).getLong("lim_rest_" + pkg, 0);
        if (rest > now) {
            block(s, pkg, L.t("Une pause"), L.t("possible à nouveau à ") + android.text.format.DateFormat.format(Ui.hm(), rest));
            return;
        }
        int opens = num(s, OPENS), opened = today(s, "lim_opened_" + pkg);
        if (opens > 0 && opened > opens) { block(s, pkg, L.t("Ouverte trop souvent aujourd'hui"), opened + L.t(" ouvertures pour ") + opens + L.t(" prévues")); return; }
        Group g = groupOf(s, pkg);
        int own = minutes(s, pkg), session = num(s, SESSION);
        Long start = sitting.get(pkg);
        new Thread(() -> { // a day of events: read off the main thread
            Map<String, Long> used = Health.screenTimeForLimits(s, midnight(), System.currentTimeMillis());
            long u = used.getOrDefault(pkg, 0L), gu = 0;
            if (g != null) for (String a : g.apps) gu += used.getOrDefault(a, 0L);
            long t = System.currentTimeMillis(), leftOwn = own > 0 ? own * 60_000L - u : Long.MAX_VALUE,
                    leftGroup = g != null && g.limit > 0 ? g.limit * 60_000L - gu : Long.MAX_VALUE,
                    leftSitting = session > 0 && start != null ? start + session * 60_000L - t : Long.MAX_VALUE;
            long groupUsed = gu;
            main.post(() -> {
                if (!pkg.equals(front)) return; // left meanwhile
                if (leftSitting <= 0) {
                    long until = System.currentTimeMillis() + num(s, REST) * 60_000L;
                    prefs(s).edit().putLong("lim_rest_" + pkg, until).apply();
                    sitting.remove(pkg);
                    block(s, pkg, L.t("Une pause"), session + L.t(" min d'affilée, possible à nouveau à ") + android.text.format.DateFormat.format(Ui.hm(), until));
                } else if (leftOwn <= 0) {
                    block(s, pkg, L.t("Limite atteinte"), Health.duration(u) + L.t(" aujourd'hui, pour ") + label(own) + L.t(" prévues"));
                } else if (leftGroup <= 0) {
                    block(s, pkg, L.t("Limite de ") + g.name + L.t(" atteinte"), Health.duration(groupUsed) + L.t(" aujourd'hui, pour ") + label(g.limit) + L.t(" prévues"));
                } else {
                    long l = Math.min(leftOwn, Math.min(leftGroup, leftSitting));
                    if (l != Long.MAX_VALUE) {
                        if (on(s, ISLAND)) Island.limit(pkg, System.currentTimeMillis() + l);
                        later(s, pkg, l + 500);
                    }
                    Long seen = passed.get(pkg);
                    if (fresh && on(s, PAUSE) && (seen == null || System.currentTimeMillis() - seen > AGAIN)) pause(s, pkg);
                }
            });
        }).start();
    }

    private static void later(AccessibilityService s, String pkg, long in) {
        Runnable[] self = new Runnable[1];
        self[0] = () -> { if (check == self[0] && pkg.equals(front)) judge(s, pkg, false); };
        check = self[0];
        main.postDelayed(check, in);
    }

    // ---------- The screens over the app ----------

    /** A few seconds before the app: what for? Going on waits out the count; home is right there. */
    private static void pause(AccessibilityService s, String pkg) {
        CharSequence name = name(s, pkg);
        LinearLayout v = screen(s, pkg, "play", false, L.t("Une respiration"), name + L.t(", pour quoi faire ?"));
        int secs = num(s, PAUSE_S);
        LinearLayout row = row(s, v);
        row.addView(button(s, "home", L.t("Accueil"), true, () -> home(s)));
        View go = button(s, "play", String.valueOf(secs), false, () -> { passed.put(pkg, System.currentTimeMillis()); hide(s); });
        row.addView(go);
        add(s, v, L.t("Une respiration avant ") + name);
        wait(go, secs * 1000L, L.t("Continuer"));
    }

    private static void block(AccessibilityService s, String pkg, String title, String why) {
        if (shown != null && pkg.equals(shown.getTag()) && blocking) return;
        Island.limit(null, 0);
        CharSequence name = name(s, pkg);
        String sub = name + ", " + why + (on(s, SCROLLS) && scrolls(s) > 0 ? "\n" + scrolls(s) + L.t(" défilements aujourd'hui") : "");
        LinearLayout v = screen(s, pkg, "timer", true, title, sub);
        LinearLayout row = row(s, v);
        row.addView(button(s, "home", L.t("Accueil"), true, () -> home(s)));
        int n = today(s, "lim_more_" + pkg);
        long wait = !on(s, DEARER) ? 0 : n == 0 ? 0 : n == 1 ? 15_000 : n == 2 ? 60_000 : -1; // dearer each time; none past three
        View more = null;
        if (wait >= 0) {
            more = button(s, "plus", wait == 0 ? L.t("5 min") : String.valueOf(wait / 1000), false, () -> {
                today(s, "lim_more_" + pkg, n + 1);
                prefs(s).edit().putLong("lim_grace_" + pkg, System.currentTimeMillis() + MORE).apply();
                hide(s);
                judge(s, pkg, false);
            });
            row.addView(more);
        } else {
            TextView none = text(s, L.t("Plus de délai\naujourd'hui"), 13, 0x99FFFFFF);
            none.setGravity(Gravity.CENTER);
            none.setPadding(dp(s, 18), 0, dp(s, 18), 0);
            row.addView(none);
        }
        add(s, v, title + L.t(" pour ") + name);
        blocking = true;
        if (more != null && wait > 0) wait(more, wait, "5 min");
        Ui.buzz(v, android.view.HapticFeedbackConstants.REJECT);
    }

    private static void home(AccessibilityService s) {
        hide(s);
        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
    }

    /** The button stays dim and counts down its caption, then lights with its word. */
    private static void wait(View col, long ms, String word) {
        View button = ((LinearLayout) col).getChildAt(0);
        TextView caption = (TextView) ((LinearLayout) col).getChildAt(1);
        button.setEnabled(false);
        button.setAlpha(0.35f);
        long end = android.os.SystemClock.uptimeMillis() + ms;
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!col.isAttachedToWindow()) return; // the screen went
                long rest = end - android.os.SystemClock.uptimeMillis();
                if (rest > 0) {
                    caption.setText(String.valueOf((rest + 999) / 1000));
                    main.postDelayed(this, (rest - 1) % 1000 + 1);
                } else {
                    caption.setText(word);
                    button.setEnabled(true);
                    button.animate().alpha(1f).setDuration(Ui.T_FADE);
                }
            }
        };
        main.post(tick); // once the screen is up
    }

    private static LinearLayout screen(Context s, String pkg, String icon, boolean accent, String title, String sub) {
        LinearLayout v = new LinearLayout(s);
        v.setTag(pkg);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundColor(0xF7000000);
        v.setPadding(dp(s, 32), 0, dp(s, 32), 0);
        v.setClickable(true); // the app under it gets no touch
        Today.Icon i = new Today.Icon(s, icon, accent);
        if (!accent) i.tint = Color.WHITE;
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.addView(i, new LinearLayout.LayoutParams(dp(s, 56), dp(s, 56)));
        TextView t = text(s, title, 28, Color.WHITE);
        t.setTypeface(Ui.face(700));
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = dp(s, 20);
        v.addView(t, tl);
        TextView u = text(s, sub, 15, 0x99FFFFFF);
        u.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.topMargin = dp(s, 8);
        v.addView(u, ul);
        return v;
    }

    private static LinearLayout row(Context s, LinearLayout v) {
        LinearLayout row = new LinearLayout(s);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.topMargin = dp(s, 40);
        v.addView(row, rl);
        return row;
    }

    private static void add(AccessibilityService s, LinearLayout v, String say) {
        hide(s);
        v.setFocusableInTouchMode(true);
        v.setOnKeyListener((x, code, e) -> { // Back leaves for home, not into the app
            if (code != KeyEvent.KEYCODE_BACK) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) home(s);
            return true;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        try {
            s.getSystemService(WindowManager.class).addView(v, lp);
        } catch (RuntimeException e) {
            return; // the service is going away
        }
        shown = v;
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING);
        v.requestFocus();
        v.announceForAccessibility(say);
    }

    static void hide(Context c) {
        if (shown == null) return;
        View v = shown;
        shown = null;
        blocking = false;
        try { c.getSystemService(WindowManager.class).removeView(v); } catch (RuntimeException ignored) { /* already gone */ }
    }

    private static CharSequence name(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return pkg; }
    }

    /** A round icon button with a short caption under it; the main one filled in the accent. */
    private static View button(Context c, String icon, String say, boolean main, Runnable go) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        Today.Icon i = new Today.Icon(c, icon, false);
        i.tint = main ? Tile.onAccent : Color.WHITE;
        int p = dp(c, 18);
        i.setPadding(p, p, p, p);
        GradientDrawable plate = new GradientDrawable();
        plate.setShape(GradientDrawable.OVAL);
        if (main) plate.setColor(Tile.ACCENT); else plate.setStroke(dp(c, 1.5f), 0x66FFFFFF);
        i.setBackground(plate);
        i.setContentDescription(icon.equals("home") ? L.t("Retour à l'accueil") : icon.equals("plus") ? L.t("Cinq minutes de plus") : L.t("Continuer"));
        i.setOnClickListener(x -> { Ui.buzz(x, android.view.HapticFeedbackConstants.CONFIRM); go.run(); });
        col.addView(i, new LinearLayout.LayoutParams(dp(c, 64), dp(c, 64)));
        TextView t = text(c, say, 13, 0x99FFFFFF);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.topMargin = dp(c, 8);
        col.addView(t, l);
        return col;
    }

    private static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Ui.face(400));
        return t;
    }

    // ---------- The home's line ----------

    private static String[] report;
    private static long reportAt;
    private static String reportLang; // the card's words are read again when the language changes

    /**
     * The home card's line ("1 h 12 d'écran aujourd'hui, −20 % sur hier"), its chip ("1 h 12") and the chip's second line, or null; read again in the background past five minutes,
     * and changed calls back when it reads otherwise.
     */
    static String[] report(Context c, Runnable changed) {
        if (!Health.usageAllowed(c)) return null;
        long now = System.currentTimeMillis();
        String lang = L.locale().getLanguage();
        if (!lang.equals(reportLang)) { reportLang = lang; reportAt = 0; report = null; }
        if (now - reportAt > 5 * 60_000L) {
            reportAt = now;
            new Thread(() -> {
                long[] days = new long[2];
                long from = midnight() - 86_400_000L;
                Health.screenTime(c, from, System.currentTimeMillis(), days, from);
                String r = Health.duration(days[1]) + L.t(" d'écran aujourd'hui"), sub = L.t("aujourd'hui");
                // Yesterday scaled to this hour of the day, so the morning doesn't always read as a fall.
                long y = days[0] * Math.max(1, System.currentTimeMillis() - midnight()) / 86_400_000L;
                if (y > 10 * 60_000L) {
                    long pct = Math.round(100.0 * (days[1] - y) / y);
                    sub = pct == 0 ? L.t("comme hier") : (pct > 0 ? "+" : "−") + Math.abs(pct) + L.t(" % sur hier"); // on yesterday at this hour
                    r += ", " + sub;
                }
                String[] done = {r, Health.duration(days[1]) + L.t(" d'écran"), sub}; // the card's line; the chip's time and its line under
                main.post(() -> { if (report == null || !done[0].equals(report[0])) { report = done; changed.run(); } });
            }).start();
        }
        return report;
    }
}
