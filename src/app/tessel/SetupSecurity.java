package app.tessel;

import android.Manifest;
import android.content.Intent;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The settings' Sécurité page: the system, the lock, the connections, the apps. See SetupBase.
 */
abstract class SetupSecurity extends SetupBase {
    SetupSecurity(Home h) { super(h); }

    /** Where the page was before a change that recreates Home (theme, accent, city): it reopens there. */
    static int keepY;

    /** Which Tessel this is, and whose work it stands on (the README's credits). */
    /** The patch's day as the rest of Tessel writes days ("5 décembre 2026"); as Android gives it if unreadable. */
    private static String patchDay() {
        String p = android.os.Build.VERSION.SECURITY_PATCH;
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).parse(p);
            return new java.text.SimpleDateFormat("d MMMM yyyy", L.locale()).format(d);
        } catch (java.text.ParseException | NullPointerException e) {
            return p;
        }
    }

    // ---------- Sécurité ----------

    void securityTab() {
        boolean gos = Health.graphene(home);
        int age = Health.patchAgeDays();
        java.util.List<String> pkgs = new java.util.ArrayList<>();
        for (Home.App a : home.appsList()) if (!pkgs.contains(a.pkg())) pkgs.add(a.pkg());
        boolean vpn = Health.vpn(home);
        Intent system = new Intent().setClassName("com.android.settings", "com.android.settings.Settings$SystemDashboardActivity");
        Intent security = new Intent(Settings.ACTION_SECURITY_SETTINGS), dev = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        // The verdict first: what needs a look, each line opening where to fix it. The details follow, to read.
        LinearLayout verdict = panel();
        picture(verdict, Scene.PRIVACY, 150);
        LinearLayout top = new LinearLayout(home);
        top.setOrientation(VERTICAL);
        top.setPadding(px(16), px(12), px(16), px(10));
        TextView head = text("", 22, Tile.ink), foot = text("", 13, Tile.dim);
        head.setTypeface(Ui.face(700));
        top.addView(head);
        top.addView(foot);
        top.setFocusable(true);
        verdict.addView(top);
        int[] tally = {0, 0}; // checked, to look at
        class Check { // one point: counted, and listed under the verdict when it needs a look
            void add(boolean bad, String label, String sub, Intent fix) {
                tally[0]++;
                if (bad) { tally[1]++; verdict.addView(row(label, sub, L.t("Ouvrir"), v -> home.start(fix, v))); }
                head.setText(tally[1] == 0 ? L.t("Tout est en ordre") : tally[1] + (tally[1] > 1 ? L.t(" points à revoir") : L.t(" point à revoir")));
                head.setTextColor(tally[1] == 0 ? Tile.ink : Tile.accentInk);
                foot.setText(tally[0] + L.t(" points vérifiés") + (tally[1] == 0 ? L.t(", rien à faire") : L.t(", touche pour régler")));
            }
        }
        Check check = new Check();
        boolean secure = home.getSystemService(android.app.KeyguardManager.class).isDeviceSecure();
        check.add(!secure, L.t("Aucun code de verrouillage"), L.t("sans lui, rien n'est chiffré au repos"), security);
        check.add(age > 45, L.t("Correctif de sécurité en retard"), L.t("il date de ") + age + L.t(" j, installe la mise à jour"), system);
        check.add(!vpn, L.t("VPN inactif"), L.t("le trafic sort directement"), new Intent(Settings.ACTION_VPN_SETTINGS));
        section(L.t("Système"));
        LinearLayout sys = panel();
        sys.addView(opens(value(gos ? L.t("GrapheneOS") : L.t("Android"), L.t("version ") + android.os.Build.VERSION.INCREMENTAL,
                L.t("Android ") + android.os.Build.VERSION.RELEASE), system));
        sys.addView(opens(value(L.t("Correctif de sécurité"), patchDay() + (age >= 0 ? L.t(", il y a ") + age + L.t(" j") : ""),
                age < 0 ? "–" : age <= 45 ? L.t("à jour") : L.t("en retard"), age > 45), system));
        if (Health.has(home, "app.seamlessupdate.client")) // GrapheneOS's updater opens only from Android's Système page
            sys.addView(row(L.t("Mises à jour du système"), L.t("dans Système, chercher ou redémarrer pour installer"), L.t("Ouvrir"),
                    v -> home.start(system, v)));
        TextView boot = new TextView(home);
        if (Shell.ready()) {
            sys.addView(value(L.t("Démarrage vérifié"), L.t("le système n'a pas été modifié"), "…", boot));
            Shell.read("getprop ro.boot.verifiedbootstate; getprop ro.boot.flash.locked", out -> {
                String[] l = out.trim().split("\\s+");
                String state = l.length > 0 ? l[0] : "", locked = l.length > 1 ? l[1] : "";
                // Yellow: verified with a key other than Google's, GrapheneOS's own, bootloader locked. Orange: unlocked.
                boot.setText("1".equals(locked) && ("green".equals(state) || "yellow".equals(state)) ? (gos && "yellow".equals(state) ? L.t("clé GrapheneOS") : L.t("verrouillé"))
                        : "orange".equals(state) ? L.t("déverrouillé") : "–");
                if ("orange".equals(state)) boot.setTextColor(Tile.accentInk);
                check.add("orange".equals(state), L.t("Démarrage non vérifié"), L.t("le chargeur de démarrage est déverrouillé"), security);
            });
        } else sys.addView(row(L.t("Démarrage vérifié"), L.t("lisible avec Shizuku"), "", null));
        if (Health.has(home, "app.attestation.auditor"))
            sys.addView(row(L.t("Attestation matérielle"), L.t("vérifier l'appareil avec Auditor, depuis un autre téléphone"), L.t("Ouvrir"),
                    v -> { Intent i = home.getPackageManager().getLaunchIntentForPackage("app.attestation.auditor"); if (i != null) home.start(i, null); }));

        section(L.t("Verrouillage"));
        LinearLayout lock = panel();
        lock.addView(opens(value(L.t("Code ou schéma"), secure ? L.t("le chiffrement protège les données à l'arrêt") : L.t("sans lui, rien n'est chiffré au repos"),
                secure ? L.t("oui") : L.t("aucun"), !secure), security));
        int after = Health.lockAfterSeconds(home);
        if (after >= 0) lock.addView(opens(value(L.t("Verrouillage après la mise en veille"), L.t("dans Déverrouillage de l'appareil"),
                after == 0 ? L.t("aussitôt") : after < 60 ? after + L.t(" s") : after / 60 + L.t(" min")), security));
        if (gos && Shell.ready()) {
            TextView rb = new TextView(home);
            // No page of its own to open: it sits in Sécurité › Exploit protection.
            lock.addView(opens(value(L.t("Redémarrage automatique"), L.t("sans déverrouillage, les données repassent au repos chiffré, dans Exploit protection"), "…", rb), security));
            Shell.read("settings get global settings_reboot_after_timeout", out -> {
                int h = Health.autoRebootHours(out);
                rb.setText(h < 0 ? "–" : h == 0 ? L.t("désactivé") : h + L.t(" h"));
                if (h == 0) rb.setTextColor(Tile.accentInk);
                check.add(h == 0, L.t("Redémarrage automatique désactivé"), L.t("les données restent déchiffrées tant que le téléphone tourne"), security);
            });
        }
        int notes = Health.lockNotifications(home);
        if (notes >= 0) lock.addView(opens(value(L.t("Notifications sur l'écran verrouillé"), null, notes == 1 ? "visibles" : L.t("masquées")),
                new Intent("android.settings.LOCK_SCREEN_NOTIFICATIONS_SETTINGS")));
        lock.addView(row(L.t("Réglages de sécurité"), null, L.t("Ouvrir"), v -> home.start(security, v)));

        section(L.t("Connexions"));
        LinearLayout links = panel();
        // Android hides these from apps (they read as off): asked through Shizuku, or not shown.
        if (Shell.ready()) {
            TextView usb = new TextView(home), air = new TextView(home);
            links.addView(opens(value(L.t("Débogage USB"), L.t("accès complet au téléphone par câble, Shizuku en a besoin"), "…", usb), dev));
            links.addView(opens(value(L.t("Débogage sans fil"), L.t("accès complet depuis le réseau Wi-Fi"), "…", air), dev));
            Shell.read("settings get global adb_enabled; settings get global adb_wifi_enabled", out -> {
                String[] l = out.trim().split("\\s+");
                boolean[] on = {l.length > 0 && "1".equals(l[0]), l.length > 1 && "1".equals(l[1])};
                TextView[] t = {usb, air};
                for (int i = 0; i < 2; i++) {
                    t[i].setText(on[i] ? L.t("activé") : L.t("désactivé"));
                    if (on[i]) t[i].setTextColor(Tile.accentInk);
                }
                // USB debugging is how Shizuku runs: expected here. Wireless debugging is not, and reaches the whole Wi-Fi.
                check.add(on[1], L.t("Débogage sans fil activé"), L.t("accès complet au téléphone depuis le réseau Wi-Fi"), dev);
            });
        }
        Boolean wifiScan = Health.global(home, "wifi_scan_always_enabled"), bleScan = Health.global(home, "ble_scan_always_enabled");
        Intent scans = new Intent("android.settings.LOCATION_SCANNING_SETTINGS"); // Position › Recherche Wi-Fi et Bluetooth
        if (wifiScan != null) links.addView(opens(value(L.t("Recherche Wi-Fi permanente"), wifiScan ? L.t("le Wi-Fi cherche les réseaux même éteint") : null, wifiScan ? L.t("activée") : L.t("désactivée")), scans));
        if (wifiScan != null) check.add(wifiScan, L.t("Recherche Wi-Fi permanente"), L.t("le Wi-Fi cherche les réseaux même éteint"), scans);
        if (bleScan != null) check.add(bleScan, L.t("Recherche Bluetooth permanente"), L.t("le Bluetooth cherche les appareils même éteint"), scans);
        if (bleScan != null) links.addView(opens(value(L.t("Recherche Bluetooth permanente"), bleScan ? L.t("le Bluetooth cherche les appareils même éteint") : null, bleScan ? L.t("activée") : L.t("désactivée")), scans));

        section(L.t("Applis"));
        LinearLayout apps = panel();
        TextView netV = new TextView(home), senV = new TextView(home);
        Intent appsPage = new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS);
        apps.addView(opens(value(L.t("Accès à Internet"), gos ? L.t("à retirer dans Infos de l'appli › Autorisations") : null, "…", netV), appsPage));
        if (gos) apps.addView(opens(value(L.t("Capteurs"), L.t("accéléromètre, gyroscope, boussole…"), "…", senV), appsPage));
        // Two permission checks per app, each a call to Android (≈40 ms in all): off the main thread.
        new Thread(() -> {
            int net = Health.holding(home, pkgs, Manifest.permission.INTERNET).size();
            int sen = gos ? Health.holding(home, pkgs, "android.permission.OTHER_SENSORS").size() : 0;
            post(() -> {
                netV.setText(net + L.t(" sur ") + pkgs.size());
                senV.setText(sen + L.t(" sur ") + pkgs.size());
            });
        }).start();
        boolean play = Health.has(home, "com.google.android.gms");
        apps.addView(value(L.t("Services Google Play"), play ? (gos ? L.t("dans un bac à sable, sans droits particuliers") : L.t("avec les droits du système")) : null,
                play ? (gos ? L.t("isolés") : L.t("installés")) : L.t("absents")));

        section(L.t("VPN et traqueurs"));
        LinearLayout priv = panel();
        priv.addView(opens(value(L.t("VPN"), vpn ? L.t("tout le trafic passe par le tunnel") : L.t("le trafic sort directement"), vpn ? "actif" : "inactif", !vpn),
                new Intent(Settings.ACTION_VPN_SETTINGS)));
        if (Health.has(home, "ch.protonvpn.android"))
            priv.addView(row(L.t("Traqueurs bloqués"), L.t("NetShield de Proton VPN les compte dans son appli"), L.t("Ouvrir"),
                    v -> { Intent i = home.getPackageManager().getLaunchIntentForPackage("ch.protonvpn.android"); if (i != null) home.start(i, null); }));

        section(L.t("Tessel"));
        LinearLayout me = panel();
        me.addView(opens(value(L.t("Lit tes notifications"), L.t("pour le hub, la carte et les pastilles, sans rien envoyer"), Badges.connected() ? L.t("oui") : L.t("non")),
                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        View shizuku = value(L.t("Shizuku"), L.t("pour le panneau d'outils et les réglages rapides"), Shell.ready() ? L.t("en marche") : L.t("arrêté"));
        Intent shizukuApp = home.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
        me.addView(shizukuApp != null ? opens(shizuku, shizukuApp) : shizuku);
        boolean updates = Updater.on(prefs); // GitHub only once the update check is on
        me.addView(value(L.t("Se connecte à"), updates
                ? L.t("Open-Meteo pour la météo, BigDataCloud pour le nom de la ville, Hugging Face pour télécharger l'IA, Polar pour activer Tessel+, GitHub pour les mises à jour. Une recherche web s'ouvre dans ton navigateur.")
                : L.t("Open-Meteo pour la météo, BigDataCloud pour le nom de la ville, Hugging Face pour télécharger l'IA, Polar pour activer Tessel+. Une recherche web s'ouvre dans ton navigateur."),
                updates ? L.t("5 services") : L.t("4 services")));
    }

    /** Big figures at the top of a page: {number, unit, label} each, side by side in one panel. */
    TextView[] stats(String[]... figs) {
        TextView[] out = new TextView[figs.length];
        LinearLayout p = new LinearLayout(home);
        p.setBackground(Tile.outline(px(18), 0));
        p.setPadding(px(6), px(16), px(6), px(14));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pl.topMargin = px(6);
        box.addView(p, pl);
        for (int i = 0; i < figs.length; i++) {
            String[] s = figs[i];
            LinearLayout c = new LinearLayout(home);
            c.setOrientation(VERTICAL);
            c.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM); // labels on one line whatever the figure's size
            TextView n = text(s[0], s[0].length() > 4 ? 22 : 30, Tile.ink);
            n.setTypeface(Ui.face(700));
            n.setFontFeatureSettings("tnum");
            n.setSingleLine();
            n.setGravity(Gravity.CENTER); // a vertical LinearLayout gives its children the full width
            fig(n, s[0], s[1]);
            countUp(n, s[0], s[1]);
            out[i] = n;
            c.addView(n);
            TextView l = text(s[2], 13, Tile.dim);
            l.setGravity(Gravity.CENTER);
            c.addView(l);
            c.setFocusable(true); // read from its texts: a figure counting up or filled later stays right
            p.addView(c, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
            if (i < figs.length - 1) { // a hairline between figures
                View d = new View(home);
                d.setBackgroundColor((Tile.dim & 0x00FFFFFF) | 0x33000000);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT);
                dl.topMargin = px(4); dl.bottomMargin = px(4);
                p.addView(d, dl);
            }
        }
        return out;
    }

    /** A figure and its unit, smaller and quiet, after it. */
    static void fig(TextView n, String num, String unit) {
        if (unit.isEmpty()) { n.setText(num); return; }
        android.text.SpannableString sp = new android.text.SpannableString(num + " " + unit);
        sp.setSpan(new android.text.style.RelativeSizeSpan(0.5f), num.length(), sp.length(), 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(Tile.dim), num.length(), sp.length(), 0);
        n.setText(sp);
    }

    /**
     * A number counts up from 0 to its value as the page opens (words stay as they are). Only while this page shows,
     * a few hundred ms: nothing elsewhere pays for it; with animations off in Android, it lands at once.
     */
    void countUp(TextView n, String num, String unit) {
        float v;
        try { v = Float.parseFloat(num.replace(',', '.')); } catch (NumberFormatException e) { return; }
        int decimals = num.contains(",") ? num.length() - num.indexOf(',') - 1 : 0;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, v);
        a.setDuration(Ui.T_ISLAND);
        a.setInterpolator(Ui.SPRING);
        a.addUpdateListener(x -> fig(n, String.format(L.locale(), "%." + decimals + "f", (float) x.getAnimatedValue()), unit));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { fig(n, num, unit); } // exactly as read
        });
        n.addOnAttachStateChangeListener(new OnAttachStateChangeListener() { // the page left: stop
            @Override public void onViewAttachedToWindow(View x) {}
            @Override public void onViewDetachedFromWindow(View x) { a.cancel(); }
        });
        a.start();
    }

    /** The page's blocks rise into place one after the other: alpha and translation only, drawn by the render thread. */
    void rise() {
        for (int i = 0; i < Math.min(box.getChildCount(), 14); i++) { // past the first screen nobody sees it rise
            View c = box.getChildAt(i);
            c.setAlpha(0);
            c.setTranslationY(px(14));
            c.animate().alpha(1).translationY(0).setStartDelay(Math.min(i, 10) * (long) Ui.T_STAGGER).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).withLayer().start();
        }
    }

    /** A line with its value on the right; warn puts the value in the accent. */
    View value(String label, String sub, String v) { return value(label, sub, v, false); }

    View value(String label, String sub, String v, boolean warn) {
        TextView t = new TextView(home);
        View r = value(label, sub, v, t);
        if (warn) t.setTextColor(Tile.accentInk);
        return r;
    }

    /** Same, filling t, which the caller may set later (a value read in the background). */
    View value(String label, String sub, String v, TextView t) {
        LinearLayout r = line(label, sub);
        t.setText(v);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTextColor(Tile.ink);
        t.setTypeface(Ui.face(500));
        t.setFontFeatureSettings("tnum");
        t.setGravity(Gravity.END);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        l.leftMargin = px(12);
        r.addView(t, l);
        r.setFocusable(true); // TalkBack reads the line's texts together, values filled later included
        if ("…".equals(v)) t.addTextChangedListener(new android.text.TextWatcher() { // read in the background: the value fades in
            boolean done;
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (done) return;
                done = true;
                t.setAlpha(0);
                t.animate().alpha(1).setDuration(Ui.T_FADE).start();
            }
        });
        return r;
    }

    /** For what every view's colours depend on (theme, accent) or the weather's city: Home is recreated, this page reopens where it was. */
    void apply() {
        keepY = body.getScrollY();
        Tile.theme(home);
        home.settingsChanged();
    }

    /** Everything else: saved, the home redraws, this page rebuilds in place and keeps its scroll. */
    int tempsY = -1; // Temps d'écran: the scroll to keep once its apps, read in the background, push the rest down

    void saved() {
        int y = body.getScrollY();
        tempsY = "Temps".equals(tab) ? y : -1;
        build();
        keep(y);
        home.quickChanged();
    }
}
