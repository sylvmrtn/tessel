package app.tessel;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.File;

/**
 * The AI that runs in Tessel itself: llama.cpp (jni/), a small model downloaded once from Hugging Face into Tessel's
 * own storage, chosen for the phone's memory. Loaded at the first question, freed ten minutes after the last answer.
 */
final class Llm {
    private Llm() {}

    /**
     * Name, Hugging Face repo, file, size in MB, how it reads a conversation. Qwen smallest first, then the others: the
     * choice is kept as its place in this list, so a new model goes at the end.
     */
    static final String[][] MODELS = {
            {"Qwen 3.5 0.8B", "lmstudio-community/Qwen3.5-0.8B-GGUF", "Qwen3.5-0.8B-Q4_K_M.gguf", "530", "qwen"},
            {"Qwen 3.5 2B", "lmstudio-community/Qwen3.5-2B-GGUF", "Qwen3.5-2B-Q4_K_M.gguf", "1270", "qwen"},
            {"Qwen 3.5 4B", "lmstudio-community/Qwen3.5-4B-GGUF", "Qwen3.5-4B-Q4_K_M.gguf", "2710", "qwen"},
            {"Qwen 3.5 9B", "lmstudio-community/Qwen3.5-9B-GGUF", "Qwen3.5-9B-Q4_K_M.gguf", "5630", "qwen"},
            {"LFM 2.5 1.2B", "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", "731", "chatml"},
            {"Ministral 3 3B", "mistralai/Ministral-3-3B-Instruct-2512-GGUF", "Ministral-3-3B-Instruct-2512-Q4_K_M.gguf", "2147", "mistral"},
    };

    /**
     * Too heavy for this phone: over 30 % of its memory. Ministral's 2.1 GB on 7.5 GB answered without Android closing
     * an app; Qwen 4B's 2.7 GB had it close the keyboard. The advised model stays the lighter, quicker one.
     */
    static boolean heavy(Context c, int i) { return Integer.parseInt(MODELS[i][3]) > memoryGb(c) * 300; }
    static final int CTX = 2048, MAX_TOKENS = 400;
    private static final String PICK = "ai_model", WIFI = "ai_wifi_only";

    // ---------- Native ----------

    private static boolean loaded;
    private static native void init(String libDir);
    private static native long load(String path, int threads, int ctx);
    private static native int generate(long h, String prompt, int maxTokens, Sink sink);
    private static native void free(long h);

    interface Sink { boolean piece(byte[] utf8); }

    private static synchronized void native_(Context c) {
        if (loaded) return;
        System.loadLibrary("tessel_llm");
        init(c.getApplicationInfo().nativeLibraryDir);
        loaded = true;
    }

    // ---------- Which model ----------

    /** The phone's memory in GB, as Android reports it (a little under what is sold). */
    static double memoryGb(Context c) {
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        c.getSystemService(android.app.ActivityManager.class).getMemoryInfo(m);
        return m.totalMem / 1e9;
    }

    /**
     * The model this phone runs well: a fifth of its memory at most. Read as it answers, the whole model must stay in
     * memory beside the apps; the 4B on 8 GB had Android close apps (the keyboard among them) and slowed to a crawl.
     */
    static int advised(Context c) {
        double gb = memoryGb(c); // as Android reports it: 8 GB sold is about 7.5
        return gb < 5.5 ? 0 : gb < 10.5 ? 1 : gb < 14.5 ? 2 : 3;
    }

    static int picked(Context c) {
        int i = prefs(c).getInt(PICK, -1);
        return i >= 0 && i < MODELS.length ? i : advised(c);
    }

    static void pick(Context c, int i) { prefs(c).edit().putInt(PICK, i).apply(); }

    static File file(Context c, int i) { return new File(new File(c.getFilesDir(), "models"), MODELS[i][2]); }

    /** The chosen model is on the phone. */
    static boolean ready(Context c) { return file(c, picked(c)).isFile(); }

