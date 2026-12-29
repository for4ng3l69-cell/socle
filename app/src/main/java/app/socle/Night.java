package app.socle;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Lance à l'heure choisie le téléchargement programmé. */
public final class Night extends BroadcastReceiver {
    static final String GO = "app.socle.GO";

    /** Prochaine fois qu'il sera cette heure-là. */
    static long next(int hour, int minute) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        ZonedDateTime at = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        return (at.isAfter(now) ? at : at.plusDays(1)).toInstant().toEpochMilli();
    }

    private static PendingIntent intent(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, Night.class).setAction(GO), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void arm(Context c, Job j) {
        ZonedDateTime at = java.time.Instant.ofEpochMilli(j.at).atZone(ZoneId.systemDefault());
        // Téléphone éteint à l'heure dite : ce sera la nuit suivante.
        while (at.toInstant().toEpochMilli() <= System.currentTimeMillis()) at = at.plusDays(1);
        j.at = at.toInstant().toEpochMilli();
        j.state = Job.SCHEDULED;
        AlarmManager m = c.getSystemService(AlarmManager.class);
        // Seule une alarme exacte a le droit de lancer un téléchargement quand l'appli est fermée.
        if (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, j.at, intent(c));
        else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, j.at, intent(c));
    }

    static void disarm(Context c) { c.getSystemService(AlarmManager.class).cancel(intent(c)); }

    @Override public void onReceive(Context c, Intent i) {
        Job j = DownloadService.current(c);
        if (j == null || j.state != Job.SCHEDULED) return;
        if (!GO.equals(i.getAction())) { // Redémarrage : Android a oublié l'alarme.
            arm(c, j);
            Store.save(c, j);
            return;
        }
        try {
            DownloadService.start(c, j);
        } catch (IllegalStateException refused) {
            arm(c, j);
            Store.save(c, j);
        }
    }
}
