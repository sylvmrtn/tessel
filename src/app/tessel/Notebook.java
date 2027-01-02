package app.tessel;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Notes or tasks, over the home: a header with a count, search and add, category tabs, and one
 * outlined card per entry with its category icon, label and time. Tasks have two tabs, to do and done, and an optional
 * tag of the user's own (Travail, Courses…).
 */
final class Notebook extends LinearLayout {
    static final String TASKS = "Tâches", NOTES = "Notes";
    static final String ALL = "Tous", TODO = "À faire", DONE = "Terminées";
    /** Categories as {key, label, icon}. */
    static final String[][] NOTE_CATS = {{"perso", "Perso", "home"}, {"travail", "Travail", "briefcase"},
            {"idees", "Idées", "bulb"}, {"journal", "Journal", "book"}};
    /** Tags offered for a new task, besides those already used. */
    static final String[] TAGS = {"Perso", "Travail", "Courses"};

    /** A note or a task, stored as JSON; plain strings from older versions read as a "perso" entry. */
    static final class Entry {
        String title, body = "", cat = "perso";
        /** A voice memo's file (Memo) and its length in ms; "" for a written note. */
        String audio = "";
        long len;
        /** due: the day it is for (its midnight), rem: the Clock alarm set for it; 0: none. pin: a note kept on top. */
        long at, done, due, rem;
        boolean pin;

        static Entry of(String raw) {
            Entry e = new Entry();
            try {
                if (raw.startsWith("{")) {
                    org.json.JSONObject o = new org.json.JSONObject(raw);
                    e.title = o.optString("t");
                    e.body = o.optString("b");
                    e.cat = o.optString("c", "perso");
                    e.at = o.optLong("at");
                    e.done = o.optLong("done");
                    e.due = o.optLong("due");
                    e.rem = o.optLong("rem");
                    e.pin = o.optBoolean("pin");
                    e.audio = o.optString("a");
                    e.len = o.optLong("d");
                    return e;
                }
            } catch (org.json.JSONException ignored) {
            }
            int tab = raw.indexOf('\t'); // the first history format: "millis\ttext"
            if (tab > 0 && raw.substring(0, tab).matches("\\d+")) {
                e.done = Long.parseLong(raw.substring(0, tab));
                raw = raw.substring(tab + 1);
            }
            int nl = raw.indexOf('\n');
            e.title = nl < 0 ? raw : raw.substring(0, nl);
            e.body = nl < 0 ? "" : raw.substring(nl + 1).trim();
            return e;
        }

        static String make(String title, String body, String cat) {
            Entry e = new Entry();
            e.title = title;
            e.body = body;
            e.cat = cat;
            e.at = System.currentTimeMillis();
            return e.json();
        }

        String json() {
            try {
                org.json.JSONObject o = new org.json.JSONObject().put("t", title).put("c", cat).put("at", at);
                if (!body.isEmpty()) o.put("b", body);
                if (done > 0) o.put("done", done);
                if (due > 0) o.put("due", due);
                if (rem > 0) o.put("rem", rem);
                if (pin) o.put("pin", true);
                if (!audio.isEmpty()) o.put("a", audio).put("d", len);
                return o.toString();
            } catch (org.json.JSONException e) {
                return title;
            }
        }

        String words() { return title + " " + body; }
    }

    /** A note's boxes: "- " at a line's start becomes an empty one, a tap on it ticks it. */
    static final char BOX = '\u2610', TICKED = '\u2611';

    /** "2 sur 5" for a note with boxes, else null. */
    static String boxes(String body) {
        int n = 0, on = 0;
        for (String l : body.split("\n")) {
            if (l.isEmpty()) continue;
            if (l.charAt(0) == BOX) n++;
            else if (l.charAt(0) == TICKED) { n++; on++; }
        }
        return n == 0 ? null : on + L.t(" sur ") + n;
    }

