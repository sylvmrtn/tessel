package app.tessel;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Notification;
import android.service.notification.StatusBarNotification;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.CallLog;
import android.provider.Settings;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/** The home screen (Today), a search bar at the bottom, the app drawer to the right and the hub to the left. */
public class Home extends HomeDrawer {    private static int missed;

    static int missedCalls() { return missed; }
    private boolean night;
    /** A notification posted: redrawn at once, then at most every 400 ms, so a download's progress doesn't redraw the home each tick. */
    private long lastRedraw;
    private int drawnCounts = -1, drawnWaiting = -1;
    private final Runnable redrawNow = () -> {
        lastRedraw = android.os.SystemClock.uptimeMillis();
        if (Badges.countsVersion != drawnCounts) { redraw(); return; } // a count changed: the tiles' badges, the list
        // "n en attente" follows the hub, not the badges: a WhatsApp notification often counts in no badge (its app opened
        // since, or its badge off), and dismissing it left the line as it was.
        if (Hub.waiting(this) != drawnWaiting) { drawnWaiting = Hub.waiting(this); today.refresh(); }
        this.acts.refresh(); // only the activity card (it skips its rebuild when nothing it shows changed)
        if (this.chat != null) this.chat.refresh();
        if (this.hub.getVisibility() == View.VISIBLE && this.hub.getTranslationX() == 0) this.hub.changed();
    };
    private final Runnable redrawer = () -> {
        main.removeCallbacks(redrawNow); // one method reference, so a pending redraw is found and replaced
        long wait = 400 - (android.os.SystemClock.uptimeMillis() - lastRedraw);
        if (wait <= 0) redrawNow.run(); else main.postDelayed(redrawNow, wait);
    };
    /** Room under the home's content for the bar (px), set with the insets. */
    private int belowBar;
    /** The activity card's height as the home last made room for it (px). */
    private int actsH = -1;

    /** The card came or went: the home's content makes room for it, or takes it back. */
    void activitiesChanged() { activitiesResized(null); }

    /** The card was rebuilt in place: the home folds again only if its height changed (no transition otherwise). */
    void activitiesRedrawn() {
        if (root.getWidth() == 0) return;
        acts.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth() - px(24), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if ((acts.has() ? acts.getMeasuredHeight() : 0) != actsH) activitiesResized(null);
    }

    /** The home's room for the card under its content. */
    /** The drawer as such (its letters and the favourites' dock), not the bar searching. */
    boolean drawerMode() { return search.getText().toString().trim().isEmpty() && !search.hasFocus(); }

    private void padToday() {
        today.setPadding(px(16), insetTop + px(12), px(16), belowBar + (acts.has() ? Math.max(px(Activities.HEIGHT_DP), actsH) + px(20) : 0));
    }

