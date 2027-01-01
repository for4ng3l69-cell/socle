package app.volet;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/** Volet's side of Shizuku: runs commands one after the other, off the main thread. */
final class Shell {
    interface Done { void done(boolean ok, String output); }

    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor();
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile IShell remote;
    private static volatile CountDownLatch connected = new CountDownLatch(1);

    private static final ServiceConnection LINK = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder == null || !binder.pingBinder()) return;
            remote = IShell.Stub.asInterface(binder);
            connected.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            remote = null;
            held = false;
        }
    };

    /** Whether the phone's own panel is being kept shut; the shell process forgets it when it ends. */
    private static volatile boolean held;

    private Shell() {}

    static boolean running() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11(); } catch (RuntimeException e) { return false; }
    }

    static boolean ready() {
        try {
            return running() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Tries each command in turn until one succeeds. The answer comes back on the main thread. */
    static void run(Context c, Done done, String[]... commands) {
        Context app = c.getApplicationContext();
        QUEUE.execute(() -> {
            String output = "Shizuku";
            boolean ok = false;
            for (String[] command : commands) {
                String raw = call(app, command);
                output = body(raw);
                if (ok = code(raw) == 0) break;
            }
            boolean result = ok;
            String text = output;
            MAIN.post(() -> done.done(result, text));
        });
    }

    static void holdShade(Context c, boolean hold) {
        Context app = c.getApplicationContext();
        QUEUE.execute(() -> {
            try {
                IShell shell = remote;
                boolean alive = shell != null && shell.asBinder().pingBinder();
                if (hold ? alive && held : !alive) return;
                if (!alive) shell = connect(app);
                if (shell != null && shell.holdShade(hold)) held = hold;
            } catch (Exception e) {
                remote = null;
            }
        });
    }

    static void reopenKeys() {
        QUEUE.execute(() -> {
            try { if (remote != null) remote.reopen(); } catch (Exception e) { remote = null; }
        });
    }

    private interface Handed { boolean to(IShell shell) throws Exception; }

    /** Hands a code to the phone's own lock. {@code done} only says whether it was typed, not whether it was right. */
    static void unlock(Context c, String digits, Done done) { hand(c, s -> s.unlock(digits), done); }

    /** The same for a pattern, given as the places of its dots on the screen. */
    static void draw(Context c, float[] dots, Done done) { hand(c, s -> s.draw(dots), done); }

    private static void hand(Context c, Handed what, Done done) {
        Context app = c.getApplicationContext();
        QUEUE.execute(() -> {
            boolean ok = false;
            try {
                IShell shell = remote;
                if (shell == null || !shell.asBinder().pingBinder()) shell = connect(app);
                ok = shell != null && what.to(shell);
            } catch (Exception e) {
                remote = null;
            }
            boolean typed = ok;
            MAIN.post(() -> done.done(typed, ""));
        });
    }

    private static String call(Context app, String[] command) {
        try {
            IShell shell = remote;
            if (shell == null || !shell.asBinder().pingBinder()) shell = connect(app);
            return shell == null ? "-1\nShizuku" : shell.exec(command);
        } catch (Exception e) {
            remote = null;
            return "-1\n" + e.getMessage();
        }
    }

    private static IShell connect(Context app) throws InterruptedException {
        remote = null;
        held = false;
        if (!ready()) return null;
        connected = new CountDownLatch(1);
        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(new ComponentName(app, ShellService.class))
                .daemon(false).processNameSuffix("shell").tag("shell").version(4);
        MAIN.post(() -> {
            try { Shizuku.bindUserService(args, LINK); } catch (RuntimeException ignored) { }
        });
        connected.await(8, TimeUnit.SECONDS);
        return remote;
    }

    static int code(String raw) {
        int cut = raw.indexOf('\n');
        try { return Integer.parseInt(cut < 0 ? raw : raw.substring(0, cut)); } catch (NumberFormatException e) { return -1; }
    }

    static String body(String raw) {
        int cut = raw.indexOf('\n');
        return cut < 0 ? "" : raw.substring(cut + 1).trim();
    }
}
