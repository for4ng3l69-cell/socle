package app.volet;

import android.provider.Settings;

/** The panel's buttons. {@code settings} is the screen a long press opens. */
enum Tile {
    WIFI(R.string.wifi, R.drawable.ic_wifi, Settings.ACTION_WIFI_SETTINGS),
    DATA(R.string.data, R.drawable.ic_data, Settings.ACTION_DATA_USAGE_SETTINGS),
    BLUETOOTH(R.string.bluetooth, R.drawable.ic_bluetooth, Settings.ACTION_BLUETOOTH_SETTINGS),
    DND(R.string.dnd, R.drawable.ic_dnd, "android.settings.ZEN_MODE_SETTINGS"),
    TORCH(R.string.torch, R.drawable.ic_torch, null),
    AIRPLANE(R.string.airplane, R.drawable.ic_airplane, Settings.ACTION_AIRPLANE_MODE_SETTINGS),
    ROTATION(R.string.rotation, R.drawable.ic_rotation, Settings.ACTION_DISPLAY_SETTINGS),
    DARK(R.string.dark, R.drawable.ic_dark, Settings.ACTION_DISPLAY_SETTINGS),
    VIBRATION(R.string.vibration, R.drawable.ic_vibration, Settings.ACTION_SOUND_SETTINGS),
    LOCATION(R.string.location, R.drawable.ic_location, Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    SAVER(R.string.saver, R.drawable.ic_saver, Settings.ACTION_BATTERY_SAVER_SETTINGS),
    NFC(R.string.nfc, R.drawable.ic_nfc, Settings.ACTION_NFC_SETTINGS),
    HOTSPOT(R.string.hotspot, R.drawable.ic_hotspot, "android.settings.TETHER_SETTINGS"),
    SCREENSHOT(R.string.screenshot, R.drawable.ic_screenshot, null),
    LOCK(R.string.lock, R.drawable.ic_lock, null),
    POWER(R.string.power, R.drawable.ic_power, null);

    static final Tile[] WIDE = {WIFI, DATA, BLUETOOTH, DND};
    static final Tile[] ROUND = {TORCH, AIRPLANE, ROTATION, DARK, VIBRATION, LOCATION, SAVER, NFC,
            HOTSPOT, SCREENSHOT, LOCK, POWER};

    final int label, icon;
    final String settings;

    Tile(int label, int icon, String settings) {
        this.label = label;
        this.icon = icon;
        this.settings = settings;
    }

    /** The shell commands that switch this tile, best first; none if it doesn't go through Shizuku. */
    String[][] commands(boolean on) {
        String enable = on ? "enable" : "disable";
        switch (this) {
            case WIFI: return new String[][]{{"cmd", "wifi", "set-wifi-enabled", on ? "enabled" : "disabled"}, {"svc", "wifi", enable}};
            case DATA: return new String[][]{{"svc", "data", enable}};
            case BLUETOOTH: return new String[][]{{"cmd", "bluetooth_manager", enable}, {"svc", "bluetooth", enable}};
            case DND: return new String[][]{{"cmd", "notification", "set_dnd", on ? "priority" : "off"}};
            case AIRPLANE: return new String[][]{{"cmd", "connectivity", "airplane-mode", enable}};
            case ROTATION: return new String[][]{{"settings", "put", "system", "accelerometer_rotation", on ? "1" : "0"}};
            case DARK: return new String[][]{{"cmd", "uimode", "night", on ? "yes" : "no"}};
            case LOCATION: return new String[][]{{"cmd", "location", "set-location-enabled", String.valueOf(on)}};
            case SAVER: return new String[][]{{"cmd", "power", "set-mode", on ? "1" : "0"}};
            case NFC: return new String[][]{{"svc", "nfc", enable}};
            default: return new String[0][];
        }
    }
}
