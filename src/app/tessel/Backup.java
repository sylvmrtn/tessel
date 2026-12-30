package app.tessel;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Tessel's backup: one JSON file with what the Sauvegarde page ticks (notes and their voice memos, tasks, settings),
 * written where the user picks, by hand or on its own into a chosen folder. Tessel itself sends nothing anywhere: the
 * folder's app (Nextcloud, a drive) syncs the file, if it does.
 */
final class Backup {
    private Backup() {}

    static final String NOTES = "backup_notes", TASKS = "backup_tasks", SETTINGS = "backup_settings",
            AUTO = "backup_auto", DIR = "backup_dir", WEEKLY = "backup_weekly", LAST = "backup_last";
    private static final String PREFIX = "tessel-sauvegarde-";
    /** Automatic backups kept in the folder: the oldest beyond go. */
    private static final int KEEP = 7;
    private static final int JOB = 7301;
    /** Not settings: the notebook (its own part), what was used or seen, where the phone is, and this phone's folder. */
    private static final Set<String> NOT_SETTINGS = Set.of("notes", "tasks", "done", "journal", "ask_chat", "usage",
            "weather_lat", "weather_lon", "black_wallpaper", AUTO, DIR, LAST);
    /** A memo's file name, as Memo makes it: anything else in a file is not written (no ../ out of memos). */
    private static final java.util.regex.Pattern MEMO = java.util.regex.Pattern.compile("memo-\\d+\\.m4a");

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }

    /** Notes, tasks, settings: ticked unless unticked. */
    static boolean on(SharedPreferences p, String part) { return p.getBoolean(part, true); }

    static String name() {
        return PREFIX + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date()) + ".json";
    }

    /** The file, from what is ticked; prefs are read, so it works without Home (the automatic one). */
    static JSONObject make(Context c) throws JSONException, java.io.IOException {
        SharedPreferences p = prefs(c);
        JSONObject o = new JSONObject().put("tessel", 1);
        if (on(p, NOTES)) {
            o.put("notes", new JSONArray(p.getString("notes", "[]")));
            JSONObject memos = new JSONObject();
            File[] files = Memo.file(c, "").listFiles();
            if (files != null) for (File f : files) if (MEMO.matcher(f.getName()).matches())
                memos.put(f.getName(), android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()), android.util.Base64.NO_WRAP));
            o.put("memos", memos);
        }
        if (on(p, TASKS)) {
            o.put("tasks", new JSONArray(p.getString("tasks", "[]")));
            o.put("done", new JSONArray(p.getString("done", "[]")));
        }
        if (on(p, SETTINGS)) {
            JSONObject all = new JSONObject(); // each with its type, so it comes back as it was: s, b, i, l, f or set
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                Object v = e.getValue();
                if (NOT_SETTINGS.contains(e.getKey()) || v == null) continue;
                String t = v instanceof String ? "s" : v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : "set";
                all.put(e.getKey(), new JSONObject().put("t", t).put("v", t.equals("set") ? new JSONArray((Set<?>) v) : v));
            }
            o.put("settings", all);
        }
        return o;
    }

    static void write(Context c, Uri to, JSONObject o) throws java.io.IOException {
        try (java.io.OutputStream out = c.getContentResolver().openOutputStream(to, "wt")) {
            if (out == null) throw new java.io.IOException("no stream");
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A file picked to import: Tessel's, or an exception. */
    static JSONObject read(Context c, Uri from) throws java.io.IOException, JSONException {
        byte[] raw;
        try (java.io.InputStream in = c.getContentResolver().openInputStream(from)) {
            if (in == null) throw new java.io.IOException("no stream");
            raw = in.readNBytes(64 << 20); // a backup is far smaller
        }
        JSONObject o = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        if (o.optInt("tessel") != 1) throw new JSONException("not Tessel's");
        return o;
    }

    /** Adds what the file has and this list lacks, keeping the file's order on top; nothing here is lost. */
    static int merge(JSONObject o, String key, List<String> into) {
        JSONArray a = o.optJSONArray(key);
        if (a == null) return 0;
        int added = 0;
        for (int i = a.length() - 1; i >= 0; i--) {
            String e = a.optString(i, null);
            if (e != null && !e.isEmpty() && !into.contains(e)) { into.add(0, e); added++; }
        }
        return added;
    }

    static void memos(Context c, JSONObject o) throws java.io.IOException, JSONException {
        JSONObject memos = o.optJSONObject("memos");
        if (memos == null) return;
        for (Iterator<String> it = memos.keys(); it.hasNext(); ) {
            String name = it.next();
            File f = Memo.file(c, name);
            if (!MEMO.matcher(name).matches() || f.exists()) continue;
            f.getParentFile().mkdirs();
            java.nio.file.Files.write(f.toPath(), android.util.Base64.decode(memos.getString(name), android.util.Base64.DEFAULT));
        }
    }

    /** Puts the file's settings over these; an unknown type, or anything not a setting, is left out. */
    static void restore(Context c, JSONObject all) throws JSONException {
        SharedPreferences.Editor ed = prefs(c).edit();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String k = it.next();
            if (NOT_SETTINGS.contains(k)) continue;
            JSONObject o = all.getJSONObject(k);
            switch (o.getString("t")) {
                case "s": ed.putString(k, o.getString("v")); break;
                case "b": ed.putBoolean(k, o.getBoolean("v")); break;
                case "i": ed.putInt(k, o.getInt("v")); break;
                case "l": ed.putLong(k, o.getLong("v")); break;
                case "f": ed.putFloat(k, (float) o.getDouble("v")); break;
                case "set": {
                    JSONArray a = o.getJSONArray("v");
                    Set<String> s = new java.util.HashSet<>();
                    for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
                    ed.putStringSet(k, s);
                    break;
                }
                default: // a newer file's type: skipped
            }
        }
        ed.commit(); // on disk before Home is recreated
    }

    // ---------- Automatic: into the folder chosen once, each day or week ----------

    /** The chosen folder's name, or null. */
    static String folder(Context c) {
        String dir = prefs(c).getString(DIR, null);
        if (dir == null) return null;
        try {
            Uri tree = Uri.parse(dir);
            Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            try (Cursor q = c.getContentResolver().query(root, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (q != null && q.moveToFirst()) return q.getString(0);
            }
        } catch (RuntimeException ignored) { // the folder's app gone, or the permission taken back
        }
        return null;
    }

    /** Writes today's file into the folder (again, if it is there), then keeps only the KEEP newest. */
    static boolean auto(Context c) {
        SharedPreferences p = prefs(c);
        String dir = p.getString(DIR, null);
        if (dir == null) return false;
        try {
            ContentResolver cr = c.getContentResolver();
            Uri tree = Uri.parse(dir);
            String rootId = DocumentsContract.getTreeDocumentId(tree);
            TreeMap<String, String> ours = new TreeMap<>(); // name, document: the date in the name sorts them
            try (Cursor q = cr.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId), new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                while (q != null && q.moveToNext()) {
                    String n = q.getString(1);
                    if (n != null && n.startsWith(PREFIX) && n.endsWith(".json")) ours.put(n, q.getString(0));
                }
            }
            String name = name();
            Uri doc = ours.containsKey(name) ? DocumentsContract.buildDocumentUriUsingTree(tree, ours.get(name))
                    : DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, rootId), "application/json", name);
            if (doc == null) return false;
            write(c, doc, make(c));
            ours.put(name, DocumentsContract.getDocumentId(doc));
            while (ours.size() > KEEP) DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, ours.pollFirstEntry().getValue()));
            p.edit().putLong(LAST, System.currentTimeMillis()).apply();
            return true;
        } catch (java.io.IOException | JSONException | RuntimeException e) {
            return false;
        }
    }

    /** On or off, daily or weekly, as the settings say. Jobs don't outlive a restart: Home, started at boot, calls this again. */
    static void schedule(Context c) {
        SharedPreferences p = prefs(c);
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!p.getBoolean(AUTO, false) || p.getString(DIR, null) == null) { js.cancel(JOB); return; }
        long every = (p.getBoolean(WEEKLY, false) ? 7 : 1) * 24 * 3_600_000L;
        JobInfo now = js.getPendingJob(JOB);
        if (now != null && now.getIntervalMillis() == every) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(every).setRequiresBatteryNotLow(true).build());
    }

    /** The automatic backup, off the main thread; tried again later if the folder could not be written. */
    public static final class Job extends JobService {
        @Override public boolean onStartJob(JobParameters params) {
            new Thread(() -> jobFinished(params, !auto(this)), "tessel-backup").start();
            return true;
        }

        @Override public boolean onStopJob(JobParameters params) { return true; }
    }

    /** One small self-check of the parts that decide what is written: run by Check. */
    static void selfCheck() {
        if (!MEMO.matcher("memo-1735550000000.m4a").matches() || MEMO.matcher("../memo-1.m4a").matches() || MEMO.matcher("memo-1.m4a/x").matches())
            throw new AssertionError("memo names");
        if (!name().startsWith(PREFIX) || !name().endsWith(".json")) throw new AssertionError("file name");
    }
}
