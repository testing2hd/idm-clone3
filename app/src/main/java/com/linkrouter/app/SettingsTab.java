package com.linkrouter.app;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** All settings, in a few groups that open when tapped. Every yt-dlp option the app has is here. */
final class SettingsTab implements Tab {
    private static final int CHECK = 0, SELECT = 1, TEXT = 2, AREA = 3, MULTI = 4, TREE = 5, FOLDERS = 6;

    private static final class F {
        final String key, label;
        final int type;
        final String[][] opts;
        final boolean audio;
        F(String key, String label, int type, String[][] opts, boolean audio) { this.key = key; this.label = label; this.type = type; this.opts = opts; this.audio = audio; }
    }

    private static F f(String k, String l, int t) { return new F(k, l, t, null, false); }
    private static F f(String k, String l, int t, String[][] o) { return new F(k, l, t, o, false); }
    private static F f(String k, String l, int t, boolean audio) { return new F(k, l, t, null, audio); }

    private static final String[][] SB = {{"sponsor", "Sponsor"}, {"intro", "Intro"}, {"outro", "Outro / end card"}, {"selfpromo", "Self-promotion"},
            {"interaction", "Like / subscribe reminder"}, {"preview", "Preview / recap"}, {"filler", "Filler"}, {"music_offtopic", "Non-music part"}};

    private static final Object[][] GROUPS = {
        {"Appearance", null},
        {"Folders", new F[]{
            f("videoFolders", "Video folders", FOLDERS, false),
            f("audioFolders", "Music folders", FOLDERS, true),
            f("videoTree", "Keep videos inside a folder of the phone", TREE, false),
            f("audioTree", "Keep music inside a folder of the phone", TREE, true),
            f("askFolder", "Ask where to save when I tap the sidebar button", CHECK),
            f("folder", "Default video folder name (inside Movies)", TEXT),
            f("audioFolder", "Default music folder name (inside Music)", TEXT)}},
        {"Video & audio", new F[]{
            f("container", "Video format", SELECT, new String[][]{{"mp4", "MP4"}, {"mkv", "MKV"}, {"webm", "WebM"}}),
            f("vcodec", "Preferred video codec", SELECT, new String[][]{{"h264", "H.264 (plays everywhere)"}, {"vp9", "VP9"}, {"av1", "AV1"}, {"any", "Any (highest quality)"}}),
            f("audioQuality", "Audio quality", SELECT, new String[][]{{"0", "Best"}, {"5", "Medium"}, {"9", "Small"}})}},
        {"Playlists & clips", new F[]{
            f("playlist", "Download the whole playlist", CHECK),
            f("playlistItems", "Playlist items (e.g. 1-5,8)", TEXT),
            f("sections", "Only this part (e.g. *1:30-2:45)", TEXT),
            f("archive", "Skip videos already downloaded", CHECK)}},
        {"Subtitles & extras", new F[]{
            f("subs", "Subtitles", SELECT, new String[][]{{"none", "None"}, {"embed", "Embed in video"}, {"file", "Separate file"}}),
            f("subLangs", "Subtitle languages (e.g. en.*,ne,all)", TEXT),
            f("autoSubs", "Include auto-generated subtitles", CHECK),
            f("embedThumb", "Embed thumbnail", CHECK),
            f("embedMeta", "Embed metadata", CHECK),
            f("embedChapters", "Embed chapters", CHECK)}},
        {"SponsorBlock", new F[]{
            f("sponsorblock", "When a segment is found", SELECT, new String[][]{{"off", "Do nothing"}, {"remove", "Cut it out"}, {"mark", "Mark as chapters"}}),
            f("sbCats", "Which segments", MULTI, SB)}},
        {"Speed & network", new F[]{
            f("threads", "Parts downloaded at once (1-16)", TEXT),
            f("retries", "Retries", TEXT),
            f("rate", "Speed limit (e.g. 2M, 500K)", TEXT),
            f("proxy", "Proxy (e.g. socks5://host:1080)", TEXT),
            f("userAgent", "User agent", TEXT),
            f("geo", "Pretend to be in country (e.g. US)", TEXT),
            f("ipv4", "Use IPv4 only", CHECK),
            f("noCert", "Ignore certificate errors", CHECK),
            f("liveFromStart", "Record live streams from the start", CHECK)}},
        {"Apps", null},
        {"Engine", null},
        {"Advanced", new F[]{
            f("template", "File name template (yt-dlp -o syntax)", TEXT),
            f("restrict", "Safe file names (ASCII only)", CHECK),
            f("extra", "Extra yt-dlp arguments (any option)", AREA),
            f("cookies", "Cookies (Netscape cookies.txt) for private or age-limited videos", AREA)}},
    };

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout col;
    private final Set<String> open = new HashSet<>();
    private TextView syncSummary;
    private AlertDialog syncDialog;

