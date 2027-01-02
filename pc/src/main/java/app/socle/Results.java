package app.socle;

import static app.socle.T.t;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import javax.swing.JComponent;
import org.json.JSONArray;
import org.json.JSONObject;

/** Versions trouvées pour un téléphone. */
final class Results extends JComponent {
    private final Pc app;
    private final Kit.Stack body = new Kit.Stack();
    private final String brand;

    Results(Pc app) {
        this.app = app;
        brand = app.phones.brand(app.model);
        Kit.Stack page = Pc.column();
        page.add(Pc.head(app.phones.name(app.model), app::back), 0);
        page.add(body, 20);
        add(new Kit.Scroll(page));
        load();
    }

    @Override public void doLayout() { getComponent(0).setBounds(0, 0, getWidth(), getHeight()); }

    private <C extends JComponent> C put(C c, int gap) {
        body.add(c, gap);
        body.again();
        return c;
    }

    private void again() { body.clear(); load(); }

    private void load() {
        if (app.kind == Pc.ALTERNATIVE) alternatives();
        else if (app.kind == Pc.RECOVERY) twrp();
        else if (!Catalog.hasOfficial(brand)) {
            empty(t("No official source"), t("%s doesn't publish its ROMs, and Socle doesn't use unofficial copies.", Catalog.maker(brand)), t("See alternative ROMs"), this::other);
        } else if (brand.equals(Catalog.PIXEL)) pixel();
        else if (brand.equals(Catalog.XIAOMI)) xiaomi();
        else official();
    }

    private void other() { app.kind = Pc.ALTERNATIVE; app.remember(); again(); }

    private void busy(String what) {
        Liquid l = new Liquid(120, 220);
        l.scan(true);
        put(l, 60);
        put(new Kit.Words(what, Look.semi(17), Look.ink).center(), 18);
    }

    private void empty(String title, String text, String action, Runnable go) {
        put(new Kit.Words(title, Look.bold(24), Look.ink).center(), 90);
        put(new Kit.Words(text, Look.font(15), Look.muted).center(), 8);
        if (action != null) put(new Kit.Btn(action, Kit.SOFT, go), 22);
    }

    private void offline(Exception e) {
        empty(t("Can't reach the server"), (e instanceof Http.Status ? e.getMessage() + ". " : "") + t("Check your connection, then try again."), t("Try again"), this::again);
    }

    private <R> void find(String what, Callable<R> work, java.util.function.BiConsumer<R, Exception> done) {
        busy(what);
        app.ask(work, (r, e) -> { body.clear(); done.accept(r, e); });
    }

    private void official() {
        boolean nothing = brand.equals(Catalog.NOTHING);
        find(t("Searching %s", Catalog.maker(brand)), () -> nothing ? new Search.Found(Search.finder.nothing(app.phones.codename(app.model)), app.region)
                : Search.samsung(app.model, app.region), (f, e) -> {
            if (f != null) releases(f.list, f.region);
            else if (e instanceof Fus.NotFound && nothing) {
                empty(t("No full ROM yet"), t("The brand hasn't published a complete ROM for this model, only partial updates."), t("See alternative ROMs"), this::other);
            } else if (e instanceof Fus.NotFound) {
                empty(t("Nothing for this region"), t("Samsung has no ROM for the %s in %s.", app.model, app.phones.region(app.region)), t("Try other regions"), this::scan);
            } else offline(e);
        });
    }

    /** Cherche le modèle dans toutes les régions connues. */
    private void scan() {
        body.clear();
        Collection<String> all = app.phones.regions.keySet();
        busy(t("Searching %s regions", all.size()));
        List<String> ok = new ArrayList<>();
        int[] left = {all.size(), 0};
        for (String csc : all) {
            app.ask(() -> Fus.versionXml(app.model, csc), (x, e) -> {
                if (x != null) ok.add(csc); else if (!(e instanceof Fus.NotFound)) left[1]++;
                if (--left[0] > 0) return;
                body.clear();
                if (ok.isEmpty() && left[1] > all.size() / 2) offline(null);
                else if (ok.isEmpty()) empty(t("No ROM found"), t("Check the model number %s: a single letter makes a difference.", app.model), t("Change model"), () -> app.choose(""));
                else {
                    put(new Kit.Words(t("Available in these regions"), Look.font(15), Look.muted), 0);
                    choices(ok);
                }
            });
        }
    }

