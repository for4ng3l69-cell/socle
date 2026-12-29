package app.socle;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Téléphones gardés sous la main. Chaque entrée est « référence|région ». */
final class Saved {
    static List<String> all(Context c) {
        String s = c.getSharedPreferences("saved", 0).getString("phones", "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    static boolean has(Context c, String model) { return region(c, model) != null; }

    /** Région enregistrée avec ce téléphone, ou null s'il n'est pas dans la liste. */
    static String region(Context c, String model) {
        for (String s : all(c)) if (s.startsWith(model + "|")) return s.substring(model.length() + 1);
        return null;
    }

    static void set(Context c, String model, String region, boolean keep) {
        List<String> l = all(c);
        l.removeIf(s -> s.startsWith(model + "|"));
        if (keep) l.add(0, model + "|" + region);
        c.getSharedPreferences("saved", 0).edit().putString("phones", String.join("\n", l)).apply();
    }
}
