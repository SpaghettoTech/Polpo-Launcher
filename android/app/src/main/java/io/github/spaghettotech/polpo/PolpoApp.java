package io.github.spaghettotech.polpo;

import android.app.Application;
import android.content.Context;

/** First code of the process: runs before any screen or service reads the settings. */
public final class PolpoApp extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        SettingsBackup.finish(this);
    }
}
