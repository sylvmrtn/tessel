package app.tessel;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.graphics.Canvas;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The home screen's menus and pages: Tessel's settings, the app menus, the wallpapers and the welcome. See HomeBase.
 */
public abstract class HomeSettings extends HomeSearch {
    /** The settings page was open when a change rebuilt the home: it opens again, in place. */
    static boolean reopenSetup;
    /** SettingsWindow was used: the home rebuilds when it comes back, and plays the welcome if asked there. */
    static boolean stale, welcomeNext;
    static final String DUO = "com.sylvmrtn.duocalendar";

    // ---------- Menus ----------

    // ---------- Settings ----------

    /** The settings' list of categories (the hub's gear, a home button). */
    @Override public void openSettings() { Setup.tab = ""; openSetup(true); }

    /** Tessel's settings page, over everything, on Setup.tab. */
    void openSetup(boolean animate) {
        if (!(this instanceof SettingsWindow)) { // in their own window, among the open apps
            hideList();
            startActivity(new Intent(this, SettingsWindow.class));
            return;
        }
        if (setup == null) {
            hideList();
            hideHub();
            setup = new Setup((Home) this);
            showPage(animate);
        }
        if (SetupBase.button >= 0 && setup instanceof Setup s) { int k = SetupBase.button; SetupBase.button = -1; s.post(() -> s.editButton(k)); }
    }

    /** Tasks and notes, on the given tab. */
    public void openNotebook(String tab) {
        if (setup != null) return;
        hideList();
        hideHub();
        setup = new Notebook((Home) this, tab);
        showPage(true);
    }

    @Override void newNote(String title) {
        openNotebook(Notebook.NOTES);
        if (setup instanceof Notebook) ((Notebook) setup).edit(null, title);
    }

    /** Leaving the bar takes its "✓ Tâche ajoutée" along: it belongs to the bar. */
    @Override void hideList(float velocity) {
        if (undoBar != null) { root.removeView(undoBar); undoBar = null; }
        super.hideList(velocity);
    }

    /** A note or task straight in its editor, over its list (from the hub's card). */
    public void openEntry(boolean note, String raw) {
        openNotebook(note ? Notebook.NOTES : Notebook.TASKS);
        if (setup instanceof Notebook) ((Notebook) setup).edit(raw);
    }

    private void showPage(boolean animate) {
        setup.setPadding(px(12), insetTop + px(12), px(12), insetBottom + px(12));
        root.addView(setup);
        if (animate) {
            setup.setAlpha(0);
            setup.setTranslationY(px(24));
            setup.animate().alpha(1).translationY(0).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
        }
    }

