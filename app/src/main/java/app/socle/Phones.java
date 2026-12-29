package app.socle;

import android.content.Context;
import android.os.Build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Catalogue embarqué et détection du téléphone. */
final class Phones {
    static final String SAMSUNG = "S", PIXEL = "G", XIAOMI = "X";

    /** Référence → nom commercial. */
    final Map<String, String> models = new LinkedHashMap<>();
    /** Référence → marque et nom de code. */
    private final Map<String, String[]> about = new LinkedHashMap<>();
    /** Code CSC → nom. */
    final Map<String, String> regions;
    /** Référence → nom de code, version d'Android exigée, déverrouillage officiel possible (1/0). */
    private final Map<String, String> lineage;

    Phones(Context c) {
        for (Map.Entry<String, String> e : table(c, "models.tsv").entrySet()) {
            String[] v = e.getValue().split("\t", -1);
            models.put(e.getKey(), v[0]);
            about.put(e.getKey(), v);
        }
        String own = brandHere();
        // Un modèle inconnu du catalogue reste utilisable s'il s'identifie lui-même.
        if (own != null) {
            String m = thisModel();
            String code = own.equals(XIAOMI) && !xiaomiCode().isEmpty() ? Xiaomi.baseOf(xiaomiCode()) : Build.DEVICE;
            if (!models.containsKey(m)) models.put(m, own.equals(SAMSUNG) ? m : Build.MODEL);
            about.put(m, new String[]{models.get(m), own, own.equals(SAMSUNG) ? "" : code});
        }
        regions = table(c, "regions.tsv");
        lineage = table(c, "lineage.tsv");
    }

    private static Map<String, String> table(Context c, String file) {
        Map<String, String> m = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open(file), "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; ) {
                int t = l.indexOf('\t');
                if (t > 0) m.put(l.substring(0, t), l.substring(t + 1));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return m;
    }

    String name(String model) {
        String n = models.get(model);
        return n == null ? model : n;
    }

    String brand(String model) {
        String[] a = about.get(model);
        return a == null ? SAMSUNG : a[1];
    }

    String codename(String model) {
        String[] a = about.get(model);
        return a == null ? "" : a[2];
    }

    Map<String, String> regions(String brand) {
        return brand.equals(XIAOMI) ? Xiaomi.REGIONS : regions;
    }

    String region(String csc) {
        if (Xiaomi.REGIONS.containsKey(csc)) return Xiaomi.REGIONS.get(csc);
        String n = regions.get(csc);
        return n == null ? csc : n + " · " + csc;
    }

    String[] lineage(String model) {
        String l = lineage.get(model);
        return l == null ? null : l.split("\t", -1);
    }

    /** Marque du téléphone utilisé, ou null si elle n'est pas prise en charge. */
    static String brandHere() {
        String m = Build.MANUFACTURER.toLowerCase(Locale.ROOT);
        if (m.equals("samsung")) return SAMSUNG;
        if (m.equals("google") && Build.MODEL.startsWith("Pixel")) return PIXEL;
        return m.equals("xiaomi") || m.equals("redmi") || m.equals("poco") ? XIAOMI : null;
    }

    static String thisModel() {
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

    static String guessRegion(String brand) {
        if (XIAOMI.equals(brand)) {
            String eea = " AT BE BG CY CZ DE DK EE ES FI FR GB GR HR HU IE IS IT LI LT LU LV MT NL NO PL PT RO SE SI SK ";
            return eea.contains(" " + Locale.getDefault().getCountry() + " ") ? "_eea_global" : "_global";
        }
        return guessRegion();
    }

    private static String guessRegion() {
        switch (Locale.getDefault().getCountry()) {
            case "BE": return "XEB";
            case "CH": return "AUT";
            case "CA": return "XAC";
            case "LU": return "LUX";
            case "MA": return "MWD";
            case "DZ": return "TMC";
            case "TN": return "TUN";
            default: return "XEF";
        }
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
