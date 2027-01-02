package app.tessel;

import android.app.Notification;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The hub's rows: headings, avatars, app icons, contact photos and the undo line. See HubBase.
 */
abstract class HubRows extends HubCards {
    HubRows(Context c) { super(c); }

    static java.util.Set<String> seen(Context c) {
        return new java.util.HashSet<>(c.getSharedPreferences("hub_seen", Context.MODE_PRIVATE).getStringSet("ids", java.util.Collections.emptySet()));
    }

    TextView text(String s, float sp, int color) { return label(getContext(), s, sp, color); }

    /** The row just read in place, whose dot fades out on its next fill. */
    String fadingRead;

    /** Rows shown open (their whole text and actions), by notification key or kind and time. */
    static final java.util.Set<String> opened = new java.util.HashSet<>();

    /** A 48 dp round shortcut on a filled plate, for the hub's header. */
    View round(String icon, String say, View.OnClickListener go) {
        Today.Icon b = new Today.Icon(getContext(), icon, false);
        b.tint = Tile.ink;
        b.setPadding(px(13), px(13), px(13), px(13));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Tile.bg);
        bg.setStroke(Math.max(1, Math.round(dp)), Tile.line); // as every round control: outlined (the popup's float: Tile.edge)
        b.setBackground(Tile.soft ? Tile.outline(px(99), 0) : bg);
        b.setContentDescription(say);
        b.setOnClickListener(go);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(48), px(48));
        lp.leftMargin = px(10);
        b.setLayoutParams(lp);
        return b;
    }

    /** A part's title ("Aujourd'hui", "Reçu"), as the day's own: small, dim, its left edge on what it heads. */
    void section(String name, int left) {
        TextView t = heading(getContext(), name);
        t.setPadding(left, px(26), 0, px(10)); // more room above a part than below its title; as "Aujourd'hui"
        t.setAccessibilityHeading(true);
        box.addView(t);
        nameLast("part:" + name);
    }

    /** The plate of "Aujourd'hui": the tasks' and the events' alike. */
    static LinearLayout dayPlate(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout plate = new LinearLayout(c);
        plate.setOrientation(LinearLayout.VERTICAL);
        plate.setBackground(Tile.outline(Math.round(18 * d), 0)); // as the hub's rows: one plate for all
        plate.setClipToOutline(true); // a line's press ripple keeps to the rounded corners
        return plate;
    }

    /** One line of "Aujourd'hui", 52 dp: what leads (an hour, the tasks' icon) in its column, the title, then a word on the right. */
    static LinearLayout dayLine(Context c, View lead, String title, String right) {
        float d = c.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator px = v -> Math.round(v * d);
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(px.applyAsInt(52));
        line.setPadding(px.applyAsInt(INSET_DP), px.applyAsInt(10), px.applyAsInt(INSET_DP), px.applyAsInt(10));
        FrameLayout col = new FrameLayout(c); // every title starts on the same line
        FrameLayout.LayoutParams lp = lead.getLayoutParams() instanceof FrameLayout.LayoutParams given ? given // an icon brings its size
                : new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        if (lead instanceof Today.Icon) lp.leftMargin = px.applyAsInt(25) - lp.width / 2; // an icon centred in the avatars' column
        col.addView(lead, lp);
        line.addView(col, new LinearLayout.LayoutParams(px.applyAsInt(64), LinearLayout.LayoutParams.WRAP_CONTENT)); // words at 14 + 64, as every plate's
        TextView what = label(c, title, 16, Tile.ink);
        what.setTag("big");
        what.setSingleLine();
        what.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(what, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (right != null) {
            TextView r = label(c, right, 13, Tile.dim);
            r.setPadding(px.applyAsInt(10), 0, 0, 0);
            line.addView(r);
        }
        return line;
    }

    /** A part's title, the hub's and the day's: small, firm, dim. */
    static TextView heading(Context c, String name) {
        TextView t = label(c, name, 15, Tile.dim);
        t.setTypeface(Ui.face(600));
        t.setAccessibilityHeading(true);
        return t;
    }

    /** The breath between two rows: each row is its own outlined plate, as the settings' panels. */
    void rule() {
        box.addView(new View(getContext()), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(10))); // as the day's cards
    }

    /** One line of the hub, as a conversation list: an avatar (initials, or the app's or kind's icon) with the kind's small badge,
     * the name and the time (and a red dot while unread), the text, then "app · kind". A tap opens it in place: the whole text
     * and its actions; a sideways swipe dismisses a notification. Permission hints keep the card. */
    void row(Item i) {
        if (AGENDA.equals(i.kind) && !selecting) { // today's events: one plate, a line each, as a day planner
            View last = box.getChildCount() == 0 ? null : box.getChildAt(box.getChildCount() - 1);
            LinearLayout plate;
            if (last != null && "events".equals(last.getTag())) {
                plate = (LinearLayout) last;
                View r = new View(getContext()); // from where the titles start
                r.setBackgroundColor(Tile.line);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp)));
                rl.leftMargin = px(INSET_DP + 64);
                plate.addView(r, rl);
            } else {
                plate = dayPlate(getContext());
                plate.setTag("events");
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = px(10); // the rows' breath
                box.addView(plate, lp);
                nameLast("events");
            }
            boolean allDay = i.preview.equals(L.t("Toute la journée"));
            // The hour first, in the accent, figures aligned: the eye runs down the times, as in an agenda.
            TextView when = text(allDay ? L.t("journée") : time(i.at), 15, Tile.accentInk);
            when.setTypeface(Ui.face(600));
            when.setFontFeatureSettings("tnum");
            long left = i.at - System.currentTimeMillis();
            String soon = allDay ? null : left <= 0 ? L.t("en cours") : left < 60_000 * 60 ? L.t("dans ") + Math.max(1, left / 60_000) + " min"
                    : left < 3 * 3_600_000 ? L.t("dans ") + Math.round(left / 3_600_000f) + " h" : null;
            LinearLayout line = dayLine(getContext(), when, i.who, soon);
            line.setOnClickListener(i.open);
            line.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Tile.line), null,
                    new android.graphics.drawable.ColorDrawable(0xffffffff))); // pressed: a soft flash inside the plate
            line.setContentDescription(i.who + ", " + i.preview + (soon != null ? ", " + soon : ""));
            plate.addView(line);
            return;
        }
        if (i.at == 0 && i.key == null) { // a permission hint keeps the card
            String icon = i.kind.equals(CALLS) ? "phone" : i.kind.equals(AGENDA) ? "calendar" : "bell";
            LinearLayout card = card(getContext(), icon, i.who, i.preview, null, false, false, false);
            card.setOnClickListener(i.open);
            card.setContentDescription(i.who + ", " + i.preview);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = px(10);
            box.addView(card, lp);
            return;
        }
        // An earlier message of a conversation goes with it: Android keeps them as one notification, swiped from its newest row.
        if (i.part != 0 && i.key != null && pending.containsKey(i.key)) return;
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(px(INSET_DP), px(INSET_DP), px(INSET_DP), px(INSET_DP)); // inside its plate
        if (i.key != null && !selecting && i.part == 0) swipeAway(row, i);
        if (i.key != null && pending.containsKey(i.key)) undoLine(row, i);
        else fill(row, i);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        box.addView(row, rl);
        nameLast("row:" + id(i));
        if (stacked(i) && !selecting) { // a closed stack: the edge of the next card shows under it, as a deck
            View deck = new View(getContext()) {
                private final android.graphics.Paint line = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.RectF r = new android.graphics.RectF();
                @Override protected void onDraw(android.graphics.Canvas c) {
                    c.clipRect(0, 0, getWidth(), getHeight()); // the hub doesn't clip its rows (their transitions): this does
                    line.setStyle(android.graphics.Paint.Style.STROKE);
                    line.setStrokeWidth(Math.max(1, Math.round(dp)));
                    line.setColor(Tile.line);
                    float in = line.getStrokeWidth() / 2;
                    r.set(in, -px(40), getWidth() - in, getHeight() - in); // its top hidden behind the row: only its rounded bottom shows
                    c.drawRoundRect(r, px(16), px(16), line);
                }
            };
            deck.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(7));
            dl.leftMargin = dl.rightMargin = px(12);
            box.addView(deck, dl);
            nameLast("deck:" + id(i));
        }
    }

    /** A row's content, rebuilt in place when it opens or closes: the list around it stays as it is. */
    void fill(LinearLayout row, Item i) {
        row.removeAllViews();
        String id = id(i);
        boolean open = opened.contains(id);
        String kind = i.kind.equals(TEXTS) ? "Message" : i.kind.equals(MAIL) ? "Mail" : i.kind.equals(CALLS) ? "Appel"
                : i.kind.equals(AGENDA) ? "Agenda" : i.source != null ? i.source : "Notification";
        String icon = i.kind.equals(TEXTS) ? "message" : i.kind.equals(MAIL) ? "mail" : i.kind.equals(CALLS) ? "phone"
                : i.kind.equals(AGENDA) ? "calendar" : "bell";
        boolean person = i.kind.equals(TEXTS) || i.kind.equals(MAIL) || i.kind.equals(CALLS);
        boolean closed = stacked(i); // a closed stack: this row stands for all of its notifications
        List<Item> all = closed ? i.group : java.util.Collections.singletonList(i);
        int unreadAll = 0;
        for (Item m : all) if (m.unread) unreadAll += m.many;
        LinearLayout top = new LinearLayout(getContext());
        top.setGravity(Gravity.CENTER_VERTICAL); // a title alone sits level with the avatar, not on its top edge
        boolean chosen = selecting && allPicked(all);
        int[] pad = {row.getPaddingLeft(), row.getPaddingTop(), row.getPaddingRight(), row.getPaddingBottom()};
        row.setBackground(chosen ? chosenPlate() : Tile.outline(px(18), 0)); // its own plate, as a settings panel
        row.setPadding(pad[0], pad[1], pad[2], pad[3]); // the plate's inset would otherwise become the row's padding
        top.addView(chosen ? tick() : avatar(i, person, i.badge != null ? i.badge : icon, closed),
                new LinearLayout.LayoutParams(px(50), px(50)));

        LinearLayout words = new LinearLayout(getContext());
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px(14), 0, 0, 0);
        LinearLayout head = new LinearLayout(getContext());
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(i.who, 18, Tile.ink);
        boolean fading = id.equals(fadingRead) && unreadAll == 0; // just read here: the dot fades, then the name lightens
        name.setTypeface(Ui.face(unreadAll > 0 || fading ? 600 : 400)); // bold while unread, as a mail list
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView when = text(time(i.at), 13, Tile.dim); // as every plate's time
        when.setPadding(px(10), 0, 0, 0);
        head.addView(when);
        if (unreadAll > 1) { // several messages: their number on an accent pill, where the dot goes
            TextView n = text(String.valueOf(unreadAll), 12, Tile.onAccent);
            n.setTypeface(Ui.face(700));
            n.setGravity(Gravity.CENTER);
            n.setMinWidth(px(20));
            n.setPadding(px(6), 0, px(6), 0);
            GradientDrawable g = new GradientDrawable();
            g.setColor(Tile.ACCENT);
            g.setCornerRadius(px(10));
            n.setBackground(g);
            n.setContentDescription(unreadAll + L.t(" non lus"));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(20));
            dl.leftMargin = px(8);
            head.addView(n, dl);
        } else if (unreadAll > 0 || fading) {
            View dot = new View(getContext());
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Tile.ACCENT);
            dot.setBackground(g);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(px(8), px(8));
            dl.leftMargin = px(8);
            head.addView(dot, dl);
            if (fading) { // the hub may redraw meanwhile (the badges recount): the new row fades it on, until it is done
                dot.animate().alpha(0f).scaleX(0f).scaleY(0f).setDuration(Ui.T_CLOSE).withEndAction(() -> {
                    fadingRead = null;
                    head.removeView(dot);
                    name.setTypeface(Ui.face(400));
                }).start();
            }
        }
        words.addView(head);
        if (!TextUtils.isEmpty(i.preview)) {
            TextView text = text(i.preview, 16, Tile.mix(Tile.ink, Tile.bg, 0.82f));
            text.setMaxLines(open && !closed ? 30 : unreadAll > 0 ? 2 : 1); // what was seen, on one line: the new reads first
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setPadding(0, px(3), 0, 0);
            words.addView(text);
        }
        // "WhatsApp · Message"; a call or an app already says what it is, so only where it came from.
        String meta = i.kind.equals(CALLS) || i.kind.equals(APPS) || i.kind.equals(AGENDA) ? (i.source != null ? i.source : kind)
                : i.source != null && !i.source.equals(kind) ? i.source + " · " + kind : kind;
        if (closed) meta += " · " + countLine(i);
        // The avatar already says the app (its icon, or its badge on a person): the line only for what it adds, a stack's
        // count, or a person without the app's badge. TalkBack still hears it whole (below).
        boolean shown = person ? i.badge != null || appIcon(getContext(), i.pkg, px(16)) != null : appIcon(getContext(), i.pkg, px(46)) != null;
        boolean says = closed || !shown;
        if (says) {
            TextView src = text(closed ? countLine(i) : meta, 13, Tile.dim);
            src.setSingleLine();
            src.setEllipsize(TextUtils.TruncateAt.END);
            src.setPadding(0, px(3), 0, 0);
            words.addView(src);
        }
        top.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(top);

        if (open && !closed) {
            // The foot every open plate shares: Ignore on the left, the main action on the right (reply, else open or call back).
            java.util.List<View> side = new java.util.ArrayList<>();
            View main = null;
            if (i.key != null && i.part == 0) side.add(action(getContext(), "trash", "", L.t("Ignorer"), v -> dismiss(row, i), BUTTON_DP));
            View go = null;
            if (i.open != null) {
                String say = i.kind.equals(CALLS) ? L.t("Rappeler ") + i.who : i.kind.equals(AGENDA) ? L.t("Ouvrir l'agenda")
                        : i.source != null ? L.t("Ouvrir ") + i.source : L.t("Ouvrir");
                go = action(getContext(), i.kind.equals(CALLS) ? "phone" : "external", "", say, i.open, BUTTON_DP);
            }
            if (i.reply != null) {
                main = action(getContext(), "reply", "", L.t("Réponse à ") + i.who, v -> replyBox(row, i), BUTTON_DP);
                if (go != null) side.add(go);
            } else main = go;
            if (main != null || !side.isEmpty()) row.addView(foot(getContext(), side, main));
        }
        Runnable toggle = () -> {
            if (!opened.remove(id)) {
                opened.add(id);
                if (i.unread) { fadingRead = id; markRead(java.util.Collections.singletonList(i)); } // read in place: the dot fades
            }
            android.transition.TransitionManager.beginDelayedTransition(box, new android.transition.ChangeBounds()
                    .setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING));
            fill(row, i);
        };
        if (selecting) {
            boolean on = chosen;
            row.setOnClickListener(v -> { // in place: the list doesn't move under the finger
                boolean was = allPicked(all);
                for (Item m : all) { if (was) picked.remove(id(m)); else picked.add(id(m)); } // a stack, all at once
                Ui.buzz(v, android.view.HapticFeedbackConstants.CLOCK_TICK);
                fill(row, i);
                View tk = row.findViewWithTag("tick");
                if (tk != null) { // the tick pops in, as the island's pill
                    tk.setScaleX(0.4f);
                    tk.setScaleY(0.4f);
                    tk.animate().scaleX(1).scaleY(1).setDuration(Ui.T_OPEN).setInterpolator(Ui.JELLY).start();
                }
                picks();
            });
            row.setContentDescription(i.who + ", " + (TextUtils.isEmpty(i.preview) ? "" : i.preview + ", ") + meta);
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() { // TalkBack: a check box, ticked or not
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.CheckBox.class.getName());
                    info.setCheckable(true);
                    info.setChecked(on);
                }
            });
            return;
        }
        Runnable choose = () -> fold(false, () -> { selecting = true; picked.clear(); for (Item m : all) picked.add(id(m)); refresh(); });
        if (closed) { // a tap opens the stack in place: its rows, each as it would be alone
            Runnable unfold = () -> {
                fold(false, () -> { openStacks.add(stackKey(i)); refresh(); });
            };
            row.setOnClickListener(v -> unfold.run());
            Ui.longClick(row, v -> { choose.run(); return true; });
            Ui.action(row, L.t("Choisir"), choose);
            Ui.action(row, L.t("Développer"), unfold);
            Ui.action(row, L.t("Réduire"), null);
            row.setContentDescription(i.who + ", " + countLine(i) + ", " + (TextUtils.isEmpty(i.preview) ? "" : L.t("dernière, ") + i.preview + ", ")
                    + meta + ", " + time(i.at) + (unreadAll > 0 ? L.t(", non lu") : ""));
            return;
        }
        // A tap opens the app, as on Android (prefs "hub_tap", Setup); a missed call unfolds, so a tap never calls back by mistake.
        boolean direct = i.open != null && !i.kind.equals(CALLS) && !"unfold".equals(getContext().getSharedPreferences("tessel", 0).getString("hub_tap", "open"));
        row.setOnClickListener(v -> { if (direct) i.open.onClick(v); else toggle.run(); });
        Ui.longClick(row, v -> { // a long press starts choosing, with this row already ticked
            choose.run();
            return true;
        });
        Ui.action(row, L.t("Choisir"), choose);
        Ui.action(row, open ? L.t("Réduire") : L.t("Développer"), toggle);
        Ui.action(row, open ? L.t("Développer") : L.t("Réduire"), null); // only the one that applies is offered
        row.setContentDescription(i.who + ", " + (TextUtils.isEmpty(i.preview) ? "" : i.preview + ", ") + meta + ", " + time(i.at)
                + (i.unread ? L.t(", non lu") : "") + (open ? L.t(", développé") : ""));
    }

    /** Swiped, waiting on "Rétablir": the home, the badges and the card already treat it as gone. */
    static boolean going(String key) { return pending.containsKey(key) || gone(key); }

    /** Called when Android posts a notification: one posted again under a dismissed key is new, and shows. */
    static void posted(Context c, StatusBarNotification sbn) {
        gone.remove(sbn.getKey());
        if (cameBack(c, sbn.getKey())) { // read before it was put off: new again now
            java.util.Set<String> s = seen(c);
            if (s.remove(sbn.getKey())) c.getSharedPreferences("hub_seen", Context.MODE_PRIVATE).edit().putStringSet("ids", s).apply();
            return;
        }
        // A conversation keeps its key as messages come (Signal, WhatsApp): a new one makes it unread again, in the hub and on the home.
        // shortcut: "new" is a message dated this last minute, an app re-posting an old one later stays read.
        Notification n = sbn.getNotification();
        if (!n.extras.containsKey(Notification.EXTRA_MESSAGES) || Badges.fromMe(n) || System.currentTimeMillis() - n.when > 60_000) return;
        java.util.Set<String> s = seen(c);
        if (s.remove(sbn.getKey())) c.getSharedPreferences("hub_seen", Context.MODE_PRIVATE).edit().putStringSet("ids", s).apply();
    }
    /** When a row last went for good: an empty list just after is the user's doing, worth a response. */
    long clearedAt;
    /** The empty list's check while it writes itself, kept across redraws until it is done. */
    Today.Icon writing;

    void dismiss(LinearLayout row, Item i) {
        if (pending.containsKey(i.key)) return;
        List<Item> all = stacked(i) ? new ArrayList<>(i.group) : java.util.Collections.singletonList(i); // a closed stack goes whole
        Runnable go = () -> {
            for (Item m : all) {
                pending.remove(m.key);
                undoUntil.remove(m.key);
                if (m.key.startsWith(CALL)) hideCall(m.key.substring(CALL.length()));
                else cancel(m.key);
            }
            clearedAt = android.os.SystemClock.uptimeMillis();
            refresh();
        };
        long until = android.os.SystemClock.uptimeMillis() + UNDO_MS;
        for (Item m : all) { pending.put(m.key, go); undoUntil.put(m.key, until); }
        later.postDelayed(go, UNDO_MS);
        Badges.recount(); // the home's "en attente", the badges and the card let it go now, not in four seconds
        shownItems.removeAll(all);
        if (!row.isAttachedToWindow()) { refresh(); return; } // redrawn meanwhile: the new row takes its "Rétablir" line
        row.setTranslationX(0);
        row.setAlpha(1);
        undoLine(row, i);
        counted();
    }

    void hideCall(String id) {
        android.content.SharedPreferences p = getContext().getSharedPreferences("tessel", 0);
        java.util.Set<String> ids = new java.util.HashSet<>(p.getStringSet(HIDDEN_CALLS, java.util.Collections.emptySet()));
        ids.add(id);
        p.edit().putStringSet(HIDDEN_CALLS, ids).apply();
        dropCallNotifications(ids);
        home.callsChanged();
    }

    private void undoLine(LinearLayout row, Item i) {
        row.removeAllViews();
        row.setOnClickListener(null);
        row.setContentDescription(null);
        Ui.action(row, L.t("Développer"), null);
        Ui.action(row, L.t("Réduire"), null);
        LinearLayout line = new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        boolean many = stacked(i);
        String what = many ? (person(i) ? i.who : i.source) + " · " + countLine(i) : i.who;
        TextView gone = text(what + L.t(many ? " ignorées" : " ignoré"), 15, Tile.dim);
        gone.setSingleLine();
        gone.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(gone, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView back = text(L.t("Rétablir"), 15, Tile.accentInk);
        back.setTypeface(Ui.face(600));
        back.setGravity(Gravity.CENTER);
        back.setMinHeight(px(48));
        back.setPadding(px(12), 0, px(4), 0);
        back.setOnClickListener(v -> {
            List<Item> all = many ? i.group : java.util.Collections.singletonList(i);
            Runnable go = null;
            for (Item m : all) { Runnable r = pending.remove(m.key); undoUntil.remove(m.key); if (r != null) go = r; }
            if (go != null) later.removeCallbacks(go);
            Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM);
            Badges.recount(); // back on the home too
            for (Item m : all) if (!shownItems.contains(m)) shownItems.add(m);
            fill(row, i);
            counted();
        });
        line.addView(back);
        row.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(50)));
        // The time left to undo, as a red line that runs out from the right; it picks up where it was after a redraw.
        Long until = undoUntil.get(i.key);
        long left = until == null ? 0 : until - android.os.SystemClock.uptimeMillis();
        if (left > 0) {
            View bar = new View(getContext());
            GradientDrawable g = new GradientDrawable();
            g.setColor(Tile.ACCENT);
            g.setCornerRadius(px(2));
            bar.setBackground(g);
            bar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the announcement already says it is undoable
            bar.setPivotX(0);
            bar.setScaleX(left / (float) UNDO_MS);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(3));
            bl.topMargin = px(2);
            row.addView(bar, bl);
            // with animations off it stays still and simply goes with the row
            bar.animate().scaleX(0).setDuration(left).setInterpolator(new android.view.animation.LinearInterpolator());
        }
        back.announceForAccessibility(what + L.t(many ? " ignorées, Rétablir pendant 4 secondes." : " ignoré, Rétablir pendant 4 secondes."));
    }

    /** The avatar's place while choosing: an empty ring, or the accent disc with a tick. */
    /** A chosen row: its avatar turns into the accent disc with a check, as a mail list does. */
    private View tick() {
        Today.Icon c = new Today.Icon(getContext(), "check", false);
        c.tint = Tile.onAccent;
        c.setPadding(px(14), px(14), px(14), px(14));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Tile.ACCENT);
        c.setBackground(g);
        c.setTag("tick");
        return c;
    }

    /** Under a chosen row: a soft plate, so the choice reads across the whole row. */
    private android.graphics.drawable.Drawable chosenPlate() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Tile.mix(Tile.ink, Tile.bg, 0.10f));
        g.setCornerRadius(px(16));
        return new android.graphics.drawable.InsetDrawable(g, 0, px(3), 0, px(3)); // clear of the hairlines above and below
    }

    /** A round avatar: a person's initials with the kind's small badge, else the kind's line icon (calendar, bell) on the plate. */
    private View avatar(Item i, boolean person, String kindIcon, boolean stack) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(getContext());
        boolean author = !stack && i.by != null; // a group's message: its author, not the group
        String name = author ? i.by : i.who, initials = person ? initials(name) : "";
        // The picture the app or the contacts give (a person, a parcel's thumbnail), else initials, else the app's own icon.
        android.graphics.drawable.Drawable pic = picture(getContext(), author ? i.face : i.photo), app = null;
        boolean appFace = pic == null && initials.isEmpty() && (app = appIcon(getContext(), i.pkg, px(46))) != null;
        float corner = !appFace ? -1 : AppIcon.style.equals("ios") ? px(46) * 0.225f : AppIcon.style.equals("square") ? px(46) * 0.09f : -1; // the app icon's own shape, for its plate and pile
        if (stack) { // a second disc behind, peeking out: a pile
            View back = new View(getContext());
            GradientDrawable g = new GradientDrawable();
            if (corner >= 0) g.setCornerRadius(corner); else g.setShape(GradientDrawable.OVAL);
            g.setColor(Tile.mix(Tile.ink, Tile.bg, 0.24f)); // lighter than the face: its edge reads as the next card
            back.setBackground(g);
            f.addView(back, new android.widget.FrameLayout.LayoutParams(px(46), px(46), Gravity.TOP | Gravity.END)); // up and right: clear of the kind's badge
        }
        GradientDrawable plate = new GradientDrawable();
        if (corner >= 0) plate.setCornerRadius(corner); else plate.setShape(GradientDrawable.OVAL);
        plate.setColor(initials.isEmpty() ? Tile.tile : tint(name));
        View face;
        if (pic != null) {
            android.widget.ImageView im = new android.widget.ImageView(getContext());
            im.setImageDrawable(pic);
            im.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            im.setClipToOutline(true); // the plate's oval clips the picture
            face = im;
        } else if (!initials.isEmpty()) {
            TextView t = text(initials, 17, Tile.ink);
            t.setTypeface(Ui.face(600));
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1, TypedValue.COMPLEX_UNIT_SP); // large fonts: shrinks to stay in its disc
            face = t;
        } else if (appFace) { // an app's notification: its own icon, whole
            face = new View(getContext());
            face.setForeground(app);
            plate.setColor(0);
            app = null;
        } else {
            Today.Icon ic = new Today.Icon(getContext(), kindIcon, false);
            ic.tint = Tile.mix(Tile.ink, Tile.bg, 0.75f);
            ic.setPadding(px(13), px(13), px(13), px(13));
            face = ic;
        }
        if (stack) plate.setStroke(px(2), Tile.bg); // a thin gap from the disc behind
        face.setBackground(plate);
        f.addView(face, stack ? new android.widget.FrameLayout.LayoutParams(px(46), px(46), Gravity.BOTTOM | Gravity.START) // the same size as alone
                : new android.widget.FrameLayout.LayoutParams(px(46), px(46), Gravity.CENTER));
        if ((pic != null || !initials.isEmpty()) && i.badge == null && (app = appIcon(getContext(), i.pkg, px(16))) != null) { // which app, on the corner
            f.addView(appBadge(getContext(), app, Tile.bg), new android.widget.FrameLayout.LayoutParams(px(20), px(20), Gravity.END | Gravity.BOTTOM));
            if (face instanceof TextView) face.setPadding(0, 0, px(3), px(3)); // two initials clear of the badge
        } else if (pic != null || !initials.isEmpty()) { // the kind, small, on the avatar's corner
            Today.Icon b = new Today.Icon(getContext(), kindIcon, false);
            b.tint = Tile.ink;
            b.setPadding(px(4), px(4), px(4), px(4));
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(Tile.bg);
            b.setBackground(bg);
            f.addView(b, new android.widget.FrameLayout.LayoutParams(px(22), px(22), Gravity.END | Gravity.BOTTOM));
        }
        f.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return f;
    }

    /** The app, small on an avatar's corner, in a ring of what is behind it so it reads over any picture. */
    static View appBadge(Context c, android.graphics.drawable.Drawable app, int behind) {
        View b = new View(c);
        b.setForeground(new android.graphics.drawable.InsetDrawable(app, Math.round(2 * c.getResources().getDisplayMetrics().density)));
        GradientDrawable ring = new GradientDrawable(); // the icon's own shape, a little larger: an even ring, no corner past it
        if (AppIcon.style.equals("ios")) ring.setCornerRadius(20 * c.getResources().getDisplayMetrics().density * 0.3f);
        else if (AppIcon.style.equals("square")) ring.setCornerRadius(20 * c.getResources().getDisplayMetrics().density * 0.12f);
        else ring.setShape(GradientDrawable.OVAL);
        ring.setColor(behind);
        b.setBackground(ring);
        b.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return b;
    }

    // Redrawn at each notification: what was read once is kept. One drawable per size, shared by the rows that show it.
    // shortcut: an app's new icon shows after Tessel restarts, rare enough.
    private static final java.util.Map<String, android.graphics.drawable.Drawable> ICONS = new java.util.HashMap<>();
    private static final java.util.Map<android.graphics.drawable.Icon, android.graphics.drawable.Drawable.ConstantState> PICS = new java.util.WeakHashMap<>();

    /** The app's icon in the home's shape, or null when there is no app or it is gone; size: where it is shown. */
    /** An app installed, updated or removed: its icon is read again. */
    static void forget() { ICONS.clear(); }

    static android.graphics.drawable.Drawable appIcon(Context c, String pkg, int size) {
        if (pkg == null) return null;
        String k = pkg + "|" + size;
        if (ICONS.containsKey(k)) return ICONS.get(k);
        android.graphics.drawable.Drawable d = null;
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            d = AppIcon.of(pm, pkg, pm.getApplicationIcon(pkg));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
        ICONS.put(k, d);
        return d;
    }

    /** An icon's picture, decoded once for as long as the notification holds it. */
    static android.graphics.drawable.Drawable picture(Context c, android.graphics.drawable.Icon icon) {
        if (icon == null) return null;
        android.graphics.drawable.Drawable.ConstantState s = PICS.get(icon);
        if (s != null) return s.newDrawable(c.getResources());
        android.graphics.drawable.Drawable d;
        try { d = icon.loadDrawable(c); } catch (RuntimeException e) { return null; }
        if (d != null && d.getConstantState() != null) PICS.put(icon, d.getConstantState());
        return d;
    }

    /** A person's own muted colour, the same each time: one recognises them before reading the name. */
    static int tint(String who) {
        // 25° to 335°: never the accent's red, which says unread and alerts.
        float hue = 25 + ((who == null ? 0 : who.trim().toLowerCase(java.util.Locale.ROOT).hashCode()) & 0x7fffffff) % 311;
        return Tile.mix(android.graphics.Color.HSVToColor(new float[]{hue, 0.55f, 0.85f}), Tile.bg, 0.30f);
    }

    /** "Jason Morgan" → "JM", "maman" → "M"; "" for a number or a hidden caller. */
    static String initials(String who) {
        if (who == null) return "";
        StringBuilder out = new StringBuilder();
        for (String w : who.trim().split("\\s+")) {
            if (w.isEmpty() || !Character.isLetter(w.codePointAt(0))) continue;
            out.appendCodePoint(Character.toUpperCase(w.codePointAt(0)));
            if (out.length() >= 2) break;
        }
        return out.toString();
    }
}
