package app.tessel;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * iOS Dynamic Island for whatever is playing: a black pill around the front camera with the artwork and a moving
 * equalizer; a tap opens the playing app. It opens only for a banner (a call, a message) or a ringing timer: the player
 * and the timer's controls are on the home's activity card (Activities).
 * Hidden when nothing plays (10 s after a pause), in landscape (banners and an app limit's time left excepted), and inside the playing app itself, as on iOS.
 */
final class Island extends IslandAlerts {    private final FrameLayout root;
    private final WindowManager.LayoutParams lp;
    /** Music beside a timer, as on iPhone: a round bubble left of the island with the artwork; its own window. */
    private final FrameLayout bubble;
    private WindowManager.LayoutParams bubbleLp;
    private boolean bubbleAdded;
    private ValueAnimator anim;
    private float progress;

    /** One of Tessel's line icons (Icons) as a drawable, in a colour: the pill's glyphs, as on the home's cards. */
    android.graphics.drawable.Drawable line(String name, int color) {
        return new android.graphics.drawable.Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                p.setColor(color);
                p.setStrokeWidth(1.6f * dp);
                android.graphics.Rect b = getBounds();
                Icons.draw(c, name, b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()), p);
            }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    Island(AccessibilityService s, WindowManager wm) {
        service = s;
        this.wm = wm;
        Context c = s;
        dp = c.getResources().getDisplayMetrics().density;
        measure();
        root = new FrameLayout(c);
        pill = new Pill(c);
        root.addView(pill, new FrameLayout.LayoutParams(-1, -1));

        // Compact: artwork left of the camera, equalizer right of it.
        artSmall = art(c, 6);
        eqSmall = new Equalizer(c);
        // Banner: avatar, sender and text; a ringing call adds decline and answer.
        alertView = new LinearLayout(c);
        alertView.setOrientation(LinearLayout.VERTICAL);
        alertApp = band(c, DIM);
        alertWhen = band(c, DIM);
        if (cameraPad() > 0) alertView.addView(cameraBand(c, (int) (16 * dp), alertApp, alertWhen), new LinearLayout.LayoutParams(-1, cameraPad()));
        alertRow = new LinearLayout(c);
        alertRow.setGravity(Gravity.CENTER_VERTICAL);
        alertRow.setPadding((int) (16 * dp), 0, (int) (16 * dp), (int) (8 * dp)); // a little more room below than above
        alertView.addView(alertRow, new LinearLayout.LayoutParams(-1, 0, 1));
        alertIcon = art(c, 22); // round, like a contact photo
        alertRow.addView(alertIcon, new LinearLayout.LayoutParams((int) (44 * dp), (int) (44 * dp)));
        LinearLayout lines = alertLines = new LinearLayout(c);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding((int) (12 * dp), 0, (int) (8 * dp), 0);
        alertTitle = Ui.text(c, "", Ui.Style.HEADLINE, INK);
        alertTitle.setSingleLine(true);
        alertText = Ui.text(c, "", Ui.Style.SUBHEAD, DIM);
        alertText.setMaxLines(3); // a whole text message, most of the time
        for (TextView t : new TextView[]{alertTitle, alertText}) {
            t.setEllipsize(TextUtils.TruncateAt.END);
            lines.addView(t);
        }
        alertRow.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));
        codeButton = new Today.Icon(c, "copy", false); // icons over words, on the island as on the cards
        codeButton.tint = INK;
        codeButton.setPadding((int) (13 * dp), (int) (13 * dp), (int) (13 * dp), (int) (13 * dp));
        android.graphics.drawable.GradientDrawable chip = new android.graphics.drawable.GradientDrawable();
        chip.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        chip.setColor(PLATE);
        codeButton.setBackground(chip);
        Ui.pressFade(codeButton);
        codeButton.setOnClickListener(v -> { if (code != null) copyCode(code); });
        codeButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams((int) (48 * dp), (int) (48 * dp));
        cl.setMarginStart((int) (8 * dp));
        alertRow.addView(codeButton, cl);
        declineButton = callButton(c, "phonedown", accentInk(), L.t("Refuser"), () -> decline);
        answerButton = callButton(c, "phone", 0xFF30D158, L.t("Répondre"), () -> answer); // green, as the home's call card
        alertView.setOnClickListener(v -> openAlert());
        measureAlert();
        alertView.setAlpha(0f);
        alertView.setVisibility(View.INVISIBLE);
        // Fixed sizes: the animation only moves them (no layout pass per frame).
        pill.addView(artSmall, new FrameLayout.LayoutParams((int) (22 * dp), (int) (22 * dp)));
        pill.addView(eqSmall, new FrameLayout.LayoutParams((int) (22 * dp), (int) (16 * dp)));
        noticeText = Ui.text(c, "", Ui.Style.SUBHEAD, INK);
        noticeText.setTypeface(Ui.face(600));
        noticeText.setSingleLine(true);
        noticeText.setEllipsize(TextUtils.TruncateAt.END);
        noticeText.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        // The pill's height is the camera's band: larger text shrinks to fit it rather than being cut.
        noticeText.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        noticeText.setAlpha(0f);
        pill.addView(noticeText, new FrameLayout.LayoutParams(noticeTextW(), (int) (22 * dp)));
        pill.addView(alertView, new FrameLayout.LayoutParams(bigW(), alertH()));
        buildTimer(c);
        pill.addView(timerView, new FrameLayout.LayoutParams(bigW(), timerH()));
        buildPlayer(c);
        pill.addView(playerView, new FrameLayout.LayoutParams(bigW(), playerH()));

        // As on iPhone: a tap opens the playing app, a long press opens the island.
        pill.setOnClickListener(v -> {
            if (expanded) return;
            if (alert == null && ongoing != null) send(ongoing.getNotification().contentIntent); // back to the call
            else if (alert == null && timer != null) send(timer.getNotification().contentIntent); // the clock app
            else openApp();
        });
        // A long press opens the player, the music alone in the pill (on the home, the activity card has it).
        Ui.longClick(pill, v -> {
            if (expanded || alert != null || timer != null || ongoing != null || media == null) return false;
            musicOpen = true;
            playerFill();
            expand(true);
            handler.removeCallbacks(tick);
            tick.run();
            return true;
        });
        Ui.hold(pill, false); // iOS touch-and-hold timing
        pill.setContentDescription(L.t("À l'écoute"));
        pill.swipeUp = () -> expand(false);
        Ui.action(pill, L.t("Réduire"), () -> { if (expanded) expand(false); }); // TalkBack: the swipe up

        lp = new WindowManager.LayoutParams(0, 0, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        lp.gravity = Gravity.TOP | Gravity.START;
        // The window moves when the island opens or closes; Android would animate that move and the pill would jump.
        try {
            java.lang.reflect.Field pf = WindowManager.LayoutParams.class.getField("privateFlags");
            pf.setInt(lp, pf.getInt(lp) | 0x40); // PRIVATE_FLAG_NO_MOVE_ANIMATION
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.w("Tessel", "island: move animation stays on", e);
        }
        bubble = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable disc = new android.graphics.drawable.GradientDrawable();
        disc.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        disc.setColor(Color.BLACK);
        bubble.setBackground(disc);
        bubbleArt = art(c, 11);
        bubble.addView(bubbleArt, new FrameLayout.LayoutParams((int) (22 * dp), (int) (22 * dp), Gravity.CENTER));
        bubble.setContentDescription(L.t("Musique"));
        bubble.setOnClickListener(v -> openApp()); // as the pill: a tap opens the app
        bubbleLp = new WindowManager.LayoutParams(lp.type, lp.flags, PixelFormat.TRANSLUCENT);
        bubbleLp.layoutInDisplayCutoutMode = lp.layoutInDisplayCutoutMode;
        bubbleLp.setFitInsetsTypes(0);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
    }

    /** Shows or hides the music bubble, placed just left of the compact island. */
    private void bubble(boolean on) {
        if (on) {
            int size = compactH();
            bubbleLp.width = bubbleLp.height = size;
            bubbleLp.x = holeX - compactW() / 2 - (int) (6 * dp) - size;
            bubbleLp.y = topCompact();
            if (!bubbleAdded) {
                wm.addView(bubble, bubbleLp);
                bubbleAdded = true;
                bubble.setScaleX(0.4f);
                bubble.setScaleY(0.4f);
                bubble.animate().scaleX(1f).scaleY(1f).setDuration(Ui.T_ISLAND).setInterpolator(JELLY);
            } else wm.updateViewLayout(bubble, bubbleLp);
        } else if (bubbleAdded) {
            bubbleAdded = false;
            if (bubble.isAttachedToWindow()) wm.removeView(bubble);
        }
    }

    void start() {
        current = this;
        android.content.SharedPreferences tp = service.getSharedPreferences("tessel", 0);
        if (tp.getBoolean("heads_up_off", false) && Shell.ready()) { // from when the island showed every banner
            headsUp(false);
            tp.edit().remove("heads_up_off").apply();
        }
        Badges.postedListener = this::onNotification;
        Badges.removedListener = this::onRemoved;
        sessions = service.getSystemService(MediaSessionManager.class);
        try {
            ComponentName me = new ComponentName(service, Badges.class);
            sessions.addOnActiveSessionsChangedListener(onSessions, me, handler);
            pick(sessions.getActiveSessions(me));
            rescan();
        } catch (SecurityException e) {
            // no notification access: no island (Android only shows players to a notification listener)
        }
    }

    void stop() {
        if (current == this) current = null;
        handler.removeCallbacks(endNotice);
        Badges.postedListener = null;
        Badges.removedListener = null;
        if (sessions != null) sessions.removeOnActiveSessionsChangedListener(onSessions);
        pick(null);
        handler.removeCallbacksAndMessages(null);
        if (added && root.isAttachedToWindow()) wm.removeView(root);
        added = false;
        bubble(false);
    }

    /** The app in front changed (accessibility event): the island hides inside the playing app. */
    void setForeground(String pkg) {
        if (pkg == null || pkg.equals(foreground)) return;
        foreground = pkg;
        update();
    }

    /** The Control Center or Notification Center is open: the island steps aside until it closes. */
    void setCovered(boolean on) {
        covered = on;
        update();
    }

    void onConfigurationChanged() {
        measure();
        update();
    }

    /**
     * The screen's width and the front camera, read again on every turn: built in landscape, the island once took half
     * the screen's height for its centre and sat off the right edge once back in portrait. Landscape keeps the last
     * portrait values (the island is hidden there).
     */
    private void measure() {
        android.view.WindowMetrics m = wm.getCurrentWindowMetrics();
        if (m.getBounds().width() > m.getBounds().height() && screenW > 0) return;
        screenW = m.getBounds().width();
        android.view.RoundedCorner rc = m.getWindowInsets().getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT);
        screenR = rc == null ? 0 : rc.getRadius();
        // The front camera: the top cutout's centre (Fairphone 6: x 528-588, 110 px band), else the top centre.
        int hx = screenW / 2, hy = (int) (18 * dp);
        android.view.DisplayCutout cut = m.getWindowInsets().getDisplayCutout();
        if (cut != null && !cut.getBoundingRectTop().isEmpty()) {
            hx = cut.getBoundingRectTop().centerX();
            hy = cut.getBoundingRectTop().centerY();
            // The rect runs from the screen's edge; the path is the hole itself, lower on some phones (Pixel 10a).
            android.graphics.Path hole = android.os.Build.VERSION.SDK_INT >= 31 ? cut.getCutoutPath() : null;
            if (hole != null && !hole.isEmpty()) {
                RectF b = new RectF();
                hole.computeBounds(b, true);
                if (b.bottom <= cut.getBoundingRectTop().bottom) { // else more than the top hole
                    hy = (int) b.centerY();
                    holeBottom = (int) b.bottom;
                    holeR = (int) (b.width() / 2);
                }
                hx = (int) b.centerX(); // the hole itself, not the rect that runs from the edge
            }
        }
        holeX = hx;
        holeY = hy;
    }

    /** Follows the player that is playing, else the first one Android lists. */
    void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (best == null || s != null && s.getState() == PlaybackState.STATE_PLAYING) best = m;
            }
        }
        // Per instance, not per session: Android hands out new controllers for the same player, and a callback left
        // on an old one stopped reporting pauses (the pause button stayed).
        if (media != best) {
            if (media != null) media.unregisterCallback(cb);
            if (best != null) best.registerCallback(cb, handler);
        }
        media = best;
        update();
    }

    /** What TalkBack reads on the pill: what it shows now, not what it showed first. */
    CharSequence said(boolean callShown, boolean timerShown) {
        if (alert != null) return alertTitle.getText() + ", " + alertText.getText();
        if (notice) return noticeText.getText();
        if (callShown) {
            CharSequence who = ongoing.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
            return L.t("Appel en cours") + (TextUtils.isEmpty(who) ? "" : ", " + who);
        }
        if (timerShown) return timerAlarm ? L.t("Alarme, ") + timerText() : L.t("Minuteur, ") + timerText() + L.t(" restantes");
        if (limitShown()) return L.t("Temps restant dans l'appli, ") + limitText();
        MediaMetadata m = media == null ? null : media.getMetadata();
        CharSequence t = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
        return TextUtils.isEmpty(t) ? L.t("À l'écoute") : L.t("À l'écoute, ") + t;
    }

    /** Tessel is in front and its activity card shows this kind (Réglages › Accueil › Activités). */
    boolean onCard(String kind) {
        android.content.SharedPreferences p = service.getSharedPreferences("tessel", 0);
        // Tessel in front is not enough: on its hub, search or a page the card is hidden, and the island speaks again.
        return service.getPackageName().equals(foreground) && Activities.visible && Setup.on(p, "show_activities") && Setup.on(p, "act_" + kind);
    }

    /** The activity card's settings changed: the island takes back, or leaves, what it shows on Tessel. */
    static void settingsChanged() { if (current != null) current.update(); }

    /** The hub came on screen: a banner still up says what the hub now lists, so it folds (a ringing call keeps it). */
    static void hubOpened() {
        Island i = current;
        if (i == null || i.alert == null || i.answer != null || i.code != null) return;
        i.handler.removeCallbacks(i.alertTimeout);
        i.expand(false);
    }

    /** The card came into view or left it: the pills (call, timer, music) follow. */
    static void cardChanged() {
        Island i = current;
        if (i != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(i::update);
    }

    void update() {
        handler.removeCallbacks(recheck);
        if (musicOpen) playerFill();
        boolean on = playing();
        if (on) pausedAt = 0;
        else if (media != null && pausedAt == 0) pausedAt = System.currentTimeMillis();
        boolean lingering = !on && media != null && System.currentTimeMillis() - pausedAt < LINGER;
        if (lingering && !expanded) handler.postDelayed(recheck, LINGER);
        boolean portrait = service.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
        // On Tessel, the activity card above the bar shows them: the island keeps only its banners and notices there.
        boolean inApp = onCard(Activities.MUSIC) || media != null && media.getPackageName().equals(foreground);
        boolean callShown = !onCard(Activities.CALL) && ongoing != null && !ongoing.getPackageName().equals(foreground);
        boolean timerShown = timer != null && !callShown && !onCard(Activities.TIMER) && !timer.getPackageName().equals(foreground);
        // A notice shows over the Control Center too (its window comes back on top), where the ringer is switched.
        boolean limiting = limitShown();
        // Landscape: a banner (a message, a code, a call) or an app limit's time left, centred at the top; nothing else.
        boolean show = (portrait || alert != null || limiting) && (!covered || notice && alert == null) && (alert != null || notice || callShown || timerShown || limiting
                || (on || lingering || expanded) && !inApp && media != null);
        pill.setContentDescription(said(callShown, timerShown));
        bubble(show && alert == null && !notice && !expanded && timerShown && media != null && (on || lingering) && !inApp);
        if (!show) {
            if (added && !leaving) {
                leaving = true;
                if (anim != null) anim.cancel();
                pill.animate().scaleX(0.5f).scaleY(0.5f).alpha(0f).setDuration(Ui.T_CLOSE).setInterpolator(Ui.SPRING)
                        .withEndAction(() -> {
                            leaving = false;
                            if (!added) return;
                            wm.removeView(root);
                            added = false;
                            expanded = false;
                            alert = null;
                            update(); // playback may have resumed meanwhile
                        });
            }
            eqSmall.setPlaying(false);
            return;
        }
        if (alert == null && notice) { // a notice: its glyph on the left, its text on the right
            artSmall.setImageDrawable(noticeGlyph);
        } else if (alert == null && callShown) { // a call: the caller and a green wave
            artSmall.setImageDrawable(line("phone", accentInk())); // the kind in red, what happens in ink
            eqSmall.color = INK;
            eqSmall.setPlaying(true);
        } else if (alert == null && timerShown) { // a timer: orange glyph, the time left on the right
            artSmall.setImageDrawable(line(timerAlarm ? "alarm" : "timer", accentInk()));
            eqSmall.setPlaying(false);
            noticeW = (int) (176 * dp);
            android.view.ViewGroup.LayoutParams tl = noticeText.getLayoutParams();
            tl.width = noticeTextW();
            noticeText.setLayoutParams(tl);
            noticeText.setTextColor(INK); // red is the icon's: the digits are read
            noticeText.setText(timerText());
            if (added && !expanded) layoutWindow(false); // the pill was already up (music): swap its contents now
            if (media != null) player(on, false);
        } else if (alert == null && limiting) { // an app limit: the timer glyph, the time left, red in the last two minutes
            boolean late = limitEnd - System.currentTimeMillis() < 120_000;
            artSmall.setImageDrawable(line("timer", accentInk()));
            eqSmall.setPlaying(false);
            noticeW = (int) (176 * dp);
            android.view.ViewGroup.LayoutParams tl = noticeText.getLayoutParams();
            tl.width = noticeTextW();
            noticeText.setLayoutParams(tl);
            noticeText.setTextColor(late ? accentInk() : INK); // the last two minutes: the time itself turns red
            noticeText.setText(limitText());
            if (added && !expanded) layoutWindow(false);
        } else if (media == null) { // a banner alone: its icon in the compact pill while it grows
            artSmall.setImageDrawable(alertIcon.getDrawable());
        } else player(on, true);
        if (leaving) {
            leaving = false;
            pill.animate().cancel();
            pill.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Ui.T_OPEN).setInterpolator(JELLY);
        }
        if (!added) {
            expanded = false;
            progress = 0f;
            layoutWindow(false); // sizes the window before it's added
            wm.addView(root, lp);
            added = true;
            pill.setScaleX(0.6f);
            pill.setScaleY(0.6f);
            pill.setAlpha(0f);
            pill.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Ui.T_ISLAND).setInterpolator(JELLY);
        }
    }

    /** Brightest saturated colour of the artwork, for the equalizer (iOS tints it the same way). */
    static int vivid(Bitmap art) {
        Bitmap s = Bitmap.createScaledBitmap(art.isMutable() || art.getConfig() != Bitmap.Config.HARDWARE ? art
                : art.copy(Bitmap.Config.ARGB_8888, false), 8, 8, true);
        int best = Color.WHITE;
        float score = -1;
        float[] hsv = new float[3];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                Color.colorToHSV(s.getPixel(x, y), hsv);
                float sc = hsv[1] * hsv[2];
                if (sc > score) {
                    score = sc;
                    best = s.getPixel(x, y);
                }
            }
        }
        if (score < 0.15f) return Color.WHITE; // greyish cover
        Color.colorToHSV(best, hsv);
        hsv[2] = Math.max(hsv[2], 0.85f);
        return Color.HSVToColor(hsv);
    }

    void expand(boolean open) {
        if (open == expanded || !added || leaving) return;
        expanded = open;
        if (open) bubble(false); // back when it closes (update)
        if (open) holdOpen();
        else handler.removeCallbacks(alertTimeout);
        animate(open);
    }

    /** Starts the open island's wait again; a ringing call has none. */
    void holdOpen() {
        handler.removeCallbacks(alertTimeout);
        if (answer == null && !(timerRinging && timerOpen && alert == null)) // a ringing call or timer waits for you
            handler.postDelayed(alertTimeout, code != null ? CODE_SHOWN : ALERT_SHOWN);
    }

    private void animate(boolean open) {
        if (!added || expanded != open) return;
        if (anim != null) anim.cancel();
        if (open) layoutWindow(true);
        float from = anim != null ? progress : open ? 0f : 1f, to = open ? 1f : 0f; // reverses from where it is
        anim = ValueAnimator.ofFloat(from, to);
        // Closing decelerates into the pill (an accelerating exit slammed into it): iOS lands softly both ways.
        anim.setDuration(open ? Ui.T_ISLAND : Ui.T_OPEN);
        anim.setInterpolator(open ? JELLY : Ui.SPRING);
        anim.addUpdateListener(a -> layout((float) a.getAnimatedValue()));
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!expanded && added && progress == 0f) {
                    alert = null; // a banner ends when the island closes (a call keeps ringing in the Phone app)
                    timerOpen = musicOpen = false;
                    layoutWindow(false);
                    update(); // a pause may have outlived its linger while open
                }
            }
        });
        anim.start();
    }

    // Clears the clock and the status icons; a notice widens it for its text.
    private int compactW() { return notice && alert == null ? noticeW : (int) (176 * dp); }
    private int compactH() { return (int) (34 * dp); }
    int bigW() { return screenW - (int) (2 * INSET * dp); }
    private int bigH() {
        return alert != null ? alertH() : musicOpen ? playerH() : timerH(); // the open island: a banner, the player, or a ringing timer
    }

    TextView band(Context c, int color) {
        TextView t = Ui.text(c, "", Ui.Style.FOOTNOTE, color); // the home cards' head line: 13 sp, regular
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /**
     * The open island's top band, where the camera sits: left words end and right words start 10 dp from the hole,
     * both on its centre line. side: the content's own padding (the island is INSET from the screen's edge).
     */
    LinearLayout cameraBand(Context c, int side, TextView left, TextView right) {
        LinearLayout band = new LinearLayout(c);
        band.setPadding(side, Math.max(0, holeY - (int) (INSET * dp) - left.getLineHeight() / 2), side, 0);
        int gap = (int) (10 * dp), edge = (int) (INSET * dp) + side;
        right.setGravity(Gravity.END);
        band.addView(left, new LinearLayout.LayoutParams(Math.max(0, holeX - holeR - gap - edge), -2));
        band.addView(new View(c), new LinearLayout.LayoutParams(0, 0, 1));
        band.addView(right, new LinearLayout.LayoutParams(Math.max(0, screenW - edge - (holeX + holeR + gap)), -2));
        return band;
    }

    /** Room above the banner's content so the camera hole sits in it, clear of the text (Pixel 10a: the hole is lower). */
    int cameraPad() { return holeBottom == 0 ? 0 : Math.max(0, holeBottom + (int) (6 * dp) - (int) (INSET * dp)); }
    // As on iPhone: a gap above the pill (about 3 % of the width); lower when the camera is, to stay around it.
    private int topCompact() { return Math.max(Math.min((int) (8 * dp), Math.max(0, holeY - (int) (8 * dp))), holeY - compactH() / 2); }

    /** Open corners: concentric with the screen's (its radius minus the gap); a sheet's (R_SHEET) if Android does not say. */
    private float openRadius() {
        return screenR > 0 ? Math.max(0, screenR - INSET * dp) : (Ui.R_SHEET - INSET) * dp;
    }

    /** Island between compact (0) and open (1), drawn inside a fixed window: only properties change per frame. */
    private void layout(float f) {
        progress = f;
        float ox = lp.width == screenW ? 0 : holeX - compactW() / 2f; // the window's left edge on screen
        float cx = holeX - ox, top0 = topCompact(), top1 = INSET * dp;
        float w = compactW() + (bigW() - compactW()) * f, h = compactH() + (bigH() - compactH()) * f;
        float top = top0 + (top1 - top0) * f;
        pill.box.set(cx - w / 2, top, cx + w / 2, top + h);
        float k = Math.min(1f, Math.max(0f, f)); // f overshoots past 1 with the jelly curve
        // Compact: a full pill. Open: concentric with the screen corners. Eased so the ends stay round longest.
        float r1 = openRadius();
        pill.radius = h / 2f + (r1 - h / 2f) * k * k;
        pill.progress = k;
        pill.invalidate();
        float small = 1 - Math.min(1, k * 3);
        artSmall.setAlpha(small);
        eqSmall.setAlpha(small);
        artSmall.setTranslationX(pill.box.left + 8 * dp);
        artSmall.setTranslationY(pill.box.centerY() - 11 * dp);
        eqSmall.setTranslationX(pill.box.right - 30 * dp);
        eqSmall.setTranslationY(pill.box.centerY() - 8 * dp);
        boolean noticing = notice && alert == null;
        boolean timing = !noticing && alert == null && (timer != null && ongoing == null || limitShown());
        if (alert != null || noticing || timing) eqSmall.setAlpha(0f);
        noticeText.setAlpha(noticing || timing ? small : 0f);
        noticeText.setTranslationX(pill.box.right - 14 * dp - noticeTextW());
        noticeText.setTranslationY(pill.box.centerY() - 11 * dp);
        View shown = alert != null ? alertView : musicOpen ? playerView : timerView;
        if (shown != null) for (View other : new View[]{alertView, timerView, playerView}) if (other != shown) {
            other.setAlpha(0f);
            other.setVisibility(View.INVISIBLE);
        }
        float content = Math.max(0, k * 1.6f - 0.6f);
        shown.setAlpha(content);
        shown.setVisibility(content > 0 ? View.VISIBLE : View.INVISIBLE); // hidden buttons must not catch taps
        shown.setTranslationX(cx - bigW() / 2f);
        shown.setTranslationY(top1 + (1 - content) * -10 * dp); // content drops into place as it fades in
        shown.setScaleX(0.94f + 0.06f * content);
        shown.setScaleY(0.94f + 0.06f * content);
    }

    void layoutWindow(boolean open) {
        lp.y = 0;
        int w = wm.getCurrentWindowMetrics().getBounds().width(); // landscape: wider than screenW, the portrait width
        lp.x = open ? Math.max(0, (w - screenW) / 2) : (w > screenW ? w / 2 : holeX) - compactW() / 2;
        lp.width = open ? screenW : compactW();
        // Open: just the island and its shadow, so touches beside it reach the app (they no longer close it).
        lp.height = open ? (int) (INSET * dp) + bigH() + (int) (28 * dp) : topCompact() + compactH();
        layout(progress); // same picture in the new frame
        if (added) wm.updateViewLayout(root, lp);
    }

    void openApp() {
        expand(false);
        if (media != null) send(media.getSessionActivity());
    }

    /** The black island itself; lays its compact children out around the camera. */
    final class Pill extends FrameLayout {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        float radius, progress;
        final RectF box = new RectF();
        Runnable swipeUp;
        private final android.graphics.Path shape = new android.graphics.Path();
        private float downY, litTop = -1, litBottom = -1;
        // The soft fills, made once from 0 to 1 and stretched to the island's box each frame (a morph makes no new gradients).
        private final android.graphics.Shader rimFill = new android.graphics.LinearGradient(0, 0, 0, 1,
                new int[]{0xFF1F1F1F, 0xFF0A0A0A, 0xFF050505}, null, android.graphics.Shader.TileMode.CLAMP),
                tileFill = new android.graphics.LinearGradient(0, 0, 0, 1, 0xFF0B0B0B, 0xFF060606, android.graphics.Shader.TileMode.CLAMP);
        private final android.graphics.Matrix stretch = new android.graphics.Matrix();
        private boolean swiped;
        Pill(Context c) {
            super(c);
            fill.setColor(Color.BLACK);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1, dp)); // the home tiles' hairline
            setWillNotDraw(false);
            setClickable(true);
        }

        @Override protected void onDraw(Canvas c) {
            // Open: thick glass over the blurred screen. Compact: solid black, which hides the camera like on iOS.
            // Solid black both ways, as on iPhone; open, it floats on a soft shadow.
            if (progress > 0) fill.setShadowLayer(24 * dp, 0, 8 * dp, Color.argb((int) (110 * progress), 0, 0, 0));
            else fill.clearShadowLayer();
            if (progress == 0 || screenR > 0) { // a capsule, or open on a screen with true arcs for corners: true arcs too
                float r = progress == 0 ? box.height() / 2 : Math.min(radius, Math.min(box.width(), box.height()) / 2);
                shape.reset();
                shape.addRoundRect(box, r, r, android.graphics.Path.Direction.CW);
            } else {
                Ui.squircle(shape, box, radius); // same corner curve as the dock
            }
            if (Tile.soft) { // "Pleines": no outline, the home tiles' top-lit edge and fill
                if (litTop != box.top || litBottom != box.bottom) {
                    litTop = box.top; litBottom = box.bottom;
                    stretch.setScale(1, Math.max(1, box.height()));
                    stretch.postTranslate(0, box.top);
                    rimFill.setLocalMatrix(stretch);
                    tileFill.setLocalMatrix(stretch);
                    rim.setShader(rimFill);
                }
                fill.setShader(progress > 0 ? tileFill : null); // compact stays black: the camera's hole would show on grey
            } else {
                rim.setShader(null); fill.setShader(null); litTop = litBottom = -1;
                rim.setColor(Tile.EDGE_ON_BLACK); // the edge of what floats, so the island stands out on a black screen
            }
            c.drawPath(shape, fill);
            c.save();
            c.clipPath(shape); // inside the edge only, so the edge keeps the island's size
            rim.setStrokeWidth(3 * Math.max(1, dp)); // 1.5 dp once clipped
            c.drawPath(shape, rim);
            c.restore();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            // Open, a flick up closes it wherever it starts: a child or the bare island (no child means no intercept).
            if (act == MotionEvent.ACTION_DOWN) { downY = e.getY(); swiped = false; }
            else if (swiped) return true;
            else if (act == MotionEvent.ACTION_MOVE && expanded && downY - e.getY() > 24 * dp) {
                swiped = true;
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                swipeUp.run();
                return true;
            }
            if (expanded && (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_UP)) holdOpen();
            if (!expanded && act == MotionEvent.ACTION_DOWN) { // compact: a soft squeeze under the finger
                // The pill fills its window, so the window centre is the pivot: keep it on the island.
                setPivotX(box.centerX());
                setPivotY(box.centerY());
                animate().scaleX(0.94f).scaleY(0.94f).setDuration(Ui.T_TOUCH).setInterpolator(Ui.SPRING);
            }
            return super.dispatchTouchEvent(e);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                animate().scaleX(1f).scaleY(1f).setDuration(Ui.T_OPEN).setInterpolator(JELLY);
            }
            return super.onTouchEvent(e);
        }

    }
}
