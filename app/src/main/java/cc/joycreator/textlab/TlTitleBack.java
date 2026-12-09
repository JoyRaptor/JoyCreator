package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * What a Studio title wears after "Use on the title" in the TextLab room (the round trip, {@link TlTitleEdit}).
 * Plain data, testable off the phone.
 */
public final class TlTitleBack {

    private TlTitleBack() {}

    /**
     * The title's look after the room handed {@code lookJson} back. Its sliders are inside the look now, so the
     * title's own are cleared. {@code key} / {@code name}: the shelf look the room ended on, or null when the person
     * only changed the title's own look.
     */
    @NonNull
    public static TitleLook after(@NonNull TitleLook before, @NonNull String lookJson,
                                  @Nullable String key, @Nullable String name) {
        TitleLook after = before.copy();
        after.look = JsonParser.parseString(lookJson).getAsJsonObject();
        after.knobs = new JsonObject();
        if (key != null && !key.isEmpty() && !key.equals(before.key)) {
            // another look picked in the room (12-05 Note 9: the Look row kept lighting the old one): it is the
            // title's look now; the light the person set stays, a pinned progress belonged to the old look
            after.key = key;
            after.name = name != null && !name.isEmpty() ? name
                    : after.look.has("name") ? after.look.get("name").getAsString() : before.name;
            after.keys.removeProperty(TitleLook.PROGRESS);
        }
        return after;
    }
}
