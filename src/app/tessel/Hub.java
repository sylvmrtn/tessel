package app.tessel;

import android.Manifest;
import android.app.Notification;
import android.app.RemoteInput;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.CallLog;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The hub, a swipe left away (as Minimal OS's): messages, calls, mail, app alerts and today's events in one list of
 * cards, newest first, with tabs; reply right here when the app allows it. Everything stays on the phone.
 */
final class Hub extends HubRows {    /** The apps whose notifications the hub leaves out (a set of packages in the "tessel" prefs). */
    static final String MUTED = "hub_muted";

    /** What the hub needs from where it is shown: the home screen, or the notification panel over any app. */
    interface Host {
        boolean granted(String permission);
        void askPermissions();
        void openNotificationAccess();
        void start(Intent i, View from);
        void toast(String s);
        String appLabel(String pkg);
        /** The calendar app chosen in the settings, and opening it. */
        String calendarApp();
        void openCalendar(View from);
        /** A notification was opened or answered: the panel can go. */
        default void opened() {}
        default void openChat(String name, String number, String draft) {}
        default void openNotebook(String tab) {}
        default void openSettings() {}
        /** A missed call left the hub: the home counts again. */
        default void callsChanged() {}
        /** Today's tasks, timers and alarms ("Aujourd'hui"), on top of the hub; null when there are none. */
        default View today(Runnable redraw) { return null; }
        /** The Clock's running timer is on the "Aujourd'hui" card. */
        default boolean timerInToday() { return false; }
        /** An alarm ringing at this time is on the "Aujourd'hui" card. */
        default boolean alarmInToday(long at) { return false; }
    }

    Hub(Context c, Host host) {
        super(c);
        home = host;
        dp = c.getResources().getDisplayMetrics().density;
        setVerticalScrollBarEnabled(false);
        setFillViewport(true); // a short list still fills the view: the tabs held at its bottom stay inside it, not clipped
        setFocusableInTouchMode(true); // takes the focus back from a reply field, so it doesn't jump to the search bar
        box = new LinearLayout(c) { // remembers the row TalkBack is on, to put it back there after a redraw
            @Override public boolean onRequestSendAccessibilityEvent(View child, android.view.accessibility.AccessibilityEvent e) {
                if (e.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) spoken = child.getTransitionName();
                return super.onRequestSendAccessibilityEvent(child, e);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        addView(box);
    }


    /** A notification posted, changed or removed: redrawn only when what the hub lists changed (a VPN's counter ticks every second). */
    void changed() {
        List<Item> hints = new ArrayList<>();
        if (!signature(gather(hints), hints).equals(drawnSig)) refresh();
    }

    private String drawnSig = "";
    /** The name of the row TalkBack last read (nameLast's), or null. */
    private String spoken;

    private static String signature(List<Item> items, List<Item> hints) {
        StringBuilder b = new StringBuilder();
        for (Item i : items) b.append(i.key).append('|').append(i.who).append('|').append(i.preview).append('|').append(i.unread)
                .append('|').append(i.many).append('|').append(i.at).append('\n');
        for (Item i : hints) b.append(i.who).append('\n');
        return b.toString();
    }

    /** What the hub lists, newest first, the running timer and the next alarm on top; hints apart. */
    private List<Item> gather(List<Item> hints) {
        List<Item> items = new ArrayList<>();
        notifications(items, hints);
        items.addAll(logged);
        // A calendar app's reminder for an event the agenda already lists: one row, the agenda's.
        java.util.Set<String> events = new java.util.HashSet<>();
        for (Item i : logged) if (AGENDA.equals(i.kind) && i.who != null) events.add(i.who.trim());
        // Its name in the title, or in the text under a generic one (Duo Calendar: "Nouvel événement", then the event).
        if (!events.isEmpty()) items.removeIf(i -> !AGENDA.equals(i.kind) && i.badge == null
                && (i.who != null && events.contains(i.who.trim()) || i.preview != null && events.contains(i.preview.trim())));
        hints.addAll(loggedHints);
        load();
        items.sort((a, b) -> Long.compare(b.at, a.at));
        items.sort((a, b) -> Boolean.compare(AGENDA.equals(b.kind), AGENDA.equals(a.kind))); // the day's events, as the day's cards
        items.sort((a, b) -> Boolean.compare(pinned(b), pinned(a))); // a running timer and the next alarm on top
        return items;
    }

    /** The rows, rules and stack heads, by name: what a stack's opening and closing moves. */
    private final java.util.Set<String> names = new java.util.HashSet<>();

    void nameLast(String n) {
        View v = box.getChildAt(box.getChildCount() - 1);
        v.setTransitionName(n);
        names.add(n);
    }

    /** A stack opens or closes: its rows fade in or out while the rows below slide, matched by name across the rebuild. */
    void fold(boolean closing, Runnable change) {
        // What leaves is gone before the rows below slide over it; what comes fades in once they have made room.
        android.transition.Transition out = new android.transition.Fade(android.transition.Fade.OUT).setDuration(Ui.T_TOUCH);
        android.transition.Transition move = new android.transition.ChangeBounds().setDuration(Ui.T_OPEN).setStartDelay(closing ? Ui.T_TOUCH : 0);
        android.transition.Transition in = new android.transition.Fade(android.transition.Fade.IN).setStartDelay(Ui.T_TOUCH).setDuration(Ui.T_FADE);
        android.transition.TransitionSet t = new android.transition.TransitionSet().addTransition(out).addTransition(move).addTransition(in)
                .setOrdering(android.transition.TransitionSet.ORDERING_TOGETHER);
        t.setInterpolator(Ui.SPRING);
        for (String n : names) t.addTarget(n); // only named views: a row's own text and icons ride with it
        t.addTarget("-"); // never empty: a set without targets takes every view, the title and the tabs blinking out with an empty tab
        android.transition.TransitionManager.beginDelayedTransition(box, t);
        change.run();
        for (String n : names) t.addTarget(n); // and the ones the rebuild brought
    }

    /** A row under the finger or still settling: a redraw then waits, or the row would vanish mid-gesture (its red left behind). */
    // A time, not a count: a lost end (an animation cancelled) can hold redraws two seconds at most, never for good.
    private long movingUntil;
    private boolean waited;
    private final Runnable resume = this::refresh;

    void hold(long ms) { movingUntil = android.os.SystemClock.uptimeMillis() + ms; }

    void release() {
        movingUntil = 0;
        if (waited && isAttachedToWindow()) { later.removeCallbacks(resume); refresh(); } // what came in meanwhile
    }

    void refresh() {
        long left = movingUntil - android.os.SystemClock.uptimeMillis();
        if (left > 0) { waited = true; later.removeCallbacks(resume); later.postDelayed(resume, left); return; }
        waited = false;
        String back = spoken; // TalkBack's place: found again once the rows are redrawn
        if (back != null && ((android.view.accessibility.AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE)).isTouchExplorationEnabled())
            post(() -> {
                for (int k = 0; k < box.getChildCount(); k++)
                    if (back.equals(box.getChildAt(k).getTransitionName())) {
                        box.getChildAt(k).performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                        break;
                    }
            });
        setBackgroundColor(Tile.bg);
        nudge = null;
        box.removeAllViews();
        names.clear();
        TextView head = text("hub", 34, Tile.ink);
        head.setTypeface(Ui.face(700));
        // The title, then on the right: choose rows; while choosing, what to do with them.
        LinearLayout bar = new LinearLayout(getContext());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(4), px(2), 0, px(14));
        if (selecting) {
            selHead = head;
            head.setText(picked.isEmpty() ? L.t("choisir") : String.valueOf(picked.size()));
            head.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); // TalkBack says the count as it changes
            bar.addView(head, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            allBtn = round("checklist", "", v -> pickAll());
            bar.addView(allBtn);
            readAll = round("check-all", L.t("Marquer comme lu"), v -> readPicked()); // ✓✓: read, as message receipts
            bar.addView(readAll);
            snoozeBtn = round("clock", L.t("Plus tard"), v -> laterPicked());
            bar.addView(snoozeBtn);
            trash = round("trash", L.t("Supprimer"), v -> deletePicked());
            bar.addView(trash);
            bar.addView(round("close", L.t("Terminer la sélection"), v -> endSelect()));
        } else {
            bar.addView(head, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            readAll = round("checklist", L.t("Choisir des notifications"), v -> fold(false, () -> { selecting = true; picked.clear(); refresh(); }));
            bar.addView(readAll);
            bar.addView(round("settings", L.t("Réglages de Tessel"), v -> home.openSettings()));
        }
        box.addView(bar);
        if (top != null) {
            if (top.getParent() != null) ((android.view.ViewGroup) top.getParent()).removeView(top);
            box.addView(top);
        }
        boolean low = getContext().getSharedPreferences("tessel", 0).getBoolean("hub_tabs_bottom", true);
        View tabsView = tabs(java.util.Set.of());
        if (!low) box.addView(tabsView); // else last, pinned above the bar (pin())
        // Opening or closing a card (the day's tasks) grows or shrinks it, and the rows below follow, as a stack does.
        View day = tab.equals(ALL) && !selecting ? home.today(() -> fold(false, this::refresh)) : null; // what you set today, above what came in
        if (day != null) {
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dl.topMargin = px(12);
            box.addView(day, dl);
            nameLast("day");
            if (day instanceof android.view.ViewGroup g) for (int k = 0; k < g.getChildCount(); k++) { // each card: its own size moves
                g.getChildAt(k).setTransitionName("day:" + k);
                names.add("day:" + k);
            }
        }

        List<Item> hints = new ArrayList<>();
        List<Item> items = gather(hints);
        drawnSig = signature(items, hints);
        java.util.Set<String> seen = seen();
        shownItems.clear();
        java.util.Set<String> lit = new java.util.HashSet<>(); // the tabs holding something unread, marked with a dot
        for (Item i : hints) row(i);
        List<Item> visible = new ArrayList<>();
        for (Item i : items) {
            if (i.unread && seen.contains(readId(i))) i.unread = false; // read here, in the hub
            if (i.unread) lit.add(i.kind.equals(AGENDA) ? APPS : i.kind);
            if (!tab.equals(ALL) && !tab.equals(i.kind) && !(tab.equals(APPS) && i.kind.equals(AGENDA))) continue; // events sit with the apps
            if (selecting && AGENDA.equals(i.kind)) continue; // an event is the calendar's: nothing here to read or delete
            visible.add(i);
        }
        // One person, or one app, makes one stack: its newest row stands for the rest until it is opened.
        java.util.Map<String, Item> heads = new java.util.HashMap<>();
        List<Item> lines = new ArrayList<>();
        for (Item i : visible) {
            i.group = null;
            String g = stackKey(i);
            Item h = g == null ? null : heads.get(g);
            if (h == null) { if (g != null) heads.put(g, i); lines.add(i); continue; }
            if (h.group == null) { h.group = new ArrayList<>(); h.group.add(h); }
            h.group.add(i);
        }
        // Two named parts: what is planned today (tasks, timers, alarms, events), then what came in.
        boolean planned = day != null, received = false;
        for (Item i : lines) {
            boolean plan = AGENDA.equals(i.kind) || pinned(i);
            if (plan && !planned) { section(L.t("Aujourd'hui"), px(4)); planned = true; }
            boolean titled = !plan && planned && !received;
            if (titled) { section(L.t("Reçu"), px(4)); received = true; }
            boolean plate = AGENDA.equals(i.kind) || !shownItems.isEmpty() && AGENDA.equals(shownItems.get(shownItems.size() - 1).kind);
            if (!shownItems.isEmpty() && !plate && !titled) { rule(); nameLast("rule:" + id(i)); } // a card, or a part's title, needs no line
            if (i.group != null && openStacks.contains(stackKey(i))) {
                stackHead(i);
                nameLast("head:" + stackKey(i));
                for (int k = 0; k < i.group.size(); k++) {
                    if (k > 0) { rule(); nameLast("rule:" + id(i.group.get(k))); }
                    row(i.group.get(k));
                }
                View gap = new View(getContext()); // the open stack ends: a breath before what follows
                box.addView(gap, new LinearLayout.LayoutParams(1, px(10)));
                nameLast("gap:" + stackKey(i));
            } else row(i);
            if (i.group != null) shownItems.addAll(i.group); else shownItems.add(i);
        }
        lit.remove(tab);
        lit.remove(ALL);
        if (!lit.isEmpty()) {
            View was = tabsView;
            tabsView = tabs(lit);
            if (!low) { int at = box.indexOfChild(was); box.removeViewAt(at); box.addView(tabsView, at); }
        }
        count = null;
        if (shownItems.isEmpty() && hints.isEmpty()) {
            String none = L.t(tab.equals(TEXTS) ? "aucun message" : tab.equals(CALLS) ? L.t("aucun appel manqué") : tab.equals(MAIL) ? "aucun mail"
                    : tab.equals(APPS) ? "aucune notification" : "rien de neuf"); // lowercase, like every empty line in Tessel
            // Nothing waits: a quiet check in the middle of the room, not a line lost at the top.
            LinearLayout empty = new LinearLayout(getContext());
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(0, px(110), 0, 0);
            Today.Icon ok = writing;
            if (ok != null) { // still writing itself: the same check carries on through this redraw
                ((android.view.ViewGroup) ok.getParent()).removeView(ok);
            } else {
                ok = new Today.Icon(getContext(), "check", false);
                ok.tint = Tile.dim;
                ok.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            if (open && writing == null && android.os.SystemClock.uptimeMillis() - clearedAt < 3000) { clearedAt = 0; // the last one swiped away, under the eyes: the check writes itself, a firm tick
                Today.Icon w = writing = ok;
                w.reveal = 0f;
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(Ui.T_ISLAND);
                a.setStartDelay(Ui.T_FADE);
                a.setInterpolator(Ui.SPRING);
                a.addUpdateListener(v -> { w.reveal = (float) v.getAnimatedValue(); w.invalidate(); });
                a.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator x) { writing = null; }
                });
                a.start();
                Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
            }
            empty.addView(ok, new LinearLayout.LayoutParams(px(32), px(32)));
            TextView t = text(none, 15, Tile.dim);
            t.setPadding(0, px(12), 0, 0);
            t.setGravity(Gravity.CENTER);
            empty.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            box.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            count = text("", 14, Tile.dim);
            count.setPadding(px(4), px(20), 0, 0);
            box.addView(count);
        }
        pinned = null;
        if (low) { // under the thumb: the last child, held at the bottom of the view whatever the scroll
            FrameLayout dock = new FrameLayout(getContext());
            dock.setBackgroundColor(Tile.bg);
            dock.setPadding(0, px(8), 0, 0);
            ((LinearLayout.LayoutParams) tabsView.getLayoutParams()).bottomMargin = 0;
            dock.addView(tabsView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dl.topMargin = px(16);
            box.addView(dock, dl);
            pinned = dock;
            if (box.getChildCount() > 0) { // TalkBack reads them after the title, as when they sat there
                View title = box.getChildAt(0);
                if (title.getId() == NO_ID) title.setId(generateViewId());
                dock.setAccessibilityTraversalAfter(title.getId());
            }
        }
        counted();
        picks();
        // Once ever: the first row slides a little and back, uncovering the bin, so the swipe is found without a word.
        android.content.SharedPreferences prefs = getContext().getSharedPreferences("tessel", 0);
        if (nudge != null && !prefs.getBoolean("hub_swipe_shown", false)) {
            Runnable go = nudge;
            postDelayed(() -> {
                if (!isShown() || go != nudge) return; // closed, or redrawn since: next time
                prefs.edit().putBoolean("hub_swipe_shown", true).apply();
                go.run();
            }, 900);
        }
    }

    /** Holds the docked tabs just above the bar: its place at the end of the list keeps the last row clear of it. */
    private void pin() {
        if (pinned == null || pinned.getParent() != box) return;
        float y = getScrollY() + getHeight() - getPaddingBottom() - box.getTop() - pinned.getTop() - pinned.getHeight();
        pinned.setTranslationY(y); // up over a long list, down past a short one (box doesn't clip it)
    }

    @Override protected void onScrollChanged(int l, int t, int ol, int ot) { super.onScrollChanged(l, t, ol, ot); pin(); }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { super.onLayout(changed, l, t, r, b); pin(); }
    private TextView count;
    private View readAll;

    /** "2 non lus" under the list, and the header's "all read" lit only when there is something to mark. */
    void counted() {
        int unread = 0; // a row on its "Rétablir" line is already gone
        for (Item i : shownItems) if (i.unread && (i.key == null || !pending.containsKey(i.key))) unread += i.many;
        if (count != null) {
            count.setText(unread + L.t(unread == 1 ? L.t(" non lu") : L.t(" non lus")));
            count.setVisibility(GONE); // each row says its own: a dot, or its number of messages
        }
        boolean on = selecting ? !picked.isEmpty() : !shownItems.isEmpty();
        for (View b : new View[]{readAll, selecting ? trash : null, selecting ? snoozeBtn : null}) if (b != null) {
            b.setEnabled(on);
            b.setAlpha(on ? 1 : 0.35f);
        }
        // nothing to choose: dimmed above (the header keeps its shape from one tab to the next)
    }
    /** Read state goes by notification: a conversation's messages are read together, as Android keeps them. */
    private static String readId(Item i) { return i.key != null ? i.key : id(i); }

    /** What was read in the hub: the ids of rows opened here, kept while they are still shown. */
    java.util.Set<String> seen() { return seen(getContext()); }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        boolean was = open;
        open = isShown() && getWindowVisibility() == VISIBLE;
        if (open && !was) Island.hubOpened();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        open = isShown() && visibility == VISIBLE;
    }

    /** Notifications not yet read in the hub, for the home's line: what the hub marks with a dot (missed calls have their own card). */
    static int waiting(Context c) {
        java.util.Set<String> seen = seen(c);
        int n = 0;
        for (android.service.notification.StatusBarNotification sbn : Badges.list())
            if (!seen.contains(sbn.getKey()) && !going(sbn.getKey()) && !sbn.getPackageName().equals(c.getPackageName())) n++;
        return n;
    }

    /** A call log id read or swiped in the hub: neither the Phone app's badge nor the home's card counts it. */
    static boolean callDone(Context c, String id) {
        return seen(c).contains(CALL + id)
                || c.getSharedPreferences("tessel", 0).getStringSet(HIDDEN_CALLS, java.util.Set.of()).contains(id);
    }

    /** One notification read outside the hub (the home's card): read here too, the notification itself kept. */
    static void read(Context c, String key) {
        java.util.Set<String> s = seen(c);
        s.add(key);
        c.getSharedPreferences("hub_seen", Context.MODE_PRIVATE).edit().putStringSet("ids", s).apply();
        Badges.recount();
    }

    void markRead(List<Item> read) {
        java.util.Set<String> keep = new java.util.HashSet<>(), old = seen();
        for (Item i : shownItems) if (old.contains(readId(i))) keep.add(readId(i)); // forget what has left the hub
        for (Item i : read) { keep.add(readId(i)); i.unread = false; }
        getContext().getSharedPreferences("hub_seen", Context.MODE_PRIVATE).edit().putStringSet("ids", keep).apply();
        counted();
        Badges.recount(); // read here, read everywhere: the apps' badges
        home.callsChanged(); // and the home's missed calls
    }
}
