package app.tessel;

import android.app.Notification;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import app.tessel.Hub.Host;

/**
 * The hub, in layers (HubBase, HubSources, HubCards, HubRows, then Hub), each extending the one before. This one
 * holds what they share (the rows' items, the tabs, the sizes) and, at the end, the methods they call that are written in a
 * layer above.
 */
abstract class HubBase extends ScrollView {
    HubBase(Context c) { super(c); }

    static final String ALL = "Tous", TEXTS = "Messages", CALLS = "Appels", MAIL = "Mails", APPS = "Apps", AGENDA = "Agenda", DIGEST = "digest"; // not a tab: the held notifications

    /** One line of the hub. */
    static final class Item {
        String kind, who, preview, source, pkg;
        /** The person's picture the app gives (Signal, WhatsApp): shown in place of the initials. */
        android.graphics.drawable.Icon photo;
        /** In a group: who wrote this message and their picture (null: their initials); the closed pile keeps the group's. */
        String by;
        android.graphics.drawable.Icon face;
        /** An earlier message of a conversation's notification (its time): a row of its own, read and dismissed with it. */
        long part;
        /** The small badge on a person's avatar, when the kind's own icon isn't enough (a missed call, a voicemail). */
        String badge;
        long at;
        boolean unread;
        /** How many unread it stands for: a conversation's notification carries several messages (its number). */
        int many = 1;
        View.OnClickListener open;
        Notification.Action reply;
        /** A notification's key, or CALL + a missed call's id: dismissed with a sideways swipe. */
        String key;
        /** On a stack's newest row: every row of the stack, newest first, itself included; null when alone. */
        List<Item> group;
    }

    Host home; // these three are set once, by Hub's constructor
    LinearLayout box;
    float dp;
    View top;

    int px(float v) { return Math.round(v * dp); }

    final List<Item> shownItems = new ArrayList<>();

    /** Read in the hub: notification keys, and CALL + id for missed calls. The badges and the home count follow it. */
    /** The hub is on screen: what comes in shows in it, so the island needs no banner over its title. */
    static volatile boolean open;

    /** Today (0) or tomorrow (1) at that hour, in ms. */
    static long at(int day, int hour) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_YEAR, day);
        c.set(java.util.Calendar.HOUR_OF_DAY, hour);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Dismissed notifications wait a few seconds on an "Ignorée · Rétablir" line before they really go. */
    static final java.util.Map<String, Runnable> pending = new java.util.HashMap<>();
    /** How long "Rétablir" stays, and when each pending row really goes (uptime ms), for its red bar. */
    static final long UNDO_MS = 4000;
    static final java.util.Map<String, Long> undoUntil = new java.util.HashMap<>();

    /**
     * Gone for good: Android takes a moment to drop a cancelled notification, and the row came back for that moment.
     * Kept out until Android posts that key again, or for 15 s at most.
     */
    static final java.util.Map<String, Long> gone = new java.util.HashMap<>();
    final android.os.Handler later = new android.os.Handler(android.os.Looper.getMainLooper());

    // ---------- Called here, written in a part above ----------

    abstract void nameLast(String n);
    abstract void fold(boolean closing, Runnable change);
    abstract void hold(long ms);
    abstract void release();
    abstract void refresh();
    abstract void counted();
    abstract java.util.Set<String> seen();
    abstract void markRead(List<Item> read);
    abstract TextView text(String s, float sp, int color);
    abstract void row(Item i);
    abstract void fill(LinearLayout row, Item i);
    abstract void dismiss(LinearLayout row, Item i);
    abstract void hideCall(String id);
}
