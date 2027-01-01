package app.volet;

import android.content.Context;

/** What can be changed on the lock screen. Each choice is kept under its key, by its place in the list. */
final class Skin {
    static final class Choice {
        final String key;
        final int title, start;
        final int[] labels;

        Choice(String key, int title, int start, int... labels) {
            this.key = key;
            this.title = title;
            this.start = start;
            this.labels = labels;
        }

        int of(Context c) {
            int v = Prefs.of(c).getInt(key, start);
            return v < 0 || v >= labels.length ? start : v;
        }
    }

    static final class Flag {
        final String key;
        final int title;
        final boolean start;

        Flag(String key, int title, boolean start) {
            this.key = key;
            this.title = title;
            this.start = start;
        }

        boolean on(Context c) { return Prefs.of(c).getBoolean(key, start); }
    }

    /** A number between two bounds, in percent unless told otherwise. */
    static final class Level {
        final String key;
        final int title, min, max, start;

        Level(String key, int title, int min, int max, int start) {
            this.key = key;
            this.title = title;
            this.min = min;
            this.max = max;
            this.start = start;
        }

        int of(Context c) { return Math.max(min, Math.min(max, Prefs.of(c).getInt(key, start))); }
    }

    // Background
    static final Level PHOTO_BLUR = new Level("lockPhotoBlur", R.string.photo_blur, 0, 100, 0);
    static final Level DARKEN = new Level("lockDarken", R.string.darken, 0, 80, 0);
    static final Flag MOVING = new Flag("lockMoving", R.string.moving, true);

    // Clock
    static final int LINE = 0, STACK = 1, HANDS = 2, NO_CLOCK = 3;
    static final Choice CLOCK = new Choice("lockClock", R.string.lock_clock, STACK, R.string.clock_line, R.string.clock_stack, R.string.clock_hands, R.string.clock_none);
    static final Choice FONT = new Choice("lockFont", R.string.font, 0, R.string.font_thin, R.string.font_bold, R.string.font_narrow,
            R.string.font_serif, R.string.font_mono, R.string.font_hand);
    static final Choice CLOCK_COLOR = new Choice("lockClockColor", R.string.clock_color, 0, R.string.white, R.string.accent, R.string.gold,
            R.string.pink, R.string.sky, R.string.mint);
    static final int[] CLOCK_COLORS = {0xFFFFFFFF, 0, 0xFFFFD27A, 0xFFFFB3D1, 0xFF9FD8FF, 0xFFA8F0CF};
    static final Level CLOCK_SIZE = new Level("lockClockSize", R.string.clock_size, 60, 130, 100);
    static final Choice PLACE = new Choice("lockPlace", R.string.clock_place, 0, R.string.place_top, R.string.place_middle);
    static final Flag DATE = new Flag("lockDate", R.string.show_date, true);
    static final Flag BATTERY = new Flag("lockBattery", R.string.show_battery, true);
    /** The owner's own words, under the clock. */
    static final String WORDS = "lockWords";

    // What else is there
    static final Flag NOTICES = new Flag("lockNotices", R.string.show_notices, true);
    static final Flag DETAILS = new Flag("lockDetails", R.string.lock_details, false);
    static final Flag MUSIC = new Flag("lockMusic", R.string.show_music, true);
    static final Flag HINT = new Flag("lockHint", R.string.show_hint, true);
    private static final int[] SHORTCUTS = {R.string.nothing, R.string.torch, R.string.camera, R.string.vibration, R.string.dnd};
    static final int NOTHING = 0, TORCH = 1, CAMERA = 2, VIBRATION = 3, DND = 4;
    static final Choice LEFT = new Choice("lockLeft", R.string.shortcut_left, TORCH, SHORTCUTS);
    static final Choice RIGHT = new Choice("lockRight", R.string.shortcut_right, CAMERA, SHORTCUTS);

    // Keys and pattern
    static final int ROUND = 0, SOFT = 1, OUTLINE = 2, BARE = 3;
    static final Choice SHAPE = new Choice("lockShape", R.string.key_shape, ROUND, R.string.shape_round, R.string.shape_soft, R.string.shape_outline, R.string.shape_bare);
    static final int WAVE = 0, GLOW = 1, JUMP = 2, STILL = 3;
    static final Choice PRESS = new Choice("lockPress", R.string.key_press, WAVE, R.string.press_wave, R.string.press_glow, R.string.press_jump, R.string.press_none);
    static final Choice AUTO = new Choice("lockAuto", R.string.auto_code, 0, R.string.auto_never, R.string.auto_four, R.string.auto_six);
    static final Flag SHUFFLE = new Flag("lockShuffle", R.string.shuffle, false);
    static final Flag HIDE_LINE = new Flag("lockHideLine", R.string.hide_line, false);
    static final Flag BUZZ = new Flag("lockBuzz", R.string.buzz, true);

    // Movement
    static final int RISE = 0, ZOOM = 1, FADE = 2, NONE = 3;
    static final Choice WAKE = new Choice("lockWake", R.string.wake_motion, RISE, R.string.wake_rise, R.string.wake_zoom, R.string.wake_fade, R.string.wake_none);
    static final int CIRCLE = 0, SLIDE = 1, DISSOLVE = 2, THROUGH = 3, CURTAIN = 4;
    static final Choice LEAVE = new Choice("lockLeave", R.string.leave_motion, CIRCLE, R.string.leave_circle, R.string.leave_slide,
            R.string.leave_fade, R.string.leave_zoom, R.string.leave_curtain);
    static final Choice SPEED = new Choice("lockSpeed", R.string.speed, 1, R.string.speed_slow, R.string.speed_normal, R.string.speed_fast);
    static final float[] SPEEDS = {1.6f, 1, .6f};

    // Behavior
    static final Flag DIRECT = new Flag("lockDirect", R.string.direct, false);
    static final Flag DOUBLE_TAP = new Flag("lockDoubleTap", R.string.double_tap, true);
    static final Flag AOD = new Flag("lockAod", R.string.keep_aod, false);

    final int clock, clockColor, place, left, right, shape, press, wake, leave, auto, font;
    final boolean moving, date, battery, notices, music, hint, shuffle, hideLine, buzz, doubleTap;
    final float clockSize, speed;
    final String words;

    Skin(Context c) {
        clock = CLOCK.of(c);
        font = FONT.of(c);
        int color = CLOCK_COLOR.of(c);
        clockColor = color == 1 ? Prefs.COLORS[Prefs.color(c)] : CLOCK_COLORS[color];
        place = PLACE.of(c);
        left = LEFT.of(c);
        right = RIGHT.of(c);
        shape = SHAPE.of(c);
        press = PRESS.of(c);
        wake = WAKE.of(c);
        leave = LEAVE.of(c);
        auto = new int[]{0, 4, 6}[AUTO.of(c)];
        moving = MOVING.on(c);
        date = DATE.on(c);
        battery = BATTERY.on(c);
        notices = NOTICES.on(c);
        music = MUSIC.on(c);
        hint = HINT.on(c);
        shuffle = SHUFFLE.on(c);
        hideLine = HIDE_LINE.on(c);
        buzz = BUZZ.on(c);
        doubleTap = DOUBLE_TAP.on(c);
        clockSize = CLOCK_SIZE.of(c) / 100f;
        speed = SPEEDS[SPEED.of(c)];
        words = Prefs.of(c).getString(WORDS, "").trim();
    }
}
