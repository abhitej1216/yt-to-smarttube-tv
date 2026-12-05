package com.yt2smarttube.tv;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public class BridgeAccessibilityService extends AccessibilityService {

    private static final long HOLD_BACK_MS = 450L;
    private static final long DOUBLE_TAP_MUTE_MS = 450L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean backDownActive = false;
    private boolean backTriggeredLongPress = false;
    private long lastMuteDownElapsed = 0L;
    private boolean customKeyConsumedDown = false;

    private final Runnable backHoldRunnable = () -> {
        if (backDownActive) {
            backTriggeredLongPress = true;
            PlaybackTracker.get(BridgeAccessibilityService.this).triggerOpenInSmartTube();
        }
    };

    public static boolean isEnabled(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (enabled == null || enabled.isEmpty()) {
            return false;
        }
        String component = new ComponentName(context, BridgeAccessibilityService.class).flattenToString();
        String shortComponent = new ComponentName(context, BridgeAccessibilityService.class).flattenToShortString();
        return enabled.contains(component) || enabled.contains(shortComponent);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(info);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null) {
            PlaybackTracker.get(this).onForegroundPackageChanged(event.getPackageName().toString());
        }
    }

    @Override
    public void onInterrupt() {
        cancelBackHold();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }

        PlaybackTracker tracker = PlaybackTracker.get(this);
        if (!tracker.isYouTubeActiveWithVideo()) {
            if (backDownActive && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                cancelBackHold();
            }
            return false;
        }

        int mode = Prefs.getShortcutMode(this);
        int keyCode = event.getKeyCode();

        if (mode == Prefs.SHORTCUT_HOLD_BACK) {
            return handleHoldBack(event, keyCode);
        }
        if (mode == Prefs.SHORTCUT_DOUBLE_MUTE) {
            return handleDoubleMute(event, keyCode, tracker);
        }

        int targetKey = resolveSingleKeyCode(mode);
        if (keyCode == targetKey) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    customKeyConsumedDown = true;
                    tracker.triggerOpenInSmartTube();
                }
                return true;
            } else if (event.getAction() == KeyEvent.ACTION_UP && customKeyConsumedDown) {
                customKeyConsumedDown = false;
                return true;
            }
        }
        return false;
    }

    private boolean handleHoldBack(KeyEvent event, int keyCode) {
        if (keyCode != KeyEvent.KEYCODE_BACK) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                backDownActive = true;
                backTriggeredLongPress = false;
                mainHandler.removeCallbacks(backHoldRunnable);
                mainHandler.postDelayed(backHoldRunnable, HOLD_BACK_MS);
            }
            return true;
        } else if (event.getAction() == KeyEvent.ACTION_UP) {
            boolean wasActive = backDownActive;
            boolean triggered = backTriggeredLongPress;
            cancelBackHold();
            if (wasActive && !triggered) {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
            return wasActive;
        }
        return false;
    }

    private boolean handleDoubleMute(KeyEvent event, int keyCode, PlaybackTracker tracker) {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_MUTE) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastMuteDownElapsed <= DOUBLE_TAP_MUTE_MS) {
                lastMuteDownElapsed = 0L;
                tracker.triggerOpenInSmartTube();
                return true;
            }
            lastMuteDownElapsed = now;
        }
        return false;
    }

    private int resolveSingleKeyCode(int mode) {
        switch (mode) {
            case Prefs.SHORTCUT_MENU:
                return KeyEvent.KEYCODE_MENU;
            case Prefs.SHORTCUT_INFO:
                return KeyEvent.KEYCODE_INFO;
            case Prefs.SHORTCUT_RED:
                return KeyEvent.KEYCODE_PROG_RED;
            case Prefs.SHORTCUT_BLUE:
                return KeyEvent.KEYCODE_PROG_BLUE;
            case Prefs.SHORTCUT_CUSTOM:
                return Prefs.getCustomKeyCode(this);
            default:
                return KeyEvent.KEYCODE_MENU;
        }
    }

    private void cancelBackHold() {
        backDownActive = false;
        backTriggeredLongPress = false;
        mainHandler.removeCallbacks(backHoldRunnable);
    }
}
