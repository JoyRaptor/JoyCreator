package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.vislab.model.VisPart;
import com.fadcam.vislab.room.VisLabHands;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.room.WordsPicture;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The rest of MusicScape for Joybot (R-MS1, R-MS2): the parts shelf, what plays, and a look sent into a Studio project. */
final class VisLabMoreActions {
    private VisLabMoreActions() { }

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("vislab_parts", "List the saved MusicScape parts")
                .help("The parts shelf: layers the person saved, and those of their packs. Any layer of another look is a part too"
                        + " (vislab_change add_parts \"<layer> from <look>\").")
                .wing("APP", "vislab").effect(Effect.READ).where("MusicScape › Layers › + Add › My parts")
                .build(), VisLabMoreActions::parts);

        r.add(ActionSpec.of("vislab_save_part", "Save a MusicScape layer as a part")
                .help("Keeps a layer on the parts shelf, its colours with it, ready for any look.")
                .wing("APP", "vislab").effect(Effect.EDIT).where("MusicScape › a layer › Save as a part")
                .text("layer", true, "The layer's number or name")
                .text("name", false, "What to call it (default: the layer's name and its look's)")
                .text("look", false, "The look it is in (default: the one on screen)")
                .build(), VisLabMoreActions::savePart);

        r.add(ActionSpec.of("vislab_play", "Pause, play or choose what MusicScape hears")
                .help("play and pause, the demo song, or the microphone. The microphone only when the person asks for it in their own"
                        + " words. Their own song they pick themselves, with the note at the bottom of the room.")
                .wing("APP", "vislab").effect(Effect.EDIT).where("MusicScape › the bottom row, and pause at the top")
                .choice("do", true, "What to do", Arrays.asList("play", "pause", "demo_song", "microphone"))
                .build(), VisLabMoreActions::play);

        r.add(ActionSpec.of("vislab_to_studio", "Send a MusicScape look to a Studio project")
                .help("Puts a look into a project as a visualiser on its music; a project with no sound gets the song MusicScape plays."
                        + " Ask which project when they didn't say. Inside an open project use add_vislab_look instead.")
                .wing("APP", "vislab").effect(Effect.EDIT).where("MusicScape › Use in Studio")
                .text("project", true, "The project's name, or \"new\" for a new one")
                .text("look", false, "The look's name or id (default: the one on screen)")
                .build(), VisLabMoreActions::toStudio);
    }

    // ── parts ──

    private static ActionResult parts(AppCtx ctx, Args a) throws ActionError {
        List<VisPart> l = VisLabActions.session(ctx).shelf();
        if (l.isEmpty()) return ActionResult.unchanged("No saved parts yet (vislab_save_part saves a layer). Any layer of another look can be added too.");
        StringBuilder b = new StringBuilder(l.size() + " parts:");
        for (VisPart p : l) b.append("\n• ").append(p.name).append(p.from.isEmpty() ? "" : " (from " + p.from + ")");
        return ActionResult.unchanged(b.toString());
    }

    /** "Fire Aurora", or "Aurora from Northern Lights". */
    @NonNull
    static String addPart(@NonNull VisLabSession s, @NonNull VisLabEdit e, @NonNull JsonObject look, @NonNull String line) throws ActionError {
        String want = line.trim();
        List<String> names = new ArrayList<>();
        for (VisPart p : s.shelf()) {
            if (p.name.equalsIgnoreCase(want)) return e.addPart(look, p.layer, p.name);
            names.add(p.name);
        }
        int from = want.toLowerCase(Locale.ROOT).lastIndexOf(" from ");
        if (from > 0) return e.addPart(look, e.part(VisLabActions.look(s, want.substring(from + 6)), want.substring(0, from)), null);
        throw new ActionError("No saved part is called “" + want + "”." + (names.isEmpty() ? "" : " There are: " + String.join(", ", names) + ".")
                + " For a layer of another look: \"<layer> from <look>\".");
    }

    private static ActionResult savePart(AppCtx ctx, Args a) throws ActionError {
        VisLabSession s = VisLabActions.session(ctx);
        JsonObject look = VisLabActions.look(s, a.str("look"));
        JsonObject layer = VisLabActions.edit(s).part(look, a.str("layer"));
        String from = VisLabEdit.str(look, "name"), own = VisLabEdit.str(layer, "name");
        String name = a.has("name") ? a.str("name").trim() : (own.isEmpty() ? VisLabEdit.str(layer, "type") : own) + " (" + from + ")";
        for (VisPart p : s.shelf()) if (p.name.equalsIgnoreCase(name)) throw new ActionError("There's a part called “" + p.name + "” already: another name?");
        try {
            String rel = s.keepPart(layer, name, from);
            AppUndo.did("part “" + name + "”", () -> s.hasPart(rel) ? "there" : "gone", () -> {
                s.dropPart(rel, name);
                return "The part “" + name + "” is off the shelf again.";
            });
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("The part couldn't be saved", e));
        }
        return ActionResult.changed("“" + name + "” is on the parts shelf.", new ArrayList<>());
    }

    private static final Pattern TITLE = Pattern.compile("(?is)^\\s*(.+?)\\s*\\.\\s*title\\s*[=:]\\s*(.+)\\s+in\\s+(.+?)\\s*$");

    /** "Logo.title = SUMMER in Neon Sign": a picture layer wears words in a TitleScreen look; null when the line is another one. */
    @Nullable
    static String title(@NonNull AppCtx ctx, @NonNull VisLabEdit e, @NonNull JsonObject look, @NonNull String line) throws ActionError {
        Matcher m = TITLE.matcher(line);
        if (!m.matches()) return null;
        cc.joycreator.textlab.TextLookShelf.Item it = TextLabMoreActions.shelfLook(ctx.app, m.group(3));
        String words = m.group(2).trim().replaceAll("^[\"“]|[\"”]$", "");
        return e.picture(look, m.group(1), WordsPicture.ref(words, cc.joycreator.textlab.TitleLook.of(it.key, it.name, it.look.toString())), "shows “" + words + "” in " + it.name);
    }

    // ── what plays ──

    private static final String LISTENS = "\\b(mic|mike|microphone|listen|hear (me|us|the room)|my voice|my singing|to (me|us) (sing|play|talk))\\b";

    private static ActionResult play(AppCtx ctx, Args a) throws ActionError {
        VisLabHands.Play p = VisLabHands.Play.valueOf(a.str("do").toUpperCase(Locale.ROOT));
        if (p == VisLabHands.Play.MICROPHONE && (!PersonSaid.asked(LISTENS) || PersonSaid.asked("\\b(stop|don't|do not|off|never)\\b"))) {
            throw new ActionError("Only you can turn the microphone on: ask for it in your own words, or tap it at the bottom of MusicScape.");
        }
        try {
            String said = VisLabHands.play(ctx.app, p);
            if (p != VisLabHands.Play.PAUSE) ctx.route = "room";
            return ActionResult.changed(said, new ArrayList<>());
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "MusicScape couldn't do that."));
        }
    }

    private static ActionResult toStudio(AppCtx ctx, Args a) throws ActionError {
        VisLabSession s = VisLabActions.session(ctx);
        JsonObject look = VisLabActions.look(s, a.str("look"));
        s.flush();                                                // (the look as it is now)
        String name = VisLabEdit.str(look, "name");
        return SentToStudio.go(ctx, a.str("project"), name, "MusicScape look “" + name + "”",
                RoomSend.look(VisLabEdit.str(look, "id"), RoomSend.brand(ctx.app), VisLabHands.song(ctx.app)));
    }
}
