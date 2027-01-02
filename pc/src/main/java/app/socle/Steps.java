package app.socle;

import static app.socle.T.t;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JComponent;

/** Guide d'installation, avec des étapes à cocher. */
final class Steps extends JComponent {
    private final Pc app;
    private final Job job;
    private final String key;
    private final Kit.Stack page = Pc.column();
    private volatile boolean stop;

    Steps(Pc app, Job job) {
        this.app = app;
        this.job = job;
        key = "steps:" + job.guide + ":" + job.model + ":" + job.version;
        add(new Kit.Scroll(page));
        fill();
    }

    @Override public void doLayout() { getComponent(0).setBounds(0, 0, getWidth(), getHeight()); }
    @Override public void removeNotify() { stop = true; super.removeNotify(); }

    private void fill() {
        page.add(Pc.head(t("How to install"), app::back), 0);
        page.add(new Kit.Words(job.device + (job.label.isEmpty() ? "" : " · " + job.label), Look.font(15), Look.muted), 2);
        File f = Disk.file(job.items.get(0));
        boolean ready = f != null && job.items.get(0).verified;
        tools(ready ? f : null);
        String brand = app.phones.brand(job.model);
        List<Guide.Step> all = Guide.steps(job.guide, brand, app.phones.bootKeys(job.model), app.phones.recoveryKeys(job.model), f == null ? job.items.get(0).name : f.getName());
        for (int i = 0; i < all.size(); i++) step(i, all.get(i));
        page.again();
    }

    /** Ce que le PC peut faire ou ouvrir pour aider. */
    private void tools(File f) {
        Kit.Stack c = new Kit.Stack().card().pad(6, 0, 6);
        if (f != null && Unpack.can(f.getName()) && !List.of(Guide.MIUI, Guide.NOTHING, Guide.CUSTOM).contains(job.guide)) {
            Path dir = Unpack.target(f);
            Kit.Row[] r = new Kit.Row[1];
            boolean[] busy = {false, Files.isDirectory(dir) && Disk.get("unzipped:" + dir, 0) == 1};
            r[0] = c.add(new Kit.Row(busy[1] ? t("Open the unzipped ROM") : t("Unzip the ROM"), dir.getFileName().toString(), "", () -> {
                if (busy[0]) return;
                if (busy[1]) { app.open(dir.toFile()); return; }
                busy[0] = true;
                r[0].value("…");
                app.ask(() -> Unpack.run(f, new Unpack.Progress() {
                    private long last;
                    @Override public void at(float p) {
                        if (p < 0 || System.nanoTime() - last < 100_000_000) return;
                        last = System.nanoTime();
                        java.awt.EventQueue.invokeLater(() -> { if (busy[0]) r[0].value(Text.percent(p)); });
                    }
                    @Override public boolean stopped() { return stop; }
                }), (to, e) -> {
                    busy[0] = false;
                    r[0].value(e != null ? t("Failed") : t("Done"));
                    if (e != null) { app.confirm(t("Couldn't unzip the ROM"), String.valueOf(e.getMessage()), t("Cancel"), t("Try again"), () -> r[0].doClick()); return; }
                    busy[1] = true;
                    Disk.put("unzipped:" + dir, 1);
                    r[0].setText(t("Open the unzipped ROM"));
                    app.open(to.toFile());
                });
            }), 0);
        }
        if (f != null) line(c, t("Open the folder"), f.getName(), () -> app.open(f));
        String how = job.guide;
        boolean odin = how.equals(Guide.ODIN) || how.startsWith(Guide.TWRP + "o");
        if (odin) line(c, t("Samsung USB driver"), "developer.samsung.com", () -> app.browse("https://developer.samsung.com/android-usb-driver"));
        if (how.equals(Guide.PIXEL) || how.equals(Guide.CUSTOM) || how.startsWith(Guide.TWRP) && !odin) {
            line(c, t("adb and fastboot tools"), "developer.android.com", () -> app.browse("https://developer.android.com/tools/releases/platform-tools"));
        }
        if (!job.link.isEmpty()) line(c, how.startsWith(Guide.TWRP) ? t("TWRP page for this phone") : t("Project's guide for this phone"), java.net.URI.create(job.link).getHost(), () -> app.browse(job.link));
        if (c.getComponentCount() > 0) page.add(c, 20);
    }

    private static void line(Kit.Stack c, String title, String sub, Runnable go) {
        if (c.getComponentCount() > 0) c.add(new Kit.Line(), 0);
        c.add(new Kit.Row(title, sub, "", go), 0);
    }

    private void step(int i, Guide.Step s) {
        Kit.Stack words = new Kit.Stack();
        words.add(new Kit.Words((i + 1) + ". " + s.title, Look.semi(17), Look.ink), 0);
        words.add(new Kit.Words(s.text, Look.font(14), Look.muted), 4);
        if (!s.warn.isEmpty()) words.add(Kit.notice(s.warn), 12);
        Kit.Stack card = new Kit.Stack().card().pad(20, 22, 20);
        card.add(new Body(new Tick(i, s), words), 0);
        page.add(card, 12);
    }

    private static final class Body extends JComponent implements Kit.Tall {
        Body(JComponent a, JComponent b) { add(a); add(b); }
        @Override public int tall(int w) { return Math.max(44, Kit.tall(getComponent(1), w - 62)); }
        @Override public Dimension getPreferredSize() { return new Dimension(300, tall(Math.max(300, getWidth()))); }
        @Override public void doLayout() {
            getComponent(0).setBounds(0, 0, 44, 44);
            getComponent(1).setBounds(62, 0, getWidth() - 62, getHeight());
        }
    }

    /** Icône de l'étape, qui devient une coche une fois faite. */
    private final class Tick extends Kit.Press {
        private final int index;
        private final String icon;
        private float on;

        Tick(int index, Guide.Step s) {
            super("", null);
            this.index = index;
            icon = Icon.STEPS[s.icon];
            on = did() ? 1 : 0;
            getAccessibleContext().setAccessibleName(t("Mark as done") + ": " + s.title);
            setToolTipText(t("Mark as done"));
            addActionListener(e -> {
                boolean now = !did();
                Disk.put(key, Disk.get(key, 0) ^ 1 << index);
                Anim.run(260, x -> { on = now ? Anim.ease(x) : 1 - Anim.ease(x); repaint(); }, null);
            });
        }

        private boolean did() { return (Disk.get(key, 0) >> index & 1) == 1; }

        @Override void draw(Graphics2D g, float over, float down) {
            Color c = Look.mix(Look.tint, Look.accent, Math.max(on, .15f * over));
            g.setColor(c);
            g.fill(Kit.round(0, 0, 44, 44, 14));
            Icon.draw(g, on > .5f ? Icon.DONE : icon, 11, 11, 22, on > .5f ? Look.onAccent : Look.accent);
        }
    }
}
