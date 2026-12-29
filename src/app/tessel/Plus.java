package app.tessel;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Tessel+: a supporter's thank-you, at the price they choose (5 € at least), once. All of Tessel stays free; it adds
 * personalisation only (accents, clocks, the hours' row, button shapes and colours, fonts, icon styles, the t+).
 * The licence key is checked once, with Polar, when it is typed.
 */
final class Plus {
    private Plus() {}

    /** Polar: the checkout link, the organization and its licence-key benefit. An empty ORG_ID turns the shop off. */
    static final String BUY_URL = "https://buy.polar.sh/polar_cl_W6gRavTXdylQ7YQQff9ulKZkXzueoVVFlgeIR12g0ko",
            ORG_ID = "b8c907c0-3aea-44ba-add3-785c8dac52e8", BENEFIT_ID = "81f3ec17-3668-4407-a03d-46a28133b86e";
    /** https://sandbox-api.polar.sh to try keys without a real payment. */
    static final String API = "https://api.polar.sh";
    /** Prix libre: the least Polar takes (its product set to "Pay what you want" with this minimum); above it, the buyer's choice. */
    static final String PRICE = "5 €";

    private static final String KEY = "plus_key", SINCE = "plus_since";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }

    static boolean has(Context c) { return c != null && has(prefs(c)); }

    /** The supporter's extras (colours, styles): there once bought, or for everyone before the shop opens. */
    static boolean has(SharedPreferences p) { return ORG_ID.isEmpty() || bought(p); }

    static boolean bought(SharedPreferences p) { return !p.getString(KEY, "").isEmpty(); }

    /** "membre depuis décembre 2026", or what supporting adds: the settings' line. */
    static String status(Context c) {
        SharedPreferences p = prefs(c);
        if (!bought(p)) return L.t("des couleurs et des styles en plus");
        long since = p.getLong(SINCE, 0);
        if (since == 0) { since = System.currentTimeMillis(); p.edit().putLong(SINCE, since).apply(); } // a key from before the date was kept: from now
        return L.t("membre depuis ") + new java.text.SimpleDateFormat("MMMM yyyy", L.locale()).format(new java.util.Date(since));
    }

    // ---------- The offer ----------

    /** What supporting adds, nothing Tessel needs to stay calm: icon, title, line, where it shows. The settings' page lists the same. */
    static final String[][] BONUSES = {
            {"clock", "Quatre horloges", "La date, l'heure en trait fin, l'heure en points, ou le jour en grand.", "Sur l'accueil"},
            {"gauge", "La rangée des heures", "En points, en traits, en carrés ou en une ligne, avec les heures écrites si tu veux.", "Sur l'accueil"},
            {"home", "La forme des boutons", "Nets, arrondis ou ronds.", "Sur l'accueil"},
            {"bulb", "Une couleur par bouton", "Pour reconnaître chaque bouton d'un coup d'œil.", "Sur l'accueil"},
            {"contrast", "Tes couleurs", "Huit couleurs d'accent, ou celle de ton choix en code HEX.", "Partout"},
            {"pencil", "Ta police", "Geist, Geist Mono, Space Grotesk, Source Serif ou celle du téléphone.", "Partout"},
            {"camera", "Deux styles d'icônes", "Carrées, ou en monochrome à ta couleur d'accent.", "Partout"},
            {"star", "Le t+", "Le logo de Tessel avec un plus, dans les réglages.", "Partout"},
    };

    static void buy(Home h) {
        if (BUY_URL.isEmpty()) { h.toast(L.t("La boutique ouvre bientôt")); return; }
        h.start(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(BUY_URL)), null);
    }

    static void askKey(Home h) {
        Sheet.ask(h, L.t("Ton code Tessel+"), L.t("le code reçu par mail"), "", 64, L.t("Activer"), key -> {
            if (key.isEmpty()) return;
            if (ORG_ID.isEmpty()) { h.toast(L.t("La boutique ouvre bientôt")); return; }
            h.toast(L.t("Vérification…"));
            new Thread(() -> {
                String err = activate(key);
                h.runOnUiThread(() -> {
                    if (err == null) {
                        prefs(h).edit().putString(KEY, key).putLong(SINCE, System.currentTimeMillis()).apply();
                        h.toast(L.t("Merci, tes bonus sont dans Personnalisation"));
                        h.settingsChanged(); // the settings rebuilt with the bonuses shown, on the page it was
                    } else h.toast(err);
                });
            }).start();
        }, null, null);
    }

    /** Asks Polar once whether the key is good for Tessel+ and takes one of its phones; null when it is, else what to tell. */
    static String activate(String key) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(API + "/v1/customer-portal/license-keys/activate").openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10_000);
            c.setReadTimeout(10_000);
            c.setDoOutput(true);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Content-Type", "application/json");
            String body = new org.json.JSONObject().put("key", key).put("organization_id", ORG_ID)
                    .put("label", android.os.Build.MODEL == null ? "Tessel" : "Tessel, " + android.os.Build.MODEL).toString();
            c.getOutputStream().write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int code = c.getResponseCode();
            if (code == 429 || code >= 500) return L.t("Pas de connexion, réessaie plus tard"); // Polar busy or down: the code may be good
            if (code == 403) return L.t("Ce code est désactivé ou déjà utilisé sur trop de téléphones");
            if (code >= 400) return L.t("Code refusé, vérifie qu'il est complet");
            org.json.JSONObject o = new org.json.JSONObject(new String(c.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            org.json.JSONObject k = o.optJSONObject("license_key");
            boolean ours = k != null && ORG_ID.equals(k.optString("organization_id"))
                    && (BENEFIT_ID.isEmpty() || BENEFIT_ID.equals(k.optString("benefit_id")));
            return ours && "granted".equals(k.optString("status")) ? null : L.t("Ce code n'est pas un code Tessel+");
        } catch (java.io.IOException e) {
            return L.t("Pas de connexion, réessaie plus tard");
        } catch (org.json.JSONException e) {
            return L.t("Réponse illisible, réessaie plus tard");
        }
    }
}
