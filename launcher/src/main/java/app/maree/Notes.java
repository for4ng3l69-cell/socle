package app.maree;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;

/** Compte les notifications de chaque appli pour les pastilles. Leur contenu n'est jamais lu. */
public final class Notes extends NotificationListenerService {
    static Map<String, Integer> count = new HashMap<>();

    @Override public void onListenerConnected() { recount(); }

    @Override public void onListenerDisconnected() {
        Apps.main.post(() -> show(new HashMap<>()));
    }

    @Override public void onNotificationPosted(StatusBarNotification n) { recount(); }

    @Override public void onNotificationRemoved(StatusBarNotification n) { recount(); }

    private void recount() {
        Map<String, Integer> m = new HashMap<>();
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification n : all)
                if (n.isClearable() && (n.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) == 0) m.merge(n.getPackageName(), 1, Integer::sum);
        } catch (RuntimeException e) {
            return; // Service coupé entre-temps
        }
        Apps.main.post(() -> show(m));
    }

    private static void show(Map<String, Integer> m) {
        if (m.equals(count)) return;
        count = m;
        if (Apps.watcher != null) Apps.watcher.icons();
    }
}
