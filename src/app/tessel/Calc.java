package app.tessel;

import java.math.BigDecimal;
import java.math.MathContext;

/** The search bar's calculator: + - × ÷ ( ) % and decimal commas. Free of Android so test.sh can check it. */
final class Calc {
    private final String e;
    private int i;

    private Calc(String e) { this.e = e; }

    /** The result, written the French way, or null when s is not a calculation (it needs a digit and an operator). */
    static String eval(String s) {
        String e = s.replace(" ", "").replace('×', '*').replace('x', '*').replace('X', '*').replace('÷', '/').replace(',', '.');
        if (!e.matches("[0-9.+\\-*/()%]+") || !e.matches(".*[0-9].*") || !e.matches(".*[+\\-*/%].*")) return null;
        try {
            Calc c = new Calc(e);
            double v = c.sum();
            if (c.i != e.length() || Double.isNaN(v) || Double.isInfinite(v)) return null;
            return BigDecimal.valueOf(v).round(new MathContext(12)).stripTrailingZeros().toPlainString().replace('.', ',');
        } catch (RuntimeException ex) {
            return null; // "2+", "(3", "1..2"
        }
    }

    /** A timer's length typed after "+": 5 (minutes), 90s, 5min, 1h, 1h30, 2:30. 0 when it is not one. */
    static int seconds(String s) {
        s = s.toLowerCase(java.util.Locale.ROOT).replace(" ", "") // the words, French and English, to their short forms
                .replaceAll("(secondes?|seconds?|secs?)", "s").replaceAll("(minutes?|mins?)", "min").replaceAll("(heures?|hours?|hrs?)", "h");
        java.util.regex.Matcher m;
        int t = 0;
        if (s.matches("\\d{1,4}")) t = Integer.parseInt(s) * 60;
        else if ((m = match("(\\d{1,5})(s|sec)", s)) != null) t = num(m, 1);
        else if ((m = match("(\\d{1,4})(m|mn|min)((\\d{1,2})s?)?", s)) != null) t = num(m, 1) * 60 + num(m, 4);
        else if ((m = match("(\\d{1,2})h((\\d{1,2})(m|mn|min)?)?", s)) != null) t = num(m, 1) * 3600 + num(m, 3) * 60;
        else if ((m = match("(\\d{1,4}):(\\d{2})", s)) != null) t = num(m, 1) * 60 + num(m, 2);
        return t > 0 && t <= 24 * 3600 ? t : 0;
    }

    private static java.util.regex.Matcher match(String re, String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(re).matcher(s);
        return m.matches() ? m : null;
    }

    private static int num(java.util.regex.Matcher m, int g) {
        return m.group(g) == null ? 0 : Integer.parseInt(m.group(g));
    }

    /** "1 h 30 min", "45 s". */
    static String duration(int t) {
        StringBuilder b = new StringBuilder();
        if (t >= 3600) b.append(t / 3600).append(" h ");
        if (t % 3600 >= 60) b.append(t % 3600 / 60).append(" min ");
        if (t % 60 > 0) b.append(t % 60).append(" s");
        return b.toString().trim();
    }

    private boolean eat(char ch) {
        if (i < e.length() && e.charAt(i) == ch) { i++; return true; }
        return false;
    }

    private double sum() {
        double v = term();
        while (true) {
            if (eat('+')) v += term();
            else if (eat('-')) v -= term();
            else return v;
        }
    }

    private double term() {
        double v = factor();
        while (true) {
            if (eat('*')) v *= factor();
            else if (eat('/')) v /= factor();
            else return v;
        }
    }

    private double factor() {
        if (eat('-')) return -factor();
        double v;
        if (eat('(')) {
            v = sum();
            if (!eat(')')) throw new IllegalArgumentException("(");
        } else {
            int start = i;
            while (i < e.length() && (Character.isDigit(e.charAt(i)) || e.charAt(i) == '.')) i++;
            v = Double.parseDouble(e.substring(start, i));
        }
        return eat('%') ? v / 100 : v;
    }

