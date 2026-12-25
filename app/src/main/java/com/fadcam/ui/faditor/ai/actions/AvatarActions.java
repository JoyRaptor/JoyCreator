package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;

import cc.joycreator.avatar.AvatarRoom;

import java.util.Collections;

/**
 * Avatar Studio, the character room (AVA-1), as actions (app-wide host). They act on the character the room shows,
 * through {@link AvatarRoom} on the room's own thread; each change is one named undo step there. Opening a character, a pose,
 * a head turn and the Mic (BOT4-f) are taps on the room's own buttons, not changes to the character, so they make no undo step
 * (a tap on those buttons makes none either).
 */
final class AvatarActions {
    private AvatarActions() { }

    private static final String FAMILY = "avatar";

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("avatar_describe", "Read the Avatar Studio character")
                .help("Reads the character on screen: its name, how many layers (and how many are hidden), the stage"
                        + " (Set up, Arrange, Motion, Perform), the part in hand, the parts it has, and whether it is saved.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Avatar Studio")
                .build(), AvatarActions::describe);

        r.add(ActionSpec.of("avatar_part_choose", "Take a part in hand")
                .help("Puts a layer or part in hand, as tapping it does. part: its name or its part word (head, nose,"
                        + " left arm ...).")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Parts, or Layers")
                .text("part", true, "The layer's name or part (e.g. Nose, head, armL)")
                .build(), AvatarActions::choose);

        r.add(ActionSpec.of("avatar_stage", "Go to an Avatar Studio stage")
                .help("Switches the room to a stage: Set up, Arrange, Motion or Perform.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > the four stages")
                .text("stage", true, "set up, arrange, motion or perform")
                .build(), AvatarActions::stage);

        r.add(ActionSpec.of("avatar_layer_visible", "Show or hide a layer")
                .help("Shows or hides one layer of the character, as its eye does. One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Layers")
                .text("layer", true, "The layer's name")
                .flag("shown", true, "true to show it, false to hide it")
                .build(), AvatarActions::visible);

        r.add(ActionSpec.of("avatar_layer_stack", "Move a layer in front or behind")
                .help("Moves one layer in the drawing order among its neighbours. one undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Arrange > In front or behind")
                .text("layer", true, "The layer's name")
                .text("how", true, "back one, forward one, very back or very front")
                .build(), AvatarActions::stack);

        r.add(ActionSpec.of("avatar_undo", "Undo or redo in Avatar Studio")
                .help(VisLabActions.UNDO_HELP)
                .wing("APP", FAMILY).effect(Effect.EDIT).where("Avatar Studio > Undo / Redo")
                .flag("redo", false, "true to press Redo instead")
                .build(), (c, a) -> {
                    boolean redo = Boolean.TRUE.equals(a.bool("redo"));
                    return VisLabActions.undone(redo, gate -> {
                        try {
                            return AvatarRoom.undo(redo, gate);
                        } catch (AvatarRoom.Refused e) {
                            throw new ActionError(e.getMessage());
                        }
                    });
                });

        r.add(ActionSpec.of("avatar_save", "Save the Avatar Studio character")
                .help("Saves the character into the Joy Creator folder now (it also saves by itself after a change).")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Menu > Save")
                .build(), AvatarActions::save);

        r.add(ActionSpec.of("avatar_characters", "List the Avatar Studio characters")
                .help("Lists the characters that come with the app and the person's own in the Joy Creator folder, and says which"
                        + " one is on the stage.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Avatar Studio > Menu")
                .build(), AvatarActions::characters);

        r.add(ActionSpec.of("avatar_open", "Open an Avatar Studio character")
                .help("Opens a character by name, built-in or the person's own, as the Menu does (the one on the stage is saved"
                        + " first). When both are called the same, say built-in or my (built-in Topps, my Topps).")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Menu")
                .text("name", true, "The character's name (avatar_characters lists them)")
                .build(), AvatarActions::open);

        r.add(ActionSpec.of("avatar_pose", "Pose the Avatar Studio character")
                .help("In Motion or Perform: presses one of the character's stances, buttons, colour sets, quick moves (Wave,"
                        + " Jump, Laugh) or moods by name, as tapping it does (a stance or button toggles); and/or holds the head"
                        + " turned left, right, up, down or back to the centre. avatar_describe lists the names. Give pose, head or both.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Motion or Perform > Buttons, Quick moves, Moods, the head pad")
                .text("pose", false, "A stance, button, colour set, quick move or mood (e.g. All fours, Laugh, Cheery)")
                .text("head", false, "left, right, up, down, up and left ... or centre")
                .build(), AvatarActions::pose);

        r.add(ActionSpec.of("avatar_mic", "Mic lip-sync on or off")
                .help("In Motion or Perform: switches the Mic on or off, so the character's mouth moves as the person talks."
                        + " Says whether Lip match is set up. It never asks for the microphone itself: if Joy Creator may not use it"
                        + " yet, the person taps Mic once.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Motion or Perform > Mic")
                .flag("on", true, "true to switch it on, false to switch it off")
                .build(), AvatarActions::mic);

        r.add(ActionSpec.of("avatar_pins", "The pins of a part and what they follow")
                .help("Lists a part's pins: number and name as on the picture, where each is, what it follows, and what is missing with a"
                        + " fix to offer. Read it before wiring pins.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Avatar Studio > Set up > Shapes")
                .text("part", false, "The part's name; leave out for the one in hand")
                .build(), AvatarActions::pins);

        r.add(ActionSpec.of("avatar_pin_follow", "Have pins follow something")
                .help("\"Pins 1 and 2 follow my shoulders\": the pins move with it. What they can follow: "
                        + cc.joycreator.avatar.file.PinTalk.CAN + ". \"My left\" is as in a mirror. For two wishes (\"1 and 2 my shoulders, 4 and"
                        + " 5 sway\") call it twice. A pin can follow several things; \"nothing\" lets it hold still. One undo step. If the reply names"
                        + " missing pins or a fix, ask the person before adding any.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Set up > Shapes")
                .text("pins", true, "Their numbers or names: 1, 2 or left cuff")
                .text("follow", true, "What they follow, in the person's words: my shoulders")
                .text("part", false, "The part's name; leave out for the one in hand")
                .number("percent", false, "How far they move; 100 is the usual", 5.0, 400.0)
                .text("toward", false, "up, down, left, right, out or in, instead of the usual way")
                .flag("bouncy", false, "true to overshoot and settle, like something soft")
                .build(), AvatarActions::pinFollow);

        r.add(ActionSpec.of("avatar_pin_name", "Name a pin of a character")
                .help("Gives one pin a name, shown on the picture and good for every later wish. An empty name takes it away. One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Set up > Pin names")
                .text("pin", true, "Its number, or its name now")
                .text("name", true, "The new name")
                .text("part", false, "The part's name; leave out for the one in hand")
                .build(), AvatarActions::pinName);

        r.add(ActionSpec.of("avatar_pin_add", "Put a pin on a part")
                .help("Adds one pin; the drawing does not move. It holds still until it follows something. One undo step. For a pin that"
                        + " turned out to be missing, ask the person first.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Arrange > Reshape")
                .text("at", true, "left shoulder, right shoulder, top left, top, right, middle, bottom ..., or opposite 1")
                .text("name", false, "Its name")
                .text("part", false, "The part's name; leave out for the one in hand")
                .build(), AvatarActions::pinAdd);

        r.add(ActionSpec.of("avatar_rig_part", "Say what a layer of the character is")
                .help("\"This layer is the left arm\": the layer gets that part's rig, pins guessed from the drawing. One undo step. It can be: left"
                        + " arm, right arm, head, torso, tail, left leg, right leg, mouth, pupil, nose, jaw or chin, hair, brow, something else.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > Set up > What is this?")
                .text("layer", true, "The layer's name")
                .text("is", true, "What it is")
                .build(), AvatarActions::rigPart);

        r.add(ActionSpec.of("avatar_mouth_sheet", "Make a sheet of mouths the character's talking mouth")
                .help("Takes a picture with many mouths on it from the Library, cuts it up, sorts which mouth fits which sound, and puts"
                        + " them on the character on screen at every head angle, so it talks with the Mic or a take. One undo step."
                        + " across and down: how many columns and rows (a 4x4 sheet is 4 and 4); leave both out and each drawing is found"
                        + " by itself. The reply says which number got which sound. names: what you or the person can see, as"
                        + " \"4=Oh, 7=M\", numbers counted row by row from 1; the rest are sorted. Sounds: Neutral, Aa, Ee, Oh, W-Oo, M, F,"
                        + " L, S, D, R, Uh, Smile, Surprised. angle: only for a sheet drawn for one head angle.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > the mouth > Mouth sheet")
                .text("picture", true, "The sheet's name in the Library, or its key from list_library")
                .number("across", false, "Columns on the sheet", 1.0, 12.0)
                .number("down", false, "Rows on the sheet", 1.0, 12.0)
                .text("names", false, "Mouths whose sound is known, like 4=Oh, 7=M")
                .text("angle", false, "One head angle's name, when the sheet is only for that one")
                .build(), AvatarActions::mouthSheet);

        r.add(ActionSpec.of("avatar_mouth_sound", "Say which sound a mouth is")
                .help("After avatar_mouth_sheet: the sheet's drawing with this number is this sound, at every head angle; the two swap."
                        + " One undo step.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Avatar Studio > the mouth > This is the sound")
                .number("number", true, "The drawing's number on the sheet, row by row from 1", 1.0, 144.0)
                .text("sound", true, "Neutral, Aa, Ee, Oh, W-Oo, M, F, L, S, D, R, Uh, Smile or Surprised")
                .build(), AvatarActions::mouthSound);
    }

    private interface Ask {
        String of() throws AvatarRoom.Refused;
    }

    @NonNull
    private static ActionResult did(@NonNull Ask q) throws ActionError {
        try {
            return ActionResult.changed(q.of(), Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static String need(@NonNull Args a, @NonNull String key, @NonNull String ask) throws ActionError {
        String s = a.str(key);
        if (s == null || s.trim().isEmpty()) throw new ActionError(ask);
        return s.trim();
    }

    @NonNull
    private static ActionResult pins(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return ActionResult.unchanged(AvatarRoom.pins(a.str("part")));
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult pinFollow(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String pins = need(a, "pins", "Which pins? Give their numbers or names."), what = need(a, "follow", "What should they follow?");
        Double p = a.num("percent");
        return did(() -> AvatarRoom.pinsFollow(a.str("part"), pins, what, p == null ? 100 : p, a.str("toward"), Boolean.TRUE.equals(a.bool("bouncy"))));
    }

    @NonNull
    private static ActionResult pinName(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String pin = need(a, "pin", "Which pin? Give its number."), name = a.str("name");
        return did(() -> AvatarRoom.pinName(a.str("part"), pin, name == null ? "" : name));
    }

    @NonNull
    private static ActionResult pinAdd(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String at = need(a, "at", "Where? Say left shoulder, top left, middle, bottom, or opposite 1.");
        return did(() -> AvatarRoom.pinAdd(a.str("part"), at, a.str("name")));
    }

    @NonNull
    private static ActionResult rigPart(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String layer = need(a, "layer", "Which layer?"), is = need(a, "is", "What is it?");
        return did(() -> AvatarRoom.rigPart(layer, is));
    }

    /** "4=Oh, 7: M" as numbers and the room's sounds. */
    @NonNull
    static java.util.Map<Integer, String> names(@androidx.annotation.Nullable String said) throws ActionError {
        java.util.Map<Integer, String> out = new java.util.LinkedHashMap<>();
        if (said == null || said.trim().isEmpty()) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*(?:=|:|is|->)\\s*([^,;\\n]+)").matcher(said);
        while (m.find()) out.put(Integer.parseInt(m.group(1)), sound(m.group(2)));
        if (out.isEmpty()) throw new ActionError("Write names as number=sound, like 4=Oh, 7=M.");
        return out;
    }

    @NonNull
    private static String sound(@NonNull String said) throws ActionError {
        String s = cc.joycreator.avatar.intake.MouthSort.sound(said);
        if (s == null) throw new ActionError("\"" + said.trim() + "\" is no sound here. The sounds: " + String.join(", ", cc.joycreator.avatar.intake.MouthSort.SOUNDS) + ".");
        return s;
    }

    @NonNull
    private static ActionResult mouthSheet(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        if (!AvatarRoom.isOpen()) throw new ActionError("The Avatar Studio room isn't open (open_room avatar opens it).");
        Double x = a.num("across"), y = a.num("down");
        if ((x == null) != (y == null)) throw new ActionError("Give both across and down, or neither.");
        java.util.Map<Integer, String> named = names(a.str("names"));
        PictureActions.Found f = PictureActions.libraryPicture(ctx, a.str("picture"), "Mouth sheets");
        cc.joycreator.avatar.intake.MouthSheet s;
        try {
            s = cc.joycreator.avatar.intake.MouthSheet.read(f.bitmap, x == null ? 0 : (int) Math.round(x), y == null ? 0 : (int) Math.round(y), named);
        } finally {
            f.bitmap.recycle();
        }
        if (s == null) throw new ActionError("I found no separate mouths on \"" + f.item.name + "\". They need space between them, or say how many columns and rows it has.");
        String angle = a.str("angle"), where;
        try {
            where = AvatarRoom.mouths(s, angle == null || angle.trim().isEmpty() ? null : angle.trim());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
        StringBuilder b = new StringBuilder("Cut ").append(s.found).append(" mouths. ").append(s.which()).append(". ").append(where);
        if (!s.missing.isEmpty()) b.append(" No drawing fits ").append(String.join(", ", s.missing)).append("; the nearest one is shown for it.");
        if (!s.unsure.isEmpty()) b.append(" Not sure about ").append(String.join(", ", s.unsure)).append(": ask the person.");
        if (!s.spare.isEmpty()) b.append(" Left over, not on the character: ").append(join(s.spare)).append(".");
        b.append(" A wrong one: avatar_mouth_sound. avatar_mic lets it talk.");
        return ActionResult.changed(b.toString(), Collections.emptyList());
    }

    @NonNull
    private static String join(@NonNull java.util.List<Integer> l) {
        StringBuilder b = new StringBuilder();
        for (int i : l) b.append(b.length() == 0 ? "" : ", ").append(i);
        return b.toString();
    }

    @NonNull
    private static ActionResult mouthSound(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        Double n = a.num("number");
        String s = a.str("sound");
        if (n == null || s == null) throw new ActionError("Give the drawing's number and the sound.");
        try {
            return ActionResult.changed(AvatarRoom.mouthSound((int) Math.round(n), sound(s)), Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult characters(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return ActionResult.unchanged(AvatarRoom.characters());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult open(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String name = a.str("name");
        if (name == null || name.trim().isEmpty()) throw new ActionError("Which character? avatar_characters lists them.");
        try {
            return ActionResult.changed(AvatarRoom.open(name.trim()), Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult pose(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String pose = a.str("pose"), head = a.str("head");
        boolean hasPose = pose != null && !pose.trim().isEmpty(), hasHead = head != null && !head.trim().isEmpty();
        if (!hasPose && !hasHead) throw new ActionError("Give a pose (avatar_describe lists them), a head turn (left, right, up, down, centre), or both.");
        if (hasHead && cc.joycreator.avatar.perform.JoybotReach.turn(head) == null)       // checked before anything is pressed
            throw new ActionError("The head turns left, right, up, down (or two of those, like up and left) or back to the centre.");
        try {
            StringBuilder said = new StringBuilder();
            if (hasPose) said.append(AvatarRoom.pose(pose.trim()));
            if (hasHead) said.append(said.length() == 0 ? "" : " ").append(AvatarRoom.head(head.trim()));
            return ActionResult.changed(said.toString(), Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult mic(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        Boolean on = a.bool("on");
        if (on == null) throw new ActionError("Say on true or false.");
        try {
            return ActionResult.changed(AvatarRoom.mic(on), Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult describe(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            return ActionResult.unchanged(AvatarRoom.describe());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult choose(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String part = a.str("part");
        if (part == null || part.trim().isEmpty()) throw new ActionError("Which part? avatar_describe lists them.");
        try {
            if (!AvatarRoom.choosePart(part.trim())) throw new ActionError("No layer or part called " + part + " (avatar_describe lists the parts).");
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
        return ActionResult.changed(part.trim() + " is in hand.", Collections.emptyList());
    }

    @NonNull
    private static ActionResult stage(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String stage = a.str("stage");
        if (stage == null || stage.trim().isEmpty()) throw new ActionError("Which stage? Set up, Arrange, Motion or Perform.");
        try {
            if (!AvatarRoom.stage(stage.trim())) throw new ActionError("No stage called " + stage + ". The stages are Set up, Arrange, Motion and Perform.");
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
        return ActionResult.changed("Now on " + stage.trim() + ".", Collections.emptyList());
    }

    @NonNull
    private static ActionResult visible(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String layer = a.str("layer");
        Boolean shown = a.bool("shown");
        if (layer == null || layer.trim().isEmpty() || shown == null) throw new ActionError("Give the layer's name and shown true or false.");
        try {
            String said = AvatarRoom.shown(layer.trim(), shown);
            if (said == null) throw new ActionError("No layer called " + layer + " (avatar_describe lists the parts).");
            return done(said);
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    @NonNull
    private static ActionResult stack(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String layer = a.str("layer"), how = a.str("how");
        if (layer == null || layer.trim().isEmpty() || how == null || how.trim().isEmpty())
            throw new ActionError("Give the layer's name and how: back one, forward one, very back or very front.");
        try {
            String said = AvatarRoom.stack(layer.trim(), how.trim());
            if (said == null) throw new ActionError("No layer called " + layer + " (avatar_describe lists the parts).");
            if (said.isEmpty()) throw new ActionError("how must be back one, forward one, very back or very front.");
            return done(said);
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }

    /** "Nose is already hidden." changed nothing, and says so. */
    @NonNull
    private static ActionResult done(@NonNull String said) {
        return said.contains(" is already ") ? ActionResult.unchanged(said) : ActionResult.changed(said, Collections.emptyList());
    }

    @NonNull
    private static ActionResult save(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        try {
            AvatarRoom.save();
            return ActionResult.changed("Saved in the Joy Creator folder.", Collections.emptyList());
        } catch (AvatarRoom.Refused e) {
            throw new ActionError(e.getMessage());
        }
    }
}
