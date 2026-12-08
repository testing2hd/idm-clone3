package com.linkrouter.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import rikka.shizuku.Shizuku;

/** Phone-level things the screens need: what is set up, and shortcuts to the system screens. */
final class Sys {
    private Sys() { }

    static final class Status {
        boolean watching, overlay, notifications, shizukuRunning, shizukuGranted, sidebarOn;
        String message = "", engine;
        long engineUpdated;
    }

    static Status status(Context c) {
        Status s = new Status();
        s.watching = ClipWatchService.running;
        s.message = Config.getStatus(c);
        s.overlay = Settings.canDrawOverlays(c);
        s.shizukuRunning = ShizukuShell.running();
        s.shizukuGranted = ShizukuShell.ready();
        s.notifications = Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        s.sidebarOn = LinkAccessibilityService.isEnabled(c);
        s.engine = Downloader.version(c);
        s.engineUpdated = Downloader.lastUpdate(c);
        return s;
    }

    static boolean installed(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg.trim(), 0); return true; } catch (Exception e) { return false; }
    }

    private static void go(Context c, Intent i) {
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
    }

    static void openOverlaySettings(Context c) {
        go(c, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName())));
    }

    static void openAccessibility(Context c) { go(c, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }

    static void openAppInfo(Context c) {
        go(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName())));
    }

    /** False when Shizuku is not installed. */
    static boolean openShizuku(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
        if (i == null) return false;
        go(c, i);
        return true;
    }

    static void requestShizuku() {
        try {
            if (Shizuku.pingBinder() && !ShizukuShell.ready()) Shizuku.requestPermission(1001);
        } catch (Throwable ignored) { }
    }

    static void requestNotifications(Activity a) {
        if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1002);
    }

    /** "Detect copied links" on or off. */
    static void watch(Context c, boolean on) {
        Config.setTop(c, "autoDetect", on);
        if (on) {
            Config.setStatus(c, "Starting...");
            c.startForegroundService(new Intent(c, ClipWatchService.class));
        } else {
            c.stopService(new Intent(c, ClipWatchService.class));
            Config.setStatus(c, "Off");
        }
    }

    /** Installed apps with a launcher icon: {label, package}, sorted by label. */
    static List<String[]> launcherApps(Context c) {
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> list = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<String[]> rows = new ArrayList<>();
        for (ResolveInfo ri : list) rows.add(new String[]{String.valueOf(ri.loadLabel(pm)), ri.activityInfo.packageName});
        Collections.sort(rows, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        return rows;
    }
}
