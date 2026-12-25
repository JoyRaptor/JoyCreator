package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import cc.joycreator.avatar.AvatarRoom;
import cc.joycreator.avatar.ui.SceneHands;
import cc.joycreator.joybrush.android.library.DrawingLayers;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rest of Avatar Studio for Joybot (R-AV1 to R-AV4): everything a part's card sets, a part's name and kind, scenes, stances, colour
 * sets, looks, takes, and the way into a Studio project. Each change is one named step of the room's own Undo (avatar_undo); a new
 * scene or project is taken back from the chat.
 */
final class AvatarMoreActions {
    private AvatarMoreActions() { }

    private static final String FAMILY = "avatar";

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        // ── the cards ──
        r.add(ActionSpec.of("avatar_card", "Read what a card in Avatar Studio sets")
                .help("Lists every slider, choice and switch on the card now on screen, with how each is set: a part's size, turn, swing,"
                        + " blink, breathing, limbs and what it follows, a stance's, or the scene's. Give a part and a stage to go there"
                        + " first. Read this before avatar_control.")
                .wing("APP", FAMILY).effect(Effect.READ).where("Avatar Studio > the card under the picture")
                .text("part", false, "The layer or part to take in hand first")
                .text("stage", false, "set up, arrange, motion or perform")
                .build(), (c, a) -> tell(() -> AvatarRoom.card(a.str("part"), a.str("stage"))));

        r.add(ActionSpec.of("avatar_control", "Set one control of a card in Avatar Studio")
                .help("Sets one slider, choice or switch that avatar_card listed, as a finger would: value is a number for a slider,"
                        + " on or off for a switch, a name when the control asks for one, and is left out for a plain button."
                        + " One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > the card under the picture")
                .text("control", true, "The control's name, as avatar_card gives it")
                .text("value", false, "What to set it to")
                .text("section", false, "The section it is in, when two are called the same")
                .text("part", false, "The layer or part to take in hand first")
                .text("stage", false, "set up, arrange, motion or perform")
                .build(), (c, a) -> did(() -> AvatarRoom.control(a.str("control"), a.str("section"), a.str("value"), a.str("part"), a.str("stage"))));

        r.add(ActionSpec.of("avatar_part_edit", "Rename a part, say what it is, or remove it")
                .help("rename gives a layer a name (to). kind says which part of the character it is (to: Left arm, Right arm, Head, Torso,"
                        + " Tail, Left leg, Right leg, Mouth, Pupil, Nose, Jaw or chin, Hair, Brow, or Something else), which gives it that"
                        + " part's pins and motion. remove takes it out of the character, after asking them. One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Set up > a layer")
                .choice("do", true, "What to do", Arrays.asList("rename", "kind", "remove"))
                .text("part", false, "The layer or part (default: the one in hand)")
                .text("to", false, "The new name, or what it is")
                .flag("sure", false, "true only after the person said yes to removing it")
                .build(), AvatarMoreActions::part);

        // ── scenes ──
        r.add(ActionSpec.of("avatar_scenes", "Read the scene and list the scenes")
                .help("Says who and what is in the open scene, where they stand, its set, wind, haze and shots, and names the scenes in"
                        + " the folder.")
                .wing("APP", FAMILY).effect(Effect.READ).where("Avatar Studio > Scenes")
                .build(), (c, a) -> tell(AvatarRoom::scenes));

        r.add(ActionSpec.of("avatar_scene_open", "Open, make or close a scene")
                .help("open opens a scene by name. make starts a new one with a set (meadow, room, night, studio or plain); from the"
                        + " empty scene the character on the stage walks in. close saves it and leaves the character alone.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Scenes")
                .choice("do", true, "What to do", Arrays.asList("open", "make", "close"))
                .text("name", false, "The scene's name")
                .text("set", false, "For make: meadow, room, night, studio or plain")
                .build(), AvatarMoreActions::openScene);

        r.add(ActionSpec.of("avatar_scene_look", "Change a scene's set, wind, haze or name")
                .help("Changes the open scene itself, all in one undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > a scene > The scene")
                .text("set", false, "meadow, room, night, studio or plain")
                .number("wind", false, "0 still to 100 strong", 0.0, 100.0)
                .number("haze", false, "0 clear to 100 thick", 0.0, 100.0)
                .text("name", false, "The scene's new name")
                .build(), (c, a) -> did(() -> AvatarRoom.scene(s -> s.look(blank(a.str("set")) ? null : a.str("set"), a.num("wind"), a.num("haze"), a.str("name")))));

