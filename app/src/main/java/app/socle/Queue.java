package app.socle;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Téléchargements qui attendent leur tour. Accès depuis le fil principal. */
final class Queue {
    static List<Job> all(Context c) {
        List<Job> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences("queue", 0).getString("jobs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                Job j = Job.fromJson(a.getString(i));
                if (j != null) out.add(j);
            }
        } catch (JSONException ignored) {
            // File abîmée : on repart d'une file vide.
        }
        return out;
    }

    static void add(Context c, Job j, boolean first) {
        List<Job> l = all(c);
        l.add(first ? 0 : l.size(), j);
        save(c, l);
    }

    static Job remove(Context c, int index) {
        List<Job> l = all(c);
        if (index < 0 || index >= l.size()) return null;
        Job j = l.remove(index);
        save(c, l);
        return j;
    }

    /** Le prochain à lancer : d'abord ceux qui n'attendent pas une heure précise. */
    static Job next(Context c) {
        List<Job> l = all(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).at <= System.currentTimeMillis()) return remove(c, i);
        int soon = 0;
        for (int i = 1; i < l.size(); i++) if (l.get(i).at < l.get(soon).at) soon = i;
        return remove(c, soon);
    }

    private static void save(Context c, List<Job> l) {
        JSONArray a = new JSONArray();
        for (Job j : l) a.put(j.toJson());
        c.getSharedPreferences("queue", 0).edit().putString("jobs", a.toString()).apply();
    }
}
