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
        { int y = keepY; keepY = 0; keep(y); } // after a recreate: where it was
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
        // As Personnalisation: no picture over the page, one inside the panel it shows. A setting changed: the same page
        // again, its pictures stay put; back on the list, the next page's play again.
        again = cat != null && tab.equals(pictured);
        pictured = cat == null ? "" : tab;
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
            case "Sauvegarde": backupTab(); break;
            case "Plus": plusTab(); break;
            default: categories();
        }
        View end = new View(home);
        box.addView(end, new LinearLayout.LayoutParams(1, px(40)));
    }

    /** The page whose pictures last played. */
    private static String pictured = "";
    /** Key, name, what it holds, icon: the list, as Android's settings. */
    private static final String[][] CATEGORIES = {
            // What you set, then (a second card) what you keep and check.
            {"Accueil", "Accueil", "boutons, cartes, activités", "home"},
            {"Style", "Personnalisation", "thème, boutons, fond d'écran, vibrations", "contrast"},
            {"Apps", "Applis et recherche", "tiroir, barre, commandes", "search"},
            {"Système", "Hub et notifications", "hub, codes, pastilles, panneau d'outils", "bell"},
            {"Temps", "Temps d'écran", "limites, freins, semaine", "timer"},
            {"Sauvegarde", "Sauvegarde", "notes, tâches, réglages, automatique", "folder"},
            {"Autorisations", "Autorisations", "tout ce que Tessel peut lire", "lock"},
            {"Sécurité", "Sécurité", "GrapheneOS, correctifs, connexions", "shield"},
            {"Performances", "Performances", "processeur, mémoire, batterie", "gauge"},
            {"Apropos", "À propos", "version, présentation, crédits", "info"},
    };
    /** The first key of the second card in the list. */
    private static final String CHECKS = "Sauvegarde"; // a backup is kept, not set: with what is checked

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
        if (tab.equals("Plus") && Plus.bought(prefs)) parent = "Apropos"; // reached from there once bought
        tab = parent;
        build();
        body.scrollTo(0, 0);
        rise();
        return true;
    }

    private void categories() {
        // Tessel+ is a thank-you, not a feature: one quiet row at the foot of the list, not a card at its head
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
        boolean plus = Plus.bought(prefs);
        if (plus) return; // bought: the row leaves the list, Tessel+ stays in À propos
        LinearLayout pr = line(plus ? "Tessel+" : L.t("Soutenir Tessel"), Plus.status(home));
        // Tessel's own icon, its full stop turned into a plus once bought: the supporter's mark, small
        android.widget.ImageView logo = new android.widget.ImageView(home);
        logo.setImageDrawable(AppIcon.of(home.getPackageManager(), home.getPackageName(), new android.graphics.drawable.AdaptiveIconDrawable(
                new android.graphics.drawable.ColorDrawable(0xFF000000), home.getDrawable(plus ? R.drawable.ic_tessel_plus : R.drawable.ic_tessel))));
        logo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(24), px(24));
        sl.rightMargin = px(16);
        pr.addView(logo, 0, sl);
        Today.Icon on = new Today.Icon(home, "next", false);
        on.tint = Tile.dim;
        on.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pr.addView(on, new LinearLayout.LayoutParams(px(18), px(18)));
        pr.setMinimumHeight(px(68));
        pr.setContentDescription((plus ? "Tessel+, " : L.t("Soutenir Tessel") + ", ") + Plus.status(home));
        pr.setOnClickListener(v -> { tab = "Plus"; build(); body.scrollTo(0, 0); rise(); });
        list.addView(pr);
    }

    /** The style the clock preview last showed: picking another one animates from it. */
    private static String shownClock;

    /**
     * The home's clock as it will look, on the home's own black (or light) ground, so a style can be picked here
     * without going back home. A new pick blurs the old one up and away while the new one rises into focus.
     */
    /** The home's own card, small, at the top of its switches: each one shows there at once, without a trip home. */
    private Today live;

    private View homePreview() {
        if (live == null) {
            live = new Today(home, (what, from) -> { });
            live.preview = true;
            live.setPadding(px(16), px(14), px(16), px(18));
            live.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        if (live.getParent() != null) ((android.view.ViewGroup) live.getParent()).removeView(live);
        int inner = getResources().getDisplayMetrics().widthPixels; // drawn at the home's width, then shrunk: the same line breaks
        FrameLayout frame = new FrameLayout(home) {
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) { return true; } // a picture: its taps stay here
            @Override protected void onMeasure(int ws, int hs) {
                int w = MeasureSpec.getSize(ws);
                live.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                float s = w / (float) inner;
                live.setPivotX(0);
                live.setPivotY(0);
                live.setScaleX(s);
                live.setScaleY(s);
                setMeasuredDimension(w, Math.round(live.getMeasuredHeight() * s));
            }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                live.layout(0, 0, live.getMeasuredWidth(), live.getMeasuredHeight());
            }
        };
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.bg);
        g.setCornerRadius(px(18));
        g.setStroke(Math.max(1, px(1)), Tile.line);
        frame.setBackground(g);
        frame.setClipToOutline(true);
        frame.setContentDescription(L.t("Aperçu de l'accueil"));
        frame.addView(live);
        live.refresh();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(16), px(10), px(16), px(4));
        frame.setLayoutParams(lp);
        return frame;
    }

    private View clockPreview() {
        String style = prefs.getString("clock", "date");
        android.widget.FrameLayout box = new android.widget.FrameLayout(home);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.bg);
        g.setCornerRadius(px(18));
        g.setStroke(Math.max(1, px(1)), Tile.line);
        box.setBackground(g);
        box.setPadding(px(18), px(14), px(18), px(16));
        box.setClipChildren(true);
        box.setClipToOutline(true);
        box.setContentDescription(L.t("Aperçu de l'horloge"));
        TextView next = clockFace(style);
        String was = shownClock;
        shownClock = style;
        if (was != null && !was.equals(style)) {
            TextView old = clockFace(was);
            box.addView(old);
            old.animate().alpha(0).translationY(-px(14)).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(2.5f))
                    .setUpdateListener(a -> blur(old, 14 * a.getAnimatedFraction())).withEndAction(() -> box.removeView(old)).start();
            next.setAlpha(0);
            next.setTranslationY(px(18));
            blur(next, 14);
            next.animate().alpha(1).translationY(0).setStartDelay(90).setDuration(420).setInterpolator(new android.view.animation.DecelerateInterpolator(2.5f))
                    .setUpdateListener(a -> blur(next, 14 * (1 - a.getAnimatedFraction()))).withEndAction(() -> next.setRenderEffect(null)).start();
        }
        box.addView(next);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(150)); // tall enough for each style: no jump
        lp.setMargins(px(16), px(10), px(16), px(4));
        box.setLayoutParams(lp);
        return box;
    }

    /** The hours style the preview last showed: picking another one sweeps from it. */
    private static String shownHours;

    /** The home's row of hours as it will look; a new style wipes in from the left over the old one. */
    private View hoursPreview() {
        String style = prefs.getString("hours_style", "dots"), was = shownHours;
        shownHours = style;
        android.widget.FrameLayout box = new android.widget.FrameLayout(home);
        box.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        Today.DayDots next = new Today.DayDots(home);
        next.style = style;
        android.widget.FrameLayout.LayoutParams full = new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                px(prefs.getString("hours_written", "none").equals("none") ? 12 : 30));
        if (was != null && !was.equals(style)) {
            Today.DayDots old = new Today.DayDots(home);
            old.style = was;
            box.addView(old, full);
            box.addView(next, new android.widget.FrameLayout.LayoutParams(full));
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1);
            a.setDuration(520);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(2.5f));
            a.addUpdateListener(v -> { // the new style uncovered left to right, as the day runs; the old one gives way under it
                float f = (float) v.getAnimatedValue();
                next.setClipBounds(new android.graphics.Rect(0, 0, Math.round(next.getWidth() * f), next.getHeight()));
                old.setClipBounds(new android.graphics.Rect(Math.round(old.getWidth() * f), 0, old.getWidth(), old.getHeight()));
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator x) { box.removeView(old); next.setClipBounds(null); }
            });
            next.setClipBounds(new android.graphics.Rect());
            box.post(a::start);
        } else box.addView(next, full);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(18), px(18), px(18), px(8));
        box.setLayoutParams(lp);
        return box;
    }

    /** The radius the shape preview last showed, in dp: a new pick bends the corners from it. */
    private static float shownCorner = -1;

    /** Three of the home's buttons as they will look; a new shape morphs their corners into place. */
    private View shapePreview() {
        float to = Today.corner(prefs), from = shownCorner < 0 ? to : shownCorner;
        shownCorner = to;
        LinearLayout row = new LinearLayout(home);
        row.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        java.util.List<GradientDrawable> faces = new java.util.ArrayList<>();
        String[] icons = {"list", "calendar", "maps"};
        for (int i = 0; i < icons.length; i++) {
            LinearLayout b = new LinearLayout(home);
            b.setGravity(Gravity.CENTER);
            GradientDrawable g = (GradientDrawable) Tile.surface(px(from));
            faces.add(g);
            b.setBackground(g);
            b.addView(new Today.Icon(home, icons[i], false), new LinearLayout.LayoutParams(px(24), px(24)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(72), 1);
            if (i > 0) lp.leftMargin = px(10);
            row.addView(b, lp);
        }
        if (from != to) {
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, to);
            a.setDuration(380);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(2.5f));
            a.addUpdateListener(v -> {
                float r = px((float) v.getAnimatedValue());
                for (GradientDrawable g : faces) g.setCornerRadius(r);
                for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).invalidate();
            });
            row.post(a::start);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(16), px(12), px(16), px(4));
        row.setLayoutParams(lp);
        return row;
    }

    private TextView clockFace(String style) {
        TextView t = new TextView(home);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        t.setTypeface(Ui.face(500));
        t.setLineSpacing(0, 0.92f);
        t.setTextColor(Tile.ink);
        t.setGravity(Gravity.BOTTOM | Gravity.START);
        t.setText(Today.clock(home, style, new java.util.Date()));
        t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.setLayoutParams(new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        return t;
    }

    private void blur(View v, float r) {
        v.setRenderEffect(r < 0.5f ? null : android.graphics.RenderEffect.createBlurEffect(r * dp, r * dp, android.graphics.Shader.TileMode.DECAL));
    }

    private static String fontName(String key) {
        for (String[] f : Ui.FONTS) if (f[0].equals(key)) return L.t(f[1]);
        return "Geist";
    }

    private void styleTab() {
        // One panel per thing the home shows, each with its picture above its choices: nothing needs a trip home to judge.
        // The supporter's extras (accents, clocks, hours, shapes, fonts) only show once bought: nothing locked, nothing missing.
        boolean plus = Plus.has(home);
        section(L.t("Apparence"));
        LinearLayout look = panel();
        picture(look, Scene.THEMES, 150);
        look.addView(choice(L.t("Thème"), new String[]{"auto", "dark", "light"}, new String[]{L.t("Auto"), L.t("Sombre"), L.t("Clair")},
                prefs.getString("theme", "auto"), v -> { prefs.edit().putString("theme", v).apply(); apply(); }));
        look.addView(choice(L.t("Heure"), new String[]{"auto", "24", "12"}, new String[]{L.t("Auto"), "24 h", "12 h"},
                prefs.getString("hour_format", "auto"), v -> { prefs.edit().putString("hour_format", v).apply(); apply(); }));
        if (plus) look.addView(accents());
        if (plus) {
            section(L.t("Horloge"));
            LinearLayout clock = panel();
            clock.addView(clockPreview());
            clock.addView(choice(L.t("Style"), new String[]{"date", "thin", "dots", "big"},
                    new String[]{L.t("Date"), L.t("Fine"), L.t("Points"), L.t("Grande")}, prefs.getString("clock", "date"),
                    v -> { prefs.edit().putString("clock", v).apply(); apply(); }));
            section(L.t("Rangée des heures"));
            LinearLayout hours = panel();
            hours.addView(hoursPreview());
            hours.addView(choice(L.t("Style"), new String[]{"dots", "ticks", "squares", "line"},
                    new String[]{L.t("Points"), L.t("Traits"), L.t("Carrés"), L.t("Ligne")}, prefs.getString("hours_style", "dots"),
                    v -> { prefs.edit().putString("hours_style", v).apply(); apply(); }));
            hours.addView(choice(L.t("Chiffres"), new String[]{"none", "some", "all"}, new String[]{L.t("Aucun"), L.t("Quelques-uns"), L.t("Tous")},
                    prefs.getString("hours_written", "none"), v -> { prefs.edit().putString("hours_written", v).apply(); apply(); }));
        }
        section(L.t("Boutons de l'accueil"));
        LinearLayout buttons = panel();
        picture(buttons, Scene.SURFACES, 100);
        buttons.addView(choice(L.t("Surfaces"), new String[]{"line", "soft"}, new String[]{L.t("Contours"), L.t("Pleines")},
                prefs.getString("surfaces", "line"), v -> { prefs.edit().putString("surfaces", v).apply(); apply(); }));
        if (plus) {
            buttons.addView(shapePreview());
            buttons.addView(choice(L.t("Forme"), new String[]{"sharp", "round", "pill"}, new String[]{L.t("Nets"), L.t("Arrondis"), L.t("Ronds")},
                    prefs.getString("tile_shape", "round"), v -> { prefs.edit().putString("tile_shape", v).apply(); apply(); }));
        }
        // The fonts, each written in itself; the chosen one ticked
        if (plus) {
            section(L.t("Police"));
            LinearLayout fonts = panel();
            for (String[] f : Ui.FONTS) {
                boolean on = f[0].equals(Ui.family);
                LinearLayout r = line(fontName(f[0]), L.t("Ta journée en un coup d'œil, 10:42"));
                LinearLayout words = (LinearLayout) r.getChildAt(0);
                ((TextView) words.getChildAt(0)).setTypeface(Ui.faceOf(f[0], 600));
                ((TextView) words.getChildAt(1)).setTypeface(Ui.faceOf(f[0], 400));
                if (on) {
                    Today.Icon tick = new Today.Icon(home, "check", true);
                    tick.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                    r.addView(tick, new LinearLayout.LayoutParams(px(20), px(20)));
                }
                r.setStateDescription(on ? L.t("choisie") : null);
                r.setOnClickListener(v -> {
                    if (on) return;
                    prefs.edit().putString("font", f[0]).apply();
                    apply();
                });
                Ui.pressFade(r);
                fonts.addView(r);
            }
        }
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
        LinearLayout touch = panel();
        picture(touch, Scene.GESTURES, 150);
        touch.addView(toggle(L.t("Vibrations"), L.t("au toucher et aux gestes"),
                prefs.getBoolean("haptics", true), v -> prefs.edit().putBoolean("haptics", v).apply()));
    }

    /** Activities the card can show: key, name, what it offers. */
    private static final String[][] ACTS = {{"act_call", "Appel en cours", "raccrocher d'un geste"},
            {"act_alarm", "Alarme", "répéter ou arrêter sous le pouce"},
            {"act_timer", "Minuteur", "pause et une minute de plus"}, {"act_nav", "Navigation", "la prochaine manœuvre"},
            {"act_tv", "Série en cours", "le check-in de Trakt, sa fin et sa progression"},
            {"act_rec", "Enregistrement audio", "pause et arrêt"}, {"act_watch", "Chronomètre", "tour, pause et remise à zéro"},
            {"act_msg", "Messages", "lire et répondre sans ouvrir l'appli"}, {"act_music", "Musique", "lecture et morceau suivant"}};


    /**
     * Tessel+'s page, a thank-you rather than a shop: what supporting adds, by where it shows, then the price once,
     * quietly. Bought: the same page, thanks and a way to the settings in place of the price.
     */
    private void plusTab() {
        boolean bought = Plus.bought(prefs);
        Scene thanks = new Scene(home, Scene.PLUS);
        thanks.playFor = 8000;
        box.addView(thanks, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(170)));
        TextView h = text(bought ? L.t("Merci de soutenir Tessel") : L.t("Soutenir Tessel"), 28, Tile.ink);
        h.setTypeface(Ui.face(700));
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), px(12), px(4), px(8));
        box.addView(h);
        String since = Plus.status(home);
        TextView sub = text(bought ? since.substring(0, 1).toUpperCase(L.locale()) + since.substring(1) + L.t(". Tes bonus sont dans Personnalisation.")
                : L.t("Tessel+ est facultatif. Toutes les fonctions de Tessel sont gratuites et le restent, rien n'est bloqué. C'est d'abord un soutien au développement, et pour dire merci, il ajoute des couleurs et des styles dans Personnalisation."), 16, Tile.dim);
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(px(4), 0, px(4), px(4));
        box.addView(sub);

        // The extras by where they show, as Personnalisation sorts them
        String group = null;
        LinearLayout gains = null;
        for (String[] x : Plus.BONUSES) {
            if (!x[3].equals(group)) { group = x[3]; section(L.t(group)); gains = panel(); }
            LinearLayout r = line(L.t(x[1]), L.t(x[2]));
            Today.Icon i = new Today.Icon(home, x[0], true);
            i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(22), px(22));
            il.rightMargin = px(16);
            r.addView(i, 0, il);
            r.setFocusable(true);
            r.setContentDescription(L.t(x[1]) + ", " + L.t(x[2]));
            gains.addView(r);
        }

        if (bought) {
            box.addView(new View(home), new LinearLayout.LayoutParams(1, px(16)));
            panel().addView(row(L.t("Personnalisation"), L.t("pour les régler"), L.t("Ouvrir"), v -> { tab = "Style"; build(); body.scrollTo(0, 0); rise(); }));
            return;
        }

        section(L.t("Ton soutien"));
        LinearLayout price = panel();
        price.setPadding(px(16), px(16), px(16), px(12));
        LinearLayout amount = new LinearLayout(home);
        amount.setGravity(Gravity.BOTTOM);
        TextView big = text(L.t("Dès ") + Plus.PRICE, 22, Tile.ink);
        big.setTypeface(Ui.face(600));
        amount.addView(big);
        TextView once = text(L.t("prix libre, une fois"), 15, Tile.dim);
        once.setPadding(px(8), 0, 0, px(2));
        amount.addView(once);
        price.addView(amount);
        TextView terms = text(L.t("Tu choisis le montant. Une seule personne fait Tessel, sans pub et sans rien collecter sur toi, et ton soutien paie le temps passé dessus et les prochaines versions. Pas d'abonnement ni de compte. Après le paiement, un code arrive par mail. Tessel le vérifie une fois, puis tout reste sur le téléphone."), 14, Tile.dim);
        terms.setLineSpacing(0, 1.15f);
        terms.setPadding(0, px(8), 0, px(16));
        price.addView(terms);
        TextView buy = text(L.t("Soutenir, dès ") + Plus.PRICE, 16, Tile.ink);
        buy.setTypeface(Ui.face(600));
        buy.setGravity(Gravity.CENTER);
        buy.setBackground(Tile.outline(px(24), 0)); // quiet: an outlined button, not a red one
        buy.setOnClickListener(v -> Plus.buy(home));
        Ui.pressFade(buy);
        price.addView(buy, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)));
        TextView code = text(L.t("J'ai déjà un code"), 15, Tile.dim);
        code.setTypeface(Ui.face(500));
        code.setGravity(Gravity.CENTER);
        code.setOnClickListener(v -> Plus.askKey(home));
        price.addView(code, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)));
    }

    /** What goes in the file, ticked; the two buttons under it; then the same file on its own, into a folder. */
    private void backupTab() {
        section(L.t("À sauvegarder"));
        LinearLayout parts = panel();
        picture(parts, Scene.BACKUP, 130);
        String[][] what = {{Backup.NOTES, "Notes", "et leurs mémos vocaux"}, {Backup.TASKS, "Tâches", "à faire et terminées"},
                {Backup.SETTINGS, "Réglages", "thème, boutons, applis masquées, limites…"}};
        for (String[] w : what)
            parts.addView(toggle(L.t(w[1]), L.t(w[2]), Backup.on(prefs, w[0]), v -> { prefs.edit().putBoolean(w[0], v).apply(); saved(); }));
        boolean any = Backup.on(prefs, Backup.NOTES) || Backup.on(prefs, Backup.TASKS) || Backup.on(prefs, Backup.SETTINGS);
        LinearLayout go = new LinearLayout(home);
        go.setPadding(0, px(14), 0, 0);
        Runnable none = () -> home.toast(L.t("Coche au moins une chose à sauvegarder"));
        go.addView(button("upload", L.t("Exporter"), true, v -> { if (any) home.exportBackup(); else none.run(); }),
                new LinearLayout.LayoutParams(0, px(52), 1));
        View gap = new View(home);
        go.addView(gap, new LinearLayout.LayoutParams(px(10), 1));
        go.addView(button("download", L.t("Importer"), false, v -> { if (any) home.importBackup(); else none.run(); }),
                new LinearLayout.LayoutParams(0, px(52), 1));
        box.addView(go);
        TextView how = text(L.t("Importer ajoute les notes et tâches sans rien effacer, et remplace les réglages.") + " "
                + L.t("Le fichier n'est pas chiffré, il contient tes notes, tes mémos et ta clé Tessel+ si tu en as une, garde-le dans un dossier de confiance."), 13, Tile.dim);
        how.setPadding(px(4), px(10), px(4), 0);
        box.addView(how);

        section(L.t("Automatique"));
        LinearLayout auto = panel();
        boolean on = prefs.getBoolean(Backup.AUTO, false) && prefs.getString(Backup.DIR, null) != null;
        auto.addView(toggle(L.t("Sauvegarde automatique"), L.t("dans un dossier de ton choix, les 7 dernières gardées"), on, v -> {
            if (v && prefs.getString(Backup.DIR, null) == null) { home.chooseBackupFolder(); return; } // on once the folder is chosen
            prefs.edit().putBoolean(Backup.AUTO, v).apply();
            Backup.schedule(home);
            saved();
        }));
        if (on) {
            String name = Backup.folder(home);
            auto.addView(row(L.t("Dossier"), name != null ? name : L.t("introuvable, choisis-en un autre"), L.t("Choisir"), v -> home.chooseBackupFolder()));
            auto.addView(choice(L.t("Fréquence"), new String[]{"day", "week"}, new String[]{L.t("Chaque jour"), L.t("Chaque semaine")},
                    prefs.getBoolean(Backup.WEEKLY, false) ? "week" : "day", v -> {
                        prefs.edit().putBoolean(Backup.WEEKLY, v.equals("week")).apply();
                        Backup.schedule(home);
                        saved();
                    }));
            long last = prefs.getLong(Backup.LAST, 0);
            auto.addView(value(L.t("Dernière"), null, last == 0 ? L.t("pas encore")
                    : java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, L.locale()).format(new java.util.Date(last))));
            View now = button("upload", L.t("Sauvegarder maintenant"), false, v -> home.backupNow());
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(52));
            nl.topMargin = px(14);
            box.addView(now, nl);
        }
    }

    /** A wide button, its icon before its word: the accent for the one to do, an outline for the other. */
    private View button(String icon, String word, boolean main, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(home);
        b.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg;
        if (main) { bg = new android.graphics.drawable.GradientDrawable(); bg.setColor(Tile.ACCENT); bg.setCornerRadius(px(16)); }
        else bg = Tile.outline(px(16), 0);
        b.setBackground(bg);
        Today.Icon i = new Today.Icon(home, icon, false);
        i.tint = main ? Tile.onAccent : Tile.ink;
        i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(i, new LinearLayout.LayoutParams(px(20), px(20)));
        TextView t = text(word, 15, main ? Tile.onAccent : Tile.ink);
        t.setTypeface(Ui.face(600));
        t.setPadding(px(8), 0, 0, 0);
        b.addView(t);
        b.setContentDescription(word);
        b.setOnClickListener(v -> { Ui.buzz(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY); click.onClick(v); });
        Ui.pressFade(b);
        return b;
    }

    private void aboutTab() {
        section(L.t("Tessel"));
        LinearLayout me = panel();
        picture(me, Scene.HELLO, 150);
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
        if (Updater.offered()) { // the public builds: the owner's would lose its own pages to a public release
            me.addView(toggle(L.t("Nouvelles versions"), L.t("chercher chaque jour sur GitHub, et montrer les nouveautés avant d'installer"),
                    Updater.on(prefs), v -> { prefs.edit().putBoolean(Updater.ON, v).apply(); saved(); }));
            me.addView(row(L.t("Chercher une mise à jour"), L.t("maintenant"), L.t("Chercher"), v -> Updater.now(home)));
        }
        section(L.t("Confidentialité"));
        LinearLayout priv = panel();
        priv.addView(value(L.t("Données envoyées"), L.t("aucune, ni compte, ni statistiques, ni publicité"), ""));
        priv.addView(value(L.t("Connexions"), Updater.on(prefs) ? L.t("la météo (position arrondie à 1 km), le téléchargement de l'IA, l'activation de Tessel+, les mises à jour")
                : L.t("la météo (position arrondie à 1 km), le téléchargement de l'IA, l'activation de Tessel+"), ""));
        section(L.t("Crédits"));
        LinearLayout thanks = panel();
        thanks.addView(value(L.t("Police Geist"), L.t("par Vercel, sous licence SIL Open Font"), ""));
        thanks.addView(value(L.t("Space Grotesk, Doto"), L.t("par leurs auteurs, sous licence SIL Open Font"), ""));
        thanks.addView(value(L.t("Shizuku"), L.t("par RikkaApps, l'accès ADB sans root"), ""));
        thanks.addView(value("llama.cpp", L.t("par les auteurs de ggml, l'IA sur le téléphone"), ""));
        if (AppIcon.grapheneLogo(home) != null) thanks.addView(value(L.t("GrapheneOS"), L.t("son logo, tel qu'il le publie"), ""));
    }

    private void homeTab() {
        quickSection();
        section(L.t("Cartes de l'accueil"));
        LinearLayout parts = panel();
        parts.addView(homePreview());
        parts.addView(choice(L.t("Disposition"), new String[]{"auto", "two", "three", "masonry"},
                new String[]{L.t("Auto"), L.t("Par 2"), L.t("Par 3"), L.t("Mosaïque")},
                prefs.getString(Today.LOOK, "auto"), v -> { prefs.edit().putString(Today.LOOK, v).apply(); saved(); }));
        parts.addView(choice(L.t("À côté de la date"), new String[]{"none", "weather", "battery"}, new String[]{L.t("Rien"), L.t("Météo"), L.t("Batterie")},
                prefs.getString("date_side", "none"), v -> { prefs.edit().putString("date_side", v).apply(); saved(); }));
        String who = prefs.getString("greet_name", "");
        parts.addView(row(L.t("Salutation"), who.isEmpty() ? L.t("au-dessus de la date") : L.t("« Bonjour, ") + who + L.t(" »"),
                who.isEmpty() ? L.t("Ajouter") : L.t("Modifier"), v -> greetName()));
        for (String[] p : PARTS) {
            parts.addView(toggle(L.t(p[1]), L.t(p[2]), on(prefs, p[0]), v -> { prefs.edit().putBoolean(p[0], v).apply(); saved(); }));
            // The city, right under the weather it sets (the card, or beside the date).
            if (p[0].equals("show_weather") && (on(prefs, p[0]) || "weather".equals(prefs.getString("date_side", "none")))) weatherRows(parts);
            if (p[0].equals("show_notes") && Home.mine("part", home) instanceof String[] own) // the owner's build's own card, after the notes
                parts.addView(toggle(own[1], own[2], on(prefs, own[0]), v -> { prefs.edit().putBoolean(own[0], v).apply(); saved(); }));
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
        picture(acts, Scene.ISLAND, 150);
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

    /** The favourites' row as in the drawer, in their order; in "Au choix", a long press lifts an icon and dropped on
     *  another it takes that place. A line under it says the order. */
    private View favPreview() {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(16), px(4), px(16), px(12));
        LinearLayout dock = new LinearLayout(home);
        dock.setPadding(px(4), px(8), px(4), px(8));
        dock.setBackground(Tile.surface(px(24)));
        boolean custom = "custom".equals(prefs.getString("fav_order", "alpha"));
        java.util.List<HomeBase.App> favs = home.favApps;
        int n = home.favCols(), size = px(home.favIcon() + 2 * Tile.INSET);
        for (int k = 0; k < n; k++) {
            int at = k;
            FrameLayout cell = new FrameLayout(home);
            GradientDrawable ring = new GradientDrawable(); // lit where a lifted icon would land
            ring.setCornerRadius(px(16));
            cell.setBackground(ring);
            if (k < favs.size()) {
                HomeBase.App a = favs.get(k);
                Tile icon = new Tile(home);
                icon.kind = Tile.APP;
                icon.app = a;
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                cell.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
                cell.setContentDescription((k + 1) + ", " + a.label + (custom ? L.t(", appui long pour déplacer") : ""));
                if (custom) {
                    Ui.longClick(cell, v -> {
                        v.startDragAndDrop(ClipData.newPlainText("fav", String.valueOf(at)), new View.DragShadowBuilder(v), at, 0);
                        v.setAlpha(0.25f);
                        return true;
                    });
                    cell.setOnDragListener((v, e) -> {
                        switch (e.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED: return true;
                            case DragEvent.ACTION_DRAG_ENTERED:
                                if ((int) e.getLocalState() != at) ring.setStroke(px(2), Tile.ACCENT);
                                return true;
                            case DragEvent.ACTION_DRAG_EXITED: ring.setStroke(0, 0); return true;
                            case DragEvent.ACTION_DROP: {
                                java.util.List<String> order = new java.util.ArrayList<>();
                                for (HomeBase.App f : favs) order.add(f.cn.flattenToString());
                                order.add(at, order.remove((int) e.getLocalState()));
                                prefs.edit().putString("fav_list", String.join(",", order)).apply();
                                Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM);
                                home.filter();
                                saved();
                                return true;
                            }
                            case DragEvent.ACTION_DRAG_ENDED:
                                if (!e.getResult()) saved(); // dropped nowhere: as it was
                                return true;
                        }
                        return false;
                    });
                }
            } else { // a free place: a faint outline where a favourite would go
                View free = new View(home);
                free.setBackground(Tile.outline(px(14), 0));
                free.setAlpha(0.5f);
                cell.addView(free, new FrameLayout.LayoutParams(size - px(8), size - px(8), Gravity.CENTER));
                cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            dock.addView(cell, new LinearLayout.LayoutParams(0, size + px(8), 1));
        }
        box.addView(dock);
        String order = prefs.getString("fav_order", "alpha");
        TextView says = text(favs.isEmpty() ? L.t("aucun favori, un appui long sur une appli pour en ajouter")
                : custom ? L.t("maintiens une icône pour la déplacer") : order.equals("usage") ? L.t("les plus ouvertes d'abord") : L.t("de A à Z"), 13, Tile.dim);
        says.setGravity(Gravity.CENTER);
        says.setPadding(0, px(8), 0, 0);
        box.addView(says);
        return box;
    }

    /** The drawer, the search bar and what it sends: everything about reaching apps. */
    private void appsTab() {
        section(L.t("Tiroir d'applis"));
        LinearLayout drawer = panel();
        drawer.addView(choice(L.t("Favoris"), new String[]{"bottom", "top"}, new String[]{L.t("En bas"), L.t("En haut")},
                prefs.getBoolean("fav_bottom", true) ? "bottom" : "top",
                v -> { prefs.edit().putBoolean("fav_bottom", v.equals("bottom")).apply(); saved(); }));
        // The favourites as the drawer will show them, redrawn with the page at each change (saved() rebuilds it).
        drawer.addView(favPreview());
        drawer.addView(choice(L.t("Ordre des favoris"), new String[]{"alpha", "usage", "custom"},
                new String[]{L.t("A à Z"), L.t("Usage"), L.t("Au choix")}, prefs.getString("fav_order", "alpha"), v -> {
                    if (v.equals("custom")) { // starts from the order shown, to move from there
                        java.util.List<String> now = new java.util.ArrayList<>();
                        for (HomeBase.App a : home.favApps) now.add(a.cn.flattenToString());
                        prefs.edit().putString("fav_list", String.join(",", now)).apply();
                    }
                    prefs.edit().putString("fav_order", v).apply();
                    home.filter();
                    saved();
                }));
        boolean plusIcons = Plus.has(home); // square and accent icons: a supporter's extra
        picture(drawer, Scene.ICONS, 110); // the icon styles, right above their choice
        drawer.addView(choice(L.t("Icônes"),
                plusIcons ? new String[]{"ios", "round", "square", "mono", "accent"} : new String[]{"ios", "round", "mono"},
                plusIcons ? new String[]{L.t("iOS"), L.t("Rondes"), L.t("Carrées"), L.t("Mono"), L.t("Accent")} : new String[]{L.t("iOS"), L.t("Rondes"), L.t("Mono")},
                HomeOpen.iconStyle(prefs), v -> { prefs.edit().putString("icon_style", v).apply(); saved(); home.reloadApps(); }));
        int hid = prefs.getStringSet("hidden_apps", new java.util.HashSet<>()).size();
        drawer.addView(row(L.t("Applis masquées"), hid == 0 ? L.t("aucune")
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
        picture(bar, Scene.SEARCH, 150);
        bar.addView(row(L.t("Les commandes"), L.t("@ message, # appel, - tâche, + minuteur, ? IA…"), L.t("Ouvrir"), v -> { tab = L.t("Commandes"); build(); body.scrollTo(0, 0); rise(); }));
        bar.addView(toggle(L.t("Commandes au toucher"), L.t("@ # - ! + : ? au-dessus de la barre"), on(prefs, "bar_commands"), v -> { prefs.edit().putBoolean("bar_commands", v).apply(); saved(); }));
        bar.addView(toggle(L.t("Exemples qui défilent"), L.t("dans le champ vide"), on(prefs, "bar_hints"), v -> { prefs.edit().putBoolean("bar_hints", v).apply(); saved(); }));

        section(L.t("IA sur le téléphone"));
        LinearLayout ai = panel();
        picture(ai, Scene.AI, 150);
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
        picture(help, Scene.SEARCH, 150);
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
        picture(hub, Scene.NOTIFS, 150);
        hub.addView(row(L.t("Applis du hub"), L.t("quelle appli va où, lesquelles masquer"), L.t("Choisir"), v -> home.hubApps()));
        hub.addView(choice(L.t("Onglets"), new String[]{"bottom", "top"}, new String[]{L.t("En bas"), L.t("En haut")},
                prefs.getBoolean("hub_tabs_bottom", true) ? "bottom" : "top",
                v -> { prefs.edit().putBoolean("hub_tabs_bottom", v.equals("bottom")).apply(); saved(); }));
        hub.addView(choice(L.t("Glisser loin à droite"), new String[]{"dismiss", "later"}, new String[]{L.t("Ignorer"), L.t("Plus tard")},
                prefs.getString("hub_swipe", "dismiss"), v -> { prefs.edit().putString("hub_swipe", v).apply(); saved(); })); // a short swipe does the other
        hub.addView(choice(L.t("Tâches dans Aujourd'hui"), new String[]{"all", "due"}, new String[]{L.t("Toutes"), L.t("Du jour")},
                prefs.getBoolean("day_all_tasks", true) ? "all" : "due",
                v -> { prefs.edit().putBoolean("day_all_tasks", v.equals("all")).apply(); saved(); }));
        section(L.t("Notifications"));
        LinearLayout notifs = panel();
        picture(notifs, Scene.DIGEST, 170);
        notifs.addView(toggle(L.t("Résumé programmé"), L.t("les notifications des applis arrivent ensemble, les messages et les appels tout de suite"),
                Digest.on(prefs), v -> { prefs.edit().putBoolean(Digest.ON, v).apply(); Badges.recount(); saved(); }));
        if (Digest.on(prefs)) notifs.addView(choice(L.t("Heures du résumé"), Digest.CHOICES, new String[]{"18 h", "12 · 18 h", "8 · 12 · 18 h"},
                prefs.getString(Digest.HOURS, "12,18"), v -> { prefs.edit().putString(Digest.HOURS, v).apply(); Badges.recount(); saved(); }));
        if (Digest.on(prefs)) notifs.addView(row(L.t("Applis du résumé"), L.t("les autres arrivent tout de suite, les agendas par défaut"),
                L.t("Choisir"), v -> home.digestApps()));
        if (Digest.on(prefs)) notifs.addView(choice(L.t("En attente, dans le hub"), new String[]{"peek", "count", "none"},
                new String[]{L.t("Aperçu"), L.t("Nombre"), L.t("Rien")},
                prefs.getString(Digest.SHOW, "peek"), v -> { prefs.edit().putString(Digest.SHOW, v).apply(); saved(); }));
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
        tools.addView(toggle(L.t("Panneau d'outils"), L.t("en glissant depuis le haut, sinon le volet d'Android"),
                prefs.getBoolean("tools_panel", true), v -> {
                    prefs.edit().putBoolean("tools_panel", v).apply();
                    IslandService s = IslandService.self;
                    if (s != null) s.panel(v);
                    saved();
                }));
        tools.addView(toggle(L.t("Barre de son"), L.t("celle de Tessel aux touches du volume, sinon celle d'Android"),
                prefs.getBoolean("volume_hud", true), v -> { prefs.edit().putBoolean("volume_hud", v).apply(); saved(); }));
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
        picture(read, Scene.PRIVACY, 150);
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
