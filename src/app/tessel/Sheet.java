package app.tessel;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Tessel's own dialog: a sheet rising from the bottom, outlined like every surface, with a lowercase title, a list or a
 * form, and the buttons in a row (the main one filled in the accent). Built like AlertDialog.Builder, which it replaces.
 */
final class Sheet {
    private final Context c;
    private final float dp;
    private CharSequence title, message;
    private View view;
    private CharSequence[] items;
    private String[] icons;
    private android.graphics.drawable.Drawable[] pics; // per-row pictures (an app's shortcuts), in place of a line icon
    private android.graphics.drawable.Drawable titlePic;
    private ScrollView scroll; // the items' list: a pull starts only once it is at its top
    private boolean[] checked;
    private DialogInterface.OnClickListener itemClick;
    private DialogInterface.OnMultiChoiceClickListener multiClick;
    private CharSequence yes, no, other;

    private DialogInterface.OnClickListener onYes, onNo, onOther;

    /** A deletion asked plainly: what goes as the title, what it means beneath, "Supprimer" in the accent. */
    static void delete(Home h, String what, String means, Runnable go) {
        h.dialog().setTitle(what).setMessage(means).setPositiveButton(L.t("Supprimer"), (d, i) -> go.run())
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    Sheet(Context c) {
        this.c = c;
        dp = c.getResources().getDisplayMetrics().density;
    }

    private int px(float v) { return Math.round(v * dp); }

    Sheet setTitle(CharSequence t) { title = t; return this; }

    /** One icon per item (Icons names), drawn before its words. */
    Sheet setIcons(String... names) { icons = names; return this; }

    /** Pictures for the first rows (null = use the line icon); and one beside the title. */
    Sheet setPictures(android.graphics.drawable.Drawable[] p) { pics = p; return this; }
    Sheet setTitlePicture(android.graphics.drawable.Drawable p) { titlePic = p; return this; }

    /** The item that destroys something (Désinstaller): its icon in red, whatever the accent. */

    private String[] actions, actionIcons, actionSays;
    private int actionDanger = -1, actionLit = -1;
    private DialogInterface.OnClickListener actionClick;

    /**
     * A row of small tiles under the title (icon, short name), for a sheet whose own actions would otherwise each take a
     * line: the app menu. says: what TalkBack reads for each (null: the name). lit: a tile shown on (filled), or -1.
     */
    Sheet setActions(String[] names, String[] icons, String[] says, int danger, int lit, DialogInterface.OnClickListener click) {
        actions = names; actionIcons = icons; actionSays = says; actionDanger = danger; actionLit = lit; actionClick = click;
        return this;
    }

    Sheet setMessage(CharSequence m) { message = m; return this; }

    Sheet setView(View v) { view = v; return this; }

    Sheet setItems(CharSequence[] list, DialogInterface.OnClickListener click) { items = list; itemClick = click; return this; }

    Sheet setMultiChoiceItems(CharSequence[] list, boolean[] on, DialogInterface.OnMultiChoiceClickListener click) {
        items = list;
        checked = on;
        multiClick = click;
        return this;
    }

    /** The main action, filled in the accent. */
    Sheet setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { yes = t; onYes = l; return this; }

    /** Cancel, close, or delete: a plain text button. */
    Sheet setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { no = t; onNo = l; return this; }

    Sheet setNeutralButton(CharSequence t, DialogInterface.OnClickListener l) { other = t; onOther = l; return this; }

    Dialog show() {
        Dialog d = create();
        d.show();
        return d;
    }

    Dialog create() {
        Ui.Rising d = new Ui.Rising(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = new Pull(c, d);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(10), px(20), px(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Tile.bg);
        float r = px(24); // as the dock and the activity card
        float foot = r; // it floats over the bar, as the dock and the card: rounded all round
        bg.setCornerRadii(new float[]{r, r, r, r, foot, foot, foot, foot});
        bg.setStroke(Math.round(1.5f * dp), Tile.edge); // it floats: the marked edge, as the island
        box.setBackground(Tile.soft ? new Tile.Soft(r, foot) : bg); // full surfaces: lit from above, as the rest

        View grip = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.line);
        g.setCornerRadius(px(2));
        grip.setBackground(g);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(36), px(4));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.bottomMargin = px(14);
        box.addView(grip, gl);

        if (!TextUtils.isEmpty(title)) {
            TextView t = text(title.toString().toLowerCase(L.locale()), 22, Tile.ink, 700);
            t.setPadding(0, 0, 0, px(6));
            if (titlePic != null) { // the app's icon beside its name: you see which app you act on
                LinearLayout head = new LinearLayout(c);
                head.setGravity(Gravity.CENTER_VERTICAL);
                View pic = new View(c);
                pic.setBackground(titlePic);
                pic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(32), px(32));
                pl.rightMargin = px(12); // no bottom margin: centred in a row that did not count it, it lost its top
                head.setPadding(0, 0, 0, px(6));
                head.addView(pic, pl);
                head.addView(t);
                box.addView(head);
            } else box.addView(t);
        }
        if (!TextUtils.isEmpty(message)) {
            // Alone, the message is the question asked: as large as a title, so it reads at a glance.
            boolean alone = TextUtils.isEmpty(title);
            TextView m = alone ? text(message, 22, Tile.ink, 700) : text(message, 15, Tile.dim, 400);
            m.setPadding(0, px(2), 0, px(6));
            box.addView(m);
        }
        if (view != null) {
            if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
            LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            vl.topMargin = px(6);
            box.addView(view, vl);
        }
        if (actions != null) box.addView(actionRow(d));
        if (items != null) box.addView(list(d), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (yes != null || no != null || other != null) box.addView(buttons(d));

        android.widget.FrameLayout around = new android.widget.FrameLayout(c); // the dock's and the bar's margins
        around.setPadding(px(12), 0, px(12), px(8));
        around.addView(box);
        d.setContentView(around);
        d.card = box; // rises and goes down with Tessel's spring
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(0.6f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (view != null ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : 0));
        return d;
    }

