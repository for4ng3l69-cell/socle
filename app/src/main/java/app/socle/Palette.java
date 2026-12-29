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
        accent = c.getColor(R.color.accent);
        surface = dark ? 0xFF182020 : 0xFFFFFFFF;
        ink = dark ? 0xFFEAF1EE : 0xFF13201C;
        muted = dark ? 0xFF9BABA5 : 0xFF566762;
        line = dark ? 0xFF283331 : 0xFFDFE6E3;
        onAccent = dark ? 0xFF06281E : 0xFFFFFFFF;
        tint = dark ? 0xFF173A30 : 0xFFDDF0E9;
        warn = dark ? 0xFFF2B867 : 0xFF8F5200;
    }
}
