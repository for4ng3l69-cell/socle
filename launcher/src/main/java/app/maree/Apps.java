package app.maree;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Les applis installées. Tout ce qui est lent se fait hors de l'écran, qui ne s'arrête jamais. */
final class Apps {
    interface Watcher { void apps(); void icons(); }

    /** Remplacés d'un bloc, sur le fil principal. */
    static List<App> all = new ArrayList<>();
    static Map<String, App> by = new HashMap<>();
    static Watcher watcher;

    static final Handler main = new Handler(Looper.getMainLooper());
    static final ExecutorService work = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        });
        t.setDaemon(true);
        return t;
    });

    private static SharedPreferences names, uses;
    private static Set<String> hidden = new HashSet<>();
    private static volatile int run, look;
    private static boolean told;

    private Apps() { }

    static void open(Context c) {
        names = c.getSharedPreferences("names", Context.MODE_PRIVATE);
        uses = c.getSharedPreferences("uses", Context.MODE_PRIVATE);
        hidden = new HashSet<>(names.getStringSet("hidden", Collections.emptySet()));
    }

    /** Relit la liste, puis prépare les icônes manquantes. */
    static void load(Context context) {
        Context c = context.getApplicationContext();
        int mine = ++run;
        Map<String, App> old = by;
        work.execute(() -> {
            List<App> l = new ArrayList<>();
            LauncherApps la = c.getSystemService(LauncherApps.class);
            UserManager um = c.getSystemService(UserManager.class);
            for (UserHandle u : la.getProfiles()) {
                boolean me = u.equals(Process.myUserHandle());
                List<LauncherActivityInfo> found;
                try {
                    found = la.getActivityList(null, u);
                } catch (RuntimeException e) {
                    continue; // Profil verrouillé
                }
                for (LauncherActivityInfo i : found) {
                    App a = new App();
                    a.key = i.getComponentName().flattenToShortString() + (me ? "" : "#" + um.getSerialNumberForUser(u));
                    a.info = i;
                    a.mine = me;
                    String name = names.getString("n:" + a.key, null);
                    a.label = name != null ? name : String.valueOf(i.getLabel()).trim();
                    a.sort = plain(a.label);
                    App was = old.get(a.key);
                    if (was != null) {
                        a.color = was.color;
                        a.icon = was.icon;
                        a.splash = was.splash;
                    }
                    l.add(a);
                }
            }
            l.sort((x, y) -> x.sort.compareTo(y.sort));
            main.post(() -> {
                if (mine != run) return;
                put(l);
                if (watcher != null) watcher.apps();
                draw(c);
            });
        });
    }

    static void put(List<App> l) {
        Map<String, App> m = new HashMap<>();
        for (App a : l) m.put(a.key, a);
        by = m;
        all = l;
    }

    /** Redessine toutes les icônes, par exemple après un changement de forme. */
    static void restyle(Context c) { draw(c.getApplicationContext()); }

    private static void draw(Context c) {
        int mine = ++look;
        Icons.Style s = Icons.style(c);
        for (App a : all) work.execute(() -> {
            if (mine != look) return;
            Icons.make(c, a, s);
            main.post(() -> {
                // Un seul rafraîchissement pour toutes les icônes prêtes dans la même image.
                if (told) return;
                told = true;
                main.postDelayed(() -> {
                    told = false;
                    if (watcher != null) watcher.icons();
                }, 32);
            });
        });
        // Une fois les icônes prêtes : toutes les ouvertures connaîtront leur couleur d'avance.
        for (App a : all) work.execute(() -> { if (mine == look) splash(c, a); });
    }

    /** Couleur de démarrage de l'appli, gardée d'une fois sur l'autre tant qu'elle n'est pas mise à jour. */
    static int splash(Context c, App a) {
        if (a.splash != 0 || a.info == null) return a.splash;
        SharedPreferences p = c.getSharedPreferences("splash", Context.MODE_PRIVATE);
        long made;
        try {
            made = c.getPackageManager().getPackageInfo(a.pkg(), 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            made = 0;
        }
        String now = made + (Ui.dark(c) ? "n" : "j"), was = p.getString(a.key, "");
        if (was.startsWith(now + ":")) a.splash = Integer.parseInt(was.substring(now.length() + 1));
        else {
            a.splash = Icons.splash(c, a);
            p.edit().putString(a.key, now + ":" + a.splash).apply();
        }
        return a.splash;
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    static boolean hidden(App a) { return hidden.contains(a.key); }

    static void hide(App a, boolean yes) {
        if (yes) hidden.add(a.key);
        else hidden.remove(a.key);
        names.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
        Prefs.version++;
    }

    /** Nouveau nom, ou celui d'origine si c'est vide. */
    static void rename(App a, String name) {
        name = name.trim();
        if (name.isEmpty()) names.edit().remove("n:" + a.key).apply();
        else names.edit().putString("n:" + a.key, name).apply();
        a.label = name.isEmpty() && a.info != null ? String.valueOf(a.info.getLabel()) : name;
        a.sort = plain(a.label);
        List<App> l = new ArrayList<>(all);
        l.sort((x, y) -> x.sort.compareTo(y.sort));
        all = l;
    }

    /** Une ouverture compte 1 ; les anciennes s'oublient peu à peu. */
    static void used(App a) {
        SharedPreferences.Editor e = uses.edit();
        for (Map.Entry<String, ?> x : uses.getAll().entrySet())
            if (x.getValue() instanceof Float) e.putFloat(x.getKey(), (Float) x.getValue() * .97f);
        e.putFloat(a.key, uses.getFloat(a.key, 0) * .97f + 1).apply();
    }

    static List<App> often(int n) {
        List<App> l = new ArrayList<>();
        for (App a : all) if (!hidden(a) && uses.getFloat(a.key, 0) > 0) l.add(a);
        l.sort((x, y) -> Float.compare(uses.getFloat(y.key, 0), uses.getFloat(x.key, 0)));
        for (App a : all) if (l.size() < n && !hidden(a) && !l.contains(a)) l.add(a);
        return l.subList(0, Math.min(n, l.size()));
    }

    /** Applis visibles dont un mot commence par la recherche d'abord, puis celles qui la contiennent. */
    static List<App> find(String query) {
        String q = plain(query);
        List<App> first = new ArrayList<>(), then = new ArrayList<>();
        for (App a : all) {
            if (q.isEmpty() && hidden(a)) continue;
            // Une appli masquée ne se trouve qu'en tapant son nom entier.
            if (hidden(a) && !a.sort.equals(q)) continue;
            if (a.sort.startsWith(q) || a.sort.contains(" " + q)) first.add(a);
            else if (a.sort.contains(q)) then.add(a);
        }
        first.addAll(then);
        if (q.isEmpty() && Prefs.i("drawerSort") == 1) first.sort((x, y) -> Float.compare(uses.getFloat(y.key, 0), uses.getFloat(x.key, 0)));
        if (q.isEmpty() && Prefs.i("drawerSort") == 2) first.sort((x, y) -> Long.compare(born(y), born(x)));
        return first;
    }

    private static long born(App a) { return a.info == null ? 0 : a.info.getFirstInstallTime(); }
}
