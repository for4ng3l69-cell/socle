package app.socle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** ROM alternatives : versions officielles de LineageOS. */
final class Lineage {
    static String api = "https://download.lineageos.org/api/v2";

    static List<Release> builds(String codename) throws IOException {
        try {
            return parse(Http.get(api + "/devices/" + codename + "/builds"));
        } catch (Http.Status e) {
            if (e.code == 404) throw new Fus.NotFound();
            throw e;
        }
    }

    static List<Release> parse(String json) throws IOException {
        List<Release> out = new ArrayList<>();
        try {
            JSONArray builds = new JSONArray(json);
            for (int i = 0; i < builds.length(); i++) {
                JSONObject b = builds.getJSONObject(i);
                Release r = new Release();
                r.rom = Custom.LINEAGE;
                r.version = "LineageOS " + b.getString("version");
                r.date = b.optString("date");
                r.patch = b.optString("os_patch_level");
                JSONArray files = b.getJSONArray("files");
                for (int j = 0; j < files.length(); j++) {
                    JSONObject f = files.getJSONObject(j);
                    String name = f.getString("filename");
                    // La ROM, plus ce qu'il faut pour l'installer.
                    boolean rom = name.startsWith("lineage-") && name.endsWith(".zip");
                    if (!rom && (!name.endsWith(".img") || name.equals("super_empty.img"))) continue;
                    Job.Item it = new Job.Item();
                    it.name = rom ? name : "lineage-" + b.getString("version") + "-"
                            + r.date.replace("-", "") + "-" + name;
                    it.url = f.getString("url");
                    it.sum = "sha256:" + f.getString("sha256");
                    it.size = f.getLong("size");
                    if (!it.url.startsWith("https://")) continue;
                    if (rom) r.items.add(0, it); else r.items.add(it);
                }
                if (!r.items.isEmpty() && r.items.get(0).name.endsWith(".zip")) out.add(r);
            }
        } catch (JSONException e) {
            throw new IOException(T.t("Unreadable response"), e);
        }
        if (out.isEmpty()) throw new Fus.NotFound();
        Collections.sort(out, (a, b) -> b.date.compareTo(a.date));
        return out;
    }
}
