package app.tessel;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * What Réglages › Performances and Sécurité show: Tessel's own costs (counted as it runs, read when the page opens),
 * and the phone's protections as GrapheneOS sets them. Nothing here runs unless the page is open, but the counters.
 */
final class Health {
    private Health() {}

    // ---------- Counted as Tessel runs ----------

    /** Frames drawn by the home's window since Tessel started, those past their deadline, and the slowest (ns). */
    static long frames, janky, worstNs;
    /** Notifications Android sent, full home redraws, and activity-card rebuilds and the ones skipped as unchanged. */
    static long posts, redraws, cardBuilds, cardSkips;

    /** Counts the home window's frames, on a thread of its own: no work on the main thread. */
    private static android.os.Handler frameThread;

    /** One thread for the whole process: Home is recreated on a theme change, and each window adds its listener here. */
    static void watchFrames(android.view.Window w) {
        if (frameThread == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("tessel-frames");
            t.start();
            frameThread = new android.os.Handler(t.getLooper());
        }
        w.addOnFrameMetricsAvailableListener((win, m, dropped) -> {
            long total = m.getMetric(android.view.FrameMetrics.TOTAL_DURATION), deadline = m.getMetric(android.view.FrameMetrics.DEADLINE);
            frames++;
            if (deadline > 0 && total > deadline) janky++;
            if (total > worstNs) worstNs = total;
        }, frameThread);
    }

    // ---------- Read when the page opens ----------

    /** Tessel's share of one core since it started, in %. */
    static float cpuPercent() {
        long alive = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime();
        return alive <= 0 ? 0 : 100f * Process.getElapsedCpuTime() / alive;
    }

    /** Minutes of processor time since Tessel started. */
    static float cpuMinutes() { return Process.getElapsedCpuTime() / 60000f; }

