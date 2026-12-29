package app.tessel;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Ask: a chat with a language model running in Tessel itself (Llm: llama.cpp and a model downloaded once). A
 * floating window whose corners follow the screen's; the model remembers the conversation; the answer
 * writes itself as it comes. Nothing leaves the phone.
 */
final class Ask {
    private static final String SYSTEM = "Tu es l'assistant du téléphone. Réponds en français, brièvement et clairement.";
    /** What the model is sent of the conversation: the last messages only, the context being small (2048 tokens). */
    private static final int KEEP = 10;
    /** Space between the window and the screen's edges. */
    private static final int MARGIN = 8;

    private final Home home;
    private final float dp;
    private final Dialog d;
    private final LinearLayout bubbles;
    private final ScrollView scroll;
    private final EditText field;
    private final Today.Icon send;
    /** The conversation: {"user" or "assistant", text}. */
    private final List<String[]> said = new ArrayList<>();
    /** The answer being written: set to stop it (the window closes, or Stop). */
    private volatile boolean[] busy;

    private Ask(Home home) {
        this.home = home;
        dp = home.getResources().getDisplayMetrics().density;

        // The window: a card held MARGIN from the screen's edges, its corners concentric with the screen's.
        int r = screenRadius(home) > 0 ? Math.max(px(16), screenRadius(home) - px(MARGIN)) : px(Ui.R_SHEET);
        LinearLayout card = new LinearLayout(home);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tile.bg);
        bg.setCornerRadius(r);
        bg.setStroke(Math.round(1.5f * dp), Tile.edge); // it floats: the marked edge, as the island and the sheets
        card.setBackground(Tile.soft ? Tile.outline(r, 0) : bg);
        card.setClipToOutline(true);
        card.setClickable(true); // a tap inside stays inside; outside closes
        // Inside the corners' curve: as far in as the radius needs, so nothing sits on the arc.
        int side = Math.max(px(16), Math.round(r * 0.3f));

        LinearLayout head = new LinearLayout(home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(side, Math.max(px(14), Math.round(r * 0.35f)), px(8), px(6));
        // Tessel's own mark (its icon's "t" and red full stop), not the sparkle every AI wears.
        android.text.SpannableString mark = new android.text.SpannableString("t.");
        mark.setSpan(new android.text.style.ForegroundColorSpan(Tile.ACCENT), 1, 2, 0);
        TextView t = text("", 26, Tile.ink);
        t.setText(mark);
        t.setTypeface(Ui.face(700));
        t.setIncludeFontPadding(false);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(t);
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px(10), 0, 0, 0);
        TextView title = text(L.t("IA"), 20, Tile.ink);
        title.setTypeface(Ui.face(700));
        words.addView(title);
        words.addView(text(L.t("sur le téléphone"), 13, Tile.dim));
        head.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(button("plus", L.t("Nouvelle conversation"), v -> restart()));
        head.addView(button("close", L.t("Fermer"), v -> close()));
        card.addView(head);

        scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        bubbles = new LinearLayout(home);
        bubbles.setOrientation(LinearLayout.VERTICAL);
        bubbles.setGravity(Gravity.BOTTOM);
        bubbles.setPadding(side, px(4), side, px(12));
        scroll.addView(bubbles);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout input = new LinearLayout(home);
        input.setGravity(Gravity.CENTER_VERTICAL);
        int low = Math.max(px(12), Math.round(r * 0.3f)); // the bottom corners curve too
        input.setPadding(px(12), px(4), px(12), low);
        field = Sheet.field(home, L.t("Demander"), "", false);
        field.setTypeface(Ui.face(400));
        field.setMaxLines(5);
        field.setHorizontallyScrolling(false);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        field.setRawInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setBackground(Tile.outline(px(22), 0));
        field.setPadding(px(16), px(11), px(16), px(11));
        field.setOnEditorActionListener((v, action, e) -> {
            if (e != null && e.getAction() != android.view.KeyEvent.ACTION_DOWN) return true; // a key Enter: once
            submit();
            return true;
        });
        input.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        send = new Today.Icon(home, "up", false);
        send.tint = Tile.onAccent;
        send.setBackground(Tile.outline(px(22), Tile.ACCENT));
        send.setPadding(px(11), px(11), px(11), px(11));
        send.setContentDescription(L.t("Envoyer"));
        send.setOnClickListener(v -> { if (busy != null) stop(); else submit(); });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(44), px(44));
        sl.leftMargin = px(8);
        input.addView(send, sl);
        card.addView(input);

        // Edge to edge: the card keeps clear of the status bar at the top and of the keyboard at the bottom, nothing else.
        FrameLayout frame = new FrameLayout(home);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        frame.addView(card, cl);
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getInsets(WindowInsets.Type.statusBars()).top;
            int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
            cl.setMargins(px(MARGIN), top + px(MARGIN), px(MARGIN), Math.max(px(MARGIN), ime + px(MARGIN)));
            card.setLayoutParams(cl);
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            return WindowInsets.CONSUMED;
        });
        frame.setOnClickListener(v -> close()); // a tap beside the card

        Ui.Rising rd = new Ui.Rising(home, android.R.style.Theme_DeviceDefault_NoActionBar);
        rd.card = card; // rises and goes down as the sheets
        d = rd;
        d.setOnDismissListener(x -> Llm.closed());
        d.setContentView(frame);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        w.setDecorFitsSystemWindows(false);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.6f);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING); // the insets move the card instead
        load();
        // Closing hides it: the conversation (and an answer still coming) is there when it opens again; "+" starts anew.
    }

    /** The last chat: it lives as long as the home does. */
    private static Ask last;

    /** Opens the chat, as it was left, on a question typed in the bar (or none). */
    static void show(Home home, String question) {
        if (last == null || last.home != home) last = new Ask(home);
        Ask a = last;
        a.d.show();
        if (a.busy != null) a.field.setText(question); // an answer is still coming: the question waits in the field
        if (question.isEmpty() || a.busy != null) a.focus();
        else a.ask(question);
    }

    private int px(float v) { return Math.round(v * dp); }

    private static int screenRadius(Home h) {
        android.view.RoundedCorner rc = h.getWindowManager().getCurrentWindowMetrics().getWindowInsets()
                .getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT);
        return rc == null ? 0 : rc.getRadius();
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        return t;
    }

    private View button(String icon, String says, View.OnClickListener click) {
        Today.Icon b = new Today.Icon(home, icon, false);
        b.tint = Tile.ink;
        b.setPadding(px(13), px(13), px(13), px(13));
        b.setContentDescription(says);
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(48), px(48)));
        return b;
    }

    private void focus() {
        field.requestFocus();
        field.postDelayed(() -> home.getSystemService(InputMethodManager.class).showSoftInput(field, 0), 250);
    }

    private void close() { d.dismiss(); }

    private void restart() {
        stop();
        busy = null;
        busy(false);
        said.clear();
        save();
        bubbles.removeAllViews();
        focus();
    }

    private void submit() {
        String t = field.getText().toString().trim();
        if (t.isEmpty() || busy != null) return;
        field.setText("");
        ask(t);
    }

    private void stop() {
        if (busy != null) busy[0] = true;
    }

    /** Mine on the right on a faint accent; the model's answer as plain text across, as chat apps for AI show it. */
    private TextView bubble(CharSequence s, boolean mine) {
        TextView t = text("", 16, mine ? Tile.ink : Tile.ink);
        t.setText(s);
        t.setLineSpacing(0, 1.15f);
        t.setTextIsSelectable(!mine);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(mine ? 14 : 8);
        if (mine) {
            lp.gravity = Gravity.END;
            t.setMaxWidth((int) (home.getResources().getDisplayMetrics().widthPixels * 0.72f));
            t.setPadding(px(14), px(10), px(14), px(10));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Chat.blend(Tile.ACCENT, Tile.bg, 0.16f));
            g.setCornerRadius(px(18));
            t.setBackground(g);
        } else lp.rightMargin = px(8);
        bubbles.addView(t, lp);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        return t;
    }

    private void busy(boolean on) {
        send.name = on ? "stop" : "up";
        send.setContentDescription(on ? L.t("Arrêter la réponse") : L.t("Envoyer"));
        send.invalidate();
    }

    private void ask(String question) {
        if (!Llm.ready(home)) { offer(question); return; }
        said.add(new String[]{"user", question});
        TextView mine = bubble(question, true);
        TextView answer = bubble("", false);
        answer.setTextColor(Tile.dim);
        boolean[] stop = {false};
        busy = stop;
        busy(true);
        // While nothing has come: what is happening, its dots moving, so a slow first word doesn't look like a freeze.
        Runnable dots = new Runnable() {
            int n;
            @Override public void run() {
                if (busy != stop || stop[0] || answer.getTag() != null) return;
                answer.setText(waiting + "...".substring(0, n++ % 4));
                answer.postDelayed(this, 400);
            }
        };
        waiting = Llm.isLoaded() ? L.t("réfléchit") : L.t("chargement de l'IA, quelques secondes");
        dots.run();
        List<String[]> sent = new ArrayList<>(said.subList(Math.max(0, said.size() - KEEP), said.size()));
        StringBuilder text = new StringBuilder();

        new Thread(() -> {
            String error = null;
            try {
                int code = Llm.answer(home, Llm.prompt(Llm.picked(home), system(), sent), utf8 -> {
                    if (stop[0]) return false;
                    text.append(new String(utf8, StandardCharsets.UTF_8));
                    CharSequence shown = format(clean(text.toString()));
                    answer.post(() -> {
                        answer.setTag(Boolean.TRUE);
                        answer.setTextColor(Tile.ink);
                        answer.setText(shown.length() == 0 ? "…" : shown);
                        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    });
                    return true;
                });
                if (code == -2) error = L.t("La conversation est trop longue, commence-en une nouvelle avec +");
                else if (code == -1) error = L.t("L'IA ne se charge pas, essaie un modèle plus petit");
                else if (code < 0 && text.length() == 0) error = L.t("L'IA n'a pas pu répondre");
                if (error == null && !stop[0] && clean(text.toString()).isEmpty()) error = L.t("Pas de réponse");
            } catch (RuntimeException | UnsatisfiedLinkError e) {
                if (!stop[0]) error = L.t("La réponse s'est interrompue");
                android.util.Log.w("Tessel", "ask", e);
            }
            String shownError = error, got = clean(text.toString());
            answer.post(() -> {
                answer.setTag(Boolean.TRUE); // the dots stop
                if (busy != stop) return; // "+" cleared it meanwhile
                if (!got.isEmpty()) { said.add(new String[]{"assistant", got}); save(); keep(got); }
                else if (shownError == null && stop[0]) { answer.setTextColor(Tile.dim); answer.setText(L.t("arrêté")); }
                if (shownError != null) { answer.setTextColor(Tile.dim); answer.setText(shownError); retry(question, mine, answer); }
                else if (got.isEmpty() && !stop[0]) answer.setText("");
                // TalkBack reads the whole answer once it's done, not each word as it streams.
                if (!got.isEmpty()) answer.announceForAccessibility(answer.getText());
                busy = null;
                busy(false);
            });
        }).start();
    }

    /** The conversation outlives the home: written after each answer, read when the window is first made. */
    private void save() {
        JSONArray a = new JSONArray();
        for (String[] m : said.subList(Math.max(0, said.size() - 40), said.size())) a.put(new JSONArray().put(m[0]).put(m[1]));
        home.getSharedPreferences("tessel", 0).edit().putString("ask_chat", a.toString()).apply();
    }

    private void load() {
        try {
            JSONArray a = new JSONArray(home.getSharedPreferences("tessel", 0).getString("ask_chat", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String who = a.getJSONArray(i).getString(0), what = a.getJSONArray(i).getString(1);
                said.add(new String[]{who, what});
                boolean mine = who.equals("user");
                bubble(mine ? what : format(what), mine);
                if (!mine) keep(what);
            }
        } catch (org.json.JSONException ignored) { // nothing kept, or unreadable: a new conversation
        }
    }

    /** Under an answer: keep it as a note, or its first line as a task. */
    private void keep(String answer) {
        LinearLayout row = new LinearLayout(home);
        String first = plain(answer, new ArrayList<>()).trim().split("\n")[0];
        if (first.length() > 80) first = first.substring(0, 80).trim() + "…";
        String line = first;
        row.addView(small("note", L.t("Garder en note"), v -> {
            home.addEntry(true, Notebook.Entry.make(line, plain(answer, new ArrayList<>()).trim(), "perso"));
            home.toast(L.t("Note enregistrée"));
        }));
        row.addView(small("task", L.t("En faire une tâche"), v -> {
            home.addEntry(false, Notebook.Entry.make(line, "", ""));
            home.toast(L.t("Tâche ajoutée"));
        }));
        bubbles.addView(row);
    }

    private View small(String icon, String says, View.OnClickListener click) {
        Today.Icon b = new Today.Icon(home, icon, false);
        b.tint = Tile.dim;
        b.setPadding(px(13), px(13), px(13), px(13));
        b.setContentDescription(says);
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(44), px(44)));
        return b;
    }

    /**
     * The model is not on the phone yet: what it is, the one advised for this phone's memory, a button that downloads
     * it (the progress in its place), another model to choose. Once there, the question waiting is asked.
     */
    private void offer(String question) {
        if (!question.isEmpty()) bubble(question, true);
        LinearLayout card = new LinearLayout(home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(16), px(16), px(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.tile);
        g.setCornerRadius(px(20));
        card.setBackground(g);
        TextView title = text(L.t("L'IA n'est pas encore sur ce téléphone"), 17, Tile.ink);
        title.setTypeface(Ui.face(600));
        card.addView(title);
        TextView why = text("", 15, Tile.dim);
        why.setLineSpacing(0, 1.15f);
        why.setPadding(0, px(6), 0, px(14));
        card.addView(why);
        TextView go = text("", 16, Tile.onAccent);
        go.setTypeface(Ui.face(600));
        go.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Tile.ACCENT);
        pill.setCornerRadius(px(24));
        go.setBackground(pill);
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(go, new LinearLayout.LayoutParams(0, px(48), 1));
        View other = small("list", L.t("Choisir un autre modèle"), null);
        ((LinearLayout.LayoutParams) other.getLayoutParams()).leftMargin = px(8);
        row.addView(other);
        card.addView(row);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = px(10);
        bubbles.addView(card, cl);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));

        Runnable idle = () -> {
            int i = Llm.picked(home);
            why.setText(L.t("Elle répond sans connexion une fois téléchargée, et rien de ce que tu lui demandes n'est envoyé. ")
                    + (i == Llm.advised(home) ? L.t("Conseillé pour ce téléphone, ") : L.t("Choisi, ")) + Llm.MODELS[i][0] + ".");
            go.setText(L.t("Télécharger, ") + Llm.size(i));
            go.setContentDescription(null);
            other.setVisibility(View.VISIBLE);
        };
        Llm.Progress progress = (done, total, error) -> {
            if (!card.isAttachedToWindow()) { Llm.Download.listen(null); return; }
            if (error == null && Llm.ready(home)) { // there: the card goes, the question goes
                Llm.Download.listen(null);
                bubbles.removeView(card);
                if (!question.isEmpty()) { bubbles.removeViewAt(bubbles.getChildCount() - 1); ask(question); }
                else focus();
                return;
            }
            if (error != null) { idle.run(); why.setText(error); return; }
            int pc = total > 0 ? (int) (done * 100 / total) : 0;
            go.setText(L.t("Arrêter, ") + pc + " %");
            go.setContentDescription(L.t("Téléchargement, ") + pc + L.t(" %, toucher pour arrêter"));
            why.setText(String.format(L.locale(), "%.1f ", done / 1e9) + L.t("sur ") + String.format(L.locale(), "%.1f", total / 1e9) + L.t(" Go")
                    + L.t(", tu peux fermer cette fenêtre, il continue."));
            other.setVisibility(View.GONE);
        };
        go.setOnClickListener(v -> {
            if (Llm.Download.running()) { Llm.Download.cancel(); return; }
            String err = Llm.Download.start(home, Llm.picked(home));
            if (err != null) why.setText(err);
            else Llm.Download.listen(progress);
        });
        other.setOnClickListener(v -> chooseModel(home, idle));
        idle.run();
        if (Llm.Download.running()) Llm.Download.listen(progress);
    }

    /**
     * The models, each with a badge for this phone (Conseillé lit, Compatible outlined, Trop lourd grey, its name
     * dimmed) and its size below; picked runs once one is chosen.
     */
    static void chooseModel(Home home, Runnable picked) {
        int n = Llm.MODELS.length, advised = Llm.advised(home);
        CharSequence[] names = new CharSequence[n];
        String[] icons = new String[n];
        for (int i = 0; i < n; i++) {
            boolean heavy = i != advised && Llm.heavy(home, i);
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(Llm.MODELS[i][0]);
            if (heavy) b.setSpan(new android.text.style.ForegroundColorSpan(Tile.dim), 0, b.length(), 0);
            b.append(' ');
            int at = b.length();
            b.append(i == advised ? L.t("Conseillé") : heavy ? L.t("Trop lourd") : L.t("Compatible"));
            b.setSpan(new Badge(home, i == advised ? Badge.LIT : heavy ? Badge.GREY : Badge.RING), at, b.length(), 0);
            at = b.length();
            b.append('\n').append(Llm.size(i));
            b.setSpan(new android.text.style.ForegroundColorSpan(Tile.dim), at, b.length(), 0);
            b.setSpan(new android.text.style.RelativeSizeSpan(0.8125f), at, b.length(), 0); // 13 sp under 16
            names[i] = b;
            icons[i] = i == Llm.picked(home) ? "check" : "spark";
        }
        home.dialog().setTitle(L.t("Modèle")).setIcons(icons).setItems(names, (d, i) -> { Llm.pick(home, i); picked.run(); })
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /** A short pill drawn around its text, on the text's line: lit (accent), outlined, or grey. */
    static final class Badge extends android.text.style.ReplacementSpan {
        static final int LIT = 0, RING = 1, GREY = 2;
        private final int kind;
        private final float dp;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Badge(android.content.Context c, int kind) {
            this.kind = kind;
            dp = c.getResources().getDisplayMetrics().density;
            p.setTypeface(Ui.face(600));
            p.setTextSize(12 * c.getResources().getDisplayMetrics().scaledDensity);
        }

        @Override public int getSize(android.graphics.Paint paint, CharSequence t, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
            if (fm != null) paint.getFontMetricsInt(fm); // the line keeps its own height
            return Math.round(8 * dp + p.measureText(t, start, end) + 16 * dp); // 8 dp from the name, 8 dp inside each side
        }

        @Override public void draw(android.graphics.Canvas c, CharSequence t, int start, int end, float x, int top, int y, int bottom, android.graphics.Paint paint) {
            android.graphics.Paint.FontMetrics m = paint.getFontMetrics();
            float mid = y + (m.ascent + m.descent) / 2, h = 20 * dp, w = p.measureText(t, start, end) + 16 * dp, left = x + 8 * dp;
            android.graphics.RectF r = new android.graphics.RectF(left, mid - h / 2, left + w, mid + h / 2);
            int fill = kind == LIT ? Tile.ACCENT : kind == GREY ? Tile.line : 0;
            if (fill != 0) { p.setStyle(android.graphics.Paint.Style.FILL); p.setColor(fill); c.drawRoundRect(r, h / 2, h / 2, p); }
            else { p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(dp); p.setColor(Tile.dim); r.inset(dp / 2, dp / 2); c.drawRoundRect(r, h / 2, h / 2, p); }
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(kind == LIT ? Tile.onAccent : kind == GREY ? Tile.dim : Tile.ink);
            android.graphics.Paint.FontMetrics bm = p.getFontMetrics();
            c.drawText(t, start, end, left + 8 * dp, mid - (bm.ascent + bm.descent) / 2, p);
        }
    }

    /** "?" typed in the bar: the model loads now, so the seconds it takes are spent while the question is written. */
    static void warm(Home home) {
        if (Llm.ready(home)) new Thread(() -> Llm.warm(home)).start();
    }

    /** The system prompt, with the day: a model doesn't know them. */
    private static String system() {
        return L.t(SYSTEM) + " " + L.t("Nous sommes le ")
                + new java.text.SimpleDateFormat("EEEE d MMMM yyyy", L.locale()).format(new java.util.Date()) + "."; // the day, not the minute: the prompt's start stays the same, so only the new question is read
    }

    /** What the dots follow while no word has come. */
    private volatile String waiting = "";

    /** Under a failed answer: "Réessayer" asks the same question again, in its place. */
    private void retry(String question, View mine, TextView answer) {
        TextView again = text(L.t("Réessayer"), 15, Tile.accentInk);
        again.setTypeface(Ui.face(600));
        again.setMinHeight(px(48));
        again.setGravity(Gravity.CENTER_VERTICAL);
        again.setOnClickListener(v -> {
            if (busy != null) return;
            bubbles.removeView(mine);
            bubbles.removeView(answer);
            bubbles.removeView(again);
            if (!said.isEmpty() && said.get(said.size() - 1)[0].equals("user")) said.remove(said.size() - 1);
            ask(question);
        });
        bubbles.addView(again);
    }

    /**
     * The little Markdown small models write, read as text: **bold** in bold, "* " and "- " lists as bullets, "#" titles
     * in bold. An unclosed ** (still streaming) shows nothing until it closes.
     */
    static CharSequence format(String s) {
        List<int[]> bold = new ArrayList<>();
        android.text.SpannableString out = new android.text.SpannableString(plain(s, bold));
        for (int[] b : bold) out.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), b[0], b[1], 0);
        return out;
    }

    /** format's text, with the bold ranges (start, end) added to bold: plain Java, so the checks can run it. */
    static String plain(String s, List<int[]> bold) {
        StringBuilder out = new StringBuilder();
        String[] lines = s.split("\n", -1);
        for (int n = 0; n < lines.length; n++) {
            String line = lines[n];
            boolean title = false;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*#{1,6}\\s+").matcher(line);
            if (m.find()) { line = line.substring(m.end()); title = true; }
            line = line.replaceFirst("^(\\s*)[*-]\\s+", "$1• ");
            int start = out.length();
            String[] parts = line.split("\\*\\*", -1);
            for (int k = 0; k < parts.length; k++) {
                if (k == parts.length - 1 && k % 2 == 1) break; // an opening ** not yet closed
                int at = out.length();
                out.append(parts[k]);
                if (k % 2 == 1 && out.length() > at) bold.add(new int[]{at, out.length()});
            }
            if (title && out.length() > start) bold.add(new int[]{start, out.length()});
            if (n < lines.length - 1) out.append('\n');
        }
        return out.toString();
    }

    /** The answer without a model's thinking, should it think anyway, nor surrounding blank lines. */
    static String clean(String s) {
        s = s.replaceAll("(?s)<think>.*?(</think>|$)", "");
        return s.trim();
    }
}
