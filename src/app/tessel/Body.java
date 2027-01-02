package app.tessel;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Santé: the steps from the phone's own step sensor, counted by day, and last night guessed from the screen left off.
 * Off until turned on in Réglages › Santé; nothing leaves the phone. The sensor counts since the phone started: Tessel
 * keeps the last figure it read and adds what came since, day by day.
 */
final class Body {
    static final String ON = "health_on", CARD = "show_steps", GOAL = "steps_goal";
    static final String DAY = "steps_day", TODAY = "steps_today", LAST = "steps_last", PAST = "steps_past";
    /** The goal's range and step, in steps. */
    static final int GOAL_MIN = 1000, GOAL_MAX = 30000, GOAL_STEP = 500;
    /** An average stride, for the distance: an estimate, said as one. */
    static final float STRIDE_M = 0.75f;
    /** The owner's weight (kg) and height (cm), asked in Réglages, for the kcal and the stride; 0: not given. */
    static final String KG = "body_kg", CM = "body_cm";
    /** How many days of steps and push-ups to keep, the owner's choice: "all" (the default), "365" or "30". */
    static final String KEEP = "health_keep";

    /** Days of steps or push-ups that keeping only `keep` ("all", "365", "30") would drop now. */
    @SuppressWarnings("unchecked")
    static int dropped(Context c, SharedPreferences p, String keep) {
        int max;
        try { max = Integer.parseInt(keep); } catch (NumberFormatException e) { return 0; }
        long cut = day() - max + 1;
        java.util.Set<Long> days = new java.util.TreeSet<>(parse(p.getString(PAST, "")).headMap(cut).keySet());
        Object push = Home.mine("healthDays", c);
        if (push != null) for (Long d : ((java.util.Map<Long, double[]>) push).keySet()) if (d < cut) days.add(d);
        return days.size();
    }

    /** The days kept, 0: all of them. */
    static int keepDays(SharedPreferences p) {
        try { return Integer.parseInt(p.getString(KEEP, "all")); } catch (NumberFormatException e) { return 0; }
    }
    /** The weight assumed until one is given. */
    static final int KG_ASSUMED = 70;
    /** Home's request code for the "Activité physique" permission. */
    static final int PERMISSION = 8;

    private static SensorEventListener listener;

    static boolean on(SharedPreferences p) { return p.getBoolean(ON, false); }
    static int goal(SharedPreferences p) { return Integer.parseInt(p.getString(GOAL, "8000")); }
    static boolean allowed(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private static Sensor sensor(Context c) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        return sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
    }
    static boolean hasSensor(Context c) { return sensor(c) != null; }

    static long day() { return java.time.LocalDate.now().toEpochDay(); }

