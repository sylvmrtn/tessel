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

    // ---------- Backup: one JSON file, where the user picks, never anywhere else ----------

    private static final int EXPORT = 41, IMPORT = 42;
    private static final String[] KEYS = {"notes", "tasks", "done"};
    /** A memo's file name, as Memo makes it: anything else in a file is not written (no ../ out of memos). */
    private static final java.util.regex.Pattern MEMO = java.util.regex.Pattern.compile("memo-\\d+\\.m4a");

    private List<String> list(String key) { return key.equals("notes") ? notes : key.equals("tasks") ? tasks : done; }

    void exportNotes() {
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date());
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "tessel-notes-" + day + ".json"), EXPORT);
    }

    void importNotes() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if ((code != EXPORT && code != IMPORT) || result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (code == EXPORT) {
                org.json.JSONObject o = new org.json.JSONObject().put("tessel", 1);
                for (String k : KEYS) o.put(k, new org.json.JSONArray(list(k)));
                org.json.JSONObject memos = new org.json.JSONObject();
                java.io.File[] files = Memo.file(this, "").listFiles();
                if (files != null) for (java.io.File f : files) if (MEMO.matcher(f.getName()).matches())
                    memos.put(f.getName(), android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()), android.util.Base64.NO_WRAP));
                o.put("memos", memos);
                try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(o.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                toast(L.t("Notes et tâches exportées"));
                return;
            }
            byte[] raw;
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) { raw = in.readNBytes(64 << 20); } // a backup is far smaller
            org.json.JSONObject o = new org.json.JSONObject(new String(raw, java.nio.charset.StandardCharsets.UTF_8));
            if (o.optInt("tessel") != 1) throw new org.json.JSONException("not Tessel's");
            int added = 0;
            for (String k : KEYS) {
                org.json.JSONArray a = o.optJSONArray(k);
                if (a == null) continue;
                List<String> into = list(k);
                for (int i = a.length() - 1; i >= 0; i--) { // oldest first, so the file's order stays on top
                    String e = a.optString(i, null);
                    if (e != null && !e.isEmpty() && !into.contains(e)) { into.add(0, e); added++; } // merged: nothing here is lost
                }
                write(k, into);
            }
            org.json.JSONObject memos = o.optJSONObject("memos");
            if (memos != null) for (java.util.Iterator<String> it = memos.keys(); it.hasNext(); ) {
                String name = it.next();
                java.io.File f = Memo.file(this, name);
                if (!MEMO.matcher(name).matches() || f.exists()) continue;
                f.getParentFile().mkdirs();
                java.nio.file.Files.write(f.toPath(), android.util.Base64.decode(memos.getString(name), android.util.Base64.DEFAULT));
            }
            toast(added == 0 ? L.t("Rien de nouveau dans ce fichier") : added + L.t(" ajoutées"));
        } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException | SecurityException e) {
            toast(code == EXPORT ? L.t("Export impossible") : L.t("Ce fichier n'est pas une sauvegarde de Tessel"));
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
