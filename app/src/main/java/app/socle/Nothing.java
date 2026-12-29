package app.socle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ROM complètes Nothing et CMF : liens officiels relevés par Nothing Archive, fichiers sur les serveurs de Google. */
final class Nothing {
    static String catalog = "https://raw.githubusercontent.com/spike0en/nothing_archive/main/website/docs/firmware.md";
    private static final Pattern BUILD = Pattern.compile("([A-Za-z]+)-([A-Z])(\\d+(?:\\.\\d+)?)-(\\d{2})(\\d{2})(\\d{2})-\\d+(?:-[A-Z]+)?");
    private static final Pattern FILE = Pattern.compile("https://android\\.googleapis\\.com/packages/ota-api/package/[0-9a-f]{40}\\.zip");

    static List<Release> find(String codename) throws IOException { return parse(Http.get(catalog), codename); }

    static List<Release> parse(String page, String codename) throws IOException {
        List<Release> out = new ArrayList<>();
        int at = page.indexOf("<details id=\"" + codename.toLowerCase(java.util.Locale.ROOT) + "\">");
        if (at < 0) throw new Fus.NotFound();
        int end = page.indexOf("</details>", at);
        for (String line : page.substring(at, end < 0 ? page.length() : end).split("\n")) {
            String[] c = line.split("\\|");
            // Colonnes : version, numéro, mises à jour partielles, ROM complète.
            if (c.length < 5) continue;
            Matcher b = BUILD.matcher(c[2]), f = FILE.matcher(c[4]);
            if (!b.find() || !f.find()) continue;
            Release r = new Release();
            r.version = b.group();
            r.os = "Nothing OS " + c[1].trim();
            r.beta = c[1].contains("OBT");
            r.date = "20" + b.group(4) + "-" + b.group(5) + "-" + b.group(6);
            Job.Item i = new Job.Item();
            i.url = f.group();
            i.name = r.version + ".zip";
            r.items.add(i);
            out.add(r);
        }
        if (out.isEmpty()) throw new Fus.NotFound();
        out.sort((x, y) -> y.date.compareTo(x.date));
        return out;
    }
}
