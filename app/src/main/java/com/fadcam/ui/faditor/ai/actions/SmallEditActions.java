package com.fadcam.ui.faditor.ai.actions;

import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.CanvasPickerBottomSheet;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ClipKeys;
import com.fadcam.ui.faditor.model.ImageAnimPreset;
import com.fadcam.ui.faditor.model.JustAdded;
import com.fadcam.ui.faditor.model.NoFilmCanvas;
import com.fadcam.ui.faditor.model.SolidColour;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.TimerSpec;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * R-ST10: small things a person does with one press: a colour clip, a picture's Fit, Fill and moves, how a title's lines
 * wrap, a running timer, a split joined again, a linked pair let go. Each by the Studio's own model code.
 */
final class SmallEditActions {
    private SmallEditActions() { }

    private static final long STILL_MS = 5000, STILL_MAX_MS = 3_600_000, NEAR_MS = 150;   // the editor's own
    private static final List<String> WRAPS = Arrays.asList("AUTO", "WIDE", "MEDIUM", "NARROW", "FIT");
    private static final List<String> COUNTS = Arrays.asList("DOWN", "UP"), OF = Arrays.asList("ITSELF", "FILM"), FINE = Arrays.asList("SECONDS", "FRAMES", "MILLIS");
    private static final List<String> MOVES = new ArrayList<>(Arrays.asList("FIT", "FILL"));

