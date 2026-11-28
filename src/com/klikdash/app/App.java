package com.klikdash.app;

import android.app.Application;

/** Titik awal proses: samakan density di Android 4.x agar UI sama proporsi dengan desain asli. */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Compat.legacyDensity(getResources());
    }
}
