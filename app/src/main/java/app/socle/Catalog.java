package app.socle;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Catalogue embarqué des téléphones, commun à Android et au PC. */
class Catalog {
    static final String SAMSUNG = "S", PIXEL = "G", XIAOMI = "X", NOTHING = "N", ONEPLUS = "O", MOTOROLA = "M";

    /** Référence → nom commercial. */
    final Map<String, String> models = new LinkedHashMap<>();
    /** Référence → marque et nom de code. */
    final Map<String, String[]> about = new LinkedHashMap<>();
    /** Code CSC → nom. */
    final Map<String, String> regions;
    /** Référence → nom de code, version d'Android exigée, déverrouillage officiel possible (1/0). */
    private final Map<String, String> lineage;
    /** Référence → nom de code, dossier TWRP, méthode, page TWRP, touches du mode d'installation, touches du recovery. */
    private final Map<String, String> extras;

    interface Files { InputStream open(String name) throws IOException; }

    Catalog(Files files) {
        for (Map.Entry<String, String> e : table(files, "models.tsv").entrySet()) {
            String[] v = e.getValue().split("\t", -1);
            models.put(e.getKey(), v[0]);
            about.put(e.getKey(), v);
        }
        regions = table(files, "regions.tsv");
        lineage = table(files, "lineage.tsv");
        extras = table(files, "extras.tsv");
    }

    static Map<String, String> table(Files files, String file) {
        Map<String, String> m = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(files.open(file), "UTF-8"))) {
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

    /** Seuls Samsung et Xiaomi publient une ROM différente selon la région. */
    static boolean hasRegions(String brand) { return brand.equals(SAMSUNG) || brand.equals(XIAOMI); }

    /** Vrai s'il existe une source officielle fiable. OnePlus et Motorola n'en ont pas de publique. */
    static boolean hasOfficial(String brand) { return !brand.equals(ONEPLUS) && !brand.equals(MOTOROLA); }

    static String maker(String brand) {
        switch (brand) {
            case PIXEL: return "Google";
            case XIAOMI: return "Xiaomi";
            case NOTHING: return "Nothing";
            case ONEPLUS: return "OnePlus";
            case MOTOROLA: return "Motorola";
            default: return "Samsung";
        }
    }

    private String extra(String model, int i) {
        String l = extras.get(model);
        if (l == null) return "";
        String[] a = l.split("\t", -1);
        return i < a.length ? a[i] : "";
    }

    /** Nom de code utilisé par les ROM alternatives, ou vide s'il est inconnu. */
    String customCode(String model) {
        String[] l = lineage(model);
        if (l != null) return l[0];
        String c = extra(model, 0);
        return c.isEmpty() ? codename(model) : c;
    }

    /** Dossier de l'appareil chez TWRP, ou vide s'il n'est pas pris en charge. */
    String twrp(String model) { return extra(model, 1); }
    /** o : Odin, b : démarrage temporaire, f : fastboot, x : voir la page ; suivi de r si TWRP conseille Magisk d'abord. */
    String twrpHow(String model) { return extra(model, 2); }
    String twrpPage(String model) { return extra(model, 3).isEmpty() ? "" : "https://twrp.me/" + extra(model, 3) + ".html"; }
    String bootKeys(String model) { return extra(model, 4); }
    String recoveryKeys(String model) { return extra(model, 5); }

    String region(String csc) {
        if (Xiaomi.REGIONS.containsKey(csc)) return T.t(Xiaomi.REGIONS.get(csc));
        String n = regions.get(csc);
        return n == null ? csc : T.t(n) + " · " + csc;
    }

    String[] lineage(String model) {
        String l = lineage.get(model);
        return l == null ? null : l.split("\t", -1);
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

    /** maker : marque d'une référence, pour que « Samsung » trouve aussi les Galaxy. */
    static List<String> match(Map<String, String> source, String query, boolean models, boolean closed, java.util.function.Function<String, String> maker) {
        String[] words = plain(query).trim().split("\\s+");
        String whole = String.join(" ", words);
        List<String> out = new ArrayList<>(), named = new ArrayList<>(), byMaker = new ArrayList<>();
        for (Map.Entry<String, String> e : source.entrySet()) {
            String hay = plain(e.getValue() + " " + e.getKey()), brand = models ? plain(maker.apply(e.getKey())) : "";
            boolean found = true, made = models;
            for (String w : words) {
                found &= hay.contains(w);
                made &= hay.contains(w) || brand.startsWith(w);
            }
            if (hay.contains(whole)) out.add(e.getKey()); else if (found) named.add(e.getKey()); else if (made) byMaker.add(e.getKey());
        }
        // D'abord ce qui est tapé tel quel, puis tous les mots, puis la marque seule.
        out.addAll(named);
        out.addAll(byMaker);
        String code = query.trim().toUpperCase(Locale.ROOT).split("/", 2)[0];
        if (models && code.matches("[A-Z][0-9]{3}[A-Z0-9]{1,3}")) code = "SM-" + code;
        boolean valid = code.matches(models ? "[A-Z]{2,3}-[A-Z0-9]{4,8}" : "[A-Z0-9]{3}");
        if (valid && !closed && !source.containsKey(code)) out.add(0, code);
        return out;
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** Ligne sous le titre d'une version. */
    String detail(String model, Release r) {
        String brand = brand(model);
        if (r.rom.equals(Custom.TWRP)) return (r.items.get(0).name.endsWith(".tar") ? T.t("File for Odin") : T.t("Image file")) + (r.date.isEmpty() ? "" : " · " + Text.day(r.date));
        if (!r.rom.isEmpty()) return Text.day(r.date) + (r.size() > 0 ? " · " + Text.size(r.size()) : "") + (r.patch.isEmpty() ? "" : " · " + T.t("patched %s", Text.day(r.patch)));
        if (brand.equals(NOTHING)) return r.version + (r.beta ? " · " + T.t("beta") : "");
        if (brand.equals(PIXEL)) return r.version + (r.patch.isEmpty() ? "" : " · " + r.patch);
        if (brand.equals(XIAOMI)) {
            return r.version + (r.beta ? " · " + T.t("beta") : "") + " · " + (r.computer ? T.t("with a computer") : T.t("from the phone"));
        }
        int b = Release.binary(r.pda());
        return r.pda() + (b < 0 ? "" : " · " + T.t("binary %s", b));
    }

    String guideFor(String model, Release r) {
        if (r.rom.isEmpty()) return Guide.forOfficial(brand(model), r.computer);
        return r.rom.equals(Custom.TWRP) ? Guide.TWRP + twrpHow(model) : r.rom.equals(Custom.GRAPHENE) ? Guide.GRAPHENE : Guide.CUSTOM;
    }

    /** Page d'aide officielle du projet, pour ce modèle quand elle existe. */
    String linkFor(String model, Release r) {
        String code = customCode(model);
        switch (r.rom) {
            case Custom.LINEAGE: return "https://wiki.lineageos.org/devices/" + code + "/install/";
            case Custom.E: return "https://doc.e.foundation/devices/" + code;
            case Custom.GRAPHENE: return "https://grapheneos.org/install/web";
            case Custom.TWRP: return twrpPage(model);
            default: return r.link.startsWith("https://") ? r.link : "";
        }
    }
}
