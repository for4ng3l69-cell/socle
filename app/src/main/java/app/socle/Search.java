package app.socle;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Recherches réseau, communes à l'interface et aux alertes. */
final class Search {
    /** Remplaçable pour les tests : tout ce qui touche au réseau passe par là. */
    interface Finder {
        List<Release> samsung(String model, String region) throws IOException;
        Map<String, List<Release>> xiaomi(String codename) throws IOException;
        List<Release> nothing(String codename) throws IOException;
        /** @param source une des constantes de {@link Custom} */
        List<Release> custom(String source, String code) throws IOException;
        Fus.Info inform(String model, String region, String version) throws IOException;
        /** Complète la taille et l'empreinte d'un fichier dont on n'a que l'adresse. */
        void complete(Job.Item i) throws IOException;
    }

    static Finder finder = new Finder() {
        @Override public List<Release> samsung(String m, String r) throws IOException { return Fus.history(m, r); }
        @Override public Map<String, List<Release>> xiaomi(String c) throws IOException { return Xiaomi.find(c); }
        @Override public List<Release> nothing(String c) throws IOException { return Nothing.find(c); }
        @Override public List<Release> custom(String s, String c) throws IOException { return Custom.find(s, c); }
        @Override public Fus.Info inform(String m, String r, String v) throws IOException { return new Fus().inform(m, r, v); }
        @Override public void complete(Job.Item i) throws IOException {
            i.size = Http.size(i.url);
            if (i.sum.isEmpty() && i.url.startsWith(Custom.twrp)) i.sum = Http.sum(i.url);
        }
    };

    static final class Found {
        final List<Release> list;
        final String region;
        Found(List<Release> l, String r) { list = l; region = r; }
    }

    /** ROM Samsung de cette région, ou de la région européenne commune qui la remplace. */
    static Found samsung(String m, String r) throws IOException {
        try {
            return new Found(finder.samsung(m, r), r);
        } catch (Fus.NotFound e) {
            String other = Fus.fallback(r);
            if (other == null) throw e;
            return new Found(finder.samsung(m, other), other);
        }
    }

    /** Marques dont la liste officielle peut être lue sans intervention de l'utilisateur. */
    static boolean watchable(String brand) {
        return brand.equals(Catalog.SAMSUNG) || brand.equals(Catalog.XIAOMI) || brand.equals(Catalog.NOTHING);
    }

    /** Dernière ROM officielle stable, ou null s'il n'y en a pas. */
    static Release latest(String brand, String model, String code, String region) throws IOException {
        List<Release> l = brand.equals(Catalog.XIAOMI) ? finder.xiaomi(code).get(region)
                : brand.equals(Catalog.NOTHING) ? finder.nothing(code) : samsung(model, region).list;
        if (l == null) return null;
        for (Release r : l) if (!r.beta) return r;
        return l.isEmpty() ? null : l.get(0);
    }
}
