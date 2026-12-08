package com.linkrouter.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.IBinder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Downloads links one after another in the background. The notification shows progress; the main screen lists them too (Live). */
public class DownloadService extends Service {
    private static final String CH = "dl";
    private static final int NID = 2;
    private static int resultId = 100;
    private static final Pattern DEST = Pattern.compile("Destination: (.+)$");
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private int pending = 0;

    public static void start(Context c, String url) { start(c, url, null); }

    public static void start(Context c, String url, String fmt) { start(c, url, fmt, null); }

    public static void start(Context c, String url, String fmt, String folder) {
        if (folder == null || folder.trim().isEmpty()) {        // saved before (here or on the PC)? same folder again
            try { folder = Downloader.folderFor(c, url); } catch (Throwable ignored) { }
        }
        c.startForegroundService(new Intent(c, DownloadService.class)
                .putExtra("url", url).putExtra("fmt", fmt).putExtra("folder", folder));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "CANCEL".equals(intent.getAction())) {
            for (Live.Item it : Live.all()) if (it.running) Live.cancel(it);
            return START_NOT_STICKY;
        }
        final String url = intent == null ? null : intent.getStringExtra("url");
        final String fmt = intent == null ? null : intent.getStringExtra("fmt");
        final String folder = intent == null ? null : intent.getStringExtra("folder");
        if (url == null) { stopSelf(); return START_NOT_STICKY; }
        getSystemService(NotificationManager.class)
                .createNotificationChannel(new NotificationChannel(CH, "Downloads", NotificationManager.IMPORTANCE_LOW));
        Notification n = progress("Preparing download...", -1);
        startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        pending++;
        final Live.Item item = Live.add(url, folder);
        ex.submit(() -> work(item, url, fmt, folder));
        return START_NOT_STICKY;
    }

    private Notification progress(String text, int pct) {
        PendingIntent cancel = PendingIntent.getService(this, 0, new Intent(this, DownloadService.class).setAction("CANCEL"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Downloading")
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Cancel", cancel).build());
        if (pct >= 0) b.setProgress(100, pct, false); else b.setProgress(0, 0, true);
        return b.build();
    }

    /** The file name yt-dlp prints ("[download] Destination: .../Title [id].mp4"), shortened to a readable title. */
    private static String titleFrom(String line) {
        if (line == null) return null;
        Matcher m = DEST.matcher(line.trim());
        if (!m.find()) return null;
        String n = m.group(1);
        n = n.substring(n.lastIndexOf('/') + 1);
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replaceAll("\\.f\\d+$", "").replaceAll(" \\[[^\\]]*\\]$", "").trim();
        return n.isEmpty() ? null : n;
    }

    private void work(final Live.Item item, String url, String fmt, String folder) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        try {
            if (item.cancel) return;                      // removed from the waiting list
            item.running = true;
            Downloader.Result res = Downloader.download(this, url, fmt, folder, (pct, line) -> {
                item.pct = pct;
                String t = titleFrom(line);
                if (t != null) item.title = t;
                String shown = pct >= 0 ? pct + "%" : (line == null ? "Working..." : line);
                if (!item.title.isEmpty()) shown = item.title + " - " + shown;
                nm.notify(NID, progress(shown, pct));
            });
            Uri out = res.uri;
            Downloader.addHistory(this, url, res.name, "done", out.toString(), "", folder);
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(out, getContentResolver().getType(out))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, resultId, view, PendingIntent.FLAG_IMMUTABLE);
            nm.notify(resultId++, new Notification.Builder(this, CH)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle("Download complete")
                    .setContentText((res.count > 1 ? res.count + " files saved. " : "") + res.name)
                    .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Throwable t) {
            String m = String.valueOf(t.getMessage()).trim();
            int cut = m.lastIndexOf("ERROR:");
            if (cut >= 0) m = m.substring(cut);
            if (m.length() > 200) m = m.substring(0, 200);
            boolean cancelled = item.cancel || Downloader.cancelled;
            Downloader.addHistory(this, url, item.title.isEmpty() ? null : item.title, cancelled ? "cancelled" : "failed", null, cancelled ? "" : m, folder);
            nm.notify(resultId++, new Notification.Builder(this, CH)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(cancelled ? "Download cancelled" : "Download failed")
                    .setContentText(cancelled ? url : m)
                    .setStyle(new Notification.BigTextStyle().bigText(m))
                    .setAutoCancel(true).build());
        } finally {
            Live.remove(item);
            if (--pending <= 0) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
        }
    }

    @Override public void onDestroy() { ex.shutdownNow(); super.onDestroy(); }
}
