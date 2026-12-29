package app.socle;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;

/** Mises à jour de Socle, publiées dans les « Releases » du dépôt GitHub. */
final class Updater {
    static final String OWNER = "for4ng3l69-cell";
    static final String REPO = "https://github.com/" + OWNER + "/socle";
    static String api = "https://api.github.com/repos/" + OWNER + "/socle/releases/latest";

    static final class Update {
        String version = "", url = "", sum = "";
        long size;
    }

    static final int IDLE = 0, CHECKING = 1, CURRENT = 2, AVAILABLE = 3, LOADING = 4, FAILED = 5;

    /** Lus par l'interface, qui se rafraîchit toute seule. */
    static volatile int state = IDLE, percent;
    static volatile Update found;
    static volatile String error = "";
    static volatile long checkedAt;

    /** Cherche une nouvelle version, au plus une fois par heure sauf demande de l'utilisateur. */
    static void refresh(Context c, boolean asked) {
        boolean recent = checkedAt != 0 && System.nanoTime() - checkedAt < 3600_000_000_000L;
        if (state == CHECKING || state == LOADING || !asked && recent) return;
        final Context app = c.getApplicationContext();
        state = CHECKING;
        error = "";
        new Thread(() -> {
            try {
                found = check(installed(app));
                checkedAt = System.nanoTime();
                state = found == null ? CURRENT : AVAILABLE;
            } catch (IOException | RuntimeException e) {
                state = FAILED;
            }
        }, "update").start();
    }

    static void begin(Context c) {
        final Update u = found;
        if (u == null || state == LOADING) return;
        final Context app = c.getApplicationContext();
        percent = 0;
        error = "";
        state = LOADING;
        new Thread(() -> {
            try {
                install(app, u);
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? T.t("Couldn't update") : e.getMessage();
            }
            state = AVAILABLE;
        }, "update").start();
    }

    static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @return la version plus récente, ou null si celle installée est la dernière */
    static Update check(String installed) throws IOException {
        try {
            return parse(Http.get(api), installed);
        } catch (Http.Status e) {
            if (e.code == 404) return null; // Aucune version publiée.
            throw e;
        }
    }

    static Update parse(String json, String installed) throws IOException {
        try {
            JSONObject o = new JSONObject(json);
            Update u = new Update();
            u.version = o.getString("tag_name").replaceFirst("^[vV]", "");
            if (!newer(u.version, installed)) return null;
            JSONArray a = o.getJSONArray("assets");
            for (int i = 0; i < a.length(); i++) {
                JSONObject f = a.getJSONObject(i);
                String url = f.getString("browser_download_url");
                if (!f.getString("name").endsWith(".apk") || !url.startsWith(REPO + "/releases/download/")) continue;
                u.url = url;
                u.size = f.getLong("size");
                u.sum = f.isNull("digest") ? "" : f.optString("digest");
                return u;
            }
            return null; // Version publiée sans APK : rien à installer.
        } catch (JSONException e) {
            throw new IOException(T.t("Unreadable response"), e);
        }
    }

    /** Compare « 1.10 » et « 1.9 » nombre par nombre. */
    static boolean newer(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int n = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (m != n) return m > n;
        }
        return false;
    }

    /** Télécharge l'APK, le contrôle, puis le confie à l'installateur d'Android qui demande confirmation. */
    private static void install(Context c, Update u) throws IOException {
        File f = new File(c.getCacheDir(), "update.apk");
        try (RandomAccessFile r = new RandomAccessFile(f, "rw"); FileChannel ch = r.getChannel()) {
            ch.truncate(0);
            Engine.Progress p = new Engine.Progress() {
                @Override public void at(long o) { percent = (int) (o * 100 / Math.max(1, u.size)); }
                @Override public boolean stopped() { return false; }
            };
            Engine.run(at -> Http.range(u.url, at), ch, 0, u.size, null, p);
            if (u.sum.startsWith("sha256:") && !Verify.hash(ch, u.sum, p)) throw new IOException(T.t("The downloaded file is damaged"));
        }
        PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        if (i == null || !c.getPackageName().equals(i.packageName)) throw new IOException(T.t("This file isn't a Socle update"));

        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("socle", 0, f.length())) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                s.fsync(out);
            }
            // Android doit pouvoir y ajouter son résultat ; l'intention vise notre récepteur, non exporté.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class), flags).getIntentSender());
        } finally {
            f.delete();
        }
    }

    /** Suite donnée par l'installateur d'Android. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
                error = T.t("Android refused the installation. You can download the APK from the GitHub page.");
            }
        }
    }
}
