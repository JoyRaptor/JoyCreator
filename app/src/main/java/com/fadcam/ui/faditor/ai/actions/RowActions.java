package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackFlags;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.tools.SnapSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * R-ST7: the timeline's rows, as their headers and the menu a long press on one opens: hide, lock, mute, hear only one, up and
 * down, delete; and the project's own ways of working: gap or close up, the true order of layers, its name.
 */
final class RowActions {
    private RowActions() { }

    private static final String FAMILY = "organise", MAIN = "master";
    private static final String ROW = "Which row: \"main\" for the film clips, \"top\", \"bottom\", its id from list_rows, or the id or name of anything on it";
    private static final List<String> WAYS = Arrays.asList("UP", "DOWN", "TOP", "BOTTOM"), CUTS = Arrays.asList("CLOSE_UP", "LEAVE_GAP"),
            KINDS = Arrays.asList("VIDEO", "TEXT", "SPRITE", "ADJUSTMENT", "AUDIO"),
            SNAPS = Arrays.asList("TIMELINE_EDGES", "BEATS", "CANVAS", "OBJECTS", "ROTATION"), REACH = Arrays.asList("GENTLE", "NORMAL", "STRONG");

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("list_rows", "Read the rows of the timeline")
                .help("Every row from top to bottom: its id, what is on it, and whether it is hidden, locked or muted. Also what a"
                        + " deleted film clip leaves behind (gap mode) and the order layers are drawn in.")
                .wing("STUDIO", FAMILY).effect(Effect.READ).where("Studio › the timeline's rows")
                .build(), RowActions::list);
        r.add(ActionSpec.of("set_row", "Hide, lock or mute a whole row")
                .help("A whole row at once: everything on it. For one thing on it use set_layer_flags. The main row can be muted or locked,"
                        + " not hidden. Send only what should change.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › the eye, lock and speaker at the start of a row")
                .id("row", "row", true, ROW)
                .flag("hidden", false, "true hides everything on it, false shows it again")
                .flag("locked", false, "true locks it, false unlocks it")
                .flag("muted", false, "true silences it, false lets it be heard")
                .build(), RowActions::set);
        r.add(ActionSpec.of("hear_rows", "Hear only one row, or all")
                .help("Solo: mutes every other row with sound, in the preview and the export. Without a row, all rows are heard again.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › hold the start of a row › Solo")
                .id("row", "row", false, ROW + ". Leave it out to hear all rows")
                .build(), RowActions::hear);
        r.add(ActionSpec.of("add_row", "Add an empty row")
                .help("A new empty row on top of its kind, for the person to put things on. Actions that add a layer make their own row when they need one.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › hold the start of a row › New layer")
                .choice("kind", true, "What goes on it", KINDS)
                .build(), RowActions::add);
        r.add(ActionSpec.of("move_row", "Move a whole row up or down")
                .help("A row higher up is drawn over the ones below it. Sound rows move among themselves. The main row stays.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › hold the start of a row › Move up / Move down")
                .id("row", "row", true, ROW)
                .choice("to", true, "One row UP or DOWN, or all the way: TOP, BOTTOM", WAYS)
                .build(), RowActions::move);
        r.add(ActionSpec.of("delete_row", "Delete a row")
                .help("Deletes a row the person added. What is on it is kept: it moves to the ordinary row of its kind. Say \"empty\" to"
                        + " take away all empty rows (tidy up).")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › hold the start of a row › Delete layer")
                .id("row", "row", true, ROW + ", or \"empty\" for all empty rows")
                .build(), RowActions::delete);
        r.add(ActionSpec.of("set_project_options", "Rename the project, gap mode, true layer order")
                .help("The project itself. deleting: CLOSE_UP moves later clips up when a film clip is deleted with the bin, LEAVE_GAP"
                        + " leaves black in its place. trueOrder: layers are drawn exactly in the order of their rows. Send only what should change.")
                .wing("STUDIO", "care").effect(Effect.EDIT).where("Studio › the project's name; the ripple button; Settings › Layer order")
                .text("name", false, "The project's new name")
                .choice("deleting", false, "What deleting a film clip leaves", CUTS)
                .flag("trueOrder", false, "true draws layers in the true order of their rows")
                .build(), RowActions::options);
        r.add(ActionSpec.of("set_snapping", "Turn snapping on or off")
                .help("The magnet: whether things catch on edges, beats, the middle of the picture, each other and whole angles while the"
                        + " person drags them. Without what: everything at once. It is how this phone works, for every project. Send only what should change.")
                .wing("STUDIO", "care").effect(Effect.EDIT).where("Studio › the magnet (hold it for its settings)")
                .flag("on", false, "true to snap, false not to")
                .choice("what", false, "Only this kind", SNAPS)
                .choice("strength", false, "How far it reaches (not for BEATS)", REACH)
                .number("angle", false, "Turning catches every 5, 15, 45 or 90 degrees", 5.0, 90.0)
                .build(), RowActions::snapping);
    }

    // ── reading ──

    /** A row and the band it is in: rows with a picture, or rows of sound only. */
    private static final class Row {
        final Track track;
        final List<Track> band;

        Row(Track track, List<Track> band) { this.track = track; this.band = band; }

        String id() { return track.getId(); }
        boolean main() { return MAIN.equals(id()); }
    }

    private static List<Row> rows(@NonNull Timeline tl) {
        List<Row> all = new ArrayList<>();
        List<Track> seen = tl.getVisualBand(), heard = tl.getAudioTracks();
        for (Track t : seen) all.add(new Row(t, seen));
        all.add(new Row(tl.getMasterTrack(), Collections.emptyList()));
        for (Track t : heard) all.add(new Row(t, heard));
        return all;
    }

    private static ActionResult list(StudioCtx ctx, Args a) {
        Timeline tl = ctx.project.getTimeline();
        StringBuilder b = new StringBuilder("Rows, top to bottom:");
        int n = 0;
        for (Row r : rows(tl)) {
            b.append('\n').append(++n).append(". ").append(words(tl, r)).append(" (id ").append(r.main() ? "main" : r.id()).append(')');
            Track t = r.track;
            if (t.isHidden()) b.append(", hidden");
            if (t.isLocked()) b.append(", locked");
            if (muted(tl, r)) b.append(", muted");
            if (t.isEmpty() && !r.main()) b.append(", empty");
        }
        b.append("\nDeleting a film clip with the bin ").append("gap".equals(tl.getRippleMode()) ? "leaves a black gap." : "closes the gap.");
        b.append("\nTrue layer order is ").append(ctx.project.isTrueLayerOrder() ? "on." : "off.");
        return ActionResult.unchanged(b.toString());
    }

    /** What a person would call it: by what is on it. Rows have no names on screen. */
    private static String words(Timeline tl, Row r) {
        if (r.main()) return "the main row";
        List<String> on = new ArrayList<>();
        for (TimedItem i : r.track.getItems()) on.add(called(i));
        String kind = r.track.getKind() == TrackKind.AUDIO ? "sound row" : "row";
        if (on.isEmpty()) return "an empty " + kind;
        String first = String.join(", ", on.subList(0, Math.min(3, on.size())));
        return "the " + kind + " with " + first + (on.size() > 3 ? " and " + (on.size() - 3) + " more" : "");
    }

    private static String called(TimedItem i) {
        TextOverlayItem t = i.getTextOverlay();
        String w = null, kind = "a layer";
        if (t != null) {
            w = t.isImage() ? t.getName() : t.getText();
            kind = t.isImage() ? "a picture" : "a title";
        } else if (i.getAudioClip() != null) { w = i.getAudioClip().getLabel(); kind = "a sound"; }
        else if (i.getClip() != null) { w = i.getClip().getName() != null ? i.getClip().getName() : i.getClip().getDisplayName(); kind = "a video"; }
        else if (i.getSprite() != null) kind = "a sprite";
        if (w == null || w.trim().isEmpty()) return kind;
        w = w.replace('\n', ' ').trim();
        return "“" + (w.length() > 24 ? w.substring(0, 24) + "…" : w) + "”";
    }

    private static Row find(Timeline tl, String ref) throws ActionError {
        String want = ref.trim(), low = want.toLowerCase(Locale.ROOT);
        List<Row> all = rows(tl);
        if (low.equals("main") || low.equals(MAIN) || low.equals("main row") || low.equals("film")) for (Row r : all) if (r.main()) return r;
        if (low.equals("top")) return all.get(0);
        if (low.equals("bottom")) return all.get(all.size() - 1);
        for (Row r : all) if (r.id().equals(want)) return r;
        for (Row r : all) for (TimedItem i : r.track.getItems()) if (holds(i, want)) return r;
        List<Row> hit = new ArrayList<>();
        for (Row r : all) for (TimedItem i : r.track.getItems()) if (!low.isEmpty() && name(i).contains(low)) { hit.add(r); break; }
        if (hit.size() == 1) return hit.get(0);
        if (hit.isEmpty()) throw new ActionError("No row has “" + want + "” on it. Read them with list_rows.");
        List<String> l = new ArrayList<>();
        for (Row r : hit) l.add(words(tl, r) + " (id " + (r.main() ? "main" : r.id()) + ")");
        throw new ActionError("“" + want + "” is on more than one row: " + String.join("; ", l) + ". Ask which one, or use its id.");
    }

    private static boolean holds(TimedItem i, String id) {
        return id.equals(i.getId()) || i.getClip() != null && id.equals(i.getClip().getId())
                || i.getTextOverlay() != null && id.equals(i.getTextOverlay().getId())
                || i.getAudioClip() != null && id.equals(i.getAudioClip().getId());
    }

    private static String name(TimedItem i) { return called(i).toLowerCase(Locale.ROOT); }

    // ── hide, lock, mute ──

    /** The main row's sound is muted clip by clip, as the Studio does it. */
    private static boolean muted(Timeline tl, Row r) {
        if (!r.main()) return r.track.isMuted();
        boolean any = false;
        for (Clip c : tl.getClips()) {
            if (c.isImageClip()) continue;
            if (!c.isAudioMuted()) return false;
            any = true;
        }
        return any;
    }

    private static boolean mute(Timeline tl, Row r, boolean on) {
        if (muted(tl, r) == on) return false;
        if (r.main()) { for (Clip c : tl.getClips()) if (!c.isImageClip()) c.setAudioMuted(on); }
        else tl.getOrCreateTrackFlags(r.id()).muted = on;
        return true;
    }

    private static boolean sounds(Row r) {
        if (r.main() || r.track.getKind() == TrackKind.AUDIO) return true;
        for (TimedItem i : r.track.getItems()) {
            Clip c = i.getClip();
            if (i.getAudioClip() != null || c != null && c.isOverlayClip() && c.isOverlayAudioEnabled()) return true;
        }
        return false;
    }

    private static ActionResult set(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        Row r = find(tl, a.str("row"));
        String what = words(tl, r);
        Boolean hidden = a.bool("hidden"), locked = a.bool("locked"), muted = a.bool("muted");
        if (hidden == null && locked == null && muted == null) throw new ActionError("Say whether it should be hidden, locked or muted.");
        if (hidden != null && r.main()) throw new ActionError("The main row can't be hidden: it is the film itself. Nothing changed.");
        if (muted != null && !sounds(r)) throw new ActionError(cap(what) + " has no sound on it. Nothing changed.");
        if (Boolean.FALSE.equals(locked) && r.track.isLocked() && !PersonSaid.asked("\\bunlock") && !PersonSaid.yesTo("unlock")) {
            throw new ActionError("Waiting for your OK to unlock it.\nNot done: " + what + " is locked and only the person can unlock it."
                    + " Ask them whether to unlock it and stop; unlock it only if they say so.");
        }
        List<String> now = new ArrayList<>();
        boolean changed = false;
        TrackFlags f = tl.getOrCreateTrackFlags(r.id());
        if (hidden != null) { changed |= f.hidden != hidden; f.hidden = hidden; now.add(hidden ? "hidden" : "shown"); }
        if (locked != null) { changed |= f.locked != locked; f.locked = locked; now.add(locked ? "locked" : "unlocked"); }
        if (muted != null) { changed |= mute(tl, r, muted); now.add(muted ? "muted" : "heard again"); }
        tl.pruneDefaultTrackFlags();
        String state = String.join(" and ", now);
        if (!changed) return ActionResult.unchanged(cap(what) + " is " + state + " already.");
        String one = now.size() > 1 ? "row change" : hidden != null ? hidden ? "hidden row" : "shown row" : locked != null ? locked ? "locked row" : "unlocked row" : muted ? "muted row" : "unmuted row";
        HisLog.words(one, "", r.id());
        return ActionResult.changed(cap(what) + " is " + state + ".", ids(r));
    }

    private static ActionResult hear(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        Row only = a.has("row") ? find(tl, a.str("row")) : null;
        if (only != null && !sounds(only)) throw new ActionError(cap(words(tl, only)) + " has no sound on it. Nothing changed.");
        int n = 0;
        for (Row r : rows(tl)) if (sounds(r) && mute(tl, r, only != null && !r.id().equals(only.id()))) n++;
        tl.pruneDefaultTrackFlags();
        if (n > 0) HisLog.words(only == null ? "unmuted rows" : "solo row", "", only == null ? "rows" : only.id());
        if (only == null) return n == 0 ? ActionResult.unchanged("Every row is heard already.") : ActionResult.changed("Every row is heard again.", Collections.emptyList());
        String what = words(tl, only);
        if (n == 0) return ActionResult.unchanged("Only " + what + " is heard already.");
        return ActionResult.changed("Only " + what + " is heard now; the other rows are muted, in the export too. hear_rows without a row brings them all back.", ids(only));
    }

    // ── order, delete ──

    private static ActionResult move(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        Row r = find(tl, a.str("row"));
        if (r.main()) throw new ActionError("The main row stays where it is. Nothing changed.");
        List<String> order = new ArrayList<>();
        for (Track t : r.band) order.add(t.getId());
        int at = order.indexOf(r.id()), last = order.size() - 1;
        String to = a.choice("to", WAYS), what = words(tl, r);
        int place = "UP".equals(to) ? at - 1 : "DOWN".equals(to) ? at + 1 : "TOP".equals(to) ? 0 : last;
        if (place < 0 || place > last || place == at) {
            boolean up = "UP".equals(to) || "TOP".equals(to);
            return ActionResult.unchanged(cap(what) + " is " + (last == 0 ? "the only one of its kind, so there is nothing to move past." : up ? "at the top already." : "at the bottom already."));
        }
        order.add(place, order.remove(at));
        for (int i = 0; i <= last; i++) tl.getOrCreateTrackFlags(order.get(i)).zIndex = last - i;   // as Move up / down does
        tl.pruneDefaultTrackFlags();
        HisLog.words("row move", "", r.id());
        return ActionResult.changed("Moved " + what + ("TOP".equals(to) ? " to the top." : "BOTTOM".equals(to) ? " to the bottom." : "UP".equals(to) ? " up one row." : " down one row."), ids(r));
    }

    private static ActionResult add(StudioCtx ctx, Args a) throws ActionError {
        String k = a.choice("kind", KINDS);
        String id = ctx.project.getTimeline().createLayerTrack(TrackKind.valueOf(k), k.charAt(0) + k.substring(1).toLowerCase(Locale.ROOT));
        HisLog.words("new row", "", id);
        return ActionResult.changed("Added an empty " + ("AUDIO".equals(k) ? "sound" : k.toLowerCase(Locale.ROOT)) + " row.", Collections.singletonList(id));
    }

    private static ActionResult delete(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        if ("empty".equalsIgnoreCase(a.str("row").trim())) {
            List<String> gone = new ArrayList<>();
            for (com.fadcam.ui.faditor.layers.LayerTrackDef d : new ArrayList<>(tl.getExtraLayerTracks())) if (!tl.layerTrackHasItems(d.getId())) gone.add(d.getId());
            for (String id : gone) drop(tl, id);
            if (!gone.isEmpty()) HisLog.words(gone.size() == 1 ? "deleted row" : "deleted rows", "", gone.get(0));
            return gone.isEmpty() ? ActionResult.unchanged("There are no empty rows.")
                    : ActionResult.changed("Took away " + (gone.size() == 1 ? "one empty row." : gone.size() + " empty rows."), Collections.emptyList());
        }
        Row r = find(tl, a.str("row"));
        String id = r.id(), what = words(tl, r);
        if (tl.getLayerTrackDef(id) == null) throw new ActionError(cap(what) + " is one of the Studio's own rows and can't be deleted. To delete what is on it, use delete_item.");
        if (r.track.isLocked()) throw new ActionError(ItemLocks.sentence(cap(what)));
        for (Clip c : tl.getOverlayClips()) if (id.equals(c.getLayerId())) throw keeps(what, "a floating video");
        for (com.fadcam.ui.faditor.model.AdjustmentLayer l : tl.getAdjustmentLayers()) if (id.equals(l.getLayerId())) throw keeps(what, "an adjustment layer");
        List<String> kept = ids(r);
        for (TextOverlayItem o : tl.getTextOverlays()) if (id.equals(o.getLayerId())) o.setLayerId(null);
        for (AudioClip s : tl.getAudioClips()) if (id.equals(s.getLayerId())) s.setLayerId(null);
        for (SpriteOverlayItem s : tl.getSpriteOverlays()) if (id.equals(s.getLayerId())) s.setLayerId(null);
        drop(tl, id);
        HisLog.words("deleted row", "", id);
        return ActionResult.changed("Deleted " + what + "." + (kept.isEmpty() ? "" : " What was on it is kept, on the ordinary row of its kind."), kept);
    }

    private static ActionError keeps(String what, String thing) {
        return new ActionError(cap(what) + " holds " + thing + ", which has no other row to go to. Nothing changed: move or delete that first.");
    }

    private static void drop(Timeline tl, String id) {
        tl.removeLayerTrackDef(id);
        tl.setTrackFlags(id, null);
    }

    // ── the project ──

    private static ActionResult snapping(StudioCtx ctx, Args a) throws ActionError {
        final android.content.Context app = ctx.app;
        String what = a.choice("what", SNAPS), reach = a.choice("strength", REACH);
        Boolean on = a.bool("on");
        Integer angle = a.num("angle") == null ? null : (int) Math.round(a.num("angle"));
        if (on == null && reach == null && angle == null) throw new ActionError("Say what to change: on, strength or angle.");
        final SnapSettings.Kind kind = what == null ? null : SnapSettings.Kind.valueOf(what);
        if (reach != null && (kind == null || !SnapSettings.hasStrength(kind))) throw new ActionError("Strength is for one kind: TIMELINE_EDGES, CANVAS, OBJECTS or ROTATION.");
        if (angle != null && Arrays.binarySearch(SnapSettings.ROTATION_STEPS, angle) < 0) throw new ActionError("Turning can catch every 5, 15, 45 or 90 degrees.");
        final boolean master = SnapSettings.master(app), was = kind != null && SnapSettings.kindOn(app, kind);
        final int strength = kind == null ? 0 : SnapSettings.strength(app, kind), step = SnapSettings.rotationStepDeg(app);
        List<String> said = new ArrayList<>();
        String name = kind == null ? "" : kind.name().toLowerCase(Locale.US).replace('_', ' ');
        if (on != null) {
            if (kind == null) SnapSettings.setMaster(app, on);
            else {
                SnapSettings.setKindOn(app, kind, on);
                if (on && !master) SnapSettings.setMaster(app, true);   // asked to snap here: with the magnet off it would not
            }
            said.add("Snapping" + (kind == null ? "" : " to " + name) + " is " + (on ? "on." : "off."));
        }
        if (reach != null) {
            SnapSettings.setStrength(app, kind, REACH.indexOf(reach));
            said.add("Snapping to " + name + " is " + reach.toLowerCase(Locale.US) + " now.");
        }
        if (angle != null) {
            SnapSettings.setRotationStepDeg(app, angle);
            said.add("Turning catches every " + angle + " degrees.");
        }
        AppUndo.did("snapping", () -> SnapSettings.master(app) + (kind == null ? "" : " " + SnapSettings.kindOn(app, kind) + SnapSettings.strength(app, kind))
                + SnapSettings.rotationStepDeg(app), () -> {
            SnapSettings.setMaster(app, master);
            if (kind != null) {
                SnapSettings.setKindOn(app, kind, was);
                SnapSettings.setStrength(app, kind, strength);
            }
            SnapSettings.setRotationStepDeg(app, step);
            return "Snapping is as it was.";
        });
        return ActionResult.unchanged(String.join(" ", said));   // a setting of this phone: the project has no step for it
    }

    private static ActionResult options(StudioCtx ctx, Args a) throws ActionError {
        FaditorProject p = ctx.project;
        List<String> said = new ArrayList<>();
        boolean changed = false;
        if (a.has("name")) {
            String name = a.str("name").replaceAll("\\s+", " ").trim();
            if (name.isEmpty()) throw new ActionError("The project needs a name.");
            if (!name.equals(p.getName())) { p.setName(name); changed = true; }
            said.add("The project is called “" + name + "”.");
        }
        String cut = a.choice("deleting", CUTS);
        if (cut != null) {
            String mode = "LEAVE_GAP".equals(cut) ? "gap" : "ripple";
            changed |= !mode.equals(p.getTimeline().getRippleMode());
            p.getTimeline().setRippleMode(mode);
            said.add("gap".equals(mode) ? "Deleting a film clip leaves a black gap now." : "Deleting a film clip closes the gap now.");
        }
        Boolean order = a.bool("trueOrder");
        if (order != null) {
            if (p.isLoadedFromNewerVersion()) throw new ActionError("This project was made with a newer Joy Creator, so its layer order can't be changed here.");
            changed |= p.isTrueLayerOrder() != order;
            p.setTrueLayerOrder(order);
            said.add(order ? "Layers are drawn in the true order of their rows." : "Layers are drawn in the older order.");
        }
        if (said.isEmpty()) throw new ActionError("Say what to change: name, deleting or trueOrder.");
        String all = String.join(" ", said);
        return changed ? ActionResult.changed(all, Collections.emptyList()) : ActionResult.unchanged(all + " It was so already.");
    }

    private static List<String> ids(@Nullable Row r) {
        List<String> l = new ArrayList<>();
        if (r != null) for (TimedItem i : r.track.getItems()) l.add(i.getId());
        return l;
    }

    private static String cap(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
