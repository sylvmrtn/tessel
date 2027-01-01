package app.tessel;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The signs at the start of the bar and what each one does, the owner's to change: a sign, an action, and for a site
 * its address. Kept in prefs "commands" as lines of sign, tab, action, tab, address; none stored means the defaults.
 */
final class Commands {
    static final String KEY = "commands";

    /** action, name, the bar's small mode word, hint (with the default sign), default sign, example, icon. */
    static final String[][] ACTIONS = {
            {"message", "Écrire un message", "message", "@nom message, écrire un message", "@", "@marie on mange ensemble ?", "message"},
            {"call", "Appeler", "appel", "#nom ou #numéro, appeler", "#", "#maman ou #0612…", "phone"},
            {"task", "Ajouter une tâche", "tâche", "-texte, ajouter une tâche", "-", "-acheter du pain", "task"},
            {"note", "Prendre une note", "note", "!texte, prendre une note", "!", "!une idée", "note"},
            {"timer", "Lancer un minuteur", "minuteur", "+5, +30s, +1h30, lancer un minuteur", "+", "+5, +30s, +1h30", "timer"},
            {"alarm", "Régler une alarme", "alarme", ":7h30 texte, régler une alarme", ":", ":7h30 marche", "alarm"},
            {"ai", "Demander à l'IA", "IA", "?question, demander à l'IA", "?", "?capitale du Japon", "spark"},
            {"site", "Chercher sur un site", "site", "", "", "", "globe"}, // these two have no default: added by the owner
            {"app", "Ouvrir une appli", "appli", "", "", "", "external"},
    };
    private static final String SITE = "site", APP = "app", SAMPLE = "https://fr.wikipedia.org/w/index.php?search=%s";

    static final class C {
        String sign, action, url;
        C(String sign, String action, String url) { this.sign = sign; this.action = action; this.url = url; }
    }

    private Commands() {}

    static String[] action(String key) {
        for (String[] a : ACTIONS) if (a[0].equals(key)) return a;
        return null;
    }

    /** One sign: not a letter, a digit, a space or "=" (calculations), which the bar reads as themselves. */
    static boolean validSign(String s) {
        return s != null && s.length() == 1 && !Character.isLetterOrDigit(s.charAt(0)) && !Character.isWhitespace(s.charAt(0)) && s.charAt(0) != '=';
    }

    static boolean validUrl(String u) { return u != null && u.matches("https?://\\S+") && u.contains("%s"); }

    static List<C> defaults() {
        List<C> l = new ArrayList<>();
        for (String[] a : ACTIONS) if (!a[4].isEmpty()) l.add(new C(a[4], a[0], ""));
        return l;
    }

