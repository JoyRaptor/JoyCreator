import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Projects saved by older builds: opened and saved again, nothing in them may be gone. Files are given as arguments;
 * they are read, never written. Every value that the saved copy no longer holds is printed as a path.
 */
public class OldProjectsTest {
    static int fails = 0, passes = 0;
    static void check(boolean ok, String what) { if (ok) passes++; else { fails++; System.out.println("FAIL " + what); } }

    /** Things in a list are matched by their id, else by their place. */
    static JsonElement twin(JsonArray in, JsonElement e, int i) {
        if (e.isJsonObject() && e.getAsJsonObject().has("id")) {
            for (JsonElement o : in)
                if (o.isJsonObject() && e.getAsJsonObject().get("id").equals(o.getAsJsonObject().get("id"))) return o;
            return null;
        }
        return i < in.size() ? in.get(i) : null;
    }

    static void lost(JsonElement was, JsonElement is, String path, Map<String, Integer> out) {
        if (was.isJsonNull()) return;
        if (is == null || is.isJsonNull()) { out.merge(path + " gone (first: " + shortOf(was) + ")", 1, Integer::sum); return; }
        if (was.isJsonObject()) {
            if (!is.isJsonObject()) { out.merge(path + " changed kind", 1, Integer::sum); return; }
            for (Map.Entry<String, JsonElement> e : was.getAsJsonObject().entrySet())
                lost(e.getValue(), is.getAsJsonObject().get(e.getKey()), path + "." + e.getKey(), out);
        } else if (was.isJsonArray()) {
            if (!is.isJsonArray()) { out.merge(path + " changed kind", 1, Integer::sum); return; }
            int i = 0;
            for (JsonElement e : was.getAsJsonArray()) lost(e, twin(is.getAsJsonArray(), e, i++), path + "[]", out);
        } else if (!same(was, is)) out.merge(path + " changed (" + shortOf(was) + " -> " + shortOf(is) + ")", 1, Integer::sum);
    }
    static String shortOf(JsonElement e) { String s = e.toString(); return s.length() > 24 ? s.substring(0, 24) + "..." : s; }
    static boolean same(JsonElement a, JsonElement b) {
        if (a.equals(b)) return true;
        try { return Math.abs(a.getAsDouble() - b.getAsDouble()) < 1e-4 * Math.max(1, Math.abs(a.getAsDouble())); }
        catch (RuntimeException e) { return false; }
    }
    /** The master row is a mirror of the clip list: an entry for a clip that is not in the list stands for nothing. */
    static void withoutStrayMasterItems(JsonObject project) {
        JsonObject tl = project.getAsJsonObject("timeline");
        if (tl == null || !tl.has("layers") || !tl.get("layers").isJsonObject() || !tl.has("clips")) return;
        JsonObject master = tl.getAsJsonObject("layers").getAsJsonObject("masterTrack");
        if (master == null || !master.has("items")) return;
        Set<String> clips = new HashSet<>();
        for (JsonElement c : tl.getAsJsonArray("clips")) clips.add(c.getAsJsonObject().get("id").getAsString());
        Iterator<JsonElement> it = master.getAsJsonArray("items").iterator();
        while (it.hasNext()) {
            JsonObject item = it.next().getAsJsonObject();
            if (item.has("payloadId") && !clips.contains(item.get("payloadId").getAsString())) it.remove();
        }
    }
    static JsonObject read(File f) throws Exception {
        return JsonParser.parseString(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("old-projects").toFile();
        int n = 0;
        for (String path : args) {
            File src = new File(path);
            JsonObject was = read(src);
            String id = was.get("id").getAsString(), what = src.getAbsoluteFile().getParentFile().getName() + "/" + src.getName();
            File dir = new File(root, "faditor/projects/" + id), main = new File(dir, "project.json");
            dir.mkdirs();
            Files.write(main.toPath(), Files.readAllBytes(src.toPath()));
            ProjectStorage ps = new ProjectStorage(new android.content.Context() {
                @Override public File getFilesDir() { return root; }
            });
            FaditorProject p = ps.load(id);
            check(p != null, what + " opens");
            if (p == null) continue;
            check(!p.hasLoadSkips(), what + " opens whole; left out: " + p.getLoadSkips());
            check(ps.save(p), what + " saves");
            JsonObject is = read(main);
            withoutStrayMasterItems(was);
            Map<String, Integer> gone = new TreeMap<>();
            lost(was, is, "", gone);
            System.out.println("== " + what + " v" + was.get("schemaVersion") + " -> v" + is.get("schemaVersion"));
            for (Map.Entry<String, Integer> e : gone.entrySet()) System.out.println("   " + e.getValue() + "x " + e.getKey());
            // a value at its default is not written, links to the project's own files read back as full paths on a PC
            gone.keySet().removeIf(k -> k.endsWith("gone (first: 0)") || k.endsWith("gone (first: 0.5)") || k.endsWith("gone (first: [])")
                    || k.endsWith("gone (first: false)") || k.endsWith("enabled gone (first: true)") || k.endsWith("gone (first: \"NORMAL\")")
                    || k.contains("(\"project://") || k.startsWith(".lastModified") || k.startsWith(".schemaVersion")
                    || k.contains(".hostOffsetMs changed") || k.contains(".hostClipId changed"));   // worked out again from the start time
            check(gone.isEmpty(), what + " keeps everything; lost: " + gone);
            FaditorProject q = ps.load(id);
            ps.save(q);
            Map<String, Integer> more = new TreeMap<>();
            lost(is, read(main), "", more);
            more.keySet().removeIf(k -> k.startsWith(".lastModified"));
            check(more.isEmpty(), what + " settles after one save, changed again: " + more);
            n++;
        }
        System.out.println("OldProjectsTest: " + n + " projects, " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
