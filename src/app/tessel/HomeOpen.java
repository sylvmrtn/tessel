package app.tessel;

import android.app.ActivityOptions;
import android.app.Notification;
import android.service.notification.StatusBarNotification;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The home screen opening things: apps, contacts, calls, maps, and the apps, tasks and notes it keeps. See HomeBase.
 */
public abstract class HomeOpen extends HomeNotebook {
    private final Map<String, App> byCn = new HashMap<>();

    /** One background thread for the content queries (call log, calendar, contacts): the main thread only draws. */
    static final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();

    // ---------- Apps, tasks and notes ----------

    void read(String key, List<String> into) {
        into.clear();
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) into.add(a.getString(i));
        } catch (org.json.JSONException ignored) {
        }
    }

    void write(String key, List<String> from) {
        prefs.edit().putString(key, new org.json.JSONArray(from).toString()).apply();
        redraw();
    }

    /** A name of one's own for an app, in the drawer and the search; empty or "D'origine" gives back its own. */
    void renameApp(App a) {
        String key = "app_name_" + a.cn.flattenToString();
        Runnable reload = () -> { loadApps(); filter(); };
        Sheet.ask(this, L.t("Renommer"), L.t("Nom de l'appli"), a.label, 30, L.t("OK"), v -> {
            if (v.isEmpty()) prefs.edit().remove(key).apply(); else prefs.edit().putString(key, v).apply();
            reload.run();
        }, L.t("D'origine"), () -> { prefs.edit().remove(key).apply(); reload.run(); });
    }

    /** The drawer again, its icons redrawn: after the icon style changes. */
    void reloadApps() { loadApps(); filter(); }

    java.util.concurrent.Future<List<App>> ahead;

    /** The launchable apps, named and sorted; safe off the main thread. */
    List<App> queryApps() {
        List<App> found = new ArrayList<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            ComponentName cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
            String own = prefs.getString("app_name_" + cn.flattenToString(), null); // renamed from its long-press menu
            found.add(new App(own != null ? own : AppIcon.SANDBOX.equals(cn.getPackageName()) ? L.t("Play Store (bac à sable)") : r.loadLabel(pm).toString(), cn));
        }
        Collator col = Collator.getInstance();
        found.sort((a, b) -> col.compare(a.label, b.label));
        return found;
    }

    /** The icon style that applies: a supporter's square or accent icons go back to iOS without Tessel+. */
    static String iconStyle(android.content.SharedPreferences p) {
        String s = p.getString("icon_style", "ios");
        return !Plus.has(p) && (s.equals("square") || s.equals("accent")) ? "ios" : s;
    }

    void loadApps() {
        AppIcon.style = iconStyle(prefs);
        List<App> found = null;
        if (ahead != null) {
            try { found = ahead.get(); } catch (Exception e) { found = null; } // read again below
            ahead = null;
        }
        if (found == null) found = queryApps();
        apps.clear();
        byCn.clear();
        apps.addAll(found);
        for (App a : found) byCn.put(a.cn.flattenToString(), a);
        dialer = getSystemService(TelecomManager.class).getDefaultDialerPackage();
        sms = Telephony.Sms.getDefaultSmsPackage(this);
        List<App> all = new ArrayList<>(apps);
        io.execute(() -> { // the icons decode off the main thread, before the drawer needs them
            for (App x : all) x.icon();
            this.main.post(() -> { if (adapter != null) adapter.notifyDataSetChanged(); });
        });
    }

    // ---------- Opening things ----------

    public void start(Intent i, View from) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            // From the view touched; with none (a choice in a dialog, a command), from the middle of the screen: always the reveal.
            View src = from != null ? from : root;
            Bundle anim = from != null ? ActivityOptions.makeClipRevealAnimation(from, 0, 0, from.getWidth(), from.getHeight()).toBundle()
                    : ActivityOptions.makeClipRevealAnimation(src, src.getWidth() / 2 - 1, src.getHeight() / 2 - 1, 2, 2).toBundle();
            startActivity(i, anim);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, L.t("Aucune appli compatible"), Toast.LENGTH_SHORT).show();
        }
    }

    void open(Object row, View from) {
        if (row instanceof String) return; // a letter header
        String q = search.getText().toString().trim();
        if (row instanceof Cmd && ((Cmd) row).arg != null) q = ((Cmd) row).arg;
        if (row instanceof App) { used("a:" + ((App) row).cn.flattenToString(), null, null); start(Intent.makeMainActivity(((App) row).cn), from); }
        else {
            Cmd c = (Cmd) row;
            switch (c.kind) {
                case Tile.WEB:
                    if (c.uri != null) { start(new Intent(Intent.ACTION_VIEW, c.uri), from); break; } // a website
                    Intent web = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q);
                    if (pm.resolveActivity(web, 0) == null)
                        web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(q)));
                    start(web, from);
                    break;
                case Tile.ASK:
                    Ask.show((Home) this, q); search.setText(""); return;
                case Tile.CONTACT: used("c:" + c.uri, c.text, c.arg); start(new Intent(Intent.ACTION_VIEW, c.uri), from); break;
                case Tile.EVENT: start(new Intent(Intent.ACTION_VIEW, c.uri), from); break;
                case Cmd.NOTIF: // the notification's own tap, as in the hub
                    for (StatusBarNotification s : Badges.list())
                        if (s.getKey().equals(c.arg) && s.getNotification().contentIntent != null)
                            try {
                                s.getNotification().contentIntent.send(this, 0, null, null, null, null, ActivityOptions.makeBasic()
                                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
                            } catch (android.app.PendingIntent.CanceledException e) {
                                toast(L.t("Notification expirée"));
                            }
                    hideList();
                    return;
                case Tile.SETTING:
                    if (c.arg.startsWith("tessel:")) { Setup.tab = c.arg.substring(7); hideList(); openSetup(true); return; }
                    start(new Intent(c.arg), from);
                    break;
                case Tile.CALC:
                    getSystemService(android.content.ClipboardManager.class)
                            .setPrimaryClip(android.content.ClipData.newPlainText("Tessel", c.text));
                    toast(c.text + L.t(" copié"));
                    hideList();
                    return;
                case Cmd.NEW_TASK: {
                    Notebook.Entry e = Notebook.Entry.of(Notebook.Entry.make(q, "", ""));
                    When.Parsed w = When.parse(q, System.currentTimeMillis());
                    if (w != null) { // "-garage demain 9h", "-pain :18h": the task, for its day, and the Clock's alarm to remind it
                        e.title = w.title;
                        e.due = w.due;
                        e.rem = w.rem;
                        if (w.rem > 0) remind(w.rem, w.title);
                    }
                    add("tasks", tasks, e.json(), L.t("Tâche ajoutée"));
                    return;
                }
                case Cmd.NEW_NOTE: add("notes", notes, Notebook.Entry.make(q, "", "perso"), L.t("Note enregistrée")); return;
                case Cmd.TASK: tick(c.arg); toast(L.t("Fait, ") + c.text); hideList(); return;
                case Cmd.NOTE: hideList(); openNotebook(Notebook.NOTES); return;
                case Cmd.SMS: openChat(c.text, c.uri.getSchemeSpecificPart(), q); return;
                case Cmd.CALL:
                    start(new Intent(Intent.ACTION_DIAL, c.uri), from);
                    break;
                case Cmd.TIMER:
                    start(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, Integer.parseInt(q))
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true), null);
                    toast(L.t("Minuteur, ") + Calc.duration(Integer.parseInt(q)));
                    stay(Journal.add(this, Journal.TIMER, Calc.duration(Integer.parseInt(q)), null,
                            String.valueOf(System.currentTimeMillis() + Integer.parseInt(q) * 1000L)));
                    return;
                case Cmd.ALARM: {
                    String[] a = q.split(":", 3);
                    int hh = Integer.parseInt(a[0]), mm = Integer.parseInt(a[1]);
                    setAlarm(hh, mm, a[2], alarmDays);
                    String when = String.format(Locale.ROOT, "%02d:%02d", hh, mm);
                    toast(L.t("Alarme, ") + when);
                    long at = Journal.add(this, Journal.ALARM, when, a[2], String.valueOf(nextAlarm(hh, mm)));
                    Journal.set(this, at, "days", alarmDays);
                    alarmDays = 0;
                    stay(at);
                    return;
                }
                case Cmd.HELP:
                    if (q.isEmpty() || "∅".equals(q)) return; // a hint, nothing to do
                    search.setText(q);
                    search.setSelection(q.length());
                    search.requestFocus();
                    getSystemService(InputMethodManager.class).showSoftInput(search, 0);
                    return;
            }
        }
        // A search ends once its app opens (after the app covers us, so the list does not flash away); the drawer stays.
        if (fromBar) main.postDelayed(this::hideList, 400);
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** Saves a new task or note and makes sure its tile is on the home screen to show it. */
    void add(String key, List<String> into, String text, String said) {
        into.add(0, text);
        write(key, into);
        long at = journal(key.equals("notes"), text);
        if (key.equals("notes")) stay(at);
        else { Journal.openTasks(); search.setText(""); filter(); }
        done(said, () -> { dropEntry(key.equals("notes"), text); filter(); }); // seen done, and undone in a tap

    }

    /** After an action, the bar stays: empty, with the day's cards and the new one open (as Minimal's Commands). */
    private void stay(long at) {
        Journal.openOnly(at);
        search.setText("");
        filter();
    }

    /** Tessel's sheet, in place of Android's grey dialogs. */
    Sheet dialog() { return new Sheet(this); }
}
