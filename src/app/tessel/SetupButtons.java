package app.tessel;

import android.app.Dialog;
import android.content.ClipData;
import android.view.DragEvent;
import android.widget.FrameLayout;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The settings' home buttons: what each button of the home screen does. See SetupBase.
 */
abstract class SetupButtons extends SetupScreenTime {
    SetupButtons(Home h) { super(h); }

    /** The quick actions Tessel itself offers; any app can take a slot too. */
    static final String[][] ACTIONS = {
            {"note", "Note"}, {"calendar", "Événement"}, {"timer", "Minuteur"}, {"list", "Tâche"},
            {"phone", "Appel"}, {"message", "Message"}, {"camera", "Photo"}, {"music", "Musique"},
            {"maps", "Maps"}, {"mic", "Mémo"}, {"hub", "Hub"}, {"settings", "Réglages"},
            {"mail", "Mail"}, {"pass", "Pass"}, {"drive", "Drive"}, {"files", "Fichiers"},
    };

    /** A button hidden from the home: it keeps its action and icon, to come back as it was. */
    static boolean hidden(SharedPreferences p, int i) {
        return p.getBoolean("quick_hidden_" + i, false) || HIDDEN.equals(p.getString("quick_" + i, null));
    }

    /** Icons a home button may wear, in families: talk, media, organise, places, things. */
    static final String[] ICON_CHOICES = {
            "phone", "message", "mail", "people", "bell", "camera", "photos", "video", "music", "mic",
            "note", "list", "calendar", "clock", "alarm", "timer", "maps", "pin", "globe", "search",
            "cloud", "folder", "book", "bag", "cart", "wallet", "briefcase", "pass", "bulb", "settings",
            "calc", "sun", "moon", "torch", "home", "hub", "ai",
    };

    static String actionLabel(String key) {
        for (String[] a : ACTIONS) if (a[0].equals(key)) return L.t(a[1]);
        return key;
    }

    // ---------- Home buttons ----------