    static String size(int i) {
        int mb = Integer.parseInt(MODELS[i][3]);
        return mb < 1000 ? mb + L.t(" Mo") : String.format(L.locale(), "%.1f", mb / 1000.0) + L.t(" Go");
    }

    static boolean wifiOnly(Context c) { return prefs(c).getBoolean(WIFI, true); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }

    /** Removes downloaded models other than the chosen one: a phone's storage is not endless. */
    static void tidy(Context c) {
        File[] all = new File(c.getFilesDir(), "models").listFiles();
        if (all == null) return;
        String keep = MODELS[picked(c)][2];
        for (File f : all) if (!f.getName().equals(keep) && !(Download.running() && f.getName().startsWith(keep))) f.delete();
    }

    // ---------- Download ----------

    interface Progress {
        /** done in bytes of total; error null while it goes or once done (done == total). */
        void update(long done, long total, String error);
    }

    /** One download at a time, resumed where it stopped (a .part file and an HTTP range). */
    static final class Download {
        private static volatile Thread thread;
        private static volatile boolean cancel;
        private static volatile Progress listener;
        private static volatile long done, total;

        static boolean running() { return thread != null; }

        static void listen(Progress p) { listener = p; if (p != null && running()) p.update(done, total, null); }

        static void cancel() { cancel = true; }

        static String start(Context c, int i) {
            if (running()) return null;
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            if (cm.getActiveNetwork() == null) return L.t("Pas de connexion");
            if (wifiOnly(c) && cm.isActiveNetworkMetered()) return L.t("En attente du Wi-Fi, ou autorise les données mobiles dans les réglages");
            File out = file(c, i), part = new File(out.getPath() + ".part");
            long need = Long.parseLong(MODELS[i][3]) * 1_000_000L - part.length() + 200_000_000L;
            out.getParentFile().mkdirs();
            if (out.getParentFile().getUsableSpace() < need) return L.t("Pas assez de place, il faut ") + size(i) + L.t(" de libre");
            cancel = false;
            Context app = c.getApplicationContext();
            Handler main = new Handler(Looper.getMainLooper());
            thread = new Thread(() -> {
                String error = null;
                try {
                    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(
                            "https://huggingface.co/" + MODELS[i][1] + "/resolve/main/" + MODELS[i][2]).openConnection();
                    h.setConnectTimeout(15_000);
                    h.setReadTimeout(30_000);
                    long from = part.length();
                    if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-");
                    int code = h.getResponseCode();
                    if (code == 200) from = 0; // the server ignored the range: from the start
                    else if (code != 206) throw new java.io.IOException("HTTP " + code);
                    total = from + h.getContentLengthLong();
                    done = from;
                    try (java.io.InputStream in = h.getInputStream();
                         java.io.FileOutputStream o = new java.io.FileOutputStream(part, from > 0)) {
                        byte[] buf = new byte[1 << 16];
                        long shown = 0;
                        for (int n; !cancel && (n = in.read(buf)) > 0; ) {
                            o.write(buf, 0, n);
                            done += n;
                            if (done - shown > total / 200) { // every half percent
                                shown = done;
                                Progress p = listener;
                                long d = done, t = total;
                                if (p != null) Main.H.post(() -> p.update(d, t, null));
                            }
                        }
                    }
                    if (cancel) error = L.t("Téléchargement arrêté");
                    else if (done < total) error = L.t("Téléchargement incomplet, réessaie");
                    else if (!part.renameTo(out)) error = L.t("Impossible d'enregistrer le modèle");
                } catch (java.io.IOException e) {
                    error = L.t("Téléchargement interrompu, il reprendra où il s'est arrêté");
                }
                String shownError = error;
                Main.H.post(() -> {
                    thread = null;
                    app.stopService(new android.content.Intent(app, Keep.class));
                    if (shownError == null) tidy(app);
                    Progress p = listener;
                    if (p != null) p.update(done, total, shownError);
                });
            });
            thread.start();
            c.startForegroundService(new android.content.Intent(c, Keep.class));
            return null;
        }
    }

