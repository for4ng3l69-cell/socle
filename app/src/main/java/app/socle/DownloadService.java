package app.socle;

import static app.socle.T.t;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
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

/** Un seul téléchargement à la fois, au premier plan pour qu'Android ne le coupe pas. Les suivants attendent dans {@link Queue}. */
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
    static volatile boolean plugged;

    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
            metered = !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        }
    };

    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { plugged = Intent.ACTION_POWER_CONNECTED.equals(i.getAction()); }
    };

    static Job current(Context c) {
        if (job == null) {
            job = Store.load(c);
            // Le processus a été tué en plein travail : rien ne tourne plus.
            if (job != null && (job.state == Job.RUNNING || job.state == Job.CHECKING)) job.state = Job.PAUSED;
        }
        return job;
    }

    /**
     * Lance ce téléchargement, le programme, ou le met à la suite si un autre est en cours.
     * @return vrai s'il attend son tour
     */
    static boolean submit(Context c, Job j) {
        Job now = current(c);
        if (now != null && now.state != Job.DONE) {
            // Un départ programmé pour plus tard ne bloque pas un téléchargement immédiat.
            if (now.state != Job.SCHEDULED || j.at > 0) {
                Queue.add(c, j, false);
                return true;
            }
            Queue.add(c, now, true);
            Night.disarm(c);
        }
        activate(c, j);
        return false;
    }

    /** Passe ce téléchargement devant tous les autres, tout de suite et sans condition d'heure. */
    static void prefer(Context c, Job j) {
        Job now = current(c);
        if (now != null && now != j && now.state != Job.DONE) {
            if (now.state != Job.SCHEDULED) pause(c);
            Queue.add(c, now, true);
        }
        Night.disarm(c);
        j.at = 0;
        j.night = false;
        start(c, j);
    }

    private static void activate(Context c, Job j) {
        if (j.at <= System.currentTimeMillis()) {
            start(c, j);
            return;
        }
        job = j;
        Night.arm(c, j);
        Store.save(c, j);
        Widget.refresh(c);
    }

    static void start(Context c, Job j) {
        job = j;
        j.state = Job.RUNNING;
        j.error = "";
        Store.save(c, j);
        c.startForegroundService(new Intent(c, DownloadService.class).setAction(START));
    }

    static void pause(Context c) {
        if (job == null || job.state == Job.DONE || job.state == Job.FAILED || job.state == Job.SCHEDULED) return;
        run++;
        job.state = Job.PAUSED;
        job.speed = 0;
        Store.save(c, job);
        c.stopService(new Intent(c, DownloadService.class));
        Widget.refresh(c);
    }

    static void cancel(Context c) {
        run++;
        Job j = job;
        job = null;
        Store.save(c, null);
        c.stopService(new Intent(c, DownloadService.class));
        if (j != null && j.state != Job.DONE) for (Job.Item i : j.items) Store.delete(c, i.uri);
        if (j != null && j.state == Job.SCHEDULED) Night.disarm(c);
        Job next = Queue.next(c);
        if (next != null) activate(c, next);
        Widget.refresh(c);
    }

    static boolean isMetered(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        return cm.getActiveNetwork() != null && cm.isActiveNetworkMetered();
    }

    private boolean noWifi(Job j) { return metered && !j.anyNetwork && Settings.wifiOnly(this); }

    /** L'utilisateur veut du Wi-Fi, ou une charge en cours, et ce n'est pas le cas. */
    private boolean held(Job j) { return j.night && !plugged || noWifi(j); }

    /** Ce que fait ce téléchargement, en quelques mots. */
    static String status(Job j) {
        switch (j.state) {
            case Job.DONE: return t("ROM ready");
            case Job.PAUSED: return t("Paused");
            case Job.FAILED: return t("Interrupted");
            case Job.CHECKING: return t("Verifying");
            case Job.SCHEDULED: return t("Starts at %s", Text.hour(j.at));
            default: return j.waiting ? j.night && !plugged ? t("Waiting for the charger") : t("Waiting for Wi-Fi") : Text.left(j);
        }
    }

    private void waitUntilAllowed(Job j, int token) throws IOException {
        if (!held(j)) return;
        try {
            // Rien à faire en attendant : on laisse le téléphone dormir.
            wake.release();
            while (held(j)) {
                if (token != run) throw new IOException("stop");
                j.waiting = true;
                j.speed = 0;
                Thread.sleep(200);
            }
        } catch (InterruptedException e) {
            throw new IOException(e);
        } finally {
            j.waiting = false;
            if (token == run) wake.acquire(12 * 3600_000L);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(LIVE, t("Download in progress"), NotificationManager.IMPORTANCE_LOW));
        m.createNotificationChannel(new NotificationChannel(END, t("Download finished"), NotificationManager.IMPORTANCE_DEFAULT));
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "socle:rom");
        wake.setReferenceCounted(false);
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "socle:rom");
        wifi.setReferenceCounted(false);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        metered = isMetered(this);
        cm.registerDefaultNetworkCallback(network);
        plugged = getSystemService(BatteryManager.class).isCharging();
        IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(power, f);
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
        run(j);
        return START_NOT_STICKY;
    }

    private void run(Job j) {
        wake.acquire(12 * 3600_000L);
        wifi.acquire();
        final int token = ++run;
        new Thread(() -> work(j, token), "rom").start();
        main.removeCallbacksAndMessages(null);
        main.post(new Runnable() {
            int ticks;

            @Override public void run() {
                if (token != DownloadService.run || job != j) return;
                getSystemService(NotificationManager.class).notify(NOTE, live(j));
                if (ticks++ % 4 == 0) Widget.refresh(DownloadService.this);
                main.postDelayed(this, 1500);
            }
        });
    }

    /** Android 15 limite ces services à 6 h par jour. */
    @Override public void onTimeout(int startId, int type) {
        Job j = job;
        pause(this);
        if (j == null || !j.night || j.state != Job.PAUSED) return;
        Night.arm(this, j); // La suite la nuit prochaine, à la même heure.
        Store.save(this, j);
    }

    @Override public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        unregisterReceiver(power);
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
                error = t("Samsung no longer offers this version");
            } catch (java.net.SocketException | java.net.UnknownHostException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) {
                error = t("Connection lost. Resume when you're back online.");
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? t("Unexpected error") : e.getMessage();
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
                Job next = err == null ? Queue.next(this) : null;
                NotificationManager m = getSystemService(NotificationManager.class);
                // Une notification par ROM terminée ; celle d'un échec disparaît à la reprise.
                m.notify(err == null ? j.items.get(0).uri : null, NOTE_END, ended(j));
                if (next != null && next.at <= System.currentTimeMillis()) {
                    job = next;
                    next.state = Job.RUNNING;
                    Store.save(this, next);
                    run(next);
                    return;
                }
                if (next != null) activate(this, next);
                Widget.refresh(this);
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
        if (!it.uri.isEmpty() && !Store.reachable(this, it.uri)) {
            throw new Engine.Fatal(t("The chosen folder isn't available. Plug the card back in, or choose another folder in Settings."));
        }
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
            long end = Engine.run(at -> { waitUntilAllowed(j, token); return src.open(at); }, out, j.done, it.size, key, new Engine.Progress() {
                long lastSave = System.nanoTime(), mark = lastSave, markAt = j.done;

                @Override public void at(long offset) throws IOException {
                    if (stopped()) return;
                    j.done = offset;
                    if (held(j) && offset < it.size) throw new IOException("hold");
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
            boolean ok = samsung ? Verify.zip(in, p) : it.sum.isEmpty() ? in.size() == it.size && (!it.name.endsWith(".zip") || Verify.zip(in, p)) : Verify.hash(in, it.sum, p);
            if (token != run) return false;
            if (!ok) {
                Store.delete(this, it.uri);
                it.uri = "";
                j.done = 0;
                throw new Engine.Fatal(t("The downloaded file was damaged and has been deleted. Start the download again."));
            }
        }
        it.verified = true;
        Store.pending(this, Uri.parse(it.uri), false);
        Store.save(this, j);
        if (j.index + 1 < j.items.size()) j.state = Job.RUNNING;
        return true;
    }

    // ---- Notifications ----

    /** @param extra « job » pour le téléchargement en cours, « library » pour la liste des ROM */
    private PendingIntent openApp(String extra) {
        return PendingIntent.getActivity(this, extra.length(), new Intent(this, MainActivity.class).putExtra(extra, true)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification live(Job j) {
        Notification.Builder b = new Notification.Builder(this, LIVE).setSmallIcon(R.drawable.ic_note)
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp("job"));
        if (j == null) return b.setContentTitle(getString(R.string.app_name)).build();
        boolean check = j.state == Job.CHECKING;
        PendingIntent pause = PendingIntent.getService(this, 1, new Intent(this, DownloadService.class).setAction(PAUSE),
                PendingIntent.FLAG_IMMUTABLE);
        return b.setContentTitle(j.device)
                .setContentText(check ? t("Verifying the file") : j.waiting ? status(j) : Text.percent(j.progress()) + " · " + Text.left(j))
                .setProgress(1000, (int) (j.progress() * 1000), check)
                .addAction(new Notification.Action.Builder(null, t("Pause"), pause).build()).build();
    }

    private Notification ended(Job j) {
        boolean ok = j.state == Job.DONE;
        return new Notification.Builder(this, END).setSmallIcon(R.drawable.ic_note).setContentIntent(openApp(ok ? "library" : "job"))
                .setAutoCancel(true).setContentTitle(ok ? t("ROM ready") + " · " + j.device : t("Download interrupted"))
                .setContentText(ok ? t("Saved to %s", Store.place(this, j.items.get(0).uri)) : j.error).build();
    }
}
