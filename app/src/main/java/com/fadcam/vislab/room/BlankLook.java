package com.fadcam.vislab.room;

import com.fadcam.vislab.model.VisScene;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * A look built from nothing, exactly as "New" makes it. Until something is put in it, it is not
 * anybody's work: New goes back to it instead of making "My look 2", the lobby does not offer to
 * carry on with it, and the Library does not count it (first-five-minutes walk, 12-23).
 */
final class BlankLook {

    private BlankLook() {}

    static final String NAME = "My look";

    static JsonObject make(String id, String name) {
        JsonObject o = new JsonObject();
        o.addProperty("format", VisScene.FORMAT);
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("family", "Mine");
        o.addProperty("description", "Built from nothing.");
        JsonArray pal = new JsonArray();
        for (String hex : new String[]{"#35F6BF", "#97FE8B", "#FAA03D", "#FF008C", "#CC27FF"}) pal.add(hex);
        o.add("palette", pal);
        o.addProperty("background", "#000000");
        o.add("layers", new JsonArray());
        return o;
    }

    /** True while nothing at all has been done to it: a name of the person's own counts as something. */
    static boolean is(JsonObject look) {
        if (look == null || !look.has("id") || !look.has("name")) return false;
        String name = look.get("name").getAsString();
        return name.matches(NAME + "( \\d+)?") && look.equals(make(look.get("id").getAsString(), name));
    }

    static boolean is(String text) {
        try {
            return is(JsonParser.parseString(text).getAsJsonObject());
        } catch (RuntimeException e) {
            return false;
        }
    }
}
