package app.tessel;

import android.content.Intent;
import android.net.Uri;
import android.graphics.drawable.GradientDrawable;
import android.provider.AlarmClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The home screen's drafts: the alarm, the task, the timer and the choices the bar turns a command into. See HomeBase.
 */
public abstract class HomeDrafts extends HomeBase {
    Today today;

    // ---------- The alarm draft ----------

    /** "7h30", "7:30", "19h", "7h30pm", "730" at the start, then the alarm's name. */
    static final String ALARM_TIME = "^(\\d{1,2})(?:[h:.]?(\\d{2})|h)?\\s*(am|pm)?(?=\\s|$)";
    /** The draft's repetition, cycled by its day row: once, weekdays, every day. */
    int alarmDays;

    /** Sets (or turns back on) the Clock's alarm; days 0: once, 1: weekdays, 2: every day. */
    void setAlarm(int hh, int mm, String name, int days) {
        Intent set = new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hh)
                .putExtra(AlarmClock.EXTRA_MINUTES, mm).putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        if (!name.isEmpty()) set.putExtra(AlarmClock.EXTRA_MESSAGE, name);
        if (days > 0) {
            java.util.ArrayList<Integer> d = new java.util.ArrayList<>(java.util.Arrays.asList(
                    Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY));
            if (days == 2) { d.add(Calendar.SATURDAY); d.add(Calendar.SUNDAY); }
            set.putExtra(AlarmClock.EXTRA_DAYS, d);
        }
        start(set, null);
    }

    static int[] alarmTime(String rest) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(ALARM_TIME, java.util.regex.Pattern.CASE_INSENSITIVE).matcher(rest.trim());
        if (!m.find()) return null;
        int h = Integer.parseInt(m.group(1)), min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (m.group(3) != null) {
            if (h < 1 || h > 12) return null;
            h = h % 12 + (m.group(3).equalsIgnoreCase("pm") ? 12 : 0);
        }
        return h < 24 && min < 60 ? new int[]{h, min} : null;
    }

    static long nextAlarm(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, m);
        c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    /** The draft card, as Minimal OS's: Alarme · brouillon, the time large, its day and name, then ↵ Régler l'alarme. */
    View alarmDraft(Cmd c) {
        String[] a = c.arg.split(":", 3);
        int hh = Integer.parseInt(a[0]), mm = Integer.parseInt(a[1]);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(12), px(12), px(6));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Tile.tile);
        bg.setCornerRadius(px(18));
        card.setBackground(bg);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setMinimumHeight(px(36));
        Today.Icon bell = new Today.Icon(this, "alarm", false);
        bell.tint = Tile.dim;
        top.addView(bell, new LinearLayout.LayoutParams(px(24), px(24)));
        top.addView(dim(L.t("Alarme"), 13, px(12)));
        card.addView(top);
        card.addView(rule(px(8)));
        LinearLayout time = new LinearLayout(this);
        time.setGravity(Gravity.CENTER_VERTICAL);
        TextView big = Hub.label(this, String.format(Locale.ROOT, "%d:%02d", hh, mm), 48, Tile.ink);
        big.setFontFeatureSettings("tnum");
        time.addView(big, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Today.Icon pen = new Today.Icon(this, "pencil", false);
        pen.tint = Tile.dim;
        pen.setPadding(px(12), px(12), px(12), px(12));
        pen.setContentDescription(L.t("Changer l'heure"));
        pen.setOnClickListener(v -> editBar(1));
        time.addView(pen, new LinearLayout.LayoutParams(px(48), px(48)));
        card.addView(time);
        boolean today = android.text.format.DateUtils.isToday(nextAlarm(hh, mm));
        String repeat = alarmDays == 0 ? L.t("une fois") : alarmDays == 1 ? L.t("en semaine") : L.t("tous les jours");
        String day = alarmDays == 0 ? (today ? L.t("Aujourd'hui · ") : L.t("Demain · ")) + repeat : Character.toUpperCase(repeat.charAt(0)) + repeat.substring(1);
        card.addView(line("calendar", day, v -> { alarmDays = (alarmDays + 1) % 3; adapter.notifyDataSetChanged(); }));
        card.addView(line("pencil", a[2].isEmpty() ? L.t("Ajouter un nom") : a[2], v -> editBar(0)));
        card.addView(rule(px(4)));
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        foot.setMinimumHeight(px(52));
        Today.Icon enter = new Today.Icon(this, "enter", false);
        enter.tint = Tile.ink;
        foot.addView(enter, new LinearLayout.LayoutParams(px(20), px(20)));
        TextView go = Hub.label(this, L.t("Régler l'alarme"), 16, Tile.ink);
        go.setTypeface(Ui.face(700));
        go.setPadding(px(10), 0, px(8), 0);
        foot.addView(go);
        foot.setOnClickListener(v -> open(c, v));
        card.addView(foot);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(px(12), px(6), px(12), px(6));
        wrap.addView(card);
        return wrap;
    }

    private TextView dim(String s, float sp, int left) {
        TextView t = Hub.label(this, s, sp, Tile.dim);
        t.setPadding(left, 0, 0, 0);
        return t;
    }

    private View rule(int top) {
        View r = new View(this);
        r.setBackgroundColor(Tile.line);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
        lp.topMargin = top;
        r.setLayoutParams(lp);
        return r;
    }

    /** A row of the draft: icon, text, chevron; 52dp to touch. */
    View line(String icon, String text, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(52));
        Today.Icon i = new Today.Icon(this, icon, false);
        i.tint = Tile.dim;
        r.addView(i, new LinearLayout.LayoutParams(px(22), px(22)));
        TextView t = Hub.label(this, text, 17, Tile.ink);
        t.setPadding(px(12), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Today.Icon next = new Today.Icon(this, "next", false);
        next.tint = Tile.dim;
        next.setPadding(px(4), px(4), px(4), px(4));
        r.addView(next, new LinearLayout.LayoutParams(px(24), px(24)));
        r.setOnClickListener(click);
        return r;
    }

    /** The pencils put the cursor in the bar: after the ":" for the time (0: at the end, for the name). */
    private void editBar(int at) {
        search.requestFocus();
        search.setSelection(at == 1 ? Math.min(1, search.length()) : search.length());
        getSystemService(InputMethodManager.class).showSoftInput(search, 0);
    }
    /** Tâche · Note · Web: what to make of text that is no app, contact or draft. */
    static final Object CHOICE = new Object();

    /**
     * Text typed without a symbol that reads as something: "20m" a timer, "7h30 marche" or "alarme 7h" an alarm,
     * "example.com" a website. Null otherwise.
     */
    /** "-garage demain 9h": the row says the day and the hour it understood. */
    static Cmd newTask(String rest) {
        When.Parsed w = When.parse(rest, System.currentTimeMillis());
        String said = w == null ? rest : w.title + " · " + Notebook.dueText(w.due)
                + (w.rem > 0 ? " " + new java.text.SimpleDateFormat(Ui.hm(), L.locale()).format(new java.util.Date(w.rem)) : "");
        return new Cmd(Cmd.NEW_TASK, L.t("nouvelle tâche, ") + said, null, rest);
    }

    Cmd understood(String typed) {
        String t = typed.trim();
        String asked = When.asked(t); // "rappelle-moi de …": a task, with its reminder
        if (asked != null && When.parse(asked, System.currentTimeMillis()) != null) return newTask(asked);
        if (t.matches("(?i)((minuteur|timer)\\s+)?\\d+\\s*(s|secs?|secondes?|seconds?|m|mins?|minutes?|h|hrs?|heures?|hours?)(\\s*\\d+\\s*(m|mins?|minutes?|s)?)?")) {
            int s = Calc.seconds(t.replaceFirst("(?i)^(minuteur|timer)\\s+", ""));
            if (s > 0) return new Cmd(Cmd.TIMER, L.t("minuteur de ") + Calc.duration(s), null, String.valueOf(s));
        }
        String a = t.replaceFirst("(?i)^(alarme|réveil|alarm|wake me( up)?( at)?)\\s+", "");
        boolean said = !a.equals(t);
        if (said || a.matches("(?i)^\\d{1,2}(h|:)\\d{0,2}(\\s.*)?$|^\\d{1,2}(:\\d{2})?\\s*(am|pm)(\\s.*)?$")) {
            int[] at = alarmTime(a);
            if (at != null) return new Cmd(Cmd.ALARM, a, null, at[0] + ":" + at[1] + ":" + a.replaceFirst("(?i)" + ALARM_TIME, "").trim());
        }
        // The keyboard's space after a full stop ("truc. com"): joined again when it ends on a common domain, so that
        // "Ok. Merci" stays a sentence.
        String u = t.replaceAll("\\.\\s+(?=[A-Za-z0-9])", ".");
        if (!u.equals(t) && !u.matches("(?i).*\\.(com|fr|org|net|io|dev|app|eu|be|ch|ca|de|uk|co|me|info|tv|ai)(/\\S*)?")) u = t;
        if (u.matches("(?i)(https?://)?[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}(/\\S*)?"))
            return new Cmd(Tile.WEB, L.t("ouvrir ") + u.replaceFirst("(?i)^https?://", ""), Uri.parse(u.matches("(?i)^https?://.*") ? u : "https://" + u));
        return null;
    }

    /** A result that opens another app (an app, a site, a contact, an event, Android's settings, a call), not Tessel. */
    static boolean leaves(Object o) {
        if (o instanceof App) return true;
        Cmd c = (Cmd) o;
        switch (c.kind) {
            case Tile.WEB: case Tile.CONTACT: case Tile.EVENT: case Cmd.CALL: case Cmd.NOTIF: return true;
            case Tile.SETTING: return c.arg == null || !c.arg.startsWith("tessel:");
            default: return false;
        }
    }

    /** Three large buttons above the bar, as Minimal's: the text becomes a task, a note, or a web search. */
    View choice() {
        String typed = search.getText().toString().trim();
        LinearLayout row = new LinearLayout(this);
        row.setPadding(px(12), px(6), px(12), px(6));
        String[][] ways = {{"task", L.t("Tâche")}, {"note", "Note"}, {"spark", L.t("IA")}, {"search", "Web"}};
        for (int n = 0; n < ways.length; n++) {
            String[] w = ways[n];
            LinearLayout b = new LinearLayout(this);
            b.setGravity(Gravity.CENTER);
            b.setMinimumHeight(px(52));
            // Full surfaces: lit from above (Soft draws itself, its colour unused); else the quiet tile.
            android.graphics.drawable.GradientDrawable bg = Tile.soft ? Tile.outline(px(14), 0) : new android.graphics.drawable.GradientDrawable();
            bg.setColor(Tile.tile);
            bg.setCornerRadius(px(14));
            if (n == 3 && rows.contains(NOTHING)) bg.setStroke(px(1.5f), Tile.ink); // Return's choice when nothing was found
            b.setBackground(bg);
            Today.Icon i = new Today.Icon(this, w[0], false);
            i.tint = Tile.ink;
            b.addView(i, new LinearLayout.LayoutParams(px(20), px(20)));
            TextView l = Hub.label(this, w[1], 15, Tile.ink);
            l.setTypeface(Ui.face(600));
            l.setPadding(px(8), 0, 0, 0);
            b.addView(l);
            b.setContentDescription(w[1] + " : " + typed);
            int k = n;
            b.setOnClickListener(v -> {
                if (k == 0) add("tasks", tasks, Notebook.Entry.make(typed, "", ""), L.t("Tâche ajoutée"));
                else if (k == 1) add("notes", notes, Notebook.Entry.make(typed, "", "perso"), L.t("Note enregistrée"));
                else if (k == 2) { Ask.show((Home) this, typed); search.setText(""); }
                else open(new Cmd(Tile.WEB, typed, null, typed), v);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (n > 0) lp.leftMargin = px(8);
            row.addView(b, lp);
        }
        return row;
    }

    /** The timer draft, as Minimal's: Minuteur · brouillon, the time large, Prêt, then ↵ Lancer le minuteur. */
    View timerDraft(Cmd c) {
        int s = Integer.parseInt(c.arg);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(12), px(12), px(6));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Tile.tile);
        bg.setCornerRadius(px(18));
        card.setBackground(bg);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setMinimumHeight(px(36));
        Today.Icon icon = new Today.Icon(this, "timer", false);
        icon.tint = Tile.dim;
        top.addView(icon, new LinearLayout.LayoutParams(px(24), px(24)));
        top.addView(dim(L.t("Minuteur"), 13, px(12)));
        card.addView(top);
        card.addView(rule(px(8)));
        TextView big = Hub.label(this, s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60), 48, Tile.ink);
        big.setFontFeatureSettings("tnum");
        card.addView(big);
        TextView ready = dim(L.t("Prêt"), 15, 0);
        ready.setPadding(0, 0, 0, px(10));
        card.addView(ready);
        card.addView(rule(0));
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        foot.setMinimumHeight(px(52));
        Today.Icon enter = new Today.Icon(this, "enter", false);
        enter.tint = Tile.ink;
        foot.addView(enter, new LinearLayout.LayoutParams(px(20), px(20)));
        TextView go = Hub.label(this, L.t("Lancer le minuteur"), 16, Tile.ink);
        go.setTypeface(Ui.face(700));
        go.setPadding(px(10), 0, px(8), 0);
        foot.addView(go);
        foot.setOnClickListener(v -> open(c, v));
        card.addView(foot);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(px(12), px(6), px(12), px(6));
        wrap.addView(card);
        return wrap;
    }

    /** The day's summary, above the bar's commands while the bar waits empty. */
    static final Object JOURNAL = new Object();
}
