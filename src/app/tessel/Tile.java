package app.tessel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.util.Locale;

/** The icon of a search row (an app, a command, a contact), and Tessel's colours. */
final class Tile extends View {
    static final String APP = "app", TASKS = "tasks", NOTES = "notes", WEB = "web", CONTACT = "contact", CALC = "calc",
            EVENT = "event", SETTING = "setting", ASK = "ask";
    /** Tessel's one colour, picked in the home menu (red by default). */
    /** The outline every surface is drawn with: no fill, a quiet grey border. */
    static int line;

    /**
     * The edge of what floats over everything else (the island, a sheet from the bottom), and of the search bar, the
     * launcher's main control: marked, where line is quiet. 1.5 dp.
     */
    static int edge = 0xFF575757;
    /** The island is black in either theme: its edge is the dark theme's. */
    static final int EDGE_ON_BLACK = 0xFF575757;

    /** A surface: transparent, outlined; fill 0 for none (a lit button passes the accent). Full surfaces: lit from above. */
    static android.graphics.drawable.GradientDrawable outline(float radiusPx, int fill) {
        if (soft && fill == 0) return new Soft(radiusPx);
        return ring(radiusPx, fill);
    }

    /** Always a line, whatever the surfaces: for a frame drawn over content (a foreground). */
    static android.graphics.drawable.GradientDrawable ring(float radiusPx, int fill) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        float dp = android.content.res.Resources.getSystem().getDisplayMetrics().density;
        g.setStroke(Math.max(1, Math.round(dp)), fill != 0 ? fill : line);
        return g;
    }

    /** Réglages › Apparence › Surfaces: "Pleines" fills the home's buttons and cards with the tile's grey, without a line. */
    static boolean soft;

    static android.graphics.drawable.Drawable surface(float radiusPx) { return outline(radiusPx, 0); }

    /**
     * A full surface: a dark fill lit from above, a rim that fades from the top edge into the sides over a fill that
     * darkens downward, so it stands up from the black without a shadow (a shadow does not show on black). A stroke set
     * on it (a selection, a drop target) is drawn over it; Tile.line puts it back to none.
     */
    static final class Soft extends android.graphics.drawable.GradientDrawable {
        private final android.graphics.Paint rim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                mark = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private final float in = Math.max(1, Math.round(android.content.res.Resources.getSystem().getDisplayMetrics().density));
        private final boolean night = bg == 0xFF000000;
        /** A sheet from the bottom: its foot rounded as the screen's corners (-1: as the top). */
        private final float foot;
        private final android.graphics.Path p = new android.graphics.Path();

        Soft(float radiusPx) { this(radiusPx, -1); }

        Soft(float radiusPx, float footPx) {
            foot = footPx;
            setCornerRadius(radiusPx); // also the view's outline, for clipping
            mark.setStyle(android.graphics.Paint.Style.STROKE);
            mark.setColor(0); // none until a selection sets one: a Paint starts black, a hairline around every surface in light
        }

        private void round(android.graphics.Canvas c, float k, android.graphics.Paint paint) {
            if (foot < 0) { c.drawRoundRect(r, k, k, paint); return; }
            float b = Math.max(0, foot - (getBounds().bottom - r.bottom)); // concentric with the screen's corner
            p.reset();
            p.addRoundRect(r, new float[]{k, k, k, k, b, b, b, b}, android.graphics.Path.Direction.CW);
            c.drawPath(p, paint);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            super.onBoundsChange(b);
            rim.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                    night ? new int[]{0xFF1F1F1F, 0xFF0B0B0B, 0xFF060606} /* its foot as the fill's: no dark line under it */ : new int[]{0xFFFFFFFF, 0xFFE2E2E2, 0xFFCFCFCF},
                    null, android.graphics.Shader.TileMode.CLAMP));
            fill.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                    night ? new int[]{0xFF0B0B0B, 0xFF060606} : new int[]{0xFFFFFFFF, 0xFFFAFAFA}, null, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override public void setStroke(int width, int color) {
            mark.setStrokeWidth(width);
            mark.setColor(color == line ? 0 : color);
            invalidateSelf();
        }

        @Override public void draw(android.graphics.Canvas c) {
            float k = Math.min(getCornerRadius(), Math.min(getBounds().width(), getBounds().height()) / 2f);
            r.set(getBounds());
            if (night) { round(c, k, rim); r.inset(in, in); round(c, k - in, fill); }
            else round(c, k, fill); // light: a plain white surface on the grey, a rim there read as a dark outline
            if (mark.getColor() == 0) return;
            r.set(getBounds());
            r.inset(mark.getStrokeWidth() / 2, mark.getStrokeWidth() / 2);
            round(c, k, mark);
        }
    }

    static int ACCENT = 0xFFD71921;
    /** The accent for text: nudged lighter (dark theme) or darker (light) until it reads at 4.5:1 on the background. */
    static int accentInk = 0xFFE0353C;
    /** Text and icons on an accent fill. */
    static int onAccent = 0xFFFFFFFF;

    static double luminance(int c) {
        double[] v = {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    static int readable(int fg, int bg) {
        int to = luminance(bg) < 0.5 ? 255 : 0, c = fg;
        for (int step = 1; step <= 20 && contrast(c, bg) < 4.5; step++) {
            float t = step / 20f;
            int r = Math.round((fg >> 16 & 255) * (1 - t) + to * t), g = Math.round((fg >> 8 & 255) * (1 - t) + to * t),
                    b = Math.round((fg & 255) * (1 - t) + to * t);
            c = 0xFF000000 | r << 16 | g << 8 | b;
        }
        return c;
    }
    /** "#3A7BFF", "3a7bff" or "#abc" as an opaque colour; 0 when it is not one. */
    static int hex(String s) {
        s = s == null ? "" : s.trim().replaceFirst("^#", "");
        if (s.matches("[0-9a-fA-F]{3}")) s = "" + s.charAt(0) + s.charAt(0) + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2);
        return s.matches("[0-9a-fA-F]{6}") ? 0xFF000000 | Integer.parseInt(s, 16) : 0;
    }

    /** An accent dark enough to vanish on black, lifted toward white until a tile in it still shows; else as it is. */
    static int visible(int c) {
        for (int step = 1; step <= 20 && contrast(c, 0xFF000000) < 1.6; step++) c = mix(0xFFFFFFFF, c, 0.05f);
        return c;
    }

    /** a over b at amount t (0: b, 1: a), opaque. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * t + ((b >> 16) & 255) * (1 - t));
        int g = Math.round(((a >> 8) & 255) * t + ((b >> 8) & 255) * (1 - t));
        int bl = Math.round((a & 255) * t + (b & 255) * (1 - t));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** Set by Home from the system theme. */
    static int bg, tile, ink, dim;

    /** Sets Tessel's colours from its theme setting (auto follows the system) and accent; true when dark. */
    /** Home redraws itself when the panel switches the theme. */
    static Runnable onTheme;

    static boolean theme(Context c) {
        android.content.SharedPreferences prefs = c.getSharedPreferences("tessel", 0);
        boolean plus = Plus.has(prefs); // the accent and the font are the supporter's: else red and Geist
        String theme = prefs.getString("theme", "auto");
        boolean night = theme.equals("auto")
                ? (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES
                : theme.equals("dark");
        soft = prefs.getString("surfaces", "soft").equals("soft");
        bg = night ? 0xFF000000 : 0xFFE9E9E9;
        tile = night ? 0xFF1C1C1C : 0xFFFFFFFF;
        line = night ? 0xFF242424 : 0xFFDADADA;
        edge = night ? EDGE_ON_BLACK : 0xFFB4B4B4;
        ink = night ? 0xFFF2F2F2 : 0xFF111111;
        dim = night ? 0xFF9A9A9A : 0xFF5E5E5E; // night: 6:1 on a tile, the Soft surfaces' lighter tops included (0x8A fell near 4.5:1)
        ACCENT = plus ? prefs.getInt("accent", 0xFFD71921) : 0xFFD71921;
        Ui.family(plus ? prefs.getString("font", "geist") : "geist", c.getAssets());
        Ui.h24 = Today.h24(c);
        accentInk = readable(ACCENT, bg);
        onAccent = luminance(ACCENT) > 0.4 ? 0xFF111111 : 0xFFFFFFFF;
        return night;
    }

    String kind = APP;
    Home.App app;
    /** CONTACT: the initial or command sign shown. */
    String glyph = "";
    /** A person (a contact, someone to write to): drawn round as in the hub, their picture or initials on their colour. */
    String person;
    android.graphics.drawable.Drawable photo;

    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    Tile(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    /** dp around the icon, for the badge to hang into. */
    static final int INSET = 4;

    @Override protected void onDraw(Canvas c) {
        float in = INSET * dp;
        c.translate(in, in);
        float w = getWidth() - 2 * in, h = getHeight() - 2 * in, s = 0.5f * Math.min(w, h), cx = w / 2, cy = h / 2;
        if (kind.equals(APP) && app != null && app.icon() != null) { // the app's own icon, to be known at a glance
            app.icon().setBounds(0, 0, (int) w, (int) h);
            app.icon().draw(c);
            badge(c, w);
            return;
        }
        fill.setStyle(Paint.Style.FILL);
        if (person != null) {
            float r = Math.min(w, h) / 2;
            if (photo != null) {
                c.save();
                android.graphics.Path round = new android.graphics.Path();
                round.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
                c.clipPath(round);
                photo.setBounds(Math.round(cx - r), Math.round(cy - r), Math.round(cx + r), Math.round(cy + r));
                photo.draw(c);
                c.restore();
                return;
            }
            fill.setColor(Hub.tint(person));
            c.drawCircle(cx, cy, r, fill);
            letter(c, cx, cy, s, glyph);
            return;
        }
        fill.setColor(tile);
        rect.set(0, 0, w, h);
        c.drawRoundRect(rect, 14 * dp, 14 * dp, fill);
        switch (kind) {
            case APP: appIcon(c, cx, cy, s); break;
            case WEB: line(c, "globe", cx, cy, s); break;
            case TASKS: line(c, "list", cx, cy, s); break;
            case NOTES: line(c, "note", cx, cy, s); break;
            case CONTACT: letter(c, cx, cy, s, glyph); break;
            case CALC: letter(c, cx, cy, s, "="); break;
            case EVENT: line(c, "calendar", cx, cy, s); break;
            case SETTING: line(c, "settings", cx, cy, s); break;
            case ASK: line(c, "spark", cx, cy, s); break;
        }
    }

    /** A red count (or dot, in Réglages) on the top right corner while the app has notifications waiting, as on Opale's icons.
     * It hangs past the icon's corner: the drawer row doesn't clip its children. */
    private void badge(Canvas c, float w) {
        int n = Badges.count(app.pkg());
        if (n <= 0) return;
        boolean dot = "dot".equals(getContext().getSharedPreferences("tessel", 0).getString("badge_style", "count"));
        String t = dot ? "" : n > 99 ? "99+" : String.valueOf(n);
        text.setTextSize(10.5f * dp * Math.min(1.3f, getResources().getConfiguration().fontScale)); // follows the font size, up to 130 %
        text.setTypeface(Ui.face(600));
        text.setTextAlign(Paint.Align.CENTER);
        float hgt = (dot ? 11 : 18) * dp, wid = dot ? hgt : Math.max(hgt, text.measureText(t) + 9 * dp);
        float out = (dot ? 2.5f : 4.5f) * dp, right = w + out, top = -out;
        rect.set(right - wid, top, right, top + hgt);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Tile.bg); // a ring of background so the badge reads over any icon
        c.drawRoundRect(rect.left - 1.5f * dp, rect.top - 1.5f * dp, rect.right + 1.5f * dp, rect.bottom + 1.5f * dp, hgt, hgt, fill);
        fill.setColor(ACCENT);
        c.drawRoundRect(rect, hgt / 2, hgt / 2, fill);
        if (dot) return;
        text.setColor(onAccent);
        c.drawText(t, rect.centerX(), rect.centerY() - (text.descent() + text.ascent()) / 2, text);
    }

    private void line(Canvas c, String name, float cx, float cy, float s) {
        fill.setColor(ink);
        fill.setStrokeWidth(1.5f * dp);
        Icons.draw(c, name, cx, cy, s * 1.15f, fill);
        fill.setStyle(Paint.Style.FILL);
    }

    /** Tessel's line icon for the app's kind, else its themed (monochrome) glyph, else its initial. */
    private void appIcon(Canvas c, float cx, float cy, float s) {
        if (app == null) return;
        if (app.line() != null) { line(c, app.line(), cx, cy, s); return; }
        Drawable m = app.mono();
        if (m != null) {
            // The glyph sits in the middle 72 of the adaptive icon's 108 units.
            float half = s * 0.75f;
            m.setBounds((int) (cx - half), (int) (cy - half), (int) (cx + half), (int) (cy + half));
            m.setColorFilter(new PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN));
            m.draw(c);
            return;
        }
        letter(c, cx, cy, s, app.label.isEmpty() ? "?" : app.label.substring(0, 1).toLowerCase(Locale.ROOT));
    }

    private void letter(Canvas c, float cx, float cy, float s, String l) {
        boolean sign = l.length() == 1 && "@#+-!?=".contains(l); // a command: its sign in the accent
        text.setColor(sign ? accentInk : ink);
        text.setTypeface(Ui.face(sign ? 500 : person != null ? 600 : 300)); // a person's initials as in the hub
        text.setTextSize(l.length() > 1 ? s * 0.7f : s * 1.05f); // initials, smaller
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(l, cx, cy - (text.ascent() + text.descent()) / 2, text);
    }
}
