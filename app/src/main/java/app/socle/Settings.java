package app.socle;

import android.content.Context;
import android.content.SharedPreferences;

/** Réglages de l'utilisateur. */
final class Settings {
    static final int SYSTEM = 0, LIGHT = 1, DARK = 2;
    static final int GREEN = 0, BLUE = 1, VIOLET = 2, DYNAMIC = 3;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("settings", 0); }

    /** Auto : à l'ouverture, cherche tout de suite la ROM de ce téléphone. */
    static boolean auto(Context c) { return p(c).getBoolean("auto", true); }
    static void auto(Context c, boolean v) { p(c).edit().putBoolean("auto", v).apply(); }

    static boolean wifiOnly(Context c) { return p(c).getBoolean("wifi", true); }
    static void wifiOnly(Context c, boolean v) { p(c).edit().putBoolean("wifi", v).apply(); }

    static int theme(Context c) { return p(c).getInt("theme", SYSTEM); }
    static void theme(Context c, int v) { p(c).edit().putInt("theme", v).apply(); }

    static int color(Context c) { return p(c).getInt("color", GREEN); }
    static void color(Context c, int v) { p(c).edit().putInt("color", v).apply(); }

    /** Alerte quand une nouvelle ROM sort. */
    static boolean alerts(Context c) { return p(c).getBoolean("alerts", false); }
    static void alerts(Context c, boolean v) { p(c).edit().putBoolean("alerts", v).apply(); }

    /** Dernier jour où l'animation du nouvel an a été montrée. */
    static String party(Context c) { return p(c).getString("party", ""); }
    static void party(Context c, String day) { p(c).edit().putString("party", day).apply(); }

    /** Dossier choisi par l'utilisateur, ou vide pour Download/Socle. */
    static String folder(Context c) { return p(c).getString("folder", ""); }
    static void folder(Context c, String v) { p(c).edit().putString("folder", v).apply(); }

    static boolean french(Context c) { return "fr".equals(p(c).getString("lang", "en")); }
    static void french(Context c, boolean v) {
        p(c).edit().putString("lang", v ? "fr" : "en").apply();
        loadLanguage(c);
    }

    static void loadLanguage(Context c) { T.table = french(c) ? Phones.table(c, "fr.tsv") : null; }
}
