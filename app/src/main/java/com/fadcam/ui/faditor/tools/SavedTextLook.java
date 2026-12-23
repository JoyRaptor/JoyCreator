package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.undo.TextBoxLook;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import cc.joycreator.textlab.TitleLook;

/**
 * What "Save look" on a title keeps: its box style and the text look its words wear. The text look used to be left
 * out, so a title in Chrome '84 saved as plain letters (12-22). Moves over time (the light's keys, a pinned progress)
 * belong to that one title and stay behind.
 *
 * <p>A look saved before this says nothing of a text look, and leaves the title's own alone. Tested by
 * {@code tools/jvm-harness/PresetBlobTest}.</p>
 */
public final class SavedTextLook {

    private static final String TEXT_LOOK = "textLook";

    @NonNull private final TextBoxLook box;
    /** Whether the saved look says what the words wear at all (an older one does not). */
    public final boolean saysTextLook;
    @Nullable private final TitleLook words;

    private SavedTextLook(@NonNull TextBoxLook box, boolean says, @Nullable TitleLook words) {
        this.box = box;
        this.saysTextLook = says;
        this.words = words;
    }

    @NonNull
    public static JsonObject capture(@NonNull TextOverlayItem o) {
        JsonObject j = TextBoxLook.of(o).toJson();
        TitleLook t = o.getTextLook();
        if (t == null) {
            j.add(TEXT_LOOK, JsonNull.INSTANCE);   // plain words, said out loud
        } else {
            JsonObject w = t.toJson().deepCopy();
            w.remove("keys");
            j.add(TEXT_LOOK, w);
        }
        return j;
    }

    /** The saved look, or null when it is damaged. */
    @Nullable
    public static SavedTextLook read(@Nullable JsonObject j) {
        TextBoxLook box = TextBoxLook.fromJson(j);
        if (box == null) return null;
        JsonElement w = j.get(TEXT_LOOK);
        if (w == null) return new SavedTextLook(box, false, null);
        if (w.isJsonNull()) return new SavedTextLook(box, true, null);
        TitleLook t = TitleLook.fromJson(w.deepCopy());
        return t == null ? null : new SavedTextLook(box, true, t);
    }

    public void applyTo(@NonNull TextOverlayItem o) {
        box.applyTo(o);
        if (saysTextLook) o.setTextLook(words == null ? null : words.copy());
    }
}
