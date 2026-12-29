package app.tessel;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * A conversation over the home, as Minimal OS's: the messages in bubbles above a "Message <name>" line, and the bar
 * becomes the field to write in. Received messages come from the conversation's notification; what is written goes to
 * the chosen app (Signal, WhatsApp or Messages) with the text ready, to be sent there.
 */
final class Chat extends LinearLayout {
    final String name, number;
    private final Home home;
    private final float dp;
    private final LinearLayout bubbles;
    private final ScrollView scroll;
    /** The conversation's reply action, when an open notification offers one. */
    private Notification.Action reply;

    Chat(Home h, String name, String number) {
        super(h);
        home = h;
        this.name = name;
        this.number = number;
        dp = h.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.BOTTOM);
        setBackgroundColor(Tile.bg);
        setClickable(true); // touches stay here, not on the home behind

        scroll = new ScrollView(h);
        scroll.setVerticalScrollBarEnabled(false);
        bubbles = new LinearLayout(h);
        bubbles.setOrientation(VERTICAL);
        bubbles.setGravity(Gravity.BOTTOM);
        scroll.addView(bubbles);
        scroll.setFillViewport(true);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(h);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, px(8), 0, 0);
        Today.Icon back = new Today.Icon(h, "back", false);
        back.setPadding(px(10), px(12), px(14), px(12));
        back.setContentDescription(L.t("Fermer la conversation"));
        back.setOnClickListener(v -> home.closeChat());
        head.addView(back, new LayoutParams(px(48), px(48)));
        TextView who = new TextView(h);
        SpannableStringBuilder s = new SpannableStringBuilder(L.t("Message "));
        s.setSpan(new ForegroundColorSpan(Tile.dim), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int at = s.length();
        s.append(name);
        s.setSpan(new android.text.style.TypefaceSpan(Ui.face(600)), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.append("  ");
        int via = s.length();
        s.append("· " + Sender.label(app()));
        s.setSpan(new ForegroundColorSpan(Tile.dim), via, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        who.setText(s);
        who.setMinHeight(px(48));
        who.setGravity(Gravity.CENTER_VERTICAL);
        who.setContentDescription(L.t("Message ") + name + L.t(" par ") + Sender.label(app()) + L.t(", changer d'appli"));
        who.setOnClickListener(v -> pickApp());
        who.setTextColor(Tile.ink);
        who.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        who.setSingleLine();
        who.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(who, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        addView(head);
        refresh();
    }

    private int px(float v) { return Math.round(v * dp); }

    /** The messages, oldest first, from the conversation's notification. */
    void refresh() {
        List<Object[]> all = new ArrayList<>(); // {text, time, out}
        reply = null;
        for (StatusBarNotification sbn : Badges.list()) {
            Notification n = sbn.getNotification();
            if (!matches(n)) continue;
            if (n.actions != null) for (Notification.Action a : n.actions)
                if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) { reply = a; break; }
            Parcelable[] msgs = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable.class);
            List<Notification.MessagingStyle.Message> list = msgs == null ? null : Notification.MessagingStyle.Message.getMessagesFromBundleArray(msgs);
            if (list != null && !list.isEmpty()) {
                for (Notification.MessagingStyle.Message m : list)
                    if (m.getSenderPerson() != null && m.getText() != null) all.add(new Object[]{m.getText().toString(), m.getTimestamp(), false});
            } else {
                CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TEXT);
                if (t != null) all.add(new Object[]{t.toString(), sbn.getPostTime(), false});
            }
        }
        all.sort((a, b) -> Long.compare((long) a[1], (long) b[1]));
        bubbles.removeAllViews();
        if (all.isEmpty()) {
            TextView none = text(reply != null ? L.t("Réponds dans la barre") : L.t("Écris dans la barre"), 14, Tile.dim);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, 0, 0, px(24));
            bubbles.addView(none, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        for (Object[] m : all) bubble((String) m[0], (long) m[1], (boolean) m[2]);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private boolean matches(Notification n) {
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (title == null) title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        if (title == null) return false;
        String t = title.toString().toLowerCase(Locale.ROOT), me = name.toLowerCase(Locale.ROOT);
        return t.equals(me) || t.startsWith(me.split(" ")[0] + " ") && me.contains(" ") && t.contains(me.split(" ")[1]) || same(t, number);
    }

    private void bubble(String text, long at, boolean out) {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(VERTICAL);
        box.setGravity(out ? Gravity.END : Gravity.START);
        box.setPadding(0, px(10), 0, 0);
        TextView b = text(text, 16, Tile.ink);
        b.setPadding(px(16), px(11), px(16), px(11));
        b.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.72f));
        GradientDrawable g = new GradientDrawable();
        // sent: the accent, faintly, over the background; received: the quiet tile
        g.setColor(out ? blend(Tile.ACCENT, Tile.bg, 0.16f) : Tile.tile);
        g.setCornerRadius(px(16));
        b.setBackground(g);
        box.addView(b);
        TextView t = text((DateUtils.isToday(at) ? "" : new SimpleDateFormat("d MMM ", L.locale()).format(new Date(at)))
                + new SimpleDateFormat(Ui.hm(), L.locale()).format(new Date(at)), 12, Tile.dim);
        t.setPadding(px(6), px(4), px(6), 0);
        box.addView(t);
        bubbles.addView(box, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private String key() { String d = number.replaceAll("[^0-9]", ""); return "msg_app_" + d.substring(Math.max(0, d.length() - 9)); }

    /** The app this conversation goes through: its own choice, else the one in the settings. */
    String app() {
        SharedPreferences p = home.getSharedPreferences("tessel", 0);
        String a = p.getString(key(), p.getString("msg_app", Sender.SMS));
        return Sender.installed(home, a) ? a : Sender.SMS;
    }

    private void pickApp() {
        List<String> keys = new ArrayList<>(), names = new ArrayList<>();
        for (String a : new String[]{Sender.SMS, Sender.SIGNAL, Sender.WHATSAPP})
            if (Sender.installed(home, a)) { keys.add(a); names.add(Sender.label(a)); }
        home.dialog().setTitle(L.t("Écrire à ") + name + L.t(" par")).setItems(names.toArray(new String[0]), (d, i) -> {
            home.getSharedPreferences("tessel", 0).edit().putString(key(), keys.get(i)).apply();
            home.reopenChat(name, number);
        }).setNegativeButton(L.t("Annuler"), null).show();
    }

    /** Opens the conversation in the chosen app with the text written in; the user sends it there. */
    void send(String text) {
        if (text.isEmpty()) return;
        home.closeChat(); // back home after, not in the conversation
        String app = app();
        if (!app.equals(Sender.SMS)) { Sender.open(home, app, number, text); return; }
        home.start(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", text), null);
    }

    /** Two phone numbers are the same when their last nine digits are (with or without the country code). */
    static boolean same(String a, String b) {
        String x = a.replaceAll("[^0-9]", ""), y = b.replaceAll("[^0-9]", "");
        if (x.length() < 6 || y.length() < 6) return false;
        return x.substring(Math.max(0, x.length() - 9)).equals(y.substring(Math.max(0, y.length() - 9)));
    }

    static int blend(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) * t + (b >> 16 & 255) * (1 - t)), g = Math.round((a >> 8 & 255) * t + (b >> 8 & 255) * (1 - t)),
                bl = Math.round((a & 255) * t + (b & 255) * (1 - t));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTextColor(color);
        return t;
    }
}
