package app.tessel;

import android.Manifest;
import android.app.Dialog;
import android.content.ClipData;
import android.view.DragEvent;
import android.widget.FrameLayout;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Tessel's settings, in its own style: theme and accent, what the home shows and its eight quick actions, the bar, the
 * hub, and the permissions Tessel needs. Every change applies at once (the home is rebuilt).
 */
final class Setup extends SetupButtons {
    /** What the home can show, with the pref that hides it and what it is: all shown by default. (The buttons' own switch is in their section.) */
    static final String[][] PARTS = {
            {"show_weather", "Météo", "le temps qu'il fait"},
            {"show_dots", "Heures en points", "la journée, heure par heure"},
            {"show_event", "Agenda du jour", "le prochain événement"},
            {"show_calls", "Appels manqués", "seulement s'il y en a"},
            {"show_alarm", "Prochaine alarme", "seulement si une alarme est réglée"},
            {"show_tasks", "Tâches", "la prochaine tâche"},
            {"show_notes", "Notes", "la dernière note"},
            {Limits.REPORT, "Temps d'écran", "le temps du jour, comparé à hier à la même heure"},
            {"show_recap", "Bilan du soir", "dès 20 h, les tâches faites et le temps d'écran du jour"},
    };

    Setup(Home h) {
        super(h);
        home = h;
        prefs = h.getSharedPreferences("tessel", 0);
        dp = h.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackgroundColor(Tile.bg);
        // Title and tabs stay put; only the tab's content scrolls under them.
        head = new LinearLayout(h);
        head.setOrientation(LinearLayout.VERTICAL);
        addView(head);
        body = new ScrollView(h);
        body.setVerticalScrollBarEnabled(false);
        box = new LinearLayout(h);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        build();
        if (keepY > 0) { int y = keepY; keepY = 0; body.post(() -> body.scrollTo(0, y)); }
    }