    private void choices(Collection<String> codes) {
        Kit.Stack c = new Kit.Stack().card().pad(6, 0, 6);
        for (String r : app.phones.regions(brand).keySet()) {
            if (!codes.contains(r)) continue;
            if (c.getComponentCount() > 0) c.add(new Kit.Line(), 0);
            c.add(new Kit.Row(t(app.phones.regions(brand).get(r)), "", r.startsWith("_") ? "" : r, () -> { app.region = r; app.remember(); again(); }), 0);
        }
        put(c, 16);
    }

    private void xiaomi() {
        find(t("Searching %s", "Xiaomi"), () -> Search.finder.xiaomi(app.phones.codename(app.model)), (f, e) -> {
            if (f == null && e instanceof Fus.NotFound) empty(t("No ROM found"), t("The Xiaomi ROM catalog doesn't include this model."), t("Change model"), () -> app.choose(""));
            else if (f == null) offline(e);
            else if (f.containsKey(app.region)) releases(f.get(app.region), app.region);
            else {
                put(new Kit.Words(t("Nothing for region %s. Available for:", app.phones.region(app.region)), Look.font(15), Look.muted), 0);
                choices(f.keySet());
            }
        });
    }

    /** Google demande d'accepter ses conditions sur sa page : Socle prend le relais avec le lien obtenu. */
    private void pixel() {
        String code = app.phones.codename(app.model);
        put(new Kit.Words(t("Google asks you to accept its terms on its own page before giving access to its ROMs."), Look.font(15), Look.muted), 0);
        Kit.Stack c = new Kit.Stack().card().pad(22, 24, 24);
        c.add(new Kit.Words("1. " + t("Get the link"), Look.semi(17), Look.ink), 0);
        c.add(new Kit.Words(t("Open Google's page, accept the terms, then find the version you want for “%s”. Right-click its “Link” and choose “Copy link address”.", code), Look.font(14), Look.muted), 4);
        c.add(new Kit.Btn(t("Open Google's page"), Kit.SOFT, () -> app.browse(Pixel.PAGE + "#" + code)), 14);
        c.add(new Kit.Words("2. " + t("Paste it here"), Look.semi(17), Look.ink), 24);
        Kit.Field f = c.add(new Kit.Field("https://dl.google.com/dl/android/aosp/" + code + "-…", null), 10);
        Kit.Words say = new Kit.Words("", Look.font(14), Look.warn);
        say.setVisible(false);
        c.add(new Kit.Btn(t("Continue"), Kit.MAIN, () -> {
            Release r = pasted(f.getText(), code);
            say.setVisible(r == null);
            say.say(r == null ? t("This isn't a Google ROM link for the %s (“%s”).", app.phones.name(app.model), code) : "", Look.warn);
            body.again();
            if (r != null) sheet(r, app.region);
        }), 12);
        c.add(say, 10);
        put(c, 18);
    }

    /** @return la version que désigne ce lien, ou null s'il ne convient pas à l'appareil */
    static Release pasted(String link, String code) {
        try {
            List<Release> l = Pixel.parse(new JSONArray().put(new JSONObject().put("u", link.trim()).put("v", "").put("t", "")).toString());
            return l.isEmpty() || !l.get(0).items.get(0).name.startsWith(code + "-") ? null : l.get(0);
        } catch (IOException e) {
            return null;
        }
    }

    /** Interroge en même temps tous les projets qui peuvent connaître ce téléphone. */
    private void alternatives() {
        String m = app.model, code = app.phones.customCode(m);
        List<String> sources = new ArrayList<>();
        if (app.phones.lineage(m) != null) sources.add(Custom.LINEAGE);
        if (brand.equals(Catalog.PIXEL)) sources.add(0, Custom.GRAPHENE);
        if (!code.isEmpty()) Collections.addAll(sources, Custom.CRDROID, Custom.E);
        if (sources.isEmpty()) { noAlternative(); return; }
        busy(t("Searching %s", String.join(", ", sources)));
        Map<String, List<Release>> found = new HashMap<>();
        List<String> down = new ArrayList<>();
        int[] left = {sources.size()};
        for (String s : sources) {
            app.ask(() -> Search.finder.custom(s, code), (l, e) -> {
                if (l != null) found.put(s, l); else if (!(e instanceof Fus.NotFound)) down.add(s);
                if (--left[0] > 0) return;
                body.clear();
                if (found.isEmpty() && !down.isEmpty()) offline(null);
                else if (found.isEmpty()) noAlternative();
                else alternatives(sources, found, down);
            });
        }
    }

    private void noAlternative() {
        empty(t("No alternative ROM"), t("None of the projects Socle knows supports the %s. A ROM made for a similar model could brick the phone.", app.model), null, null);
    }

