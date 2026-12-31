package app.volet;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/** Turns the panel on and off through Shizuku. */
final class Setup {
    private Setup() {}

    static boolean enabled(Context c) {
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return !without(list, panel(c)).equals(clean(list));
    }

    static void enable(Context c, Shell.Done done) {
        String me = panel(c).flattenToString();
        // Read just before writing, so that other accessibility services stay on.
        read(c, done, list -> {
            String others = without(list, panel(c));
            // Removing first restarts the service if it was listed but had been stopped.
            write(c, others, (ok, out) -> {
                if (!ok) { done.done(false, out); return; }
                // Android has to notice the removal before it sees the service come back.
                Shell.MAIN.postDelayed(() ->
                    write(c, others.isEmpty() ? me : others + ":" + me, (ok2, out2) -> {
                    if (!ok2) { done.done(false, out2); return; }
                    // The panel works without these two, so their failure isn't an activation failure.
                    Shell.Done ignore = (a, b) -> { };
                    listen(c, ignore);
                    Shell.run(c, ignore, cmd("cmd", "appops", "set", c.getPackageName(), "WRITE_SETTINGS", "allow"));
                    Shell.run(c, done, cmd("settings", "put", "secure", "accessibility_enabled", "1"));
                }), 800);
            });
        });
    }

    /** Whether Volet may see the notifications and the music players. */
    static boolean listening(Context c) {
        return c.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(c, NoticeListener.class));
    }

    static void listen(Context c, Shell.Done done) {
        Shell.run(c, done, cmd("cmd", "notification", "allow_listener", listener(c)));
    }

    static void disable(Context c, Shell.Done done) {
        read(c, done, list -> {
            Shell.run(c, (a, b) -> { }, cmd("cmd", "notification", "disallow_listener", listener(c)));
            write(c, without(list, panel(c)), done);
        });
    }

    private interface Found { void found(String list); }

    private static void read(Context c, Shell.Done failed, Found found) {
        Shell.run(c, (ok, out) -> {
            if (ok) found.found(out); else failed.done(false, out);
        }, cmd("settings", "get", "secure", "enabled_accessibility_services"));
    }

    private static void write(Context c, String list, Shell.Done done) {
        Shell.run(c, done, list.isEmpty()
                ? cmd("settings", "delete", "secure", "enabled_accessibility_services")
                : cmd("settings", "put", "secure", "enabled_accessibility_services", list));
    }

    static ComponentName panel(Context c) { return new ComponentName(c, PanelService.class); }
    static String listener(Context c) { return new ComponentName(c, NoticeListener.class).flattenToString(); }
    static String[] cmd(String... parts) { return parts; }

    private static String clean(String list) { return without(list, null); }

    private static String without(String list, ComponentName me) {
        return me == null ? remove(list, "", "") : remove(list, me.flattenToString(), me.flattenToShortString());
    }

    /** Drops one service, in its long or short spelling, from Android's colon-separated list. */
    static String remove(String list, String name, String shortName) {
        if (list == null || list.equals("null")) return "";
        List<String> kept = new ArrayList<>();
        for (String s : list.trim().split(":"))
            if (!s.isEmpty() && !s.equals(name) && !s.equals(shortName)) kept.add(s);
        return String.join(":", kept);
    }
}
