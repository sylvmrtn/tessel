package app.tessel;

import android.Manifest;
import android.app.Notification;
import android.service.notification.StatusBarNotification;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.view.MotionEvent;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The home screen's bar and list: searching, the commands, the rows, the swipes between the home, the hub and the
 * drawer, and what the bar remembers. See HomeBase.
 */
public abstract class HomeSearch extends HomeDrafts {
    Index index;
    // A sideways drag in progress: the panel (hub or drawer) follows the finger, then settles open or closed.
    private float x0, y0;
    private boolean dragging, opening;
    boolean vertical, listMoving; // this touch scrolls (so it never swipes a panel); the drawer is flinging
    long hubScrolled; // when the hub last moved: a ScrollView tells no fling, only each step
    /** The list is leaving: its rows stay as they are (losing focus would turn it into the drawer on the way out). */
    private boolean leaving;
    private View dragged;
    int side; // where the dragged panel rests when closed: -1 left (hub), +1 right (drawer)
    android.view.VelocityTracker velocity;
    /** Where each letter starts in the app drawer, for the index. */
    final Map<String, Integer> firstRow = new HashMap<>();

    /** An app covered Tessel since it was last in front (a pause alone is Home pressed on Tessel itself). */
    boolean away;

    /** The hub is sliding away: it still shows, but a new swipe must treat it as gone (as `leaving` for the list). */
    boolean hubLeaving;

    /** Which typing a late query answers: results of an older one are dropped. */
    int generation;