    private void alternatives(List<String> sources, Map<String, List<Release>> found, List<String> down) {
        List<String> notes = new ArrayList<>();
        String[] los = app.phones.lineage(app.model);
        if (los != null && "0".equals(los[2])) notes.add(t("The manufacturer doesn't officially allow unlocking this model, and no alternative ROM can be installed without unlocking."));
        if (los != null && !los[1].isEmpty()) notes.add(t("For LineageOS, the phone must be on the official Android %s firmware before installing.", los[1]));
        if (!down.isEmpty()) notes.add(t("Couldn't reach %s. Try again later.", String.join(", ", down)));
        if (!notes.isEmpty()) put(Kit.notice(String.join("\n\n", notes)), 0);
        List<Release> older = new ArrayList<>();
        boolean first = true;
        for (String s : sources) {
            List<Release> l = found.get(s);
            if (l == null) continue;
            hero(l.get(0), about(s), first, app.region);
            older.addAll(l.subList(1, l.size()));
            first = false;
        }
        older(older, app.region, t("Previous versions"));
    }

    private static String about(String source) {
        switch (source) {
            case Custom.GRAPHENE: return t("Privacy and security first");
            case Custom.CRDROID: return t("Lots of customization options");
            case Custom.E: return t("Android without Google");
            default: return t("Clean, close to stock Android");
        }
    }

    private void twrp() {
        String folder = app.phones.twrp(app.model);
        if (folder.isEmpty()) {
            empty(t("No official TWRP"), t("TWRP doesn't support the %s. A version made for a similar model could brick the phone.", app.model), null, null);
            return;
        }
        find(t("Searching %s", "TWRP"), () -> Custom.twrpFor(Search.finder.custom(Custom.TWRP, folder), app.phones.twrpHow(app.model).startsWith("o")), (l, e) -> {
            if (e instanceof Fus.NotFound) { empty(t("No official TWRP"), t("TWRP no longer offers a file for the %s.", app.model), null, null); return; }
            if (l == null) { offline(e); return; }
            String warn = t("To install TWRP, you must unlock the phone, which erases everything on it."), os = l.get(0).patch;
            if (!os.isEmpty()) warn += "\n\n" + t("This version was made for Android %s. On a newer Android, it may not be able to read your files.", os);
            put(Kit.notice(warn), 0);
            hero(l.get(0), t("Latest version"), true, app.region);
            older(l.subList(1, l.size()), app.region, t("Previous versions"));
        });
    }

    private void releases(List<Release> l, String reg) {
        put(new Kit.Words(brand.equals(Catalog.NOTHING) ? t("Links listed by Nothing Archive, files on Google's servers. Newer partial updates may exist.")
                : brand.equals(Catalog.XIAOMI) ? l.get(0).device : reg.equals(app.region) ? app.phones.region(reg)
                : t("%s, which also covers %s", app.phones.region(reg), t(String.valueOf(app.phones.regions.get(app.region)))), Look.font(15), Look.muted), 0);
        hero(l.get(0), l.get(0).beta ? t("Beta version") : t("Latest version"), true, reg);
        older(l.subList(1, l.size()), reg, brand.equals(Catalog.XIAOMI) ? t("Other files") : t("Previous versions"));
    }

    private void hero(Release r, String kicker, boolean main, String reg) {
        Kit.Stack c = new Kit.Stack().card().pad(22, 24, 24);
        c.add(new Kit.Words(kicker, Look.font(14), Look.accent), 0);
        c.add(new Kit.Words(r.headline(), Look.bold(24), Look.ink), 2);
        String d = app.phones.detail(app.model, r);
        if (!d.isEmpty()) c.add(new Kit.Words(d, Look.font(14), Look.muted), 2);
        c.add(new Kit.Btn(t("View and download"), main ? Kit.MAIN : Kit.SOFT, () -> sheet(r, reg)), 18);
        put(c, 16);
    }

    private void older(List<Release> l, String reg, String name) {
        if (l.isEmpty()) return;
        put(new Kit.Words(name, Look.font(14), Look.muted), 26);
        Kit.Stack c = new Kit.Stack().card().pad(6, 0, 6);
        for (Release r : l) {
            if (c.getComponentCount() > 0) c.add(new Kit.Line(), 0);
            c.add(new Kit.Row(r.headline(), app.phones.detail(app.model, r), "", () -> sheet(r, reg)), 0);
        }
        put(c, 10);
    }

