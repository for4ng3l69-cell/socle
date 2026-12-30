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
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityEvent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Puts Volet above the phone's own panel. An accessibility window is the only kind an app can place
 * over the status bar: a strip there catches the swipe before the system sees it.
 */
public class PanelService extends AccessibilityService implements PanelView.Host {
    /** How long the panel waits for the picture of the screen before opening without it. */
    private static final int PICTURE_WAIT = 300;

    /** How dark the background gets, with the blur and when there is none to help. */
    private static final float DIM = .45f, DIM_ALONE = .82f;

    private static PanelService instance;

    private WindowManager wm;
    private Controls controls;
    private View strip;
    private LayoutParams stripParams;
    /** The panel on the screen, or about to be; null when closed. */
    private PanelView panel;
    /** A panel built ahead: building it during the swipe would make the swipe stutter, or get lost. */
    private PanelView spare;
    private boolean stale;
    private LayoutParams panelParams;
    private boolean fullscreen;
    private final ExecutorService painter = Executors.newSingleThreadExecutor();

    // The swipe in progress on the strip.
    private float downX, downY;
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

    static boolean running() { return instance != null; }
    /** Works without Shizuku: a service may always turn itself off. */
    static void turnOff() { if (instance != null) instance.disableSelf(); }
    static void show() { if (instance != null) instance.openNow(); }

    private final SharedPreferences.OnSharedPreferenceChangeListener prefs = (p, key) -> {
        dropPanel();
        placeStrip();
        prepare();
    };

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction()) || Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(i.getAction())) {
                if (panel != null) dropPanel();
            }
            placeStrip();
            // The lock screen can still be on its way out when Android announces the unlocking.
            if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) Shell.MAIN.postDelayed(() -> { if (instance == PanelService.this) placeStrip(); }, 600);
        }
    };

    @Override protected void onServiceConnected() {
        instance = this;
        wm = getSystemService(WindowManager.class);
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        controls = new Controls(this, () -> { if (panel != null) panel.refresh(); });
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        // Only the system sends these; exported because Android's own interface runs as another app.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, f, RECEIVER_EXPORTED);
        else registerReceiver(events, f);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefs);
        placeStrip();
        prepare();
    }

    @Override public boolean onUnbind(Intent intent) { stop(); return super.onUnbind(intent); }
    @Override public void onDestroy() { stop(); painter.shutdown(); super.onDestroy(); }

    private void stop() {
        if (instance != this) return;
        instance = null;
        dropPanel();
        spare = null;
        if (strip != null) { wm.removeViewImmediate(strip); strip = null; }
        unregisterReceiver(events);
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefs);
        controls.close();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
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
        stripParams.width = Prefs.wholeWidth(this) ? width : width / 2;
        stripParams.height = height;
        if (strip != null) { wm.updateViewLayout(strip, stripParams); return; }
        strip = new View(this);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) checkFullscreen(); else swipe(e);
            return true;
        });
        wm.addView(strip, stripParams);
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

    private static LayoutParams window(int flags) {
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
                pulling = false;
                speed = VelocityTracker.obtain();
                track(e);
                // Taken now, before anything of Volet is on the screen.
                if (panel == null) takePicture();
                break;
            case MotionEvent.ACTION_MOVE: {
                if (speed == null) return;
                track(e);
                float down = e.getRawY() - downY;
                if (!pulling && down > slop && down > Math.abs(e.getRawX() - downX)) {
                    pulling = true;
                    moving = false;
                    addPanel();
                }
                if (pulling) setOpen(Math.max(0, down - slop) / reach());
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (speed == null) return;
                track(e);
                speed.computeCurrentVelocity(1000);
                float v = speed.getYVelocity();
                boolean was = pulling, cancelled = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                endSwipe();
                // A swipe the system interrupts was still meant to open the panel.
                if (was) settle(cancelled || opens(open, v / reach()) ? 1 : 0, cancelled ? 0 : v / reach());
                else if (panel == null) forgetPicture();
                break;
            default:
        }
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

    private void openNow() {
        if (panel != null) return;
        takePicture();
        addPanel();
        settle(1, 0);
    }

    private void addPanel() {
        if (panel != null) return;
        open = 0;
        velocity = 0;
        afterClose = null;
        panel = spare != null ? spare : new PanelView(this, controls, this);
        spare = null;
        stale = false;
        panelParams = window(LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        panelParams.width = LayoutParams.MATCH_PARENT;
        panelParams.height = LayoutParams.MATCH_PARENT;
        panelParams.setTitle("Volet");
        insets();
        panel.setOpen(0);
        if (!waiting) attach();
    }

    /** Builds a fresh panel once the phone has nothing more urgent to do. */
    private void prepare() {
        spare = null;
        stale = true;
        Looper.myQueue().addIdleHandler(() -> {
            if (instance == this && panel == null && spare == null) {
                PanelView v = new PanelView(this, controls, this);
                Rect size = screen().getBounds();
                v.measure(View.MeasureSpec.makeMeasureSpec(size.width(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(size.height(), View.MeasureSpec.EXACTLY));
                v.layout(0, 0, size.width(), size.height());
                spare = v;
                stale = false;
            }
            return false;
        });
    }

    private void attach() {
        if (panel == null || panel.getParent() != null) return;
        boolean system = systemBlur();
        boolean blurred = system || picture != null;
        panel.setBackdrop(system ? null : picture, blurred || Prefs.blur(this) == 0 ? DIM : DIM_ALONE);
        wm.addView(panel, panelParams);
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
        if (panel.getParent() != null) wm.removeViewImmediate(panel);
        panel.setBackdrop(null, DIM);
        PanelView used = panel;
        panel = null;
        // The language or the colors changed while it was open: don't reuse it.
        if (stale) prepare(); else spare = used;
    }

    private void setOpen(float value) {
        // Past the end, the panel resists.
        open = value > 1 ? 1 + (value - 1) * .12f : Math.max(0, value);
        if (panel == null) return;
        panel.setOpen(open);
        if (panel.getParent() == null || !systemBlur()) return;
        int radius = Math.round(radius() * Math.min(1, open));
        // Each change goes through the window manager, so small ones are skipped.
        int old = panelParams.getBlurBehindRadius();
        if (radius == old || Math.abs(radius - old) < 3 && radius != 0 && open < 1) return;
        if (radius > 0) panelParams.flags |= LayoutParams.FLAG_BLUR_BEHIND;
        else panelParams.flags &= ~LayoutParams.FLAG_BLUR_BEHIND;
        panelParams.setBlurBehindRadius(radius);
        wm.updateViewLayout(panel, panelParams);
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

    private void takePicture() {
        if (Prefs.blur(this) == 0 || systemBlur()) { picture = null; waiting = false; return; }
        int id = ++pictureId, radius = radius();
        waiting = true;
        Shell.MAIN.postDelayed(() -> pictureReady(id, null), PICTURE_WAIT);
        takeScreenshot(Display.DEFAULT_DISPLAY, painter, new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult result) {
                Bitmap small = null;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    Bitmap shot = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (shot != null) small = Blur.of(shot, radius);
                } catch (RuntimeException ignored) { }
                Bitmap ready = small;
                Shell.MAIN.post(() -> pictureReady(id, ready));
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
        } else if (panel != null && ready != null) panel.setBackdrop(ready, DIM);
    }
}
