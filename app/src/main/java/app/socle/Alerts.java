package app.socle;

import static app.socle.T.t;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

/** Une fois par jour, cherche une nouvelle ROM officielle pour ce téléphone et ceux enregistrés. */
public final class Alerts extends JobService {
    private static final int ID = 1;
    private static final String CHANNEL = "alerts";
    private volatile boolean stopped;

    static void set(Context c, boolean on) {
        Settings.alerts(c, on);
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (!on) {
            s.cancel(ID);
            return;
        }
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, Alerts.class)).setPeriodic(24 * 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    /** Retient le téléphone utilisé, avec la région choisie dans l'appli. */
    static void own(Context c, String model, String region) {
        c.getSharedPreferences("alerts", 0).edit().putString("own", model + "|" + region).apply();
    }

    @Override public boolean onStartJob(JobParameters p) {
        stopped = false;
        new Thread(() -> {
            boolean ok = check(this, () -> stopped);
            jobFinished(p, !ok);
        }, "alerts").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        stopped = true;
        return true;
    }

    /** @return faux si le réseau a manqué */
    static boolean check(Context c, java.util.function.BooleanSupplier stopped) {
        SharedPreferences seen = c.getSharedPreferences("alerts", 0);
        Set<String> watched = new LinkedHashSet<>();
        String own = seen.getString("own", "");
        if (!own.isEmpty()) watched.add(own);
        watched.addAll(Saved.all(c));
        Phones phones = new Phones(c);
        boolean ok = true;
        for (String w : watched) {
            if (stopped.getAsBoolean()) return false;
            String model = w.substring(0, w.indexOf('|')), region = w.substring(w.indexOf('|') + 1), brand = phones.brand(model);
            if (!Search.watchable(brand)) continue;
            try {
                Release r = Search.latest(brand, model, phones.codename(model), region);
                if (r == null) continue;
                String before = seen.getString("seen " + w, "");
                if (r.version.equals(before)) continue;
                seen.edit().putString("seen " + w, r.version).apply();
                // La première recherche sert de point de départ ; et inutile d'annoncer la version déjà installée.
                if (!before.isEmpty() && !r.pda().equals(Build.VERSION.INCREMENTAL)) announce(c, phones.name(model), w, r);
            } catch (Fus.NotFound ignored) {
                // Rien pour ce modèle.
            } catch (IOException e) {
                ok = false;
            }
        }
        return ok;
    }

    private static void announce(Context c, String name, String key, Release r) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, t("New ROM alerts"), NotificationManager.IMPORTANCE_DEFAULT));
        String what = (r.os + (r.os.isEmpty() || r.when().isEmpty() ? "" : " · ") + r.when()).trim();
        Intent open = new Intent(c, MainActivity.class).putExtra("phone", key)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        m.notify("rom", key.hashCode(), new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setAutoCancel(true)
                .setContentTitle(t("New ROM for %s", name)).setContentText(what.isEmpty() ? r.pda() : what)
                .setContentIntent(PendingIntent.getActivity(c, key.hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
    }
}