    /** The items, one per row; a long list scrolls within at most 60% of the screen. */
    private View list(Dialog d) {
        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            int k = i;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(px(52));
            if (pics != null && i < pics.length && pics[i] != null) {
                android.widget.ImageView pic = new android.widget.ImageView(c);
                pic.setImageDrawable(pics[i]);
                pic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(24), px(24));
                ip.rightMargin = px(14);
                row.addView(pic, ip);
            } else if (icons != null && i < icons.length && icons[i] != null) {
                Today.Icon ic = new Today.Icon(c, icons[i], false);
                ic.tint = Tile.ink;
                ic.setPadding(px(1), px(1), px(1), px(1));
                ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(24), px(24));
                ip.rightMargin = px(14);
                row.addView(ic, ip);
            }
            TextView t = text(items[i], 16, Tile.ink, 400);
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            if (checked != null) {
                Box b = new Box(c, checked[i]);
                row.addView(b, new LinearLayout.LayoutParams(px(22), px(22)));
                row.setOnClickListener(v -> {
                    checked[k] = !checked[k];
                    b.on = checked[k];
                    b.invalidate();
                    row.setContentDescription(items[k] + (checked[k] ? L.t(", coché") : L.t(", non coché")));
                    if (multiClick != null) multiClick.onClick(d, k, checked[k]);
                });
                row.setContentDescription(items[i] + (checked[i] ? L.t(", coché") : L.t(", non coché")));
            } else {
                row.setOnClickListener(v -> {
                    d.dismiss();
                    if (itemClick != null) itemClick.onClick(d, k);
                });
            }
            rows.addView(row);
            if (i < items.length - 1) {
                View line = new View(c);
                line.setBackgroundColor(Tile.line);
                rows.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
            }
        }
        int max = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.6f);
        ScrollView s = scroll = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        s.setVerticalScrollBarEnabled(false);
        s.addView(rows);
        return s;
    }

    /** The actions as tiles in one row, like the home's buttons; the names shrink to fit rather than cut. */
    private View actionRow(Dialog d) {
        if (c.getResources().getConfiguration().fontScale >= 1.3f) return actionLines(d); // a large font: one line each, whole
        LinearLayout row = new LinearLayout(c);
        row.setPadding(0, px(8), 0, px(items != null ? 10 : 4));
        java.util.List<TextView> names = new java.util.ArrayList<>();
        for (int i = 0; i < actions.length; i++) {
            int k = i;
            int tint = i == actionDanger ? 0xFFE5484D : Tile.ink; // not the accent when on: with a red accent it read as the danger
            LinearLayout cell = new LinearLayout(c);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            // On (a favourite): the tile filled, as a selected chip; off: outlined only.
            cell.setBackground(Tile.outline(px(14), i == actionLit ? (Tile.ink & 0x00FFFFFF) | 0x26000000 : 0));
            cell.setMinimumHeight(px(68));
            cell.setPadding(px(6), px(10), px(6), px(8)); // a name never touches its tile's edge: it shrinks first
            Today.Icon ic = new Today.Icon(c, actionIcons[i], false);
            ic.tint = tint;
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(ic, new LinearLayout.LayoutParams(px(22), px(22)));
            TextView t = text(actions[i], 12, tint, 500);
            t.setMaxLines(1);
            t.setGravity(Gravity.CENTER);
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP);
            t.setPadding(0, px(6), 0, 0);
            names.add(t);
            cell.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            cell.setContentDescription(actionSays != null && actionSays[i] != null ? actionSays[i] : actions[i]);
            cell.setOnClickListener(v -> {
                d.dismiss();
                actionClick.onClick(d, k);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(i == 0 ? 0 : px(3), 0, i == actions.length - 1 ? 0 : px(3), 0);
            row.addView(cell, lp);
        }
        row.post(() -> { // each name shrank on its own; all take the smallest, so the row reads as one
            float least = Float.MAX_VALUE;
            for (TextView t : names) least = Math.min(least, t.getTextSize());
            for (TextView t : names) {
                t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, least);
            }
        });
        return row;
    }

    /** The same actions as lines, for a large font: the tiles' names would no longer fit. */
    private View actionLines(Dialog d) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < actions.length; i++) {
            int k = i, tint = i == actionDanger ? 0xFFE5484D : Tile.ink;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(px(52));
            Today.Icon ic = new Today.Icon(c, actionIcons[i], false);
            ic.tint = tint;
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(24), px(24));
            ip.rightMargin = px(14);
            row.addView(ic, ip);
            String say = actionSays != null && actionSays[i] != null ? actionSays[i] : actions[i];
            row.addView(text(say, 16, tint, 400), // the long name: there is room
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            row.setOnClickListener(v -> { d.dismiss(); actionClick.onClick(d, k); });
            box.addView(row);
            View line = new View(c);
            line.setBackgroundColor(Tile.line);
            box.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
        }
        return box;
    }

    /** A button's icon by its word, or null: then it stays a word (Réessayer, Renommer…). */
    static String iconFor(CharSequence word) {
        String w = String.valueOf(word);
        if (w.equals(L.t("Annuler")) || w.equals(L.t("Fermer"))) return "close";
        if (w.equals(L.t("Supprimer")) || w.equals(L.t("Retirer"))) return "trash";
        if (w.equals(L.t("D'origine"))) return "rotate";
        if (w.equals(L.t("Mettre à jour"))) return "download";
        if (w.equals(L.t("Plus tard"))) return "clock";
        for (String ok : new String[]{"Enregistrer", "OK", "Choisir", "Ajouter", "Créer", "Valider", "Appliquer"})
            if (w.equals(L.t(ok))) return "check";
        return null;
    }

    /** Round icons where the word has one (close, trash, a filled check), their words read by TalkBack; else words. */
    private View buttons(Dialog d) {
        if ((yes == null || iconFor(yes) != null) && (no == null || iconFor(no) != null) && (other == null || iconFor(other) != null))
            return roundButtons(d);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(16), 0, 0);
        if (other != null) row.addView(plain(other, onOther, d, DialogInterface.BUTTON_NEUTRAL));
        if (no != null) row.addView(plain(no, onNo, d, DialogInterface.BUTTON_NEGATIVE));
        row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        if (yes != null) {
            TextView b = text(yes, 15, Tile.onAccent, 600);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(px(48));
            b.setPadding(px(22), 0, px(22), 0);
            b.setBackground(Tile.outline(px(24), Tile.ACCENT));
            b.setOnClickListener(v -> {
                d.dismiss();
                if (onYes != null) onYes.onClick(d, DialogInterface.BUTTON_POSITIVE);
            });
            row.addView(b);
        }
        return row;
    }

    private View roundButtons(Dialog d) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(16), 0, 0);
        if (other != null) row.addView(round(iconFor(other), other, false, onOther, d, DialogInterface.BUTTON_NEUTRAL));
        if (no != null) row.addView(round(iconFor(no), no, false, onNo, d, DialogInterface.BUTTON_NEGATIVE));
        row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        if (yes != null) row.addView(round(iconFor(yes), yes, true, onYes, d, DialogInterface.BUTTON_POSITIVE));
        return row;
    }

    private View round(String icon, CharSequence say, boolean main, DialogInterface.OnClickListener l, Dialog d, int which) {
        Today.Icon b = new Today.Icon(c, icon, false);
        b.tint = main ? Tile.onAccent : Tile.ink;
        b.setPadding(px(16), px(16), px(16), px(16));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(main ? Tile.ACCENT : Tile.line);
        b.setBackground(g);
        b.setContentDescription(say);
        b.setOnClickListener(v -> {
            d.dismiss();
            if (l != null) l.onClick(d, which);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(52), px(52));
        lp.rightMargin = main ? 0 : px(10);
        b.setLayoutParams(lp);
        return b;
    }

    private View plain(CharSequence label, DialogInterface.OnClickListener l, Dialog d, int which) {
        TextView b = text(label, 15, Tile.dim, 500);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(48));
        b.setPadding(px(4), 0, px(16), 0);
        b.setOnClickListener(v -> {
            d.dismiss();
            if (l != null) l.onClick(d, which);
        });
        return b;
    }

    private TextView text(CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Ui.face(weight));
        return t;
    }

    /** A text field in Tessel's style: an outlined pill, the caret in the accent. */
    /**
     * Asks for one line of text, the same way everywhere (Renommer, Salutation, a button's name, the city): the keyboard
     * opens on the field, what is there is selected, Enter does what the main button does. other (with its word) is the
     * neutral button (D'origine, Retirer), or null. Returns the field, for a caller's input type.
     */
    static EditText ask(Context c, String title, String hint, String value, int max, String okWord,
                        java.util.function.Consumer<String> ok, String otherWord, Runnable other) {
        EditText e = field(c, hint, value, false);
        e.setSelectAllOnFocus(true);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        if (max > 0) e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});
        Sheet s = new Sheet(c).setTitle(title).setView(e).setPositiveButton(okWord, (d, w) -> ok.accept(e.getText().toString().trim()));
        if (other != null) s.setNeutralButton(otherWord, (d, w) -> other.run());
        Dialog d = s.setNegativeButton(L.t("Annuler"), null).show();
        e.setOnEditorActionListener((v, action, ev) -> {
            if (ev != null && ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return true; // a hardware Enter comes twice: once
            ok.accept(e.getText().toString().trim());
            d.dismiss();
            return true;
        });
        e.requestFocus();
        e.postDelayed(() -> c.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(e, 0), 250);
        return e;
    }

    static EditText field(Context c, String hint, String value, boolean multi) {
        float dp = c.getResources().getDisplayMetrics().density;
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setSelection(value.length());
        e.setTextColor(Tile.ink);
        e.setHintTextColor(Tile.dim);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, multi ? 15 : 17);
        e.setTypeface(Ui.face(multi ? 400 : 600));
        e.setBackground(Tile.outline(Math.round(14 * dp), 0));
        int p = Math.round(14 * dp);
        e.setPadding(p, Math.round(12 * dp), p, Math.round(12 * dp));
        GradientDrawable caret = new GradientDrawable();
        caret.setColor(Tile.ACCENT);
        caret.setSize(Math.round(2 * dp), Math.round(20 * dp));
        e.setTextCursorDrawable(caret);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multi ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multi) { e.setMinLines(4); e.setGravity(Gravity.TOP); }
        else e.setSingleLine();
        return e;
    }

    /** A tick box for a list with choices: an empty ring, or filled in the accent with a check. */
    private static final class Box extends View {
        boolean on;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Box(Context c, boolean on) {
            super(c);
            this.on = on;
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float d = getResources().getDisplayMetrics().density, r = getWidth() / 2f - d, cx = getWidth() / 2f, cy = getHeight() / 2f;
            p.setStrokeWidth(1.6f * d);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setStyle(on ? android.graphics.Paint.Style.FILL : android.graphics.Paint.Style.STROKE);
            p.setColor(on ? Tile.ACCENT : Tile.dim);
            cv.drawCircle(cx, cy, r, p);
            if (!on) return;
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setColor(Tile.onAccent);
            android.graphics.Path t = new android.graphics.Path();
            t.moveTo(cx - r * 0.45f, cy + r * 0.02f);
            t.lineTo(cx - r * 0.1f, cy + r * 0.38f);
            t.lineTo(cx + r * 0.48f, cy - r * 0.34f);
            cv.drawPath(t, p);
        }
    }

    /** The sheet follows a pull down and goes past Ui.COMMIT of its height or on a flick; else it springs back. */
    private final class Pull extends LinearLayout {
        private final Dialog d;
        private float y0, x0;
        private android.view.VelocityTracker vt;

        Pull(Context c, Dialog d) { super(c); this.d = d; }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); x0 = e.getRawX(); return false; }
            if (e.getActionMasked() != android.view.MotionEvent.ACTION_MOVE) return false;
            float dy = e.getRawY() - y0;
            boolean top = scroll == null || !scroll.canScrollVertically(-1);
            if (dy > Ui.slop(this) && dy > 1.5f * Math.abs(e.getRawX() - x0) && top) { y0 = e.getRawY(); Ui.stop(this); return true; }
            return false;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (vt == null) vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: y0 = e.getRawY(); return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    setTranslationY(Math.max(0, e.getRawY() - y0));
                    Ui.detent(this, getTranslationY() > getHeight() * Ui.COMMIT);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getYVelocity();
                    vt.recycle();
                    vt = null;
                    Ui.detentEnd(this);
                    if (v > Ui.flick(this) || getTranslationY() > getHeight() * Ui.COMMIT) {
                        Ui.done(this);
                        Ui.settle(this, true, getHeight(), Math.max(0, v), d::cancel);
                    } else Ui.settle(this, true, 0, v, null);
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
