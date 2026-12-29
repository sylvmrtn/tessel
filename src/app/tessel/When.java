package app.tessel;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The day and hour at the end of a task typed in the bar: "-appeler le garage demain 9h", "-dentiste lundi à 14h30",
 * "-pain :18h", "rappelle-moi de sortir la poubelle ce soir". French and English words.
 */
final class When {
    private When() {}

    /** What was understood: the task's words, its day (midnight, or 0) and its reminder (or 0). */
    static final class Parsed {
        final String title;
        final long due, rem;
        Parsed(String title, long due, long rem) { this.title = title; this.due = due; this.rem = rem; }
    }

    private static final String DAYS = "lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|monday|tuesday|wednesday|thursday|friday|saturday|sunday";
    private static final String DAY = "aujourd'hui|aujourd’hui|today|ce soir|tonight|this evening|ce matin|this morning|demain matin|tomorrow morning|demain soir|tomorrow evening|tomorrow night|"
            + "demain|tomorrow|après-demain|apres-demain|the day after tomorrow|day after tomorrow|" + DAYS;
    /** "7pm", "7:30 am": made 19:00, 7:30 before reading, so the French and English hours go one way. */
    private static final Pattern AMPM = Pattern.compile("(?i)\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b");
    private static final String TIME = "(\\d{1,2})(?:h(\\d{2})?|:(\\d{2}))";
    private static final Pattern END = Pattern.compile("(?i)\\s+(?:(" + DAY + ")(?:\\s+(?:à\\s+|a\\s+|at\\s+)?" + TIME + ")?|(?:à\\s+|a\\s+|at\\s+|:)?" + TIME + ")$");
    private static final Pattern ASK = Pattern.compile("(?i)^(?:rappelle[- ]moi|remind me)\\s+(?:de\\s+|d['’]\\s*|to\\s+)?(.+)$");

    /** "rappelle-moi de …": the rest, or null when the text does not start so. */
    static String asked(String text) {
        Matcher m = ASK.matcher(text.trim());
        return m.matches() ? m.group(1) : null;
    }

    /** The task's words and when: null when no day nor hour ends the text. */
    static Parsed parse(String text, long now) {
        text = h24(text);
        Matcher m = END.matcher(" " + text.trim());
        if (!m.find()) return null;
        String title = (" " + text.trim()).substring(0, m.start()).trim();
        if (title.isEmpty()) return null;
        String day = m.group(1) == null ? null : m.group(1).toLowerCase(Locale.ROOT).replace('’', '\'');
        String hh = m.group(1) != null ? m.group(2) : m.group(5);
        String mm = m.group(1) != null ? (m.group(3) != null ? m.group(3) : m.group(4)) : (m.group(6) != null ? m.group(6) : m.group(7));
        int hour = -1, min = 0;
        if (hh != null) {
            hour = Integer.parseInt(hh);
            min = mm == null ? 0 : Integer.parseInt(mm);
            if (hour > 23 || min > 59) return null;
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int ahead = 0;
        if (day != null) {
            switch (day) {
                case "ce soir": case "tonight": case "this evening": if (hour < 0) hour = 19; break;
                case "ce matin": case "this morning": if (hour < 0) hour = 9; break;
                case "demain matin": case "tomorrow morning": ahead = 1; if (hour < 0) hour = 9; break;
                case "demain soir": case "tomorrow evening": case "tomorrow night": ahead = 1; if (hour < 0) hour = 19; break;
                case "demain": case "tomorrow": ahead = 1; break;
                case "après-demain": case "apres-demain": case "the day after tomorrow": case "day after tomorrow": ahead = 2; break;
                case "aujourd'hui": case "today": break;
                default: { // a weekday: the next one ("lundi" said on a Monday is next week's)
                    int want = weekday(day), today = c.get(Calendar.DAY_OF_WEEK);
                    ahead = (want - today + 7) % 7;
                    if (ahead == 0) ahead = 7;
                }
            }
        }
        c.add(Calendar.DAY_OF_YEAR, ahead);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (hour < 0) { // a day without an hour: the task is for that day, nothing rings
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            return new Parsed(title, c.getTimeInMillis(), 0);
        }
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, min);
        if (day == null && c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1); // "18h" past: tomorrow's
        if (c.getTimeInMillis() <= now) return null; // "ce matin 8h" at noon: nothing to remind
        long rem = c.getTimeInMillis();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        return new Parsed(title, c.getTimeInMillis(), rem);
    }

    static String h24(String s) {
        Matcher m = AMPM.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            int h = Integer.parseInt(m.group(1));
            if (h < 1 || h > 12) { m.appendReplacement(b, Matcher.quoteReplacement(m.group())); continue; }
            h = h % 12 + (m.group(3).equalsIgnoreCase("pm") ? 12 : 0);
            m.appendReplacement(b, h + ":" + (m.group(2) == null ? "00" : m.group(2)));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static int weekday(String d) {
        String[] fr = {"dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi"};
        String[] en = {"sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
        for (int i = 0; i < 7; i++) if (fr[i].equals(d) || en[i].equals(d)) return Calendar.SUNDAY + i;
        return Calendar.MONDAY;
    }
}
