package app.tessel;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tessel+: one payment, for life. The digest and "plus tard", screen time (limits, brakes, the evening recap), the
 * colours and the theme. Fourteen days come free from the first launch; past them these features
 * rest, their settings kept, until a licence key is entered. The key is checked once, with Polar, when it is typed.
 */
final class Plus {
    private Plus() {}

    /** Polar: the checkout link, the organization and its licence-key benefit. An empty ORG_ID turns the shop off. */
    static final String BUY_URL = "https://buy.polar.sh/polar_cl_W6gRavTXdylQ7YQQff9ulKZkXzueoVVFlgeIR12g0ko",
            ORG_ID = "b8c907c0-3aea-44ba-add3-785c8dac52e8", BENEFIT_ID = "81f3ec17-3668-4407-a03d-46a28133b86e";
    /** https://sandbox-api.polar.sh to try keys without a real payment. */
    static final String API = "https://api.polar.sh";
    static final String PRICE = "12 €";

    static final long TRIAL = 14 * 86_400_000L;
    private static final String KEY = "plus_key", START = "plus_trial";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tessel", 0); }

    static boolean has(Context c) { return c != null && has(prefs(c)); }

    /** Before the shop opens nobody can buy, so nobody is locked out. */
    static boolean has(SharedPreferences p) { return ORG_ID.isEmpty() || bought(p) || trialLeft(p) > 0; }

    static boolean bought(SharedPreferences p) { return !p.getString(KEY, "").isEmpty(); }

    /** What is left of the free fortnight, in ms; it starts the first time Tessel asks. */
    static long trialLeft(SharedPreferences p) {
        long now = System.currentTimeMillis(), start = p.getLong(START, 0);
        if (start == 0 || start > now) { start = now; p.edit().putLong(START, start).apply(); }
        return Math.max(0, start + TRIAL - now);
    }

    static int daysLeft(SharedPreferences p) { return (int) Math.ceil(trialLeft(p) / 86_400_000.0); }

    /** "Tessel+, 12 jours d'essai", "Tessel+ actif", "essai terminé": the settings' line. */
    static String status(Context c) {
        SharedPreferences p = prefs(c);
        if (bought(p)) return L.t("actif, merci");
        int d = daysLeft(p);
        return d > 0 ? d + L.t(d == 1 ? " jour d'essai restant" : " jours d'essai restants") : L.t("essai terminé");
    }

    // ---------- The offer ----------

    /** Opens the offer; why: the line saying which feature asked for it, or null (from the settings or the welcome). */
    static void offer(Home h, String why) {
        float dp = h.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(h);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, Math.round(4 * dp));
        if (why != null) box.addView(line(h, why, 15, Tile.accentInk, 500, 0, 12));
        String[][] gives = {
                {"bell", "Le hub au calme", "résumé à heures fixes, notifications remises à plus tard"},
                {"clock", "Temps d'écran", "limites, freins, heures de repos, bilan du soir"},
                {"contrast", "Tes couleurs", "couleur d'accent et thème clair"},
        };
        for (String[] g : gives) box.addView(give(h, g[0], L.t(g[1]), L.t(g[2]), dp));
        SharedPreferences p = prefs(h);
        String terms = L.t("Un seul paiement, pas d'abonnement, pas de compte. Le code reçu par mail est vérifié une fois, puis tout reste sur le téléphone.");
        box.addView(line(h, terms, 14, Tile.dim, 400, 14, 0));
        Sheet s = new Sheet(h).setTitle(bought(p) ? L.t("Tessel+, actif") : "Tessel+").setView(box);
        if (!bought(p)) {
            s.setPositiveButton(L.t("Acheter, ") + PRICE, (d, w) -> buy(h));
            s.setNeutralButton(L.t("J'ai un code"), (d, w) -> askKey(h));
        }
        s.setNegativeButton(bought(p) ? L.t("Fermer") : L.t("Plus tard"), null).show();
    }

    private static LinearLayout give(Home h, String icon, String title, String sub, float dp) {
        LinearLayout r = new LinearLayout(h);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Math.round(8 * dp), 0, Math.round(8 * dp));
        Today.Icon i = new Today.Icon(h, icon, true);
        i.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(Math.round(22 * dp), Math.round(22 * dp)));
        LinearLayout words = new LinearLayout(h);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Math.round(16 * dp), 0, 0, 0);
        words.addView(line(h, title, 16, Tile.ink, 600, 0, 0));
        words.addView(line(h, sub, 14, Tile.dim, 400, 2, 0));
        r.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        r.setContentDescription(title + ", " + sub);
        r.setFocusable(true);
        return r;
    }

    private static TextView line(Context c, String s, float sp, int color, int weight, int top, int bottom) {
        float dp = c.getResources().getDisplayMetrics().density;
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Ui.face(weight));
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, Math.round(top * dp), 0, Math.round(bottom * dp));
        return t;
    }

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
                        prefs(h).edit().putString(KEY, key).apply();
                        h.toast(L.t("Tessel+ activé, merci"));
                        h.refreshLive();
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
