package com.fadcam.ui.faditor.ai.actions;

import java.util.Arrays;
import java.util.List;

import cc.joycreator.avatar.studio.StudioCharacter.Choice;
import cc.joycreator.textlab.TextLookShelf;

/** A name that fits two things on a shelf (characters, TitleScreen looks): he asks, and never takes one himself. Run by HuntE2E. */
public final class HuntShelves {
    private HuntShelves() { }

    private static void check(String what, boolean ok, String got) {
        try {
            java.lang.reflect.Method m = Class.forName("TroubleE2E").getDeclaredMethod("check", String.class, boolean.class, String.class);
            m.setAccessible(true);   // the hunt's own counter lives in the default package
            m.invoke(null, what, ok, got);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String character(String want, List<Choice> shelf) {
        try {
            return CharacterActions.which(want, shelf).ref;
        } catch (ActionError e) {
            return e.getMessage();
        }
    }

    private static TextLookShelf.Item look(String name) {
        return new TextLookShelf.Item("asset:" + name, name, "Film titles", TextLookShelf.From.values()[0], new org.json.JSONObject(), name);
    }

    private static String look(String want, String... names) {
        TextLookShelf.Item[] shelf = new TextLookShelf.Item[names.length];
        for (int i = 0; i < names.length; i++) shelf[i] = look(names[i]);
        try {
            return "took " + TextLookActions.shelfLook(Arrays.asList(shelf), want).name;
        } catch (ActionError e) {
            return e.getMessage();
        }
    }

    /** 12-24: what his chat's Undo may promise in Sprite Lab, the shape that reaches the export, and "remove" asking like "delete". */
    private static void reach() {
        String b = "{\"name\":\"P\",\"lastModified\":1,\"spriteSheets\":[{\"id\":\"s\",\"name\":\"Faces\",\"cols\":4}]}";
        check("a change to the open sheet alone: the room's Undo holds it",
                !com.fadcam.ui.faditor.sprite.SheetReach.beyond(b, b.replace("4", "5").replace(":1,", ":2,"), "s"), "");
        check("a new name is not in the room's Undo", com.fadcam.ui.faditor.sprite.SheetReach.beyond(b, b.replace("Faces", "Moods"), "s"), "");
        check("a second sheet is not in the room's Undo",
                com.fadcam.ui.faditor.sprite.SheetReach.beyond(b, b.replace("}]", "},{\"id\":\"t\"}]"), "s"), "");
        for (String[] p : new String[][]{{"9:16", "9_16"}, {"9_16", "9_16"}, {"16x9", "16_9"}, {"square", "1_1"}, {"original", "original"},
                {"1920x640", "custom_1920_640"}, {"custom_800_600", "custom_800_600"}, {"blue", null}, {null, null}}) {
            String got = com.fadcam.ui.faditor.ai.joybot.Shape.canvasKey(p[0]);
            check("the shape " + p[0] + " is kept as " + p[1], java.util.Objects.equals(got, p[1]), got);
        }
        int[] px = com.fadcam.ui.faditor.CanvasPickerBottomSheet.resolveCanvasDimensions("9:16", 1920, 1080);
        check("a project he saved as 9:16 before today exports tall", px[0] == 1080 && px[1] == 1920, px[0] + "x" + px[1]);
        check("remove asks the way delete does", JoyBrushActions.plainDeletes(Arrays.asList(" Remove Sketch", "add Remove me")).toString()
                .equals("[delete Sketch, add Remove me]"), "");
    }

    public static void run() {
        reach();
        List<Choice> shelf = Arrays.asList(new Choice("Topps", "asset:avatar/topps.json"), new Choice("Pip", "asset:avatar/pip.json"),
                new Choice("Topps", "Characters/Topps.json"), new Choice("Rex", "Characters/Rex.json"), new Choice("Rex", "Characters/Rex 2.json"));
        String s = character("Topps", shelf);
        check("Topps, built in and the person's own: he asks which", s.startsWith("More than one character fits") && s.contains("(built-in)") && s.contains("(yours)"), s);
        s = character("Rex", shelf);
        check("two of the person's own called Rex: he takes neither", s.startsWith("More than one character fits"), s);
        s = character("built-in Topps", shelf);
        check("the built-in Topps is chosen by saying so", s.equals("asset:avatar/topps.json"), s);
        s = character("my Topps", shelf);
        check("the person's own Topps is chosen by saying so", s.equals("Characters/Topps.json"), s);
        s = character("pip", shelf);
        check("Pip, the only one, is taken", s.equals("asset:avatar/pip.json"), s);
        s = character("Bella", shelf);
        check("a name nobody has: he says so and lists them", s.startsWith("No character is called") && s.contains("Pip"), s);

        s = look("gold", "Gold foil", "Old gold", "Neon");
        check("gold fits two looks: he asks which", s.startsWith("More than one") && s.contains("Gold foil") && s.contains("Old gold"), s);
        s = look("neon", "Gold foil", "Neon", "Neon sign");
        check("the whole name of one look is enough", s.equals("took Neon"), s);
        s = look("foil", "Gold foil", "Old gold");
        check("part of a name only one look has is enough", s.equals("took Gold foil"), s);
    }
}
