package app.tessel;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel's readings of the system: network, battery, sensors, ringer and settings, some through
 * Shizuku. See ShadeBase.
 */
abstract class ShadeSystem extends ShadeBase {
    /** "Wi-Fi", "Données mobiles", "Hors ligne", "Mode avion". */
    String network() {
        if (airplane()) return L.t("Mode avion");
        android.net.ConnectivityManager cm = service.getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities c = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (c == null) return L.t("Hors ligne");
        if (c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi"; // not its name: the status line is glanced at by others too
        if (c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) return L.t("Données mobiles");
        return L.t("En ligne");
    }

    /** "82 %", "82 % en charge". */
    String battery() {
        Intent b = service.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) return "";
        int level = Math.round(100f * b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0) / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)));
        boolean charging = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0;
        return level + " %" + (charging ? L.t(" en charge") : "");
    }

    // ---------- What the system says (some of it through Shizuku, read when the panel opens) ----------

    static String ssid;
    static Boolean camBlocked, micBlocked;
    /** Full users from "cmd user list -v": {id, name, current "1"/"0"}. */
    static java.util.List<String[]> users;
    /** The profile switch waiting for a yes: its user id. */
    String confirmUser;

    boolean sliding, stale;
    private final Runnable redrawNow = () -> { stale = false; if (open) redraw(); };

    /**
     * What the system said changed: one redraw for all of probe's answers, and none while the panel slides in (a
     * rebuild costs ~10 ms, four of them mid-slide dropped frames).
     */
    void later() {
        stale = true;
        if (sliding || root == null) return;
        root.removeCallbacks(redrawNow);
        root.post(redrawNow);
    }

    void probe() {
        if (!Shell.ready()) return;
        Shell.read("cmd wifi status", out -> {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("connected to \"([^\"]*)\"").matcher(out);
            String next = m.find() ? m.group(1) : null;
            if (!java.util.Objects.equals(next, ssid)) { ssid = next; later(); }
        });
        Shell.read("settings get global settings_reboot_after_timeout", out -> {
            Long h = null;
            try { h = Long.parseLong(out.trim()) / 3_600_000L; } catch (NumberFormatException ignored) {}
            if (!java.util.Objects.equals(h, rebootHours)) { rebootHours = h; later(); }
        });
        Shell.read("dumpsys sensor_privacy", out -> {
            Boolean cam = sensor(out, 2), mic = sensor(out, 1);
            if (!java.util.Objects.equals(cam, camBlocked) || !java.util.Objects.equals(mic, micBlocked)) {
                camBlocked = cam;
                micBlocked = mic;
                later();
            }
        });
        Shell.read("cmd user list -v", out -> {
            java.util.List<String[]> list = new java.util.ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("id=(\\d+), name=([^,]*), type=full\\.[^\\n]*").matcher(out);
            while (m.find()) list.add(new String[]{m.group(1), m.group(2), m.group(0).contains("(current)") ? "1" : "0"});
            if (users != null && users.size() == list.size()) { // the same profiles: no rebuild (a list of arrays is never equals())
                boolean same = true;
                for (int i = 0; i < list.size() && same; i++) same = java.util.Arrays.equals(users.get(i), list.get(i));
                if (same) return;
            }
            users = list;
            later();
        });
    }

    /** dumpsys sensor_privacy: "sensor=2 … toggle_type=1 … state_type=1" is the camera (2; the microphone is 1) switched off. */
    static Boolean sensor(String dump, int sensor) {
        int at = dump.indexOf("sensor=" + sensor + "\n");
        if (at < 0) at = dump.indexOf("sensor=" + sensor + "\r");
        if (at < 0) return false; // never switched: allowed
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("toggle_type=1\\s+state_type=(\\d)").matcher(dump.substring(at));
        return m.find() && m.group(1).equals("1");
    }

    /** A secure setting, 0 when Android won't let an app read it, as global(). */
    int secure(String key) {
        try {
            return Settings.Secure.getInt(service.getContentResolver(), key, 0);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    boolean airplane() { return global(Settings.Global.AIRPLANE_MODE_ON) == 1; }
    boolean wifiOn() { return global("wifi_on") > 0; }
    boolean btOn() { return global(Settings.Global.BLUETOOTH_ON) > 0; }

    /** Hours before GrapheneOS restarts a phone left locked (0: off; null: unknown). Apps may not read it: Shizuku does. */
    static Long rebootHours;

    int unit() {
        int w = service.getResources().getDisplayMetrics().widthPixels - px(32);
        return (w - px(8) * (COLS - 1)) / COLS;
    }

    GradientDrawable ring() {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(18));
        g.setStroke(px(2), Tile.ACCENT);
        return g;
    }

    static int me() { return android.os.Process.myUserHandle().hashCode(); }

    View ringer(android.media.AudioManager am) {
        android.app.NotificationManager nm = service.getSystemService(android.app.NotificationManager.class);
        boolean dnd = nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
        int mode = am.getRingerMode();
        String current = dnd ? "dnd" : mode == android.media.AudioManager.RINGER_MODE_SILENT ? "silent"
                : mode == android.media.AudioManager.RINGER_MODE_VIBRATE ? "vibrate" : "sound";
        String[][] items = {{"sound", "bell", "Son"}, {"vibrate", "vibrate", "Vibreur"}, {"silent", "bellslash", "Silence"}, {"dnd", "moon", "Ne pas déranger"}};
        LinearLayout row = new LinearLayout(ui);
        row.setPadding(px(4), px(4), px(4), px(4));
        row.setBackground(panel());
        java.util.List<TextView> labels = new java.util.ArrayList<>();
        for (String[] it : items) {
            boolean on = it[0].equals(current);
            LinearLayout b = new LinearLayout(ui);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            boolean loud = on && it[0].equals("dnd"); // the accent for what silences everything
            if (on) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(loud ? Tile.ACCENT : plate());
                g.setCornerRadius(px(14));
                b.setBackground(g);
            }
            Today.Icon icon = new Today.Icon(ui, it[1], false);
            if (on) icon.tint = loud ? Tile.onAccent : Tile.ink;
            b.addView(icon, new LinearLayout.LayoutParams(px(20), px(20)));
            TextView t = new TextView(ui);
            t.setText(L.t(it[2]));
            t.setMaxLines(1); // not setSingleLine: autosizing would measure an endless line
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setTextColor(loud ? Tile.onAccent : Tile.ink);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            t.setPadding(px(2), px(5), px(2), 0);
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP); // "Ne pas déranger" at large font sizes
            labels.add(t);
            b.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(22)));
            b.setOnClickListener(v -> { Ui.done(v); ring(it[0], am, nm); });
            b.setContentDescription(L.t(it[2]));
            b.setSelected(on);
            row.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        Ui.sameSize(labels, row); // "Ne pas déranger" no smaller than "Son"
        return row;
    }

    /** Silent and Do not disturb need Tessel's "Do not disturb" access, given once in Android's settings. */
    void ring(String what, android.media.AudioManager am, android.app.NotificationManager nm) {
        boolean policy = nm.isNotificationPolicyAccessGranted();
        boolean dndOn = nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
        if ((what.equals("silent") || what.equals("dnd") || dndOn) && !policy) {
            toast(L.t("Autorise « Ne pas déranger » pour Tessel"));
            start(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            return;
        }
        try {
            if (what.equals("dnd")) nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            else {
                if (policy) nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
                am.setRingerMode(what.equals("silent") ? android.media.AudioManager.RINGER_MODE_SILENT
                        : what.equals("vibrate") ? android.media.AudioManager.RINGER_MODE_VIBRATE : android.media.AudioManager.RINGER_MODE_NORMAL);
            }
        } catch (SecurityException e) {
            toast(L.t("Android refuse de changer le mode son"));
        }
        redraw();
    }

    boolean rotation() { return sys(Settings.System.ACCELEROMETER_ROTATION, 0) == 1; }

    int sys(String key, int fallback) {
        try {
            return Settings.System.getInt(service.getContentResolver(), key, fallback);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /**
     * Writes a system setting (brightness, rotation): directly once Tessel may change system settings, else through
     * Shizuku, else asks for the permission on Android's own page and returns false.
     */
    boolean putSystem(String key, int value) {
        if (Settings.System.canWrite(service)) return Settings.System.putInt(service.getContentResolver(), key, value);
        if (Shell.ready()) {
            Shell.run("settings put system " + key + " " + value, null);
            return true;
        }
        toast(L.t("Autorise Tessel à modifier les paramètres système"));
        start(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.fromParts("package", service.getPackageName(), null)));
        return false;
    }
}
