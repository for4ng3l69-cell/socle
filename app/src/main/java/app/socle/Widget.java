package app.socle;

import static app.socle.T.t;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/** Avancement du téléchargement sur l'écran d'accueil. */
public final class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName me = new ComponentName(c, Widget.class);
        if (m == null || m.getAppWidgetIds(me).length == 0) return;
        m.updateAppWidget(me, view(c));
    }

    static RemoteViews view(Context c) {
        Job j = DownloadService.current(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.name, j == null ? "Socle" : j.device);
        v.setTextViewText(R.id.line, j == null ? t("No download in progress") : DownloadService.status(j));
        boolean bar = j != null && j.state != Job.DONE && j.state != Job.SCHEDULED;
        v.setViewVisibility(R.id.bar, bar ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.percent, bar ? View.VISIBLE : View.GONE);
        if (bar) {
            v.setProgressBar(R.id.bar, 1000, (int) (j.progress() * 1000), false);
            v.setTextViewText(R.id.percent, Text.percent(j.progress()));
        }
        v.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).putExtra("job", j != null)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }
}
