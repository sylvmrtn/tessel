package app.tessel;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel's tiles: the list of tools, their faces, states, actions and sliders. See ShadeBase.
 */
abstract class ShadeTiles extends ShadeProfiles {
    // ---------- Tools ----------

    /** Every tool: id, icon, name, the widths it may take (in columns of four), and its width when added. */
    static final Object[][] TOOLS = {
            {"internet", "globe", "Internet", new int[]{1, 2, 4}, 2},
            {"bluetooth", "bluetooth", "Bluetooth", new int[]{1, 2, 4}, 2},
            {"torch", "torch", "Lampe", new int[]{1, 2, 4}, 1},
            {"rotate", "rotate", "Rotation", new int[]{1, 2, 4}, 1},
            {"dark", "contrast", "Sombre", new int[]{1, 2, 4}, 1},
            {"settings", "settings", "Réglages", new int[]{1, 2, 4}, 1},
            {"brightness", "sun", "Luminosité", new int[]{2, 4}, 4},
            {"volume", "speaker", "Volume", new int[]{2, 4}, 4},
            {"ringer", "bell", "Sonnerie", new int[]{4}, 4},
            {"camera", "camera", "Photo", new int[]{1, 2, 4}, 1},
            {"screenshot", "screenshot", "Capture", new int[]{1, 2, 4}, 1},
            {"alarm", "alarm", "Alarmes", new int[]{1, 2, 4}, 1},
            {"timer", "timer", "Minuteur", new int[]{1, 2, 4}, 1},
            {"calc", "calc", "Calculatrice", new int[]{1, 2, 4}, 1},
            {"lock", "lock", "Verrouiller", new int[]{1, 2, 4}, 1},
            {"power", "power", "Éteindre", new int[]{1, 2, 4}, 1},
            // GrapheneOS: its profiles, the camera and microphone switches, airplane mode, the timed restart.
            {"profiles", "people", "Profils", new int[]{4}, 4},
            {"cam_block", "camera", "Caméra", new int[]{1, 2, 4}, 1},
            {"mic_block", "mic", "Micro", new int[]{1, 2, 4}, 1},
            {"airplane", "plane", "Mode avion", new int[]{1, 2, 4}, 1},
            {"reboot", "reboot", "Redémarrage", new int[]{1, 2, 4}, 1},
    };
    static final String DEFAULT = "internet:2,bluetooth:2,torch:1,rotate:1,dark:1,settings:1,brightness:4,volume:4,ringer:4,"
            + "profiles:4,cam_block:1,mic_block:1,airplane:1,reboot:1";

    static Object[] tool(String id) {
        for (Object[] t : TOOLS) if (t[0].equals(id)) return t;
        return null;
    }

