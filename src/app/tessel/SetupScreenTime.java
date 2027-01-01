package app.tessel;

import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The settings' screen time pages: the week, the apps, the brakes and the groups. See SetupBase.
 */
abstract class SetupScreenTime extends SetupSecurity {
    SetupScreenTime(Home h) { super(h); }

    /** A slot's value when its button is hidden. */
    static final String HIDDEN = "none";

    /** A quick-action slot: an action key, or "app:" and an app's component. (HIDDEN is the old way of hiding.) */
    static String slot(SharedPreferences p, int i) {
        String s = p.getString("quick_" + i, Today.QUICK[i][0]);
        return s.equals(HIDDEN) ? Today.QUICK[i][0] : s;
    }

    // ---------- Performances ----------

    // ---------- Temps d'écran ----------

    void screenTab() {
        if (!Health.usageAllowed(home)) {
            section(L.t("Accès à l'utilisation"));
            LinearLayout p = panel();
            p.addView(row(L.t("Autoriser Tessel"), L.t("Android compte le temps passé dans chaque appli, Tessel le lit sans rien envoyer"),
                    L.t("Ouvrir"), v -> home.start(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                            android.net.Uri.parse("package:" + home.getPackageName())), null)));
            TextView then = text(L.t("Ensuite, cette page montre ton temps d'écran du jour et de la semaine, les applis qui le prennent, et les limites et freins à poser."), 13, Tile.dim);
            then.setPadding(px(4), px(10), px(4), 0);
            box.addView(then);
            return;
        }
        TextView[] figs = stats(new String[]{"…", "", L.t("aujourd'hui")}, new String[]{"…", "", L.t("moyenne 7 j")}, new String[]{"…", "", L.t("déverrouillages")});
        section(L.t("7 derniers jours"));
        Bars bars = new Bars();
        LinearLayout week = panel();
        week.setPadding(px(16), px(16), px(16), px(12));
        week.addView(bars, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(132)));
        long goal = Limits.num(home, Limits.GOAL) * 60_000L;
        bars.goal = goal;
        TextView streakV = new TextView(home);
        View streak = value(L.t("Série"), "…", "…", streakV);
        streak.setClickable(false);
        week.addView(streak);
        week.addView(row(L.t("Objectif par jour"), L.t("le trait sur le graphique"), Limits.label((int) (goal / 60_000)),
                v -> pickNum(L.t("Objectif par jour"), Limits.GOAL, new int[]{60, 90, 120, 180, 240}, "")));
        section(L.t("Applis aujourd'hui, touche pour limiter"));
        LinearLayout apps = panel();
        // The rules, on their own page: here, only what happened.
        section(L.t("Limites"));
        java.util.List<String> limited = new java.util.ArrayList<>();
        for (String pkg : Limits.all(home).keySet()) limited.add(home.appLabel(pkg));
        for (Limits.Group g : Limits.groups(home)) limited.add(g.name);
        LinearLayout rules = line(L.t("Limites et freins"), (limited.isEmpty() ? L.t("aucune appli limitée") : String.join(", ", limited)) + " · " + brakesCount());
        lead(rules, "lock");
        Today.Icon go = new Today.Icon(home, "next", false);
        go.tint = Tile.dim;
        go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        rules.addView(go, new LinearLayout.LayoutParams(px(18), px(18)));
        rules.setOnClickListener(v -> { tab = "Blocage"; build(); body.scrollTo(0, 0); rise(); });
        Ui.pressFade(rules);
        LinearLayout limits = panel();
        picture(limits, Scene.LIMITS, 150);
        limits.addView(rules);
        apps.addView(value(L.t("Lecture"), null, "…"));
        // A week of events: read off the main thread, filled in when there; queued, so quick changes don't stack reads.
        Home.io.execute(() -> {
            java.util.Calendar day = java.util.Calendar.getInstance();
            day.set(java.util.Calendar.HOUR_OF_DAY, 0); day.set(java.util.Calendar.MINUTE, 0);
            day.set(java.util.Calendar.SECOND, 0); day.set(java.util.Calendar.MILLISECOND, 0);
            long midnight = day.getTimeInMillis();
            long[] days = new long[7];
            long weekStart = midnight - 6 * 86_400_000L;
            java.util.Map<String, Long> today = Health.screenTime(home, weekStart, System.currentTimeMillis(), days, weekStart);
            String[] names = new String[7];
            java.text.SimpleDateFormat initial = new java.text.SimpleDateFormat("EEEEE", L.locale());
            for (int i = 0; i < 7; i++)
                names[i] = initial.format(new java.util.Date(weekStart + i * 86_400_000L)).toUpperCase(L.locale());
            java.util.List<java.util.Map.Entry<String, Long>> top = new java.util.ArrayList<>();
            for (java.util.Map.Entry<String, Long> e : today.entrySet()) if (!e.getKey().isEmpty() && e.getValue() >= 60_000) top.add(e);
            top.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            android.content.pm.PackageManager pm = home.getPackageManager();
            android.graphics.drawable.Drawable[] icons = new android.graphics.drawable.Drawable[Math.min(10, top.size())];
            for (int i = 0; i < icons.length; i++) { // the home's icon shape, decoded here rather than on the main thread
                try { icons[i] = AppIcon.of(pm, top.get(i).getKey(), pm.getApplicationIcon(top.get(i).getKey())); }
                catch (android.content.pm.PackageManager.NameNotFoundException ignored) { /* uninstalled since */ }
            }
            post(() -> {
                if (!figs[0].isAttachedToWindow()) return;
                long t = days[6], avg = 0;
                for (long d : days) avg += d;
                avg /= 7;
                showTime(figs[0], t);
                showTime(figs[1], avg);
                fig(figs[2], String.valueOf(today.get("")), "");
                countUp(figs[2], String.valueOf(today.get("")), "");
                bars.set(days, names);
                int run = 0; // days in a row under the goal, ending today (still counting) or yesterday
                for (int i = days[6] < goal ? 6 : 5; i >= 0 && days[i] < goal; i--) run++;
                streakV.setText(run + L.t(" j"));
                String g = Limits.label((int) (goal / 60_000));
                sub(streak, L.t(run == 0 ? "aucun jour" : run > 1 ? "jours" : "jour") + L.t(" d'affilée sous l'objectif de ") + g + (run == 7 ? L.t(", toute la semaine") : ""));
                streak.setContentDescription(L.t("Série, ") + run + L.t(run > 1 ? " jours" : " jour") + L.t(" sous l'objectif de ") + g);
                apps.removeAllViews();
                if (top.isEmpty()) apps.addView(value(L.t("Aucune appli"), L.t("une minute au moins pour compter"), ""));
                for (int i = 0; i < Math.min(10, top.size()); i++) {
                    java.util.Map.Entry<String, Long> e = top.get(i);
                    int lim = Limits.minutes(home, e.getKey());
                    LinearLayout row = (LinearLayout) value(home.appLabel(e.getKey()), (t > 0 ? Math.round(100f * e.getValue() / t) + L.t(" % du jour") : "")
                            + (lim > 0 ? L.t(", limite ") + Limits.label(lim) : ""), Health.duration(e.getValue()));
                    String pkg = e.getKey();
                    row.setOnClickListener(v -> pickLimit(pkg)); // a tap sets its limit
                    Ui.pressFade(row);
                    if (icons[i] != null) {
                        android.widget.ImageView ic = new android.widget.ImageView(home);
                        ic.setImageDrawable(icons[i]);
                        ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(36), px(36));
                        il.rightMargin = px(12);
                        row.addView(ic, 0, il);
                    }
                    apps.addView(row);
                }
                int y = tempsY;
                tempsY = -1;
                if (y >= 0) body.post(() -> body.scrollTo(0, y));
                // The page already rose: the figures fill in where they are, and only the new app rows fade in.
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) { apps.setAlpha(0); apps.animate().alpha(1).setDuration(Ui.T_OPEN).start(); }
            });
        });
    }

    /** The daily limit for one app: none, or minutes from Limits.CHOICES. */
    private void pickLimit(String pkg) {
        String[] names = new String[Limits.CHOICES.length];
        for (int i = 0; i < names.length; i++) names[i] = Limits.label(Limits.CHOICES[i]);
        int was = Limits.minutes(home, pkg);
        home.dialog().setTitle(L.t("Limite pour ") + home.appLabel(pkg)).setItems(names, (d, i) -> {
            int min = Limits.CHOICES[i];
            loosen(was > 0 && (min == 0 || min > was), () -> { Limits.set(home, pkg, min); saved(); });
        }).setNegativeButton(L.t("Annuler"), null).show();
    }

    /** A row's leading picture: an app's icon filled in later (glyph null), or a glyph in the accent. */
    android.widget.ImageView lead(LinearLayout r, String glyph) {
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(glyph == null ? 32 : 24), px(glyph == null ? 32 : 24));
        il.rightMargin = px(glyph == null ? 12 : 16);
        il.leftMargin = px(glyph == null ? 0 : 4);
        if (glyph != null) {
            Today.Icon ic = new Today.Icon(home, glyph, true);
            ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            il.rightMargin += px(4);
            r.addView(ic, 0, il);
            return null;
        }
        android.widget.ImageView iv = new android.widget.ImageView(home);
        iv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(iv, 0, il);
        return iv;
    }

    /** What is on among the brakes, in short. */
    /** "3 freins actifs": what the limits page holds, said on the line that leads to it. */
    private String brakesCount() {
        int n = 0;
        if (Limits.on(home, Limits.PAUSE)) n++;
        if (Limits.num(home, Limits.OPENS) > 0) n++;
        if (Limits.num(home, Limits.SESSION) > 0) n++;
        if (Limits.on(home, Limits.NIGHT)) n++;
        if (Limits.on(home, Limits.DEARER)) n++;
        if (Limits.on(home, Limits.DELAY)) n++;
        return n == 0 ? L.t("aucun frein") : n + L.t(n > 1 ? " freins actifs" : " frein actif");
    }

    private void newGroup() {
        Sheet.ask(home, L.t("Nouveau groupe"), L.t("Nom"), L.t("Réseaux"), 24, L.t("Créer"), name -> {
            Limits.Group g = new Limits.Group(String.valueOf(System.currentTimeMillis()), name.isEmpty() ? L.t("Groupe") : name, new java.util.HashSet<>(), 30);
            Limits.save(home, g);
            saved();
            groupApps(g);
        }, null, null);
    }

    /** Limites et freins: the limited apps, then how they open, run and get blocked; in the order things happen. */
    void brakesTab() {
        section(L.t("Applis limitées"));
        LinearLayout lims = panel();
        picture(lims, Scene.LIMITS, 150);
        java.util.Map<String, Integer> own = Limits.all(home);
        java.util.List<android.widget.ImageView> slots = new java.util.ArrayList<>();
        java.util.List<String> slotPkgs = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Integer> l : own.entrySet()) {
            String pkg = l.getKey();
            LinearLayout r = (LinearLayout) row(home.appLabel(pkg), L.t("par jour"), Limits.label(l.getValue()), v -> pickLimit(pkg));
            slots.add(lead(r, null));
            slotPkgs.add(pkg);
            lims.addView(r);
        }
        for (Limits.Group g : Limits.groups(home)) {
            StringBuilder names = new StringBuilder();
            for (String p : g.apps) names.append(names.length() > 0 ? ", " : "").append(home.appLabel(p));
            LinearLayout r = (LinearLayout) row(g.name, g.apps.isEmpty() ? L.t("aucune appli") : names.toString(), Limits.label(g.limit), v -> editGroup(g));
            lead(r, "folder");
            lims.addView(r);
        }
        LinearLayout add = line(own.isEmpty() && Limits.groups(home).isEmpty() ? L.t("Ajouter une limite") : L.t("Ajouter"),
                L.t("une appli, ou un groupe qui partage sa limite"));
        lead(add, "plus");
        add.setOnClickListener(v -> {
            home.dialog().setTitle(L.t("Limiter")).setIcons("timer", "folder")
                    .setItems(new String[]{L.t("Une appli"), L.t("Un groupe d'applis")}, (d, i) -> { if (i == 0) pickLimitApp(); else newGroup(); })
                    .setNegativeButton(L.t("Annuler"), null).show();
        });
        Ui.pressFade(add);
        lims.addView(add);
        if (!slots.isEmpty()) new Thread(() -> { // icons in the home's shape, decoded off the main thread
            android.content.pm.PackageManager pm = home.getPackageManager();
            for (int i = 0; i < slots.size(); i++) {
                android.widget.ImageView iv = slots.get(i);
                try {
                    android.graphics.drawable.Drawable d = AppIcon.of(pm, slotPkgs.get(i), pm.getApplicationIcon(slotPkgs.get(i)));
                    post(() -> iv.setImageDrawable(d));
                } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { /* uninstalled since */ }
            }
        }).start();
        TextView why = new TextView(home); // what the rules below act on
        why.setText(L.t("Les règles ci-dessous s'appliquent à ces applis, dans l'ordre où elles jouent."));
        why.setTextColor(Tile.dim);
        why.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        why.setPadding(px(8), px(10), px(8), 0);
        box.addView(why);
        section(L.t("Quand tu l'ouvres"));
        LinearLayout open = panel();
        open.addView(toggle(L.t("Respiration"), L.t("quelques secondes pour se demander pourquoi on l'ouvre"), Limits.on(home, Limits.PAUSE),
                v -> loosen(!v, () -> put(Limits.PAUSE, v))));
        if (Limits.on(home, Limits.PAUSE))
            open.addView(choice(L.t("Durée"), new String[]{"3", "5", "10"}, new String[]{L.t("3 s"), L.t("5 s"), L.t("10 s")}, String.valueOf(Limits.num(home, Limits.PAUSE_S)),
                    k -> loosen(Integer.parseInt(k) < Limits.num(home, Limits.PAUSE_S), () -> putInt(Limits.PAUSE_S, Integer.parseInt(k)))));
        open.addView(row(L.t("Ouvertures par jour"), L.t("au-delà, fermée jusqu'au lendemain"), cap(Limits.num(home, Limits.OPENS), ""),
                v -> pickNum(L.t("Ouvertures par jour"), Limits.OPENS, new int[]{0, 5, 10, 15, 20, 30}, "")));
        section(L.t("Pendant"));
        LinearLayout during = panel();
        during.addView(toggle(L.t("Temps restant dans l'île"), L.t("rouge les 2 dernières minutes"), Limits.on(home, Limits.ISLAND), v -> put(Limits.ISLAND, v)));
        during.addView(row(L.t("Durée d'affilée"), Limits.num(home, Limits.SESSION) > 0 ? L.t("puis une pause avant de la rouvrir") : L.t("sans maximum"),
                cap(Limits.num(home, Limits.SESSION), " min"), v -> pickNum(L.t("Durée d'affilée"), Limits.SESSION, new int[]{0, 10, 15, 20, 30, 45}, L.t(" min"))));
        if (Limits.num(home, Limits.SESSION) > 0)
            during.addView(choice(L.t("Pause"), new String[]{"10", "20", "30", "60"}, new String[]{L.t("10 min"), L.t("20 min"), L.t("30 min"), L.t("1 h")}, String.valueOf(Limits.num(home, Limits.REST)),
                    k -> loosen(Integer.parseInt(k) < Limits.num(home, Limits.REST), () -> putInt(Limits.REST, Integer.parseInt(k)))));
        section(L.t("Heures de repos"));
        LinearLayout night = panel();
        night.addView(toggle(L.t("Bloquer la nuit"), L.t("de ") + Limits.num(home, Limits.NIGHT_FROM) + L.t(" h à ") + Limits.num(home, Limits.NIGHT_TO)
                + L.t(" h, quel que soit le temps passé"), Limits.on(home, Limits.NIGHT), v -> loosen(!v, () -> put(Limits.NIGHT, v))));
        // The hours stay in sight, switch on or off: they can be chosen before blocking starts.
        night.addView(row(L.t("Début"), null, Limits.num(home, Limits.NIGHT_FROM) + L.t(" h"), v -> pickHour(L.t("Début des heures de repos"), Limits.NIGHT_FROM)));
        night.addView(row(L.t("Fin"), null, Limits.num(home, Limits.NIGHT_TO) + L.t(" h"), v -> pickHour(L.t("Fin des heures de repos"), Limits.NIGHT_TO)));
        section(L.t("Quand le temps est écoulé"));
        LinearLayout blocked = panel();
        blocked.addView(toggle(L.t("« 5 min » de plus en plus long"), L.t("15 s d'attente la deuxième fois, 1 min la troisième, plus rien ensuite"), Limits.on(home, Limits.DEARER),
                v -> loosen(!v, () -> put(Limits.DEARER, v))));
        blocked.addView(toggle(L.t("Compter les défilements"), L.t("le total du jour, sur l'écran de blocage"), Limits.on(home, Limits.SCROLLS), v -> put(Limits.SCROLLS, v)));
        section(L.t("Pour assouplir"));
        LinearLayout guard = panel();
        guard.addView(toggle(L.t("Une minute pour assouplir"), L.t("retirer ou alléger un frein attend une minute, le temps d'y repenser"), Limits.on(home, Limits.DELAY),
                v -> loosen(!v, () -> put(Limits.DELAY, v))));
    }

    private static String cap(int n, String unit) { return n <= 0 ? L.t("Aucune") : n + unit; }

    private void put(String k, boolean v) { Limits.prefs(home).edit().putBoolean(k, v).apply(); saved(); }

    private void putInt(String k, int v) { Limits.prefs(home).edit().putInt(k, v).apply(); saved(); }

    /** A number among choices (0: none); a looser one (more, or none) waits as loosen says, a goal counting as a limit. */
    private void pickNum(String title, String k, int[] choices, String unit) {
        String[] names = new String[choices.length];
        for (int i = 0; i < names.length; i++) names[i] = k.equals(Limits.GOAL) ? Limits.label(choices[i]) : cap(choices[i], unit);
        int was = Limits.num(home, k);
        home.dialog().setTitle(title).setItems(names, (d, i) -> {
            int n = choices[i];
            loosen(was > 0 && (n == 0 || n > was), () -> putInt(k, n));
        }).setNegativeButton(L.t("Annuler"), null).show();
    }

    private void pickHour(String title, String k) {
        String[] names = new String[24];
        for (int i = 0; i < 24; i++) names[i] = i + " h";
        home.dialog().setTitle(title).setItems(names, (d, i) -> loosen(Limits.on(home, Limits.NIGHT), () -> putInt(k, i))) // off: nothing to loosen
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /**
     * Makes a change; a looser one, with "Une minute pour assouplir" on, waits: the first try starts a minute, after which
     * changes go through for five minutes. Refused, the page is drawn again so a switch flips back.
     */
    private void loosen(boolean looser, Runnable go) {
        long now = System.currentTimeMillis(), at = Limits.prefs(home).getLong("lim_unlock", 0);
        if (!looser || !Limits.on(home, Limits.DELAY) || now >= at && now < at + 5 * 60_000L) { go.run(); return; }
        if (at > now) home.toast(L.t("Modifiable dans ") + (at - now + 999) / 1000 + L.t(" s"));
        else {
            Limits.prefs(home).edit().putLong("lim_unlock", now + 60_000L).apply();
            home.toast(L.t("Modifiable dans une minute, le temps d'y repenser"));
        }
        saved();
    }

    private void editGroup(Limits.Group g) {
        home.dialog().setTitle(g.name).setIcons("apps", "timer", "pencil", "trash")
                .setItems(new String[]{L.t("Applis (") + g.apps.size() + ")", L.t("Limite, ") + Limits.label(g.limit), L.t("Renommer"), L.t("Supprimer")}, (d, i) -> {
                    if (i == 0) groupApps(g);
                    else if (i == 1) {
                        String[] names = new String[Limits.CHOICES.length - 1];
                        for (int j = 1; j < Limits.CHOICES.length; j++) names[j - 1] = Limits.label(Limits.CHOICES[j]);
                        home.dialog().setTitle(L.t("Limite pour ") + g.name).setItems(names, (x, j) -> {
                            int min = Limits.CHOICES[j + 1];
                            loosen(min > g.limit, () -> { g.limit = min; Limits.save(home, g); saved(); });
                        }).setNegativeButton(L.t("Annuler"), null).show();
                    } else if (i == 2) Sheet.ask(home, L.t("Renommer"), L.t("Nom"), g.name, 24, L.t("OK"), n -> {
                        if (!n.isEmpty()) { g.name = n; Limits.save(home, g); saved(); }
                    }, null, null);
                    else loosen(true, () -> { Limits.delete(home, g); saved(); });
                }).setNegativeButton(L.t("Annuler"), null).show();
    }

    private void groupApps(Limits.Group g) {
        java.util.List<Home.App> apps = home.appsList();
        String[] names = new String[apps.size()];
        boolean[] on = new boolean[apps.size()];
        for (int i = 0; i < names.length; i++) { names[i] = apps.get(i).label; on[i] = g.apps.contains(apps.get(i).cn.getPackageName()); }
        java.util.Set<String> pick = new java.util.HashSet<>(g.apps);
        home.dialog().setTitle(L.t("Applis de ") + g.name).setMultiChoiceItems(names, on, (d, i, c) -> {
            if (c) pick.add(apps.get(i).cn.getPackageName()); else pick.remove(apps.get(i).cn.getPackageName());
        }).setPositiveButton(L.t("Enregistrer"), (d, i) -> loosen(!pick.containsAll(g.apps), () -> { g.apps = pick; Limits.save(home, g); saved(); }))
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    private void pickLimitApp() {
        java.util.List<Home.App> apps = home.appsList();
        String[] names = new String[apps.size()], icons = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            icons[i] = apps.get(i).line() != null ? apps.get(i).line() : "folder";
        }
        home.dialog().setTitle(L.t("Limiter une appli")).setIcons(icons).setItems(names, (d, i) -> pickLimit(apps.get(i).cn.getPackageName()))
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /** A time as a figure: hours with a decimal past one, minutes below. */
    private void showTime(TextView n, long ms) {
        String num = ms >= 3_600_000 ? String.format(L.locale(), "%.1f", ms / 3_600_000f) : String.valueOf(ms / 60000);
        String unit = ms >= 3_600_000 ? "h" : "min";
        fig(n, num, unit);
        countUp(n, num, unit);
    }

    /** Seven days of screen time as bars, today in the accent, each day's initial under it and the longest's time over it. */
    private final class Bars extends View {
        private long[] days = new long[7];
        private String[] names = new String[7];
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float grow;
        long goal; // a dashed line at the daily goal, when it fits under the tallest bar's scale

        Bars() {
            super(home);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void set(long[] d, String[] n) {
            days = d;
            names = n;
            StringBuilder say = new StringBuilder(L.t("Temps d'écran des 7 derniers jours, "));
            for (int i = 0; i < 7; i++) say.append(n[i]).append(' ').append(Health.duration(d[i])).append(i < 6 ? ", " : "");
            setContentDescription(say);
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1);
            a.setDuration(Ui.T_ISLAND);
            a.setInterpolator(Ui.SPRING);
            a.addUpdateListener(x -> { grow = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            long max = 1;
            for (long d : days) max = Math.max(max, d);
            float label = px(18), top = px(18), h = getHeight() - label - top, slot = getWidth() / 7f, w = Math.min(px(22), slot * 0.5f);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTypeface(Ui.face(500));
            if (goal > 0 && goal <= max && grow > 0.9f) {
                float gy = top + h - h * goal / max;
                p.setColor((Tile.dim & 0x00FFFFFF) | 0x88000000);
                for (float x = 0; x < getWidth(); x += px(8)) c.drawRect(x, gy - px(0.5f), x + px(4), gy + px(0.5f), p);
            }
            for (int i = 0; i < 7; i++) {
                float cx = slot * (i + 0.5f), bh = Math.max(px(3), h * days[i] / max * grow);
                p.setColor(i == 6 ? Tile.ACCENT : (Tile.dim & 0x00FFFFFF) | 0x55000000);
                c.drawRoundRect(cx - w / 2, top + h - bh, cx + w / 2, top + h, px(6), px(6), p);
                p.setColor(i == 6 ? Tile.ink : Tile.dim);
                p.setTextSize(px(12));
                if (names[i] != null) c.drawText(names[i], cx, getHeight() - px(3), p);
                if (days[i] == max && max > 1 && grow > 0.9f) {
                    p.setTextSize(px(11));
                    p.setColor(Tile.dim);
                    c.drawText(Health.duration(days[i]), cx, top + h - bh - px(5), p);
                }
            }
        }
    }

    void perfTab() {
        long f = Health.frames;
        TextView[] figs = stats(new String[]{String.format(L.locale(), "%.1f", Health.cpuPercent()), "%", L.t("processeur")},
                new String[]{"…", "", L.t("mémoire")},
                new String[]{f == 0 ? "–" : String.format(L.locale(), "%.0f", 100f - 100f * Health.janky / f), f == 0 ? "" : "%", L.t("images fluides")});
        float h = Health.aliveHours();
        section(L.t("Depuis le démarrage de Tessel, il y a ") + (h < 1 ? Math.max(1, Math.round(h * 60)) + " min" : String.format(L.locale(), "%.1f h", h)));
        LinearLayout run = panel();
        picture(run, Scene.PERF, 120);
        // the three figures above, detailed here: what they come from, never the same number twice
        run.addView(value(L.t("Processeur"), null, String.format(L.locale(), "%.1f", Health.cpuMinutes()) + L.t(" min de calcul")));
        TextView memV = new TextView(home);
        View memRow = value(L.t("Mémoire pour l'affichage"), null, "…", memV);
        run.addView(memRow);
        run.addView(value(L.t("Image la plus lente"), f == 0 ? L.t("aucune image comptée") : f + L.t(" images comptées"),
                f == 0 ? "–" : Health.worstNs / 1_000_000 + L.t(" ms")));
        run.addView(value(L.t("Notifications reçues"), L.t("l'accueil redessiné ") + Health.redraws + L.t(" fois"), String.valueOf(Health.posts)));
        long builds = Health.cardBuilds, skips = Health.cardSkips;
        run.addView(value(L.t("Carte d'activités"), skips + L.t(" mises à jour sans effet, ignorées"), builds + L.t(" reconstructions")));
        section(L.t("Données"));
        LinearLayout data = panel();
        long[] net = Health.traffic();
        data.addView(value(L.t("Réseau"), L.t("depuis le démarrage du téléphone, surtout la météo"), "↓ " + Health.size(net[0]) + "  ↑ " + Health.size(net[1])));
        TextView stV = new TextView(home);
        View stRow = value(L.t("Stockage"), "…", "…", stV);
        data.addView(stRow);
        // Android works memory out by walking all of Tessel's pages (60–80 ms): read off the main thread, shown when there.
        new Thread(() -> {
            int[] mem = Health.memoryMb();
            long[] st = Health.storage(home);
            post(() -> {
                fig(figs[1], String.valueOf(mem[0]), L.t("Mo"));
                countUp(figs[1], String.valueOf(mem[0]), L.t("Mo"));
                if (mem[1] <= 0) memRow.setVisibility(GONE); // unknown, or none counted yet else memV.setText(mem[1] + L.t(" Mo"));
                if (st == null) { stRow.setVisibility(GONE); return; }
                stV.setText(Health.size(st[0] + st[1]));
                sub(stRow, L.t("appli ") + Health.size(st[0]) + L.t(", cache ") + Health.size(st[2]));
            });
        }).start();
        section(L.t("Batterie, depuis la dernière charge"));
        LinearLayout bat = panel();
        TextView est = new TextView(home);
        if (Shell.ready()) {
            bat.addView(value(L.t("Estimation d'Android"), L.t("l'écran compte quand Tessel est devant"), "…", est));
            Shell.read("dumpsys batterystats --charged", out -> { // apps may not read it: Shizuku may
                float[] b = Health.battery(out, android.os.Process.myUid());
                est.setText(b == null ? "–" : b[1] > 0 ? Math.round(b[0]) + L.t(" mAh · ") + Math.round(100 * b[0] / b[1]) + " %" : Math.round(b[0]) + L.t(" mAh"));
            });
        } else bat.addView(row(L.t("Estimation d'Android"), L.t("lisible avec Shizuku, à relancer après un redémarrage"), "", null));
        bat.addView(row(L.t("Batterie de Tessel dans Android"), null, L.t("Ouvrir"), v -> home.start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + home.getPackageName())), null)));
        LinearLayout again = panel();
        again.addView(row(L.t("Mesures"), L.t("lues à l'ouverture de cette page"), L.t("Actualiser"), v -> { build(); body.scrollTo(0, 0); })); // the page only: a home redraw would count in its own figures
    }
}
