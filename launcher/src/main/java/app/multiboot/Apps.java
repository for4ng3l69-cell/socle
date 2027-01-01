package app.multiboot;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.ImageView;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Les applis du téléphone : liste, recherche, favoris et icônes. À utiliser depuis le fil principal. */
final class Apps {
    static final int FAVORITES = 0, ALL = 1, NET = 2, MEDIA = 3, GAMES = 4, OFFICE = 5, SYSTEM = 6, OTHER = 7;
    static final int[] CATEGORIES = {R.string.c_fav, R.string.c_all, R.string.c_net, R.string.c_media,
            R.string.c_games, R.string.c_office, R.string.c_system, R.string.c_other};

    static final class App {
        String key, label, find;
        ComponentName name;
        UserHandle user;
        boolean system;
        int category = OTHER;
        LauncherActivityInfo info;
    }

    static List<App> all = new ArrayList<>();
    static boolean loaded;
    /** Prévenus quand la liste ou les favoris changent. */
    static final List<Runnable> listeners = new ArrayList<>();
    private static final Map<String, Drawable> icons = new ConcurrentHashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService lists = Executors.newSingleThreadExecutor(), pool = Executors.newFixedThreadPool(3);
    private static Context app;
    private static LauncherApps launcher;

    static void start(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        launcher = app.getSystemService(LauncherApps.class);
        launcher.registerCallback(new LauncherApps.Callback() {
            @Override public void onPackageRemoved(String p, UserHandle u) { changed(p); }
            @Override public void onPackageAdded(String p, UserHandle u) { changed(p); }
            @Override public void onPackageChanged(String p, UserHandle u) { changed(p); }
            @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { changed(p); }
            @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { changed(p); }
        }, main);
        reload();
    }

    private static void changed(String... packages) {
        for (String p : packages) icons.keySet().removeIf(k -> k.startsWith(p + "/"));
        reload();
    }

    static void reload() {
        lists.execute(() -> {
            List<App> l;
            try {
                l = read();
            } catch (RuntimeException e) {
                Log.w("Multiboot", "liste des applis illisible", e);
                return;
            }
            main.post(() -> { all = l; loaded = true; tell(); });
        });
    }

    static void tell() { for (Runnable r : new ArrayList<>(listeners)) r.run(); }

