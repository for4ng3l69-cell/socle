package app.maree;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** La disposition de l'accueil. Aucune vue ici : seulement qui est où. */
final class Board {
    static final int DOCK = -1;

    int cols, rows, dock;
    final List<Item> items = new ArrayList<>();

    Board(int cols, int rows, int dock) {
        this.cols = cols;
        this.rows = rows;
        this.dock = dock;
    }

    int cols(int page) { return page == DOCK ? dock : cols; }

    int rows(int page) { return page == DOCK ? 1 : rows; }

    int pages() {
        int n = 1;
        for (Item i : items) n = Math.max(n, i.page + 1);
        return n;
    }

    boolean fits(int page, int x, int y, int w, int h) { return x >= 0 && y >= 0 && x + w <= cols(page) && y + h <= rows(page); }

    Item at(int page, int x, int y, Item except) {
        for (Item i : items) if (i != except && i.hits(page, x, y, 1, 1)) return i;
        return null;
    }

    boolean free(int page, int x, int y, int w, int h, Item except) {
        if (!fits(page, x, y, w, h)) return false;
        for (Item i : items) if (i != except && i.hits(page, x, y, w, h)) return false;
        return true;
    }

    /** Case libre la plus proche sur cette page, ou null. */
    int[] near(int page, int x, int y, int w, int h, Item except) {
        int[] best = null;
        int far = Integer.MAX_VALUE;
        for (int cy = 0; cy < rows(page); cy++) for (int cx = 0; cx < cols(page); cx++) {
            int d = (cx - x) * (cx - x) + (cy - y) * (cy - y);
            if (d < far && free(page, cx, cy, w, h, except)) {
                far = d;
                best = new int[]{cx, cy};
            }
        }
        return best;
    }

    /** Pose l'élément ici ; ceux qui gênent se poussent sur la page. Faux, et rien ne bouge, s'il n'y a pas la place. */
    boolean drop(Item it, int page, int x, int y) {
        if (!fits(page, x, y, it.w, it.h) || page == DOCK && it.type > Item.FOLDER) return false;
        int[] was = {it.page, it.x, it.y};
        boolean added = !items.contains(it);
        if (added) items.add(it);
        List<Item> pushed = new ArrayList<>();
        for (Item o : items) if (o != it && o.hits(page, x, y, it.w, it.h)) pushed.add(o);
        List<int[]> old = new ArrayList<>();
        for (Item o : pushed) {
            old.add(new int[]{o.page, o.x, o.y});
            o.page = -2;
        }
        put(it, page, x, y);
        for (int n = 0; n < pushed.size(); n++) {
            Item o = pushed.get(n);
            int[] spot = near(page, old.get(n)[1], old.get(n)[2], o.w, o.h, null);
            // Dock plein : les deux échangent leurs places.
            if (spot == null && pushed.size() == 1 && !added && free(was[0], was[1], was[2], o.w, o.h, null)
                    && (was[0] != DOCK || o.type <= Item.FOLDER)) {
                put(o, was[0], was[1], was[2]);
                continue;
            }
            if (spot == null) {
                for (int b = 0; b < pushed.size(); b++) put(pushed.get(b), old.get(b)[0], old.get(b)[1], old.get(b)[2]);
                put(it, was[0], was[1], was[2]);
                if (added) items.remove(it);
                return false;
            }
            put(o, page, spot[0], spot[1]);
        }
        return true;
    }

    private static void put(Item i, int page, int x, int y) {
        i.page = page;
        i.x = x;
        i.y = y;
    }

