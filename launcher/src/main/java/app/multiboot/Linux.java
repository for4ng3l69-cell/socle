package app.multiboot;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** La vraie distribution, dans Termux avec proot-distro. Le script envoyé est assets/linux.sh. */
final class Linux {
    static final String TERMUX = "com.termux", PERMISSION = "com.termux.permission.RUN_COMMAND", DONE = "app.multiboot.TERMUX_DONE";
    /** À coller une fois dans Termux : sans ce réglage, il refuse les commandes des autres applis. */
    static final String ALLOW = "mkdir -p ~/.termux && echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings";
    static final int REQUEST = 2;
    private static final int WAIT = 900;
    private final Home h;
    private long asked;
    private String error;
    private boolean silent;
    private final Runnable follow = this::openTermux;

    /** Termux répond ici s'il refuse la commande, ou quand la session se termine. */
    private final BroadcastReceiver answer = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Bundle b = i.getBundleExtra("result");
            if (b == null || b.getInt("err", Activity.RESULT_OK) == Activity.RESULT_OK) return;
            Log.w("Multiboot", "Termux a refusé : " + b.getString("errmsg"));
            h.root().removeCallbacks(follow);
            String m = String.valueOf(b.getString("errmsg"));
            error = h.getString(m.contains("allow-external-apps") ? R.string.l_refused : R.string.l_error);
            ready(false);
            h.linuxGuide();
        }
    };

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    Linux(Home h) {
        this.h = h;
        IntentFilter f = new IntentFilter(DONE);
        if (Build.VERSION.SDK_INT >= 33) h.registerReceiver(answer, f, Context.RECEIVER_NOT_EXPORTED);
        // Avant Android 13, exiger une permission à soi revient au même
        else h.registerReceiver(answer, f, h.getPackageName() + ".PRIVATE", null);
    }

    void end() { h.unregisterReceiver(answer); h.root().removeCallbacks(follow); }

    // Ce que chaque système devient en vrai

    /** Mint n'est publié que pour PC : on prend Ubuntu, sa base. */
    static Distro real(Distro d) { return d == Distro.MINT ? Distro.UBUNTU : d; }

    static String container(Distro d) { return d == Distro.ARCH ? "archlinux" : real(d).id; }

    static String image(Distro d, boolean arm) {
        switch (d) {
            case ARCH: return arm ? "menci/archlinuxarm:latest" : "archlinux:latest";
            case KALI: return "kalilinux/kali-rolling:latest";
            default: return real(d).id + ":latest";
        }
    }

    /** Taille du téléchargement pour ARM 64 bits, relevée sur Docker Hub en décembre 2026. */
    static int megabytes(Distro d) {
        switch (d) {
            case ARCH: return 200;
            case FEDORA: return 70;
            case DEBIAN: case KALI: return 50;
            default: return 40;
        }
    }

    /** Le paquet qui réunit les outils d'un système, ou rien. */
    static String tools(Distro d) { return d == Distro.KALI ? "kali-linux-headless" : ""; }

    static boolean arm() { return Build.SUPPORTED_ABIS.length == 0 || Build.SUPPORTED_ABIS[0].startsWith("arm"); }

    String note(Distro d) {
        return d == Distro.MINT ? h.getString(R.string.l_mint) : d == Distro.ARCH && arm() ? h.getString(R.string.l_arch)
                : d == Distro.KALI ? h.getString(R.string.l_kali) : "";
    }

    // État

    boolean installed() {
        try {
            return h.getPackageManager().getApplicationInfo(TERMUX, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    boolean allowed() { return h.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED; }

    /** Le Termux du Play Store ne déclare pas cette permission : Android n'a alors rien à demander. */
    boolean supported() {
        try {
            h.getPackageManager().getPermissionInfo(PERMISSION, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** La même chose à coller soi-même, quand l'autorisation ne peut pas être donnée. */
    static String manual(Distro d, boolean arm) {
        String n = container(d);
        String t = tools(d).isEmpty() ? "" : " && { proot-distro login " + n + " -- sh -c 'dpkg -s " + tools(d)
                + " >/dev/null 2>&1 || { dpkg --configure -a; apt update && DEBIAN_FRONTEND=noninteractive apt install -y " + tools(d) + "; }'; true; }";
        return "pkg install -y proot-distro && { proot-distro list -q | grep -qx " + n + " || proot-distro install --name " + n + " "
                + image(d, arm) + "; }" + t + " && proot-distro login " + n;
    }

    private boolean ready() { return h.getSharedPreferences("home", Context.MODE_PRIVATE).getBoolean("termux", false); }

    private void ready(boolean on) { h.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("termux", on).apply(); }

    void tap() {
        error = null;
        silent = false;
        if (installed() && allowed() && ready()) start(); else h.linuxGuide();
    }

    void start() {
        Distro d = h.distro;
        String script;
        try (InputStream in = h.getAssets().open("linux.sh")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            script = o.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        // Modifiable : c'est Termux qui y met sa réponse. Limité à notre paquet.
        PendingIntent back = PendingIntent.getBroadcast(h, 0, new Intent(DONE).setPackage(h.getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        Intent i = new Intent("com.termux.RUN_COMMAND").setClassName(TERMUX, "com.termux.app.RunCommandService")
                .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-c", script, "multiboot", container(d), image(d, arm()), real(d).id,
                        d == Distro.KALI ? "" : note(d), h.getString(R.string.l_first, real(d).label, megabytes(d)), h.getString(R.string.l_failed, real(d).label),
                        tools(d), tools(d).isEmpty() ? "" : h.getString(R.string.l_tools), h.getString(R.string.l_broken)})
                .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
                .putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", real(d).label)
                .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", back);
        try {
            if (h.startForegroundService(i) == null) throw new IllegalStateException("service absent");
        } catch (SecurityException | IllegalStateException e) {
            Log.w("Multiboot", "Termux injoignable", e);
            error = h.getString(R.string.l_error);
            h.linuxGuide();
            return;
        }
        error = null;
        ready(true);
        h.closeGuide();
        // Android empêche souvent Termux de s'afficher seul. On l'ouvre, sauf s'il vient de refuser.
        h.root().removeCallbacks(follow);
        h.root().postDelayed(follow, WAIT);
    }

    void openTermux() {
        Intent i = h.getPackageManager().getLaunchIntentForPackage(TERMUX);
        if (i != null) h.start(() -> h.startActivity(i));
    }

    private void ask() {
        asked = SystemClock.elapsedRealtime();
        h.requestPermissions(new String[]{PERMISSION}, REQUEST);
    }

    /** Un refus immédiat veut dire qu'Android n'a rien montré. */
    void answered() {
        silent = !allowed() && SystemClock.elapsedRealtime() - asked < 1500;
        h.linuxGuide();
    }

    private void settings() {
        h.start(() -> h.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + h.getPackageName()))));
    }

    private void copy(String command) {
        h.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Termux", command));
        Toast.makeText(h, R.string.l_copied, Toast.LENGTH_LONG).show();
        openTermux();
    }

    // Le guide : trois étapes, puis le démarrage

    View guide() {
        Distro d = h.distro;
        boolean one = installed(), two = one && allowed();
        LinearLayout l = Ui.column(h);
        int pad = Ui.dp(h, 20);
        l.setPadding(pad, pad, pad, pad);
        TextView title = Ui.text(h, h.getString(R.string.l_title, real(d).label), 21, Color.WHITE, d.font);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        l.addView(title);
        gap(l, Ui.text(h, h.getString(R.string.l_about), 15, 0xD9FFFFFF, d.font), 8);
        if (error != null) gap(l, Ui.text(h, error, 15, 0xFFFFA9A3, d.font), 12);
        step(l, 1, one, R.string.l_install, R.string.l_install_do, !one,
                v -> h.start(() -> h.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/")))));
        boolean can = supported();
        step(l, 2, two, R.string.l_permission, R.string.l_permission_do, one && !two && can, v -> ask());
        if (one && !two) {
            if (!can) gap(l, Ui.text(h, h.getString(R.string.l_play), 15, 0xFFFFD48A, d.font), 10);
            else if (silent) {
                gap(l, Ui.text(h, h.getString(R.string.l_silent), 15, 0xFFFFD48A, d.font), 10);
                gap(l, button(h.getString(R.string.l_app_settings), false, v -> settings()), 10);
            }
        }
        step(l, 3, false, R.string.l_allow, R.string.l_allow_do, two, v -> copy(ALLOW));
        if (two) {
            TextView code = Ui.text(h, ALLOW, 12, 0xFFD5D9E0, R.font.mono);
            code.setTextIsSelectable(true);
            code.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
            code.setBackground(Ui.box(0x40000000, Ui.dp(h, 6)));
            gap(l, code, 10);
            String n = note(d);
            if (!n.isEmpty()) gap(l, Ui.text(h, n, 14, 0xD9FFFFFF, d.font), 18);
            gap(l, button(h.getString(R.string.l_start, real(d).label), true, v -> start()), 18);
        }
        if (one && !two) {
            gap(l, Ui.text(h, h.getString(R.string.l_manual, real(d).label), 15, Color.WHITE, d.font), 22);
            gap(l, button(h.getString(R.string.l_allow_do), !can || silent, v -> copy(manual(d, arm()))), 10);
        }
        gap(l, button(h.getString(R.string.close), false, v -> h.closeGuide()), 10);
        ScrollView s = new ScrollView(h);
        GradientDrawable g = Ui.box(d.surface | 0xFF000000, Ui.dp(h, 14));
        g.setStroke(Math.max(1, Ui.dp(h, 1)), 0x33FFFFFF);
        s.setBackground(g);
        s.setClipToOutline(true);
        s.setClickable(true);
        s.addView(l);
        return s;
    }

    private void gap(LinearLayout l, View v, int top) {
        LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP, 0);
        p.topMargin = Ui.dp(h, top);
        l.addView(v, p);
    }

    private void step(LinearLayout l, int n, boolean done, int text, int action, boolean now, View.OnClickListener tap) {
        LinearLayout r = Ui.row(h);
        r.setGravity(Gravity.TOP);
        TextView mark = Ui.text(h, done ? "✓" : n + ".", 16, done ? 0xFF7ED88A : Color.WHITE, h.distro.font);
        r.addView(mark, Ui.dp(h, 28), Ui.WRAP);
        r.addView(Ui.text(h, h.getString(text), 16, done || !now ? 0xB3FFFFFF : Color.WHITE, h.distro.font), Ui.lp(0, Ui.WRAP, 1));
        gap(l, r, 18);
        if (now) gap(l, button(h.getString(action), n < 3, tap), 10);
    }

    private TextView button(String text, boolean strong, View.OnClickListener tap) {
        TextView t = Ui.text(h, text, 15, strong ? Color.BLACK : Color.WHITE, h.distro.font);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(h, 48));
        float r = Ui.dp(h, 8);
        t.setBackground(Ui.touch(Ui.box(strong ? 0xFFF2F2F2 : 0x1FFFFFFF, r), r));
        t.setOnClickListener(tap);
        return t;
    }
}
