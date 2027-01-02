package app.socle;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/** Couleurs et polices, les mêmes que sur Android. */
final class Look {
    static final int SYSTEM = 0, LIGHT = 1, DARK = 2;
    static final int GREEN = 0, BLUE = 1, VIOLET = 2;

    static boolean dark;
    static Color bg, side, surface, ink, muted, line, accent, onAccent, tint, warn, warnTint;
    private static Font regular, semibold, bold;

    private Look() { }

    static void set(int theme, int color) {
        dark = theme == DARK || theme == SYSTEM && systemDark();
        bg = new Color(dark ? 0x0E1312 : 0xF3F6F5);
        side = new Color(dark ? 0x121918 : 0xFAFCFB);
        surface = new Color(dark ? 0x182020 : 0xFFFFFF);
        ink = new Color(dark ? 0xEAF1EE : 0x13201C);
        muted = new Color(dark ? 0x9BABA5 : 0x566762);
        line = new Color(dark ? 0x283331 : 0xDFE6E3);
        warn = new Color(dark ? 0xF2B867 : 0x8F5200);
        warnTint = new Color(dark ? 0x2E2618 : 0xFBF0DD);
        accent = accent(color);
        onAccent = new Color(!dark ? 0xFFFFFF : color == BLUE ? 0x0A2347 : color == VIOLET ? 0x24124F : 0x06281E);
        tint = new Color(color == BLUE ? dark ? 0x1A2C4A : 0xDFEAFA : color == VIOLET ? dark ? 0x2C2349 : 0xEAE4FA : dark ? 0x173A30 : 0xDDF0E9);
    }

    static Color accent(int c) {
        return new Color(c == BLUE ? dark ? 0x8DB8FF : 0x1B62C4 : c == VIOLET ? dark ? 0xBBA6FF : 0x6B4BC8 : dark ? 0x63D8B0 : 0x0A7A5C);
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static Color fade(Color c, int alpha) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha); }

    /** Windows garde ce choix dans le registre. */
    private static boolean systemDark() {
        if (!System.getProperty("os.name").startsWith("Windows")) return true;
        try {
            Process p = new ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme")
                    .redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String l; (l = r.readLine()) != null; ) if (l.contains("AppsUseLightTheme")) return l.trim().endsWith("0x0");
            }
        } catch (IOException e) {
            // Réglage illisible : on garde le clair, comme Windows.
        }
        return false;
    }

    static Font font(float size) { return (regular == null ? regular = load("regular") : regular).deriveFont(size); }
    static Font semi(float size) { return (semibold == null ? semibold = load("semibold") : semibold).deriveFont(size); }
    static Font bold(float size) { return (bold == null ? bold = load("bold") : bold).deriveFont(size); }

    private static Font load(String name) {
        try (InputStream in = Look.class.getResourceAsStream("/" + name + ".ttf")) {
            Font f = Font.createFont(Font.TRUETYPE_FONT, in);
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f);
            return f;
        } catch (IOException | FontFormatException e) {
            return new Font(Font.SANS_SERIF, name.equals("regular") ? Font.PLAIN : Font.BOLD, 14);
        }
    }
}
