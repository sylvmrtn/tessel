package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telephony.PhoneNumberUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.Locale;

/**
 * Hands a message to Signal, WhatsApp or Telegram: Tessel opens the conversation with the text written in, and the user sends
 * it there. Nothing is sent, copied or logged by Tessel.
 */
final class Sender {
    static final String SMS = "sms", SIGNAL = "signal", WHATSAPP = "whatsapp", TELEGRAM = "telegram";
    static final String SIGNAL_PKG = "org.thoughtcrime.securesms", WHATSAPP_PKG = "com.whatsapp", TELEGRAM_PKG = "org.telegram.messenger";
    /** The choices, in the order the settings list them. */
    static final String[] APPS = {SMS, SIGNAL, WHATSAPP, TELEGRAM};

    private Sender() {}

    static String label(String app) {
        return app.equals(SIGNAL) ? "Signal" : app.equals(WHATSAPP) ? "WhatsApp" : app.equals(TELEGRAM) ? "Telegram" : "SMS";
    }

    /** The app's package, null for SMS (the phone's own SMS app). */
    static String pkg(String app) {
        return app.equals(SIGNAL) ? SIGNAL_PKG : app.equals(WHATSAPP) ? WHATSAPP_PKG : app.equals(TELEGRAM) ? TELEGRAM_PKG : null;
    }

    static boolean installed(Home h, String app) {
        if (app.equals(SMS)) return true;
        try {
            h.getPackageManager().getPackageInfo(pkg(app), 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** "06 12 34 56 78" → "+33612345678", with the phone's country. */
    static String e164(Home h, String number) {
        String iso = h.getSystemService(android.telephony.TelephonyManager.class).getSimCountryIso();
        if (iso == null || iso.isEmpty()) iso = java.util.Locale.getDefault().getCountry(); // the phone's region, not the language Tessel speaks
        String e = PhoneNumberUtils.formatNumberToE164(number, iso.toUpperCase(Locale.ROOT));
        return e != null ? e : number.replaceAll("[^0-9+]", "");
    }

    /** "065-083-4129" → "06 50 83 41 29": a number as the phone's country writes it. */
    static String shown(Home h, String number) {
        if (number == null) return null;
        String iso = h.getSystemService(android.telephony.TelephonyManager.class).getSimCountryIso();
        if (iso == null || iso.isEmpty()) iso = java.util.Locale.getDefault().getCountry();
        // The national form ("06…"), as the number is dialled at home; a foreign one keeps its +.
        String f = PhoneNumberUtils.formatNumber(number.replaceAll("[^0-9+]", ""), iso.toUpperCase(Locale.ROOT));
        return f != null ? f : number;
    }

    /** Opens the conversation; with the island's service, writes the text in its field. Sending stays with the user. */
    static void open(Home h, String app, String number, String text) {
        String phone = e164(h, number);
        Intent open = app.equals(WHATSAPP)
                ? new Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=" + phone.replace("+", "")
                + "&text=" + Uri.encode(text))).setPackage(WHATSAPP_PKG)
                : app.equals(TELEGRAM) ? new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=" + phone.replace("+", ""))).setPackage(TELEGRAM_PKG)
                : new Intent(Intent.ACTION_VIEW, Uri.parse("https://signal.me/#p/" + phone)).setPackage(SIGNAL_PKG);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            h.startActivity(open);
        } catch (Exception e) {
            h.toast(label(app) + L.t(" ne s'ouvre pas"));
            return;
        }
        IslandService s = IslandService.self;
        if (s != null && !app.equals(WHATSAPP)) new Fill(s, pkg(app), text).step(); // WhatsApp's link already carries the text
    }

    /** Writes the text in the app's field once it shows, polled every quarter second for at most ten. */
    private static final class Fill {
        final IslandService s;
        final String pkg, text;
        final Handler main = new Handler(Looper.getMainLooper());
        final long until = System.currentTimeMillis() + 10_000;

        Fill(IslandService s, String pkg, String text) {
            this.s = s;
            this.pkg = pkg;
            this.text = text;
        }

        void step() {
            if (System.currentTimeMillis() > until) return; // not found: the conversation stays open, empty
            AccessibilityNodeInfo field = field();
            if (field != null) {
                Bundle b = new Bundle();
                b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
                field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                return;
            }
            main.postDelayed(this::step, 250);
        }

        /** The app's message field, when the app is the window in front: Signal's by its id, another's the first editable one. */
        private AccessibilityNodeInfo field() {
            for (AccessibilityWindowInfo w : s.getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive()) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || !pkg.contentEquals(r.getPackageName())) return null;
                if (!pkg.equals(SIGNAL_PKG)) return editable(r, 0);
                List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByViewId(SIGNAL_PKG + ":id/embedded_text_editor");
                return l.isEmpty() ? null : l.get(0);
            }
            return null;
        }

        private static AccessibilityNodeInfo editable(AccessibilityNodeInfo n, int depth) {
            if (n == null || depth > 30) return null;
            if (n.isEditable() && n.isVisibleToUser()) return n;
            for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo e = editable(n.getChild(i), depth + 1); if (e != null) return e; }
            return null;
        }
    }
}
