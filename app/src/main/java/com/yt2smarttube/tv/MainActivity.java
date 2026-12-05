package com.yt2smarttube.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView txtSmartTubeStatus;
    private TextView txtLiveStatus;

    private Button btnOverlayPerm;
    private Button btnAccessibilityPerm;
    private Button btnNotificationPerm;

    private Button btnToggleEnabled;
    private Button btnShortcutMode;
    private Button btnRecordCustomKey;
    private Button btnBannerDuration;

    private boolean recordingCustomKey = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        txtSmartTubeStatus = findViewById(R.id.txt_smarttube_status);
        txtLiveStatus = findViewById(R.id.txt_live_status);

        btnOverlayPerm = findViewById(R.id.btn_overlay_perm);
        btnAccessibilityPerm = findViewById(R.id.btn_accessibility_perm);
        btnNotificationPerm = findViewById(R.id.btn_notification_perm);

        btnToggleEnabled = findViewById(R.id.btn_toggle_enabled);
        btnShortcutMode = findViewById(R.id.btn_shortcut_mode);
        btnRecordCustomKey = findViewById(R.id.btn_record_custom_key);
        btnBannerDuration = findViewById(R.id.btn_banner_duration);

        Button btnTestOverlay = findViewById(R.id.btn_test_overlay);
        Button btnTestSmartTube = findViewById(R.id.btn_test_smarttube);

        btnOverlayPerm.setOnClickListener(v -> openOverlaySettings());
        btnAccessibilityPerm.setOnClickListener(v -> openAccessibilitySettings());
        btnNotificationPerm.setOnClickListener(v -> openNotificationListenerSettings());

        btnToggleEnabled.setOnClickListener(v -> {
            Prefs.setEnabled(this, !Prefs.isEnabled(this));
            refreshUi();
        });

        btnShortcutMode.setOnClickListener(v -> {
            recordingCustomKey = false;
            int next = (Prefs.getShortcutMode(this) + 1) % 7;
            Prefs.setShortcutMode(this, next);
            refreshUi();
        });

        btnRecordCustomKey.setOnClickListener(v -> {
            recordingCustomKey = !recordingCustomKey;
            refreshUi();
        });

        btnBannerDuration.setOnClickListener(v -> {
            int current = Prefs.getBannerDurationSec(this);
            int next;
            if (current == 12) {
                next = 25;
            } else if (current == 25) {
                next = 0;
            } else {
                next = 12;
            }
            Prefs.setBannerDurationSec(this, next);
            refreshUi();
        });

        btnTestOverlay.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant Overlay Permission first.", Toast.LENGTH_SHORT).show();
                openOverlaySettings();
                return;
            }
            PlaybackTracker.get(this).showTestOverlay();
        });

        btnTestSmartTube.setOnClickListener(v -> SmartTubeLauncher.openSmartTubeHome(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (recordingCustomKey && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK) {
                recordingCustomKey = false;
                refreshUi();
                return true;
            }
            if (code != KeyEvent.KEYCODE_DPAD_UP
                    && code != KeyEvent.KEYCODE_DPAD_DOWN
                    && code != KeyEvent.KEYCODE_DPAD_LEFT
                    && code != KeyEvent.KEYCODE_DPAD_RIGHT
                    && code != KeyEvent.KEYCODE_HOME) {
                Prefs.setCustomKeyCode(this, code);
                recordingCustomKey = false;
                Toast.makeText(this, "Saved shortcut: " + Prefs.formatKeyName(code), Toast.LENGTH_SHORT).show();
                refreshUi();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void refreshUi() {
        String smartTubePkg = SmartTubeLauncher.findInstalledPackage(this);
        if (smartTubePkg != null) {
            txtSmartTubeStatus.setText("SmartTube Ready (" + smartTubePkg + ")");
            txtSmartTubeStatus.setTextColor(Color.parseColor("#22C55E"));
        } else {
            txtSmartTubeStatus.setText("SmartTube Not Found");
            txtSmartTubeStatus.setTextColor(Color.parseColor("#F59E0B"));
        }

        boolean overlayOk = Settings.canDrawOverlays(this);
        btnOverlayPerm.setText((overlayOk ? "[OK] " : "[Setup] ") + "Overlay Permission (Display over apps)");
        btnOverlayPerm.setTextColor(Color.parseColor(overlayOk ? "#4ADE80" : "#FBBF24"));

        boolean accOk = BridgeAccessibilityService.isEnabled(this);
        btnAccessibilityPerm.setText((accOk ? "[OK] " : "[Setup] ") + "Accessibility Service (Remote shortcut)");
        btnAccessibilityPerm.setTextColor(Color.parseColor(accOk ? "#4ADE80" : "#FBBF24"));

        boolean notifOk = MediaMonitorService.isEnabled(this);
        btnNotificationPerm.setText((notifOk ? "[OK] " : "[Setup] ") + "Notification Access (Reads playing video)");
        btnNotificationPerm.setTextColor(Color.parseColor(notifOk ? "#4ADE80" : "#FBBF24"));

        boolean enabled = Prefs.isEnabled(this);
        btnToggleEnabled.setText("Bridge Status: " + (enabled ? "ENABLED" : "PAUSED"));

        btnShortcutMode.setText("Remote Shortcut: " + Prefs.getShortcutLabel(this));

        if (recordingCustomKey) {
            btnRecordCustomKey.setText("Press ANY remote button now (or BACK to cancel)...");
            btnRecordCustomKey.setTextColor(Color.parseColor("#60A5FA"));
        } else {
            btnRecordCustomKey.setText("Record Custom Remote Button (current: "
                    + Prefs.formatKeyName(Prefs.getCustomKeyCode(this)) + ")");
            btnRecordCustomKey.setTextColor(Color.parseColor("#F8FAFC"));
        }

        int sec = Prefs.getBannerDurationSec(this);
        String durText = sec == 0 ? "Stay visible while playing" : (sec + " seconds");
        btnBannerDuration.setText("Corner Prompt Duration: " + durText);

        txtLiveStatus.setText(PlaybackTracker.get(this).getStatusSummary());
    }

    private void openOverlaySettings() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Exception ex) {
                Toast.makeText(this, "Open TV Settings → Apps → Special app access → Display over other apps.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Open TV Settings → System → Accessibility.", Toast.LENGTH_LONG).show();
        }
    }

    private void openNotificationListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Hidden on this TV UI. Use the ADB command shown below.", Toast.LENGTH_LONG).show();
        }
    }
}
