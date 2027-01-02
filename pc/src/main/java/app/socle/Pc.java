package app.socle;

import static app.socle.T.t;

import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Taskbar;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLayeredPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

/** Fenêtre de Socle sur PC. */
final class Pc extends JFrame {
    static final int HOME = 0, DOWNLOADS = 1, CHECK = 2, SETTINGS = 3, RESULTS = 4, REGION = 5, GUIDE = 6;
    static final int OFFICIAL = 0, ALTERNATIVE = 1, RECOVERY = 2;

    final Catalog phones = new Catalog(name -> Pc.class.getResourceAsStream("/" + name));
    final ExecutorService pool = Executors.newFixedThreadPool(8, r -> {
        Thread x = new Thread(r, "net");
        x.setDaemon(true);
        return x;
    });
    String model = "", region = "";
    int kind;
    /** Ce que montre la page du guide. */
    Job help;
    int page = HOME;
    private int before = HOME;
    /** Change à chaque page : les réponses destinées à une page quittée sont ignorées. */
    private int visit;
    private final Stage stage = new Stage();
    private Sidebar side;
    private final JLayeredPane root = new JLayeredPane() {
        @Override public void doLayout() { for (Component c : getComponents()) c.setBounds(0, 0, getWidth(), getHeight()); }
    };
    private final JComponent shell = new JComponent() {
        @Override public void doLayout() {
            side.setBounds(0, 0, 224, getHeight());
            stage.setBounds(224, 0, getWidth() - 224, getHeight());
        }
        @Override protected void paintComponent(Graphics g) { g.setColor(Look.bg); g.fillRect(0, 0, getWidth(), getHeight()); }
    };

