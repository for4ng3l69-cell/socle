package app.socle;

import android.content.Context;
import android.content.res.Configuration;

final class Palette {
    final boolean dark;
    final int bg, surface, ink, muted, line, accent, onAccent, tint, warn;

    Palette(Context c) {
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        bg = c.getColor(R.color.bg);
        int k = Settings.color(c);
        if (k == Settings.DYNAMIC && android.os.Build.VERSION.SDK_INT >= 31) {
            accent = c.getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
            onAccent = dark ? c.getColor(android.R.color.system_accent1_800) : 0xFFFFFFFF;
            tint = c.getColor(dark ? android.R.color.system_accent2_800 : android.R.color.system_accent2_100);
        } else {
            accent = c.getColor(accentOf(k));
            onAccent = !dark ? 0xFFFFFFFF : k == Settings.BLUE ? 0xFF0A2347 : k == Settings.VIOLET ? 0xFF24124F : 0xFF06281E;
            tint = k == Settings.BLUE ? dark ? 0xFF1A2C4A : 0xFFDFEAFA : k == Settings.VIOLET ? dark ? 0xFF2C2349 : 0xFFEAE4FA
                    : dark ? 0xFF173A30 : 0xFFDDF0E9;
        }
        surface = dark ? 0xFF182020 : 0xFFFFFFFF;
        ink = dark ? 0xFFEAF1EE : 0xFF13201C;
        muted = dark ? 0xFF9BABA5 : 0xFF566762;
        line = dark ? 0xFF283331 : 0xFFDFE6E3;
        warn = dark ? 0xFFF2B867 : 0xFF8F5200;
    }

    static int accentOf(int color) {
        return color == Settings.BLUE ? R.color.blue : color == Settings.VIOLET ? R.color.violet : R.color.accent;
    }

    /** Pour que les boîtes de dialogue suivent aussi la couleur choisie. */
    static int style(int color) {
        return color == Settings.BLUE ? R.style.Blue : color == Settings.VIOLET ? R.style.Violet
                : color == Settings.DYNAMIC ? R.style.Dynamic : R.style.Green;
    }
}
