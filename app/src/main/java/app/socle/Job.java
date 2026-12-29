package app.socle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Un téléchargement et son avancement, sérialisable pour survivre à la fermeture de l'appli. */
final class Job {
    static final int RUNNING = 0, PAUSED = 1, CHECKING = 2, DONE = 3, FAILED = 4, SCHEDULED = 5;

    static final class Item {
        String name = "", url = "", sum = "", uri = "";
        long size;
        boolean verified;
    }

    String device = "", model = "", region = "", version = "", label = "", help = "";
    /** Guide d'installation à afficher, et page d'aide du projet. */
    String guide = "", link = "";
    boolean official;
    List<Item> items = new ArrayList<>();
    int index;
    /** Octets de l'élément courant déjà sur le disque. */
    volatile long done;
    volatile int state = RUNNING;
    volatile String error = "";
    /** Accord donné pour les données mobiles, malgré le réglage. */
    volatile boolean anyNetwork;
    /** Heure de départ prévue, ou 0. */
    long at;
    /** N'avance que si le téléphone est en charge. */
    volatile boolean night;
    transient volatile boolean waiting;
    transient volatile long speed;
    transient volatile long checked;

    long total() {
        long t = 0;
        for (Item i : items) t += i.size;
        return t;
    }

    long received() {
        long t = done;
        for (int i = 0; i < index && i < items.size(); i++) t += items.get(i).size;
        return Math.min(t, total());
    }

    float progress() {
        long t = total();
        return state == DONE ? 1f : t == 0 ? 0f : (float) ((double) received() / t);
    }

    String toJson() {
        try {
            JSONArray a = new JSONArray();
            for (Item i : items) {
                a.put(new JSONObject().put("name", i.name).put("url", i.url).put("sum", i.sum)
                        .put("uri", i.uri).put("size", i.size).put("ok", i.verified));
            }
            return new JSONObject().put("device", device).put("model", model).put("region", region)
                    .put("version", version).put("label", label).put("help", help).put("guide", guide).put("link", link)
                    .put("at", at).put("night", night).put("any", anyNetwork).put("official", official)
                    .put("items", a).put("index", index).put("done", done).put("state", state)
                    .put("error", error).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static Job fromJson(String s) {
        try {
            JSONObject o = new JSONObject(s);
            Job j = new Job();
            j.device = o.getString("device");
            j.model = o.getString("model");
            j.region = o.getString("region");
            j.version = o.getString("version");
            j.label = o.getString("label");
            j.help = o.optString("help");
            j.guide = o.optString("guide");
            j.link = o.optString("link");
            j.at = o.optLong("at");
            j.night = o.optBoolean("night");
            j.anyNetwork = o.optBoolean("any");
            j.official = o.getBoolean("official");
            j.index = o.getInt("index");
            j.done = o.getLong("done");
            j.state = o.getInt("state");
            j.error = o.optString("error");
            JSONArray a = o.getJSONArray("items");
            for (int k = 0; k < a.length(); k++) {
                JSONObject i = a.getJSONObject(k);
                Item it = new Item();
                it.name = i.getString("name");
                it.url = i.getString("url");
                it.sum = i.has("sum") ? i.getString("sum") : i.optString("sha256").isEmpty() ? "" : "sha256:" + i.getString("sha256");
                it.uri = i.getString("uri");
                it.size = i.getLong("size");
                it.verified = i.getBoolean("ok");
                j.items.add(it);
            }
            return j;
        } catch (JSONException e) {
            return null;
        }
    }
}