    private static final java.util.regex.Pattern CODE_WORD = java.util.regex.Pattern.compile(
            "code|otp|2fa|pin|verif|valid|confirm|connexion|connect|login|sign.?in|authentif|authentic|securite|security|passcode|mot de passe|password");
    /** 4 to 8 digits, or two groups of 3 or 4 split by a space or a dash; not inside a longer number, a time, a date or an amount. */
    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile(
            "(?<![0-9.,:/€$£+])(\\d{3,4}[ -]\\d{3,4}|\\d{4,8})(?![0-9:/%€$£]|[.,]\\d|\\s?(?:€|\\$|£|%|eur|h\\d|min|km|kg|ans?\\b))");

    /** A Clock action's words to one of Tessel's icons; null when none says it. */
    static String actionIcon(String title) {
        String t = title.toLowerCase(java.util.Locale.ROOT);
        if (t.contains("arrêt") || t.contains("stop") || t.contains("ignor") || t.contains("dismiss") || t.contains("supprim") || t.contains("delete")) return "stop";
        if (t.contains("répét") || t.contains("snooze") || t.contains("rappel")) return "moon";
        if (t.contains("pause") || t.contains("interromp")) return "pause";
        if (t.contains("repren") || t.contains("resume") || t.contains("démarr") || t.contains("start")) return "play";
        if (t.contains("+") || t.contains("ajout") || t.contains("add")) return "plus";
        if (t.contains("réinit") || t.contains("reset")) return "rotate";
        return null;
    }

