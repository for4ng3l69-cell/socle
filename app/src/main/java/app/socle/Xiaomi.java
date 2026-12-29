package app.socle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** ROM officielles Xiaomi : catalogue de XiaomiFirmwareUpdater, fichiers sur les serveurs de Xiaomi. */
final class Xiaomi {
    static String catalog = "https://raw.githubusercontent.com/XiaomiFirmwareUpdater/miui-updates-tracker/master/data/latest.yml";

    /** Suffixe du nom de code → région. L'ordre compte : « _global » termine tous les autres. */
    static final Map<String, String> REGIONS = new LinkedHashMap<>();

    static {
        REGIONS.put("_eea_global", "Europe");
        REGIONS.put("_in_global", "India");
        REGIONS.put("_ru_global", "Russia");
        REGIONS.put("_id_global", "Indonesia");
        REGIONS.put("_tr_global", "Turkey");
        REGIONS.put("_tw_global", "Taiwan");
        REGIONS.put("_jp_global", "Japan");
        REGIONS.put("_kr_global", "South Korea");
        REGIONS.put("_sg_global", "Singapore");
        REGIONS.put("_global", "Global");
        REGIONS.put("_cn", "China");
    }

    /** « garnet_eea_global » → « _eea_global ». Sans suffixe, c'est la version chinoise. */
    static String regionOf(String code) {
        for (String s : REGIONS.keySet()) if (code.endsWith(s)) return s;
        return "_cn";
    }

    static String baseOf(String code) {
        String r = regionOf(code);
        return code.endsWith(r) ? code.substring(0, code.length() - r.length()) : code;
    }

    /** Toutes les ROM d'un appareil, par région. */
    static Map<String, List<Release>> find(String base) throws IOException {
        return parse(Http.get(catalog), base);
    }

    /** Le catalogue est une liste YAML plate : une clé par ligne, un tiret par entrée. */
    static Map<String, List<Release>> parse(String yaml, String base) throws IOException {
        Map<String, List<Release>> out = new LinkedHashMap<>();
        for (String r : REGIONS.keySet()) out.put(r, new ArrayList<>());
        Map<String, String> e = new LinkedHashMap<>();
        boolean any = false;
        for (String line : (yaml + "\n- ").split("\n")) {
            if (line.startsWith("- ")) {
                add(out, e, base);
                any |= e.containsKey("link");
                e.clear();
            }
            int c = line.indexOf(": ");
            if (c < 2) continue;
            String v = line.substring(c + 2).trim();
            if (v.length() > 1 && v.startsWith("'") && v.endsWith("'")) v = v.substring(1, v.length() - 1);
            e.put(line.substring(2, c).trim(), v);
        }
        if (!any) throw new IOException(T.t("Unreadable catalog"));
        for (String r : REGIONS.keySet()) {
            List<Release> l = out.get(r);
            if (l.isEmpty()) { out.remove(r); continue; }
            Collections.sort(l, (a, b) -> {
                if (a.beta != b.beta) return a.beta ? 1 : -1;
                if (a.computer != b.computer) return a.computer ? 1 : -1;
                return b.date.compareTo(a.date);
            });
        }
        if (out.isEmpty()) throw new Fus.NotFound();
        return out;
    }

    private static void add(Map<String, List<Release>> out, Map<String, String> e, String base) {
        String code = e.get("codename"), link = e.get("link");
        if (code == null || link == null || !baseOf(code).equals(base)) return;
        if (!link.startsWith("https://") || !link.split("/")[2].endsWith(".d.miui.com")) return;
        Release r = new Release();
        r.version = String.valueOf(e.get("version"));
        String os = e.containsKey("android") ? e.get("android") : "";
        r.os = os.isEmpty() ? "" : "Android " + (os.endsWith(".0") ? os.substring(0, os.length() - 2) : os);
        r.date = e.containsKey("date") ? e.get("date") : "";
        r.beta = !"Stable".equals(e.get("branch"));
        r.computer = !"Recovery".equals(e.get("method"));
        r.device = String.valueOf(e.get("name"));
        Job.Item i = new Job.Item();
        i.url = link;
        i.name = link.substring(link.lastIndexOf('/') + 1);
        String sum = e.get("md5");
        // À défaut de l'empreinte complète, le nom du fichier en contient le début.
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[_-]([0-9a-f]{10})(?=[_.])").matcher(i.name);
        i.sum = sum != null && sum.length() == 32 ? "md5:" + sum : m.find() ? "md5:" + m.group(1) : "";
        r.items.add(i);
        out.get(regionOf(code)).add(r);
    }
}
