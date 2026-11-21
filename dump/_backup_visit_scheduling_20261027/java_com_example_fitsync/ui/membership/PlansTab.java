package com.example.fitsync.ui.membership;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.HomeFragment;
import com.example.fitsync.ui.home.MemberMainActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Opens the Plans page (MembershipStatusFragment) when the PLANS tab of the bottom bar is picked.
 *
 * MemberMainActivity shows HomeFragment for any tab it does not know. This watches that screen's
 * fragments: when HomeFragment appears while PLANS is the selected tab, it is hidden at once and swapped
 * for the Plans page, so the dashboard never shows there. The floating QR button is hidden on Plans.
 * Installed once from FitSyncApp. If MemberMainActivity later opens MembershipStatusFragment for
 * R.id.nav_plans itself, this simply never triggers.
 */
public final class PlansTab {

    private PlansTab() { }

    public static void install(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
                if (activity instanceof MemberMainActivity) {
                    watch((FragmentActivity) activity);
                }
            }
            @Override public void onActivityStarted(@NonNull Activity activity) { }
            @Override public void onActivityResumed(@NonNull Activity activity) { }
            @Override public void onActivityPaused(@NonNull Activity activity) { }
            @Override public void onActivityStopped(@NonNull Activity activity) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle out) { }
            @Override public void onActivityDestroyed(@NonNull Activity activity) { }
        });
    }

    private static void watch(FragmentActivity activity) {
        activity.getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                      @NonNull View v, @Nullable Bundle state) {
                        if (f instanceof MembershipStatusFragment) {
                            setScanButton(activity, View.GONE);
                            return;
                        }
                        if (!(f instanceof HomeFragment) || !plansSelected(activity)) return;
                        v.setVisibility(View.INVISIBLE);            // never flash the dashboard
                        v.post(() -> {
                            if (fm.isStateSaved() || fm.isDestroyed() || !f.isAdded()) return;
                            if (!plansSelected(activity)) {         // user already moved on
                                v.setVisibility(View.VISIBLE);
                                return;
                            }
                            fm.beginTransaction()
                                    .replace(R.id.fragmentContainer, new MembershipStatusFragment())
                                    .commit();
                        });
                    }
                }, false);
    }

    private static boolean plansSelected(Activity activity) {
        BottomNavigationView nav = activity.findViewById(R.id.bottomNav);
        return nav != null && nav.getSelectedItemId() == R.id.nav_plans;
    }

    private static void setScanButton(Activity activity, int visibility) {
        View scan = activity.findViewById(R.id.scanButton);
        if (scan != null) scan.setVisibility(visibility);
    }
}