    /** Midnight of t's day. */
    static long day(long t) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** The day after: by the calendar, not 24 h, so a clock change can't skip it. */
    static long next(long day) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(day);
        c.add(java.util.Calendar.DATE, 1);
        return day(c.getTimeInMillis());
    }

    /** A task's day, as said: "en retard", "aujourd'hui", "demain", else "lun. 4 janv.". */
    static String dueText(long due) {
        long today = day(System.currentTimeMillis());
        if (due < today) return L.t("en retard");
        if (due == today) return L.t("aujourd'hui");
        if (due == next(today)) return L.t("demain");
        return new SimpleDateFormat("EEE d MMM", L.locale()).format(new Date(due));
    }

    /** "25/12" or "25/12/2027" as that day's midnight (this year's, or next year's once past), else 0. */
    static long parseDay(String s) {
        if (s.trim().matches("\\d{4}")) s = s.trim().substring(0, 2) + "/" + s.trim().substring(2); // 0401, as typed in Germany
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?$").matcher(s.trim());
        if (!m.find()) return 0;
        int d = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
        if (d < 1 || d > 31 || mo < 1 || mo > 12) return 0;
        java.util.Calendar c = java.util.Calendar.getInstance();
        int y = m.group(3) == null ? c.get(java.util.Calendar.YEAR) : Integer.parseInt(m.group(3));
        if (y < 100) y += 2000;
        c.setLenient(false);
        c.clear();
        c.set(y, mo - 1, d);
        try {
            long at = c.getTimeInMillis();
            if (m.group(3) == null && at < day(System.currentTimeMillis())) { c.set(java.util.Calendar.YEAR, y + 1); at = c.getTimeInMillis(); }
            return at;
        } catch (IllegalArgumentException e) { // 31/02
            return 0;
        }
    }

    /** When a reminder at hh:mm next rings: today, or tomorrow once that time has gone. */
    static long nextTime(int hh, int mm) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, hh);
        c.set(java.util.Calendar.MINUTE, mm);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) c.add(java.util.Calendar.DATE, 1);
        return c.getTimeInMillis();
    }

    private final Home home;
    private final boolean notes;
    private final String[][] cats;
    private final float dp;
    private final LinearLayout list, tabs;
    private final TextView count;
    private final EditText find;
    private String tab;
    /** The done tab shows the last week; "Voir les plus anciennes" shows the rest. */
    private boolean older;

    Notebook(Home h, String which) {
        super(h);
        home = h;
        notes = which.equals(NOTES);
        cats = NOTE_CATS;
        dp = h.getResources().getDisplayMetrics().density;
        tab = notes ? ALL : TODO;
        setOrientation(VERTICAL);
        setBackgroundColor(Tile.bg);

        LinearLayout head = new LinearLayout(h);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, px(4), 0, px(14));
        Today.Icon chevron = new Today.Icon(h, "back", false);
        chevron.setPadding(px(10), px(12), px(14), px(12));
        chevron.setOnClickListener(v -> home.closePage());
        chevron.setContentDescription(L.t("Retour"));
        head.addView(chevron, new LayoutParams(px(46), px(48)));
        TextView title = text(notes ? "notes" : L.t("tâches"), 30, Tile.ink, 700);
        head.addView(title);
        count = text("", 13, Tile.dim, 400);
        count.setPadding(px(10), px(6), 0, 0);
        head.addView(count, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        head.addView(round("search", false, v -> toggleFind()), new LayoutParams(px(48), px(48)));
        if (notes) {
            View mic = round("mic", false, v -> record());
            mic.setContentDescription(L.t("Mémo vocal"));
            LayoutParams ml = new LayoutParams(px(48), px(48));
            ml.leftMargin = px(10);
            head.addView(mic, ml);
        }
        View plus = round("plus", true, v -> edit(null));
        LayoutParams pl = new LayoutParams(px(48), px(48));
        pl.leftMargin = px(10);
        head.addView(plus, pl);
        addView(head);

        find = new EditText(h);
        find.setHint(notes ? L.t("Chercher une note") : L.t("Chercher une tâche"));
        find.setSingleLine();
        find.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        find.setTextColor(Tile.ink);
        find.setHintTextColor(Tile.dim);
        find.setBackground(Tile.outline(px(22), 0));
        find.setPadding(px(18), px(10), px(18), px(10));
        find.setVisibility(GONE);
        find.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { fill(); }
        });
        LayoutParams fl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        fl.bottomMargin = px(12);
        addView(find, fl);

        tabs = new LinearLayout(h);
        addView(tabs);

        ScrollView scroll = new ScrollView(h);
        scroll.setClipToPadding(false);
        list = new LinearLayout(h);
        list.setOrientation(VERTICAL);
        list.setPadding(0, px(6), 0, px(40));
        scroll.addView(list);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        fill();
    }

    private int px(float v) { return Math.round(v * dp); }

    private List<String> store() { return notes ? Home.notes : Home.tasks; }

    /** Rebuilds the tabs, the count and the cards. */
    private void fill() {
        tabs.removeAllViews();
        List<String> names = new ArrayList<>();
        if (notes) {
            names.add(ALL);
            for (String[] c : cats) names.add(c[1]);
            names.addAll(ownCats());
        } else {
            names.add(TODO);
            names.add(DONE);
        }
        tabs.addView(Tabs.make(home, names.toArray(new String[0]), tab, n -> { tab = n; fill(); }),
                new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        int n = store().size();
        count.setText(n + (notes ? (n > 1 ? " notes" : " note") : L.t(" à faire")));

        list.removeAllViews();
        if (notes && Memo.recording()) list.addView(recordingCard());
        String q = find.getText().toString().trim().toLowerCase(Locale.ROOT);
        boolean past = tab.equals(DONE);
        List<String> from = new ArrayList<>(past ? home.doneTasks() : store());
        // Stable sorts: the newest first stays within each group.
        if (notes) from.sort((a, b) -> Boolean.compare(Entry.of(b).pin, Entry.of(a).pin)); // pinned on top
        else if (!past) from.sort(java.util.Comparator.comparingLong(r -> { long d = Entry.of(r).due; return d == 0 ? Long.MAX_VALUE : d; }));
        long week = System.currentTimeMillis() - 7 * DateUtils.DAY_IN_MILLIS;
        int shown = 0, hidden = 0;
        for (String raw : from) {
            Entry e = Entry.of(raw);
            if (notes && !tab.equals(ALL) && !label(e.cat).equals(tab)) continue;
            if (!q.isEmpty() && !e.words().toLowerCase(Locale.ROOT).contains(q)) continue;
            if (past && !older && q.isEmpty() && e.done > 0 && e.done < week) { hidden++; continue; }
            list.addView(card(raw, e, past));
            shown++;
        }
        if (shown == 0 && !(notes && Memo.recording())) list.addView(empty(q.isEmpty() ? (past ? L.t("aucune tâche faite") : notes ? L.t("aucune note") : L.t("rien à faire"))
                : L.t("aucun résultat"), q.isEmpty() && !past));
        if (hidden > 0) {
            TextView more = text(L.t("Voir les plus anciennes (") + hidden + ")", 14, Tile.dim, 500);
            more.setGravity(Gravity.CENTER);
            more.setMinHeight(px(48));
            more.setOnClickListener(v -> { older = true; fill(); });
            list.addView(more);
        }
        if (past && shown > 0) {
            TextView clear = text(L.t("Vider l'historique"), 14, Tile.dim, 500);
            clear.setGravity(Gravity.CENTER);
            clear.setPadding(0, px(18), 0, px(6));
            clear.setOnClickListener(v -> Sheet.delete(home, L.t("Supprimer l'historique"),
                    L.t("Les ") + home.doneTasks().size() + L.t(" tâches terminées seront supprimées. C'est définitif."), () -> { home.clearDone(); fill(); }));
            list.addView(clear);
        }
    }

    /** Nothing to show: its icon, what, and how the bar fills it, low, where the thumb is. */
    private View empty(String what, boolean hint) {
        LinearLayout e = new LinearLayout(home);
        e.setOrientation(VERTICAL);
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.setPadding(px(24), px(140), px(24), 0);
        Today.Icon i = new Today.Icon(home, notes ? "note" : "task", false);
        i.tint = Tile.dim;
        e.addView(i, new LayoutParams(px(28), px(28)));
        TextView t = text(what, 15, Tile.dim, 500);
        t.setPadding(0, px(12), 0, 0);
        t.setGravity(Gravity.CENTER);
        e.addView(t);
        if (hint) {
            TextView h = text(notes ? L.t("!texte dans la barre, pour une note en vitesse") : L.t("-texte dans la barre, :18h pour un rappel"), 13, Tile.dim, 400);
            h.setGravity(Gravity.CENTER);
            h.setAlpha(0.7f);
            h.setPadding(0, px(4), 0, 0);
            e.addView(h);
        }
        return e;
    }

    /** One entry: its category icon (or a ring to tick, for a task), title, a line under it, the category and time. */
    private View card(String raw, Entry e, boolean past) {
        LinearLayout c = new LinearLayout(home);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(14), px(12), px(14), px(12));
        c.setBackground(Tile.outline(px(14), 0));
        if (notes && !e.audio.isEmpty()) { // a memo: its play button where the category's icon is
            boolean on = Memo.playing(e.audio);
            View play = small(on ? "pause" : "play", on);
            play.setContentDescription(on ? L.t("Pause") : L.t("Écouter"));
            play.setOnClickListener(v -> {
                if (Memo.playing(e.audio)) Memo.stopPlaying();
                else if (!Memo.play(home, e.audio, () -> post(this::fill))) home.toast(L.t("Impossible de lire ce mémo"));
                fill();
            });
            LayoutParams pl = new LayoutParams(px(40), px(40));
            pl.leftMargin = -px(8);
            pl.rightMargin = -px(8);
            c.addView(play, pl);
        } else if (notes) {
            c.addView(new Today.Icon(home, icon(e.cat), true), new LayoutParams(px(20), px(20)));
        } else {
            Check box = new Check(home, past);
            box.setOnClickListener(v -> { if (past) home.untick(raw); else home.tick(raw); fill(); });
            box.setContentDescription(past ? L.t("Décocher") : L.t("Cocher"));
            box.setPadding(px(2), px(2), px(2), px(2));
            c.addView(box, new LayoutParams(px(24), px(24)));
        }
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(VERTICAL);
        words.setPadding(px(12), 0, px(8), 0);
        TextView t = text(e.title, 16, past ? Tile.dim : Tile.ink, 600);
        if (notes) { t.setSingleLine(); t.setEllipsize(TextUtils.TruncateAt.END); } // a task has no body: its whole title shows, wrapped
        if (past) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        words.addView(t);
        String box = notes ? boxes(e.body) : null;
        String sub = box != null ? box : notes ? Marks.plain(e.body.split("\n")[0]) : null;
        if (notes && !e.audio.isEmpty() && TextUtils.isEmpty(sub)) sub = Memo.length(e.len + 500);
        if (!TextUtils.isEmpty(sub)) {
            TextView s = text(sub, 13, Tile.dim, 400);
            s.setSingleLine();
            s.setEllipsize(TextUtils.TruncateAt.END);
            s.setPadding(0, px(2), 0, 0);
            words.addView(s);
        }
        c.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        String tag = notes ? label(e.cat) : L.t(tag(e.cat));
        if (!tag.isEmpty()) {
            c.addView(text(tag, 12, Tile.dim, 600));
        }
        if (!notes && !past && e.due > 0) { // a task's day in place of when it was written, red once it is today or late
            String said = dueText(e.due) + (e.rem > System.currentTimeMillis() ? " · " + new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(e.rem)) : "");
            TextView at = text(said, 12, e.due <= day(System.currentTimeMillis()) ? Tile.accentInk : Tile.dim, 500);
            at.setPadding(px(8), 0, 0, 0);
            c.addView(at);
        } else {
            long when = past ? e.done : e.at;
            if (when > 0) {
                TextView at = text(time(when), 12, Tile.dim, 400);
                at.setPadding(px(8), 0, 0, 0);
                c.addView(at);
            }
        }
        if (notes && e.pin) {
            Today.Icon star = new Today.Icon(home, "star", true);
            star.setContentDescription(L.t("Épinglée"));
            LayoutParams sl = new LayoutParams(px(14), px(14));
            sl.leftMargin = px(8);
            c.addView(star, sl);
        }
        c.setOnClickListener(v -> { if (!past) edit(raw); });
        if (!notes && !past) { Ui.longClick(c, v -> { home.tick(raw); fill(); return true; }); Ui.hold(c, false); }
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        c.setLayoutParams(lp);
        return c;
    }

    /** "19:54" today, "lun." this week, "12 déc." before. */
    private static String time(long at) {
        if (DateUtils.isToday(at)) return new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(at));
        String f = System.currentTimeMillis() - at < 6 * DateUtils.DAY_IN_MILLIS ? "EEE" : "d MMM";
        return new SimpleDateFormat(f, L.locale()).format(new Date(at));
    }

    /** A note's category or a task's tag, as written. */
    static String detail(boolean note, String cat) {
        if (!note) return tag(cat);
        for (String[] c : NOTE_CATS) if (c[0].equals(cat)) return c[1];
        return cat == null || cat.isEmpty() ? NOTE_CATS[0][1] : cat; // a category of the user's own: its name is its key
    }

    private String label(String key) {
        for (String[] c : cats) if (c[0].equals(key)) return L.t(c[1]);
        return key == null || key.isEmpty() ? L.t(cats[0][1]) : key;
    }

    private String icon(String key) {
        for (String[] c : cats) if (c[0].equals(key)) return c[2];
        return key == null || key.isEmpty() ? cats[0][2] : "note";
    }

    /** The user's own note categories, in use. */
    private List<String> ownCats() {
        java.util.LinkedHashSet<String> own = new java.util.LinkedHashSet<>();
        for (String raw : Home.notes) {
            String k = Entry.of(raw).cat;
            boolean known = k.isEmpty();
            for (String[] c : cats) if (c[0].equals(k)) known = true;
            if (!known) own.add(k);
        }
        return new ArrayList<>(own);
    }

    private void toggleFind() {
        boolean show = find.getVisibility() != VISIBLE;
        find.setVisibility(show ? VISIBLE : GONE);
        android.view.inputmethod.InputMethodManager im = home.getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (show) { find.requestFocus(); im.showSoftInput(find, 0); }
        else { find.setText(""); im.hideSoftInputFromWindow(find.getWindowToken(), 0); }
    }

    /** Writes a new entry (raw null) or edits one: title, the text of a note, and its category; delete if it exists. */
    void edit(String raw) { edit(raw, ""); }

    /** fresh: a new entry's title, already typed in the bar. */
    void edit(String raw, String fresh) {
        Entry e = raw == null ? null : Entry.of(raw);
        String[] cat = {e != null ? (notes ? e.cat : tag(e.cat)) : !notes ? "" : !tab.equals(ALL) ? keyOf(tab) : cats[0][0]};
        LinearLayout form = new LinearLayout(home);
        form.setOrientation(VERTICAL);
        EditText title = field(notes ? L.t("Titre") : L.t("Tâche"), e != null ? e.title : fresh, false);
        if (!notes) { title.setMaxLines(6); title.setHorizontallyScrolling(false); } // a long task wraps while edited, Enter stays the keyboard action
        form.addView(title);
        EditText body = null;
        if (notes) {
            body = field(L.t("Écris ici, - pour une case à cocher"), e != null ? e.body : "", true);
            boxes(body);
            Marks.live(body);
            form.addView(body);
            form.addView(tools(body));
        }
        LinearLayout chips = new LinearLayout(home);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(0, px(12), 0, px(4));
        boolean[] pin = {e != null && e.pin};
        if (notes) {
            View star = iconChip("star", L.t("Épingler"), null);
            star.setOnClickListener(v -> { pin[0] = !pin[0]; light(star, pin[0]); });
            light(star, pin[0]);
            chips.addView(star);
            for (String[] c : cats) chip(chips, c[0], L.t(c[1]), cat, true);
            List<String> own = ownCats();
            if (!cat[0].isEmpty() && !own.contains(cat[0]) && !isDefault(cat[0])) own.add(cat[0]);
            for (String c : own) chip(chips, c, c, cat, true);
        } else for (String t : tags(cat[0])) chip(chips, t, L.t(t), cat, false);
        // One of the user's own: a tag for a task, a category for a note.
        View more = iconChip("plus", notes ? L.t("Nouvelle catégorie") : L.t("Nouveau tag"), null);
        more.setOnClickListener(v -> Sheet.ask(home, notes ? L.t("Nouvelle catégorie") : L.t("Nouveau tag"), L.t("Nom"), "", 24, L.t("Ajouter"), name -> {
            if (name.isEmpty()) return;
            String t = name.substring(0, 1).toUpperCase(L.locale()) + name.substring(1);
            cat[0] = t;
            chips.removeView(more);
            chip(chips, t, t, cat, notes);
            chips.addView(more);
            paint(chips, cat[0]);
        }, null, null));
        chips.addView(more);
        paint(chips, cat[0]);
        HorizontalScrollView cs = new HorizontalScrollView(home);
        cs.setHorizontalScrollBarEnabled(false);
        cs.addView(chips);
        form.addView(cs);

        // A task's day and reminder: today, tomorrow or a date; a time sets the Clock's alarm for it.
        String[] due = {""};
        long[] dueAt = {e != null ? e.due : 0}, remAt = {e != null && e.rem > System.currentTimeMillis() ? e.rem : 0};
        LinearLayout when = new LinearLayout(home);
        when.setGravity(Gravity.CENTER_VERTICAL);
        if (!notes) {
            long today = day(System.currentTimeMillis());
            due[0] = dueAt[0] == 0 ? "" : dueAt[0] == today ? "today" : dueAt[0] == next(today) ? "tomorrow" : "date";
            chip(when, "today", L.t("Aujourd'hui"), due, false);
            chip(when, "tomorrow", L.t("Demain"), due, false);
            TextView date = chip(when, "date", due[0].equals("date") ? dueText(dueAt[0]) : L.t("Date"), due, false);
            for (int k = 0; k < 2; k++) { // today or tomorrow: the date chip says "Date" again
                View day = when.getChildAt(k);
                day.setOnClickListener(v -> { due[0] = due[0].equals(v.getTag()) ? "" : (String) v.getTag(); date.setText(L.t("Date")); paint(when, due[0]); });
            }
            date.setOnClickListener(v -> {
                if (due[0].equals("date")) { due[0] = ""; date.setText(L.t("Date")); paint(when, ""); return; }
                Sheet.ask(home, L.t("Pour quel jour ?"), "25/12", "", 10, L.t("Choisir"), typed -> {
                    long d = parseDay(typed);
                    if (d == 0) { home.toast(L.t("Date incomprise, par exemple 25/12")); return; }
                    dueAt[0] = d;
                    due[0] = "date";
                    date.setText(dueText(d));
                    paint(when, "date");
                }, null, null).setInputType(InputType.TYPE_CLASS_DATETIME);
            });
            TextView rem = chip(when, "rem", remAt[0] > 0 ? remText(remAt[0], dueAt[0]) : L.t("Rappel"), new String[1], false);
            rem.setTag(null); // lit by its own state, not the day's
            Runnable lightRem = () -> { boolean on = remAt[0] > 0; rem.setSelected(on); rem.setTextColor(on ? Tile.ink : Tile.dim);
                rem.setTypeface(Ui.face(on ? 600 : 500)); rem.setBackground(new android.graphics.drawable.InsetDrawable(on ? plate() : Tile.outline(px(14), 0), 0, px(8), 0, px(8)));
                rem.setPadding(px(14), 0, px(14), 0); };
            rem.setOnClickListener(v -> {
                if (remAt[0] > 0) { remAt[0] = 0; rem.setText(L.t("Rappel")); lightRem.run(); return; }
                Sheet.ask(home, L.t("Rappel, quand ?"), L.t("18h30, ou 04/01 9h"), "", 20, L.t("Choisir"), typed -> {
                    String t = typed.trim();
                    long now = System.currentTimeMillis(), day0 = day(now);
                    When.Parsed w = When.parse("x " + t, now); // "04/01 9h", "0401 9h", "lundi 14h"
                    long at;
                    if (t.matches("(?i)\\d{1,2}([h:.]\\d{2}|h)?\\s*(am|pm)?") || w == null && Home.alarmTime(t) != null) {
                        int[] hm = Home.alarmTime(t); // an hour alone: on the day the task already has, else the next one
                        if (hm == null) { home.toast(L.t("Heure incomprise, par exemple 18h30")); return; }
                        long on = due[0].equals("today") ? day0 : due[0].equals("tomorrow") ? next(day0) : due[0].equals("date") ? dueAt[0] : 0;
                        at = on > 0 ? at(on, hm[0], hm[1]) : nextTime(hm[0], hm[1]);
                        if (at <= now) { home.toast(L.t("Cette heure est déjà passée")); return; }
                    } else if (w != null && w.rem > 0) {
                        at = w.rem; // the day comes with it: the task is for that day
                        dueAt[0] = w.due;
                        due[0] = w.due == day0 ? "today" : w.due == next(day0) ? "tomorrow" : "date";
                        date.setText(due[0].equals("date") ? dueText(w.due) : L.t("Date"));
                        paint(when, due[0]);
                    } else { home.toast(L.t("Jour et heure incompris, par exemple 04/01 9h")); return; }
                    remAt[0] = at;
                    rem.setText(remText(at, due[0].equals("today") ? day0 : due[0].equals("tomorrow") ? next(day0) : dueAt[0]));
                    lightRem.run();
                }, null, null);
            });
            paint(when, due[0]);
            lightRem.run();
            HorizontalScrollView ws = new HorizontalScrollView(home);
            ws.setHorizontalScrollBarEnabled(false);
            ws.addView(when);
            form.addView(ws);
        }
        EditText b = body;
        Sheet d = home.dialog().setTitle(e == null ? (notes ? L.t("Nouvelle note") : L.t("Nouvelle tâche")) : null)
                .setView(form)
                .setPositiveButton(L.t("Enregistrer"), (dl, i) -> {
                    String t = title.getText().toString().trim(), x = b == null ? "" : b.getText().toString().trim();
                    if (t.isEmpty() && !x.isEmpty()) { int nl = x.indexOf('\n'); t = nl < 0 ? x : x.substring(0, nl); x = nl < 0 ? "" : x.substring(nl + 1).trim(); }
                    if (t.isEmpty()) return;
                    Entry n = e != null ? e : Entry.of(Entry.make(t, x, cat[0]));
                    n.title = t;
                    n.body = x;
                    n.cat = cat[0];
                    n.pin = notes && pin[0];
                    if (!notes) {
                        long today = day(System.currentTimeMillis());
                        n.due = due[0].equals("today") ? today : due[0].equals("tomorrow") ? next(today) : due[0].equals("date") ? dueAt[0] : 0;
                        long was = e != null ? e.rem : 0;
                        n.rem = remAt[0];
                        if (n.rem > 0 && n.due == 0) n.due = day(n.rem); // a reminder is for its day
                        else if (n.rem > 0 && day(n.rem) != n.due) { // the day changed after: the reminder follows it, at its hour
                            java.util.Calendar r = java.util.Calendar.getInstance();
                            r.setTimeInMillis(n.rem);
                            long moved = at(n.due, r.get(java.util.Calendar.HOUR_OF_DAY), r.get(java.util.Calendar.MINUTE));
                            if (moved > System.currentTimeMillis()) n.rem = moved;
                        }
                        if (n.rem > 0 && n.rem != was) home.remind(n.rem, t);
                        if (n.rem != was) home.unremind(was); // moved or cleared: the old alarm would still ring
                    }
                    if (e == null) home.addEntry(notes, n.json());
                    else home.changeEntry(notes, raw, n.json());
                    fill();
                })
                .setNeutralButton(L.t("Annuler"), null);
        if (e != null) d.setNegativeButton(L.t("Supprimer"), (dl, i) -> Sheet.delete(home, notes ? L.t("Supprimer la note") : L.t("Supprimer la tâche"),
                L.t("« ") + e.title + L.t(" » sera supprimée. C'est définitif."), () -> { home.dropEntry(notes, raw); fill(); }));
        android.app.Dialog dlg = d.create();
        dlg.show();
        (e == null && fresh.isEmpty() || !notes ? title : body).requestFocus();
    }

    /** hh:mm on that day. */
    static long at(long day, int hh, int mm) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(day);
        c.set(java.util.Calendar.HOUR_OF_DAY, hh);
        c.set(java.util.Calendar.MINUTE, mm);
        return c.getTimeInMillis();
    }

    /** "18:30" on the task's own day (the date chip says it) or today, else "demain 09:00", "lun. 4 janv. 09:00". */
    private static String remText(long at, long due) {
        return day(at) == due || day(at) == day(System.currentTimeMillis()) ? clock(at) : dueText(day(at)) + " " + clock(at);
    }

    private static String clock(long at) { return new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(at)); }

    private boolean isDefault(String key) {
        for (String[] c : cats) if (c[0].equals(key)) return true;
        return false;
    }

    /**
     * A note's boxes in its field: "- " typed at a line's start becomes an empty box, and a tap on a box ticks or
     * unticks it. The boxes are plain characters, so the note stays plain text.
     */
    private void boxes(EditText f) {
        f.addTextChangedListener(new TextWatcher() {
            boolean busy;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                if (busy) return;
                busy = true;
                for (int i = 0; i + 1 < s.length(); i++)
                    if ((i == 0 || s.charAt(i - 1) == '\n') && s.charAt(i) == '-' && s.charAt(i + 1) == ' ') s.replace(i, i + 1, String.valueOf(BOX));
                busy = false;
            }
        });
        f.setOnTouchListener((v, ev) -> {
            if (ev.getAction() != android.view.MotionEvent.ACTION_UP) return false;
            int at = f.getOffsetForPosition(ev.getX(), ev.getY());
            Editable s = f.getText();
            if (at < 0 || s == null) return false;
            int start = at == 0 ? 0 : android.text.TextUtils.lastIndexOf(s, '\n', at - 1) + 1;
            if (start >= s.length() || at - start > 1) return false;
            char c = s.charAt(start);
            if (c != BOX && c != TICKED) return false;
            s.replace(start, start + 1, String.valueOf(c == BOX ? TICKED : BOX));
            Ui.buzz(f, android.view.HapticFeedbackConstants.CLOCK_TICK);
            return true;
        });
    }

    /**
     * Under a note's text: bold, italic, struck, heading, bullets, numbers and boxes, one tap each on the selection or
     * the line. They never take the focus, so the keyboard stays up and the cursor where it was.
     */
    private View tools(EditText body) {
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(6), 0, 0);
        row.addView(letter("B", Typeface.BOLD, 0, L.t("Gras"), v -> Marks.wrap(body, Marks.BOLD)));
        row.addView(letter("I", Typeface.ITALIC, 0, L.t("Italique"), v -> Marks.wrap(body, Marks.ITALIC)));
        row.addView(letter("S", Typeface.NORMAL, Paint.STRIKE_THRU_TEXT_FLAG, L.t("Barré"), v -> Marks.wrap(body, Marks.STRIKE)));
        row.addView(letter("T", Typeface.BOLD, 0, L.t("Titre"), v -> Marks.line(body, Marks.HEAD)));
        row.addView(glyph("list", L.t("Liste à puces"), v -> Marks.line(body, Marks.BULLET)));
        row.addView(letter("1.", Typeface.BOLD, 0, L.t("Liste numérotée"), v -> Marks.line(body, "1. ")));
        row.addView(glyph("checklist", L.t("Case à cocher"), v -> Marks.line(body, BOX + " ")));
        HorizontalScrollView s = new HorizontalScrollView(home);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(row);
        return s;
    }

    /** A tool drawn as its letter, set the way it formats (B bold, I italic, S struck). */
    private View letter(String l, int style, int flags, String say, OnClickListener click) {
        TextView t = text(l, l.equals("T") ? 18 : 16, Tile.ink, 500);
        t.setTypeface(Ui.face(style == Typeface.BOLD ? 700 : 500), style == Typeface.ITALIC ? Typeface.ITALIC : Typeface.NORMAL);
        if (flags != 0) t.setPaintFlags(t.getPaintFlags() | flags);
        t.setGravity(Gravity.CENTER);
        return tool(t, say, click);
    }

    private View glyph(String icon, String say, OnClickListener click) {
        Today.Icon i = new Today.Icon(home, icon, false);
        i.setPadding(px(13), px(13), px(13), px(13));
        return tool(i, say, click);
    }

    private View tool(View v, String say, OnClickListener click) {
        v.setContentDescription(say);
        v.setFocusable(false); // the note's field keeps the focus and its selection
        v.setOnClickListener(x -> { Ui.buzz(x, android.view.HapticFeedbackConstants.CLOCK_TICK); click.onClick(x); });
        v.setBackground(new android.graphics.drawable.InsetDrawable(Tile.outline(px(12), 0), px(2), px(4), px(2), px(4)));
        LayoutParams lp = new LayoutParams(px(46), px(48));
        lp.rightMargin = px(4);
        v.setLayoutParams(lp);
        return v;
    }

    /** A chip that is an icon: the star to pin, the "+" for a tag of one's own. */
    private View iconChip(String icon, String say, OnClickListener click) {
        Today.Icon i = new Today.Icon(home, icon, false);
        i.tint = Tile.dim;
        i.setPadding(px(14), px(16), px(14), px(16));
        i.setBackground(new android.graphics.drawable.InsetDrawable(Tile.outline(px(14), 0), 0, px(8), 0, px(8)));
        i.setContentDescription(say);
        if (click != null) i.setOnClickListener(click);
        LayoutParams lp = new LayoutParams(px(48), px(48));
        lp.rightMargin = px(8);
        i.setLayoutParams(lp);
        return i;
    }

    private void light(View chip, boolean on) {
        ((Today.Icon) chip).tint = on ? Tile.ACCENT : Tile.dim;
        chip.setSelected(on);
        chip.setBackground(new android.graphics.drawable.InsetDrawable(on ? plate() : Tile.outline(px(14), 0), 0, px(8), 0, px(8)));
        chip.invalidate();
    }

    private String keyOf(String label) {
        for (String[] c : cats) if (c[1].equals(label)) return c[0];
        return cats[0][0];
    }

    /** A choice chip; for a task's tag, a tap on the chosen one clears it (a tag is optional). */
    private TextView chip(LinearLayout row, String key, String label, String[] cat, boolean required) {
        TextView chip = text(label, 13, Tile.ink, 500);
        chip.setPadding(px(12), 0, px(12), 0);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(px(48)); // a 48 dp target; the chip drawn 32 dp inside it (paint)
        chip.setTag(key);
        chip.setOnClickListener(v -> { cat[0] = !required && key.equals(cat[0]) ? "" : key; paint(row, cat[0]); });
        LayoutParams cl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        cl.rightMargin = px(8);
        row.addView(chip, cl);
        return chip;
    }

    private void paint(LinearLayout row, String on) {
        for (int i = 0; i < row.getChildCount(); i++) {
            if (!(row.getChildAt(i) instanceof TextView) || row.getChildAt(i).getTag() == null) continue; // the icon chips
            TextView c = (TextView) row.getChildAt(i);
            boolean sel = c.getTag().equals(on);
            // The chosen one on a lighter plate, as the réglages' segments: red stays rare. TalkBack hears "sélectionné".
            c.setTextColor(sel ? Tile.ink : Tile.dim);
            c.setTypeface(Ui.face(sel ? 600 : 500));
            c.setSelected(sel);
            android.graphics.drawable.Drawable bg = sel ? plate() : Tile.outline(px(14), 0);
            c.setBackground(new android.graphics.drawable.InsetDrawable(bg, 0, px(8), 0, px(8)));
            c.setPadding(px(14), 0, px(14), 0); // a background resets the padding: the words inside the pill
        }
    }

    private android.graphics.drawable.Drawable plate() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Tile.mix(Tile.ink, Tile.tile, 0.14f));
        g.setCornerRadius(px(14));
        return g;
    }

    /** A task's tag as shown: the first versions stored "perso"-style keys. */
    private static String tag(String cat) {
        if (cat == null || cat.isEmpty()) return "";
        for (String t : TAGS) if (t.equalsIgnoreCase(cat)) return t;
        return cat;
    }

    /** The tags to offer: the defaults, every tag in use, and the task's own. */
    private List<String> tags(String own) {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(java.util.Arrays.asList(TAGS));
        for (String raw : Home.tasks) { String t = tag(Entry.of(raw).cat); if (!t.isEmpty()) all.add(t); }
        for (String raw : home.doneTasks()) { String t = tag(Entry.of(raw).cat); if (!t.isEmpty()) all.add(t); }
        if (!own.isEmpty()) all.add(own);
        return new ArrayList<>(all);
    }

    private EditText field(String hint, String value, boolean multi) {
        EditText e = Sheet.field(home, hint, value, multi);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        e.setLayoutParams(lp);
        return e;
    }

    /** A round header button: outlined, or filled in the accent. */
    // ---------- Voice memos ----------

    /** The mic: starts a memo, once Android lets Tessel use the microphone (its own dialog, asked here). */
    void record() {
        if (Memo.recording()) return;
        if (home.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            home.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 7);
            return;
        }
        if (!Memo.start(home)) { home.toast(L.t("Micro indisponible")); return; }
        Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
        announceForAccessibility(L.t("Enregistrement"));
        fill();
    }

    /** Stops and keeps the memo as a note, in the category shown. */
    private void keep() {
        String[] got = Memo.stop();
        if (got == null) { fill(); return; }
        Entry e = Entry.of(Entry.make(L.t("Mémo vocal"), "", !tab.equals(ALL) ? keyOf(tab) : cats[0][0]));
        e.audio = got[0];
        e.len = Long.parseLong(got[1]);
        home.addEntry(true, e.json());
        Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
        fill();
    }

    /** While it records: a red dot, the time so far, stop (keeps it) and a cross (throws it away). */
    private View recordingCard() {
        LinearLayout c = new LinearLayout(home);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(16), px(6), px(6), px(6));
        c.setBackground(Tile.outline(px(14), 0));
        View dot = new View(home);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Tile.ACCENT);
        dot.setBackground(g);
        c.addView(dot, new LayoutParams(px(10), px(10)));
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(dot, ALPHA, 1f, 0.25f);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) { // breathes while the mic is open
            a.setDuration(700);
            a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            a.start();
        }
        TextView time = text(Memo.length(Memo.elapsed()), 17, Tile.ink, 600);
        time.setFontFeatureSettings("tnum");
        time.setPadding(px(12), 0, 0, 0);
        c.addView(time, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!Memo.recording() || !time.isAttachedToWindow()) { a.cancel(); return; } // else it runs on, unseen, for good
                time.setText(Memo.length(Memo.elapsed()));
                time.postDelayed(this, 250);
            }
        };
        time.post(tick);
        View cancel = small("close", false);
        cancel.setContentDescription(L.t("Annuler le mémo"));
        cancel.setOnClickListener(v -> { Memo.cancel(); fill(); });
        c.addView(cancel, new LayoutParams(px(48), px(48)));
        View stop = round("stop", true, v -> keep());
        stop.setContentDescription(L.t("Arrêter et garder"));
        LayoutParams sl = new LayoutParams(px(44), px(44));
        sl.leftMargin = px(4);
        c.addView(stop, sl);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        c.setLayoutParams(lp);
        return c;
    }

    /** A bare icon button, 48 dp to touch; lit draws it in the accent. */
    private View small(String icon, boolean lit) {
        FrameLayout b = new FrameLayout(home);
        Today.Icon ic = new Today.Icon(home, icon, false);
        if (lit) ic.tint = Tile.accentInk;
        b.addView(ic, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        b.setMinimumWidth(px(48));
        b.setMinimumHeight(px(48));
        return b;
    }

    /** Leaving the notes never loses a memo: one still recording is kept, and playback stops. */
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (notes && Memo.recording()) keep();
        Memo.stopPlaying();
    }

    private View round(String icon, boolean filled, OnClickListener click) {
        FrameLayout b = new FrameLayout(home);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(filled ? Tile.ACCENT : 0);
        g.setStroke(Math.max(1, Math.round(dp)), filled ? Tile.ACCENT : Tile.line);
        b.setBackground(filled || !Tile.soft ? g : Tile.outline(px(99), 0));
        View i;
        Today.Icon ic = new Today.Icon(home, icon, false);
        if (filled) ic.tint = Tile.onAccent;
        i = ic;
        b.addView(i, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        b.setContentDescription(icon.equals("plus") ? L.t("Ajouter") : L.t("Chercher"));
        b.setOnClickListener(click);
        return b;
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        t.setTypeface(Ui.face(weight));
        return t;
    }

    /** The tick box: an empty ring, or a ring filled in the accent with a check. */
    private static final class Check extends View {
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Check(android.content.Context c, boolean on) {
            super(c);
            this.on = on;
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = (getWidth() - getPaddingLeft() - getPaddingRight()) / 2f - d;
            p.setStrokeWidth(1.6f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setColor(on ? Tile.ACCENT : Tile.dim);
            c.drawCircle(cx, cy, r, p);
            if (!on) return;
            p.setStyle(Paint.Style.STROKE);
            p.setColor(Tile.bg);
            android.graphics.Path tick = new android.graphics.Path();
            tick.moveTo(cx - r * 0.45f, cy + r * 0.02f);
            tick.lineTo(cx - r * 0.1f, cy + r * 0.38f);
            tick.lineTo(cx + r * 0.48f, cy - r * 0.34f);
            c.drawPath(tick, p);
        }
    }
}
