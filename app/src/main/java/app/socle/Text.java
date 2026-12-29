package app.socle;

import java.util.Locale;

final class Text {
    static String size(long b) {
        if (b >= 1_000_000_000L) return String.format(Locale.FRANCE, "%.1f Go", b / 1e9);
        return String.format(Locale.FRANCE, "%d Mo", Math.max(1, Math.round(b / 1e6)));
    }

    static String percent(float p) {
        return (int) Math.floor(p * 100) + " %";
    }

    static String left(Job j) {
        if (j.speed <= 0) return "Connexion au serveur";
        long s = (j.total() - j.received()) / j.speed;
        if (s < 60) return "moins d'une minute";
        long m = s / 60;
        return m < 60 ? m + " min restantes" : (m / 60) + " h " + String.format(Locale.FRANCE, "%02d", m % 60) + " restantes";
    }

    static String day(String iso) {
        return iso.length() == 10 ? iso.substring(8) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4) : iso;
    }
}
