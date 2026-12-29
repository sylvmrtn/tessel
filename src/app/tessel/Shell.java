package app.tessel;

import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Shell commands with ADB rights through Shizuku, for what Android forbids apps: turning its own pull-down off.
 * Shizuku must run (restart it in its app after each phone restart) and must have allowed Tessel.
 */
final class Shell {
    private Shell() {}

    private static final Handler main = new Handler(Looper.getMainLooper());

    /** Where the guard writes its pid (shell's own writable folder). */
    private static final String GUARD = "/data/local/tmp/tessel-guard.pid";
    private static final String UNBLOCK = "cmd statusbar send-disable-flag none";
    /** Stops the running guard, if any, without it giving the pull-down back. */
    private static final String STOP_GUARD = "[ -f " + GUARD + " ] && kill $(cat " + GUARD + ") 2>/dev/null; rm -f " + GUARD;

    /**
     * Android's pull-down off and app notification icons hidden, while Tessel's panel replaces it. Android keeps that
     * flag until it is lifted, and lifting it needs Shizuku: so a guard goes with it, detached (it outlives Shizuku and
     * this process), that gives the pull-down back as soon as Shizuku's server ($PPID here) or Tessel is gone. A guard no
     * longer named in the file (two blocks at once) leaves quietly: one guard only.
     */
    static final String BLOCK = STOP_GUARD + "; cmd statusbar send-disable-flag statusbar-expansion notification-icons; S=$PPID; "
            + "nohup sh -c \"echo \\$\\$ > " + GUARD + "; while [ -d /proc/$S ] && [ -d /proc/" + android.os.Process.myPid()
            + " ]; do sleep 3; read p < " + GUARD + "; [ \\\"\\$p\\\" = \\$\\$ ] || exit; done; " + UNBLOCK + "; rm -f " + GUARD + "\" >/dev/null 2>&1 &";
    /** Android's pull-down back, as it was, and the guard stopped. */
    static final String RELEASE = STOP_GUARD + "; " + UNBLOCK;

    /** Shizuku is running and lets Tessel use it. */
    static boolean ready() {
        try {
            return Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Shizuku runs but hasn't allowed Tessel: shows Shizuku's own "allow" dialog. False when Shizuku isn't running. */
    static boolean ask() {
        try {
            if (!Shizuku.pingBinder()) return false;
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) Shizuku.requestPermission(1);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Runs cmd off the main thread and hands what it printed to done on the main thread ("" when it failed). */
    static void read(String cmd, java.util.function.Consumer<String> done) {
        new Thread(() -> {
            StringBuilder out = new StringBuilder();
            try {
                IRemoteProcess p = IShizukuService.Stub.asInterface(Shizuku.getBinder())
                        .newProcess(new String[]{"sh", "-c", cmd}, null, null);
                try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(p.getInputStream())) {
                    byte[] b = new byte[4096];
                    for (int n; (n = in.read(b)) > 0; ) out.append(new String(b, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                }
                p.waitFor();
            } catch (Exception e) {
                Log.w("Tessel", "shell: " + cmd, e);
            }
            main.post(() -> done.accept(out.toString()));
        }).start();
    }

    /**
     * Runs cmd off the main thread; then done (may be null) on the main thread. It runs with ADB's rights: build cmd from
     * constants and numbers only, never from typed text or another app's data.
     */
    static void run(String cmd, Runnable done) {
        new Thread(() -> {
            try {
                IRemoteProcess p = IShizukuService.Stub.asInterface(Shizuku.getBinder())
                        .newProcess(new String[]{"sh", "-c", cmd}, null, null);
                p.waitFor();
            } catch (Exception e) {
                Log.w("Tessel", "shell: " + cmd, e);
            }
            if (done != null) main.post(done);
        }).start();
    }
}
