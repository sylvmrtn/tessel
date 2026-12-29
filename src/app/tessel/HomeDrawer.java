package app.tessel;

import android.content.Intent;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The home screen's drawer: the dock, the favourites and the list's adapter. See HomeBase.
 */
public abstract class HomeDrawer extends HomeOpen {
    /** Where the drawer opens, once laid out: the favourites by the bar, or the very first app. */
    void drawerStart() { list.setSelectionFromTop(0, list.getPaddingTop()); }
    LinearLayout dock;

    void fillDock() {
        dock.removeAllViews();
        for (int k = 0; k < DOCK_MAX; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
            if (k >= favApps.size()) { dock.addView(new View(this), lp); continue; } // keeps the columns
            App a = favApps.get(k);
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            Tile icon = new Tile(this);
            icon.kind = Tile.APP;
            icon.app = a;
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            b.addView(icon, new LinearLayout.LayoutParams(px(52 + 2 * Tile.INSET), px(52 + 2 * Tile.INSET)));
            TextView t = new TextView(this);
            t.setText(a.label.toLowerCase(L.locale()));
            t.setMaxLines(1);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(Tile.ink);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP);
            t.setTypeface(Ui.face(500));
            t.setPadding(px(2), 0, px(2), 0);
            b.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            b.setContentDescription(a.label);
            b.setOnClickListener(v -> open(a, v));
            Ui.longClick(b, v -> { appMenu(a, v); return true; });
            Ui.pressFade(b);
            dock.addView(b, lp);
        }
    }

    /** The drawer's favourites sit just above the bar, under the thumb (prefs "fav_bottom"), or on top of the list. */
    boolean favLow() { return prefs.getBoolean("fav_bottom", true); }

    /** Four to a row, 112 dp, as the home's buttons: the app's icon over its name; a long press, its menu. The icons are
     *  larger than the list's (52 dp against 46): the favourites are what the drawer is opened for. */
    private View favGrid() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(px(16), px(8), px(32), px(28)); // room apart from the letters; the index's room on the right
        for (int r = 0; r * 4 < favApps.size(); r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 4; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(112), 1);
                if (k > 0) lp.leftMargin = px(10);
                if (r * 4 + k >= favApps.size()) { row.addView(new View(this), lp); continue; } // keeps the columns
                App a = favApps.get(r * 4 + k);
                LinearLayout b = new LinearLayout(this);
                b.setOrientation(LinearLayout.VERTICAL);
                b.setGravity(Gravity.CENTER);
                b.setBackground(Tile.surface(px(18)));
                Tile icon = new Tile(this);
                icon.kind = Tile.APP;
                icon.app = a;
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                b.addView(icon, new LinearLayout.LayoutParams(px(52 + 2 * Tile.INSET), px(52 + 2 * Tile.INSET)));
                TextView t = new TextView(this);
                t.setText(a.label.toLowerCase(L.locale())); // as the list below
                t.setMaxLines(1);
                t.setGravity(Gravity.CENTER);
                t.setTextColor(Tile.ink);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                t.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, TypedValue.COMPLEX_UNIT_SP);
                t.setTypeface(Ui.face(500));
                t.setPadding(px(4), px(2), px(4), 0); // the icon's inset already makes the gap
                b.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                b.setContentDescription(a.label);
                b.setOnClickListener(v -> open(a, v));
                Ui.longClick(b, v -> { appMenu(a, v); return true; });
                Ui.hold(b, false);
                row.addView(b, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (r > 0) rl.topMargin = px(10);
            grid.addView(row, rl);
        }
        return grid;
    }

    final class Adapter extends BaseAdapter {
        private int at(int i) { return flip ? rows.size() - 1 - i : i; }
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(at(i)); }
        public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 8; }
        @Override public int getItemViewType(int i) { return getItem(i) == FAVS ? 7 : getItem(i) == CHOICE ? 6 : getItem(i) instanceof Cmd && ((Cmd) getItem(i)).kind.equals(Cmd.TIMER) ? 5
                : getItem(i) instanceof Cmd && ((Cmd) getItem(i)).kind.equals(Cmd.ALARM) ? 4 : getItem(i) == JOURNAL ? 3 : getItem(i) == HELP ? 2 : getItem(i) instanceof String ? 1 : 0; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return !(getItem(i) instanceof String) && getItem(i) != HELP && getItem(i) != JOURNAL && getItem(i) != CHOICE && getItem(i) != FAVS; }

        public View getView(int pos, View convert, ViewGroup parent) {
            View v = row(pos, convert, parent);
            Object k = key(rows.get(at(pos)));
            if (fresh.remove(k)) { // new for this letter: it fades up into place, once (render thread only)
                v.setAlpha(0);
                v.setTranslationY(px(10));
                v.animate().alpha(1).translationY(0).setStartDelay(0).setDuration(Ui.T_FADE).setInterpolator(Ui.SPRING).start();
            } else if (v.getAlpha() != 1 || v.getTranslationY() != 0) { // a recycled row caught mid-way
                v.animate().cancel();
                v.setAlpha(1);
                v.setTranslationY(0);
            }
            return v;
        }

        private View row(int pos, View convert, ViewGroup parent) {
            int i = at(pos);
            if (rows.get(i) == HELP) return convert != null ? convert : commandGrid();
            if (rows.get(i) instanceof Cmd && ((Cmd) rows.get(i)).kind.equals(Cmd.ALARM)) return alarmDraft((Cmd) rows.get(i));
            if (rows.get(i) instanceof Cmd && ((Cmd) rows.get(i)).kind.equals(Cmd.TIMER)) return timerDraft((Cmd) rows.get(i));
            if (rows.get(i) == CHOICE) return choice();
            if (rows.get(i) == FAVS) return favGrid();
            if (rows.get(i) == JOURNAL) return Journal.today((Home) HomeDrawer.this, HomeDrawer.this::filter); // filter: a rung timer may leave nothing to show
            if (rows.get(i) instanceof String) {
                TextView h = (TextView) convert;
                if (h == null) {
                    h = new TextView(HomeDrawer.this);
                    h.setTypeface(Ui.face(500));
                    h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                }
                // A letter opens a group: well apart from the row above, close to its own apps; on the icons' edge.
                h.setPadding(px(21), i == 0 ? px(4) : px(26), 0, px(6));
                String l = (String) rows.get(i);
                h.setText(l.equals("commandes") ? L.t("Commandes") : l.equals(FAV) ? L.t("Favoris") : l);
                h.setTextColor(l.equals("commandes") ? Tile.accentInk : Tile.dim);
                return h;
            }
            LinearLayout row = (LinearLayout) convert;
            if (row == null) {
                row = new LinearLayout(HomeDrawer.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(20), px(8), px(16), px(8)); // set again below
                row.setClipToPadding(false); // the badge reaches into the row's padding
                Tile icon = new Tile(HomeDrawer.this);
                // A 46 dp icon in a 54 dp tile: the notification badge hangs past its corner without being clipped.
                LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(46 + 2 * Tile.INSET), px(46 + 2 * Tile.INSET));
                il.setMargins(-px(Tile.INSET), -px(Tile.INSET), -px(Tile.INSET), -px(Tile.INSET));
                row.addView(icon, il);
                LinearLayout words = new LinearLayout(HomeDrawer.this);
                words.setOrientation(LinearLayout.VERTICAL);
                words.setPadding(px(16), 0, 0, 0);
                TextView name = new TextView(HomeDrawer.this);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                name.setTextColor(Tile.ink);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                words.addView(name);
                TextView sub = new TextView(HomeDrawer.this);
                sub.setTypeface(Ui.face(500));
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                sub.setTextColor(Tile.dim);
                sub.setSingleLine();
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setPadding(0, px(2), 0, 0);
                words.addView(sub);
                row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                LinearLayout acts = new LinearLayout(HomeDrawer.this); // a contact's call and message, without @ or #
                for (String a : new String[]{"phone", "message"}) {
                    Today.Icon b = new Today.Icon(HomeDrawer.this, a, false);
                    b.tint = Tile.ink;
                    b.setPadding(px(11), px(11), px(11), px(11));
                    acts.addView(b, new LinearLayout.LayoutParams(px(44), px(44)));
                }
                row.addView(acts);
                Today.Icon end = new Today.Icon(HomeDrawer.this, "enter", false);
                end.tint = Tile.dim;
                end.setPadding(px(4), px(4), px(4), px(4));
                row.addView(end, new LinearLayout.LayoutParams(px(28), px(28)));
            }
            // The drawer, scanned at rest: 62 dp rows. Search results, stacked over the keyboard: 56 dp, as before.
            row.setPadding(px(20), px(8), px(16), px(8)); // results breathe as the drawer
            Tile icon = (Tile) row.getChildAt(0);
            LinearLayout acts = (LinearLayout) row.getChildAt(2);
            Today.Icon end = (Today.Icon) row.getChildAt(3);
            LinearLayout words = (LinearLayout) row.getChildAt(1);
            TextView name = (TextView) words.getChildAt(0), sub = (TextView) words.getChildAt(1);
            Object o = rows.get(i);
            String title, small = null;
            icon.person = null;
            icon.photo = null;
            if (o instanceof App) {
                icon.kind = Tile.APP;
                icon.app = (App) o;
                title = icon.app.label.toLowerCase(L.locale());
            } else {
                Cmd c = (Cmd) o;
                icon.app = null;
                switch (c.kind) {
                    case Cmd.NEW_TASK: case Cmd.TASK: icon.kind = Tile.TASKS; break;
                    case Cmd.NEW_NOTE: case Cmd.NOTE: icon.kind = Tile.NOTES; break;
                    case Cmd.SMS: case Cmd.CALL: case Cmd.TIMER: case Cmd.HELP: icon.kind = Tile.CONTACT; break;
                    case Cmd.NOTIF: // the app's own icon
                        icon.kind = Tile.CONTACT;
                        for (App a : apps) if (a.cn.getPackageName().equals(c.arg.split("\\|")[1])) { icon.kind = Tile.APP; icon.app = a; break; }
                        break;
                    default: icon.kind = c.kind;
                }
                icon.glyph = c.kind.equals(Cmd.SMS) ? "@" : c.kind.equals(Cmd.CALL) ? "#" : c.kind.equals(Cmd.TIMER) ? "+"
                        : c.kind.equals(Cmd.HELP) ? (c.arg != null && !c.arg.isEmpty() ? c.arg : typedSign())
                        : c.text.isEmpty() ? "" : c.text.substring(0, 1).toUpperCase(L.locale());
                title = c.kind.equals(Tile.CALC) ? "= " + c.text : c == NOTHING ? L.t(c.text) : c.text;
                if (c.kind.equals(Cmd.SMS)) {
                    String num = c.uri.getSchemeSpecificPart();
                    small = num.equals(c.text) ? L.t("nouveau message") : num;
                    icon.glyph = initials(c.text);
                }
                if (c.kind.equals(Tile.CONTACT) || c.kind.equals(Cmd.SMS) && !"#".equals(icon.glyph)) { // a person: as in the hub
                    icon.person = c.text;
                    icon.glyph = Hub.initials(c.text);
                    icon.photo = Hub.picture(HomeDrawer.this, Hub.contactPhoto(HomeDrawer.this,
                            c.kind.equals(Tile.CONTACT) && c.uri != null ? c.uri.toString() : c.text));
                }
                if (!c.kind.equals(Cmd.SMS)) small = c.kind.equals(Tile.CALC) ? L.t("calcul") : c.kind.equals(Cmd.TASK) ? L.t("tâche")
                        : c.kind.equals(Cmd.NOTE) ? L.t("note") : c.kind.equals(Tile.CONTACT) ? Sender.shown((Home) HomeDrawer.this, c.arg) // the number, not the word "contact"
                        : c.kind.equals(Cmd.NOTIF) ? (icon.app != null ? icon.app.label + " · " : "") + L.t("notification")
                        : c.kind.equals(Tile.EVENT) ? c.arg : c.kind.equals(Tile.SETTING) ? (c.arg.startsWith("tessel:") ? "Tessel" : "Android") : null;
                // "what : how" reads as the action in large, the syntax or the kind in small beneath
                int cut = title.indexOf(" : ");
                if (small == null && cut > 0) {
                    small = title.substring(0, cut);
                    title = title.substring(cut + 3);
                }
            }
            // The first result, nearest the bar, sits on a card with Return's arrow: Return opens it. A person shows a chevron.
            boolean best = flip && (i == 0 || i == 1 && rows.get(0) == CHOICE) && !(o instanceof Cmd && ((Cmd) o).kind.equals(Cmd.HELP));
            boolean person = o instanceof Cmd && ((Cmd) o).kind.equals(Cmd.SMS);
            Cmd reach = o instanceof Cmd && ((Cmd) o).kind.equals(Tile.CONTACT) && ((Cmd) o).arg != null ? (Cmd) o : null;
            acts.setVisibility(reach != null ? View.VISIBLE : View.GONE);
            if (reach != null) {
                acts.getChildAt(0).setContentDescription(L.t("Appeler ") + reach.text);
                acts.getChildAt(0).setOnClickListener(v -> {
                    used("c:" + reach.uri, reach.text, reach.arg);
                    start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", reach.arg, null)), v);
                });
                acts.getChildAt(1).setContentDescription(L.t("Écrire à ") + reach.text);
                acts.getChildAt(1).setOnClickListener(v -> { used("c:" + reach.uri, reach.text, reach.arg); openChat(reach.text, reach.arg, ""); });
            }
            end.name = person ? "next" : leaves(o) ? "external" : "enter"; // another app opens: the diagonal arrow
            end.setVisibility(best || person ? View.VISIBLE : View.GONE);
            end.invalidate();
            row.setBackground(best ? Tile.surface(px(18)) : null);
            name.setText(title);
            sub.setText(small == null ? "" : small);
            sub.setVisibility(small == null ? View.GONE : View.VISIBLE);
            icon.invalidate();
            return row;
        }
    }
}
