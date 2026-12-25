package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.ExportCard;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

/**
 * The export family (gap F2): "export the video". Joybot never starts an export itself. This handler
 * checks the settings and hands back an Export card; the person taps "Export now" in the chat
 * (ChatAssistantActivity, the "export" proposal card), and only then does the Studio's own export start.
 *
 * <p>Choices are the export sheet's (FaditorEditorActivity.showExportConfirmation): the resolution row
 * Original / 1080p / 720p / 480p, the quality row High / Medium / Low, and the range row. The range rules
 * are the sheet's: the start must be before the end and inside the video; the end is clamped to the video.
 * With no settings given, the card shows the project's own saved settings, as the sheet does.</p>
 */
final class ExportActions {
    private ExportActions() { }

    private static final String FAMILY = "export";

    /** The export sheet's resolution row, in its order (Original, 1080p, 720p, 480p). */
    static final List<String> RESOLUTIONS = Arrays.asList("Original", "1080p", "720p", "480p");
    /** The export sheet's quality row (High, Medium, Low). */
    static final List<String> QUALITIES = Arrays.asList("HIGH", "MEDIUM", "LOW");

    private static final List<String> WHAT = Arrays.asList(ExportCard.VIDEO, ExportCard.SOUND, ExportCard.STEMS, ExportCard.FRAME);
    private static final List<String> SOUND_FILES = Arrays.asList("m4a", "mp3", "wav", "m4a-podcast", "mp3-podcast", "wav-podcast");
    private static final List<String> LOUD = Arrays.asList("OFF", "YOUTUBE", "PODCAST", "TIKTOK", "BROADCAST");