    /** Détails d'une version avant de lancer le téléchargement. */
    void sheet(Release r, String reg) {
        Kit.Stack s = new Kit.Stack().card().pad(28, 28, 24);
        s.add(new Kit.Words(r.headline(), Look.bold(26), Look.ink), 0);
        s.add(new Kit.Words(app.phones.name(app.model) + " · " + app.model, Look.font(15), Look.muted), 2);
        Kit.Stack facts = s.add(new Kit.Stack(), 20), actions = s.add(new Kit.Stack(), 20);
        String guide = app.phones.guideFor(app.model, r);
        fact(facts, t("Version"), r.pda());
        if (r.rom.isEmpty() && Catalog.hasRegions(brand)) fact(facts, t("Region"), app.phones.region(reg));
        fact(facts, t("Installation"), !r.rom.isEmpty() ? t("On an unlocked phone") : guide.equals(Guide.MIUI) || guide.equals(Guide.NOTHING) ? t("From the phone") : t("From this computer"));
        Pc.Veil v = app.veil(s, 480);
        if (r.size() > 0) {
            if (r.items.size() > 1) fact(facts, t("Files"), t("The ROM and %s installation files", r.items.size() - 1));
            ready(v, r, reg, facts, actions, r.items);
            return;
        }
        actions.add(new Kit.Words(t("Checking the size"), Look.font(15), Look.muted).center(), 0);
        String m = app.model;
        app.ask(() -> {
            Job.Item i = new Job.Item();
            if (r.items.isEmpty()) {
                Fus.Info info = Search.finder.inform(m, reg, r.version);
                i.name = info.plainName();
                i.size = info.size;
            } else {
                Job.Item from = r.items.get(0);
                i.name = from.name;
                i.url = from.url;
                i.sum = from.sum;
                Search.finder.complete(i);
            }
            return i;
        }, (i, e) -> {
            if (!v.showing()) return;
            actions.clear();
            if (i != null) ready(v, r, reg, facts, actions, List.of(i));
            else actions.add(Kit.notice(e instanceof Fus.NotFound ? t("Samsung no longer offers this version for download.") : t("Couldn't prepare the download: %s", e.getMessage())), 0);
            v.revalidate();
        });
    }

    private static void fact(Kit.Stack s, String name, String value) {
        Kit.Words a = new Kit.Words(name, Look.font(14), Look.muted), b = new Kit.Words(value, Look.semi(14), Look.ink);
        JComponent row = new Fact(a, b);
        s.add(row, 8);
        s.again();
    }

    private static final class Fact extends JComponent implements Kit.Tall {
        Fact(Kit.Words a, Kit.Words b) { add(a); add(b); }
        @Override public int tall(int w) { return Math.max(Kit.tall(getComponent(0), 130), Kit.tall(getComponent(1), w - 140)); }
        @Override public java.awt.Dimension getPreferredSize() { return new java.awt.Dimension(300, tall(Math.max(300, getWidth()))); }
        @Override public void doLayout() {
            getComponent(0).setBounds(0, 0, 130, getHeight());
            getComponent(1).setBounds(140, 0, getWidth() - 140, getHeight());
        }
    }

    private void ready(Pc.Veil v, Release r, String reg, Kit.Stack facts, Kit.Stack actions, List<Job.Item> items) {
        long size = 0, free = Disk.free();
        for (Job.Item i : items) size += i.size;
        fact(facts, t("Size"), Text.size(size));
        if (free >= 0) fact(facts, t("Free space"), Text.size(free));
        boolean full = free >= 0 && free < size + 300_000_000L;
        if (full) {
            actions.add(Kit.notice(t("You need %s more free space.", Text.size(size + 300_000_000L - free))), 0);
        } else {
            actions.add(new Kit.Btn(Downloads.active() == null ? t("Download %s", Text.size(size)) : t("Add to the queue"), Kit.MAIN, () -> {
                v.close();
                Downloads.add(job(r, reg, items));
                app.show(Pc.DOWNLOADS);
            }), 0);
        }
        actions.add(new Kit.Btn(t("How to install"), Kit.LINK, () -> { v.close(); app.guide(job(r, reg, items)); }), 8);
        v.revalidate();
        v.repaint();
        if (!full) actions.getComponent(0).requestFocusInWindow();
    }

    private Job job(Release r, String reg, List<Job.Item> items) {
        Job j = new Job();
        j.device = app.phones.name(app.model);
        j.model = app.model;
        j.region = reg;
        j.version = r.version;
        j.label = r.headline();
        j.official = r.rom.isEmpty();
        j.guide = app.phones.guideFor(app.model, r);
        j.link = app.phones.linkFor(app.model, r);
        for (Job.Item i : items) {
            Job.Item k = new Job.Item();
            k.name = i.name;
            k.url = i.url;
            k.sum = i.sum;
            k.size = i.size;
            j.items.add(k);
        }
        return j;
    }
}