    SettingsTab(MainActivity act) {
        a = act;
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        col = Ui.vbox(a);
        col.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), Ui.dp(a, 24));
        scroll.addView(col);
        rebuild();
    }

    @Override public View view() { return scroll; }

    @Override public void shown() { rebuild(); }

    @Override
    public void refresh() {
        if (syncSummary != null) syncSummary.setText(syncText());
    }

    private String syncText() {
        return Sync.signedIn(a) ? "Signed in as " + Sync.email(a) + (Sync.message(a).isEmpty() ? "" : "  \u00B7  " + Sync.message(a))
                : "Not signed in. Tap to sign in with the same account as the PC.";
    }

    private void rebuild() {
        int y = scroll.getScrollY();
        col.removeAllViews();

        // ---- sync with the PC
        LinearLayout sync = Ui.card(a);
        LinearLayout syncHead = Ui.vbox(a);
        syncHead.addView(Ui.withIcon(Ui.text(a, "Sync with PC", 16, Ui.TEXT, true), R.drawable.ic_sync, Ui.PURPLE));
        syncSummary = Ui.text(a, syncText(), 12, Ui.MUTED, false);
        syncHead.addView(syncSummary, Ui.wrapW(a, 2));
        syncHead.setOnClickListener(v -> openSync());
        sync.addView(syncHead);
        if (Sync.signedIn(a)) addSyncOptions(sync);
        col.addView(sync);

        for (Object[] g : GROUPS) {
            final String title = (String) g[0];
            LinearLayout card = Ui.card(a);
            final boolean isOpen = open.contains(title);
            LinearLayout head = Ui.hbox(a);
            head.addView(Ui.text(a, title, 16, Ui.TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(Ui.text(a, isOpen ? "\u25B4" : "\u25BE", 16, Ui.MUTED, true));
            head.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
            head.setOnClickListener(v -> { if (!open.remove(title)) open.add(title); rebuild(); });
            card.addView(head);
            if (isOpen) {
                if (g[1] != null) for (F fd : (F[]) g[1]) addField(card, fd);
                else if (title.equals("Apps")) addApps(card);
                else if (title.equals("Appearance")) addAppearance(card);
                else addEngine(card);
                if (title.equals("Advanced")) card.addView(row("Show test popup", "Check the copied-link popup", () -> {
                    startActivity(new android.content.Intent(a, PopupActivity.class).putExtra("url", "https://youtu.be/dQw4w9WgXcQ"));
                }));
            }
            col.addView(card);
        }
        final int keep = y;
        scroll.post(() -> scroll.scrollTo(0, keep));
    }

    private void startActivity(android.content.Intent i) { a.startActivity(i); }

    // ---------------------------------------------------------------- rows

    private View row(String title, String value, final Runnable click) {
        LinearLayout r = Ui.vbox(a);
        r.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 4));
        r.addView(Ui.text(a, title, 14, Ui.TEXT, false));
        if (value != null && !value.isEmpty()) {
            TextView v = Ui.text(a, value, 12, Ui.MUTED, false);
            v.setMaxLines(2);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(v);
        }
        if (click != null) r.setOnClickListener(v -> click.run());
        return r;
    }

    private void addField(final LinearLayout card, final F fd) {
        final JSONObject d = Config.dl(a);
        card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
        switch (fd.type) {
            case CHECK: {
                LinearLayout r = Ui.hbox(a);
                r.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 2));
                TextView t = Ui.text(a, fd.label, 14, Ui.TEXT, false);
                r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                Switch sw = Ui.toggle(a, d.optBoolean(fd.key, false));
                sw.setOnCheckedChangeListener((b, on) -> Config.setDl(a, fd.key, on));
                r.addView(sw, Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10, 0, 0, 0));
                card.addView(r);
                break;
            }
            case SELECT: {
                final String cur = d.optString(fd.key, fd.opts[0][0]);
                String shown = cur;
                int at = 0;
                for (int i = 0; i < fd.opts.length; i++) if (fd.opts[i][0].equals(cur)) { shown = fd.opts[i][1]; at = i; }
                final int sel = at;
                card.addView(row(fd.label, shown, () -> {
                    String[] labels = new String[fd.opts.length];
                    for (int i = 0; i < labels.length; i++) labels[i] = fd.opts[i][1];
                    Ui.dialog(a).setTitle(fd.label).setSingleChoiceItems(labels, sel, (dlg, which) -> {
                        Config.setDl(a, fd.key, fd.opts[which][0]);
                        dlg.dismiss();
                        rebuild();
                    }).show();
                }));
                break;
            }
            case TEXT:
            case AREA: {
                final String cur = d.optString(fd.key, "");
                card.addView(row(fd.label, cur.isEmpty() ? "Not set" : cur, () -> {
                    final EditText e = Ui.edit(a, fd.label, cur, fd.type == AREA);
                    LinearLayout body = Ui.dialogBody(a);
                    body.addView(e);
                    AlertDialog dlg = Ui.dialog(a).setTitle(fd.label).setView(body)
                            .setPositiveButton("Save", (x, w) -> { Config.setDl(a, fd.key, e.getText().toString().trim()); rebuild(); })
                            .setNegativeButton("Cancel", null).create();
                    dlg.show();
                    Ui.showKeyboard(e);
                }));
                break;
            }
            case MULTI: {
                final String cur = d.optString(fd.key, "");
                final List<String> sel = new ArrayList<>();
                for (String s : cur.split(",")) if (!s.trim().isEmpty()) sel.add(s.trim());
                final boolean all = sel.contains("all");
                String summary = all ? "All segments" : sel.isEmpty() ? "None" : sel.size() + " selected";
                card.addView(row(fd.label, summary, () -> {
                    final boolean[] on = new boolean[fd.opts.length];
                    String[] labels = new String[fd.opts.length];
                    for (int i = 0; i < on.length; i++) { labels[i] = fd.opts[i][1]; on[i] = all || sel.contains(fd.opts[i][0]); }
                    Ui.dialog(a).setTitle(fd.label).setMultiChoiceItems(labels, on, (dlg, which, checked) -> on[which] = checked)
                            .setPositiveButton("Save", (x, w) -> {
                                List<String> out = new ArrayList<>();
                                for (int i = 0; i < on.length; i++) if (on[i]) out.add(fd.opts[i][0]);
                                Config.setDl(a, fd.key, out.size() == on.length ? "all" : String.join(",", out));
                                rebuild();
                            }).setNegativeButton("Cancel", null).show();
                }));
                break;
            }
            case TREE: {
                final String name = d.optString(fd.key + "Name", "");
                final boolean has = !d.optString(fd.key, "").isEmpty();
                card.addView(row(fd.label, has ? name : "Not set (uses Movies / Music)", () -> {
                    String[] items = has ? new String[]{"Choose a folder...", "Reset"} : new String[]{"Choose a folder..."};
                    Ui.dialog(a).setTitle(fd.label).setItems(items, (dlg, which) -> {
                        if (which == 0) a.pickTree(fd.audio, this::rebuild);
                        else { Config.setDl(a, fd.key, null); Config.setDl(a, fd.key + "Name", null); rebuild(); }
                    }).show();
                }));
                break;
            }
            default: {   // FOLDERS
                int n = Folders.get(a, fd.audio).size();
                card.addView(row(fd.label, n + (n == 1 ? " folder" : " folders") + " - tap to edit", () -> FolderEditor.show(a, fd.audio, this::rebuild)));
            }
        }
    }

    // ---------------------------------------------------------------- appearance

    private void addAppearance(LinearLayout card) {
        final String[][] opts = {{"light", "Light"}, {"dark", "Dark"}, {"auto", "Same as the phone"}};
        String cur = a.getSharedPreferences("ui", 0).getString("theme", "light");
        int at = 0;
        for (int i = 0; i < opts.length; i++) if (opts[i][0].equals(cur)) at = i;
        final int sel = at;
        card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
        card.addView(row("Colours", opts[at][1], () -> {
            String[] labels = {opts[0][1], opts[1][1], opts[2][1]};
            Ui.dialog(a).setTitle("Colours").setSingleChoiceItems(labels, sel, (dlg, which) -> {
                a.getSharedPreferences("ui", 0).edit().putString("theme", opts[which][0]).apply();
                dlg.dismiss();
                a.applyTheme();
            }).show();
        }));
    }

    // ---------------------------------------------------------------- what to sync + settings backup

    private void addSyncOptions(LinearLayout card) {
        String[][] items = {{"history", "Download history and failed list"}, {"folders", "Folder names (video and music)"},
                {"settings", "Back up this phone's settings"}, {"private", "Include proxy and cookies in the backup"}};
        card.addView(Ui.label(a, "What to sync"), Ui.wrapW(a, 8));
        for (final String[] it : items) {
            LinearLayout r = Ui.hbox(a);
            r.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 2));
            r.addView(Ui.text(a, it[1], 14, Ui.TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Switch sw = Ui.toggle(a, Sync.opt(a, it[0]));
            sw.setOnCheckedChangeListener((b, on) -> Sync.setOpt(a, it[0], on));
            r.addView(sw);
            card.addView(r);
        }
        long at = Sync.lastBackup(a);
        card.addView(Ui.text(a, at > 0 ? "Last settings backup: " + new java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(at))
                : "No settings backup yet. The PC keeps its own, separate backup.", 12, Ui.MUTED, false), Ui.wrapW(a, 8));
        LinearLayout btns = Ui.hbox(a);
        btns.addView(Ui.pill(a, "Back up now", true, v -> {
            Ui.toast(a, "Backing up...");
            new Thread(() -> {
                String m;
                try { Sync.backupNow(a); m = "Backed up"; } catch (Throwable t) { m = String.valueOf(t.getMessage()); }
                final String msg = m;
                a.runOnUiThread(() -> { Ui.toast(a, msg); rebuild(); });
            }).start();
        }), Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        btns.addView(Ui.pill(a, "Restore...", false, v -> restore()));
        card.addView(btns, Ui.wrapW(a, 10));
    }

    private void restore() {
        Ui.toast(a, "Looking for your backup...");
        new Thread(() -> {
            JSONObject res = null;
            String err = "";
            try { res = Sync.fetchSettings(a); } catch (Throwable t) { err = String.valueOf(t.getMessage()); }
            final JSONObject r = res;
            final String e = err;
            a.runOnUiThread(() -> {
                if (!e.isEmpty()) { Ui.toast(a, e); return; }
                if (r == null) { Ui.toast(a, "There is no backup of this phone's settings yet."); return; }
                String when = new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(r.optLong("updated")));
                Ui.dialog(a).setTitle("Restore settings?").setMessage("Backup from " + when + " (" + r.optString("by") + "). Your current settings will be replaced.")
                        .setPositiveButton("Restore", (x, w) -> {
                            try { Sync.restoreSettings(a, r.getJSONObject("data")); } catch (Throwable t) { Ui.toast(a, "Could not restore"); }
                            a.applyTheme();
                        }).setNegativeButton("Cancel", null).show();
            });
        }).start();
    }

    // ---------------------------------------------------------------- open-with apps

    private void addApps(LinearLayout card) {
        JSONArray apps = Config.load(a).optJSONArray("apps");
        card.addView(Ui.text(a, "Shown in the popup when you copy a link.", 12, Ui.MUTED, false), Ui.wrapW(a, 6));
        for (int i = 0; apps != null && i < apps.length(); i++) {
            final int idx = i;
            JSONObject o = apps.optJSONObject(i);
            if (o == null) continue;
            String pkg = o.optString("pkg").trim();
            String st = pkg.isEmpty() ? "" : Sys.installed(a, pkg) ? "Installed" : "Not installed";
            card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
            card.addView(row(o.optString("label", pkg), pkg + (st.isEmpty() ? "" : "  \u00B7  " + st), () -> editApp(idx)));
        }
        card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
        TextView add = Ui.text(a, "+ Add app", 14, Ui.SOFT, true);
        add.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 4));
        add.setOnClickListener(v -> editApp(-1));
        card.addView(add);
    }

    private void editApp(final int idx) {
        final JSONArray apps = Config.load(a).optJSONArray("apps") == null ? new JSONArray() : Config.load(a).optJSONArray("apps");
        JSONObject o = idx >= 0 ? apps.optJSONObject(idx) : new JSONObject();
        final EditText label = Ui.edit(a, "Name shown in popup", o.optString("label"), false);
        final EditText pkg = Ui.edit(a, "Package, e.g. com.example.app", o.optString("pkg"), false);
        LinearLayout body = Ui.dialogBody(a);
        body.addView(Ui.pill(a, "Choose an installed app", false, v -> {
            final List<String[]> list = Sys.launcherApps(a);
            String[] names = new String[list.size()];
            for (int i = 0; i < names.length; i++) names[i] = list.get(i)[0];
            Ui.dialog(a).setTitle("Installed apps").setItems(names, (dlg, which) -> {
                label.setText(list.get(which)[0]);
                pkg.setText(list.get(which)[1]);
            }).show();
        }));
        body.addView(label, Ui.wrapW(a, 10));
        body.addView(pkg, Ui.wrapW(a, 8));
        AlertDialog.Builder b = Ui.dialog(a).setTitle(idx >= 0 ? "Edit app" : "Add app").setView(body)
                .setPositiveButton("Save", (x, w) -> {
                    try {
                        JSONObject n = new JSONObject().put("label", label.getText().toString().trim()).put("pkg", pkg.getText().toString().trim());
                        if (idx >= 0) apps.put(idx, n); else apps.put(n);
                        Config.setTop(a, "apps", apps);
                    } catch (Exception ignored) { }
                    rebuild();
                }).setNegativeButton("Cancel", null);
        if (idx >= 0) b.setNeutralButton("Remove", (x, w) -> {
            JSONArray n = new JSONArray();
            for (int i = 0; i < apps.length(); i++) if (i != idx) n.put(apps.opt(i));
            Config.setTop(a, "apps", n);
            rebuild();
        });
        b.show();
    }

    // ---------------------------------------------------------------- engine

    private void addEngine(final LinearLayout card) {
        Sys.Status s = Sys.status(a);
        String up = s.engineUpdated > 0 ? new java.util.Date(s.engineUpdated).toString() : "never";
        card.addView(Ui.text(a, "yt-dlp " + (s.engine == null ? "not ready yet" : s.engine) + "  \u00B7  updated " + up
                + "\nIt also updates itself every 12 hours and after a failed download.", 12, Ui.MUTED, false), Ui.wrapW(a, 6));
        card.addView(Ui.divider(a), Ui.lp(a, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 8, 0, 0));
        card.addView(row("Update engine now", null, () -> {
            Ui.toast(a, "Updating engine...");
            new Thread(() -> {
                String r;
                try { r = Downloader.updateEngine(a); } catch (Throwable t) { r = String.valueOf(t.getMessage()); }
                final String msg = r;
                a.runOnUiThread(() -> { Ui.toast(a, msg); rebuild(); });
            }).start();
        }));
        addField(card, f("channel", "Update channel", SELECT, new String[][]{{"nightly", "Nightly (fixes arrive first)"}, {"stable", "Stable"}}));
    }

    // ---------------------------------------------------------------- sync account

    void openSync() {
        if (syncDialog != null && syncDialog.isShowing()) return;
        LinearLayout body = Ui.dialogBody(a);
        if (Sync.signedIn(a)) {
            body.addView(Ui.text(a, "Signed in as " + Sync.email(a) + ".\nHistory, failed downloads and folder names match on this phone and the PC.", 14, Ui.MUTED, false));
            syncDialog = Ui.dialog(a).setTitle("Sync with PC").setView(body)
                    .setPositiveButton("Sync now", (x, w) -> Sync.syncAsync(a))
                    .setNegativeButton("Sign out", (x, w) -> { Sync.signOut(a); rebuild(); })
                    .setNeutralButton("Close", null).create();
            syncDialog.show();
            return;
        }
        body.addView(Ui.text(a, "Use the same email and password as in the PC app.", 13, Ui.MUTED, false));
        final EditText email = Ui.edit(a, "Email", "", false);
        email.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText pw = Ui.edit(a, "Password (6+ characters)", "", false);
        pw.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final TextView say = Ui.text(a, "", 12, Ui.WARN, false);
        body.addView(email, Ui.wrapW(a, 10));
        body.addView(pw, Ui.wrapW(a, 8));
        body.addView(say, Ui.wrapW(a, 8));
        final AlertDialog d = Ui.dialog(a).setTitle("Sync with PC").setView(body)
                .setPositiveButton("Sign in", null).setNegativeButton("Create account", null).setNeutralButton("Cancel", null).create();
        syncDialog = d;
        d.setOnShowListener(x -> {
            View.OnClickListener go = null;
            for (final int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
                final boolean create = which == AlertDialog.BUTTON_NEGATIVE;
                d.getButton(which).setOnClickListener(v -> {
                    final String em = email.getText().toString().trim(), pa = pw.getText().toString();
                    if (em.isEmpty() || pa.isEmpty()) { say.setText("Type your email and password."); return; }
                    say.setTextColor(Ui.MUTED);
                    say.setText(create ? "Creating account..." : "Signing in...");
                    new Thread(() -> {
                        try {
                            Sync.signIn(a, em, pa, create);
                            a.runOnUiThread(() -> { d.dismiss(); rebuild(); });
                            Sync.syncNow(a);
                        } catch (Throwable t) {
                            final String m = String.valueOf(t.getMessage());
                            a.runOnUiThread(() -> { say.setTextColor(Ui.WARN); say.setText(m); });
                        }
                    }).start();
                });
            }
        });
        d.show();
    }
}
