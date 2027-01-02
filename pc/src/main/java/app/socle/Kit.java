package app.socle;

import java.awt.AWTEvent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.RoundRectangle2D;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicTextFieldUI;

/** Composants dessinés pour Socle. */
final class Kit {
    private Kit() { }

    /** Hauteur qui dépend de la largeur accordée. */
    interface Tall { int tall(int width); }

    static int tall(Component c, int w) { return c instanceof Tall ? ((Tall) c).tall(w) : c.getPreferredSize().height; }

    static Graphics2D smooth(Graphics g) {
        Graphics2D x = (Graphics2D) g.create();
        x.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        x.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        x.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        x.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return x;
    }

    static RoundRectangle2D round(double x, double y, double w, double h, double r) { return new RoundRectangle2D.Double(x, y, w, h, 2 * r, 2 * r); }

    /** Texte coupé d'un « … » s'il dépasse. */
    static String cut(String s, Font f, Graphics2D g, double w) {
        if (f.getStringBounds(s, g.getFontRenderContext()).getWidth() <= w) return s;
        int n = s.length();
        while (n > 0 && f.getStringBounds(s.substring(0, n) + "…", g.getFontRenderContext()).getWidth() > w) n--;
        return s.substring(0, n).stripTrailing() + "…";
    }

    /** Empile ses éléments sur toute la largeur. */
    static class Stack extends JComponent implements Tall, Scrollable {
        private final List<Integer> gaps = new ArrayList<>();
        private Insets pad = new Insets(0, 0, 0, 0);
        private int max = Integer.MAX_VALUE;
        private boolean card;

        Stack pad(int top, int side, int bottom) { pad = new Insets(top, side, bottom, side); return this; }
        Stack max(int w) { max = w; return this; }
        Stack card() { card = true; return this; }

        <C extends JComponent> C add(C c, int gap) {
            gaps.add(gap);
            super.add(c);
            return c;
        }

        void clear() {
            gaps.clear();
            removeAll();
            again();
        }

        void again() { revalidate(); repaint(); }

        private int inner(int w) { return Math.max(1, Math.min(w - pad.left - pad.right, max)); }

        @Override public int tall(int w) { return place(w, false); }

        private int place(int w, boolean move) {
            int in = inner(w), x = pad.left + (w - pad.left - pad.right - in) / 2, y = pad.top;
            boolean first = true;
            for (int i = 0; i < getComponentCount(); i++) {
                Component c = getComponent(i);
                if (!c.isVisible()) continue;
                if (!first) y += gaps.get(i);
                first = false;
                int h = Kit.tall(c, in);
                if (move) c.setBounds(x, y, in, h);
                y += h;
            }
            return y + pad.bottom;
        }

        @Override public void doLayout() { place(getWidth(), true); }

        @Override public Dimension getPreferredSize() {
            int w = getParent() instanceof JViewport ? getParent().getWidth() : getWidth() > 0 ? getWidth() : 400;
            return new Dimension(w, tall(w));
        }

        @Override protected void paintComponent(Graphics g0) {
            if (!card) return;
            Graphics2D g = smooth(g0);
            g.setColor(Look.surface);
            g.fill(round(0, 0, getWidth(), getHeight(), 20));
            if (!Look.dark) {
                g.setColor(Look.line);
                g.setStroke(new BasicStroke(1));
                g.draw(round(.5, .5, getWidth() - 1, getHeight() - 1, 20));
            }
            g.dispose();
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 28; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height * 4 / 5; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** Texte qui va à la ligne. */
    static final class Words extends JComponent implements Tall {
        private String text;
        private final Font font;
        private Color color;
        private boolean center;

        Words(String text, Font font, Color color) { this.text = text; this.font = font; this.color = color; }
        Words center() { center = true; return this; }

        void say(String s, Color c) {
            if (s.equals(text) && c.equals(color)) return;
            text = s;
            color = c;
            revalidate();
            repaint();
        }

        String text() { return text; }

        @Override public int tall(int w) { return lines(null, w); }
        @Override public Dimension getPreferredSize() { return new Dimension(Math.max(1, getWidth()), tall(getWidth() > 0 ? getWidth() : 400)); }

        private int lines(Graphics2D g, int w) {
            java.awt.font.FontRenderContext f = new java.awt.font.FontRenderContext(null, true, true);
            float y = 0, step = font.getSize2D() * 1.38f;
            for (String part : text.split("\n", -1)) {
                if (part.isEmpty()) { y += step * .6f; continue; }
                AttributedString a = new AttributedString(part, Map.of(TextAttribute.FONT, font));
                LineBreakMeasurer m = new LineBreakMeasurer(a.getIterator(), f);
                while (m.getPosition() < part.length()) {
                    TextLayout l = m.nextLayout(Math.max(20, w));
                    if (g != null) l.draw(g, center ? (w - l.getAdvance()) / 2 : 0, y + step / 2 + font.getSize2D() * .34f);
                    y += step;
                }
            }
            return (int) Math.ceil(y);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            g.setColor(color);
            lines(g, getWidth());
            g.dispose();
        }

        @Override public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public AccessibleRole getAccessibleRole() { return AccessibleRole.LABEL; }
                @Override public String getAccessibleName() { return text; }
            };
            return accessibleContext;
        }
    }

