package app.socle;

import java.util.Locale;

final class Text {
    static String size(long b) {
        if (b >= 1_000_000_000L) return String.format(Locale.ROOT, "%.1f GB", b / 1e9);
        return String.format(Locale.ROOT, "%d MB", Math.max(1, Math.round(b / 1e6)));
    }

    static String percent(float p) {
        return (int) Math.floor(p * 100) + "%";
    }

    static String left(Job j) {
        if (j.speed <= 0) return "Connecting to the server";
        long s = (j.total() - j.received()) / j.speed;
        if (s < 60) return "less than a minute left";
        long m = s / 60;
        return m < 60 ? m + " min left" : (m / 60) + " h " + String.format(Locale.ROOT, "%02d", m % 60) + " min left";
    }

    static String day(String iso) {
        if (!iso.matches("\\d{4}-(0[1-9]|1[0-2])-\\d{2}")) return iso;
        int m = Integer.parseInt(iso.substring(5, 7)) * 3;
        return Integer.parseInt(iso.substring(8)) + " " + "JanFebMarAprMayJunJulAugSepOctNovDec".substring(m - 3, m) + " " + iso.substring(0, 4);
    }
}