    /** Tool results carry this sentinel; the chat draws the card from the JSON after it. */
    static final String PROPOSAL = "@@PROPOSAL:export@@";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("export_video", "Export the video")
                .help("Shows the person an Export card with the settings; it starts only when they tap Export now."
                        + " Use this one, not export_project, when they ask to export, render, save or share the"
                        + " video. resolution: Original, 1080p, 720p or 480p. quality: HIGH, MEDIUM or LOW."
                        + " For a part of the video, give fromMs and toMs (ms from the start); leave both out"
                        + " for the whole video. what: VIDEO; SOUND for one sound file; SEPARATE_SOUNDS for a file each of the"
                        + " film's sound and every sound row; FRAME for a still picture at frameMs. Give the other choices only"
                        + " when they ask: the card starts from the project's own.")
                .wing("STUDIO", FAMILY).effect(Effect.NAVIGATE)
                .where("Studio › Export (the green upload button)")
                .choice("resolution", false, "Frame size of the video", RESOLUTIONS)
                .choice("quality", false, "Quality of the video", QUALITIES)
                .choice("what", false, "What comes out; VIDEO without it", WHAT)
                .text("name", false, "What the file is called, without its ending")
                .choice("soundFile", false, "With SOUND: the kind of file; the podcast ones are made podcast-loud. M4A without it", SOUND_FILES)
                .time("frameMs", false, "With FRAME: which moment, in ms from the start", 0.0, null)
                .flag("jpeg", false, "With FRAME: true for a smaller JPG; a PNG without it")
                .flag("cleanAudio", false, "Take the hiss and hum out of the whole mix")
                .flag("surround", false, "5.1 surround sound")
                .choice("loudness", false, "How loud: OFF leaves it, or made for YOUTUBE, PODCAST, TIKTOK or BROADCAST", LOUD)
                .time("fromMs", false, "Start of the part to export, in ms (0 = the start)", 0.0, null)
                .time("toMs", false, "End of the part to export, in ms (leave out for the end)", 0.0, null)
                .build(), ExportActions::exportVideo);
    }

    // ── handler ──────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult exportVideo(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FaditorProject p = ctx.project;
        Timeline tl = p.getTimeline();
        String what = a.choice("what", WHAT);
        if (what == null) what = ExportCard.VIDEO;
        boolean sound = what.equals(ExportCard.SOUND) || what.equals(ExportCard.STEMS);
        if (tl.getClipCount() == 0 && !(sound && tl.hasAudioClips())) {
            throw new ActionError("There is no video to export yet. Add a clip first.");
        }
        long total = tl.getTotalDurationMs();

        // The sheet pre-selects the project's own saved settings; so does this card unless the model asks otherwise.
        ExportSettings es = p.getExportSettings();
        String resolution = a.choice("resolution", RESOLUTIONS);
        if (resolution == null) resolution = resolutionLabel(es == null ? null : es.getResolution());
        String quality = a.choice("quality", QUALITIES);
        if (quality == null) quality = es == null || es.getQuality() == null ? "HIGH" : es.getQuality().name();

        // Range: the sheet's rules. A missing start is the beginning, a missing end is the end of the video.
        Long from = a.whole("fromMs");
        Long to = a.whole("toMs");
        long start = 0L, end = total;
        boolean ranged = false;
        if (from != null || to != null) {
            start = from != null ? from : 0L;
            end = to != null ? to : total;
            if (start < 0 || end <= start || start >= total) {
                throw new ActionError("That part isn't in the video. The video runs 0:00 to "
                        + StudioCtx.clock(total) + ", and the part must end after it starts.");
            }
            end = Math.min(end, total);
            // The whole video is not a part: export it as a whole.
            ranged = start > 0 || end < total;
        }

        try {
            JSONObject out = new JSONObject();
            out.put("projectId", ctx.projectId);
            out.put("resolution", resolution);
            out.put("quality", quality);
            out.put("what", what);
            extras(ctx, a, what, total, es, out);
            if (ranged && what.equals(ExportCard.STEMS)) throw new ActionError("Separate sounds always come out whole, so that they line up. Leave fromMs and toMs out.");
            if (ranged && !what.equals(ExportCard.FRAME)) {
                out.put("fromMs", start);
                out.put("toMs", end);
            }
            return ActionResult.unchanged(PROPOSAL + out.toString());
        } catch (ActionError e) {
            throw e;
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't get the export ready", e));
        }
    }

    /** R-ST8: the sheet's other choices. One that has no part in what comes out is refused, never quietly dropped. */
    private static void extras(StudioCtx ctx, Args a, String what, long total, ExportSettings es, JSONObject out) throws Exception {
        boolean video = what.equals(ExportCard.VIDEO), sound = what.equals(ExportCard.SOUND), frame = what.equals(ExportCard.FRAME);
        if (a.has("soundFile") && !sound) throw new ActionError("soundFile goes with what=SOUND.");
        if (a.has("frameMs") != frame) throw new ActionError(frame ? "Which moment? Give frameMs." : "frameMs goes with what=FRAME.");
        String name = a.str("name");
        if (name != null) {
            name = com.fadcam.ui.faditor.export.ExportSheetParts.sanitizeName(name, "");
            if (name.isEmpty()) throw new ActionError("A file can't be called that. Letters, numbers, spaces and dashes are fine.");
            out.put("name", name);
        }
        if (frame) {
            long at = a.whole("frameMs");
            if (at < 0 || at >= total) throw new ActionError("That moment isn't in the video, which runs 0:00 to " + StudioCtx.clock(total) + ".");
            out.put("frameMs", at).put("jpeg", Boolean.TRUE.equals(a.bool("jpeg")));
        }
        if (sound) out.put("soundFile", a.has("soundFile") ? a.choice("soundFile", SOUND_FILES) : "m4a");
        if (what.equals(ExportCard.STEMS)) {
            int n = com.fadcam.ui.faditor.export.StemLanes.plan(ctx.app, ctx.project, name == null ? ctx.project.getName() : name).size();
            if (n == 0) throw new ActionError("There's no added sound to split off: the only sound is the film's own. what=SOUND exports that.");
            out.put("files", n);
        }
        if (!video && !sound) {
            for (String k : new String[]{"cleanAudio", "surround", "loudness"}) if (a.has(k)) throw new ActionError(k + " goes with a video or the whole sound.");
            return;
        }
        Boolean clean = a.bool("cleanAudio"), wide = a.bool("surround");
        boolean canWide = com.fadcam.ui.faditor.export.SurroundSupport.encoderListsSixChannels();
        if (Boolean.TRUE.equals(wide) && !canWide) throw new ActionError("This phone can't make 5.1 sound. Stereo works.");
        out.put("cleanAudio", clean != null ? clean : es != null && es.isCleanAudio());
        out.put("surround", wide != null ? wide : es != null && es.isSurround51() && canWide);
        String loud = a.choice("loudness", LOUD), file = out.optString("soundFile", "m4a");
        if (!"m4a".equals(file)) {   // made straight from the mix: the file carries its own loudness
            if (loud != null && !loud.equals("OFF")) throw new ActionError("For this kind of file only podcast loudness can be set: soundFile=" + file.replace("-podcast", "") + "-podcast.");
            loud = "OFF";
        } else if (loud == null) {   // what the export sheet last used
            loud = ctx.app.getSharedPreferences("faditor_export", android.content.Context.MODE_PRIVATE).getString("pending_loudness_target", "OFF");
        }
        out.put("loudness", loud);
    }

    /** The sheet's label for a stored resolution. */
    @NonNull
    private static String resolutionLabel(ExportSettings.Resolution r) {
        if (r == null) return "Original";
        switch (r) {
            case FHD_1080P: return "1080p";
            case HD_720P: return "720p";
            case SD_480P: return "480p";
            default: return "Original";
        }
    }
}
