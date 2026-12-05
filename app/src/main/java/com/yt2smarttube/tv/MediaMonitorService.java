package com.yt2smarttube.tv;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MediaMonitorService extends NotificationListenerService {

    private MediaSessionManager sessionManager;
    private ComponentName listenerComponent;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, MediaController> activeYouTubeControllers = new HashMap<>();

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            this::handleActiveSessions;

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refreshFromCurrentControllers();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refreshFromCurrentControllers();
        }

        @Override
        public void onSessionDestroyed() {
            refreshActiveSessionsNow();
        }
    };

    public static boolean isEnabled(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(),
                "enabled_notification_listeners"
        );
        if (enabled == null || enabled.isEmpty()) {
            return false;
        }
        String component = new ComponentName(context, MediaMonitorService.class).flattenToString();
        String shortComponent = new ComponentName(context, MediaMonitorService.class).flattenToShortString();
        return enabled.contains(component) || enabled.contains(shortComponent);
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        startMonitoring();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        listenerComponent = new ComponentName(this, MediaMonitorService.class);
        sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
        startMonitoring();
    }

    @Override
    public void onDestroy() {
        stopMonitoring();
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn != null && PlaybackTracker.isYouTubePackage(sbn.getPackageName())) {
            refreshActiveSessionsNow();
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && PlaybackTracker.isYouTubePackage(sbn.getPackageName())) {
            refreshActiveSessionsNow();
        }
    }

    private void startMonitoring() {
        if (sessionManager == null || listenerComponent == null) {
            return;
        }
        try {
            sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, mainHandler);
            refreshActiveSessionsNow();
        } catch (SecurityException ignored) {
            // Notification access not yet granted
        }
    }

    private void stopMonitoring() {
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Exception ignored) {
                // Ignore
            }
        }
        clearRegisteredCallbacks();
    }

    private void refreshActiveSessionsNow() {
        if (sessionManager == null || listenerComponent == null) {
            return;
        }
        try {
            List<MediaController> controllers = sessionManager.getActiveSessions(listenerComponent);
            handleActiveSessions(controllers);
        } catch (SecurityException ignored) {
            // Not granted yet
        }
    }

    private void handleActiveSessions(List<MediaController> controllers) {
        clearRegisteredCallbacks();
        if (controllers == null || controllers.isEmpty()) {
            PlaybackTracker.get(this).onYouTubeSessionCleared();
            return;
        }

        boolean foundYouTube = false;
        for (MediaController controller : controllers) {
            if (controller != null && PlaybackTracker.isYouTubePackage(controller.getPackageName())) {
                foundYouTube = true;
                activeYouTubeControllers.put(controller.getPackageName(), controller);
                controller.registerCallback(controllerCallback, mainHandler);
                pushControllerState(controller);
            }
        }

        if (!foundYouTube) {
            PlaybackTracker.get(this).onYouTubeSessionCleared();
        }
    }

    private void refreshFromCurrentControllers() {
        for (MediaController controller : activeYouTubeControllers.values()) {
            pushControllerState(controller);
        }
    }

    private void clearRegisteredCallbacks() {
        for (MediaController controller : activeYouTubeControllers.values()) {
            try {
                controller.unregisterCallback(controllerCallback);
            } catch (Exception ignored) {
                // Ignore
            }
        }
        activeYouTubeControllers.clear();
    }

    private void pushControllerState(MediaController controller) {
        if (controller == null) {
            return;
        }
        MediaMetadata metadata = controller.getMetadata();
        PlaybackState state = controller.getPlaybackState();

        String title = "";
        String artist = "";
        String mediaId = "";
        String mediaUri = "";
        long durationMs = -1;

        if (metadata != null) {
            title = nonEmpty(
                    metadata.getString(MediaMetadata.METADATA_KEY_TITLE),
                    metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            );
            artist = nonEmpty(
                    metadata.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    nonEmpty(
                            metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                            metadata.getString(MediaMetadata.METADATA_KEY_AUTHOR)
                    )
            );
            mediaId = nonEmpty(metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID), "");
            mediaUri = nonEmpty(metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_URI), "");
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        }

        long positionMs = state != null ? state.getPosition() : 0L;
        if (state != null && (state.getState() == PlaybackState.STATE_STOPPED
                || state.getState() == PlaybackState.STATE_NONE)) {
            PlaybackTracker.get(this).onYouTubeSessionCleared();
            return;
        }
        boolean isPlaying = state != null && state.getState() == PlaybackState.STATE_PLAYING;

        PlaybackTracker.get(this).onYouTubeMediaUpdate(
                controller,
                title,
                artist,
                mediaId,
                mediaUri,
                durationMs,
                positionMs,
                isPlaying
        );
    }

    private static String nonEmpty(String first, String fallback) {
        if (first != null && !first.trim().isEmpty()) {
            return first;
        }
        return fallback != null ? fallback : "";
    }
}
