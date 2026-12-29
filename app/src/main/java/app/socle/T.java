package app.socle;

import java.util.Locale;
import java.util.Map;

/** Textes de l'interface : écrits en anglais dans le code, traduits par une table quand une autre langue est choisie. */
final class T {
    /** Anglais → langue choisie, ou null en anglais. */
    static volatile Map<String, String> table;

    /** @param a valeurs qui remplacent les « %s » du texte */
    static String t(String english, Object... a) {
        Map<String, String> m = table;
        String s = m == null ? null : m.get(english);
        if (s == null) s = english;
        return a.length == 0 ? s : String.format(Locale.ROOT, s, a);
    }

    static Locale locale() { return table == null ? Locale.ROOT : Locale.FRENCH; }
}
