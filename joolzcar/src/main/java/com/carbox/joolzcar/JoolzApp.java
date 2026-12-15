package com.carbox.joolzcar;

import android.app.Application;

/** Temporary (12/2026): runs before any Activity, including MainActivity, so its checkpoint can catch a
 * crash that happens before MainActivity.onCreate() ever starts (no earlier logging has shown anything
 * across several launches). Remove once the open-on-launch crash is found. */
public class JoolzApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Prefs.init(this);
        Trace.checkpoint("Application.onCreate reached, " + About.version(this));
    }
}
