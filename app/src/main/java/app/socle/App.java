package app.socle;

import android.app.Application;

/** Point d'entrée commun à l'interface, au service, au widget et aux alertes. */
public final class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Settings.loadLanguage(this);
    }
}
