package com.yt2smarttube.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

public final class OverlayManager {

    private final Context appContext;
    private final WindowManager windowManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private View overlayView;
    private TextView hintView;
    private TextView titleView;
    private TextView statusView;

    private final Runnable hideRunnable = this::hideNow;

    public OverlayManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.windowManager = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
    }

    public void showPrompt(String videoTitle, String statusText, boolean isReady) {
        mainHandler.post(() -> {
            if (!Settings.canDrawOverlays(appContext)) {
                return;
            }
            ensureViewAdded();
            if (overlayView == null) {
                return;
            }

            hintView.setText(Prefs.getShortcutShortHint(appContext) + " → Open in SmartTube");
            titleView.setText(videoTitle == null || videoTitle.isEmpty() ? "YouTube Video" : videoTitle);
            statusView.setText(statusText);
            statusView.setTextColor(isReady ? Color.parseColor("#4ADE80") : Color.parseColor("#FBBF24"));

            mainHandler.removeCallbacks(hideRunnable);
            int durationSec = Prefs.getBannerDurationSec(appContext);
            if (durationSec > 0) {
                mainHandler.postDelayed(hideRunnable, durationSec * 1000L);
            }
        });
    }

    public void updateStatus(String statusText, boolean isReady) {
        mainHandler.post(() -> {
            if (overlayView == null || statusView == null) {
                return;
            }
            statusView.setText(statusText);
            statusView.setTextColor(isReady ? Color.parseColor("#4ADE80") : Color.parseColor("#FBBF24"));
        });
    }

    public void hide() {
        mainHandler.post(() -> {
            mainHandler.removeCallbacks(hideRunnable);
            hideNow();
        });
    }

    private void ensureViewAdded() {
        if (overlayView != null || windowManager == null) {
            return;
        }
        try {
            LayoutInflater inflater = LayoutInflater.from(appContext);
            View root = inflater.inflate(R.layout.overlay_prompt, null);
            hintView = root.findViewById(R.id.overlay_action_hint);
            titleView = root.findViewById(R.id.overlay_video_title);
            statusView = root.findViewById(R.id.overlay_status);

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.TOP | Gravity.END;
            params.x = dp(28);
            params.y = dp(24);

            windowManager.addView(root, params);
            overlayView = root;
        } catch (Exception ignored) {
            overlayView = null;
        }
    }

    private void hideNow() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(overlayView);
            } catch (Exception ignored) {
                // Already detached
            }
            overlayView = null;
            hintView = null;
            titleView = null;
            statusView = null;
        }
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                appContext.getResources().getDisplayMetrics()
        ));
    }
}