    /**
     * Listens while Tessel runs (its island service keeps it running), in batches so the phone sleeps between them.
     * shortcut: steps taken while Tessel isn't running count on the day they are next read, fine as the service runs.
     */
    static void start(Context c) {
        Context app = c.getApplicationContext();
        if (listener != null || !on(app.getSharedPreferences("tessel", 0)) || !allowed(app)) return;
        Sensor s = sensor(app);
        if (s == null) return;
        listener = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) { record(app, (long) e.values[0], dayAt(e.timestamp)); }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
        };
        app.getSystemService(SensorManager.class).registerListener(listener, s, SensorManager.SENSOR_DELAY_NORMAL, 10 * 60 * 1_000_000);
    }

    static void stop(Context c) {
        if (listener == null) return;
        c.getApplicationContext().getSystemService(SensorManager.class).unregisterListener(listener);
        listener = null;
    }

    /**
     * The day a reading was counted on, from its sensor time: a batch handed over at 0:05 holds steps of 23:55, which
     * belong to the day before. Never before the day already stored (a clock set back).
     */
    static long dayAt(long sensorNanos) {
        long ms = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtimeNanos() - sensorNanos) / 1_000_000;
        return java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay();
    }

    private static synchronized void record(Context c, long raw, long day) {
        SharedPreferences p = c.getSharedPreferences("tessel", 0);
        long[] f = fold(p.getLong(DAY, -1), p.getLong(TODAY, 0), p.getLong(LAST, -1), Math.max(day, p.getLong(DAY, -1)), raw);
        SharedPreferences.Editor e = p.edit().putLong(DAY, f[0]).putLong(TODAY, f[1]).putLong(LAST, f[2]);
        if (f[3] >= 0) e.putString(PAST, keep(p.getString(PAST, ""), f[3], f[4], keepDays(p)));
        e.apply();
    }

    /**
     * One reading of the sensor folded in: {day, steps that day, the raw figure kept, the day closed or -1, its steps}.
     * A raw figure below the last one: the phone restarted and the sensor counts from 0 again.
     */
    static long[] fold(long storedDay, long today, long last, long day, long raw) {
        long delta = last < 0 ? 0 : raw >= last ? raw - last : raw;
        long closed = -1, closedSteps = 0;
        if (day != storedDay) {
            if (storedDay >= 0 && today > 0) { closed = storedDay; closedSteps = today; }
            today = 0;
        }
        return new long[]{day, today + delta, raw, closed, closedSteps};
    }

    /** "day:steps,…" with this day in: every day (max 0, a few KB a year), or the last max days up to it. */
    static String keep(String past, long day, long steps, int max) {
        java.util.TreeMap<Long, Long> m = parse(past);
        if (day >= 0) m.put(day, steps);
        if (max > 0) m.headMap(Math.max(day, day()) - max + 1).clear();
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<Long, Long> x : m.entrySet()) b.append(b.length() == 0 ? "" : ",").append(x.getKey()).append(':').append(x.getValue());
        return b.toString();
    }

    private static java.util.TreeMap<Long, Long> parse(String past) {
        java.util.TreeMap<Long, Long> m = new java.util.TreeMap<>();
        for (String s : past.split(",")) {
            int i = s.indexOf(':');
            if (i > 0) try { m.put(Long.parseLong(s.substring(0, i)), Long.parseLong(s.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    /**
     * Each kept day as a CSV line, oldest first: the header other health apps and sheets read (ISO dates, metres), then
     * date,steps,distance_m; with more (day → {push-ups, kcal}, the owner's build), pushups,pushups_kcal too.
     */
    static String csv(String past, long storedDay, long storedSteps, int cm, int kg, java.util.Map<Long, double[]> more) {
        java.util.TreeMap<Long, Long> m = parse(past);
        if (storedDay >= 0) m.put(storedDay, storedSteps);
        java.util.TreeSet<Long> days = new java.util.TreeSet<>(m.keySet());
        if (more != null) days.addAll(more.keySet());
        StringBuilder b = new StringBuilder("date,steps,distance_m,steps_kcal").append(more != null ? ",pushups,pushups_kcal" : "").append('\n');
        for (long d : days) {
            long st = m.getOrDefault(d, 0L);
            b.append(java.time.LocalDate.ofEpochDay(d)).append(',').append(st).append(',').append(Math.round(st * stride(cm)))
                    .append(',').append(String.format(java.util.Locale.ROOT, "%.1f", walkKcal(st, cm, kg)));
            if (more != null) { double[] x = more.getOrDefault(d, new double[2]);
                b.append(',').append((long) x[0]).append(',').append(String.format(java.util.Locale.ROOT, "%.1f", x[1])); }
            b.append('\n');
        }
        return b.toString();
    }

    /** The file Réglages › Sauvegarde exports: steps, and the owner's push-ups when the build has them. */
    @SuppressWarnings("unchecked")
    static String csv(Context c) {
        SharedPreferences p = c.getSharedPreferences("tessel", 0);
        return csv(p.getString(PAST, ""), p.getLong(DAY, -1), p.getLong(TODAY, 0), p.getInt(CM, 0), kg(p), (java.util.Map<Long, double[]>) Home.mine("healthDays", c));
    }

    static long today(SharedPreferences p) { return p.getLong(DAY, -1) == day() ? p.getLong(TODAY, 0) : 0; }

    /** 7 days ending `back` weeks ago, oldest first (today last when back is 0). */
    static long[] week(SharedPreferences p, int back) {
        java.util.TreeMap<Long, Long> m = parse(p.getString(PAST, ""));
        if (p.getLong(DAY, -1) >= 0) m.put(p.getLong(DAY, -1), p.getLong(TODAY, 0)); // the day not closed yet
        long end = day() - 7L * back;
        long[] w = new long[7];
        for (int i = 0; i < 7; i++) { Long v = m.get(end - 6 + i); w[i] = v == null ? 0 : v; }
        return w;
    }

    /** The mean of the last 7 whole days that have steps: {mean, days}. Today, still going, and days not counted stay out. */
    static long[] average(String past, long storedDay, long storedSteps, long day) {
        java.util.TreeMap<Long, Long> m = parse(past);
        if (storedDay >= 0 && storedDay < day) m.put(storedDay, storedSteps);
        long sum = 0, n = 0;
        for (long d = day - 7; d < day; d++) { Long v = m.get(d); if (v != null && v > 0) { sum += v; n++; } }
        return new long[]{n == 0 ? 0 : sum / n, n};
    }

    static long[] average(SharedPreferences p) { return average(p.getString(PAST, ""), p.getLong(DAY, -1), p.getLong(TODAY, 0), day()); }

    static int kg(SharedPreferences p) { int k = p.getInt(KG, 0); return k > 0 ? k : KG_ASSUMED; }
    /** The stride, 0.414 × the height (the usual walking ratio); STRIDE_M without a height. */
    static float stride(int cm) { return cm > 0 ? cm * 0.00414f : STRIDE_M; }
    /**
     * Walking's kcal above rest: 0.5 kcal per kg per km, from ACSM's walking equation (0.1 ml of oxygen per kg per
     * metre, 5 kcal a litre). Speed barely changes it at walking pace; age and sex change the resting part, not this.
     */
    static double walkKcal(long steps, int cm, int kg) { return 0.5 * kg * steps * stride(cm) / 1000; }
    static String km(long steps, int cm) { return String.format(L.locale(), "%.1f", steps * stride(cm) / 1000f); }
    static String count(long n) { return String.format(L.locale(), "%,d", n); }

    // ---------- Last night ----------

    /**
     * Last night from the screen: the longest time it stayed off, a few minutes on (the time checked at 3 h) not
     * breaking it, ending this morning before 13 h and at least 3 h long. {asleep, awake} in ms, or null.
     */
    static long[] night(Context c) {
        long now = System.currentTimeMillis();
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 13); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0);
        long noon = k.getTimeInMillis();
        long from = noon - 19 * 3_600_000L; // 18 h yesterday
        java.util.List<long[]> off = new java.util.ArrayList<>();
        try {
            android.app.usage.UsageEvents ev = c.getSystemService(android.app.usage.UsageStatsManager.class).queryEvents(from, Math.min(now, noon));
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            long offAt = -1;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE) offAt = e.getTimeStamp();
                else if (e.getEventType() == android.app.usage.UsageEvents.Event.SCREEN_INTERACTIVE && offAt >= 0) {
                    off.add(new long[]{offAt, e.getTimeStamp()});
                    offAt = -1;
                }
            }
        } catch (RuntimeException ex) {
            return null;
        }
        return longest(off, 10 * 60_000L, 3 * 3_600_000L);
    }

    /** Screen-off spans, oldest first: the longest once spans a short wake apart are joined; null under min. */
    static long[] longest(java.util.List<long[]> off, long join, long min) {
        long[] best = null, cur = null;
        for (long[] s : off) {
            if (cur != null && s[0] - cur[1] <= join) cur = new long[]{cur[0], s[1]};
            else cur = s.clone();
            if (best == null || cur[1] - cur[0] > best[1] - best[0]) best = cur;
        }
        return best == null || best[1] - best[0] < min ? null : best;
    }

    // ---------- The home card and the settings page (hooked from Today and Setup) ----------

    /**
     * {its switch's pref, icon, text, brief, sub, what a tap does}, as Today's other own cards; null when off.
     * Says why nothing counts (no sensor, no permission) rather than showing 0 steps.
     */
    static Object[] card(Home h) {
        SharedPreferences p = h.getSharedPreferences("tessel", 0);
        if (!on(p) || !SetupBase.on(p, CARD)) return null;
        long n = today(p);
        int g = goal(p);
        String state = !hasSensor(h) ? L.t("capteur absent") : !allowed(h) ? L.t("à autoriser") : null;
        boolean done = state == null && n >= g;
        String sub = state != null ? state : done ? L.t("objectif atteint") : String.format(L.t("sur %s"), count(g));
        return new Object[]{CARD, "steps", L.t("pas · ") + (state != null ? state : done ? L.t("objectif atteint") : count(n) + " / " + count(g)),
                state != null ? "–" : count(n) + L.t(" pas"), sub,
                (Runnable) () -> { SetupBase.tab = "Sante"; h.openSetup(true); }};
    }

    /** Réglages › Santé: today against the goal, the days, the night, then the settings. Off: what it does, and its switch. */
    static void page(Setup s) {
        SharedPreferences p = s.prefs;
        Home h = s.home;
        if (!on(p)) {
            LinearLayout intro = s.panel();
            s.picture(intro, Scene.STEPS, 120);
            intro.addView(master(s, false));
            return;
        }
        hero(s, p);
        s.section(L.t("Par jour"));
        days(s, s.panel(), p);
        Object mine = Home.mine("health", h);
        if (mine instanceof Object[] more) { // the owner's build: its push-ups (personal/)
            s.section((String) more[0]);
            LinearLayout mp = s.panel();
            for (String[] r : (String[][]) more[1]) mp.addView(s.value(r[0], r[1], r[2]));
            mp.addView(s.row(L.t("Ouvrir les pompes"), null, L.t("Ouvrir"), v -> ((Runnable) more[2]).run()));
        }
        s.section(L.t("Nuit dernière"));
        LinearLayout nt = s.panel();
        if (!Health.usageAllowed(h)) {
            nt.addView(s.row(L.t("Accès à l'utilisation"), L.t("pour estimer la nuit d'après l'écran éteint"), L.t("Ouvrir"),
                    v -> h.start(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS,
                            android.net.Uri.parse("package:" + h.getPackageName())), v)));
        } else {
            long[] n = night(h);
            nt.addView(s.value(L.t("Sommeil estimé"), n == null ? L.t("pas de longue pause de l'écran cette nuit")
                    : android.text.format.DateFormat.format(Ui.hm(), n[0]) + " → " + android.text.format.DateFormat.format(Ui.hm(), n[1])
                    + L.t(", d'après l'écran éteint"), n == null ? "–" : Health.duration(n[1] - n[0])));
            if (n != null) nt.addView(new Night(h, n), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, s.px(48)));
        }
        s.section(L.t("Réglages"));
        LinearLayout set = s.panel();
        set.addView(master(s, true));
        if (!hasSensor(h)) set.addView(s.row(L.t("Capteur de pas"), L.t("absent sur ce téléphone, rien ne peut être compté"), "", null));
        else if (!allowed(h)) set.addView(s.row(L.t("Activité physique"), L.t("l'autorisation qui laisse compter les pas"), L.t("Autoriser"),
                v -> h.requestPermissions(new String[]{android.Manifest.permission.ACTIVITY_RECOGNITION}, PERMISSION)));
        set.addView(goalLine(s, p));
        set.addView(s.choice(L.t("Historique"), new String[]{"all", "365", "30"}, new String[]{L.t("Tout"), L.t("1 an"), L.t("30 j")},
                p.getString(KEEP, "all"), v -> {
                    Runnable go = () -> {
                        p.edit().putString(KEEP, v).commit(); // a shorter choice drops the older days now, not at the next day
                        p.edit().putString(PAST, keep(p.getString(PAST, ""), -1, 0, keepDays(p))).apply();
                        Home.mine("healthTrim", h);
                        s.saved();
                    };
                    int n = dropped(h, p, v);
                    if (n == 0) { go.run(); return; }
                    // Personal data: said and confirmed before it goes.
                    h.dialog().setTitle(L.t("Raccourcir l'historique"))
                            .setMessage(String.format(L.t("%d jours d'historique seront supprimés. C'est définitif."), n))
                            .setPositiveButton(L.t("Supprimer"), (d, i) -> go.run())
                            .setNegativeButton(L.t("Annuler"), (d, i) -> s.saved()) // the choice shows the kept one again
                            .show().setOnCancelListener(d -> s.saved()); // so does a tap beside it, or back
                }));
        s.section(L.t("Pour des calculs justes"));
        LinearLayout me = s.panel();
        int kg = p.getInt(KG, 0), cm = p.getInt(CM, 0);
        me.addView(s.row(L.t("Poids"), kg > 0 ? (mine != null ? L.t("pour les kcal des pas et des pompes") : L.t("pour les kcal des pas")) : String.format(L.t("pour les kcal, %d kg en attendant"), KG_ASSUMED),
                kg > 0 ? kg + " kg" : L.t("Régler"), v -> ask(s, KG, L.t("Poids"), L.t("en kilos, de 30 à 250"), 30, 250)));
        me.addView(s.row(L.t("Taille"), cm > 0 ? L.t("pour la longueur du pas et la distance") : L.t("pour la distance, un pas de 75 cm en attendant"),
                cm > 0 ? cm + " cm" : L.t("Régler"), v -> ask(s, CM, L.t("Taille"), L.t("en centimètres, de 100 à 230"), 100, 230)));
        TextView why = s.text(L.t("L'âge et le sexe ne changent pas ce qu'un pas dépense, ils ne sont pas demandés."), 13, Tile.dim);
        why.setPadding(s.px(4), s.px(10), s.px(4), 0);
        s.box.addView(why);
    }

    /** A number for key, from min to max; empty, back to not given. */
    private static void ask(Setup s, String key, String title, String hint, int min, int max) {
        int was = s.prefs.getInt(key, 0);
        android.widget.EditText e = Sheet.ask(s.home, title, hint, was > 0 ? String.valueOf(was) : "", 3, L.t("OK"), v -> {
            int n = 0;
            if (!v.trim().isEmpty()) try { n = Integer.parseInt(v.trim()); } catch (NumberFormatException x) { return; }
            if (n != 0 && (n < min || n > max)) { s.home.toast(String.format(L.t("entre %1$d et %2$d"), min, max)); return; }
            s.prefs.edit().putInt(key, n).apply();
            s.saved();
        }, null, null);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    }

    /** The goal, any figure from GOAL_MIN to GOAL_MAX: − and + around it, 500 steps a touch. */
    private static View goalLine(Setup s, SharedPreferences p) {
        LinearLayout r = s.line(L.t("Objectif du jour"), L.t("500 pas par touche"));
        int g = goal(p);
        Today.Icon less = arrow(s, "minus", L.t("objectif plus bas")), more = arrow(s, "plus", L.t("objectif plus haut"));
        TextView v = s.text(count(g), 16, Tile.ink);
        v.setTypeface(Ui.face(600));
        v.setFontFeatureSettings("tnum");
        v.setGravity(android.view.Gravity.CENTER);
        v.setMinWidth(s.px(64));
        less.setEnabled(g > GOAL_MIN);
        less.setAlpha(less.isEnabled() ? 1 : 0.3f);
        more.setEnabled(g < GOAL_MAX);
        more.setAlpha(more.isEnabled() ? 1 : 0.3f);
        java.util.function.IntConsumer by = d -> {
            p.edit().putString(GOAL, String.valueOf(Math.max(GOAL_MIN, Math.min(GOAL_MAX, goal(p) + d)))).apply();
            s.saved();
        };
        less.setOnClickListener(x -> by.accept(-GOAL_STEP));
        more.setOnClickListener(x -> by.accept(GOAL_STEP));
        r.addView(less, new LinearLayout.LayoutParams(s.px(44), s.px(44)));
        r.addView(v);
        r.addView(more, new LinearLayout.LayoutParams(s.px(44), s.px(44)));
        return r;
    }

    private static View master(Setup s, boolean on) {
        return s.toggle(L.t("Santé"), L.t("les pas et la nuit, comptés sur le téléphone, rien n'en sort"), on, v -> turn(s, v));
    }

    /** Today's steps, large, against the goal; the distance and the mean, smaller, under it. */
    private static void hero(Setup s, SharedPreferences p) {
        long n = today(p);
        int g = goal(p);
        long[] avg = average(p);
        LinearLayout b = new LinearLayout(s.home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(Tile.outline(s.px(18), 0));
        b.setPadding(s.px(20), s.px(16), s.px(20), s.px(18));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = s.px(6);
        s.box.addView(b, bl);
        TextView big = s.text("", 44, Tile.ink);
        big.setTypeface(Ui.face(700));
        big.setFontFeatureSettings("tnum");
        big.setSingleLine();
        SetupSecurity.fig(big, count(n), L.t("pas"));
        b.addView(big);
        TextView left = s.text(n >= g ? String.format(L.t("objectif atteint, %s"), count(g))
                : String.format(L.t("sur %1$s, encore %2$s"), count(g), count(g - n)), 15, n >= g ? Tile.accentInk : Tile.dim);
        left.setFontFeatureSettings("tnum");
        b.addView(left);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, s.px(8));
        gl.topMargin = s.px(14);
        b.addView(new Progress(s.home, g == 0 ? 1 : Math.min(1f, n / (float) g)), gl);
        LinearLayout more = new LinearLayout(s.home);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ml.topMargin = s.px(18);
        b.addView(more, ml);
        int cm = p.getInt(CM, 0);
        mini(s, more, km(n, cm) + L.t(" km"), L.t("distance estimée"));
        mini(s, more, "≈ " + count(Math.round(walkKcal(n, cm, kg(p)))), L.t("kcal en marchant"));
        mini(s, more, avg[1] == 0 ? "–" : count(avg[0]),
                avg[1] == 0 ? L.t("moyenne, dès demain") : String.format(L.t("par jour, sur %d j"), avg[1]));
        b.setFocusable(true); // TalkBack reads it as one
    }

    private static void mini(Setup s, LinearLayout row, String value, String label) {
        LinearLayout c = new LinearLayout(s.home);
        c.setOrientation(LinearLayout.VERTICAL);
        TextView v = s.text(value, 20, Tile.ink);
        v.setTypeface(Ui.face(600));
        v.setFontFeatureSettings("tnum");
        v.setSingleLine();
        c.addView(v);
        c.addView(s.text(label, 13, Tile.dim));
        c.setPaddingRelative(0, 0, s.px(10), 0); // a gap, so a long label wraps rather than runs into the next
        row.addView(c, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    }

    /** The days' card: what is shown (or the day touched) and the arrows, over the bars. */
    private static void days(Setup s, LinearLayout panel, SharedPreferences p) {
        LinearLayout head = new LinearLayout(s.home);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.setPadding(s.px(20), s.px(6), s.px(6), 0);
        TextView cap = s.text("", 14, Tile.ink);
        cap.setTypeface(Ui.face(500));
        cap.setFontFeatureSettings("tnum");
        cap.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        head.addView(cap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Today.Icon prev = arrow(s, "back", L.t("semaine d'avant")), next = arrow(s, "next", L.t("semaine d'après"));
        head.addView(prev, new LinearLayout.LayoutParams(s.px(48), s.px(48)));
        head.addView(next, new LinearLayout.LayoutParams(s.px(48), s.px(48)));
        panel.addView(head);
        Chart ch = new Chart(s.home, p);
        panel.addView(ch, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, s.px(170)));
        java.time.format.DateTimeFormatter dm = java.time.format.DateTimeFormatter.ofPattern("d MMM", L.locale());
        Runnable sync = () -> {
            if (ch.picked >= 0) cap.setText(ch.name(ch.picked) + " · " + count(ch.days[ch.picked]) + L.t(" pas"));
            else if (ch.back == 0) cap.setText(L.t("7 derniers jours"));
            else cap.setText(String.format(L.t("du %1$s au %2$s"), java.time.LocalDate.ofEpochDay(ch.first()).format(dm),
                    java.time.LocalDate.ofEpochDay(ch.first() + 6).format(dm)));
            prev.setEnabled(ch.back < ch.weeks() - 1);
            prev.setAlpha(prev.isEnabled() ? 1 : 0.3f);
            next.setEnabled(ch.back > 0);
            next.setAlpha(next.isEnabled() ? 1 : 0.3f);
        };
        ch.changed = sync;
        sync.run();
        prev.setOnClickListener(v -> ch.go(1));
        next.setOnClickListener(v -> ch.go(-1));
    }

    private static Today.Icon arrow(Setup s, String icon, String says) {
        Today.Icon a = new Today.Icon(s.home, icon, false);
        a.tint = Tile.ink;
        a.setPadding(s.px(15), s.px(15), s.px(15), s.px(15));
        a.setContentDescription(says);
        Ui.pressFade(a);
        return a;
    }

    private static void turn(Setup s, boolean v) {
        s.prefs.edit().putBoolean(ON, v).apply();
        if (v && hasSensor(s.home) && !allowed(s.home))
            s.home.requestPermissions(new String[]{android.Manifest.permission.ACTIVITY_RECOGNITION}, PERMISSION);
        if (v) start(s.home); else stop(s.home);
        s.saved();
    }

    // ---------- The page's drawings ----------

    /** How far today is toward the goal: a track, filled in the accent. */
    static final class Progress extends View {
        private final float k;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Progress(Context c, float k) { super(c); this.k = k; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth();
            paint.setColor(Tile.line);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, h / 2, h / 2, paint);
            if (k <= 0) return;
            paint.setColor(Tile.ACCENT);
            r.set(0, 0, Math.max(h, w * k), h);
            c.drawRoundRect(r, h / 2, h / 2, paint);
        }
    }

    /**
     * The days as bars, the goal a dotted line across them: today in the accent, a day that reached the goal in ink,
     * the others quiet. A tap names a day; a swipe or the arrows go a week back, as far as the days kept.
     */
    static final class Chart extends View {
        private final SharedPreferences p;
        private final float dp;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), dots = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        int back, picked = -1;
        long[] days;
        Runnable changed;
        private float grow = 1, downX, downY;

        Chart(Context c, SharedPreferences p) {
            super(c);
            this.p = p;
            dp = c.getResources().getDisplayMetrics().density;
            dots.setStyle(Paint.Style.STROKE);
            dots.setStrokeWidth(1.2f * dp);
            dots.setPathEffect(new DashPathEffect(new float[]{3 * dp, 4 * dp}, 0));
            text.setTypeface(Ui.face(500));
            text.setTextSize(12 * c.getResources().getDisplayMetrics().scaledDensity);
            setFocusable(true);
            load();
        }

        long first() { return day() - 7L * back - 6; }

        /** Weeks that can be shown: back to the one holding the first day kept. */
        int weeks() {
            java.util.TreeMap<Long, Long> m = parse(p.getString(PAST, ""));
            return m.isEmpty() ? 1 : (int) Math.max(1, (day() - m.firstKey()) / 7 + 1);
        }

        String name(int i) {
            if (back == 0 && i == 6) return L.t("aujourd'hui");
            return java.time.LocalDate.ofEpochDay(first() + i).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d", L.locale()));
        }

        void go(int by) {
            int b = Math.max(0, Math.min(weeks() - 1, back + by));
            if (b == back) return;
            back = b;
            load();
        }

        private void load() {
            days = week(p, back);
            picked = -1;
            StringBuilder d = new StringBuilder();
            for (int i = 0; i < 7; i++) d.append(i == 0 ? "" : "; ").append(name(i)).append(", ").append(count(days[i])).append(L.t(" pas"));
            setContentDescription(d);
            if (changed != null) changed.run();
            grow = 0;
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { grow = 1; invalidate(); return; }
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1);
            a.setDuration(Ui.T_OPEN);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(2));
            a.addUpdateListener(v -> { grow = (float) v.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), side = 20 * dp, top = 22 * dp, base = h - 30 * dp;
            int g = goal(p);
            long max = g;
            for (long v : days) max = Math.max(max, v);
            float scale = (base - top) / max, col = (w - 2 * side) / 7, bw = Math.min(col * 0.46f, 22 * dp);
            for (int i = 0; i < 7; i++) {
                float cx = side + col * (i + 0.5f);
                boolean now = back == 0 && i == 6;
                int a = picked >= 0 && picked != i ? 90 : 255;
                if (days[i] <= 0) { // a day not counted: a short mark on the floor
                    fill.setColor(Tile.line);
                    r.set(cx - bw / 2, base - 2 * dp, cx + bw / 2, base);
                } else {
                    float len = Math.max(bw, days[i] * scale) * grow;
                    fill.setColor(now ? Tile.ACCENT : days[i] >= g ? Tile.ink : Tile.dim);
                    r.set(cx - bw / 2, base - len, cx + bw / 2, base);
                }
                fill.setAlpha(a);
                c.drawRoundRect(r, bw / 2, bw / 2, fill);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(now ? Tile.accentInk : picked == i ? Tile.ink : Tile.dim);
                String letter = java.time.LocalDate.ofEpochDay(first() + i).getDayOfWeek().getDisplayName(java.time.format.TextStyle.NARROW, L.locale());
                c.drawText(letter.toUpperCase(L.locale()), cx, h - 8 * dp, text);
            }
            float y = base - g * scale;
            dots.setColor(Tile.dim);
            c.drawLine(side, y, w - side, y, dots);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setColor(Tile.dim);
            c.drawText(count(g), w - side, y - 6 * dp, text);
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            float dx = e.getX() - downX, dy = e.getY() - downY;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (Math.abs(dx) > 12 * dp && Math.abs(dx) > Math.abs(dy)) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (Math.abs(dx) > 48 * dp && Math.abs(dx) > Math.abs(dy)) { go(dx > 0 ? 1 : -1); return true; } // the past on the left
                    if (Math.abs(dx) < 12 * dp && Math.abs(dy) < 12 * dp) {
                        int i = (int) ((e.getX() - 20 * dp) / ((getWidth() - 40 * dp) / 7));
                        if (i >= 0 && i < 7) { picked = picked == i ? -1 : i; invalidate(); if (changed != null) changed.run(); }
                        performClick();
                    }
                    return true;
                default: return true;
            }
        }

        @Override public boolean performClick() { return super.performClick(); }
    }

    /** Last night on a line from 18 h to 13 h: the screen left off, in ink, over the hours. */
    static final class Night extends View {
        private final long from, asleep, awake;
        private final float dp;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Night(Context c, long[] n) {
            super(c);
            java.util.Calendar k = java.util.Calendar.getInstance();
            k.set(java.util.Calendar.HOUR_OF_DAY, 13); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
            from = k.getTimeInMillis() - 19 * 3_600_000L; // as night() reads
            asleep = n[0];
            awake = n[1];
            dp = c.getResources().getDisplayMetrics().density;
            text.setTypeface(Ui.face(500));
            text.setTextSize(11 * c.getResources().getDisplayMetrics().scaledDensity);
            text.setTextAlign(Paint.Align.CENTER);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the line above says it
        }

        @Override protected void onDraw(Canvas c) {
            float side = 20 * dp, w = getWidth() - 2 * side, y = 6 * dp, t = 6 * dp, span = 19 * 3_600_000f;
            paint.setColor(Tile.line);
            r.set(side, y, side + w, y + t);
            c.drawRoundRect(r, t / 2, t / 2, paint);
            paint.setColor(Tile.ink);
            r.set(side + w * Math.max(0, (asleep - from) / span), y, side + w * Math.min(1, (awake - from) / span), y + t);
            c.drawRoundRect(r, t / 2, t / 2, paint);
            text.setColor(Tile.dim);
            for (int hAfter : new int[]{0, 6, 12, 18}) // 18 h, 0 h, 6 h, 12 h
                c.drawText(android.text.format.DateFormat.format(Ui.hm(), from + hAfter * 3_600_000L).toString(), side + w * hAfter / 19f, y + t + 18 * dp, text);
        }
    }
}