    /** Ajoute à la première place libre à partir de cette page, quitte à en ouvrir une nouvelle. */
    void add(Item it, int from) {
        it.w = Math.min(it.w, cols);
        it.h = Math.min(it.h, rows);
        for (int p = Math.max(0, from); ; p++) for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++)
            if (free(p, x, y, it.w, it.h, it)) {
                put(it, p, x, y);
                if (!items.contains(it)) items.add(it);
                return;
            }
    }

    /** Range une appli ou un dossier dans un autre élément, qui devient un dossier. */
    void merge(Item what, Item into) {
        if (into.type == Item.APP) {
            into.type = Item.FOLDER;
            into.in.add(into.key);
            into.key = "";
        }
        List<String> keys = what.type == Item.FOLDER ? what.in : java.util.Collections.singletonList(what.key);
        for (String k : keys) if (!into.in.contains(k)) into.in.add(k);
        items.remove(what);
    }

    /** Sort une appli d'un dossier ; un dossier d'une seule appli redevient cette appli. */
    void take(Item folder, String key) {
        folder.in.remove(key);
        settle(folder);
    }

    private void settle(Item f) {
        if (f.type != Item.FOLDER) return;
        if (f.in.isEmpty()) items.remove(f);
        else if (f.in.size() == 1) {
            f.type = Item.APP;
            f.key = f.in.remove(0);
            f.title = "";
            f.w = f.h = 1;
        }
    }

    /** Change la taille sur place, ou un peu à côté s'il le faut. */
    boolean resize(Item it, int w, int h) {
        if (w < 1 || h < 1 || w > cols || h > rows || it.page == DOCK) return false;
        int ow = it.w, oh = it.h;
        it.w = w;
        it.h = h;
        int x = Math.min(it.x, cols - w), y = Math.min(it.y, rows - h);
        if (drop(it, it.page, x, y)) return true;
        int[] spot = near(it.page, x, y, w, h, it);
        if (spot != null) {
            put(it, it.page, spot[0], spot[1]);
            return true;
        }
        it.w = ow;
        it.h = oh;
        return false;
    }

    /** Nouvelle grille : ce qui dépasse retrouve une place ailleurs. */
    void fit(int cols, int rows, int dock) {
        if (this.cols == cols && this.rows == rows && this.dock == dock) return;
        this.cols = cols;
        this.rows = rows;
        this.dock = dock;
        List<Item> out = new ArrayList<>();
        for (Item i : items) {
            i.w = Math.min(i.w, cols);
            i.h = Math.min(i.h, rows);
            if (!fits(i.page, i.x, i.y, i.w, i.h)) out.add(i);
        }
        items.removeAll(out);
        for (Item i : out) {
            if (i.page == DOCK) i.page = 0;
            int[] s = near(i.page, i.x, i.y, i.w, i.h, null);
            if (s == null) add(i, i.page);
            else {
                put(i, i.page, s[0], s[1]);
                items.add(i);
            }
        }
    }

    /** Referme les pages vides. */
    void trim() {
        TreeSet<Integer> used = new TreeSet<>();
        for (Item i : items) if (i.page >= 0) used.add(i.page);
        List<Integer> order = new ArrayList<>(used);
        for (Item i : items) if (i.page >= 0) i.page = order.indexOf(i.page);
    }

    void remove(String key) {
        for (Item i : new ArrayList<>(items)) {
            if (i.type == Item.APP && i.key.equals(key)) items.remove(i);
            else if (i.in.remove(key)) settle(i);
        }
    }

    Set<String> keys() {
        Set<String> s = new HashSet<>();
        for (Item i : items) {
            s.addAll(i.in);
            if (i.type == Item.APP) s.add(i.key);
        }
        return s;
    }

    JSONObject save() throws JSONException {
        JSONArray a = new JSONArray();
        for (Item i : items) a.put(i.save());
        return new JSONObject().put("cols", cols).put("rows", rows).put("dock", dock).put("items", a);
    }

    static Board load(JSONObject o) throws JSONException {
        Board b = new Board(o.getInt("cols"), o.getInt("rows"), o.getInt("dock"));
        JSONArray a = o.getJSONArray("items");
        for (int n = 0; n < a.length(); n++) {
            Item i = Item.load(a.getJSONObject(n));
            // Un fichier abîmé ne doit jamais bloquer l'accueil.
            if (b.free(i.page, i.x, i.y, i.w, i.h, null)) b.items.add(i);
        }
        return b;
    }
}
