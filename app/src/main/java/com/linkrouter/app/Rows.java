package com.linkrouter.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * History as ONE ROW PER VIDEO. The same link saved on this phone and on the PC is a single row that says where it is saved,
 * so a video you downloaded here never shows "Download here" just because the PC downloaded it too.
 */
final class Rows {
    private Rows() { }

    static final class Group {
        String key = "", url = "", title = "", folder = "", state = "", hereUri = "";
        long time;
        boolean hereDone;
        final List<String> savedOn = new ArrayList<>();
        final List<String> failedIds = new ArrayList<>();      // this phone's failed records (for Remove)
    }

    static String deviceLabel(String dev) {
        return dev.equals(Sync.device()) ? "This phone" : (dev.isEmpty() ? "other device" : dev);
    }

    static List<Group> groups(JSONArray hist) {
        String me = Sync.device();
        Map<String, Map<String, JSONObject>> per = new LinkedHashMap<>();
        for (int i = 0; i < hist.length(); i++) {
            JSONObject e = hist.optJSONObject(i);
            if (e == null) continue;
            String st = e.optString("status");
            if (!"done".equals(st) && !"failed".equals(st) && !"cancelled".equals(st)) continue;
            String key = Sync.norm(e.optString("url"));
            Map<String, JSONObject> m = per.get(key);
            if (m == null) { m = new LinkedHashMap<>(); per.put(key, m); }
            String dev = e.optString("device");
            JSONObject old = m.get(dev);
            if (old == null || e.optLong("time", 0) >= old.optLong("time", 0)) m.put(dev, e);
        }
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, Map<String, JSONObject>> en : per.entrySet()) {
            List<JSONObject> ents = new ArrayList<>(en.getValue().values());
            Collections.sort(ents, (a, b) -> Long.compare(b.optLong("time", 0), a.optLong("time", 0)));
            Group g = new Group();
            g.key = en.getKey();
            JSONObject first = ents.get(0);
            g.url = first.optString("url");
            g.time = first.optLong("time", 0);
            g.title = g.url;
            boolean anyDone = false;
            for (JSONObject e : ents) {
                String t = e.optString("title");
                if (!t.isEmpty() && !t.equals(e.optString("url"))) { g.title = t; break; }
            }
            List<String> others = new ArrayList<>();
            for (JSONObject e : ents) {
                boolean mine = me.equals(e.optString("device"));
                if ("done".equals(e.optString("status"))) {
                    anyDone = true;
                    if (mine) {
                        g.hereDone = true;
                        g.savedOn.add(0, deviceLabel(e.optString("device")));
                        if (g.hereUri.isEmpty()) g.hereUri = e.optString("uri");
                    } else others.add(deviceLabel(e.optString("device")));
                    if (g.folder.isEmpty()) g.folder = e.optString("folder").trim();
                } else if (mine && "failed".equals(e.optString("status"))) g.failedIds.add(e.optString("id"));
            }
            g.savedOn.addAll(others);
            g.state = anyDone ? "done" : first.optString("status");
            if (g.folder.isEmpty()) g.folder = first.optString("folder").trim();
            out.add(g);
        }
        return out;
    }

    /** A folder NAME from the history, as a folder on this phone: it is added to the folder list (and so synced) if it is new. */
    static String folderName(Context c, String name) {
        String n = Folders.clean(name);
        if (n.isEmpty()) return null;
        if (contains(Folders.get(c, false), n)) return Folders.ensure(c, false, n);
        if (contains(Folders.get(c, true), n)) return Folders.ensure(c, true, n);
        return Folders.ensure(c, "audio".equals(Config.dl(c).optString("mode", "video")), n);
    }

    private static boolean contains(List<String> l, String n) {
        for (String x : l) if (x.equalsIgnoreCase(n)) return true;
        return false;
    }

    /** Starts the download that fits the row: into the folder with the SAME NAME that the video was saved in. */
    static void act(Context c, Group g) {
        if (g.hereDone) {
            if (!g.hereUri.isEmpty()) open(c, g.hereUri);
            else Ui.toast(c, "This video was saved here, but the file is not listed any more.");
            return;
        }
        for (Live.Item i : Live.all()) if (Sync.norm(i.url).equals(g.key)) return;      // already running
        DownloadService.start(c, g.url, null, folderName(c, g.folder));
        Ui.toast(c, "Download started");
    }

    static String actionLabel(Group g) {
        if (g.hereDone) return "Open";
        if ("done".equals(g.state)) return "Download";
        return "failed".equals(g.state) ? "Retry" : "";
    }

    /** One video: title with its button beside it, then where it is saved. */
    static View group(final Context c, final Group g, final boolean showRemove, final Runnable changed) {
        LinearLayout row = Ui.vbox(c);
        row.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        LinearLayout top = Ui.hbox(c);
        TextView title = Ui.text(c, g.title, 14, Ui.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String label = actionLabel(g);
        if (!label.isEmpty()) {
            TextView b = Ui.pill(c, label, !g.hereDone, v -> { act(c, g); changed.run(); });
            Ui.withIcon(b, g.hereDone ? R.drawable.ic_open : "done".equals(g.state) ? R.drawable.ic_download : R.drawable.ic_retry,
                    g.hereDone ? Ui.TEXT : 0xFFFFFFFF);
            top.addView(b, Ui.lp(c, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10, 0, 0, 0));
        }
        row.addView(top);
        StringBuilder sub = new StringBuilder();
        if ("done".equals(g.state)) sub.append("Saved on ").append(android.text.TextUtils.join(", ", g.savedOn));
        else sub.append("failed".equals(g.state) ? "Failed" : "Cancelled");
        if (!g.folder.isEmpty()) sub.append("  \u00B7  ").append(g.folder);
        String ago = Ui.ago(g.time);
        if (!ago.isEmpty()) sub.append("  \u00B7  ").append(ago);
        row.addView(Ui.text(c, sub.toString(), 12, "failed".equals(g.state) ? Ui.ERR : Ui.MUTED, false), Ui.wrapW(c, 3));
        if (showRemove && "failed".equals(g.state) && !g.failedIds.isEmpty()) {
            row.addView(Ui.link(c, "Remove", v -> { for (String id : g.failedIds) Downloader.removeHistory(c, id); changed.run(); }));
        }
        return row;
    }

    static void open(Context c, String uri) {
        try {
            android.net.Uri u = android.net.Uri.parse(uri);
            c.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, c.getContentResolver().getType(u))
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) { Ui.toast(c, "Can't open this file (was it deleted?)"); }
    }
}
