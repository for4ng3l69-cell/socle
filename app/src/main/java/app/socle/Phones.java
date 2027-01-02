package app.socle;

import android.content.Context;
import android.os.Build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.Map;

/** Le catalogue, et la détection de ce téléphone. */
final class Phones extends Catalog {
    Phones(Context c) {
        super(c.getAssets()::open);
        String own = brandHere();
        // Un modèle inconnu du catalogue reste utilisable s'il s'identifie lui-même.
        if (own != null) {
            String m = thisModel();
            String code = own.equals(XIAOMI) && !xiaomiCode().isEmpty() ? Xiaomi.baseOf(xiaomiCode()) : Build.DEVICE;
            if (!models.containsKey(m)) models.put(m, own.equals(SAMSUNG) ? m : Build.MODEL);
            about.put(m, new String[]{models.get(m), own, own.equals(SAMSUNG) ? "" : code});
        }
    }

    static Map<String, String> table(Context c, String file) { return table(c.getAssets()::open, file); }

    /** Marque du téléphone utilisé, ou null si elle n'est pas prise en charge. */
    static String brandHere() {
        String m = Build.MANUFACTURER.toLowerCase(Locale.ROOT);
        if (m.equals("samsung")) return SAMSUNG;
        if (m.equals("google") && Build.MODEL.startsWith("Pixel")) return PIXEL;
        if (m.equals("nothing")) return NOTHING;
        if (m.equals("oneplus")) return ONEPLUS;
        if (m.equals("motorola")) return MOTOROLA;
        return m.equals("xiaomi") || m.equals("redmi") || m.equals("poco") ? XIAOMI : null;
    }

    static String thisModel() {
        // Motorola vend un même appareil sous plusieurs noms : son nom de code est plus sûr.
        if (MOTOROLA.equals(brandHere())) return Build.DEVICE;
        if (!SAMSUNG.equals(brandHere())) return Build.MODEL.trim();
        return Build.MODEL.toUpperCase(Locale.ROOT).split("/")[0].trim();
    }

    /** Nom de code complet d'un Xiaomi, région comprise : « garnet_eea_global ». */
    static String xiaomiCode() {
        String v = prop("ro.product.mod_device");
        return v.matches("[A-Za-z0-9_]+") ? v : "";
    }

    /** Région lue sur le téléphone, ou vide si elle n'est pas lisible. */
    static String thisRegion() {
        String brand = brandHere();
        if (XIAOMI.equals(brand)) return xiaomiCode().isEmpty() ? "" : Xiaomi.regionOf(xiaomiCode());
        if (!SAMSUNG.equals(brand)) return "";
        for (String k : new String[]{"ro.csc.sales_code", "ro.boot.sales_code", "ril.sales_code", "ro.csc.country_code"}) {
            String v = prop(k).toUpperCase(Locale.ROOT);
            if (v.matches("[A-Z0-9]{3}")) return v;
        }
        return "";
    }

    private static String prop(String key) {
        try {
            Process p = new ProcessBuilder("getprop", key).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l = r.readLine();
                return l == null ? "" : l.trim();
            }
        } catch (IOException e) {
            return "";
        }
    }
}
