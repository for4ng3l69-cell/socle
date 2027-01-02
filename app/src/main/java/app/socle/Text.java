package app.socle;

import static app.socle.T.t;

import java.util.Locale;

final class Text {
    static String size(long b) {
        if (b >= 1_000_000_000L) return String.format(T.locale(), "%.1f ", b / 1e9) + t("GB");
        return Math.max(1, Math.round(b / 1e6)) + " " + t("MB");
    }

    static String percent(float p) {
        return (int) Math.floor(p * 100) + "%";
    }

    static String left(Job j) {
        if (j.speed <= 0) return t("Connecting to the server");
        long s = (j.total() - j.received()) / j.speed;
        if (s < 60) return t("less than a minute left");
        long m = s / 60;
        return m < 60 ? t("%s min left", m) : t("%s h %s min left", m / 60, String.format(Locale.ROOT, "%02d", m % 60));
    }

    static String hour(long at) {
        java.time.ZonedDateTime z = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault());
        return String.format(Locale.ROOT, "%02d:%02d", z.getHour(), z.getMinute());
    }

    static String day(String iso) {
        if (!iso.matches("\\d{4}-(0[1-9]|1[0-2])-\\d{2}")) return iso;
        int m = Integer.parseInt(iso.substring(5, 7)) * 3;
        return Integer.parseInt(iso.substring(8)) + " " + t("JanFebMarAprMayJunJulAugSepOctNovDec".substring(m - 3, m)) + " " + iso.substring(0, 4);
    }

    /** Compare « 1.10 » et « 1.9 » nombre par nombre. */
    static boolean newer(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int n = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (m != n) return m > n;
        }
        return false;
    }
}
