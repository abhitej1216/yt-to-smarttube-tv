package com.yt2smarttube.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

public final class SmartTubeLauncher {

    private static final String[] SMARTTUBE_PACKAGES = new String[] {
            "org.smarttube.stable",
            "org.smarttube.beta",
            "com.teamsmart.videomanager.tv",
            "com.liskovsoft.smarttubetv.beta",
            "com.liskovsoft.smarttubetv",
            "com.liskovsoft.videomanager"
    };

    private SmartTubeLauncher() {}

    public static String findInstalledPackage(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : SMARTTUBE_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {
                // Check next known package name
            }
        }
        return null;
    }

    public static boolean openVideo(Context context, String videoId, long positionSeconds) {
        String pkg = findInstalledPackage(context);
        if (pkg == null) {
            Toast.makeText(context, "SmartTube is not installed on this TV.", Toast.LENGTH_LONG).show();
            return false;
        }

        StringBuilder url = new StringBuilder("https://www.youtube.com/watch?v=").append(videoId);
        if (positionSeconds > 5) {
            url.append("&t=").append(positionSeconds);
        }

        if (tryLaunchUri(context, pkg, url.toString())) {
            return true;
        }

        // Fallback to vnd.youtube scheme
        return tryLaunchUri(context, pkg, "vnd.youtube://" + videoId);
    }

    public static boolean openSmartTubeHome(Context context) {
        String pkg = findInstalledPackage(context);
        if (pkg == null) {
            Toast.makeText(context, "SmartTube is not installed on this TV.", Toast.LENGTH_LONG).show();
            return false;
        }
        Intent launch = context.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null) {
            launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
        }
        if (launch == null) {
            return false;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            context.startActivity(launch);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean tryLaunchUri(Context context, String pkg, String uriString) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uriString));
        intent.setPackage(pkg);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
