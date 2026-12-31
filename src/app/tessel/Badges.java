package app.tessel;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;

/** Counts each app's waiting notifications for the tiles' red badges. Needs "notification access", granted in Settings. */
public class Badges extends NotificationListenerService {
    private static final Map<String, Integer> counts = new HashMap<>();
    /** Main thread: redraw the tiles. */
    static Runnable listener;
    /** The notification panel, when it is open. */
    private static Badges instance;
    /** The notifications as last read (each post, removal or ranking change reads them again). */
    private static StatusBarNotification[] cache;

    /** The badges counted again (the apps hidden from them changed). */
    static void recount() { if (instance != null) instance.refresh(); }

    /** The app pkg came to the front: what it had waiting is seen, so its badge goes (as in Opale). */
    static void opened(android.content.Context c, String pkg) {
        c.getSharedPreferences("badges_seen", 0).edit().putLong(pkg, System.currentTimeMillis()).apply();
        if (instance != null) instance.refresh();
    }

    static boolean connected() { return instance != null; }

    /** Every notification there, ongoing ones too (a call, a timer); null without access. */
    static StatusBarNotification[] active() {
        if (instance != null && cache != null) return cache; // read once per change: each read is a call to Android with every notification
        try {
            return instance == null ? null : instance.getActiveNotifications();
        } catch (SecurityException e) {
            return null; // access just revoked
        }
    }

    /** GrapheneOS's GmsCompat: Play services' permission reminders, which Android does not let you turn off. */
    /** An app chosen in Réglages › Notifications du hub › Masquées: out of the hub, the badges and the island. */
    static boolean hidden(String pkg) {
        Badges b = instance;
        return b != null && b.getSharedPreferences("tessel", 0).getStringSet(Hub.MUTED, java.util.Set.of()).contains(pkg);
    }

    /** How many wait for the next digest (Digest), out of the list. */
    static int held() { return heldList().size(); }

