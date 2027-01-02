package app.socle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reconnaît le téléphone branché d'après ce que son câble USB annonce. */
final class Plugged {
    private static final Map<String, String> VENDORS = Map.of("04E8", Catalog.SAMSUNG, "18D1", Catalog.PIXEL,
            "2717", Catalog.XIAOMI, "2A70", Catalog.ONEPLUS, "22B8", Catalog.MOTOROLA);
    private static final Pattern SM = Pattern.compile("\\b(SM-[A-Z]\\d{3}[A-Z0-9]{0,4})\\b");

    final String brand;
    /** Références possibles : une seule si le téléphone est reconnu, aucune si seule la marque l'est. */
    final List<String> models;
    final String name;

    private Plugged(String brand, List<String> models, String name) {
        this.brand = brand;
        this.models = models;
        this.name = name;
    }

    /** Ce qu'il faut taper dans la recherche pour retrouver ce téléphone. */
    String query() { return models.isEmpty() ? Catalog.maker(brand) : name; }

    /** @param devices lignes de {@link Win#usb}
     *  @return le téléphone le mieux reconnu, ou null */
    static Plugged find(Catalog c, String[] devices) {
        Plugged best = null;
        for (String d : devices) {
            String[] f = d.split("\t");
            String brand = VENDORS.get(f[0].toUpperCase(Locale.ROOT));
            if (brand == null) continue;
            Plugged p = one(c, brand, f);
            if (p == null) continue;
            if (best == null || best.models.isEmpty() || p.models.size() == 1) best = p;
            if (best.models.size() == 1) return best;
        }
        return best;
    }

    private static Plugged one(Catalog c, String brand, String[] f) {
        boolean phone = false;
        for (int i = 1; i < f.length; i++) {
            Matcher m = SM.matcher(f[i].toUpperCase(Locale.ROOT));
            if (brand.equals(Catalog.SAMSUNG) && m.find()) return new Plugged(brand, List.of(m.group(1)), c.name(m.group(1)));
            List<String> same = new ArrayList<>();
            for (String k : c.models.keySet()) {
                if (c.brand(k).equals(brand) && (c.name(k).equalsIgnoreCase(f[i].trim()) || k.equalsIgnoreCase(f[i].trim()))) same.add(k);
            }
            if (!same.isEmpty()) return new Plugged(brand, same, c.name(same.get(0)));
            // Ces marques vendent aussi des disques, des écrans et des écouteurs.
            phone |= f[i].matches("(?i).*(android|adb|mtp|galaxy|pixel|redmi|poco|xiaomi|oneplus|moto|mobile|phone).*");
        }
        return phone ? new Plugged(brand, List.of(), Catalog.maker(brand)) : null;
    }
}