    private static List<App> read() {
        List<App> l = new ArrayList<>();
        UserManager users = app.getSystemService(UserManager.class);
        for (UserHandle u : launcher.getProfiles()) {
            for (LauncherActivityInfo i : launcher.getActivityList(null, u)) {
                if (i.getComponentName().getPackageName().equals(app.getPackageName())) continue;
                App a = new App();
                a.info = i;
                a.name = i.getComponentName();
                a.user = u;
                a.key = a.name.flattenToString() + "#" + users.getSerialNumberForUser(u);
                a.label = String.valueOf(i.getLabel());
                a.find = plain(a.label);
                ApplicationInfo g = i.getApplicationInfo();
                a.system = (g.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                a.category = category(g.category, a.system);
                l.add(a);
            }
        }
        Collator order = Collator.getInstance();
        l.sort((x, y) -> order.compare(x.label, y.label));
        return l;
    }

    static int category(int android, boolean system) {
        switch (android) {
            case ApplicationInfo.CATEGORY_GAME: return GAMES;
            case ApplicationInfo.CATEGORY_AUDIO: case ApplicationInfo.CATEGORY_VIDEO: case ApplicationInfo.CATEGORY_IMAGE: return MEDIA;
            case ApplicationInfo.CATEGORY_SOCIAL: case ApplicationInfo.CATEGORY_NEWS: return NET;
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: case ApplicationInfo.CATEGORY_MAPS: return OFFICE;
            default: return system ? SYSTEM : OTHER;
        }
    }

    /** Minuscules et sans accents, pour comparer. */
    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    /** Les noms qui commencent par le texte, puis ceux dont un mot commence ainsi, puis le reste. */
    static List<App> search(List<App> from, String text) {
        String q = plain(text);
        if (q.isEmpty()) return new ArrayList<>(from);
        List<App> first = new ArrayList<>(), word = new ArrayList<>(), inside = new ArrayList<>();
        for (App a : from) {
            int at = a.find.indexOf(q);
            if (at == 0) first.add(a);
            else if (a.find.contains(" " + q)) word.add(a);
            else if (at > 0) inside.add(a);
        }
        first.addAll(word);
        first.addAll(inside);
        return first;
    }

    static List<App> in(int category) {
        if (category == ALL) return new ArrayList<>(all);
        if (category == FAVORITES) return favorites();
        List<App> l = new ArrayList<>();
        for (App a : all) if (a.category == category) l.add(a);
        return l;
    }

    // Favoris

    private static SharedPreferences prefs() { return app.getSharedPreferences("home", Context.MODE_PRIVATE); }

    static List<App> favorites() {
        List<App> l = new ArrayList<>();
        if (!loaded) return l;
        String saved = prefs().getString("favorites", null);
        if (saved == null) return defaults();
        Map<String, App> by = new HashMap<>();
        for (App a : all) by.put(a.key, a);
        for (String k : saved.split("\n")) if (by.containsKey(k)) l.add(by.get(k));
        return l;
    }

    static boolean pinned(App a) { return favorites().contains(a); }

    static void pin(App a, boolean on) {
        // On garde aussi les favoris introuvables pour l'instant (carte mémoire retirée, profil en pause).
        String saved = prefs().getString("favorites", null);
        List<String> keys = new ArrayList<>();
        if (saved == null) for (App x : defaults()) keys.add(x.key);
        else if (!saved.isEmpty()) keys.addAll(Arrays.asList(saved.split("\n")));
        keys.remove(a.key);
        if (on) keys.add(a.key);
        prefs().edit().putString("favorites", String.join("\n", keys)).apply();
        tell();
    }

    /** Téléphone, messages, navigateur, appareil photo, réglages, selon ce que le téléphone utilise. */
    private static List<App> defaults() {
        List<App> l = new ArrayList<>();
        Intent[] wanted = {new Intent(Intent.ACTION_DIAL),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                new Intent(android.provider.Settings.ACTION_SETTINGS)};
        for (Intent i : wanted) {
            ResolveInfo r = app.getPackageManager().resolveActivity(i, 0);
            if (r == null || r.activityInfo == null) continue;
            for (App a : all) if (a.name.getPackageName().equals(r.activityInfo.packageName) && !l.contains(a)) { l.add(a); break; }
        }
        for (App a : all) if (l.size() < 4 && !l.contains(a)) l.add(a);
        return l;
    }

    static boolean open(App a) {
        try {
            launcher.startMainActivity(a.name, a.user, null, null);
            return true;
        } catch (RuntimeException e) {
            Log.w("Multiboot", "ouverture impossible : " + a.key, e);
            return false;
        }
    }

    static void icon(App a, ImageView v) {
        v.setTag(a.key);
        Drawable d = icons.get(a.key);
        v.setImageDrawable(d == null ? null : copy(d));
        if (d != null) return;
        pool.execute(() -> {
            Drawable n;
            try {
                n = a.info.getBadgedIcon(0);
            } catch (RuntimeException e) {
                n = app.getPackageManager().getDefaultActivityIcon();
            }
            if (n == null) n = app.getPackageManager().getDefaultActivityIcon();
            icons.put(a.key, n);
            Drawable ready = n;
            main.post(() -> { if (a.key.equals(v.getTag())) v.setImageDrawable(copy(ready)); });
        });
    }

    /** Une icône peut être affichée à deux tailles en même temps : chaque vue a sa copie. */
    private static Drawable copy(Drawable d) {
        return d.getConstantState() == null ? d : d.getConstantState().newDrawable(app.getResources());
    }
}
