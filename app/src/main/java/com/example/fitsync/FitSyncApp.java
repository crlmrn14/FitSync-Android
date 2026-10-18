package com.example.fitsync;

import android.app.Application;

import com.example.fitsync.theme.AppSkin;

/** Starts the member-app theme (admin website > Appearance > Member app). */
public class FitSyncApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        AppSkin.init(this);
    }
}
