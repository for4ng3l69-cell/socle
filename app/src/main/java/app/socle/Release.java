package app.socle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Une version proposée, officielle ou alternative. */
final class Release {
    /** Samsung : PDA/CSC/modem/PDA. LineageOS : numéro de version. */
    String version = "";
    String os = "";
    /** AAAA-MM-JJ, ou vide. */
    String date = "";
    String patch = "";
    /** Nom de l'appareil visé, quand la source le précise. */
    String device = "";
    /** Projet d'une version alternative, vide pour une ROM officielle. */
    String rom = "";
    /** Page d'aide à l'installation, ou vide. */
    String link = "";
    boolean beta;
    /** Vrai s'il faut un ordinateur pour l'installer. */
    boolean computer;
    List<Job.Item> items = new ArrayList<>();

    private static final String[] MONTHS = {"January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"};

    String pda() {
        int i = version.indexOf('/');
        return i < 0 ? version : version.substring(0, i);
    }

    /** Révision du bootloader (« binaire »), ou -1. S918BXXU3BWK5 donne 3. */
    static int binary(String pda) {
        if (pda.length() < 9) return -1;
        return Character.digit(pda.charAt(pda.length() - 5), 36);
    }

    /** Clé triable : année, mois, compilation. */
    String buildOrder() {
        String p = pda();
        return p.length() < 9 ? "" : p.substring(p.length() - 3);
    }

    /** « novembre 2023 », depuis la date publiée ou à défaut les lettres du numéro de version. */
    String when() {
        if (date.length() >= 7) {
            int m = Integer.parseInt(date.substring(5, 7));
            return m < 1 || m > 12 ? "" : T.t(MONTHS[m - 1]) + " " + date.substring(0, 4);
        }
        String p = pda();
        if (p.length() < 9) return "";
        int y = p.charAt(p.length() - 3) - 'A', m = p.charAt(p.length() - 2) - 'A';
        if (y < 0 || y > 25 || m < 0 || m > 11) return "";
        return T.t(MONTHS[m]) + " " + (2001 + y + (y < 9 ? 26 : 0));
    }

    long size() {
        long s = 0;
        for (Job.Item i : items) s += i.size;
        return s;
    }

    /** Titre affiché : version d'Android et date, ou ce qu'on en sait. */
    String headline() {
        String w = when();
        if (!rom.isEmpty()) return version;
        if (!os.isEmpty()) return os + (w.isEmpty() ? "" : " · " + w);
        return w.isEmpty() ? pda() : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1);
    }
}