    /** What waits for the next digest, newest first. */
    static java.util.List<StatusBarNotification> heldList() {
        java.util.List<StatusBarNotification> out = new java.util.ArrayList<>();
        StatusBarNotification[] active = active();
        if (active != null) for (StatusBarNotification sbn : active)
            if (!sbn.isOngoing() && (sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0
                    && !hidden(sbn.getPackageName()) && Digest.held(instance, sbn)) out.add(sbn);
        out.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        return out;
    }

    /** What waits, newest first: no ongoing (music, download) nor group summaries. */
    static java.util.List<StatusBarNotification> list() {
        java.util.List<StatusBarNotification> out = new java.util.ArrayList<>();
        StatusBarNotification[] active = active();
        if (active != null) for (StatusBarNotification sbn : active)
            if (!sbn.isOngoing() && (sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0
                    && !hidden(sbn.getPackageName()) && !Digest.held(instance, sbn)) out.add(sbn);
        out.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        return out;
    }

    /**
     * Taps a button of another app's notification, ongoing ones included (the Clock's timer), by its label:
     * the first label found wins. False when there is no such notification or button.
     */
    static boolean press(String pkg, String... labels) {
        StatusBarNotification[] active = null;
        try {
            if (instance != null) active = instance.getActiveNotifications();
        } catch (SecurityException ignored) {
        }
        if (active == null) return false;
        for (String l : labels)
            for (StatusBarNotification sbn : active) {
                if (!sbn.getPackageName().equals(pkg) || sbn.getNotification().actions == null) continue;
                for (Notification.Action a : sbn.getNotification().actions)
                    if (a.title != null && a.title.toString().equalsIgnoreCase(l)) {
                        try {
                            a.actionIntent.send();
                            return true;
                        } catch (Exception e) {
                            return false;
                        }
                    }
            }
        return false;
    }

    /** Android hides it for that long, then posts it again, as new: "plus tard". */
    static void snooze(String key, long ms) {
        if (instance != null) try { instance.snoozeNotification(key, ms); } catch (RuntimeException ignored) { } // already gone
    }

    static void dismiss(String key) {
        if (instance != null) instance.cancelNotification(key);
    }

    /** The island's banners: a notification posted (and whether Do Not Disturb lets it alert), or removed. */
    static java.util.function.BiConsumer<StatusBarNotification, Boolean> postedListener;
    static java.util.function.Consumer<String> removedListener;

    static int count(String pkg) {
        Integer n = counts.get(pkg);
        return n == null ? 0 : n;
    }

    @Override public void onListenerConnected() {
        instance = this;
        android.content.SharedPreferences p = getSharedPreferences("tessel", 0);
        if (!p.getBoolean("muted_gmscompat", false)) { // it used to be hidden in the code: now a choice, ticked once
            java.util.Set<String> m = new java.util.HashSet<>(p.getStringSet(Hub.MUTED, java.util.Set.of()));
            m.add("app.grapheneos.gmscompat");
            p.edit().putStringSet(Hub.MUTED, m).putBoolean("muted_gmscompat", true).apply();
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(Island::rescan); // a timer already running
        refresh();
    }
    @Override public void onListenerDisconnected() { instance = null; cache = null; counts.clear(); changed(); }
    /** A conversation whose last message is the user's own (a reply just sent): nothing new to tell. */
    static boolean fromMe(android.app.Notification n) {
        android.os.Parcelable[] all = n.extras.getParcelableArray(android.app.Notification.EXTRA_MESSAGES);
        if (all == null || all.length == 0) return false;
        java.util.List<android.app.Notification.MessagingStyle.Message> m =
                android.app.Notification.MessagingStyle.Message.getMessagesFromBundleArray(all);
        if (m.isEmpty()) return false;
        android.app.Notification.MessagingStyle.Message last = m.get(m.size() - 1);
        if (last.getSenderPerson() == null) return true; // MessagingStyle leaves the user's own messages without a sender
        CharSequence who = last.getSenderPerson().getName();
        if (who == null) return true;
        android.app.Person me = n.extras.getParcelable(android.app.Notification.EXTRA_MESSAGING_PERSON, android.app.Person.class);
        CharSequence self = n.extras.getCharSequence(android.app.Notification.EXTRA_SELF_DISPLAY_NAME); // WhatsApp: "Vous"
        return me != null && me.getName() != null && me.getName().toString().contentEquals(who)
                || self != null && self.toString().contentEquals(who);
    }

    /** A message of the conversation the user wrote: no sender, or the user's own name. */
    static boolean mine(android.app.Notification n, android.app.Notification.MessagingStyle.Message m) {
        CharSequence who = m.getSenderPerson() == null ? m.getSender() : m.getSenderPerson().getName();
        if (android.text.TextUtils.isEmpty(who)) return true;
        android.app.Person me = n.extras.getParcelable(android.app.Notification.EXTRA_MESSAGING_PERSON, android.app.Person.class);
        return me != null && android.text.TextUtils.equals(me.getName(), who)
                || android.text.TextUtils.equals(n.extras.getCharSequence(android.app.Notification.EXTRA_SELF_DISPLAY_NAME), who);
    }

    /**
     * Who a conversation is with: a group's name, else the last sender who isn't the user, else the title. WhatsApp
     * titles a conversation after its last sender, "Vous" once the user has answered.
     */
    static CharSequence with(android.app.Notification n) {
        CharSequence w = who(n);
        // Signal wraps names in invisible direction marks (U+2068…U+2069): out, so "Marlene" starts with its M.
        return w == null ? null : w.toString().replaceAll("[\u200e\u200f\u202a-\u202e\u2066-\u2069]", "").trim();
    }

    private static CharSequence who(android.app.Notification n) {
        CharSequence group = n.extras.getCharSequence(android.app.Notification.EXTRA_CONVERSATION_TITLE);
        if (!android.text.TextUtils.isEmpty(group)) return group;
        CharSequence title = n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
        android.os.Parcelable[] all = n.extras.getParcelableArray(android.app.Notification.EXTRA_MESSAGES);
        if (all == null) return title;
        android.app.Person me = n.extras.getParcelable(android.app.Notification.EXTRA_MESSAGING_PERSON, android.app.Person.class);
        CharSequence self = n.extras.getCharSequence(android.app.Notification.EXTRA_SELF_DISPLAY_NAME);
        java.util.List<android.app.Notification.MessagingStyle.Message> m =
                android.app.Notification.MessagingStyle.Message.getMessagesFromBundleArray(all);
        for (int i = m.size() - 1; i >= 0; i--) {
            android.app.Person p = m.get(i).getSenderPerson();
            CharSequence who = p == null ? null : p.getName();
            if (android.text.TextUtils.isEmpty(who)) continue;
            if (me != null && android.text.TextUtils.equals(me.getName(), who) || android.text.TextUtils.equals(self, who)) continue;
            return who;
        }
        return title;
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap map) {
        Health.posts++;
        Hub.posted(this, sbn);
        // A running service rewriting its line (Proton VPN's speed, every second): kept as it is now, nothing recounted
        // nor redrawn, as no badge, card or island shows it. Not a map app's guidance, nor a recording's time: the card shows those.
        Notification n = sbn.getNotification();
        if (sbn.isOngoing() && (Notification.CATEGORY_SERVICE.equals(n.category) || Notification.CATEGORY_STATUS.equals(n.category))
                && !Activities.NAV_APPS.contains(sbn.getPackageName()) && !n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
                && patch(sbn)) return;
        refresh();
        if (postedListener == null) return;
        Ranking r = new Ranking();
        // Every app gets the island; only Do Not Disturb and notifications the app hides (importance none/min) stay quiet.
        boolean alerts = map == null || !map.getRanking(sbn.getKey(), r)
                || r.matchesInterruptionFilter() && r.getImportance() > android.app.NotificationManager.IMPORTANCE_MIN;
        postedListener.accept(sbn, alerts);
    }

    /** Puts an update of a notification already known in its place; false when it is new. */
    private static boolean patch(StatusBarNotification sbn) {
        StatusBarNotification[] c = cache;
        if (c == null) return false;
        for (int i = 0; i < c.length; i++) if (c[i].getKey().equals(sbn.getKey())) { c[i] = sbn; return true; }
        return false;
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        refresh();
        if (removedListener != null) removedListener.accept(sbn.getKey());
    }
    @Override public void onNotificationRankingUpdate(RankingMap map) { refresh(); }

    private void refresh() {
        StatusBarNotification[] active;
        try {
            active = getActiveNotifications();
        } catch (SecurityException e) {
            return; // access just revoked
        }
        if (active == null) return;
        cache = active;
        RankingMap ranking = getCurrentRanking();
        Ranking r = new Ranking();
        counts.clear();
        android.content.SharedPreferences seen = getSharedPreferences("badges_seen", 0);
        java.util.Set<String> read = Hub.seen(this); // read in the hub
        for (StatusBarNotification sbn : active) {
            // Some apps (Proton Mail) keep a notification until it's read: only what came since the app was last opened counts.
            if (sbn.getPostTime() <= seen.getLong(sbn.getPackageName(), 0) || read.contains(sbn.getKey()) || Hub.going(sbn.getKey())) continue;
            // The Phone app's missed call ("…/calls/7…" in its tag): read or swiped in the hub as a call log row.
            String call = String.valueOf(sbn.getTag()).replaceAll(".*/calls/(\\d+).*", "$1");
            if (!call.equals(String.valueOf(sbn.getTag())) && Hub.callDone(this, call)) continue;
            Notification n = sbn.getNotification();
            // Only what waits for you (no music player, no download); the app's badge setting wins.
            if (sbn.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || hidden(sbn.getPackageName()) || Digest.held(this, sbn)) continue;
            if (ranking != null && ranking.getRanking(sbn.getKey(), r) && !r.canShowBadge()) continue;
            counts.merge(sbn.getPackageName(), n.number > 0 ? n.number : 1, Integer::sum);
        }
        changed();
        // The digest's hour: what waited comes in, the hub, the badges and the home's count follow.
        digestTick.removeCallbacksAndMessages(null);
        android.content.SharedPreferences p = getSharedPreferences("tessel", 0);
        if (Digest.on(p)) {
            long now = System.currentTimeMillis();
            digestTick.postDelayed(this::refresh, Digest.next(p, now) - now + 1000);
        }
    }

    private final android.os.Handler digestTick = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Changes when an app's count does: the home's tiles and list redraw only then (a progress update changes none). */
    static int countsVersion;
    private static int countsHash;

    private static void changed() {
        if (counts.hashCode() != countsHash) { countsHash = counts.hashCode(); countsVersion++; }
        if (listener != null) listener.run();
    }
}
