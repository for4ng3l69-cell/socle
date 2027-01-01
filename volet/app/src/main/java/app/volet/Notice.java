package app.volet;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One notification, reduced to what the panel shows. */
final class Notice {
    /** Conversations and lists show their latest lines. */
    private static final int LINES = 5;

    String key = "", stack = "", group = "", pkg = "", app = "", title = "", text = "";
    /** Never shown on the lock screen; the player's own, which the lock screen shows better; a call or an alarm. */
    boolean secret, media, urgent;
    boolean summary, clearable, autoCancel, indeterminate;
    int uid, progress, max;
    /** 0 when the app doesn't want its time shown. */
    long when;
    Drawable icon, picture;
    PendingIntent intent;
    Notification.Action[] actions = {};

    static Notice of(Context c, StatusBarNotification s) {
        Notification n = s.getNotification();
        Bundle x = n.extras;
        Notice a = new Notice();
        a.key = s.getKey();
        a.pkg = s.getPackageName();
        a.uid = s.getUid();
        a.stack = a.pkg + "|" + s.getUser().hashCode();
        a.group = s.getGroupKey();
        a.summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        a.clearable = s.isClearable();
        a.autoCancel = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;
        a.secret = n.visibility == Notification.VISIBILITY_SECRET;
        a.media = Notification.CATEGORY_TRANSPORT.equals(n.category) || x.containsKey(Notification.EXTRA_MEDIA_SESSION);
        a.urgent = n.fullScreenIntent != null && (Notification.CATEGORY_CALL.equals(n.category) || Notification.CATEGORY_ALARM.equals(n.category));
        a.when = x.getBoolean(Notification.EXTRA_SHOW_WHEN, true) ? n.when : 0;
        a.intent = n.contentIntent;
        if (n.actions != null) a.actions = n.actions;
        a.title = string(x.getCharSequence(Notification.EXTRA_TITLE));
        a.text = text(x);
        a.max = x.getInt(Notification.EXTRA_PROGRESS_MAX);
        a.progress = x.getInt(Notification.EXTRA_PROGRESS);
        a.indeterminate = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE);

        PackageManager pm = c.getPackageManager();
        // Android puts the app's description in the notification, which spares asking to see every app.
        ApplicationInfo info = x.getParcelable("android.appInfo");
        try {
            if (info == null) info = pm.getApplicationInfo(a.pkg, 0);
            a.app = pm.getApplicationLabel(info).toString();
            a.icon = pm.getApplicationIcon(info);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            if (a.app.isEmpty()) a.app = a.pkg;
        }
        if (a.icon == null) a.icon = load(c, n.getSmallIcon());
        a.picture = load(c, n.getLargeIcon());
        return a;
    }

    private static Drawable load(Context c, Icon icon) {
        try { return icon == null ? null : icon.loadDrawable(c); } catch (RuntimeException e) { return null; }
    }

    private static String string(CharSequence s) { return s == null ? "" : s.toString().trim(); }

    private static String text(Bundle x) {
        List<String> lines = new ArrayList<>();
        Parcelable[] messages = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (messages != null) for (Parcelable p : messages) {
            if (!(p instanceof Bundle)) continue;
            String body = string(((Bundle) p).getCharSequence("text")), from = string(((Bundle) p).getCharSequence("sender"));
            if (!body.isEmpty()) lines.add(from.isEmpty() || !x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) ? body : from + " : " + body);
        }
        CharSequence[] list = x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines.isEmpty() && list != null) for (CharSequence l : list) if (!string(l).isEmpty()) lines.add(string(l));
        if (!lines.isEmpty()) return String.join("\n", lines.subList(Math.max(0, lines.size() - LINES), lines.size()));
        String big = string(x.getCharSequence(Notification.EXTRA_BIG_TEXT));
        return big.isEmpty() ? string(x.getCharSequence(Notification.EXTRA_TEXT)) : big;
    }

    /** One pile per app, in the order given, without empty notices or summaries that repeat the others. */
    static List<List<Notice>> piles(List<Notice> all) {
        Set<String> filled = new HashSet<>();
        for (Notice n : all) if (!n.summary) filled.add(n.group);
        Map<String, List<Notice>> piles = new LinkedHashMap<>();
        for (Notice n : all) {
            if (n.summary && filled.contains(n.group) || n.title.isEmpty() && n.text.isEmpty()) continue;
            piles.computeIfAbsent(n.stack, k -> new ArrayList<>()).add(n);
        }
        return new ArrayList<>(piles.values());
    }
}
