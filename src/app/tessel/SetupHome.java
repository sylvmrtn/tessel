package app.tessel;

import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The settings' home page: a live preview whose zones (the top, the cards, the buttons) open their own settings in a
 * sheet, the activity card's switch under it. See SetupBase.
 */
abstract class SetupHome extends SetupButtons {
    SetupHome(Home h) { super(h); }

    /** Activities the card can show: key, name, what it offers. */
    static final String[][] ACTS = {{"act_call", "Appel en cours", "raccrocher d'un geste"},
            {"act_alarm", "Alarme", "répéter ou arrêter sous le pouce"},
            {"act_timer", "Minuteur", "pause et une minute de plus"}, {"act_nav", "Navigation", "la prochaine manœuvre"},
            {"act_tv", "Série en cours", "le check-in de Trakt, sa fin et sa progression"},
            {"act_rec", "Enregistrement audio", "pause et arrêt"}, {"act_watch", "Chronomètre", "tour, pause et remise à zéro"},
            {"act_msg", "Messages", "lire et répondre sans ouvrir l'appli"}, {"act_music", "Musique", "lecture et morceau suivant"}};

    /** The cards the home can show, in its own order, with the pref that hides each and, where the name is not enough, what
     *  it shows: all shown by default. (The top of the home and the buttons have their own sections.) */
    static final String[][] PARTS = {
            {"show_event", "Agenda du jour", "le prochain événement", "calendar"},
            {"show_alarm", "Prochaine alarme", "seulement si une alarme est réglée", "alarm"},
            {"show_calls", "Appels manqués", "seulement s'il y en a", "phone"},
            {"show_tasks", "Tâches", "la prochaine tâche", "list"},
            {"show_notes", "Notes", "la dernière note", "note"},
            {Limits.REPORT, "Temps d'écran", "le temps du jour, comparé à hier à la même heure", "clock"},
            {"show_recap", "Bilan du soir", "dès 20 h, les tâches faites et le temps d'écran du jour", "moon"},
    };

    /** The home's own card, small, at the top of its switches: each one shows there at once, without a trip home. */
    Today live;

