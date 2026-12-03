package com.fadcam.ui.faditor.ai;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.joybot.LibraryTagIndex;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The saved Library-wide tag index (BOT-4 M8): one file in the app's private storage, so tagging each item
 * once is remembered across runs. The pure rules are in {@link LibraryTagIndex}. Written whole, through a
 * temporary file, so a kill mid-save leaves the old index.
 */
public final class LibraryTagStore {
    private static final String TAG = "LibraryTagStore";
    private static final String FILE = "library_tags.json";

    public final Map<String, LibraryTagIndex.Entry> entries = new HashMap<>();
    /** Wait until this time (ms since 1970) before the next batch: the service asked us to slow down. */
    public long cooldownUntilMs;
    /** How many slow-downs in a row; 0 after a batch that went through. */
    public int strikes;

    @NonNull private final File file;

    public LibraryTagStore(@NonNull Context c) {
        this.file = new File(c.getApplicationContext().getFilesDir(), FILE);
    }

    public LibraryTagStore load() {
        entries.clear();
        try {
            if (!file.exists()) return this;
            byte[] raw = new byte[(int) Math.min(file.length(), 8_000_000L)];
            int n;
            try (FileInputStream in = new FileInputStream(file)) { n = in.read(raw); }
            if (n <= 0) return this;
            JSONObject root = new JSONObject(new String(raw, 0, n, StandardCharsets.UTF_8));
            cooldownUntilMs = root.optLong("cooldownUntilMs", 0);
            strikes = root.optInt("strikes", 0);
            JSONObject items = root.optJSONObject("items");
            if (items == null) return this;
            java.util.Iterator<String> keys = items.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject o = items.optJSONObject(k);
                if (o == null) continue;
                java.util.List<String> tags = new java.util.ArrayList<>();
                JSONArray ta = o.optJSONArray("tags");
                if (ta != null) for (int i = 0; i < ta.length(); i++) tags.add(ta.optString(i, ""));
                entries.put(k, new LibraryTagIndex.Entry(k, o.optLong("size", -1), o.optLong("modified", -1),
                        tags, o.optString("description", ""), o.optLong("at", 0)));
            }
        } catch (Exception e) {
            FLog.w(TAG, "load failed, starting a fresh index", e);
            entries.clear();
        }
        return this;
    }

    public void save() {
        try {
            JSONObject items = new JSONObject();
            for (LibraryTagIndex.Entry e : entries.values()) {
                JSONObject o = new JSONObject();
                o.put("size", e.size);
                o.put("modified", e.modified);
                o.put("tags", new JSONArray(e.tags));
                o.put("description", e.description);
                o.put("at", e.taggedAtMs);
                items.put(e.key, o);
            }
            JSONObject root = new JSONObject();
            root.put("cooldownUntilMs", cooldownUntilMs);
            root.put("strikes", strikes);
            root.put("items", items);
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) FLog.w(TAG, "could not replace the index file");
        } catch (Exception e) {
            FLog.w(TAG, "save failed", e);
        }
    }
}
