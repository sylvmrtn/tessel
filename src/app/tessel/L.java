package app.tessel;

/** Tessel is written in French; on a phone set to any other language it speaks English (En). The French text is the key. */
final class L {
    private L() {}

    // shortcut: French and English only, and pieces glued around numbers keep their order; resources if a third language comes.
    /** Home's language, set when it starts; null until then (and in the build's checks). */
    static volatile String lang;
    /** Home's locale, for dates and numbers; the process's default until Home starts. */
    static volatile java.util.Locale loc;

    static java.util.Locale locale() { java.util.Locale l = loc; return l != null ? l : java.util.Locale.getDefault(); }

    static String t(String fr) {
        if (fr == null || "fr".equals(lang != null ? lang : java.util.Locale.getDefault().getLanguage())) return fr;
        String en = En.WORDS.get(fr);
        return en != null ? en : fr;
    }
}