    static { for (ImageAnimPreset.Kind k : ImageAnimPreset.Kind.values()) MOVES.add(k.name()); }

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("add_colour_clip", "Add a clip of one colour")
                .help("A plain clip in one colour, the shape of the film, on the main track: a pause, a background for a title, a key"
                        + " green behind a character. Black is a colour too.")
                .wing("STUDIO", "sources").effect(Effect.EDIT).where("Studio › Add › Solid colour or Black")
                .param("colour", Type.COLOR, true, "The colour, as #RRGGBB")
                .param("length", Type.TIME_MS, false, "How long; 5 seconds without it")
                .param("at", Type.TIME_MS, false, "Near which moment; it goes to the nearest cut. Without it, where the Studio would add it")
                .build(), SmallEditActions::colour);
        r.add(ActionSpec.of("move_picture", "Fit, fill or move a picture over time")
                .help("For a picture layer. FIT shows all of it, FILL covers the frame. The others move it for as long as it is shown:"
                        + " PAN and ZOOM (the Ken Burns look), SLIDE_IN from a side, SLIDE_OUT to one. NONE stops its movement and"
                        + " covers the frame. A picture with keys the person set is not changed unless replace is true.")
                .wing("STUDIO", "motion").effect(Effect.EDIT).where("Studio › select a picture › Fit, Fill, or the movement button")
                .id("picture", "layer", true, "The picture: its id or name")
                .choice("to", true, "What it should do", MOVES)
                .flag("replace", false, "true only when the person wants their own movement replaced")
                .build(), SmallEditActions::picture);
        r.add(ActionSpec.of("set_text_wrap", "How a title breaks into lines")
                .help("AUTO keeps the lines as typed. WIDE, MEDIUM and NARROW break them at that width; width says it exactly, in"
                        + " letters (4 to 30). FIT keeps the lines and makes the widest fill the width.")
                .wing("STUDIO", "text_look").effect(Effect.EDIT).where("Studio › select a title › Wrap")
                .id("text", "text", true, "The title: its id, its words, or \"all\"")
                .choice("wrap", false, "The kind of wrapping", WRAPS)
                .number("width", false, "Letters to a line, 4 to 30", 4.0, 30.0)
                .build(), SmallEditActions::wrap);
        r.add(ActionSpec.of("set_timer", "Make a title a running timer")
                .help("The title then shows running numbers. count DOWN or UP; of ITSELF: over its own time on the timeline (a 10 second"
                        + " title counts 10 to 0), FILM: the film's time. For a new timer add a title first. on=false makes it words again.")
                .wing("STUDIO", "text_look").effect(Effect.EDIT).where("Studio › Add › Timer; select it for its settings")
                .id("text", "text", true, "The title: its id or its words")
                .flag("on", false, "false turns it back into words")
                .choice("count", false, "Which way it counts", COUNTS)
                .choice("of", false, "What it counts", OF)
                .choice("fine", false, "What follows the seconds", FINE)
                .flag("hours", false, "Show hours").flag("minutes", false, "Show minutes").flag("seconds", false, "Show seconds")
                .build(), SmallEditActions::timer);
        r.add(ActionSpec.of("join_split", "Join a split clip again")
                .help("Heals a split: two neighbours of the same recording, where the second goes on where the first stops, are one clip"
                        + " again. Not for two different recordings.")
                .wing("STUDIO", "clip_shape").effect(Effect.EDIT).where("Studio › put the playhead on the cut › Heal")
                .id("clip", "clip", true, "The clip before the cut or the one after it: its id, name or number")
                .flag("near", false, "true when up to 0.15 s may be added or lost at the cut")
                .build(), SmallEditActions::join);
        r.add(ActionSpec.of("unlink_pair", "Let two linked videos go")
                .help("Two videos recorded together (front and back camera) move and are cut as one. This lets them go, so each can be"
                        + " changed by itself. For things that follow another use unlink_thing.")
                .wing("STUDIO", "organise").effect(Effect.EDIT).where("Studio › select both › Unlink")
                .id("clip", "clip", true, "Either of the two: its id or name")
                .build(), SmallEditActions::unlink);
    }

    // ── a colour ──

    private static ActionResult colour(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        int argb = SolidColour.opaque(a.color("colour"));
        long len = a.has("length") ? Math.max(100, Math.min(STILL_MAX_MS, a.whole("length"))) : STILL_MS;
        int[] wh = canvas(ctx);
        Uri uri = SolidColourFile.ensure(ctx.app, argb, wh == null ? 0f : wh[0] / (float) wh[1]);
        if (uri == null) throw new ActionError("The colour couldn't be saved; the phone may be full. Nothing changed.");
        Clip c = new Clip(uri, len);
        c.setSourceDurationMs(STILL_MAX_MS);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName(SolidColour.displayName(argb));
        JustAdded spot = JustAdded.of(ctx.projectId);
        int at = a.has("at") ? JustAdded.nearestCut(tl, a.whole("at")) : spot.indexFor(tl);
        Map<String, Long> before = tl.beginStructural();
        tl.addClip(at, c);
        tl.shiftTransitionsAfterInsert(at);
        tl.endStructural(before);
        spot.added(c);
        com.fadcam.ui.faditor.ai.joybot.his.HisLog.words("colour clip", SolidColour.hex(argb), c.getId());
        return ActionResult.changed("Added a clip in " + SolidColour.hex(argb) + " at " + StudioCtx.clock(tl.getClipStartMs(at)) + ", " + StudioCtx.clock(len) + " long.",
                Collections.singletonList(c.getId()));
    }

    // ── a picture ──

    private static ActionResult picture(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        OrganiseActions.Hit h = OrganiseActions.find(tl, a.str("picture"));
        TextOverlayItem o = h.text;
        if (o == null || !o.isImage()) throw new ActionError("That is not a picture layer. Nothing changed.");
        String locked = ItemLocks.lockedName(tl, o.getId());
        if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        int[] img = size(ctx, Uri.parse(o.getImageUri()), true), frame = canvas(ctx);
        if (img == null) throw new ActionError("The picture's file can't be read, so it can't be fitted. Nothing changed.");
        if (frame == null) frame = new int[]{NoFilmCanvas.WIDTH, NoFilmCanvas.HEIGHT};
        String to = a.choice("to", MOVES), what = h.describe();
        if (to.equals("FIT") || to.equals("FILL")) {
            HisLog.words("picture " + plain(to), "", o.getId());
            if (to.equals("FIT")) o.applyFit(frame[0], frame[1], img[0], img[1]);
            else o.applyFill(frame[0], frame[1], img[0], img[1]);
            return ActionResult.changed(cap(what) + (to.equals("FIT") ? " fits in the frame: all of it shows." : " fills the frame."), Collections.singletonList(o.getId()));
        }
        ImageAnimPreset.Kind kind = ImageAnimPreset.Kind.valueOf(to);
        long total = Math.max(1, tl.getTotalDurationMs());
        if (!Boolean.TRUE.equals(a.bool("replace")) && o.hasCustomAnimation(o.getImageDurationMs(total))) {
            throw new ActionError(cap(what) + " has movement the person made. Ask whether it may be replaced, and stop; call again with replace=true only if they say so. Nothing changed.");
        }
        if (kind == ImageAnimPreset.Kind.NONE) o.resetToStaticCover(frame[0], frame[1], img[0], img[1]);
        else if (!o.applyImagePreset(kind, frame[0], frame[1], img[0], img[1], total)) {
            throw new ActionError("The picture is no " + (to.endsWith("LEFT") || to.endsWith("RIGHT") ? "wider" : "taller") + " than the frame, so there is nowhere to pan. A zoom or the other direction works. Nothing changed.");
        }
        HisLog.words("picture move", "", o.getId());
        return ActionResult.changed(kind == ImageAnimPreset.Kind.NONE ? cap(what) + " stands still and fills the frame." : cap(what) + " now moves: " + plain(to) + ", for as long as it is shown.",
                Collections.singletonList(o.getId()));
    }

    private static String plain(String s) { return s.toLowerCase(Locale.ROOT).replace('_', ' '); }

    /** The frame's width against its height. */
    static float frameAspect(StudioCtx ctx) {
        int[] wh = canvas(ctx);
        return wh == null ? NoFilmCanvas.aspect() : wh[0] / (float) wh[1];
    }

    /** The film's canvas in pixels, as the export and the preview shape it; null for an empty project. */
    private static int[] canvas(StudioCtx ctx) {
        int[] src = null;
        for (Clip c : ctx.project.getTimeline().getClips()) {
            Uri u = c.getSourceUri();
            if (u == null || NoFilmCanvas.isSpacer(String.valueOf(u))) continue;
            if (c.getGeneratedSource() != null && c.getGeneratedSource().width > 0 && c.getGeneratedSource().height > 0) src = new int[]{c.getGeneratedSource().width, c.getGeneratedSource().height};
            else src = size(ctx, u, c.isImageClip());
            break;
        }
        if (src == null) src = new int[]{NoFilmCanvas.WIDTH, NoFilmCanvas.HEIGHT};
        int[] wh = CanvasPickerBottomSheet.resolveCanvasDimensions(ctx.project.getCanvasPreset(), src[0], src[1]);
        return wh == null || wh[0] <= 0 || wh[1] <= 0 ? null : wh;
    }

    /** Width and height as shown; null when the file can't be read. */
    private static int[] size(StudioCtx ctx, Uri uri, boolean picture) {
        if ("project".equals(uri.getScheme())) uri = Uri.fromFile(new File(ctx.projectDir(), uri.toString().substring("project://".length())));
        if (!picture) {
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            try {
                m.setDataSource(ctx.app, uri);
                int w = Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int h = Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                String turn = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                return "90".equals(turn) || "270".equals(turn) ? new int[]{h, w} : new int[]{w, h};
            } catch (Exception e) {
                return null;
            } finally {
                try { m.release(); } catch (Exception ignored) { }
            }
        }
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = ctx.app.getContentResolver().openInputStream(uri)) {
            android.graphics.BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
        return o.outWidth > 0 && o.outHeight > 0 ? new int[]{o.outWidth, o.outHeight} : null;
    }

    // ── titles ──

    private static ActionResult wrap(StudioCtx ctx, Args a) throws ActionError {
        String to = a.choice("wrap", WRAPS);
        if (to == null && !a.has("width")) throw new ActionError("Say how it should wrap: AUTO, WIDE, MEDIUM, NARROW, FIT, or a width.");
        if ("AUTO".equals(to) && a.has("width")) throw new ActionError("AUTO has no width: send one or the other.");
        boolean fit = "FIT".equals(to);
        float em = a.has("width") ? a.num("width").floatValue() : to.equals("AUTO") ? 0 : to.equals("WIDE") ? 16 : to.equals("MEDIUM") ? 10 : to.equals("NARROW") ? 6 : 12;
        List<TextOverlayItem> all = titles(ctx, a.str("text"));
        List<String> ids = new ArrayList<>();
        for (TextOverlayItem t : all) {
            if (t.getWrapEm() == em && t.fitWidthSetting() == fit) continue;
            t.setWrapEm(em);
            t.setFitWidth(fit);
            ids.add(t.getId());
        }
        String how = em == 0 ? "keeps its lines as typed" : fit ? "fills a width of " + Math.round(em) + " letters" : "breaks its lines at " + Math.round(em) + " letters";
        String who = all.size() == 1 ? words(all.get(0)) : "Every title";
        return ids.isEmpty() ? ActionResult.unchanged(who + " " + how + " already.") : ActionResult.changed(who + " " + how + ".", ids);
    }

    private static ActionResult timer(StudioCtx ctx, Args a) throws ActionError {
        List<TextOverlayItem> hit = titles(ctx, a.str("text"));
        if (hit.size() != 1) throw new ActionError("One title at a time, please: which one?");
        TextOverlayItem t = hit.get(0);
        String who = words(t);
        TimerSpec was = t.getTimerSpec();
        if (Boolean.FALSE.equals(a.bool("on"))) {
            if (was == null) return ActionResult.unchanged(who + " is not a timer.");
            t.setTimerSpec(null);
            return ActionResult.changed(who + " shows its words again.", Collections.singletonList(t.getId()));
        }
        TimerSpec s = was == null ? new TimerSpec() : was.copy();
        if (a.has("count")) s.setDirection("UP".equals(a.choice("count", COUNTS)) ? TimerSpec.Direction.COUNT_UP : TimerSpec.Direction.COUNT_DOWN);
        if (a.has("of")) s.setBasis("FILM".equals(a.choice("of", OF)) ? TimerSpec.Basis.ABSOLUTE : TimerSpec.Basis.RELATIVE);
        if (a.has("fine")) s.setPrecision("FRAMES".equals(a.choice("fine", FINE)) ? TimerSpec.Precision.FRAMES : "MILLIS".equals(a.choice("fine", FINE)) ? TimerSpec.Precision.MILLIS : TimerSpec.Precision.NONE);
        if (a.has("hours")) s.setShowHours(a.bool("hours"));
        if (a.has("minutes")) s.setShowMinutes(a.bool("minutes"));
        if (a.has("seconds")) s.setShowSeconds(a.bool("seconds"));
        if (!s.hasAnyField()) throw new ActionError("A timer has to show something: hours, minutes, seconds or finer. Nothing changed.");
        if (s.equals(was)) return ActionResult.unchanged(who + " is that timer already.");
        t.setTimerSpec(s);
        return ActionResult.changed(who + " is a timer that counts " + (s.getDirection() == TimerSpec.Direction.COUNT_UP ? "up" : "down")
                + (s.getBasis() == TimerSpec.Basis.ABSOLUTE ? " with the film's time." : " over its own time on the timeline."), Collections.singletonList(t.getId()));
    }

    private static List<TextOverlayItem> titles(StudioCtx ctx, String ref) throws ActionError {
        List<TextOverlayItem> l = ctx.texts(ref);
        for (TextOverlayItem t : l) {
            String locked = ItemLocks.lockedName(ctx.project.getTimeline(), t.getId());
            if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        }
        return l;
    }

    private static String words(TextOverlayItem t) {
        String w = t.getText() == null ? "" : t.getText().replace('\n', ' ').trim();
        return w.isEmpty() ? "The title" : "“" + (w.length() > 30 ? w.substring(0, 30) + "…" : w) + "”";
    }

    // ── clips ──

    private static ActionResult join(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        Clip c = ClipShapeActions.findClip(ctx, a.str("clip"));
        int i = tl.indexOfClip(c);
        int left = i >= 0 && i + 1 < tl.getClipCount() && gap(c, tl.getClip(i + 1)) != null ? i : i > 0 && gap(tl.getClip(i - 1), c) != null ? i - 1 : -1;
        if (left < 0) throw new ActionError("“" + c.getDisplayName() + "” and its neighbours don't belong together: only a split of one recording, with nothing cut out, can be joined. Nothing changed.");
        Clip l = tl.getClip(left), r = tl.getClip(left + 1);
        long gap = gap(l, r);
        if (gap != 0 && !Boolean.TRUE.equals(a.bool("near"))) {
            throw new ActionError("Joining them would " + (gap > 0 ? "bring back " : "take away ") + Math.abs(gap) + " ms at the cut. Ask the person if that is all right, and stop; call again with near=true only if they say so. Nothing changed.");
        }
        if (l.getSpeedMultiplier() != r.getSpeedMultiplier()) throw new ActionError("The two halves play at different speeds, so joining them would change one. Nothing changed.");
        Map<String, Long> before = tl.beginStructural();
        l.setOutPointMs(r.getOutPointMs());
        ClipKeys.join(l, r);
        tl.removeClip(left + 1);
        tl.removeTransitionsForDeletedClip(left + 1);
        tl.endStructural(before);
        HisLog.words("joined clip", l.getDisplayName(), l.getId());
        return ActionResult.changed("“" + l.getDisplayName() + "” is one clip again.", Collections.singletonList(l.getId()));
    }

    /** Source ms missing (or doubled, below zero) between two pieces of one recording; null when they don't belong together. */
    private static Long gap(Clip l, Clip r) {
        if (l.isImageClip() || r.isImageClip() || l.getSourceUri() == null || !l.getSourceUri().equals(r.getSourceUri())) return null;
        long g = r.getInPointMs() - l.getOutPointMs();
        return Math.abs(g) <= NEAR_MS ? g : null;
    }

    private static ActionResult unlink(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        String ref = a.str("clip").trim();
        Clip c = tl.findClipById(ref);
        if (c == null) for (Clip o : tl.getOverlayClips()) if (o.getId().equals(ref) || ref.equalsIgnoreCase(o.getName()) || ref.equalsIgnoreCase(o.getDisplayName())) c = o;
        if (c == null) c = ClipShapeActions.findClip(ctx, ref);
        if (!c.isLinked()) return ActionResult.unchanged("“" + c.getDisplayName() + "” is not linked to another video.");
        Clip other = tl.findLinkedClip(c);
        tl.unlinkClip(c);
        HisLog.words("unlinked pair", "", c.getId());
        return ActionResult.changed("“" + c.getDisplayName() + "”" + (other == null ? " is" : " and “" + other.getDisplayName() + "” are") + " no longer linked.",
                other == null ? Collections.singletonList(c.getId()) : Arrays.asList(c.getId(), other.getId()));
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
