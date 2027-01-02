package cc.joycreator.portal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Which computer the lobby's Portal panel shows: the one used last from this phone (its room, its screen or its typing was
 * opened), by name and small wallpaper. With none used yet, the first one of his whose wallpaper comes. No Android here.
 */
final class PortalLobby {

    /** Where the lobby keeps what it shows. Called on one thread, never the main one. */
    interface Out {
        /** @param jpeg base64; empty when that computer shows none */
        void seen(String name, String jpeg);

        void forget();
    }

    private final File file;
    private final Out out;
    private String id, name;

    /** @param file remembers which one, between two starts */
    PortalLobby(File file, Out out) {
        this.file = file;
        this.out = out;
        String[] was = read(file);
        id = was[0];
        name = was[1];
    }

    /** Cheap, for every event there is: only two of them matter here. */
    static boolean matters(String event) {
        return says(event, "\"name\":\"wallpaper\"") || says(event, "\"name\":\"devices\"");
    }

    private static boolean says(String event, String what) {
        return event.startsWith(what, 1) || event.startsWith(what, event.length() - what.length() - 1);
    }

    /**
     * He uses this computer now.
     * @param answer what the engine said to "wallpaper" for it, or null when it was not asked
     */
    void used(String id, String name, String answer) {
        if (id == null || id.isEmpty() || name == null || name.trim().isEmpty()) return;
        String jpeg = null;
        try {
            JSONObject data = answer == null ? null : new JSONObject(answer).optJSONObject("data");
            if (data != null && !data.isNull("jpeg")) jpeg = data.getString("jpeg");
        } catch (JSONException e) {
            // no picture then: it comes as an event
        }
        boolean other = !id.equals(this.id);
        if (!other && name.equals(this.name) && jpeg == null) return;
        keep(id, name);
        // Another one's picture never stays beside this one's name.
        if (other || jpeg != null) out.seen(name, jpeg == null ? "" : jpeg);
    }

    void heard(String event) {
        try {
            JSONObject in = new JSONObject(event);
            if ("devices".equals(in.optString("name"))) devices(in.optJSONArray("data"));
            else if ("wallpaper".equals(in.optString("name"))) wallpaper(in.optJSONObject("data"));
        } catch (JSONException e) {
            // not ours to report
        }
    }

    private JSONArray list = new JSONArray();

    private void devices(JSONArray now) {
        if (now == null) return;
        list = now;
        if (id.isEmpty()) return;
        JSONObject it = find(id);
        if (it == null) {
            keep("", "");
            out.forget();
        }
    }

    private void wallpaper(JSONObject d) {
        if (d == null) return;
        String from = d.optString("to"), jpeg = d.optString("jpeg");
        JSONObject it = find(from);
        if (id.isEmpty() && it != null && "computer".equals(it.optString("kind")) && !jpeg.isEmpty()) {
            keep(from, it.optString("name"));
        }
        if (from.isEmpty() || !from.equals(id)) return;
        if (it != null && !it.optString("name").isEmpty()) keep(id, it.optString("name"));
        out.seen(name, jpeg);
    }

    private JSONObject find(String id) {
        for (int i = 0; i < list.length(); i++) {
            JSONObject d = list.optJSONObject(i);
            if (d != null && id.equals(d.optString("id"))) return d;
        }
        return null;
    }

    private void keep(String id, String name) {
        if (id.equals(this.id) && name.equals(this.name)) return;
        this.id = id;
        this.name = name;
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
        try (FileOutputStream to = new FileOutputStream(file)) {
            to.write((id + "\n" + name).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // it is known until the app ends, and is found again with the next use
        }
    }

    /** The id of the computer used last; empty when there is none. Reads one small file. */
    static String last(File file) { return read(file)[0]; }

    private static String[] read(File file) {
        byte[] b = new byte[1024];
        try (FileInputStream in = new FileInputStream(file)) {
            int n = in.read(b);
            String[] two = new String(b, 0, Math.max(0, n), StandardCharsets.UTF_8).split("\n", 2);
            if (two.length == 2) return two;
        } catch (IOException e) {
            // none yet
        }
        return new String[]{"", ""};
    }
}
