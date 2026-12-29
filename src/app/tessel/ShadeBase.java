package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel, in layers (ShadeBase, ShadeSystem, ShadeProfiles, ShadeTiles, ShadePopup, ShadeEdit, then
 * Shade), each extending the one before. This one holds what they share and, at the end, the methods they call that are
 * written in a layer above. Fields the constructor sets once are not final: they live in the layers.
 */
abstract class ShadeBase {
    AccessibilityService service;
    WindowManager wm;
    float dp;
    FrameLayout root;
    /** The service in Tessel's theme: its views get Geist like the home's. */
    android.content.Context ui;
    LinearLayout foot, box;
    android.widget.ScrollView scroll;
    boolean open, torch, editing;
    String torchId;
    /** Runs when the panel opens or closes: the service hides its top strip meanwhile. */
    Runnable onToggle;

    int px(float v) { return Math.round(v * dp); }
    static final int COLS = 4, ROW = 68;

    /** A global setting, 0 when Android won't let an app read it (GrapheneOS protects some: never crash the panel on one). */
    int global(String key) {
        try {
            return Settings.Global.getInt(service.getContentResolver(), key, 0);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** A lit tool's plate: a step lighter than the tile, so "on" reads without a block of red. */
    int plate() { return Tile.mix(Tile.ink, Tile.bg, 0.16f); }

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(ui);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLetterSpacing(Ui.tracking(sp)); // Geist set tighter as it grows
        t.setTypeface(Ui.face(400));
        return t;
    }

    /** Whether Tessel is drawn dark: its own setting, else Android's theme. */
    boolean dark() { return Tile.theme(service); }

    void global(int action) {
        hide();
        root.postDelayed(() -> service.performGlobalAction(action), Ui.T_CLOSE + 250);
    }

    void start(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            service.startActivity(i);
        } catch (RuntimeException e) {
            toast(L.t("Aucune appli ne peut l'ouvrir"));
            return;
        }
        hide();
    }

    void toast(String s) {
        android.widget.Toast.makeText(service, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ---------- Called here, written in a part above ----------

    abstract void show();
    abstract void reopen();
    abstract void hide();
    abstract void hide(float velocity);
    abstract void redraw();
    abstract void longPress(String id);
    abstract Boolean on(String id);
    abstract View editable(java.util.List<String[]> list, int k, int span);
    abstract void shortcut(String what);
    abstract GradientDrawable panel();
}
