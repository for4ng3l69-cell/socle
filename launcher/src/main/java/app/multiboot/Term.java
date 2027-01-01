package app.multiboot;

import android.app.ActivityManager;
import android.content.Context;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Le terminal : quelques commandes à lui, et le shell d'Android (/system/bin/sh) pour tout le reste. */
final class Term {
    /** Ce que le terminal demande au launcher. */
    interface Host {
        void launch(Apps.App a);
        void uninstall(Apps.App a);
        void store(String query);
        void grub();
        void exit();
        void linux();
    }

    static final int WHITE = 0xFFE6E6E6, DIM = 0xFF9AA3B0, RED = 0xFFFF6B68, LIMIT = 40000;
    final Context c;
    final Distro d;
    final Host host;
    final File home;
    final SpannableStringBuilder out = new SpannableStringBuilder();
    final List<String> history = new ArrayList<>();
    File dir;
    volatile Process running;
    /** Dernier fil de lecture, pour les tests. */
    Thread reader;
    Runnable changed = () -> {};
    private final Handler main = new Handler(Looper.getMainLooper());

    Term(Context c, Distro d, Host host) {
        this.c = c; this.d = d; this.host = host;
        home = c.getFilesDir();
        dir = home;
        fetch();
        print(c.getString(R.string.t_hint) + "\n", DIM);
    }

