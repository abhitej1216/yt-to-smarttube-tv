package com.yt2smarttube.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

public final class Prefs {

    private static final String PREF_NAME = "yt2smarttube_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_SHORTCUT_MODE = "shortcut_mode";
    private static final String KEY_CUSTOM_KEYCODE = "custom_keycode";
    private static final String KEY_BANNER_DURATION = "banner_duration_sec";

    public static final int SHORTCUT_HOLD_BACK = 0;
    public static final int SHORTCUT_MENU = 1;
    public static final int SHORTCUT_INFO = 2;
    public static final int SHORTCUT_RED = 3;
    public static final int SHORTCUT_BLUE = 4;
    public static final int SHORTCUT_DOUBLE_MUTE = 5;
    public static final int SHORTCUT_CUSTOM = 6;

    private Prefs() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getShortcutMode(Context context) {
        return prefs(context).getInt(KEY_SHORTCUT_MODE, SHORTCUT_HOLD_BACK);
    }

    public static void setShortcutMode(Context context, int mode) {
        prefs(context).edit().putInt(KEY_SHORTCUT_MODE, mode).apply();
    }

    public static int getCustomKeyCode(Context context) {
        return prefs(context).getInt(KEY_CUSTOM_KEYCODE, KeyEvent.KEYCODE_MENU);
    }

    public static void setCustomKeyCode(Context context, int keyCode) {
        prefs(context).edit()
                .putInt(KEY_CUSTOM_KEYCODE, keyCode)
                .putInt(KEY_SHORTCUT_MODE, SHORTCUT_CUSTOM)
                .apply();
    }

    public static int getBannerDurationSec(Context context) {
        return prefs(context).getInt(KEY_BANNER_DURATION, 12);
    }

    public static void setBannerDurationSec(Context context, int seconds) {
        prefs(context).edit().putInt(KEY_BANNER_DURATION, seconds).apply();
    }

    public static String getShortcutLabel(Context context) {
        int mode = getShortcutMode(context);
        switch (mode) {
            case SHORTCUT_HOLD_BACK:
                return "Hold BACK (0.45s)";
            case SHORTCUT_MENU:
                return "Press MENU";
            case SHORTCUT_INFO:
                return "Press INFO";
            case SHORTCUT_RED:
                return "Press RED";
            case SHORTCUT_BLUE:
                return "Press BLUE";
            case SHORTCUT_DOUBLE_MUTE:
                return "Double-press MUTE";
            case SHORTCUT_CUSTOM:
                return "Press " + formatKeyName(getCustomKeyCode(context));
            default:
                return "Hold BACK (0.45s)";
        }
    }

    public static String getShortcutShortHint(Context context) {
        int mode = getShortcutMode(context);
        switch (mode) {
            case SHORTCUT_HOLD_BACK:
                return "Hold BACK";
            case SHORTCUT_MENU:
                return "Press MENU";
            case SHORTCUT_INFO:
                return "Press INFO";
            case SHORTCUT_RED:
                return "Press RED";
            case SHORTCUT_BLUE:
                return "Press BLUE";
            case SHORTCUT_DOUBLE_MUTE:
                return "2x MUTE";
            case SHORTCUT_CUSTOM:
                return "Press " + formatKeyName(getCustomKeyCode(context));
            default:
                return "Hold BACK";
        }
    }

    public static String formatKeyName(int keyCode) {
        String raw = KeyEvent.keyCodeToString(keyCode);
        if (raw.startsWith("KEYCODE_")) {
            raw = raw.substring("KEYCODE_".length());
        }
        return raw.replace('_', ' ');
    }
}
