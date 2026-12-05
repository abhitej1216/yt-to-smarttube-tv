# YT to SmartTube (Android TV)

Shows a small non-intrusive corner prompt whenever you play a video in the official YouTube TV app, letting you jump straight to the exact same video (at the current timestamp) inside **SmartTube** without ads using one TV remote shortcut.

## Output APK

- Built APK: `dist/yt2smarttube-tv.apk`

## How It Works

1. **Media Monitor (`NotificationListenerService`)** watches active Android `MediaSession` updates from `com.google.android.youtube.tv` and reads the playing video's title, channel, duration, and playback position.
2. **Link Resolver (`YouTubeResolver`)** resolves the exact YouTube `videoId` in the background (using direct metadata ID if exposed, or YouTube InnerTube search + HTML fallback scored by title, channel, and duration).
3. **Corner Prompt (`OverlayManager`)** displays a floating pill in the top-right corner of the TV without stealing D-pad focus from YouTube.
4. **Remote Shortcut (`BridgeAccessibilityService`)** listens for your chosen TV remote shortcut while a YouTube video is active (default: **Hold BACK for 0.6s**, or **MENU / INFO / RED / BLUE / Double-tap MUTE / Custom recorded button**) and launches SmartTube at the current playback position.

## Installing on Android TV / Google TV

### Option A: Sideload via ADB over Wi-Fi (from Windows)

1. On your TV, go to **Settings → System → About** and click **Android TV OS build** 7 times to enable Developer Options.
2. Go to **Settings → System → Developer options** and enable **USB / Network debugging**.
3. Note your TV's IP address in **Settings → Network & Internet**.
4. Connect and install from PowerShell:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" connect <TV_IP_ADDRESS>:5555
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r c:\Codes\wifi\dist\yt2smarttube-tv.apk
   ```

### Option B: Install via USB Drive / "Send Files to TV"

1. Copy `dist/yt2smarttube-tv.apk` onto a USB drive (or send it to your TV using the **Send Files to TV** app).
2. Open it with a file manager on the TV (such as **FX File Explorer** or **File Commander**) and approve **Install unknown apps** if prompted.

## First-Time TV Setup

Open **YT to SmartTube** on your TV and enable the 3 permissions:

1. **Overlay Permission** ("Display over other apps") — lets the corner prompt appear over YouTube.
2. **Accessibility Service** — detects when YouTube TV is open and captures your remote shortcut.
3. **Notification Access** — lets Android share the active YouTube `MediaSession` title with the app.

> **Important for Google TV / Android TV 11+:** Many TV manufacturers hide the *Notification Access* menu in Settings. If clicking **Notification Access** says hidden/unavailable, grant it once via ADB over Wi-Fi:
> ```powershell
> & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell cmd notification allow_listener com.yt2smarttube.tv/com.yt2smarttube.tv.MediaMonitorService
> ```
> And if Android 13+ blocks *Restricted Settings* for Accessibility on sideloaded APKs, either allow Restricted Settings in **Settings → Apps → YT to SmartTube** (3-dot menu / top-right) or grant via ADB:
> ```powershell
> & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell settings put secure enabled_accessibility_services com.yt2smarttube.tv/com.yt2smarttube.tv.BridgeAccessibilityService
> & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell settings put secure accessibility_enabled 1
> ```

## Rebuilding the APK

Run:
```powershell
powershell -ExecutionPolicy Bypass -File c:\Codes\wifi\build-apk.ps1
```
