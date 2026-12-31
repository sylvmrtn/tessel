package app.tessel;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.service.notification.StatusBarNotification;

import java.util.Calendar;

/**
 * The scheduled digest (Réglages › Notifications du hub): what apps post (not messages, mails, calls, alarms nor
 * reminders) waits out of the hub, the badges and the home's count, and comes in together at the hours chosen.
 * Nothing is held back from Android: the app's own sound already played, its notification stays where it is.
 */
final class Digest {
    private Digest() {}

    static final String ON = "digest", HOURS = "digest_hours", OPENED = "digest_opened";
    /** The choices offered, as the setting stores them. */
    static final String[] CHOICES = {"18", "12,18", "8,12,18"};

    /** The apps whose notifications come at once, digest or not (Réglages › Notifications › Applis du résumé). */
    static final String OUT = "digest_out";

    /** The apps left out of the digest: as chosen, or until then the calendars Android knows (an event is not a nuisance). */
    static java.util.Set<String> out(Context c) {
        SharedPreferences p = c.getSharedPreferences("tessel", 0);
        if (p.contains(OUT)) return p.getStringSet(OUT, java.util.Set.of());
        if (calendars != null) return calendars; // held() asks for each notification: looked up once
        java.util.Set<String> cal = new java.util.HashSet<>();
        Intent view = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/0"));
        for (android.content.pm.ResolveInfo r : c.getPackageManager().queryIntentActivities(view, 0)) cal.add(r.activityInfo.packageName);
        return calendars = cal;
    }

    private static volatile java.util.Set<String> calendars;

    /** How the hub shows what waits: "peek" (a line that opens on them), "count" (the line alone), "none". */
    static final String SHOW = "digest_hub";

    static boolean on(SharedPreferences p) { return p.getBoolean(ON, false); }

    static int[] hours(SharedPreferences p) {
        String[] s = p.getString(HOURS, "12,18").split(",");
        int[] h = new int[s.length];
        for (int i = 0; i < s.length; i++) h[i] = Integer.parseInt(s[i].trim());
        return h;
    }

    /** "12 h et 18 h" */
    static String spoken(SharedPreferences p) {
        int[] h = hours(p);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < h.length; i++) b.append(i == 0 ? "" : i == h.length - 1 ? L.t(" et ") : ", ").append(h[i]).append(" h");
        return b.toString();
    }

    /** The last digest hour at or before now, in ms (yesterday's last one before today's first). */
    static long last(SharedPreferences p, long now) { return last(hours(p), now); }

    static long last(int[] h, long now) {
        for (int day = 0; day <= 1; day++)
            for (int i = h.length - 1; i >= 0; i--) {
                long t = at(now, -day, h[i]);
                if (t <= now) return t;
            }
        return 0;
    }

    /** The next digest hour after now, in ms. */
    static long next(SharedPreferences p, long now) { return next(hours(p), now); }

    static long next(int[] h, long now) {
        for (int day = 0; day <= 1; day++)
            for (int hour : h) {
                long t = at(now, day, hour);
                if (t > now) return t;
            }
        return now + 86_400_000L;
    }

    private static long at(long now, int day, int hour) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_YEAR, day);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Waiting for the next digest: an app's notification posted since the last one, unless "voir maintenant" was asked since. */
    static boolean held(Context c, StatusBarNotification sbn) {
        if (c == null) return false;
        SharedPreferences p = c.getSharedPreferences("tessel", 0);
        if (!on(p) || sbn.getPackageName().equals(c.getPackageName()) || !Hub.APPS.equals(Hub.kindOf(p, sbn))) return false;
        Notification n = sbn.getNotification();
        if (n.fullScreenIntent != null) return false; // a ringing alarm, a call
        if (out(c).contains(sbn.getPackageName())) return false; // chosen to come at once
        if (Hub.cameBack(c, sbn.getKey())) return false; // its time was chosen with "Plus tard": not held to the next digest
        String cat = n.category == null ? "" : n.category;
        switch (cat) {
            case Notification.CATEGORY_ALARM: case Notification.CATEGORY_REMINDER: case Notification.CATEGORY_EVENT:
            case Notification.CATEGORY_CALL: case Notification.CATEGORY_MISSED_CALL: case Notification.CATEGORY_NAVIGATION:
            case Notification.CATEGORY_TRANSPORT: case Notification.CATEGORY_STOPWATCH:
                return false;
            default:
        }
        long now = System.currentTimeMillis();
        return sbn.getPostTime() > Math.max(last(p, now), p.getLong(OPENED, 0));
    }

    /** "Voir maintenant": what waits comes in at once. */
    static void open(Context c) {
        c.getSharedPreferences("tessel", 0).edit().putLong(OPENED, System.currentTimeMillis()).apply();
    }
}
