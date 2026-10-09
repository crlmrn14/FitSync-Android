package com.example.fitsync.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Remembers which account has finished the emailed-code step on this phone.
 * A saved Firebase session only counts as "logged in" while this matches (see AuthRepository.isLoggedIn),
 * so quitting the app on the code screen can never skip the code.
 */
public final class OtpGate {

    private OtpGate() { }

    private static final String PREFS = "fitsync_otp";
    private static final String KEY = "verified_uid";

    private static SharedPreferences prefs() {
        Context app = FirebaseApp.getInstance().getApplicationContext();
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Call after the code was accepted (login) or the account was created (registration). */
    public static void markVerified() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) prefs().edit().putString(KEY, user.getUid()).apply();
    }

    /** Call on password sign-in (code still pending) and on logout. */
    public static void clear() {
        prefs().edit().remove(KEY).apply();
    }

    public static boolean isVerified() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user != null && user.getUid().equals(prefs().getString(KEY, null));
    }
}
