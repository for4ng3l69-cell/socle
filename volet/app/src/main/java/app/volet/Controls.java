package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.widget.Toast;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and changes the phone's settings. */
final class Controls {
    private static final Pattern SSID = Pattern.compile("connected to \"(.*?)\"", Pattern.CASE_INSENSITIVE);

    private final AccessibilityService c;
    private final AudioManager audio;
    private final CameraManager camera;
    private final CameraManager.TorchCallback torchWatch;
    private final int maxBrightness;
    private String torchId;
    private boolean torch;
    private String ssid = "";

    Controls(AccessibilityService service, Runnable changed) {
        c = service;
        audio = c.getSystemService(AudioManager.class);
        camera = c.getSystemService(CameraManager.class);
        int id = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android");
        int max = id == 0 ? 255 : Resources.getSystem().getInteger(id);
        maxBrightness = max > 1 ? max : 255;
        torchWatch = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String camera, boolean on) {
                if (camera.equals(torchId)) { torch = on; changed.run(); }
            }
        };
        if (has(PackageManager.FEATURE_CAMERA_FLASH)) {
            torchId = findTorch();
            if (torchId != null) camera.registerTorchCallback(torchWatch, Shell.MAIN);
        }
    }

    void close() { if (torchId != null) camera.unregisterTorchCallback(torchWatch); }

    private String findTorch() {
        try {
            for (String id : camera.getCameraIdList()) {
                CameraCharacteristics about = camera.getCameraCharacteristics(id);
                Integer side = about.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(about.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                        && side != null && side == CameraCharacteristics.LENS_FACING_BACK) return id;
            }
        } catch (CameraAccessException | RuntimeException ignored) { }
        return null;
    }

    private boolean has(String feature) { return c.getPackageManager().hasSystemFeature(feature); }

    boolean available(Tile t) {
        switch (t) {
            case TORCH: return torchId != null;
            case NFC: return has(PackageManager.FEATURE_NFC);
            case HOTSPOT: return has(PackageManager.FEATURE_WIFI);
            default: return true;
        }
    }

    boolean on(Tile t) {
        try {
            switch (t) {
                case WIFI: return c.getSystemService(WifiManager.class).isWifiEnabled();
                case DATA: return phone().getSimState() == TelephonyManager.SIM_STATE_READY && phone().isDataEnabled();
                case BLUETOOTH: {
                    BluetoothManager b = c.getSystemService(BluetoothManager.class);
                    return b != null && b.getAdapter() != null && b.getAdapter().isEnabled();
                }
                case DND: return Settings.Global.getInt(c.getContentResolver(), "zen_mode", 0) != 0;
                case TORCH: return torch;
                case AIRPLANE: return Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
                case ROTATION: return Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
                case DARK: return (c.getResources().getConfiguration().uiMode & 0x30) == 0x20;
                case VIBRATION: return audio.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE;
                case LOCATION: return c.getSystemService(LocationManager.class).isLocationEnabled();
                case SAVER: return c.getSystemService(PowerManager.class).isPowerSaveMode();
                case NFC: {
                    NfcAdapter nfc = NfcAdapter.getDefaultAdapter(c);
                    return nfc != null && nfc.isEnabled();
                }
                default: return false;
            }
        } catch (RuntimeException e) {
            return false;
        }
    }

    private TelephonyManager phone() { return c.getSystemService(TelephonyManager.class); }

    String detail(Tile t, boolean on) {
        if (on && t == Tile.WIFI && !ssid.isEmpty()) return ssid;
        if (on && t == Tile.DATA) {
            String name = phone().getNetworkOperatorName();
            if (name != null && !name.isEmpty()) return name;
        }
        return c.getString(on ? R.string.on : R.string.off);
    }

    /** Asks for the network's name, which Android otherwise ties to the location permission. */
    void refreshSsid(Runnable changed) {
        if (!Shell.ready()) { ssid = ""; return; }
        Shell.run(c, (ok, out) -> {
            String found = ok ? ssid(out) : "";
            if (!found.equals(ssid)) { ssid = found; changed.run(); }
        }, Setup.cmd("cmd", "wifi", "status"));
    }

    static String ssid(String status) {
        Matcher m = SSID.matcher(status);
        return m.find() ? m.group(1) : "";
    }

    /** Switches a tile. {@code failed} runs if the phone says no. */
    void set(Tile t, boolean on, Runnable failed) {
        if (t == Tile.TORCH) {
            try { camera.setTorchMode(torchId, on); } catch (CameraAccessException | RuntimeException e) { refuse(failed); }
            return;
        }
        if (t == Tile.VIBRATION) {
            try {
                audio.setRingerMode(on ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL);
            } catch (SecurityException e) { refuse(failed); }
            return;
        }
        if (t == Tile.ROTATION && Settings.System.canWrite(c)) {
            Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
            return;
        }
        // Android ignores this one without a word while charging.
        if (t == Tile.SAVER && on && c.getSystemService(BatteryManager.class).isCharging()) {
            toast(R.string.saver_charging);
            failed.run();
            return;
        }
        Shell.run(c, (ok, out) -> { if (!ok) refuse(failed); }, t.commands(on));
    }

    private void refuse(Runnable failed) {
        toast(R.string.refused);
        failed.run();
    }

    /** Without Shizuku, these tiles can only open the phone's own settings. */
    boolean blocked(Tile t) {
        return t.commands(true).length > 0 && !Shell.ready() && !(t == Tile.ROTATION && Settings.System.canWrite(c));
    }

    void toast(int text) { Toast.makeText(c, text, Toast.LENGTH_LONG).show(); }

    void open(String action) { open(new Intent(action)); }

    void open(Intent intent) {
        try {
            c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            c.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    // The eye sees dark steps better than bright ones, so the slider isn't linear.
    static float toSlider(float level) { return (float) Math.pow(Math.max(0, Math.min(1, level)), 1 / 2.2); }
    static float toLevel(float slider) { return (float) Math.pow(Math.max(0, Math.min(1, slider)), 2.2); }

    float brightness() {
        return toSlider(Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 0) / (float) maxBrightness);
    }

    void setBrightness(float slider) {
        if (!Settings.System.canWrite(c)) return;
        int value = Math.max(1, Math.round(toLevel(slider) * maxBrightness));
        Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, value);
    }

    boolean canSetBrightness() { return Settings.System.canWrite(c); }

    float volume() {
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    void setVolume(float v) {
        int level = Math.round(v * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (level == audio.getStreamVolume(AudioManager.STREAM_MUSIC)) return;
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0); } catch (SecurityException ignored) { }
    }

    int battery() { return c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); }

    /** The player that is playing, or else the most recent one; null if there is none. */
    MediaController player() {
        try {
            List<MediaController> all = c.getSystemService(MediaSessionManager.class)
                    .getActiveSessions(new ComponentName(c, NoticeListener.class));
            for (MediaController m : all) if (playing(m)) return m;
            for (MediaController m : all) if (m.getMetadata() != null) return m;
        } catch (SecurityException ignored) { }
        return null;
    }

    static boolean playing(MediaController m) {
        PlaybackState s = m == null ? null : m.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }
}
