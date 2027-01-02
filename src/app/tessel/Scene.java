package app.tessel;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * The welcome's pictures, drawn as Tessel is: a phone in outline, its home in miniature with Tessel's own icons, and
 * what each screen is about shown on it (the gestures moving, the island playing). Motion loops slowly and stops
 * when animations are off; the still frame then shows the whole idea.
 */
final class Scene extends View {
    static final String HELLO = "hello", PRIVACY = "privacy", GESTURES = "gestures", HOME = "home", NOTIFS = "notifs",
            DAY = "day", ISLAND = "island", ACTS = "acts", PLUS = "plus", SEARCH = "search", AI = "ai", LIMITS = "limits",
            DIGEST = "digest", TOOLS = "tools", ICONS = "icons", SURFACES = "surfaces", THEMES = "themes", BACKUP = "backup", PERF = "perf", STEPS = "steps";

    private final String kind;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF(), phone = new RectF(), screen = new RectF(), cover = new RectF();
    private DashPathEffect dash; // the dotted lines, made once for this size (onDraw makes nothing)
    private float dashFor = -1;
    private int[] hours; // the digest's hours, read at the first frame: the page is rebuilt when they change
    private final Path path = new Path();
    private ValueAnimator clock;
    /** 0..1: the opening (once), then t: the loop's time in ms. */
    private float intro = 1;
    private long t;
    /** The gestures' and the search's scenes: which one plays, for the words under it to follow. */
    java.util.function.IntConsumer onPhase;
    private int phase = -1;
    /** Drawn again after a change on the same page: it loops on, without rising in once more. */
    boolean shown;
    /** The settings' pictures: a few loops, then the still frame, so an open page stops drawing. 0, the welcome's: on and on. */
    long playFor;

