package app.tessel;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The first launch, and again from Réglages › À propos. A few minutes to make Tessel worth trying, so each screen
 * answers one need, in a picture and a few lines: a calmer phone, nothing sent, three gestures, everything from one
 * line, an AI that stays on the phone, notifications at your hour, a pause before the apps that pull you in. Then the
 * features to turn on, what Android must allow (done ones left out), and Tessel+. One screen at a time, each with its picture (Scene). The cross leaves at any point: all of
 * it is in the settings.
 */
final class Welcome extends LinearLayout {
    /** Tessel is the default home, reads notifications, has the day's permissions, has the island and the panel. */
    static boolean[] state(Home h) {
        boolean isHome = h.getSystemService(android.app.role.RoleManager.class).isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
        boolean day = h.granted(android.Manifest.permission.READ_CALENDAR) && h.granted(android.Manifest.permission.READ_CALL_LOG)
                && h.granted(android.Manifest.permission.READ_CONTACTS) && h.granted(android.Manifest.permission.ACCESS_COARSE_LOCATION);
        return new boolean[]{isHome, Badges.connected(), day, IslandService.alive && Shell.ready()};
    }

    private static final String FEATURES = "features", CALM = "calm"; // calm: the hub's picture, not its permission step
    private static final String[] PERMS = {Scene.HOME, Scene.NOTIFS, Scene.DAY, Scene.ISLAND};

    private final Home home;
    private final Runnable done;
    private final List<String> screens = new ArrayList<>();
    private int at; // the screen shown
    private final float dp;

    Welcome(Home h, Runnable done) {
        super(h);
        home = h;
        this.done = done;
        dp = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackgroundColor(Tile.bg);
        setClickable(true); // nothing under it answers a touch
        screens.add(Scene.HELLO);
        screens.add(Scene.PRIVACY);
        screens.add(Scene.GESTURES);
        screens.add(Scene.SEARCH);
        screens.add(Scene.AI);
        screens.add(CALM);
        screens.add(Scene.LIMITS);
        screens.add(FEATURES);
        boolean[] s = state(h);
        for (int i = 0; i < PERMS.length; i++) if (!s[i]) screens.add(PERMS[i]); // what Android already gave is not asked again
        if (!Plus.bought(h.getSharedPreferences("tessel", 0))) screens.add(Scene.PLUS);
        update();
    }

    private int px(float v) { return Math.round(v * dp); }

    private int perm(String key) { for (int i = 0; i < PERMS.length; i++) if (PERMS[i].equals(key)) return i; return -1; }

    /** Back from Android's page: a step now done is passed; past the last one, the home. */
    void update() {
        boolean[] s = state(home);
        while (at < screens.size() && perm(screens.get(at)) >= 0 && s[perm(screens.get(at))]) at++;
        if (at >= screens.size()) { finish(); return; }
        show(screens.get(at));
    }

    private void next() { at++; update(); }

    /**
     * Steps whose Android page was opened and came back still off: the notifications, the accessibility. An app installed
     * from a file (not a store) gets Android 13's "restricted settings", which greys both out until allowed in its app info.
     */
    private final java.util.Set<String> refused = new java.util.HashSet<>();
    private boolean infoOpened;

    /** Opens a step's Android page, remembering it was tried (see refused). */
    private void ask(String key, Runnable open) { refused.add(key); infoOpened = false; open.run(); }

    /** The screen on show: coming back to it from Android's page redraws it without turning the page again. */
    private String shownKey;
    /** The picture, the same height on every screen so the title starts at the same place; it gives way only when words need the room. */
    private Scene pic;

