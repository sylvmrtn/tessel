package app.tessel;

import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * An adaptive icon cut to the iOS shape, as in Opale: the system's own mask varies by phone (a circle on Pixels).
 * AOSP and GrapheneOS's black and white system icons get iOS-style colours.
 */
final class AppIcon extends AdaptiveIconDrawable {
    private final Path clip = new Path();
    private int alpha = 255;
    /** Google's store, as GrapheneOS runs it: in a sandbox. Its icon sinks in sand, with a bucket and a spade. */
    static final String SANDBOX = "com.android.vending";
    private boolean sandbox;

    /** Top, bottom, drawing (0: the app's glyph in white). */
    /**
     * The drawer's icon style, from the réglages ("icon_style"): ios (the default), round, or mono (Tessel's quiet one);
     * for supporters also square (barely rounded) and accent (mono's glyph in the accent, as Nothing's).
     */
    static String style = "ios";

    private static final java.util.Map<String, int[]> SYSTEM = java.util.Map.ofEntries(
            java.util.Map.entry("com.android.dialer", new int[] {0xFF67E66F, 0xFF28B93F, 0}),
            java.util.Map.entry("com.android.messaging", new int[] {0xFF67E66F, 0xFF28B93F, R.drawable.sys_messages}),
            java.util.Map.entry("com.android.settings", new int[] {0xFFA9A9B0, 0xFF66666C, 0}),
            java.util.Map.entry("com.android.deskclock", new int[] {0xFF2C2C2E, 0xFF0A0A0B, R.drawable.sys_clock}),
            java.util.Map.entry("com.android.calculator2", new int[] {0xFF48484C, 0xFF1C1C1E, R.drawable.sys_calculator}),
            java.util.Map.entry("com.android.contacts", new int[] {0xFFC4BBB0, 0xFF8C8378, R.drawable.sys_contacts}),
            java.util.Map.entry("com.android.documentsui", new int[] {0xFFFFFFFF, 0xFFEDEDF2, R.drawable.sys_files}),
            java.util.Map.entry("com.android.gallery3d", new int[] {0xFFFFB454, 0xFFFF5478, R.drawable.sys_gallery}),
            java.util.Map.entry("app.grapheneos.camera", new int[] {0xFF6E6E74, 0xFF2C2C2E, 0}),
            java.util.Map.entry("app.grapheneos.apps", new int[] {0xFF34B5FF, 0xFF1668F2, 0}),
            java.util.Map.entry("app.grapheneos.info", new int[] {0xFF8583F5, 0xFF4B48CF, 0}),
            java.util.Map.entry("app.grapheneos.pdfviewer", new int[] {0xFFFF7A6B, 0xFFE0302B, 0}),
            java.util.Map.entry("app.attestation.auditor", new int[] {0xFF4FD6C8, 0xFF149C99, 0}),
            java.util.Map.entry("app.vanadium.browser", new int[] {0xFF3FC1FF, 0xFF1268EA, R.drawable.sys_browser}));

    /** App pkg's icon in the iOS shape, recoloured for the system apps above; icons without layers come back unchanged. */
    private static Boolean graphene;

    /** GrapheneOS: its own Info app is there (as Health.graphene), asked once. */
    private static boolean graphene(PackageManager pm) {
        if (graphene == null) {
            try { pm.getPackageInfo("app.grapheneos.info", 0); graphene = true; }
            catch (PackageManager.NameNotFoundException e) { graphene = false; }
        }
        return graphene;
    }

