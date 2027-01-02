package app.socle;

import static app.socle.T.t;

import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;

/** Accueil : choisir son téléphone, puis ce qu'on cherche pour lui. */
final class Home extends JComponent {
    private final Liquid phone = new Liquid(230, 440);
    private final Pc app;
    private final JComponent right;
    private final Kit.Stack found = new Kit.Stack().card().pad(14, 18, 14);
    private final Timer watch;
    private String seen = "";

    Home(Pc app) {
        this.app = app;
        add(phone);
        phone.rest(app.model.isEmpty() ? .18f : .46f);
        phone.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { phone.shake(); }
        });
        right = app.model.isEmpty() ? new Picker(app, true, app.phones.models, app::choose) : ready();
        add(right);
        found.setVisible(false);
        add(found);
        watch = new Timer(2500, e -> look());
        watch.setInitialDelay(300);
    }

    @Override public void addNotify() { super.addNotify(); if (Win.here()) watch.start(); }
    @Override public void removeNotify() { watch.stop(); super.removeNotify(); }

    /** Regarde quel téléphone est branché. */
    private void look() {
        app.ask(() -> Plugged.find(app.phones, Win.usb()), (p, e) -> {
            String now = p == null ? "" : p.brand + p.models;
            if (e != null || now.equals(seen)) return;
            seen = now;
            plugged(p);
        });
    }

    void plugged(Plugged p) {
        boolean known = p != null && p.models.size() == 1;
        if (p == null || known && p.models.get(0).equals(app.model) || !known && p.models.contains(app.model)
                || p.models.isEmpty() && !app.model.isEmpty() && app.phones.brand(app.model).equals(p.brand)) {
            found.setVisible(false);
            revalidate();
            return;
        }
        found.clear();
        Kit.Stack words = new Kit.Stack();
        words.add(new Kit.Words(t("Phone plugged in"), Look.font(13), Look.accent), 0);
        words.add(new Kit.Words(known || !p.models.isEmpty() ? p.name : t("A %s phone", p.name), Look.semi(16), Look.ink), 0);
        found.add(new Kit.Side(12, false, words, new Kit.Btn(known ? t("Use it") : t("Choose the model"), Kit.SOFT, () -> {
            if (known) app.choose(p.models.get(0));
            else if (right instanceof Picker) ((Picker) right).type(p.query());
            else { app.model = ""; app.remember(); app.show(Pc.HOME, false); }
        })), 0);
        found.setVisible(true);
        phone.shake();
        revalidate();
    }

    private JComponent ready() {
        Kit.Stack s = new Kit.Stack();
        String m = app.model, brand = app.phones.brand(m);
        s.add(new Kit.Words(app.phones.name(m), Look.bold(38), Look.ink), 0);
        s.add(new Kit.Words(Catalog.maker(brand) + (app.phones.name(m).equals(m) ? "" : " · " + m), Look.font(16), Look.muted), 4);
        Kit.Stack card = new Kit.Stack().card().pad(6, 0, 6);
        card.add(new Kit.Row(t("Model"), "", m, () -> app.choose("")), 0);
        if (Catalog.hasRegions(brand)) {
            card.add(new Kit.Line(), 0);
            card.add(new Kit.Row(t("Region"), "", app.phones.region(app.region), () -> app.show(Pc.REGION)), 0);
        }
        s.add(card, 26);
        Kit.Words about = new Kit.Words(blurb(brand), Look.font(14), Look.muted);
        s.add(new Kit.Seg(new String[]{t("Official"), t("Alternative"), "TWRP"}, app.kind, i -> {
            app.kind = i;
            app.remember();
            about.say(blurb(brand), Look.muted);
            phone.shake();
        }), 16);
        s.add(about, 10);
        s.add(new Kit.Btn(t("Find the ROM"), Kit.MAIN, () -> app.show(Pc.RESULTS)), 22);
        return s;
    }

    private String blurb(String brand) {
        switch (app.kind) {
            case Pc.ALTERNATIVE: return t("Another Android, made by independent projects. The phone must be unlocked.");
            case Pc.RECOVERY: return t("TWRP, a recovery to install, save or repair a system. The phone must be unlocked.");
            default: return t("The original firmware, from %s's servers.", brand.equals(Catalog.PIXEL) || brand.equals(Catalog.NOTHING) ? "Google" : Catalog.maker(brand));
        }
    }

    @Override public void doLayout() {
        int w = getWidth(), h = getHeight(), left = Math.min(360, w * 38 / 100);
        int ph = Math.min(460, h - 110);
        phone.setBounds(20, (h - ph) / 2, left - 10, ph);
        int rw = Math.min(480, w - left - 48), x = left + (w - left - rw - 24) / 2;
        int top = 0;
        if (found.isVisible()) {
            top = found.tall(rw);
            found.setBounds(x, 28, rw, top);
            top += 20;
        }
        if (right instanceof Picker) {
            right.setBounds(x, 36 + top, rw, h - 60 - top);
        } else {
            int rh = Kit.tall(right, rw);
            right.setBounds(x, Math.max(28 + top, (h - rh) / 2), rw, rh);
        }
    }

    static JComponent regions(Pc app) {
        String brand = app.phones.brand(app.model);
        Map<String, String> names = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, String> e : app.phones.regions(brand).entrySet()) names.put(e.getKey(), t(e.getValue()));
        Picker p = new Picker(app, false, names, r -> {
            app.region = r;
            app.remember();
            app.back();
        });
        JComponent c = new JComponent() {
            @Override public void doLayout() {
                int w = Math.min(700, getWidth() - 72);
                p.setBounds((getWidth() - w) / 2, 36, w, getHeight() - 60);
            }
        };
        c.add(p);
        return c;
    }

    /** Recherche et liste. */
    static final class Picker extends JComponent {
        private final JComponent title;
        private final Kit.Field field;
        private final Kit.Scroll scroll;
        private final Kit.Words none;
        private final JList<String> list;
        private final Consumer<String> go;
        private final int head;

        Picker(Pc app, boolean models, Map<String, String> source, Consumer<String> go) {
            this.go = go;
            title = models ? new Kit.Words(t("Which phone?"), Look.bold(34), Look.ink) : Pc.head(t("Region"), app::back);
            head = models ? 50 : 44;
            field = new Kit.Field(models ? t("Galaxy A54, Redmi Note 13, Pixel 8") : t("Country or 3-letter code"), Icon.FIND);
            none = new Kit.Words(models ? t("Nothing found. The exact model number is in Settings › About phone.") : t("Nothing found."), Look.font(15), Look.muted);
            none.setVisible(false);
            DefaultListModel<String> data = new DefaultListModel<>();
            list = new JList<>(data);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setOpaque(false);
            list.setFixedCellHeight(58);
            list.setFixedCellWidth(100);
            list.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            list.setFocusable(false);
            list.setCellRenderer(new Cell(source));
            scroll = new Kit.Scroll(list);
            String brand = models ? "" : app.phones.brand(app.model);
            Runnable fill = () -> {
                List<String> all = Catalog.match(source, field.getText(), models, !models && brand.equals(Catalog.XIAOMI), m -> Catalog.maker(app.phones.brand(m)));
                data.clear();
                data.addAll(all);
                none.setVisible(all.isEmpty());
                if (!all.isEmpty()) list.setSelectedIndex(0);
                scroll.getVerticalScrollBar().setValue(0);
                repaint();
            };
            field.changed(fill);
            fill.run();
            if (!models && source.containsKey(app.region)) {
                list.setSelectedValue(app.region, true);
            }
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent e) { int i = list.locationToIndex(e.getPoint()); if (i >= 0) list.setSelectedIndex(i); }
                @Override public void mouseClicked(MouseEvent e) { pick(); }
            };
            list.addMouseMotionListener(mouse);
            list.addMouseListener(mouse);
            field.addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    int d = e.getKeyCode() == KeyEvent.VK_DOWN ? 1 : e.getKeyCode() == KeyEvent.VK_UP ? -1 : 0;
                    if (e.getKeyCode() == KeyEvent.VK_ENTER) pick();
                    if (d == 0 || data.isEmpty()) return;
                    int i = Math.max(0, Math.min(data.size() - 1, list.getSelectedIndex() + d));
                    list.setSelectedIndex(i);
                    list.ensureIndexIsVisible(i);
                    e.consume();
                }
            });
            add(title);
            add(field);
            add(none);
            add(scroll);
        }

        void type(String s) { field.setText(s); field.requestFocusInWindow(); }

        private void pick() { if (list.getSelectedValue() != null) go.accept(list.getSelectedValue()); }

        @Override public void addNotify() {
            super.addNotify();
            javax.swing.SwingUtilities.invokeLater(field::requestFocusInWindow);
        }

        @Override public void doLayout() {
            int w = getWidth(), y = head + 14;
            title.setBounds(0, 0, w, head);
            field.setBounds(0, y, w, 50);
            none.setBounds(0, y + 70, w, 60);
            scroll.setBounds(0, y + 60, w, getHeight() - y - 60);
        }
    }

    private static final class Cell extends JComponent implements ListCellRenderer<String> {
        private final Map<String, String> source;
        private String code = "";
        private boolean on;

        Cell(Map<String, String> source) { this.source = source; setPreferredSize(new Dimension(100, 58)); }

        @Override public Component getListCellRendererComponent(JList<? extends String> l, String v, int i, boolean selected, boolean focus) {
            code = v;
            on = selected;
            getAccessibleContext();
            return this;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Kit.smooth(g0);
            if (on) {
                g.setColor(Look.tint);
                g.fill(Kit.round(0, 2, getWidth() - 6, getHeight() - 4, 12));
            }
            String n = source.getOrDefault(code, code);
            boolean hidden = n.equals(code) || code.startsWith("_");
            g.setFont(Look.semi(15));
            g.setColor(Look.ink);
            g.drawString(Kit.cut(n, g.getFont(), g, getWidth() - 40), 16, hidden ? 34 : 25);
            if (!hidden) {
                g.setFont(Look.font(13));
                g.setColor(Look.muted);
                g.drawString(code, 16, 44);
            }
            g.dispose();
        }
    }
}
