package com.linkrouter.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.database.Cursor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.mapper.VideoFormat;
import com.yausername.youtubedl_android.mapper.VideoInfo;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Runs yt-dlp with the user's settings, keeps it updated, saves results to the gallery. */
final class Downloader {
    private Downloader() { }

    interface Progress { void update(int percent, String line); }

    static final class Result { Uri uri; int count; String name; }

    static final long DAY = 24L * 3600 * 1000;
    private static final String PREFS = "engine";
    private static final Set<String> TEMP = new HashSet<>(Arrays.asList("part", "ytdl", "temp"));
    private static final Set<String> AUDIO = new HashSet<>(Arrays.asList("m4a", "mp3", "opus", "aac", "flac", "wav", "ogg", "m4b"));
    private static final Set<String> VIDEO = new HashSet<>(Arrays.asList("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "ts"));
    private static boolean ready;
    static volatile String currentId;
    static volatile boolean cancelled;

    static synchronized void ensureInit(Context c) throws Exception {
        if (ready) return;
        YoutubeDL.getInstance().init(c.getApplicationContext());
        FFmpeg.getInstance().init(c.getApplicationContext());
        ready = true;
    }

    static String version(Context c) {
        try { return YoutubeDL.getInstance().version(c.getApplicationContext()); } catch (Throwable t) { return null; }
    }

    static long lastUpdate(Context c) { return c.getSharedPreferences(PREFS, 0).getLong("last", 0); }

    /** Fetches the newest yt-dlp from GitHub. Returns a short status string. */
    static synchronized String updateEngine(Context c) throws Exception {
        ensureInit(c);
        boolean nightly = !"stable".equals(Config.dl(c).optString("channel", "nightly"));
        YoutubeDL.UpdateChannel ch = nightly ? YoutubeDL.UpdateChannel._NIGHTLY : YoutubeDL.UpdateChannel._STABLE;
        YoutubeDL.UpdateStatus s = YoutubeDL.getInstance().updateYoutubeDL(c.getApplicationContext(), ch);
        c.getSharedPreferences(PREFS, 0).edit().putLong("last", System.currentTimeMillis()).apply();
        return s == YoutubeDL.UpdateStatus.DONE ? "Updated" : "Already up to date";
    }

    static void updateIfStale(Context c) {
        if (System.currentTimeMillis() - lastUpdate(c) < DAY) return;
        try { updateEngine(c); } catch (Throwable ignored) { }
    }

    static void cancel() {
        cancelled = true;
        String id = currentId;
        if (id != null) { try { YoutubeDL.getInstance().destroyProcessById(id); } catch (Throwable ignored) { } }
    }

    // ---------- history (synced with the desktop app through Sync) ----------

    static void addHistory(Context c, String url, String title, String status) { addHistory(c, url, title, status, null, null, null); }

    static void addHistory(Context c, String url, String title, String status, String uri) { addHistory(c, url, title, status, uri, null, null); }

    /** One entry per video and device. A retry of a failed link replaces the failure. */
    static synchronized void addHistory(Context c, String url, String title, String status, String uri, String error, String folder) {
        try {
            String id = Sync.id(url, Sync.device());
            String key = Sync.norm(url);
            long now = System.currentTimeMillis();
            JSONObject e = new JSONObject().put("id", id).put("url", url).put("title", title == null || title.isEmpty() ? url : title)
                    .put("status", status).put("time", now).put("updated", now).put("uri", uri == null ? "" : uri)
                    .put("device", Sync.device()).put("error", error == null ? "" : error).put("folder", folder == null ? "" : folder)
                    .put("kind", "video").put("sy", false);
            JSONArray old = history(c);
            JSONArray nw = new JSONArray();
            nw.put(e);
            for (int i = 0; i < old.length() && nw.length() < 300; i++) {
                JSONObject o = old.getJSONObject(i);
                boolean same = id.equals(o.optString("id"))
                        || (Sync.device().equals(o.optString("device")) && key.equals(Sync.norm(o.optString("url"))));
                if (!same) nw.put(o);       // replaces this device's earlier entry of the same video (also an old-style one)
            }
            c.getSharedPreferences(PREFS, 0).edit().putString("history", nw.toString()).apply();
        } catch (Exception ignored) { }
        Sync.syncAsync(c);
    }

    /** All entries, newest first (removed ones included - they are only markers for the other device). */
    static JSONArray history(Context c) {
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(PREFS, 0).getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) {          // entries saved by older versions get an id
                JSONObject e = a.getJSONObject(i);
                if (e.optString("id").isEmpty()) {
                    e.put("id", Sync.id(e.optString("url")));
                    if (!e.has("updated")) e.put("updated", e.optLong("time", 0));
                    if (!e.has("device")) e.put("device", Sync.device());
                    if ("failed".equals(e.optString("status")) && e.optString("error").isEmpty()) e.put("error", e.optString("title"));
                }
            }
            return a;
        } catch (Exception e) { return new JSONArray(); }
    }

