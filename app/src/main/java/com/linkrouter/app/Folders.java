package com.linkrouter.app;

import android.content.Context;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;

/**
 * The folder NAMES videos / music are saved into. The same ordered list is kept on the phone and on the PC (Sync.java and
 * fbsync.py run the same 3-way merge), so adding, renaming, deleting or re-ordering a folder on one device shows up on the other.
 * Stored in the download settings as one name per line: "categories" (video) and "audioCategories" (music).
 */
final class Folders {
    private Folders() { }

    private static String key(boolean audio) { return audio ? "audioCategories" : "categories"; }

    /** Same rule as clean_folder_name() on the PC, so a name means the same thing on both. */
    static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("[<>:\"/\\\\|?*\\x00-\\x1f]", "").trim();
        while (s.startsWith(".")) s = s.substring(1);
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        s = s.trim();
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s;
    }

    static List<String> get(Context c, boolean audio) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String text = Config.dl(c).optString(key(audio), "");
        for (String line : text.split("\\n")) {
            String n = clean(line);
            if (!n.isEmpty() && seen.add(n.toLowerCase(Locale.ROOT))) out.add(n);
        }
        return out;
    }

    static void set(Context c, boolean audio, List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) sb.append(sb.length() > 0 ? "\n" : "").append(n);
        Config.setDl(c, key(audio), sb.toString());
    }

    private static int indexOf(List<String> l, String name) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).equalsIgnoreCase(name)) return i;
        return -1;
    }

    /** Adds a folder (at the end), selects it and tells the PC. Returns the clean name, or null if the name was empty. */
    static String add(Context c, boolean audio, String raw) {
        String n = clean(raw);
        if (n.isEmpty()) return null;
        List<String> l = get(c, audio);
        int i = indexOf(l, n);
        if (i >= 0) n = l.get(i);
        else { l.add(n); set(c, audio, l); }
        select(c, audio, n);
        Sync.syncAsync(c);
        return n;
    }

    /** Makes sure a folder name is in the list (without selecting it). Returns the name as stored. */
    static String ensure(Context c, boolean audio, String raw) {
        String n = clean(raw);
        if (n.isEmpty()) return null;
        List<String> l = get(c, audio);
        int i = indexOf(l, n);
        if (i >= 0) return l.get(i);
        l.add(n);
        set(c, audio, l);
        Sync.syncAsync(c);
        return n;
    }

    static void remove(Context c, boolean audio, String name) {
        List<String> l = get(c, audio);
        int i = indexOf(l, name);
        if (i < 0) return;
        l.remove(i);
        set(c, audio, l);
        Sync.syncAsync(c);
    }

    /** Renames (a rename is a removal plus an addition for the other device). Returns false if the new name is empty or taken. */
    static boolean rename(Context c, boolean audio, String oldName, String raw) {
        String n = clean(raw);
        if (n.isEmpty()) return false;
        List<String> l = get(c, audio);
        int i = indexOf(l, oldName), j = indexOf(l, n);
        if (i < 0 || (j >= 0 && j != i)) return false;
        l.set(i, n);
        set(c, audio, l);
        if (oldName.equalsIgnoreCase(selected(c, audio))) select(c, audio, n);
        Sync.syncAsync(c);
        return true;
    }

    static void move(Context c, boolean audio, String name, int delta) {
        List<String> l = get(c, audio);
        int i = indexOf(l, name), j = i + delta;
        if (i < 0 || j < 0 || j >= l.size()) return;
        String x = l.remove(i);
        l.add(j, x);
        set(c, audio, l);
        Sync.syncAsync(c);
    }

    /** The folder picked on the main screen (remembered per mode). Empty = none (the default folder is used). */
    static String selected(Context c, boolean audio) {
        String s = c.getSharedPreferences("ui", 0).getString(audio ? "sel_audio" : "sel_video", "");
        List<String> l = get(c, audio);
        int i = indexOf(l, s);
        if (i >= 0) return l.get(i);
        return l.isEmpty() ? "" : l.get(0);
    }

    static void select(Context c, boolean audio, String name) {
        c.getSharedPreferences("ui", 0).edit().putString(audio ? "sel_audio" : "sel_video", name).apply();
    }

    // ---------------------------------------------------------------- 3-way merge (same as merge_names() in fbsync.py)

    static List<String> fromArray(JSONArray a) {
        List<String> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /** null when the text is missing or broken. */
    static List<String> parse(String json) {
        if (json == null) return null;
        try { return fromArray(new JSONArray(json)); } catch (Exception e) { return null; }
    }

    private static Set<String> lower(List<String> l) {
        Set<String> s = new HashSet<>();
        for (String x : l) s.add(x.toLowerCase(Locale.ROOT));
        return s;
    }

    private static boolean sameIgnoreCase(List<String> a, List<String> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).equalsIgnoreCase(b.get(i))) return false;
        return true;
    }

    /**
     * base = the list both sides had after the last sync (null = never synced), local = this device, cloud = the cloud
     * (null = no list there yet). Only one side changed: that side wins. Both changed: a removal on either side wins and
     * additions from both are kept.
     */
    static List<String> merge(List<String> base, List<String> local, List<String> cloud) {
        if (cloud == null) cloud = base != null ? new ArrayList<>(base) : new ArrayList<String>();
        List<String> out;
        if (base == null) {
            out = new ArrayList<>(cloud);
            Set<String> have = lower(cloud);
            for (String x : local) if (have.add(x.toLowerCase(Locale.ROOT))) out.add(x);
            return out;
        }
        if (sameIgnoreCase(local, base)) return new ArrayList<>(cloud);
        if (sameIgnoreCase(cloud, base)) return new ArrayList<>(local);
        Set<String> bs = lower(base), ls = lower(local);
        out = new ArrayList<>();
        for (String x : cloud) {
            String k = x.toLowerCase(Locale.ROOT);
            if (!(bs.contains(k) && !ls.contains(k))) out.add(x);      // dropped here only if it was removed locally
        }
        Set<String> have = lower(out);
        for (String x : local) {
            String k = x.toLowerCase(Locale.ROOT);
            if (!bs.contains(k) && have.add(k)) out.add(x);
        }
        return out;
    }
}
