package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.transcript.CaptionStyle;
import com.fadcam.ui.faditor.transcript.CaptionStyleStore;
import com.fadcam.ui.faditor.transcript.NamedTranscript;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** R-ST4: the caption drawer's tracks and its saved styles by talking. How a track looks is {@link CaptionActions}. */
final class CaptionTrackActions {
    private static final String FAMILY = "captions";
    private static final String TRACK = "The track: its number (1 is the first) or its name";

    private CaptionTrackActions() { }

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("set_caption_track", "Add or change a caption track")
                .help("A clip or sound can show up to 3 caption tracks at once, each with its own transcript (two languages, two people)."
                        + " Without track a new one is added, above those that are there. With track only what is given changes. How it looks"
                        + " and where it sits: set_caption_look. The words come from a transcript: add_transcript or generate_transcript first.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Captions › the tracks along the top")
                .id("on", "any", true, "The clip or sound: its name or id")
                .text("track", false, TRACK)
                .text("transcript", false, "Which transcript it shows: its name or number (transcript_version lists them). A new track takes the"
                        + " one in use when left out")
                .text("name", false, "What the track is called")
                .flag("visible", false, "Show or hide it")
                .build(), CaptionTrackActions::set);
        r.add(ActionSpec.of("delete_caption_track", "Delete a caption track")
                .help("The transcript stays. To only hide it, use set_caption_track with visible=false.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Captions › hold a track")
                .id("on", "any", true, "The clip or sound: its name or id")
                .text("track", true, TRACK)
                .build(), CaptionTrackActions::delete);
        r.add(ActionSpec.of("save_caption_style", "Save a caption style")
                .help("Keeps the look of a caption track under a name, for any project; the track wears it from then on.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Captions › Style › Save")
                .id("on", "any", true, "The clip or sound whose captions look right")
                .text("track", false, TRACK + ". Needed when there are several")
                .text("name", true, "The style's name")
                .build(), CaptionTrackActions::save);
        r.add(ActionSpec.of("delete_caption_style", "Delete a saved caption style")
                .help("A style the person saved, gone from every project; captions that wear it fall back to Pop. It can't be undone.")
                .wing("STUDIO", FAMILY).effect(Effect.DESTRUCTIVE).where("Studio › Captions › Style › Delete")
                .text("name", true, "The saved style's name")
                .flag("sure", false, "true only when the person said yes to this very question")
                .build(), CaptionTrackActions::deleteStyle);
    }

    private static CaptionOwner owner(StudioCtx ctx, Args a) throws ActionError {
        CaptionOwner c = CaptionActions.find(CaptionOwner.all(ctx.project), a.str("on").trim());
        String locked = ItemLocks.lockedName(ctx.project.getTimeline(), c.id);
        if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        return c;
    }

    private static int track(CaptionOwner c, String ref) throws ActionError {
        String r = ref.trim();
        for (int i = 0; i < c.tracks.size(); i++) if (c.tracks.get(i).label.trim().equalsIgnoreCase(r)) return i;
        if (r.matches("[1-9]") && Integer.parseInt(r) <= c.tracks.size()) return Integer.parseInt(r) - 1;
        if (c.tracks.isEmpty()) throw new ActionError(c.label() + " has no caption tracks yet.");
        throw new ActionError("There is no caption track “" + r + "” on " + c.label() + ". They are: " + listed(c) + ".");
    }

    private static String listed(CaptionOwner c) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < c.tracks.size(); i++) {
            Clip.CaptionBinding t = c.tracks.get(i);
            b.append(i > 0 ? ", " : "").append(i + 1).append(" “").append(t.label).append('”');
            for (NamedTranscript n : c.transcripts()) if (n.id.equals(t.transcriptId)) b.append(" with ").append(n.label);
            if (!t.enabled) b.append(" (hidden)");
        }
        return b.toString();
    }

    private static ActionResult set(StudioCtx ctx, Args a) throws ActionError {
        CaptionOwner c = owner(ctx, a);
        boolean fresh = !a.has("track");
        String name = a.str("name");
        Boolean shown = a.bool("visible");
        List<NamedTranscript> said = c.transcripts();
        if (said.isEmpty()) throw new ActionError(c.label() + " has no transcript yet, so there are no words to show. Make one first with generate_transcript.");
        NamedTranscript words = a.has("transcript") ? WordActions.pick(FxThing.find(ctx, c.id, FxThing.CLIP | FxThing.SOUND, false), a.str("transcript")) : null;
        if (fresh && words == null) words = said.get(Math.max(0, Math.min(said.size() - 1, c.activeTranscript())));
        Clip.CaptionBinding t;
        boolean changed = fresh;
        Clip.CaptionBinding waiting = fresh ? waiting(c, words) : null;
        if (waiting != null) {
            t = waiting;
            t.enabled = !Boolean.FALSE.equals(shown);
            if (name != null) t.label = name.trim();
        } else if (fresh) {
            if (c.tracks.size() >= Clip.MAX_CAPTION_BINDINGS) {
                throw new ActionError(c.label() + " has " + Clip.MAX_CAPTION_BINDINGS + " caption tracks, the most there can be: " + listed(c) + ".");
            }
            // As the drawer's New track: above the highest one there is.
            float y = c.o instanceof Clip ? 0.82f : 0.70f;
            for (int i = 0; i < c.tracks.size(); i++) y = i == 0 ? c.tracks.get(i).centerY : Math.min(y, c.tracks.get(i).centerY);
            if (!c.tracks.isEmpty()) y = Math.max(0.12f, y - 0.12f);
            t = new Clip.CaptionBinding(words.id, "pop", !Boolean.FALSE.equals(shown), 0.5f, y, 0.06f, name == null ? "Track " + (c.tracks.size() + 1) : name.trim());
            c.tracks.add(t);
        } else {
            if (words == null && name == null && shown == null) throw new ActionError("What should change: its transcript, its name, or whether it shows?");
            t = c.tracks.get(track(c, a.str("track")));
            if (words != null) { changed |= !words.id.equals(t.transcriptId); t.transcriptId = words.id; }
            if (name != null) { changed |= !name.trim().equals(t.label); t.label = name.trim(); }
            if (shown != null) { changed |= shown != t.enabled; t.enabled = shown; }
        }
        if (!changed) return ActionResult.unchanged("It is like that already: " + listed(c) + ".");
        c.done();
        HisLog.words(fresh ? "caption track" : "caption change", fresh ? t.label : c.name, fresh ? c.id + "/" + t.label : c.id);
        return ActionResult.changed((fresh ? "Added the caption track “" + t.label + "” to " : "Changed the caption track “" + t.label + "” of ") + c.label() + ".",
                Collections.singletonList(c.id)).withDetail("Tracks: " + listed(c) + ".");
    }

    /** Every clip with a transcript is given a hidden track for it when its project is opened: that one is shown, not a second one made. */
    private static Clip.CaptionBinding waiting(CaptionOwner c, NamedTranscript words) {
        return c.tracks.size() == 1 && !c.tracks.get(0).enabled && words.id.equals(c.tracks.get(0).transcriptId) ? c.tracks.get(0) : null;
    }

    private static ActionResult delete(StudioCtx ctx, Args a) throws ActionError {
        CaptionOwner c = owner(ctx, a);
        Clip.CaptionBinding t = c.tracks.remove(track(c, a.str("track")));
        c.done();
        HisLog.words("caption track delete", t.label, c.id);
        return ActionResult.changed("Deleted the caption track “" + t.label + "” of " + c.label() + "; its transcript is still there."
                + (c.tracks.isEmpty() ? "" : " Left: " + listed(c) + "."), Collections.singletonList(c.id));
    }

    // ── saved styles: kept by the app, for every project ──

    private static ActionResult save(StudioCtx ctx, Args a) throws ActionError {
        CaptionStyleStore.ensureInit(ctx.app);
        CaptionOwner c = owner(ctx, a);
        if (c.tracks.isEmpty()) throw new ActionError(c.label() + " has no captions, so there is no look to keep.");
        List<Clip.CaptionBinding> shown = new ArrayList<>();
        for (Clip.CaptionBinding b : c.tracks) if (b.enabled) shown.add(b);
        if (!a.has("track") && shown.size() != 1 && c.tracks.size() > 1) throw new ActionError("Which track's look? They are: " + listed(c) + ".");
        Clip.CaptionBinding t = a.has("track") ? c.tracks.get(track(c, a.str("track"))) : shown.size() == 1 ? shown.get(0) : c.tracks.get(0);
        String name = a.str("name").trim();
        for (CaptionStyle s : CaptionStyle.presets()) if (s.label.equalsIgnoreCase(name)) throw taken(name);
        for (CaptionStyle s : CaptionStyleStore.listed()) if (s.label.equalsIgnoreCase(name)) throw taken(name);
        String id = "custom_" + UUID.randomUUID().toString().substring(0, 8);
        CaptionStyleStore.put(CaptionStyle.byId(t.styleId).copyAs(id, name));
        t.styleId = id;
        c.done();
        HisLog.words("caption change", c.name, c.id);
        return ActionResult.changed("Saved the caption style “" + name + "”. It is there for every project, and the captions of " + c.label() + " wear it.",
                Collections.singletonList(c.id)).withDetail("Undo takes it off these captions; the saved style stays.");
    }

    private static ActionError taken(String name) {
        return new ActionError("There is a caption style called “" + name + "” already. Ask for another name.");
    }

    private static ActionResult deleteStyle(StudioCtx ctx, Args a) throws ActionError {
        CaptionStyleStore.ensureInit(ctx.app);
        String id = CaptionActions.styleId(a.str("name")), name = CaptionActions.styleLabel(id);
        if (!id.startsWith("custom_")) throw new ActionError("“" + name + "” isn't one they saved, so it can't be deleted.");
        if (!Boolean.TRUE.equals(a.bool("sure"))) {
            throw new ActionError("Ask first, and stop: “" + name + "” goes for every project, captions that wear it fall back to Pop, and it can't be undone."
                    + " Call again with sure=true only if they say yes.");
        }
        CaptionStyleStore.delete(id);
        return ActionResult.unchanged("Deleted the saved caption style “" + name + "”.");
    }
}
