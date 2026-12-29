package app.tessel;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The tools panel's profiles: GrapheneOS's users as round initials. See ShadeBase.
 */
abstract class ShadeProfiles extends ShadeSystem {
    /**
     * GrapheneOS's profiles as round initials, the one in use lit: a tap on another asks, then switches (the phone
     * locks into that profile). From a secondary profile, "Terminer" ends the session as GrapheneOS's own button does.
     */
    View profiles() {
        LinearLayout b = new LinearLayout(ui);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(px(16), 0, px(8), 0);
        b.setBackground(Tile.outline(px(18), 0));
        if (confirmUser != null) {
            String name = confirmUser;
            for (String[] u : users) if (u[0].equals(confirmUser)) name = u[1];
            String id = confirmUser;
            TextView q = text(id.equals("end") ? L.t("Terminer la session ?") : L.t("Passer à ") + name + " ?", 15, Tile.ink);
            q.setTypeface(Ui.face(600));
            q.setSingleLine();
            q.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.addView(q, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            b.addView(sign("close", L.t("Annuler"), false, v -> { confirmUser = null; redraw(); }));
            b.addView(sign(id.equals("end") ? "power" : "check", id.equals("end") ? L.t("Terminer") : L.t("Changer"), true, v -> {
                confirmUser = null;
                hide();
                Shell.run(id.equals("end") ? "am switch-user 0 && am stop-user -f " + me() : "am switch-user " + id, null);
            }));
            q.announceForAccessibility(q.getText());
            return b;
        }
        TextView label = text(L.t("Profils"), 13, Tile.dim);
        label.setPadding(0, 0, px(12), 0);
        b.addView(label);
        LinearLayout chips = new LinearLayout(ui);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(ui);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(chips);
        b.addView(strip, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        if (users == null || !Shell.ready()) {
            View me = avatar(L.t("Moi"), true, null);
            if (me() == 0) logoFace(me, true);
            chips.addView(me);
            TextView why = text(L.t("Active Shizuku pour changer de profil"), 13, Tile.dim);
            why.setPadding(px(10), 0, 0, 0);
            chips.addView(why);
            b.setOnClickListener(v -> start(new Intent("android.settings.USER_SETTINGS")));
            return b;
        }
        boolean secondary = false;
        for (String[] u : users) {
            boolean current = u[2].equals("1");
            if (current && !u[0].equals("0")) secondary = true;
            View chip = avatar(u[1], current, current ? null : v -> { confirmUser = u[0]; redraw(); });
            if (u[0].equals("0")) logoFace(chip, current); // the owner's picture: GrapheneOS's logo
            chips.addView(chip);
        }
        View add = avatar("+", false, v -> start(new Intent("android.settings.USER_SETTINGS")));
        add.setContentDescription(L.t("Ajouter un profil"));
        chips.addView(add);
        if (secondary) b.addView(sign("power", L.t("Terminer la session"), false, v -> { confirmUser = "end"; redraw(); }));
        return b;
    }

    /** A profile's round initials (40 dp, in a 48 dp target): lit and ringed in the accent when it is the one in use. */
    private View avatar(String name, boolean current, View.OnClickListener go) {
        FrameLayout f = new FrameLayout(ui);
        TextView t = text(name.equals("+") ? "+" : Hub.initials(name).isEmpty() ? "?" : Hub.initials(name), name.equals("+") ? 20 : 15, Tile.ink);
        t.setTypeface(Ui.face(600));
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(current ? plate() : Tile.tile);
        if (current) g.setStroke(px(2), Tile.ink); // the current one ringed in ink: red stays rare
        t.setBackground(g);
        f.addView(t, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
        f.setContentDescription(name.equals("+") ? L.t("Ajouter un profil") : name + (current ? L.t(", profil actuel") : L.t(", passer à ce profil")));
        if (go != null) f.setOnClickListener(go);
        f.setLayoutParams(new LinearLayout.LayoutParams(px(48), px(48)));
        return f;
    }

    /** Puts GrapheneOS's logo in an avatar in place of its initials (kept when it is not GrapheneOS). */
    private void logoFace(View chip, boolean current) {
        android.graphics.drawable.Drawable logo = AppIcon.grapheneLogo(service);
        if (logo == null) return;
        TextView t = (TextView) ((FrameLayout) chip).getChildAt(0);
        t.setText("");
        logo.setTint(Tile.ink);
        int in = px(9);
        t.setForeground(new android.graphics.drawable.InsetDrawable(logo, in));
    }

    /** A round icon in a row: the accent one does it. */
    private View sign(String icon, String say, boolean main, View.OnClickListener go) {
        Today.Icon i = new Today.Icon(ui, icon, false);
        i.tint = main ? Tile.onAccent : Tile.ink;
        i.setPadding(px(11), px(11), px(11), px(11));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(main ? Tile.ACCENT : Tile.line);
        i.setBackground(g);
        i.setContentDescription(say);
        i.setOnClickListener(go);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(40), px(40));
        lp.leftMargin = px(8);
        i.setLayoutParams(lp);
        return i;
    }
}