    private void show(String key) {
        boolean turn = !key.equals(shownKey);
        shownKey = key;
        pic = null;
        removeAllViews();
        setPadding(px(28), px(48), px(20), px(28));
        addView(top());

        String title, why, action;
        View.OnClickListener go;
        String second = null;
        View.OnClickListener secondGo = null;
        View middle = null;
        List<String[]> rows = new ArrayList<>();
        switch (key) {
            case Scene.HELLO:
                title = L.t("Ton téléphone, en plus calme");
                why = L.t("Ta journée en un coup d'œil, et rien qui clignote pour rien. Tu prends ce qu'il te faut, puis le téléphone retourne dans ta poche.");
                action = L.t("Découvrir"); go = v -> next();
                break;
            case Scene.PRIVACY:
                title = L.t("Rien ne quitte ton téléphone");
                why = null;
                rows.add(new String[]{"eye-off", L.t("Pas de compte, pas de statistiques, pas de publicité")});
                rows.add(new String[]{"lock", L.t("Tes notifications, ton agenda et tes contacts sont lus ici, jamais envoyés")});
                rows.add(new String[]{"cloud", L.t("Internet ne sert qu'à la météo (position arrondie à 1 km), au téléchargement de l'IA et à l'activation de Tessel+")});
                rows.add(new String[]{"shield", Health.graphene(home) ? L.t("Aucun service Google, et un tableau de sécurité pensé pour GrapheneOS")
                        : L.t("Tessel n'utilise aucun service Google, et te montre l'état de sécurité du téléphone")});
                action = L.t("Continuer"); go = v -> next();
                break;
            case Scene.GESTURES:
                title = L.t("Trois gestes, tout le téléphone");
                why = null;
                rows.add(new String[]{"next", L.t("Vers la droite, le hub, tes notifications et tes appels manqués")});
                rows.add(new String[]{"back", L.t("Vers la gauche, toutes tes applis")});
                rows.add(new String[]{"down", L.t("Du haut vers le bas, les outils")});
                action = L.t("Continuer"); go = v -> next();
                break;
            case Scene.SEARCH:
                title = L.t("Tout depuis la barre");
                why = null;
                rows.add(new String[]{"message", L.t("@marie, un message sans ouvrir d'appli")});
                rows.add(new String[]{"task-add", L.t("-pain, une tâche notée en deux secondes")});
                rows.add(new String[]{"timer", L.t("+10, un minuteur, :7h30, une alarme")});
                rows.add(new String[]{"spark", L.t("?une question, et l'IA répond")});
                action = L.t("Continuer"); go = v -> next();
                break;
            case Scene.AI:
                title = L.t("Une IA qui ne parle qu'à toi");
                why = L.t("Elle tourne sur le téléphone, même en mode avion. Ce que tu lui demandes n'en sort jamais. Gratuite, sans compte, elle se télécharge une fois.");
                action = L.t("Continuer"); go = v -> next();
                break;
            case CALM:
                title = L.t("Tes notifications, à ton heure");
                why = null;
                rows.add(new String[]{"hub", L.t("Tout ce qui attend, rangé dans le hub, au même endroit")});
                rows.add(new String[]{"bell", L.t("Les applis se taisent jusqu'au résumé, les messages et les appels passent")});
                rows.add(new String[]{"clock", L.t("Plus tard, une notification revient quand tu as le temps")});
                rows.add(new String[]{"copy", L.t("Les codes reçus par SMS se copient tout seuls")});
                action = L.t("Continuer"); go = v -> next();
                break;
            case Scene.LIMITS:
                title = L.t("Reprends ton temps");
                why = null;
                rows.add(new String[]{"pause", L.t("Une pause de quelques secondes avant les applis que tu ouvres sans y penser")});
                rows.add(new String[]{"timer", L.t("Une limite par jour, par appli ou par groupe")});
                rows.add(new String[]{"moon", L.t("Des heures de repos, où elles restent fermées")});
                rows.add(new String[]{"gauge", L.t("Ton temps d'écran, comparé à hier, et ta journée en chiffres le soir")});
                action = L.t("Continuer"); go = v -> next();
                break;
            case FEATURES:
                title = L.t("À ta façon");
                why = L.t("Active ce qui te sert. Tout se change ensuite dans les réglages.");
                middle = features();
                action = L.t("Continuer"); go = v -> next();
                break;
            case Scene.HOME:
                title = L.t("Tessel comme accueil");
                why = L.t("Le geste accueil ouvre Tessel au lieu de l'ancien accueil. Android te demande de confirmer.");
                action = L.t("Choisir Tessel"); go = v -> home.askHome();
                second = L.t("Plus tard"); secondGo = v -> next();
                break;
            case Scene.NOTIFS:
                title = L.t("Tes notifications");
                why = L.t("Elles arrivent dans le hub, rangées par onglet, et les applis portent leurs pastilles. Rien ne quitte le téléphone.");
                action = L.t("Autoriser"); go = v -> ask(Scene.NOTIFS, home::openNotificationAccess);
                second = L.t("Plus tard"); secondGo = v -> next();
                break;
            case Scene.DAY:
                title = L.t("Ta journée");
                why = L.t("Ton agenda, tes appels manqués, le nom de tes contacts et la météo de là où tu es. Android te le demande en une seule fois.");
                action = L.t("Autoriser"); go = v -> home.askPermissions();
                second = L.t("Plus tard"); secondGo = v -> next();
                break;
            case Scene.ISLAND: {
                title = L.t("Île et panneau d'outils");
                boolean island = IslandService.alive;
                why = island ? L.t("Facultatif. Avec Shizuku, le panneau d'outils de Tessel remplace le volet d'Android. Shizuku doit être relancé après chaque redémarrage.")
                        : L.t("Facultatif. L'île montre la musique, les minuteurs et les appels en haut de l'écran, avec le service d'accessibilité.");
                action = island ? L.t("Activer Shizuku") : L.t("Activer l'accessibilité");
                go = island ? v -> home.askShizuku()
                        : v -> ask(Scene.ISLAND, () -> home.start(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS), null));
                second = L.t("Plus tard"); secondGo = v -> next();
                break;
            }
            default: { // Tessel+
                SharedPreferences p = home.getSharedPreferences("tessel", 0);
                int days = Plus.daysLeft(p);
                title = days > 0 ? L.t("Tout est débloqué, essaie") : "Tessel+";
                why = L.t("Le résumé, les pauses, le bilan du soir et tes couleurs font partie de Tessel+. ")
                        + (days > 0 ? days + L.t(days == 1 ? " jour offert, " : " jours offerts, ") + L.t("puis ") : "") // no trial: the price opens its sentence
                        + Plus.PRICE + L.t(" une seule fois, sans abonnement. Tout le reste est gratuit.");
                action = L.t("Commencer"); go = v -> finish();
                second = L.t("Voir Tessel+"); secondGo = v -> { finish(); Setup.tab = "Plus"; home.openSetup(true); }; // its page, in the settings
            }
        }
        // Back from Android's page and still off: most likely its restricted settings (Android 13+, an app from a file)
        boolean blocked = android.os.Build.VERSION.SDK_INT >= 33 && refused.contains(key) && !infoOpened
                && (key.equals(Scene.NOTIFS) || key.equals(Scene.ISLAND) && !IslandService.alive);
        if (blocked) {
            title = L.t("Android a dit non ?");
            why = L.t("Si le réglage était grisé, c'est un « paramètre restreint ». Android le met sur les applis installées depuis un fichier, hors boutique. Tu peux le lever en trois touches.");
            rows.add(new String[]{"info", L.t("Ouvre les infos de Tessel")});
            rows.add(new String[]{"settings", L.t("Touche ⋮ en haut à droite, puis Autoriser les paramètres restreints")});
            rows.add(new String[]{"check", L.t("Reviens ici et touche Autoriser")});
            action = L.t("Infos de Tessel");
            go = v -> { infoOpened = true; home.start(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", home.getPackageName(), null)), null); };
        }

        Scene scene = null;
        if (middle == null) {
            scene = new Scene(home, key.equals(CALM) ? Scene.NOTIFS : key);
            pic = scene;
            LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f));
            sl.topMargin = px(8);
            sl.bottomMargin = px(20);
            addView(scene, sl);
        }
        TextView t = text(title, 30, Tile.ink, 700);
        t.setAccessibilityHeading(true);
        t.setPadding(0, middle != null ? px(16) : 0, px(8), px(10));
        addView(t);
        if (why != null) { TextView w = text(why, 16, Tile.dim, 400); w.setLineSpacing(0, 1.15f); w.setPadding(0, 0, px(8), 0); addView(w); }
        List<TextView> said = new ArrayList<>();
        for (String[] r : rows) said.add(row(r[0], r[1]));
        if ((key.equals(Scene.GESTURES) || key.equals(Scene.SEARCH)) && scene != null) { // the words follow what plays
            scene.onPhase = ph -> { for (int i = 0; i < said.size(); i++) said.get(i).setTextColor(i == ph ? Tile.ink : Tile.dim); };
        } else for (TextView r : said) r.setTextColor(Tile.ink);
        if (middle != null) {
            LayoutParams ml = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1);
            ml.topMargin = px(12);
            addView(middle, ml);
        }

        if (middle == null) addView(new android.widget.Space(home), new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1)); // the buttons stay at the bottom
        TextView main = text(action, 17, Tile.onAccent, 600);
        main.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.ACCENT);
        g.setCornerRadius(px(28));
        main.setBackground(g);
        main.setOnClickListener(go);
        Ui.pressFade(main);
        LayoutParams bl = new LayoutParams(LayoutParams.MATCH_PARENT, px(56));
        bl.rightMargin = px(8);
        bl.topMargin = px(22);
        addView(main, bl);
        TextView later = text(second != null ? second : "", 16, Tile.dim, 500);
        later.setGravity(Gravity.CENTER);
        later.setOnClickListener(secondGo);
        later.setVisibility(second != null ? VISIBLE : INVISIBLE); // the same room on every screen: the button stays put
        LayoutParams ll = new LayoutParams(LayoutParams.MATCH_PARENT, px(48));
        ll.topMargin = px(4);
        ll.rightMargin = px(8);
        addView(later, ll);

        if (turn && android.animation.ValueAnimator.areAnimatorsEnabled()) { // what changes slides in a little, as a page turns;
            for (int i = 1; i < getChildCount() - 2; i++) {                    // the progress and the buttons stay put
                View c = getChildAt(i);
                c.setAlpha(0);
                c.setTranslationX(px(24));
                c.animate().alpha(1).translationX(0).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
            }
        }
    }

    /** More words than room (a long screen, large text): the picture shrinks by what is missing, the buttons stay on screen. */
    @Override protected void onMeasure(int w, int h) {
        if (pic != null) pic.getLayoutParams().height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f);
        super.onMeasure(w, h);
        if (pic == null || MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) return;
        int used = getPaddingTop() + getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            LayoutParams l = (LayoutParams) c.getLayoutParams();
            used += c.getMeasuredHeight() + l.topMargin + l.bottomMargin;
        }
        int over = used - MeasureSpec.getSize(h);
        if (over <= 0) return;
        pic.getLayoutParams().height = Math.max(px(96), pic.getLayoutParams().height - over);
        super.onMeasure(w, h);
    }

    /** The progress as short bars, the screens seen lit; the cross on the right leaves. */
    private View top() {
        LinearLayout top = new LinearLayout(home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout bars = new LinearLayout(home);
        bars.setContentDescription((at + 1) + L.t(" sur ") + screens.size());
        for (int i = 0; i < screens.size(); i++) {
            View b = new View(home);
            GradientDrawable d = new GradientDrawable();
            d.setColor(i <= at ? Tile.ACCENT : Tile.line);
            d.setCornerRadius(px(2));
            b.setBackground(d);
            LayoutParams l = new LayoutParams(0, px(4), 1);
            l.rightMargin = px(5);
            bars.addView(b, l);
        }
        top.addView(bars, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Today.Icon close = new Today.Icon(home, "close", false);
        close.tint = Tile.dim;
        close.setPadding(px(12), px(12), px(12), px(12));
        close.setContentDescription(L.t("Passer, tout se change ensuite dans les réglages"));
        close.setOnClickListener(v -> finish());
        top.addView(close, new LayoutParams(px(48), px(48)));
        return top;
    }

    /** A line with its icon on a plate: what the privacy and the gestures screens say. */
    private TextView row(String icon, String words) {
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(7), px(8), px(7));
        r.addView(plate(icon, 36), new LayoutParams(px(36), px(36)));
        TextView t = text(words, 16, Tile.ink, 500);
        t.setPadding(px(14), 0, 0, 0);
        r.addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        addView(r);
        return t;
    }

    /** An icon on a rounded plate, as the home's buttons. */
    private View plate(String icon, int size) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(home);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Tile.tile);
        d.setCornerRadius(px(size * 0.3f));
        f.setBackground(d);
        Today.Icon i = new Today.Icon(home, icon, false);
        i.setPadding(px(size * 0.24f), px(size * 0.24f), px(size * 0.24f), px(size * 0.24f));
        i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        f.addView(i, new android.widget.FrameLayout.LayoutParams(px(size), px(size)));
        return f;
    }

    /** The features one may want or not, each with its icon, a line and a switch; Tessel+'s say so. */
    private View features() {
        SharedPreferences p = home.getSharedPreferences("tessel", 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(home);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(home);
        list.setOrientation(VERTICAL);
        Object[][] f = {
                {"bell", "Résumé programmé", "les notifications des applis arrivent ensemble, les messages et les appels tout de suite", Digest.ON, false, true},
                {"moon", "Bilan du soir", "dès 20 h, les tâches faites et le temps d'écran du jour", "show_recap", true, true},
                {"clock", "Temps d'écran", "le temps du jour, comparé à hier à la même heure", Limits.REPORT, true, false},
                {"copy", "Copier les codes tout seuls", "SMS et mails, effacés au bout d'une minute", "otp_autocopy", false, false},
                {"enter", "Commandes au toucher", "@ # - ! + : ? au-dessus de la barre", "bar_commands", true, false},
        };
        for (Object[] o : f) {
            String key = (String) o[3];
            boolean plus = (Boolean) o[5];
            list.addView(toggle((String) o[0], L.t((String) o[1]) + (plus ? " · Tessel+" : ""), L.t((String) o[2]),
                    p.getBoolean(key, (Boolean) o[4]), v -> p.edit().putBoolean(key, v).apply()));
        }
        sv.addView(list);
        return sv;
    }

    private View toggle(String icon, String label, String sub, boolean value, java.util.function.Consumer<Boolean> change) {
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(10), px(4), px(10));
        r.addView(plate(icon, 40), new LayoutParams(px(40), px(40)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(VERTICAL);
        words.setPadding(px(14), 0, px(10), 0);
        words.addView(text(label, 16, Tile.ink, 600));
        TextView s2 = text(sub, 14, Tile.dim, 400);
        s2.setPadding(0, px(2), 0, 0);
        words.addView(s2);
        r.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        android.widget.Switch s = new android.widget.Switch(home);
        s.setChecked(value);
        int[] on = {android.R.attr.state_checked};
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable(), thumb = new android.graphics.drawable.StateListDrawable();
        track.addState(on, pill(Tile.ACCENT, 0));
        track.addState(new int[0], pill(0, (Tile.dim & 0x00FFFFFF) | 0x99000000));
        thumb.addState(on, knob(Tile.onAccent));
        thumb.addState(new int[0], knob(Tile.dim));
        s.setTrackDrawable(track);
        s.setThumbDrawable(thumb);
        s.setOnCheckedChangeListener((b, v) -> {
            change.accept(v);
            Ui.buzz(b, v ? android.view.HapticFeedbackConstants.TOGGLE_ON : android.view.HapticFeedbackConstants.TOGGLE_OFF);
        });
        s.setContentDescription(label + ", " + sub);
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(14));
        g.setSize(px(46), px(28));
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(dp * 1.2f)), stroke);
        return g;
    }

    private android.graphics.drawable.Drawable knob(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setSize(px(20), px(20));
        return new android.graphics.drawable.InsetDrawable(g, px(4));
    }

    private void finish() {
        home.getSharedPreferences("tessel", 0).edit().putBoolean("wizard_seen", true).apply();
        if (getParent() == null) { done.run(); return; } // all done before it was even shown
        done.run(); // the home rises while this fades, not after
        animate().cancel();
        animate().alpha(0).setDuration(Ui.T_OPEN).withEndAction(() -> { if (getParent() != null) ((android.view.ViewGroup) getParent()).removeView(this); }).start();
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        t.setTypeface(Ui.face(weight));
        return t;
    }
}
