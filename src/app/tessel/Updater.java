package app.tessel;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Updates from the public releases on GitHub: once a day when chosen in À propos (off by default), or when asked there.
 * A newer release is offered in a window with what's new; on "Mettre à jour" its APK is fetched, kept only if it is
 * Tessel, newer and signed with the same key, and installed. Android confirms the first time (Tessel is not yet the
 * app's installer); after that it goes in at once. The owner's build
 * (personal/) is left out: a public release would replace it without its own pages.
 */
final class Updater {
    static final String ON = "update_auto", LAST = "update_last";
    private static final String LATEST = "https://api.github.com/repos/sylvmrtn/tessel/releases/latest";
    private static final long DAY = 24 * 3600_000L, MAX = 64L << 20;


    /** A Home in front: Android's confirmation can open at once. */
    static volatile boolean front;
    /** A newer release found by the day's check, offered at the next resume. */
    private static volatile Release found;
    /** Android's confirmation (the first update), opened at the next resume when it came in the background. */
    static volatile Intent confirm;

    /** The latest release, when newer than this build. */
    static final class Release {
        String tag, notes, apk;
        long at;
    }

    /** Only in the public builds. */
    static boolean offered() {
        try { Class.forName("app.tessel.Mine"); return false; } catch (ClassNotFoundException e) { return true; }
    }

    static boolean on(SharedPreferences p) { return offered() && p.getBoolean(ON, false); }

    /** Home.onStop: once a day, asks GitHub; a newer release waits for the next resume to be offered. */
    static void away(Context c) {
        Context app = c.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences("tessel", 0);
        long now = System.currentTimeMillis();
        if (!on(p) || now - p.getLong(LAST, 0) < DAY) return;
        p.edit().putLong(LAST, now).apply();
        HomeOpen.io.execute(() -> { try { found = latest(app); } catch (Exception e) { android.util.Log.w("Tessel", "update", e); } });
    }

    /** Home.onResume: Android's question if it came in the background, else the release found, offered. */
    static void resumed(Home h) {
        Intent i = confirm;
        confirm = null;
        if (i != null) { try { h.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException ignored) {} return; }
        Release r = found;
        found = null;
        if (r != null) offer(h, r);
    }

    /** "Chercher une mise à jour": asks now, and offers what it finds. */
    static void now(Home h) {
        h.toast(L.t("Recherche…"));
        HomeOpen.io.execute(() -> {
            Release r = null;
            String said;
            try { r = latest(h); said = r == null ? L.t("Tessel est à jour") : null; }
            catch (Exception e) { android.util.Log.w("Tessel", "update", e); said = L.t("Pas de réponse de GitHub"); }
            Release got = r;
            String say = said;
            h.runOnUiThread(() -> { if (got != null) offer(h, got); else h.toast(say); });
        });
    }

    /** The release on GitHub, or null when this build is as new. Off the main thread. */
    static Release latest(Context c) throws Exception {
        PackageInfo own = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        org.json.JSONObject j = new org.json.JSONObject(get(LATEST));
        Release r = new Release();
        r.tag = j.optString("tag_name", "");
        if (!newer(r.tag, own.versionName)) return null;
        r.notes = j.optString("body", "");
        try { r.at = java.time.Instant.parse(j.optString("published_at")).toEpochMilli(); } catch (RuntimeException ignored) {}
        org.json.JSONArray assets = j.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            org.json.JSONObject a = assets.getJSONObject(i);
            if (a.optString("name").endsWith(".apk")) r.apk = a.optString("browser_download_url");
        }
        return r.apk == null ? null : r;
    }

    /** The release's lines worth reading: its list, without the markdown and the checksums. */
    static java.util.List<String> lines(String notes) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String l : notes.split("\\r?\\n")) {
            l = l.trim();
            if (!(l.startsWith("- ") || l.startsWith("* "))) continue;
            l = l.substring(2).replaceAll("\\[([^]]*)]\\([^)]*\\)", "$1").replace("**", "").replace("`", "").trim();
            if (!l.isEmpty()) out.add(l);
        }
        return out;
    }

    /** The window: Tessel's icon and the version, what's new as a list, "Plus tard" on the left, "Mettre à jour" on the right. */
    static void offer(Home h, Release r) {
        if (h.isFinishing() || h.isDestroyed()) return;
        float dp = h.getResources().getDisplayMetrics().density;
        LinearLayout list = new LinearLayout(h);
        list.setOrientation(LinearLayout.VERTICAL);
        java.util.List<String> news = lines(r.notes);
        if (news.isEmpty()) news.add(L.t("des corrections et des finitions"));
        for (String n : news) {
            LinearLayout row = new LinearLayout(h);
            View dot = new View(h); // the accent's dot, as the home's day dots
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(Tile.ACCENT);
            dot.setBackground(g);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Math.round(6 * dp), Math.round(6 * dp));
            dl.topMargin = Math.round(8 * dp);
            dl.rightMargin = Math.round(12 * dp);
            row.addView(dot, dl);
            TextView t = new TextView(h);
            t.setText(n);
            t.setTextColor(Tile.ink);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setTypeface(Ui.face(400));
            t.setLineSpacing(0, 1.15f);
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rl.bottomMargin = Math.round(10 * dp);
            list.addView(row, rl);
        }
        ScrollView scroll = new ScrollView(h) { // at most half the screen: the buttons stay in reach
            @Override protected void onMeasure(int w, int hs) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().heightPixels / 2, View.MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(list);
        String when = r.at == 0 ? "" : L.t(", publiée le ") + java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, L.locale()).format(new java.util.Date(r.at));
        h.dialog().setTitle("Tessel " + r.tag.replaceFirst("^v", ""))
                .setTitlePicture(h.getApplicationInfo().loadIcon(h.getPackageManager()))
                .setMessage(L.t("Nouvelle version") + when)
                .setView(scroll)
                .setNegativeButton(L.t("Plus tard"), null)
                .setPositiveButton(L.t("Mettre à jour"), (d, w) -> update(h, r))
                .show();
    }

    /** "Mettre à jour": Android's permission first if missing, then the APK fetched, checked and installed. */
    private static void update(Home h, Release r) {
        if (!h.getPackageManager().canRequestPackageInstalls()) { // Android's switch, for the user to turn on
            h.toast(L.t("Autorise Tessel à installer, puis relance la mise à jour"));
            h.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + h.getPackageName())));
            return;
        }
        h.toast(L.t("Téléchargement…"));
        Context app = h.getApplicationContext();
        HomeOpen.io.execute(() -> {
            String bad = null;
            try {
                PackageInfo own = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
                File f = new File(app.getCacheDir(), "update.apk");
                download(r.apk, f);
                if (trusted(app, f, own)) install(app, f);
                else { f.delete(); bad = L.t("APK refusé, la signature ou la version ne va pas"); }
            } catch (Exception e) {
                android.util.Log.w("Tessel", "update", e);
                bad = L.t("Téléchargement impossible");
            }
            String say = bad;
            if (say != null) h.runOnUiThread(() -> h.toast(say));
        });
    }

    /** "v0.6" against "0.5": each number in turn. */
    static boolean newer(String tag, String mine) {
        String[] a = tag.replaceFirst("^v", "").split("\\."), b = (mine == null ? "0" : mine).split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? num(a[i]) : 0, y = i < b.length ? num(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("\\D.*", "")); } catch (NumberFormatException e) { return 0; }
    }

    /** The APK is Tessel, newer than this one, and every signer of it signs this one too. */
    private static boolean trusted(Context c, File f, PackageInfo own) {
        PackageManager pm = c.getPackageManager();
        PackageInfo a = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (a == null || a.signingInfo == null || !c.getPackageName().equals(a.packageName) || a.getLongVersionCode() <= own.getLongVersionCode()) return false;
        Signature[] signers = a.signingInfo.getApkContentsSigners();
        if (signers == null || signers.length == 0) return false;
        for (Signature s : signers)
            if (!pm.hasSigningCertificate(c.getPackageName(), s.toByteArray(), PackageManager.CERT_INPUT_RAW_X509)) return false;
        return true;
    }

    private static void install(Context c, File f) {
        try {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(c.getPackageName());
            sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED); // honoured once Tessel installed itself
            int id = pi.createSession(sp);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (OutputStream o = s.openWrite("tessel.apk", 0, f.length()); InputStream in = new FileInputStream(f)) {
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                    s.fsync(o);
                }
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Done.class).setPackage(c.getPackageName()),
                        PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
            }
        } catch (Exception e) {
            android.util.Log.w("Tessel", "update install", e);
        }
    }

    /** What Android says of the install: the first time, its confirmation, shown now if Tessel is in front, else at the next resume. */
    public static final class Done extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
                if (ask == null) return;
                if (front) try { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (RuntimeException ignored) {}
                confirm = ask;
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                android.util.Log.w("Tessel", "update: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
            new File(c.getCacheDir(), "update.apk").delete();
        }
    }

    private static String get(String address) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(10_000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        try (InputStream in = h.getInputStream()) {
            return new String(in.readAllBytes(), "UTF-8");
        } finally {
            h.disconnect();
        }
    }

    private static void download(String address, File to) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection(); // GitHub redirects to its storage: followed
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        long got = 0;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                if ((got += n) > MAX) throw new java.io.IOException("too big");
                out.write(buf, 0, n);
            }
        } finally {
            h.disconnect();
        }
    }
}
