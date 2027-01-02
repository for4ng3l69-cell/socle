package app.socle;

import static app.socle.T.t;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.JComponent;

/** Menu de gauche. */
final class Sidebar extends JComponent {
    private static final String[] ICONS = {Icon.HOME, Icon.SAVE, Icon.CHECK, Icon.SETTINGS};
    private final Pc app;
    private final Item[] items = new Item[4];
    private final Kit.Btn me, news;
    private int at = -1;
    private float shown;
    private float progress = -1;

    Sidebar(Pc app) {
        this.app = app;
        String[] names = {t("Find a ROM"), t("Downloads"), t("Check a file"), t("Settings")};
        for (int i = 0; i < 4; i++) {
            int p = i;
            add(items[i] = new Item(names[i], ICONS[i], i, () -> { if (app.page != p) app.show(p); }));
        }
        add(me = new Kit.Btn("@for4ng3l69-cell", Kit.LINK, () -> app.browse("https://github.com/for4ng3l69-cell")));
        me.setFont(Look.font(13));
        add(news = new Kit.Btn("", Kit.SOFT, () -> app.browse(News.REPO + "/releases/latest")));
        news.setVisible(false);
    }

    void news(String version) {
        news.setText(t("Get Socle %s", version));
        news.setVisible(true);
        revalidate();
        repaint();
    }

    void mark(int page) {
        int to = page >= Pc.RESULTS ? page == Pc.GUIDE ? Pc.DOWNLOADS : Pc.HOME : page;
        if (to == at) return;
        float from = at < 0 ? to : shown;
        at = to;
        Anim.run(260, x -> { shown = from + (at - from) * Anim.ease(x); repaint(); }, null);
    }

    void progress(float p) {
        if (p == progress) return;
        progress = p;
        items[1].repaint();
    }

    @Override public void doLayout() {
        for (int i = 0; i < 4; i++) items[i].setBounds(14, 96 + i * 52, getWidth() - 28, 46);
        me.setBounds(14, getHeight() - 52, getWidth() - 28, 36);
        news.setBounds(14, getHeight() - 108, getWidth() - 28, 46);
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = Kit.smooth(g0);
        g.setColor(Look.side);
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(Look.line);
        g.fillRect(getWidth() - 1, 0, 1, getHeight());
        g.drawImage(Pc.icon(64), 24, 32, 32, 32, null);
        g.setFont(Look.bold(24));
        g.setColor(Look.ink);
        g.drawString("Socle", 68, 56);
        g.setColor(Look.tint);
        g.fill(Kit.round(14, 96 + shown * 52, getWidth() - 28, 46, 14));
        g.dispose();
    }

    private final class Item extends Kit.Press {
        private final String icon;
        private final int index;

        Item(String name, String icon, int index, Runnable go) {
            super(name, go);
            this.icon = icon;
            this.index = index;
            setPreferredSize(new Dimension(190, 46));
        }

        @Override void draw(Graphics2D g, float over, float down) {
            boolean here = index == at;
            if (!here) {
                g.setColor(Look.fade(Look.ink, (int) (14 * over)));
                g.fill(Kit.round(0, 0, getWidth(), getHeight(), 14));
            }
            Icon.draw(g, icon, 14, 12, 22, here ? Look.accent : Look.muted);
            g.setFont(here ? Look.semi(15) : Look.font(15));
            g.setColor(here ? Look.accent : Look.ink);
            g.drawString(getText(), 48, 28);
            if (index != 1 || progress < 0) return;
            g.setFont(Look.semi(12));
            String s = Text.percent(progress);
            g.setColor(Look.accent);
            g.drawString(s, (float) (getWidth() - 14 - g.getFont().getStringBounds(s, g.getFontRenderContext()).getWidth()), 28);
        }
    }
}
