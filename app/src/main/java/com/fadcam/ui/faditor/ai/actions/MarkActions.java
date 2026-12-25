package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.markers.ChapterRegions;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** R-ST9: the Marks drawer by talking: a marker's name, colour and place, regions, chapters, looping. */
final class MarkActions {
    private MarkActions() { }

    /** The four colours of the drawer, in its order. */
    private static final List<String> COLOURS = Arrays.asList("PURPLE", "GREEN", "ORANGE", "RED");
    private static final long SHORTEST_CHAPTER_MS = 1000;   // the drawer's own

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("change_marker", "Name, colour or move a marker")
                .help("Give only what changes. To add one use add_marker. list_markers shows them.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › Marks")
                .text("marker", true, "Its name, its number in time order, or its moment as 0:12; \"all\" for one colour on all of them")
                .text("name", false, "The new name")
                .choice("colour", false, "The new colour", COLOURS)
                .param("at", Type.TIME_MS, false, "The moment it moves to")
                .build(), MarkActions::change);
        r.add(ActionSpec.of("delete_marker", "Delete a marker")
                .help("Regions stay.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › Marks")
                .text("marker", true, "Its name, its number in time order, its moment as 0:12, or \"all\"")
                .build(), MarkActions::delete);
        r.add(ActionSpec.of("set_region", "Make or change a region")
                .help("A region is a named stretch of the film, to find it, loop it or export it alone. Without region a new one is made"
                        + " from from to to. With it, only what is given changes. loop=true plays it over and over, false stops that.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › Marks")
                .text("region", false, "The one to change: its name or its number in time order")
                .param("from", Type.TIME_MS, false, "Where it begins")
                .param("to", Type.TIME_MS, false, "Where it ends")
                .text("name", false, "Its name")
                .choice("colour", false, "Its colour", COLOURS)
                .flag("loop", false, "Play it over and over")
                .build(), MarkActions::region);
        r.add(ActionSpec.of("delete_region", "Delete a region")
                .help("The film and the markers stay.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › Marks")
                .text("region", true, "Its name, its number in time order, or \"all\"")
                .build(), MarkActions::deleteRegion);
        r.add(ActionSpec.of("chapters_from_markers", "Turn markers into chapters")
                .help("A region from each marker to the next, named after the marker, with an Intro before the first. For chapters from what"
                        + " is said use auto_chapters.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › Marks › Chapters")
                .build(), MarkActions::chapters);
    }

    // ── markers ──

    /** For add_marker with a name or a colour. */
    static MarkerWorkspace.Point add(StudioCtx ctx, long at, @Nullable String name, @Nullable String colour) throws ActionError {
        MarkerWorkspace.State s = ctx.editMarks();
        MarkerWorkspace.Point p = new MarkerWorkspace.Point(name == null ? "Bookmark " + (s.points.size() + 1) : name.trim(), at, colour == null ? 1 : COLOURS.indexOf(colour));
        s.points.add(p);
        return p;
    }

    static List<String> colours() { return COLOURS; }

    private static ActionResult change(StudioCtx ctx, Args a) throws ActionError {
        String ref = a.str("marker"), name = a.str("name"), colour = a.choice("colour", COLOURS);
        Long at = a.whole("at");
        if (name == null && colour == null && at == null) throw new ActionError("What should change: its name, its colour, or where it is?");
        boolean all = "all".equalsIgnoreCase(ref.trim());
        if (all && (name != null || at != null)) throw new ActionError("All the markers can only get one colour. A name or a moment is for one marker.");
        long total = ctx.project.getTimeline().getTotalDurationMs();
        if (at != null && (at < 0 || at > total)) throw new ActionError("That is outside the film, which runs 0:00 to " + StudioCtx.clock(total) + ".");
        MarkerWorkspace.State s = ctx.editMarks();
        List<MarkerWorkspace.Point> hit = all ? s.points : Collections.singletonList(point(s, ref));
        if (hit.isEmpty()) throw new ActionError("There are no markers yet.");
        String was = hit.get(0).name;
        int n = 0;
        for (MarkerWorkspace.Point p : hit) {
            if (at != null) for (MarkerWorkspace.Point o : s.points) if (o != p && o.timeMs == at) throw new ActionError("“" + o.name + "” is already at " + StudioCtx.clock(at) + ".");
            int c = colour == null ? p.color : COLOURS.indexOf(colour);
            if (c == p.color && (at == null || at == p.timeMs) && (name == null || name.trim().equals(p.name))) continue;
            p.color = c;
            if (at != null) p.timeMs = at;
            if (name != null) p.name = name.trim();
            n++;
        }
        if (n == 0) return ActionResult.unchanged("It is like that already.");
        HisLog.words("marker change", all ? "" : was, all ? "" : hit.get(0).id);
        return ActionResult.changed(all ? n + (n == 1 ? " marker is " : " markers are ") + colour.toLowerCase(java.util.Locale.US) + " now."
                : "The marker is now " + told(hit.get(0)) + ".", Collections.<String>emptyList());
    }

    private static ActionResult delete(StudioCtx ctx, Args a) throws ActionError {
        MarkerWorkspace.State s = ctx.editMarks();
        String ref = a.str("marker");
        if (s.points.isEmpty()) throw new ActionError("There are no markers.");
        if ("all".equalsIgnoreCase(ref.trim())) {
            int n = s.points.size();
            s.points.clear();
            return ActionResult.changed("Deleted " + (n == 1 ? "the marker." : "all " + n + " markers."), Collections.<String>emptyList());
        }
        MarkerWorkspace.Point p = point(s, ref);
        s.points.remove(p);
        HisLog.words("marker delete", p.name, p.id);
        return ActionResult.changed("Deleted the marker " + told(p) + ".", Collections.<String>emptyList());
    }

    // ── regions ──

    private static ActionResult region(StudioCtx ctx, Args a) throws ActionError {
        MarkerWorkspace.State s = ctx.editMarks();
        String ref = a.str("region"), name = a.str("name"), colour = a.choice("colour", COLOURS);
        Long from = a.whole("from"), to = a.whole("to");
        Boolean loop = a.bool("loop");
        boolean fresh = ref == null;
        if (fresh && (from == null || to == null)) throw new ActionError("A new region needs from and to. To change one, say which.");
        if (!fresh && from == null && to == null && name == null && colour == null && loop == null) throw new ActionError("What should change?");
        MarkerWorkspace.Region r = fresh ? new MarkerWorkspace.Region("Region " + (s.regions.size() + 1), 0, 0, s.regions.size() % COLOURS.size()) : region(s, ref);
        String was = r.name;
        long total = ctx.project.getTimeline().getTotalDurationMs(), in = from == null ? r.inMs : from, out = to == null ? r.outMs : to;
        if ((from != null || to != null) && (in < 0 || out > total || out <= in)) {
            throw new ActionError("A region begins before it ends, inside the film, which runs 0:00 to " + StudioCtx.clock(total) + ".");
        }
        r.inMs = in;
        r.outMs = out;
        if (name != null) r.name = name.trim();
        if (colour != null) r.color = COLOURS.indexOf(colour);
        if (fresh) s.regions.add(r);
        if (loop != null) {
            if (loop && r.durationMs() == 0) throw new ActionError("“" + r.name + "” has no length, so it can't be looped.");
            if (loop) s.activeRegionId = r.id;
            if (loop || r.id.equals(s.activeRegionId)) s.loopEnabled = loop;
        }
        if (!fresh) HisLog.words("region change", was, r.id);
        else HisLog.words("region", r.name, r.id);
        return ActionResult.changed((fresh ? "Made the region " : "The region is now ") + told(r) + (loop == null ? "" : loop ? ", looping" : ", not looping") + ".",
                Collections.<String>emptyList());
    }

    private static ActionResult deleteRegion(StudioCtx ctx, Args a) throws ActionError {
        MarkerWorkspace.State s = ctx.editMarks();
        String ref = a.str("region");
        if (s.regions.isEmpty()) throw new ActionError("There are no regions.");
        List<MarkerWorkspace.Region> go = "all".equalsIgnoreCase(ref.trim()) ? new ArrayList<>(s.regions) : Collections.singletonList(region(s, ref));
        s.regions.removeAll(go);
        if (go.size() == 1) HisLog.words("region delete", go.get(0).name, go.get(0).id);
        return ActionResult.changed(go.size() == 1 ? "Deleted the region " + told(go.get(0)) + ". The film is as it was." : "Deleted all " + go.size() + " regions. The film is as it was.",
                Collections.<String>emptyList());
    }

    private static ActionResult chapters(StudioCtx ctx, Args a) throws ActionError {
        MarkerWorkspace.State s = ctx.editMarks();
        if (s.points.isEmpty()) throw new ActionError("There are no markers to make chapters from. Drop one where each chapter begins.");
        List<MarkerWorkspace.Region> made = ChapterRegions.plan(s, ctx.project.getTimeline().getTotalDurationMs(), SHORTEST_CHAPTER_MS);
        if (made.isEmpty()) return ActionResult.unchanged("Those chapters are there already.");
        s.regions.addAll(made);
        StringBuilder b = new StringBuilder("Made ").append(made.size()).append(made.size() == 1 ? " chapter: " : " chapters: ");
        for (int i = 0; i < made.size(); i++) b.append(i > 0 ? ", " : "").append(told(made.get(i)));
        return ActionResult.changed(b.append('.').toString(), Collections.<String>emptyList());
    }

    // ── telling and finding ──

    static ActionResult list(StudioCtx ctx) {
        MarkerWorkspace.State s = ctx.marks();
        if (s.points.isEmpty() && s.regions.isEmpty()) return ActionResult.unchanged("There are no markers yet.");
        StringBuilder b = new StringBuilder(s.points.isEmpty() ? "No markers." : "Markers: ");
        int i = 0;
        for (MarkerWorkspace.Point p : s.sortedPoints()) b.append(i++ > 0 ? ", " : "").append(i).append(' ').append(told(p));
        if (!s.regions.isEmpty()) b.append(s.points.isEmpty() ? " Regions: " : ". Regions: ");
        i = 0;
        for (MarkerWorkspace.Region r : s.sortedRegions()) {
            b.append(i++ > 0 ? ", " : "").append(i).append(' ').append(told(r));
            if (s.loopEnabled && r.id.equals(s.activeRegionId)) b.append(" looping");
        }
        return ActionResult.unchanged(b.append('.').toString());
    }

    private static String colour(int i) { return COLOURS.get(i >= 0 && i < COLOURS.size() ? i : 0).toLowerCase(java.util.Locale.US); }
    private static String told(MarkerWorkspace.Point p) { return "“" + p.name + "” at " + StudioCtx.clock(p.timeMs) + " (" + colour(p.color) + ")"; }
    private static String told(MarkerWorkspace.Region r) { return "“" + r.name + "” " + StudioCtx.clock(r.inMs) + "–" + StudioCtx.clock(r.outMs) + " (" + colour(r.color) + ")"; }

    private static MarkerWorkspace.Point point(MarkerWorkspace.State s, String ref) throws ActionError {
        List<MarkerWorkspace.Point> in = s.sortedPoints();
        List<String> names = new ArrayList<>(), told = new ArrayList<>();
        for (MarkerWorkspace.Point p : in) { names.add(p.name); told.add(told(p)); }
        int i = find("marker", names, told, ref);
        if (i < 0) for (int k = 0; k < in.size(); k++) if (StudioCtx.clock(in.get(k).timeMs).equals(ref.trim()) && i < 0) i = k;
        if (i >= 0) for (MarkerWorkspace.Point p : s.points) if (p.id.equals(in.get(i).id)) return p;
        throw new ActionError("There's no marker “" + ref + "”. " + (told.isEmpty() ? "There are none." : "There are: " + String.join(", ", told) + "."));
    }

    private static MarkerWorkspace.Region region(MarkerWorkspace.State s, String ref) throws ActionError {
        List<MarkerWorkspace.Region> in = s.sortedRegions();
        List<String> names = new ArrayList<>(), told = new ArrayList<>();
        for (MarkerWorkspace.Region r : in) { names.add(r.name); told.add(told(r)); }
        int i = find("region", names, told, ref);
        if (i >= 0) for (MarkerWorkspace.Region r : s.regions) if (r.id.equals(in.get(i).id)) return r;
        throw new ActionError("There's no region “" + ref + "”. " + (told.isEmpty() ? "There are none." : "There are: " + String.join(", ", told) + "."));
    }

    /** By its name, then by its number; -1 for neither. */
    private static int find(String what, List<String> names, List<String> told, String ref) throws ActionError {
        String want = ref.trim();
        List<String> twice = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < names.size(); i++) if (want.equalsIgnoreCase(names.get(i).trim())) { twice.add(told.get(i)); at = i; }
        if (twice.size() > 1) throw new ActionError("More than one " + what + " has that name: " + String.join(", ", twice) + ". Say which by its number.");
        if (at < 0 && want.matches("\\d{1,4}")) {
            int n = Integer.parseInt(want);
            if (n >= 1 && n <= names.size()) at = n - 1;
        }
        return at;
    }
}
