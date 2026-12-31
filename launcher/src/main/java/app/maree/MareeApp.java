package app.maree;

import android.app.Application;

public final class MareeApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Prefs.load(this);
    }
}
