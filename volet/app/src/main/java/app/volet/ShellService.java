package app.volet;

import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;

/** Runs in the process Shizuku starts with the shell's rights. Only Volet holds its binder. */
public class ShellService extends IShell.Stub {

    @Override public void destroy() { System.exit(0); }

    // Android drops the request by itself when this object's process dies.
    private final IBinder token = new Binder();

    @Override public boolean holdShade(boolean hold) {
        try {
            Object bar = system("statusbar", "com.android.internal.statusbar.IStatusBarService");
            // 0x10000 is StatusBarManager.DISABLE_EXPAND; the caller has to be the shell's own package.
            Class.forName("com.android.internal.statusbar.IStatusBarService")
                    .getMethod("disable", int.class, IBinder.class, String.class)
                    .invoke(bar, hold ? 0x10000 : 0, token, "com.android.shell");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /** One of the system's hidden interfaces, such as "window". */
    private static Object system(String name, String type) throws ReflectiveOperationException {
        Object binder = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
        return Class.forName(type + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static boolean locked() throws ReflectiveOperationException {
        Object window = system("window", "android.view.IWindowManager");
        return (boolean) Class.forName("android.view.IWindowManager").getMethod("isKeyguardLocked").invoke(window);
    }

    /**
     * The keys go straight to the system rather than through a command, whose text other processes
     * could read. Checked before each part, so that nothing is ever typed into an app.
     */
    @Override public boolean unlock(String digits) {
        try {
            Object input = system("input", "android.hardware.input.IInputManager");
            Method inject = Class.forName("android.hardware.input.IInputManager").getMethod("injectInputEvent", InputEvent.class, int.class);
            exec(new String[]{"wm", "dismiss-keyguard"});
            Thread.sleep(400);
            for (int i = 0; i < digits.length(); i++) {
                if (!locked()) return true;
                press(input, inject, KeyEvent.KEYCODE_0 + digits.charAt(i) - '0');
            }
            // Some phones check by themselves after the last digit.
            Thread.sleep(150);
            if (locked()) press(input, inject, KeyEvent.KEYCODE_ENTER);
            return true;
        } catch (ReflectiveOperationException | InterruptedException | RuntimeException e) {
            return false;
        }
    }

    @Override public void reopen() {
        try {
            if (!locked()) return;
            press(system("input", "android.hardware.input.IInputManager"), Class.forName("android.hardware.input.IInputManager")
                    .getMethod("injectInputEvent", InputEvent.class, int.class), KeyEvent.KEYCODE_BACK);
            // Long enough for the keys to be gone, or Android would think they are still there.
            Thread.sleep(700);
            exec(new String[]{"wm", "dismiss-keyguard"});
        } catch (ReflectiveOperationException | InterruptedException | RuntimeException ignored) { }
    }

    /** The finger's way over the phone's own pattern. Volet lets touches through while this lasts. */
    @Override public boolean draw(float[] dots) {
        try {
            if (dots.length < 2 || !locked()) return false;
            Object input = system("input", "android.hardware.input.IInputManager");
            Method inject = Class.forName("android.hardware.input.IInputManager").getMethod("injectInputEvent", InputEvent.class, int.class);
            long start = SystemClock.uptimeMillis();
            float x = dots[0], y = dots[1];
            touch(input, inject, start, MotionEvent.ACTION_DOWN, x, y);
            for (int i = 2; i < dots.length; i += 2) {
                for (int step = 1; step <= 4; step++) {
                    Thread.sleep(9);
                    touch(input, inject, start, MotionEvent.ACTION_MOVE, x + (dots[i] - x) * step / 4, y + (dots[i + 1] - y) * step / 4);
                }
                x = dots[i];
                y = dots[i + 1];
            }
            Thread.sleep(20);
            touch(input, inject, start, MotionEvent.ACTION_UP, x, y);
            return true;
        } catch (ReflectiveOperationException | InterruptedException | RuntimeException e) {
            return false;
        }
    }

    private static void touch(Object input, Method inject, long start, int action, float x, float y) throws ReflectiveOperationException {
        MotionEvent e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        inject.invoke(input, e, 2);
        e.recycle();
    }

    private static void press(Object input, Method inject, int key) throws ReflectiveOperationException {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            KeyEvent e = new KeyEvent(now, SystemClock.uptimeMillis(), action, key, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
            // 2 waits until the lock screen has taken the key: they arrive in order.
            inject.invoke(input, e, 2);
        }
    }

    @Override public String exec(String[] command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                byte[] buf = new byte[4096];
                // Reads to the end so the command never blocks, but keeps only what a binder call can carry.
                for (int n; (n = in.read(buf)) > 0; ) if (out.size() < 100_000) out.write(buf, 0, n);
            }
            return p.waitFor() + "\n" + out.toString("UTF-8");
        } catch (Exception e) {
            return "-1\n" + e.getMessage();
        }
    }
}
