package app.tessel;

import android.Manifest;
import android.app.Notification;
import android.app.RemoteInput;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.CallLog;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * The hub's sources: notifications, missed calls, messages and the day, gathered, stacked and sorted into rows. See
 * HubBase.
 */
abstract class HubSources extends HubBase {
    HubSources(Context c) { super(c); }

    /** The kinds whose apps can be chosen in Tessel's settings (prefs "hub_" + kind: package names). */
    static final String[] CHOSEN = {TEXTS, MAIL, APPS};
    private static final String[] TABS = {ALL, TEXTS, CALLS, MAIL, APPS};
    String tab = ALL;

    /** The tabs docked at the bottom (prefs "hub_tabs_bottom"), or null when they sit under the title. */
    View pinned;

    static String id(Item i) { return i.key != null ? i.key + (i.part != 0 ? "#" + i.part : "") : i.kind + i.who + i.at; }

    // ---------- Choosing rows ----------

    /** The header's ✓✓ turns rows into choices: a tap ticks one; the header then marks them read or deletes them. */
    boolean selecting;
    final java.util.Set<String> picked = new java.util.HashSet<>();
    View trash, snoozeBtn, allBtn;
    TextView selHead;

    boolean selecting() { return selecting; }

    /** The header follows the choice in place: the count, select all or none, the buttons lit. */
    void picks() {
        if (!selecting || selHead == null) return;
        int n = picked.size();
        selHead.setText(n == 0 ? L.t("choisir") : String.valueOf(n));
        selHead.setContentDescription(n == 0 ? L.t("Choisir des notifications") : n + L.t(n == 1 ? " choisie" : " choisies"));
        allBtn.setContentDescription(n == shownItems.size() && n > 0 ? L.t("Tout désélectionner") : L.t("Tout choisir"));
        counted();
    }

    /** Back to the plain list (also when the hub closes). */
    void endSelect() {
        if (!selecting) return;
        Runnable back = () -> { selecting = false; picked.clear(); refresh(); };
        if (isShown()) fold(false, back); else back.run(); // the rows slide back to their plain place
    }

    private List<Item> pickedItems() {
        List<Item> out = new ArrayList<>();
        for (Item i : shownItems) if (picked.contains(id(i))) out.add(i);
        return out;
    }

    void readPicked() {
        Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
        markRead(pickedItems());
        endSelect();
    }

    /** The chosen notifications leave the hub and come back later, as new: in an hour, this evening or tomorrow morning. */
    void laterPicked() { later(pickedItems(), this::endSelect); }

