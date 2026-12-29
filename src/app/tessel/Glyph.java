package app.tessel;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import static app.tessel.Ui.LABEL;
import static app.tessel.Ui.squircle;

/** Line icons in the SF Symbols spirit, drawn on a 24-unit grid (no icon font on this phone). */
final class Glyph extends Drawable {
    final String name;
    int color = LABEL;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    Glyph(String name) {
        this.name = name;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private void rr(Canvas c, float l, float t, float rt, float b, float rad) {
        r.set(l, t, rt, b);
        squircle(path, r, rad);
        c.drawPath(path, p);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.save();
        c.translate(b.left, b.top);
        c.scale(b.width() / 24f, b.height() / 24f);
        p.setColor(color);
        p.setStrokeWidth(1.7f);
        p.setStyle(Paint.Style.STROKE);
        switch (name) {
            case "widgetAdd":
                // A widget card with a "+" badge cut out of its top right corner.
                path.reset();
                path.moveTo(13, 5);
                path.lineTo(6.5f, 5);
                path.quadTo(3, 5, 3, 8.5f);
                path.lineTo(3, 17.5f);
                path.quadTo(3, 21, 6.5f, 21);
                path.lineTo(15.5f, 21);
                path.quadTo(19, 21, 19, 17.5f);
                path.lineTo(19, 11);
                c.drawPath(path, p);
                rr(c, 6.5f, 8.5f, 11.5f, 13.5f, 1.5f);
                c.drawCircle(19, 5, 3.8f, p);
                p.setStrokeWidth(1.4f);
                c.drawLine(19, 3.2f, 19, 6.8f, p);
                c.drawLine(17.2f, 5, 20.8f, 5, p);
                break;
            case "brush":
                // iOS's flat paintbrush, drawn upright then tilted: jagged bristles, a gap, a wide band
                // narrowing to the handle, which ends in a ring.
                c.save();
                c.rotate(40, 12, 12);
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(7.4f, 10f);
                path.lineTo(7.4f, 3.2f);
                path.quadTo(7.4f, 2.4f, 8.2f, 2.1f);
                path.lineTo(11.6f, 0.8f);
                path.lineTo(12.6f, 4.6f);
                path.lineTo(14.2f, 3.2f);
                path.lineTo(16.6f, 6.2f);
                path.lineTo(16.6f, 10f);
                path.close();
                // band, then the neck
                path.moveTo(7.4f, 11.1f);
                path.lineTo(16.6f, 11.1f);
                path.lineTo(16.6f, 12.6f);
                path.lineTo(13.5f, 14.6f);
                path.lineTo(13.5f, 19f);
                path.lineTo(10.5f, 19f);
                path.lineTo(10.5f, 14.6f);
                path.lineTo(7.4f, 12.6f);
                path.close();
                path.addCircle(12, 20.6f, 2.6f, Path.Direction.CW);
                path.addCircle(12, 20.9f, 0.9f, Path.Direction.CW);
                path.setFillType(Path.FillType.EVEN_ODD);
                c.drawPath(path, p);
                path.setFillType(Path.FillType.WINDING);
                p.setStyle(Paint.Style.STROKE);
                c.restore();
                break;
            case "flower":
                for (int i = 0; i < 6; i++) {
                    c.save();
                    c.rotate(60 * i, 12, 12);
                    r.set(9.6f, 2.5f, 14.4f, 10.5f);
                    c.drawOval(r, p);
                    c.restore();
                }
                c.drawCircle(12, 12, 1.6f, p);
                break;
            case "pages":
                rr(c, 4, 2.5f, 14.5f, 18, 2.5f);
                rr(c, 8.5f, 6, 19.5f, 21.5f, 2.5f);
                break;
            case "apps":
                rr(c, 3.5f, 3.5f, 10.5f, 10.5f, 2.2f);
                rr(c, 13.5f, 3.5f, 20.5f, 10.5f, 2.2f);
                rr(c, 3.5f, 13.5f, 10.5f, 20.5f, 2.2f);
                rr(c, 13.5f, 13.5f, 20.5f, 20.5f, 2.2f);
                break;
            case "pencil":
                path.reset();
                path.moveTo(16, 4);
                path.lineTo(20, 8);
                path.lineTo(8.5f, 19.5f);
                path.lineTo(3.5f, 20.5f);
                path.lineTo(4.5f, 15.5f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(13.5f, 6.5f, 17.5f, 10.5f, p);
                break;
            case "minus":
            case "plus":
                c.drawCircle(12, 12, 9, p);
                c.drawLine(7.5f, 12, 16.5f, 12, p);
                if (name.equals("plus")) c.drawLine(12, 7.5f, 12, 16.5f, p);
                break;
            case "search": // magnifying glass
                c.drawCircle(10.5f, 10.5f, 6.5f, p);
                c.drawLine(15.3f, 15.3f, 20, 20, p);
                break;
            case "info":
                c.drawCircle(12, 12, 9, p);
                c.drawLine(12, 11, 12, 16.5f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 7.6f, 1.2f, p);
                break;
            case "out":
                path.reset();
                path.moveTo(4, 13);
                path.lineTo(4, 20);
                path.lineTo(20, 20);
                path.lineTo(20, 13);
                c.drawPath(path, p);
                c.drawLine(12, 16, 12, 3.5f, p);
                path.reset();
                path.moveTo(8, 7.5f);
                path.lineTo(12, 3.5f);
                path.lineTo(16, 7.5f);
                c.drawPath(path, p);
                break;
            case "trash":
                c.drawLine(3.5f, 6, 20.5f, 6, p);
                path.reset();
                path.moveTo(9, 6);
                path.lineTo(9.5f, 3.5f);
                path.lineTo(14.5f, 3.5f);
                path.lineTo(15, 6);
                c.drawPath(path, p);
                path.reset();
                path.moveTo(5.5f, 6);
                path.lineTo(6.8f, 20.5f);
                path.lineTo(17.2f, 20.5f);
                path.lineTo(18.5f, 6);
                c.drawPath(path, p);
                c.drawLine(10, 10, 10.3f, 17, p);
                c.drawLine(14, 10, 13.7f, 17, p);
                break;
            case "bell":
                path.reset();
                path.moveTo(5, 17);
                path.lineTo(19, 17);
                path.cubicTo(17.5f, 15.5f, 17.5f, 13.5f, 17.5f, 10.5f);
                path.cubicTo(17.5f, 7, 15, 4.5f, 12, 4.5f);
                path.cubicTo(9, 4.5f, 6.5f, 7, 6.5f, 10.5f);
                path.cubicTo(6.5f, 13.5f, 6.5f, 15.5f, 5, 17);
                path.close();
                c.drawPath(path, p);
                c.drawLine(10, 20.3f, 14, 20.3f, p);
                break;
            case "bellslash":
            case "vibrate":
                if (name.equals("vibrate")) {
                    p.setStrokeWidth(2);
                    rr(c, 8, 3.5f, 16, 20.5f, 2);
                    c.drawLines(new float[] {4.5f, 8, 4.5f, 16, 19.5f, 8, 19.5f, 16, 1.5f, 10, 1.5f, 14, 22.5f, 10, 22.5f, 14}, p);
                    break;
                }
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(5, 17);
                path.lineTo(19, 17);
                path.cubicTo(17.5f, 15.5f, 17.5f, 13.5f, 17.5f, 10.5f);
                path.cubicTo(17.5f, 7, 15, 4.5f, 12, 4.5f);
                path.cubicTo(9, 4.5f, 6.5f, 7, 6.5f, 10.5f);
                path.cubicTo(6.5f, 13.5f, 6.5f, 15.5f, 5, 17);
                path.close();
                c.drawPath(path, p);
                c.drawCircle(12, 19.8f, 1.8f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f);
                c.drawLine(3.5f, 3.5f, 20.5f, 20.5f, p);
                break;
            case "ring":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(5, 17);
                path.lineTo(19, 17);
                path.cubicTo(17.5f, 15.5f, 17.5f, 13.5f, 17.5f, 10.5f);
                path.cubicTo(17.5f, 7, 15, 4.5f, 12, 4.5f);
                path.cubicTo(9, 4.5f, 6.5f, 7, 6.5f, 10.5f);
                path.cubicTo(6.5f, 13.5f, 6.5f, 15.5f, 5, 17);
                path.close();
                c.drawPath(path, p);
                c.drawCircle(12, 19.8f, 1.8f, p);
                break;
            case "sizeS":
                rr(c, 7, 7, 17, 17, 3);
                break;
            case "sizeM":
                rr(c, 2.5f, 7, 21.5f, 17, 3);
                break;
            case "sizeL":
                rr(c, 3, 3, 21, 21, 4);
                break;
            // ---- Control Center (filled, as on iOS) ----
            case "airplane":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(12, 2);
                path.cubicTo(13.2f, 2, 13.6f, 3.5f, 13.6f, 5);
                path.lineTo(13.6f, 9.6f);
                path.lineTo(21.5f, 14.2f);
                path.lineTo(21.5f, 16.3f);
                path.lineTo(13.6f, 13.8f);
                path.lineTo(13.6f, 18.4f);
                path.lineTo(16, 20.2f);
                path.lineTo(16, 21.8f);
                path.lineTo(12, 20.8f);
                path.lineTo(8, 21.8f);
                path.lineTo(8, 20.2f);
                path.lineTo(10.4f, 18.4f);
                path.lineTo(10.4f, 13.8f);
                path.lineTo(2.5f, 16.3f);
                path.lineTo(2.5f, 14.2f);
                path.lineTo(10.4f, 9.6f);
                path.lineTo(10.4f, 5);
                path.cubicTo(10.4f, 3.5f, 10.8f, 2, 12, 2);
                path.close();
                c.drawPath(path, p);
                break;
            case "antenna":
                p.setStrokeWidth(2.2f);
                c.drawLine(12, 11, 12, 21, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 9.5f, 2.2f, p);
                p.setStyle(Paint.Style.STROKE);
                r.set(6.5f, 4, 17.5f, 15);
                c.drawArc(r, 145, 70, false, p);
                c.drawArc(r, -35, 70, false, p);
                r.set(3, 0.5f, 21, 18.5f);
                c.drawArc(r, 145, 70, false, p);
                c.drawArc(r, -35, 70, false, p);
                break;
            case "wifi":
                p.setStrokeWidth(2.4f);
                for (int i = 1; i <= 3; i++) {
                    float rad = 1.5f + i * 4.4f;
                    r.set(12 - rad, 19.5f - rad, 12 + rad, 19.5f + rad);
                    c.drawArc(r, -135, 90, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 18.6f, 1.9f, p);
                break;
            case "bluetooth":
                p.setStrokeWidth(2);
                path.reset();
                path.moveTo(6.5f, 7.5f);
                path.lineTo(17, 16.5f);
                path.lineTo(12, 21);
                path.lineTo(12, 3);
                path.lineTo(17, 7.5f);
                path.lineTo(6.5f, 16.5f);
                c.drawPath(path, p);
                break;
            case "rotlock":
                p.setStrokeWidth(2);
                r.set(3.5f, 3.5f, 20.5f, 20.5f);
                c.drawArc(r, -60, 300, false, p);
                path.reset();
                path.moveTo(20.8f, 3.5f);
                path.lineTo(16.6f, 5.2f);
                path.lineTo(20.3f, 8.5f);
                path.close();
                p.setStyle(Paint.Style.FILL);
                c.drawPath(path, p);
                rr(c, 8.5f, 11, 15.5f, 16.5f, 1.2f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.6f);
                r.set(9.8f, 7.6f, 14.2f, 13);
                c.drawArc(r, 180, 180, false, p);
                break;
            case "moon":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.addCircle(11, 13, 8.5f, Path.Direction.CW);
                Path bite = new Path();
                bite.addCircle(16.5f, 8, 7, Path.Direction.CW);
                path.op(bite, Path.Op.DIFFERENCE);
                c.drawPath(path, p);
                break;
            case "contrast":
                c.drawCircle(12, 12, 8.5f, p);
                p.setStyle(Paint.Style.FILL);
                r.set(3.5f, 3.5f, 20.5f, 20.5f);
                c.drawArc(r, 90, 180, true, p);
                break;
            case "torch":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(7, 2.5f);
                path.lineTo(17, 2.5f);
                path.lineTo(17, 7);
                path.lineTo(14.5f, 11);
                path.lineTo(14.5f, 21.5f);
                path.lineTo(9.5f, 21.5f);
                path.lineTo(9.5f, 11);
                path.lineTo(7, 7);
                path.close();
                c.drawPath(path, p);
                break;
            case "timer":
                p.setStrokeWidth(2);
                c.drawCircle(12, 13, 8.5f, p);
                c.drawLine(12, 13, 12, 8, p);
                c.drawLine(10, 2.5f, 14, 2.5f, p);
                break;
            case "calc":
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 9; i++) c.drawCircle(6 + (i % 3) * 6, 6 + (i / 3) * 6, 2.2f, p);
                break;
            case "camera":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                r.set(2, 6.5f, 22, 20.5f);
                path.addRoundRect(r, 3, 3, Path.Direction.CW);
                r.set(8, 4, 16, 8);
                path.addRoundRect(r, 1.5f, 1.5f, Path.Direction.CW);
                Path lens = new Path();
                lens.addCircle(12, 13.5f, 4, Path.Direction.CW);
                path.op(lens, Path.Op.DIFFERENCE);
                c.drawPath(path, p);
                break;
            case "sun":
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 12, 4.2f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine(12 + (float) Math.cos(a) * 7, 12 + (float) Math.sin(a) * 7,
                            12 + (float) Math.cos(a) * 9.3f, 12 + (float) Math.sin(a) * 9.3f, p);
                }
                break;
            case "speaker":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(3, 9);
                path.lineTo(7, 9);
                path.lineTo(12, 4.5f);
                path.lineTo(12, 19.5f);
                path.lineTo(7, 15);
                path.lineTo(3, 15);
                path.close();
                c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2);
                r.set(9, 8, 17, 16);
                c.drawArc(r, -50, 100, false, p);
                r.set(7.5f, 4.5f, 21, 19.5f);
                c.drawArc(r, -50, 100, false, p);
                break;
            case "play":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(6.5f, 3.5f);
                path.lineTo(20, 12);
                path.lineTo(6.5f, 20.5f);
                path.close();
                c.drawPath(path, p);
                break;
            case "pause":
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(5.5f, 3.5f, 9.8f, 20.5f, 1.2f, 1.2f, p);
                c.drawRoundRect(14.2f, 3.5f, 18.5f, 20.5f, 1.2f, 1.2f, p);
                break;
            case "add":
                p.setStrokeWidth(2.4f);
                c.drawLine(12, 4.5f, 12, 19.5f, p);
                c.drawLine(4.5f, 12, 19.5f, 12, p);
                break;
            case "check":
                p.setStrokeWidth(2.4f);
                path.reset();
                path.moveTo(5, 12.5f);
                path.lineTo(10, 17.5f);
                path.lineTo(19, 6.5f);
                c.drawPath(path, p);
                break;
            case "phone": // a handset (Material's call shape); "phonedown" is it hung up, for declining
            case "phonedown":
                c.save();
                if (name.equals("phonedown")) c.rotate(135, 12, 12);
                path.reset();
                path.moveTo(20.01f, 15.38f);
                path.cubicTo(18.78f, 15.38f, 17.59f, 15.18f, 16.48f, 14.82f);
                path.cubicTo(16.13f, 14.7f, 15.74f, 14.79f, 15.47f, 15.06f);
                path.lineTo(13.9f, 17.03f);
                path.cubicTo(11.07f, 15.68f, 8.42f, 13.13f, 7.01f, 10.2f);
                path.lineTo(8.96f, 8.54f);
                path.cubicTo(9.23f, 8.26f, 9.31f, 7.87f, 9.2f, 7.52f);
                path.cubicTo(8.83f, 6.41f, 8.64f, 5.22f, 8.64f, 3.99f);
                path.cubicTo(8.64f, 3.45f, 8.19f, 3f, 7.65f, 3f);
                path.lineTo(4.19f, 3f);
                path.cubicTo(3.65f, 3f, 3f, 3.24f, 3f, 3.99f);
                path.cubicTo(3f, 13.28f, 10.73f, 21f, 20.01f, 21f);
                path.cubicTo(20.72f, 21f, 21f, 20.37f, 21f, 19.82f);
                path.lineTo(21f, 16.37f);
                path.cubicTo(21f, 15.83f, 20.55f, 15.38f, 20.01f, 15.38f);
                path.close();
                p.setStyle(Paint.Style.FILL);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                c.restore();
                break;
            case "power":
                p.setStrokeWidth(2.2f);
                r.set(4, 4.5f, 20, 20.5f);
                c.drawArc(r, -60, 300, false, p);
                c.drawLine(12, 2.5f, 12, 11.5f, p);
                break;
            case "restart": // arrow.clockwise
                p.setStrokeWidth(2.2f);
                r.set(4.5f, 4.5f, 19.5f, 19.5f);
                c.drawArc(r, -30, 300, false, p); // open at the upper right, ends at the top
                path.reset();
                path.moveTo(10f, 1.4f);
                path.lineTo(13.4f, 4.5f);
                path.lineTo(10f, 7.6f);
                c.drawPath(path, p);
                break;
            case "xmark":
                p.setStrokeWidth(2.4f);
                c.drawLine(6.5f, 6.5f, 17.5f, 17.5f, p);
                c.drawLine(17.5f, 6.5f, 6.5f, 17.5f, p);
                break;
            case "alarm":
                p.setStrokeWidth(2);
                c.drawCircle(12, 13, 7.5f, p);
                c.drawLine(12, 13, 12, 9, p);
                c.drawLine(12, 13, 15, 15, p);
                c.drawLine(3.5f, 6, 7, 3, p);
                c.drawLine(20.5f, 6, 17, 3, p);
                break;
            case "battery":
                p.setStrokeWidth(1.8f);
                rr(c, 2.5f, 7, 19.5f, 17, 3);
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(20.5f, 10, 22.3f, 14, 0.8f, 0.8f, p);
                c.drawRoundRect(5, 9.5f, 11, 14.5f, 1.2f, 1.2f, p);
                break;
            case "location":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(20.5f, 3.5f);
                path.lineTo(12.5f, 21);
                path.lineTo(11, 13);
                path.lineTo(3, 11.5f);
                path.close();
                c.drawPath(path, p);
                break;
            case "nfc":
                p.setStrokeWidth(2);
                for (int i = 0; i < 3; i++) {
                    float rad = 3 + i * 3.6f;
                    r.set(6 - rad, 12 - rad, 6 + rad, 12 + rad);
                    c.drawArc(r, -50, 100, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(6, 12, 1.8f, p);
                break;
            case "screenshot":
                p.setStrokeWidth(2);
                c.drawLines(new float[] {3, 8, 3, 3, 3, 3, 8, 3, 16, 3, 21, 3, 21, 3, 21, 8,
                        21, 16, 21, 21, 21, 21, 16, 21, 8, 21, 3, 21, 3, 21, 3, 16}, p);
                break;
            case "lock":
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(5, 10.5f, 19, 21, 2.5f, 2.5f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f);
                r.set(8, 3.5f, 16, 13);
                c.drawArc(r, 180, 180, false, p);
                c.drawLine(8, 8.25f, 8, 11, p);
                c.drawLine(16, 8.25f, 16, 11, p);
                break;
            case "gear":
                p.setStyle(Paint.Style.FILL);
                path.reset();
                for (int i = 0; i < 16; i++) {
                    double a = Math.PI * 2 * i / 16 - Math.PI / 16;
                    float rad = i % 2 == 0 ? 10 : 7.8f;
                    float x = 12 + (float) Math.cos(a) * rad, y = 12 + (float) Math.sin(a) * rad;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                Path hole = new Path();
                hole.addCircle(12, 12, 3.5f, Path.Direction.CW);
                path.op(hole, Path.Op.DIFFERENCE);
                c.drawPath(path, p);
                break;
            case "star":
            case "starfill": // iOS favourite: five points, round joins
                p.setStyle(name.equals("star") ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
                p.setStrokeWidth(1.8f);
                path.reset();
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 2 + i * Math.PI / 5;
                    float rad = i % 2 == 0 ? 9.5f : 4.2f;
                    float x = 12 - (float) (rad * Math.cos(a)), y = 13 - (float) (rad * Math.sin(a));
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                c.drawPath(path, p);
                break;
            case "output": // audio output (AirPlay audio): rings open at the bottom over a triangle
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.8f);
                for (float rad : new float[]{9.5f, 6f}) {
                    r.set(12 - rad, 11 - rad, 12 + rad, 11 + rad);
                    c.drawArc(r, 125, 290, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 11, 2.2f, p);
                path.reset();
                path.moveTo(12, 15);
                path.lineTo(17.5f, 22);
                path.lineTo(6.5f, 22);
                path.close();
                c.drawPath(path, p);
                break;
            case "prev":
            case "next":
                p.setStyle(Paint.Style.FILL);
                if (name.equals("prev")) c.scale(-1, 1, 12, 12);
                for (int i = 0; i < 2; i++) {
                    float x = 2 + i * 10;
                    path.reset();
                    path.moveTo(x, 5);
                    path.lineTo(x + 10, 12);
                    path.lineTo(x, 19);
                    path.close();
                    c.drawPath(path, p);
                }
                break;
        }
        c.restore();
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
