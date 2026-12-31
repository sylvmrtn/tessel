package app.tessel;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Tessel's one tab style: small caps sharing the width, the open one in ink over an accent underline. */
final class Tabs {
    private Tabs() {}

    static View make(Context c, String[] names, String open, java.util.function.Consumer<String> pick) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(c);
        for (String n : names) {
            boolean on = n.equals(open);
            LinearLayout t = new LinearLayout(c);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView l = new TextView(c);
            l.setText(L.t(shown(n))); // as written, like the hub's tabs: no tracked capitals
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            l.setTextColor(on ? Tile.ink : Tile.dim);
            l.setTypeface(Ui.face(on ? 700 : 500));
            l.setMaxLines(1);
            l.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
            l.setGravity(Gravity.CENTER);
            int p = Math.round(4 * dp);
            l.setPadding(p, Math.round(14 * dp), p, Math.round(12 * dp)); // a 48 dp tall target
            t.addView(l, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            View bar = new View(c);
            bar.setBackgroundColor(on ? Tile.ACCENT : 0);
            t.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(2 * dp)));
            t.setContentDescription(L.t(shown(n)) + L.t(on ? ", onglet ouvert" : ", onglet"));
            t.setOnClickListener(v -> pick.accept(n));
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        box.addView(row);
        View rule = new View(c);
        rule.setBackgroundColor(Tile.line);
        box.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
        return box;
    }

    /** The hub's tabs: words in sentence case on a filled capsule, the open one on a lighter plate in the accent. */
    /** A tab's name as shown: the hub's "Apps" key reads "Applis", as everywhere else. */
    /** A tab's word on screen: the hub's calls tab only lists missed ones, so it says so. */
    private static String shown(String n) { return n.equals("Apps") ? "Applis" : n.equals("Appels") ? "Manqués" : n; }

    static View segmented(Context c, String[] names, String open, java.util.Set<String> lit, java.util.function.Consumer<String> pick) {
        return segmented(c, names, null, open, lit, pick);
    }

    /** With icons (the hub's tabs): each part an icon, its word for TalkBack only, the unread dot on its corner. */
    static View segmented(Context c, String[] names, String[] icons, String open, java.util.Set<String> lit, java.util.function.Consumer<String> pick) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(c);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCollectionInfo(android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.obtain(1, names.length, false,
                        android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
            }
        });
        int p = Math.round(4 * dp);
        row.setPadding(p, p, p, p);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Tile.tile);
        bg.setCornerRadius(16 * dp);
        row.setBackground(Tile.soft ? Tile.outline(16 * dp, 0) : bg); // full surfaces: lit from above, as the rest
        int plate = Tile.mix(Tile.ink, Tile.tile, 0.10f);
        android.graphics.Paint width = new android.graphics.Paint();
        width.setTypeface(Ui.face(600));
        width.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15, c.getResources().getDisplayMetrics()));
        for (int k = 0; k < names.length; k++) {
            String n = names[k];
            boolean on = n.equals(open);
            int index = k;
            if (icons != null) {
                android.widget.FrameLayout part = new android.widget.FrameLayout(c);
                part.setMinimumHeight(Math.round(44 * dp));
                Today.Icon ic = new Today.Icon(c, icons[k], false);
                ic.tint = on ? Tile.accentInk : Tile.dim;
                part.addView(ic, new android.widget.FrameLayout.LayoutParams(Math.round(24 * dp), Math.round(24 * dp), Gravity.CENTER));
                if (lit.contains(n)) { // something unread: the rows' red dot, on the icon's corner
                    View dot = new View(c);
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    g.setColor(Tile.ACCENT);
                    dot.setBackground(g);
                    android.widget.FrameLayout.LayoutParams dl = new android.widget.FrameLayout.LayoutParams(Math.round(7 * dp), Math.round(7 * dp), Gravity.CENTER);
                    dl.leftMargin = Math.round(13 * dp);
                    dl.bottomMargin = Math.round(13 * dp);
                    part.addView(dot, dl);
                }
                if (on) {
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setColor(plate);
                    g.setCornerRadius(12 * dp);
                    part.setBackground(g);
                }
                part.setSelected(on);
                part.setContentDescription(L.t(shown(n)) + (lit.contains(n) ? L.t(", non lus") : "") + L.t(", onglet"));
                part.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.setCollectionItemInfo(android.view.accessibility.AccessibilityNodeInfo.CollectionItemInfo.obtain(0, 1, index, 1, false, on));
                    }
                });
                part.setOnClickListener(v -> pick.accept(n));
                row.addView(part, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                continue;
            }
            TextView l = new TextView(c);
            l.setText(L.t(shown(n)));
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            l.setTextColor(on ? Tile.accentInk : Tile.dim);
            l.setTypeface(Ui.face(on ? 600 : 500));
            l.setMaxLines(1); // autosizing needs this rather than setSingleLine
            l.setGravity(Gravity.CENTER);
            l.setMinHeight(Math.round(44 * dp)); // with the capsule's padding, a 52 dp tall target
            l.setPadding(Math.round(6 * dp), 0, Math.round(6 * dp), 0);
            // Large fonts: the word shrinks to fit its part rather than spilling into the next one.
            l.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, TypedValue.COMPLEX_UNIT_SP);
            l.setSelected(on);
            l.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setCollectionItemInfo(android.view.accessibility.AccessibilityNodeInfo.CollectionItemInfo.obtain(0, 1, index, 1, false, on));
                }
            });
            if (on) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(plate);
                g.setCornerRadius(12 * dp);
                l.setBackground(g);
            }
            boolean dot = lit.contains(n);
            if (dot) { // something unread in it: the hub rows' red dot, against the word (a drawable would sit at the part's edge)
                android.text.SpannableString w = new android.text.SpannableString(L.t(shown(n)) + "\u2009●");
                int at = w.length() - 1;
                w.setSpan(new android.text.style.ForegroundColorSpan(Tile.ACCENT), at, w.length(), 0);
                w.setSpan(new android.text.style.RelativeSizeSpan(0.5f), at, w.length(), 0);
                w.setSpan(new android.text.style.SuperscriptSpan(), at, w.length(), 0);
                l.setText(w);
            }
            l.setContentDescription(L.t(shown(n)) + (dot ? L.t(", non lus") : "") + L.t(", onglet"));
            l.setOnClickListener(v -> pick.accept(n));
            // Each part as wide as its word needs, the spare room shared out: "Messages" gets more than "Tous". Measured
            // bold and with room for the dot whatever the tab's state, so the parts don't shift as one opens or is read.
            float need = width.measureText(L.t(shown(n))) + 22 * dp;
            row.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, need));
        }
        return row;
    }
}