    /** These notifications leave the hub and come back later, as new; then `after` (end the choice, or redraw). */
    void later(List<Item> items, Runnable after) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int hour = c.get(java.util.Calendar.HOUR_OF_DAY);
        long now = c.getTimeInMillis();
        boolean night = hour < 5; // past midnight, "tomorrow morning" is this one
        long evening = at(0, 19), morning = at(night ? 0 : 1, 8);
        boolean late = hour >= 18; // "ce soir" is gone by then: the night instead
        new Sheet(getContext()).setTitle(L.t("Plus tard"))
                .setActions(new String[]{L.t("Dans 1 h"), late ? L.t("Demain soir") : L.t("Ce soir"), night ? L.t("Ce matin") : L.t("Demain matin")},
                        new String[]{"clock", "moon", "sun"},
                        new String[]{L.t("Dans une heure"), late ? L.t("Demain à 19 h") : L.t("Ce soir à 19 h"), night ? L.t("Aujourd'hui à 8 h") : L.t("Demain à 8 h")},
                        -1, -1, (d, k) -> {
                    long when = k == 0 ? now + 3_600_000L : k == 1 ? (late ? evening + 86_400_000L : evening) : morning;
                    Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
                    java.util.Set<String> done = new java.util.HashSet<>();
                    android.content.SharedPreferences back = getContext().getSharedPreferences(LATER, 0);
                    android.content.SharedPreferences.Editor ed = back.edit();
                    for (String old : back.getAll().keySet()) if (back.getLong(old, 0) < now - 86_400_000L) ed.remove(old); // came back long ago
                    for (Item i : items) {
                        // calls come from the call log, timers and events are the day's: only real notifications sleep
                        if (i.key == null || i.key.startsWith(CALL) || pinned(i) || !done.add(i.key)) continue;
                        gone.put(i.key, android.os.SystemClock.uptimeMillis());
                        Badges.snooze(i.key, when - now);
                        ed.putLong(i.key, when);
                    }
                    ed.apply();
                    Badges.recount();
                    after.run();
                    d.dismiss();
                }).show();
    }

    /** The chosen notifications and missed calls go, as a swipe would take them; events, timers and alarms stay. */
    void deletePicked() {
        Ui.buzz(this, android.view.HapticFeedbackConstants.CONFIRM);
        for (Item i : pickedItems()) {
            if (i.key == null || pinned(i) || pending.containsKey(i.key)) continue;
            Runnable go = () -> { // as a swipe: each row waits on "Rétablir" before it really goes
                pending.remove(i.key);
                undoUntil.remove(i.key);
                if (i.key.startsWith(CALL)) hideCall(i.key.substring(CALL.length()));
                else cancel(i.key);
                refresh();
            };
            pending.put(i.key, go);
            undoUntil.put(i.key, android.os.SystemClock.uptimeMillis() + UNDO_MS);
            later.postDelayed(go, UNDO_MS);
        }
        Badges.recount(); // gone from the home at once
        endSelect();
    }

    // ---------- Stacks ----------

    /** The stacks opened in place, by their key: they stay open while the hub lives. */
    static final java.util.Set<String> openStacks = new java.util.HashSet<>();

    static boolean person(Item i) { return i.kind.equals(TEXTS) || i.kind.equals(MAIL) || i.kind.equals(CALLS); }

    /** What stacks a row with others: the person for messages, mails and calls, else the app; null when it stays alone. */
    String stackKey(Item i) {
        if (i.key == null || AGENDA.equals(i.kind) || pinned(i)) return null; // timers, alarms and events keep their own rows
        if (person(i)) return i.who == null ? null : i.kind + "|" + i.who;
        return i.pkg == null ? null : "app|" + i.pkg;
    }

    /** A stack shown closed: its newest row standing for every one. */
    boolean stacked(Item i) { return i.group != null && !openStacks.contains(stackKey(i)); }

    /** "3 notifications", "2 appels". */
    static String countLine(Item i) {
        int n = i.group == null ? 1 : i.group.size();
        return n + L.t(i.kind.equals(CALLS) ? " appels" : i.kind.equals(TEXTS) ? " messages" : " notifications");
    }

    boolean allPicked(List<Item> all) {
        for (Item m : all) if (!picked.contains(id(m))) return false;
        return true;
    }

    /** Above an open stack: who or which app, how many, and ⌃ to close it again. */
    void stackHead(Item h) {
        LinearLayout line = new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(px(4), px(10), 0, 0);
        TextView t = text((person(h) ? h.who : h.source) + " · " + countLine(h), 14, Tile.dim);
        t.setTypeface(Ui.face(500)); // as the settings' section names
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Today.Icon up = new Today.Icon(getContext(), "up", false);
        up.tint = Tile.dim;
        up.setPadding(px(14), px(14), px(14), px(14));
        up.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(up, new LinearLayout.LayoutParams(px(48), px(48)));
        line.setOnClickListener(v -> {
            fold(true, () -> { openStacks.remove(stackKey(h)); refresh(); });
        });
        line.setContentDescription(L.t("Réduire la pile, ") + t.getText());
        box.addView(line);
    }

    /** Every shown row chosen, or none when all already were. */
    void pickAll() {
        boolean all = picked.size() == shownItems.size();
        Ui.buzz(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
        picked.clear();
        if (!all) for (Item i : shownItems) picked.add(id(i));
        fold(false, this::refresh);
    }

    /** Tous · Messages · Appels · Mails · Apps: a segmented capsule, the open one lit in the accent. */
    View tabs(java.util.Set<String> lit) {
        // Icons, as the user's rule wants (their words stay for TalkBack): all, messages, missed calls, mail, apps.
        View t = Tabs.segmented(getContext(), TABS, new String[]{"hub", "message", "phone-missed", "mail", "bell"}, tab, lit, n -> {
            if (n.equals(tab)) return;
            Ui.buzz(this, android.view.HapticFeedbackConstants.SEGMENT_TICK); // as the settings' choices
            fold(false, () -> { tab = n; refresh(); });
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(8);
        t.setLayoutParams(lp);
        return t;
    }

    // ---------- Sources ----------

    /** Today's events and the last calls, read off the main thread; the hub redraws when they change. */
    List<Item> logged = new ArrayList<>(), loggedHints = new ArrayList<>();
    private String loggedSig = "";

    void load() {
        Home.io.execute(() -> {
            List<Item> out = new ArrayList<>(), hints = new ArrayList<>();
            events(out);
            calls(out, hints);
            StringBuilder sig = new StringBuilder();
            for (Item i : out) sig.append(i.kind).append(i.who).append(i.at).append(i.unread).append('|');
            for (Item i : hints) sig.append(i.who).append('|');
            post(() -> {
                logged = out;
                loggedHints = hints;
                if (sig.toString().equals(loggedSig)) return;
                loggedSig = sig.toString();
                refresh();
            });
        });
    }

    void events(List<Item> out) {
        if (!home.granted(Manifest.permission.READ_CALENDAR)) return;
        Calendar from = Calendar.getInstance();
        from.set(Calendar.HOUR_OF_DAY, 0);
        from.set(Calendar.MINUTE, 0);
        Calendar to = (Calendar) from.clone();
        to.add(Calendar.DAY_OF_MONTH, 1);
        try (Cursor c = Today.instances(getContext().getContentResolver(), new String[]{
                CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.END}, from.getTimeInMillis(), to.getTimeInMillis())) {
            while (c != null && c.moveToNext()) {
                if (c.getInt(2) == 0 && c.getLong(4) <= System.currentTimeMillis()) continue; // over: it goes
                Item i = new Item();
                i.kind = AGENDA;
                i.who = c.getString(0);
                i.at = c.getLong(1);
                i.preview = c.getInt(2) == 1 ? L.t("Toute la journée") : L.t("Aujourd'hui à ") + time(i.at);
                i.source = L.t("Agenda");
                Uri event = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(3));
                i.open = v -> { // in the chosen calendar: on this event where it can show one, else just opened
                    String app = home.calendarApp();
                    Intent show = new Intent(Intent.ACTION_VIEW, event).setPackage(app);
                    if (getContext().getPackageManager().resolveActivity(show, 0) != null) home.start(show, v);
                    else home.openCalendar(v);
                };
                out.add(i);
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** A swiped-away missed call leaves the hub only: the Phone app keeps it in its history. */
    static final String CALL = "call:";
    /** Missed calls swiped out of the hub (call log ids): the home's count leaves them out too. */
    static final String HIDDEN_CALLS = "hub_hidden_calls";

    private void calls(List<Item> out, List<Item> hints) {
        if (!home.granted(Manifest.permission.READ_CALL_LOG)) {
            hints.add(hint(CALLS, L.t("Autoriser les appels"), L.t("pour voir l'historique"), v -> home.askPermissions()));
            return;
        }
        try (Cursor c = getContext().getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{
                CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.NEW, CallLog.Calls.DURATION, CallLog.Calls._ID, CallLog.Calls.CACHED_PHOTO_URI},
                CallLog.Calls.TYPE + " IN (" + CallLog.Calls.MISSED_TYPE + "," + CallLog.Calls.REJECTED_TYPE + ")", null,
                CallLog.Calls.DATE + " DESC")) { // missed calls only: the rest is the Phone app's history
            java.util.Set<String> hidden = getContext().getSharedPreferences("tessel", 0)
                    .getStringSet(HIDDEN_CALLS, java.util.Collections.emptySet());
            for (int n = 0; c != null && n < 10 && c.moveToNext(); ) {
                if (hidden.contains(c.getString(6))) continue;
                n++;
                Item i = new Item();
                i.key = CALL + c.getString(6);
                String name = c.getString(0), number = c.getString(1);
                int type = c.getInt(2);
                i.kind = CALLS;
                i.who = !TextUtils.isEmpty(name) ? name : TextUtils.isEmpty(number) ? L.t("Numéro masqué") : number;
                long secs = c.getLong(5);
                String length = secs > 0 ? " · " + DateUtils.formatElapsedTime(secs) : "";
                boolean missed = type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE;
                i.preview = missed ? L.t("Appel manqué") : type == CallLog.Calls.VOICEMAIL_TYPE ? L.t("Messagerie vocale") + length
                        : type == CallLog.Calls.OUTGOING_TYPE ? L.t("Appel sortant") + length : L.t("Appel entrant") + length;
                i.badge = missed ? "phone-missed" : type == CallLog.Calls.VOICEMAIL_TYPE ? "voicemail"
                        : type == CallLog.Calls.OUTGOING_TYPE ? "phone-out" : "phone-in";
                i.source = L.t("Téléphone");
                i.at = c.getLong(3);
                String photo = c.getString(7); // the contact's picture, readable with the contacts permission
                if (!TextUtils.isEmpty(photo) && home.granted(Manifest.permission.READ_CONTACTS))
                    i.photo = android.graphics.drawable.Icon.createWithContentUri(photo);
                if (i.photo == null) i.photo = contactPhoto(getContext(), !TextUtils.isEmpty(number) ? number : name);
                i.unread = (missed || type == CallLog.Calls.VOICEMAIL_TYPE) && c.getInt(4) == 1;
                if (!TextUtils.isEmpty(number))
                    i.open = v -> home.start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), v);
                out.add(i);
            }
        } catch (RuntimeException ignored) {
        }
    }

    void notifications(List<Item> out, List<Item> hints) {
        if (!Badges.connected()) {
            hints.add(hint(TEXTS, L.t("Autoriser les notifications"), L.t("pour tout voir ici"), v -> home.openNotificationAccess()));
            return;
        }
        // Apps chosen in the settings go to their tab; the others, Tessel sorts by what each notification says it is.
        android.content.SharedPreferences prefs = getContext().getSharedPreferences("tessel", 0);
        int held = Badges.held();
        if (held > 0 && !"none".equals(prefs.getString(Digest.SHOW, "peek"))) { // drawn apart, at the end (Hub.digestPlate)
            long next = Digest.next(prefs, System.currentTimeMillis());
            Item d = hint(DIGEST, String.valueOf(held), (android.text.format.DateUtils.isToday(next) ? "" : L.t("demain "))
                    + new java.text.SimpleDateFormat("H", L.locale()).format(new java.util.Date(next)) + " h", null);
            hints.add(d);
        }
        dropCallNotifications(prefs.getStringSet(HIDDEN_CALLS, java.util.Set.of())); // swiped before the Phone app posted
        for (StatusBarNotification sbn : Badges.list()) {
            if (gone(sbn.getKey())) continue; // dismissed, Android not done dropping it yet
            Notification n = sbn.getNotification();
            boolean call = Notification.CATEGORY_MISSED_CALL.equals(n.category) || Notification.CATEGORY_CALL.equals(n.category)
                    || n.extras.getInt("android.callType", 0) != 0
                    || String.valueOf(n.getChannelId()).contains("missed_call"); // AOSP Phone (GrapheneOS) sets no category
            if (call) continue; // the hub has them from the call log (dropCallNotifications clears the swiped ones)
            String template = n.extras.getString(Notification.EXTRA_TEMPLATE, "");
            Item i = new Item();
            String app = home.appLabel(sbn.getPackageName());
            // An app no tab chose still shows (only Masquées hides): sorted by what it says it is, into Apps when
            // that tab has its own chosen apps.
            i.kind = kindOf(prefs, sbn);
            CharSequence who = Badges.with(n), what = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            i.who = who == null ? app : who.toString();
            i.preview = what == null ? "" : what.toString();
            i.source = app;
            i.pkg = sbn.getPackageName();
            i.at = sbn.getPostTime();
            i.unread = !Badges.fromMe(n); // answered: the last word is yours
            if (n.number > 1) i.many = n.number; // Signal, WhatsApp: one row per conversation, the count the app gives
            if (!i.unread && !i.preview.isEmpty()) i.preview = L.t("Toi : ") + i.preview;
            i.key = sbn.getKey();
            i.photo = n.getLargeIcon(); // Signal and WhatsApp: the contact's or the group's picture
            if (i.photo == null && i.kind.equals(TEXTS)) i.photo = notificationPhoto(getContext(), n, i.who); // an SMS app that sends none
            if (n.actions != null) for (Notification.Action a : n.actions)
                if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) { i.reply = a; break; }
            if (n.contentIntent != null) i.open = v -> {
                try {
                    n.contentIntent.send(getContext(), 0, null, null, null, null, android.app.ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
                    home.opened();
                } catch (android.app.PendingIntent.CanceledException e) {
                    home.toast(L.t("Notification expirée"));
                }
            };
            out.add(i);
            // Signal, WhatsApp: one notification holds the whole conversation, each message a row, so they stack as the person's.
            android.os.Parcelable[] msgs = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            List<Notification.MessagingStyle.Message> ms = msgs == null ? List.of() : Notification.MessagingStyle.Message.getMessagesFromBundleArray(msgs);
            if (ms.size() < 2) continue;
            i.many = 1;
            boolean group = n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
            for (int k = ms.size() - 1; k >= 0; k--) {
                Notification.MessagingStyle.Message m = ms.get(k);
                boolean mine = Badges.mine(n, m);
                CharSequence by = m.getSenderPerson() == null ? m.getSender() : m.getSenderPerson().getName();
                String said = (mine ? L.t("Toi : ") : group && by != null ? by + " : " : "") + (m.getText() == null ? "" : m.getText());
                Item e = k == ms.size() - 1 ? i : new Item(); // the newest is the notification's own row
                if (e != i) {
                    e.kind = i.kind; e.who = i.who; e.source = i.source; e.pkg = i.pkg; e.key = i.key; e.reply = i.reply; e.open = i.open; e.photo = i.photo;
                    e.at = m.getTimestamp();
                    e.part = e.at;
                    e.unread = i.unread && !mine;
                    out.add(e);
                }
                e.preview = said;
                // A group: each message with its author's picture, when the app gives one; else the group's.
                if (group && !mine && by != null) { // each message with its author: their picture, else their initials on their colour
                    e.by = by.toString();
                    e.face = personPhoto(getContext(), m.getSenderPerson(), e.by);
                }
            }
        }
        timers(out);
        alarm(out);
    }

    /** Something unread in it: the row, or any row of its stack. */
    static boolean unreadIn(Item i) {
        if (i.group == null) return i.unread;
        for (Item m : i.group) if (m.unread) return true;
        return false;
    }

    static boolean pinned(Item i) { return "timer".equals(i.badge) || "alarm".equals(i.badge); }

    /** The next alarm set in any clock app (Android's own record of it); a tap opens it in that app. */
    private void alarm(List<Item> out) {
        android.app.AlarmManager.AlarmClockInfo next = getContext().getSystemService(android.app.AlarmManager.class).getNextAlarmClock();
        if (next == null) return;
        long at = next.getTriggerTime();
        if (tab.equals(ALL) && !selecting && home.alarmInToday(at)) return; // the card above already shows it
        Item i = new Item();
        i.kind = APPS;
        i.badge = "alarm";
        i.who = L.t("Alarme");
        String hm = new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(at));
        i.preview = DateUtils.isToday(at) ? L.t("Sonne à ") + hm // a capital, as the other rows' text
                : DateUtils.isToday(at - DateUtils.DAY_IN_MILLIS) ? L.t("Sonne demain à ") + hm
                : L.t("Sonne ") + new SimpleDateFormat("EEEE", L.locale()).format(new Date(at)) + L.t(" à ") + hm;
        i.source = L.t("Horloge");
        i.at = at; // the row's time is when it rings
        android.app.PendingIntent show = next.getShowIntent();
        if (show != null) i.open = v -> {
            try {
                show.send(getContext(), 0, null, null, null, null, android.app.ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
                home.opened();
            } catch (android.app.PendingIntent.CanceledException e) {
                home.toast(L.t("Alarme introuvable"));
            }
        };
        out.add(i);
    }

    /** Running timers (ongoing, so not in Badges.list): one row each, with when it rings; a tap opens the Clock. */
    private void timers(List<Item> out) {
        if (tab.equals(ALL) && !selecting && home.timerInToday()) return; // the card above already shows it
        StatusBarNotification[] active = Badges.active();
        if (active != null) for (StatusBarNotification sbn : active) {
            Notification n = sbn.getNotification();
            long end = Island.countdownEnd(getContext(), sbn);
            if (end == 0) continue;
            Item i = new Item();
            i.kind = APPS;
            i.badge = "timer";
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            i.who = TextUtils.isEmpty(title) ? L.t("Minuteur") : title.toString();
            i.preview = end > 0 ? L.t("Sonne à ") + android.text.format.DateFormat.format(Ui.hm(), end)
                    : L.t("En pause · ") + Island.clock(-end + 999) + L.t(" restantes");
            i.source = home.appLabel(sbn.getPackageName());
            i.pkg = sbn.getPackageName();
            i.at = sbn.getPostTime();
            if (n.contentIntent != null) i.open = v -> {
                try {
                    n.contentIntent.send(getContext(), 0, null, null, null, null, android.app.ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
                    home.opened();
                } catch (android.app.PendingIntent.CanceledException e) {
                    home.toast(L.t("Notification expirée"));
                }
            };
            out.add(i);
        }
    }

    /** The tab a notification goes to: the one chosen for its app in the settings, else by what it says it is. */
    static String kindOf(android.content.SharedPreferences prefs, StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        for (String kind : CHOSEN) {
            java.util.Set<String> apps = prefs.getStringSet("hub_" + kind, java.util.Set.of());
            if (apps.contains(pkg)) return kind;
        }
        Notification n = sbn.getNotification();
        String template = n.extras.getString(Notification.EXTRA_TEMPLATE, "");
        String kind = Notification.CATEGORY_EMAIL.equals(n.category) || pkg.contains("mail") ? MAIL
                : Notification.CATEGORY_MESSAGE.equals(n.category) || template.endsWith("MessagingStyle") ? TEXTS : APPS;
        // An app no tab chose still shows: into Apps when that tab has its own chosen apps.
        return prefs.getStringSet("hub_" + kind, java.util.Set.of()).isEmpty() ? kind : APPS;
    }

    private Item hint(String kind, String who, String preview, View.OnClickListener open) {
        Item i = new Item();
        i.kind = kind;
        i.who = who;
        i.preview = preview;
        i.open = open;
        return i;
    }

    /** Sends the typed reply through the app's own reply action, as its notification would. */
    void send(Notification.Action a, String text) {
        Intent fill = new Intent();
        Bundle results = new Bundle();
        for (RemoteInput r : a.getRemoteInputs()) results.putCharSequence(r.getResultKey(), text);
        RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, results);
        try {
            a.actionIntent.send(getContext(), 0, fill);
            home.toast(L.t("Envoyé"));
            home.opened();
        } catch (android.app.PendingIntent.CanceledException e) {
            home.toast(L.t("Notification expirée"));
        }
    }

    // ---------- Views ----------

    /**
     * When it came, as one says it: "à l'instant", "il y a 12 min", then the hour today, "hier", the day this week,
     * else the date. An hour alone ("04:15") on yesterday's notification would read as today's.
     */
    static String time(long at) {
        long ago = System.currentTimeMillis() - at;
        if (ago >= 0 && ago < 60_000) return L.t("à l'instant");
        if (ago >= 0 && ago < 3_600_000) return String.format(L.locale(), L.t("il y a %d min"), ago / 60_000);
        if (DateUtils.isToday(at)) return new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(at));
        if (DateUtils.isToday(at + 86_400_000L)) return L.t("hier");
        if (ago >= 0 && ago < 6 * 86_400_000L) return new SimpleDateFormat("EEEE", L.locale()).format(new Date(at));
        return new SimpleDateFormat("d MMM", L.locale()).format(new Date(at)).replace(".", "");
    }

    /** Notifications put off with "Plus tard": key → when they come back. */
    static final String LATER = "hub_later";

    /** Back from "Plus tard" at the time chosen: it comes as new, unread, and the digest does not hold it again. */
    static boolean cameBack(Context c, String key) {
        long when = c.getSharedPreferences(LATER, 0).getLong(key, 0);
        return when > 0 && System.currentTimeMillis() >= when - 60_000;
    }

    static boolean gone(String key) {
        Long at = gone.get(key);
        if (at == null) return false;
        if (android.os.SystemClock.uptimeMillis() - at < 15000) return true;
        gone.remove(key);
        return false;
    }

    static void cancel(String key) {
        gone.put(key, android.os.SystemClock.uptimeMillis());
        Badges.dismiss(key);
    }

    /** The Phone app's notifications for calls swiped out of the hub go too (its badge on the home), its group once empty. */
    static void dropCallNotifications(java.util.Set<String> ids) {
        StatusBarNotification[] all = Badges.active();
        if (all != null) {
            String summary = null;
            int left = 0;
            for (StatusBarNotification sbn : all) {
                if (!String.valueOf(sbn.getNotification().getChannelId()).contains("missed_call")) continue;
                String tag = String.valueOf(sbn.getTag());
                if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) summary = sbn.getKey();
                else if (ids.contains(tag.replaceAll(".*/calls/(\\d+).*", "$1"))) Badges.dismiss(sbn.getKey());
                else left++;
            }
            if (summary != null && left == 0) Badges.dismiss(summary);
        }
    }

    /** Pictures already looked up, forgotten whenever the contacts change. */
    private static final java.util.Map<String, android.graphics.drawable.Icon> PHOTOS = new java.util.HashMap<>();
    private static boolean watching;

    /** The contacts' picture for a name or a number, or null without one or without the contacts permission. */
    static android.graphics.drawable.Icon contactPhoto(Context c, String who) {
        if (TextUtils.isEmpty(who) || c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
        synchronized (PHOTOS) {
            if (!watching) {
                watching = true;
                c.getApplicationContext().getContentResolver().registerContentObserver(android.provider.ContactsContract.Contacts.CONTENT_URI, true,
                        new android.database.ContentObserver(null) {
                            @Override public void onChange(boolean self) { synchronized (PHOTOS) { PHOTOS.clear(); } }
                        });
            }
            if (PHOTOS.containsKey(who)) return PHOTOS.get(who);
        }
        if (who.startsWith("content://")) { // the app's link to the contact: the very person, not a namesake
            android.graphics.drawable.Icon out = null;
            try (Cursor k = c.getContentResolver().query(Uri.parse(who), new String[]{android.provider.ContactsContract.Contacts.PHOTO_THUMBNAIL_URI}, null, null, null)) {
                if (k != null && k.moveToFirst() && k.getString(0) != null) out = android.graphics.drawable.Icon.createWithContentUri(k.getString(0));
            } catch (RuntimeException ignored) {
            }
            synchronized (PHOTOS) { PHOTOS.put(who, out); }
            return out;
        }
        boolean number = who.replaceAll("[\\s+().-]", "").matches("\\d{3,}");
        android.graphics.drawable.Icon out = null;
        try (Cursor k = number
                ? c.getContentResolver().query(Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(who)),
                        new String[]{android.provider.ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI}, null, null, null)
                : c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.Contacts.PHOTO_THUMBNAIL_URI},
                        android.provider.ContactsContract.Contacts.DISPLAY_NAME + " = ?", new String[]{who}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) out = android.graphics.drawable.Icon.createWithContentUri(k.getString(0));
        } catch (RuntimeException ignored) {
        }
        synchronized (PHOTOS) { PHOTOS.put(who, out); }
        return out;
    }

    /** A message's author: the picture the app gives, else the contact the app points to (its number or link), else by name. */
    static android.graphics.drawable.Icon personPhoto(Context c, android.app.Person p, String name) {
        if (p != null && p.getIcon() != null) return p.getIcon();
        String uri = p == null ? null : p.getUri();
        android.graphics.drawable.Icon out = null;
        if (uri != null && uri.startsWith("tel:")) out = contactPhoto(c, Uri.decode(uri.substring(4)));
        else if (uri != null && uri.startsWith("content://")) out = contactPhoto(c, uri);
        return out != null ? out : contactPhoto(c, name);
    }

    /** A conversation's picture when its app sends none: the first person it names, then by name. */
    static android.graphics.drawable.Icon notificationPhoto(Context c, Notification n, String name) {
        java.util.ArrayList<android.app.Person> ps = n.extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, android.app.Person.class);
        return personPhoto(c, ps == null || ps.isEmpty() ? null : ps.get(0), name);
    }

    /** The button of the mode in use: accent fill. */
    static void lit(View box) {
        Today.Icon b = (Today.Icon) ((LinearLayout) box).getChildAt(0);
        ((GradientDrawable) b.getBackground()).setColor(Tile.ACCENT);
        b.tint = Tile.onAccent;
        b.invalidate();
        if (((LinearLayout) box).getChildCount() > 1) ((TextView) ((LinearLayout) box).getChildAt(1)).setTextColor(Tile.accentInk);
    }
}
