package app.tessel;

import android.content.Intent;
import android.provider.AlarmClock;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The home screen's notebook (tasks, notes, reminders) and its conversations. See HomeBase.
 */
public abstract class HomeNotebook extends HomeSettings {
    // ---------- Notebook ----------

    /** Ticked tasks, newest first (Notebook.Entry JSON). */
    final List<String> done = new ArrayList<>();

    List<String> doneTasks() { return done; }

    // ---------- Backup (Backup.java): the picker's answers ----------

    private static final int EXPORT = 41, IMPORT = 42, FOLDER = 45;

    void exportBackup() {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.name()), EXPORT);
    }

    void importBackup() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT);
    }

    /** The automatic backup, now, into its folder (as Signal's "Sauvegarder maintenant"). */
    void backupNow() {
        toast(L.t("Sauvegarde en cours…"));
        new Thread(() -> { boolean ok = Backup.auto(this);
            runOnUiThread(() -> { toast(ok ? L.t("Sauvegarde faite") : L.t("Ce dossier n'accepte pas l'écriture"));
                if (setup instanceof Setup) ((Setup) setup).saved(); }); }, "tessel-backup").start();
    }

    /** The folder the automatic backup writes into, chosen once in Android's picker. */
    void chooseBackupFolder() { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER); }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != EXPORT && code != IMPORT && code != FOLDER) return;
        Runnable page = () -> { if (setup instanceof Setup) ((Setup) setup).saved(); }; // the Sauvegarde page, as it now is
        if (result != RESULT_OK || data == null || data.getData() == null) { if (code == FOLDER) page.run(); return; } // no folder: the switch goes back off
        android.net.Uri uri = data.getData();
        try {
            if (code == FOLDER) {
                int rw = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(uri, rw);
                String was = prefs.getString(Backup.DIR, null);
                if (was != null && !was.equals(uri.toString())) try { getContentResolver().releasePersistableUriPermission(android.net.Uri.parse(was), rw); } catch (SecurityException ignored) {}
                prefs.edit().putString(Backup.DIR, uri.toString()).putBoolean(Backup.AUTO, true).commit();
                Backup.schedule(this);
                new Thread(() -> { boolean ok = Backup.auto(this); // a first one now: the folder is known to take it
                    runOnUiThread(() -> { toast(ok ? L.t("Première sauvegarde faite") : L.t("Ce dossier n'accepte pas l'écriture")); page.run(); }); }).start();
                return;
            }
            if (code == EXPORT) {
                Backup.write(this, uri, Backup.make(this));
                toast(L.t("Sauvegarde exportée"));
                return;
            }
            org.json.JSONObject o = Backup.read(this, uri);
            int added = 0;
            if (Backup.on(prefs, Backup.NOTES)) {
                added += Backup.merge(o, "notes", notes);
                write("notes", notes);
                Backup.memos(this, o);
            }
            if (Backup.on(prefs, Backup.TASKS)) {
                added += Backup.merge(o, "tasks", tasks) + Backup.merge(o, "done", done);
                write("tasks", tasks);
                write("done", done);
            }
            org.json.JSONObject settings = Backup.on(prefs, Backup.SETTINGS) ? o.optJSONObject("settings") : null;
            if (settings != null) {
                Backup.restore(this, settings);
                toast(L.t("Sauvegarde importée"));
                Tile.theme(this);
                settingsChanged(); // every view's colours and the home depend on them: rebuilt, this page reopened
                return;
            }
            toast(added == 0 ? L.t("Rien de nouveau dans ce fichier") : added + L.t(" ajoutées"));
        } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException | SecurityException e) {
            toast(code == EXPORT ? L.t("Export impossible") : code == FOLDER ? L.t("Ce dossier n'accepte pas l'écriture")
                    : L.t("Ce fichier n'est pas une sauvegarde de Tessel"));
        }
    }

    private List<String> store(boolean note) { return note ? notes : tasks; }

    void addEntry(boolean note, String raw) {
        store(note).add(0, raw);
        write(note ? "notes" : "tasks", store(note));
        journal(note, raw);
    }

    /** A new task or note goes in the hub's summary. */
    long journal(boolean note, String raw) {
        Notebook.Entry e = Notebook.Entry.of(raw);
        return Journal.add(this, note ? Journal.NOTE : Journal.TASK, e.title, Notebook.detail(note, e.cat), String.valueOf(e.at));
    }

    /** A task ticked since (in the history of done tasks), by its creation time. */
    boolean isDone(long at) {
        for (String raw : done) if (Notebook.Entry.of(raw).at == at) return true;
        return false;
    }

    /** A note or task by its creation time (the journal's link to it), or null once deleted. */
    String findEntry(boolean note, long at) {
        for (String raw : store(note)) if (Notebook.Entry.of(raw).at == at) return raw;
        return null;
    }

    /** The bar writes into the open card: a line added to the note, or another task. */
    void addToContext(String text) {
        org.json.JSONObject o = Journal.contextEntry(this);
        if (o == null) { Journal.context = 0; filter(); return; }
        if (o.optString("k").equals(Journal.NOTE)) {
            String raw = findEntry(true, Long.parseLong(o.optString("r", "0")));
            if (raw == null) { toast(L.t("Note introuvable")); Journal.context = 0; filter(); return; }
            Notebook.Entry e = Notebook.Entry.of(raw);
            e.body = e.body.isEmpty() ? text : e.body + "\n" + text;
            changeEntry(true, raw, e.json());
            search.setText("");
            filter();
        } else {
            String raw = Notebook.Entry.make(text, "", "");
            tasks.add(0, raw);
            write("tasks", tasks);
            journal(false, raw);
            Journal.openTasks(); // the new line under the others, still adding
            search.setText("");
            filter();
        }
    }

    boolean isCommand(String t) {
        if (t.isEmpty() || Calc.eval(t) != null) return false;
        for (String[] h : HELP) if (t.charAt(0) == h[0].charAt(0)) return true;
        return false;
    }

    void changeEntry(boolean note, String was, String now) {
        int i = store(note).indexOf(was);
        if (i >= 0) store(note).set(i, now);
        write(note ? "notes" : "tasks", store(note));
    }

    void dropEntry(boolean note, String raw) {
        store(note).remove(raw);
        write(note ? "notes" : "tasks", store(note));
        if (note) Memo.delete(this, Notebook.Entry.of(raw).audio); // a memo's sound goes with its note
        if (!note) unremind(Notebook.Entry.of(raw).rem);
    }

    void tick(String raw) {
        Ui.buzz(root, android.view.HapticFeedbackConstants.CONFIRM); // a task done: a firmer tick than a gesture's
        Notebook.Entry e = Notebook.Entry.of(raw);
        Journal.add(this, Journal.DONE, e.title, Notebook.detail(false, e.cat), null);
        e.done = System.currentTimeMillis();
        tasks.remove(raw);
        done.add(0, e.json());
        while (done.size() > 200) done.remove(done.size() - 1); // the history keeps the last 200
        write("done", done);
        write("tasks", tasks);
        unremind(e.rem);
    }

    void untick(String raw) {
        Notebook.Entry e = Notebook.Entry.of(raw);
        e.done = 0;
        done.remove(raw);
        tasks.add(0, e.json());
        write("done", done);
        write("tasks", tasks);
    }

    void clearDone() { done.clear(); write("done", done); }

    /**
     * A task's reminder gone (ticked, deleted, moved): the Clock only lets another app dismiss an alarm about to ring,
     * so its alarms open, and the toast says which one to delete.
     */
    void unremind(long rem) {
        if (rem <= System.currentTimeMillis()) return;
        if (unfar(rem)) return; // not given to the Clock yet: nothing there to delete
        start(new Intent(AlarmClock.ACTION_SHOW_ALARMS), null);
        toast(L.t("Supprime le rappel de ") + new java.text.SimpleDateFormat(Ui.hm(), L.locale()).format(new java.util.Date(rem)) + L.t(" dans l'Horloge"));
    }

    /** A task's reminder: the Clock's alarm, once, named after it. */
    void remind(long at, String what) {
        // The Clock only sets an hour, for its next time: a reminder further than a day waits here until the day before.
        if (at - System.currentTimeMillis() >= 86_340_000L) {
            try {
                org.json.JSONArray far = new org.json.JSONArray(prefs.getString(FAR, "[]"));
                far.put(new org.json.JSONObject().put("at", at).put("t", what));
                prefs.edit().putString(FAR, far.toString()).apply();
            } catch (org.json.JSONException ignored) {
            }
            return;
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(at);
        setAlarm(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), what, 0);
    }

    /** Reminders more than a day away, waiting to be given to the Clock: [{at, t}]. */
    private static final String FAR = "far_reminders";

    /**
     * The far reminders now less than a day away go to the Clock; past ones are dropped.
     * shortcut: checked when the home comes back, not by an alarm of Tessel's own; one not opened in the day before
     * would not ring. Upgrade to an AlarmManager wake-up if that happens.
     */
    void armFar() {
        String raw = prefs.getString(FAR, "[]");
        if (raw.equals("[]")) return;
        try {
            org.json.JSONArray far = new org.json.JSONArray(raw), keep = new org.json.JSONArray();
            long now = System.currentTimeMillis();
            for (int i = 0; i < far.length(); i++) {
                org.json.JSONObject r = far.getJSONObject(i);
                long at = r.getLong("at");
                if (at <= now) continue;
                if (at - now < 86_340_000L) remind(at, r.optString("t")); else keep.put(r);
            }
            prefs.edit().putString(FAR, keep.toString()).apply();
        } catch (org.json.JSONException e) {
            prefs.edit().remove(FAR).apply();
        }
    }

    /** A far reminder taken back before it went to the Clock: true when it was one. */
    private boolean unfar(long at) {
        try {
            org.json.JSONArray far = new org.json.JSONArray(prefs.getString(FAR, "[]")), keep = new org.json.JSONArray();
            boolean found = false;
            for (int i = 0; i < far.length(); i++) if (!found && far.getJSONObject(i).getLong("at") == at) found = true; else keep.put(far.get(i));
            if (found) prefs.edit().putString(FAR, keep.toString()).apply();
            return found;
        } catch (org.json.JSONException e) {
            return false;
        }
    }

    void closePage() { if (setup != null) closeSetup(); }

    /** A conversation over the home; the bar becomes the field to write in, with what was typed after the name. */
    public void openChat(String name, String number, String draft) {
        closeChat();
        hideHub();
        chat = new Chat((Home) this, name, number);
        chat.setPadding(px(16), insetTop + px(12), px(16), list.getPaddingBottom());
        root.addView(chat, root.indexOfChild(hub) + 1);
        list.setVisibility(View.GONE);
        scroll.setVisibility(View.INVISIBLE);
        bar.setMode((char) 0, null);
        search.setText(draft == null ? "" : draft);
        search.setSelection(search.length());
        search.setHint(L.t("Message"));
        search.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(search, 0);
        chat.setAlpha(0);
        chat.animate().alpha(1).setDuration(Ui.T_FADE).start();
    }

    /** The same conversation again, its header redrawn (another app chosen). */
    void reopenChat(String name, String number) {
        String draft = search.getText().toString();
        openChat(name, number, draft);
    }

    void closeChat() {
        if (chat == null) return;
        View c = chat;
        chat = null;
        c.animate().alpha(0).translationX(edgeAway ? c.getWidth() : c.getTranslationX()).setDuration(Ui.T_CLOSE).setInterpolator(Ui.SPRING).withEndAction(() -> root.removeView(c)).start();
        scroll.setVisibility(View.VISIBLE);
        bar.resetHint();
        hideList();
        redraw();
    }
}
