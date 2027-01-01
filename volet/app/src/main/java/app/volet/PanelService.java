package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Looper;
import android.os.MessageQueue;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import rikka.shizuku.Shizuku;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Puts Volet above the phone's own panel. An accessibility window is the only kind an app can place
 * over the status bar: a strip there catches the swipe before the system sees it.
 */
public class PanelService extends AccessibilityService implements Sheet.Host {
    /** How long the panel waits for the picture of the screen before opening without it. */
    private static final int PICTURE_WAIT = 300;
    /** Android refuses two pictures of the screen closer than a third of a second. */
    private static final int PICTURE_GAP = 360;

    /** How dark the background gets, with the blur and when there is none to help. */
    private static final float DIM = .45f, DIM_ALONE = .82f;

    private static PanelService instance;

    private WindowManager wm;
    private Controls controls;
    private Lock lock;
    private View strip;
    private LayoutParams stripParams;
    /** The two panels. */
    private static final int CONTROLS = 0, NOTICES = 1;

    /** The panel on the screen, or about to be; null when closed. */
    private Sheet panel;
    /** The window that holds the panel: it stays, blur included, when one panel replaces the other. */
    private FrameLayout frame;
    private int kind;
    /** Panels built ahead: building one during the swipe would make the swipe stutter, or get lost. */
    private final Sheet[] spare = new Sheet[2];
    private boolean stale;
    private LayoutParams panelParams;
    private boolean fullscreen, screenOff;
    /** The phone's own panel may have opened behind Volet's. */
    private boolean leaked;
    private final ExecutorService painter = Executors.newSingleThreadExecutor();

    // The swipe in progress on the strip.
    private float downX, downY, lowest;
    private int slop;
    private boolean pulling;
    private VelocityTracker speed;

    // How far the panel is open, and the spring that finishes the movement.
    private float open, target, velocity;
    private boolean moving;
    private long lastFrame;
    private Runnable afterClose;

    // The picture behind the panel, when the system can't blur by itself.
    private boolean waiting;
    private int pictureId;
    private Bitmap picture;
    private long lastPicture, attachedAt;
    private Consumer<Boolean> blurWatch;

