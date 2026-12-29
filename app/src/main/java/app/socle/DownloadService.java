package app.socle;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;

/** Un seul téléchargement à la fois, au premier plan pour qu'Android ne le coupe pas. */
public final class DownloadService extends Service {
    private static final String START = "start", PAUSE = "pause", CANCEL = "cancel";
    private static final String LIVE = "live", END = "end";
    private static final int NOTE = 1, NOTE_END = 2;

    /** Téléchargement affiché par l'interface. Accès depuis le fil principal. */
    static Job job;
    /** Jeton du fil de travail : l'incrémenter l'arrête. */
    private static volatile int run;
    /** Vrai quand le téléphone est en données mobiles (ou sur un réseau facturé). */
    static volatile boolean metered;

    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
            metered = !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        }
    };

    static Job current(Context c) {
        if (job == null) {
            job = Store.load(c);
            // Le processus a été tué en plein travail : rien ne tourne plus.
            if (job != null && (job.state == Job.RUNNING || job.state == Job.CHECKING)) job.state = Job.PAUSED;
        }
        return job;
    }

    static void start(Context c, Job j) {
        job = j;
        j.state = Job.RUNNING;
        j.error = "";
        Store.save(c, j);
        c.startForegroundService(new Intent(c, DownloadService.class).setAction(START));
    }

    static void pause(Context c) {
        if (job == null || job.state == Job.DONE || job.state == Job.FAILED) return;
        run++;
        job.state = Job.PAUSED;
        job.speed = 0;
        Store.save(c, job);
        c.stopService(new Intent(c, DownloadService.class));
    }

    static void cancel(Context c) {
        run++;
        Job j = job;
        job = null;
        Store.save(c, null);
        c.stopService(new Intent(c, DownloadService.class));
        if (j != null && j.state != Job.DONE) for (Job.Item i : j.items) Store.delete(c, i.uri);
    }

    static boolean isMetered(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        return cm.getActiveNetwork() != null && cm.isActiveNetworkMetered();
    }

    /** L'utilisateur veut du Wi-Fi et il n'y en a pas. */
    private boolean held(Job j) { return metered && !j.anyNetwork && Settings.wifiOnly(this); }

    private void waitForWifi(Job j, int token) throws IOException {
        try {
            while (held(j)) {
                if (token != run) throw new IOException("Arrêt demandé");
                j.waiting = true;
                j.speed = 0;
                Thread.sleep(200);
            }
        } catch (InterruptedException e) {
            throw new IOException(e);
        } finally {
            j.waiting = false;
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(LIVE, getString(R.string.channel_live), NotificationManager.IMPORTANCE_LOW));
        m.createNotificationChannel(new NotificationChannel(END, getString(R.string.channel_end), NotificationManager.IMPORTANCE_DEFAULT));
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "socle:rom");
        wake.setReferenceCounted(false);
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "socle:rom");
        wifi.setReferenceCounted(false);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        metered = isMetered(this);
        cm.registerDefaultNetworkCallback(network);
    }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        String action = in == null ? "" : String.valueOf(in.getAction());
        if (PAUSE.equals(action)) { pause(this); return START_NOT_STICKY; }
        if (CANCEL.equals(action)) { cancel(this); return START_NOT_STICKY; }
        Job j = current(this);
        // Obligatoire après startForegroundService, même s'il n'y a plus rien à faire.
        Notification n = live(j);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(NOTE, n);
        if (j == null || j.state != Job.RUNNING) { stopSelf(); return START_NOT_STICKY; }
        getSystemService(NotificationManager.class).cancel(NOTE_END);
        wake.acquire(12 * 3600_000L);
        wifi.acquire();
        final int token = ++run;
        new Thread(() -> work(j, token), "rom").start();
        main.removeCallbacksAndMessages(null);
        main.post(new Runnable() {
            @Override public void run() {
                if (token != DownloadService.run || job != j) return;
                getSystemService(NotificationManager.class).notify(NOTE, live(j));
                main.postDelayed(this, 1500);
            }
        });
        return START_NOT_STICKY;
    }

    /** Android 15 limite ces services à 6 h par jour. */
    @Override public void onTimeout(int startId, int type) { pause(this); }

    @Override public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        if (wake.isHeld()) wake.release();
        if (wifi.isHeld()) wifi.release();
    }

    private void work(Job j, int token) {
        // Un fil précédent peut finir d'écrire son dernier bloc : on attend qu'il lâche le fichier.
        synchronized (DownloadService.class) {
            String error = null;
            try {
                for (; j.index < j.items.size(); j.index++, j.done = 0) {
                    if (token != run) return;
                    if (!one(j, j.items.get(j.index), token)) return;
                }
            } catch (Engine.Fatal e) {
                error = e.getMessage();
            } catch (Fus.NotFound e) {
                error = "Samsung ne propose plus cette version";
            } catch (java.net.SocketException | java.net.UnknownHostException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) {
                error = "Connexion perdue. Reprends quand le réseau est revenu.";
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? "Erreur inattendue" : e.getMessage();
            }
            final String err = error;
            main.post(() -> {
                if (token != run) return;
                run++;
                j.speed = 0;
                j.state = err == null ? Job.DONE : Job.FAILED;
                j.error = err == null ? "" : err;
                Store.save(this, j);
                if (err == null) Library.add(this, j);
                getSystemService(NotificationManager.class).notify(NOTE_END, ended(j));
                stopSelf();
            });
        }
    }

    /** @return faux si l'arrêt a été demandé */
    private boolean one(Job j, Job.Item it, int token) throws IOException {
        if (it.verified) return true;
        final Engine.Source src;
        byte[] key = null;
        final boolean samsung = it.url.isEmpty();
        if (samsung) {
            Fus fus = new Fus();
            Fus.Info info = fus.inform(j.model, j.region, j.version);
            if (!info.plainName().equals(it.name) || info.size != it.size) {
                // Samsung a remplacé le fichier : l'ancien début ne correspond plus.
                Store.delete(this, it.uri);
                it.uri = "";
                it.name = info.plainName();
                it.size = info.size;
            }
            fus.init(info);
            key = info.key;
            src = at -> fus.open(info, at);
        } else {
            src = at -> Http.range(it.url, at);
        }

        ParcelFileDescriptor fd = null;
        if (!it.uri.isEmpty()) {
            try {
                fd = Store.open(this, Uri.parse(it.uri));
                Store.pending(this, Uri.parse(it.uri), true);
            } catch (FileNotFoundException | RuntimeException e) {
                it.uri = "";
            }
        }
        if (fd == null) {
            Uri u = Store.create(this, it.name);
            it.uri = u.toString();
            j.done = 0;
            fd = Store.open(this, u);
            Store.save(this, j);
        }

        try (ParcelFileDescriptor f = fd;
             FileChannel out = new FileOutputStream(f.getFileDescriptor()).getChannel();
             FileChannel in = new FileInputStream(f.getFileDescriptor()).getChannel()) {
            long have = out.size();
            // La fin déchiffrée est plus courte que la source d'au plus 16 octets.
            if (have < j.done && !(j.done == it.size && it.size - have <= 16)) j.done = have;
            long end = Engine.run(at -> { waitForWifi(j, token); return src.open(at); }, out, j.done, it.size, key, new Engine.Progress() {
                long lastSave = System.nanoTime(), mark = lastSave, markAt = j.done;

                @Override public void at(long offset) throws IOException {
                    if (stopped()) return;
                    j.done = offset;
                    if (held(j) && offset < it.size) throw new IOException("Wi-Fi perdu");
                    long now = System.nanoTime();
                    if (now - mark > 1_000_000_000L) {
                        long v = (long) ((offset - markAt) * 1e9 / (now - mark));
                        j.speed = j.speed == 0 ? v : (j.speed * 7 + v * 3) / 10;
                        mark = now;
                        markAt = offset;
                    }
                    if (now - lastSave > 4_000_000_000L) {
                        out.force(false);
                        Store.save(DownloadService.this, j);
                        lastSave = System.nanoTime();
                    }
                }

                @Override public boolean stopped() { return token != run; }
            });
            if (end < 0 || token != run) return false;

            j.speed = 0;
            j.checked = 0;
            j.state = Job.CHECKING;
            Engine.Progress p = new Engine.Progress() {
                @Override public void at(long offset) { j.checked = offset; }
                @Override public boolean stopped() { return token != run; }
            };
            boolean ok = samsung ? Verify.zip(in, p) : it.sum.isEmpty() ? in.size() == it.size : Verify.hash(in, it.sum, p);
            if (token != run) return false;
            if (!ok) {
                Store.delete(this, it.uri);
                it.uri = "";
                j.done = 0;
                throw new Engine.Fatal("Le fichier reçu est abîmé, il a été supprimé. Relance le téléchargement.");
            }
        }
        it.verified = true;
        Store.pending(this, Uri.parse(it.uri), false);
        Store.save(this, j);
        if (j.index + 1 < j.items.size()) j.state = Job.RUNNING;
        return true;
    }

    // ---- Notifications ----

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("job", true)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification live(Job j) {
        Notification.Builder b = new Notification.Builder(this, LIVE).setSmallIcon(R.drawable.ic_note)
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp());
        if (j == null) return b.setContentTitle(getString(R.string.app_name)).build();
        boolean check = j.state == Job.CHECKING;
        PendingIntent pause = PendingIntent.getService(this, 1, new Intent(this, DownloadService.class).setAction(PAUSE),
                PendingIntent.FLAG_IMMUTABLE);
        return b.setContentTitle(j.device)
                .setContentText(check ? "Vérification du fichier" : j.waiting ? "En attente du Wi-Fi" : Text.percent(j.progress()) + " · " + Text.left(j))
                .setProgress(1000, (int) (j.progress() * 1000), check)
                .addAction(new Notification.Action.Builder(null, "Mettre en pause", pause).build()).build();
    }

    private Notification ended(Job j) {
        boolean ok = j.state == Job.DONE;
        return new Notification.Builder(this, END).setSmallIcon(R.drawable.ic_note).setContentIntent(openApp())
                .setAutoCancel(true).setContentTitle(ok ? "ROM prête · " + j.device : "Téléchargement interrompu")
                .setContentText(ok ? "Enregistrée dans Téléchargements/" + Store.FOLDER : j.error).build();
    }
}
