package app.tessel;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Current weather from Open-Meteo (no account, no key), as in Opale: only the position rounded to about 1 km leaves the phone. */
final class Weather {
    private Weather() {}

    static double temp = Double.NaN;
    static int code = -1;
    private static long fetched, tried;
    private static boolean loading;
    /** The phone could not be located (GrapheneOS has no network location; GPS needs the sky). */
    static boolean noFix;
    /** The town the phone is in, when following its position (null until named). */
    static volatile String place;
    private static String placeAt = "";

    /** A city chosen in the settings needs no permission; the phone's position does. */
    static boolean allowed(Context c) {
        return city(c) != null || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * The last request could not reach the internet. On GrapheneOS that is usually Tessel's "Network" permission, off by
     * default for an update that adds internet access; the app still reads as granted, so only a failure tells.
     */
    static volatile boolean offline;

    static boolean online(Context c) { return !offline; }

    /** Tessel's app page, where GrapheneOS's Network permission is switched on. */
    static android.content.Intent networkSettings(Context c) {
        return new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", c.getPackageName(), null));
    }

    /** The chosen city's name, or null to follow the phone. */
    static String city(Context c) {
        return c.getSharedPreferences("tessel", 0).getString("weather_city", null);
    }

    /** Sets the city (null: the phone's position) and forgets the weather fetched for the old place. */
    static void setCity(Context c, String name, double lat, double lon) {
        c.getSharedPreferences("tessel", 0).edit().putString("weather_city", name)
                .putFloat("weather_lat", (float) lat).putFloat("weather_lon", (float) lon).commit();
        temp = Double.NaN;
        fetched = 0;
        tried = 0;
        noFix = false;
    }

    /** Cities matching a name, from Open-Meteo's geocoding: {label, lat, lon}. Runs on the caller's thread. */
    static java.util.List<String[]> search(String name) throws Exception {
        String q = java.net.URLEncoder.encode(name, "UTF-8");
        org.json.JSONObject json = new org.json.JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=" + L.locale().getLanguage() + "&name=" + q));
        java.util.List<String[]> out = new java.util.ArrayList<>();
        org.json.JSONArray r = json.optJSONArray("results");
        for (int i = 0; r != null && i < r.length(); i++) {
            org.json.JSONObject o = r.getJSONObject(i);
            String where = o.optString("admin1", "");
            String country = o.optString("country", "");
            String label = o.getString("name") + (where.isEmpty() ? "" : ", " + where) + (country.isEmpty() ? "" : ", " + country);
            out.add(new String[]{label, String.valueOf(o.getDouble("latitude")), String.valueOf(o.getDouble("longitude"))});
        }
        return out;
    }

    private static String get(String address) throws Exception {
        try {
            String body = request(address);
            offline = false;
            return body;
        } catch (java.io.IOException | SecurityException e) {
            offline = true;
            throw e;
        }
    }

    private static String request(String address) throws Exception {
        HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
        http.setConnectTimeout(10_000);
        http.setReadTimeout(10_000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = http.getInputStream()) {
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } finally {
            http.disconnect();
        }
        return out.toString("UTF-8");
    }

    static String condition() {
        if (code == 0) return L.t("ensoleillé");
        if (code <= 2) return L.t("éclaircies");
        if (code == 3) return L.t("nuageux");
        if (code == 45 || code == 48) return L.t("brouillard");
        if (code >= 95) return L.t("orageux");
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return L.t("neige");
        if (code >= 51 && code <= 57) return L.t("bruine");
        return L.t("pluie");
    }

    /** The line icon for the sky. */
    static String icon() {
        return code == 0 || code == 1 ? "sun" : code == 2 || code == 3 || code == 45 || code == 48 ? "cloud" : "rain";
    }

    /** Fetches when older than 30 minutes; done runs on the main thread once there is something new. */
    static void refresh(Context ctx, Runnable done) {
        Context c = ctx.getApplicationContext();
        long now = System.currentTimeMillis();
        if (!allowed(c) || loading || now - fetched < 30 * 60_000L && !Double.isNaN(temp) || now - tried < 2 * 60_000L) return;
        tried = now; // a failure tries again in two minutes, not in a loop
        android.content.SharedPreferences prefs = c.getSharedPreferences("tessel", 0);
        if (city(c) != null) {
            fetch(c, false, prefs.getFloat("weather_lat", 0), prefs.getFloat("weather_lon", 0), done);
            return;
        }
        Location best = null;
        LocationManager lm = c.getSystemService(LocationManager.class);
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            if (best == null) {
                // No app has located the phone yet: ask for one position, then fetch.
                String provider = lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER
                        : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
                loading = true;
                lm.getCurrentLocation(provider, null, c.getMainExecutor(), l -> {
                    loading = false;
                    noFix = l == null;
                    if (l != null) fetch(c, true, l.getLatitude(), l.getLongitude(), done);
                    else done.run();
                });
                return;
            }
        } catch (SecurityException | IllegalArgumentException e) {
            loading = false;
            return;
        }
        fetch(c, true, best.getLatitude(), best.getLongitude(), done);
    }

    /**
     * The town at a position: the phone's geocoder if it has one (not on GrapheneOS without Play), else BigDataCloud's
     * free lookup with the same rounded position (about 1 km) Open-Meteo gets. Null when neither answers.
     */
    private static String name(Context c, double lat, double lon) {
        try {
            if (android.location.Geocoder.isPresent()) {
                @SuppressWarnings("deprecation") java.util.List<android.location.Address> a =
                        new android.location.Geocoder(c, L.locale()).getFromLocation(lat, lon, 1);
                if (a != null && !a.isEmpty() && a.get(0).getLocality() != null) return a.get(0).getLocality();
            }
        } catch (Exception ignored) {
            // no backend: ask the web
        }
        try {
            // request(), not get(): this lookup failing must not mark Tessel offline when the weather itself came.
            JSONObject o = new JSONObject(request(String.format(Locale.US,
                    "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.2f&longitude=%.2f&localityLanguage=fr", lat, lon)));
            String city = o.optString("city");
            if (city.isEmpty()) city = o.optString("locality");
            return city.isEmpty() ? null : city;
        } catch (Exception e) {
            return null;
        }
    }

    private static void fetch(Context ctx, boolean here, double latitude, double longitude, Runnable done) {
        double lat = Math.round(latitude * 100) / 100.0, lon = Math.round(longitude * 100) / 100.0;
        loading = true;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                JSONObject cur = new JSONObject(get(String.format(Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code", lat, lon)))
                        .getJSONObject("current");
                double t = cur.getDouble("temperature_2m");
                int wc = cur.getInt("weather_code");
                String at = lat + "," + lon;
                if (here && !at.equals(placeAt)) { // named once per place, not every half hour
                    String p = name(ctx, lat, lon);
                    if (p != null) { place = p; placeAt = at; }
                }
                main.post(() -> {
                    temp = t;
                    code = wc;
                    fetched = System.currentTimeMillis();
                    loading = false;
                    done.run();
                });
            } catch (Exception e) {
                android.util.Log.w("Tessel", "weather", e);
                main.post(() -> { loading = false; done.run(); });
            }
        }).start();
    }
}
