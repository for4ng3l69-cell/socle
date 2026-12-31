package app.maree;

import android.content.pm.LauncherActivityInfo;
import android.graphics.Bitmap;

/** Une appli installée. */
final class App {
    String key, label, sort;
    LauncherActivityInfo info;
    /** Icône prête à dessiner, null tant qu'elle se prépare. */
    volatile Bitmap icon;
    /** Couleur dominante de l'icône. */
    volatile int color = 0xFF8A9599;
    /** Couleur de l'écran de démarrage de l'appli, 0 tant qu'on ne la connaît pas. */
    volatile int splash;
    boolean mine = true;

    String pkg() { return info == null ? key.split("/")[0] : info.getComponentName().getPackageName(); }

    char letter() {
        char c = sort.isEmpty() ? '#' : Character.toUpperCase(sort.charAt(0));
        return c >= 'A' && c <= 'Z' ? c : '#';
    }
}
