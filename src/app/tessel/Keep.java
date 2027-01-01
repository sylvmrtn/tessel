package app.tessel;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * How much of what Tessel keeps on its own stays, the owner's choice: the journal, done tasks, the AI conversation and
 * automatic backups. The defaults are what Tessel kept before there was a choice. A shorter choice that would delete
 * something says how much and asks first.
 */
final class Keep {
    static final String JOURNAL = "keep_journal", DONE = "keep_done", CHAT = "keep_chat", BACKUPS = "keep_backups";
    private static final long DAY = 24 * 3600_000L;

    private Keep() {}

    private static String fallback(String key) {
        switch (key) {
            case JOURNAL: return "14";   // days
            case DONE: return "200";     // tasks
            case CHAT: return "40";      // messages
            default: return "7";         // files
        }
    }

    /** The limit for key, 0: everything. */
    static int of(Context c, String key) { return parse(c.getSharedPreferences("tessel", 0).getString(key, fallback(key))); }

    private static int parse(String v) {
        try { return Math.max(0, Integer.parseInt(v)); } catch (NumberFormatException e) { return 0; }
    }

    /** The journal's lines within the last `days` days (all of them when days is 0). */
    static JSONArray journal(List<JSONObject> all, int days, long now) {
        JSONArray a = new JSONArray();
        for (JSONObject o : all) if (days == 0 || o.optLong("at") > now - days * DAY) a.put(o);
        return a;
    }

    /** The first n of a list (all when n is 0): done tasks, newest first. */
    static <T> List<T> first(List<T> l, int n) { return n == 0 || l.size() <= n ? l : l.subList(0, n); }

    /** The last n of a list (all when n is 0): the conversation, oldest first. */
    static <T> List<T> last(List<T> l, int n) { return n == 0 || l.size() <= n ? l : l.subList(l.size() - n, l.size()); }

    // ---------- In Réglages › Sauvegarde ----------

    static void section(Setup s) {
        s.section(L.t("Ce qui est gardé"));
        LinearLayout box = s.panel();
        box.addView(pick(s, JOURNAL, L.t("Journal"), new String[]{"14", "365", "0"}, new String[]{L.t("14 j"), L.t("1 an"), L.t("Tout")}));
        box.addView(pick(s, DONE, L.t("Tâches terminées"), new String[]{"200", "1000", "0"}, new String[]{"200", "1000", L.t("Tout")}));
        box.addView(pick(s, CHAT, L.t("Conversation IA"), new String[]{"40", "200", "0"}, new String[]{"40", "200", L.t("Tout")}));
    }

    /** The automatic backups' count, in that panel. */
    static View backups(Setup s) {
        return pick(s, BACKUPS, L.t("Fichiers gardés"), new String[]{"7", "30", "0"}, new String[]{"7", "30", L.t("Tous")});
    }

    private static View pick(Setup s, String key, String label, String[] keys, String[] names) {
        SharedPreferences p = s.prefs;
        return s.choice(label, keys, names, p.getString(key, fallback(key)), v -> {
            Runnable go = () -> {
                p.edit().putString(key, v).commit();
                apply(s.home, key);
                s.saved();
            };
            int n = dropped(s.home, key, parse(v));
            if (n == 0) { go.run(); return; }
            // Personal data: said and confirmed before it goes.
            s.home.dialog().setTitle(L.t("Raccourcir l'historique")).setMessage(String.format(L.t(what(key)), n))
                    .setPositiveButton(L.t("Supprimer"), (d, i) -> go.run())
                    .setNegativeButton(L.t("Annuler"), (d, i) -> s.saved()) // the choice shows the kept one again
                    .show().setOnCancelListener(d -> s.saved()); // so does a tap beside it, or back
        });
    }

    private static String what(String key) {
        switch (key) {
            case JOURNAL: return "%d lignes du journal seront supprimées. C'est définitif.";
            case DONE: return "%d tâches terminées seront supprimées. C'est définitif.";
            case CHAT: return "%d messages de la conversation seront supprimés. C'est définitif.";
            default: return "%d fichiers de sauvegarde seront supprimés du dossier. C'est définitif.";
        }
    }

    /** What keeping only `max` would delete now. */
    private static int dropped(Home h, String key, int max) {
        switch (key) {
            case JOURNAL: List<JSONObject> all = Journal.list(h); return all.size() - journal(all, max, System.currentTimeMillis()).length();
            case DONE: return h.doneTasks().size() - first(h.doneTasks(), max).size();
            case CHAT: int c = chat(h).length(); return max == 0 ? 0 : Math.max(0, c - max);
            default: int f = Backup.files(h).size(); return max == 0 ? 0 : Math.max(0, f - max);
        }
    }

    private static JSONArray chat(Context c) {
        try { return new JSONArray(c.getSharedPreferences("tessel", 0).getString("ask_chat", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    /** The new limit, applied now rather than at the next write. */
    private static void apply(Home h, String key) {
        switch (key) {
            case JOURNAL: Journal.trim(h); break;
            case DONE: h.keepDone(); break;
            case CHAT:
                JSONArray a = chat(h), b = new JSONArray();
                int n = of(h, CHAT);
                for (int i = n == 0 ? 0 : Math.max(0, a.length() - n); i < a.length(); i++) b.put(a.opt(i));
                h.getSharedPreferences("tessel", 0).edit().putString("ask_chat", b.toString()).apply();
                break;
            default: Backup.prune(h); break;
        }
    }

    static void selfCheck() {
        List<Integer> l = java.util.Arrays.asList(1, 2, 3, 4, 5);
        if (!first(l, 2).equals(java.util.Arrays.asList(1, 2)) || first(l, 0).size() != 5) throw new AssertionError("first");
        if (!last(l, 2).equals(java.util.Arrays.asList(4, 5)) || last(l, 9).size() != 5) throw new AssertionError("last");
        if (parse("x") != 0 || parse("30") != 30) throw new AssertionError("parse");
    }
}