    void build() {
        head.removeAllViews();
        box.removeAllViews();
        String[] cat = category();
        TextView title = text(cat == null ? L.t("réglages") : L.t(cat[1]).toLowerCase(L.locale()), 34, Tile.ink); // lowercase, as hub and outils
        title.setTypeface(Ui.face(700));
        title.setPadding(px(4), px(6), 0, px(8));
        if (cat == null) head.addView(title);
        else { // as Android's: a back arrow, then the category's name
            LinearLayout bar = new LinearLayout(home);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            Today.Icon up = new Today.Icon(home, "back", false);
            up.setPadding(px(12), px(12), px(12), px(12));
            up.setContentDescription(L.t("Retour aux réglages"));
            up.setOnClickListener(v -> up());
            bar.addView(up, new LinearLayout.LayoutParams(px(48), px(48)));
            bar.addView(title);
            head.addView(bar);
        }
        String pic = SCENES.get(cat == null ? "" : cat[0]);
        if (pic == null) pictured = ""; // back on the list: the next page rises in again
        if (pic != null) { // each page opens on its picture, as the welcome's: what it is about, before the rows
            Scene sc = new Scene(home, pic);
            sc.shown = tab.equals(pictured); // a setting changed: the same page again, its picture stays put
            pictured = tab;
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(190));
            pl.bottomMargin = px(4);
            box.addView(sc, pl);
        }
        switch (cat == null ? "" : cat[0]) {
            case "Style": styleTab(); break;
            case "Accueil": homeTab(); break;
            case "Apps": appsTab(); break;
            case "Système": systemTab(); break;
            case "Autorisations": permsTab(); break;
            case "Performances": perfTab(); break;
            case "Sécurité": securityTab(); break;
            case "Temps": screenTab(); break;
            case "Blocage": brakesTab(); break;
            case "Activites": activitiesTab(); break;
            case "Commandes": commandsTab(); break;
            case "Apropos": aboutTab(); break;
            case "Plus": plusTab(); break;
            default: categories();
        }
        View end = new View(home);
        box.addView(end, new LinearLayout.LayoutParams(1, px(40)));
    }

    /** The picture on top of each page (Scene), where one says what the page holds. */
    private static String pictured = "";
    private static final java.util.Map<String, String> SCENES = java.util.Map.of(
            "Accueil", Scene.DAY, "Activites", Scene.ISLAND, "Apps", Scene.SEARCH, "Commandes", Scene.SEARCH, "Système", Scene.NOTIFS,
            "Temps", Scene.LIMITS, "Blocage", Scene.LIMITS, "Autorisations", Scene.PRIVACY, "Sécurité", Scene.PRIVACY, "Apropos", Scene.HELLO);
    /** Key, name, what it holds, icon: the list, as Android's settings. */
    private static final String[][] CATEGORIES = {
            // What you set, then (a second card) what you check.
            {"Accueil", "Accueil", "boutons, cartes, activités", "home"},
            {"Style", "Personnalisation", "thème, couleur, fond d'écran, vibrations", "contrast"},
            {"Apps", "Applis et recherche", "tiroir, barre, commandes", "search"},
            {"Système", "Hub et notifications", "hub, codes, pastilles, panneau d'outils", "bell"},
            {"Temps", "Temps d'écran", "limites, freins, semaine", "timer"},
            {"Autorisations", "Autorisations", "tout ce que Tessel peut lire", "lock"},
            {"Sécurité", "Sécurité", "GrapheneOS, correctifs, connexions", "shield"},
            {"Performances", "Performances", "processeur, mémoire, batterie", "gauge"},
            {"Apropos", "À propos", "version, présentation, crédits", "info"},
    };
    /** The first key of the second card in the list. */
    private static final String CHECKS = "Autorisations";

    /** Pages inside a category: key, name, the category Back returns to. */
    private static final String[][] SUBS = {{"Blocage", "Limites et freins", "Temps"}, {"Activites", "Activités et lecteur", "Accueil"}, // the row's own name
            {"Commandes", "Commandes", "Apps"}, {"Plus", "Tessel+", ""}};

    private static String[] category() {
        for (String[] c : CATEGORIES) if (c[0].equals(tab)) return c;
        for (String[] c : SUBS) if (c[0].equals(tab)) return c;
        return null;
    }

    /** Back: from a category to the list (true), or nothing to go back to (false). */
    boolean up() {
        if (category() == null) return false;
        String parent = "";
        for (String[] c : SUBS) if (c[0].equals(tab)) parent = c[2];
        tab = parent;
        build();
        body.scrollTo(0, 0);
        rise();
        return true;
    }

    private void categories() {
        // Tessel itself first, as a phone's account card: its icon and name, both turning to Tessel+ once it is bought
        boolean plus = Plus.bought(prefs);
        LinearLayout top = panel();
        String about = plus ? Plus.status(home) : "Tessel+, " + Plus.status(home) + L.t(", moins d'interruptions, plus de temps à toi");
        LinearLayout pr = line(plus ? "Tessel+" : "Tessel", about);
        // Tessel's own icon, its full stop turned into a plus once Tessel+ is bought
        android.widget.ImageView logo = new android.widget.ImageView(home);
        logo.setImageDrawable(AppIcon.of(home.getPackageManager(), home.getPackageName(), new android.graphics.drawable.AdaptiveIconDrawable(
                new android.graphics.drawable.ColorDrawable(0xFF000000), home.getDrawable(plus ? R.drawable.ic_tessel_plus : R.drawable.ic_tessel))));
        logo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(52), px(52));
        sl.rightMargin = px(14);
        pr.addView(logo, 0, sl);
        Today.Icon on = new Today.Icon(home, "next", false);
        on.tint = Tile.dim;
        on.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pr.addView(on, new LinearLayout.LayoutParams(px(18), px(18)));
        pr.setMinimumHeight(px(84));
        pr.setContentDescription((plus ? "Tessel+, " : "Tessel, ") + about);
        pr.setOnClickListener(v -> { tab = "Plus"; build(); body.scrollTo(0, 0); rise(); });
        top.addView(pr);
        box.addView(new View(home), new LinearLayout.LayoutParams(1, px(16)));
        LinearLayout list = panel();
        for (String[] c : CATEGORIES) {
            if (c[0].equals(CHECKS)) { // a gap, as Android's groups: what you set above, what you check below
                View gap = new View(home);
                box.addView(gap, new LinearLayout.LayoutParams(1, px(16)));
                list = panel();
            }
            // GrapheneOS named only on its phones; elsewhere the page shows Android's own state
            String holds = c[0].equals("Sécurité") && !Health.graphene(home) ? L.t("correctifs, verrouillage, connexions") : L.t(c[2]);
            LinearLayout r = line(L.t(c[1]), holds);
            Today.Icon ic = new Today.Icon(home, c[3], true);
            ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(24), px(24));
            lp.rightMargin = px(16);
            r.addView(ic, 0, lp);
            Today.Icon go = new Today.Icon(home, "next", false);
            go.tint = Tile.dim;
            go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(go, new LinearLayout.LayoutParams(px(18), px(18)));
            r.setMinimumHeight(px(68));
            r.setContentDescription(L.t(c[1]) + ", " + holds);
            r.setOnClickListener(v -> {
                tab = c[0];
                build();
                body.scrollTo(0, 0);
                rise(); // every category, and the list on the way back: the same rise
            });
            list.addView(r);
        }
    }

    private void styleTab() {
        section(L.t("Couleurs"));
        LinearLayout look = panel();
        picture(look, Scene.SURFACES, 100);
        String theme = prefs.getString("theme", "auto");
        look.addView(choice(L.t("Thème"), new String[]{"auto", "dark", "light"}, new String[]{L.t("Auto"), L.t("Sombre"), L.t("Clair")}, theme,
                v -> {
                    if (v.equals("light") && !plus(L.t("Le thème clair fait partie de Tessel+."))) { apply(); return; }
                    prefs.edit().putString("theme", v).apply(); apply();
                }));
        look.addView(accents());
        look.addView(choice(L.t("Surfaces"), new String[]{"line", "soft"}, new String[]{L.t("Contours"), L.t("Pleines")},
                prefs.getString("surfaces", "line"), v -> { prefs.edit().putString("surfaces", v).apply(); apply(); }));
        section(L.t("Fond d'écran"));
        LinearLayout paper = panel();
        boolean black = prefs.getBoolean("black_wallpaper", false);
        paper.addView(row(L.t("Fond noir"), black ? L.t("appliqué, il se voit pendant les transitions") : L.t("il se voit pendant les transitions"),
                black ? L.t("Réappliquer") : L.t("Appliquer"), v -> {
            home.blackWallpaper();
            home.toast(L.t("Fond d'écran noir appliqué"));
            postDelayed(this::saved, 600);
        }));
        boolean logo = prefs.getBoolean("lock_logo", false);
        if (AppIcon.grapheneLogo(home) == null) return; // GrapheneOS's mark: on its phones, in builds that have it
        paper.addView(row(L.t("Verrouillage animé"), L.t("le logo GrapheneOS apparaît à chaque réveil, choisis Écran de verrouillage"), L.t("Choisir"), v -> {
            Intent live = new Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new android.content.ComponentName(home, LockPaper.class));
            home.start(live, null);
        }));
        paper.addView(row(L.t("Verrouillage fixe"), logo ? L.t("appliqué, noir avec le logo GrapheneOS au centre") : L.t("noir avec le logo GrapheneOS au centre"),
                logo ? L.t("Réappliquer") : L.t("Appliquer"), v -> {
            home.logoLockWallpaper();
            home.toast(L.t("Écran de verrouillage, logo appliqué"));
            postDelayed(this::saved, 600);
        }));
        section(L.t("Toucher"));
        panel().addView(toggle(L.t("Vibrations"), L.t("au toucher et aux gestes"),
                prefs.getBoolean("haptics", true), v -> prefs.edit().putBoolean("haptics", v).apply()));
    }

    /** Activities the card can show: key, name, what it offers. */
    private static final String[][] ACTS = {{"act_call", "Appel en cours", "raccrocher d'un geste"},
            {"act_alarm", "Alarme", "répéter ou arrêter sous le pouce"},
            {"act_timer", "Minuteur", "pause et une minute de plus"}, {"act_nav", "Navigation", "la prochaine manœuvre"},
            {"act_tv", "Série en cours", "le check-in de Trakt, sa fin et sa progression"},
            {"act_rec", "Enregistrement audio", "pause et arrêt"}, {"act_watch", "Chronomètre", "tour, pause et remise à zéro"},
            {"act_msg", "Messages", "lire et répondre sans ouvrir l'appli"}, {"act_music", "Musique", "lecture et morceau suivant"}};

    /** Tessel+ there (bought or in its trial): true; else its offer opens, saying why, and false. */
    boolean plus(String why) {
        if (Plus.has(home)) return true;
        Plus.offer(home, why);
        return false;
    }

    /**
     * Tessel+'s page: what it changes, said as the moments it changes (the notification that waits, the pause before
     * an app), what stays free, then the price once and the button. Bought: the same page, thanks in place of the price.
     */
    private void plusTab() {
        boolean bought = Plus.bought(prefs);
        box.addView(new Scene(home, Scene.PLUS), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(180)));
        TextView h = text(bought ? L.t("Merci de soutenir Tessel") : L.t("Un téléphone qui te dérange moins"), 28, Tile.ink);
        h.setTypeface(Ui.face(700));
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), px(12), px(4), px(8));
        box.addView(h);
        TextView sub = text(L.t("Moins d'interruptions, un œil sur ton temps, tes couleurs. Une fois pour toutes."), 16, Tile.dim);
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(px(4), 0, px(4), px(12));
        box.addView(sub);
        TextView state = text(Plus.status(home), 13, bought ? Tile.ink : Tile.accentInk);
        state.setTypeface(Ui.face(500));
        state.setPadding(px(12), px(6), px(12), px(6));
        GradientDrawable sp = new GradientDrawable();
        sp.setCornerRadius(px(14));
        sp.setStroke(Math.max(1, px(1)), bought ? Tile.line : Tile.accentInk);
        state.setBackground(sp);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stl.leftMargin = px(4);
        box.addView(state, stl);

        section(L.t("Ce que ça change"));
        LinearLayout gains = panel();
        String[][] g = {
                {"bell", "Les notifications attendent ton heure", "Les applis se taisent jusqu'au résumé, à 12 h et 18 h par exemple. Les messages et les appels passent tout de suite."},
                {"clock", "Plus tard, en un geste", "Une notification revient dans une heure, ce soir ou demain matin, pas avant."},
                {"lock", "Une pause avant les applis qui aspirent", "Quelques secondes d'attente avant de les ouvrir, une limite par jour, des heures de repos."},
                {"moon", "Ta journée en chiffres", "Dès 20 h, les tâches faites et ton temps d'écran, comparé à hier."},
                {"contrast", "Tes couleurs", "Huit couleurs d'accent et un thème clair."},
        };
        for (String[] x : g) {
            LinearLayout r = new LinearLayout(home);
            r.setPadding(px(16), px(14), px(16), px(14));
            Today.Icon i = new Today.Icon(home, x[0], true);
            i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(22), px(22));
            il.topMargin = px(1);
            r.addView(i, il);
            LinearLayout words = new LinearLayout(home);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(px(16), 0, 0, 0);
            TextView t = text(L.t(x[1]), 16, Tile.ink);
            t.setTypeface(Ui.face(600));
            words.addView(t);
            TextView d = text(L.t(x[2]), 14, Tile.dim);
            d.setLineSpacing(0, 1.15f);
            d.setPadding(0, px(3), 0, 0);
            words.addView(d);
            r.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            r.setFocusable(true);
            r.setContentDescription(L.t(x[1]) + ", " + L.t(x[2]));
            gains.addView(r);
        }

        section(L.t("Toujours gratuit"));
        TextView free = text(L.t("L'accueil, le hub, le tiroir, la recherche et ses commandes, l'IA sur le téléphone, la sécurité. Sans limite de temps."), 15, Tile.ink);
        free.setLineSpacing(0, 1.15f);
        free.setPadding(px(16), px(14), px(16), px(14));
        panel().addView(free);
        if (bought) return;

        section(L.t("Soutenir Tessel"));
        LinearLayout price = panel();
        price.setPadding(px(16), px(16), px(16), px(16));
        LinearLayout amount = new LinearLayout(home);
        amount.setGravity(Gravity.BOTTOM);
        TextView big = text(Plus.PRICE, 40, Tile.ink);
        big.setTypeface(Ui.face(700));
        amount.addView(big);
        TextView once = text(L.t("une fois, pour toujours"), 15, Tile.dim);
        once.setPadding(px(10), 0, 0, px(9));
        amount.addView(once);
        price.addView(amount);
        TextView terms = text(L.t("Une seule personne fait Tessel, sans pub et sans rien collecter sur toi. Ton achat paie les heures passées dessus et les prochaines versions. Pas d'abonnement ni de compte. Le code reçu par mail est vérifié une fois, puis tout reste sur le téléphone."), 14, Tile.dim);
        terms.setLineSpacing(0, 1.15f);
        terms.setPadding(0, px(6), 0, px(16));
        price.addView(terms);
        TextView buy = text(L.t("Acheter, ") + Plus.PRICE, 17, Tile.onAccent);
        buy.setTypeface(Ui.face(600));
        buy.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tile.ACCENT);
        bg.setCornerRadius(px(28));
        buy.setBackground(bg);
        buy.setOnClickListener(v -> Plus.buy(home));
        Ui.pressFade(buy);
        price.addView(buy, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(56)));
        TextView code = text(L.t("J'ai déjà un code"), 15, Tile.ink);
        code.setTypeface(Ui.face(500));
        code.setGravity(Gravity.CENTER);
        code.setOnClickListener(v -> Plus.askKey(home));
        price.addView(code, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)));
    }

    private void aboutTab() {
        section(L.t("Tessel"));
        LinearLayout me = panel();
        me.addView(row(L.t("Présentation"), L.t("ce que fait Tessel, ce qu'il garde pour lui"), L.t("Revoir"), v -> home.replayWelcome()));
        me.addView(row("Tessel+", Plus.status(home), L.t("Ouvrir"), v -> { tab = "Plus"; build(); body.scrollTo(0, 0); rise(); }));
        try {
            android.content.pm.PackageInfo p = home.getPackageManager().getPackageInfo(home.getPackageName(), 0);
            me.addView(value(L.t("Version"), L.t("build ") + p.getLongVersionCode(), p.versionName));
            me.addView(value(L.t("Installée"), null, java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, L.locale())
                    .format(new java.util.Date(p.lastUpdateTime))));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { // itself: always there
        }
        me.addView(value(L.t("Paquet"), null, home.getPackageName()));
        section(L.t("Confidentialité"));
        LinearLayout priv = panel();
        priv.addView(value(L.t("Données envoyées"), L.t("aucune, ni compte, ni statistiques, ni publicité"), ""));
        priv.addView(value(L.t("Connexions"), L.t("la météo (position arrondie à 1 km), le téléchargement de l'IA, l'activation de Tessel+"), ""));
        section(L.t("Crédits"));
        LinearLayout thanks = panel();
        thanks.addView(value(L.t("Police Geist"), L.t("par Vercel, sous licence SIL Open Font"), ""));
        thanks.addView(value(L.t("Shizuku"), L.t("par RikkaApps, l'accès ADB sans root"), ""));
        thanks.addView(value("llama.cpp", L.t("par les auteurs de ggml, l'IA sur le téléphone"), ""));
        if (AppIcon.grapheneLogo(home) != null) thanks.addView(value(L.t("GrapheneOS"), L.t("son logo, tel qu'il le publie"), ""));
    }

    private void homeTab() {
        quickSection();
        section(L.t("Cartes de l'accueil"));
        LinearLayout parts = panel();
        parts.addView(choice(L.t("À côté de la date"), new String[]{"none", "weather", "battery"}, new String[]{L.t("Rien"), L.t("Météo"), L.t("Batterie")},
                prefs.getString("date_side", "none"), v -> { prefs.edit().putString("date_side", v).apply(); saved(); }));
        String who = prefs.getString("greet_name", "");
        parts.addView(row(L.t("Salutation"), who.isEmpty() ? L.t("au-dessus de la date") : L.t("« Bonjour, ") + who + L.t(" »"),
                who.isEmpty() ? L.t("Ajouter") : L.t("Modifier"), v -> greetName()));
        for (String[] p : PARTS) {
            parts.addView(toggle(L.t(p[1]), L.t(p[2]), on(prefs, p[0]), v -> { prefs.edit().putBoolean(p[0], v).apply(); saved(); }));
            // The city, right under the weather it sets (the card, or beside the date).
            if (p[0].equals("show_weather") && (on(prefs, p[0]) || "weather".equals(prefs.getString("date_side", "none")))) weatherRows(parts);
        }
        section(L.t("Carte d'activités"));
        LinearLayout acts = panel();
        boolean on = on(prefs, "show_activities");
        acts.addView(toggle(L.t("Au-dessus de la barre"), L.t("glisse pour passer d'une activité à l'autre"), on,
                v -> { prefs.edit().putBoolean("show_activities", v).apply(); saved(); Island.settingsChanged(); }));
        if (on) {
            int n = 0;
            for (String[] a : ACTS) if (on(prefs, a[0])) n++;
            LinearLayout more = line(L.t("Activités et lecteur"), n == ACTS.length ? L.t("toutes les activités") : n + L.t(n > 1 ? L.t(" activités") : L.t(" activité")) + L.t(" sur ") + ACTS.length);
            Today.Icon go = new Today.Icon(home, "next", false);
            go.tint = Tile.dim;
            go.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            more.addView(go, new LinearLayout.LayoutParams(px(18), px(18)));
            more.setOnClickListener(v -> { tab = "Activites"; build(); body.scrollTo(0, 0); rise(); });
            Ui.pressFade(more);
            acts.addView(more);
        }
    }

    private void weatherRows(LinearLayout p) {
        String where = Weather.city(home);
        if (!Weather.online(home)) p.addView(row(L.t("Accès réseau"), L.t("refusé, la météo ne se met pas à jour"), L.t("Autoriser"),
                v -> home.start(Weather.networkSettings(home), v)));
        p.addView(row(L.t("Ville"), where != null ? where : L.t("position du téléphone") + (Weather.place != null ? ", " + Weather.place : ""),
                L.t("Choisir"), v -> pickCity()));
        if (where != null) p.addView(row(L.t("Suivre ma position"), L.t("plutôt qu'une ville"), L.t("Activer"), v -> {
            Weather.setCity(home, null, 0, 0);
            apply();
        }));
    }

    /** What the activity card shows, and how its player looks. */
    private void activitiesTab() {
        section(L.t("Activités affichées"));
        LinearLayout acts = panel();
        for (String[] a : ACTS) {
            acts.addView(toggle(L.t(a[1]), L.t(a[2]), on(prefs, a[0]), v -> { prefs.edit().putBoolean(a[0], v).apply(); saved(); Island.settingsChanged(); }));
            if (a[0].equals("act_msg") && on(prefs, a[0]))
                acts.addView(toggle(L.t("Masquer le contenu"), L.t("seulement qui écrit, pas ce qui est écrit"), prefs.getBoolean("act_msg_hide", false),
                        v -> { prefs.edit().putBoolean("act_msg_hide", v).apply(); saved(); }));
        }
        if (!on(prefs, "act_music")) return;
        section(L.t("Lecteur"));
        LinearLayout card = panel();
        card.addView(choice(L.t("Couleur"), new String[]{"accent", "art"}, new String[]{L.t("Accent"), L.t("Pochette")},
                prefs.getString("act_color", "accent"), v -> { prefs.edit().putString("act_color", v).apply(); saved(); }));
        card.addView(toggle(L.t("Titre qui défile"), L.t("quand il est trop long"), on(prefs, "act_marquee"),
                v -> { prefs.edit().putBoolean("act_marquee", v).apply(); saved(); }));
        card.addView(toggle(L.t("Lecteur complet"), L.t("pochette plus grande, j'aime et sortie audio"), prefs.getBoolean("act_open", false),
                v -> { prefs.edit().putBoolean("act_open", v).apply(); saved(); home.activitiesOpen(v); }));
    }

    /** The drawer, the search bar and what it sends: everything about reaching apps. */
    private void appsTab() {
        section(L.t("Tiroir d'applis"));
        LinearLayout drawer = panel();
        picture(drawer, Scene.ICONS, 110);
        drawer.addView(choice(L.t("Favoris"), new String[]{"bottom", "top"}, new String[]{L.t("En bas"), L.t("En haut")},
                prefs.getBoolean("fav_bottom", true) ? "bottom" : "top",
                v -> { prefs.edit().putBoolean("fav_bottom", v.equals("bottom")).apply(); saved(); }));
        drawer.addView(choice(L.t("Icônes"), new String[]{"ios", "round", "mono"}, new String[]{L.t("iOS"), L.t("Rondes"), L.t("Mono")},
                prefs.getString("icon_style", "ios"), v -> { prefs.edit().putString("icon_style", v).apply(); saved(); home.reloadApps(); }));
        int hid = prefs.getStringSet("hidden_apps", new java.util.HashSet<>()).size();
        drawer.addView(row(L.t("Applis masquées"), hid == 0 ? "aucune"
                : hid + L.t(hid > 1 ? L.t(" masquées") : L.t(" masquée")) + L.t(", trouvables par la recherche"), L.t("Choisir"), v -> home.hiddenApps()));
        // The apps Tessel's own buttons and commands open: chosen once, in one place
        section(L.t("Applis utilisées par Tessel"));
        LinearLayout used = panel();
        used.addView(row(L.t("Navigation"), (home.navLabel() == null ? L.t("à choisir") : home.navLabel()) + L.t(", pour le bouton Maps"),
                L.t("Choisir"), v -> home.pickNav(false)));
        used.addView(row(L.t("Agenda"), (home.calendarLabel() == null ? L.t("à choisir") : home.calendarLabel())
                + L.t(", pour les rendez-vous et le bouton Agenda"), L.t("Choisir"), v -> home.pickCalendar()));
        java.util.List<String> keys = new java.util.ArrayList<>(), names = new java.util.ArrayList<>();
        for (String a : new String[]{Sender.SMS, Sender.SIGNAL, Sender.WHATSAPP})
            if (Sender.installed(home, a)) { keys.add(a); names.add(Sender.label(a)); }
        if (keys.size() > 1) used.addView(choice(L.t("Messages"), keys.toArray(new String[0]), names.toArray(new String[0]),
                prefs.getString("msg_app", Sender.SMS), v -> { prefs.edit().putString("msg_app", v).apply(); saved(); }));
        section(L.t("Barre de recherche"));
        LinearLayout bar = panel();
        bar.addView(row(L.t("Les commandes"), L.t("@ message, # appel, - tâche, + minuteur, ? IA…"), L.t("Ouvrir"), v -> { tab = L.t("Commandes"); build(); body.scrollTo(0, 0); rise(); }));
        bar.addView(toggle(L.t("Commandes au toucher"), L.t("@ # - ! + : ? au-dessus de la barre"), on(prefs, "bar_commands"), v -> { prefs.edit().putBoolean("bar_commands", v).apply(); saved(); }));
        bar.addView(toggle(L.t("Exemples qui défilent"), L.t("dans le champ vide"), on(prefs, "bar_hints"), v -> { prefs.edit().putBoolean("bar_hints", v).apply(); saved(); }));

        section(L.t("IA sur le téléphone"));
        LinearLayout ai = panel();
        int m = Llm.picked(home);
        boolean there = Llm.ready(home);
        ai.addView(row(Llm.MODELS[m][0], (there ? L.t("téléchargé, ") + Llm.size(m) : L.t("pas encore téléchargé, ") + Llm.size(m)
                + L.t(", se télécharge à la première question")) + (m == Llm.advised(home) ? L.t(", conseillé") : ""),
                L.t("Changer"), v -> Ask.chooseModel(home, this::build)));
        ai.addView(toggle(L.t("Télécharger en Wi-Fi seulement"), L.t("sinon les données mobiles servent aussi"),
                Llm.wifiOnly(home), v -> { prefs.edit().putBoolean("ai_wifi_only", v).apply(); saved(); }));
        if (there) ai.addView(row(L.t("Supprimer le modèle"), Llm.size(m) + L.t(" libérés, il se retélécharge à la prochaine question"), L.t("Supprimer"), v -> {
            Llm.file(home, m).delete();
            home.toast(L.t("Modèle supprimé"));
            build();
        }));
    }

    /** What each sign at the start of the bar does, with an example. */
    private void commandsTab() {
        section(L.t("Au début de la barre"));
        LinearLayout help = panel();
        String[][] cmds = {{"@", "Écrire un message", "@marie on mange ensemble ?"}, {"#", "Appeler", "#maman ou #0612…"},
                {"-", "Nouvelle tâche", "-acheter du pain"}, {"!", "Nouvelle note", "!une idée"},
                {"+", "Minuteur", "+5, +30s, +1h30"}, {":", "Alarme", ":7h30 marche"}, {"?", "Demander à l'IA", "?capitale du Japon"}, {"=", "Calcul", "12 × 3 + 4"}};
        for (String[] c : cmds) {
            LinearLayout r = line(L.t(c[1]), L.t(c[2]));
            TextView sign = text(c[0], 18, Tile.accentInk);
            sign.setTypeface(Ui.face(500));
            sign.setGravity(Gravity.CENTER);
            sign.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.setContentDescription(c[0] + " : " + L.t(c[1]) + L.t(", par exemple ") + L.t(c[2]));
            r.addView(sign, 0, new LinearLayout.LayoutParams(px(34), LinearLayout.LayoutParams.WRAP_CONTENT));
            help.addView(r);
        }
    }

    private void systemTab() {
        if (!Badges.connected()) { // nothing below works without it: first, and only then
            section(L.t("À autoriser"));
            panel().addView(row(L.t("Accès aux notifications"), L.t("le hub, la carte et les pastilles en ont besoin"), L.t("Autoriser"), v -> home.openNotificationAccess()));
        }
        section(L.t("Hub"));
        LinearLayout hub = panel();
        hub.addView(row(L.t("Applis du hub"), L.t("quelle appli va où, lesquelles masquer"), L.t("Choisir"), v -> home.hubApps()));
        hub.addView(choice(L.t("Onglets"), new String[]{"bottom", "top"}, new String[]{L.t("En bas"), L.t("En haut")},
                prefs.getBoolean("hub_tabs_bottom", true) ? "bottom" : "top",
                v -> { prefs.edit().putBoolean("hub_tabs_bottom", v.equals("bottom")).apply(); saved(); }));
        hub.addView(choice(L.t("Tâches dans Aujourd'hui"), new String[]{"all", "due"}, new String[]{L.t("Toutes"), L.t("Du jour")},
                prefs.getBoolean("day_all_tasks", true) ? "all" : "due",
                v -> { prefs.edit().putBoolean("day_all_tasks", v.equals("all")).apply(); saved(); }));
        section(L.t("Notifications"));
        LinearLayout notifs = panel();
        picture(notifs, Scene.DIGEST, 170);
        notifs.addView(toggle(L.t("Résumé programmé"), L.t("les notifications des applis arrivent ensemble, les messages et les appels tout de suite"),
                Digest.on(prefs), v -> {
                    if (v && !plus(L.t("Le résumé programmé fait partie de Tessel+."))) { saved(); return; }
                    prefs.edit().putBoolean(Digest.ON, v).apply(); Badges.recount(); saved();
                }));
        if (Digest.on(prefs)) notifs.addView(choice(L.t("Heures du résumé"), Digest.CHOICES, new String[]{"18 h", "12 · 18 h", "8 · 12 · 18 h"},
                prefs.getString(Digest.HOURS, "12,18"), v -> { prefs.edit().putString(Digest.HOURS, v).apply(); Badges.recount(); saved(); }));
        notifs.addView(toggle(L.t("Copier les codes tout seuls"), L.t("SMS et mails, effacés au bout d'une minute"),
                prefs.getBoolean("otp_autocopy", false), v -> { prefs.edit().putBoolean("otp_autocopy", v).apply(); saved(); }));
        notifs.addView(choice(L.t("Pastilles sur les icônes"), new String[]{"count", "dot"}, new String[]{L.t("Chiffre"), L.t("Point")}, // what waits, on the icons
                prefs.getString("badge_style", "count"), v -> { prefs.edit().putString("badge_style", v).apply(); saved(); }));
        section(L.t("Panneau d'outils"));
        LinearLayout tools = panel();
        picture(tools, Scene.TOOLS, 200);
        tools.addView(row(L.t("Remplacer le volet Android"), Shell.ready() ? L.t("actif, avec Shizuku") : L.t("demande Shizuku, à relancer après un redémarrage"),
                Shell.ready() ? L.t("Ouvrir") : L.t("Activer"), v -> { // on: a chevron to Shizuku itself; off: ask for it
                    Intent sh = Shell.ready() ? home.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api") : null;
                    if (sh != null) home.start(sh, null); else home.askShizuku();
                }));
    }

    private void permsTab() {
        Intent app = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + home.getPackageName()));
        android.content.pm.ResolveInfo h = home.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        boolean isHome = h != null && h.activityInfo != null && home.getPackageName().equals(h.activityInfo.packageName);
        section(L.t("Accueil"));
        panel().addView(access("home", L.t("Accueil par défaut"), isHome ? L.t("Tessel s'ouvre avec le geste accueil") : L.t("le geste accueil ouvre une autre appli"),
                isHome, v -> home.start(new Intent(Settings.ACTION_HOME_SETTINGS), v)));
        section(L.t("Ce que Tessel lit"));
        LinearLayout read = panel();
        View.OnClickListener ask = v -> home.askPermissions();
        read.addView(access("phone", L.t("Appels"), L.t("les appels manqués sur l'accueil"), home.granted(Manifest.permission.READ_CALL_LOG), ask));
        read.addView(access("calendar", L.t("Agenda"), L.t("le prochain événement"), home.granted(Manifest.permission.READ_CALENDAR), ask));
        read.addView(access("people", L.t("Contacts"), L.t("les noms dans la barre et le hub"), home.granted(Manifest.permission.READ_CONTACTS), ask));
        read.addView(access("pin", L.t("Position approximative"), L.t("la météo de là où tu es"), home.granted(Manifest.permission.ACCESS_COARSE_LOCATION), ask));
        read.addView(access("bell", L.t("Notifications"), L.t("le hub, la carte d'activités et les pastilles"), Badges.connected(), v -> home.openNotificationAccess()));
        read.addView(access("timer", L.t("Utilisation des applis"), L.t("temps d'écran et limites"), Health.usageAllowed(home),
                v -> home.start(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, android.net.Uri.parse("package:" + home.getPackageName())), v)));
        section(L.t("Ce que Tessel fait"));
        LinearLayout act = panel();
        act.addView(access("spark", L.t("Service d'accessibilité"), L.t("l'île, le volume et le blocage des applis"), IslandService.alive,
                v -> home.start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), v)));
        act.addView(access("power", L.t("Shizuku"), Shell.ready() ? L.t("le panneau d'outils et les réglages rapides") : L.t("pour le panneau d'outils, à relancer après chaque redémarrage"), Shell.ready(), v -> home.askShizuku()));
        section(L.t("Tout le reste"));
        LinearLayout rest = (LinearLayout) row(L.t("Tessel dans Android"), L.t("autorisations, batterie, stockage"), L.t("Ouvrir"), v -> home.start(app, v));
        lead(rest, "settings");
        panel().addView(rest);
    }

    /** One access: its icon, what it's for, granted or not; a tap opens where it's given. */
    private View access(String icon, String label, String sub, boolean ok, OnClickListener open) {
        LinearLayout r = line(label, sub);
        lead(r, icon);
        TextView state = text(ok ? L.t("oui") : L.t("Autoriser"), 14, ok ? Tile.dim : Tile.accentInk);
        state.setTypeface(Ui.face(ok ? 400 : 500));
        r.addView(state);
        r.setContentDescription(label + ", " + sub + ", " + L.t(ok ? L.t("autorisé") : L.t("pas autorisé, touche pour autoriser")));
        r.setOnClickListener(open);
        Ui.pressFade(r);
        return r;
    }
}