    /** Time since Tessel started, in hours. */
    static float aliveHours() { return (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 3_600_000f; }

    /** Memory in use (PSS), total and the graphics part, in MB. */
    static int[] memoryMb() {
        android.os.Debug.MemoryInfo m = new android.os.Debug.MemoryInfo();
        android.os.Debug.getMemoryInfo(m);
        String g = m.getMemoryStat("summary.graphics");
        return new int[]{m.getTotalPss() / 1024, g == null ? -1 : Integer.parseInt(g) / 1024};
    }

    /** Bytes Tessel received and sent since the phone started (the weather, mostly). */
    static long[] traffic() {
        int uid = Process.myUid();
        return new long[]{Math.max(0, android.net.TrafficStats.getUidRxBytes(uid)), Math.max(0, android.net.TrafficStats.getUidTxBytes(uid))};
    }

    /** App, data and cache sizes in bytes, or null. */
    static long[] storage(Context c) {
        try {
            android.app.usage.StorageStats s = c.getSystemService(android.app.usage.StorageStatsManager.class)
                    .queryStatsForUid(android.os.storage.StorageManager.UUID_DEFAULT, Process.myUid());
            return new long[]{s.getAppBytes(), s.getDataBytes(), s.getCacheBytes()};
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Android's estimate of Tessel's battery use since the last full charge, in mAh, with the phone's drain, from
     * batterystats through Shizuku (apps may not read it): {tessel, drain}, or null. The screen's cost while Tessel is
     * in front is counted in Tessel's share, as Android counts it.
     */
    static float[] battery(String dump, int uid) {
        String me = "UID u0a" + (uid % 100000 - 10000) + ":";
        float mine = -1, drain = -1;
        for (String l : dump.split("\n")) {
            String t = l.trim();
            if (t.startsWith("Capacity:") && t.contains("Computed drain:")) drain = number(t.substring(t.indexOf("Computed drain:") + 15));
            else if (t.startsWith(me)) mine = number(t.substring(me.length()));
        }
        return mine < 0 ? null : new float[]{mine, drain};
    }

    private static float number(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9]+(\\.[0-9]+)?").matcher(s);
        return m.find() ? Float.parseFloat(m.group()) : -1;
    }

    // ---------- Screen time ----------

    /** Tessel may read app usage (Android's usage access, given by the user in its settings). */
    static boolean usageAllowed(Context c) {
        android.app.AppOpsManager ops = c.getSystemService(android.app.AppOpsManager.class);
        return ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName())
                == android.app.AppOpsManager.MODE_ALLOWED;
    }

    /**
     * Time in front, by app, between from and to, from Android's events (an app counts from shown to hidden, the screen
     * going off ends it); the unlock count under the key "". Only the apps of the app list count (counted()).
     */
    static java.util.Map<String, Long> screenTime(Context c, long from, long to) {
        return screenTime(c, from, to, null, 0);
    }

    /** For limits: the music and audio apps count too, so a limit set on one still holds. */
    static java.util.Map<String, Long> screenTimeForLimits(Context c, long from, long to) {
        return screenTime(c, from, to, null, 0, true);
    }

    /**
     * Same, and when days is given, the time in front each day from dayStart (each 24 h, a stretch over midnight
     * split between the two): a week in one read of Android's events rather than one a day.
     */
    /** Not time spent on the phone: Android Auto drives the car's screen. */
    private static final java.util.Set<String> NOT_SCREEN = java.util.Set.of("com.google.android.projection.gearhead");

    /** What counts: the apps one can open from the app list. The rest is the system's passing screens (a chooser,
     *  permissions, the installer, a photo picker, recents behind Tessel), the keyboards, part of the app typed into,
     *  and the music and audio apps: listening is not looking at the screen. */
    private static java.util.Set<String> counted(Context c, boolean audio) {
        java.util.Set<String> in = new java.util.HashSet<>();
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(main, 0))
            if (audio || r.activityInfo.applicationInfo.category != android.content.pm.ApplicationInfo.CATEGORY_AUDIO) in.add(r.activityInfo.packageName);
        if (!audio) {
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC), 0))
                in.remove(r.activityInfo.packageName);
            in.remove(c.getSharedPreferences("tessel", 0).getString("music_app", "")); // the Music button's app
        }
        for (android.view.inputmethod.InputMethodInfo m : c.getSystemService(android.view.inputmethod.InputMethodManager.class).getInputMethodList())
            in.remove(m.getPackageName());
        in.removeAll(NOT_SCREEN);
        in.remove(c.getPackageName()); // the home
        return in;
    }

    static java.util.Map<String, Long> screenTime(Context c, long from, long to, long[] days, long dayStart) {
        return screenTime(c, from, to, days, dayStart, false);
    }

    private static java.util.Map<String, Long> screenTime(Context c, long from, long to, long[] days, long dayStart, boolean audio) {
        java.util.Map<String, Long> out = new java.util.HashMap<>(), open = new java.util.HashMap<>();
        java.util.Set<String> counted = counted(c, audio);
        java.util.function.BiConsumer<String, long[]> add = (p, ab) -> {
            if (!counted.contains(p)) return;
            if (days != null) for (int i = 0; i < days.length; i++) {
                long s = dayStart + i * 86_400_000L, e = s + 86_400_000L; // shortcut: a DST day is an hour off, fine for bars
                days[i] += Math.max(0, Math.min(ab[1], e) - Math.max(ab[0], s));
            }
            if (ab[1] > dayStart + (days == null ? 0 : (days.length - 1) * 86_400_000L)) // the last day only: the apps of today
                out.merge(p, ab[1] - Math.max(ab[0], dayStart + (days == null ? 0 : (days.length - 1) * 86_400_000L)), Long::sum);
        };
        long unlocks = 0;
        android.app.usage.UsageEvents ev = c.getSystemService(android.app.usage.UsageStatsManager.class).queryEvents(from, to);
        android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
        while (ev != null && ev.hasNextEvent()) {
            ev.getNextEvent(e);
            String p = e.getPackageName();
            switch (e.getEventType()) {
                case android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED:
                    open.putIfAbsent(p, e.getTimeStamp());
                    break;
                case android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED:
                case android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED:
                    Long at = open.remove(p);
                    if (at != null) add.accept(p, new long[]{at, e.getTimeStamp()});
                    break;
                case android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE:
                    for (java.util.Map.Entry<String, Long> o : open.entrySet()) add.accept(o.getKey(), new long[]{o.getValue(), e.getTimeStamp()});
                    open.clear();
                    break;
                case android.app.usage.UsageEvents.Event.KEYGUARD_HIDDEN:
                    if (e.getTimeStamp() >= dayStart + (days == null ? 0 : (days.length - 1) * 86_400_000L)) unlocks++;
                    break;
                default:
            }
        }
        long end = Math.min(to, System.currentTimeMillis());
        for (java.util.Map.Entry<String, Long> o : open.entrySet()) add.accept(o.getKey(), new long[]{o.getValue(), end});
        out.put("", unlocks);
        return out;
    }

    static long total(java.util.Map<String, Long> m) {
        long t = 0;
        for (java.util.Map.Entry<String, Long> e : m.entrySet()) if (!e.getKey().isEmpty()) t += e.getValue();
        return t;
    }

    /** 2 h 14, 45 min, 0 min. */
    static String duration(long ms) {
        long min = ms / 60000;
        return min < 60 ? min + " min" : min / 60 + " h " + String.format(java.util.Locale.ROOT, "%02d", min % 60);
    }

    static String size(long b) {
        if (b < 1024 * 1024) return Math.max(1, b / 1024) + L.t(" Ko");
        return String.format(L.locale(), "%.1f", b / 1048576f) + L.t(" Mo");
    }

    // ---------- Security, as GrapheneOS sets it ----------

    /** GrapheneOS: its own system apps are there. */
    static boolean graphene(Context c) { return has(c, "app.grapheneos.info") || has(c, "app.grapheneos.setupwizard"); }

    static boolean has(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    /** A VPN carries the active network's traffic. */
    static boolean vpn(Context c) {
        android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return n != null && n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
    }

    /** Days since the security patch level (YYYY-MM-DD), or -1. */
    static int patchAgeDays() {
        try {
            java.time.LocalDate p = java.time.LocalDate.parse(Build.VERSION.SECURITY_PATCH);
            return (int) java.time.temporal.ChronoUnit.DAYS.between(p, java.time.LocalDate.now());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** GrapheneOS's auto reboot, from `settings get global settings_reboot_after_timeout` (apps may not read it), in hours; 0 when off, -1 when unknown. */
    static int autoRebootHours(String ms) {
        try { long v = Long.parseLong(ms.trim()); return v <= 0 ? 0 : (int) (v / 3_600_000L); }
        catch (RuntimeException e) { return -1; }
    }

    /** A setting, or null when unset or protected (GrapheneOS and Android refuse some to apps: a read must not crash). */
    private static String get(Context c, boolean global, String key) {
        try {
            return global ? Settings.Global.getString(c.getContentResolver(), key) : Settings.Secure.getString(c.getContentResolver(), key);
        } catch (SecurityException e) {
            return null;
        }
    }

    /** On (true), off (false), or unknown (null). */
    static Boolean global(Context c, String key) { String v = get(c, true, key); return v == null ? null : "1".equals(v.trim()); }

    /** Seconds before the screen locks once off, or -1. */
    static int lockAfterSeconds(Context c) {
        String v = get(c, false, "lock_screen_lock_after_timeout");
        try { return v == null ? -1 : (int) (Long.parseLong(v.trim()) / 1000); } catch (NumberFormatException e) { return -1; }
    }

    /** Lock screen notifications shown (1), hidden (0), or unknown (-1). */
    static int lockNotifications(Context c) {
        String v = get(c, false, "lock_screen_show_notifications");
        return v == null ? -1 : "1".equals(v.trim()) ? 1 : 0;
    }

    /**
     * The apps Tessel lists that hold a permission now: GrapheneOS lets you take Network (INTERNET) and Sensors
     * (OTHER_SENSORS) from any app; on other systems they are always given.
     */
    static java.util.List<String> holding(Context c, java.util.List<String> pkgs, String permission) {
        java.util.List<String> out = new java.util.ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (String p : pkgs) if (pm.checkPermission(permission, p) == PackageManager.PERMISSION_GRANTED) out.add(p);
        return out;
    }
}
