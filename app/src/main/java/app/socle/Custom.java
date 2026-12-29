package app.socle;

import static app.socle.T.t;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ROM alternatives autres que LineageOS, et recovery TWRP. */
final class Custom {
    static final String LINEAGE = "LineageOS", CRDROID = "crDroid", E = "/e/OS", GRAPHENE = "GrapheneOS", TWRP = "TWRP";

    static String crdroid = "https://raw.githubusercontent.com/crdroidandroid/android_vendor_crDroidOTA/";
    static String e = "https://ota.ecloud.global/api/v1/";
    static String graphene = "https://releases.grapheneos.org/";
    static String twrp = "https://dl.twrp.me/";
    private static final String[] CRDROID_BRANCHES = {"17.0", "16.0", "15.0", "14.0"};

    static List<Release> find(String source, String code) throws IOException {
        if (!code.matches("[A-Za-z0-9_]+")) throw new Fus.NotFound();
        try {
            switch (source) {
                case LINEAGE: return Lineage.builds(code);
                case E: return eos(code);
                case GRAPHENE: return graphene(Http.get(graphene + code + "-stable"), code);
                case TWRP: return twrp(Http.get(twrp + code + "/"), code);
                default: return crdroid(code);
            }
        } catch (Http.Status s) {
            // 410 : GrapheneOS a retiré cet appareil.
            if (s.code == 404 || s.code == 410) throw new Fus.NotFound();
            throw s;
        }
    }

    /** Une branche par version d'Android : la plus récente qui connaît cet appareil. */
    private static List<Release> crdroid(String code) throws IOException {
        for (String b : CRDROID_BRANCHES) {
            try {
                return crdroidParse(Http.get(crdroid + b + "/" + code + ".json"));
            } catch (Http.Status s) {
                if (s.code != 404) throw s;
            } catch (Fus.NotFound ignored) {
                // Fiche vide : on essaie la branche précédente.
            }
        }
        throw new Fus.NotFound();
    }

    static List<Release> crdroidParse(String json) throws IOException {
        List<Release> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).getJSONArray("response");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String name = o.optString("filename"), url = o.optString("download"), sum = o.optString("sha256");
                if (!url.startsWith("https://") || !name.matches("[\\w.-]+\\.zip")) continue;
                Release r = new Release();
                r.rom = CRDROID;
                Matcher os = Pattern.compile("Android-(\\d+)").matcher(name);
                r.version = "crDroid " + o.getString("version") + (os.find() ? " · Android " + os.group(1) : "");
                r.date = day(o.getLong("timestamp"));
                r.patch = o.optString("os_patch_level");
                r.link = o.optString("forum");
                r.items.add(item(name, url, sum.length() == 64 ? "sha256:" + sum : "md5:" + o.getString("md5"), o.getLong("size")));
                out.add(r);
            }
        } catch (JSONException e) {
            throw new IOException(t("Unreadable response"), e);
        }
        if (out.isEmpty()) throw new Fus.NotFound();
        return out;
    }

    /** Un appareil est suivi par /e/OS lui-même ou par sa communauté. */
    private static List<Release> eos(String code) throws IOException {
        for (String channel : new String[]{"official", "community"}) {
            try {
                return ota(Http.get(e + code + "/" + channel + "/0"));
            } catch (Http.Status s) {
                if (s.code != 404) throw s;
            } catch (Fus.NotFound ignored) {
                // Liste vide : on essaie l'autre canal.
            }
        }
        throw new Fus.NotFound();
    }

    /** Réponse au format des mises à jour de LineageOS, repris par /e/OS. Leur champ « id » n'est pas l'empreinte du fichier. */
    static List<Release> ota(String json) throws IOException {
        List<Release> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).getJSONArray("response");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String name = o.getString("filename"), url = o.getString("url"), md5 = o.optString("md5sum");
                if (!url.startsWith("https://") || !name.matches("[\\w.-]+\\.zip")) continue;
                Release r = new Release();
                r.rom = E;
                Matcher os = Pattern.compile("-a(\\d+)-").matcher(name);
                r.version = "/e/OS " + o.getString("version") + (os.find() ? " · Android " + os.group(1) : "");
                r.date = day(o.getLong("datetime"));
                r.items.add(item(name, url, md5.matches("[0-9a-f]{32}") ? "md5:" + md5 : "", o.getLong("size")));
                out.add(r);
            }
        } catch (JSONException x) {
            throw new IOException(t("Unreadable response"), x);
        }
        if (out.isEmpty()) throw new Fus.NotFound();
        // Déjà classées par le serveur, de la plus récente à la plus ancienne.
        return new ArrayList<>(out.subList(0, Math.min(8, out.size())));
    }

    /** « 2026120400 1796400000 komodo stable » */
    static List<Release> graphene(String line, String code) throws IOException {
        String[] f = line.trim().split("\\s+");
        if (f.length < 2 || !f[0].matches("\\d{10}") || !f[1].matches("\\d+")) throw new IOException(t("Unreadable response"));
        Release r = new Release();
        r.rom = GRAPHENE;
        r.version = "GrapheneOS " + f[0];
        r.date = day(Long.parseLong(f[1]));
        String name = code + "-install-" + f[0] + ".zip";
        r.items.add(item(name, graphene + name, "", 0));
        List<Release> out = new ArrayList<>();
        out.add(r);
        return out;
    }

    /** Liste d'un dossier de dl.twrp.me. Le .tar est fait pour Odin, le .img pour fastboot. */
    static List<Release> twrp(String html, String code) throws IOException {
        List<Release> img = new ArrayList<>(), tar = new ArrayList<>();
        Matcher m = Pattern.compile("href=\"[^\"]*?(twrp-(\\d[\\w.]*)-(\\d+)-[\\w.-]+?\\.img(\\.tar)?)(?:\\.html)?\"[^>]*>(.*?)(?=href=|$)", Pattern.DOTALL).matcher(html);
        while (m.find()) {
            Release r = new Release();
            r.rom = TWRP;
            r.version = "TWRP " + m.group(2).replaceFirst("_.*", "") + (m.group(3).equals("0") ? "" : "-" + m.group(3));
            Matcher os = Pattern.compile("_(\\d+)$").matcher(m.group(2));
            r.patch = os.find() ? os.group(1) : "";
            Matcher d = Pattern.compile("20\\d\\d-\\d\\d-\\d\\d").matcher(m.group(5));
            r.date = d.find() ? d.group() : "";
            r.items.add(item(m.group(1), twrp + code + "/" + m.group(1), "", 0));
            List<Release> to = m.group(4) == null ? img : tar;
            boolean seen = false;
            for (Release o : to) seen |= o.items.get(0).name.equals(m.group(1));
            if (!seen) to.add(r);
        }
        img.addAll(0, tar);
        if (img.isEmpty()) throw new Fus.NotFound();
        return img;
    }

    /** Odin veut un .tar ; fastboot un .img. À défaut, on garde ce qui existe. */
    static List<Release> twrpFor(List<Release> all, boolean odin) {
        List<Release> out = new ArrayList<>();
        for (Release r : all) if (r.items.get(0).name.endsWith(".tar") == odin) out.add(r);
        if (out.isEmpty()) out = all;
        return out.subList(0, Math.min(12, out.size()));
    }

    private static Job.Item item(String name, String url, String sum, long size) {
        Job.Item i = new Job.Item();
        i.name = name;
        i.url = url;
        i.sum = sum;
        i.size = size;
        return i;
    }

    private static String day(long seconds) { return Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate().toString(); }
}
