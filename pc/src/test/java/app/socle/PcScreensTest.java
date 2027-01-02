package app.socle;

import static org.junit.Assert.*;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Parcourt l'interface avec de fausses réponses de serveurs. */
public class PcScreensTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Pc app;
    private String prefix = "";

    private static Release rom(String v, String os, String rom, String date, long size) {
        Release r = new Release();
        r.version = v;
        r.os = os;
        r.rom = rom;
        r.date = date;
        if (size > 0) {
            Job.Item i = new Job.Item();
            i.name = "rom-" + v.replaceAll("[^A-Za-z0-9.]", "") + ".zip";
            i.url = "https://example.invalid/" + i.name;
            i.size = size;
            r.items.add(i);
        }
        return r;
    }

    private static final Search.Finder FAKE = new Search.Finder() {
        @Override public List<Release> samsung(String m, String r) throws IOException {
            if (r.equals("XXV")) throw new Fus.NotFound();
            return List.of(rom("S918BXXSADZL1/S918BOXMADZL1/S918BXXSADZL1", "Android 17", "", "2026-12-07", 0),
                    rom("S918BXXUADZK2/S918BOXMADZK2/S918BXXUADZK2", "Android 17", "", "2026-11-03", 0),
                    rom("S918BXXS9CYF1/S918BOXM9CYF1/S918BXXS9CYF1", "Android 16", "", "2025-06-10", 0));
        }
        @Override public Map<String, List<Release>> xiaomi(String c) { return new LinkedHashMap<>(); }
        @Override public List<Release> nothing(String c) { return List.of(); }
        @Override public List<Release> custom(String s, String c) throws IOException {
            if (s.equals(Custom.E)) throw new Fus.NotFound();
            return List.of(rom(s + " 24.0", "", s, "2026-12-20", 1_400_000_000L), rom(s + " 23.0", "", s, "2026-11-02", 1_300_000_000L));
        }
        @Override public Fus.Info inform(String m, String r, String v) {
            Fus.Info i = new Fus.Info();
            i.file = "SM-S918B_1_20261207150050_lbl88mnerw_fac.zip.enc4";
            i.size = 11_200_000_000L;
            return i;
        }
        @Override public void complete(Job.Item i) { }
    };

    private static void ui(Runnable r) throws Exception { EventQueue.invokeAndWait(r); }

    private static void all(Component c, List<Component> out) {
        out.add(c);
        if (c instanceof Container) for (Component x : ((Container) c).getComponents()) all(x, out);
    }

    private Component find(String text) {
        List<Component> l = new ArrayList<>();
        all(app.getContentPane(), l);
        for (Component c : l) {
            if (c instanceof AbstractButton && ((AbstractButton) c).getText().equals(text)) return c;
            if (c instanceof Kit.Words && ((Kit.Words) c).text().equals(text)) return c;
        }
        return null;
    }

    private void await(String text) throws Exception {
        for (int i = 0; i < 300; i++) {
            boolean[] ok = {false};
            ui(() -> ok[0] = find(text) != null);
            if (ok[0]) return;
            Thread.sleep(10);
        }
        fail("introuvable : " + text);
    }

    private void click(String text) throws Exception {
        await(text);
        ui(() -> ((AbstractButton) find(text)).doClick(0));
    }

    private void shot(String name) throws Exception {
        String dir = System.getProperty("shots", "");
        Thread.sleep(60);
        ui(() -> {
            // Rien ne doit dépasser de la colonne.
            List<Component> l = new ArrayList<>();
            all(app.getContentPane(), l);
            for (Component c : l) if (c instanceof AbstractButton && c.isShowing() && c.getParent() instanceof Kit.Stack) assertTrue(name + " " + c, c.getX() >= 0 && c.getX() + c.getWidth() <= c.getParent().getWidth());
            if (dir.isEmpty()) return;
            BufferedImage b = new BufferedImage(app.getContentPane().getWidth() * 3 / 2, app.getContentPane().getHeight() * 3 / 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.scale(1.5, 1.5);
            app.getContentPane().paint(g);
            try {
                ImageIO.write(b, "png", new File(dir, "pc-" + prefix + name + ".png"));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void open(int theme, int language) throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        Search.finder = FAKE;
        News.api = "http://127.0.0.1:9/none";
        Disk.home = tmp.newFolder().toPath();
        Disk.forget();
        Disk.put("folder", new File(tmp.getRoot(), "Downloads/Socle").getPath());
        Disk.put("motion", 0);
        Disk.put("theme", theme);
        Disk.put("language", language);
        Downloads.load();
        ui(() -> { app = new Pc(); app.open(false); });
    }

    private Job job(String device, String label, int state, double part) {
        Job j = new Job();
        j.device = device;
        j.label = label;
        j.model = "SM-S918B";
        j.guide = Guide.ODIN;
        j.state = state;
        Job.Item i = new Job.Item();
        i.name = "SM-S918B_1_20261207150050_lbl88mnerw_fac.zip";
        i.size = 11_200_000_000L;
        j.items.add(i);
        j.done = (long) (i.size * part);
        return j;
    }

    private void tour() throws Exception {
        java.io.File rom = tmp.newFile("SM-A546B_1_20261112093012_fac.zip");
        shot("pick");
        ui(() -> app.choose("SM-S918B"));
        ui(() -> { app.region = "XEF"; app.show(Pc.HOME); });
        shot("home");
        click(T.t("Find the ROM"));
        await(T.t("View and download"));
        shot("versions");
        click(T.t("View and download"));
        await(T.t("How to install"));
        shot("sheet");
        click(T.t("How to install"));
        await(T.t("How to install"));
        shot("guide");
        ui(() -> { app.kind = Pc.ALTERNATIVE; app.choose("Pixel 9"); app.show(Pc.RESULTS); });
        await(T.t("View and download"));
        shot("alternative");
        ui(() -> { app.kind = Pc.OFFICIAL; app.show(Pc.RESULTS); });
        await(T.t("Continue"));
        shot("pixel");
        ui(() -> { app.choose("SM-S918B"); app.show(Pc.REGION); });
        shot("region");
        ui(() -> app.show(Pc.DOWNLOADS));
        shot("empty");
        ui(() -> {
            Job run = job("Galaxy S23 Ultra", "Android 17 · December 2026", Job.RUNNING, .57);
            run.speed = 24_000_000;
            Downloads.jobs.add(run);
            Downloads.jobs.add(job("Pixel 9", "LineageOS 24.0", Job.SCHEDULED, 0));
            Job old = job("Galaxy A54 5G", "Android 16 · November 2026", Job.DONE, 1);
            old.items.get(0).name = "SM-A546B_1_20261112093012_fac.zip";
            old.items.get(0).uri = rom.getPath();
            Downloads.jobs.add(old);
            app.show(Pc.DOWNLOADS);
        });
        shot("download");
        ui(() -> { Downloads.jobs.get(0).state = Job.DONE; app.show(Pc.DOWNLOADS); });
        ui(() -> Downloads.ended.accept(Downloads.jobs.get(0)));
        shot("done");
        ui(() -> app.show(Pc.CHECK));
        shot("check");
        ui(() -> app.show(Pc.SETTINGS));
        shot("settings");
        ui(() -> app.dispose());
    }

    @Test public void darkEnglish() throws Exception {
        open(Look.DARK, 1);
        tour();
    }

    @Test public void lightFrenchSmall() throws Exception {
        prefix = "fr-";
        open(Look.LIGHT, 2);
        ui(() -> { app.setSize(920, 640); app.validate(); });
        tour();
    }

    /** Changer de page pendant une animation, et fermer une fiche deux fois, ne casse rien. */
    @Test public void survivesFastClicks() throws Exception {
        open(Look.DARK, 1);
        Throwable[] bad = {null};
        ui(() -> Thread.currentThread().setUncaughtExceptionHandler((t, e) -> bad[0] = e));
        ui(() -> { Disk.put("motion", 1); app.choose("SM-S918B"); });
        for (int i = 0; i < 30; i++) {
            int p = i % 5;
            ui(() -> app.show(p));
            Thread.sleep(i * 7 % 40);
        }
        ui(() -> app.show(Pc.RESULTS));
        click("View and download");
        ui(() -> { });
        Thread.sleep(400);
        ui(() -> assertNotNull(find("How to install")));
        ui(() -> app.dispose());
        assertNull(String.valueOf(bad[0]), bad[0]);
    }
}
