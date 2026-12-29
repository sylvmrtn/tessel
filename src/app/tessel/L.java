package app.tessel;

/**
 * Tessel is written in French, and the French text is the key. Another language comes from lang/xx.po (made into
 * Words by tools/po2java.py): the phone's language when it has a file, else English, else the French itself.
 */
final class L {
    private L() {}

    // shortcut: pieces glued around numbers keep French word order; whole sentences with a slot if a language needs it.
    /** Home's language, set when it starts; null until then (and in the build's checks). */
    static volatile String lang;
    /** Home's locale, for dates and numbers; the process's default until Home starts. */
    static volatile java.util.Locale loc;

    static java.util.Locale locale() { java.util.Locale l = loc; return l != null ? l : java.util.Locale.getDefault(); }

    private static final java.util.Map<String, java.util.Map<String, String>> WORDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** One language's French -> translation, built the first time it is asked for; empty for one without a file. */
    static java.util.Map<String, String> words(String language) {
        return WORDS.computeIfAbsent(language, k -> {
            java.util.Map<String, String> m = new java.util.HashMap<>();
            String[] p = Words.pairs(k);
            if (p != null) for (int i = 0; i < p.length; i += 2) m.put(p[i], p[i + 1]);
            return m;
        });
    }

    static String t(String fr) {
        String l = lang != null ? lang : java.util.Locale.getDefault().getLanguage();
        if (fr == null || "fr".equals(l)) return fr;
        String s = words(l).get(fr);
        if (s == null && !"en".equals(l)) s = words("en").get(fr); // fr: matched
        return s != null ? s : fr;
    }
}