        r.add(ActionSpec.of("avatar_scene_cast", "Bring someone into a scene, copy or take out")
                .help("bring puts a character (avatar_characters lists them) into the open scene and in hand. another puts a second one"
                        + " beside it. remove takes a character or thing out of the scene; it stays on the shelf. choose takes it in hand."
                        + " One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > a scene > + Character")
                .choice("do", true, "What to do", Arrays.asList("bring", "another", "remove", "choose"))
                .text("who", false, "Its name (default: the one in hand)")
                .build(), AvatarMoreActions::cast);

        r.add(ActionSpec.of("avatar_scene_place", "Place or size someone in a scene")
                .help("Moves, sizes, flips, sways or renames one thing of the open scene, all in one undo step. across: 0 left edge, 50 the"
                        + " middle, 100 right edge. back: 0 nearest, 100 farthest, where they are drawn smaller.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > a scene > Arrange")
                .text("who", false, "The character or thing (default: the one in hand)")
                .number("across", false, "Where it stands from left to right, percent", -20.0, 120.0)
                .number("back", false, "How far back it stands, percent", 0.0, 100.0)
                .number("size", false, "Its size, percent", 10.0, 400.0)
                .number("sway", false, "An object's sway in the wind, percent", 0.0, 100.0)
                .flag("flip", false, "true to face the other way")
                .text("name", false, "A new name for it in this scene")
                .build(), (c, a) -> did(() -> {
                    SceneHands.Place p = new SceneHands.Place();
                    p.across = a.num("across");
                    p.back = a.num("back");
                    p.size = a.num("size");
                    p.sway = a.num("sway");
                    p.flip = a.bool("flip");
                    p.name = a.str("name");
                    return AvatarRoom.scene(s -> s.put(a.str("who"), p));
                }));

        r.add(ActionSpec.of("avatar_scene_shot", "A scene's camera shots")
                .help("go puts the camera on a shot avatar_scenes lists (smooth to glide there). keep keeps the camera's view now as a"
                        + " shot. drop removes one that was kept.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > a scene > Shots")
                .choice("do", true, "What to do", Arrays.asList("go", "keep", "drop"))
                .text("shot", false, "The shot's name")
                .flag("smooth", false, "For go: true to glide there instead of cutting")
                .build(), (c, a) -> did(() -> AvatarRoom.scene(s -> "keep".equals(a.str("do")) ? s.keepShot()
                        : "drop".equals(a.str("do")) ? s.dropShot(a.str("shot")) : s.goShot(a.str("shot"), Boolean.TRUE.equals(a.bool("smooth"))))));

        // ── stances, colour sets, looks ──
        r.add(ActionSpec.of("avatar_stance", "Make, show, copy, rename or remove a stance")
                .help("A stance is another way the character stands (sitting, lying, all fours), with its own button. make starts one of a"
                        + " kind (Sitting, Crouching, Lying, Other or All fours) from how it stands now; show puts one on Arrange, where"
                        + " moving parts changes that stance only (name \"standing\" for the usual one). One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Arrange > Stances")
                .choice("do", true, "What to do", Arrays.asList("make", "show", "copy", "rename", "remove"))
                .text("name", false, "The stance's name (for make: what to call it)")
                .text("kind", false, "For make: the kind to start from")
                .text("to", false, "For rename: the new name")
                .flag("sure", false, "true only after the person said yes to removing it")
                .build(), (c, a) -> {
                    if ("remove".equals(a.str("do"))) {
                        String n = say(() -> AvatarRoom.stanceName(a.str("name")));
                        LibraryThingActions.sure(a, "stance " + n, "Remove the stance " + n + "?");
                    }
                    return did(() -> AvatarRoom.stance(a.str("do"), a.str("name"), a.str("kind"), a.str("to")));
                });

        r.add(ActionSpec.of("avatar_colours", "Make, show, rename or remove a colour set")
                .help("A colour set repaints the character by turning some of its colours into others, with its own button. make takes a name"
                        + " and changes, each \"#RRGGBB to #RRGGBB\" (the hue that is there, and what it becomes). show tries one on (name"
                        + " \"own\" for its usual colours). One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Set up > Colour sets")
                .choice("do", true, "What to do", Arrays.asList("make", "show", "rename", "remove"))
                .text("name", false, "The colour set's name")
                .param("changes", ActionSpec.Type.STRING_LIST, false, "For make: like [\"#2060C0 to #C03020\"]")
                .text("to", false, "For rename: the new name")
                .flag("sure", false, "true only after the person said yes to removing it")
                .build(), AvatarMoreActions::colours);