    public static void main(String[] args) {
        System.setProperty("java.net.useSystemProxies", "true");
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); // Pour choisir un dossier.
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
                System.err.println("Socle: " + e);
            }
            Trust.install();
            Downloads.load();
            new Pc().open(true);
        });
    }

    Pc() {
        super("Socle");
        Guide.onComputer = true;
        language();
        Anim.refresh();
        Look.set(Disk.get("theme", Look.SYSTEM), Disk.get("color", Look.GREEN));
        Kit.watchKeys();
        model = Disk.get("model", "");
        region = Disk.get("region", "");
        kind = Disk.get("kind", OFFICIAL);
        if (!model.isEmpty() && region.isEmpty()) region = Catalog.guessRegion(phones.brand(model));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { leave(); }
            @Override public void windowActivated(WindowEvent e) { Anim.refresh(); }
        });
        List<Image> icons = new ArrayList<>();
        for (int s : new int[]{16, 20, 24, 32, 40, 48, 64, 128, 256}) icons.add(icon(s));
        setIconImages(icons);
        setContentPane(root);
        root.add(shell, JLayeredPane.DEFAULT_LAYER);
        getRootPane().registerKeyboardAction(e -> back(), KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, KeyEvent.ALT_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
        Downloads.ended = this::ended;
        setMinimumSize(new Dimension(920, 640));
        Rectangle r = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1120, r.width), Math.min(760, r.height));
        setLocationRelativeTo(null);
        new Timer(700, e -> progress()).start();
    }

    void open(boolean intro) {
        dress();
        setVisible(true);
        Win.dark(Look.dark);
        if (intro && Anim.on()) root.add(new Intro(this::drop), JLayeredPane.DRAG_LAYER);
        ask(() -> News.check(version()), (v, e) -> { if (v != null) side.news(v); }, true);
    }

    private void drop(JComponent c) {
        root.remove(c);
        root.repaint();
    }

    /** Reconstruit tout : au départ, et quand la langue ou les couleurs changent. */
    void dress() {
        shell.removeAll();
        side = new Sidebar(this);
        shell.add(side);
        shell.add(stage);
        setBackground(Look.bg); // Ce que Windows montre avant le premier dessin.
        Win.dark(Look.dark);
        show(page, true);
        root.revalidate();
        root.repaint();
    }

    static void language() {
        int l = Disk.get("language", 0); // 0 : comme Windows, 1 : anglais, 2 : français
        boolean fr = l == 2 || l == 0 && Locale.getDefault().getLanguage().equals("fr");
        if (!fr) {
            T.table = null;
            return;
        }
        Map<String, String> m = new HashMap<>(Catalog.table(n -> Pc.class.getResourceAsStream("/" + n), "fr.tsv"));
        m.putAll(Catalog.table(n -> Pc.class.getResourceAsStream("/" + n), "fr-pc.tsv"));
        m.replaceAll((k, v) -> v.replace("« ", "«\u00a0").replaceAll(" ([»:;?!])", "\u00a0$1"));
        T.table = m;
    }

    static String version() {
        try (InputStream in = Pc.class.getResourceAsStream("/version.txt")) {
            return new String(in.readAllBytes(), "UTF-8").trim();
        } catch (IOException e) {
            return "0";
        }
    }

    // ---- Navigation ----

    void show(int p) { show(p, p != HOME && p < RESULTS || p > page); }

    void show(int p, boolean forward) {
        visit++;
        if (p >= RESULTS && p != page) before = page;
        page = p;
        JComponent c;
        switch (p) {
            case DOWNLOADS: c = new Downs(this); break;
            case CHECK: c = new Check(this); break;
            case SETTINGS: c = new Prefs(this); break;
            case RESULTS: c = new Results(this); break;
            case REGION: c = Home.regions(this); break;
            case GUIDE: c = new Steps(this, help); break;
            default: c = new Home(this);
        }
        side.mark(p);
        stage.swap(c, forward);
    }

    void back() {
        if (root.getComponentCountInLayer(JLayeredPane.MODAL_LAYER) > 0) return;
        if (page == RESULTS) show(HOME, false);
        else if (page == REGION) show(before == RESULTS ? RESULTS : HOME, false);
        else if (page == GUIDE) show(before == GUIDE ? DOWNLOADS : before, false);
    }

    void guide(Job j) {
        help = j;
        show(GUIDE, true);
    }

    void choose(String m) {
        String brand = m.isEmpty() ? "" : phones.brand(m);
        if (!m.isEmpty() && (model.isEmpty() || !brand.equals(phones.brand(model)) || region.isEmpty())) region = Catalog.guessRegion(brand);
        model = m;
        if (!m.isEmpty() && !Catalog.hasOfficial(brand) && kind == OFFICIAL) kind = ALTERNATIVE;
        remember();
        show(HOME, true);
    }

    void remember() {
        Disk.put("model", model);
        Disk.put("region", region);
        Disk.put("kind", kind);
    }

    /** Travaille hors du fil de l'interface, puis répond si la page est toujours là. */
    <R> void ask(Callable<R> work, BiConsumer<R, Exception> done) { ask(work, done, false); }

    <R> void ask(Callable<R> work, BiConsumer<R, Exception> done, boolean always) {
        int token = visit;
        pool.execute(() -> {
            R r = null;
            Exception e = null;
            try {
                r = work.call();
            } catch (Exception x) {
                e = x;
            }
            R got = r;
            Exception err = e;
            SwingUtilities.invokeLater(() -> { if (always || token == visit) done.accept(got, err); });
        });
    }

    // ---- Fenêtres par-dessus la page ----

    /** Montre une carte au centre, le reste assombri. */
    Veil veil(Kit.Stack card, int width) {
        Veil v = new Veil(card, width);
        root.add(v, JLayeredPane.MODAL_LAYER);
        root.revalidate();
        v.open();
        return v;
    }

    void confirm(String title, String text, String no, String yes, Runnable go) {
        Kit.Stack s = new Kit.Stack().card().pad(28, 28, 24);
        Veil v = veil(s, 440);
        s.add(new Kit.Words(title, Look.bold(22), Look.ink), 0);
        s.add(new Kit.Words(text, Look.font(15), Look.muted), 8);
        s.add(new Kit.Side(10, true, new Kit.Btn(no, Kit.SOFT, v::close), new Kit.Btn(yes, Kit.MAIN, () -> { v.close(); go.run(); })), 22);
        v.focus();
    }

    final class Veil extends JComponent {
        private final Kit.Stack card;
        private final int width;
        private float t;
        private boolean closing;
        private final Component back = getFocusOwner();

        Veil(Kit.Stack card, int width) {
            this.card = card;
            this.width = width;
            add(card);
            setFocusCycleRoot(true);
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) { if (!card.getBounds().contains(e.getPoint())) close(); }
            });
            addMouseWheelListener(e -> { });
            registerKeyboardAction(e -> close(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), WHEN_IN_FOCUSED_WINDOW);
        }

        boolean showing() { return !closing && getParent() != null; }
        void focus() { SwingUtilities.invokeLater(() -> { Component c = getFocusTraversalPolicy() == null ? null : getFocusTraversalPolicy().getLastComponent(this); if (c != null) c.requestFocusInWindow(); }); }
        private void open() { Anim.run(220, x -> { t = Anim.ease(x); repaint(); }, null); }

        void close() {
            if (closing) return;
            closing = true;
            Anim.run(140, x -> { t = 1 - x; repaint(); }, () -> {
                root.remove(this);
                root.repaint();
                if (back != null && back.isShowing()) back.requestFocusInWindow();
            });
        }

        @Override public void doLayout() {
            int h = Math.min(card.tall(width), getHeight() - 20);
            card.setBounds((getWidth() - width) / 2, (getHeight() - h) / 2, width, h);
        }

        @Override public boolean isOptimizedDrawingEnabled() { return false; }
        @Override protected boolean isPaintingOrigin() { return true; }

        @Override public void paint(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setColor(new Color(0, 0, 0, (int) ((Look.dark ? 150 : 90) * t)));
            g.fillRect(0, 0, getWidth(), getHeight());
            if (t < 1) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(t));
            g.translate(0, 26 * (1 - t));
            super.paint(g);
            g.dispose();
        }
    }

    /** La page en cours, et le glissement d'une page à l'autre. */
    private static final class Stage extends JComponent {
        private BufferedImage old;
        private float t = 1;
        private int way;
        private Timer running;

        void swap(JComponent now, boolean forward) {
            if (running != null) running.stop();
            old = null;
            if (getComponentCount() > 0 && Anim.on() && getWidth() > 0 && isShowing()) {
                java.awt.geom.AffineTransform a = getGraphicsConfiguration().getDefaultTransform();
                old = new BufferedImage((int) Math.ceil(getWidth() * a.getScaleX()), (int) Math.ceil(getHeight() * a.getScaleY()), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = old.createGraphics();
                g.transform(a);
                t = 1;
                super.paint(g);
                g.dispose();
            }
            removeAll();
            add(now);
            revalidate();
            way = forward ? 36 : -36;
            running = Anim.run(300, x -> { t = x; repaint(); }, () -> { old = null; repaint(); });
        }

        @Override public void doLayout() { for (Component c : getComponents()) c.setBounds(0, 0, getWidth(), getHeight()); }
        @Override protected boolean isPaintingOrigin() { return t < 1; }

        @Override public void paint(Graphics g0) {
            if (t >= 1) { super.paint(g0); return; }
            if (old != null && t < .4f) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setComposite(java.awt.AlphaComposite.SrcOver.derive(1 - t / .4f));
                g.drawImage(old, (int) (-way * t / .4f), 0, getWidth(), getHeight(), null);
                g.dispose();
            }
            float in = Anim.ease(Anim.span(t, .12f, 1));
            Graphics2D g = (Graphics2D) g0.create();
            g.setComposite(java.awt.AlphaComposite.SrcOver.derive(in));
            g.translate(way * (1 - in), 0);
            super.paint(g);
            g.dispose();
        }
    }

    /** Ouverture : le téléphone se dessine, se remplit, puis laisse la place. */
    private static final class Intro extends JComponent {
        private final Liquid phone = new Liquid(150, 280);
        private float t;

        Intro(java.util.function.Consumer<JComponent> end) {
            add(phone);
            addMouseListener(new MouseAdapter() { });
            Anim.run(1500, x -> {
                t = x;
                phone.intro(Anim.ease(Anim.span(x, 0, .4f)), .62f * Anim.ease(Anim.span(x, .22f, .75f)));
                repaint();
            }, () -> end.accept(this));
        }

        @Override public void doLayout() { phone.setBounds(getWidth() / 2 - 75, getHeight() / 2 - 190, 150, 280); }
        @Override protected boolean isPaintingOrigin() { return true; }

        @Override public void paint(Graphics g0) {
            Graphics2D g = Kit.smooth(g0);
            g.setComposite(java.awt.AlphaComposite.SrcOver.derive(1 - Anim.span(t, .84f, 1)));
            g.setColor(Look.bg);
            g.fillRect(0, 0, getWidth(), getHeight());
            super.paint(g);
            float in = Anim.ease(Anim.span(t, .35f, .65f));
            g.setFont(Look.bold(46));
            g.setColor(Look.fade(Look.ink, (int) (255 * in)));
            double w = g.getFont().getStringBounds("Socle", g.getFontRenderContext()).getWidth();
            g.drawString("Socle", (float) (getWidth() - w) / 2, getHeight() / 2f + 150 + 14 * (1 - in));
            g.dispose();
        }
    }

    // ---- Système ----

    void open(File f) {
        try {
            if (f.isFile() && Win.here()) new ProcessBuilder("explorer.exe", "/select," + f.getAbsolutePath()).start();
            else Desktop.getDesktop().open(f.isFile() ? f.getParentFile() : f);
        } catch (IOException | RuntimeException e) {
            Toolkit.getDefaultToolkit().beep();
        }
    }

    void browse(String url) {
        if (!url.startsWith("https://")) return;
        try {
            Desktop.getDesktop().browse(URI.create(url));
        } catch (IOException | RuntimeException e) {
            Toolkit.getDefaultToolkit().beep();
        }
    }

    private void leave() {
        if (Downloads.active() == null) {
            System.exit(0);
            return;
        }
        if (root.getComponentCountInLayer(JLayeredPane.MODAL_LAYER) > 0) return;
        confirm(t("Close Socle?"), t("The download will pause. You can resume it where it stopped next time."), t("Cancel"), t("Close"), () -> {
            Downloads.stop();
            System.exit(0);
        });
    }

    private void ended(Job j) {
        boolean ok = j.state == Job.DONE;
        if (!isActive()) {
            Toolkit.getDefaultToolkit().beep();
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) Taskbar.getTaskbar().requestWindowUserAttention(this);
        }
        if (page == DOWNLOADS && stage.getComponentCount() > 0) ((Downs) stage.getComponent(0)).ended(j, ok);
    }

    /** Avancement dans la barre des tâches et dans le menu. */
    private void progress() {
        Job j = Downloads.active();
        if (side != null) side.progress(j == null ? -1 : j.progress());
        if (!Taskbar.isTaskbarSupported() || !Taskbar.getTaskbar().isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) return;
        Taskbar.getTaskbar().setWindowProgressValue(this, j == null ? -1 : (int) (j.progress() * 100));
    }

    static BufferedImage icon(int s) {
        BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = Kit.smooth(b.createGraphics());
        g.scale(s / 64., s / 64.);
        g.setColor(new Color(0x0B3B30));
        g.fill(Kit.round(1, 1, 62, 62, 15));
        g.setColor(new Color(0x63D8B0));
        g.fill(Kit.round(22, 33, 20, 17, 3));
        g.fillRect(22, 33, 20, 8);
        g.setColor(Color.WHITE);
        g.setStroke(new java.awt.BasicStroke(s < 32 ? 4.2f : 3.2f));
        g.draw(Kit.round(18.5, 10, 27, 44, 6));
        return b;
    }

    /** Insets communs des pages. */
    static Kit.Stack column() { return new Kit.Stack().max(700).pad(36, 36, 40); }

    static JComponent head(String title, Runnable back) {
        Kit.Words w = new Kit.Words(title, Look.bold(30), Look.ink);
        if (back == null) return w;
        JComponent c = new JComponent() {
            @Override public void doLayout() {
                getComponent(0).setBounds(-8, 1, 40, 40);
                getComponent(1).setBounds(44, 0, getWidth() - 44, getHeight());
            }
            @Override public Dimension getPreferredSize() { return new Dimension(300, 42); }
            @Override public Insets getInsets() { return new Insets(0, 0, 0, 0); }
        };
        c.add(new Kit.Dot(Icon.BACK, t("Back"), back));
        c.add(w);
        return c;
    }
}