    // ---------- Search and app list ----------

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (welcome != null) return super.dispatchTouchEvent(e); // the first steps: no panel swiped in under them
        int w = getWindow().getDecorView().getWidth();
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                x0 = e.getRawX();
                y0 = e.getRawY();
                dragging = false;
                paging = false;
                // A touch that stops a scrolling list, or that scrolls it first, is a scroll: it can't turn into a swipe away.
                vertical = listMoving && list.getVisibility() == View.VISIBLE
                        || hub.getVisibility() == View.VISIBLE && android.os.SystemClock.uptimeMillis() - hubScrolled < 80; // the hub still gliding
                edge = (setup != null || chat != null) && x0 < px(24);
                if (velocity != null) velocity.recycle();
                velocity = android.view.VelocityTracker.obtain();
                velocity.addMovement(e);
                break;
            case android.view.MotionEvent.ACTION_MOVE: {
                if (velocity != null) velocity.addMovement(e);
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                View page = setup != null ? setup : chat;
                if (edge && !paging && page != null && dx > Ui.slop(page) && dx > 1.5f * Math.abs(dy)) {
                    paging = true;
                    x0 = e.getRawX();
                    Ui.stop(page);
                    if (page == chat) scroll.setVisibility(View.VISIBLE); // the home shows behind the conversation as it goes
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
                }
                if (paging) {
                    if (page != null) {
                        page.setTranslationX(Math.max(0, e.getRawX() - x0));
                        Ui.detent(page, page.getTranslationX() > page.getWidth() * Ui.COMMIT);
                    }
                    return true;
                }
                // Search opened from the bar: a pull down, once the list is at its top, takes it away with the finger.
                if (!pulling && !dragging && fromBar && list.getVisibility() == View.VISIBLE && dy > Ui.slop(list)
                        && dy > 1.5f * Math.abs(dx) && !list.canScrollVertically(-1)) {
                    pulling = true;
                    y0 = e.getRawY();
                    scroll.setVisibility(View.VISIBLE); // the home shows behind as the list goes down
                    Ui.stop(list);
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
                }
                if (pulling) {
                    list.setTranslationY(Math.max(0, e.getRawY() - y0));
                    Ui.detent(list, list.getTranslationY() > list.getHeight() * Ui.COMMIT);
                    return true;
                }
                if (!dragging && !vertical && Math.abs(dy) > Ui.slop(list) && Math.abs(dy) >= Math.abs(dx)) vertical = true;
                if (!dragging && !vertical && Math.abs(dx) > Ui.slop(list) && Math.abs(dx) > 1.5f * Math.abs(dy) && grab(dx, w)) {
                    dragging = true;
                    x0 = e.getRawX(); // the panel starts from where it rests, without a jump
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e); // the row under the finger lets go
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                if (dragging) {
                    float t = (opening ? side * w : 0) + dx;
                    dragged.setTranslationX(Math.max(Math.min(0, side * w), Math.min(Math.max(0, side * w), t)));
                    Ui.detent(dragged, opening == Math.abs(dragged.getTranslationX() - (opening ? side * w : 0)) / w > Ui.COMMIT);
                    return true;
                }
                break;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (paging) {
                    paging = false;
                    View page = setup != null ? setup : chat;
                    if (page == null) return true;
                    Ui.detentEnd(page);
                    if (velocity != null) { velocity.addMovement(e); velocity.computeCurrentVelocity(1000); }
                    float vx = velocity != null ? velocity.getXVelocity() : 0;
                    boolean away = e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && (vx > Ui.flick(page) || vx > -Ui.flick(page) && page.getTranslationX() > page.getWidth() * Ui.COMMIT);
                    if (away) { edgeAway = true; back(); edgeAway = false; }
                    else Ui.settle(page, false, 0, vx, () -> { if (page == chat) scroll.setVisibility(View.INVISIBLE); });
                    return true;
                }
                if (pulling) {
                    pulling = false;
                    Ui.detentEnd(list);
                    if (velocity != null) { velocity.addMovement(e); velocity.computeCurrentVelocity(1000); }
                    float vy = velocity != null ? velocity.getYVelocity() : 0;
                    if (vy > Ui.flick(list) || list.getTranslationY() > list.getHeight() * Ui.COMMIT) { Ui.done(list); hideList(Math.max(0, vy)); }
                    else Ui.settle(list, true, 0, vy, () -> { if (list.getVisibility() == View.VISIBLE) scroll.setVisibility(View.INVISIBLE); });
                    return true;
                }
                if (dragging) {
                    if (velocity != null) velocity.addMovement(e);
                    velocity.computeCurrentVelocity(1000);
                    float v = velocity.getXVelocity(), moved = Math.abs(dragged.getTranslationX() - (opening ? side * w : 0)) / w;
                    // A flick decides by its direction; a slow drag goes through once it has come COMMIT of the way.
                    boolean open = Math.abs(v) > Ui.flick(dragged) ? Math.signum(v) == -side : opening == moved > Ui.COMMIT;
                    Ui.detentEnd(dragged);
                    settle(open, w, v);
                    dragging = false;
                    return true;
                }
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    /** Takes the panel a sideways drag moves: right brings the hub or closes the drawer, left the drawer or closes the hub. */
    private boolean grab(float dx, int w) {
        if (setup != null || acts.scrubbing) return false; // the music card's seek bar keeps the finger
        // A panel still sliding away is already gone: a quick second swipe goes on from the home (hub → home → drawer),
        // instead of catching the leaving panel and pulling it back under the finger.
        if (hub.getVisibility() == View.VISIBLE && hubLeaving) { Ui.stop(hub); hub.setVisibility(View.GONE); hubLeaving = false; }
        if (list.getVisibility() == View.VISIBLE && leaving && !fromBar) { Ui.stop(list); list.setVisibility(View.GONE); leaving = false; }
        boolean drawer = list.getVisibility() == View.VISIBLE, inHub = hub.getVisibility() == View.VISIBLE;
        if (inHub) {
            if (dx > 0) return false;
            dragged = hub; side = -1; opening = false;
        } else if (drawer) {
            if (dx < 0 || search.getText().length() > 0) return false;
            dragged = list; side = 1; opening = false;
            index.setVisibility(View.GONE);
        } else if (dx > 0) {
            Today.learned(this, "hub");
            hub.refresh();
            hub.scrollTo(0, 0);
            hub.setTranslationX(-w);
            hub.setVisibility(View.VISIBLE);
            dragged = hub; side = -1; opening = true;
        } else {
            Today.learned(this, "drawer");
            filter();
            fromBar = false;
            list.setTranslationY(0);
            list.setAlpha(1);
            list.setTranslationX(w);
            list.setVisibility(View.VISIBLE);
            list.post(this::drawerStart);
            dragged = list; side = 1; opening = true;
        }
        Ui.stop(dragged);
        scroll.setVisibility(View.VISIBLE);
        return true;
    }

    /** Ends a drag: the panel goes the rest of the way at the finger's speed. */
    private void settle(boolean open, int w, float velocity) {
        View p = dragged;
        if (open != opening || open) Ui.done(p); // the gesture went through
        if (!open) { if (p == hub) hubLeaving = true; else leaving = true; }
        Ui.settle(p, false, open ? 0 : side * w, velocity, () -> {
            if (open) {
                scroll.setVisibility(View.INVISIBLE);
                if (p == list) updateIndex();
            } else {
                p.setVisibility(View.GONE);
                if (p == hub) hubLeaving = false;
                if (p == list) hideList();
            }
        });
    }

    /** The app list slides in from the right: the drawer when the bar is empty, the results as you type. */
    void showList() { showList(false); }

    /** From the bar the list rises from the bottom; otherwise (the drawer) it comes from the side. */
    void showList(boolean bar) {
        if (list.getVisibility() == View.VISIBLE) return;
        hub.setVisibility(View.GONE);
        leaving = false;
        fromBar = bar;
        filter();
        list.setVisibility(View.VISIBLE);
        list.post(() -> { if (bar) list.setSelectionFromTop(0, list.getPaddingTop()); else drawerStart(); });
        // From the bar: a short rise and a fade, so it comes out of the bar rather than from behind the keyboard.
        list.setTranslationX(bar ? 0 : getWindow().getDecorView().getWidth());
        list.setTranslationY(bar ? px(48) : 0);
        list.setAlpha(bar ? 0 : 1);
        Ui.settle(list, bar, 0, 0, () -> { if (list.getVisibility() == View.VISIBLE) scroll.setVisibility(View.INVISIBLE); });
        if (bar) list.animate().alpha(1).setDuration(Ui.T_FADE).start(); // after settle, which cancels animations
        updateIndex();
    }

    /** The keyboard was up at the last insets: its going away closes the waiting bar. */
    boolean imeShown;

    void hideList() { hideList(0); }

    /** velocity: the finger's (px/s) when a gesture closes it, so it leaves at that speed. */
    void hideList(float velocity) {
        boolean under = leaving && list.getVisibility() == View.VISIBLE; // already on its way out
        Journal.context = 0;
        leaving = list.getVisibility() == View.VISIBLE;
        search.setText("");
        search.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
        if (list.getVisibility() != View.VISIBLE) return;
        // A second close (the keyboard going, then Home) keeps the first one's way: it never turns sideways halfway.
        if (under) return;
        scroll.setVisibility(View.VISIBLE);
        index.setVisibility(View.GONE);
        boolean down = fromBar;
        fromBar = false;
        Ui.settle(list, down, down ? px(48) : list.getWidth(), velocity,
                () -> { list.setVisibility(View.GONE); list.setAlpha(1); leaving = false; filter(); });
        if (down) list.animate().alpha(0).setDuration(Ui.T_FADE).start(); // filter: the bar drops its mode
    }

    /** The alphabet shows on the drawer, not over results or the keyboard. */
    void updateIndex() {
        boolean on = list.getVisibility() == View.VISIBLE && search.getText().length() == 0 && !search.hasFocus();
        index.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /**
     * What the bar offers as you type (Return takes the first): a calculation's result, apps starting with the query,
     * contacts, apps containing it, matching tasks and notes, the web, then making it a task or a note.
     */
    /** "?" was typed and the model asked to start: once per question. */
    boolean warmed;

    void filter() {
        if (leaving) return;
        generation++;
        Set<Object> before = new HashSet<>();
        for (Object o : rows) before.add(key(o));
        java.util.Map<Object, Integer> tops = tops();
        rows.clear();
        fresh.clear(); // the early returns below (drawer, card, message) animate nothing
        list.setStackFromBottom(false);
        // Stacked on the bar, a list that grows (contacts arrive a beat later) stays on the bar; the drawer keeps its place.
        list.setTranscriptMode(android.widget.AbsListView.TRANSCRIPT_MODE_DISABLED);
        flip = false;
        if (chat != null) { adapter.notifyDataSetChanged(); return; } // the bar writes the message

        String typed = search.getText().toString().trim(), q = fold(typed);
        char glyph = 0;
        String mode = null, result = typed.isEmpty() ? null : Calc.answer(typed); // once: it tries several patterns
        if (result != null) { glyph = '='; mode = L.t("calcul"); }
        else if (!typed.isEmpty()) for (String[] h : Commands.help(this)) if (typed.charAt(0) == h[0].charAt(0)) { glyph = typed.charAt(0); mode = L.t(h[2]); }
        bar.setMode(glyph, mode);
        org.json.JSONObject ctx = Journal.contextEntry(this);
        if (ctx == null) Journal.context = 0;
        if (search.hasFocus() && ctx != null)
            search.setHint(ctx.optString("k").equals(Journal.NOTE) ? L.t("Ajouter à la note") : L.t("Autre tâche"));
        else if (search.hasFocus() && search.getHint() != null && search.getHint().toString().startsWith("Ajouter")) bar.resetHint();
        if (!drawerMode() && list.getPaddingBottom() != belowList) { // searching: no dock, the results sit right on the bar
            list.setPadding(0, list.getPaddingTop(), 0, belowList);
            index.setPadding(0, index.getPaddingTop(), 0, belowList);
        }
        if (!q.isEmpty() && ctx != null && !isCommand(typed)) { // the bar writes into the open card
            rows.add(JOURNAL);
            list.setStackFromBottom(true);
            adapter.notifyDataSetChanged();
            updateIndex();
            return;
        }
        if (q.isEmpty()) {
            if (search.hasFocus()) { // the bar waiting: its commands only, the apps stay in the drawer
                rows.addAll(recents()); // today's tasks and timers live in the hub, not over the bar // what you open most, the most used nearest the commands
                if (Setup.on(prefs, "bar_commands")) rows.add(HELP); // one discreet row of command icons, just above the bar
                list.setStackFromBottom(true);
                index.setLetters(new ArrayList<>());
                adapter.notifyDataSetChanged();
                updateIndex();
                return;
            }
            // Apps under their letter, as in Opale; the index jumps to the letter's header. Hidden ones stay out.
            firstRow.clear();
            List<String> letters = new ArrayList<>();
            Set<String> hidden = prefs.getStringSet("hidden_apps", new HashSet<>());
            Set<String> favs = prefs.getStringSet("fav_apps", new HashSet<>());
            favApps.clear();
            for (App a : apps) // favourites on top, as the home's buttons, then every app again under its letter
                if (favs.contains(a.cn.flattenToString()) && !hidden.contains(a.cn.flattenToString())) favApps.add(a);
            sortFavs();
            boolean low = favLow();
            if (!favApps.isEmpty() && !low) { firstRow.put(FAV, rows.size()); letters.add(FAV); rows.add(FAVS); }
            for (App a : apps) {
                if (hidden.contains(a.cn.flattenToString())) continue;
                String f = a.folded;
                String l = !f.isEmpty() && Character.isLetter(f.charAt(0)) ? f.substring(0, 1).toUpperCase(Locale.ROOT) : "#";
                if (firstRow.putIfAbsent(l, rows.size()) == null) {
                    letters.add(l);
                    rows.add(l);
                }
                rows.add(a);
            }
            if (low) { // the favourites sit in the dock over the bar: the list starts at A and ends clear of it
                int room = belowList + (favApps.isEmpty() ? 0 : dockH());
                if (list.getPaddingBottom() != room) list.setPadding(0, list.getPaddingTop(), 0, room);
                if (index.getPaddingBottom() != room) index.setPadding(0, index.getPaddingTop(), 0, room);
                fillDock();
            }
            index.setLetters(letters);
        } else if (result == null && command(typed)) { // "-3+1" stays a calculation
            flip = true; // results stack from the bar up, the first one nearest the thumb
            list.setStackFromBottom(true);
            if (list.getVisibility() != View.VISIBLE) showList(true);
        } else {
            if (result != null) rows.add(new Cmd(Tile.CALC, result, null));
            List<App> starts = new ArrayList<>(), inside = new ArrayList<>(), near = new ArrayList<>();
            for (App a : apps) {
                String l = a.folded;
                if (l.startsWith(q) || q.length() >= 2 && a.initials.startsWith(q)) starts.add(a); // "gm": Google Maps
                else if (l.contains(q)) inside.add(a);
                else if (Calc.near(a.words, q)) near.add(a); // "sinal": Signal, after everything spelt right
            }
            org.json.JSONObject u = usage();
            java.util.Comparator<App> often = (x, y) -> Double.compare(score(u, "a:" + y.cn.flattenToString()), score(u, "a:" + x.cn.flattenToString()));
            starts.sort(often);
            inside.sort(often);
            rows.addAll(starts);
            if (result == null && typed.matches(".*\\p{L}.*")) contacts(typed); // not for "12*7" nor a number: # does numbers
            rows.addAll(inside);
            rows.addAll(near);
            for (String t : tasks) { Notebook.Entry e = Notebook.Entry.of(t); if (fold(e.words()).contains(q)) rows.add(new Cmd(Cmd.TASK, e.title, null, t)); }
            for (String n : notes) { Notebook.Entry e = Notebook.Entry.of(n); if (fold(e.words()).contains(q)) rows.add(new Cmd(Cmd.NOTE, e.title, null, n)); }
            if (q.length() >= 3) { events(q); settings(q); notifications(q); } // from three letters: "wi" would bring half the list
            if (result == null) {
                Cmd draft = understood(typed);
                if (draft != null && !draft.kind.equals(Tile.WEB)) rows.clear();
                if (draft != null) rows.add(0, draft);
                else {
                    boolean none = rows.isEmpty();
                    rows.add(0, CHOICE); // what to do with the text: right above the bar, Task · Note · Ask
                    if (none) rows.add(1, NOTHING); // said plainly; a contact found later takes its place
                }
            }
            sections();
            flip = true;
            list.setStackFromBottom(true);
            list.setTranscriptMode(android.widget.AbsListView.TRANSCRIPT_MODE_NORMAL);
            if (list.getVisibility() != View.VISIBLE) showList(true);
        }
        if (!q.isEmpty()) for (Object o : rows) { Object k = key(o); if (!before.contains(k)) fresh.add(k); } // the drawer and its scrolling never animate
        adapter.notifyDataSetChanged();
        updateIndex();
        if (!q.isEmpty()) glide(tops);
    }

    /** A result's group title, or null for what stands on its own (Tâche · Note…, a calculation, a command). */
    private static String section(Object o) {
        if (o instanceof App) return "Applis";
        if (!(o instanceof Cmd)) return null;
        switch (((Cmd) o).kind) {
            case Tile.CONTACT: case Cmd.SMS: return "Contacts";
            case Cmd.TASK: return "Tâches";
            case Cmd.NOTE: return "Notes";
            case Tile.EVENT: return "Agenda";
            case Tile.SETTING: return "Réglages";
            case Cmd.NOTIF: return "Notifications";
            default: return null;
        }
    }

    /** Search results kept together by kind, each under its title as the drawer's letters, once two kinds show. */
    void sections() {
        rows.removeIf(o -> o instanceof String); // the search has no letters: only titles put here before
        java.util.Map<String, List<Object>> groups = new java.util.LinkedHashMap<>(); // in the order they first come: the best nearest the bar
        List<Object> alone = new ArrayList<>();
        for (Object o : rows) {
            String t = section(o);
            if (t == null) alone.add(o); else groups.computeIfAbsent(t, k -> new ArrayList<>()).add(o);
        }
        if (groups.size() < 2) return;
        rows.clear();
        rows.addAll(alone);
        for (java.util.Map.Entry<String, List<Object>> g : groups.entrySet()) {
            rows.addAll(g.getValue());
            rows.add(L.t(g.getKey())); // stacked from the bar up: the title sits above its rows
        }
    }

    /** Where each visible row stands now, by its key: what glide() moves rows from. */
    java.util.Map<Object, Integer> tops() {
        java.util.Map<Object, Integer> m = new java.util.HashMap<>();
        int first = list.getFirstVisiblePosition();
        for (int i = 0; i < list.getChildCount(); i++)
            if (first + i < adapter.getCount()) m.put(key(adapter.getItem(first + i)), list.getChildAt(i).getTop());
        return m;
    }

    /** Rows that stay but moved (a contact came in above them) glide to their new place instead of jumping: render thread only. */
    void glide(java.util.Map<Object, Integer> tops) {
        if (tops.isEmpty()) return;
        list.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                list.getViewTreeObserver().removeOnPreDrawListener(this);
                int first = list.getFirstVisiblePosition();
                for (int i = 0; i < list.getChildCount(); i++) {
                    if (first + i >= adapter.getCount()) break;
                    Integer was = tops.get(key(adapter.getItem(first + i)));
                    View c = list.getChildAt(i);
                    if (was == null || was == c.getTop()) continue;
                    c.setTranslationY(was - c.getTop());
                    c.animate().translationY(0).setStartDelay(0).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
                }
                return true;
            }
        });
    }

    /** Results new since the last letter, which fade in as they first show. */
    final Set<Object> fresh = new HashSet<>();

    /** A row's identity across letters: a Cmd is rebuilt each time, so its kind and text stand for it. */
    static Object key(Object o) { return o instanceof Cmd ? ((Cmd) o).kind + "|" + ((Cmd) o).text : o; }

    /** Coming events (90 days, Duo's partner left out) whose title or place holds q; five at most. Read off the main thread: it held each letter up. */
    private void events(String q) {
        if (!granted(Manifest.permission.READ_CALENDAR)) return;
        later(() -> { List<Cmd> out = new ArrayList<>(); events(q, out); return out; });
    }

    private void events(String q, List<Cmd> rows) {
        long now = System.currentTimeMillis();
        String[] cols = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.EVENT_LOCATION};
        int found = 0;
        try (Cursor c = Today.instances(getContentResolver(), cols, now, now + 90L * 86_400_000L)) {
            while (c != null && c.moveToNext() && found < 5) {
                String title = c.getString(0), place = c.getString(4);
                if (title == null || !fold(title + " " + (place == null ? "" : place)).contains(q)) continue;
                long at = c.getLong(1);
                String when = android.text.format.DateUtils.formatDateTime(this, at, android.text.format.DateUtils.FORMAT_SHOW_DATE
                        | android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY | android.text.format.DateUtils.FORMAT_ABBREV_ALL
                        | (c.getInt(2) == 1 ? 0 : android.text.format.DateUtils.FORMAT_SHOW_TIME));
                rows.add(new Cmd(Tile.EVENT, title, android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(3)), when));
                found++;
            }
        } catch (RuntimeException ignored) { }
    }

    /** More words for Tessel's own pages, by key: each page of Setup's list comes anyway, by its name and what it holds. */
    private static final java.util.Map<String, String> TESSEL_WORDS = java.util.Map.ofEntries(
            java.util.Map.entry("Style", "apparence theme sombre clair nuit couleur accent pastilles fond surfaces police"), // fr: matched
            java.util.Map.entry("Accueil", "salutation bonjour prenom meteo ville date heures"), // fr: matched
            java.util.Map.entry("Apps", "apps masquees cacher icones favoris musique navigation agenda messages"), // fr: matched
            java.util.Map.entry("Système", "notifications gestes volet shizuku systeme"), // fr: matched
            java.util.Map.entry("Autorisations", "permissions acces launcher defaut"), // fr: matched
            java.util.Map.entry("Temps", "ecran limiter bloquer blocage defilement usage"), // fr: matched
            java.util.Map.entry("Sante", "sante marche sommeil podometre"), // fr: matched
            java.util.Map.entry("Sauvegarde", "exporter importer restaurer fichier csv sante"), // fr: matched
            java.util.Map.entry("Sécurité", "securite mises a jour"), // fr: matched
            java.util.Map.entry("Performances", "cpu ram vitesse"), // fr: matched
            java.util.Map.entry("Apropos", "a propos licence"), // fr: matched
            java.util.Map.entry("Blocage", "freins pause bloquer"), // fr: matched
            java.util.Map.entry("Activites", "musique minuteur lecteur carte"), // fr: matched
            java.util.Map.entry("Commandes", "signes raccourcis barre"), // fr: matched
            java.util.Map.entry("Plus", "soutien soutenir don supporter")); // fr: matched

    /** Android's pages a word leads to: name, words to match, where it opens. */
    private static final String[][] ANDROID_SETTINGS = {
            {"Wi-Fi", "wifi wi-fi reseau internet", Settings.ACTION_WIFI_SETTINGS},
            {"Bluetooth", "bluetooth casque ecouteurs appairer", Settings.ACTION_BLUETOOTH_SETTINGS},
            {"Mode avion", "avion", Settings.ACTION_AIRPLANE_MODE_SETTINGS},
            {"Affichage", "affichage ecran luminosite mode sombre veille police taille", Settings.ACTION_DISPLAY_SETTINGS},
            {"Son et vibreur", "son sonnerie volume vibreur", Settings.ACTION_SOUND_SETTINGS},
            {"Ne pas déranger", "ne pas deranger silence", "android.settings.ZEN_MODE_SETTINGS"}, // fr: matched
            {"Notifications", "notifications", "android.settings.NOTIFICATION_SETTINGS"},
            {"Batterie", "batterie economie autonomie", Intent.ACTION_POWER_USAGE_SUMMARY},
            {"Applications", "applications apps par defaut", Settings.ACTION_APPLICATION_SETTINGS},
            {"Stockage", "stockage espace memoire", Settings.ACTION_INTERNAL_STORAGE_SETTINGS},
            {"Localisation", "localisation position gps", Settings.ACTION_LOCATION_SOURCE_SETTINGS},
            {"Sécurité", "securite verrouillage empreinte code pin mot de passe", Settings.ACTION_SECURITY_SETTINGS}, // fr: matched
            {"Confidentialité", "confidentialite vie privee autorisations", Settings.ACTION_PRIVACY_SETTINGS},
            {"Langues", "langue langues", Settings.ACTION_LOCALE_SETTINGS},
            {"Clavier", "clavier saisie", Settings.ACTION_INPUT_METHOD_SETTINGS},
            {"Date et heure", "date heure fuseau", Settings.ACTION_DATE_SETTINGS}, // fr: matched
            {"Accessibilité", "accessibilite talkback", Settings.ACTION_ACCESSIBILITY_SETTINGS},
            {"À propos du téléphone", "a propos telephone version", Settings.ACTION_DEVICE_INFO_SETTINGS},
    };

    /** Settings with a word starting with q: "lum" finds Affichage. */
    /** Each setting's words, folded once (the bar searches them at each letter). */
    private static String[][] settingWords;
    /** Tessel's pages (every one of Setup's list, so a new one is found too), then Android's: {name, words, where}. */
    private static String[][] settings;

    private void settings(String q) {
        if (settings == null) {
            java.util.List<String[]> all = new java.util.ArrayList<>();
            for (String[] c : Setup.CATEGORIES) all.add(new String[]{c[1], c[2] + " " + TESSEL_WORDS.getOrDefault(c[0], ""), "tessel:" + c[0]});
            for (String[] c : Setup.SUBS) all.add(new String[]{c[1], TESSEL_WORDS.getOrDefault(c[0], ""), "tessel:" + c[0]});
            all.addAll(java.util.Arrays.asList(ANDROID_SETTINGS));
            String[][] list = all.toArray(new String[0][]);
            String[][] words = new String[list.length][];
            for (int i = 0; i < list.length; i++) words[i] = fold(list[i][0] + " " + L.t(list[i][0]) + " " + list[i][1]).split("[ ,'+-]+"); // French words and the shown name
            settingWords = words;
            settings = list;
        }
        String[] parts = q.trim().split(" +"); // "screen time": each word typed starts one of the page's words
        for (int i = 0; i < settings.length; i++) {
            boolean all = true;
            for (String part : parts) {
                boolean found = false;
                for (String w : settingWords[i]) if (!w.isEmpty() && w.startsWith(part)) { found = true; break; }
                if (!found) { all = false; break; }
            }
            if (all) { String[] s = settings[i]; rows.add(new Cmd(Tile.SETTING, L.t(s[0]), null, s[2])); }
        }
    }

    /** The commands as small icons: the sign in the accent on a quiet tile, its name below; a tap starts it. */
    View commandGrid() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(px(16), px(12), px(16), px(8));
        for (String[] h : Commands.help(this)) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView sign = new TextView(this);
            sign.setText(h[0]);
            sign.setGravity(Gravity.CENTER);
            sign.setTextColor(Tile.accentInk);
            sign.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            sign.setTypeface(Ui.face(500));
            sign.setBackground(Tile.surface(px(14)));
            cell.addView(sign, new LinearLayout.LayoutParams(px(48), px(48)));
            TextView name = new TextView(this);
            name.setText(L.t(h[2]));
            name.setTextColor(Tile.dim);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            name.setSingleLine();
            name.setPadding(0, px(6), 0, 0);
            cell.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            cell.setOnClickListener(v -> {
                App a = "app".equals(h[3]) ? Commands.app(this, h[4]) : null;
                if (a != null) { start(Intent.makeMainActivity(a.cn), v); return; } // an app's sign: a touch opens it
                search.setText(h[0]);
                search.setSelection(1);
                search.requestFocus();
                getSystemService(InputMethodManager.class).showSoftInput(search, 0);
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        return row;
    }

    /** A query starting with a command's prefix: its rows only. False when it is not a command. */
    private boolean command(String typed) {
        char p = typed.charAt(0);
        String rest = typed.substring(1).trim();
        String hint = null, action = null, url = null;
        for (String[] h : Commands.help(this)) if (h[0].charAt(0) == p) { hint = h[1]; action = h[3]; url = h[4]; }
        if (hint == null) return false;
        if ("app".equals(action)) { // the sign alone is enough: the app, as the drawer shows it
            App a = Commands.app(this, url);
            rows.add(a != null ? a : new Cmd(Cmd.HELP, L.t("appli introuvable, choisis-en une autre dans Commandes"), null, ""));
            return true;
        }
        if (rest.isEmpty()) {
            rows.add(new Cmd(Cmd.HELP, hint, null, ""));
            return true;
        }
        switch (action) { // what the owner's sign does (Commands)
            case "site": rows.add(new Cmd(Tile.WEB, L.t("chercher sur ") + Commands.host(url) + ", " + rest, Uri.parse(url.replace("%s", Uri.encode(rest))))); break;
            case "task": rows.add(newTask(rest)); break;
            case "note": rows.add(new Cmd(Cmd.NEW_NOTE, L.t("nouvelle note, ") + rest, null, rest)); break;
            case "ai": rows.add(new Cmd(Tile.ASK, L.t("demander à l'IA, ") + rest, null, rest)); break;
            case "timer":
                int t = Calc.seconds(rest);
                rows.add(t > 0 ? new Cmd(Cmd.TIMER, L.t("minuteur de ") + Calc.duration(t), null, String.valueOf(t))
                        : new Cmd(Cmd.HELP, hint, null, ""));
                break;
            case "alarm":
                int[] at = alarmTime(rest);
                rows.add(at != null ? new Cmd(Cmd.ALARM, rest, null, at[0] + ":" + at[1] + ":" + rest.replaceFirst(ALARM_TIME, "").trim())
                        : new Cmd(Cmd.HELP, hint, null, ""));
                break;
            case "call":
                if (rest.matches("[0-9+][0-9 .()-]*")) rows.add(new Cmd(Cmd.CALL, L.t("appeler le ") + rest, Uri.fromParts("tel", rest, null)));
                else phones(rest, "", Cmd.CALL);
                break;
            default: // "message": the first word is who, the rest is the message
                int space = rest.indexOf(' ');
                String who = space < 0 ? rest : rest.substring(0, space), body = space < 0 ? "" : rest.substring(space + 1).trim();
                if (who.matches("[0-9+][0-9.()-]*"))
                    rows.add(new Cmd(Cmd.SMS, who, Uri.fromParts("smsto", who, null), body));
                else phones(who, body, Cmd.SMS);
        }
        return true;
    }

    /** People whose name matches, one row per phone number, to call or text. */
    private void phones(String who, String body, String kind) {
        if (!granted(Manifest.permission.READ_CONTACTS)) {
            rows.add(new Cmd(Cmd.HELP, L.t("contacts à autoriser dans Autorisations"), null, ""));
            return;
        }
        Uri u = Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(who));
        String[] cols = {android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER};
        later(() -> {
            List<Cmd> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            try (Cursor c = getContentResolver().query(u, cols, null, null, null)) {
                while (c != null && c.moveToNext() && seen.size() < 4) {
                    String name = c.getString(0), number = c.getString(1);
                    if (number == null || !seen.add(name + number.replaceAll("[^0-9+]", ""))) continue;
                    boolean sms = kind.equals(Cmd.SMS);
                    out.add(sms ? new Cmd(kind, name, Uri.fromParts("smsto", number, null), body)
                            : new Cmd(kind, L.t("appeler ") + name + "  " + number, Uri.fromParts("tel", number, null)));
                }
            } catch (RuntimeException ignored) {
            }
            if (seen.isEmpty()) out.add(new Cmd(Cmd.HELP, L.t("aucun contact « ") + who + L.t(" »"), null, ""));
            return out;
        });
    }

    /** Up to four contacts whose name matches, found off the main thread. */
    private void contacts(String typed) {
        if (!granted(Manifest.permission.READ_CONTACTS)) return;
        Uri u = Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(typed));
        String[] cols = {android.provider.ContactsContract.Contacts._ID, android.provider.ContactsContract.Contacts.LOOKUP_KEY,
                android.provider.ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, android.provider.ContactsContract.Contacts.HAS_PHONE_NUMBER};
        org.json.JSONObject often = usage();
        later(() -> {
            List<Cmd> out = new ArrayList<>();
            try (Cursor c = getContentResolver().query(u, cols, null, null, null)) {
                String q = fold(typed);
                while (c != null && out.size() < 4 && c.moveToNext()) {
                    String name = c.getString(2);
                    // Android also matches nicknames, e-mails and numbers: only names that show why they are here.
                    if (name == null || !fold(name).contains(q)) continue;
                    out.add(new Cmd(Tile.CONTACT, name, android.provider.ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1)),
                            c.getInt(3) > 0 ? number(c.getLong(0)) : null));
                }
            } catch (RuntimeException ignored) {
            }
            out.sort((x, y) -> Double.compare(score(often, "c:" + y.uri), score(often, "c:" + x.uri)));
            return out;
        });
    }

    /** A contact's main number (the default one first), for the row's call and message buttons; null when none. */
    String number(long id) {
        String P = android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER;
        try (Cursor c = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{P},
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{String.valueOf(id)},
                android.provider.ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The hub's notifications whose title or text holds q, three at most: "marlene" finds her message. */
    private void notifications(String q) {
        int found = 0;
        for (StatusBarNotification s : Badges.list()) {
            if (s.getPackageName().equals(getPackageName())) continue;
            Bundle x = s.getNotification().extras;
            CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE), b = x.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null || !fold(t + " " + (b == null ? "" : b)).contains(q)) continue;
            rows.add(new Cmd(Cmd.NOTIF, t.toString(), null, s.getKey()));
            if (++found == 3) break;
        }
    }

    // ---------- What the bar remembers: the apps and contacts opened, for its recents and its order ----------

    /** key → [times opened, last time, contact's name, number]: "a:" and an app's component, "c:" and a contact's uri. */
    private org.json.JSONObject usage() {
        try { return new org.json.JSONObject(prefs.getString("usage", "{}")); } catch (org.json.JSONException e) { return new org.json.JSONObject(); }
    }

    void used(String key, String name, String number) {
        org.json.JSONObject u = usage();
        org.json.JSONArray was = u.optJSONArray(key);
        try {
            u.put(key, new org.json.JSONArray().put(was == null ? 1 : was.optInt(0) + 1).put(System.currentTimeMillis())
                    .put(name == null ? "" : name).put(number == null ? "" : number));
        } catch (org.json.JSONException ignored) { }
        while (u.length() > 300) { // the least used goes: the list stays small
            String low = null;
            for (java.util.Iterator<String> k = u.keys(); k.hasNext(); ) { String n = k.next(); if (low == null || score(u, n) < score(u, low)) low = n; }
            u.remove(low);
        }
        prefs.edit().putString("usage", u.toString()).apply();
    }

    /** Times opened, worn down by the days since the last: Maps every day beats an app opened ten times last year. */
    private static double score(org.json.JSONObject u, String key) {
        org.json.JSONArray a = u.optJSONArray(key);
        return a == null ? 0 : a.optInt(0) / (1 + (System.currentTimeMillis() - a.optLong(1)) / 86_400_000.0);
    }

    /** The favourites in the chosen order (prefs "fav_order"): by name (the apps' own), the most used first, or as
     *  ranged by hand ("fav_list"); then as many as "fav_count" asks. */
    private void sortFavs() {
        String order = prefs.getString("fav_order", "alpha");
        if (order.equals("usage")) {
            org.json.JSONObject u = usage();
            favApps.sort((x, y) -> Double.compare(score(u, "a:" + y.cn.flattenToString()), score(u, "a:" + x.cn.flattenToString())));
        } else if (order.equals("custom")) {
            List<String> ranged = java.util.Arrays.asList(prefs.getString("fav_list", "").split(","));
            favApps.sort(java.util.Comparator.comparingInt(a -> { int i = ranged.indexOf(a.cn.flattenToString()); return i < 0 ? Integer.MAX_VALUE : i; }));
        }
        while (favApps.size() > favCount()) favApps.remove(favApps.size() - 1);
    }

    /** The four apps or contacts opened most, the most used last (nearest the bar); hidden and removed apps left out. */
    private List<Object> recents() {
        org.json.JSONObject u = usage();
        List<String> keys = new ArrayList<>();
        for (java.util.Iterator<String> k = u.keys(); k.hasNext(); ) keys.add(k.next());
        keys.sort((x, y) -> Double.compare(score(u, y), score(u, x)));
        Set<String> hidden = prefs.getStringSet("hidden_apps", new HashSet<>());
        List<Object> out = new ArrayList<>();
        for (String k : keys) {
            if (out.size() == 4) break;
            if (k.startsWith("a:")) {
                if (hidden.contains(k.substring(2))) continue;
                for (App a : apps) if (a.cn.flattenToString().equals(k.substring(2))) { out.add(0, a); break; }
            } else if (k.startsWith("c:") && granted(Manifest.permission.READ_CONTACTS)) {
                org.json.JSONArray a = u.optJSONArray(k);
                String n = a.optString(3);
                out.add(0, new Cmd(Tile.CONTACT, a.optString(2), Uri.parse(k.substring(2)), n.isEmpty() ? null : n));
            }
        }
        return out;
    }

    /** The command sign the bar starts with, for its hint rows; "i" when there is none. */
    String typedSign() {
        String t = search.getText().toString().trim();
        return !t.isEmpty() && "@#+-!?".indexOf(t.charAt(0)) >= 0 ? t.substring(0, 1) : "i";
    }

    /** Search results are drawn from the bar upward: the list position counts from the bottom. */
    boolean flip;

    /** The drawer's favourites, drawn as one grid of the home's buttons. */
    static final Object FAVS = new Object();
}