    static Drawable of(PackageManager pm, String pkg, Drawable d) {
        if (d instanceof AppIcon) return d;
        if (!(d instanceof AdaptiveIconDrawable)) { // an older app's icon, any shape: on a white plate in the same shape, as iOS does
            if (d == null) return null;
            return new AppIcon(new android.graphics.drawable.ColorDrawable(Color.WHITE), new android.graphics.drawable.InsetDrawable(d, 0.27f), null);
        }
        AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
        int[] s = SYSTEM.get(pkg);
        if (s == null) {
            Drawable back = a.getBackground(); // see-through (some apps leave it empty): a white plate, so the shape reads
            if (back == null || back instanceof android.graphics.drawable.ColorDrawable cd && Color.alpha(cd.getColor()) == 0)
                back = new android.graphics.drawable.ColorDrawable(Color.WHITE);
            AppIcon i = new AppIcon(back, a.getForeground(), a.getMonochrome());
            // A plate the page's own colour (a black icon on the black theme): a hairline shows its shape, as iOS does.
            i.outline = back instanceof android.graphics.drawable.ColorDrawable cd && Tile.contrast(cd.getColor() | 0xFF000000, Tile.bg) < 1.3;
            i.sandbox = SANDBOX.equals(pkg) && graphene(pm); // the joke holds only where the store really is sandboxed
            return i;
        }
        Drawable mono = a.getMonochrome(), front;
        if (s[2] != 0) {
            front = pm.getDrawable("app.tessel.home", s[2], null);
        } else {
            Drawable glyph = mono != null ? mono : a.getForeground();
            if (glyph == null || glyph.getConstantState() == null) return new AppIcon(a.getBackground(), a.getForeground(), mono);
            front = glyph.getConstantState().newDrawable().mutate();
            front.setTint(Color.WHITE);
        }
        return new AppIcon(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {s[0], s[1]}), front, mono);
    }

    private AppIcon(Drawable back, Drawable front, Drawable mono) {
        super(back, front, mono);
    }

    @Override protected void onBoundsChange(android.graphics.Rect b) {
        super.onBoundsChange(b); // sizes the layers, as if the icon began at 0, 0 (Android's own draw translates)
        for (Drawable d : new Drawable[] {getBackground(), getForeground(), getMonochrome()}) // ours does not: an inset icon (a badge) moved them off-centre
            if (d != null) { android.graphics.Rect r = d.copyBounds(); r.offset(b.left, b.top); d.setBounds(r); }
        clip.reset();
        if (style.equals("ios")) squircle(clip, new RectF(b), b.width() * 0.225f);
        else if (style.equals("square")) clip.addRoundRect(new RectF(b), b.width() * 0.09f, b.width() * 0.09f, Path.Direction.CW);
        else clip.addCircle(b.exactCenterX(), b.exactCenterY(), b.width() / 2f, Path.Direction.CW);
    }

    @Override public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        int save = alpha < 255 ? c.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha) : c.save();
        c.clipPath(clip);
        if (style.equals("mono") || style.equals("accent")) { mono(c); c.restoreToCount(save); return; }
        if (getBackground() != null) getBackground().draw(c);
        if (getForeground() != null) {
            int lift = c.save();
            if (sandbox) c.translate(0, -b.height() * 0.07f); // the store sits up, its foot in the sand
            getForeground().draw(c);
            c.restoreToCount(lift);
        }
        if (sandbox) sand(c, b);
        if (outline) {
            edge.setStyle(android.graphics.Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, b.width() * 0.025f)); // inside the clip: half the stroke shows
            edge.setColor(Tile.mix(Tile.ink, Tile.bg, 0.22f));
            c.drawPath(clip, edge);
        }
        c.restoreToCount(save);
    }

    private boolean outline;
    private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    private static final android.graphics.ColorMatrixColorFilter GREY;
    static { android.graphics.ColorMatrix m = new android.graphics.ColorMatrix(); m.setSaturation(0); GREY = new android.graphics.ColorMatrixColorFilter(m); }
    private final android.graphics.Paint monoPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    /** Tessel's quiet icon: the app's own monochrome glyph in ink on a plate; without one, its icon in greys. */
    private void mono(Canvas c) {
        android.graphics.Rect b = getBounds();
        Drawable m = getMonochrome();
        if (m != null) {
            monoPaint.setColor(Tile.line);
            c.drawRect(b, monoPaint);
            m.setColorFilter(new android.graphics.PorterDuffColorFilter(style.equals("accent") ? Tile.accentInk : Tile.ink, android.graphics.PorterDuff.Mode.SRC_IN));
            m.draw(c);
            return;
        }
        for (Drawable d : new Drawable[] {getBackground(), getForeground()}) {
            if (d == null) continue;
            d.setColorFilter(GREY);
            d.draw(c);
            d.setColorFilter(null);
        }
    }

    private final android.graphics.Paint sandPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final Path sandPath = new Path();

    /** A spade stuck in, a mound of sand over the icon's foot, a red bucket on it: drawn in fractions of the icon's size. */
    private void sand(Canvas c, android.graphics.Rect b) {
        float s = b.width(), x = b.left, y = b.top;
        android.graphics.Paint p = sandPaint;
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        p.setStrokeWidth(s * 0.045f);
        p.setColor(0xFFF5B52E); // the spade's handle, leaning in
        c.drawLine(x + s * 0.17f, y + s * 0.55f, x + s * 0.27f, y + s * 0.77f, p);
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(0xFF2F8FE8); // its blade, half buried
        c.drawOval(x + s * 0.21f, y + s * 0.72f, x + s * 0.35f, y + s * 0.90f, p);
        sandPath.reset(); // the mound
        sandPath.moveTo(x, y + s * 0.80f);
        sandPath.cubicTo(x + s * 0.28f, y + s * 0.68f, x + s * 0.60f, y + s * 0.70f, x + s, y + s * 0.77f);
        sandPath.lineTo(x + s, y + s);
        sandPath.lineTo(x, y + s);
        sandPath.close();
        p.setColor(0xFFF3D58F);
        c.drawPath(sandPath, p);
        sandPath.reset(); // its shade
        sandPath.moveTo(x, y + s * 0.92f);
        sandPath.cubicTo(x + s * 0.35f, y + s * 0.85f, x + s * 0.70f, y + s * 0.88f, x + s, y + s * 0.86f);
        sandPath.lineTo(x + s, y + s);
        sandPath.lineTo(x, y + s);
        sandPath.close();
        p.setColor(0xFFE2BA62);
        c.drawPath(sandPath, p);
        sandPath.reset(); // the bucket, wider at the top
        sandPath.moveTo(x + s * 0.62f, y + s * 0.58f);
        sandPath.lineTo(x + s * 0.86f, y + s * 0.58f);
        sandPath.lineTo(x + s * 0.82f, y + s * 0.80f);
        sandPath.lineTo(x + s * 0.66f, y + s * 0.80f);
        sandPath.close();
        p.setColor(0xFFE8473A);
        c.drawPath(sandPath, p);
        p.setColor(0xFFC23428); // its rim
        c.drawRect(x + s * 0.61f, y + s * 0.565f, x + s * 0.87f, y + s * 0.61f, p);
        p.setStyle(android.graphics.Paint.Style.STROKE); // its handle
        p.setStrokeWidth(s * 0.025f);
        c.drawArc(x + s * 0.65f, y + s * 0.45f, x + s * 0.83f, y + s * 0.70f, 180, 180, false, p);
    }

    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }

    // One iOS continuous corner as (a, b) pairs: point = corner - u·a·r + v·b·r, from the incoming edge to the outgoing one.
    private static final float[] CORNER = {
            1.52866471f, 0f,
            1.08849323f, 0f, 0.86840689f, 0f, 0.66993427f, 0.06549600f,
            0.63149399f, 0.07491100f,
            0.37282392f, 0.16905899f, 0.16906013f, 0.37282401f, 0.07491176f, 0.63149399f,
            0.06549600f, 0.66993427f,
            0f, 0.86840689f, 0f, 1.08849323f, 0f, 1.52866471f,
    };

    /** Rounded rectangle with iOS continuous corners (radius in px). */
    static void squircle(Path p, RectF r, float radius) {
        p.reset();
        float max = Math.min(r.width(), r.height()) / 2 / 1.52866483f, k = Math.min(radius, max);
        corner(p, r.right, r.top, 1, 0, 0, 1, k, true);
        corner(p, r.right, r.bottom, 0, 1, -1, 0, k, false);
        corner(p, r.left, r.bottom, -1, 0, 0, -1, k, false);
        corner(p, r.left, r.top, 0, -1, 1, 0, k, false);
        p.close();
    }

    private static void corner(Path p, float cx, float cy, float ux, float uy, float vx, float vy, float r, boolean first) {
        float[] q = new float[CORNER.length];
        for (int i = 0; i < CORNER.length; i += 2) {
            q[i] = cx - ux * CORNER[i] * r + vx * CORNER[i + 1] * r;
            q[i + 1] = cy - uy * CORNER[i] * r + vy * CORNER[i + 1] * r;
        }
        if (first) p.moveTo(q[0], q[1]);
        else p.lineTo(q[0], q[1]);
        p.cubicTo(q[2], q[3], q[4], q[5], q[6], q[7]);
        p.lineTo(q[8], q[9]);
        p.cubicTo(q[10], q[11], q[12], q[13], q[14], q[15]);
        p.lineTo(q[16], q[17]);
        p.cubicTo(q[18], q[19], q[20], q[21], q[22], q[23]);
    }

    /** GrapheneOS's logo (res-mark/drawable/grapheneos.xml, only in the author's builds), to tint; null on another
     *  Android or when the build has no mark. */
    static android.graphics.drawable.Drawable grapheneLogo(android.content.Context c) {
        try { // GrapheneOS ships its app store as a system app: the sure sign it is GrapheneOS
            c.getPackageManager().getPackageInfo("app.grapheneos.apps", 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return null;
        }
        int id = c.getResources().getIdentifier("grapheneos", "drawable", c.getPackageName());
        return id == 0 ? null : c.getDrawable(id).mutate();
    }

}