    /** Running while the model downloads, so Android doesn't close Tessel when another app is in front. */
    public static final class Keep extends android.app.Service {
        @Override public int onStartCommand(android.content.Intent intent, int flags, int id) {
            android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
            nm.createNotificationChannel(new android.app.NotificationChannel("ai", L.t("Téléchargement de l'IA"),
                    android.app.NotificationManager.IMPORTANCE_LOW));
            startForeground(1, new android.app.Notification.Builder(this, "ai").setSmallIcon(R.drawable.ic_tessel_mono)
                    .setContentTitle(L.t("Téléchargement de l'IA")).setOngoing(true).build(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            if (!Download.running()) stopSelf(); // it ended before the service started
            return START_NOT_STICKY;
        }

        @Override public android.os.IBinder onBind(android.content.Intent i) { return null; }
    }

    // ---------- Answering ----------

    private static volatile long engine;
    private static int engineModel = -1;
    private static final class Main { static final Handler H = new Handler(Looper.getMainLooper()); } // made at first use: the build's checks read prompt() without Android
    private static final Runnable release = Llm::release;
    static final long IDLE = 3 * 60_000, CLOSED = 30_000; // about 1.5 GB held while it waits: Android closes other apps for less

    /** Threads for the answer: the big cores, not the small ones that would slow it. */
    private static int threads() {
        int n = Runtime.getRuntime().availableProcessors();
        return n >= 8 ? 4 : Math.max(2, n / 2);
    }

    static boolean isLoaded() { return engine != 0; }

    /** Loads the chosen model if it isn't (the first question waits for it); false when it can't. */
    static synchronized boolean warm(Context c) {
        Main.H.removeCallbacks(release);
        int i = picked(c);
        if (engine != 0 && engineModel == i) return true;
        if (!file(c, i).isFile()) return false;
        native_(c);
        if (engine != 0) { free(engine); engine = 0; }
        engine = load(file(c, i).getPath(), threads(), CTX);
        engineModel = engine != 0 ? i : -1;
        return engine != 0;
    }

    /** Answers prompt (in the model's chat format) piece by piece; 0, or a negative code (-2: too long). */
    static synchronized int answer(Context c, String prompt, Sink sink) {
        if (!warm(c)) return -1;
        try {
            return generate(engine, prompt, MAX_TOKENS, sink);
        } finally {
            Main.H.removeCallbacks(release);
            Main.H.postDelayed(release, IDLE); // the model holds memory while it waits: freed when unused
        }
    }

    /** The window closed: the model goes soon, unless a question comes back to it first. */
    static void closed() {
        Main.H.removeCallbacks(release);
        Main.H.postDelayed(release, CLOSED);
    }

    private static void release() {
        new Thread(() -> {
            synchronized (Llm.class) { // waits for an answer still coming, which then posts its own release
                if (Main.H.hasCallbacks(release)) return;
                if (engine != 0) { free(engine); engine = 0; engineModel = -1; }
            }
        }).start();
    }

    /**
     * The conversation as model i reads it, messages {role, text}. ChatML for Qwen (thinking skipped: quick answers on a
     * phone) and LFM; Mistral's [INST] for Ministral. The start-of-text token is the tokenizer's to add.
     */
    static String prompt(int i, String system, java.util.List<String[]> messages) {
        StringBuilder b = new StringBuilder();
        if (MODELS[i][4].equals("mistral")) {
            b.append("[SYSTEM_PROMPT]").append(system).append("[/SYSTEM_PROMPT]");
            for (String[] m : messages)
                if (m[0].equals("user")) b.append("[INST]").append(m[1]).append("[/INST]");
                else b.append(m[1]).append("</s>");
            return b.toString();
        }
        b.append("<|im_start|>system\n").append(system).append("<|im_end|>\n");
        for (String[] m : messages) b.append("<|im_start|>").append(m[0]).append('\n').append(m[1]).append("<|im_end|>\n");
        b.append("<|im_start|>assistant\n");
        return MODELS[i][4].equals("qwen") ? b.append("<think>\n\n</think>\n\n").toString() : b.toString();
    }
}
