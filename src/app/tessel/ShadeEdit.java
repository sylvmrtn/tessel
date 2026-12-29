package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel's editing: moving, sizing and adding tiles, and the shortcuts. See ShadeBase.
 */
abstract class ShadeEdit extends ShadePopup {
    /**
     * A tool while editing: drawn as it is but inert, a "−" in its corner to take it away, its size (S, M, L) in the
     * top right, which a tap changes; a long press lifts it to be dropped on another tool's place.
     */
    View editable(java.util.List<String[]> list, int k, int span) {
        String id = list.get(k)[0];
        Object[] t = tool(id);
        int[] sizes = (int[]) t[3];
        FrameLayout f = new FrameLayout(ui);
        View face = face(id, span);
        disable(face);
        face.setAlpha(0.55f);
        f.addView(face, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        f.setForeground(Tile.ring(px(18), 0));

        Today.Icon minus = new Today.Icon(ui, "minus", false);
        minus.tint = Tile.onAccent;
        minus.setPadding(px(5), px(5), px(5), px(5));
        GradientDrawable mb = new GradientDrawable();
        mb.setShape(GradientDrawable.OVAL);
        mb.setColor(Tile.ACCENT);
        mb.setStroke(px(2), Tile.bg);
        minus.setBackground(mb);
        minus.setContentDescription(L.t("Retirer ") + L.t((String) t[2]));
        minus.setOnClickListener(v -> { list.remove(k); save(list); });
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(px(28), px(28), Gravity.TOP | Gravity.START);
        ml.setMargins(px(4), px(4), 0, 0);
        f.addView(minus, ml);

        Runnable resize = () -> {
            int at = 0;
            for (int i = 0; i < sizes.length; i++) if (sizes[i] == span) at = i;
            list.get(k)[1] = String.valueOf(sizes[(at + 1) % sizes.length]);
            save(list);
        };
        String sizeName = span == 1 ? "petite" : span == 2 ? "moyenne" : "grande";
        f.setContentDescription(L.t((String) t[2]) + L.t(", taille ") + sizeName);
        if (sizes.length > 1) {
            f.setOnClickListener(v -> resize.run());
            Ui.action(f, L.t("Changer la taille"), resize);
        }
        if (k > 0) Ui.action(f, L.t("Avancer"), () -> { list.add(k - 1, list.remove(k)); save(list); });
        if (k < list.size() - 1) Ui.action(f, L.t("Reculer"), () -> { list.add(k + 1, list.remove(k)); save(list); });

        // Drag to reorder: the lifted tool goes to the place of the one it is dropped on.
        Ui.longClick(f, v -> {
            v.startDragAndDrop(android.content.ClipData.newPlainText("tool", id), new View.DragShadowBuilder(v), k, 0);
            v.setAlpha(0.3f);
            return true;
        });
        Ui.hold(f, false);
        f.setOnDragListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED: return true;
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    if (!Integer.valueOf(k).equals(e.getLocalState())) f.setForeground(ring());
                    return true;
                case android.view.DragEvent.ACTION_DRAG_EXITED:
                    f.setForeground(Tile.ring(px(18), 0));
                    return true;
                case android.view.DragEvent.ACTION_DROP: {
                    int from = (Integer) e.getLocalState();
                    if (from != k) { list.add(k, list.remove(from)); save(list); }
                    return true;
                }
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    v.setAlpha(1);
                    if (!e.getResult()) redraw(); // dropped outside: everything back as it was
                    return true;
            }
            return false;
        });
        return f;
    }

    private static void disable(View v) {
        v.setClickable(false);
        v.setLongClickable(false);
        v.setEnabled(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (v instanceof android.view.ViewGroup)
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) disable(((android.view.ViewGroup) v).getChildAt(i));
    }

    /** While editing: the tools not in use, to add (at the end, in their usual width), and a way back to the original set. */
    View shelf(java.util.List<String[]> list) {
        LinearLayout out = new LinearLayout(ui);
        out.setOrientation(LinearLayout.VERTICAL);
        out.setPadding(0, px(12), 0, 0);
        TextView hint = text(L.t("Touche pour la taille, maintiens pour déplacer"), 13, Tile.dim);
        hint.setPadding(px(4), 0, px(4), px(12));
        out.addView(hint);
        if (!service.getSharedPreferences("tessel", 0).getString("tools", DEFAULT).equals(DEFAULT)) {
            TextView reset = text(L.t("Outils d'origine"), 15, Tile.accentInk);
            reset.setTypeface(Ui.face(600));
            reset.setGravity(Gravity.CENTER_VERTICAL);
            reset.setMinHeight(px(48));
            reset.setPadding(px(4), 0, px(4), 0);
            reset.setOnClickListener(v -> {
                service.getSharedPreferences("tessel", 0).edit().remove("tools").apply();
                redraw();
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rl.bottomMargin = px(12);
            out.addView(reset, rl);
        }
        java.util.List<Object[]> spare = new java.util.ArrayList<>();
        for (Object[] t : TOOLS) {
            boolean used = false;
            for (String[] p : list) used |= p[0].equals(t[0]);
            if (!used && here((String) t[0])) spare.add(t);
        }
        if (!spare.isEmpty()) {
            TextView h = text(L.t("Ajouter"), 20, Tile.ink);
            h.setTypeface(Ui.face(700));
            h.setPadding(px(4), 0, 0, px(10));
            out.addView(h);
            int unit = unit(), gap = px(8);
            LinearLayout row = null;
            for (int k = 0; k < spare.size(); k++) {
                Object[] t = spare.get(k);
                if (k % COLS == 0) {
                    row = new LinearLayout(ui);
                    LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rl.bottomMargin = gap;
                    out.addView(row, rl);
                }
                LinearLayout b = new LinearLayout(ui);
                b.setOrientation(LinearLayout.VERTICAL);
                b.setGravity(Gravity.CENTER);
                b.setPadding(px(4), 0, px(4), 0);
                b.setBackground(Tile.outline(px(18), 0));
                Today.Icon icon = new Today.Icon(ui, (String) t[1], false);
                icon.tint = Tile.dim;
                b.addView(icon, new LinearLayout.LayoutParams(px(22), px(22)));
                TextView n = text(L.t((String) t[2]), 11.5f, Tile.dim);
                n.setSingleLine();
                n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                n.setPadding(0, px(6), 0, 0);
                n.setGravity(Gravity.CENTER_HORIZONTAL);
                b.addView(n);
                b.setContentDescription(L.t("Ajouter ") + L.t((String) t[2]));
                b.setOnClickListener(v -> { list.add(new String[]{(String) t[0], String.valueOf(t[4])}); save(list); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(unit, px(ROW));
                if (k % COLS > 0) lp.leftMargin = gap;
                row.addView(b, lp);
            }
        }
        return out;
    }

    void shortcut(String what) {
        switch (what) {
            case "internet": flip(what, "cmd wifi set-wifi-enabled " + (wifiOn() ? "disabled" : "enabled")); break;
            case "bluetooth": flip(what, "cmd bluetooth_manager " + (btOn() ? "disable" : "enable")); break;
            case "airplane": flip(what, "cmd connectivity airplane-mode " + (airplane() ? "disable" : "enable")); break;
            case "cam_block": flip(what, "cmd sensor_privacy " + (Boolean.TRUE.equals(camBlocked) ? "disable" : "enable") + " " + me() + " camera"); break;
            case "mic_block": flip(what, "cmd sensor_privacy " + (Boolean.TRUE.equals(micBlocked) ? "disable" : "enable") + " " + me() + " microphone"); break;
            case "reboot": start(new Intent(Settings.ACTION_SECURITY_SETTINGS)); break; // GrapheneOS keeps it under Security
            case "rotate":
                if (putSystem(Settings.System.ACCELEROMETER_ROTATION, rotation() ? 0 : 1)) redraw();
                break;
            case "settings": start(new Intent(Settings.ACTION_SETTINGS)); break;
            case "camera": start(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); break;
            case "alarm": start(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case "timer": start(new Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS)); break;
            case "calc": start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)); break;
            // Android's own actions, once the panel is out of the way (else the capture would show it).
            case "screenshot": global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT); break;
            case "lock": global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN); break;
            case "power": global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG); break;
            case "dark":
                // Tessel's theme at once; the whole phone's too when Shizuku may switch it.
                boolean night = !dark();
                if (Shell.ready() && service.getSharedPreferences("tessel", 0).getString("theme", "auto").equals("auto")) {
                    // "Auto" stays: the phone switches, and Tessel follows it when its configuration changes.
                    Shell.run("cmd uimode night " + (night ? "yes" : "no"), null);
                    break;
                }
                service.getSharedPreferences("tessel", 0).edit().putString("theme", night ? "dark" : "light").commit();
                if (Shell.ready()) Shell.run("cmd uimode night " + (night ? "yes" : "no"), null);
                Tile.theme(service);
                if (Tile.onTheme != null) Tile.onTheme.run();
                reopen();
                break;
            case "torch":
                if (torchId == null) { toast(L.t("Ce téléphone n'a pas de lampe")); return; }
                try {
                    torch = !torch;
                    service.getSystemService(CameraManager.class).setTorchMode(torchId, torch);
                } catch (CameraAccessException | RuntimeException e) {
                    toast(L.t("La lampe ne répond pas"));
                }
                redraw();
                break;
        }
    }

    /** Switches in place through Shizuku, then reads the state again; without it, Android's own page. */
    private void flip(String id, String cmd) {
        if (!Shell.ready()) { start(more(id)); return; }
        Shell.run(cmd, () -> root.postDelayed(() -> { probe(); later(); }, 500));
    }
}
