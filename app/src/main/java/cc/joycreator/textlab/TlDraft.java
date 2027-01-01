package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import com.fadcam.joyfolder.SpaceErrors;
import com.fadcam.joyfolder.WholeFile;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The room's unsaved work, kept in the app's own files while the room is out of sight (KNOWN-LAB-01): Android may
 * end the app behind another one, and the look, its words and its undo steps lived only in memory. Written when the
 * room goes out of sight with changes (and after a change Joybot makes behind the chat); gone after a save, a
 * "Don't save" or a clean leave, but only by the room that wrote it ({@link #drop}). A Studio title's look has a file
 * of its own ({@link TlTitleDraft}). Pure Java: the JVM harness tests it.
 */
final class TlDraft {

    static final int VERSION = 1;

    /** The look and words on screen; the look and words as last opened or saved (a change back is not a change). */
    @NonNull final String look, words, savedLook, savedWords;
    /** The shelf key of the look being edited ("folder:Supplies/Looks/Dust.text.json", a built-in's id), or null. */
    @Nullable final String key;
    /** The look's name, for the question that offers it back. */
    @NonNull final String name;
    /** {@link TlUndo#save}. */
    @Nullable final JSONObject undo;
    /** The text this was read from, so the room that takes it back owns the file ({@link #drop}). */
    @Nullable String source;
    /** "Use on the title" was pressed: the changes are Studio's to save ({@link TlTitleDraft#found}). */
    boolean used;

    TlDraft(@NonNull String look, @NonNull String words, @NonNull String savedLook, @NonNull String savedWords,
            @Nullable String key, @NonNull String name, @Nullable JSONObject undo) {
        this.look = look;
        this.words = words;
        this.savedLook = savedLook;
        this.savedWords = savedWords;
        this.key = key;
        this.name = name;
        this.undo = undo;
    }

    @NonNull
    String toJson() throws org.json.JSONException {
        JSONObject o = new JSONObject();
        o.put("version", VERSION);
        o.put("look", look);
        o.put("words", words);
        o.put("savedLook", savedLook);
        o.put("savedWords", savedWords);
        if (key != null) o.put("key", key);
        o.put("name", name);
        if (used) o.put("used", true);
        if (undo != null) o.put("undo", undo);
        return o.toString();
    }

    /** A draft read back, or null when there is none, it is from a later version, or it does not read. */
    @Nullable
    static TlDraft parse(@Nullable String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("version", 0) != VERSION || !o.has("look")) return null;
            new JSONObject(o.getString("look"));   // the look itself must read
            TlDraft d = new TlDraft(o.getString("look"), o.optString("words"), o.optString("savedLook"),
                    o.optString("savedWords"), o.has("key") ? o.optString("key") : null, o.optString("name"),
                    o.optJSONObject("undo"));
            d.source = json;
            d.used = o.optBoolean("used");
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    // ---- the file ---------------------------------------------------------------------------------

    @NonNull
    static File file(@NonNull File filesDir) {
        return new File(new File(filesDir, "textlab"), "draft.json");
    }

    /** Write it whole, or leave the last one as it was. */
    static void write(@NonNull File f, @NonNull String json) throws IOException {
        write(f, json, FileOutputStream::new);
    }

    private static void write(@NonNull File f, @NonNull String json, @NonNull WholeFile.Opener opener) throws IOException {
        WholeFile.write(f, json.getBytes(StandardCharsets.UTF_8), opener);
    }

    @Nullable
    static TlDraft read(@NonNull File f) {
        return parse(text(f));
    }

    @Nullable
    private static String text(@NonNull File f) {
        try {
            if (!f.isFile()) return null;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Keep {@code json} as the draft; {@code mine} is what this room last wrote (null for nothing). Returns what it
     * has written now.
     */
    @NonNull
    static String keep(@NonNull File f, @NonNull String json, @Nullable String mine) throws IOException {
        return keep(f, json, mine, FileOutputStream::new);
    }

    /** On a full phone the look and the words are kept without the Undo steps, which are most of a draft. */
    @NonNull
    static String keep(@NonNull File f, @NonNull String json, @Nullable String mine, @NonNull WholeFile.Opener opener) throws IOException {
        if (json.equals(mine) && f.isFile()) return json;
        try {
            write(f, json, opener);
            return json;
        } catch (IOException e) {
            String lean = SpaceErrors.isOutOfSpace(e) ? withoutUndo(json) : null;
            if (lean == null) throw e;
            if (!lean.equals(mine) || !f.isFile()) write(f, lean, opener);
            return lean;
        }
    }

    @Nullable
    private static String withoutUndo(@NonNull String json) {
        try {
            JSONObject o = new JSONObject(json);
            return o.remove("undo") == null ? null : o.toString();
        } catch (JSONException e) {
            return null;
        }
    }

    /** This room has nothing unsaved any more: take its draft away ({@code mine} as for {@link #keep}). */
    static void drop(@NonNull File f, @Nullable String mine) {
        if (mine != null && mine.equals(text(f))) delete(f);   // another room's draft is its own to answer for
    }

    static void delete(@NonNull File f) {
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
