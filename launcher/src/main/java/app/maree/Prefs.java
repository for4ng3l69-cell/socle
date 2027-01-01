package app.maree;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Tous les réglages. Gardés en mémoire : on les lit à chaque image dessinée. */
final class Prefs {
    /** Change à chaque réglage modifié : l'accueil sait qu'il doit se remettre en place. */
    static int version;

    private static SharedPreferences store;
    private static final Map<String, Integer> now = new HashMap<>();
    private static final Map<String, Integer> usual = new HashMap<>();
    private static final Map<String, int[]> limits = new HashMap<>();
    private static String pack = "";

    static {
        // Nom, valeur d'origine, plus petite et plus grande valeur permises.
        String[] all = {
            // Grille
            "cols 4 3 7", "rows 6 4 9", "dock 4 3 7", "labels 1 0 1", "labelSize 12 9 17", "labelColor 0 0 3", "allOnHome 0 0 1", "locked 0 0 1", "loop 0 0 1", "homePage 0 0 50",
            // Icônes
            "iconSize 100 70 135", "shape 0 0 6", "radius 58 0 100", "iconStyle 0 0 4", "badges 1 0 2",
            // Animations
            "open 11 0 11", "speed 100 50 200", "cover 0 0 2", "launch 0 0 1", "logo 0 0 1", "closing 1 0 1", "effect 0 0 7", "enter 1 0 3", "bounce 50 0 100", "haptic 1 0 1", "ripple 1 0 1", "blur 1 0 1", "glass 1 0 1",
            // Couleurs
            "accent 0", "dark 0 0 2", "dockStyle 1 0 4", "dockAlpha 22 5 100", "folderAlpha 28 5 100", "indicator 0 0 3",
            // Tiroir
            "drawerView 0 0 2", "drawerCols 4 3 7", "drawerAlpha 40 0 100", "drawerSort 0 0 2", "suggest 1 0 1", "keyboard 0 0 1", "letters 1 0 1",
            // Gestes
            "gUp 1 0 6", "gDown 2 0 6", "gTap 5 0 6", "gPinch 4 0 6", "gSpread 6 0 6",
            // Horloge
            "clock 5 0 6", "sea 0 0 17", "wallId 0", "offered 0 0 1", "side 1 0 2", "floating 1 0 1", "statusBar 1 0 1"};
        for (String s : all) {
            String[] p = s.split(" ");
            usual.put(p[0], Integer.parseInt(p[1]));
            if (p.length > 2) limits.put(p[0], new int[]{Integer.parseInt(p[2]), Integer.parseInt(p[3])});
        }
    }

    private Prefs() { }

    static void load(Context c) {
        Walls.res = c.getApplicationContext().getResources();
        store = c.getSharedPreferences("look", Context.MODE_PRIVATE);
        now.clear();
        now.putAll(usual);
        for (Map.Entry<String, ?> e : store.getAll().entrySet())
            if (e.getValue() instanceof Integer && usual.containsKey(e.getKey())) now.put(e.getKey(), within(e.getKey(), (Integer) e.getValue()));
        pack = store.getString("pack", "");
        version++;
    }

    /** Une sauvegarde modifiée à la main ne doit pas pouvoir casser l'accueil. */
    private static int within(String key, int v) {
        int[] l = limits.get(key);
        return l == null ? v : Math.max(l[0], Math.min(l[1], v));
    }

    static int i(String key) { return now.get(key); }

    static boolean on(String key) { return i(key) != 0; }

    static void set(String key, int v) {
        if (i(key) == v) return;
        now.put(key, v);
        store.edit().putInt(key, v).apply();
        version++;
    }

    static String pack() { return pack; }

    static void setPack(String name) {
        pack = name;
        store.edit().putString("pack", name).apply();
        version++;
    }

    static JSONObject save() throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Integer> e : now.entrySet()) o.put(e.getKey(), e.getValue());
        // Propres à ce téléphone.
        o.remove("wallId");
        o.remove("offered");
        return o.put("pack", pack);
    }

    static void restore(Context c, JSONObject o) {
        SharedPreferences.Editor e = store.edit().clear();
        for (Iterator<String> k = o.keys(); k.hasNext(); ) {
            String key = k.next();
            if (usual.containsKey(key)) e.putInt(key, o.optInt(key, usual.get(key)));
        }
        e.putString("pack", o.optString("pack")).commit();
        load(c);
    }

    static void reset(Context c) {
        store.edit().clear().commit();
        load(c);
    }
}