    /** Réglages › À propos › Présentation: the welcome again, over the home, the settings closed under it. */
    void replayWelcome() {
        if (setup != null) closeSetup();
        welcome = new Welcome((Home) this, () -> { welcome = null; refreshLive(); });
        root.addView(welcome, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    void closeSetup() {
        View s = setup;
        setup = null;
        s.animate().alpha(0).translationX(edgeAway ? s.getWidth() : 0).translationY(edgeAway ? 0 : px(24)).setDuration(Ui.T_CLOSE).setInterpolator(Ui.SPRING)
                .withEndAction(() -> root.removeView(s)).start();
    }

    /** A setting changed: everything is rebuilt in it, the settings page reopened where it was. */
    /** A home button changed in Réglages: only the home needs redrawing (no recreate, Réglages keeps its place). */
    /** packageFor's answers: each asks Android (a call to another process), and the buttons ask each minute. Emptied when
     *  an app comes or goes (packages) and at each settings change (quickChanged). */
    final java.util.Map<String, String> pkgFor = new java.util.HashMap<>();

    void quickChanged() { today.quickSig = null; pkgFor.clear(); redraw(); } // a setting the buttons' signature may not read (accent, font)

    void settingsChanged() {
        reopenSetup = true;
        recreate();
    }

    /** A plain black wallpaper on the home and lock screens. */
    void blackWallpaper() {
        new Thread(() -> {
            try {
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
                b.eraseColor(0xFF000000);
                android.app.WallpaperManager.getInstance(this).setBitmap(b, null, true,
                        android.app.WallpaperManager.FLAG_SYSTEM | android.app.WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("black_wallpaper", true).apply();
            } catch (Exception e) {
                android.util.Log.w("Tessel", "wallpaper", e);
            }
        }).start();
    }

    /** The lock screen alone: black, GrapheneOS's mark (its published shape) in the middle. */
    void logoLockWallpaper() {
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        new Thread(() -> {
            try {
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(m.widthPixels, m.heightPixels, android.graphics.Bitmap.Config.ARGB_8888);
                b.eraseColor(0xFF000000);
                android.graphics.Canvas c = new android.graphics.Canvas(b);
                android.graphics.drawable.Drawable mark = AppIcon.grapheneLogo(this);
                mark.setTint(0xFFEEEEEE);
                int size = Math.round(Math.min(m.widthPixels, m.heightPixels) * 0.42f), x = (m.widthPixels - size) / 2, y = (m.heightPixels - size) / 2;
                mark.setBounds(x, y, x + size, y + size); // the same size as the animated one (LockPaper)
                mark.draw(c);
                android.app.WallpaperManager.getInstance(this).setBitmap(b, null, true, android.app.WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("lock_logo", true).apply();
            } catch (Exception e) {
                android.util.Log.w("Tessel", "lock wallpaper", e);
            }
        }).start();
    }

    void hubApps() { hubSettings(); }

    void askShizuku() {
        if (!Shell.ask()) {
            toast(L.t("Lance Shizuku, puis réessaie"));
            Intent sh = pm.getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (sh != null) start(sh, null);
        }
    }

    List<App> appsList() { return apps; }

    /** The app a quick-action slot ("app:" and its component) names, or null when it is gone. */
    App appFor(String slot) {
        ComponentName cn = ComponentName.unflattenFromString(slot.substring(4));
        for (App a : apps) if (a.cn.equals(cn)) return a;
        return null;
    }

    void appMenu(App a, View row) {
        // Tessel's own actions in one row of tiles under the name; the app's shortcuts (long names) as lines beneath.
        List<android.content.pm.ShortcutInfo> cuts = shortcuts(a);
        android.content.pm.LauncherApps la = getSystemService(android.content.pm.LauncherApps.class);
        int n = cuts.size();
        String[] items = new String[n];
        android.graphics.drawable.Drawable[] pics = new android.graphics.drawable.Drawable[n];
        String[] icons = new String[n];
        for (int i = 0; i < n; i++) {
            android.content.pm.ShortcutInfo s = cuts.get(i);
            items[i] = String.valueOf(s.getShortLabel());
            icons[i] = "next";
            try { pics[i] = la.getShortcutIconDrawable(s, getResources().getDisplayMetrics().densityDpi); } catch (RuntimeException ignored) { }
        }
        String key = a.cn.flattenToString();
        boolean fav = prefs.getStringSet("fav_apps", new HashSet<>()).contains(key);
        // A fresh icon in Tessel's shape, not a copy of the drawer's: a copy loses it (Android's round mask cut it).
        android.graphics.drawable.Drawable face = null;
        try { face = AppIcon.of(pm, a.pkg(), pm.getActivityIcon(a.cn)); } catch (PackageManager.NameNotFoundException ignored) { }
        Sheet sheet = dialog().setTitle(a.label).setTitlePicture(face)
                .setActions(new String[]{fav ? L.t("En favori") : L.t("Favori"), L.t("Renommer"), L.t("Masquer"), L.t("Infos"), L.t("Désinstaller")},
                        new String[]{"star", "pencil", "eye-off", "info", "trash"},
                        new String[]{fav ? L.t("Retirer des favoris") : L.t("Ajouter aux favoris"), null, L.t("Masquer du tiroir"), L.t("Infos sur l'appli"), null},
                        4, fav ? 0 : -1, (d, i) -> {
            switch (i) {
                case 0: {
                    Set<String> f = new HashSet<>(prefs.getStringSet("fav_apps", new HashSet<>()));
                    if (!fav && f.size() >= favCount()) { toast(favCount() + L.t(" favoris au plus, retire-en un d'abord")); break; }
                    if (fav) f.remove(key); else f.add(key);
                    prefs.edit().putStringSet("fav_apps", f).apply();
                    filter();
                    toast(fav ? L.t("Retirée des favoris") : L.t("Ajoutée aux favoris"));
                    break;
                }
                case 1: renameApp(a); break;
                case 2: {
                    Set<String> h = new HashSet<>(prefs.getStringSet("hidden_apps", new HashSet<>()));
                    h.add(key);
                    prefs.edit().putStringSet("hidden_apps", h).apply();
                    filter();
                    undo(a.label.toLowerCase(L.locale()) + L.t(" masquée"), () -> {
                        Set<String> b = new HashSet<>(prefs.getStringSet("hidden_apps", new HashSet<>()));
                        b.remove(key);
                        prefs.edit().putStringSet("hidden_apps", b).apply();
                        filter();
                    });
                    break;
                }
                case 3: start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.pkg(), null)), null); break;
                default: start(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.pkg(), null)), null); // Android asks to confirm
            }
        });
        if (n > 0) sheet.setIcons(icons).setPictures(pics).setItems(items, (d, i) -> {
            try { la.startShortcut(cuts.get(i), null, null); }
            catch (RuntimeException e) { toast(L.t("Raccourci indisponible")); }
        });
        sheet.show(); // no Annuler: pulling the sheet down, a tap beside it or Back closes it
    }

    /** The app's static and dynamic shortcuts, by rank, at most four; none when Tessel is not the default home. */
    private List<android.content.pm.ShortcutInfo> shortcuts(App a) {
        List<android.content.pm.ShortcutInfo> out = new ArrayList<>();
        try {
            android.content.pm.LauncherApps la = getSystemService(android.content.pm.LauncherApps.class);
            if (!la.hasShortcutHostPermission()) return out;
            android.content.pm.LauncherApps.ShortcutQuery q = new android.content.pm.LauncherApps.ShortcutQuery()
                    .setPackage(a.pkg()).setActivity(a.cn)
                    .setQueryFlags(android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                            | android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC);
            List<android.content.pm.ShortcutInfo> got = la.getShortcuts(q, android.os.Process.myUserHandle());
            if (got != null) for (android.content.pm.ShortcutInfo s : got) if (s.isEnabled()) out.add(s);
        } catch (RuntimeException ignored) { // locked profile, or no longer the default home
        }
        out.sort((x, y) -> x.isDynamic() == y.isDynamic() ? x.getRank() - y.getRank() : x.isDynamic() ? 1 : -1);
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    private View undoBar;

    /** "X masquée · Rétablir" for four seconds, just above the bar, as the hub's dismissed rows. */
    private void undo(String what, Runnable back) { undo(null, what, L.t("Rétablir"), back); }

    /** What the bar just did, ticked, with a way back for four seconds: "✓ Tâche ajoutée · Annuler". */
    void done(String what, Runnable back) { undo("check", what, L.t("Annuler"), back); }

    private void undo(String icon, String what, String action, Runnable back) {
        if (undoBar != null) root.removeView(undoBar);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(px(icon == null ? 18 : 14), 0, px(6), 0);
        line.setBackground(Tile.outline(px(18), Tile.tile));
        if (icon != null) {
            Today.Icon ic = new Today.Icon(this, icon, false);
            ic.tint = Tile.accentInk;
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(20), px(20));
            il.rightMargin = px(10);
            line.addView(ic, il);
        }
        TextView t = new TextView(this);
        t.setText(what);
        t.setTextColor(Tile.ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView b = new TextView(this);
        b.setText(action);
        b.setTextColor(Tile.accentInk);
        b.setTypeface(Ui.face(600));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(48));
        b.setPadding(px(12), 0, px(12), 0);
        line.addView(b);
        View me = line;
        Runnable gone = () -> { if (undoBar == me) { root.removeView(me); undoBar = null; } };
        b.setOnClickListener(v -> { Ui.done(v); back.run(); gone.run(); });
        FrameLayout.LayoutParams barLp = (FrameLayout.LayoutParams) bar.getLayoutParams();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(52), Gravity.BOTTOM);
        lp.setMargins(px(12), 0, px(12), barLp.bottomMargin + px(Bar.HEIGHT_DP + 10));
        root.addView(line, lp);
        undoBar = line;
        line.announceForAccessibility(what + ", " + action + L.t(" pendant 4 secondes."));
        main.postDelayed(gone, 4000);
    }

    /** The apps that open a place (geo:), else every app: the choice for the Maps quick action. */
    private List<App> navApps() {
        Set<String> geo = new HashSet<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")), 0))
            geo.add(r.activityInfo.packageName);
        List<App> out = new ArrayList<>();
        for (App a : apps) if (geo.contains(a.pkg())) out.add(a);
        return out;
    }

    String navLabel() { return label(prefs.getString("nav_app", null)); }

    /** Mail, Pass and Drive: {its pref, the usual app, the picker's title, what the toast says}. */
    private static final java.util.Map<String, String[]> CHOSEN = java.util.Map.of(
            "mail", new String[]{"mail_app", "ch.protonmail.android", "Appli de mail", "Mail ouvre "},
            "pass", new String[]{"pass_app", "proton.android.pass", "Appli de mots de passe", "Pass ouvre "},
            "drive", new String[]{"drive_app", "cloud.drime.app", "Appli de stockage", "Drive ouvre "});
    /** Password managers and cloud drives, offered first when installed (no Android category names them). */
    private static final Set<String> PASS = Set.of("proton.android.pass", "com.x8bit.bitwarden", "com.kunzisoft.keepass.libre",
            "com.kunzisoft.keepass.free", "com.artemchep.keyguard", "com.onepassword.android", "keepass2android.keepass2android");
    private static final Set<String> DRIVE = Set.of("cloud.drime.app", "com.nextcloud.client", "me.proton.android.drive",
            "com.google.android.apps.docs", "com.dropbox.android", "com.microsoft.skydrive", "io.cryptomator");

    /** The app a Mail, Pass or Drive button opens: the one chosen, else the usual one (null when neither is installed). */
    String chosenPkg(String what) {
        String[] d = CHOSEN.get(what);
        String pkg = prefs.getString(d[0], null);
        if (pkg != null && pm.getLaunchIntentForPackage(pkg) != null) return pkg;
        return pm.getLaunchIntentForPackage(d[1]) != null ? d[1] : null;
    }

    /** Opens it; neither installed (a phone without Proton or Drime), the first tap asks which app, as Maps does. */
    void openChosen(String what, View from) {
        String pkg = chosenPkg(what);
        if (pkg != null) { start(pm.getLaunchIntentForPackage(pkg), from); return; }
        String[] d = CHOSEN.get(what);
        Set<String> kind = new HashSet<>(what.equals("pass") ? PASS : what.equals("drive") ? DRIVE : Set.of());
        if (what.equals("mail")) for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(
                new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)) kind.add(r.activityInfo.packageName);
        List<App> first = new ArrayList<>();
        for (App a : apps) if (kind.contains(a.pkg())) first.add(a);
        pickApp(d[0], L.t(d[2]), L.t(d[3]), first, a -> start(Intent.makeMainActivity(a.cn), from));
    }

    /** The calendar a tap on an event or the Agenda button opens: the one chosen, else Duo Calendar when it is installed,
     *  else the phone's own; null when the phone has none. */
    public String calendarApp() {
        String chosen = prefs.getString("cal_app", null);
        if (chosen != null) return chosen;
        if (pm.getLaunchIntentForPackage(DUO) != null) return DUO;
        ResolveInfo r = pm.resolveActivity(new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon()
                .appendPath("time").appendPath("0").build()), 0);
        // several calendars: Android answers with its chooser ("android"), and none is the phone's own
        return r == null || r.activityInfo == null || "android".equals(r.activityInfo.packageName) ? null : r.activityInfo.packageName;
    }

    String calendarLabel() { return label(calendarApp()); }

    String label(String pkg) {
        for (App a : apps) if (a.pkg().equals(pkg)) return a.label;
        return null;
    }

    /** Vela, Waze, Organic Maps…: the navigation app the Maps case opens; "Autre app" lists them all. */
    void pickNav(boolean thenOpen) {
        pickApp("nav_app", L.t("Appli de navigation"), L.t("Maps ouvre "), navApps(),
                a -> { if (thenOpen) start(Intent.makeMainActivity(a.cn), null); });
    }

    String musicLabel() { return label(prefs.getString("music_app", null)); }

    /** The music apps (those Android files as such, and those Tessel draws with the music icon); "Autre appli" lists them all.
     *  Android's own choice of music app can't be changed from a launcher once set "always": this one wins over it. */
    void pickMusic() {
        Set<String> music = new HashSet<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0))
            music.add(r.activityInfo.packageName);
        List<App> out = new ArrayList<>();
        for (App a : apps) if (music.contains(a.pkg()) || "music".equals(a.line())) out.add(a);
        pickApp("music_app", L.t("Appli de musique"), L.t("Musique ouvre "), out, a -> {});
    }

    /** The calendar apps (Android's own and Duo Calendar, which does not declare itself one); "Autre appli" lists them all. */
    void pickCalendar() {
        Set<String> cal = new HashSet<>();
        cal.add(DUO);
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon()
                .appendPath("time").appendPath("0").build()), 0)) cal.add(r.activityInfo.packageName);
        List<App> out = new ArrayList<>();
        for (App a : apps) if (cal.contains(a.pkg())) out.add(a);
        pickApp("cal_app", L.t("Appli d'agenda"), L.t("L'agenda ouvre "), out, a -> {});
    }

    private void pickApp(String key, String title, String said, List<App> first, java.util.function.Consumer<App> then) {
        java.util.function.Consumer<App> use = a -> {
            prefs.edit().putString(key, a.pkg()).apply();
            toast(said + a.label);
            then.accept(a);
        };
        List<String> names = new ArrayList<>();
        for (App a : first) names.add(a.label);
        names.add(L.t("Autre appli"));
        dialog().setTitle(title).setItems(names.toArray(new String[0]), (d, i) -> {
            if (i < first.size()) use.accept(first.get(i));
            else {
                String[] all = new String[apps.size()];
                for (int k = 0; k < apps.size(); k++) all[k] = apps.get(k).label;
                dialog().setTitle(title).setItems(all, (d2, k) -> use.accept(apps.get(k)))
                        .setNegativeButton(L.t("Annuler"), null).show();
            }
        }).setNegativeButton(L.t("Annuler"), null).show();
    }

    /** The apps kept out of the drawer (still found by typing their name), chosen in a sheet. */
    void hiddenApps() {
        Set<String> h = new HashSet<>(prefs.getStringSet("hidden_apps", new HashSet<>()));
        String[] names = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            checked[i] = h.contains(apps.get(i).cn.flattenToString());
        }
        dialog().setTitle(L.t("Applis masquées du tiroir"))
                .setMultiChoiceItems(names, checked, (d, i, c) -> {
                    if (c) h.add(apps.get(i).cn.flattenToString());
                    else h.remove(apps.get(i).cn.flattenToString());
                })
                .setPositiveButton(L.t("Enregistrer"), (d, i) -> {
                    prefs.edit().putStringSet("hidden_apps", h).apply();
                    toast(h.isEmpty() ? L.t("Aucune appli masquée") : h.size() + L.t(h.size() > 1 ? " applis masquées" : " appli masquée"));
                })
                .setNegativeButton(L.t("Annuler"), null).show();
    }
}
