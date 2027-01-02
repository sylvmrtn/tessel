package app.tessel;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The day and hour at the end of a task typed in the bar: "-appeler le garage demain 9h", "-dentiste lundi à 14h30",
 * "-pain :18h", "rappelle-moi de sortir la poubelle ce soir", "-dentiste 0401 9h". French and English words.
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
    /** A date, day first as in most of Europe: "0401", "04.01", "4/1", "04.01.27", then perhaps an hour. */
    private static final Pattern DATE = Pattern.compile("(?i)\\s+(?:le\\s+|on\\s+)?(?:(\\d{1,2})([./])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?\\.?|(\\d{2})(\\d{2}))"
            + "(?:\\s+(?:à\\s+|a\\s+|at\\s+)?" + TIME + ")?$");
    private static final Pattern ASK = Pattern.compile("(?i)^(?:rappelle[- ]moi|remind me)\\s+(?:de\\s+|d['’]\\s*|to\\s+)?(.+)$");

    /** "rappelle-moi de …": the rest, or null when the text does not start so. */
    static String asked(String text) {
        Matcher m = ASK.matcher(text.trim());
        return m.matches() ? m.group(1) : null;
    }

    /** The task's words and when: null when no day nor hour ends the text. */
    static Parsed parse(String text, long now) {
        text = h24(text);
        Matcher d = DATE.matcher(" " + text.trim());
        if (d.find()) return onDate(d, (" " + text.trim()).substring(0, d.start()).trim(), now);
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

    /** "0401 9h": that day (this year's, or next year's once it's past) and, with an hour, its reminder. */
    private static Parsed onDate(Matcher d, String title, long now) {
        if (title.isEmpty()) return null;
        int a = Integer.parseInt(d.group(1) != null ? d.group(1) : d.group(5)), b = Integer.parseInt(d.group(1) != null ? d.group(3) : d.group(6));
        boolean us = "/".equals(d.group(2)) && "US".equals(Locale.getDefault().getCountry()); // 1/4 is January 4th there
        int day = us ? b : a, month = us ? a : b, year = d.group(4) == null ? -1 : Integer.parseInt(d.group(4)) % 100 + 2000;
        int hour = -1, min = 0;
        if (d.group(7) != null) {
            hour = Integer.parseInt(d.group(7));
            min = d.group(8) != null ? Integer.parseInt(d.group(8)) : d.group(9) != null ? Integer.parseInt(d.group(9)) : 0;
            if (hour > 23 || min > 59) return null;
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        Calendar today = (Calendar) c.clone();
        today.set(Calendar.HOUR_OF_DAY, 0); today.set(Calendar.MINUTE, 0); today.set(Calendar.SECOND, 0); today.set(Calendar.MILLISECOND, 0);
        c.setLenient(false);
        c.set(year < 0 ? c.get(Calendar.YEAR) : year, month - 1, day, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        try { c.getTimeInMillis(); } catch (IllegalArgumentException e) { return null; } // 31.02, 0930: not a date
        if (year < 0 && c.before(today)) c.add(Calendar.YEAR, 1); // 0401 typed in December: next January
        long due = c.getTimeInMillis();
        if (hour < 0) return new Parsed(title, due, 0);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, min);
        return c.getTimeInMillis() <= now ? null : new Parsed(title, due, c.getTimeInMillis());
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
