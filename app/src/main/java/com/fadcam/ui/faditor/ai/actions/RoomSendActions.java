package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.roomsend.RoomLanding;

/**
 * FX1-c (12-10): the landing half of "VisLab / TextLab → Studio". Whatever the owner picks for the button and Joybot's
 * show (tasks/design/UI-Joybot-pairing-flight-sends-options.html, section C), the thing arrives the same way: a VisLab
 * look becomes a NEW visualizer drawn by that look, moving with the project's sound; a TextLab look becomes a NEW title
 * wearing it. The title lands on its own lane on top, as a placed picture does (a visualizer always has its own row), so nothing
 * already there is covered or moved.
 */
final class RoomSendActions {
    private RoomSendActions() { }

    private static final String FAMILY = "rooms to studio";
    /** As Studio's new text (FaditorEditorActivity: five seconds from the playhead) and a placed picture. */
    private static final long TITLE_MS = RoomLanding.TITLE_MS;

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("add_vislab_look", "Bring a MusicScape look into this project")
                .help("Adds a NEW visualizer drawn by a MusicScape look (vislab_looks lists them), moving with this project's"
                        + " sound. It reads the song playing at \"at\" (else the first song, else a"
                        + " video clip you can hear there); give sound to choose. It runs from \"at\" (default: the sound's"
                        + " start) to the end of that sound; a visualizer gets its own row. Change it afterwards with set_visualizer_look.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT)
                .where("MusicScape › Send to Studio")
                .text("look", true, "The MusicScape look, by name or id")
                .time("at", false, "Where it starts on the timeline, in milliseconds", 0.0, null)
                .id("sound", "audio clip", false, "Which sound it moves with: a song's or a clip's id")
                .build(), RoomSendActions::addLook);

        r.add(ActionSpec.of("add_textlab_title", "Bring a TitleScreen title into this project")
                .help("Adds a NEW title wearing a TitleScreen look (textlab_looks lists them) with the words given, centred, on"
                        + " its own lane on top, for five seconds from \"at\" (longer for a look that writes the words slowly; or \"seconds\"). Change its words with"
                        + " set_text_words and its look with set_title_look.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT)
                .where("TitleScreen › Send to Studio")
                .text("look", true, "The TitleScreen look, by name")
                .text("words", true, "What the title says")
                .time("at", false, "Where it starts on the timeline, in milliseconds", 0.0, null)
                .number("seconds", false, "How long it stays, 0.5 to 60 (default 5, or as long as the look takes to write the words)", 0.5, 60.0)
                .build(), RoomSendActions::addTitle);
    }

    // ── VisLab ───────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult addLook(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        String[] vis = VisualizerActions.visLook(ctx, a.str("look"));   // {id or null, name}
        if (vis[0] == null) throw new ActionError("Name a MusicScape look to bring in (vislab_looks lists them).");
        Timeline tl = ctx.project.getTimeline();
        Long atArg = a.has("at") ? a.whole("at") : null;
        RoomLanding.Sound s;
        try {
            if (a.has("sound")) {
                s = RoomLanding.soundById(tl, a.str("sound"));
                if (s == null) throw new ActionError("No song or clip has the id " + a.str("sound") + ".");
            } else s = RoomLanding.soundAt(tl, atArg == null ? 0L : atArg);
        } catch (IllegalArgumentException e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "That can't be sent there."));
        }
        if (s == null) {
            throw new ActionError("A MusicScape look moves with sound, and this project has nothing to hear yet. Add a song first.");
        }
        WaveformOverlayInstance wo = RoomLanding.addLook(ctx.project, vis[0], s, atArg);
        wo.setVisBrand(com.fadcam.ui.faditor.roomsend.RoomSend.brand(ctx.app));   // as the room's Use in Studio sends it
        return ActionResult.changed("Brought the MusicScape look “" + vis[1] + "” in as a new visualizer from "
                + StudioCtx.clock(wo.getStartMs()) + " to " + StudioCtx.clock(wo.getEndMs()) + ", moving with " + s.name
                + " (a visualizer has its own row).", java.util.Collections.singletonList(wo.getId()));
    }

    // ── TextLab ──────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult addTitle(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        String words = a.str("words") == null ? "" : a.str("words").trim();
        if (words.isEmpty()) throw new ActionError("Say what the title should say (words).");
        cc.joycreator.textlab.TextLookShelf.Item found = TextLookActions.shelfLook(ctx, a.str("look").trim());
        long at = a.has("at") ? a.whole("at") : 0L;
        long len = TITLE_MS;
        if (a.has("seconds")) {
            Double sv = a.num("seconds");
            if (sv != null) len = Math.round(sv * 1000);
        }
        cc.joycreator.textlab.TitleLook look = cc.joycreator.textlab.TitleLook.of(found.key, found.name, found.look.toString());
        if (!a.has("seconds")) len = RoomLanding.titleMs(ctx.project.getTimeline(), look, words, at);
        TextOverlayItem item = RoomLanding.addTitle(ctx.project, look, words, at, len,
                com.fadcam.ui.faditor.roomsend.RoomSend.titleSize(ctx.app, ctx.project, look, words));
        return ActionResult.changed("Brought “" + shorten(words) + "” in as a new title wearing the TitleScreen look "
                + found.name + ", from " + StudioCtx.clock(at) + " to " + StudioCtx.clock(at + len) + ", on its own lane on top.",
                java.util.Collections.singletonList(item.getId()));
    }

    // ── shared ───────────────────────────────────────────────────────────────

    @NonNull
    private static String shorten(@NonNull String s) {
        String w = s.replace('\n', ' ');
        return w.length() > 30 ? w.substring(0, 30) + "…" : w;
    }
}
