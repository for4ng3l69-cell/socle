package app.volet;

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
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Display;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Volet's lock screen, laid over the phone's. The phone stays locked by its own lock underneath: the
 * code typed here is handed to it, and it alone decides. Without Shizuku, or with a lock other than a
 * PIN, swiping up uncovers the phone's own screen. If the phone has no lock screen at all, this one still
 * comes up, as a mere cover: swiping up removes it, and nothing protects the phone.
 */
final class Lock implements LockView.Host {
    private static final Pattern KIND = Pattern.compile("CredentialType:\\s*(\\w+)", Pattern.CASE_INSENSITIVE);
    /** Past this many refusals the phone makes the owner wait, and only its own screen says how long. */
    private static final int MAX_REFUSALS = 4;

    private final PanelService service;
    private final Controls controls;
    private final WindowManager wm;
    private final KeyguardManager guard;
    private final DisplayManager displays;
    private final AudioManager audio;
    private AudioManager.OnModeChangedListener calls;

    private LockView view;
    private boolean preview, leaving;
    /** Something else has the screen, or the owner asked for the phone's own lock; until the next time it turns off. */
    private boolean yielded;
    /** The phone's own lock was seen underneath, so its unlocking means something. */
    private boolean held;
    private long offAt;
    private int refusals, attempt;
    private Notice wanted;
    /** The app in use before the phone locked: it stays underneath, and speaks up when the screen turns on. */
    private String below = "";
    /** What protects the phone, as Android names it; null while unknown. */
    private String kind;

    Lock(PanelService service, WindowManager wm, Controls controls) {
        this.service = service;
        this.wm = wm;
        this.controls = controls;
        guard = service.getSystemService(KeyguardManager.class);
        displays = service.getSystemService(DisplayManager.class);
        audio = service.getSystemService(AudioManager.class);
        displays.registerDisplayListener(screen, Shell.MAIN);
        if (Build.VERSION.SDK_INT >= 31) {
            calls = mode -> { if (busy()) giveWay(); };
            audio.addOnModeChangedListener(service.getMainExecutor(), calls);
        }
        learnKind();
    }

    void close() {
        remove();
        displays.unregisterDisplayListener(screen);
        if (Build.VERSION.SDK_INT >= 31) audio.removeOnModeChangedListener(calls);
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

    /** Leaves the always-on display alone, and wakes with the screen. */
    private void follow() {
        if (view == null || preview) return;
        int state = display();
        boolean on = state == Display.STATE_ON;
        view.setVisibility(on || state == Display.STATE_OFF ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        if (on) view.wake();
    }

    void screenOff() {
        offAt = SystemClock.uptimeMillis();
        yielded = false;
        wanted = null;
        refusals = 0;
        attempt++;
        if (preview || leaving) remove();
        if (view != null) view.sleep();
        // The owner may have changed it since.
        learnKind();
        // The phone locks right away, or a little after the screen turns off.
        for (int delay : new int[]{0, 300, 1200}) Shell.MAIN.postDelayed(() -> { if (display() != Display.STATE_ON) show(); }, delay);
    }

    void screenOn() {
        held = guard.isKeyguardLocked();
        // Turned back on before the phone locked itself.
        if (!held && guard.isDeviceSecure()) { if (!preview) remove(); return; }
        show();
        follow();
    }

    void unlocked() {
        // Without a lock screen, Android announces an unlocking each time the screen turns on.
        if (view == null || preview || !held) return;
        leave();
    }

    /** Another app opened a window. While the phone is locked, only a call, an alarm or the camera can. */
    void window(CharSequence from) {
        if (from == null || leaving || preview) return;
        String pkg = from.toString();
        if (pkg.equals(service.getPackageName()) || pkg.equals("android") || pkg.contains("systemui") || pkg.contains("keyguard") || pkg.contains("aod")) return;
        String keyboard = Settings.Secure.getString(service.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (keyboard != null && keyboard.startsWith(pkg + "/")) return;
        if (!guard.isKeyguardLocked() && (view == null || held || guard.isDeviceSecure())) {
            below = pkg;
            if (view != null) leave();
            return;
        }
        if (view == null) return;
        // The app that was open says a last word as the screen turns off.
        if (display() != Display.STATE_ON && SystemClock.uptimeMillis() - offAt < 1500) return;
        if (pkg.equals(below) || pkg.equals(home())) checkCovered(); else giveWay();
    }

    private String home() {
        ResolveInfo r = service.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r == null ? "" : r.activityInfo.packageName;
    }

    /** These apps are normally under the lock, but one of them can also come over it, as the camera does. */
    private void checkCovered() {
        if (loose() || !Shell.ready()) return;
        LockView v = view;
        Shell.run(service, (ok, out) -> { if (ok && view == v && out.contains("mKeyguardOccluded=true")) giveWay(); },
                new String[]{"dumpsys", "window", "policy"});
    }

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
        if (view != null || yielded || !Prefs.lock(service) || !guard.isKeyguardLocked() && guard.isDeviceSecure()) return;
        if (busy()) { yielded = true; return; }
        open(false);
    }

    void preview() {
        if (view == null && !guard.isKeyguardLocked()) open(true);
    }

    private void open(boolean preview) {
        this.preview = preview;
        leaving = false;
        LayoutParams p = PanelService.window(LayoutParams.FLAG_NOT_FOCUSABLE);
        p.width = LayoutParams.MATCH_PARENT;
        p.height = LayoutParams.MATCH_PARENT;
        p.setTitle("Volet lock");
        // The code must not end up in a screenshot or a recording.
        if (!preview && guard.isDeviceSecure()) p.flags |= LayoutParams.FLAG_SECURE;
        view = new LockView(service, controls, this, !guard.isDeviceSecure() || Prefs.lockDetails(service), preview);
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
        if (view == null) return;
        wm.removeViewImmediate(view);
        view = null;
        preview = leaving = false;
        service.unregisterReceiver(clock);
    }

    private void leave() {
        if (leaving) return;
        leaving = true;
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

    @Override public boolean wantsKeys() {
        if (preview) return true;
        if (loose()) { leave(); return false; }
        if (!Shell.ready()) { phoneLock(); return false; }
        // Asks the phone for its own keys, underneath; without a code it simply unlocks.
        Shell.run(service, (ok, out) -> { }, new String[]{"wm", "dismiss-keyguard"});
        if (!guard.isDeviceLocked()) { expect(2000, this::phoneLock); return false; }
        if ("PIN".equals(kind)) return true;
        phoneLock();
        return false;
    }

    @Override public void code(String digits) {
        if (preview) { Shell.MAIN.postDelayed(() -> { if (view != null && preview) leave(); }, 500); return; }
        int mine = ++attempt;
        Shell.unlock(service, digits, (ok, out) -> {
            if (mine != attempt || view == null) return;
            if (!ok) { phoneLock(); return; }
            expect(2000, () -> {
                if (++refusals >= MAX_REFUSALS) { phoneLock(); return; }
                view.refused(R.string.wrong_code);
                Shell.reopenKeys();
            });
        });
    }

    /** Runs {@code otherwise} if the phone is still locked by then. */
    private void expect(int ms, Runnable otherwise) {
        int mine = ++attempt;
        Shell.MAIN.postDelayed(() -> {
            if (mine != attempt || view == null || leaving) return;
            if (guard.isKeyguardLocked()) otherwise.run(); else leave();
        }, ms);
    }

    @Override public void phoneLock() {
        if (view == null) return;
        if (preview) { leave(); return; }
        yielded = true;
        attempt++;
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
