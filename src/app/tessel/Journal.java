package app.tessel;

import android.service.notification.StatusBarNotification;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What the user did with Tessel (a message sent, a task added or done, a note, a timer, a call), newest last, kept
 * on the phone for two weeks: today's shows above the search bar while it waits empty.
 */
final class Journal {
    static final String MESSAGE = "message", TASK = "task", DONE = "done", NOTE = "note", TIMER = "timer", CALL = "call", ALARM = "alarm";
    private static final long KEEP = 14 * 24 * 3600_000L;

    private Journal() {}

    /** One line: what kind, its title, a detail ("Alex Morgan", "Perso"), and a reference (a number, a timer's end). */
    static long add(Context c, String kind, String title, String detail, String ref) {
        List<JSONObject> all = list(c);
        long now = System.currentTimeMillis();
        try {
            all.add(new JSONObject().put("k", kind).put("t", title).put("d", detail == null ? "" : detail)
                    .put("r", ref == null ? "" : ref).put("at", now));
        } catch (JSONException ignored) {
        }
        JSONArray a = new JSONArray();
        long old = System.currentTimeMillis() - KEEP;
        for (JSONObject o : all) if (o.optLong("at") > old) a.put(o);
        prefs(c).edit().putString("journal", a.toString()).apply();
        return now;
    }

