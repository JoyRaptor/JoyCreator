package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;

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
    private static final long TITLE_MS = 5000L;

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("add_vislab_look", "Bring a VisLab look into this project")
                .help("Adds a NEW visualizer drawn by a VisLab look (vislab_looks lists them), moving with this project's"
                        + " sound. It reads the song playing at \"at\" (else the first song, else a"
                        + " video clip you can hear there); give sound to choose. It runs from \"at\" (default: the sound's"
                        + " start) to the end of that sound; a visualizer gets its own row. Change it afterwards with set_visualizer_look.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT)
                .where("VisLab › Send to Studio")
                .text("look", true, "The VisLab look, by name or id")
                .time("at", false, "Where it starts on the timeline, in milliseconds", 0.0, null)
                .id("sound", "audio clip", false, "Which sound it moves with: a song's or a clip's id")
                .build(), RoomSendActions::addLook);

        r.add(ActionSpec.of("add_textlab_title", "Bring a TextLab title into this project")
                .help("Adds a NEW title wearing a TextLab look (textlab_looks lists them) with the words given, centred, on"
                        + " its own lane on top, for five seconds from \"at\" (or \"seconds\"). Change its words with"
                        + " set_text_words and its look with set_title_look.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT)
                .where("TextLab › Send to Studio")
                .text("look", true, "The TextLab look, by name")
                .text("words", true, "What the title says")
                .time("at", false, "Where it starts on the timeline, in milliseconds", 0.0, null)
                .number("seconds", false, "How long it stays, 0.5 to 60 (default 5)", 0.5, 60.0)
                .build(), RoomSendActions::addTitle);
    }

    // ── VisLab ───────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult addLook(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        String[] vis = VisualizerActions.visLook(ctx, a.str("look"));   // {id or null, name}
        if (vis[0] == null) throw new ActionError("Name a VisLab look to bring in (vislab_looks lists them).");
        Timeline tl = ctx.project.getTimeline();
        Long atArg = a.has("at") ? a.whole("at") : null;
        Sound s = a.has("sound") ? soundById(tl, a.str("sound")) : soundAt(tl, atArg == null ? 0L : atArg);
        if (s == null) {
            throw new ActionError("A VisLab look moves with sound, and this project has nothing to hear yet. Add a song first.");
        }
        long start = atArg == null ? s.start : Math.max(s.start, Math.min(atArg, s.end - 100));
        WaveformOverlayInstance wo = new WaveformOverlayInstance("spectrum_mirror");
        wo.setAudioSourceRef(s.id);
        wo.setTimeRange(start, s.end);
        // As the music-visualiser template places a look: across the frame, a little below the middle.
        wo.setCenter(0.5f, 0.68f);
        wo.setSize(1.0f, 0.6f);
        wo.setVisLook(vis[0]);
        tl.addWaveformOverlay(wo);
        return ActionResult.changed("Brought the VisLab look “" + vis[1] + "” in as a new visualizer from "
                + StudioCtx.clock(start) + " to " + StudioCtx.clock(s.end) + ", moving with " + s.name + " (a visualizer has its own row).",
                java.util.Collections.singletonList(wo.getId()));
    }

    /** Something audible: its id, where it sits on the timeline and how to name it. */
    private static final class Sound {
        final String id, name;
        final long start, end;

        Sound(String id, String name, long start, long end) {
            this.id = id;
            this.name = name;
            this.start = start;
            this.end = end;
        }
    }

    @Nullable
    private static Sound soundById(@NonNull Timeline tl, @NonNull String id) throws ActionError {
        for (AudioClip ac : tl.getAudioClips()) if (ac != null && ac.getId().equals(id)) return song(ac);
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (!c.getId().equals(id)) continue;
            if (c.isImageClip() || c.isAudioMuted()) throw new ActionError("That clip has no sound to move with.");
            return clip(tl, i);
        }
        throw new ActionError("No song or clip has the id " + id + ".");
    }

    /** As Studio's visualizer button: the song under the moment, else the first song, else a clip you can hear there. */
    @Nullable
    private static Sound soundAt(@NonNull Timeline tl, long at) {
        AudioClip first = null;
        for (AudioClip ac : tl.getAudioClips()) {
            if (ac == null) continue;
            if (first == null) first = ac;
            if (at >= ac.getOffsetMs() && at < ac.getEndOnTimelineMs()) return song(ac);
        }
        if (first != null) return song(first);
        Sound any = null;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (c.isImageClip() || c.isAudioMuted()) continue;
            Sound s = clip(tl, i);
            if (at >= s.start && at < s.end) return s;
            if (any == null) any = s;
        }
        return any;
    }

    private static Sound song(@NonNull AudioClip ac) {
        String label = ac.getLabel();
        String name = label == null || label.trim().isEmpty() ? "the song" : "“" + label.trim() + "”";
        return new Sound(ac.getId(), name, ac.getOffsetMs(), ac.getEndOnTimelineMs());
    }

    private static Sound clip(@NonNull Timeline tl, int i) {
        Clip c = tl.getClip(i);
        long start = tl.getClipStartMs(i);
        long dur = c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
        return new Sound(c.getId(), "clip " + (i + 1) + "'s sound", start, start + dur);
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
        Timeline tl = ctx.project.getTimeline();
        // White as a literal, as Studio's new text: the colour is burned into the video, never a UI token.
        TextOverlayItem item = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, 0.10f, 0f);
        item.setTextLook(cc.joycreator.textlab.TitleLook.of(found.key, found.name, found.look.toString()));
        item.setTimeRange(at, at + len);
        item.setLayerId(newTopLane(tl, "Title " + found.name));
        tl.addTextOverlay(item);
        return ActionResult.changed("Brought “" + shorten(words) + "” in as a new title wearing the TextLab look "
                + found.name + ", from " + StudioCtx.clock(at) + " to " + StudioCtx.clock(at + len) + ", on its own lane on top.",
                java.util.Collections.singletonList(item.getId()));
    }

    // ── shared ───────────────────────────────────────────────────────────────

    /** A new lane above everything (as placing a picture), so the arrival covers nothing and moves nothing. */
    @NonNull
    private static String newTopLane(@NonNull Timeline tl, @NonNull String name) {
        int top = SourcesActions.topLayerZIndex(tl) + 1;
        String id = tl.createLayerTrack(TrackKind.LAYER, name);
        tl.getOrCreateTrackFlags(id).zIndex = top;
        return id;
    }

    @NonNull
    private static String shorten(@NonNull String s) {
        String w = s.replace('\n', ' ');
        return w.length() > 30 ? w.substring(0, 30) + "…" : w;
    }
}