    void print(CharSequence s, int color) {
        int from = out.length();
        out.append(s);
        out.setSpan(new ForegroundColorSpan(color), from, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (out.length() > LIMIT) out.delete(0, out.length() - LIMIT * 3 / 4);
    }

    String path() {
        String p = dir.getPath(), h = home.getPath();
        return p.equals(h) ? "~" : p.startsWith(h + "/") ? "~" + p.substring(h.length()) : p;
    }

    SpannableStringBuilder prompt() {
        String[] parts = d.prompt(path());
        int[] colors = {d.promptUser, d.promptPath, d == Distro.KALI ? d.promptUser : WHITE};
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (int i = 0; i < 3; i++) {
            int from = b.length();
            b.append(parts[i]);
            b.setSpan(new ForegroundColorSpan(colors[i]), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    void run(String line) {
        if (running != null) return;
        out.append(prompt());
        print(line + "\n", WHITE);
        String l = line.trim();
        if (!l.isEmpty()) {
            history.remove(l);
            history.add(l);
            command(l);
        }
        changed.run();
    }

    private void command(String l) {
        if (l.startsWith("sudo ")) {
            l = l.substring(5).trim();
            if (!builtin(l)) { print(c.getString(R.string.t_no_root) + "\n", DIM); shell(l); }
        } else if (!builtin(l)) shell(l);
    }

    private boolean builtin(String l) {
        String[] w = l.split("\\s+", 2);
        String arg = w.length > 1 ? w[1].trim() : "";
        for (boolean in : new boolean[]{true, false}) {
            String verb = in ? d.install : d.remove;
            if (l.equals(verb) || l.startsWith(verb + " ")) {
                arg = l.substring(verb.length()).trim();
                if (arg.isEmpty()) print(c.getString(R.string.t_usage, verb + " APP") + "\n", WHITE);
                else if (in) host.store(arg);
                else with(arg, host::uninstall);
                return true;
            }
        }
        switch (w[0]) {
            case "help": print(c.getString(R.string.t_help, pad(d.install + " APP"), pad(d.remove + " APP"), Linux.real(d).label) + "\n", WHITE); return true;
            case "clear": out.clear(); return true;
            case "exit": host.exit(); return true;
            case "reboot": case "distro": host.grub(); return true;
            case "linux": host.linux(); return true;
            case "fastfetch": case "neofetch": fetch(); return true;
            case "open":
                if (arg.isEmpty()) print(c.getString(R.string.t_usage, "open APP") + "\n", WHITE);
                else with(arg, host::launch);
                return true;
            case "apps":
                StringBuilder b = new StringBuilder();
                for (Apps.App a : Apps.search(Apps.all, arg)) b.append(a.label).append('\n');
                if (b.length() == 0) print(c.getString(R.string.no_app) + "\n", WHITE); else print(b, WHITE);
                return true;
            case "cd":
                if (arg.matches(".*[;&|].*")) return false;
                File to = arg.isEmpty() || arg.equals("~") ? home : arg.startsWith("~/") ? new File(home, arg.substring(2))
                        : arg.startsWith("/") ? new File(arg) : new File(dir, arg);
                try { to = to.getCanonicalFile(); } catch (IOException e) { /* le test qui suit refusera */ }
                if (to.isDirectory() && to.canExecute()) dir = to;
                else print(c.getString(R.string.t_no_dir, arg) + "\n", RED);
                return true;
            default:
                String q = Apps.plain(l);
                for (Apps.App a : Apps.all) if (a.find.equals(q) || a.find.replace(' ', '-').equals(q)) { host.launch(a); return true; }
                return false;
        }
    }

    private static String pad(String s) { return String.format(Locale.ROOT, "%-15s", s); }

    private void with(String name, java.util.function.Consumer<Apps.App> then) {
        List<Apps.App> l = Apps.search(Apps.all, name);
        if (l.isEmpty()) print(c.getString(R.string.t_no_app, name) + "\n", RED);
        else then.accept(l.get(0));
    }

    /** Lance la commande et affiche sa sortie au fur et à mesure ; ^C l'arrête. */
    private void shell(String l) {
        Process p;
        try {
            ProcessBuilder b = new ProcessBuilder(new File("/system/bin/sh").exists() ? "/system/bin/sh" : "sh", "-c", l);
            b.directory(dir).redirectErrorStream(true);
            b.environment().put("HOME", home.getPath());
            b.environment().put("TMPDIR", c.getCacheDir().getPath());
            b.environment().put("TERM", "dumb");
            p = b.start();
            p.getOutputStream().close();
        } catch (IOException e) {
            print(e.getMessage() + "\n", RED);
            return;
        }
        running = p;
        String name = l.split("\\s+", 2)[0];
        Thread t = new Thread(() -> {
            boolean ended = true;
            try (Reader r = new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)) {
                char[] buf = new char[4096];
                for (int n; (n = r.read(buf)) > 0; ) {
                    String s = new String(buf, 0, n);
                    // On attend l'affichage : une commande bavarde (yes) ne remplit pas la mémoire.
                    java.util.concurrent.CountDownLatch shown = new java.util.concurrent.CountDownLatch(1);
                    main.post(() -> { if (running == p) { print(s, WHITE); changed.run(); } shown.countDown(); });
                    shown.await();
                    // Arrêté par ^C : fermer la sortie fait aussi tomber ce que sh avait lancé.
                    if (running != p) break;
                    // Laisse l'écran respirer pendant un flot continu
                    if (n == buf.length) Thread.sleep(16);
                }
            } catch (IOException | InterruptedException e) {
                ended = false;
            }
            int code = -1;
            try { if (ended) code = p.waitFor(); } catch (InterruptedException e) { /* code inconnu */ }
            int end = code;
            main.post(() -> {
                if (running != p) return;
                running = null;
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                if (end == 127) print(c.getString(R.string.t_missing, name) + "\n", RED);
                changed.run();
            });
        });
        reader = t;
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        Process p = running;
        if (p == null) return;
        running = null;
        p.destroyForcibly();
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
        print("^C " + c.getString(R.string.t_stopped) + "\n", DIM);
        changed.run();
    }

    /** Complète le dernier mot : nom d'appli après open, fichier sinon. */
    String complete(String line) {
        int at = line.lastIndexOf(' ') + 1;
        String word = line.substring(at);
        if (line.startsWith("open ")) {
            List<Apps.App> l = Apps.search(Apps.all, line.substring(5));
            return l.isEmpty() ? line : "open " + l.get(0).label;
        }
        if (at == 0) return line;
        int slash = word.lastIndexOf('/') + 1;
        String base = word.substring(0, slash), start = word.substring(slash);
        File in = base.startsWith("/") ? new File(base) : base.startsWith("~/") ? new File(home, base.substring(2)) : new File(dir, base);
        String[] names = in.list((f, n) -> n.startsWith(start) && (!start.isEmpty() || !n.startsWith(".")));
        if (names == null || names.length == 0) return line;
        Arrays.sort(names);
        String common = names[0];
        for (String n : names) while (!n.startsWith(common)) common = common.substring(0, common.length() - 1);
        String end = names.length == 1 ? new File(in, common).isDirectory() ? "/" : " " : "";
        return line.substring(0, at) + base + common + end;
    }

    static String uptime(long ms) {
        long m = ms / 60000;
        return (m >= 1440 ? m / 1440 + "d " : "") + (m >= 60 ? m / 60 % 24 + "h " : "") + m % 60 + "m";
    }

    private void fetch() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        int battery = c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        String model = Build.MODEL.toLowerCase(Locale.ROOT).startsWith(Build.MANUFACTURER.toLowerCase(Locale.ROOT)) ? Build.MODEL : Build.MANUFACTURER + " " + Build.MODEL;
        String kernel = String.valueOf(System.getProperty("os.version"));
        List<String[]> info = new ArrayList<>(Arrays.asList(new String[][]{
                {"Style", d.label}, {"OS", "Android " + Build.VERSION.RELEASE}, {"Host", model},
                {"Kernel", kernel.split("-")[0]}, {"Uptime", uptime(SystemClock.elapsedRealtime())}, {d.layout == Distro.Layout.TILING ? "WM" : "DE", d.desktop},
                {"Memory", String.format(Locale.ROOT, "%.1f / %.1f GB", (m.totalMem - m.availMem) / 1e9, m.totalMem / 1e9)}}));
        if (battery > 0 && battery <= 100) info.add(new String[]{"Battery", battery + "%"});
        String[] art = Art.of(d);
        int wide = 0;
        for (String s : art) wide = Math.max(wide, s.length());
        for (int i = 0; i < Math.max(art.length, info.size()); i++) {
            print(String.format(Locale.ROOT, "%-" + (wide + 2) + "s", i < art.length ? art[i] : ""), d.accent);
            if (i < info.size()) {
                print(info.get(i)[0] + " ", d.accent);
                print(info.get(i)[1], WHITE);
            }
            out.append('\n');
        }
        out.append('\n');
    }
}
