package app.volet;

import android.os.Handler;
import android.os.HandlerThread;
import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Keeps the list of notifications the panel shows. Nothing is stored or sent anywhere. */
public class NoticeListener extends NotificationListenerService {
    private static NoticeListener instance;
    private static List<List<Notice>> piles = Collections.emptyList();

    private HandlerThread thread;
    private Handler worker;
    private volatile boolean pending;

    static boolean connected() { return instance != null; }
    static List<List<Notice>> piles() { return piles; }

    static void dismiss(List<Notice> gone) {
        List<String> keys = new ArrayList<>();
        for (Notice n : gone) if (n.clearable) keys.add(n.key);
        if (instance != null && !keys.isEmpty()) instance.cancelNotifications(keys.toArray(new String[0]));
    }

    static void dismissAll() { if (instance != null) instance.cancelAllNotifications(); }

    @Override public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("notices");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    @Override public void onDestroy() {
        thread.quitSafely();
        forget();
        super.onDestroy();
    }

    @Override public void onListenerConnected() { instance = this; reload(); PanelService.noticesConnected(); }
    @Override public void onListenerDisconnected() { forget(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { reload(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { reload(); }
    @Override public void onNotificationRankingUpdate(RankingMap map) { reload(); }

    private void forget() {
        if (instance != this) return;
        instance = null;
        piles = Collections.emptyList();
        PanelService.noticesConnected();
    }

    /** Off the main thread, and at most four times a second: a download updates its notification constantly. */
    private void reload() {
        if (pending) return;
        pending = true;
        worker.postDelayed(() -> {
            pending = false;
            List<List<Notice>> found = read();
            if (found != null) Shell.MAIN.post(() -> {
                if (instance != this) return;
                piles = found;
                PanelService.noticesChanged();
            });
        }, 250);
    }

    private List<List<Notice>> read() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return null;
            List<String> order = Arrays.asList(getCurrentRanking().getOrderedKeys());
            Arrays.sort(active, (a, b) -> Integer.compare(order.indexOf(a.getKey()), order.indexOf(b.getKey())));
            List<Notice> all = new ArrayList<>();
            Ranking rank = new Ranking();
            for (StatusBarNotification s : active) {
                Notice n = Notice.of(this, s);
                // What the owner chose in the phone's settings for this app.
                if (getCurrentRanking().getRanking(s.getKey(), rank) && rank.getLockscreenVisibilityOverride() == Notification.VISIBILITY_SECRET) n.secret = true;
                all.add(n);
            }
            return Notice.piles(all);
        } catch (RuntimeException e) {
            // The connection went away meanwhile; the next one reloads.
            return null;
        }
    }
}
