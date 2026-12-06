package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

final class WifiPicker {
    private static final long AUTO_DELAY_MS = 4000;

    static boolean shouldOpen(boolean saved, String ssid, long elapsedMs, boolean connected, boolean alreadyShown) {
        return saved && !ssid.isEmpty() && elapsedMs >= AUTO_DELAY_MS && !connected && !alreadyShown;
    }

    static boolean open(Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT >= 29 && launch(activity, requestCode, Settings.Panel.ACTION_WIFI)) return true;
        return launch(activity, requestCode, Settings.ACTION_WIFI_SETTINGS);
    }

    private static boolean launch(Activity activity, int requestCode, String action) {
        try {
            activity.startActivityForResult(new Intent(action), requestCode);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private WifiPicker() {}
}
