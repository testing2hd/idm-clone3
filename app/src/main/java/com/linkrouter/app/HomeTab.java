package com.linkrouter.app;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** The main screen: paste a link, pick Video/Audio, quality and folder, press Download. Everything else is below. */
final class HomeTab implements Tab {
    private static final String[][] QUALITY = {{"best", "Best"}, {"2160", "4K"}, {"1440", "1440p"}, {"1080", "1080p"},
            {"720", "720p"}, {"480", "480p"}, {"360", "360p"}};
    private static final String[][] AUDIO = {{"m4a", "M4A"}, {"mp3", "MP3"}, {"opus", "Opus"}, {"flac", "FLAC"}, {"wav", "WAV"}, {"best", "Original"}};

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout col;
    private final LinearLayout setupBox, optsBox, liveBox, failedBox, recentBox;
    private final EditText url;
    private final Switch watchSwitch;
    private final TextView watchMsg;
    private boolean binding;
    private String lastClip = "", sigOpts = "", sigSetup = "", sigLive = "", sigFailed = "", sigRecent = "";
    private int statusTick = 0;
    private Sys.Status status;

    HomeTab(MainActivity act) {
        a = act;
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        col = Ui.vbox(a);
        col.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), Ui.dp(a, 24));
        scroll.addView(col);

        setupBox = Ui.vbox(a);
        col.addView(setupBox);

        // ---- the one card that matters
        LinearLayout link = Ui.card(a);
        LinearLayout inRow = Ui.hbox(a);
        url = Ui.edit(a, "Paste a video link", "", false);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        inRow.addView(url, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        inRow.addView(Ui.withIcon(Ui.pill(a, "Paste", false, v -> paste()), R.drawable.ic_paste, Ui.TEXT), Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        link.addView(inRow);
        optsBox = Ui.vbox(a);
        link.addView(optsBox);
        link.addView(Ui.withIcon(Ui.button(a, "Download", true, v -> download(null)), R.drawable.ic_download, 0xFFFFFFFF));
        link.addView(Ui.link(a, "Pick a specific format...", v -> pickFormat()));
        col.addView(link);

        liveBox = Ui.vbox(a);
        col.addView(liveBox);

        // ---- detect copied links
        LinearLayout watch = Ui.card(a);
        LinearLayout wr = Ui.hbox(a);
        LinearLayout wt = Ui.vbox(a);
        wt.addView(Ui.text(a, "Detect copied links", 16, Ui.TEXT, true));
        watchMsg = Ui.text(a, "Off", 12, Ui.MUTED, false);
        wt.addView(watchMsg);
        wr.addView(wt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        watchSwitch = Ui.toggle(a, false);
        watchSwitch.setOnCheckedChangeListener((CompoundButton b, boolean on) -> { if (!binding) Sys.watch(a, on); });
        wr.addView(watchSwitch);
        watch.addView(wr);
        col.addView(watch);

        failedBox = Ui.vbox(a);
        col.addView(failedBox);
        recentBox = Ui.vbox(a);
        col.addView(recentBox);
    }

    @Override public View view() { return scroll; }

    @Override
    public void shown() {
        status = null;
        statusTick = 0;
        if (url.getText().length() == 0) {
            String c = clipLink();
            if (c != null && Config.matches(c) && !c.equals(lastClip)) { url.setText(c); lastClip = c; }
        }
    }

    @Override
    public void refresh() {
        if (status == null || ++statusTick % 2 == 0) status = Sys.status(a);
        paintSetup();
        paintOpts();
        paintLive();
        paintWatch();
        List<Rows.Group> groups = Rows.groups(Downloader.visibleHistory(a, 300));
        paintFailed(groups);
        paintRecent(groups);
    }

    // ---------------------------------------------------------------- link card

    private boolean audio() { return "audio".equals(Config.dl(a).optString("mode", "video")); }

    private String clipLink() {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return null;
            return Config.extractUrl(d.getItemAt(0).coerceToText(a));
        } catch (Throwable t) { return null; }
    }

    private void paste() {
        String c = clipLink();
        if (c == null) { Ui.toast(a, "No link on the clipboard"); return; }
        url.setText(c);
        lastClip = c;
    }

    private String labelOf(String[][] list, String v) {
        for (String[] p : list) if (p[0].equals(v)) return p[1];
        return v;
    }

    private void paintOpts() {
        JSONObject d = Config.dl(a);
        boolean au = audio();
        String q = d.optString("quality", "best"), af = d.optString("audioFormat", "m4a");
        List<String> names = Folders.get(a, au);
        String sel = Folders.selected(a, au);
        String sig = au + "|" + q + "|" + af + "|" + names + "|" + sel;
        if (sig.equals(sigOpts)) return;
        sigOpts = sig;
        optsBox.removeAllViews();

        LinearLayout row = Ui.hbox(a);
        row.addView(Ui.segmented(a, new String[]{"Video", "Audio"}, au ? 1 : 0, i -> { Config.setDl(a, "mode", i == 1 ? "audio" : "video"); refresh(); }),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final String[][] list = au ? AUDIO : QUALITY;
        final String key = au ? "audioFormat" : "quality";
        final String cur = au ? af : q;
        TextView qb = Ui.text(a, labelOf(list, cur) + "  \u25BE", 14, Ui.TEXT, true);
        qb.setGravity(Gravity.CENTER);
        qb.setBackground(Ui.rounded(a, Ui.PANEL2, 12));
        qb.setPadding(Ui.dp(a, 16), Ui.dp(a, 11), Ui.dp(a, 16), Ui.dp(a, 11));
        qb.setOnClickListener(v -> {
            String[] labels = new String[list.length];
            int at = 0;
            for (int i = 0; i < list.length; i++) { labels[i] = list[i][1]; if (list[i][0].equals(cur)) at = i; }
            Ui.dialog(a).setTitle(au ? "Audio format" : "Quality").setSingleChoiceItems(labels, at, (dlg, which) -> {
                Config.setDl(a, key, list[which][0]);
                dlg.dismiss();
                refresh();
            }).show();
        });
        row.addView(qb, Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        optsBox.addView(row, Ui.wrapW(a, 12));

        LinearLayout lh = Ui.hbox(a);
        TextView lab = Ui.withIcon(Ui.label(a, au ? "Save to (music)" : "Save to (videos)"), R.drawable.ic_folder, Ui.MUTED);
        lh.addView(lab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lh.addView(Ui.link(a, "Manage", v -> FolderEditor.show(a, au, () -> { sigOpts = ""; refresh(); })));
        optsBox.addView(lh, Ui.wrapW(a, 6));

        FlowLayout flow = new FlowLayout(a, Ui.dp(a, 8), Ui.dp(a, 8));
        for (final String n : names) {
            flow.addView(Ui.chip(a, n, n.equals(sel), false, v -> { Folders.select(a, au, n); refresh(); }));
        }
        // "+ New folder" is the last chip of the list
        flow.addView(Ui.chip(a, "+ New folder", false, true, v -> FolderEditor.prompt(a, au ? "New music folder" : "New video folder", "", "Create", t -> {
            Folders.add(a, au, t);
            refresh();
        })));
        optsBox.addView(flow, Ui.wrapW(a, 0));
    }

    private void download(String format) {
        String u = Config.extractUrl(url.getText().toString());
        if (u == null) u = clipLink();
        if (u == null) { Ui.toast(a, "Paste a video link first"); return; }
        String f = Folders.selected(a, audio());
        DownloadService.start(a, u, format, f.isEmpty() ? null : f);
        url.setText("");
        Ui.toast(a, "Download started");
        refresh();
    }

    private static String size(long n) {
        return n <= 0 ? "" : n > 1000000000L ? String.format(java.util.Locale.US, "%.1f GB", n / 1e9) : Math.max(1, Math.round(n / 1e6)) + " MB";
    }

    /** Lists every format of the link; picking one downloads exactly that. */
    private void pickFormat() {
        final String u = Config.extractUrl(url.getText().toString());
        if (u == null) { Ui.toast(a, "Paste a video link first"); return; }
        final AlertDialog wait = Ui.dialog(a).setTitle("Reading formats...").setMessage("One moment.").setCancelable(true).show();
        new Thread(() -> {
            try {
                final JSONObject info = Downloader.info(a, u);
                a.runOnUiThread(() -> { wait.dismiss(); showFormats(u, info); });
            } catch (Throwable t) {
                final String m = String.valueOf(t.getMessage());
                a.runOnUiThread(() -> { wait.dismiss(); Ui.dialog(a).setTitle("Could not read formats").setMessage(m.length() > 300 ? m.substring(0, 300) : m).setPositiveButton("OK", null).show(); });
            }
        }).start();
    }

    private void showFormats(final String u, JSONObject info) {
        List<JSONObject> vid = new ArrayList<>(), aud = new ArrayList<>();
        JSONArray fs = info.optJSONArray("formats");
        for (int i = 0; fs != null && i < fs.length(); i++) {
            JSONObject f = fs.optJSONObject(i);
            if (f == null) continue;
            if (!"none".equals(f.optString("v"))) vid.add(f);
            else if (!"none".equals(f.optString("a"))) aud.add(f);
        }
        java.util.Comparator<JSONObject> cmp = (x, y) -> {
            int h = Integer.compare(y.optInt("height"), x.optInt("height"));
            return h != 0 ? h : Long.compare(y.optLong("size"), x.optLong("size"));
        };
        java.util.Collections.sort(vid, cmp);
        java.util.Collections.sort(aud, cmp);
        LinearLayout body = Ui.vbox(a);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 4));
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        body.addView(Ui.text(a, info.optString("title"), 12, Ui.MUTED, false));
        final AlertDialog[] dlg = new AlertDialog[1];
        for (int pass = 0; pass < 2; pass++) {
            List<JSONObject> list = pass == 0 ? vid : aud;
            if (list.isEmpty()) continue;
            body.addView(Ui.label(a, pass == 0 ? "Video" : "Audio only"));
            for (final JSONObject f : list) {
                boolean videoOnly = pass == 0 && "none".equals(f.optString("a"));
                String head = pass == 1 ? "Audio" : (f.optInt("height") > 0 ? f.optInt("height") + "p" : f.optString("note").isEmpty() ? "video" : f.optString("note"))
                        + (f.optInt("fps") > 30 ? "" + f.optInt("fps") : "");
                String codec = pass == 1 ? f.optString("a") : f.optString("v").split("\\.")[0];
                String sz = size(f.optLong("size"));
                String label = head + "  \u00B7  " + f.optString("ext") + "  \u00B7  " + codec + (sz.isEmpty() ? "" : "  \u00B7  " + sz) + (videoOnly ? "\n(video only, audio is added)" : "");
                TextView t = Ui.text(a, label, 14, Ui.TEXT, false);
                t.setBackground(Ui.rounded(a, Ui.PANEL2, 12));
                t.setPadding(Ui.dp(a, 14), Ui.dp(a, 11), Ui.dp(a, 14), Ui.dp(a, 11));
                final String id = f.optString("id");
                final boolean vo = videoOnly;
                t.setOnClickListener(v -> {
                    dlg[0].dismiss();
                    String f2 = Folders.selected(a, audio());
                    DownloadService.start(a, u, vo ? id + "+ba/" + id : id, f2.isEmpty() ? null : f2);
                    url.setText("");
                    Ui.toast(a, "Download started");
                });
                body.addView(t, Ui.wrapW(a, 6));
            }
        }
        if (vid.isEmpty() && aud.isEmpty()) body.addView(Ui.text(a, "No formats listed for this link.", 14, Ui.MUTED, false));
        dlg[0] = Ui.dialog(a).setTitle("Pick a format").setView(sv).setNegativeButton("Close", null).create();
        dlg[0].show();
    }

    // ---------------------------------------------------------------- dynamic sections

    private void paintSetup() {
        Sys.Status s = status;
        List<String[]> todo = new ArrayList<>();
        if (!s.overlay) todo.add(new String[]{"Allow \"Display over other apps\"", "Allow", "overlay"});
        if (!s.notifications) todo.add(new String[]{"Allow notifications", "Allow", "notif"});
        if (!s.shizukuRunning) todo.add(new String[]{"Start Shizuku", "Open", "shizuku"});
        else if (!s.shizukuGranted) todo.add(new String[]{"Let IDM Clone use Shizuku", "Authorize", "auth"});
        if (!s.sidebarOn) {
            todo.add(new String[]{"Turn on IDM Clone in Accessibility (sidebar button)", "Open", "a11y"});
            todo.add(new String[]{"Greyed out? Allow restricted settings first", "Open", "info"});
        }
        StringBuilder sb = new StringBuilder();
        for (String[] t : todo) sb.append(t[2]);
        if (sb.toString().equals(sigSetup)) return;
        sigSetup = sb.toString();
        setupBox.removeAllViews();
        if (todo.isEmpty()) return;
        LinearLayout card = Ui.card(a);
        card.addView(Ui.text(a, "Finish setup", 16, Ui.TEXT, true));
        for (final String[] t : todo) {
            LinearLayout r = Ui.hbox(a);
            r.setPadding(0, Ui.dp(a, 10), 0, 0);
            TextView tx = Ui.text(a, t[0], 14, Ui.MUTED, false);
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(Ui.pill(a, t[1], false, v -> {
                switch (t[2]) {
                    case "overlay": Sys.openOverlaySettings(a); break;
                    case "notif": Sys.requestNotifications(a); break;
                    case "shizuku": if (!Sys.openShizuku(a)) Ui.toast(a, "Shizuku is not installed"); break;
                    case "auth": Sys.requestShizuku(); break;
                    case "a11y": Sys.openAccessibility(a); break;
                    default: Sys.openAppInfo(a);
                }
            }), Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
            card.addView(r);
        }
        setupBox.addView(card);
    }

    private void paintWatch() {
        binding = true;
        watchSwitch.setChecked(status.watching);
        binding = false;
        watchMsg.setText(status.message == null || status.message.isEmpty() ? "Off" : status.message);
    }

    private void paintLive() {
        List<Live.Item> items = Live.all();
        StringBuilder sb = new StringBuilder();
        for (Live.Item i : items) sb.append(System.identityHashCode(i)).append(i.pct).append(i.title).append(i.running).append(';');
        if (sb.toString().equals(sigLive)) return;
        sigLive = sb.toString();
        liveBox.removeAllViews();
        if (items.isEmpty()) return;
        LinearLayout card = Ui.card(a);
        card.addView(Ui.text(a, "Downloading", 16, Ui.TEXT, true));
        for (final Live.Item it : items) {
            LinearLayout r = Ui.vbox(a);
            r.setPadding(0, Ui.dp(a, 12), 0, 0);
            LinearLayout top = Ui.hbox(a);
            String name = !it.title.isEmpty() ? it.title : it.url.replaceFirst("^https?://(www\\.)?", "");
            TextView t = Ui.oneLine(Ui.text(a, name, 14, Ui.TEXT, false));
            top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(Ui.link(a, "Cancel", v -> { Live.cancel(it); sigLive = ""; refresh(); }));
            r.addView(top);
            ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setIndeterminate(!it.running || it.pct < 0);
            if (it.pct >= 0) pb.setProgress(it.pct);
            pb.setProgressTintList(ColorStateList.valueOf(Ui.CYAN));
            pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.CYAN));
            r.addView(pb, Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 6), 0, 6, 0, 2));
            String st = !it.running ? "Waiting" : it.pct >= 0 ? "Downloading  " + it.pct + "%" : "Getting ready...";
            if (!it.folder.isEmpty()) st += "  \u00B7  " + it.folder;
            r.addView(Ui.text(a, st, 11, Ui.MUTED, false));
            card.addView(r);
        }
        liveBox.addView(card);
    }

    private void paintFailed(List<Rows.Group> groups) {
        final List<Rows.Group> failed = new ArrayList<>();
        for (Rows.Group g : groups) if ("failed".equals(g.state) && !g.failedIds.isEmpty()) failed.add(g);
        StringBuilder sb = new StringBuilder();
        for (Rows.Group g : failed) sb.append(g.key).append(g.time);
        if (sb.toString().equals(sigFailed)) return;
        sigFailed = sb.toString();
        failedBox.removeAllViews();
        if (failed.isEmpty()) return;
        LinearLayout card = Ui.card(a);
        LinearLayout head = Ui.hbox(a);
        head.addView(Ui.text(a, "Failed (" + failed.size() + ")", 16, Ui.TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.pill(a, "Retry all", true, v -> {
            for (Rows.Group g : failed) DownloadService.start(a, g.url, null, Rows.folderName(a, g.folder));
            Ui.toast(a, "Retrying " + failed.size() + "...");
        }));
        card.addView(head);
        for (Rows.Group g : failed) {
            card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
            card.addView(Rows.group(a, g, true, () -> { sigFailed = ""; sigRecent = ""; refresh(); }));
        }
        failedBox.addView(card);
    }

    private void paintRecent(List<Rows.Group> groups) {
        final List<Rows.Group> shown = new ArrayList<>();
        for (Rows.Group g : groups) if ("done".equals(g.state)) shown.add(g);
        java.util.Collections.sort(shown, (x, y) -> Long.compare(y.time, x.time));
        while (shown.size() > 5) shown.remove(shown.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (Rows.Group g : shown) sb.append(g.key).append(g.hereDone).append(g.savedOn).append(g.time);
        if (sb.toString().equals(sigRecent)) return;
        sigRecent = sb.toString();
        recentBox.removeAllViews();
        if (shown.isEmpty()) return;
        LinearLayout card = Ui.card(a);
        LinearLayout head = Ui.hbox(a);
        head.addView(Ui.text(a, "Recent", 16, Ui.TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.link(a, "See all", v -> a.showTab(1)));
        card.addView(head);
        for (Rows.Group g : shown) {
            card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
            card.addView(Rows.group(a, g, false, () -> { sigRecent = ""; refresh(); }));
        }
        recentBox.addView(card);
    }
}
