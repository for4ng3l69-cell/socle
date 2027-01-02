package app.socle;

import static app.socle.T.t;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.io.File;
import javax.swing.JComponent;
import javax.swing.JFileChooser;

/** Réglages. */
final class Prefs extends JComponent {
    private final Pc app;

    Prefs(Pc app) {
        this.app = app;
        Kit.Stack page = Pc.column();
        add(new Kit.Scroll(page));
        page.add(Pc.head(t("Settings"), null), 0);

        Kit.Stack look = section(page, t("Appearance"));
        look.pad(18, 20, 20);
        look.add(new Kit.Seg(new String[]{t("System"), t("Light"), t("Dark")}, Disk.get("theme", 0), i -> change("theme", i)), 0);
        Colors colors = new Colors();
        for (int c = 0; c < 3; c++) colors.add(new Swatch(c));
        look.add(colors, 16);
        look.add(new Kit.Words(t("Animations"), Look.font(14), Look.muted), 18);
        look.add(new Kit.Seg(new String[]{t("Off"), t("On")}, Disk.get("motion", 1), i -> Disk.put("motion", i)), 8);

        Kit.Stack lang = section(page, t("Language"));
        lang.pad(18, 20, 20);
        lang.add(new Kit.Seg(new String[]{t("System"), "English", "Français"}, Disk.get("language", 0), i -> change("language", i)), 0);

        Kit.Stack files = section(page, t("Downloads"));
        Kit.Row[] folder = new Kit.Row[1];
        folder[0] = files.add(new Kit.Row(t("Folder"), Disk.folder().toString(), "", () -> {
            JFileChooser c = new JFileChooser(Disk.folder().toFile());
            c.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            c.setDialogTitle(t("Choose a folder"));
            if (c.showDialog(app, t("Choose")) != JFileChooser.APPROVE_OPTION) return;
            File f = c.getSelectedFile();
            Disk.put("folder", f.getAbsolutePath());
            app.show(Pc.SETTINGS);
        }), 0);

        Kit.Stack about = section(page, t("About"));
        Kit.Row[] up = new Kit.Row[1];
        up[0] = about.add(new Kit.Row(t("Check for updates"), t("Version %s", Pc.version()), "", () -> {
            up[0].value("…");
            app.ask(() -> News.check(Pc.version()), (v, e) -> {
                up[0].value(e != null ? t("Can't reach the server") : v == null ? t("Up to date") : t("Version %s", v));
                if (v != null) app.browse(News.REPO + "/releases/latest");
            });
        }), 0);
        about.add(new Kit.Line(), 0);
        about.add(new Kit.Row(t("Report a problem"), "", "GitHub", () -> app.browse(News.REPO + "/issues")), 0);
        about.add(new Kit.Line(), 0);
        about.add(new Kit.Row(t("Source code"), "", "GitHub", () -> app.browse(News.REPO)), 0);
        page.add(new Kit.Words(t("Independent project, not affiliated with the manufacturers. Socle collects no data."), Look.font(13), Look.muted).center(), 24);
    }

    @Override public void doLayout() { getComponent(0).setBounds(0, 0, getWidth(), getHeight()); }

    private static Kit.Stack section(Kit.Stack page, String name) {
        page.add(new Kit.Words(name, Look.font(14), Look.muted), 26);
        return page.add(new Kit.Stack().card().pad(6, 0, 6), 10);
    }

    private void change(String key, int value) {
        Disk.put(key, value);
        // Laisse la pastille finir de glisser.
        javax.swing.Timer t = new javax.swing.Timer(Anim.on() ? 230 : 0, e -> {
            Pc.language();
            Look.set(Disk.get("theme", 0), Disk.get("color", 0));
            app.dress();
        });
        t.setRepeats(false);
        t.start();
    }

    private static final class Colors extends JComponent {
        @Override public Dimension getPreferredSize() { return new Dimension(200, 40); }
        @Override public void doLayout() { for (int i = 0; i < getComponentCount(); i++) getComponent(i).setBounds(i * 52, 0, 40, 40); }
    }

    private final class Swatch extends Kit.Press {
        private final int color;

        Swatch(int color) {
            super("", () -> change("color", color));
            this.color = color;
            String n = color == Look.BLUE ? t("Blue") : color == Look.VIOLET ? t("Violet") : t("Green");
            getAccessibleContext().setAccessibleName(n);
            setToolTipText(n);
        }

        @Override double radius() { return 19; }

        @Override void draw(Graphics2D g, float over, float down) {
            double r = 14 + 1.5 * over;
            g.setColor(Look.accent(color));
            g.fill(Kit.round(20 - r, 20 - r, 2 * r, 2 * r, r));
            if (Disk.get("color", 0) != color) return;
            g.setStroke(new BasicStroke(2));
            g.draw(Kit.round(2, 2, 36, 36, 18));
            Icon.draw(g, Icon.DONE, 11, 11, 18, Look.onAccent);
        }
    }
}