    /**
     * The card came, went, grew or folded: the card and the home's top move in one transition, the home folding its
     * cards, then its date, rather than scroll (Today.refresh).
     */
    void activitiesResized(Runnable change) {
        // Begun before the change, so the card's old content and the home's old top are what it starts from.
        boolean animate = actsH >= 0 && root.getWidth() > 0 && scroll.getVisibility() == View.VISIBLE && hasWindowFocus(); // not behind another app
        int before = today.contentBottom();
        // The home rebuilds its rows on refresh: kept out of the fade (it would show them twice), it slides as one (below).
        // The card's old content goes at once and the new fades in: a cross-fade would show its title twice.
        if (animate) android.transition.TransitionManager.beginDelayedTransition(root, new android.transition.TransitionSet()
                .addTransition(new android.transition.ChangeBounds()).addTransition(new android.transition.Fade(android.transition.Fade.IN).excludeTarget(acts, true)) // the card fades in itself: two fades cut short left it dim
                .excludeTarget(today, true).excludeChildren(today, true).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING));
        if (change != null) change.run();
        if (root.getWidth() == 0) return;
        acts.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth() - px(24), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = acts.has() ? acts.getMeasuredHeight() : 0;
        if (h == actsH) return;
        actsH = h;
        padToday();
        today.refresh();
        scroll.scrollTo(0, 0);
        if (animate) today.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                today.getViewTreeObserver().removeOnPreDrawListener(this);
                today.setTranslationY(before - today.contentBottom());
                today.animate().translationY(0).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
                return true;
            }
        });
    }


    /** Réglages › Personnalisation › Toujours agrandie. */
    void activitiesOpen(boolean on) { acts.setOpened(on); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, backPreview);
        pm = getPackageManager();
        // The lock wallpaper draws GrapheneOS's mark: out of Android's wallpaper picker on another system or without the mark
        if (AppIcon.grapheneLogo(this) == null) pm.setComponentEnabledSetting(new android.content.ComponentName(this, LockPaper.class),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        Health.watchFrames(getWindow()); // Réglages › Performances: the home's smoothness, counted off the main thread
        dp = getResources().getDisplayMetrics().density;
        // The process can hold another language than this activity (a service, Android's per-app language): texts and dates follow the activity.
        L.loc = getResources().getConfiguration().getLocales().get(0);
        L.lang = L.loc.getLanguage();
        prefs = getSharedPreferences("tessel", 0);
        Backup.schedule(this); // the automatic backup's job, lost at each restart
        // The dock holds four: the favourites chosen before it (up to eight) are cleared once, to be chosen again.
        if (!prefs.contains("fav_dock")) prefs.edit().remove("fav_apps").putBoolean("fav_dock", true).apply();
        ahead = io.submit(this::queryApps); // the app list (~100 ms of labels) is read while the views below are built
        Journal.forgetMessages(this);
        night = Tile.theme(this);
        Ui.res = getResources();
        Tile.onTheme = themed;
        // Safety net: a service that died without its onUnbind leaves Android's pull-down off, with no panel at all.
        if (!IslandService.alive && Shell.ready()) Shell.run(Shell.RELEASE, null);

        getWindow().setDecorFitsSystemWindows(false);
        getWindow().getDecorView().setBackgroundColor(Tile.bg);
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);

        // A fresh install (no settings yet) gets the first steps; one from before them never does.
        if (!prefs.contains("wizard_seen")) prefs.edit().putBoolean("wizard_seen", prefs.getAll().size() > 3).apply();
        root = new FrameLayout(this);
        today = new Today(this, this::act);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(today);
        root.addView(scroll);

        list = new ListView(this) {
            // Rows end at the dock's bottom, not its top: they pass behind its rounded corners instead of stopping in a straight line.
            @Override protected void dispatchDraw(android.graphics.Canvas c) {
                int end = dock != null && dock.getVisibility() == View.VISIBLE ? dock.getBottom() - getTop() : getHeight() - getPaddingBottom();
                c.save();
                c.clipRect(0, getPaddingTop(), getWidth(), end); // the top as before: under the status bar, nothing
                super.dispatchDraw(c);
                c.restore();
                if (dock == null || dock.getVisibility() != View.VISIBLE) { // results: the last row fades into the bar instead of being cut
                    float f = 24 * getResources().getDisplayMetrics().density;
                    if (fade == null || fade.getShader() == null || fadeAt != end) {
                        fade = new android.graphics.Paint();
                        fade.setShader(new android.graphics.LinearGradient(0, end - f, 0, end, Tile.bg & 0x00FFFFFF, Tile.bg, android.graphics.Shader.TileMode.CLAMP));
                        fadeAt = end;
                    }
                    c.drawRect(0, end - f, getWidth(), end, fade);
                }
            }
            private android.graphics.Paint fade;
            private int fadeAt = -1;
        };
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false); // the letter index already shows where you are
        list.setClipToPadding(false); // dispatchDraw clips instead
        list.setVisibility(View.GONE);
        list.setBackgroundColor(Tile.bg);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> open(adapter.getItem(i), v));
        // The row's long press at iOS's 500 ms, as everywhere (the list's own is Android's 400 ms): Ui.hold on the list,
        // which then finds the row under where the finger came down.
        float[] downAt = new float[2];
        Ui.longClick(list, v -> {
            int i = list.pointToPosition((int) downAt[0], (int) downAt[1]);
            if (i < 0 || !(adapter.getItem(i) instanceof App)) return false;
            appMenu((App) adapter.getItem(i), list.getChildAt(i - list.getFirstVisiblePosition()));
            return true;
        });
        Ui.hold(list, false, (v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { downAt[0] = e.getX(); downAt[1] = e.getY(); }
            return false;
        });
        root.addView(list);
        index = new Index(this, l -> {
            Integer at = firstRow.get(l);
            if (at != null) list.setSelectionFromTop(at, list.getPaddingTop());
        });
        index.setVisibility(View.GONE);
        root.addView(index);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) { listMoving = state == SCROLL_STATE_FLING; }

            @Override public void onScroll(android.widget.AbsListView v, int first, int count, int total) {
                // The row read first: the one at the top of what shows, not one hidden under the status bar. Over the
                // last screen of scrolling, that line slides to the bottom, so the last letters (Z) light too.
                int top = v.getPaddingTop() + px(24), bottom = v.getHeight() - v.getPaddingBottom() - px(8), line = top;
                if (count > 0 && bottom > top) {
                    View a = v.getChildAt(0), z = v.getChildAt(count - 1);
                    float row = (z.getBottom() - a.getTop()) / (float) count; // rows are about this tall
                    float left = (total - first - count) * row + Math.max(0, z.getBottom() - (v.getHeight() - v.getPaddingBottom()));
                    line = top + (int) Math.max(0, Math.min(bottom - top, (bottom - top) - left));
                }
                for (int c = 0; c < v.getChildCount(); c++) if (v.getChildAt(c).getBottom() > line) { first += c; break; }
                String at = null; // the last letter starting at or above that row
                int best = -1;
                for (Map.Entry<String, Integer> e : firstRow.entrySet())
                    if (e.getValue() <= first && e.getValue() > best) { best = e.getValue(); at = e.getKey(); }
                index.follow(at);
            }
        });
        hub = new Hub(this, this);
        hub.setVisibility(View.GONE);
        hub.setClipToPadding(false);
        hub.setOnScrollChangeListener((v, x, y, ox, oy) -> hubScrolled = android.os.SystemClock.uptimeMillis());
        root.addView(hub);
        // TalkBack takes swipes for itself: the hub and the drawer are in its actions menu too.
        Ui.action(scroll, L.t("Ouvrir le hub"), this::showHub);
        Ui.action(scroll, L.t("Ouvrir toutes les applis"), () -> showList(false));
        Ui.action(hub, L.t("Fermer le hub"), this::hideHub);
        Ui.action(list, L.t("Fermer"), this::back);

        bar = new Bar(this);
        search = bar.field;
        search.setOnFocusChangeListener((v, has) -> {
            bar.onFocus(has);
            if (!has) bar.resetHint(); // the examples drift while typing is awaited; at rest, the plain question
            if (has) showList(true);
            filter(); // the command hints show while the bar has focus
            if (has) list.post(() -> list.setSelection(adapter.getCount() - 1)); // the bar's end: commands and newest cards
        });
        search.setOnClickListener(v -> showList(true));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                String ai = Commands.sign(Home.this, "ai");
                boolean asking = ai != null && s.length() > 0 && s.charAt(0) == ai.charAt(0);
                if (asking && !warmed) Ask.warm(Home.this); // the model loads while the question is typed
                warmed = asking;
                filter();
            }
        });
        search.setOnEditorActionListener((v, action, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true; // a key Enter comes down then up: act once
            if (chat != null) { chat.send(search.getText().toString().trim()); search.setText(""); }
            else if (search.getText().length() > 0 && Journal.context != 0 && !isCommand(search.getText().toString().trim())) {
                Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM);
                addToContext(search.getText().toString().trim());
            } else if (search.getText().length() > 0 && !rows.isEmpty()) {
                Object first = rows.get(0) == CHOICE ? (rows.size() > 1 && rows.get(1) != JOURNAL ? rows.get(1) : null) : rows.get(0);
                if (first == null || first == NOTHING) first = new Cmd(Tile.WEB, search.getText().toString().trim(), null, search.getText().toString().trim());
                if (first instanceof Cmd && java.util.Arrays.asList(Cmd.TIMER, Cmd.ALARM, Cmd.NEW_TASK, Cmd.NEW_NOTE).contains(((Cmd) first).kind))
                    Ui.buzz(v, android.view.HapticFeedbackConstants.CONFIRM); // a timer, alarm, task or note made from the bar
                open(first, v); // nothing found: Return searches the web, as the outlined Web button shows
            }
            return true;
        });
        bar.setOnClickListener(v -> search.requestFocus());
        // The page fades out under the bar instead of being cut by it.
        View fade = new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Tile.bg, Tile.bg, Tile.bg & 0x00FFFFFF}));
        FrameLayout.LayoutParams fadeLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM);
        root.addView(fade, fadeLp);
        dock = new LinearLayout(this); // the drawer's favourites, over the list's end; it follows the list as it slides
        dock.setPadding(px(4), px(6), px(4), px(4));
        dock.setBackground(Tile.surface(px(24))); // a rounded card over the list, as the bar under it
        dock.setVisibility(View.GONE);
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(DOCK_DP), Gravity.BOTTOM);
        root.addView(dock, dockLp);
        acts = new Activities(this);
        FrameLayout.LayoutParams actsLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(acts, actsLp);
        // Over the fade, so under the list, the hub and the pages only by hiding: they cover the home, the card goes.
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            boolean docked = list.getVisibility() == View.VISIBLE && !fromBar && search.getText().length() == 0 && !search.hasFocus()
                    && favLow() && !favApps.isEmpty();
            int want = docked ? View.VISIBLE : View.GONE;
            if (dock.getVisibility() != want) { dock.setVisibility(want); list.invalidate(); }
            if (docked) { dock.setTranslationX(list.getTranslationX()); dock.setAlpha(list.getAlpha()); }
            acts.setCovered(list.getVisibility() == View.VISIBLE || hub.getVisibility() == View.VISIBLE || setup != null || chat != null);
            return true;
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(Bar.HEIGHT_DP), Gravity.BOTTOM);
        root.addView(bar, lp);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            int top = in.getInsets(WindowInsets.Type.statusBars()).top;
            int bottom = Math.max(in.getInsets(WindowInsets.Type.navigationBars()).bottom, in.getInsets(WindowInsets.Type.ime()).bottom);
            boolean ime = in.isVisible(WindowInsets.Type.ime());
            // The keyboard put away (Back, or its own hide key) with nothing typed: the bar's commands and recents go
            // with it, instead of staying until the next gesture. Typed results stay, to be scrolled.
            if (imeShown && !ime && !pulling && search.getText().length() == 0 && list.getVisibility() == View.VISIBLE && fromBar && chat == null)
                main.post(this::hideList);
            imeShown = ime;
            lp.setMargins(px(12), 0, px(12), bottom + px(10));
            bar.setLayoutParams(lp);
            fadeLp.height = bottom + px(10 + Bar.HEIGHT_DP + 28);
            fade.setLayoutParams(fadeLp);
            int below = bottom + px(10 + Bar.HEIGHT_DP + 12);
            actsLp.setMargins(px(12), 0, px(12), bottom + px(10 + Bar.HEIGHT_DP + 10));
            acts.setLayoutParams(actsLp);
            // The home sits behind the search while the keyboard is up: its room under it leaves the keyboard out, or a
            // refresh then (a notification) folds it tight, and nothing unfolds it once the keyboard goes.
            belowBar = in.getInsets(WindowInsets.Type.navigationBars()).bottom + px(10 + Bar.HEIGHT_DP + 12);
            insetTop = top;
            padToday();
            belowList = below;
            dockLp.setMargins(px(12), 0, px(12), bottom + px(10 + Bar.HEIGHT_DP + 8));
            dockLp.height = dockH();
            dock.setLayoutParams(dockLp);
            boolean roomy = favLow() && !favApps.isEmpty() && drawerMode(); // the dock's room only while the dock shows
            list.setPadding(0, top + px(12), 0, below + (roomy ? dockH() : 0));
            index.setPadding(0, top + px(12), 0, below + (roomy ? dockH() : 0));
            hub.setPadding(px(12), top + px(12), px(12), below);
            insetBottom = in.getInsets(WindowInsets.Type.navigationBars()).bottom;
            if (setup != null) setup.setPadding(px(12), top + px(12), px(12), insetBottom + px(12));
            // A wide screen (an external display, a tablet): the phone's column, centred, rather than rows stretched across it.
            int side = px(Math.max(0, (getResources().getConfiguration().screenWidthDp - 560) / 2));
            root.setPadding(side, 0, side, 0);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        if (!prefs.getBoolean("wizard_seen", true)) {
            welcome = new Welcome(this, () -> { welcome = null; refreshLive(); today.enter(); });
            if (prefs.getBoolean("wizard_seen", false)) welcome = null; // everything was already done
            else root.addView(welcome, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        if (reopenSetup) { reopenSetup = false; openSetup(false); }
        if (welcomeNext && !(this instanceof SettingsWindow)) { welcomeNext = false; replayWelcome(); }
        // Android's old wallpaper showed during app transitions: Tessel puts a black one, once.
        if (!prefs.getBoolean("black_wallpaper", false)) blackWallpaper();

        read("tasks", tasks);
        read("notes", notes);
        read("done", done);
        loadApps();

        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        time.addAction(Intent.ACTION_DATE_CHANGED);
        registerReceiver(clock, time, RECEIVER_NOT_EXPORTED);
        IntentFilter pkgs = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        pkgs.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgs.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgs.addDataScheme("package");
        registerReceiver(packages, pkgs, RECEIVER_NOT_EXPORTED);
        Badges.listener = redrawer;
        acts.start();
        try {
            getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, live);
            getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, live);
        } catch (SecurityException ignored) {
            // not granted yet: onResume reads them anyway
        }
    }

    /** What a theme change from the tools panel does to this page: rebuilt. One object, so onDestroy knows it is its own. */
    private final Runnable themed = this::recreate;

    @Override protected void onDestroy() {
        unregisterReceiver(clock);
        unregisterReceiver(packages);
        getContentResolver().unregisterContentObserver(live);
        if (Badges.listener == redrawer) Badges.listener = null; // a recreated Home may already have set its own
        if (Tile.onTheme == themed) Tile.onTheme = null; // else a closed settings' window stays held, and the theme goes to it
        acts.stop();
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        Body.start(this); // the steps, if Santé is on: again after the app was killed
        if (stale && !(this instanceof SettingsWindow)) { stale = false; recreate(); return; } // back from the settings' window
        // The settings' window is a Home too: the one in front takes the badges' redraw and the theme back from it.
        Badges.listener = redrawer;
        Tile.onTheme = themed;
        away = false; // after onNewIntent, which reads it
        Updater.front = true;
        Updater.resumed(this);
        // A transition cut short by another app coming in front leaves its views half faded: ended, not resumed.
        android.transition.TransitionManager.endTransitions(root);
        acts.setPaused(false);
        today.startState = null; // a permission or the home role may have changed meanwhile
        pkgFor.clear(); // an app may have been chosen meanwhile (Maps, Mail…, asked at the first tap)
        armFar();
        refreshLive();
        if (welcome != null) welcome.update(); // back from Android's page: the step done moves on
        // App notification icons stay out of the status bar (as in Opale): set again in case the flag was lost.
        if (IslandService.alive && IslandService.panelOn(this)) Shell.run(Shell.BLOCK, null); // not when the panel is turned off
    }

    @Override protected void onStop() {
        super.onStop();
        away = true;
        Updater.front = false;
        Updater.away(this); // the day's check, or the update waiting for the home to leave the screen
        android.transition.TransitionManager.endTransitions(root);
        acts.setPaused(true);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Back from an app: the drawer, hub or page stays as it was, scrolled where it was. Home pressed on Tessel itself: home screen.
        if (away) return;
        Ui.Rising.cancelAll(); // a task being written, a choice open: Home closes them too, not after three backs
        if (setup != null) closeSetup();
        hideList();
        hideHub();
        scroll.smoothScrollTo(0, 0);
    }

    /**
     * Predictive back: while the back gesture is held, what it would close (page, conversation, search, drawer, hub)
     * draws back under the finger, at most a fifth of the way; let go, it closes from there; cancelled, it returns.
     */
    private final android.window.OnBackAnimationCallback backPreview = new android.window.OnBackAnimationCallback() {
        private View target;
        private boolean vertical;
        private float sign;

        @Override public void onBackStarted(android.window.BackEvent e) {
            target = setup != null ? setup : chat != null ? chat : list.getVisibility() == View.VISIBLE ? list
                    : hub.getVisibility() == View.VISIBLE && !hub.selecting() ? hub : null; // choosing: back only ends the choice
            if (target == null) return;
            Ui.stop(target);
            vertical = target == list && fromBar; // the search went up: it goes back down
            sign = target == hub ? -1 : 1;
        }

        @Override public void onBackProgressed(android.window.BackEvent e) {
            if (target == null) return;
            float travel = (vertical ? target.getHeight() : target.getWidth()) * 0.2f;
            float p = 1 - e.getProgress();
            float t = sign * travel * (1 - p * p * p); // decelerates: most of the preview comes early
            if (vertical) target.setTranslationY(t); else target.setTranslationX(t);
        }

        @Override public void onBackCancelled() {
            if (target != null) Ui.settle(target, vertical, 0, 0, null);
            target = null;
        }

        @Override public void onBackInvoked() {
            target = null;
            back();
        }
    };

    /** Back: closes the page, the list or the hub; the home screen itself never closes. */
    void back() {
        // A settings category goes back to the list; the page stays, back where it rests (Android's edge swipe may have moved it).
        if (setup instanceof Setup && ((Setup) setup).up()) { Ui.settle(setup, false, 0, 0, null); return; }
        if (setup != null) { closeSetup(); return; }
        if (chat != null) { closeChat(); return; }
        if (hub.getVisibility() == View.VISIBLE && hub.selecting()) { hub.endSelect(); return; }
        hideList();
        hideHub();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        // the mic just allowed from the notes' mic button: the memo starts, no second tap
        if (code == Body.PERMISSION) { Body.start(this); if (setup instanceof Setup s) s.saved(); return; }
        if (code == 7 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && setup instanceof Notebook) { ((Notebook) setup).record(); return; }
        getContentResolver().unregisterContentObserver(live); // already watching what onCreate could read: once, not twice
        try {
            getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, live);
            getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, live);
        } catch (SecurityException ignored) {
        }
        refreshLive();
    }

    private final BroadcastReceiver clock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_TIME_TICK.equals(i.getAction())) { if (!away) redraw(); } // hidden: onResume redraws it all anyway
            else refreshLive();
        }
    };

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            HubRows.forget();
            pkgFor.clear();
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false) && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())) return;
            loadApps();
            filter();
        }
    };

    private final ContentObserver live = new ContentObserver(main) {
        @Override public void onChange(boolean self) { refreshLive(); }
    };

    private void showHub() {
        hub.refresh();
        hub.scrollTo(0, 0);
        hub.setVisibility(View.VISIBLE);
        hub.setTranslationX(-getWindow().getDecorView().getWidth());
        Ui.settle(hub, false, 0, 0, () -> { if (hub.getVisibility() == View.VISIBLE) scroll.setVisibility(View.INVISIBLE); });
    }

    void hideHub() { hideHub(0); hub.endSelect(); }

    /** velocity: the finger's (px/s) when a gesture closes it, so it leaves at that speed. */
    void hideHub(float velocity) {
        if (hub.getVisibility() != View.VISIBLE) return;
        scroll.setVisibility(View.VISIBLE);
        hubLeaving = true;
        Ui.settle(hub, false, -hub.getWidth(), velocity, () -> { hub.setVisibility(View.GONE); hubLeaving = false; });
    }

    /** Which apps feed each kind of the hub: Signal and WhatsApp for Messages, say. */
    void hubSettings() {
        String[] kinds = Hub.CHOSEN;
        String[] labels = new String[kinds.length + 1];
        for (int k = 0; k < kinds.length; k++) {
            int n = prefs.getStringSet("hub_" + kinds[k], Set.of()).size();
            labels[k] = L.t(kinds[k]) + (n == 0 ? "" : " · " + n);
        }
        int m = prefs.getStringSet(Hub.MUTED, Set.of()).size();
        labels[kinds.length] = L.t("Masquées (hub, île, pastilles)") + (m == 0 ? "" : " · " + m);
        dialog().setTitle(L.t("Notifications du hub"))
                .setMessage(null)
                .setItems(labels, (d, k) -> pickHubApps(k < kinds.length ? kinds[k] : null))
                .setNegativeButton(L.t("Fermer"), null).show();
    }

    /** The apps of a hub tab, or with kind null those the hub leaves out. */
    private void pickHubApps(String kind) {
        String key = kind == null ? Hub.MUTED : "hub_" + kind;
        Set<String> on = new HashSet<>(prefs.getStringSet(key, Set.of()));
        Set<String> before = new HashSet<>(on);
        // Apps with no icon in the drawer (the system updater…) come first when they notify now or are already chosen.
        java.util.LinkedHashMap<String, String> pick = new java.util.LinkedHashMap<>();
        Set<String> extra = new java.util.TreeSet<>(on);
        for (android.service.notification.StatusBarNotification sbn : Badges.list()) extra.add(sbn.getPackageName());
        for (App a : apps) extra.remove(a.pkg());
        for (String p : extra) pick.put(p, appLabel(p));
        for (App a : apps) pick.putIfAbsent(a.pkg(), a.label);
        String[] pkgs = pick.keySet().toArray(new String[0]);
        String[] names = pick.values().toArray(new String[0]);
        boolean[] checked = new boolean[pkgs.length];
        for (int i = 0; i < pkgs.length; i++) checked[i] = on.contains(pkgs[i]);
        dialog().setTitle(kind == null ? L.t("Applis masquées du hub") : L.t("Applis de l'onglet ") + L.t(kind))
                .setMultiChoiceItems(names, checked, (d, i, c) -> {
                    if (c) on.add(pkgs[i]);
                    else on.remove(pkgs[i]);
                })
                .setPositiveButton(L.t("Enregistrer"), (d, i) -> {
                    prefs.edit().putStringSet(key, on).apply();
                    if (kind == null) { Badges.recount(); silence(before, on); }
                    if (kind == null) toast(on.isEmpty() ? L.t("Toutes les applis dans le hub") : on.size() + L.t(on.size() > 1 ? " applis masquées" : " appli masquée") + L.t(" du hub"));
                    else toast(on.isEmpty() ? L.t(kind) + L.t(", tri automatique") : L.t(kind) + ", " + on.size() + L.t(on.size() > 1 ? " applis" : " appli"));
                    hubSettings();
                })
                .setNegativeButton(L.t("Annuler"), (d, i) -> hubSettings()).show();
    }

    /** Which apps wait for the digest: all of them ticked but the calendars, until chosen; the others come at once. */
    void digestApps() {
        Set<String> out = new HashSet<>(Digest.out(this));
        java.util.LinkedHashMap<String, String> pick = new java.util.LinkedHashMap<>();
        // The apps that notify now come first, the rest of the drawer after.
        for (android.service.notification.StatusBarNotification sbn : Badges.heldList()) pick.putIfAbsent(sbn.getPackageName(), appLabel(sbn.getPackageName()));
        for (android.service.notification.StatusBarNotification sbn : Badges.list()) pick.putIfAbsent(sbn.getPackageName(), appLabel(sbn.getPackageName()));
        for (App a : apps) pick.putIfAbsent(a.pkg(), a.label);
        pick.remove(getPackageName());
        String[] pkgs = pick.keySet().toArray(new String[0]);
        String[] names = pick.values().toArray(new String[0]);
        boolean[] checked = new boolean[pkgs.length];
        for (int i = 0; i < pkgs.length; i++) checked[i] = !out.contains(pkgs[i]);
        dialog().setTitle(L.t("Applis du résumé"))
                .setMessage(null)
                .setMultiChoiceItems(names, checked, (d, i, c) -> { if (c) out.remove(pkgs[i]); else out.add(pkgs[i]); })
                .setPositiveButton(L.t("Enregistrer"), (d, i) -> {
                    prefs.edit().putStringSet(Digest.OUT, out).apply();
                    Badges.recount();
                    toast(out.isEmpty() ? L.t("Toutes les applis dans le résumé")
                            : out.size() + L.t(out.size() > 1 ? " applis arrivent tout de suite" : " appli arrive tout de suite"));
                })
                .setNegativeButton(L.t("Annuler"), null).show();
    }

    /**
     * Hidden from the hub means no notification at all: Android's own switch for the app goes off (its notification
     * permission, revoked as Réglages › Applis would), and back on when it is shown again. Needs Shizuku.
     */
    private void silence(Set<String> before, Set<String> now) {
        // The apps Tessel turned off, so showing one again turns back on only what Tessel turned off (not an app the user
        // had refused). The first time, the apps hidden until then count as turned off (they were, by hand, on 27 Dec).
        Set<String> off = new HashSet<>(prefs.getStringSet("hub_silenced", before));
        StringBuilder cmd = new StringBuilder();
        String perm = " android.permission.POST_NOTIFICATIONS";
        for (String p : now) if (!before.contains(p) && p.matches("[A-Za-z0-9_.]+")) // a package name, nothing a shell reads as more
            cmd.append("pm revoke ").append(p).append(perm).append(" 2>/dev/null; pm set-permission-flags ").append(p).append(perm)
                    .append(" user-set user-fixed 2>/dev/null; dumpsys package ").append(p)
                    .append(" | grep -q 'POST_NOTIFICATIONS: granted=true' && echo ").append(p).append("; ");
        for (String p : before) if (!now.contains(p) && off.contains(p) && p.matches("[A-Za-z0-9_.]+"))
            cmd.append("pm clear-permission-flags ").append(p).append(perm).append(" user-fixed 2>/dev/null; pm grant ")
                    .append(p).append(perm).append(" 2>/dev/null; ");
        if (cmd.length() == 0) return;
        if (!Shell.ready()) { toast(L.t("Shizuku arrêté, les notifications de ces applis arrivent encore")); return; }
        Shell.read(cmd.toString(), out -> {
            String left = out.trim().replaceAll("\\s+", " "); // the apps Android kept on, one per line
            for (String p : before) if (!now.contains(p)) off.remove(p);
            for (String p : now) if (!before.contains(p) && !(" " + left + " ").contains(" " + p + " ")) off.add(p);
            prefs.edit().putStringSet("hub_silenced", off).apply();
            if (left.isEmpty()) return;
            StringBuilder names = new StringBuilder();
            for (String p : left.split("\\s+")) names.append(names.length() == 0 ? "" : ", ").append(appLabel(p));
            toast(names + L.t(", appli système, Android garde ses notifications")); // SYSTEM_FIXED: only hidden from the hub
        });
    }

    /** Android's own question, "Tessel as the default home app?", rather than a trip through Réglages. */
    void askHome() {
        android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
        try {
            if (roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 3);
                return;
            }
        } catch (RuntimeException ignored) { // no such dialog on this system: its Home app page instead
        }
        start(new Intent(Settings.ACTION_HOME_SETTINGS), null);
    }

    public void askPermissions() {
        requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CALENDAR,
                Manifest.permission.READ_CONTACTS, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    public void openNotificationAccess() {
        start(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, Badges.class).flattenToString()), null);
    }

    public String appLabel(String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            // An app Android hides from Tessel (no drawer icon): its notifications still carry its name.
            android.service.notification.StatusBarNotification[] all = Badges.active();
            if (all != null) for (android.service.notification.StatusBarNotification sbn : all) {
                android.content.pm.ApplicationInfo ai = sbn.getNotification().extras.getParcelable(
                        "android.appInfo", android.content.pm.ApplicationInfo.class); // Notification.EXTRA_BUILDER_APPLICATION_INFO, hidden
                if (sbn.getPackageName().equals(pkg) && ai != null) return pm.getApplicationLabel(ai).toString();
            }
            return pkg;
        }
    }

    void redraw() {
        drawnCounts = Badges.countsVersion;
        drawnWaiting = Hub.waiting(this);
        Health.redraws++;
        today.refresh();
        acts.refresh();
        if (chat != null) chat.refresh();
        if (hub.getVisibility() == View.VISIBLE && hub.getTranslationX() == 0) hub.changed();
        adapter.notifyDataSetChanged();
    }

    // ---------- Live data ----------

    public boolean granted(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void callsChanged() { refreshLive(); }

    @Override public boolean timerInToday() { return Journal.liveInToday(this); }

    @Override public boolean alarmInToday(long at) { return Journal.alarmInToday(this, at); }

    @Override public View today(Runnable redraw) {
        View own = (View) mine("today", this);
        LinearLayout day = Journal.hasToday(this) ? (LinearLayout) Journal.today(this, redraw) : null;
        if (own == null) return day;
        if (day == null) { // only the owner's line: under its own "Aujourd'hui", as the day's cards
            day = new LinearLayout(this);
            day.setOrientation(LinearLayout.VERTICAL);
            day.setPadding(0, Math.round(14 * getResources().getDisplayMetrics().density), 0, 0);
            TextView title = Hub.heading(this, L.t("Aujourd'hui"));
            title.setPadding(Math.round(4 * getResources().getDisplayMetrics().density), 0, 0, Math.round(10 * getResources().getDisplayMetrics().density));
            day.addView(title);
        }
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        l.bottomMargin = Math.round(10 * getResources().getDisplayMetrics().density);
        day.addView(own, 1, l); // the owner's line first in "Aujourd'hui", folded as the tasks
        return day;
    }

    /**
     * What the owner's build adds (personal/Mine), found by name, so a public build has none (null): "today", its line in
     * the hub's "Aujourd'hui" (a View); "card", its home card (Today.mine); "part", that card's switch (SetupHome.PARTS' row).
     */
    static Object mine(String what, android.content.Context c) {
        try {
            return Class.forName("app.tessel.Mine").getDeclaredMethod(what, android.content.Context.class).invoke(null, c);
        } catch (ClassNotFoundException e) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.w("Tessel", "Mine." + what, e);
            return null;
        }
    }

    /** Missed calls, counted off the main thread. */
    void refreshLive() {
        boolean calls = granted(Manifest.permission.READ_CALL_LOG);
        io.execute(() -> {
            int n = 0;
            if (calls) try (Cursor c = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls._ID},
                    CallLog.Calls.TYPE + "=? AND " + CallLog.Calls.NEW + "=1",
                    new String[]{String.valueOf(CallLog.Calls.MISSED_TYPE)}, null)) {
                while (c != null && c.moveToNext()) if (!Hub.callDone(this, c.getString(0))) n++; // read or swiped in the hub
            } catch (RuntimeException ignored) {
            }
            int count = n;
            main.post(() -> { if (count != missed) { missed = count; redraw(); } }); // drawn just below already: again only if it changed
        });
        redraw();
    }

    /** Runs a query off the main thread; its rows go where the list stood when it was asked, if the text has not changed. */
    void later(java.util.function.Supplier<List<Cmd>> query) {
        int gen = generation;
        Object after = rows.isEmpty() ? null : rows.get(rows.size() - 1); // the row they follow: Tâche · Note… is put at the top only afterwards
        io.execute(() -> {
            List<Cmd> found = query.get();
            main.post(() -> {
                if (gen != generation || found.isEmpty()) return;
                java.util.Map<Object, Integer> tops = tops();
                int was = rows.indexOf(NOTHING);
                if (was >= 0) rows.remove(was);
                int at = after != null && rows.contains(after) ? rows.indexOf(after) + 1 : !rows.isEmpty() && rows.get(0) == CHOICE ? 1 : 0;
                rows.addAll(Math.min(was >= 0 ? was : at, rows.size()), found);
                sections();
                for (Cmd c : found) fresh.add(key(c)); // contacts and events arrive a beat later: they fade in too
                adapter.notifyDataSetChanged();
                updateIndex();
                glide(tops);
            });
        });
    }

    // ---------- Home actions ----------

    /** The quick actions: the ones the bar can do start it with their command typed in. */
    /** The app a home button opens, for its notification badge; null for Tessel's own pages (notes, tasks…). */
    String packageFor(String what) {
        if (pkgFor.containsKey(what)) return pkgFor.get(what);
        String p = packageFor0(what);
        pkgFor.put(what, p);
        return p;
    }

    private String packageFor0(String what) {
        if (what.startsWith("app:")) { App a = appFor(what); return a == null ? null : a.pkg(); }
        switch (what) {
            case "mail": case "pass": case "drive": return chosenPkg(what);
            case "files": return "com.android.documentsui";
            case "phone": return dialer;
            case "message": {
                String m = prefs.getString("msg_app", Sender.SMS);
                return Sender.pkg(m) != null ? Sender.pkg(m) : sms;
            }
            case "calendar": return calendarApp();
            case "maps": return prefs.getString("nav_app", null);
            case "music": return prefs.getString("music_app", null);
            default: return null;
        }
    }

    void act(String what, View from) {
        if (what.startsWith("app:")) {
            App a = appFor(what);
            if (a == null) toast(L.t("Appli désinstallée"));
            else start(Intent.makeMainActivity(a.cn), from);
            return;
        }
        switch (what) {
            case "hub": showHub(); break;
            case "settings": openSettings(); break;
            case "mic": {
                Intent rec = new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION);
                if (pm.resolveActivity(rec, 0) == null) {
                    rec = null;
                    for (App a : apps) if (a.pkg().contains("recorder")) { rec = Intent.makeMainActivity(a.cn); break; }
                }
                if (rec == null) toast(L.t("Aucun enregistreur"));
                else start(rec, from);
                break;
            }
            case "note": openNotebook(Notebook.NOTES); break;
            case "timer": type("+"); break;
            case "maps": {
                String pkg = prefs.getString("nav_app", null);
                Intent go = pkg == null ? null : pm.getLaunchIntentForPackage(pkg);
                if (go == null) pickNav(true); // first time, or the app is gone: choose it
                else start(go, from);
                break;
            }
            case "mail": case "pass": case "drive": openChosen(what, from); break;
            case "files": openApp("com.android.documentsui", L.t("Fichiers"), from); break;
            case "list": openNotebook(Notebook.TASKS); break;
            case "phone": type("#"); break;
            case "message": type("@"); break;
            case "calendar": openCalendar(from); break;
            case "camera": start(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), from); break;
            case "music": {
                // The app chosen in Réglages; else the phone's music app; else the first app Tessel draws with the music icon.
                String chosen = prefs.getString("music_app", null);
                Intent music = chosen == null ? null : pm.getLaunchIntentForPackage(chosen);
                if (music == null) music = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
                if (pm.resolveActivity(music, 0) == null) {
                    music = null;
                    for (App a : apps) if ("music".equals(a.line())) { music = Intent.makeMainActivity(a.cn); break; }
                }
                if (music == null) { toast(L.t("Aucune appli de musique")); return; }
                start(music, from);
                break;
            }
        }
    }

    private void openApp(String pkg, String name, View from) {
        Intent go = pm.getLaunchIntentForPackage(pkg);
        if (go == null) toast(name + L.t(" n'est pas installée"));
        else start(go, from);
    }

    /** Opens the bar with a command already typed, keyboard up. */
    private void type(String prefix) {
        search.requestFocus();
        search.setText(prefix);
        search.setSelection(prefix.length());
        getSystemService(InputMethodManager.class).showSoftInput(search, 0);
    }

    /** The chosen calendar (Duo Calendar does not declare itself one, so it is asked for by name), else Android's. */
    public void openCalendar(View from) {
        String app = calendarApp();
        Intent duo = app == null ? null : pm.getLaunchIntentForPackage(app);
        start(duo != null ? duo : new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon()
                .appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build()), from);
    }

    void openHub() { showHub(); }

    void showTasks() { openNotebook(Notebook.TASKS); }
}
