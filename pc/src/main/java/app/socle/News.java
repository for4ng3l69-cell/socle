package app.socle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** Cherche une version plus récente de Socle pour Windows. */
final class News {
    static final String REPO = "https://github.com/for4ng3l69-cell/socle";
    static String api = "https://api.github.com/repos/for4ng3l69-cell/socle/releases/latest";

    private News() { }

    /** @return la version à proposer, ou null si celle-ci est à jour */
    static String check(String installed) throws IOException {
        try {
            JSONObject o = new JSONObject(Http.get(api));
            String v = o.getString("tag_name").replaceFirst("^[vV]", "");
            JSONArray a = o.getJSONArray("assets");
            // Une version publiée seulement pour Android ne concerne pas le PC.
            for (int i = 0; i < a.length(); i++) {
                if (a.getJSONObject(i).getString("name").endsWith(".exe") && Text.newer(v, installed)) return v;
            }
            return null;
        } catch (JSONException e) {
            throw new IOException(T.t("Unreadable response"), e);
        } catch (Http.Status e) {
            if (e.code == 404) return null;
            throw e;
        }
    }
}
