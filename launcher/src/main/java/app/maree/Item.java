package app.maree;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Une chose posée sur l'accueil. page -1 : le dock. */
final class Item {
    static final int APP = 0, FOLDER = 1, WIDGET = 2, CLOCK = 3;

    /** Les cartes : une horloge dont key dit ce qu'elle montre. */
    static final String[] CARDS = {"battery", "dial", "date", "square", "day"};

    int type, page, x, y, w = 1, h = 1, widget;
    String key = "", title = "";
    final List<String> in = new ArrayList<>();

    static Item app(String key) {
        Item i = new Item();
        i.key = key;
        return i;
    }

    static Item of(int type, int w, int h) {
        Item i = new Item();
        i.type = type;
        i.w = w;
        i.h = h;
        return i;
    }

    static Item card(String what) {
        Item i = of(CLOCK, what.equals("date") || what.equals("day") ? 4 : 2, 2);
        i.key = what;
        return i;
    }

    boolean single() { return w == 1 && h == 1; }

    boolean hits(int p, int cx, int cy, int cw, int ch) { return page == p && x < cx + cw && cx < x + w && y < cy + ch && cy < y + h; }

    JSONObject save() throws JSONException {
        return new JSONObject().put("t", type).put("p", page).put("x", x).put("y", y).put("w", w).put("h", h)
                .put("id", widget).put("k", key).put("n", title).put("in", new JSONArray(in));
    }

    static Item load(JSONObject o) throws JSONException {
        Item i = of(o.getInt("t"), Math.max(1, o.getInt("w")), Math.max(1, o.getInt("h")));
        i.page = Math.max(-1, o.getInt("p"));
        i.x = o.getInt("x");
        i.y = o.getInt("y");
        i.widget = o.optInt("id");
        i.key = o.optString("k");
        i.title = o.optString("n");
        JSONArray a = o.optJSONArray("in");
        if (a != null) for (int n = 0; n < a.length(); n++) i.in.add(a.getString(n));
        return i;
    }
}