    /** A code as it is read aloud: 482 913, 1234 5678; letters or odd lengths as they are. */
    static String grouped(String code) {
        if (!code.matches("\\d+") || code.length() < 6) return code;
        int at = code.length() % 3 == 0 ? 3 : 4;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            if (i > 0 && i % at == 0) b.append('\u2009'); // a thin space: one number, still
            b.append(code.charAt(i));
        }
        return b.toString();
    }

    /**
     * The one-time code in a notification's text ("Votre code : 482 913", "G-123456 is your code"), digits only, or null
     * when nothing reads as one: a code needs a word that says so (code, vérification, connexion…).
     */
    static String code(String text) {
        if (text == null) return null;
        String low = java.text.Normalizer.normalize(text.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        if (!CODE_WORD.matcher(low).find()) return null;
        java.util.regex.Matcher m = CODE.matcher(low);
        String year = null;
        while (m.find()) {
            String d = m.group(1).replaceAll("[ -]", "");
            if (d.length() < 4 || d.length() > 8) continue;
            if (d.length() == 4 && d.matches("(19|20)\\d\\d")) { if (year == null) year = d; continue; } // a year, unless nothing else
            return d;
        }
        return year;
    }

    // ---------- Beyond the calculator: conversions, percentages, dates ----------

    /** What the bar answers in "= …": a calculation, "10 km en mi", "15% de 80", "dans 3 semaines"; null otherwise. */
    // Compiled once: answer() runs at each letter typed in the bar.
    private static final java.util.regex.Pattern PERCENT = java.util.regex.Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*%\\s*(?:de|of)\\s*([0-9]+(?:[.,][0-9]+)?)"),
            CONVERT = java.util.regex.Pattern.compile("(-?[0-9]+(?:[.,][0-9]+)?)\\s*(°?\\s*[a-z/]+)\\s+(?:en|in|to|=|->|→)\\s+(°?\\s*[a-z/]+)"),
            LATER = java.util.regex.Pattern.compile("(?:dans|in)\\s+([0-9]{1,4})\\s*(jours?|j|days?|d|semaines?|sem|weeks?|wk|mois|months?|ans?|années?|years?|yrs?)");

    static String answer(String s) {
        String r = eval(s);
        if (r != null) return r;
        String t = s.trim().toLowerCase(java.util.Locale.ROOT);
        java.util.regex.Matcher m = PERCENT.matcher(t);
        if (m.matches()) return plain(num(m.group(1)) * num(m.group(2)) / 100);
        m = CONVERT.matcher(t);
        if (m.matches()) return convert(num(m.group(1)), m.group(2).replaceAll("[°\\s]", ""), m.group(3).replaceAll("[°\\s]", ""));
        m = LATER.matcher(t);
        if (m.matches()) {
            int n = Integer.parseInt(m.group(1));
            String u = m.group(2);
            java.time.LocalDate d = java.time.LocalDate.now();
            d = u.startsWith("j") || u.startsWith("d") ? d.plusDays(n) : u.startsWith("s") || u.startsWith("w") ? d.plusWeeks(n)
                    : u.startsWith("m") ? d.plusMonths(n) : d.plusYears(n);
            return d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", L.locale()));
        }
        return null;
    }

    /** Unit → {dimension, its size in the dimension's base unit}; temperatures are worked apart. */
    private static final java.util.Map<String, Object[]> UNITS = new java.util.HashMap<>();
    static {
        Object[][] u = {
                {"km", "l", 1000.0}, {"m", "l", 1.0}, {"cm", "l", 0.01}, {"mm", "l", 0.001}, {"mi", "l", 1609.344}, {"miles", "l", 1609.344},
                {"ft", "l", 0.3048}, {"feet", "l", 0.3048}, {"foot", "l", 0.3048}, {"pieds", "l", 0.3048}, {"in", "l", 0.0254}, {"inch", "l", 0.0254}, {"inches", "l", 0.0254},
                {"pouces", "l", 0.0254}, {"yd", "l", 0.9144}, {"yards", "l", 0.9144}, {"mile", "l", 1609.344},
                {"kg", "w", 1.0}, {"g", "w", 0.001}, {"lb", "w", 0.45359237}, {"lbs", "w", 0.45359237}, {"pounds", "w", 0.45359237}, {"livres", "w", 0.45359237}, {"oz", "w", 0.028349523125},
                {"l", "v", 1.0}, {"cl", "v", 0.01}, {"ml", "v", 0.001}, {"gal", "v", 3.785411784},
                {"km/h", "s", 1 / 3.6}, {"kmh", "s", 1 / 3.6}, {"mph", "s", 0.44704}, {"m/s", "s", 1.0},
                {"c", "t", 0.0}, {"f", "t", 0.0}, {"k", "t", 0.0},
        };
        for (Object[] x : u) UNITS.put((String) x[0], x);
    }

    private static String convert(double v, String from, String to) {
        Object[] a = UNITS.get(from), b = UNITS.get(to);
        if (a == null || b == null || !a[1].equals(b[1])) return null;
        if (a[1].equals("t")) {
            double k = from.equals("c") ? v + 273.15 : from.equals("f") ? (v - 32) * 5 / 9 + 273.15 : v;
            double out = to.equals("c") ? k - 273.15 : to.equals("f") ? (k - 273.15) * 9 / 5 + 32 : k;
            return plain(out) + (to.equals("k") ? " K" : " °" + to.toUpperCase(java.util.Locale.ROOT));
        }
        return plain(v * (Double) a[2] / (Double) b[2]) + " " + to;
    }

    private static double num(String s) { return Double.parseDouble(s.replace(',', '.')); }

    /** Six significant digits, the French way: 6,21371. */
    private static String plain(double v) {
        return BigDecimal.valueOf(v).round(new MathContext(6)).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    // ---------- The bar's search, past the exact letters ----------

    /** A folded name's initials: "google maps" → "gm". */
    static String initials(String folded) {
        StringBuilder b = new StringBuilder();
        for (String w : folded.split("[^a-z0-9]+")) if (!w.isEmpty()) b.append(w.charAt(0));
        return b.toString();
    }

    /** One slip of the finger off a word's start, from four letters typed: "sinal" finds signal, "mail" not maps. */
    static String[] words(String folded) { return folded.split("[^a-z0-9]+"); }

    static boolean near(String[] words, String q) {
        if (q.length() < 4) return false;
        for (String w : words)
            for (int n = q.length() - 1; n <= q.length() + 1; n++)
                if (w.length() >= n && edits(w.substring(0, n), q) <= 1) return true;
        return false;
    }

    /** Levenshtein distance. */
    private static int edits(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diag = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), diag + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diag = up;
            }
        }
        return row[b.length()];
    }
}
