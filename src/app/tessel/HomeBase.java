package app.tessel;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import app.tessel.HomeDrawer.Adapter;

/**
 * The home screen, in layers (HomeBase, HomeDrafts, HomeSearch, HomeSettings, HomeNotebook, HomeOpen, HomeDrawer, then
 * Home): one activity whose code is split by subject, each layer extending the one before. This one holds what
 * several layers share: the apps, the commands, the views and the state they all read, and at the end the methods
 * they call that are written in a layer above.
 */
public abstract class HomeBase extends Activity implements Hub.Host {
    static final class App {
        final String label;
        final ComponentName cn;
        private boolean loaded;
        private Drawable mono;

        /** The label folded and its initials, worked out once: the bar matches every app at each letter. */
        final String folded, initials;
        final String[] words;

        App(String label, ComponentName cn) {
            this.label = label;
            this.cn = cn;
            folded = fold(label);
            initials = Calc.initials(folded);
            words = Calc.words(folded);
        }

        String pkg() { return cn.getPackageName(); }

        private String line;
        private boolean lineKnown;

        /** Tessel's own line icon for this kind of app (phone, mail…), or null. */
        String line() {
            if (!lineKnown) { line = Icons.forPackage(pkg(), dialer, sms); lineKnown = true; }
            return line;
        }

        private Drawable icon;
        private boolean iconLoaded;

        /** The app's own icon, in colour, as the system draws it. */
        Drawable icon() {
            if (iconLoaded) return icon;
            try {
                icon = AppIcon.of(pm, pkg(), pm.getActivityIcon(cn)); // Opale's iOS shape
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            iconLoaded = true;
            return icon;
        }

        /** The app's themed icon glyph, or null when it has none. */
        Drawable mono() {
            if (loaded) return mono;
            loaded = true;
            try {
                Drawable d = pm.getActivityIcon(cn);
                if (d instanceof AdaptiveIconDrawable) {
                    Drawable m = ((AdaptiveIconDrawable) d).getMonochrome();
                    if (m != null) mono = m.mutate();
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            return mono;
        }
    }

    static PackageManager pm;
    static String dialer, sms;

    /** Open tasks and notes, newest first, kept on the phone only (prefs). */
    static final List<String> tasks = new ArrayList<>(), notes = new ArrayList<>();

    /** A search bar row that is not an app. */
    /** "Nothing in the apps or contacts", above Task · Note · Web when the query found nothing else. */
    static final Cmd NOTHING = new Cmd(Cmd.HELP, "aucun résultat", null, "∅"); // translated when drawn: this is built before the language is known

    static final class Cmd {
        static final String NEW_TASK = "newtask", NEW_NOTE = "newnote", TASK = "task", NOTE = "note",
                SMS = "sms", CALL = "call", TIMER = "timer", HELP = "help", ALARM = "alarm", NOTIF = "notif";
        final String kind, text;
        final Uri uri;
        /** What the row acts on when it is not the whole query: a task's text, a message body, a timer's seconds. */
        final String arg;

        Cmd(String kind, String text, Uri uri) { this(kind, text, uri, null); }

        Cmd(String kind, String text, Uri uri, String arg) {
            this.kind = kind;
            this.text = text;
            this.uri = uri;
            this.arg = arg;
        }
    }

    /** Days of this month with an event (red dots on the month tile). */

    final List<App> apps = new ArrayList<>();
    /** The page over the home: the settings or the notebook. */
    View setup;
    FrameLayout root;
    int insetTop, insetBottom;
    final List<Object> rows = new ArrayList<>();
    SharedPreferences prefs;
    float dp;
    /** The first launch's steps, over everything until done or passed. */
    Welcome welcome;
    ScrollView scroll;
    ListView list;
    EditText search;
    Bar bar;
    /** A page (tasks, notes, réglages, a conversation) pulled from the left edge: back, as iOS does. edge: the touch began there. */
    boolean edge, paging, edgeAway;
    /** The list came up from the bar (search), not from the side (drawer); pulling it down closes it. */
    boolean fromBar, pulling;
    Hub hub;
    /** The favourites' header in the drawer, and their sign in the index. */
    static final String FAV = "★";
    Adapter adapter;
    final Handler main = new Handler(Looper.getMainLooper());
    /** What is going on (a call, a timer, music), just above the bar. */
    Activities acts;

    int px(float v) { return Math.round(v * dp); }

    // ---------- Conversation ----------

    Chat chat;

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}");

    static String fold(String s) {
        return MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** The commands, as the bar shows them when you tap it: prefix, then what it does. */
    static final String[][] HELP = {
            {"@", "@nom message, écrire un message", "message"}, {"#", "#nom ou #numéro, appeler", "appel"},
            {"-", "-texte, nouvelle tâche", "tâche"}, {"!", "!texte, nouvelle note", "note"},
            {"+", "+5, +30s, +1h30, minuteur", "minuteur"}, {":", ":7h30 texte, alarme", "alarme"}, {"?", "?question, demander à l'IA", "IA"}, // the web stays on the Web button
    };

    /** "Alex Morgan" → "AM"; a number → "#". */
    static String initials(String name) {
        if (name.matches("[0-9+ .()-]+")) return "#";
        StringBuilder b = new StringBuilder();
        for (String w : name.trim().split("\\s+")) if (!w.isEmpty() && b.length() < 2) b.append(Character.toUpperCase(w.charAt(0)));
        return b.toString();
    }

    /** The dock: at most four favourites, fixed just above the bar while the drawer shows (prefs "fav_bottom"). */
    static final int DOCK_MAX = 4, DOCK_DP = 76; // icons alone, no names under them
    int belowList;
    final List<App> favApps = new ArrayList<>();

    // ---------- Called here, written in a part above ----------

    abstract boolean drawerMode();
    abstract void back();
    abstract void hideHub();
    abstract void hideHub(float velocity);
    abstract void hubSettings();
    abstract void redraw();
    public abstract boolean granted(String perm);
    public abstract View today(Runnable redraw);
    abstract void refreshLive();
    abstract void later(java.util.function.Supplier<List<Cmd>> query);
    abstract void write(String key, List<String> from);
    abstract void renameApp(App a);
    public abstract void start(Intent i, View from);
    abstract void open(Object row, View from);
    public abstract void toast(String s);
    abstract void add(String key, List<String> into, String text, String said);

    /** A new note's editor, its title already typed. */
    abstract void newNote(String title);
    abstract Sheet dialog();
    abstract boolean isCommand(String t);
    abstract String label(String pkg);
    abstract View line(String icon, String text, View.OnClickListener click);
    abstract void drawerStart();
    abstract void fillDock();
    abstract boolean favLow();
    abstract int dockH();
    abstract int favCount();
    abstract int favCols();
    abstract int favIcon();
}
