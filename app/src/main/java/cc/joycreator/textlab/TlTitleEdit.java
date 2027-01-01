package cc.joycreator.textlab;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Studio's "Edit in TextLab" round trip: the title's own look (its sliders folded in) opens in the TextLab room;
 * "Use on the title" hands the edited look back to the title as one undo step. The hand-back is a callback held
 * here (Studio's editor stays alive underneath the room), so the 45,000-line editor needs no result plumbing.
 */
public final class TlTitleEdit {

    /** Studio's side of the hand-back. */
    public interface Back {
        /** {@code key} / {@code name}: the shelf look the room ended on, or null (the title's own look, edited). */
        void accept(@NonNull String lookJson, @Nullable String key, @Nullable String name);
    }

    @Nullable private static Back waiting;
    @Nullable private static Activity owner;
    /** Titles handed back and not saved by Studio yet: their drafts are not offered meanwhile (main thread). */
    private static final Set<String> unsaved = new HashSet<>();

    private TlTitleEdit() {}

    /** Open the room on {@code t} (with {@code words}); {@code done} gets the edited look's JSON. */
    public static void start(@NonNull Activity from, @NonNull TitleLook t, @NonNull String words,
                             @NonNull Back done) {
        start(from, t, words, null, done);
    }

    /** The same; changes not used are kept for the title at {@code place} ({@link #place}) and offered next time. */
    public static void start(@NonNull Activity from, @NonNull TitleLook t, @NonNull String words, @Nullable String place,
                             @NonNull Back done) {
        waiting = done;
        owner = from;
        from.startActivity(new Intent(from, TextLabActivity.class)
                .putExtra(TextLabActivity.EXTRA_TITLE_LOOK, forEditing(t).toString())
                .putExtra(TextLabActivity.EXTRA_TITLE_PLACE, place)
                .putExtra(TextLabActivity.EXTRA_WORDS, words));
    }

    /** Which title it is, for {@link #start} and {@link #saved}. */
    @Nullable
    public static String place(@NonNull String projectId, @NonNull String titleId) {
        return TlTitleDraft.place(projectId, titleId);
    }

    /** Studio: the project is saved with what the room handed back to this title. */
    public static void saved(@NonNull Context c, @NonNull String place) {
        unsaved.remove(place);
        java.io.File files = c.getFilesDir();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> TlTitleDraft.saved(files, place));
    }

    static boolean notSavedYet(@NonNull String place) {
        return unsaved.contains(place);
    }

    /** The title's look with its own slider changes written into it (what the room edits). */
    @NonNull
    static JsonObject forEditing(@NonNull TitleLook t) {
        JsonObject look = t.look.deepCopy();
        JsonObject p = look.has("p") && look.get("p").isJsonObject() ? look.getAsJsonObject("p") : new JsonObject();
        for (Map.Entry<String, JsonElement> k : t.knobs.entrySet()) p.add(k.getKey(), k.getValue());
        look.add("p", p);
        if (!look.has("name")) look.addProperty("name", t.name);
        return look;
    }

    /** The room: the person chose "Use on the title". False when Studio is gone (nothing to hand back to). */
    static boolean deliver(@NonNull String lookJson, @Nullable String key, @Nullable String name, @Nullable String place) {
        Back w = waiting;
        Activity o = owner;
        waiting = null;
        owner = null;
        if (w == null || o == null || o.isFinishing() || o.isDestroyed()) return false;
        if (place != null) unsaved.add(place);
        w.accept(lookJson, key, name);
        return true;
    }

    /** The room closed without handing anything back. */
    static void cancel() {
        waiting = null;
        owner = null;
    }
}
