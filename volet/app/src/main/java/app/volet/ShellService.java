package app.volet;

import android.os.Binder;
import android.os.IBinder;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Runs in the process Shizuku starts with the shell's rights. Only Volet holds its binder. */
public class ShellService extends IShell.Stub {

    @Override public void destroy() { System.exit(0); }

    // Android drops the request by itself when this object's process dies.
    private final IBinder token = new Binder();

    @Override public boolean holdShade(boolean hold) {
        try {
            Object binder = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "statusbar");
            Object bar = Class.forName("com.android.internal.statusbar.IStatusBarService$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            // 0x10000 is StatusBarManager.DISABLE_EXPAND; the caller has to be the shell's own package.
            Class.forName("com.android.internal.statusbar.IStatusBarService")
                    .getMethod("disable", int.class, IBinder.class, String.class)
                    .invoke(bar, hold ? 0x10000 : 0, token, "com.android.shell");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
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