    /** shortcut: removes what Tessel logged of the messages it sent (it sends none now); drop after a while. */
    static void forgetMessages(Context c) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list(c)) if (!MESSAGE.equals(o.optString("k"))) a.put(o);
        prefs(c).edit().putString("journal", a.toString()).remove("sent").remove("show_message").apply();
    }

    static List<JSONObject> list(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("journal", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** Whether "Aujourd'hui" has a card to show: the same rule as today(). */
    /** The Clock's running timer has its line on the card (started from Tessel today). */
    static boolean liveInToday(Home h) {
        readLive(h);
        if (live == 0) return false;
        for (JSONObject o : day(h)) if (o.optString("k").equals(TIMER) && o.optLong("at") == liveAt) return true;
        return false;
    }

    /** An alarm set from Tessel for this time (to the minute) has its line on the card. */
    static boolean alarmInToday(Home h, long at) {
        readLive(h);
        for (JSONObject o : day(h))
            if (o.optString("k").equals(ALARM) && Math.abs(parse(o.optString("r")) - at) < 60_000) return true;
        return false;
    }

    static boolean hasToday(Home h) { readLive(h); return !day(h).isEmpty(); }

    /** What "Aujourd'hui" shows: the kept lines, the tasks gone once every one of them is done. */
    private static List<JSONObject> day(Home h) {
        dueToday(h);
        List<JSONObject> day = new ArrayList<>();
        boolean left = false;
        boolean all = prefs(h).getBoolean("day_all_tasks", true);
        long end = Notebook.next(Notebook.day(System.currentTimeMillis()));
        for (JSONObject o : list(h)) {
            if (!kept(h, o)) continue;
            if (!all && o.optString("k").equals(TASK)) { // "Du jour": a task added earlier, not due yet, waits in Tâches
                String raw = h.findEntry(false, parse(o.optString("r")));
                long due = raw == null ? 0 : Notebook.Entry.of(raw).due;
                if (raw != null && (due == 0 || due >= end) && !android.text.format.DateUtils.isToday(Notebook.Entry.of(raw).at)) continue;
            }
            day.add(o);
            if (o.optString("k").equals(TASK) && h.findEntry(false, parse(o.optString("r"))) != null) left = true;
        }
        if (!left) day.removeIf(o -> o.optString("k").equals(TASK));
        return day;
    }

    /**
     * Every task not done yet, or only those due today or late (Réglages): a line each in today's "Tâches" card.
     */
    private static void dueToday(Home h) {
        int key = java.util.Objects.hash(Notebook.day(System.currentTimeMillis()), Home.tasks, prefs(h).getBoolean("day_all_tasks", true));
        if (key == dueKey) return; // same day, same tasks: already done
        dueKey = key;
        boolean all = prefs(h).getBoolean("day_all_tasks", true); // Réglages › Hub: every task not done, or those due today or late
        long end = Notebook.next(Notebook.day(System.currentTimeMillis()));
        java.util.Set<String> have = new java.util.HashSet<>();
        for (JSONObject o : list(h))
            if (o.optString("k").equals(TASK) && android.text.format.DateUtils.isToday(o.optLong("at"))) have.add(o.optString("r"));
        for (String raw : Home.tasks) {
            Notebook.Entry e = Notebook.Entry.of(raw);
            if (e.done == 0 && (all || e.due > 0 && e.due < end) && have.add(String.valueOf(e.at))) add(h, TASK, e.title, Notebook.detail(false, e.cat), String.valueOf(e.at));
        }
    }

    private static int dueKey;

    /** Shown today, and not a ticked-task line (it shows in "Tâches"), a call, nor a task deleted since. */
    private static boolean kept(Home h, JSONObject o) {
        // Calls made stay out (missed ones have their own card): lines from before this rule hide too.
        if (!shown(o) || o.optString("k").equals(DONE) || o.optString("k").equals(CALL)) return false;
        if (!o.optString("k").equals(TASK)) return true;
        long id = parse(o.optString("r"));
        return h.findEntry(false, id) != null || h.isDone(id);
    }

    /**
     * The Clock's timer as it is now (Island.countdownEnd: its end, or minus the time left when paused; 0: none), and the
     * day's newest timer entry it belongs to. Read once per redraw: a pause or a minute added from the island or the
     * Clock shows on the card too.
     */
    private static long live, liveAt;
    /** The notifications could be read: the Clock's timer, or its absence, is known. */
    private static boolean seen;

    private static void readLive(Home h) {
        live = 0;
        StatusBarNotification[] all = Badges.active();
        seen = all != null;
        if (all != null) for (StatusBarNotification sbn : all) {
            live = Island.countdownEnd(h, sbn);
            if (live != 0) break;
        }
        liveAt = 0;
        for (JSONObject o : list(h))
            if (o.optString("k").equals(TIMER) && android.text.format.DateUtils.isToday(o.optLong("at"))) liveAt = Math.max(liveAt, o.optLong("at"));
    }

    /** Today's, except a timer that has rung or was stopped: it is over, it goes. A paused one stays. */
    private static boolean shown(JSONObject o) {
        if (!android.text.format.DateUtils.isToday(o.optLong("at"))) return false;
        String k = o.optString("k");
        if (o.optBoolean("gone")) return false;
        if (k.equals(NOTE)) { // a note deleted since (or never linked) leaves the day
            long id = parse(o.optString("r"));
            boolean there = false;
            for (String raw : Home.notes) if (Notebook.Entry.of(raw).at == id) { there = true; break; }
            if (!there) return false;
        }
        if (k.equals(ALARM)) return parse(o.optString("r")) > System.currentTimeMillis(); // until it rings
        if (k.equals(TIMER) && live != 0 && o.optLong("at") == liveAt) return true;
        if (k.equals(TIMER) && seen) return false; // not the Clock's running one: stopped there, or replaced
        return !k.equals(TIMER) || o.optLong("p") > 0 || parse(o.optString("r")) > System.currentTimeMillis();
    }

    /** Changes one entry (found by its time) in place. */
    static void set(Context c, long at, String key, Object value) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list(c)) {
            if (o.optLong("at") == at) try { o.put(key, value); } catch (JSONException ignored) {}
            a.put(o);
        }
        prefs(c).edit().putString("journal", a.toString()).apply();
    }

    // The Clock (com.android.deskclock) runs the timer; Tessel taps its notification's buttons.
    private static final String CLOCK = "com.android.deskclock";
    private static final String[] PAUSE = {"Interrompre", "Pause", "Mettre en pause"}, // fr: matched
            RESUME = {"Reprendre", "Démarrer", "Resume", "Start"}, RESET = {"Réinitialiser", "Supprimer", "Reset", "Delete"}; // fr: matched

    private static void pause(Home h, long at, long end, Runnable redraw) {
        if (!Badges.press(CLOCK, PAUSE)) { clock(h); return; }
        set(h, at, "p", Math.max(1, end - System.currentTimeMillis()));
        redraw.run();
    }

    private static void resume(Home h, long at, long left, Runnable redraw) {
        if (!Badges.press(CLOCK, RESUME)) { clock(h); return; }
        set(h, at, "r", String.valueOf(System.currentTimeMillis() + left));
        set(h, at, "p", 0);
        redraw.run();
    }

    /** Stop: paused first (the Clock offers Reset only then), then reset. */
    private static void stop(Home h, long at, boolean paused, Runnable redraw) {
        boolean ok = paused || Badges.press(CLOCK, PAUSE);
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.postDelayed(() -> {
            if (!ok || !Badges.press(CLOCK, RESET)) { clock(h); return; }
            set(h, at, "r", "0");
            set(h, at, "p", 0);
            redraw.run();
        }, paused ? 0 : 500); // the Clock redraws its notification with Reset after the pause
    }

    /** No button to tap (no notification access, another Clock): its timers screen opens. */
    private static void clock(Home h) {
        h.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS), null);
        h.toast(L.t("Ouvert dans l'Horloge"));
    }

    /** Entries shown open: their detail and a way back in. */
    private static final java.util.Set<Long> open = new java.util.HashSet<>();
    /** The open note or task the bar writes into (its "at"), after "Ajouter à cette note" or "Ajouter une autre tâche"; 0: none. */
    static long context;

    static void openOnly(long at) {
        open.clear();
        open.add(at);
        context = 0;
    }

    /** After a task is added: the "Tâches" card open, and still adding if it was. */
    static void openTasks() {
        boolean adding = context == TASKS_ID;
        deleting = false;
        open.clear();
        open.add(TASKS_ID);
        context = adding ? TASKS_ID : 0;
    }

    /** The context's entry while its card is still open, else null. */
    static JSONObject contextEntry(Context c) {
        if (context == 0 || !open.contains(context)) return null;
        if (context == TASKS_ID) try { return new JSONObject().put("k", TASK); } catch (JSONException e) { return null; }
        for (JSONObject o : list(c)) if (o.optLong("at") == context) return o;
        return null;
    }

    /** Today's cards, newest last (just above the bar), under "Aujourd'hui", in the hub's card style. */
    static android.view.View today(Home h, Runnable redraw) {
        float d = h.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(h);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(0, Math.round(8 * d), 0, 0); // edge to edge, as the rows of "Reçu" below
        android.widget.TextView title = Hub.heading(h, L.t("Aujourd'hui"));
        title.setPadding(Math.round(4 * d), 0, 0, Math.round(10 * d)); // on the same line as "Reçu"
        box.addView(title);
        List<JSONObject> tasks = new ArrayList<>();
        readLive(h);
        List<JSONObject> day = day(h);
        for (JSONObject o : day) if (o.optString("k").equals(TASK)) tasks.add(o);
        JSONObject last = tasks.isEmpty() ? null : tasks.get(tasks.size() - 1);
        if (last == null) deleting = false;
        for (JSONObject o : day) {
            if (o.optString("k").equals(TASK) && o != last) continue; // one "Tâches" card, where the newest task is
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Math.round(10 * d);
            box.addView(o == last ? tasks(h, tasks, redraw) : card(h, o, redraw), lp);
        }
        return box;
    }

    /** The day's tasks in one card, newest at the bottom; open, each has its round box to tick. */
    static final long TASKS_ID = -1;
    /** The "Tâches" card in delete mode: each line shows a cross. */
    private static boolean deleting;

    /** Folded: one line as the events below it, the kind's icon where they have their hour, then ⌄ (tasks, notes). */
    private static android.widget.LinearLayout folded(Home h, String kind, String title, String right) {
        float d = h.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout c = Hub.dayPlate(h);
        Today.Icon icon = new Today.Icon(h, kind, true);
        int s = Math.round(22 * d);
        icon.setLayoutParams(new android.widget.FrameLayout.LayoutParams(s, s));
        android.widget.LinearLayout line = Hub.dayLine(h, icon, title, right);
        Today.Icon f = new Today.Icon(h, "down", false);
        f.tint = Tile.dim;
        int p = Math.round(4 * d);
        f.setPadding(p, p, 0, p);
        line.addView(f, new android.widget.LinearLayout.LayoutParams(Math.round(26 * d), Math.round(24 * d)));
        c.addView(line);
        return c;
    }

    private static android.view.View tasks(Home h, List<JSONObject> list, Runnable redraw) {
        float d = h.getResources().getDisplayMetrics().density;
        boolean opened = open.contains(TASKS_ID);
        JSONObject last = list.get(list.size() - 1);
        int left = 0;
        for (JSONObject o : list) if (h.findEntry(false, parse(o.optString("r"))) != null) { left++; last = o; } // in front: the newest not done
        // What is left, not when the task was written: folded "2 à faire", open the head says it.
        String when = opened ? "" : left == 0 ? L.t("fait") : left + L.t(" à faire");
        String head = opened ? L.t("Tâches · ") + (left == 0 ? L.t("tout est fait") : left + L.t(" à faire")) : L.t("Tâches");
        android.widget.LinearLayout c;
        if (opened) c = Hub.card(h, "task", head, last.optString("t"), when, false, false, true);
        else c = folded(h, "task", last.optString("t"), when);
        android.widget.TextView big = c.findViewWithTag("big");
        if (big != null && h.findEntry(false, parse(last.optString("r"))) == null)
            big.setPaintFlags(big.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        if (opened) {
            android.widget.LinearLayout rows = new android.widget.LinearLayout(h);
            rows.setOrientation(android.widget.LinearLayout.VERTICAL);
            for (int i = 0; i < list.size(); i++) {
                JSONObject o = list.get(i);
                String ref = o.optString("r");
                boolean done = h.findEntry(false, parse(ref)) == null;
                if (i > 0) rows.addView(rule(h, 0));
                android.widget.LinearLayout row = new android.widget.LinearLayout(h);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.addView(ring(h, done, done ? null : v -> {
                    String now = h.findEntry(false, parse(ref));
                    if (now != null) h.tick(now);
                    redraw.run();
                }));
                android.widget.TextView t = Hub.label(h, o.optString("t"), 15, done ? Tile.dim : Tile.ink); // a list, not a headline
                if (done) t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                else if (!deleting) { // its words open it to change, as a tap does in the task list
                    t.setOnClickListener(v -> { String now = h.findEntry(false, parse(ref)); if (now != null) h.openEntry(false, now); });
                    Ui.pressFade(t);
                }
                t.setPadding(Math.round(8 * d), 0, 0, 0);
                t.setMinHeight(Math.round(48 * d));
                t.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
                if (deleting) {
                    Today.Icon x = new Today.Icon(h, "close", false);
                    x.tint = Tile.accentInk;
                    int p = Math.round(14 * d);
                    x.setPadding(p, p, p, p);
                    x.setContentDescription(L.t("Supprimer ") + o.optString("t"));
                    x.setOnClickListener(v -> {
                        String now = h.findEntry(false, parse(ref));
                        if (now != null) h.dropEntry(false, now);
                        set(h, o.optLong("at"), "gone", true);
                        redraw.run();
                    });
                    row.addView(x, new android.widget.LinearLayout.LayoutParams(Math.round(48 * d), Math.round(48 * d)));
                }
                rows.addView(row);
            }
            java.util.List<android.view.View> buttons = new java.util.ArrayList<>();
            android.view.View bin = Hub.action(h, "trash", "",
                    deleting ? L.t("Terminer la suppression") : L.t("Supprimer des tâches"), v -> { deleting = !deleting; redraw.run(); }, 44);
            if (deleting) Hub.lit(bin);
            buttons.add(bin);
            c.removeAllViews();
            c.addView(open(h, c, "task", head, when, rows, L.t("Ouvrir les tâches"), v -> h.openNotebook(Notebook.TASKS), buttons));
        }
        c.setOnClickListener(v -> {
            if (!open.remove(TASKS_ID)) open.add(TASKS_ID);
            else { if (context == TASKS_ID) context = 0; deleting = false; }
            redraw.run();
        });
        c.setContentDescription(head + (opened ? L.t(", ouvert") : ""));
        return c;
    }

    private static android.view.View card(Home h, JSONObject o, Runnable redraw) {
        String k = o.optString("k"), title = o.optString("t"), detail = L.t(o.optString("d")), ref = o.optString("r");
        long at = o.optLong("at");
        boolean clock = k.equals(TIMER) && live != 0 && at == liveAt; // the Clock's own state wins over what was recorded
        long end = !k.equals(TIMER) ? 0 : clock ? Math.max(0, live) : parse(ref),
                paused = !k.equals(TIMER) ? 0 : clock ? Math.max(0, -live) : o.optLong("p");
        boolean opened = open.contains(at), running = paused == 0 && end > System.currentTimeMillis();
        String kind = k.equals(MESSAGE) ? "Message" : k.equals(TASK) ? L.t("Tâche") : k.equals(DONE) ? L.t("Tâche faite")
                : k.equals(NOTE) ? L.t("Note") : k.equals(ALARM) ? (o.optBoolean("off") ? L.t("Alarme · désactivée") : L.t("Alarme")) : k.equals(TIMER) ? L.t(paused > 0 ? "Minuteur · en pause" : running ? "Minuteur · en cours" : "Minuteur") : L.t("Appel");
        String icon = k.equals(MESSAGE) ? "message" : k.equals(NOTE) ? "note" : k.equals(TIMER) ? "timer" : k.equals(ALARM) ? "alarm" : k.equals(CALL) ? "phone" : "task";
        String when = new java.text.SimpleDateFormat(Ui.hm(), java.util.Locale.FRANCE).format(new java.util.Date(at));
        android.widget.LinearLayout c = k.equals(NOTE) && !opened ? folded(h, icon, title, when) // as the tasks' card
                : Hub.card(h, icon, kind + (detail.isEmpty() ? "" : " · " + detail),
                paused > 0 ? left(System.currentTimeMillis() + paused) : running ? left(end) : title, when, opened, false,
                true);
        android.widget.TextView big = c.findViewWithTag("big");
        if (big != null && (k.equals(NOTE) || k.equals(TASK)) && !ref.isEmpty()) { // what the note or task is now
            String raw = h.findEntry(k.equals(NOTE), parse(ref));
            if (raw != null) {
                Notebook.Entry e = Notebook.Entry.of(raw);
                big.setText(opened && !e.body.isEmpty() ? e.title + "\n" + e.body : e.title);
            } else if (k.equals(TASK)) { // ticked (or deleted) since
                big.setPaintFlags(big.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            }
        }
        if (k.equals(TASK) && !ref.isEmpty() && h.findEntry(false, parse(ref)) != null) { // its icon ticks it
            android.view.View check = ((android.view.ViewGroup) c.getChildAt(0)).getChildAt(0);
            check.setContentDescription(L.t("Cocher ") + title);
            check.setOnClickListener(v -> {
                String raw = h.findEntry(false, parse(ref));
                if (raw != null) { h.tick(raw); h.toast(L.t("Fait, ") + title); }
                redraw.run();
            });
        }
        if (k.equals(DONE) && big != null) big.setPaintFlags(big.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        if (running && big != null) tick(big, end, redraw);
        if (k.equals(ALARM) && opened) {
            c.removeAllViews();
            c.addView(alarm(h, c, o, when, redraw));
            c.setOnClickListener(v -> { open.remove(at); redraw.run(); });
            c.setContentDescription(L.t("Alarme ") + title + ", " + when + L.t(", ouverte"));
            return c;
        }
        if (k.equals(ALARM) && o.optBoolean("off") && big != null) big.setAlpha(0.5f);
        if ((running || paused > 0) && opened) { // open, a live timer is a small clock: time, state, its buttons
            c.removeAllViews();
            c.addView(timer(h, c, kind, when, paused > 0 ? left(System.currentTimeMillis() + paused) : left(end), paused > 0,
                    v -> { if (paused > 0) resume(h, at, paused, redraw); else pause(h, at, end, redraw); },
                    v -> stop(h, at, paused > 0, redraw), running ? end : 0, redraw));
            c.setOnClickListener(v -> { open.remove(at); redraw.run(); });
            c.setContentDescription(kind + ", " + when + L.t(", ouvert"));
            return c;
        }
        if (opened && !k.equals(TIMER) && !k.equals(ALARM)) { // open: head, rule, the thing, rule, link + buttons
            String raw = (k.equals(NOTE) || k.equals(TASK)) && !ref.isEmpty() ? h.findEntry(k.equals(NOTE), parse(ref)) : null;
            boolean gone = k.equals(DONE) || k.equals(TASK) && raw == null;
            android.widget.LinearLayout body = new android.widget.LinearLayout(h);
            body.setGravity(android.view.Gravity.CENTER_VERTICAL);
            float d = h.getResources().getDisplayMetrics().density;
            if (k.equals(TASK) || k.equals(DONE)) body.addView(ring(h, gone, gone ? null : v -> {
                String now = h.findEntry(false, parse(ref));
                if (now != null) h.tick(now);
                redraw.run();
            }));
            String text = title;
            Notebook.Entry entry = raw == null ? null : Notebook.Entry.of(raw);
            if (entry != null) text = entry.body.isEmpty() ? entry.title : entry.title + "\n" + entry.body;
            android.widget.TextView t = Hub.label(h, text, 19, Tile.ink);
            if (entry != null && !entry.audio.isEmpty() && entry.body.isEmpty()) { // a memo: its length under the title, small and dim
                android.text.SpannableString said = new android.text.SpannableString(entry.title + "\n" + Memo.length(entry.len + 500));
                int from = entry.title.length() + 1;
                said.setSpan(new android.text.style.RelativeSizeSpan(0.75f), from, said.length(), 0);
                said.setSpan(new android.text.style.ForegroundColorSpan(Tile.dim), from, said.length(), 0);
                t.setText(said);
            }
            t.setTypeface(Ui.face(400));
            t.setPadding(Math.round((k.equals(TASK) || k.equals(DONE) ? 18 : 0) * d), Math.round(10 * d), 0, Math.round(10 * d));
            if (gone) { t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG); t.setTextColor(Tile.dim); }
            else if (k.equals(TASK)) { // its words open it to change, as a tap does in the task list
                t.setOnClickListener(v -> { String now = h.findEntry(false, parse(ref)); if (now != null) h.openEntry(false, now); });
                Ui.pressFade(t);
            }
            body.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
            String link = k.equals(MESSAGE) ? L.t("Ouvrir la conversation") : k.equals(NOTE) ? L.t("Ouvrir les notes")
                    : k.equals(CALL) ? (ref.isEmpty() ? null : L.t("Rappeler")) : L.t("Ouvrir les tâches");
            android.view.View.OnClickListener go = v -> {
                switch (k) {
                    case MESSAGE: h.openChat(detail, ref, ""); break;
                    case NOTE: h.openNotebook(Notebook.NOTES); break;
                    case CALL: h.start(new android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", ref, null)), v); break;
                    default: h.openNotebook(Notebook.TASKS);
                }
            };
            java.util.List<android.view.View> buttons = new java.util.ArrayList<>();
            if (k.equals(NOTE) && entry != null && !entry.audio.isEmpty()) { // a voice memo plays from here, lit while it plays
                boolean on = Memo.playing(entry.audio);
                android.view.View play = round(h, on ? "pause" : "play", on ? L.t("Pause") : L.t("Écouter"), v -> {
                    if (Memo.playing(entry.audio)) Memo.stopPlaying();
                    else if (!Memo.play(h, entry.audio, redraw)) h.toast(L.t("Impossible de lire ce mémo"));
                    redraw.run();
                });
                if (on) Hub.lit(play);
                buttons.add(play);
            }
            if (k.equals(NOTE) && raw != null) { // lit while the bar writes into this note; a second tap leaves that mode
                android.view.View add = round(h, "pencil", L.t("Ajouter à cette note"), v -> { context = context == at ? 0 : at; redraw.run(); });
                if (context == at) Hub.lit(add);
                buttons.add(add);
            }
            if (raw != null) buttons.add(round(h, "trash", k.equals(NOTE) ? L.t("Supprimer la note") : L.t("Supprimer la tâche"), v ->
                    Sheet.delete(h, k.equals(NOTE) ? L.t("Supprimer la note") : L.t("Supprimer la tâche"), L.t("« ") + title + L.t(" » sera supprimée. C'est définitif."), () -> {
                        String now = h.findEntry(k.equals(NOTE), parse(ref));
                        if (now != null) h.dropEntry(k.equals(NOTE), now);
                        set(h, at, "r", "");
                        set(h, at, "gone", true);
                        h.toast(k.equals(NOTE) ? L.t("Note supprimée") : L.t("Tâche supprimée"));
                        redraw.run();
                    })));
            c.removeAllViews();
            c.addView(open(h, c, icon, kind + (detail.isEmpty() || k.equals(TASK) ? "" : " · " + detail), when, body, link, go, buttons));
            c.setOnClickListener(v -> { open.remove(at); if (context == at) context = 0; redraw.run(); });
            c.setContentDescription(kind + ", " + title + ", " + when + L.t(", ouvert"));
            return c;
        }
        c.setOnClickListener(v -> {
            if (!open.remove(at)) open.add(at);
            if (context != 0) context = 0; // touching a card leaves "add to" mode: the bar searches again
            redraw.run();
        });
        c.setContentDescription(kind + ", " + title + ", " + when);
        return c;
    }

    /** The open timer card: header, rule, the time large, its state, rule, Open Clock and round buttons. */
    private static android.view.View timer(Home h, android.widget.LinearLayout card, String kind, String when, String time,
                                           boolean paused, android.view.View.OnClickListener toggle,
                                           android.view.View.OnClickListener stop, long end, Runnable redraw) {
        float d = h.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator px = v -> Math.round(v * d);
        card.setPadding(px.applyAsInt(16), px.applyAsInt(8), px.applyAsInt(12), px.applyAsInt(12));
        android.widget.LinearLayout box = new android.widget.LinearLayout(h);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout top = new android.widget.LinearLayout(h);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(new Today.Icon(h, "timer", true), new android.widget.LinearLayout.LayoutParams(px.applyAsInt(24), px.applyAsInt(24)));
        android.widget.TextView head = Hub.label(h, kind, 13, Tile.dim);
        head.setPadding(px.applyAsInt(14), 0, 0, 0);
        top.addView(head, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Hub.label(h, when, 13, Tile.dim));
        Today.Icon fold = new Today.Icon(h, "up", false);
        fold.tint = Tile.dim;
        fold.setPadding(px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12));
        top.addView(fold, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(44), px.applyAsInt(44)));
        box.addView(top);
        box.addView(rule(h, px.applyAsInt(4)));
        android.widget.TextView big = Hub.label(h, time, 48, Tile.ink);
        big.setTypeface(Ui.face(400));
        big.setFontFeatureSettings("tnum");
        big.setPadding(0, px.applyAsInt(6), 0, 0);
        box.addView(big);
        if (end > 0) tick(big, end, redraw);
        android.widget.TextView state = Hub.label(h, paused ? L.t("En pause") : L.t("En cours"), 15, Tile.dim);
        state.setPadding(0, 0, 0, px.applyAsInt(10));
        box.addView(state);
        box.addView(rule(h, 0));
        android.widget.LinearLayout foot = new android.widget.LinearLayout(h);
        foot.setGravity(android.view.Gravity.CENTER_VERTICAL);
        foot.setPadding(0, px.applyAsInt(10), 0, 0);
        android.widget.LinearLayout clock = new android.widget.LinearLayout(h);
        clock.setGravity(android.view.Gravity.CENTER_VERTICAL);
        clock.setMinimumHeight(px.applyAsInt(48));
        clock.addView(Hub.label(h, L.t("Ouvrir l'Horloge"), 15, Tile.dim));
        Today.Icon out = new Today.Icon(h, "external", false);
        out.tint = Tile.dim;
        out.setPadding(px.applyAsInt(4), px.applyAsInt(4), px.applyAsInt(4), px.applyAsInt(4));
        clock.addView(out, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(26), px.applyAsInt(26)));
        clock.setOnClickListener(v -> h.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS), v));
        foot.addView(clock, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(round(h, paused ? "play" : "pause", paused ? L.t("Reprendre") : L.t("Pause"), toggle));
        foot.addView(round(h, "stop", L.t("Arrêter"), stop));
        box.addView(foot);
        return box;
    }

    /** The set alarm, open: as its draft, with Open Clock and round buttons to turn it off (or on) and remove it. */
    private static android.view.View alarm(Home h, android.widget.LinearLayout card, JSONObject o, String when, Runnable redraw) {
        float d = h.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator px = v -> Math.round(v * d);
        long at = o.optLong("at");
        boolean off = o.optBoolean("off");
        String[] t = o.optString("t").split(":");
        int hh = Integer.parseInt(t[0]), mm = Integer.parseInt(t[1]), days = o.optInt("days");
        String name = o.optString("d");
        android.view.View.OnClickListener clock = v -> h.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), v);
        card.setPadding(px.applyAsInt(16), px.applyAsInt(8), px.applyAsInt(12), px.applyAsInt(12));
        android.widget.LinearLayout box = new android.widget.LinearLayout(h);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout top = new android.widget.LinearLayout(h);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(new Today.Icon(h, "alarm", true), new android.widget.LinearLayout.LayoutParams(px.applyAsInt(24), px.applyAsInt(24)));
        android.widget.TextView head = Hub.label(h, off ? L.t("Alarme · désactivée") : L.t("Alarme"), 13, Tile.dim);
        head.setPadding(px.applyAsInt(14), 0, 0, 0);
        top.addView(head, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Hub.label(h, when, 13, Tile.dim));
        Today.Icon fold = new Today.Icon(h, "up", false);
        fold.tint = Tile.dim;
        fold.setPadding(px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12));
        top.addView(fold, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(44), px.applyAsInt(44)));
        box.addView(top);
        box.addView(rule(h, px.applyAsInt(4)));
        android.widget.LinearLayout time = new android.widget.LinearLayout(h);
        time.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView big = Hub.label(h, String.format(java.util.Locale.ROOT, "%d:%02d", hh, mm), 48, Tile.ink);
        big.setFontFeatureSettings("tnum");
        if (off) big.setAlpha(0.5f);
        time.addView(big, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        Today.Icon pen = new Today.Icon(h, "pencil", false);
        pen.tint = Tile.dim;
        pen.setPadding(px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12));
        pen.setContentDescription(L.t("Modifier dans l'Horloge"));
        pen.setOnClickListener(clock);
        time.addView(pen, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(48), px.applyAsInt(48)));
        box.addView(time);
        boolean today = android.text.format.DateUtils.isToday(parse(o.optString("r")));
        String repeat = days == 0 ? L.t("une fois") : days == 1 ? L.t("en semaine") : L.t("tous les jours");
        box.addView(row(h, "calendar", days == 0 ? (today ? L.t("Aujourd'hui · ") : L.t("Demain · ")) + repeat
                : Character.toUpperCase(repeat.charAt(0)) + repeat.substring(1), clock));
        box.addView(row(h, "pencil", name.isEmpty() ? L.t("Sans nom") : name, clock));
        box.addView(rule(h, px.applyAsInt(4)));
        android.widget.LinearLayout foot = new android.widget.LinearLayout(h);
        foot.setGravity(android.view.Gravity.CENTER_VERTICAL);
        foot.setPadding(0, px.applyAsInt(10), 0, 0);
        android.widget.LinearLayout open = new android.widget.LinearLayout(h);
        open.setGravity(android.view.Gravity.CENTER_VERTICAL);
        open.setMinimumHeight(px.applyAsInt(48));
        open.addView(Hub.label(h, L.t("Ouvrir l'Horloge"), 15, Tile.dim));
        Today.Icon out = new Today.Icon(h, "external", false);
        out.tint = Tile.dim;
        out.setPadding(px.applyAsInt(4), px.applyAsInt(4), px.applyAsInt(4), px.applyAsInt(4));
        open.addView(out, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(26), px.applyAsInt(26)));
        open.setOnClickListener(clock);
        foot.addView(open, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        // The Clock only lets another app dismiss an alarm about to ring: turning one off or deleting it happens there.
        if (off) foot.addView(round(h, "bell", L.t("Réactiver"), v -> { // a line turned off before this rule
            h.setAlarm(hh, mm, name, days);
            set(h, at, "off", false);
            redraw.run();
        }));
        foot.addView(round(h, "trash", L.t("Supprimer"), v -> {
            set(h, at, "r", "0");
            redraw.run();
            if (off) return;
            h.start(new android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), v);
            h.toast(L.t("Supprime-la dans l'Horloge"));
        }));
        box.addView(foot);
        return box;
    }

    private static android.view.View row(Home h, String icon, String text, android.view.View.OnClickListener click) {
        float d = h.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout r = new android.widget.LinearLayout(h);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Math.round(52 * d));
        Today.Icon i = new Today.Icon(h, icon, false);
        i.tint = Tile.dim;
        r.addView(i, new android.widget.LinearLayout.LayoutParams(Math.round(22 * d), Math.round(22 * d)));
        android.widget.TextView t = Hub.label(h, text, 17, Tile.ink);
        t.setPadding(Math.round(12 * d), 0, 0, 0);
        r.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        Today.Icon next = new Today.Icon(h, "next", false);
        next.tint = Tile.dim;
        next.setPadding(Math.round(4 * d), Math.round(4 * d), Math.round(4 * d), Math.round(4 * d));
        r.addView(next, new android.widget.LinearLayout.LayoutParams(Math.round(24 * d), Math.round(24 * d)));
        r.setOnClickListener(click);
        return r;
    }

    /** The open card's frame, shared by tasks, notes, messages and calls: head, rule, body, rule, link ↗ and round buttons. */
    private static android.view.View open(Home h, android.widget.LinearLayout card, String icon, String head, String when,
                                          android.view.View body, String link, android.view.View.OnClickListener go,
                                          java.util.List<android.view.View> buttons) {
        float d = h.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator px = v -> Math.round(v * d);
        card.setPadding(px.applyAsInt(16), px.applyAsInt(8), px.applyAsInt(12), px.applyAsInt(12));
        android.widget.LinearLayout box = new android.widget.LinearLayout(h);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout top = new android.widget.LinearLayout(h);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(new Today.Icon(h, icon, true), new android.widget.LinearLayout.LayoutParams(px.applyAsInt(24), px.applyAsInt(24)));
        android.widget.TextView t = Hub.label(h, head, 13, Tile.dim);
        t.setPadding(px.applyAsInt(14), 0, 0, 0);
        t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Hub.label(h, when, 13, Tile.dim));
        Today.Icon fold = new Today.Icon(h, "up", false);
        fold.tint = Tile.dim;
        fold.setPadding(px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12), px.applyAsInt(12));
        top.addView(fold, new android.widget.LinearLayout.LayoutParams(px.applyAsInt(44), px.applyAsInt(44)));
        box.addView(top);
        box.addView(rule(h, px.applyAsInt(4)));
        box.addView(body);
        if (link == null && buttons.isEmpty()) return box;
        box.addView(rule(h, 0));
        android.widget.LinearLayout foot = new android.widget.LinearLayout(h);
        foot.setGravity(android.view.Gravity.CENTER_VERTICAL);
        foot.setPadding(0, px.applyAsInt(10), 0, 0);
        android.widget.LinearLayout out = new android.widget.LinearLayout(h);
        out.setGravity(android.view.Gravity.CENTER_VERTICAL);
        out.setMinimumHeight(px.applyAsInt(48));
        foot.addView(link != null ? Hub.link(h, link, link, go) : out, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        for (android.view.View b : buttons) foot.addView(b);
        box.addView(foot);
        return box;
    }

    /** A task's round box: an empty ring to tick, or a filled accent disc with its check once done. */
    private static android.view.View ring(Home h, boolean done, android.view.View.OnClickListener tick) {
        float d = h.getResources().getDisplayMetrics().density;
        Today.Icon r = new Today.Icon(h, "check", false);
        r.tint = done ? Tile.onAccent : 0x01000000; // the check shows once done
        int pad = Math.round(5 * d);
        r.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        if (done) bg.setColor(Tile.ACCENT);
        else bg.setStroke(Math.max(2, Math.round(1.6f * d)), Tile.dim);
        android.widget.FrameLayout hit = new android.widget.FrameLayout(h); // 48dp to touch, 22dp drawn: the size of the line's text
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(Math.round(22 * d), Math.round(22 * d), android.view.Gravity.CENTER);
        r.setBackground(bg);
        hit.addView(r, lp);
        hit.setLayoutParams(new android.widget.LinearLayout.LayoutParams(Math.round(48 * d), Math.round(48 * d)));
        hit.setContentDescription(done ? L.t("Faite") : L.t("Cocher"));
        if (tick != null) hit.setOnClickListener(tick);
        return hit;
    }

    private static android.view.View rule(Home h, int top) {
        android.view.View r = new android.view.View(h);
        r.setBackgroundColor(Tile.line);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, Math.max(1, Math.round(h.getResources().getDisplayMetrics().density)));
        lp.topMargin = top;
        r.setLayoutParams(lp);
        return r;
    }

    /** A 56dp round button, a shade lighter than the card. */
    private static android.view.View round(Home h, String icon, String label, android.view.View.OnClickListener click) {
        return Hub.action(h, icon, "", label, click, 56); // universal icons (pause, stop, bell, trash): no word, as the mockups
    }

    /** A running timer counts down on its card, once a second, while the card is shown. */
    private static void tick(android.widget.TextView t, long end, Runnable redraw) {
        t.postDelayed(() -> {
            if (!t.isAttachedToWindow()) return;
            if (end <= System.currentTimeMillis()) { redraw.run(); return; }
            t.setText(left(end));
            tick(t, end, redraw);
        }, (end - System.currentTimeMillis()) % 1000 + 20); // just after the shown second changes, in step with the island
    }

    private static String left(long end) {
        long s = Math.max(0, (end - System.currentTimeMillis() + 999) / 1000);
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static long parse(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }
}