    /** Its zones open their settings (a touch lights the zone under the finger first). */
    View homePreview() {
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
            private Object[] at; // the zone under the finger, lit until it lifts or moves away
            private final android.graphics.RectF lit = new android.graphics.RectF();
            private final android.graphics.Paint ring = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private float downX, downY;
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                float s = live.getScaleX();
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = e.getX(); downY = e.getY();
                        at = live.zone(e.getX() / s, e.getY() / s);
                        android.graphics.Rect r = (android.graphics.Rect) at[1];
                        lit.set(r.left * s, r.top * s, r.right * s, r.bottom * s);
                        lit.inset(-px(3), -px(3));
                        invalidate();
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (at != null && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) { at = null; invalidate(); } // a scroll, not a touch
                        return at != null;
                    case android.view.MotionEvent.ACTION_UP:
                        if (at != null) {
                            Object[] z = at;
                            at = null;
                            invalidate();
                            Ui.buzz(this, android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                            openZone((String) z[0], (int) z[2]);
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        at = null;
                        invalidate();
                        return true;
                }
                return false;
            }
            @Override public void draw(android.graphics.Canvas c) {
                super.draw(c);
                if (at == null) return;
                ring.setStyle(android.graphics.Paint.Style.FILL);
                ring.setColor((Tile.ACCENT & 0x00FFFFFF) | 0x1F000000);
                c.drawRoundRect(lit, px(12), px(12), ring);
                ring.setStyle(android.graphics.Paint.Style.STROKE);
                ring.setStrokeWidth(px(2));
                ring.setColor(Tile.ACCENT);
                c.drawRoundRect(lit, px(12), px(12), ring);
            }
        };
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.bg);
        g.setCornerRadius(px(18));
        g.setStroke(Math.max(1, px(1)), Tile.line);
        frame.setBackground(g);
        frame.setClipToOutline(true);
        frame.setContentDescription(L.t("Aperçu de l'accueil")); // its zones have their buttons under it, for TalkBack
        frame.addView(live);
        live.refresh();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        frame.setLayoutParams(lp);
        return frame;
    }

    /** The sheet a zone of the preview opened, its rows, and which zone: rebuilt with the page, so it follows each change. */
    Dialog zoneSheet;
    LinearLayout zoneBody;
    String zoneOpen;

    /** The preview leads: a zone touched (or its button under it) opens its own settings in a sheet, the preview changing
     *  behind it. The activity card, not in the preview, follows. */
    void homeTab() {
        box.addView(homePreview());
        LinearLayout zones = new LinearLayout(home);
        zones.setPadding(px(6), px(10), px(6), 0);
        String[][] parts = {{"top", L.t("En haut"), "sun"}, {"cards", L.t("Cartes"), "checklist"}, {"buttons", L.t("Boutons"), "app-open"}};
        for (String[] z : parts) {
            LinearLayout c = new LinearLayout(home);
            c.setGravity(Gravity.CENTER);
            c.setMinimumHeight(px(52));
            c.setBackground(Tile.outline(px(14), 0));
            Today.Icon ic = new Today.Icon(home, z[2], false);
            ic.tint = Tile.ACCENT;
            ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            c.addView(ic, new LinearLayout.LayoutParams(px(20), px(20)));
            TextView t = text(z[1], 14, Tile.ink);
            t.setPadding(px(8), 0, 0, 0);
            t.setMaxLines(1);
            c.addView(t);
            c.setContentDescription(z[1] + L.t(", modifier"));
            c.setOnClickListener(v -> openZone(z[0], -1));
            Ui.pressFade(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(px(4), 0, px(4), 0);
            zones.addView(c, lp);
        }
        box.addView(zones);
        TextView hint = text(L.t("Touche une zone de l'aperçu pour la modifier"), 13, Tile.dim);
        hint.setPadding(px(16), px(10), px(16), 0);
        box.addView(hint);
        activitiesSection();
        if (zoneSheet != null && zoneSheet.isShowing()) { zoneBody.removeAllViews(); zoneRows(zoneOpen, zoneBody); }
    }

    void zoneRows(String zone, LinearLayout p) {
        switch (zone) {
            case "top": topRows(p); break;
            case "cards": cardRows(p); break;
            default: quickInto(p);
        }
    }

    /** A zone's settings in a sheet over the page, the preview still seen above it; a button goes straight to its own. */
    void openZone(String zone, int slot) {
        if ("button".equals(zone)) { editButton(slot); return; }
        zoneOpen = zone;
        zoneBody = new LinearLayout(home);
        zoneBody.setOrientation(LinearLayout.VERTICAL);
        zoneRows(zone, zoneBody);
        ScrollView sv = new ScrollView(home); // a long zone scrolls inside the sheet
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(zoneBody);
        String title = "top".equals(zone) ? L.t("En haut") : "cards".equals(zone) ? L.t("Cartes") : L.t("Boutons de l'accueil");
        zoneSheet = new Sheet(home).setTitle(title).setView(sv).create();
        LinearLayout.LayoutParams in = (LinearLayout.LayoutParams) sv.getLayoutParams(); // the rows' own inset: their text on the title's line
        in.leftMargin = in.rightMargin = -px(16);
        ((android.view.ViewGroup) sv.getParent()).setClipToPadding(false); // or the sheet's padding would cut the grids' edges
        zoneSheet.getWindow().setDimAmount(0.3f); // the preview behind stays readable: it shows each change
        zoneSheet.setOnDismissListener(d -> { zoneSheet = null; zoneOpen = null; });
        zoneSheet.show();
    }

    void topRows(LinearLayout top) {
        boolean greets = on(prefs, Today.GREET);
        top.addView(toggle(L.t("Salutation"), L.t("au-dessus de la date, le bonjour et les notifications en attente"), greets,
                v -> { prefs.edit().putBoolean(Today.GREET, v).apply(); saved(); }));
        String who = prefs.getString("greet_name", "");
        if (greets) top.addView(row(L.t("Prénom"), who.isEmpty() ? L.t("pour dire bonjour") : L.t("« Bonjour, ") + who + L.t(" »"),
                who.isEmpty() ? L.t("Ajouter") : L.t("Modifier"), v -> greetName()));
        top.addView(choice(L.t("À côté de la date"), new String[]{"none", "weather", "battery"}, new String[]{L.t("Rien"), L.t("Météo"), L.t("Batterie")},
                prefs.getString("date_side", "none"), v -> { prefs.edit().putString("date_side", v).apply(); saved(); }));
        top.addView(toggle(L.t("Météo"), null, on(prefs, "show_weather"), v -> { prefs.edit().putBoolean("show_weather", v).apply(); saved(); }));
        // The city, right under the weather it sets (the card, or beside the date).
        if (on(prefs, "show_weather") || "weather".equals(prefs.getString("date_side", "none"))) weatherRows(top);
        top.addView(toggle(L.t("Avancée de la journée"), L.t("24 marques, de minuit à minuit"), on(prefs, "show_dots"),
                v -> { prefs.edit().putBoolean("show_dots", v).apply(); saved(); }));
    }

    void cardRows(LinearLayout parts) {
        parts.addView(choice(L.t("Disposition"), new String[]{"auto", "two", "three", "masonry"},
                new String[]{L.t("Auto"), L.t("Par 2"), L.t("Par 3"), L.t("Mosaïque")},
                prefs.getString(Today.LOOK, "auto"), v -> { prefs.edit().putString(Today.LOOK, v).apply(); saved(); }));
        java.util.List<String[]> cards = new java.util.ArrayList<>();
        for (String[] p : PARTS) {
            cards.add(new String[]{p[0], L.t(p[1]), L.t(p[2]), p[3]});
            if (p[0].equals("show_notes") && Home.mine("part", home) instanceof String[] own) // the owner's build's own card, after the notes
                cards.add(new String[]{own[0], own[1], own[2], Home.mine("card", home) instanceof Object[] c ? (String) c[1] : "tessel"});
            if (p[0].equals("show_notes") && Body.on(prefs)) // the steps' card, with the others (only once Santé is on)
                cards.add(new String[]{Body.CARD, L.t("Pas"), L.t("les pas du jour et l'objectif"), "steps"});
        }
        cardGrid(parts, cards);
    }

    void activitiesSection() {
        section(L.t("Activités"));
        LinearLayout acts = panel();
        boolean on = on(prefs, "show_activities");
        acts.addView(toggle(L.t("Carte d'activités"), L.t("au-dessus de la barre, glisse pour passer d'une activité à l'autre"), on,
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

    /** The cards as a grid, three to a row, as the buttons' grid: a touch shows or hides one (hidden, it fades under
     *  an eye); what a card shows is in its spoken description. */
    void cardGrid(LinearLayout p, java.util.List<String[]> cards) {
        LinearLayout grid = new LinearLayout(home);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(px(10), px(2), px(10), 0);
        LinearLayout line = null;
        for (int k = 0; k < cards.size(); k++) {
            String[] c = cards.get(k);
            if (k % 3 == 0) { line = new LinearLayout(home); grid.addView(line); }
            boolean shown = on(prefs, c[0]);
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setMinimumHeight(px(76));
            cell.setPadding(px(4), px(10), px(4), px(10));
            cell.setBackground(Tile.outline(px(14), 0));
            Today.Icon ic = new Today.Icon(home, shown ? c[3] : "eye-off", false);
            ic.tint = shown ? Tile.ACCENT : 0;
            cell.addView(ic, new LinearLayout.LayoutParams(px(22), px(22)));
            TextView t = text(c[1], 12, shown ? Tile.ink : Tile.dim);
            t.setMaxLines(2);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, px(6), 0, 0);
            cell.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            if (!shown) cell.setAlpha(0.45f);
            cell.setContentDescription(c[1] + ", " + c[2]);
            cell.setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.Switch.class.getName());
                    info.setCheckable(true);
                    info.setChecked(shown);
                }
            });
            cell.setOnClickListener(v -> {
                Ui.buzz(v, shown ? android.view.HapticFeedbackConstants.TOGGLE_OFF : android.view.HapticFeedbackConstants.TOGGLE_ON);
                prefs.edit().putBoolean(c[0], !shown).apply();
                saved();
            });
            Ui.pressFade(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(px(4), px(4), px(4), px(4));
            line.addView(cell, lp);
        }
        for (int k = cards.size() % 3; k > 0 && k < 3; k++) { // the last row keeps the grid's widths (and, all matching, its height)
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
            gap.setMargins(px(4), px(4), px(4), px(4));
            line.addView(new View(home), gap);
        }
        p.addView(grid);
        TextView hint = text(L.t("Touche une carte pour l'afficher ou la masquer"), 13, Tile.dim);
        hint.setPadding(px(16), px(6), px(16), px(10));
        p.addView(hint);
    }

    void weatherRows(LinearLayout p) {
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
}
