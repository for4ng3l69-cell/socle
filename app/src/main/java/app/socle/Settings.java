package app.socle;

import android.content.Context;
import android.content.SharedPreferences;

/** Réglages de l'utilisateur. */
final class Settings {
    static final int SYSTEM = 0, LIGHT = 1, DARK = 2;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("settings", 0); }

    /** Auto : à l'ouverture, cherche tout de suite la ROM de ce téléphone. */
    static boolean auto(Context c) { return p(c).getBoolean("auto", true); }
    static void auto(Context c, boolean v) { p(c).edit().putBoolean("auto", v).apply(); }

    static boolean wifiOnly(Context c) { return p(c).getBoolean("wifi", true); }
    static void wifiOnly(Context c, boolean v) { p(c).edit().putBoolean("wifi", v).apply(); }

    static int theme(Context c) { return p(c).getInt("theme", SYSTEM); }
    static void theme(Context c, int v) { p(c).edit().putInt("theme", v).apply(); }
}