    static boolean running() { return instance != null; }
    /** Works without Shizuku: a service may always turn itself off. */
    static void turnOff() { if (instance != null) instance.disableSelf(); }
    /** For the settings page, which draws the lock screen in small; null while Volet is off. */
    static Controls reader() { return instance == null ? null : instance.controls; }
    static boolean lockedByPattern() { return instance != null && instance.lock.byPattern(); }
    static void previewLock() { if (instance != null) instance.lock.preview(); }
    static void show() { if (instance != null) instance.openNow(CONTROLS); }
    /** Volet gained or lost the right to see the notifications: the left half changes hands. */
    static void noticesConnected() {
        if (instance != null) instance.placeStrip();
        noticesChanged();
    }
    static void noticesChanged() {
        if (instance == null) return;
        instance.lock.noticesChanged();
        if (instance.spare[NOTICES] != null) instance.spare[NOTICES].refresh();
        if (instance.panel != null && instance.kind == NOTICES) instance.panel.refresh();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener prefs = (p, key) -> {
        // The lock screen reads its own again each time.
        if (key != null && key.startsWith("lock")) return;
        dropPanel();
        placeStrip();
        prepare();
    };

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            screenOff = Intent.ACTION_SCREEN_OFF.equals(i.getAction());
            if (screenOff || Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(i.getAction())) {
                if (panel != null) dropPanel();
            }
            if (screenOff) lock.screenOff();
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) lock.screenOn();
            else if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) lock.unlocked();
            placeStrip();
            // The lock screen can still be on its way out when Android announces the unlocking.
            if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) Shell.MAIN.postDelayed(() -> { if (instance == PanelService.this) placeStrip(); }, 600);
        }
    };

    @Override protected void onServiceConnected() {
        // Nothing of an earlier connection may stay on the screen.
        if (instance != null) instance.stop();
        instance = this;
        wm = getSystemService(WindowManager.class);
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        controls = new Controls(this, () -> { if (panel != null) panel.refresh(); if (lock != null) lock.refresh(); });
        lock = new Lock(this, wm, controls);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        // Only the system sends these; exported because Android's own interface runs as another app.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, f, RECEIVER_EXPORTED);
        else registerReceiver(events, f);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefs);
        if (Build.VERSION.SDK_INT >= 31) {
            blurWatch = on -> { if (panel != null && panel.getParent() != null && picture == null) panel.setBackdrop(null, dim()); };
            wm.addCrossWindowBlurEnabledListener(getMainExecutor(), blurWatch);
        }
        placeStrip();
        prepare();
        Shizuku.addBinderReceivedListener(shizuku);
    }

    /** Shizuku has just started, maybe long after Volet. */
    private final Shizuku.OnBinderReceivedListener shizuku = () -> { if (instance == this) placeStrip(); };

    @Override public boolean onUnbind(Intent intent) { stop(); return super.onUnbind(intent); }
    @Override public void onDestroy() { stop(); painter.shutdown(); super.onDestroy(); }

    private void stop() {
        if (instance != this) return;
        instance = null;
        dropPanel();
        spare[CONTROLS] = spare[NOTICES] = null;
        Looper.myQueue().removeIdleHandler(builder);
        if (strip != null) { wm.removeViewImmediate(strip); strip = null; }
        unregisterReceiver(events);
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefs);
        if (Build.VERSION.SDK_INT >= 31) wm.removeCrossWindowBlurEnabledListener(blurWatch);
        lock.close();
        controls.close();
        Shell.holdShade(this, false);
        Shizuku.removeBinderReceivedListener(shizuku);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { if (instance == this) lock.window(event.getPackageName()); }
    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        if (instance != this) return;
        placeStrip();
        checkFullscreen();
        if (panel != null) insets();
        prepare();
    }

    // ---- The strip

    private WindowMetrics screen() { return wm.getMaximumWindowMetrics(); }

    private int statusBar() {
        int h = screen().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        return h > 0 ? h : Math.round(28 * getResources().getDisplayMetrics().density);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void placeStrip() {
        // On the lock screen, the phone keeps its own panel and its own rules about it.
        boolean wanted = !getSystemService(KeyguardManager.class).isKeyguardLocked();
        // Only when Volet replaces both panels, and never on the way to the lock screen.
        Shell.holdShade(this, wanted && !screenOff && notices());
        if (!wanted) {
            if (strip != null) { wm.removeViewImmediate(strip); strip = null; endSwipe(); }
            return;
        }
        int width = screen().getBounds().width();
        fullscreen = !screen().getWindowInsets().isVisible(WindowInsets.Type.statusBars());
        // In a full screen app, only the very edge: the rest belongs to the app.
        int height = fullscreen ? Math.round(10 * getResources().getDisplayMetrics().density) : statusBar();
        if (stripParams == null) {
            stripParams = window(LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
            stripParams.gravity = Gravity.TOP | Gravity.RIGHT;
            stripParams.setTitle("Volet strip");
        }
        stripParams.width = Prefs.wholeWidth(this) || notices() ? width : width / 2;
        stripParams.height = height;
        if (strip != null) { wm.updateViewLayout(strip, stripParams); return; }
        strip = new View(this);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) checkFullscreen(); else swipe(e);
            return true;
        });
        if (!add(strip, stripParams)) strip = null;
    }

    /**
     * Android doesn't tell a window above the status bar when that bar hides or returns, so Volet
     * looks shortly after each touch: that is when an app enters or leaves full screen.
     */
    private void checkFullscreen() {
        Shell.MAIN.removeCallbacks(look);
        Shell.MAIN.postDelayed(look, 700);
        // Again for the apps that are slower to open.
        Shell.MAIN.postDelayed(look, 2500);
    }

    private final Runnable look = () -> {
        if (instance == this && strip != null && !pulling
                && fullscreen == screen().getWindowInsets().isVisible(WindowInsets.Type.statusBars())) placeStrip();
    };

    /** Android refuses windows for the instant between turning the service off and telling it so. */
    private boolean add(View v, LayoutParams p) {
        try {
            wm.addView(v, p);
            return true;
        } catch (WindowManager.BadTokenException e) {
            return false;
        }
    }

    static LayoutParams window(int flags) {
        LayoutParams p = new LayoutParams(LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags | LayoutParams.FLAG_LAYOUT_IN_SCREEN | LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        p.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setFitInsetsTypes(0);
        return p;
    }

    private void swipe(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                lowest = downY;
                pulling = false;
                speed = VelocityTracker.obtain();
                track(e);
                // Taken now, before anything of Volet is on the screen.
                if (panel == null) takePicture();
                break;
            case MotionEvent.ACTION_MOVE:
                if (speed == null) return;
                track(e);
                follow(e);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (speed == null) return;
                track(e);
                // A very quick swipe can end before any movement was reported.
                follow(e);
                speed.computeCurrentVelocity(1000);
                float v = speed.getYVelocity();
                boolean was = pulling, cancelled = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                endSwipe();
                // A swipe the system interrupts was still meant to open the panel.
                if (was) {
                    // When touches arrive in bursts the speed can come out backwards: check that the finger did go back.
                    if (cancelled || v < 0 && e.getRawY() > lowest - slop) v = 0;
                    settle(cancelled || opens(open, v / reach()) ? 1 : 0, v / reach());
                    leaked |= cancelled;
                    if (target > 0) closeSystemPanel();
                }
                else if (panel == null) forgetPicture();
                break;
            default:
        }
    }

    private void follow(MotionEvent e) {
        float down = e.getRawY() - downY;
        lowest = Math.max(lowest, e.getRawY());
        if (!pulling && down > slop && down > Math.abs(e.getRawX() - downX)) {
            pulling = true;
            moving = false;
            addPanel(!Prefs.wholeWidth(this) && notices() && downX < screen().getBounds().width() / 2f ? NOTICES : CONTROLS);
        }
        if (pulling) setOpen(Math.max(0, down - slop) / reach());
    }

    /**
     * The phone's own panel would show through the blur, whether it was open before or got the end of
     * the swipe. More than once, since it may still be opening.
     */
    private void closeSystemPanel() {
        for (int delay : new int[]{0, 700, 1800}) Shell.MAIN.postDelayed(() -> { if (instance == this && panel != null) collapse(); }, delay);
    }

    private void collapse() {
        // Some versions of Android refuse this to apps, whatever they say: the shell can always do it.
        boolean done = Build.VERSION.SDK_INT >= 31 && performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        if (!done && Shell.ready()) Shell.run(this, (ok, text) -> { }, new String[]{"cmd", "statusbar", "collapse"});
    }

    /** The strip is short, so speed is measured in screen coordinates. */
    private void track(MotionEvent e) {
        MotionEvent raw = MotionEvent.obtain(e);
        raw.offsetLocation(e.getRawX() - e.getX(), e.getRawY() - e.getY());
        speed.addMovement(raw);
        raw.recycle();
    }

    private void endSwipe() {
        pulling = false;
        if (speed != null) { speed.recycle(); speed = null; }
    }

    /** Which way to go when the finger lifts: a flick decides, or else the position. */
    static boolean opens(float open, float velocity) {
        return Math.abs(velocity) > .8f ? velocity > 0 : open > .35f;
    }

    /** The distance, in pixels, from closed to open. */
    private float reach() { return 260 * getResources().getDisplayMetrics().density; }

    // ---- The panel

    /** Whether Volet shows the notifications itself. */
    private boolean notices() { return Prefs.notices(this) && NoticeListener.connected(); }

    private Sheet build(int kind) {
        return kind == NOTICES ? new NoticesView(this, controls, this) : new PanelView(this, controls, this);
    }

    @Override public void notifications() {
        if (notices()) swap(NOTICES);
        else close(() -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS));
    }

    @Override public void controls() { swap(CONTROLS); }

    /** Goes from one panel to the other, over the same background. */
    private void swap(int to) {
        if (frame == null || panel == null || kind == to) return;
        Sheet old = panel, next = spare[to] != null ? spare[to] : build(to);
        int from = kind;
        spare[to] = null;
        kind = to;
        panel = next;
        insets();
        next.setBackdrop(systemBlur() ? null : picture, dim());
        next.enter();
        next.setOpen(open);
        frame.addView(next);
        frame.removeView(old);
        old.rest();
        if (!stale) spare[from] = old;
        next.requestFocus();
        settle(1, 0);
    }

    private void openNow(int kind) {
        if (panel != null) return;
        takePicture();
        addPanel(kind);
        settle(1, 0);
    }

    private void addPanel(int which) {
        if (panel != null) return;
        open = 0;
        velocity = 0;
        afterClose = null;
        kind = which;
        panel = spare[kind] != null ? spare[kind] : build(kind);
        spare[kind] = null;
        stale = false;
        panelParams = window(LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        panelParams.width = LayoutParams.MATCH_PARENT;
        panelParams.height = LayoutParams.MATCH_PARENT;
        panelParams.setTitle("Volet");
        insets();
        panel.setOpen(0);
        if (!waiting) attach();
    }

    /** Builds fresh panels once the phone has nothing more urgent to do. */
    private void prepare() {
        spare[CONTROLS] = spare[NOTICES] = null;
        stale = true;
        build();
    }

    private void build() {
        Looper.myQueue().removeIdleHandler(builder);
        Looper.myQueue().addIdleHandler(builder);
    }

    /** One panel each time, so that a swipe never has to wait for both. */
    private final MessageQueue.IdleHandler builder = () -> {
        if (instance != this || panel != null) return false;
        int next = spare[CONTROLS] == null ? CONTROLS : NOTICES;
        if (spare[next] == null) {
            Sheet v = build(next);
            Rect size = screen().getBounds();
            v.measure(View.MeasureSpec.makeMeasureSpec(size.width(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(size.height(), View.MeasureSpec.EXACTLY));
            v.layout(0, 0, size.width(), size.height());
            spare[next] = v;
            // Something has to happen for the queue to be idle again.
            if (next == CONTROLS) Shell.MAIN.post(() -> { });
        }
        if (next == CONTROLS) return true;
        stale = false;
        return false;
    };

    private void attach() {
        if (panel == null || panel.getParent() != null) return;
        panel.setBackdrop(systemBlur() ? null : picture, dim());
        frame = new FrameLayout(this);
        frame.setClipChildren(false);
        frame.addView(panel);
        if (!add(frame, panelParams)) { frame.removeAllViews(); frame = null; dropPanel(); return; }
        attachedAt = SystemClock.uptimeMillis();
        // On a quick swipe from the top, Android hands the gesture over to its own status bar, which
        // opens the phone's panel too. It doesn't when the active window takes swipes for transient bars.
        WindowInsetsController bars = frame.getWindowInsetsController();
        if (bars != null) bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        panel.requestFocus();
        setOpen(open);
    }

    private void insets() {
        Insets i = screen().getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        panel.setInsets(i.left, Math.max(i.top, statusBar()), i.right, i.bottom);
    }

    private void dropPanel() {
        moving = false;
        pulling = false;
        forgetPicture();
        afterClose = null;
        open = 0;
        if (panel == null) return;
        if (frame != null) {
            wm.removeViewImmediate(frame);
            frame.removeAllViews();
            frame = null;
        }
        panel.rest();
        Sheet used = panel;
        panel = null;
        if (leaked) collapse();
        leaked = false;
        // The language or the colors changed while it was open: don't reuse it.
        if (stale) { prepare(); return; }
        spare[kind] = used;
        // The swipe may have come before the other panel was built.
        if (spare[CONTROLS] == null || spare[NOTICES] == null) build();
    }

    private void setOpen(float value) {
        // Past the end, the panel resists.
        open = value > 1 ? 1 + (value - 1) * .12f : Math.max(0, value);
        if (panel == null) return;
        panel.setOpen(open);
        if (frame == null || !systemBlur()) return;
        int radius = Math.round(radius() * Math.min(1, open));
        // Each change goes through the window manager, so small ones are skipped.
        int old = panelParams.getBlurBehindRadius();
        if (radius == old || Math.abs(radius - old) < 3 && radius != 0 && open < 1) return;
        if (radius > 0) panelParams.flags |= LayoutParams.FLAG_BLUR_BEHIND;
        else panelParams.flags &= ~LayoutParams.FLAG_BLUR_BEHIND;
        panelParams.setBlurBehindRadius(radius);
        wm.updateViewLayout(frame, panelParams);
    }

    @Override public void pull(float up) {
        moving = false;
        setOpen(Math.min(1, open) - up / reach());
    }

    @Override public void release(float velocityY) {
        float v = velocityY / reach();
        settle(Math.abs(v) > .8f ? (v > 0 ? 1 : 0) : open > .7f ? 1 : 0, v);
    }

    @Override public void close(Runnable then) {
        if (panel == null) return;
        afterClose = then;
        settle(0, 0);
    }

    private void settle(float to, float startVelocity) {
        target = to;
        velocity = Math.max(-12, Math.min(12, startVelocity));
        if (!ValueAnimator.areAnimatorsEnabled()) { arrive(); return; }
        lastFrame = 0;
        if (moving) return;
        moving = true;
        Choreographer.getInstance().postFrameCallback(this::frame);
    }

    private void frame(long nanos) {
        if (!moving) return;
        // Nothing to show yet: the spring starts with the window.
        if (panel != null && panel.getParent() == null) lastFrame = 0;
        else {
            float dt = lastFrame == 0 ? 1 / 120f : Math.min(.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            float raw = open;
            for (int i = 0; i < 4; i++) {
                velocity += (420 * (target - raw) - 34 * velocity) * dt / 4;
                raw += velocity * dt / 4;
            }
            if (target == 0 && raw <= .004f || Math.abs(target - raw) < .002f && Math.abs(velocity) < .05f) { arrive(); return; }
            setOpenRaw(raw);
        }
        Choreographer.getInstance().postFrameCallback(this::frame);
    }

    /** From the spring, which already has its own overshoot. */
    private void setOpenRaw(float value) { setOpen(value > 1 ? 1 + (value - 1) / .12f : value); }

    private void arrive() {
        moving = false;
        if (target > 0) { setOpen(1); return; }
        Runnable then = afterClose;
        dropPanel();
        if (then != null) then.run();
    }

    // ---- The blur

    private int radius() { return Math.round(Prefs.blur(this) * getResources().getDisplayMetrics().density); }

    /** Whether the phone can blur, live, what's behind a window. Off in battery saver, among others. */
    private boolean systemBlur() {
        return Build.VERSION.SDK_INT >= 31 && Prefs.blur(this) > 0 && !Prefs.compatBlur(this) && wm.isCrossWindowBlurEnabled();
    }

    /** Without any blur to soften what's behind, the background has to hide more of it. */
    private float dim() { return systemBlur() || picture != null || Prefs.blur(this) == 0 ? DIM : DIM_ALONE; }

    private void takePicture() {
        if (Prefs.blur(this) == 0 || systemBlur()) { picture = null; waiting = false; return; }
        int id = ++pictureId, radius = radius();
        waiting = true;
        long now = SystemClock.uptimeMillis(), wait = Math.max(0, lastPicture + PICTURE_GAP - now);
        Shell.MAIN.postDelayed(() -> pictureReady(id, null), wait + PICTURE_WAIT);
        if (wait == 0) shoot(id, radius);
        else Shell.MAIN.postDelayed(() -> { if (id == pictureId && instance == this) shoot(id, radius); }, wait);
    }

    private void shoot(int id, int radius) {
        lastPicture = SystemClock.uptimeMillis();
        takeScreenshot(Display.DEFAULT_DISPLAY, painter, new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult result) {
                Bitmap small = null;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    Bitmap shot = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (shot != null) small = Blur.of(shot, radius);
                } catch (RuntimeException ignored) { }
                Bitmap ready = small;
                long taken = result.getTimestamp();
                // Taken too late, it would show Volet itself.
                Shell.MAIN.post(() -> pictureReady(id, panel != null && frame != null && taken > attachedAt ? null : ready));
            }
            @Override public void onFailure(int error) { Shell.MAIN.post(() -> pictureReady(id, null)); }
        });
    }

    private void forgetPicture() {
        waiting = false;
        pictureId++;
        picture = null;
    }

    private void pictureReady(int id, Bitmap ready) {
        if (id != pictureId) return;
        if (ready != null) picture = ready;
        if (waiting) {
            waiting = false;
            attach();
        } else if (panel != null && ready != null) panel.fadeBackdrop(ready, DIM);
    }
}