        r.add(ActionSpec.of("avatar_look", "Save, wear, rename or remove a look")
                .help("A look is what the character wears now: which layers show, and its colours. save keeps it under a name, wear puts a"
                        + " saved one on. One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Set up > Looks")
                .choice("do", true, "What to do", Arrays.asList("save", "wear", "rename", "remove"))
                .text("name", false, "The look's name")
                .text("to", false, "For rename: the new name")
                .flag("sure", false, "true only after the person said yes to removing it")
                .build(), (c, a) -> {
                    if ("remove".equals(a.str("do"))) {
                        String n = say(() -> AvatarRoom.lookName(a.str("name")));
                        LibraryThingActions.sure(a, "look " + n, "Remove the look " + n + "?");
                    }
                    return did(() -> AvatarRoom.look(a.str("do"), a.str("name"), a.str("to")));
                });

        // ── takes ──
        r.add(ActionSpec.of("avatar_take", "Record, play or clear the character's take")
                .help("record keeps what the character does from now on (poses, head, mouth), only when the person asked for it in their own"
                        + " words; stop ends it. play plays the take, in a scene everyone's. back takes the last recording back. clear"
                        + " empties the take, after asking them. It never turns the camera or the microphone on.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Perform > Record, Play")
                .choice("do", true, "What to do", Arrays.asList("record", "stop", "play", "back", "clear"))
                .flag("sure", false, "true only after the person said yes to clearing it")
                .build(), (c, a) -> {
                    if ("record".equals(a.str("do")) && !PersonSaid.asked("\\b(record|film|take|capture|perform)")) {
                        throw new ActionError("Only you can start recording.\nNot done: the person's own words didn't ask to record. Ask them; start only after they say so in their words.");
                    }
                    if ("clear".equals(a.str("do"))) LibraryThingActions.sure(a, "take", "Clear the take?");
                    return did(() -> AvatarRoom.take(a.str("do")));
                });

        r.add(ActionSpec.of("avatar_from_drawing", "Make a character of a JoyBrush drawing")
                .help("Makes a new character of a drawing: every layer becomes a part, and its name says which (Head, Left arm, Right arm,"
                        + " Body, Left leg, Right leg, Tail, Mouth, Left eye, Left pupil, Left blink, Nose, Jaw ...). In JoyBrush draw each part on"
                        + " a layer of its own with such a name, the whole part, also where another covers it. Avatar Studio must be open.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Menu > Create new avatar")
                .text("drawing", true, "The drawing's name (joybrush_drawings lists them)")
                .text("name", false, "The character's name (default: the drawing's)")
                .build(), AvatarMoreActions::fromDrawing);

