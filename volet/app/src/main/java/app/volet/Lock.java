package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Insets;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Volet's lock screen, laid over the phone's. The phone stays locked by its own lock underneath: the
 * code or the pattern is handed to it, and it alone decides. Without Shizuku, or with a password,
 * swiping up uncovers the phone's own screen. If the phone has no lock screen at all, this one still
 * comes up, as a mere cover: swiping up removes it, and nothing protects the phone.
 */
final class Lock implements LockView.Host {
    private static final Pattern KIND = Pattern.compile("(?:Credential|LSKF)\\s*Type:\\s*(\\w+)", Pattern.CASE_INSENSITIVE);
    /** Past this many refusals the phone makes the owner wait, and only its own screen says how long. */
    private static final int MAX_REFUSALS = 4;

    private final PanelService service;
    private final Controls controls;
    private final WindowManager wm;
    private final KeyguardManager guard;
    private final DisplayManager displays;
    private final AudioManager audio;
    private final PowerManager powers;
    private AudioManager.OnModeChangedListener calls;

    private LockView view;
    private LayoutParams params;
    private boolean preview, leaving;
    /** Something else has the screen, or the owner asked for the phone's own lock; until the next time it turns off. */
    private boolean yielded;
    /** The phone's own lock was seen underneath, so its unlocking means something. */
    private boolean held;
    /** The screen is off or on its way; the lock screen has appeared since; which time this is. */
    private boolean off, arrived;
    private int turn;
    private long offAt, cameraAt = -10000;
    private int refusals, attempt;
    private Notice wanted;
    /** The app in use before the phone locked: it stays underneath, and speaks up when the screen turns on. */
    private String below = "";
    /** What protects the phone, as Android names it; null while unknown. */
    private String kind;

    boolean byPattern() { return "PATTERN".equals(kind); }

    Lock(PanelService service, WindowManager wm, Controls controls) {
        this.service = service;
        this.wm = wm;
        this.controls = controls;
        guard = service.getSystemService(KeyguardManager.class);
        displays = service.getSystemService(DisplayManager.class);
        audio = service.getSystemService(AudioManager.class);
        powers = service.getSystemService(PowerManager.class);
        displays.registerDisplayListener(screen, Shell.MAIN);
        if (Build.VERSION.SDK_INT >= 31) {
            calls = mode -> { if (busy()) giveWay(); };
            audio.addOnModeChangedListener(service.getMainExecutor(), calls);
        }
        learnKind();
        hang();
    }

    void close() {
        remove();
        if (curtain != null) { wm.removeViewImmediate(curtain); curtain = null; }
        displays.unregisterDisplayListener(screen);
        if (Build.VERSION.SDK_INT >= 31) audio.removeOnModeChangedListener(calls);
    }

    // ---- The curtain

    /**
     * A black window that is always there, but transparent and out of the way of the finger. Making it
     * black is immediate, where adding the lock screen takes long enough to let the phone's own be seen.
     */
    private View curtain;
    private LayoutParams hanging;

    private void hang() {
        if (curtain != null || !Prefs.lock(service)) return;
        hanging = PanelService.window(LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCHABLE);
        hanging.width = LayoutParams.MATCH_PARENT;
        hanging.height = LayoutParams.MATCH_PARENT;
        hanging.alpha = 0;
        hanging.setTitle("Volet curtain");
        curtain = new View(service);
        curtain.setBackgroundColor(0xFF000000);
        curtain.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        try { wm.addView(curtain, hanging); } catch (WindowManager.BadTokenException e) { curtain = null; }
    }

    private void draw(boolean shut) {
        if (curtain == null || hanging.alpha == 1 == shut) return;
        hanging.alpha = shut ? 1 : 0;
        wm.updateViewLayout(curtain, hanging);
    }

    // ---- When to be there