    /** The folder this same video was saved in before (on this phone or the PC), or null. */
    static String folderFor(Context c, String url) {
        String key = Sync.norm(url), best = null;
        long bestTime = -1;
        JSONArray a = visibleHistory(c, 300);
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null || !"done".equals(e.optString("status")) || e.optString("folder").trim().isEmpty()) continue;
            if (key.equals(Sync.norm(e.optString("url"))) && e.optLong("time", 0) > bestTime) { best = e.optString("folder").trim(); bestTime = e.optLong("time", 0); }
        }
        return best;
    }

    /** What the screens show: everything except removed entries. */
    static JSONArray visibleHistory(Context c, int limit) {
        JSONArray out = new JSONArray();
        JSONArray a = history(c);
        for (int i = 0; i < a.length() && out.length() < limit; i++) {
            JSONObject e = a.optJSONObject(i);
            if (e != null && !"removed".equals(e.optString("status"))) out.put(e);
        }
        return out;
    }

    private static void saveHistory(Context c, List<JSONObject> list) {
        java.util.Collections.sort(list, (x, y) -> Long.compare(y.optLong("time", 0), x.optLong("time", 0)));
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.size() && i < 300; i++) out.put(list.get(i));
        c.getSharedPreferences(PREFS, 0).edit().putString("history", out.toString()).apply();
    }

    private static List<JSONObject> historyList(Context c) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray a = history(c);
        for (int i = 0; i < a.length(); i++) { JSONObject e = a.optJSONObject(i); if (e != null) list.add(e); }
        return list;
    }

    static synchronized List<JSONObject> unsynced(Context c) {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject e : historyList(c)) if (!e.optBoolean("sy", false)) out.add(e);
        return out;
    }

    /** ids look like "id@updated": an entry changed after it was uploaded stays waiting. */
    static synchronized void markSynced(Context c, List<String> ids) {
        List<JSONObject> list = historyList(c);
        for (JSONObject e : list) {
            if (ids.contains(e.optString("id") + "@" + e.optLong("updated", 0))) { try { e.put("sy", true); } catch (Exception ignored) { } }
        }
        saveHistory(c, list);
    }

    static synchronized void markAllUnsynced(Context c) {
        List<JSONObject> list = historyList(c);
        for (JSONObject e : list) { try { e.put("sy", false); } catch (Exception ignored) { } }
        saveHistory(c, list);
    }

    /** Hides an entry here and on the other devices (used for "Remove" in the failed list). */
    static synchronized void removeHistory(Context c, String id) {
        List<JSONObject> list = historyList(c);
        for (JSONObject e : list) {
            if (id.equals(e.optString("id"))) {
                try { e.put("status", "removed").put("updated", System.currentTimeMillis()).put("sy", false); } catch (Exception ignored) { }
            }
        }
        saveHistory(c, list);
        Sync.syncAsync(c);
    }

    /** Merges entries pulled from the cloud: the newer change of each link wins. */
    static synchronized void mergeRemote(Context c, List<JSONObject> remote) {
        if (remote.isEmpty()) return;
        List<JSONObject> list = historyList(c);
        java.util.Map<String, JSONObject> map = new java.util.LinkedHashMap<>();
        for (JSONObject e : list) map.put(e.optString("id"), e);
        boolean changed = false;
        for (JSONObject r : remote) {
            try {
                String id = r.getString("id");
                JSONObject l = map.get(id);
                if (l != null && r.optLong("updated", 0) <= l.optLong("updated", 0)) continue;
                JSONObject n = new JSONObject(r.toString());
                n.put("sy", true);
                n.put("uri", l != null && "done".equals(r.optString("status")) ? l.optString("uri", "") : "");
                map.put(id, n);
                changed = true;
            } catch (Exception ignored) { }
        }
        if (changed) saveHistory(c, new ArrayList<>(map.values()));
    }

    // ---------- format list ----------

    /** Lists the formats a link offers, so the user can pick one. */
    static JSONObject info(Context c, String url) throws Exception {
        ensureInit(c);
        YoutubeDLRequest r = new YoutubeDLRequest(url);
        r.addOption("--no-playlist");
        network(c, r, Config.dl(c));
        VideoInfo vi = YoutubeDL.getInstance().getInfo(r);
        JSONArray arr = new JSONArray();
        if (vi.getFormats() != null) {
            for (VideoFormat f : vi.getFormats()) {
                String ext = f.getExt() == null ? "" : f.getExt();
                if (ext.equals("mhtml") || f.getFormatId() == null) continue;
                String v = f.getVcodec() == null ? "none" : f.getVcodec();
                String a = f.getAcodec() == null ? "none" : f.getAcodec();
                long size = f.getFileSize() > 0 ? f.getFileSize() : f.getFileSizeApproximate();
                arr.put(new JSONObject().put("id", f.getFormatId()).put("ext", ext).put("height", f.getHeight())
                        .put("fps", f.getFps()).put("v", v).put("a", a)
                        .put("note", f.getFormatNote() == null ? "" : f.getFormatNote()).put("size", size));
            }
        }
        return new JSONObject().put("title", vi.getTitle() == null ? url : vi.getTitle()).put("formats", arr);
    }

    // ---------- download ----------

    /** Downloads, retrying once after an engine update if it fails. fmt is an optional yt-dlp format selector. */
    static Result download(Context c, String url, String fmt, Progress p) throws Exception { return download(c, url, fmt, null, p); }

    /** folder overrides the default folder name for this one download (the sidebar picker). */
    static Result download(Context c, String url, String fmt, String folder, Progress p) throws Exception {
        cancelled = false;
        if (b(Config.dl(c), "archive")) {
            String have = alreadyDownloaded(c, url);
            if (have != null) throw new Exception("Already downloaded: " + have);
        }
        ensureInit(c);
        updateIfStale(c);
        File dir = new File(c.getExternalFilesDir(null), "tmp/" + System.currentTimeMillis());
        dir.mkdirs();
        try {
            try {
                run(c, url, fmt, dir, p);
            } catch (Exception first) {
                if (cancelled) throw first;
                p.update(-1, "Download failed, updating engine and retrying...");
                updateEngine(c);
                run(c, url, fmt, dir, p);
            }
            return save(c, dir, folder);
        } finally {
            currentId = null;
            deleteAll(dir);
        }
    }

    /** Name of an earlier download of this link whose file still exists on the phone, else null. Deleted files do not count. */
    private static String alreadyDownloaded(Context c, String url) {
        try {
            JSONArray h = history(c);
            for (int i = 0; i < h.length(); i++) {
                JSONObject e = h.getJSONObject(i);
                if (!"done".equals(e.optString("status")) || !url.equals(e.optString("url"))) continue;
                String uri = e.optString("uri");
                if (!uri.isEmpty() && fileExists(c, uri)) return e.optString("title");
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static boolean fileExists(Context c, String uri) {
        try {
            Uri u = Uri.parse(uri);
            try (android.database.Cursor q = c.getContentResolver().query(u, new String[]{MediaStore.MediaColumns._ID}, null, null, null)) {
                if (q == null || !q.moveToFirst()) return false;
            }
            try (android.content.res.AssetFileDescriptor f = c.getContentResolver().openAssetFileDescriptor(u, "r")) {
                return f != null;
            }
        } catch (Throwable t) { return false; }
    }

    private static String s(JSONObject d, String k, String def) { return d.optString(k, def).trim(); }
    private static boolean b(JSONObject d, String k) { return d.optBoolean(k, false); }
    private static int n(JSONObject d, String k, int def) {
        try { return Integer.parseInt(s(d, k, "" + def)); } catch (Exception e) { return def; }
    }

    private static void network(Context c, YoutubeDLRequest r, JSONObject d) throws Exception {
        if (!s(d, "proxy", "").isEmpty()) r.addOption("--proxy", s(d, "proxy", ""));
        if (!s(d, "userAgent", "").isEmpty()) r.addOption("--user-agent", s(d, "userAgent", ""));
        if (!s(d, "geo", "").isEmpty()) r.addOption("--geo-bypass-country", s(d, "geo", "").toUpperCase(Locale.ROOT));
        if (b(d, "ipv4")) r.addOption("-4");
        if (b(d, "noCert")) r.addOption("--no-check-certificates");
        String cookies = s(d, "cookies", "");
        if (!cookies.isEmpty()) {
            File f = new File(c.getFilesDir(), "cookies.txt");
            try (OutputStream o = new FileOutputStream(f)) { o.write((cookies + "\n").getBytes("UTF-8")); }
            r.addOption("--cookies", f.getAbsolutePath());
        }
    }

    private static void run(Context c, String url, String fmt, File dir, Progress p) throws Exception {
        JSONObject d = Config.dl(c);
        boolean audio = "audio".equals(s(d, "mode", "video"));
        YoutubeDLRequest r = new YoutubeDLRequest(url);
        String tpl = s(d, "template", "");
        if (tpl.isEmpty()) tpl = "%(playlist_index&{} - |)s%(title).100B [%(id)s].%(ext)s";
        r.addOption("-o", dir.getAbsolutePath() + "/" + tpl);
        if (!b(d, "playlist")) r.addOption("--no-playlist");
        else if (!s(d, "playlistItems", "").isEmpty()) r.addOption("--playlist-items", s(d, "playlistItems", ""));
        r.addOption("--no-mtime");
        r.addOption("-N", n(d, "threads", 4));
        r.addOption("--retries", n(d, "retries", 10));
        r.addOption("--fragment-retries", n(d, "retries", 10));
        network(c, r, d);

        if (fmt != null && !fmt.isEmpty()) {
            r.addOption("-f", fmt);
            r.addOption("--merge-output-format", s(d, "container", "mp4"));
        } else if (audio) {
            r.addOption("-f", "ba/b");
            r.addOption("-x");
            if (!"best".equals(s(d, "audioFormat", "m4a"))) r.addOption("--audio-format", s(d, "audioFormat", "m4a"));
            r.addOption("--audio-quality", s(d, "audioQuality", "0"));
        } else {
            String q = s(d, "quality", "best");
            String vc = s(d, "vcodec", "h264");
            String sort = "best".equals(q) ? "res" : "res:" + q;
            if (!"any".equals(vc)) sort += ",vcodec:" + ("av1".equals(vc) ? "av01" : vc);
            if ("h264".equals(vc)) sort += ",acodec:m4a";
            r.addOption("-f", "bv*+ba/b");
            r.addOption("-S", sort);
            r.addOption("--merge-output-format", s(d, "container", "mp4"));
        }
        if (!s(d, "formatOverride", "").isEmpty()) r.addOption("-f", s(d, "formatOverride", ""));
        if (!s(d, "sortOverride", "").isEmpty()) r.addOption("-S", s(d, "sortOverride", ""));

        String subs = s(d, "subs", "none");
        if (!"none".equals(subs) && !audio) {
            r.addOption("--write-subs");
            if (b(d, "autoSubs")) r.addOption("--write-auto-subs");
            r.addOption("--sub-langs", s(d, "subLangs", "en.*"));
            if ("embed".equals(subs)) r.addOption("--embed-subs");
        }
        if (b(d, "embedThumb")) { r.addOption("--embed-thumbnail"); r.addOption("--convert-thumbnails", "jpg"); }
        if (b(d, "embedMeta")) r.addOption("--embed-metadata");
        if (b(d, "embedChapters")) r.addOption("--embed-chapters");
        String sb = s(d, "sponsorblock", "off");
        String cats = s(d, "sbCats", "sponsor,selfpromo,interaction");
        if (cats.isEmpty()) cats = "sponsor,selfpromo,interaction";
        if ("remove".equals(sb)) r.addOption("--sponsorblock-remove", cats);
        else if ("mark".equals(sb)) r.addOption("--sponsorblock-mark", cats);
        if (!s(d, "sections", "").isEmpty()) r.addOption("--download-sections", s(d, "sections", ""));
        if (!s(d, "rate", "").isEmpty()) r.addOption("-r", s(d, "rate", ""));
        if (b(d, "restrict")) r.addOption("--restrict-filenames");
        if (b(d, "liveFromStart")) r.addOption("--live-from-start");
        if (!s(d, "extra", "").isEmpty()) r.addCommands(split(s(d, "extra", ""))); // anything else yt-dlp supports

        currentId = "lr-" + System.currentTimeMillis();
        YoutubeDL.getInstance().execute(r, currentId, (Float pr, Long eta, String line) -> {
            p.update(pr == null ? -1 : Math.round(pr), line);
            return kotlin.Unit.INSTANCE;
        });
    }

    /** Splits a command line into arguments, honouring single and double quotes. */
    static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char q = 0;
        boolean has = false;
        for (char ch : s.toCharArray()) {
            if (q != 0) { if (ch == q) q = 0; else cur.append(ch); }
            else if (ch == '"' || ch == '\'') { q = ch; has = true; }
            else if (Character.isWhitespace(ch)) { if (has || cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); has = false; } }
            else cur.append(ch);
        }
        if (has || cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static void collect(File f, List<File> out) {
        File[] kids = f.listFiles();
        if (kids == null) return;
        for (File k : kids) { if (k.isDirectory()) collect(k, out); else out.add(k); }
    }

    private static Result save(Context c, File dir, String override) throws Exception {
        List<File> files = new ArrayList<>();
        collect(dir, files);
        String folder = Folders.clean(override != null && !override.trim().isEmpty() ? override.trim() : s(Config.dl(c), "folder", "Videos"));
        final boolean picked = override != null && !override.trim().isEmpty();
        if (folder.isEmpty() || (!picked && folder.equals("LinkRouter"))) folder = "Videos";   // old default name
        String audioFolder = Folders.clean(s(Config.dl(c), "audioFolder", "Songs"));
        if (audioFolder.isEmpty()) audioFolder = "Songs";
        ContentResolver cr = c.getContentResolver();
        Result res = new Result();
        Uri fallback = null;
        String fallbackName = null;
        for (File f : files) {
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (TEMP.contains(ext)) continue;
            boolean audio = AUDIO.contains(ext), video = VIDEO.contains(ext);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime == null) mime = audio ? "audio/mp4" : video ? "video/" + ext : "application/octet-stream";
            String treeStr = (audio || video) ? s(Config.dl(c), audio ? "audioTree" : "videoTree", "") : "";
            if (!treeStr.isEmpty()) {
                try {
                    Uri out = createInTree(cr, Uri.parse(treeStr), picked ? folder : "", name, mime);
                    if (out != null) {
                        try (InputStream in = new FileInputStream(f); OutputStream os = cr.openOutputStream(out)) {
                            byte[] buf = new byte[1 << 16];
                            int len;
                            while ((len = in.read(buf)) > 0) os.write(buf, 0, len);
                        }
                        res.uri = out; res.name = name; res.count++;
                        continue;
                    }
                } catch (Exception e) { /* folder gone or permission lost: fall back to Movies/Music below */ }
            }
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, (audio ? "Music/" : video ? "Movies/" : "Download/") + (audio && !picked ? audioFolder : folder));
            Uri base = audio ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    : video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri out = cr.insert(base, v);
            if (out == null) continue;
            try (InputStream in = new FileInputStream(f); OutputStream os = cr.openOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                int len;
                while ((len = in.read(buf)) > 0) os.write(buf, 0, len);
            }
            if (audio || video) { res.uri = out; res.name = name; res.count++; }
            else if (fallback == null) { fallback = out; fallbackName = name; }
        }
        if (res.uri == null && fallback != null) { res.uri = fallback; res.name = fallbackName; res.count = 1; }
        if (res.uri == null) throw new Exception("No file was produced");
        return res;
    }

    /** Creates a file inside the user-picked folder (optionally in a sub-folder), returns its Uri. */
    private static Uri createInTree(ContentResolver cr, Uri tree, String sub, String name, String mime) throws Exception {
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        if (sub != null && !sub.isEmpty()) {
            Uri found = null;
            Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent));
            try (Cursor q = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
                while (q != null && q.moveToNext()) {
                    if (sub.equalsIgnoreCase(q.getString(1)) && DocumentsContract.Document.MIME_TYPE_DIR.equals(q.getString(2))) {
                        found = DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0));
                        break;
                    }
                }
            }
            parent = found != null ? found : DocumentsContract.createDocument(cr, parent, DocumentsContract.Document.MIME_TYPE_DIR, sub);
            if (parent == null) return null;
        }
        return DocumentsContract.createDocument(cr, parent, mime, name);
    }

    private static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        f.delete();
    }
}