    /** The home buttons as they look on the home screen; a tap opens that button's sheet. */
    /** The buttons' switches and grid, in {@code quick}: a panel of the page, or the preview's sheet. */
    void quickInto(LinearLayout quick) {
        quick.setPadding(px(10), px(4), px(10), px(6));
        boolean shown = on(prefs, "show_quick");
        View sw = toggle(L.t("Afficher les boutons"), null, shown, v -> { prefs.edit().putBoolean("show_quick", v).apply(); saved(); });
        sw.setPadding(px(6), sw.getPaddingTop(), px(6), sw.getPaddingBottom());
        quick.addView(sw);
        if (!shown) return;
        View names = toggle(L.t("Nom des boutons"), L.t("sans eux, des boutons plus bas, plus de place pour les activités"), on(prefs, "quick_names"),
                v -> { prefs.edit().putBoolean("quick_names", v).apply(); saved(); });
        names.setPadding(px(6), names.getPaddingTop(), px(6), names.getPaddingBottom());
        quick.addView(names);
        for (int r = 0; r < Today.QUICK.length / 4; r++) {
            LinearLayout line = new LinearLayout(home);
            for (int c = 0; c < 4; c++) {
                int k = r * 4 + c;
                String[] q = Today.slot(home, prefs, k);
                boolean hid = hidden(prefs, k);
                LinearLayout cell = new LinearLayout(home);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setBackground(Tile.outline(px(14), 0));
                Today.Icon ic = new Today.Icon(home, hid ? "eye-off" : q[1], false);
                ic.tint = hid ? 0 : Today.tint(prefs, k);
                cell.addView(ic, new LinearLayout.LayoutParams(px(22), px(22)));
                TextView t = text(q[2], 11.5f, hid ? Tile.dim : Tile.ink);
                t.setMaxLines(1); // shrinks to fit, as on the home
                t.setGravity(Gravity.CENTER);
                t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP);
                t.setPadding(px(4), px(6), px(4), 0);
                cell.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                if (hid) cell.setAlpha(0.45f);
                cell.setOnClickListener(v -> editButton(k));
                // Long press lifts the button; dropped on another, it takes that place and the others shift along.
                Ui.longClick(cell, v -> {
                    v.startDragAndDrop(ClipData.newPlainText("slot", String.valueOf(k)), new View.DragShadowBuilder(v), k, 0);
                    v.setAlpha(0.25f);
                    return true;
                });
                Ui.hold(cell, false);
                cell.setOnDragListener((v, e) -> {
                    GradientDrawable bg = (GradientDrawable) v.getBackground();
                    switch (e.getAction()) {
                        case DragEvent.ACTION_DRAG_STARTED: return true;
                        case DragEvent.ACTION_DRAG_ENTERED:
                            if ((int) e.getLocalState() != k) bg.setStroke(px(2), Tile.ACCENT);
                            return true;
                        case DragEvent.ACTION_DRAG_EXITED:
                            bg.setStroke(Math.max(1, Math.round(dp)), Tile.line);
                            return true;
                        case DragEvent.ACTION_DROP:
                            moveButton((int) e.getLocalState(), k);
                            return true;
                        case DragEvent.ACTION_DRAG_ENDED:
                            if (!e.getResult()) saved(); // dropped nowhere: put it back as it was
                            return true;
                    }
                    return false;
                });
                cell.setContentDescription(q[2] + (hid ? L.t(", masqué") : "") + L.t(", modifier, appui long pour déplacer"));
                cell.setMinimumHeight(px(72)); // grows with a larger font instead of cutting the name
                cell.setPadding(0, px(10), 0, px(10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                lp.setMargins(px(3), 0, px(3), px(6));
                line.addView(cell, lp);
            }
            quick.addView(line);
        }
        TextView hint = text(L.t("Touche pour modifier, maintiens pour déplacer"), 13, Tile.dim);
        hint.setPadding(px(6), px(4), px(6), px(8));
        quick.addView(hint);
        boolean custom = false;
        for (int i = 0; i < Today.QUICK.length; i++) custom |= custom(i);
        if (custom) {
            View again = row(L.t("Tous les boutons d'origine"), null, L.t("Rétablir"), v -> {
                SharedPreferences.Editor e = prefs.edit();
                for (int i = 0; i < Today.QUICK.length; i++) reset(e, i);
                e.apply();
                saved();
            });
            again.setPadding(px(6), again.getPaddingTop(), px(6), again.getPaddingBottom()); // the panel already insets 10: on the hint's line
            quick.addView(again);
        }
    }

    /** Moves button from to place to; the ones between shift by one. Every place gets its values written out. */
    private void moveButton(int from, int to) {
        if (from == to) { saved(); return; }
        int n = Today.QUICK.length;
        java.util.List<String[]> b = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) b.add(new String[]{slot(prefs, i), prefs.getString("quick_icon_" + i, null), String.valueOf(hidden(prefs, i)),
                prefs.getString("quick_label_" + i, null), String.valueOf(prefs.getInt("quick_color_" + i, 0))});
        b.add(to, b.remove(from));
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < n; i++) {
            String[] v = b.get(i);
            e.putString("quick_" + i, v[0]).putBoolean("quick_hidden_" + i, Boolean.parseBoolean(v[2]));
            if (v[1] != null) e.putString("quick_icon_" + i, v[1]); else e.remove("quick_icon_" + i);
            if (v[3] != null) e.putString("quick_label_" + i, v[3]); else e.remove("quick_label_" + i);
            int col = Integer.parseInt(v[4]);
            if (col != 0) e.putInt("quick_color_" + i, col); else e.remove("quick_color_" + i);
        }
        e.apply();
        saved();
    }

    private boolean custom(int i) {
        return !slot(prefs, i).equals(Today.QUICK[i][0]) || prefs.contains("quick_icon_" + i) || prefs.contains("quick_label_" + i) || prefs.contains("quick_color_" + i) || hidden(prefs, i);
    }

    private static void reset(SharedPreferences.Editor e, int i) {
        e.remove("quick_" + i).remove("quick_icon_" + i).remove("quick_hidden_" + i).remove("quick_label_" + i).remove("quick_color_" + i);
    }

    /** One button's sheet: what it opens, its icon, hide or show it, and back to how it came. */
    void editButton(int k) {
        String[] q = Today.slot(home, prefs, k);
        boolean hid = hidden(prefs, k);
        java.util.List<String> names = new java.util.ArrayList<>(), icons = new java.util.ArrayList<>();
        java.util.List<Runnable> runs = new java.util.ArrayList<>();
        names.add(L.t("Ce qu'il ouvre")); icons.add("app-open"); runs.add(() -> pickAction(k));
        names.add(L.t("Son icône")); icons.add(q[1]); runs.add(() -> pickIcon(k));
        names.add(L.t("Son nom")); icons.add("pencil"); runs.add(() -> rename(k));
        if (Plus.has(home)) { names.add(L.t("Sa couleur")); icons.add("contrast"); runs.add(() -> pickColor(k)); }
        names.add(hid ? L.t("Afficher sur l'accueil") : L.t("Masquer de l'accueil")); icons.add(hid ? "check" : "eye-off");
        runs.add(() -> { prefs.edit().putBoolean("quick_hidden_" + k, !hid).remove(HIDDEN.equals(prefs.getString("quick_" + k, null)) ? "quick_" + k : "-").apply(); saved(); });
        if (custom(k)) {
            names.add(L.t("Bouton d'origine (") + actionLabel(Today.QUICK[k][0]) + ")"); icons.add("rotate");
            runs.add(() -> { SharedPreferences.Editor e = prefs.edit(); reset(e, k); e.apply(); saved(); });
        }
        home.dialog().setTitle(q[2]).setMessage(hid ? L.t("Masqué de l'accueil") : L.t("Bouton ") + (k + 1) + L.t(" sur l'accueil"))
                .setIcons(icons.toArray(new String[0]))
                .setItems(names.toArray(new String[0]), (d, i) -> runs.get(i).run())
                .setNegativeButton(L.t("Fermer"), null).show();
    }

    /** Tessel's actions with their icons, then any app. Changing the action gives back its own icon. */
    private void pickAction(int k) {
        String[] names = new String[ACTIONS.length + 1], icons = new String[ACTIONS.length + 1];
        for (int i = 0; i < ACTIONS.length; i++) { names[i] = L.t(ACTIONS[i][1]); icons[i] = ACTIONS[i][0]; }
        names[ACTIONS.length] = L.t("Une appli");
        icons[ACTIONS.length] = "folder";
        home.dialog().setTitle(L.t("Ce que le bouton ouvre")).setIcons(icons).setItems(names, (d, i) -> {
            if (i == ACTIONS.length) { pickApp(k); return; }
            setAction(k, ACTIONS[i][0]);
        }).setNegativeButton(L.t("Annuler"), null).show();
    }

    private void pickApp(int k) {
        java.util.List<Home.App> apps = home.appsList();
        String[] names = new String[apps.size()], icons = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            icons[i] = apps.get(i).line() != null ? apps.get(i).line() : "folder";
        }
        home.dialog().setTitle(L.t("Choisir une appli")).setIcons(icons).setItems(names,
                (d, i) -> setAction(k, "app:" + apps.get(i).cn.flattenToString())).setNegativeButton(L.t("Annuler"), null).show();
    }

    private void setAction(int k, String v) {
        prefs.edit().putString("quick_" + k, v).remove("quick_icon_" + k).remove("quick_label_" + k).apply();
        saved();
    }

    /** A name of one's own for the button; empty or "D'origine" gives back the action's or app's own. */
    private void rename(int k) {
        Sheet.ask(home, L.t("Nom du bouton"), L.t("Nom du bouton"), prefs.getString("quick_label_" + k, Today.slot(home, prefs, k)[2]), 20, L.t("OK"), v -> {
            SharedPreferences.Editor e = prefs.edit();
            if (v.isEmpty()) e.remove("quick_label_" + k); else e.putString("quick_label_" + k, v);
            e.apply();
            saved();
        }, L.t("D'origine"), () -> { prefs.edit().remove("quick_label_" + k).apply(); saved(); });
    }

    /** A grid of Tessel's line icons, the current one ringed in the accent; "D'origine" gives back the action's own. */
    private void pickIcon(int k) {
        String now = Today.slot(home, prefs, k)[1];
        Dialog[] d = new Dialog[1];
        LinearLayout grid = new LinearLayout(home);
        grid.setOrientation(LinearLayout.VERTICAL);
        int cols = 6;
        for (int r = 0; r * cols < ICON_CHOICES.length; r++) {
            LinearLayout line = new LinearLayout(home);
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(52), 1);
                lp.setMargins(px(3), px(3), px(3), px(3));
                if (i >= ICON_CHOICES.length) { line.addView(new View(home), lp); continue; }
                String name = ICON_CHOICES[i];
                FrameLayout cell = new FrameLayout(home);
                GradientDrawable bg = Tile.outline(px(14), 0);
                if (name.equals(now)) bg.setStroke(px(2), Tile.ACCENT);
                cell.setBackground(bg);
                Today.Icon ic = new Today.Icon(home, name, false);
                cell.addView(ic, new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER));
                cell.setContentDescription(name);
                cell.setOnClickListener(v -> {
                    prefs.edit().putString("quick_icon_" + k, name).apply();
                    d[0].dismiss();
                    saved();
                });
                line.addView(cell, lp);
            }
            grid.addView(line);
        }
        d[0] = home.dialog().setTitle(L.t("Icône du bouton")).setView(grid)
                .setNeutralButton(L.t("D'origine"), (x, w) -> { prefs.edit().remove("quick_icon_" + k).apply(); saved(); })
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /** The icon's colour for button k: the accents as dots, the chosen one ringed; "D'origine" back to the ink. */
    private void pickColor(int k) {
        int now = prefs.getInt("quick_color_" + k, 0);
        Dialog[] d = new Dialog[1];
        LinearLayout dots = new LinearLayout(home);
        dots.setPadding(px(4), px(8), px(4), px(8));
        for (int at = 0; at < ACCENTS.length; at++) {
            int c = ACCENTS[at];
            View dot = new View(home);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            if (c == now) g.setStroke(px(3), Tile.ink);
            dot.setBackground(g);
            dot.setContentDescription(L.t(ACCENT_NAMES[at]));
            dot.setStateDescription(c == now ? L.t("choisie") : null);
            dot.setOnClickListener(v -> { prefs.edit().putInt("quick_color_" + k, c).apply(); d[0].dismiss(); saved(); });
            FrameLayout cell = new FrameLayout(home);
            cell.addView(dot, new FrameLayout.LayoutParams(px(32), px(32), Gravity.CENTER));
            dots.addView(cell, new LinearLayout.LayoutParams(0, px(48), 1));
        }
        d[0] = home.dialog().setTitle(L.t("Couleur de l'icône")).setView(dots)
                .setNeutralButton(L.t("D'origine"), (x, w) -> { prefs.edit().remove("quick_color_" + k).apply(); saved(); })
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /** The first name the home greets; empty or "Retirer" takes the greeting away. */
    void greetName() {
        Sheet.ask(home, L.t("Salutation"), L.t("Ton prénom"), prefs.getString("greet_name", ""), 24, L.t("OK"),
                v -> { prefs.edit().putString("greet_name", v).apply(); saved(); },
                "Retirer", () -> { prefs.edit().remove("greet_name").apply(); saved(); })
                .setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME
                        | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    }

    /** Asks a city's name, then offers the matching places. */
    void pickCity() {
        if (!Weather.online(home)) {
            home.toast(L.t("Pas d'accès à Internet, à autoriser dans Autorisations › Réseau"));
            home.start(Weather.networkSettings(home), null);
            return;
        }
        Sheet.ask(home, L.t("Ville de la météo"), L.t("Paris, Lyon, Bruxelles"), "", 60, L.t("Chercher"), q -> {
                    if (q.isEmpty()) return;
                    new Thread(() -> {
                        java.util.List<String[]> found;
                        try { found = Weather.search(q); } catch (Exception e) { found = null; }
                        boolean blocked = Weather.offline;
                        java.util.List<String[]> list = found;
                        post(() -> {
                            if (list == null) {
                                home.toast(blocked ? L.t("Pas d'accès à Internet, à autoriser dans Autorisations › Réseau") : L.t("Recherche impossible"));
                                if (blocked) home.start(Weather.networkSettings(home), null);
                                return;
                            }
                            if (list.isEmpty()) { home.toast(L.t("Aucune ville « ") + q + L.t(" »")); return; }
                            String[] labels = new String[list.size()];
                            for (int k = 0; k < labels.length; k++) labels[k] = list.get(k)[0];
                            home.dialog().setTitle(L.t("Quelle ville ?")).setItems(labels, (d2, k) -> {
                                String[] c = list.get(k);
                                Weather.setCity(home, c[0], Double.parseDouble(c[1]), Double.parseDouble(c[2]));
                                apply();
                            }).setNegativeButton(L.t("Annuler"), null).show();
                        });
                    }).start();
                }, null, null);
    }

    private String appLabel(String slot) {
        Home.App a = home.appFor(slot);
        return a != null ? a.label : L.t("appli absente");
    }
}