    Scene(Context c, String kind) {
        super(c);
        this.kind = kind;
        dp = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the words under it say the same
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ValueAnimator.areAnimatorsEnabled()) { intro = 1; t = 1200; if (onPhase != null) onPhase.accept(0); return; }
        intro = shown ? 1 : 0;
        clock = ValueAnimator.ofFloat(0, 1);
        clock.setDuration(1000);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        long start = android.os.SystemClock.uptimeMillis();
        clock.addUpdateListener(a -> {
            long now = android.os.SystemClock.uptimeMillis() - start;
            intro = shown ? 1 : Math.min(1, now / 900f);
            t = now;
            if (playFor > 0 && now > playFor) { t = 1200; intro = 1; invalidate(); a.cancel(); return; } // the frame shown with animations off
            invalidate();
            if (intro >= 1 && still()) a.cancel(); // drawn once risen: nothing in it moves after
        });
        clock.start();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (clock != null) clock.cancel();
    }

    private boolean still() { return kind.equals(ICONS) || kind.equals(SURFACES) || kind.equals(THEMES); }

    /** A dotted line's effect, kept while its size stays the same: one size per scene. */
    private DashPathEffect dash(float on, float off) {
        if (dash == null || dashFor != on + off * 1000) { dash = new DashPathEffect(new float[]{on, off}, 0); dashFor = on + off * 1000; }
        return dash;
    }

    private static float ease(float x) { x = Math.max(0, Math.min(1, x)); return 1 - (1 - x) * (1 - x) * (1 - x); }

    @Override protected void onDraw(Canvas c) {
        float h = getHeight(), w = getWidth();
        if (kind.equals(PLUS)) { plus(c, w, h); return; }
        if (kind.equals(DIGEST)) { digest(c, w, h); return; }
        if (kind.equals(ICONS)) { icons(c, w, h); return; }
        if (kind.equals(SURFACES)) { surfaces(c, w, h); return; }
        if (kind.equals(THEMES)) { themes(c, w, h); return; }
        if (kind.equals(BACKUP)) { backup(c, w, h); return; }
        if (kind.equals(PERF)) { perf(c, w, h); return; }
        if (kind.equals(STEPS)) { steps(c, w, h); return; }
        // The phone: as tall as the room allows, Pixel-shaped.
        float ph = h * 0.94f, pw = ph * 0.47f;
        if (pw > w * 0.62f) { pw = w * 0.62f; ph = pw / 0.47f; }
        float left = (w - pw) / 2, top = (h - ph) / 2 + (1 - ease(intro)) * 18 * dp;
        phone.set(left, top, left + pw, top + ph);
        float rad = pw * 0.13f;
        int alpha = Math.round(255 * ease(intro));
        fill.setColor(Tile.mix(Tile.bg, Tile.tile, 0.45f));
        fill.setAlpha(alpha);
        c.drawRoundRect(phone, rad, rad, fill);
        stroke.setColor(Tile.line);
        stroke.setAlpha(alpha);
        stroke.setStrokeWidth(1.5f * dp);
        c.drawRoundRect(phone, rad, rad, stroke);
        screen.set(phone.left + pw * 0.06f, phone.top + pw * 0.06f, phone.right - pw * 0.06f, phone.bottom - pw * 0.06f);
        c.save();
        path.reset();
        path.addRoundRect(screen, rad * 0.8f, rad * 0.8f, Path.Direction.CW);
        c.clipPath(path);
        switch (kind) {
            case GESTURES: gestures(c, screen); break;
            case SEARCH: search(c, screen); break;
            case AI: ai(c, screen); break;
            case LIMITS: limits(c, screen); break;
            case TOOLS: { // the panel drops, stays, goes up again
                home(c, screen, 1, null);
                float k = (t % 3200) / 3200f;
                tools(c, screen, k < 0.15f ? 0 : k < 0.4f ? (k - 0.15f) / 0.25f : k < 0.85f ? 1 : 1 - (k - 0.85f) / 0.15f);
                break;
            }
            case NOTIFS: hub(c, screen, 1, 0); break;
            case ISLAND: home(c, screen, 0.35f, null); island(c, screen); break;
            case ACTS: home(c, screen, 0.3f, null); acts(c, screen); break;
            case PRIVACY: home(c, screen, 0.25f, null); break;
            case DAY: home(c, screen, 1, "day"); break;
            case HOME: home(c, screen, 1, "bar"); break;
            default: home(c, screen, 1, null);
        }
        c.restore();
        // The camera.
        fill.setColor(Tile.bg);
        c.drawCircle(phone.centerX(), screen.top + pw * 0.05f, pw * 0.022f, fill);
        if (kind.equals(PRIVACY)) privacy(c, phone);
        if (kind.equals(NOTIFS)) badge(c, phone, "bell");
        if (kind.equals(DAY)) badge(c, phone, "calendar");
        if (kind.equals(HOME)) badge(c, phone, "home");
        if (kind.equals(AI)) offline(c, phone);
        if (kind.equals(LIMITS)) badge(c, phone, "lock");
    }

    // ---------- The home, in miniature ----------

    private static final String[] GRID = {"list", "calendar", "maps", "note", "camera", "music", "pass", "drive", "phone", "message", "mail", "globe"};

    /** The home: greeting, date, the day's dots, a card, the twelve buttons and the bar. lit: "day" (the date and card) or "bar". */
    private void home(Canvas c, RectF s, float a, String lit) {
        float w = s.width(), x = s.left + w * 0.08f, y = s.top + w * 0.16f, u = w / 100f;
        int A = Math.round(255 * a);
        // greeting, then the date in two lines
        bar(c, x, y, w * 0.34f, u * 1.6f, Tile.accentInk, A * ease(intro * 2 - 0.2f));
        y += u * 6;
        bar(c, x, y, w * 0.42f, u * 4.2f, Tile.ink, A * ease(intro * 2 - 0.3f));
        bar(c, x, y + u * 6, w * 0.55f, u * 4.2f, Tile.ink, A * ease(intro * 2 - 0.35f));
        // the weather, on the right
        icon.setColor(Tile.accentInk);
        icon.setAlpha(Math.round(A * ease(intro * 2 - 0.4f)));
        icon.setStrokeWidth(1.2f * dp);
        Icons.draw(c, "cloud", s.right - w * 0.2f, y + u * 4, u * 10, icon);
        y += u * 17;
        // the day's dots, the hour in red
        for (int i = 0; i < 20; i++) {
            fill.setColor(i == 14 ? Tile.ACCENT : i < 14 ? Tile.ink : Tile.dim);
            fill.setAlpha(Math.round(A * ease(intro * 3 - 0.6f - i * 0.02f)));
            c.drawCircle(x + i * (w * 0.84f / 19), y, u * 0.9f, fill);
        }
        y += u * 6;
        // the card
        r.set(x, y, s.right - w * 0.08f, y + u * 11);
        float below = r.bottom; // bar() below reuses r
        fill.setColor(Tile.tile);
        fill.setAlpha(A);
        c.drawRoundRect(r, u * 3, u * 3, fill);
        if ("day".equals(lit)) { stroke.setColor(Tile.ACCENT); stroke.setAlpha(255); stroke.setStrokeWidth(1.5f * dp); c.drawRoundRect(r, u * 3, u * 3, stroke); }
        bar(c, x + u * 10, r.centerY() - u * 0.8f, w * 0.4f, u * 1.6f, Tile.dim, A);
        fill.setColor(Tile.ACCENT);
        fill.setAlpha(A);
        c.drawCircle(x + u * 5, r.centerY(), u * 1.6f, fill);
        if ("day".equals(lit)) { // the date and the weather lit too
            stroke.setColor(Tile.ACCENT);
            r.set(x - u * 2, s.top + w * 0.16f + u * 3, s.right - w * 0.06f, s.top + w * 0.16f + u * 15);
            stroke.setPathEffect(dash(u * 2, u * 1.5f));
            c.drawRoundRect(r, u * 3, u * 3, stroke);
            stroke.setPathEffect(null);
        }
        // the twelve buttons sit above the bar, in the thumb's reach, as on the real home
        float gap = u * 2.4f, cell = (w * 0.84f - 3 * gap) / 4;
        y = s.bottom - u * 21 - 3 * cell - 2 * gap;
        // the next events, between the day and the buttons: the space the real home gives them
        for (int i = 0; i < 3; i++) {
            float top = below + u * 3 + i * u * 11;
            if (top + u * 8 > y - u * 4) break;
            float k = ease(intro * 2 - 0.5f - i * 0.1f);
            r.set(x, top, s.right - w * 0.08f, top + u * 8);
            fill.setColor(Tile.tile);
            fill.setAlpha(Math.round(A * k));
            c.drawRoundRect(r, u * 2.5f, u * 2.5f, fill);
            bar(c, x + u * 4, r.centerY() - u * 0.7f, w * (i == 0 ? 0.3f : i == 1 ? 0.22f : 0.26f), u * 1.4f, Tile.dim, A * k);
            bar(c, s.right - w * 0.08f - u * 4 - w * 0.1f, r.centerY() - u * 0.7f, w * 0.1f, u * 1.4f, Tile.dim, A * k * 0.6f);
        }
        for (int i = 0; i < 12; i++) {
            float cx = x + (i % 4) * (cell + gap), cy = y + (i / 4) * (cell + gap);
            float k = ease(intro * 2.2f - 0.5f - i * 0.05f);
            r.set(cx, cy + (1 - k) * u * 3, cx + cell, cy + cell + (1 - k) * u * 3);
            fill.setColor(Tile.tile);
            fill.setAlpha(Math.round(A * k));
            c.drawRoundRect(r, u * 3, u * 3, fill);
            icon.setColor(Tile.ink);
            icon.setAlpha(Math.round(A * k));
            icon.setStrokeWidth(1.1f * dp);
            Icons.draw(c, GRID[i], r.centerX(), r.centerY(), cell * 0.42f, icon);
        }
        // the bar
        r.set(x - u * 2, s.bottom - u * 16, s.right - w * 0.06f, s.bottom - u * 7);
        fill.setColor(Tile.tile);
        fill.setAlpha(A);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
        if ("bar".equals(lit)) { // the home gesture's line, pulsing: Tessel comes with it
            float p = 0.5f + 0.5f * (float) Math.sin(t / 380.0);
            fill.setColor(Tile.ACCENT);
            fill.setAlpha(Math.round(120 + 135 * p));
            r.set(s.centerX() - w * 0.17f, s.bottom - u * 3.4f, s.centerX() + w * 0.17f, s.bottom - u * 2.2f);
            c.drawRoundRect(r, u, u, fill);
        }
        bar(c, x + u * 6, s.bottom - u * 12.3f, w * 0.38f, u * 1.6f, Tile.dim, A);
    }

    private void bar(Canvas c, float x, float y, float len, float th, int color, float alpha) {
        fill.setColor(color);
        fill.setAlpha(Math.max(0, Math.min(255, Math.round(alpha))));
        r.set(x, y, x + len, y + th);
        c.drawRoundRect(r, th / 2, th / 2, fill);
    }

    /** The activity card, risen above the bar: the music playing, then a swipe brings the timer, and back (2.6 s each). */
    private void acts(Canvas c, RectF s) {
        float w = s.width(), u = w / 100f, rise = ease(intro * 1.4f - 0.3f);
        float bottom = s.bottom - u * 18, top = bottom - u * 17 + (1 - rise) * u * 8;
        cover.set(s.left + w * 0.06f, top, s.right - w * 0.06f, bottom + (1 - rise) * u * 8);
        int A = Math.round(255 * rise);
        fill.setColor(Tile.tile);
        fill.setAlpha(A);
        c.drawRoundRect(cover, u * 4, u * 4, fill);
        stroke.setColor(Tile.ACCENT);
        stroke.setAlpha(A);
        stroke.setStrokeWidth(1.5f * dp);
        c.drawRoundRect(cover, u * 4, u * 4, stroke);
        long loop = 2600;
        int p = (int) ((t / loop) % 2);
        float k = (t % loop) / (float) loop, slide = k > 0.85f ? ease((k - 0.85f) / 0.15f) : 0; // the swipe, at the end of each turn
        c.save();
        c.clipRect(cover);
        for (int i = 0; i < 2; i++) {
            int which = (p + i) % 2;
            float dx = (i - slide) * cover.width();
            float x = cover.left + u * 4 + dx, cy = cover.top + u * 7.5f;
            if (which == 0) { // the music: a cover, a title, the bars moving
                r.set(x, cy - u * 4.5f, x + u * 9, cy + u * 4.5f);
                fill.setColor(Tile.ACCENT);
                fill.setAlpha(A);
                c.drawRoundRect(r, u * 2, u * 2, fill);
                bar(c, x + u * 13, cy - u * 2.6f, w * 0.34f, u * 1.8f, Tile.ink, A);
                bar(c, x + u * 13, cy + u * 1.2f, w * 0.22f, u * 1.5f, Tile.dim, A);
                for (int b = 0; b < 4; b++) {
                    float hgt = u * (2 + 4 * (0.5f + 0.5f * (float) Math.sin(t / 160.0 + b * 1.3)));
                    float bx = cover.right - u * 14 + b * u * 2.6f + dx;
                    r.set(bx, cy - hgt / 2, bx + u * 1.4f, cy + hgt / 2);
                    fill.setColor(Tile.ink);
                    fill.setAlpha(A);
                    c.drawRoundRect(r, u * 0.7f, u * 0.7f, fill);
                }
            } else { // the timer: its icon, the time left, a bar running out
                icon.setColor(Tile.ACCENT);
                icon.setAlpha(A);
                icon.setStrokeWidth(1.3f * dp);
                Icons.draw(c, "timer", x + u * 4.5f, cy, u * 9, icon);
                bar(c, x + u * 13, cy - u * 2.6f, w * 0.2f, u * 2.2f, Tile.ink, A);
                bar(c, x + u * 13, cy + u * 1.8f, w * 0.56f, u * 1.2f, Tile.dim, A * 0.5f);
                bar(c, x + u * 13, cy + u * 1.8f, w * 0.56f * (1 - k), u * 1.2f, Tile.ACCENT, A);
            }
        }
        c.restore();
        for (int i = 0; i < 2; i++) { // which activity: two dots under the card
            fill.setColor(i == (slide > 0.5f ? 1 - p : p) ? Tile.ink : Tile.dim);
            fill.setAlpha(A);
            c.drawCircle(s.centerX() + (i - 0.5f) * u * 4, cover.bottom - u * 2.2f, u * 0.8f, fill);
        }
    }

    // ---------- The hub, the drawer, the tools ----------

    private static final String[] PEOPLE = {"Alex", "Sam", "Noa", "Lou", "Eli", "Mia"};

    /** The hub's rows: a coloured face, a name, a line, the unread dot; from: 0..1 how far it has come in from the left. */
    private void hub(Canvas c, RectF s, float in, int unused) {
        float w = s.width(), u = w / 100f, dx = -(1 - ease(in)) * w;
        fill.setColor(Tile.bg);
        r.set(s.left + dx, s.top, s.right + dx, s.bottom);
        c.drawRect(r, fill);
        bar(c, s.left + dx + w * 0.08f, s.top + w * 0.16f, w * 0.22f, u * 5, Tile.ink, 255);
        for (int i = 0; i < PEOPLE.length; i++) {
            float y = s.top + w * 0.36f + i * u * 17;
            fill.setColor(Hub.tint(PEOPLE[i]));
            c.drawCircle(s.left + dx + w * 0.14f, y, u * 5.5f, fill);
            bar(c, s.left + dx + w * 0.26f, y - u * 3, w * (0.3f + (i % 3) * 0.08f), u * 2.2f, Tile.ink, 255);
            bar(c, s.left + dx + w * 0.26f, y + u * 1.4f, w * (0.45f - (i % 2) * 0.1f), u * 1.7f, Tile.dim, 255);
            if (i < 2) { fill.setColor(Tile.ACCENT); c.drawCircle(s.right + dx - w * 0.1f, y - u * 2, u * 1.4f, fill); }
        }
    }

    /** The drawer: a letter, apps as squircles with their name; in: from the right. */
    private void drawer(Canvas c, RectF s, float in) {
        float w = s.width(), u = w / 100f, dx = (1 - ease(in)) * w;
        fill.setColor(Tile.bg);
        r.set(s.left + dx, s.top, s.right + dx, s.bottom);
        c.drawRect(r, fill);
        for (int i = 0; i < 7; i++) {
            float y = s.top + w * 0.22f + i * u * 16;
            r.set(s.left + dx + w * 0.08f, y - u * 5.5f, s.left + dx + w * 0.19f, y + u * 5.5f);
            path.reset();
            AppIcon.squircle(path, r, r.width() * 0.225f);
            fill.setColor(Tile.mix(Hub.tint(PEOPLE[i % PEOPLE.length] + i), Tile.bg, 0.15f));
            c.drawPath(path, fill);
            bar(c, s.left + dx + w * 0.26f, y - u * 1.1f, w * (0.25f + (i % 3) * 0.1f), u * 2.2f, Tile.ink, 255);
        }
        for (int i = 0; i < 12; i++) bar(c, s.right + dx - w * 0.06f, s.top + w * 0.3f + i * u * 6, u * 1.4f, u * 1.4f, i == 0 ? Tile.ACCENT : Tile.dim, 255);
    }

    /** The tools panel: tiles in a grid, dropping from the top. */
    private void tools(Canvas c, RectF s, float in) {
        float w = s.width(), u = w / 100f, dy = -(1 - ease(in)) * s.height();
        fill.setColor(Tile.bg);
        r.set(s.left, s.top + dy, s.right, s.bottom + dy);
        c.drawRect(r, fill);
        String[] t = {"wifi", "bluetooth", "torch", "rotate", "moon", "bell", "camera-off", "mic-off"};
        float gap = u * 3, cell = (w * 0.84f - 3 * gap) / 4;
        for (int i = 0; i < 8; i++) {
            float x = s.left + w * 0.08f + (i % 4) * (cell + gap), y = s.top + w * 0.2f + dy + (i / 4) * (cell + gap);
            r.set(x, y, x + cell, y + cell);
            fill.setColor(i < 2 ? Tile.ACCENT : Tile.tile);
            c.drawRoundRect(r, u * 4, u * 4, fill);
            icon.setColor(i < 2 ? Tile.onAccent : Tile.ink);
            icon.setAlpha(255);
            icon.setStrokeWidth(1.1f * dp);
            Icons.draw(c, t[i], r.centerX(), r.centerY(), cell * 0.45f, icon);
        }
        for (int i = 0; i < 2; i++) { // brightness and volume
            float y = s.top + w * 0.2f + dy + 2 * (cell + gap) + i * u * 14;
            r.set(s.left + w * 0.08f, y, s.right - w * 0.08f, y + u * 10);
            fill.setColor(Tile.tile);
            c.drawRoundRect(r, u * 4, u * 4, fill);
            r.right = r.left + r.width() * (i == 0 ? 0.35f : 0.6f);
            fill.setColor(Tile.mix(Tile.tile, Tile.ink, 0.25f));
            c.drawRoundRect(r, u * 4, u * 4, fill);
        }
    }

    /** Three gestures in turn, 2.4 s each: a finger slides, what it opens comes in, then goes back. */
    private void gestures(Canvas c, RectF s) {
        home(c, s, 1, null);
        long loop = 2400;
        int p = (int) ((t / loop) % 3);
        float k = (t % loop) / (float) loop; // 0..1 within the gesture
        if (p != phase) { phase = p; if (onPhase != null) post(() -> onPhase.accept(phase)); }
        float in = k < 0.15f ? 0 : k < 0.45f ? (k - 0.15f) / 0.3f : k < 0.8f ? 1 : 1 - (k - 0.8f) / 0.2f;
        if (p == 0) hub(c, s, in, 0);
        else if (p == 1) drawer(c, s, in);
        else tools(c, s, in);
        // the finger: a soft dot along the gesture, while it moves
        if (k > 0.1f && k < 0.5f) {
            float m = ease((k - 0.1f) / 0.4f), x, y;
            if (p == 0) { x = s.left + s.width() * (0.15f + 0.6f * m); y = s.centerY(); }
            else if (p == 1) { x = s.right - s.width() * (0.15f + 0.6f * m); y = s.centerY(); }
            else { x = s.centerX(); y = s.top + s.height() * (0.02f + 0.4f * m); }
            fill.setColor(Tile.ink);
            fill.setAlpha(Math.round(110 * (1 - Math.abs(m - 0.5f))));
            c.drawCircle(x, y, s.width() * 0.09f, fill);
            fill.setAlpha(230);
            c.drawCircle(x, y, s.width() * 0.035f, fill);
        }
    }

    /** The island playing: a black pill around the camera, the cover's colour, bars moving. */
    private void island(Canvas c, RectF s) {
        float w = s.width(), u = w / 100f, open = ease(intro * 1.6f - 0.4f);
        float pw = w * (0.22f + 0.5f * open), top = s.top + u * 2;
        r.set(s.centerX() - pw / 2, top, s.centerX() + pw / 2, top + u * 11);
        fill.setColor(0xFF000000);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
        stroke.setColor(Tile.line);
        stroke.setAlpha(255);
        stroke.setStrokeWidth(1 * dp);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, stroke);
        if (open < 0.6f) return;
        cover.set(r.left + u * 2, r.top + u * 2, r.left + u * 9, r.bottom - u * 2);
        fill.setColor(Tile.ACCENT);
        c.drawRoundRect(cover, u * 1.5f, u * 1.5f, fill);
        for (int i = 0; i < 4; i++) {
            float hgt = u * (2 + 4.5f * (0.5f + 0.5f * (float) Math.sin(t / 160.0 + i * 1.3)));
            float bx = r.right - u * 13 + i * u * 2.6f;
            r.set(bx, top + u * 5.5f - hgt / 2, bx + u * 1.4f, top + u * 5.5f + hgt / 2);
            fill.setColor(0xFFF2F2F2);
            c.drawRoundRect(r, u * 0.7f, u * 0.7f, fill);
            r.set(s.centerX() - pw / 2, top, s.centerX() + pw / 2, top + u * 11);
        }
    }

    // ---------- The bar, the AI, the pause ----------

    private static final String[][] TYPED = {{"@marie on mange ?", "message", "message à Marie"}, {"-acheter du pain", "task-add", "nouvelle tâche"},
            {"+10", "timer", "minuteur, 10 min"}, {"?capitale du Japon", "spark", "demander à l'IA"}};

    /** The bar typing one command after the other, 2.6 s each; once written, what it does rises above it. */
    private void search(Canvas c, RectF s) {
        home(c, s, 0.3f, null);
        float w = s.width(), u = w / 100f;
        long loop = 2600;
        int p = (int) ((t / loop) % TYPED.length);
        float k = (t % loop) / (float) loop;
        if (p != phase) { phase = p; if (onPhase != null) post(() -> onPhase.accept(phase)); }
        String full = L.t(TYPED[p][0]);
        int n = Math.min(full.length(), Math.round(full.length() * Math.min(1, k / 0.45f)));
        // the bar, lit
        r.set(s.left + w * 0.06f, s.bottom - u * 16, s.right - w * 0.06f, s.bottom - u * 6);
        fill.setColor(Tile.tile);
        fill.setAlpha(255);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
        stroke.setColor(Tile.ink);
        stroke.setAlpha(255);
        stroke.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, stroke);
        fill.setColor(Tile.ink);
        fill.setTextSize(u * 4.4f);
        fill.setTypeface(Ui.face(500));
        String shown = full.substring(0, n);
        float tx = r.left + u * 5, ty = r.centerY() + u * 1.5f;
        c.drawText(shown, tx, ty, fill);
        if ((t / 400) % 2 == 0 || n < full.length()) { // the caret
            fill.setColor(Tile.ACCENT);
            float cx = tx + fill.measureText(shown) + u * 0.6f;
            c.drawRect(cx, r.centerY() - u * 2.4f, cx + u * 0.7f, r.centerY() + u * 2.4f, fill);
        }
        // what it does, once written
        float a = ease((k - 0.45f) / 0.15f) * (k > 0.92f ? 1 - (k - 0.92f) / 0.08f : 1);
        if (a <= 0) return;
        float top = r.top - u * 15 + (1 - a) * u * 3;
        r.set(s.left + w * 0.06f, top, s.right - w * 0.06f, top + u * 12);
        fill.setColor(Tile.tile);
        fill.setAlpha(Math.round(255 * a));
        c.drawRoundRect(r, u * 3, u * 3, fill);
        fill.setColor(Tile.ACCENT);
        fill.setAlpha(Math.round(255 * a));
        c.drawCircle(r.left + u * 7, r.centerY(), u * 3.6f, fill);
        icon.setColor(Tile.onAccent);
        icon.setAlpha(Math.round(255 * a));
        icon.setStrokeWidth(1.1f * dp);
        Icons.draw(c, TYPED[p][1], r.left + u * 7, r.centerY(), u * 4.6f, icon);
        fill.setColor(Tile.ink);
        fill.setAlpha(Math.round(255 * a));
        fill.setTextSize(u * 4f);
        c.drawText(L.t(TYPED[p][2]), r.left + u * 14, r.centerY() + u * 1.4f, fill);
    }

    /** A question, then the answer writing itself line by line, as on the phone; nothing goes out (offline()). */
    private void ai(Canvas c, RectF s) {
        float w = s.width(), u = w / 100f;
        fill.setColor(Tile.bg);
        c.drawRect(s, fill);
        icon.setColor(Tile.ACCENT);
        icon.setAlpha(255);
        icon.setStrokeWidth(1.2f * dp);
        Icons.draw(c, "spark", s.left + w * 0.13f, s.top + w * 0.2f, u * 7, icon);
        bar(c, s.left + w * 0.22f, s.top + w * 0.18f, w * 0.12f, u * 2.4f, Tile.ink, 255);
        bar(c, s.left + w * 0.22f, s.top + w * 0.23f, w * 0.3f, u * 1.6f, Tile.dim, 255);
        long loop = 5200;
        float k = (t % loop) / (float) loop, q = ease(k / 0.12f);
        // the question, on the right
        r.set(s.right - w * 0.62f, s.top + w * 0.42f + (1 - q) * u * 3, s.right - w * 0.06f, s.top + w * 0.42f + u * 11 + (1 - q) * u * 3);
        fill.setColor(Tile.mix(Tile.bg, Tile.ACCENT, 0.3f));
        fill.setAlpha(Math.round(255 * q));
        c.drawRoundRect(r, u * 5, u * 5, fill);
        bar(c, r.left + u * 5, r.centerY() - u * 0.9f, r.width() - u * 10, u * 1.8f, Tile.ink, 255 * q);
        // the answer, a line every few hundred ms
        float[] lens = {0.84f, 0.78f, 0.86f, 0.62f, 0.8f, 0.48f};
        for (int i = 0; i < lens.length; i++) {
            float li = ease((k - 0.2f - i * 0.07f) / 0.08f) * (k > 0.93f ? 1 - (k - 0.93f) / 0.07f : 1);
            if (li <= 0) break;
            bar(c, s.left + w * 0.08f, s.top + w * 0.66f + i * u * 6.5f, w * lens[i] * li, u * 2f, Tile.ink, 255 * Math.min(1, li * 1.5f));
        }
        // the field at the bottom
        r.set(s.left + w * 0.06f, s.bottom - u * 16, s.right - w * 0.2f, s.bottom - u * 6);
        fill.setColor(Tile.tile);
        fill.setAlpha(255);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
        fill.setColor(Tile.ACCENT);
        c.drawCircle(s.right - w * 0.11f, r.centerY(), r.height() / 2, fill);
    }

    /** The pause before an app: its icon dimmed, the seconds counting down, the way out under them. */
    private void limits(Canvas c, RectF s) {
        float w = s.width(), u = w / 100f;
        fill.setColor(Tile.bg);
        c.drawRect(s, fill);
        float cx = s.centerX(), cy = s.top + s.height() * 0.34f, side = w * 0.26f;
        r.set(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
        path.reset();
        AppIcon.squircle(path, r, side * 0.225f);
        fill.setColor(Tile.mix(Hub.tint("Alex"), Tile.bg, 0.45f));
        c.drawPath(path, fill);
        icon.setColor(Tile.onAccent);
        icon.setAlpha(170);
        icon.setStrokeWidth(1.4f * dp);
        Icons.draw(c, "camera", cx, cy, side * 0.45f, icon);
        int left = 5 - (int) ((t / 900) % 5); // 5 4 3 2 1, again
        fill.setColor(Tile.ink);
        fill.setAlpha(255);
        fill.setTextSize(w * 0.2f);
        fill.setTypeface(Ui.face(600));
        fill.setTextAlign(Paint.Align.CENTER);
        c.drawText(String.valueOf(left), cx, cy + side * 0.5f + w * 0.24f, fill);
        fill.setTextAlign(Paint.Align.LEFT);
        bar(c, cx - w * 0.25f, cy + side * 0.5f + w * 0.31f, w * 0.5f, u * 2, Tile.dim, 255);
        bar(c, cx - w * 0.17f, cy + side * 0.5f + w * 0.36f, w * 0.34f, u * 2, Tile.dim, 255);
        // the way out, the calm choice lit
        r.set(s.left + w * 0.1f, s.bottom - u * 30, s.right - w * 0.1f, s.bottom - u * 20);
        fill.setColor(Tile.ACCENT);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
        bar(c, r.centerX() - w * 0.14f, r.centerY() - u, w * 0.28f, u * 2, Tile.onAccent, 255);
        r.set(s.left + w * 0.1f, s.bottom - u * 17, s.right - w * 0.1f, s.bottom - u * 7);
        bar(c, r.centerX() - w * 0.1f, r.centerY() - u, w * 0.2f, u * 2, Tile.dim, 255);
    }

    // ---------- What a setting does, in a picture ----------

    /** When, as a fraction of the day drawn (7 h to 21 h), apps' notifications and messages arrive. */
    private static final float[] APPS = {0.04f, 0.1f, 0.16f, 0.2f, 0.27f, 0.36f, 0.43f, 0.5f, 0.57f, 0.61f, 0.69f, 0.75f, 0.83f, 0.9f}, MSGS = {0.24f, 0.66f};

    /**
     * The digest along a day: a cursor runs from morning to evening, the apps' notifications (grey) pile up above the
     * next digest hour and go out together when it comes; messages and calls (red) go straight through.
     */
    private void digest(Canvas c, float w, float h) {
        if (hours == null) hours = Digest.hours(getContext().getSharedPreferences("tessel", 0));
        float x0 = w * 0.06f, x1 = w * 0.94f, y = h * 0.5f, u = dp;
        float cur = (t % 7000) / 7000f; // the time of day drawn
        float[] marks = new float[hours.length];
        for (int i = 0; i < hours.length; i++) marks[i] = (hours[i] - 7) / 14f;
        // the day's line, done and to come
        float cx = x0 + (x1 - x0) * cur;
        fill.setColor(Tile.line);
        c.drawRoundRect(x0, y - u, x1, y + u, u, u, fill);
        fill.setColor(Tile.dim);
        c.drawRoundRect(x0, y - u, cx, y + u, u, u, fill);
        fill.setTextSize(11 * dp * Math.min(1.3f, getResources().getConfiguration().fontScale));
        fill.setTypeface(Ui.face(500));
        fill.setTextAlign(Paint.Align.CENTER);
        for (float m : marks) { // each digest hour: a bell, lit for a moment as it goes out
            float mx = x0 + (x1 - x0) * m, since = cur - m;
            boolean ring = since >= 0 && since < 0.08f;
            fill.setColor(ring ? Tile.ACCENT : Tile.tile);
            c.drawCircle(mx, y, 11 * u * (ring ? 1 + 0.25f * (1 - since / 0.08f) : 1), fill);
            icon.setColor(ring ? Tile.onAccent : Tile.dim);
            icon.setAlpha(255);
            icon.setStrokeWidth(1.4f * dp);
            Icons.draw(c, "bell", mx, y, 13 * u, icon);
            fill.setColor(Tile.dim);
            c.drawText(Math.round(7 + m * 14) + " h", mx, y + 30 * u, fill);
        }
        fill.setTextAlign(Paint.Align.LEFT);
        // the apps': waiting above their digest, gone once it rang
        int[] waiting = new int[marks.length + 1];
        for (float a : APPS) {
            if (a > cur) continue;
            int m = 0;
            while (m < marks.length && marks[m] < a) m++;
            if (m < marks.length && cur >= marks[m] + 0.04f) continue; // out with the digest
            float mx = m < marks.length ? x0 + (x1 - x0) * marks[m] : x1;
            float k = m < marks.length && cur >= marks[m] ? 1 - (cur - marks[m]) / 0.04f : ease((cur - a) / 0.03f);
            int i = Math.min(5, waiting[m]++); // six high at most: past that they pile on the top one
            float fall = m < marks.length && cur >= marks[m] ? -(1 - k) * 20 * u : 0;
            float from = x0 + (x1 - x0) * a, dx = (mx - from) * ease((cur - a) / 0.05f);
            fill.setColor(Tile.dim);
            fill.setAlpha(Math.round(255 * Math.max(0, Math.min(1, k))));
            c.drawCircle(from + dx, y - 22 * u - i * 8 * u + fall, 3.4f * u, fill);
        }
        // messages and calls: through at once, rising off the line
        for (float m : MSGS) {
            float since = cur - m;
            if (since < 0 || since > 0.1f) continue;
            float k = since / 0.1f, mx = x0 + (x1 - x0) * m;
            fill.setColor(Tile.ACCENT);
            fill.setAlpha(Math.round(255 * (1 - k)));
            c.drawCircle(mx, y - 6 * u - k * 50 * u, 4.5f * u, fill);
        }
        fill.setAlpha(255);
        // the cursor: now
        fill.setColor(Tile.ink);
        c.drawCircle(cx, y, 4 * u, fill);
        // what the dots are, one line each
        float ly = h * 0.8f;
        fill.setTextSize(12 * dp * Math.min(1.3f, getResources().getConfiguration().fontScale));
        fill.setColor(Tile.dim);
        c.drawCircle(x0 + 4 * u, ly - 4 * u, 3.4f * u, fill);
        c.drawText(L.t("applis, au résumé"), x0 + 14 * u, ly, fill);
        ly += 18 * u;
        fill.setColor(Tile.ACCENT);
        c.drawCircle(x0 + 4 * u, ly - 4 * u, 4 * u, fill);
        fill.setColor(Tile.dim);
        c.drawText(L.t("messages et appels, tout de suite"), x0 + 14 * u, ly, fill);
    }

    /** The drawer's icon styles side by side, the one chosen lit: iOS squircles, round, Tessel's quiet mono. */
    private void icons(Canvas c, float w, float h) {
        android.content.SharedPreferences sp = getContext().getSharedPreferences("tessel", 0);
        String chosen = HomeOpen.iconStyle(sp);
        String[] styles = Plus.has(sp) ? new String[]{"ios", "round", "square", "mono", "accent"} : new String[]{"ios", "round", "mono"},
                glyphs = {"camera", "message", "music"};
        int[] tints = {Hub.tint("Alex"), Hub.tint("Sam"), Hub.tint("Noa")};
        int n = styles.length, per = n > 3 ? 2 : 3; // five styles: two icons each, so they stay big enough to tell apart
        float col = w / n, side = Math.min(col * (per == 2 ? 0.3f : 0.26f), h * 0.36f), gap = side * (per == 2 ? 0.22f : 0.16f);
        for (int s = 0; s < n; s++) {
            boolean lit = styles[s].equals(chosen);
            float k = ease(intro * 1.6f - s * 0.15f), cxCol = col * s + col / 2, top = h * 0.2f + (1 - k) * 10 * dp;
            String st = styles[s];
            boolean quiet = st.equals("mono") || st.equals("accent");
            for (int i = 0; i < per; i++) {
                float x = cxCol - (side * per + gap * (per - 1)) / 2f + i * (side + gap), y2 = top + (i == 1 ? side * 0.35f : 0); // a little stagger, as a hand of cards
                r.set(x, y2, x + side, y2 + side);
                path.reset();
                if (st.equals("ios")) AppIcon.squircle(path, r, side * 0.225f);
                else if (st.equals("square")) path.addRoundRect(r, side * 0.09f, side * 0.09f, Path.Direction.CW);
                else path.addOval(r, Path.Direction.CW);
                fill.setColor(quiet ? Tile.tile : tints[i]);
                fill.setAlpha(Math.round(255 * k * (lit ? 1 : 0.55f)));
                c.drawPath(path, fill);
                icon.setColor(st.equals("accent") ? Tile.accentInk : quiet ? Tile.ink : Tile.onAccent);
                icon.setAlpha(Math.round(255 * k * (lit ? 1 : 0.55f)));
                icon.setStrokeWidth(1.4f * dp);
                Icons.draw(c, glyphs[i], r.centerX(), r.centerY(), side * 0.5f, icon);
            }
            if (lit) { fill.setColor(Tile.ACCENT); fill.setAlpha(Math.round(255 * k)); c.drawCircle(cxCol, h * 0.86f, 3.5f * dp, fill); }
        }
    }

    /**
     * The home in both themes, dark and light, the one that applies lit: its time in the format chosen, the row of
     * hours with this hour in the accent, and its buttons in their shape. What the page sets, seen without going home.
     */
    private void themes(Canvas c, float w, float h) {
        android.content.SharedPreferences sp = getContext().getSharedPreferences("tessel", 0);
        boolean nightNow = Tile.bg == 0xFF000000, auto = sp.getString("theme", "auto").equals("auto"); // auto: both, neither outlined
        java.util.Calendar now = java.util.Calendar.getInstance();
        String time = Today.fmt(Today.h24(getContext()) ? "HH:mm" : "h:mm").format(now.getTime()); // cached: this draws each frame of the intro
        int hour = now.get(java.util.Calendar.HOUR_OF_DAY);
        String clock = Today.clockStyle(getContext()), hoursRow = Today.DayDots.style(getContext()); // the ones chosen, not a stock picture
        Today.Dial dial = clock.equals("hands") ? new Today.Dial(now.getTime()) : null;
        float sw = Math.min(w * 0.36f, h * 0.62f), sh = h * 0.86f, gap = w * 0.06f, corner = Today.corner(sp) / 18f;
        for (int s = 0; s < 2; s++) {
            boolean dark = s == 0, lit = dark == nightNow;
            int bg = dark ? 0xFF000000 : 0xFFE9E9E9, tile = dark ? 0xFF1C1C1C : 0xFFFFFFFF, ink = dark ? 0xFFF2F2F2 : 0xFF141414,
                    edge = dark ? 0xFF2A2A2A : 0xFFCFCFCF;
            float k = ease(intro * 1.6f - s * 0.15f), a = k * (lit || auto ? 1 : 0.5f);
            if (auto) lit = false;
            float x0 = w / 2f + (s == 0 ? -gap / 2 - sw : gap / 2), y0 = (h - sh) / 2f + (1 - k) * 10 * dp;
            r.set(x0, y0, x0 + sw, y0 + sh);
            fill.setColor(bg); fill.setAlpha(Math.round(255 * a)); c.drawRoundRect(r, sw * 0.12f, sw * 0.12f, fill);
            stroke.setColor(lit ? Tile.ACCENT : edge); stroke.setAlpha(Math.round(255 * a)); stroke.setStrokeWidth((lit ? 1.6f : 1f) * dp);
            c.drawRoundRect(r, sw * 0.12f, sw * 0.12f, stroke);
            float pad = sw * 0.1f, x = x0 + pad, inner = sw - 2 * pad;
            clockPic(c, clock, dial, time, now, x, y0 + sh * 0.27f, sh, ink, a);
            if (Setup.on(sp, "show_dots")) rowPic(c, hoursRow, hour, now.get(java.util.Calendar.MINUTE), x, inner, y0 + sh * 0.4f, ink, a);
            float bw = (inner - 3 * pad * 0.5f) / 4f, bh = bw * 1.05f, by = y0 + sh * 0.52f; // two rows of buttons, in their shape
            for (int row = 0; row < 2; row++) for (int i = 0; i < 4; i++) {
                float bx = x + i * (bw + pad * 0.5f), top = by + row * (bh + pad * 0.5f);
                r.set(bx, top, bx + bw, top + bh);
                fill.setColor(tile); fill.setAlpha(Math.round(255 * a));
                float rad = Math.min(bw / 2f, bw * 0.3f * corner);
                c.drawRoundRect(r, rad, rad, fill);
                fill.setColor(ink); fill.setAlpha(Math.round(200 * a));
                c.drawCircle(r.centerX(), r.centerY(), bw * 0.12f, fill);
            }
        }
    }

    /** The clock in the style chosen, small, its baseline at y: the time (fine, in dots, the day's number) or the dial. */
    private void clockPic(Canvas c, String style, Today.Dial d, String time, java.util.Calendar now, float x, float y, float sh, int ink, float a) {
        fill.setTextAlign(Paint.Align.LEFT);
        fill.setColor(ink);
        fill.setAlpha(Math.round(255 * a));
        switch (style) {
            case "hands": {
                d.ink = ink;
                int side = Math.round(sh * 0.17f);
                d.setBounds(Math.round(x), Math.round(y - side), Math.round(x) + side, Math.round(y));
                d.draw(c);
                return;
            }
            case "date":
                fill.setTypeface(Ui.face(500));
                fill.setTextSize(sh * 0.08f);
                c.drawText(Today.fmt("EEEE").format(now.getTime()), x, y - sh * 0.085f, fill);
                c.drawText(Today.fmt("d MMMM").format(now.getTime()), x, y, fill);
                return;
            case "big":
                fill.setTypeface(Ui.face(600));
                fill.setTextSize(sh * 0.17f);
                c.drawText(Today.fmt("d").format(now.getTime()), x, y, fill);
                return;
            default: // thin, dots
                fill.setTypeface(style.equals("dots") ? Ui.doto() : Ui.face(300));
                fill.setTextSize(sh * 0.15f);
                c.drawText(time, x, y, fill);
        }
    }

    /** The row of hours in the style chosen, as on the home; the minutes under this hour for the clock. */
    private void rowPic(Canvas c, String style, int hour, int minute, float x, float inner, float y, int ink, float a) {
        float m = Math.max(2f, inner / 60f); // a mark's room
        if (style.equals("line")) {
            float at = x + inner * (hour + minute / 60f) / 24f;
            stroke.setColor(ink); stroke.setStrokeWidth(m * 0.5f);
            stroke.setAlpha(Math.round(60 * a)); c.drawLine(at, y, x + inner, y, stroke);
            stroke.setAlpha(Math.round(235 * a)); c.drawLine(x, y, at, y, stroke);
            fill.setColor(Tile.ACCENT); fill.setAlpha(Math.round(255 * a)); c.drawCircle(at, y, m * 0.7f, fill);
            return;
        }
        int per = style.equals("clock") ? 6 : 24; // as on the home: blocks only with the minutes
        for (int i = 0; i < 24; i++) {
            float cx = x + Today.DayDots.at(i, 24, per, inner + m, m) - m / 2f;
            fill.setColor(i == hour ? Tile.ACCENT : ink);
            fill.setAlpha(Math.round(255 * a * (i == hour ? 1 : i < hour ? 0.9f : 0.25f)));
            if (style.equals("ticks") || style.equals("clock")) c.drawRect(cx - m * 0.18f, y - m * 0.7f, cx + m * 0.18f, y + m * 0.7f, fill);
            else if (style.equals("squares")) c.drawRect(cx - m * 0.35f, y - m * 0.35f, cx + m * 0.35f, y + m * 0.35f, fill);
            else c.drawCircle(cx, y, m * 0.38f, fill);
        }
        if (!style.equals("clock")) return;
        float span = inner / 3.4f, hx = x + Today.DayDots.at(hour, 24, per, inner + m, m) - m / 2f;
        float x0 = Math.max(x, Math.min(x + inner - span, hx - span / 2f));
        for (int i = 0; i < 12; i++) {
            float cx = x0 + Today.DayDots.at(i, 12, 3, span + m, m) - m / 2f;
            fill.setColor(i == minute / 5 ? Tile.ACCENT : ink);
            fill.setAlpha(Math.round(255 * a * (i == minute / 5 ? 1 : i < minute / 5 ? 0.9f : 0.25f)));
            c.drawRect(cx - m * 0.15f, y + m * 1.6f, cx + m * 0.15f, y + m * 2.6f, fill);
        }
    }

    /** The home's buttons in both surfaces, outlined and full, the one chosen lit. */
    private void surfaces(Canvas c, float w, float h) {
        String[] glyphs = {"list", "calendar", "maps"};
        float col = w / 2f, side = Math.min(col * 0.24f, h * 0.5f), gap = side * 0.18f;
        for (int s = 0; s < 2; s++) {
            boolean full = s == 1, lit = full == Tile.soft;
            float k = ease(intro * 1.6f - s * 0.15f), cxCol = col * s + col / 2, top = h * 0.22f + (1 - k) * 10 * dp;
            for (int i = 0; i < 3; i++) {
                float x = cxCol - side * 1.5f - gap + i * (side + gap);
                r.set(x, top, x + side, top + side);
                int a = Math.round(255 * k * (lit ? 1 : 0.5f));
                if (full) { fill.setColor(Tile.tile); fill.setAlpha(a); c.drawRoundRect(r, side * 0.28f, side * 0.28f, fill); }
                else { stroke.setColor(Tile.dim); stroke.setAlpha(a); stroke.setStrokeWidth(1.2f * dp); c.drawRoundRect(r, side * 0.28f, side * 0.28f, stroke); }
                icon.setColor(Tile.ink);
                icon.setAlpha(a);
                icon.setStrokeWidth(1.3f * dp);
                Icons.draw(c, glyphs[i], r.centerX(), r.centerY(), side * 0.45f, icon);
            }
            if (lit) { fill.setColor(Tile.ACCENT); fill.setAlpha(Math.round(255 * k)); c.drawCircle(cxCol, h * 0.86f, 3.5f * dp, fill); }
        }
    }

    /** The parts the backup page has ticked, read once: each toggle rebuilds the page, and this scene with it. */
    private String[] parts;

    /** The backup: the parts ticked below, one after the other, travel along a dashed line into a folder. */
    private void backup(Canvas c, float w, float h) {
        if (parts == null) {
            android.content.SharedPreferences sp = getContext().getSharedPreferences("tessel", 0);
            String[][] all = {{Backup.NOTES, "note"}, {Backup.TASKS, "checklist"}, {Backup.SETTINGS, "settings"}, {Backup.JOURNAL, "book"}, {Backup.CHAT, "spark"}};
            java.util.List<String> on = new java.util.ArrayList<>();
            for (String[] a : all) if (Backup.on(sp, a[0])) on.add(a[1]);
            parts = on.toArray(new String[0]);
        }
        String[] what = parts;
        int n = what.length;
        float k = ease(intro), big = Math.min(w * 0.11f, h * 0.26f), cy = h * 0.5f + (1 - k) * 10 * dp;
        float side = Math.min(big, h / (Math.max(n, 1) * 1.25f + 0.1f)), gap = side * 0.25f; // five parts: smaller, still in the height
        float x0 = w * 0.5f - big * 3.4f, fx = w * 0.5f + big * 2.6f, tx = x0 + (big - side) / 2;
        int a = Math.round(255 * k);
        float stack = n * side + (n - 1) * gap;
        for (int i = 0; i < n; i++) { // the kinds ticked, stacked on the left
            float y = cy - stack / 2 + i * (side + gap);
            r.set(tx, y, tx + side, y + side);
            fill.setColor(Tile.tile);
            fill.setAlpha(a);
            c.drawRoundRect(r, side * 0.28f, side * 0.28f, fill);
            icon.setColor(Tile.ink);
            icon.setAlpha(a);
            icon.setStrokeWidth(1.3f * dp);
            Icons.draw(c, what[i], r.centerX(), r.centerY(), side * 0.5f, icon);
        }
        stroke.setColor(Tile.dim);
        stroke.setAlpha(a);
        stroke.setStrokeWidth(1.4f * dp);
        stroke.setPathEffect(dash(3 * dp, 4 * dp));
        c.drawLine(x0 + big + big * 0.25f, cy, fx - big, cy, stroke);
        stroke.setPathEffect(null);
        float m = 0;
        if (n > 0) {
            float cycle = (t % 4200) / 4200f; // each kind in turn: leaves its place, slides, drops into the folder
            int which = (int) ((t / 4200) % n);
            m = ease(Math.min(1, cycle / 0.7f));
            float sy = cy - stack / 2 + which * (side + gap) + side / 2;
            float px = x0 + big / 2 + (fx - x0 - big / 2) * m, py = sy + (cy - sy) * Math.min(1, m * 2.5f);
            float small = side * 0.6f * (1 - 0.4f * m);
            r.set(px - small / 2, py - small / 2, px + small / 2, py + small / 2);
            fill.setColor(Tile.ACCENT);
            fill.setAlpha(Math.round(a * (cycle < 0.85f ? 1 : (1 - cycle) / 0.15f)));
            c.drawRoundRect(r, small * 0.28f, small * 0.28f, fill);
            icon.setColor(Tile.onAccent);
            icon.setAlpha(fill.getAlpha());
            icon.setStrokeWidth(1.2f * dp);
            Icons.draw(c, what[which], px, py, small * 0.5f, icon);
        }
        icon.setColor(m > 0.95f ? Tile.ACCENT : Tile.ink); // the folder, lit as each one lands
        icon.setAlpha(a);
        icon.setStrokeWidth(1.6f * dp);
        Icons.draw(c, "folder", fx, cy, big * 1.3f, icon);
    }

    /** Performance: processor, memory and battery, three meters that breathe as a phone at work. */
    private void perf(Canvas c, float w, float h) {
        String[] what = {"gauge", "spark", "power"};
        float[] base = {0.35f, 0.6f, 0.78f}, swing = {0.25f, 0.08f, 0.0f};
        float k = ease(intro), row = h / 4.2f, len = w * 0.5f, x = w * 0.5f - len / 2 + row * 0.4f, th = 6 * dp;
        for (int i = 0; i < 3; i++) {
            float y = h * 0.5f + (i - 1) * row + (1 - k) * 10 * dp;
            int a = Math.round(255 * ease(intro * 1.6f - i * 0.15f));
            icon.setColor(Tile.ink);
            icon.setAlpha(a);
            icon.setStrokeWidth(1.4f * dp);
            Icons.draw(c, what[i], x - row * 0.8f, y, row * 0.5f, icon);
            bar(c, x, y - th / 2, len, th, Tile.line, a);
            float v = base[i] + swing[i] * (float) Math.sin(t / 700.0 + i * 1.7) - (i == 2 ? (t % 20000) / 20000f * 0.1f : 0);
            bar(c, x, y - th / 2, len * Math.max(0.08f, Math.min(1, v)), th, i == 0 ? Tile.ACCENT : Tile.dim, a);
        }
    }

    /** Santé's: a week of steps as seven bars rising, today's in the accent, the footprints beside them. */
    private void steps(Canvas c, float w, float h) {
        float[] v = {0.55f, 0.8f, 0.4f, 0.7f, 0.95f, 0.6f, 0.75f};
        float k = ease(intro), bw = 10 * dp, gap = 12 * dp, total = 7 * bw + 6 * gap, x0 = w / 2 - total / 2 + 18 * dp, base = h * 0.82f, top = h * 0.62f;
        icon.setColor(Tile.ink);
        icon.setAlpha(Math.round(255 * k));
        icon.setStrokeWidth(1.4f * dp);
        Icons.draw(c, "steps", x0 - 36 * dp, h * 0.5f, 26 * dp, icon);
        for (int i = 0; i < 7; i++) {
            float grow = ease(intro * 1.6f - i * 0.08f), len = top * v[i] * grow;
            fill.setColor(i == 6 ? Tile.ACCENT : Tile.dim);
            fill.setAlpha(Math.round(255 * grow));
            r.set(x0 + i * (bw + gap), base - len, x0 + i * (bw + gap) + bw, base);
            c.drawRoundRect(r, bw / 2, bw / 2, fill);
        }
    }

    // ---------- Around the phone ----------

    /** The AI's: a cloud, crossed, along a line that stops short of it: nothing leaves for it. */
    private void offline(Canvas c, RectF phone) {
        float k = ease(intro * 1.5f - 0.5f);
        float y = phone.top + phone.height() * 0.2f, x0 = phone.right + 6 * dp, x1 = Math.min(getWidth() - 30 * dp, phone.right + phone.width() * 0.45f);
        stroke.setColor(Tile.dim);
        stroke.setAlpha(Math.round(255 * k));
        stroke.setStrokeWidth(1.4f * dp);
        stroke.setPathEffect(dash(3 * dp, 4 * dp));
        c.drawLine(x0, y, (x0 + x1) / 2 - 8 * dp, y, stroke);
        stroke.setPathEffect(null);
        icon.setColor(Tile.dim);
        icon.setAlpha(Math.round(255 * k));
        icon.setStrokeWidth(1.5f * dp);
        Icons.draw(c, "cloud", x1, y, 22 * dp, icon);
        stroke.setColor(Tile.ACCENT);
        stroke.setAlpha(Math.round(255 * k));
        stroke.setStrokeWidth(2 * dp);
        c.drawLine(x1 - 13 * dp, y - 13 * dp, x1 + 13 * dp, y + 13 * dp, stroke);
    }


    /** The shield over the phone, the lock in it; the weather alone goes out, along a dotted line, to a cloud. */
    private void privacy(Canvas c, RectF phone) {
        float k = ease(intro * 1.5f - 0.3f), s = phone.width() * 0.55f * (0.85f + 0.15f * k);
        fill.setColor(Tile.bg);
        fill.setAlpha(Math.round(255 * k));
        c.drawCircle(phone.centerX(), phone.centerY() - phone.height() * 0.06f, s * 0.62f, fill);
        icon.setColor(Tile.ACCENT);
        icon.setAlpha(Math.round(255 * k));
        icon.setStrokeWidth(2.2f * dp);
        Icons.draw(c, "shield", phone.centerX(), phone.centerY() - phone.height() * 0.06f, s, icon);
        icon.setStrokeWidth(1.8f * dp);
        Icons.draw(c, "lock", phone.centerX(), phone.centerY() - phone.height() * 0.06f, s * 0.38f, icon);
        // the one way out
        float y = phone.top + phone.height() * 0.2f, x0 = phone.right + 6 * dp, x1 = Math.min(getWidth() - 30 * dp, phone.right + phone.width() * 0.45f);
        stroke.setColor(Tile.dim);
        stroke.setAlpha(Math.round(255 * ease(intro * 1.5f - 0.6f)));
        stroke.setStrokeWidth(1.4f * dp);
        float off = -(t / 30f) % (10 * dp);
        stroke.setPathEffect(new DashPathEffect(new float[]{3 * dp, 4 * dp}, off));
        c.drawLine(x0, y, x1 - 14 * dp, y, stroke);
        stroke.setPathEffect(null);
        icon.setColor(Tile.ink);
        icon.setAlpha(stroke.getAlpha());
        icon.setStrokeWidth(1.5f * dp);
        Icons.draw(c, "cloud", x1, y, 22 * dp, icon);
        fill.setColor(Tile.dim);
        fill.setAlpha(stroke.getAlpha());
        fill.setTextSize(11 * dp * Math.min(1.3f, getResources().getConfiguration().fontScale));
        fill.setTypeface(Ui.face(500));
        fill.setTextAlign(Paint.Align.CENTER);
        c.drawText(L.t("≈ 1 km"), x1, y + 26 * dp, fill);
        fill.setTextAlign(Paint.Align.LEFT);
    }

    /** What the step is about, as an icon on a red disc at the phone's corner. */
    private void badge(Canvas c, RectF phone, String name) {
        float k = ease(intro * 1.6f - 0.5f), rad = phone.width() * 0.16f * (0.6f + 0.4f * k);
        float cx = phone.right - phone.width() * 0.02f, cy = phone.top + phone.height() * 0.1f;
        fill.setColor(Tile.bg);
        fill.setAlpha(Math.round(255 * k));
        c.drawCircle(cx, cy, rad + 4 * dp, fill);
        fill.setColor(Tile.ACCENT);
        fill.setAlpha(Math.round(255 * k));
        c.drawCircle(cx, cy, rad, fill);
        icon.setColor(Tile.onAccent);
        icon.setAlpha(Math.round(255 * k));
        icon.setStrokeWidth(1.8f * dp);
        Icons.draw(c, name, cx, cy, rad * 1.05f, icon);
    }

    /**
     * What supporting adds, playing: the time in Doto's dots, its colon in a colour that walks the accents (the one
     * lit in the row below), and three buttons whose corners breathe from sharp to round.
     */
    private void plus(Canvas c, float w, float h) {
        int[] accents = SetupBase.ACCENTS;
        int at = (int) ((t / 1400) % accents.length);
        float k = ease(intro * 1.6f), lift = (1 - k) * 12 * dp;
        java.util.Calendar now = java.util.Calendar.getInstance();
        String hh = String.format(L.locale(), Today.h24(getContext()) ? "%02d" : "%d", Today.h24(getContext()) ? now.get(java.util.Calendar.HOUR_OF_DAY) : (now.get(java.util.Calendar.HOUR) == 0 ? 12 : now.get(java.util.Calendar.HOUR))),
                mm = String.format(L.locale(), "%02d", now.get(java.util.Calendar.MINUTE));
        fill.setTypeface(Ui.doto());
        fill.setTextAlign(Paint.Align.LEFT);
        fill.setTextSize(h * 0.34f);
        float wh = fill.measureText(hh), wc = fill.measureText(":"), wm = fill.measureText(mm), x = (w - wh - wc - wm) / 2, base = h * 0.42f + lift;
        fill.setColor(Tile.ink); fill.setAlpha(Math.round(255 * k));
        c.drawText(hh, x, base, fill);
        c.drawText(mm, x + wh + wc, base, fill);
        fill.setColor(accents[at] == 0xFFF2F2F2 && Tile.bg != 0xFF000000 ? Tile.ink : accents[at]); fill.setAlpha(Math.round(255 * k));
        c.drawText(":", x + wh, base, fill);
        float dot = Math.min(w / 30f, 5.5f * dp), step = dot * 3.4f, dx = w / 2f - step * (accents.length - 1) / 2f, dy = h * 0.58f + lift;
        for (int i = 0; i < accents.length; i++) {
            fill.setColor(accents[i]); fill.setAlpha(Math.round(255 * k * (i == at ? 1 : 0.45f)));
            c.drawCircle(dx + i * step, dy, i == at ? dot * 1.3f : dot, fill);
        }
        float breathe = 0.5f - 0.5f * (float) Math.cos(t / 2200.0 * Math.PI * 2), bw = h * 0.2f, gap = bw * 0.22f, by = h * 0.7f + lift;
        float bx = w / 2f - (3 * bw + 2 * gap) / 2f;
        for (int i = 0; i < 3; i++) {
            r.set(bx + i * (bw + gap), by, bx + i * (bw + gap) + bw, by + bw * 0.8f);
            float rad = bw * (0.06f + 0.34f * breathe);
            fill.setColor(Tile.tile); fill.setAlpha(Math.round(255 * k));
            c.drawRoundRect(r, rad, rad, fill);
            icon.setColor(i == 1 ? accents[at] : Tile.ink); icon.setAlpha(Math.round(255 * k)); icon.setStrokeWidth(1.4f * dp);
            Icons.draw(c, new String[]{"list", "calendar", "maps"}[i], r.centerX(), r.centerY(), bw * 0.34f, icon);
        }
    }
}