    /** Base des boutons : survol et appui progressifs, cadre au clavier. */
    abstract static class Press extends JButton {
        private float over, down;
        private javax.swing.Timer clock;

        Press(String text, Runnable go) {
            super(text);
            setUI(new BasicButtonUI());
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setRolloverEnabled(true);
            if (go != null) addActionListener(e -> go.run());
            getModel().addChangeListener(e -> glide());
            getInputMap().put(javax.swing.KeyStroke.getKeyStroke("ENTER"), "pressed");
            getInputMap().put(javax.swing.KeyStroke.getKeyStroke("released ENTER"), "released");
        }

        private void glide() {
            if (clock == null) clock = new javax.swing.Timer(12, e -> {
                float a = getModel().isRollover() && isEnabled() ? 1 : 0, b = getModel().isArmed() && getModel().isPressed() ? 1 : 0;
                float k = Anim.on() ? .28f : 1;
                over += (a - over) * k;
                down += (b - down) * .4f;
                if (Math.abs(a - over) < .02f && Math.abs(b - down) < .02f) { over = a; down = b; clock.stop(); }
                repaint();
            });
            if (!clock.isRunning()) clock.start();
        }

        @Override protected final void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            if (!isEnabled()) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.45f));
            draw(g, over, Anim.on() ? down : 0);
            if (isFocusOwner() && ring) {
                g.setColor(Look.accent);
                g.setStroke(new BasicStroke(2));
                g.draw(round(1.5, 1.5, getWidth() - 3, getHeight() - 3, radius()));
            }
            g.dispose();
        }

        double radius() { return 14; }
        abstract void draw(Graphics2D g, float over, float down);
    }

    /** Le cadre de focus n'apparaît que si le clavier est utilisé. */
    static boolean ring;

    static void watchKeys() {
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED && ((KeyEvent) e).getKeyCode() == KeyEvent.VK_TAB) ring = true;
            if (e.getID() == MouseEvent.MOUSE_PRESSED) ring = false;
        }, AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK);
    }

    static final int MAIN = 0, SOFT = 1, LINK = 2;

    static final class Btn extends Press {
        private final int kind;

        Btn(String text, int kind, Runnable go) {
            super(text, go);
            this.kind = kind;
            setFont(Look.semi(15));
        }

        @Override public Dimension getPreferredSize() {
            int w = (int) getFont().getStringBounds(getText(), new java.awt.font.FontRenderContext(null, true, true)).getWidth();
            return new Dimension(w + (kind == LINK ? 24 : 52), kind == LINK ? 36 : 48);
        }

        @Override void draw(Graphics2D g, float over, float down) {
            double s = 1 - .03 * down, w = getWidth(), h = getHeight();
            g.translate(w * (1 - s) / 2, h * (1 - s) / 2);
            g.scale(s, s);
            Color ink = kind == MAIN ? Look.onAccent : Look.accent;
            if (kind == MAIN) g.setColor(Look.mix(Look.accent, Look.dark ? Color.WHITE : Color.BLACK, .12f * over));
            else if (kind == SOFT) g.setColor(Look.mix(Look.tint, Look.accent, .12f * over));
            else g.setColor(Look.fade(Look.accent, (int) (26 * over)));
            g.fill(round(0, 0, w, h, radius()));
            g.setFont(getFont());
            g.setColor(ink);
            String t = cut(getText(), getFont(), g, w - 16);
            double tw = getFont().getStringBounds(t, g.getFontRenderContext()).getWidth();
            g.drawString(t, (float) ((w - tw) / 2), (float) (h / 2 + getFont().getSize2D() * .34));
        }
    }

    /** Bouton rond avec une icône. */
    static final class Dot extends Press {
        private final String icon;

        Dot(String icon, String name, Runnable go) {
            super("", go);
            this.icon = icon;
            getAccessibleContext().setAccessibleName(name);
            setToolTipText(name);
            setPreferredSize(new Dimension(40, 40));
        }

        @Override double radius() { return 19; }
        @Override void draw(Graphics2D g, float over, float down) {
            g.setColor(Look.fade(Look.ink, (int) (24 * over)));
            g.fill(round(0, 0, getWidth(), getHeight(), getHeight() / 2.));
            Icon.draw(g, icon, (getWidth() - 22) / 2., (getHeight() - 22) / 2., 22, Look.ink);
        }
    }

    /** Ligne cliquable : titre, détail, valeur à droite. */
    static final class Row extends Press {
        private final String sub;
        private String value;
        private final boolean more;

        Row(String title, String sub, String value, Runnable go) {
            super(title, go);
            this.sub = sub;
            this.value = value;
            more = go != null;
            setPreferredSize(new Dimension(300, sub.isEmpty() ? 54 : 68));
            if (!more) { setFocusable(false); setRolloverEnabled(false); setCursor(Cursor.getDefaultCursor()); }
        }

        void value(String v) { value = v; repaint(); }

        @Override void draw(Graphics2D g, float over, float down) {
            int w = getWidth(), h = getHeight();
            if (more) {
                g.setColor(Look.fade(Look.ink, (int) (14 * over + 10 * down)));
                g.fill(round(6, 4, w - 12, h - 8, 12));
                Icon.draw(g, Icon.NEXT, w - 34 + 2 * over, h / 2. - 8, 16, Look.muted);
            }
            int right = w - (more ? 44 : 20);
            Font v = Look.font(14), t = Look.semi(15);
            if (!value.isEmpty()) {
                String s = cut(value, v, g, w * .5);
                double vw = v.getStringBounds(s, g.getFontRenderContext()).getWidth();
                g.setFont(v);
                g.setColor(Look.muted);
                g.drawString(s, (float) (right - vw), h / 2f + 5);
                right -= (int) vw + 16;
            }
            g.setFont(t);
            g.setColor(Look.ink);
            g.drawString(cut(getText(), t, g, right - 20), 20, sub.isEmpty() ? h / 2f + 5 : h / 2f - 5);
            if (sub.isEmpty()) return;
            g.setFont(Look.font(13));
            g.setColor(Look.muted);
            g.drawString(cut(sub, Look.font(13), g, right - 20), 20, h / 2f + 16);
        }
    }

    static final class Line extends JComponent {
        Line() { setPreferredSize(new Dimension(1, 1)); }
        @Override protected void paintComponent(Graphics g) { g.setColor(Look.line); g.fillRect(20, 0, getWidth() - 40, 1); }
    }

    /** Choix entre quelques mots, avec une pastille qui glisse. */
    static final class Seg extends JComponent {
        private final String[] names;
        private int at;
        private float shown;

        Seg(String[] names, int at, IntConsumer go) {
            this.names = names;
            shown = this.at = at;
            setPreferredSize(new Dimension(names.length * 110, 44));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { pick(Math.max(0, Math.min(names.length - 1, e.getX() * names.length / getWidth())), go); }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    int d = e.getKeyCode() == KeyEvent.VK_RIGHT ? 1 : e.getKeyCode() == KeyEvent.VK_LEFT ? -1 : 0;
                    if (d != 0 && Seg.this.at + d >= 0 && Seg.this.at + d < names.length) pick(Seg.this.at + d, go);
                }
            });
            FocusAdapter f = new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            };
            addFocusListener(f);
        }

        private void pick(int i, IntConsumer go) {
            requestFocusInWindow();
            if (i == at) return;
            float from = shown;
            at = i;
            Anim.run(220, t -> { shown = from + (at - from) * Anim.ease(t); repaint(); }, null);
            go.accept(i);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            double w = getWidth(), h = getHeight(), one = (w - 8) / names.length;
            g.setColor(Look.mix(Look.surface, Look.line, .6f));
            g.fill(round(0, 0, w, h, 14));
            g.setColor(Look.dark ? Look.tint : Color.WHITE);
            g.fill(round(4 + one * shown, 4, one, h - 8, 11));
            if (isFocusOwner() && ring) {
                g.setColor(Look.accent);
                g.setStroke(new BasicStroke(2));
                g.draw(round(1, 1, w - 2, h - 2, 14));
            }
            for (int i = 0; i < names.length; i++) {
                Font f = i == at ? Look.semi(14) : Look.font(14);
                String s = cut(names[i], f, g, one - 8);
                g.setFont(f);
                g.setColor(i == at ? Look.accent : Look.muted);
                g.drawString(s, (float) (4 + one * i + (one - f.getStringBounds(s, g.getFontRenderContext()).getWidth()) / 2), (float) h / 2 + 5);
            }
            g.dispose();
        }

        @Override public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public AccessibleRole getAccessibleRole() { return AccessibleRole.RADIO_BUTTON; }
                @Override public String getAccessibleName() { return names[at]; }
            };
            return accessibleContext;
        }
    }

    static final class Field extends JTextField {
        private final String hint;
        private final String icon;

        Field(String hint, String icon) {
            this.hint = hint;
            this.icon = icon;
            setUI(new BasicTextFieldUI());
            setOpaque(false);
            setFont(Look.font(16));
            setForeground(Look.ink);
            setCaretColor(Look.accent);
            setSelectionColor(Look.tint);
            setSelectedTextColor(Look.ink);
            setBorder(BorderFactory.createEmptyBorder(0, icon == null ? 18 : 48, 0, 18));
            setPreferredSize(new Dimension(300, 50));
            getAccessibleContext().setAccessibleName(hint);
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        void changed(Runnable go) {
            getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { go.run(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { go.run(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            g.setColor(Look.surface);
            g.fill(round(0, 0, getWidth(), getHeight(), 14));
            g.setColor(isFocusOwner() ? Look.accent : Look.line);
            g.setStroke(new BasicStroke(isFocusOwner() ? 1.8f : 1.2f));
            g.draw(round(1, 1, getWidth() - 2, getHeight() - 2, 13));
            if (icon != null) Icon.draw(g, icon, 16, getHeight() / 2. - 10, 20, Look.muted);
            if (getText().isEmpty()) {
                g.setFont(getFont());
                g.setColor(Look.muted);
                g.drawString(Kit.cut(hint, getFont(), g, getWidth() - getInsets().left - 18), getInsets().left, getHeight() / 2f + 5.5f);
            }
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** Zone qui défile, avec une barre fine. */
    static final class Scroll extends JScrollPane {
        Scroll(Component c) {
            super(c, VERTICAL_SCROLLBAR_ALWAYS, HORIZONTAL_SCROLLBAR_NEVER);
            setBorder(null);
            setOpaque(false);
            getViewport().setOpaque(false);
            JScrollBar b = getVerticalScrollBar();
            b.setOpaque(false);
            b.setUnitIncrement(28);
            b.setPreferredSize(new Dimension(12, 0));
            b.setUI(new BasicScrollBarUI() {
                @Override protected JButton createDecreaseButton(int o) { return none(); }
                @Override protected JButton createIncreaseButton(int o) { return none(); }
                private JButton none() {
                    JButton x = new JButton();
                    x.setPreferredSize(new Dimension(0, 0));
                    return x;
                }
                @Override protected Dimension getMinimumThumbSize() { return new Dimension(12, 44); }
                @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
                @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
                    if (r.height >= c.getHeight() - 4) return;
                    Graphics2D g = smooth(g0);
                    g.setColor(Look.fade(Look.muted, isDragging || isThumbRollover() ? 170 : 90));
                    g.fill(round(r.x + 3, r.y + 2, 6, r.height - 4, 3));
                    g.dispose();
                }
            });
        }
    }

    /** Éléments côte à côte, le premier prend la place qui reste. */
    static final class Side extends JComponent implements Tall {
        private final int gap;
        private final boolean even;

        Side(int gap, boolean even, JComponent... all) {
            this.gap = gap;
            this.even = even;
            for (JComponent c : all) add(c);
        }

        private int[] widths(int w) {
            int n = getComponentCount();
            int[] out = new int[n];
            int left = w - gap * (n - 1);
            if (even) {
                for (int i = 0; i < n; i++) out[i] = left / n;
                return out;
            }
            for (int i = 1; i < n; i++) left -= out[i] = getComponent(i).getPreferredSize().width;
            out[0] = Math.max(1, left);
            return out;
        }

        @Override public int tall(int w) {
            int[] s = widths(w);
            int h = 0;
            for (int i = 0; i < s.length; i++) h = Math.max(h, Kit.tall(getComponent(i), s[i]));
            return h;
        }

        @Override public Dimension getPreferredSize() { return new Dimension(300, tall(Math.max(300, getWidth()))); }

        @Override public void doLayout() {
            int[] s = widths(getWidth());
            int x = 0;
            for (int i = 0; i < s.length; i++) {
                int h = Kit.tall(getComponent(i), s[i]);
                getComponent(i).setBounds(x, (getHeight() - h) / 2, s[i], h);
                x += s[i] + gap;
            }
        }
    }

    /** Encadré de mise en garde. */
    static Stack notice(String text) {
        Stack s = new Stack() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                g.setColor(Look.warnTint);
                g.fill(round(0, 0, getWidth(), getHeight(), 14));
                g.dispose();
            }
        };
        s.pad(12, 16, 12);
        s.add(new Words(text, Look.font(14), Look.warn), 0);
        return s;
    }
}
