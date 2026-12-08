package com.linkrouter.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Syncs download history and folder names with the IDM Clone desktop app through Firebase
 * (Email/Password sign-in + Cloud Firestore REST). No Firebase SDK is needed.
 * Data: users/{uid}/history/{id}   users/{uid}/meta/folders   users/{uid}/meta/settings_mobile  (the PC has its own settings_desktop).
 */
final class Sync {
    private Sync() { }

    static final String API_KEY = "AIzaSyBX0R7bIAr8N0PdGCFQfPjjeof-xrYOQJA";
    static final String PROJECT = "idm-clone-1210d";
    private static final String DB = "projects/" + PROJECT + "/databases/(default)/documents";
    private static final String FS = "https://firestore.googleapis.com/v1/" + DB;
    private static final String AUTH = "https://identitytoolkit.googleapis.com/v1/accounts";
    private static final String TOKEN = "https://securetoken.googleapis.com/v1/token";
    private static final String PREFS = "fbsync";

    static final class Err extends Exception {
        final int code;
        Err(String m, int code) { super(m); this.code = code; }
    }

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, 0); }

    static boolean signedIn(Context c) { return !sp(c).getString("refresh", "").isEmpty() && !sp(c).getString("uid", "").isEmpty(); }
    static String email(Context c) { return sp(c).getString("email", ""); }
    static String message(Context c) { return sp(c).getString("msg", signedIn(c) ? "" : "Not signed in"); }
    static String device() { return Build.MODEL == null || Build.MODEL.isEmpty() ? "Phone" : Build.MODEL; }
    private static void say(Context c, String m) { sp(c).edit().putString("msg", m).apply(); }

    private static String sha24(String text) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(text.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.substring(0, 24);
        } catch (Exception e) { return Integer.toHexString(text.hashCode()); }
    }

    /** Old per-link id (records made by older versions). */
    static String id(String url) { return sha24(url.trim()); }

    /** One record per (video, device): the same video saved on the phone AND the PC keeps two records, so neither overwrites the other. */
    static String id(String url, String device) { return sha24(norm(url) + "|" + device); }

    private static final Set<String> DROP = new HashSet<>(Arrays.asList("si", "igsh", "igshid", "feature", "fbclid", "ref", "share",
            "mibextid", "pp", "ab_channel", "gclid", "s"));
    private static final Pattern URL_RE = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*://([^/?]*)([^?]*)\\??(.*)$");

    /** The same video written in different ways gives one key (same rules as norm_url() on the PC). */
    static String norm(String url) {
        String u = url == null ? "" : url.trim();
        int hash = u.indexOf('#');
        if (hash >= 0) u = u.substring(0, hash);
        Matcher m = URL_RE.matcher(u);
        if (!m.matches()) return u.toLowerCase(Locale.ROOT);
        String host = m.group(1).toLowerCase(Locale.ROOT), path = m.group(2), query = m.group(3);
        int at = host.lastIndexOf('@');
        if (at >= 0) host = host.substring(at + 1);
        if (host.startsWith("www.")) host = host.substring(4);
        else if (host.startsWith("m.")) host = host.substring(2);
        while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        List<String> params = new ArrayList<>();
        for (String p : query.split("&")) if (!p.isEmpty()) params.add(p);
        if (host.equals("youtu.be")) return "youtube.com/watch?v=" + path.replaceFirst("^/+", "").split("/", -1)[0];
        if (host.equals("youtube.com")) {
            if (path.equals("/watch")) {
                String v = "";
                for (String p : params) if (p.split("=", 2)[0].toLowerCase(Locale.ROOT).equals("v") && p.contains("=")) { v = p.substring(p.indexOf('=') + 1); break; }
                return "youtube.com/watch?v=" + v;
            }
            if (path.startsWith("/shorts/")) return "youtube.com/watch?v=" + path.substring(8).split("/", -1)[0];
        }
        List<String> keep = new ArrayList<>();
        for (String p : params) {
            String k = p.split("=", 2)[0].toLowerCase(Locale.ROOT);
            if (!DROP.contains(k) && !k.startsWith("utm_")) keep.add(p);
        }
        Collections.sort(keep);
        StringBuilder sb = new StringBuilder(host).append(path);
        for (int i = 0; i < keep.size(); i++) sb.append(i == 0 ? "?" : "&").append(keep.get(i));
        return sb.toString();
    }

    // ---------------------------------------------------------------- what to sync (chosen in Settings > Sync)

    static boolean opt(Context c, String name) {
        return sp(c).getBoolean("o_" + name, !name.equals("private"));   // history, folders, settings: on. private (proxy + cookies in the backup): off
    }

    static void setOpt(Context c, String name, boolean on) {
        sp(c).edit().putBoolean("o_" + name, on).apply();
        syncAsync(c);
    }

    static long lastBackup(Context c) { return sp(c).getLong("sat", 0); }

    // ---------------------------------------------------------------- HTTP

    private static String friendly(String m) {
        if (m == null) return "Unknown error";
        if (m.startsWith("EMAIL_EXISTS")) return "That email already has an account - tap Sign in.";
        if (m.startsWith("EMAIL_NOT_FOUND")) return "No account with that email - tap Create account.";
        if (m.startsWith("INVALID_PASSWORD")) return "Wrong password.";
        if (m.startsWith("INVALID_LOGIN_CREDENTIALS")) return "Wrong email or password (or no account yet - tap Create account).";
        if (m.startsWith("INVALID_EMAIL")) return "That email address is not valid.";
        if (m.startsWith("MISSING_PASSWORD")) return "Type a password.";
        if (m.startsWith("WEAK_PASSWORD")) return "Password must be at least 6 characters.";
        if (m.startsWith("OPERATION_NOT_ALLOWED")) return "Email/Password sign-in is off. Firebase console > Authentication > Sign-in method > enable Email/Password.";
        if (m.startsWith("TOO_MANY_ATTEMPTS")) return "Too many attempts. Wait a few minutes.";
        if (m.startsWith("TOKEN_EXPIRED") || m.startsWith("INVALID_REFRESH_TOKEN")) return "Sign-in expired. Sign in again.";
        if (m.contains("Missing or insufficient permissions")) return "Firestore refused. Publish the rules from firestore.rules in the Firebase console (Firestore > Rules).";
        return m;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        }
    }

    /** GET or POST. body = JSON text, or form text when form is true. Returns JSONObject or JSONArray. */
    private static Object http(String method, String url, String body, boolean form, String token) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(25000);
        h.setRequestMethod(method);
        if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json");
            try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
        }
        int code;
        try { code = h.getResponseCode(); } catch (java.io.IOException e) { throw new Err("No internet connection", 0); }
        String text = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
        if (code >= 400) {
            String m = "HTTP " + code;
            try { m = new JSONObject(text).getJSONObject("error").optString("message", m); } catch (Exception ignored) { }
            throw new Err(friendly(m), code);
        }
        text = text.trim();
        if (text.isEmpty()) return new JSONObject();
        return new JSONTokener(text).nextValue();
    }

    // ---------------------------------------------------------------- Firestore value helpers

    private static JSONObject enc(Object v) throws Exception {
        if (v instanceof Boolean) return new JSONObject().put("booleanValue", v);
        if (v instanceof Number) return new JSONObject().put("integerValue", String.valueOf(((Number) v).longValue()));
        if (v instanceof JSONArray) {
            JSONArray vals = new JSONArray();
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) vals.put(enc(a.get(i)));
            return new JSONObject().put("arrayValue", new JSONObject().put("values", vals));
        }
        return new JSONObject().put("stringValue", v == null ? "" : String.valueOf(v));
    }

    private static Object dec(JSONObject f) throws Exception {
        if (f.has("stringValue")) return f.getString("stringValue");
        if (f.has("integerValue")) return Long.parseLong(f.getString("integerValue"));
        if (f.has("booleanValue")) return f.getBoolean("booleanValue");
        if (f.has("arrayValue")) {
            JSONArray out = new JSONArray();
            JSONArray vals = f.getJSONObject("arrayValue").optJSONArray("values");
            if (vals != null) for (int i = 0; i < vals.length(); i++) out.put(dec(vals.getJSONObject(i)));
            return out;
        }
        return "";
    }

    private static JSONObject plain(JSONObject doc) throws Exception {
        JSONObject out = new JSONObject();
        JSONObject f = doc.optJSONObject("fields");
        if (f == null) return out;
        java.util.Iterator<String> it = f.keys();
        while (it.hasNext()) { String k = it.next(); out.put(k, dec(f.getJSONObject(k))); }
        return out;
    }

    // ---------------------------------------------------------------- account

    static void signIn(Context c, String email, String password, boolean create) throws Exception {
        JSONObject body = new JSONObject().put("email", email).put("password", password).put("returnSecureToken", true);
        JSONObject r = (JSONObject) http("POST", AUTH + ":" + (create ? "signUp" : "signInWithPassword") + "?key=" + API_KEY, body.toString(), false, null);
        sp(c).edit().putString("email", email).putString("uid", r.getString("localId")).putString("id", r.getString("idToken"))
                .putString("refresh", r.getString("refreshToken"))
                .putLong("exp", System.currentTimeMillis() + Long.parseLong(r.optString("expiresIn", "3600")) * 1000)
                .putLong("since", 0).putString("msg", "Signed in")
                .remove("fbase_video").remove("fbase_audio").remove("shash").apply();
        Downloader.markAllUnsynced(c);        // the first sync (started by the caller) also sends what is already here
    }

    static void signOut(Context c) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor keep = null;
        boolean h = opt(c, "history"), f = opt(c, "folders"), s = opt(c, "settings"), pr = opt(c, "private");
        p.edit().clear().apply();              // also forgets the last agreed folder lists: the next account merges afresh
        p.edit().putBoolean("o_history", h).putBoolean("o_folders", f).putBoolean("o_settings", s).putBoolean("o_private", pr).apply();
    }

    private static String token(Context c) throws Exception {
        SharedPreferences p = sp(c);
        String refresh = p.getString("refresh", "");
        if (refresh.isEmpty()) throw new Err("Not signed in", 0);
        if (!p.getString("id", "").isEmpty() && p.getLong("exp", 0) > System.currentTimeMillis() + 90000) return p.getString("id", "");
        String form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8");
        JSONObject r = (JSONObject) http("POST", TOKEN + "?key=" + API_KEY, form, true, null);
        p.edit().putString("id", r.getString("id_token")).putString("refresh", r.getString("refresh_token"))
                .putLong("exp", System.currentTimeMillis() + Long.parseLong(r.optString("expires_in", "3600")) * 1000).apply();
        return r.getString("id_token");
    }

    // ---------------------------------------------------------------- sync

    private static boolean running;

    /** Uploads waiting entries, pulls everything new, merges folder names. Safe to call often. */
    static void syncNow(Context c) throws Exception {
        if (!signedIn(c)) return;
        synchronized (Sync.class) {
            if (running) return;
            running = true;
        }
        try {
            String tok = token(c);
            String uid = sp(c).getString("uid", "");
            if (opt(c, "history")) { flush(c, tok, uid); pull(c, tok, uid); }
            if (opt(c, "folders")) folders(c, tok, uid);
            if (opt(c, "settings")) backupSettings(c, tok, uid, false);
            say(c, "Synced " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date()));
        } catch (Err e) {
            say(c, "Sync problem: " + e.getMessage());
            throw e;
        } finally {
            synchronized (Sync.class) { running = false; }
        }
    }

    /** Fire and forget, for use right after a download finishes or fails. */
    static void syncAsync(final Context c) {
        if (!signedIn(c)) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> { try { syncNow(app); } catch (Throwable ignored) { } }).start();
    }

    private static void commit(String tok, JSONArray writes) throws Exception {
        http("POST", FS + ":commit", new JSONObject().put("writes", writes).toString(), false, tok);
    }

    private static void flush(Context c, String tok, String uid) throws Exception {
        List<JSONObject> list = Downloader.unsynced(c);
        for (int i = 0; i < list.size(); i += 100) {
            JSONArray writes = new JSONArray();
            List<String> ids = new ArrayList<>();
            for (JSONObject e : list.subList(i, Math.min(list.size(), i + 100))) {
                JSONObject fields = new JSONObject();
                String[] keys = {"url", "title", "status", "error", "device", "kind", "folder"};
                for (String k : keys) fields.put(k, enc(e.optString(k, "")));
                fields.put("time", enc(e.optLong("time", 0)));
                fields.put("updated", enc(e.optLong("updated", 0)));
                writes.put(new JSONObject().put("update", new JSONObject()
                        .put("name", DB + "/users/" + uid + "/history/" + e.getString("id")).put("fields", fields)));
                ids.add(e.getString("id") + "@" + e.optLong("updated", 0));
            }
            commit(tok, writes);
            Downloader.markSynced(c, ids);
        }
    }

    private static void pull(Context c, String tok, String uid) throws Exception {
        SharedPreferences p = sp(c);
        long since = Math.max(0, p.getLong("since", 0) - 120000);   // overlap, so clock differences never lose one
        long newest = p.getLong("since", 0);
        List<JSONObject> got = new ArrayList<>();
        while (true) {
            JSONObject q = new JSONObject().put("structuredQuery", new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", "history")))
                    .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                            .put("field", new JSONObject().put("fieldPath", "updated")).put("op", "GREATER_THAN")
                            .put("value", new JSONObject().put("integerValue", String.valueOf(since)))))
                    .put("orderBy", new JSONArray().put(new JSONObject().put("field", new JSONObject().put("fieldPath", "updated")).put("direction", "ASCENDING")))
                    .put("limit", 300));
            JSONArray rows = (JSONArray) http("POST", FS + "/users/" + uid + ":runQuery", q.toString(), false, tok);
            int n = 0;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject doc = rows.getJSONObject(i).optJSONObject("document");
                if (doc == null) continue;
                n++;
                JSONObject e = plain(doc);
                String name = doc.getString("name");
                e.put("id", name.substring(name.lastIndexOf('/') + 1));
                got.add(e);
                since = Math.max(since, e.optLong("updated", 0));
                newest = Math.max(newest, since);
            }
            if (n < 300) break;
        }
        Downloader.mergeRemote(c, got);
        p.edit().putLong("since", newest).apply();
    }

    // ---- folder names (video + music) shared with the desktop app: one ordered list per kind, 3-way merged (see Folders.merge)

    private static void folders(Context c, String tok, String uid) throws Exception {
        JSONObject cur = null;
        try { cur = plain((JSONObject) http("GET", FS + "/users/" + uid + "/meta/folders", null, false, tok)); }
        catch (Err e) { if (e.code != 404) throw e; }
        SharedPreferences p = sp(c);
        boolean push = false;
        JSONObject fields = new JSONObject();
        SharedPreferences.Editor ed = p.edit();
        for (int k = 0; k < 2; k++) {
            boolean audio = k == 1;
            String key = audio ? "audio" : "video";
            List<String> base = Folders.parse(p.getString("fbase_" + key, null));          // null = never synced
            JSONArray ca = cur == null ? null : cur.optJSONArray(key);
            List<String> cloud = ca == null ? null : Folders.fromArray(ca);
            List<String> local = Folders.get(c, audio);
            List<String> merged = Folders.merge(base, local, cloud);
            if ((cloud == null && !merged.isEmpty()) || (cloud != null && !merged.equals(cloud))) push = true;
            fields.put(key, enc(new JSONArray(merged)));
            if (!merged.equals(local)) Folders.set(c, audio, merged);
            ed.putString("fbase_" + key, new JSONArray(merged).toString());
        }
        if (push) {
            fields.put("updated", enc(System.currentTimeMillis())).put("by", enc(device()));
            commit(tok, new JSONArray().put(new JSONObject().put("update", new JSONObject()
                    .put("name", DB + "/users/" + uid + "/meta/folders").put("fields", fields))));
        }
        ed.apply();
    }

    // ---- this phone's settings backup (users/{uid}/meta/settings_mobile). The PC keeps a separate one; nothing is restored by itself.

    private static final String[] NOT_BACKED_UP = {"categories", "audioCategories", "videoTree", "videoTreeName", "audioTree", "audioTreeName"};

    private static String canon(Object v) throws Exception {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            List<String> keys = new ArrayList<>();
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys);
            StringBuilder sb = new StringBuilder("{");
            for (String k : keys) sb.append(sb.length() > 1 ? "," : "").append(JSONObject.quote(k)).append(':').append(canon(o.get(k)));
            return sb.append('}').toString();
        }
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < a.length(); i++) sb.append(i > 0 ? "," : "").append(canon(a.get(i)));
            return sb.append(']').toString();
        }
        return v instanceof String ? JSONObject.quote((String) v) : String.valueOf(v);
    }

    /** What is backed up: the download options, the open-with apps and the colour choice. Folder lists have their own sync, folder
     *  locations are specific to this phone, and proxy / cookies only go in if "private" is on. */
    static JSONObject settingsSnapshot(Context c) throws Exception {
        JSONObject dl = new JSONObject(Config.dl(c).toString());
        for (String k : NOT_BACKED_UP) dl.remove(k);
        if (!opt(c, "private")) { dl.remove("proxy"); dl.remove("cookies"); }
        JSONArray apps = Config.load(c).optJSONArray("apps");
        return new JSONObject().put("dl", dl).put("apps", apps == null ? new JSONArray() : apps)
                .put("theme", c.getSharedPreferences("ui", 0).getString("theme", "light"));
    }

    private static void backupSettings(Context c, String tok, String uid, boolean force) throws Exception {
        String text = canon(settingsSnapshot(c));
        String digest = sha24(text);
        if (!force && digest.equals(sp(c).getString("shash", ""))) return;
        long now = System.currentTimeMillis();
        JSONObject fields = new JSONObject().put("data", enc(text)).put("updated", enc(now)).put("by", enc(device()));
        commit(tok, new JSONArray().put(new JSONObject().put("update", new JSONObject()
                .put("name", DB + "/users/" + uid + "/meta/settings_mobile").put("fields", fields))));
        sp(c).edit().putString("shash", digest).putLong("sat", now).apply();
    }

    /** Uploads the settings right now (button). */
    static void backupNow(Context c) throws Exception {
        String tok = token(c);
        backupSettings(c, tok, sp(c).getString("uid", ""), true);
    }

    /** The cloud backup of this phone's settings: {data, updated, by}, or null if there is none. */
    static JSONObject fetchSettings(Context c) throws Exception {
        String tok = token(c);
        JSONObject doc;
        try { doc = plain((JSONObject) http("GET", FS + "/users/" + sp(c).getString("uid", "") + "/meta/settings_mobile", null, false, tok)); }
        catch (Err e) { if (e.code == 404) return null; throw e; }
        if (doc.optString("data").isEmpty()) return null;
        return new JSONObject().put("data", new JSONObject(doc.getString("data"))).put("updated", doc.optLong("updated", 0)).put("by", doc.optString("by"));
    }

    /** Puts a backup back (the screens then redraw). */
    static void restoreSettings(Context c, JSONObject data) throws Exception {
        JSONObject dl = data.optJSONObject("dl");
        if (dl != null) {
            java.util.Iterator<String> it = dl.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!Arrays.asList(NOT_BACKED_UP).contains(k)) Config.setDl(c, k, dl.get(k));
            }
        }
        if (data.optJSONArray("apps") != null) Config.setTop(c, "apps", data.getJSONArray("apps"));
        if (data.has("theme")) c.getSharedPreferences("ui", 0).edit().putString("theme", data.optString("theme", "light")).apply();
        sp(c).edit().remove("shash").apply();
    }
}
