package app.tessel;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.CharacterStyle;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.widget.EditText;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A note's formatting, kept as plain text so a note stays readable anywhere: **bold**, *italic*, ~~struck~~, "# " for a
 * heading line, "• " and "1. " for lists (the boxes are Notebook's). In the field each style shows as it is typed and its
 * marks stay, faint: the cursor never has to guess where a style ends.
 */
final class Marks {
    private Marks() {}

    static final String BOLD = "**", ITALIC = "*", STRIKE = "~~", HEAD = "# ", BULLET = "• ";

    private static final Pattern P_BOLD = Pattern.compile("\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*"),
            P_ITALIC = Pattern.compile("(?<![*\\w])\\*(?=[^\\s*])(.+?)(?<=[^\\s*])\\*(?![*\\w])"),
            P_STRIKE = Pattern.compile("~~(?=\\S)(.+?)(?<=\\S)~~"),
            P_NUMBER = Pattern.compile("^(\\d{1,3})\\. ");

    /** Ours, so a redraw takes away only what it put. */
    private static final class Faint extends ForegroundColorSpan { Faint(int c) { super(c); } }
    private static final class Bold extends StyleSpan { Bold() { super(Typeface.BOLD); } }
    private static final class Italic extends StyleSpan { Italic() { super(Typeface.ITALIC); } }
    private static final class Strike extends StrikethroughSpan {}
    private static final class Head extends RelativeSizeSpan { Head() { super(1.3f); } }

    /** The line as read on a card: its marks gone. */
    static String plain(String line) {
        String s = line.startsWith(HEAD) ? line.substring(HEAD.length()) : line;
        s = P_BOLD.matcher(s).replaceAll("$1");
        s = P_STRIKE.matcher(s).replaceAll("$1");
        return P_ITALIC.matcher(s).replaceAll("$1");
    }

    /** Styles the field as it changes, and carries a list on when Enter is pressed in it. */
    static void live(EditText f) {
        f.addTextChangedListener(new TextWatcher() {
            boolean busy;
            int enterAt = -1;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                enterAt = count == 1 && before == 0 && s.charAt(start) == '\n' ? start : -1;
            }
            public void afterTextChanged(Editable s) {
                if (busy) return;
                busy = true;
                if (enterAt >= 0) carry(f, s, enterAt);
                paint(s, Tile.dim);
                busy = false;
            }
        });
        paint(f.getText(), Tile.dim);
    }

    /** Enter at the end of a list line starts the next one; on an empty one it ends the list. */
    private static void carry(EditText f, Editable s, int nl) {
        int start = nl == 0 ? 0 : android.text.TextUtils.lastIndexOf(s, '\n', nl - 1) + 1;
        String line = s.subSequence(start, nl).toString();
        String mark = null;
        Matcher m = P_NUMBER.matcher(line);
        if (line.startsWith(BULLET)) mark = BULLET;
        else if (m.find()) mark = m.group(1) + ". ";
        else if (!line.isEmpty() && (line.charAt(0) == Notebook.BOX || line.charAt(0) == Notebook.TICKED) && line.length() > 1 && line.charAt(1) == ' ')
            mark = line.charAt(0) + " ";
        if (mark == null) return;
        if (line.trim().equals(mark.trim())) { // an empty item: Enter ends the list there
            s.delete(start, nl + 1);
            return;
        }
        String next = m.find(0) ? (Integer.parseInt(m.group(1)) + 1) + ". " : mark.charAt(0) == Notebook.TICKED ? Notebook.BOX + " " : mark;
        s.insert(nl + 1, next);
        f.setSelection(nl + 1 + next.length());
    }

    /** Puts the styles back on the whole text: short notes, so whole is cheap and never out of step. */
    static void paint(Spannable s, int faint) {
        for (Class<?> k : new Class<?>[]{Faint.class, Bold.class, Italic.class, Strike.class, Head.class})
            for (Object o : s.getSpans(0, s.length(), k)) s.removeSpan(o);
        String t = s.toString();
        int at = 0;
        for (String line : t.split("\n", -1)) {
            if (line.startsWith(HEAD)) {
                span(s, new Head(), at, at + line.length());
                span(s, new Bold(), at, at + line.length());
                span(s, new Faint(faint), at, at + 1);
            }
            Matcher n = P_NUMBER.matcher(line);
            if (n.find()) span(s, new Faint(faint), at, at + n.end() - 1);
            at += line.length() + 1;
        }
        inline(s, t, P_BOLD, 2, Bold::new, faint);
        inline(s, t, P_STRIKE, 2, Strike::new, faint);
        inline(s, t, P_ITALIC, 1, Italic::new, faint);
    }

    private static void inline(Spannable s, String t, Pattern p, int mark, java.util.function.Supplier<CharacterStyle> style, int faint) {
        Matcher m = p.matcher(t);
        while (m.find()) {
            span(s, style.get(), m.start(1), m.end(1));
            span(s, new Faint(faint), m.start(), m.start() + mark);
            span(s, new Faint(faint), m.end() - mark, m.end());
        }
    }

    private static void span(Spannable s, Object o, int from, int to) {
        if (from < to) s.setSpan(o, from, to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Bold, italic or struck on the selection: put on, or taken off when it is already there; no selection, the pair to type in. */
    static void wrap(EditText f, String mark) {
        Editable s = f.getText();
        int a = Math.min(f.getSelectionStart(), f.getSelectionEnd()), b = Math.max(f.getSelectionStart(), f.getSelectionEnd());
        if (a < 0) a = b = s.length();
        int k = mark.length();
        boolean on = a >= k && b + k <= s.length() && s.subSequence(a - k, a).toString().equals(mark) && s.subSequence(b, b + k).toString().equals(mark)
                && !(mark.equals(ITALIC) && a >= 2 && s.charAt(a - 2) == '*'); // **bold** is not italic
        if (on) {
            s.delete(b, b + k);
            s.delete(a - k, a);
            f.setSelection(a - k, b - k);
        } else {
            s.insert(b, mark);
            s.insert(a, mark);
            f.setSelection(a + k, b + k);
        }
    }

    /** A line style ("# ", "• ", "1. ", a box) on every line the selection touches: on, or off when all have it. */
    static void line(EditText f, String mark) {
        Editable s = f.getText();
        int a = Math.max(0, Math.min(f.getSelectionStart(), f.getSelectionEnd())), b = Math.max(0, Math.max(f.getSelectionStart(), f.getSelectionEnd()));
        int from = a == 0 ? 0 : android.text.TextUtils.lastIndexOf(s, '\n', a - 1) + 1;
        java.util.List<Integer> starts = new java.util.ArrayList<>();
        for (int i = from; i <= Math.min(b, s.length()); ) {
            starts.add(i);
            int nl = android.text.TextUtils.indexOf(s, '\n', i);
            if (nl < 0 || nl >= b) break;
            i = nl + 1;
        }
        boolean all = true;
        for (int st : starts) if (lead(s, st, mark) == 0) all = false;
        for (int j = starts.size() - 1; j >= 0; j--) { // from the end, so the starts before stay right
            int st = starts.get(j);
            if (all) { s.delete(st, st + lead(s, st, mark)); continue; }
            s.replace(st, st + anyLead(s, st), mark.equals("1. ") ? (j + 1) + ". " : mark); // numbered top to bottom
        }
        int end = android.text.TextUtils.indexOf(s, '\n', Math.min(from, s.length()));
        f.setSelection(end < 0 ? s.length() : end);
    }

    /** The length of this mark at st, 0 when the line has not it. */
    private static int lead(Editable s, int st, String mark) {
        CharSequence rest = s.subSequence(st, Math.min(s.length(), st + 6));
        if (mark.equals("1. ")) { Matcher m = P_NUMBER.matcher(rest); return m.find() ? m.end() : 0; }
        if (mark.length() == 2 && (mark.charAt(0) == Notebook.BOX) && rest.length() >= 2 && (rest.charAt(0) == Notebook.BOX || rest.charAt(0) == Notebook.TICKED) && rest.charAt(1) == ' ') return 2;
        return rest.toString().startsWith(mark) ? mark.length() : 0;
    }

    /** Whatever line mark is there, so one replaces another instead of piling up. */
    private static int anyLead(Editable s, int st) {
        for (String m : new String[]{HEAD, BULLET, "1. ", Notebook.BOX + " "}) { int k = lead(s, st, m); if (k > 0) return k; }
        return 0;
    }
}
