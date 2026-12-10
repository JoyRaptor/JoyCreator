package com.fadcam.ui.faditor.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * P070: Joybot's chat kept with its project. The conversation lives in a small file inside the project's own folder,
 * so it is there after the app restarts, goes with the project (deleting it removes the chat) and never mixes two
 * projects. Two halves are kept: what the chat shows ({role, text[, roomColour]}, as ChatPane's message log) and what
 * Joybot remembers (user and assistant turns; the system prompt is built fresh each time, so it is never kept).
 * Pure Java plus org.json: no Android here.
 */
public final class ChatKeep {

    /** The file inside the project folder. */
    public static final String FILE = "joybot_chat.json";
    /** As many shown lines as the chat itself keeps. */
    public static final int MAX_SHOWN = 200;
    /** Joybot remembers the last this many turns of a project (older ones were already summarised away in the chat). */
    public static final int MAX_REMEMBERED = 60;

    /** A project's kept chat: never null lists. */
    public static final class Kept {
        public final List<String[]> shown;
        public final List<JSONObject> remembered;

        Kept(List<String[]> shown, List<JSONObject> remembered) {
            this.shown = shown;
            this.remembered = remembered;
        }

        public boolean isEmpty() {
            return shown.isEmpty() && remembered.isEmpty();
        }
    }

    private ChatKeep() {}

    /** The kept chat as text: the newest {@link #MAX_SHOWN} shown lines and {@link #MAX_REMEMBERED} turns, no system turns. */
    public static String write(List<String[]> shown, List<JSONObject> remembered) {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            JSONArray s = new JSONArray();
            List<String[]> lines = shown == null ? new ArrayList<>() : shown;
            for (int i = Math.max(0, lines.size() - MAX_SHOWN); i < lines.size(); i++) {
                String[] l = lines.get(i);
                if (l == null || l.length < 2 || l[0] == null || l[1] == null) continue;
                JSONArray a = new JSONArray();
                for (String part : l) a.put(part == null ? "" : part);
                s.put(a);
            }
            o.put("shown", s);
            List<JSONObject> turns = new ArrayList<>();
            if (remembered != null) {
                for (JSONObject t : remembered) {
                    String role = t == null ? null : t.optString("role", null);
                    if ("user".equals(role) || "assistant".equals(role)) turns.add(t);
                }
            }
            JSONArray r = new JSONArray();
            for (int i = Math.max(0, turns.size() - MAX_REMEMBERED); i < turns.size(); i++) r.put(turns.get(i));
            o.put("remembered", r);
            return o.toString();
        } catch (JSONException e) {
            return "{\"v\":1}";
        }
    }

    /** Reads what {@link #write} wrote; anything unreadable (an old or broken file) gives an empty chat, never an error. */
    public static Kept read(String text) {
        List<String[]> shown = new ArrayList<>();
        List<JSONObject> remembered = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) return new Kept(shown, remembered);
        try {
            JSONObject o = new JSONObject(text);
            JSONArray s = o.optJSONArray("shown");
            for (int i = 0; s != null && i < s.length(); i++) {
                JSONArray a = s.optJSONArray(i);
                if (a == null || a.length() < 2) continue;
                String[] l = new String[Math.min(a.length(), 3)];
                for (int k = 0; k < l.length; k++) l[k] = a.optString(k, "");
                shown.add(l);
            }
            JSONArray r = o.optJSONArray("remembered");
            for (int i = 0; r != null && i < r.length(); i++) {
                JSONObject t = r.optJSONObject(i);
                String role = t == null ? null : t.optString("role", null);
                if (("user".equals(role) || "assistant".equals(role)) && t.has("content")) remembered.add(t);
            }
        } catch (JSONException e) {
            shown.clear();
            remembered.clear();
        }
        return new Kept(shown, remembered);
    }

    /** Saves beside the project (a whole new file, then swapped in, so a crash mid-write never leaves half a chat). */
    public static boolean save(File projectDir, List<String[]> shown, List<JSONObject> remembered) {
        if (projectDir == null || !projectDir.isDirectory()) return false;   // a removed project gets no chat back
        File out = new File(projectDir, FILE), tmp = new File(projectDir, FILE + ".tmp");
        try (OutputStream w = new FileOutputStream(tmp)) {
            w.write(write(shown, remembered).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(out)) return true;
        out.delete();                                                     // some file systems will not rename over a file
        return tmp.renameTo(out);
    }

    /** The project's kept chat; empty when there is none yet. */
    public static Kept load(File projectDir) {
        File f = projectDir == null ? null : new File(projectDir, FILE);
        if (f == null || !f.isFile()) return read(null);
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return read(new String(b.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return read(null);
        }
    }
}
