package app.tessel;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

/**
 * A live wallpaper for the lock screen: each time the screen wakes, GrapheneOS's own boot animation plays (its atoms
 * gathering into the mark), read from the system's file, then the mark stays, without the word under it. Elsewhere than GrapheneOS, the mark
 * (res/drawable/grapheneos) simply fades in. Frames are read and drawn on a thread of their own, only while locked and lit.
 */
public final class LockPaper extends WallpaperService {
    private static final String BOOT = "/product/media/bootanimation.zip";
    /** Faster than at boot: on every wake, the mark is there sooner. Late frames are skipped, so it keeps time. */
    private static final float SPEED = 2.2f;

    @Override public Engine onCreateEngine() { return new Paper(); }

    private final class Paper extends Engine {
        private final HandlerThread thread = new HandlerThread("lockpaper");
        private Handler handler;
        private final android.app.KeyguardManager keyguard = getSystemService(android.app.KeyguardManager.class);
        private final android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        private java.util.zip.ZipFile zip;
        private String[] frames; // the opening part's pictures, in order
        private int[][] trims; // each picture's place on the animation's square: w, h, x, y
        private int fps = 60, square = 1080;
        private Bitmap last; // the mark, once formed: drawn again without reading anything
        /** Every frame decodes into this one bitmap: one texture on the GPU, not one per frame left for the GC. */
        private final BitmapFactory.Options reuse = new BitmapFactory.Options();
        private long shown;
        private boolean visible;
        private final Runnable frame = this::draw;
        // Android keeps a lock wallpaper "visible" behind an unlocked phone too: it plays as the screen wakes.
        private final android.content.BroadcastReceiver wake = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, android.content.Intent i) { if (visible) restart(); }
        };

        @Override public void onCreate(SurfaceHolder h) {
            super.onCreate(h);
            thread.start();
            handler = new Handler(thread.getLooper());
            handler.post(this::open);
            registerReceiver(wake, new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON));
        }

        @Override public void onDestroy() {
            unregisterReceiver(wake);
            handler.removeCallbacksAndMessages(null);
            handler.post(() -> { try { if (zip != null) zip.close(); } catch (java.io.IOException ignored) {} });
            thread.quitSafely();
            super.onDestroy();
        }

        @Override public void onVisibilityChanged(boolean on) {
            visible = on;
            if (on) restart(); else handler.removeCallbacks(frame);
        }

        @Override public void onSurfaceChanged(SurfaceHolder h, int format, int w, int ht) { if (visible) handler.post(frame); }

        @Override public void onSurfaceDestroyed(SurfaceHolder h) { visible = false; handler.removeCallbacks(frame); }

        private void restart() {
            handler.removeCallbacks(frame);
            shown = SystemClock.uptimeMillis();
            handler.post(() -> last = null); // on the drawing thread; it is the decoding bitmap: the mark is decoded into it again at the end
            handler.post(frame);
        }

        /** The boot animation's first part: "c 1 0 part0" in desc.txt, one trim line per picture. */
        private void open() {
            try {
                zip = new java.util.zip.ZipFile(BOOT);
                String part = null;
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(zip.getInputStream(zip.getEntry("desc.txt"))))) {
                    String[] head = r.readLine().trim().split("\\s+");
                    square = Integer.parseInt(head[0]);
                    fps = Integer.parseInt(head[2]);
                    for (String l; (l = r.readLine()) != null && part == null; ) {
                        String[] w = l.trim().split("\\s+");
                        if (w.length >= 4 && (w[0].equals("c") || w[0].equals("p"))) part = w[3];
                    }
                }
                java.util.List<String> names = new java.util.ArrayList<>();
                for (java.util.Enumeration<? extends java.util.zip.ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                    String n = e.nextElement().getName();
                    if (n.startsWith(part + "/") && n.endsWith(".png")) names.add(n);
                }
                java.util.Collections.sort(names);
                int[][] t = new int[names.size()][];
                java.util.zip.ZipEntry trim = zip.getEntry(part + "/trim.txt");
                if (trim != null) try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(zip.getInputStream(trim)))) {
                    String l;
                    for (int i = 0; i < t.length && (l = r.readLine()) != null; i++) { // "433x586+323+323"
                        String[] v = l.trim().split("[x+]");
                        t[i] = new int[]{Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3])};
                    }
                }
                if (names.isEmpty()) throw new java.io.IOException("no frames");
                trims = t;
                frames = names.toArray(new String[0]);
            } catch (Exception e) { // not GrapheneOS, or another layout: the mark fades in instead
                android.util.Log.w("Tessel", "boot animation", e);
                frames = null;
            }
        }

        private void draw() {
            float t = (SystemClock.uptimeMillis() - shown) / 1000f * SPEED;
            int i = frames == null ? 0 : (int) (t * fps);
            boolean done = frames == null ? t > 0.8f : i >= frames.length;
            SurfaceHolder h = getSurfaceHolder();
            Canvas c = null;
            try {
                Bitmap b = null;
                int[] at = null;
                if (frames != null) {
                    int k = Math.min(i, frames.length - 1);
                    if (done && last != null) b = last;
                    else try (java.io.InputStream in = zip.getInputStream(zip.getEntry(frames[k]))) {
                        if (reuse.inBitmap == null) { // the largest a frame can be: every smaller one fits in it
                            reuse.inMutable = true;
                            reuse.inBitmap = Bitmap.createBitmap(square, square, Bitmap.Config.ARGB_8888);
                        }
                        b = BitmapFactory.decodeStream(in, null, reuse);
                    }
                    if (k == frames.length - 1) last = b;
                    at = trims[k];
                }
                c = h.lockHardwareCanvas();
                if (c == null) return;
                c.drawColor(Color.BLACK, PorterDuff.Mode.SRC);
                int w = c.getWidth(), ht = c.getHeight();
                if (b != null) {
                    // The animation's square, as wide as the screen, in its middle.
                    float s = w / (float) square, top = (ht - square * s) / 2;
                    float x = at != null ? at[2] : (square - b.getWidth()) / 2f, y = at != null ? at[3] : (square - b.getHeight()) / 2f;
                    // The mark alone: once formed, the word "GrapheneOS" comes under it (low in the square, late in
                    // the part); everything under the mark's lowest bond is left out.
                    if (at != null && Math.min(i, frames.length - 1) > frames.length / 2 && at[3] + at[1] > square * 0.78f)
                        c.clipRect(0, 0, w, top + square * 0.716f * s);
                    c.drawBitmap(b, null, new RectF(x * s, top + y * s, (x + b.getWidth()) * s, top + (y + b.getHeight()) * s), null);
                } else {
                    Drawable mark = AppIcon.grapheneLogo(LockPaper.this);
                    if (mark == null) return; // a build without the mark: the black stays black
                    mark.setTint(0xFFEEEEEE);
                    int size = Math.round(Math.min(w, ht) * 0.42f);
                    mark.setBounds((w - size) / 2, (ht - size) / 2, (w + size) / 2, (ht + size) / 2);
                    mark.setAlpha(Math.round(255 * Math.min(1, t / 0.8f)));
                    mark.draw(c);
                }
            } catch (Exception e) {
                android.util.Log.w("Tessel", "lock wallpaper frame", e);
            } finally {
                if (c != null) h.unlockCanvasAndPost(c);
            }
            if (!done && visible && (isPreview() || keyguard.isKeyguardLocked()) && power.isInteractive()) { // the picker's preview plays too
                long next = shown + (long) ((i + 1) * 1000f / (fps * SPEED)) - SystemClock.uptimeMillis(); // late frames are skipped
                handler.postDelayed(frame, Math.max(0, next));
            }
        }
    }
}