        r.add(ActionSpec.of("avatar_to_studio", "Send the character or scene to a Studio project")
                .help("Puts what is on the stage into a Studio project: the character with its take and voice, or the open scene with"
                        + " everyone in it on their own layers. Ask which project when they didn't say. From there export_video makes the"
                        + " film. Inside an open project use studio_add_character for a character.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Export")
                .text("project", true, "The project's name, or \"new\" for a new one")
                .build(), AvatarMoreActions::toStudio);
    }

    // ── how each answers ──

    private interface Ask { @NonNull String now() throws AvatarRoom.Refused; }

    private interface Act { @NonNull AvatarRoom.Did now() throws AvatarRoom.Refused; }

    private static boolean blank(@Nullable String s) {
        return s == null || s.trim().isEmpty();
    }

    @NonNull
    private static String say(@NonNull Ask ask) throws ActionError {
        try {
            return ask.now();
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult tell(@NonNull Ask ask) throws ActionError {
        return ActionResult.unchanged(say(ask));
    }

    @NonNull
    private static ActionResult did(@NonNull Act act) throws ActionError {
        try {
            AvatarRoom.Did d = act.now();
            return d.step ? ActionResult.changed(d.words, Collections.emptyList()) : ActionResult.unchanged(d.words);
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    // ── each ──

    private static ActionResult part(AppCtx ctx, Args a) throws ActionError {
        if ("remove".equals(a.str("do"))) {
            String n = say(() -> AvatarRoom.partName(a.str("part")));
            LibraryThingActions.sure(a, "part " + n, "Remove " + n + " from the character?");
        }
        return did(() -> AvatarRoom.part(a.str("do"), a.str("part"), a.str("to")));
    }

    private static ActionResult openScene(AppCtx ctx, Args a) throws ActionError {
        String name = a.str("name") == null ? "" : a.str("name").trim();
        switch (a.str("do")) {
            case "close":
                return tell(AvatarRoom::closeScene);
            case "make": {
                String called = name.isEmpty() ? "New scene" : name;
                String uid = say(() -> AvatarRoom.makeScene(a.str("set"), called));
                AppUndo.did("scene “" + called + "”", null, () -> {
                    try {
                        AvatarRoom.trashScene(uid);
                    } catch (AvatarRoom.Refused e) {
                        throw new IllegalStateException(e.getMessage());
                    }
                    return "The scene “" + called + "” is in the Trash.";
                });
                return ActionResult.changed("The scene “" + called + "” is made and open.\n" + say(AvatarRoom::scenes), Collections.emptyList());
            }
            default:
                if (name.isEmpty()) throw new ActionError("Which scene? avatar_scenes lists them.");
                return tell(() -> AvatarRoom.openScene(name));
        }
    }

    private static ActionResult cast(AppCtx ctx, Args a) throws ActionError {
        String who = a.str("who");
        switch (a.str("do")) {
            case "bring":
                if (blank(who)) throw new ActionError("Who should come in? avatar_characters lists them.");
                return did(() -> AvatarRoom.bringIn(who.trim()));
            case "another":
                return did(() -> AvatarRoom.scene(s -> s.another(who)));
            case "remove":
                return did(() -> AvatarRoom.scene(s -> s.remove(who)));
            default:
                if (blank(who)) throw new ActionError("Who should be in hand?");
                return did(() -> AvatarRoom.scene(s -> s.choose(who)));
        }
    }

    private static final Pattern CHANGE = Pattern.compile("(?i)^\\s*(#[0-9a-f]{6})\\s*(?:to|->|=|→)\\s*(#[0-9a-f]{6})\\s*$");

    private static ActionResult colours(AppCtx ctx, Args a) throws ActionError {
        List<int[]> changes = new ArrayList<>();
        for (String line : a.list("changes")) {
            Matcher m = CHANGE.matcher(line);
            if (!m.matches()) throw new ActionError("“" + line + "” isn't a colour change. Write \"#2060C0 to #C03020\".");
            changes.add(new int[]{Args.parseColor(m.group(1)), Args.parseColor(m.group(2))});
        }
        if ("remove".equals(a.str("do"))) {
            String n = say(() -> AvatarRoom.coloursName(a.str("name")));
            LibraryThingActions.sure(a, "colours " + n, "Remove the colour set " + n + "?");
        }
        return did(() -> AvatarRoom.colours(a.str("do"), a.str("name"), a.str("to"), changes));
    }

    private static ActionResult fromDrawing(AppCtx ctx, Args a) throws ActionError {
        String asked = a.str("drawing").trim();
        DrawingLibrary.Drawing d = null;
        List<String> names = new ArrayList<>();
        for (DrawingLibrary.Drawing x : DrawingLibrary.list(ctx.app)) {
            names.add(x.name);
            if (d == null && x.name.equalsIgnoreCase(asked)) d = x;          // the newest of that name
        }
        if (d == null) throw new ActionError("There is no drawing called “" + asked + "”." + (names.isEmpty() ? " There are none yet."
                : " There are: " + String.join(", ", names.subList(0, Math.min(8, names.size()))) + "."));
        final String name = blank(a.str("name")) ? d.name : a.str("name").trim();
        final String before = say(AvatarRoom::onStage);
        File layers = new File(ctx.app.getCacheDir(), "joybot-drawing.psd");
        final String uid;
        try {
            DrawingLayers.write(ctx.app, d.file, layers);
            uid = say(() -> AvatarRoom.fromLayers(layers, name));
        } catch (java.io.IOException e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "The drawing's layers couldn't be read."));
        } catch (OutOfMemoryError e) {
            throw new ActionError("The drawing is too big to make a character of on this phone.");
        } finally {
            layers.delete();
        }
        AppUndo.did("character “" + name + "”", null, () -> {
            try {
                AvatarRoom.trashCharacter(uid, before);
            } catch (AvatarRoom.Refused e) {
                throw new IllegalStateException(e.getMessage());
            }
            return "The character “" + name + "” is in the Trash.";
        });
        return ActionResult.changed("“" + name + "” is a character now, on the stage and saved.\n" + say(AvatarRoom::describe), Collections.emptyList());
    }

    private static ActionResult toStudio(AppCtx ctx, Args a) throws ActionError {
        AvatarRoom.Export e;
        try {
            e = AvatarRoom.export();
        } catch (AvatarRoom.Refused x) {
            throw new ActionError(x.getMessage());
        }
        return SentToStudio.go(ctx, a.str("project"), e.name, (e.scene != null ? "scene “" : "character “") + e.name + "”",
                e.scene != null ? AvatarLanding.scene(e.scene) : AvatarLanding.character(e.character));
    }
}
