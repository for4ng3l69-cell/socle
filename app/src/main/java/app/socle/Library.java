package app.socle;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** ROM déjà téléchargées, pour les retrouver et libérer de la place. */
final class Library {
    static List<Job> all(Context c) {
        List<Job> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences("library", 0).getString("jobs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                Job j = Job.fromJson(a.getString(i));
                if (j != null && exists(c, j)) out.add(j);
            }
        } catch (JSONException ignored) {
            // Liste abîmée : on repart de zéro, les fichiers restent en place.
        }
        return out;
    }

    /** Empreinte connue pour un fichier téléchargé par Socle, ou vide. */
    static String sum(Context c, String name) {
        for (Job j : all(c)) for (Job.Item i : j.items) if (i.name.equals(name)) return i.sum;
        return "";
    }

    static void add(Context c, Job j) {
        List<Job> l = all(c);
        l.removeIf(o -> o.items.get(0).uri.equals(j.items.get(0).uri));
        l.add(0, j);
        save(c, l);
    }

    static void delete(Context c, Job j) {
        for (Job.Item i : j.items) Store.delete(c, i.uri);
        List<Job> l = all(c);
        l.removeIf(o -> o.items.get(0).uri.equals(j.items.get(0).uri));
        save(c, l);
    }

    private static void save(Context c, List<Job> l) {
        JSONArray a = new JSONArray();
        for (Job j : l) a.put(j.toJson());
        c.getSharedPreferences("library", 0).edit().putString("jobs", a.toString()).apply();
    }

    private static boolean exists(Context c, Job j) {
        // Sur une carte retirée, la ROM existe toujours : on la garde dans la liste.
        if (!Store.reachable(c, j.items.get(0).uri)) return true;
        try {
            Store.open(c, Uri.parse(j.items.get(0).uri)).close();
            return true;
        } catch (IOException | RuntimeException e) {
            return false; // Supprimée depuis le gestionnaire de fichiers.
        }
    }
}