    static List<C> parse(String stored) {
        if (stored == null) return defaults();
        List<C> l = new ArrayList<>();
        for (String line : stored.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 2 || !validSign(f[0]) || action(f[1]) == null) continue; // a broken line is skipped, not the rest
            String url = f.length > 2 ? f[2] : "";
            if (f[1].equals(SITE) && !validUrl(url) || f[1].equals(APP) && !url.contains("/")) continue; // an app: its component
            boolean taken = false;
            for (C c : l) taken |= c.sign.equals(f[0]);
            if (!taken) l.add(new C(f[0], f[1], url));
        }
        return l;
    }

    static String write(List<C> l) {
        StringBuilder b = new StringBuilder();
        for (C c : l) b.append(b.length() == 0 ? "" : "\n").append(c.sign).append('\t').append(c.action).append('\t').append(c.url == null ? "" : c.url);
        return b.toString();
    }

    private static String cachedFrom = "";
    private static List<C> cached;

    /** The commands now: read at each keystroke, parsed again only when they changed. */
    static List<C> list(Context c) {
        String s = c.getSharedPreferences("tessel", 0).getString(KEY, null);
        String key = s == null ? "\0" : s;
        if (cached == null || !key.equals(cachedFrom)) { cached = parse(s); cachedFrom = key; }
        return cached;
    }

    static String host(String url) {
        String h = android.net.Uri.parse(url).getHost();
        return h == null ? url : h.startsWith("www.") ? h.substring(4) : h;
    }

    /** As the bar used HELP: {sign, hint, mode word, action, address}. */
    static String[][] help(Context ctx) {
        List<C> l = list(ctx);
        String[][] h = new String[l.size()][];
        for (int i = 0; i < h.length; i++) {
            C c = l.get(i);
            String[] a = action(c.action);
            boolean site = c.action.equals(SITE), app = c.action.equals(APP);
            h[i] = new String[]{c.sign, site ? c.sign + L.t("texte, chercher sur ") + host(c.url) : app ? c.sign + L.t(", ouvrir ") + label(ctx, c.url)
                    : L.t(a[3]).replace(a[4], c.sign), site ? host(c.url) : app ? label(ctx, c.url) : a[2], c.action, c.url};
        }
        return h;
    }

    /** An app's name from its component, as the drawer has it; the package if it is gone. */
    static String label(Context c, String cn) {
        if (c instanceof HomeBase) for (HomeBase.App a : ((HomeBase) c).apps) if (a.cn.flattenToString().equals(cn)) return a.label;
        int slash = cn.indexOf('/');
        return slash < 0 ? cn : cn.substring(0, slash);
    }

    /** The app a command opens, or null once uninstalled. */
    static HomeBase.App app(HomeBase h, String cn) {
        for (HomeBase.App a : h.apps) if (a.cn.flattenToString().equals(cn)) return a;
        return null;
    }

    /** What a command does, in words: "Appeler", "Chercher sur fr.wikipedia.org", "Ouvrir Horloge". */
    static String name(Context ctx, C c) {
        if (c.action.equals(SITE)) return L.t("Chercher sur ") + host(c.url);
        if (c.action.equals(APP)) return L.t("Ouvrir ") + label(ctx, c.url);
        return L.t(action(c.action)[1]);
    }

    /** The first sign doing this action, or null once none does. */
    static String sign(Context c, String action) {
        for (C x : list(c)) if (x.action.equals(action)) return x.sign;
        return null;
    }

    /** An example written with a default sign ("@marie…"), in the owner's sign; null if that action has none now. */
    static String example(Context c, String ex) {
        for (String[] a : ACTIONS)
            if (!a[4].isEmpty() && ex.startsWith(a[4])) { String s = sign(c, a[0]); return s == null ? null : ex.replace(a[4], s); }
        return ex;
    }

    // ---------- Réglages › Applis et recherche › Commandes ----------

    static void page(Setup s) {
        List<C> l = new ArrayList<>(list(s.home));
        s.section(L.t("Au début de la barre"));
        LinearLayout box = s.panel();
        for (int i = 0; i < l.size(); i++) {
            C c = l.get(i);
            String[] a = action(c.action);
            boolean site = c.action.equals(SITE), app = c.action.equals(APP);
            String name = name(s.home, c);
            String ex = site ? c.sign + "tessel" : app ? c.sign + L.t(" seul, ou touche-le au-dessus de la barre") : L.t(a[5]).replace(a[4], c.sign);
            LinearLayout r = signed(s, c.sign, name, ex, Tile.accentInk);
            Today.Icon go = new Today.Icon(s.home, "next", false); // opens its sheet, as the rows that open
            go.tint = Tile.dim;
            go.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(go, new LinearLayout.LayoutParams(s.px(18), s.px(18)));
            int at = i;
            r.setContentDescription(c.sign + ", " + name + L.t(", par exemple ") + ex + ", " + L.t("modifier") + L.t(", appui long pour déplacer"));
            r.setOnClickListener(v -> edit(s, l, at));
            Ui.pressFade(r);
            drag(s, l, r, at);
            box.addView(r);
        }
        LinearLayout calc = signed(s, "=", L.t("Calculer"), "12 × 3 + 4", Tile.dim); // not a sign to type, nor to change: any sum is worked out
        calc.setContentDescription("=, " + L.t("Calculer") + L.t(", par exemple ") + "12 × 3 + 4, " + L.t("toujours là"));
        box.addView(calc);
        s.box.addView(new android.view.View(s.home), new LinearLayout.LayoutParams(1, s.px(16))); // a gap, as between the settings list's two cards
        LinearLayout more = s.panel();
        more.addView(s.row(L.t("Ajouter une commande"), L.t("un signe et ce qu'il fait"), L.t("Ajouter"),
                v -> askSign(s, l, null, sign -> pickAction(s, a -> withUrl(s, a, "", url -> { l.add(new C(sign, a, url)); save(s, l); })))));
        if (s.prefs.getString(KEY, null) != null)
            more.addView(s.row(L.t("Commandes d'origine"), L.t("les signes et actions de départ"), L.t("Remettre"), v ->
                    s.home.dialog().setTitle(L.t("Revenir aux commandes d'origine")).setMessage(L.t("Tes changements et les commandes ajoutées sont effacés, Tessel reprend ses signes de départ."))
                            .setPositiveButton(L.t("Remettre"), (d, w) -> { s.prefs.edit().remove(KEY).apply(); s.saved(); })
                            .setNegativeButton(L.t("Annuler"), null).show()));
    }

    /** A long press lifts the row, a drop on another puts it there: the order is the grid's above the bar (as the dock's favourites). */
    private static void drag(Setup s, List<C> l, LinearLayout r, int at) {
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable(); // lit where the row would land
        ring.setCornerRadius(s.px(14));
        r.setBackground(ring);
        Ui.longClick(r, v -> {
            v.startDragAndDrop(android.content.ClipData.newPlainText("command", String.valueOf(at)), new android.view.View.DragShadowBuilder(v), at, 0);
            v.setAlpha(0.25f);
            return true;
        });
        r.setOnDragListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED: return e.getLocalState() instanceof Integer;
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    if ((int) e.getLocalState() != at) ring.setStroke(s.px(2), Tile.ACCENT);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_EXITED: ring.setStroke(0, 0); return true;
                case android.view.DragEvent.ACTION_DROP:
                    int from = (int) e.getLocalState();
                    if (from == at) return false;
                    l.add(at, l.remove(from));
                    Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM);
                    save(s, l);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    if (!e.getResult()) s.saved(); // dropped nowhere: as it was
                    return true;
            }
            return false;
        });
    }

    private static LinearLayout signed(Setup s, String sign, String name, String ex, int ink) {
        LinearLayout r = s.line(name, ex);
        TextView t = s.text(sign, 20, ink);
        t.setTypeface(Ui.face(700)); // bold: a thin - or : weighs as much as an @
        t.setGravity(Gravity.CENTER);
        t.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(t, 0, new LinearLayout.LayoutParams(s.px(34), LinearLayout.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private static void save(Setup s, List<C> l) {
        s.prefs.edit().putString(KEY, write(l)).apply();
        s.saved();
    }

    private static void edit(Setup s, List<C> l, int i) {
        C c = l.get(i);
        boolean up = i > 0; // the order is the grid's above the bar
        CharSequence[] items = {L.t("Monter"), L.t("Changer le signe"), L.t("Changer l'action"), L.t("Supprimer")};
        String[] icons = {"up", "pencil", action(c.action)[6], "trash"};
        s.home.dialog().setTitle(c.sign + "  " + name(s.home, c))
                .setIcons(up ? icons : java.util.Arrays.copyOfRange(icons, 1, 4))
                .setItems(up ? items : java.util.Arrays.copyOfRange(items, 1, 4), (d, k) -> {
                    int w = up ? k - 1 : k;
                    if (w < 0) { l.add(i - 1, l.remove(i)); save(s, l); }
                    else if (w == 0) askSign(s, l, c.sign, sign -> { c.sign = sign; save(s, l); });
                    else if (w == 1) pickAction(s, a -> withUrl(s, a, c.url, url -> { c.action = a; c.url = url; save(s, l); }));
                    else Sheet.delete(s.home, L.t("Supprimer la commande ") + c.sign, L.t("Ce signe redevient du texte ordinaire dans la barre."),
                                () -> { l.remove(i); save(s, l); });
                })
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    private static void askSign(Setup s, List<C> l, String was, java.util.function.Consumer<String> then) {
        askSign(s, l, was, was == null ? "" : was, L.t("Quel signe ?"), then);
    }

    /** A refused sign opens the sheet again on what was typed, the reason as its title: nothing to start over. */
    private static void askSign(Setup s, List<C> l, String was, String typed, String title, java.util.function.Consumer<String> then) {
        Sheet.ask(s.home, title, L.t("un seul signe, comme * ou &"), typed, 1, L.t("Suivant"), v -> {
            C taken = null;
            for (C x : l) if (x.sign.equals(v) && !v.equals(was)) taken = x;
            String bad = !validSign(v) ? L.t("Un seul signe, ni lettre, ni chiffre, ni =")
                    : taken != null ? v + L.t(" sert déjà à ") + name(s.home, taken) : null;
            if (bad == null) then.accept(v);
            else s.box.postDelayed(() -> askSign(s, l, was, v, bad, then), 250); // once the first sheet has gone
        }, null, null);
    }

    private static void pickAction(Setup s, java.util.function.Consumer<String> then) {
        CharSequence[] names = new CharSequence[ACTIONS.length];
        String[] icons = new String[ACTIONS.length];
        for (int i = 0; i < ACTIONS.length; i++) { names[i] = L.t(ACTIONS[i][1]); icons[i] = ACTIONS[i][6]; }
        s.home.dialog().setTitle(L.t("Que fait ce signe ?")).setIcons(icons).setItems(names, (d, w) -> then.accept(ACTIONS[w][0]))
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /** A site asks for its address (with %s where the words go); every other action needs none. */
    private static void withUrl(Setup s, String action, String was, java.util.function.Consumer<String> then) {
        if (action.equals(APP)) { pickApp(s, then); return; }
        if (!action.equals(SITE)) { then.accept(""); return; }
        askUrl(s, validUrl(was) ? was : SAMPLE, L.t("Adresse du site"), then);
    }

    private static void askUrl(Setup s, String typed, String title, java.util.function.Consumer<String> then) {
        Sheet.ask(s.home, title, L.t("avec %s à la place du texte cherché"), typed, 0, L.t("Enregistrer"), v -> {
            if (validUrl(v)) then.accept(v);
            else s.box.postDelayed(() -> askUrl(s, v, L.t("Une adresse en https:// avec %s dedans"), then), 250);
        }, null, null);
    }

    /** The apps of the drawer, by name: the one picked is what the sign opens. */
    private static void pickApp(Setup s, java.util.function.Consumer<String> then) {
        List<HomeBase.App> apps = new ArrayList<>(s.home.apps);
        apps.sort((x, y) -> x.label.compareToIgnoreCase(y.label));
        CharSequence[] names = new CharSequence[apps.size()];
        android.graphics.drawable.Drawable[] pics = new android.graphics.drawable.Drawable[names.length];
        for (int i = 0; i < names.length; i++) { names[i] = apps.get(i).label; pics[i] = apps.get(i).icon(); } // icons: a long list is read by its pictures
        s.home.dialog().setTitle(L.t("Quelle appli ?")).setPictures(pics).setItems(names, (d, w) -> then.accept(apps.get(w).cn.flattenToString()))
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    static void selfCheck() {
        if (!validSign("*") || validSign("a") || validSign("3") || validSign(" ") || validSign("=") || validSign("**")) throw new AssertionError("sign");
        if (!validUrl(SAMPLE) || validUrl("https://x.org/") || validUrl("ftp://x/%s")) throw new AssertionError("url");
        List<C> d = defaults();
        if (d.size() != 7 || !parse(write(d)).get(6).action.equals("ai")) throw new AssertionError("round trip");
        List<C> p = parse("*\tsite\thttps://x.org/?q=%s\n*\tnote\t\nab\tnote\t\n&\tnope\t\n%\tsite\tbad\n$\tapp\torg.x/.Main\n^\tapp\t");
        if (p.size() != 2 || !p.get(0).url.equals("https://x.org/?q=%s") || !p.get(1).action.equals("app")) throw new AssertionError("parse keeps only good lines");
        if (!parse("").isEmpty()) throw new AssertionError("all removed stays empty");
    }
}
