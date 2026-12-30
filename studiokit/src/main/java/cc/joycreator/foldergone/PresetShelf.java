package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.PresetFiles;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The person's saved presets ({@link PresetFiles}). They have no id: a renamed one is known by its settings. */
public final class PresetShelf implements Shelf {

    public static final String KIND = "preset";

    /** Where the app keeps the presets of one kind, as text. */
    public interface Store {
        String read(PresetFiles.Kind kind);

        void write(PresetFiles.Kind kind, String blob);

        /** The names an app from before there were notes wrote down as being in the folder too. */
        default java.util.Set<String> mirroredOnce(PresetFiles.Kind kind) {
            return java.util.Collections.emptySet();
        }
    }

    private final Store store;
    /** What the files said when this look began, by their place: each is read once a look. */
    private final Map<String, String> said = new HashMap<>();

    public PresetShelf(Store store) {
        this.store = store;
    }

    public static String key(PresetFiles.Kind kind, String name) {
        return kind.id + "/" + name;
    }

    private static PresetFiles.Kind kindOf(Thing t) {
        String id = t.key.substring(0, t.key.indexOf('/'));
        for (PresetFiles.Kind k : PresetFiles.Kind.values()) if (k.id.equals(id)) return k;
        throw new IllegalArgumentException();
    }

    private static String nameOf(Thing t) {
        return t.key.substring(t.key.indexOf('/') + 1);
    }

    private JsonObject settings(Thing t) {
        JsonObject all = PresetFiles.parse(store.read(kindOf(t)));
        String name = nameOf(t);
        return all.has(name) && all.get(name).isJsonObject() ? all.getAsJsonObject(name) : null;
    }

    @Override public String kind() {
        return KIND;
    }

    @Override public List<Thing> things(JoyFolder jf) throws IOException {
        List<Thing> out = new ArrayList<>();
        said.clear();
        for (PresetFiles.Kind k : PresetFiles.Kind.values()) {
            Map<String, PresetFiles.Held> held = PresetFiles.held(jf, k);
            for (PresetFiles.Held h : held.values()) said.put(h.rel, k.id + h.settings);
            for (String name : PresetFiles.parse(store.read(k)).keySet()) {
                PresetFiles.Held h = held.get(name);
                out.add(new Thing(key(k, name), null, h == null ? null : h.rel));
            }
        }
        return out;
    }

    @Override public boolean holds(String path) {
        return PresetFiles.kindOf(path) != null;
    }

    @Override public String idIn(JoyFolder jf, String path) {
        return saysIn(jf, path);
    }

    @Override public String saysIn(JoyFolder jf, String path) {
        PresetFiles.Kind k = PresetFiles.kindOf(path);
        JsonObject s = k == null ? null : PresetFiles.settingsIn(jf, k, path);
        return s == null ? null : k.id + s;
    }

    /** A renamed one holds its name too. */
    @Override public boolean sameSize() {
        return false;
    }

    @Override public Step inStep(JoyFolder jf, Thing t, FolderIndex.Item item) {
        String says = says(t), file = said.get(item.path);
        return says != null && says.equals(file) ? new Step(says, file) : null;
    }

    @Override public String says(Thing t) {
        JsonObject s = settings(t);
        return s == null ? null : kindOf(t).id + s;
    }

    /** Its settings were not written down then, only its name: the size of its file has to speak for them. */
    @Override public Before before(JoyFolder jf, Thing t) {
        PresetFiles.Kind k = kindOf(t);
        JsonObject s = settings(t);
        if (s == null || !store.mirroredOnce(k).contains(nameOf(t))) return null;
        String says = says(t);
        return new Before(t, PresetFiles.usualPlace(k, nameOf(t)), says, says, PresetFiles.body(k, nameOf(t), s).length, -1,
                java.util.Collections.emptySet());
    }

    @Override public boolean busy(Thing t) {
        return false;
    }

    @Override public String moved(JoyFolder jf, Thing t, String path) throws IOException {
        PresetFiles.Kind k = kindOf(t);
        String name = PresetFiles.nameIn(jf, k, path);
        if (name == null) throw new IOException("a preset's file can't be read");
        JsonObject all = PresetFiles.parse(store.read(k));
        com.google.gson.JsonElement s = all.remove(nameOf(t));
        if (!all.has(name)) all.add(name, s);
        store.write(k, all.toString());
        return key(k, name);
    }

    @Override public String trash(JoyFolder jf, Thing t, String from, long now) throws IOException {
        JsonObject s = settings(t);
        if (s == null) throw new IOException("a preset is not in the app any more");
        return jf.trashCopyFrom(from, new java.io.ByteArrayInputStream(PresetFiles.body(kindOf(t), nameOf(t), s)), null, now);
    }

    @Override public void takeOut(JoyFolder jf, Thing t, String says, String trashName) throws IOException {
        if (!says.equals(says(t))) throw new IOException("a preset has changed");
        PresetFiles.Kind k = kindOf(t);
        JsonObject all = PresetFiles.parse(store.read(k));
        if (all.remove(nameOf(t)) != null) store.write(k, all.toString());
    }

    @Override public void putBack(JoyFolder jf, Thing t) throws IOException {
        JsonObject s = settings(t);
        if (s != null) PresetFiles.save(jf, kindOf(t), nameOf(t), s);
    }
}
