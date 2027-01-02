package app.socle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Icônes au trait, sur une grille de 24. */
final class Icon {
    static final String HOME = "M8.5,2.5h7a2,2 0 0 1 2,2v15a2,2 0 0 1 -2,2h-7a2,2 0 0 1 -2,-2v-15a2,2 0 0 1 2,-2zM10.5,18.5h3";
    static final String SAVE = "M12,3.5v10M8,9.5l4,4l4,-4M4.5,15.5v3a2,2 0 0 0 2,2h11a2,2 0 0 0 2,-2v-3";
    static final String CHECK = "M12,3l7.5,2.8v5.7c0,0 0,0 0,0a10,10 0 0 1 -7.5,9.3a10,10 0 0 1 -7.5,-9.3v-5.7zM8.5,12l2.5,2.5l4.5,-5";
    static final String SETTINGS = "M4,7.5h8M18,7.5h2M4,16.5h2M12,16.5h8M12,7.5a3,3 0 1 0 6,0a3,3 0 1 0 -6,0M6,16.5a3,3 0 1 0 6,0a3,3 0 1 0 -6,0";
    static final String BACK = "M14.5,5.5l-6.5,6.5l6.5,6.5";
    static final String NEXT = "M9.5,6l6,6l-6,6";
    static final String DONE = "M5,12.5l4.5,4.5l9.5,-10";
    static final String FIND = "M4.5,10.5a6,6 0 1 0 12,0a6,6 0 1 0 -12,0M15,15l5,5";
    static final String CLOSE = "M6.5,6.5l11,11M17.5,6.5l-11,11";
    /** Dans l'ordre des constantes de {@link Guide}. */
    static final String[] STEPS = {SAVE,
            "M6,4.5h12a1.5,1.5 0 0 1 1.5,1.5v8.5h-15v-8.5a1.5,1.5 0 0 1 1.5,-1.5zM2.5,18.5h19",
            "M6.5,10.5h11a1.5,1.5 0 0 1 1.5,1.5v7a1.5,1.5 0 0 1 -1.5,1.5h-11a1.5,1.5 0 0 1 -1.5,-1.5v-7a1.5,1.5 0 0 1 1.5,-1.5zM8,10.5v-3a4,4 0 0 1 7.6,-1.7M12,14.5v2",
            "M8,2.5h6a2,2 0 0 1 2,2v15a2,2 0 0 1 -2,2h-6a2,2 0 0 1 -2,-2v-15a2,2 0 0 1 2,-2zM19,6v3M19,12v2.5",
            "M13,2.5l-8,11h6l-1,8l8,-11h-6z", HOME,
            "M12,3.5a8.5,8.5 0 1 0 0,17a8.5,8.5 0 1 0 0,-17M12,7.5v5l3,2",
            "M7,2.5h7l4.5,4.5v12.5a2,2 0 0 1 -2,2h-9.5a2,2 0 0 1 -2,-2v-15a2,2 0 0 1 2,-2zM13.5,3v4.5h4.5"};

    private static final Map<String, Path2D> CACHE = new HashMap<>();
    private static final Pattern PART = Pattern.compile("[A-Za-z]|-?\\d*\\.?\\d+");

    private Icon() { }

    static void draw(Graphics2D g, String data, double x, double y, double size, Color c) {
        AffineTransform keep = g.getTransform();
        g.translate(x, y);
        g.scale(size / 24, size / 24);
        g.setColor(c);
        g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(CACHE.computeIfAbsent(data, Icon::parse));
        g.setTransform(keep);
    }

    static Path2D parse(String d) {
        Path2D p = new Path2D.Double();
        Matcher m = PART.matcher(d);
        double x = 0, y = 0, sx = 0, sy = 0;
        char op = 0;
        double[] a = new double[7];
        int n = 0;
        while (m.find()) {
            char c = m.group().charAt(0);
            if (Character.isLetter(c)) {
                op = c;
                n = 0;
                if (c == 'z') { p.closePath(); x = sx; y = sy; }
                continue;
            }
            a[n++] = Double.parseDouble(m.group());
            switch (op) {
                case 'M': if (n == 2) { n = 0; p.moveTo(sx = x = a[0], sy = y = a[1]); } break;
                case 'l': if (n == 2) { n = 0; p.lineTo(x += a[0], y += a[1]); } break;
                case 'h': n = 0; p.lineTo(x += a[0], y); break;
                case 'v': n = 0; p.lineTo(x, y += a[0]); break;
                case 'c': if (n == 6) { n = 0; p.curveTo(x + a[0], y + a[1], x + a[2], y + a[3], x += a[4], y += a[5]); } break;
                case 'a': if (n == 7) { n = 0; arc(p, x, y, a[0], a[3] != 0, a[4] != 0, x += a[5], y += a[6]); } break;
                default: throw new IllegalArgumentException(d);
            }
        }
        return p;
    }

    /** Arc de cercle façon SVG. */
    private static void arc(Path2D p, double x0, double y0, double r, boolean large, boolean sweep, double x1, double y1) {
        double dx = (x1 - x0) / 2, dy = (y1 - y0) / 2, h = Math.hypot(dx, dy);
        r = Math.max(r, h);
        double k = Math.sqrt(Math.max(0, r * r - h * h)) / h * (large == sweep ? -1 : 1);
        double cx = (x0 + x1) / 2 - dy * k, cy = (y0 + y1) / 2 + dx * k;
        double from = Math.toDegrees(Math.atan2(cy - y0, x0 - cx)), to = Math.toDegrees(Math.atan2(cy - y1, x1 - cx));
        double turn = to - from;
        if (sweep) while (turn > 0) turn -= 360; else while (turn < 0) turn += 360;
        p.append(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, from, turn, Arc2D.OPEN), true);
    }
}
