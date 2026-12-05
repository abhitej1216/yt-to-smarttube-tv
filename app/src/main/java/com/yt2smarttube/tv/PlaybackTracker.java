package com.yt2smarttube.tv;

import android.content.Context;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.lang.ref.WeakReference;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PlaybackTracker {

    private static final Set<String> YOUTUBE_PACKAGES = new HashSet<>(Arrays.asList(
            "com.google.android.youtube.tv",
            "com.google.android.youtube.googletv",
            "com.google.android.youtube"
    ));

    private static final String TAG = "YT2SmartTube";
    private static volatile PlaybackTracker instance;

    private final Context appContext;
    private final OverlayManager overlayManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile WeakReference<MediaController> activeControllerRef = new WeakReference<>(null);
    private volatile boolean youtubeForeground = false;
    private volatile String currentTitle = "";
    private volatile String currentChannel = "";
    private volatile long currentDurationMs = -1;
    private volatile long lastPositionMs = 0;
    private volatile long lastPositionUpdateElapsed = 0;
    private volatile boolean isPlaying = false;

    private volatile String resolvedVideoId = null;
    private volatile boolean resolving = false;
    private volatile boolean pendingLaunchWhenResolved = false;

    private PlaybackTracker(Context context) {
        this.appContext = context.getApplicationContext();
        this.overlayManager = new OverlayManager(this.appContext);
    }

    public static PlaybackTracker get(Context context) {
        if (instance == null) {
            synchronized (PlaybackTracker.class) {
                if (instance == null) {
                    instance = new PlaybackTracker(context);
                }
            }
        }
        return instance;
    }

    public static boolean isYouTubePackage(String pkg) {
        return pkg != null && YOUTUBE_PACKAGES.contains(pkg);
    }

    public synchronized void onForegroundPackageChanged(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return;
        }
        // Ignore our own overlay / system UI transient windows
        if (packageName.equals(appContext.getPackageName())
                || "com.android.systemui".equals(packageName)) {
            return;
        }

        boolean nowYt = isYouTubePackage(packageName);
        if (youtubeForeground != nowYt) {
            youtubeForeground = nowYt;
            if (!nowYt) {
                pendingLaunchWhenResolved = false;
                overlayManager.hide();
            } else if (!currentTitle.isEmpty() && Prefs.isEnabled(appContext)) {
                showCurrentOverlay();
            }
        }
    }

    public synchronized void onYouTubeMediaUpdate(
            MediaController controller,
            String title,
            String channel,
            String mediaId,
            String mediaUri,
            long durationMs,
            long positionMs,
            boolean playing
    ) {
        if (!Prefs.isEnabled(appContext)) {
            return;
        }
        if (controller != null) {
            this.activeControllerRef = new WeakReference<>(controller);
        }

        this.isPlaying = playing;
        if (positionMs >= 0) {
            this.lastPositionMs = positionMs;
            this.lastPositionUpdateElapsed = SystemClock.elapsedRealtime();
        }

        if (isLikelyAdOrBlank(title)) {
            return;
        }

        String cleanTitle = title.trim();
        String cleanChannel = channel == null ? "" : channel.trim();
        boolean isNewVideo = !cleanTitle.equals(currentTitle) || !cleanChannel.equals(currentChannel);

        if (!isNewVideo) {
            if (durationMs > 0) {
                this.currentDurationMs = durationMs;
            }
            return;
        }

        this.currentTitle = cleanTitle;
        this.currentChannel = cleanChannel;
        this.currentDurationMs = durationMs;
        this.resolvedVideoId = YouTubeResolver.extractDirectVideoId(mediaId, mediaUri);
        this.pendingLaunchWhenResolved = false;

        if (resolvedVideoId != null) {
            this.resolving = false;
            if (youtubeForeground) {
                overlayManager.showPrompt(cleanTitle, "Ready • Ad-free", true);
            }
        } else {
            this.resolving = true;
            if (youtubeForeground) {
                overlayManager.showPrompt(cleanTitle, "Finding SmartTube link...", false);
            }
            resolveAsync(cleanTitle, cleanChannel, durationMs);
        }
    }

    public synchronized void onYouTubeSessionCleared() {
        currentTitle = "";
        currentChannel = "";
        resolvedVideoId = null;
        resolving = false;
        pendingLaunchWhenResolved = false;
        isPlaying = false;
        overlayManager.hide();
    }

    public boolean isYouTubeActiveWithVideo() {
        return Prefs.isEnabled(appContext) && youtubeForeground && !currentTitle.isEmpty();
    }

    public synchronized void triggerOpenInSmartTube() {
        long triggerTs = SystemClock.elapsedRealtime();
        pauseActiveYouTube();
        if (currentTitle.isEmpty()) {
            mainHandler.post(() -> Toast.makeText(
                    appContext,
                    "No active YouTube video detected yet.",
                    Toast.LENGTH_SHORT
            ).show());
            return;
        }

        if (resolvedVideoId != null) {
            Log.d(TAG, "Instant SmartTube launch for " + resolvedVideoId + " (already cached/resolved)");
            launchResolved(resolvedVideoId);
            return;
        }

        Log.d(TAG, "Waiting on videoId resolution at triggerTs=" + triggerTs);
        pendingLaunchWhenResolved = true;
        if (!resolving) {
            resolving = true;
            resolveAsync(currentTitle, currentChannel, currentDurationMs);
        }
        mainHandler.post(() -> Toast.makeText(
                appContext,
                "Opening in SmartTube...",
                Toast.LENGTH_SHORT
        ).show());
    }

    public void showTestOverlay() {
        overlayManager.showPrompt(
                currentTitle.isEmpty() ? "Sample YouTube Video (Test)" : currentTitle,
                "Test prompt • " + Prefs.getShortcutShortHint(appContext),
                true
        );
    }

    public String getStatusSummary() {
        if (currentTitle.isEmpty()) {
            return "Last detected video: None yet. Open YouTube TV and play any video.";
        }
        String linkState = resolvedVideoId != null
                ? ("Video ID: " + resolvedVideoId)
                : (resolving ? "Resolving link..." : "Link not resolved yet");
        return "Last detected video: \"" + currentTitle + "\""
                + (currentChannel.isEmpty() ? "" : " by " + currentChannel)
                + "\n" + linkState;
    }

    private void showCurrentOverlay() {
        if (resolvedVideoId != null) {
            overlayManager.showPrompt(currentTitle, "Ready • Ad-free", true);
        } else if (resolving) {
            overlayManager.showPrompt(currentTitle, "Finding SmartTube link...", false);
        } else {
            overlayManager.showPrompt(currentTitle, "Press shortcut to search & open", true);
        }
    }

    private void resolveAsync(String title, String channel, long durationMs) {
        executor.execute(() -> {
            String videoId = YouTubeResolver.resolveVideoId(title, channel, durationMs);
            synchronized (PlaybackTracker.this) {
                if (!title.equals(currentTitle) || !channel.equals(currentChannel)) {
                    return; // User switched video while resolving
                }
                resolving = false;
                resolvedVideoId = videoId;

                if (videoId != null) {
                    if (youtubeForeground) {
                        overlayManager.updateStatus("Ready • Ad-free", true);
                    }
                    if (pendingLaunchWhenResolved) {
                        pendingLaunchWhenResolved = false;
                        launchResolved(videoId);
                    }
                } else {
                    if (youtubeForeground) {
                        overlayManager.updateStatus("Link lookup failed (will open SmartTube)", false);
                    }
                    if (pendingLaunchWhenResolved) {
                        pendingLaunchWhenResolved = false;
                        mainHandler.post(() -> {
                            overlayManager.hide();
                            SmartTubeLauncher.openSmartTubeHome(appContext);
                        });
                    }
                }
            }
        });
    }

    private void pauseActiveYouTube() {
        MediaController controller = activeControllerRef.get();
        if (controller != null) {
            try {
                controller.getTransportControls().pause();
            } catch (Exception ignored) {
                // Ignore if controller already released
            }
        }
    }

    private void launchResolved(String videoId) {
        long posMs = lastPositionMs;
        if (isPlaying && lastPositionUpdateElapsed > 0) {
            posMs += Math.max(0, SystemClock.elapsedRealtime() - lastPositionUpdateElapsed);
        }
        final long posSec = Math.max(0, posMs / 1000L);
        mainHandler.post(() -> {
            overlayManager.hide();
            SmartTubeLauncher.openVideo(appContext, videoId, posSec);
        });
    }

    private static boolean isLikelyAdOrBlank(String title) {
        if (title == null) {
            return true;
        }
        String t = title.trim().toLowerCase(Locale.US);
        return t.isEmpty()
                || "ad".equals(t)
                || "advertisement".equals(t)
                || "sponsored".equals(t)
                || t.startsWith("ad ·")
                || t.startsWith("ad:");
    }
}