    private final DisplayManager.DisplayListener screen = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) { }
        @Override public void onDisplayChanged(int id) { if (id == Display.DEFAULT_DISPLAY) follow(); }
    };

    private int display() {
        Display d = displays.getDisplay(Display.DEFAULT_DISPLAY);
        return d == null ? Display.STATE_UNKNOWN : d.getState();
    }

    /**
     * Stays over the phone's lock while the screen is off, all black, so that nothing else is seen when it
     * turns on. Only the owner's wish to keep the always-on display makes it transparent meanwhile.
     */
    private void follow() {
        // Known well before Android's own announcement, which can come after the screen is back on.
        if (!off && !powers.isInteractive()) begin();
        if (view == null || preview) return;
        int state = display();
        view.ambient(Skin.AOD.on(service) && state != Display.STATE_ON && state != Display.STATE_OFF);
        // Android also reports changes while the screen is turning off.
        if (state == Display.STATE_ON && powers.isInteractive()) arrive();
    }

    void screenOff() {
        // Late news: the screen has been off, and is already on again.
        if (off || powers.isInteractive() && SystemClock.uptimeMillis() - offAt < 5000) return;
        begin();
    }

    private void begin() {
        hang();
        if (preview || leaving) remove();
        // The always-on display is the owner's to keep, curtain or not.
        draw(Prefs.lock(service) && !busy() && !Skin.AOD.on(service));
        offAt = SystemClock.uptimeMillis();
        off = true;
        arrived = false;
        turn++;
        yielded = false;
        wanted = null;
        refusals = 0;
        attempt++;
        if (view != null) { touchable(true); view.sleep(); }
        // The owner may have changed it since.
        learnKind();
        // Right after the curtain, which has to close first: making the lock screen takes longer.
        int mine = turn;
        Shell.MAIN.postDelayed(() -> {
            if (mine != turn) return;
            show();
            if (view == null) draw(false); else follow();
        }, 34);
        // Should Android not say that the screen is back on, the lock screen must not stay black.
        for (int delay : new int[]{800, 2500}) Shell.MAIN.postDelayed(this::follow, delay);
    }

    void screenOn() {
        off = false;
        show();
        arrive();
        if (view == null) draw(false);
    }

    private void arrive() {
        if (view == null || preview || arrived) return;
        held = guard.isKeyguardLocked();
        if (held || !guard.isDeviceSecure()) { appear(); return; }
        // Turned back on before the phone locked itself, or just as it does.
        int mine = turn;
        Shell.MAIN.postDelayed(() -> {
            if (mine != turn || view == null || arrived || preview) return;
            held = guard.isKeyguardLocked();
            if (held) appear(); else remove();
        }, 250);
    }

    private void appear() {
        arrived = true;
        off = false;
        view.wake();
        // Opens once the lock screen really is in front of it.
        view.getViewTreeObserver().registerFrameCommitCallback(() -> Shell.MAIN.postDelayed(() -> { if (!off) draw(false); }, 100));
        // An alarm or a call may have turned the screen on.
        checkCovered();
        if (Skin.DIRECT.on(service) && held && guard.isDeviceLocked() && Shell.ready() && canType() && wantsKeys()) view.showKeys();
    }

    void unlocked() {
        // Without a lock screen, Android announces an unlocking each time the screen turns on.
        if (view == null || preview || !held) return;
        depart();
    }

    /** The phone's own lock takes a moment to go: opening at once would show it on its way out. */
    private void depart() {
        LockView v = view;
        Shell.MAIN.postDelayed(() -> { if (view == v && !off) leave(); }, 220);
    }

    /** Another app opened a window. While the phone is locked, only a call, an alarm or the camera can. */
    void window(CharSequence from) {
        if (from == null || leaving || preview) return;
        String pkg = from.toString();
        // The phone's own lock has just come up, and the screen may not even have turned off.
        if (view == null && !yielded && pkg.contains("systemui") && guard.isKeyguardLocked()) {
            if (powers.isInteractive()) { show(); arrive(); } else if (!off) begin();
            return;
        }
        if (pkg.equals(service.getPackageName()) || pkg.equals("android") || pkg.contains("systemui") || pkg.contains("keyguard") || pkg.contains("aod")) return;
        String keyboard = Settings.Secure.getString(service.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (keyboard != null && keyboard.startsWith(pkg + "/")) return;
        if (!guard.isKeyguardLocked() && (view == null || held || guard.isDeviceSecure())) {
            below = pkg;
            // While the screen is off, this is only the app's last word before the phone locks.
            if (view != null && !off) depart();
            return;
        }
        if (view == null) return;
        if (off && SystemClock.uptimeMillis() - offAt < 1500) return;
        // Phones have many helpers that open windows nobody sees: Android knows whether its lock is really covered.
        boolean awaited = SystemClock.uptimeMillis() - cameraAt < 8000;
        if (!loose() && Shell.ready() && !awaited) checkCovered();
        else if (!pkg.equals(below) && !pkg.equals(home())) giveWay();
    }

    private String home() {
        ResolveInfo r = service.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r == null ? "" : r.activityInfo.packageName;
    }

    /** Steps aside if an app has come over the phone's own lock, as the camera does. It can take a moment to. */
    private void checkCovered() {
        if (loose() || !Shell.ready()) return;
        LockView v = view;
        for (int delay : new int[]{0, 500, 1500, 4000}) Shell.MAIN.postDelayed(() -> {
            if (view != v || leaving) return;
            Shell.run(service, (ok, out) -> { if (ok && view == v && covered(out)) giveWay(); }, new String[]{"dumpsys", "window", "policy"});
        }, delay);
    }

    static boolean covered(String policy) { return policy.contains("mKeyguardOccluded=true") || policy.contains(" mIsOccluded=true"); }

    void noticesChanged() {
        if (view == null) return;
        if (!preview && busy()) giveWay(); else view.refresh();
    }

    void refresh() { if (view != null) view.refresh(); }

    /** A call or an alarm must never be hidden. */
    private boolean busy() {
        int mode = audio.getMode();
        if (mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return true;
        for (List<Notice> pile : NoticeListener.piles()) for (Notice n : pile) if (n.urgent) return true;
        return false;
    }

    private void giveWay() {
        if (preview) return;
        yielded = true;
        remove();
    }

    // ---- The window

    private void show() {
        if (view != null || yielded || !Prefs.lock(service) || !off && !guard.isKeyguardLocked() && guard.isDeviceSecure()) return;
        if (busy()) { yielded = true; return; }
        open(false);
    }

    void preview() {
        if (view == null && !guard.isKeyguardLocked()) open(true);
    }

    private void open(boolean preview) {
        this.preview = preview;
        leaving = false;
        LayoutParams p = params = PanelService.window(LayoutParams.FLAG_NOT_FOCUSABLE);
        p.width = LayoutParams.MATCH_PARENT;
        p.height = LayoutParams.MATCH_PARENT;
        p.setTitle("Volet lock");
        // The code must not end up in a screenshot or a recording.
        if (!preview && guard.isDeviceSecure()) p.flags |= LayoutParams.FLAG_SECURE;
        view = new LockView(service, controls, this, !guard.isDeviceSecure() || Skin.DETAILS.on(service), preview, "PATTERN".equals(kind));
        Insets i = wm.getMaximumWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        view.setInsets(i.left, i.top, i.right, i.bottom);
        view.sleep();
        try {
            wm.addView(view, p);
        } catch (WindowManager.BadTokenException e) {
            view = null;
            return;
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        service.registerReceiver(clock, f);
        if (preview) view.wake(); else follow();
    }

    private final BroadcastReceiver clock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (view == null) return;
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) view.battery(i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
            else view.tick();
        }
    };

    private void remove() {
        attempt++;
        draw(false);
        if (view == null) return;
        wm.removeViewImmediate(view);
        view = null;
        preview = leaving = false;
        service.unregisterReceiver(clock);
    }

    private void leave() {
        if (leaving) return;
        leaving = true;
        draw(false);
        attempt++;
        Notice n = wanted;
        wanted = null;
        if (n != null && !preview) send(n);
        LockView v = view;
        v.leave(() -> { if (view == v) remove(); });
    }

    // ---- What the gestures ask for

    private void learnKind() {
        if (!Shell.ready()) return;
        Shell.run(service, (ok, out) -> kind = ok ? kind(out) : null, new String[]{"dumpsys", "lock_settings"});
    }

    static String kind(String dump) {
        Matcher m = KIND.matcher(dump);
        return m.find() ? m.group(1).toUpperCase(java.util.Locale.ROOT) : null;
    }

    /** The phone has no lock of its own underneath. */
    @Override public boolean loose() { return !preview && !guard.isKeyguardLocked(); }

    private boolean canType() { return "PIN".equals(kind) || "PATTERN".equals(kind); }

    @Override public boolean wantsKeys() {
        if (preview) return true;
        if (loose()) { leave(); return false; }
        if (!Shell.ready()) { phoneLock(); return false; }
        // Asks the phone for its own keys, underneath; without a code it simply unlocks.
        Shell.run(service, (ok, out) -> { }, new String[]{"wm", "dismiss-keyguard"});
        if (!guard.isDeviceLocked()) { expect(2000, this::phoneLock); return false; }
        if (canType()) { view.lockedBy("PATTERN".equals(kind)); return true; }
        if (kind != null) { phoneLock(); return false; }
        LockView v = view;
        Shell.run(service, (ok, out) -> {
            kind = ok ? kind(out) : null;
            if (view != v) return;
            if (canType()) { view.lockedBy("PATTERN".equals(kind)); view.showKeys(); } else phoneLock();
        }, new String[]{"dumpsys", "lock_settings"});
        return false;
    }

    private boolean played() {
        if (preview) Shell.MAIN.postDelayed(() -> { if (view != null && preview) leave(); }, 500);
        return preview;
    }

    @Override public void code(String digits) {
        if (played()) return;
        int mine = ++attempt;
        Shell.unlock(service, digits, (ok, out) -> {
            if (mine != attempt || view == null) return;
            if (!ok) { phoneLock(); return; }
            expect(2000, () -> refuse(R.string.wrong_code));
        });
    }

    /** Draws it again on the phone's own, which is right underneath, through a window that lets touches by. */
    @Override public void pattern(int[] cells) {
        if (played()) return;
        int mine = ++attempt;
        PatternFinder.find(service, where -> {
            if (mine != attempt || view == null) return;
            if (where == null) { phoneLock(); return; }
            touchable(false);
            Shell.MAIN.postDelayed(() -> {
                if (mine != attempt || view == null) { touchable(true); return; }
                Shell.draw(service, PatternFinder.dots(cells, where.left, where.top, where.width(), where.height()), (ok, out) -> {
                    touchable(true);
                    if (mine != attempt || view == null) return;
                    if (!ok) { phoneLock(); return; }
                    expect(1500, () -> refuse(R.string.wrong_pattern));
                });
            }, 120);
        });
    }

    private void touchable(boolean on) {
        if (view == null || (params.flags & LayoutParams.FLAG_NOT_TOUCHABLE) == 0 == on) return;
        if (on) params.flags &= ~LayoutParams.FLAG_NOT_TOUCHABLE; else params.flags |= LayoutParams.FLAG_NOT_TOUCHABLE;
        wm.updateViewLayout(view, params);
    }

    private void refuse(int text) {
        if (++refusals >= MAX_REFUSALS) { phoneLock(); return; }
        view.refused(text);
        if (!"PATTERN".equals(kind)) Shell.reopenKeys();
    }

    @Override public void screenOffNow() { if (!preview) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN); }

    /** Runs {@code otherwise} if the phone is still locked by then. */
    private void expect(int ms, Runnable otherwise) {
        int mine = ++attempt;
        Shell.MAIN.postDelayed(() -> {
            if (mine != attempt || view == null || leaving) return;
            if (guard.isKeyguardLocked()) otherwise.run(); else depart();
        }, ms);
    }

    @Override public void phoneLock() {
        if (view == null) return;
        if (preview) { leave(); return; }
        yielded = true;
        attempt++;
        draw(false);
        LockView v = view;
        v.lift(() -> { if (view == v) remove(); });
    }

    @Override public void open(Notice n) {
        if (n == null) return;
        if (preview) return;
        wanted = n;
        if (wantsKeys()) view.showKeys();
    }

    @Override public void camera() {
        if (preview) return;
        cameraAt = SystemClock.uptimeMillis();
        // The camera opens over the lock, without giving access to the rest; Volet makes way when it shows up.
        try {
            service.startActivity(new Intent(guard.isDeviceSecure() ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                    : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            // It may be the app that was open before, whose window proves nothing.
            below = "";
            if (loose()) leave();
        } catch (RuntimeException e) { controls.toast(R.string.refused); }
    }

    private void send(Notice n) {
        if (n.intent == null) return;
        try {
            Bundle options = Build.VERSION.SDK_INT < 34 ? null : ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            n.intent.send(service, 0, null, null, null, null, options);
            if (n.autoCancel) NoticeListener.dismiss(List.of(n));
        } catch (PendingIntent.CanceledException ignored) { }
    }
}