    /** The tools in use, in order, as {id, width}: prefs "tools", "internet:2,torch:1,…". */
    java.util.List<String[]> tools() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String part : service.getSharedPreferences("tessel", 0).getString("tools", DEFAULT).split(",")) {
            String[] p = part.split(":");
            if (p.length == 2 && tool(p[0]) != null && here(p[0])) out.add(p);
        }
        return out;
    }

    /** Auto reboot is GrapheneOS's own: elsewhere the tool has nothing to show nor change. */
    boolean here(String id) { return !id.equals("reboot") || Health.graphene(service); }

    void save(java.util.List<String[]> list) {
        StringBuilder b = new StringBuilder();
        for (String[] p : list) b.append(b.length() > 0 ? "," : "").append(p[0]).append(':').append(p[1]);
        service.getSharedPreferences("tessel", 0).edit().putString("tools", b.toString()).apply();
        redraw();
    }

    /** The tools in rows of four columns: a tool that doesn't fit what is left of a row starts the next one. */
    /** The tiles' names and the wide tiles' states, each set brought to one size once laid out (Ui.sameSize). */
    private final java.util.List<TextView> names = new java.util.ArrayList<>(), states = new java.util.ArrayList<>();

    View grid(java.util.List<String[]> list) {
        names.clear();
        states.clear();
        LinearLayout rows = new LinearLayout(ui);
        rows.setOrientation(LinearLayout.VERTICAL);
        int unit = unit(), gap = px(8), col = COLS;
        LinearLayout row = null;
        for (int k = 0; k < list.size(); k++) {
            int span = Math.max(1, Math.min(COLS, Integer.parseInt(list.get(k)[1])));
            if (col + span > COLS) {
                row = new LinearLayout(ui);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rl.bottomMargin = gap;
                rows.addView(row, rl);
                col = 0;
            }
            View v = editing ? editable(list, k, span) : face(list.get(k)[0], span);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(span * unit + (span - 1) * gap, px(ROW));
            if (col > 0) lp.leftMargin = gap;
            row.addView(v, lp);
            col += span;
            if (!editing) {
                String id = list.get(k)[0];
                Ui.longClick(v, x -> {
                    longPress(id);
                    return true;
                });
                Ui.hold(v, false);
                Ui.action(v, L.t("Plus d'actions"), () -> longPress(id));
            }
        }
        Ui.sameSize(names, rows);
        Ui.sameSize(states, rows);
        return rows;
    }

    /** A round button in Tessel's way: outlined with the floating edge; on, the accent disc. */
    View button(String icon, boolean lit, int size, View.OnClickListener go) {
        Today.Icon b = new Today.Icon(ui, icon, false);
        b.tint = lit ? Tile.onAccent : Tile.ink;
        int pad = size * 3 / 10;
        b.setPadding(pad, pad, pad, pad);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(lit ? Tile.ACCENT : Tile.bg);
        if (!lit) g.setStroke(Math.round(1.5f * dp), Tile.edge);
        b.setBackground(lit || !Tile.soft ? g : Tile.outline(px(99), 0));
        if (go != null) b.setOnClickListener(go);
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return b;
    }

    /** A switch's state for the popup: true, false, or null when it has none. */
    Boolean on(String id) {
        switch (id) {
            case "internet": return wifiOn();
            case "bluetooth": return btOn();
            case "torch": return torch;
            case "rotate": return rotation();
            case "dark": return dark();
            case "airplane": return airplane();
            case "cam_block": return camBlocked;
            case "mic_block": return micBlocked;
            default: return null;
        }
    }

    /** What a long press offers beyond the tap, as {label, icon, Runnable, on}: on is null for a plain action. */
    java.util.List<Object[]> actions(String id) {
        java.util.List<Object[]> out = new java.util.ArrayList<>();
        java.util.function.BiConsumer<String[], Intent> go = (li, i) -> out.add(new Object[]{li[0], li[1], (Runnable) () -> start(i), null});
        android.content.ContentResolver cr = service.getContentResolver();
        switch (id) {
            case "internet":
                out.add(new Object[]{"Mode avion", "plane", (Runnable) () -> shortcut("airplane"), airplane()});
                out.add(new Object[]{"Wi-Fi", "wifi", (Runnable) () -> shortcut("internet"), wifiOn()});
                go.accept(new String[]{L.t("Réseaux"), "settings"}, new Intent(Settings.ACTION_WIFI_SETTINGS));
                go.accept(new String[]{L.t("Réseau mobile"), "signal"}, new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
                break;
            case "bluetooth": go.accept(new String[]{"Appareils", "bluetooth"}, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case "brightness": {
                boolean auto = sys(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1;
                out.add(new Object[]{"Auto", "auto", (Runnable) () -> putSystem(Settings.System.SCREEN_BRIGHTNESS_MODE, auto ? 0 : 1), auto});
                // Android's Night Light (iOS's Night Shift): a secure setting, so through Shizuku; without it, Android's page.
                boolean night = secure("night_display_activated") == 1;
                out.add(new Object[]{"Lumière nocturne", "moon", (Runnable) () -> {
                    if (Shell.ready()) Shell.run("settings put secure night_display_activated " + (night ? 0 : 1), null);
                    else start(new Intent("android.settings.NIGHT_DISPLAY_SETTINGS"));
                }, night});
                out.add(new Object[]{"Sombre", "contrast", (Runnable) () -> shortcut("dark"), dark()});
                go.accept(new String[]{"Affichage", "settings"}, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                break;
            }
            case "volume": case "ringer": {
                android.media.AudioManager am = service.getSystemService(android.media.AudioManager.class);
                android.app.NotificationManager nm = service.getSystemService(android.app.NotificationManager.class);
                boolean dnd = nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
                boolean vib = !dnd && am.getRingerMode() == android.media.AudioManager.RINGER_MODE_VIBRATE;
                out.add(new Object[]{"Vibreur", "vibrate", (Runnable) () -> ring(vib ? "sound" : "vibrate", am, nm), vib});
                out.add(new Object[]{"Ne pas déranger", "bellslash", (Runnable) () -> ring(dnd ? "sound" : "dnd", am, nm), dnd});
                go.accept(new String[]{"Son", "settings"}, new Intent(Settings.ACTION_SOUND_SETTINGS));
                break;
            }
            case "rotate": case "dark": go.accept(new String[]{"Affichage", "settings"}, new Intent(Settings.ACTION_DISPLAY_SETTINGS)); break;
            case "settings":
                go.accept(new String[]{"Batterie", "power"}, new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
                go.accept(new String[]{"Stockage", "folder"}, new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
                go.accept(new String[]{L.t("Sécurité"), "lock"}, new Intent(Settings.ACTION_SECURITY_SETTINGS));
                break;
            case "camera": go.accept(new String[]{L.t("Vidéo"), "video"}, new Intent(android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA)); break;
            case "alarm": go.accept(new String[]{"Nouvelle", "plus"}, new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)); break;
            case "timer":
                for (int min : new int[]{5, 10, 25})
                    go.accept(new String[]{min + " min", "timer"}, new Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                            .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, min * 60).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true));
                break;
            case "cam_block": case "mic_block": go.accept(new String[]{L.t("Confidentialité"), "eye-off"}, new Intent(Settings.ACTION_PRIVACY_SETTINGS)); break;
            case "airplane": go.accept(new String[]{L.t("Réseau"), "signal"}, new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); break;
            case "reboot": go.accept(new String[]{L.t("Sécurité"), "lock"}, new Intent(Settings.ACTION_SECURITY_SETTINGS)); break;
            default: break;
        }
        return out;
    }

    /** Brightness's or the media volume's slider, for its tile or the popup. */
    Fill slider(String id) {
        if (id.equals("brightness")) {
            int bright = sys(Settings.System.SCREEN_BRIGHTNESS, 128);
            // Perceived brightness: the slider's half is a quarter of the light, as Android's own slider.
            return new Fill("sun", L.t("Luminosité"), (float) Math.sqrt(bright / 255f),
                    x -> putSystem(Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.round(255 * x * x))));
        }
        android.media.AudioManager am = service.getSystemService(android.media.AudioManager.class);
        int stream = android.media.AudioManager.STREAM_MUSIC, max = am.getStreamMaxVolume(stream);
        return new Fill("speaker", "Volume", am.getStreamVolume(stream) / (float) max, x -> {
            am.setStreamVolume(stream, Math.round(x * max), 0);
            return true;
        });
    }

    /** A tool as it works: a button (icon, name and state), a slider filling its tile, the ringer's modes, or the profiles. */
    View face(String id, int span) {
        Object[] t = tool(id);
        switch (id) {
            case "brightness": {
                boolean auto = sys(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1;
                Fill f = slider(id);
                if (span == 4) f.pill("Auto", auto, () -> {
                    if (putSystem(Settings.System.SCREEN_BRIGHTNESS_MODE, auto ? 0 : 1)) redraw();
                });
                return f;
            }
            case "volume": return slider(id);
            case "ringer": return ringer(service.getSystemService(android.media.AudioManager.class));
            case "profiles": return profiles();
        }
        boolean lit = id.equals("internet") && wifiOn() || id.equals("bluetooth") && btOn() || id.equals("rotate") && rotation()
                || id.equals("dark") && dark() || id.equals("airplane") && airplane();
        // The accent fill is kept for what should catch the eye: a light on, a sensor cut off.
        boolean loud = id.equals("torch") && torch || id.equals("cam_block") && Boolean.TRUE.equals(camBlocked)
                || id.equals("mic_block") && Boolean.TRUE.equals(micBlocked);
        String state = state(id);
        String iconName = id.equals("cam_block") && loud ? "camera-off" : id.equals("mic_block") && loud ? "mic-off" : (String) t[1];
        int ink = loud ? Tile.onAccent : Tile.ink;
        LinearLayout b = new LinearLayout(ui);
        GradientDrawable bg = Tile.outline(px(18), loud ? Tile.ACCENT : lit ? plate() : 0);
        b.setBackground(bg);
        Today.Icon icon = new Today.Icon(ui, iconName, false);
        icon.tint = loud ? Tile.onAccent : lit ? Tile.accentInk : Tile.ink; // on: the lighter plate and a red icon; the sound modes and profiles stay ink
        TextView name = text(L.t((String) t[2]), span == 1 ? 12.5f : 15, ink);
        name.setTypeface(Ui.face(span == 1 ? 500 : 600));
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (span == 1) {
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(px(4), 0, px(4), 0);
            b.addView(icon, new LinearLayout.LayoutParams(px(24), px(24)));
            name.setPadding(0, px(6), 0, 0);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            name.setSingleLine(false);
            name.setMaxLines(1);
            name.setEllipsize(null);
            name.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP);
            names.add(name);
            b.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(22)));
        } else {
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(px(16), 0, 0, 0);
            b.addView(icon, new LinearLayout.LayoutParams(px(24), px(24)));
            LinearLayout words = new LinearLayout(ui);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(px(12), 0, px(8), 0);
            words.addView(name);
            if (state != null) {
                TextView st = text(state, 12.5f, loud ? Tile.onAccent : Tile.dim);
                st.setMaxLines(1); // a long Wi-Fi name shrinks to show whole, cut only past 10 sp
                st.setEllipsize(android.text.TextUtils.TruncateAt.END);
                st.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, TypedValue.COMPLEX_UNIT_SP);
                states.add(st);
                words.addView(st, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(18)));
            }
            b.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            Intent more = more(id);
            if (more != null && Shell.ready()) { // the tap switches; this end opens Android's page
                Today.Icon go = new Today.Icon(ui, "next", false);
                go.tint = loud ? Tile.onAccent : Tile.dim;
                go.setPadding(px(14), px(22), px(14), px(22));
                go.setContentDescription(L.t("Réglages ") + L.t((String) t[2]));
                go.setOnClickListener(v -> start(more));
                b.addView(go, new LinearLayout.LayoutParams(px(48), LinearLayout.LayoutParams.MATCH_PARENT));
            } else b.setPaddingRelative(px(16), 0, px(12), 0);
        }
        b.setContentDescription(L.t((String) t[2]) + (state != null && !switchable(id) ? ", " + state : ""));
        if (switchable(id)) {
            boolean on = id.equals("cam_block") || id.equals("mic_block") ? !loud : lit || loud;
            b.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.Switch.class.getName());
                    info.setCheckable(true);
                    info.setChecked(on);
                }
            });
        }
        b.setOnClickListener(v -> { Ui.done(v); shortcut(id); });
        return b;
    }

    static boolean switchable(String id) {
        switch (id) {
            case "internet": case "bluetooth": case "torch": case "rotate": case "dark": case "airplane": case "cam_block": case "mic_block": return true;
            default: return false;
        }
    }

    /** The line under a tool's name in M and L. */
    String state(String id) {
        switch (id) {
            case "internet": return !wifiOn() ? L.t("Wi-Fi désactivé") : ssid != null ? ssid : L.t("Wi-Fi activé");
            case "bluetooth": return btOn() ? L.t("Activé") : L.t("Désactivé");
            case "torch": return torch ? L.t("Allumée") : L.t("Éteinte");
            case "rotate": return rotation() ? L.t("Automatique") : L.t("Bloquée");
            case "dark": return dark() ? L.t("Activé") : L.t("Désactivé");
            case "airplane": return airplane() ? L.t("Activé") : L.t("Désactivé");
            case "cam_block": return camBlocked == null ? L.t("Shizuku requis") : camBlocked ? L.t("Coupée pour toutes les applis") : L.t("Autorisée");
            case "mic_block": return micBlocked == null ? L.t("Shizuku requis") : micBlocked ? L.t("Coupé pour toutes les applis") : L.t("Autorisé");
            case "reboot": return rebootHours == null ? L.t("Sécurité de GrapheneOS") : rebootHours == 0 ? L.t("Désactivé") : L.t("après ") + rebootHours + L.t(" h verrouillé");
            default: return null;
        }
    }

    /** Android's own page for a tool that switches in place. */
    static Intent more(String id) {
        switch (id) {
            case "internet": return new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
            case "bluetooth": return new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            case "airplane": return new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
            case "cam_block": case "mic_block": return new Intent(Settings.ACTION_PRIVACY_SETTINGS);
            default: return null;
        }
    }

    /**
     * A slider that is its whole tile: the level fills it from the left, the icon inside, the value on the right. A drag
     * moves it from where it was (a finger never makes it jump); a tap sets it where it lands. change returns false when
     * it could not apply (a permission was asked).
     */
    final class Fill extends FrameLayout {
        private float level;
        private final java.util.function.Predicate<Float> change;
        private final TextView value;
        private final String name;
        private float x0, from;
        private boolean moved, vertical, across;
        private float y0;
        private final Today.Icon icon;
        /** A slider takes its own touches, so it times its long press itself (to open the popup). */
        private final Runnable held = () -> { moved = true; performLongClick(); };

        Fill(String icon, String name, float level, java.util.function.Predicate<Float> change) {
            super(ui);
            this.level = Math.max(0, Math.min(1, level));
            this.change = change;
            this.name = name;
            setWillNotDraw(false);
            GradientDrawable bg = Tile.outline(px(18), 0);
            setBackground(bg);
            setClipToOutline(true);
            Today.Icon i = new Today.Icon(ui, icon, false);
            this.icon = i;
            LayoutParams il = new LayoutParams(px(24), px(24), Gravity.START | Gravity.CENTER_VERTICAL);
            il.leftMargin = px(16);
            addView(i, il);
            value = text("", 14, Tile.ink);
            value.setTypeface(Ui.face(600));
            LayoutParams vl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
            vl.rightMargin = px(16);
            addView(value, vl);
            show();
            setContentDescription(name);
            setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.SeekBar.class.getName());
                    info.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(
                            android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, Math.round(Fill.this.level * 100)));
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                }

                @Override public boolean performAccessibilityAction(View host, int action, android.os.Bundle args) {
                    if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { set(Fill.this.level + 0.1f); return true; }
                    if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) { set(Fill.this.level - 0.1f); return true; }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
        }

        /** A small lit word inside the tile's end, such as Luminosité's "Auto". */
        void pill(String word, boolean on, Runnable go) {
            TextView p = text(word, 13, on ? Tile.accentInk : Tile.dim);
            p.setTypeface(Ui.face(600));
            p.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(14));
            g.setColor(on ? plate() : Tile.bg);
            g.setStroke(Math.max(1, px(1)), on ? Tile.accentInk : Tile.line);
            p.setBackground(new android.graphics.drawable.InsetDrawable(g, 0, px(16), 0, px(16)));
            p.setPadding(px(14), 0, px(14), 0); // after the background, which resets it
            p.setContentDescription(word + " " + name.toLowerCase());
            p.setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.Switch.class.getName());
                    info.setCheckable(true);
                    info.setChecked(on);
                }
            });
            p.setOnClickListener(v -> { Ui.done(v); go.run(); });
            LayoutParams pl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.END);
            pl.rightMargin = px(10);
            addView(p, pl);
            ((LayoutParams) value.getLayoutParams()).rightMargin = px(84);
        }

        private void show() { value.setText(Math.round(level * 100) + " %"); invalidate(); }

        /** The popup's tall slider, filling from the bottom: the value on top, the icon at the foot. */
        void vertical() {
            vertical = true;
            GradientDrawable g = new GradientDrawable();
            g.setColor(Tile.bg);
            g.setCornerRadius(px(36));
            g.setStroke(Math.round(1.5f * dp), Tile.edge); // it floats, as the card under it
            setBackground(Tile.soft ? Tile.outline(px(36), 0) : g);
            LayoutParams il = new LayoutParams(px(30), px(30), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            il.bottomMargin = px(22);
            icon.setLayoutParams(il);
            LayoutParams vl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            vl.topMargin = px(20);
            value.setLayoutParams(vl);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        }

        private void set(float to) {
            to = Math.max(0, Math.min(1, to));
            if (to == level) return;
            float was = level;
            level = to;
            if (!change.test(to)) level = was;
            else if ((int) (was * 10) != (int) (level * 10) || level == 0 || level == 1) // a notch every 10 %, firmer at the ends
                Ui.buzz(this, level == 0 || level == 1 ? android.view.HapticFeedbackConstants.SEGMENT_TICK
                        : android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
            show();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            android.graphics.Paint p = new android.graphics.Paint();
            p.setColor(Tile.mix(Tile.ink, Tile.bg, 0.24f)); // the same grey fill as the small sliders
            if (vertical) c.drawRect(0, getHeight() * (1 - level), getWidth(), getHeight(), p);
            else c.drawRect(0, 0, getWidth() * level, getHeight(), p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false; // while editing, the tile around it takes the touch
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true); // a slider keeps its finger: no scroll, no close
                    x0 = vertical ? -e.getY() : e.getX();
                    y0 = e.getY();
                    from = level;
                    moved = false;
                    across = false;
                    if (isLongClickable()) postDelayed(held, android.view.ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float at = vertical ? -e.getY() : e.getX();
                    // A finger passing over a small slider on its way up or down: not a setting, so it changes nothing.
                    if (!vertical && !moved && Math.abs(e.getY() - y0) > px(10) && Math.abs(e.getY() - y0) > Math.abs(at - x0)) {
                        across = true;
                        removeCallbacks(held);
                    }
                    if (across) return true;
                    if (Math.abs(at - x0) > px(4)) { moved = true; removeCallbacks(held); }
                    if (moved) set(from + (at - x0) / (vertical ? getHeight() : getWidth()));
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    removeCallbacks(held);
                    if (!moved && !across) set(vertical ? 1 - e.getY() / getHeight() : e.getX() / getWidth());
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(held);
                    return true;
            }
            return true;
        }
    }
}
