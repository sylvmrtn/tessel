package app.tessel;

import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel's popup: a tile held open with its actions. See ShadeBase.
 */
abstract class ShadePopup extends ShadeTiles {
    /** The popup a long press opens over the panel (as iOS's Control Center), or null. The pencil still edits the tools. */
    View pop;

    /**
     * A long-pressed tool, as on iOS: the panel blurs and dims, a card comes up in the middle with the tool (a tall
     * slider for brightness and volume) and its actions, one per line, then "Modifier les outils". A tap outside closes.
     */
    private void popup(String id) { popup(id, true); }

    /** A long press: the popup when the tool has more to offer than "Modifier", else straight to editing. */
    void longPress(String id) {
        if (id.equals("brightness") || id.equals("volume") || !actions(id).isEmpty()) popup(id);
        else { editing = true; redraw(); }
    }

    private String popId;

    private void popup(String id, boolean animate) {
        if (pop != null) return;
        Object[] t = tool(id);
        String name = t == null ? id : L.t((String) t[2]);
        FrameLayout dim = new FrameLayout(ui);
        dim.setBackgroundColor(Tile.bg & 0x00FFFFFF | 0x99000000);
        dim.setOnClickListener(v -> closePop());
        dim.setContentDescription(L.t("Fermer")); // TalkBack: found by touching outside the card
        LinearLayout col = new LinearLayout(ui);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setOnClickListener(v -> closePop()); // any tap off a button closes, beside them included
        col.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // The tool, large: a tall slider, or its icon on a round plate (lit as its tile is).
        Fill big = id.equals("brightness") || id.equals("volume") ? slider(id) : null;
        if (big != null) {
            big.vertical();
            col.addView(big, new LinearLayout.LayoutParams(px(132), px(340)));
        } else if (t != null) {
            // Internet's switches are its buttons (airplane, Wi-Fi): its large globe only shows the state.
            boolean flips = switchable(id) && !id.equals("internet");
            boolean lit = switchable(id) && Boolean.TRUE.equals(on(id));
            View hero = button((String) t[1], lit, px(96), flips ? v -> { shortcut(id); refreshPop(); } : null);
            String st0 = state(id);
            hero.setContentDescription(name + (st0 != null ? ", " + st0 : "") + (flips ? L.t(", toucher pour changer") : ""));
            if (!flips) hero.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the title says it
            col.addView(hero);
        }
        TextView label = text(name.toLowerCase(L.locale()), 26, Tile.ink); // as "outils", "hub"
        label.setTypeface(Ui.face(700));
        label.setPadding(0, px(16), 0, 0);
        label.setGravity(Gravity.CENTER);
        col.addView(label);
        String st = big == null ? state(id) : null;
        TextView sub = text(st == null ? "" : st, 14, Tile.dim);
        sub.setVisibility(st == null ? View.GONE : View.VISIBLE);
        sub.setGravity(Gravity.CENTER);
        col.addView(sub);
        // Its actions as round buttons, four to a row, the name under each; a switch lit in the accent while on.
        java.util.List<Object[]> acts = actions(id);
        acts.add(new Object[]{"Modifier", "pencil", (Runnable) () -> { closePop(); editing = true; redraw(); }, null});
        LinearLayout grid = new LinearLayout(ui);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, px(26), 0, 0);
        LinearLayout row = null;
        for (int k = 0; k < acts.size(); k++) {
            if (k % 4 == 0) {
                row = new LinearLayout(ui);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                grid.addView(row);
            }
            Object[] a = acts.get(k);
            Boolean on = (Boolean) a[3];
            LinearLayout cell = new LinearLayout(ui);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, 0, 0, px(14));
            View b = button((String) a[1], Boolean.TRUE.equals(on), px(60), v -> {
                Ui.done(v);
                ((Runnable) a[2]).run();
                if (on != null) refreshPop(); // a switch: shown as it now is
            });
            b.setContentDescription(L.t((String) a[0]) + (on == null ? "" : on ? L.t(", activé") : L.t(", désactivé")));
            cell.addView(b);
            TextView w = text(L.t((String) a[0]), 12, Tile.ink);
            w.setGravity(Gravity.CENTER);
            w.setMaxLines(2);
            w.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP); // large font sizes: smaller, not cut
            w.setPadding(0, px(6), 0, 0);
            w.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(w, new LinearLayout.LayoutParams(px(78), LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(cell);
        }
        col.addView(grid);
        dim.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        pop = dim;
        popId = id;
        root.addView(dim);
        scroll.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(px(18), px(18), android.graphics.Shader.TileMode.CLAMP));
        if (!animate) return;
        dim.setAlpha(0);
        dim.animate().alpha(1).setDuration(Ui.T_FADE).start();
        col.setScaleX(0.86f);
        col.setScaleY(0.86f);
        col.animate().scaleX(1).scaleY(1).setDuration(Ui.T_OPEN).setInterpolator(Ui.SPRING).start();
        col.announceForAccessibility(name + L.t(", actions"));
    }

    /** The popup drawn again where it is (a switch changed); again a moment later for what changes through Shizuku. */
    private void refreshPop() {
        String id = popId;
        Runnable again = () -> {
            if (pop == null || !id.equals(popId)) return;
            root.removeView(pop);
            pop = null;
            popup(id, false);
        };
        again.run();
        root.postDelayed(again, 700);
    }

    void closePop() {
        View p = pop;
        if (p == null) return;
        pop = null;
        scroll.setRenderEffect(null);
        p.animate().alpha(0).setDuration(Ui.T_FADE).withEndAction(() -> root.removeView(p)).start();
        redraw(); // the small slider follows the big one
    }
}
