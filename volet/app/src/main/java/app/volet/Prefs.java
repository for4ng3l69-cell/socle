package app.volet;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final int[] COLORS = {0xFF1B6BFF, 0xFF12A150, 0xFFF06A1A, 0xFF7A5AF8};
    static final int MAX_BLUR = 50;

    private Prefs() {}

    static SharedPreferences of(Context c) { return c.getSharedPreferences("volet", Context.MODE_PRIVATE); }

    static boolean wholeWidth(Context c) { return of(c).getBoolean("whole", false); }
    /** Whether the left half opens Volet's notifications rather than the phone's. */
    static boolean notices(Context c) { return of(c).getBoolean("notices", true); }
    /** Blur radius in dp; 0 turns it off. */
    static int blur(Context c) { return of(c).getInt("blur", 30); }
    static boolean compatBlur(Context c) { return of(c).getBoolean("compat", false); }
    static int color(Context c) { return Math.floorMod(of(c).getInt("color", 0), COLORS.length); }
}
