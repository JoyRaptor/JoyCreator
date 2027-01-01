package com.fadcam.ui.faditor.ai;

import com.fadcam.ui.faditor.model.PreviewClock;

import com.fadcam.ui.faditor.Studio;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.joybot.LibraryTagIndex;
import com.fadcam.ui.faditor.ai.joybot.AiRequest;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideContract;
import com.fadcam.ui.faditor.slides.SlideFiles;
import com.fadcam.ui.faditor.ai.actions.SlideActions;
import com.fadcam.ui.faditor.slides.SlideOffline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.util.SilenceDetector;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Executes AI-requested tool calls against the live project.
 *
 * <p>This is the "hands" of the AI assistant. The AI emits tool-call JSON,
 * this class validates and executes it against the project, and returns a
 * result string the AI can use in its next turn.</p>
 *
 * <p>Each tool is synchronous from the caller's perspective (uses a latch to
 * wait for async callbacks). Long-running tools (transcription) have a timeout.</p>
 */
public class AIToolExecutor {

    private static final String TAG = "AIToolExecutor";
    private static final long TOOL_TIMEOUT_MS = 120_000; // 2 min for transcription

    public interface ProgressListener {
        void onProgress(@NonNull String task, int percent);
    }

    @Nullable private final ProgressListener progressListener;

    @NonNull private final Context context;
    @NonNull private final ProjectStorage storage;
    @NonNull private final String projectId;

    public AIToolExecutor(@NonNull Context context, @NonNull String projectId) {
        this(context, projectId, null);
    }

    public AIToolExecutor(@NonNull Context context, @NonNull String projectId,
                          @Nullable ProgressListener progressListener) {
        this.context = context.getApplicationContext();
        this.storage = new com.fadcam.ui.faditor.ai.joybot.JoybotStorage(this.context);
        this.projectId = projectId;
        this.progressListener = progressListener;
    }

    /**
     * Execute a tool call and return a result string.
     *
     * @param toolName  the tool to call
     * @param args      JSON arguments for the tool
     * @return result string (success or error message)
     */
    @NonNull
    public String executeTool(@NonNull String toolName, @NonNull JSONObject args) {
        // The action registry (gap F2) answers first; tools not moved into it yet fall through.
        if (com.fadcam.ui.faditor.ai.actions.StudioActions.registry().has(toolName)) {
            return com.fadcam.ui.faditor.ai.actions.StudioActions.execute(
                    context, storage, projectId, toolName, args);
        }
        // Then the app-wide ones (rooms, the Library…), which need no project.
        if (com.fadcam.ui.faditor.ai.actions.AppActions.registry().has(toolName)) {
            return com.fadcam.ui.faditor.ai.actions.AppActions.execute(context, projectId, toolName, args);
        }
        String odd = notANumber(args);
        if (odd != null) return "Error: the number for " + odd + " isn't a real number, so nothing was changed.";
        // The older tools change things too: a locked object (or row) stays as it is, as in the
        // editor (audit 2026-10-18 J12).
        if (projectId != null && !com.fadcam.ui.faditor.ai.actions.AgentTools.isRead(toolName)) {
            FaditorProject lockCheck = storage.load(projectId);
            String locked = lockCheck == null ? null
                    : com.fadcam.ui.faditor.ai.actions.ItemLocks.refusal(toolName, lockCheck.getTimeline(), args);
            if (locked != null) return "Error: " + locked;
        }
        try {
            switch (toolName) {
                case "get_project_state": return toolGetProjectState();
                case "generate_transcript": return toolGenerateTranscript(args);
                case "detect_silence": return toolDetectSilence(args);
                case "apply_edit_script": return toolApplyEditScript(args);
                case "split_clip": return toolSplitClip(args);
                case "delete_clip": return toolDeleteClip(args);
                case "set_clip_speed": return toolSetClipSpeed(args);
                case "set_clip_muted": return toolSetClipMuted(args);
                case "toggle_captions": return toolToggleCaptions(args);
                case "set_caption_style": return toolSetCaptionStyle(args);
                case "set_canvas_preset": return toolSetCanvasPreset(args);
                case "add_text_overlay": return toolAddTextOverlay(args);
                case "remove_text_overlay": return toolRemoveTextOverlay(args);
                case "remove_span": return toolRemoveSpan(args);
                case "add_opacity_keyframe": return toolAddOpacityKeyframe(args);
                case "add_transition": return toolAddTransition(args);
                case "list_broll": return toolListBRoll();
                case "add_broll_overlay": return toolAddBRollOverlay(args);
                case "export_project": return toolExportProject(args);
                case "health_check": return toolHealthCheck();
                case "auto_chapters": return toolAutoChapters(args);
                case "get_transcript": return toolGetTranscript(args);
                case "correct_transcript": return toolCorrectTranscript(args);
                case "retime_words": return toolRetimeWords(args);
                case "synthesize_transcript": return toolSynthesizeTranscript(args);
                case "cut_all_fillers": return toolCutAllFillers(args);
                case "merge_transcripts":
                case "ai_merge_transcript":   // old name: it uses no AI, so the model now sees merge_transcripts
                    return toolMergeTranscripts(args);
                case "ai_enhance": return toolAIEnhance(args);
                // set_clip_duck removed per C5.X — field deleted, reintroduce with C5.E when mixer can honour it.
                case "set_clip_zoom": return toolSetClipZoom(args);
                case "auto_zoom": return toolAutoZoom(args);
                case "generate_slide": return toolGenerateSlide(args);
                case "move_clip_to": return toolMoveClipTo(args);
                case "reorder_clips_by_name": return toolReorderClipsByName(args);
                case "resize_overlay": return toolResizeOverlay(args);
                case "analyze_narrative_structure": return toolAnalyzeNarrativeStructure(args);
                case "suggest_broll_placements": return toolSuggestBrollPlacements(args);
                case "apply_narrative_proposal": return toolApplyNarrativeProposal(args);
                case "apply_broll_proposal": return toolApplyBrollProposal(args);
                case "rename_clip": return toolRenameClip(args);
                case "rename_asset": return toolRenameAsset(args);
                case "describe_clip": return toolDescribeClip(args);
                case "tag_broll_assets": return toolTagBrollAssets(args);
                case "tag_library_media": return toolTagLibraryMedia(args);
                case "find_library_media": return toolFindLibraryMedia(args);
                case "describe_sprite_sheet": return toolDescribeSpriteSheet(args);
                case "describe_sequence": return toolDescribeSequence(args);
                case "edit_sequence": return toolEditSequence(args);
                case "set_sprite_grid": return toolSetSpriteGrid(args);
                case "label_sprite_cells": return toolLabelSpriteCells(args);
                case "tag_sprite_cells": return toolTagSpriteCells(args);
                case "set_sprite_options": return toolSetSpriteOptions(args);
                case "align_sprite_cells": return toolAlignSpriteCells(args);
                case "author_sprite_animation": return toolAuthorSpriteAnimation(args);
                case "apply_sprite_proposal": return toolApplySpriteProposal(args);
                case "author_avatar_rig": return toolAuthorAvatarRig(args);
                case "apply_avatar_rig": return toolApplyAvatarRig(args);
                case "set_audio_volume": return toolSetAudioVolume(args);
                case "set_audio_fade": return toolSetAudioFade(args);
                case "remove_silence": return toolRemoveSilence(args);
                case "add_visualizer": return toolAddVisualizer(args);
                case "set_fades": return toolSetFades(args);
                case "remove_transitions": return toolRemoveTransitions(args);
                case "set_item_time": return toolSetItemTime(args);
                case "rename_item": return toolRenameItem(args);
                default: return "Error: unknown tool '" + toolName + "'";
            }
        } catch (Exception e) {
            FLog.e(TAG, "Tool execution failed: " + toolName, e);
            return "Error: " + e.getMessage();
        }
    }

    /** The first argument that is "NaN" or endless, or null: a clip was really given the speed NaN (BOT2-m). */
    @Nullable
    static String notANumber(@NonNull JSONObject args) {
        for (java.util.Iterator<String> it = args.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = args.opt(k);
            if (v instanceof Number ? Double.isNaN(((Number) v).doubleValue()) || Double.isInfinite(((Number) v).doubleValue())
                    : v instanceof String && ((String) v).trim().matches("[+-]?(NaN|Infinity)")) return k;
        }
        return null;
    }

    private void notifyProgress(@NonNull String task, int percent) {
        if (progressListener != null) {
            progressListener.onProgress(task, Math.max(0, Math.min(100, percent)));
        }
    }

    /** Get a JSON description of all available tools (for the AI system prompt). */
    @NonNull
    public static String getToolDescriptions() {
        return """
            Available tools (emit as JSON: {"tool":"name","args":{...}}):

            1. get_project_state — Get full project info (clips, transcripts, overlays)
               args: {}
            2. generate_transcript — Transcribe a clip's audio (Vosk or Whisper)
               args: {"clipId":"...", "engine":"vosk|whisper"}
            3. detect_silence — Find silent spans in a clip
               args: {"clipId":"...", "sensitivity":0.5}
            4. apply_edit_script — Apply a batch of validated edit operations
               args: {"script":"<EditScript JSON string>"}, optional "leaveAsIs":["soundId"] (see remove_span)
            5. split_clip — Split a clip at a source-time position
               args: {"clipId":"...", "splitMs":12345}
            6. delete_clip — Delete a clip from the timeline
               args: {"clipId":"..."}
            7. set_clip_speed — Set clip playback speed (0.25–4.0)
               args: {"clipId":"...", "speed":1.5}
            8. set_clip_muted — Mute or unmute a clip
               args: {"clipId":"...", "muted":true}
            9. toggle_captions — Enable/disable captions on a clip
               args: {"clipId":"...", "enabled":true}
            10. set_caption_style — Set caption style
                args: {"clipId":"...", "style":"pop|zoom|bounce|boxed|hot"}
            11. set_canvas_preset — Set project canvas aspect ratio
                args: {"preset":"original|16:9|9:16|1:1|4:5|4:3|3:4|21:9, or a size like 1920x640"}
            12. add_text_overlay — Add a text overlay
                args: {"text":"...", "centerX":0.5, "centerY":0.5, "sizeFraction":0.1, "startMs":0, "endMs":999999}
            13. remove_text_overlay — Remove an overlay by id
                args: {"overlayId":"..."}
            14. remove_span — Cut a stretch out of a clip (the rest closes up)
                args: {"clipId":"...", "startMs":0, "endMs":0}, optional "leaveAsIs":["soundId"]
                Other microphones are cut with it, music is not. leaveAsIs: only sounds the PERSON said to
                leave as they are; such a one is out of step from the cut on.
            15. add_opacity_keyframe — Add a fade in/out keyframe (opacity 0=invisible, 1=fully visible)
                args: {"overlayId":"...", "timelineMs":0, "opacity":0.0}
            16. add_transition — Add a transition between/at clips
                args: {"type":"FADE_IN_FROM_BLACK", "durationMs":500, "clipIndex":0, "fuzziness":0.0}
                Valid types: FADE_IN_FROM_BLACK, FADE_OUT_TO_BLACK, FADE_IN_FROM_WHITE, FADE_OUT_TO_WHITE,
                CROSS_DISSOLVE, WIPE_LEFT, WIPE_RIGHT, WIPE_UP, WIPE_DOWN,
                PUSH_LEFT, PUSH_RIGHT, PUSH_UP, PUSH_DOWN
                fuzziness: 0=hard edge, 1=very blurry
            17. list_broll — List available B-roll assets in the shared bucket
                args: {}
            18. add_broll_overlay — Add an image from the B-roll bucket as an overlay
                args: {"assetName":"photo.jpg", "centerX":0.5, "centerY":0.5, "sizeFraction":0.3, "startMs":0, "endMs":5000}
            19. get_transcript — Get the full transcript text for a clip or audio clip
                args: {"clipId":"..."} (clipId may be a video clip or an audio clip)
            19b. correct_transcript — Fix a transcription/caption error on a clip or audio clip: replace a run of words (matched
                by text, case/punctuation-insensitive) with corrected text, keeping the timing. Use this
                when the user points out wrong/missing caption words. Call get_transcript first to see the
                exact words. `replace` empty deletes the run.
                args: {"clipId":"...", "find":"the to eat", "replace":"In the day you eat"} (clipId may be a video clip or an audio clip; with no clipId the first clip of either kind that has a transcript is used)
            20. retime_words — Anchor one or more words to exact timeline times and
                 interpolate the words between them. Use when the user wants specific
                 words to land at specific times (e.g. "set 'in' at 6s, space
                 'the','day' evenly to 'ye'"). Each anchor identifies a word by
                 `index` (0-based) or `word` (case-insensitive text match).
                 Consecutive anchors define a span; words between them are
                 redistributed. distribute: "even" = equal gaps, "by-length" =
                 proportional to character length (default).
                 args: {"clipId":"...", "anchors":[{"word":"in","timeMs":6000},{"index":5,"timeMs":15000}], "distribute":"even"}
            21. synthesize_transcript — Merge Vosk timing + Whisper words + silence data into a "best of both" transcript. Filler words (um/uh) are detected via silence cross-checking and pre-marked as [CUT]. Requires both Vosk and Whisper transcripts to exist.
                args: {"clipId":"...", "runSilence":true, "sensitivity":0.5}
            22. cut_all_fillers — Cut every filler word from a clip: words marked [CUT] plus plain um/uh sounds. An um somebody talks over in another microphone stays, and it says so. If it finds none, synthesize_transcript can find hidden ones.
                args: {"clipId":"..."}, optional "leaveAsIs":["soundId"]: cut whatever is said in that sound, only when the person says so
            23. merge_transcripts — Merge Vosk + Whisper transcripts algorithmically (LCS alignment, picks better word per position)
                args: {"clipId":"..."}
            24. ai_enhance — One-button enhance: generates missing transcripts, detects silence, synthesizes, and cuts fillers for ALL clips
                args: {}
            25. set_clip_zoom — Set punch-in zoom on a clip
                args: {"clipId":"...", "zoom":2.0, "centerX":0.5, "centerY":0.5}
            26. auto_zoom — Detect important words from transcript and apply punch-in zoom
                args: {"clipId":"...", "zoom":2.0}
            27. generate_slide — Design a fully custom ANIMATED slide (chapter card,
                stylized title, animated lower-third) authored as HTML/CSS/GSAP and
                rasterized to real video frames. Use this — NOT add_text_overlay —
                whenever the user asks for a designed, animated, or stylized title /
                chapter card / intro card. add_text_overlay is only plain static text.
                args: {"mode":"fullscreen", "title_or_text":"Introduction",
                       "style_hint":"bold cinematic, dark background, gold accents",
                       "duration_ms_hint":3000,
                       "placement":{"insertAtClipIndex":0}}
                Never put a picture from the web in it unless the person asked for one.
                Need a picture? Use one from the project, or offer to make one.
                Optional "kind" (title|chapter|quote|list|credits) and "mood"
                (calm|bold|playful|cinematic|clean) pick Joybot's built-in design if
                yours can't be used. For quote/list/credits put one item per line.
                mode "overlay" composites the slide TRANSPARENTLY over the video
                (animated lower-third); it needs placement.startMs instead of
                insertAtClipIndex:
                args: {"mode":"overlay", "title_or_text":"Dr. Jane Smith",
                       "style_hint":"lower-third, slide in from left",
                       "duration_ms_hint":4000, "placement":{"startMs":12000}}

            28. analyze_narrative_structure — Read-only. Propose a reordered/trimmed
                sequence for a clip or audio clip: segment its transcript into chunks,
                summarize each, mark KEEP/DROP, and rank kept chunks. Returns a
                proposal for the user to confirm; applies NOTHING. To apply after
                the user confirms, call apply_narrative_proposal (for video clips — it builds
                the splits+reorder reliably, or recut a sound clip in place) rather than hand-writing apply_edit_script.
                args: {"clipId":"..."} (clipId may be a video clip or an audio clip; with no clipId the first clip of either kind that has a transcript is used)
            29. apply_narrative_proposal — Apply a CONFIRMED narrative proposal for a video or sound clip. Pass the
                same chunk list analyze_narrative_structure returned (optionally edited by
                the user's KEEP/DROP/order changes). Builds and atomically applies the
                SPLIT×N + DELETE_CLIP (dropped chunks) + REORDER_CLIPS script with matching ids; other clips on the
                timeline are preserved. Only call AFTER the user confirms. For a sound clip it applies one RECUT_AUDIO_CLIP instead: the kept chunks, in the proposed order, end to end from where the clip started.
                args: {"clipId":"...","chunks":[{"startMs":0,"endMs":47000,"keep":true,
                "order":1}, ...]} (clipId must be a video clip; audio clip ids are rejected with a reason)
            30. apply_broll_proposal — Apply CONFIRMED b-roll cutaways. Pass the accepted
                items from suggest_broll_placements (each must include assetUri). Inserts
                each cutaway atomically (narration audio keeps playing underneath). Only
                call AFTER the user confirms.
                args: {"cutaways":[{"atMs":64000,"durationMs":3500,
                "assetUri":"content://.../clip.mp4"}, ...]}
            31. move_clip_to — Move a clip to a specific position in the timeline.
                Use when the user says e.g. "move Intro to the end", "make the selected clip last", "move this to third place".
                The clip is identified by its id or by matching part of its name/label.
                args: {"clipId":"...", "position":"end|start|3"} or {"namePattern":"Intro", "position":"end"}
                Position can be "start", "end", or a 1-based number ("1", "3", etc.)

            32. reorder_clips_by_name — Reorder clips by matching their names/labels.
                Use when the user says e.g. "make the order: Intro, Scene1, Scene2, Outro".
                args: {"nameOrder":["Intro","Scene1","Scene2","Outro"]}
                Each entry is matched against clip names (case-insensitive contains match).
                Clips not matched stay in their original relative order at the end.
                If clips are on different layers, the tool asks the user to confirm.

            33. rename_clip — Give a single clip your own name by id (or by the name it has). Not its file name.
                Use when the user says e.g. "rename the first clip to Intro".
                args: {"clipId":"...", "newName":"Intro"}

            34. rename_asset — Batch rename clips whose names/labels contain a pattern.
                Use when the user says e.g. "rename all IMG_ clips to Vacation".
                args: {"namePattern":"IMG_", "newName":"Vacation", "startIndex":1}
                startIndex is the starting counter for numbered suffixes (default 1).
                Result: "Vacation 1", "Vacation 2", ...

            35. describe_clip — Show detailed info about a clip (name, duration, source, overlays).
                Use when the user wants to know about a specific clip.
                args: {"clipId":"..."}

            36. resize_overlay — Resize a text/image overlay by percentage.
                Use when the user says e.g. "make the title bigger", "shrink the logo by 50%".
                args: {"overlayId":"...", "percentChange":50} (positive = bigger, negative = smaller)
                Or: {"overlayId":"...", "sizeFraction":0.15} (absolute size as fraction of screen height)

            37. suggest_broll_placements — Read-only. Suggest documentary-style b-roll
                cutaways for a VIDEO clip (b-roll replaces the visible frame while the original narration
                keeps playing). Returns guardrail-checked candidates with reasons;
                applies NOTHING. To apply after confirmation, emit apply_edit_script
                with INSERT_BROLL_CUTAWAY per accepted suggestion. Audio clips return an error: b-roll cutaways (INSERT_BROLL_CUTAWAY) require a video clip target and have no meaning for an audio clip.
                args: {"clipId":"..."} (clipId must be a video clip; audio clip ids are rejected with a reason; with no clipId the first video clip that has a transcript is used)

            38. tag_broll_assets — Vision-tag the b-roll bucket: extracts a thumbnail
                from each untagged image/video asset, sends it to the configured
                multimodal model, and caches searchable tags + a one-line description.
                Cached tags automatically improve list_broll and
                suggest_broll_placements matching. Run this when b-roll suggestions
                seem to be matching only on filenames.
                args: {"maxAssets":10 (optional, cap per call), "force":false (retag all)}

            38b. tag_library_media — Look at every picture and video in the whole Library (not just the b-roll
                bucket) once with the seeing model and remember what is in them. Cached: items already tagged
                are skipped; edited or replaced files are tagged again. Paces itself for free models and stops
                politely when the service says slow down.
                args: {"maxAssets":10 (optional, cap per call)}

            38c. find_library_media — Search the Library by what is IN the pictures and videos ("beach shots",
                "my dog"). Uses the tags from tag_library_media; says how many items still wait to be tagged.
                args: {"query":"beach sunset", "limit":8 (optional)}

            39. set_audio_volume — Set an audio clip's volume (0.0-2.0). A film clip or floating video too (clipId). For one moment only use set_volume_point. Use for "make the music quieter", "even out my levels".
                args: {"audioClipId":"...", "volume":0.5} or {"clipId":"...", "volume":0.5}
            40. set_audio_fade — Set fade in/out for an audio clip (ms). 0 removes the fade. Use for "fade in the music".
                args: {"audioClipId":"...", "fadeInMs":500, "fadeOutMs":500}
            41. remove_silence — FIND and CUT the silent stretches of a film clip (each cut can be tapped back) or of a sound (what follows closes up) in one go. Where somebody talks in another microphone it stays, and it says so. Use for "remove silences", "tighten the pauses".
                args: {"clipId":"...", "sensitivity":0.5}, optional "leaveAsIs":["soundId"] (see cut_all_fillers)
            42c. set_fades — FADE HANDLES on clips and layers: fade in from black (or from nothing, for a layer) at an item's start, fade out at its end. Not transitions. Use for "fade every clip in and out over 2 seconds", "remove the fades on my clips" (fadeInMs/fadeOutMs 0).
                args: {"which":"clips|layers|audio|everything", "fadeInMs":2000, "fadeOutMs":2000} or {"ids":["..."], "fadeOutMs":1000}
            42d. remove_transitions — Remove TRANSITIONS (the effects BETWEEN two clips, incl. FADE_*_BLACK at a seam). kind "fades" removes only the fade-type ones.
                args: {"kind":"all|fades"} or {"seams":[0,2]}
            42e. set_item_time — When ANY item (clip, picture, text, sprite, visualizer, adjustment, audio) starts/ends on the timeline, in timeline ms. "Make it end here" = endMs at the playhead. Spine clips get trimmed (the video's length changes).
                args: {"id":"...", "endMs":5200} or {"id":"...", "startMs":1000, "endMs":4000}
            42f. rename_item — Give ANY clip or layer your own name ("Cat 2"). args: {"id":"<id or the name it has now>", "name":"Cat 2"}. Not the file name. If two items share a name you get a question: ask the person which, then use the id.
            42g. look — SEE something in the project: the picture comes back attached to the tool result. Use it whenever the job depends on what something LOOKS like — naming a sprite sheet's cells, building its animations ("these are my character's expressions, label them"), choosing B-roll or a thumbnail, judging whether text reads over a background, describing a clip. A sprite sheet comes back with its grid drawn on and every cell NUMBERED with the index label_sprite_cells / author_sprite_animation use. "playhead" shows the FINISHED video at a moment, exactly as it exports (titles, pictures, sprites, visualizers, grade, crop, effects), with the ids of what is on screen there: use it for "is the title readable", "does the picture cover the face", "is the visualizer behind the text", and look again after a change to check it. Look first, then act; don't guess from names. Only works with a model that can see pictures.
                args: {"id":"<playhead | sprite sheet id | sprite layer id | picture layer id | clip id>"} optional "atMs": for playhead, ms on the timeline (default the playhead); for a clip, ms into it (default its middle). Optional "source":true with playhead = only the main clip's raw frame, no layers (quicker)
            42h. auto_chapters — Split a clip into chapters from its transcript: a new chapter starts at a long pause or a sentence end (at most 12). Lists each start time with the first few words. Use for "make chapters" or "where do the topics change". Needs a transcript first (generate_transcript).
                args: {"clipId":"..."}
            42i. health_check — Check the project for problems: clips with no source, zero or inverted trims, zero-length clips, overlays with an invalid time range. Says "No issues found" with counts of clips, overlays and audio clips when clean. Use for "is anything broken" or "check my project".
                args: {}
            42j. export_project — Does NOT export anything. Use when they ask to export: it tells them to close the chat and tap the Export button (green upload icon) in the editor.
                args: {}
            42b. add_visualizer — Add a waveform/spectrum visualizer that dances to a clip's sound, over that clip's whole length. Use for "add a visualizer", "make the music move on screen".
                args: {"audioClipId":"..."} (or a video clip id; omit to use the first audio clip), optional "style":"spectrum_mirror"

            EditScript ops for the above (use with apply_edit_script):
              SPLIT_CLIP_AT_TIME {"type":"SPLIT_CLIP_AT_TIME","clipId":"...","atSourceMs":184500,
                "firstClipId":"...","secondClipId":"..."}  (ids optional)
              REORDER_CLIPS {"type":"REORDER_CLIPS","newOrder":["id7","id2","id9"]}
                (list EVERY clip id: a list that leaves one out is refused)
              DELETE_CLIP {"type":"DELETE_CLIP","clipId":"id2"}  (takes a whole clip out)
              INSERT_BROLL_CUTAWAY {"type":"INSERT_BROLL_CUTAWAY","atMs":64000,
                "durationMs":3500,"assetUri":"content://.../clip.mp4"}

            33b. describe_sprite_sheet — Read-only. Inspect a sprite sheet: image
                dimensions, its grid (cols/rows/margins/spacing — the sheet's stored
                grid, or an auto-detected suggestion for a raw image), and per-cell
                bounding boxes + occupancy (fraction of non-transparent pixels) + any
                existing cell names, and "animationTiming": each animation's [cell, ticks held]
                frames, fps, total ticks and seconds (a dope sheet). Use before author_avatar_rig to understand what art
                is on the sheet. Deterministic, no network. Omit both args to list the
                project's sheets.
                args: {"sheetId":"..."}  OR  {"imageUri":"file://…|content://…"}

            33c. set_sprite_grid — Set a sheet's grid/margins/spacing/fps. The companion to
                describe_sprite_sheet, which suggests a grid but could not apply one. Every
                field is optional; absent means leave it alone. REFUSES to change cols/rows
                on a sheet that already has saved animations, because frames are cell
                INDICES and reshaping the grid renumbers every cell.
                args: {"sheetId":"...","cols":8,"rows":4,"marginX":0,"marginY":0,
                       "spacingX":0,"spacingY":0,"fps":12}

            33d. author_sprite_animation — Create a NAMED animation on a sheet: an ordered
                run of cell indices with a cadence. This is the one people give up on doing
                by hand. Cells are numbered from 0, left to right, top to bottom; a range
                ("0-3") or a cell's saved name also works. Frames are checked against the
                sheet's cells before anything is saved. Once saved, place_sprite puts it on
                the video. "weights" is optional and parallel to "frames" — how many ticks
                each frame is HELD (1 = normal, 2 = "on twos"); omit it for uniform timing.
                "fps" 0 or absent = inherit the sheet's fps.
                args: {"sheetId":"...","name":"walk","frames":[0,1,2,3],
                       "type":"loop|pingpong|once","fps":12,"weights":[2,1,1,2]}

            33e. label_sprite_cells — NAME cells ("idle", "walk_01"). Names are what make
                authoring conversational: "loop the walk frames" is only answerable if the
                sheet knows which cells those are. Use describe_sprite_sheet's per-cell
                occupancy and bounding boxes to decide. An empty name clears one.
                Out-of-range cells are reported back, never silently skipped.
                args: {"sheetId":"...","labels":{"0":"idle","1":"walk_01","2":""}}

            33i. align_sprite_cells — Line the drawings up, as SpriteLab's Auto-centre and Feet
                buttons do: mode "centre" puts each cell's drawing on the pivot; mode "feet" lines up
                every drawing's bottom edge (use it for walks and runs: centring a walk makes it
                skate) and centres only across. cells: which (default all with a drawing). Sets each
                cell's offset outright, so running it twice changes nothing more.
                args: {"sheetId":"...","mode":"feet","cells":[0,1,2,3]}

            33h. set_sprite_options — A sheet's PIVOT (the point it turns and stands on, 0..1 of a
                cell: 0.5,1 = bottom centre, for feet on the ground), its BACKGROUND KEY (a colour made
                see-through, "#RRGGBB", "green" or "none"; tolerance in percent 0..50) and its MOUTH
                SHAPES for lip-sync: visemes REST, AA, EE, OO, CLOSURE (m b p), FRIC (f v s), each the
                cell that draws it (-1 clears one). Give only what changes. Grid and fps: set_sprite_grid.
                args: {"sheetId":"...","pivot":{"x":0.5,"y":1},"key":"#00FF00","tolerance":15,
                       "visemes":{"REST":0,"AA":2,"MBP":5}}

            33g. tag_sprite_cells — TAG cells so they can be found as a group across the sheet
                ("mouth", "blink", "hand", "open"). A name says what one cell is; tags say
                which family it belongs to (a lip-sync finds every "mouth", a puppet every
                "hand"). A cell can carry several. mode "add" (default) keeps its tags and adds
                these, "set" replaces them, "remove" takes these off (no tags: all of them).
                Tags are lowercase, as SpriteLab writes them. describe_sprite_sheet lists every
                cell's names and tags first. Out-of-range cells are reported back.
                args: {"sheetId":"...","tags":{"0":["mouth","closed"],"1":"mouth, open"},"mode":"add|set|remove"}

            33f. apply_sprite_proposal — Apply grid + labels + animations in ONE call, when
                you have just inspected a sheet and want to say "it is 8x4, these are the
                walk frames, here is the cycle" as a single thought. Each part is validated
                by the same rules as its individual tool; grid failure stops before any
                change is made.
                args: {"sheetId":"...","proposal":{
                         "grid":{"cols":8,"rows":4},
                         "labels":{"0":"idle"},
                         "animations":[{"name":"walk","frames":[0,1,2,3],"type":"loop"}]}}

            33c. describe_sequence — Read-only. An IMAGE SEQUENCE's timing: frameCount,
                the WEIGHT array, fps, run length, loop mode, resize mode, and whether a
                neighbour is cutting it short. Omit objectId to list the project's
                sequences. Timing model: every frame has a weight (default 1) and
                frame_duration = total x weight / sum(weights); fps = sum(weights) /
                totalSeconds. Frame indices are 0-based. Speak in FRAMES and WEIGHTS,
                never pixels or per-frame ms.
                args: {"objectId":"..."}   (or {} to list)

            33d. edit_sequence — Change an image sequence's timing. One op per call.
                Reports the state it finds AFTER the edit, so trust the returned numbers
                rather than assuming your arguments applied.
                args: {"objectId":"...","op":"<one of below>", …}
                  setWeights       {"weights":[1,1,5,1,…]}  — must be EXACTLY frameCount
                                   long; a mismatch is refused, not padded.
                  applyStride      {"start":0,"every":6,"weight":5}
                                   "every 6th frame holds for five". "On twos" is
                                   {"start":0,"every":1,"weight":2}.
                  applyRamp        {"fromIdx":0,"toIdx":40,"w0":4,"w1":1,
                                   "ease":"EASE_IN_OUT"} — "gradually getting faster".
                  setTotalDuration {"ms":8000}  (or {"duration":"2m30s"})
                  setFrameRate     {"fps":12}
                  setLoop          {"mode":"NONE|LOOP|PING_PONG"}  — ping-pong preserves
                                   each frame's weight when it mirrors.
                  setResizeMode    {"mode":"RELATIVE|ABSOLUTE"} — what dragging the
                                   object's edge MEANS: retime everything (RELATIVE) or
                                   add/remove frames (ABSOLUTE).
                  reorder          {"order":"REVERSE|SHUFFLE"} — weights travel with
                                   their frames.
                Adding holds LENGTHENS the object; it does not speed the other frames up.

            39. author_avatar_rig — Propose an AVATAR PUPPET RIG (Avatar Studio) for the
                user to confirm. Emit rig JSON against the BUILT-IN BIPED TEMPLATE:
                canonical part ids head/body/armL/armR/handL/handR/mouth (body is the
                root; head/armL/armR parent to body; handL/handR parent to their arm;
                mouth parents to head), each part referencing a project sheetId (call
                describe_sprite_sheet / get_project_state to get sheet ids). Domains:
                a 3×3 head grid (driverX yaw, driverY pitch) and 1-D 5-cell limb strips
                (driverX angle). Leave pose-cell EXTREMES unauthored — the human arms
                them in Avatar Studio (AI does structure, human does taste). The tool
                VALIDATES (unknown part names, missing sheets, malformed domains → it
                returns the reasons for you to fix and re-emit) then shows the user a
                confirm card. WAIT for them to Apply; on a chat go-ahead call
                apply_avatar_rig with the same rig. Rig JSON shape:
                {"name":"Dino","parts":[{"id":"body","sheetId":"<id>","anchorX":0.5,
                "anchorY":0.85},{"id":"head","sheetId":"<id>","parentId":"body",
                "anchorX":0.5,"anchorY":0.9}, …],"domains":[{"id":"head","driverX":"yaw",
                "driverY":"pitch","cols":3,"rows":3},{"id":"armL","driverX":"angle",
                "cols":5,"rows":1}]}
                args: {"rig":{ …rig JSON object… }}
            40. apply_avatar_rig — Apply a CONFIRMED avatar rig: registers it in the
                project. Only call AFTER the user confirms (or use the Apply card).
                args: {"rig":{ …the same rig JSON… }}
            """
            // Registered actions (gap F2) describe themselves, numbered on from the list above.
            + com.fadcam.ui.faditor.ai.actions.AgentTools.docsText("49")
            + com.fadcam.ui.faditor.ai.actions.StudioActions.registry().docsText(50)
            + com.fadcam.ui.faditor.ai.actions.AppActions.registry().docsText(200)
            + """

            To call a tool, respond with ONLY a JSON object:
            {"tool":"generate_transcript","args":{"clipId":"abc123","engine":"vosk"}}
            """;
    }

    // ── Tool implementations ───────────────────────────────────────

    private String toolGetProjectState() {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        return buildProjectSummary(proj);
    }

    /**
     * The model a transcription runs with: the engine asked for when it is on the phone, else any that is, so nobody waits
     * for a download to get words. {@code only}: this engine or nothing. Comparing two engines is no comparison when the
     * second quietly runs the first again.
     *
     * <p>With nothing suitable on the phone the engine fetches its model on first use (with progress), so one is picked
     * and it is let: the small fast one, unless Whisper was asked for by name.</p>
     */
    @NonNull
    public static TranscriptionEngine.ModelType modelFor(@NonNull String engine, boolean only,
            @NonNull java.util.function.Predicate<TranscriptionEngine.ModelType> ready) {
        for (TranscriptionEngine.ModelType mt : TranscriptionEngine.ModelType.values()) {
            if (mt.engine.name().equalsIgnoreCase(engine) && ready.test(mt)) return mt;
        }
        if (!only) for (TranscriptionEngine.ModelType mt : TranscriptionEngine.ModelType.values()) if (ready.test(mt)) return mt;
        return "whisper".equalsIgnoreCase(engine)
                ? TranscriptionEngine.ModelType.WHISPER_BASE_EN : TranscriptionEngine.ModelType.FAST;
    }

    private String toolGenerateTranscript(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String engine = args.optString("engine", "vosk");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        TranscriptionEngine te = new TranscriptionEngine(context);
        final TranscriptionEngine.ModelType finalModelType =
                modelFor(engine, args.optBoolean("thisEngineOnly", false), te::isModelReady);
        // A fixed two minutes failed every clip longer than a few minutes. Allow for a one-time model
        // download plus roughly twice real time, up to 45 minutes.
        final long timeoutMs = Math.min(45 * 60_000L,
                TOOL_TIMEOUT_MS + 2L * Math.max(0, clip.getOutPointMs() - clip.getInPointMs()));

        AtomicReference<String> resultRef = new AtomicReference<>(null);
        CountDownLatch latch = new CountDownLatch(1);

        notifyProgress("Generating " + finalModelType.engine + " transcript", 0);
        te.transcribe(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(),
                finalModelType, new TranscriptionEngine.Callback() {
                    @Override
                    public void onProgress(@NonNull String message, float progress) {
                        notifyProgress(message, Math.round(progress * 100f));
                    }

                    @Override
                    public void onResult(@NonNull Transcript transcript) {
                        NamedTranscript nt = new NamedTranscript(
                                finalModelType.label, finalModelType.engine.name().toLowerCase(), transcript);
                        // Read the project AGAIN now, not the copy loaded before a transcription
                        // that can take minutes: anything changed meanwhile (by the person in the
                        // editor, or an earlier step) must survive this save.
                        FaditorProject fresh = storage.load(projectId);
                        Clip target = fresh == null ? null : findClip(fresh, clipId);
                        if (target == null || !sameSource(target, clip)) {
                            // Deleted or swapped while it was transcribed: never save the old copy
                            // of the project to bring it back (audit 2026-10-18 J2).
                            resultRef.set("Error: that clip was removed or changed while it was being"
                                    + " transcribed, so the transcript wasn't added. Run it again if it's still wanted.");
                            latch.countDown();
                            return;
                        }
                        target.addTranscript(nt);
                        // Re-running the same model REPLACES its previous run instead of
                        // stacking another near-identical copy in project.json. Only
                        // un-edited, non-active older runs of the same engine+label are
                        // dropped (see TranscriptDedup's conservative rule); guarded on a
                        // non-empty result so an empty run can never displace real words.
                        if (!transcript.words.isEmpty()) {
                            com.fadcam.ui.faditor.transcript.TranscriptDedup.dedupClip(target, true);
                        }
                        storage.save(fresh);
                        AIChatState.signalModified(projectId);
                        resultRef.set("Transcript generated successfully. "
                                + transcript.words.size() + " words. Engine: "
                                + finalModelType.engine + ", Model: " + finalModelType.label);
                        notifyProgress("Transcript saved", 100);
                        latch.countDown();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        resultRef.set("Error transcribing: " + message);
                        latch.countDown();
                    }
                });

        try {
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                return "Error: transcription timed out after " + (timeoutMs / 60_000) + " minutes";
            }
        } catch (InterruptedException e) {
            return "Error: transcription interrupted";
        }
        te.shutdown();
        return resultRef.get();
    }

    /** The same media file: an analysis of {@code then} still describes {@code now}. */
    private static boolean sameSource(@NonNull Clip now, @NonNull Clip then) {
        return java.util.Objects.equals(now.getSourceUri(), then.getSourceUri());
    }

    private String toolDetectSilence(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        float sensitivity = (float) args.optDouble("sensitivity", 0.5);
        if (args.optBoolean("cut", false)) return cutSilences(clipId, sensitivity, args);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        AtomicReference<String> resultRef = new AtomicReference<>(null);
        CountDownLatch latch = new CountDownLatch(1);

        notifyProgress("Detecting silence", 0);
        SilenceDetector sd = new SilenceDetector(context);
        sd.detect(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(),
                sensitivity, new SilenceDetector.Callback() {
                    @Override
                    public void onResult(@NonNull List<long[]> keepRangesMs,
                                         int gapsRemoved, long msSaved) {
                        // Convert keep ranges to silence gaps (the parts NOT in keep ranges)
                        List<long[]> silenceSpans = new ArrayList<>();
                        long cursor = clip.getInPointMs();
                        for (long[] keep : keepRangesMs) {
                            if (keep[0] > cursor) {
                                silenceSpans.add(new long[]{cursor, keep[0]});
                            }
                            cursor = Math.max(cursor, keep[1]);
                        }
                        if (cursor < clip.getOutPointMs()) {
                            silenceSpans.add(new long[]{cursor, clip.getOutPointMs()});
                        }

                        // Save into the project as it is NOW, touching only this clip: the person
                        // may have edited meanwhile (audit 2026-10-18 J2). A clip deleted, swapped
                        // or re-trimmed meanwhile gets nothing: these spans describe the old one.
                        FaditorProject fresh = storage.load(projectId);
                        Clip target = fresh == null ? null : findClip(fresh, clipId);
                        if (target == null || !sameSource(target, clip)
                                || target.getInPointMs() != clip.getInPointMs()
                                || target.getOutPointMs() != clip.getOutPointMs()) {
                            resultRef.set("Error: that clip was removed or changed while it was being"
                                    + " checked for silences, so nothing was saved. Run it again if it's still wanted.");
                            latch.countDown();
                            return;
                        }
                        target.setSilenceCandidates(silenceSpans);
                        storage.save(fresh);
                        AIChatState.signalModified(projectId);

                        StringBuilder sb = new StringBuilder();
                        sb.append("Silence detection complete. Found ")
                                .append(silenceSpans.size())
                                .append(" silent spans (").append(msSaved)
                                .append("ms total):\n");
                        for (int i = 0; i < silenceSpans.size(); i++) {
                            long[] s = silenceSpans.get(i);
                            sb.append("  ").append(i + 1).append(": ")
                                    .append(s[0]).append("-").append(s[1])
                                    .append("ms (").append(s[1] - s[0]).append("ms)\n");
                        }
                        resultRef.set(sb.toString());
                        notifyProgress("Silence saved", 100);
                        latch.countDown();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        resultRef.set("Error: " + e.getMessage());
                        latch.countDown();
                    }
                });

        try {
            if (!latch.await(TOOL_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                return "Error: silence detection timed out";
            }
        } catch (InterruptedException e) {
            return "Error: interrupted";
        }
        sd.shutdown();
        return resultRef.get();
    }

    private String toolApplyEditScript(@NonNull JSONObject args) {
        String scriptJson = args.optString("script", "");
        if (scriptJson.isEmpty()) return "Error: 'script' is required";

        try {
            EditScript script = EditScript.fromJson(scriptJson);
            com.fadcam.ui.faditor.ai.actions.OtherMics mics = com.fadcam.ui.faditor.ai.actions.OtherMics.of(context, () -> storage.load(projectId), script, args);
            if (mics.stop != null || mics.project == null) return "Error: " + mics.stop;
            FaditorProject proj = mics.project;
            EditScriptApplier applier = new EditScriptApplier();
            applier.setContext(context);
            applier.setAlongWithFilm(mics.along);
            // apply() validates internally (statically for normal scripts, by simulation for
            // structural SPLIT/REORDER scripts whose ops depend on each other), so no separate
            // validate() call here — a standalone validate can't see cross-op id dependencies.
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (result.success) {
                storage.save(proj);
                // The script's description becomes the undo-history label for this step.
                AIChatState.signalModified(projectId, script.getDescription());
                return "Applied " + result.appliedCount + " operations successfully." + mics.said;
            } else {
                return "Apply failed: " + result.error;
            }
        } catch (EditScript.EditScriptException e) {
            return "Error parsing edit script: " + e.getMessage();
        }
    }

    // ── Generated slides (AI-authored animated HTML) ─────────────────

    private String toolGenerateSlide(@NonNull JSONObject args) {
        String mode = args.optString("mode", SlideContract.MODE_FULLSCREEN);
        if (!SlideContract.MODE_FULLSCREEN.equals(mode)
                && !SlideContract.MODE_OVERLAY.equals(mode)) {
            mode = SlideContract.MODE_FULLSCREEN;
        }
        String text = args.optString("title_or_text", args.optString("text", "")).trim();
        if (text.isEmpty()) return "Error: 'title_or_text' is required";
        String styleHint = args.optString("style_hint", "clean, modern, high-contrast");
        long durationMs = Math.max(800, Math.min(20000,
                args.optLong("duration_ms_hint", 3000)));

        int insertIndex = -1;
        long startMs = 0;
        JSONObject placement = args.optJSONObject("placement");
        if (placement != null && placement.has("insertAtClipIndex")) {
            insertIndex = placement.optInt("insertAtClipIndex", -1);
        }
        if (placement != null && placement.has("startMs")) {
            startMs = Math.max(0, placement.optLong("startMs", 0));
        }

        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        int[] dims = SlideFiles.dimensionsFor(proj);
        int w = dims[0], h = dims[1];

        // Author the HTML (model → validate → retry once → built-in fallback).
        String[] authored = authorSlideHtml(mode, text, styleHint, durationMs, w, h,
                args.optString("kind", ""), args.optString("mood", ""), args.optBoolean("built_in", false));
        String html = authored[0];
        String usedModel = authored[1];

        try {
            File projectDir = storage.projectDir(projectId);
            String clipId = UUID.randomUUID().toString();
            File htmlFile = SlideFiles.writeHtml(projectDir, clipId, html);
            String hash = SlideFiles.contentHash(html, w, h, durationMs);

            JSONObject opObj = new JSONObject();
            opObj.put("type", "ADD_GENERATED_SLIDE");
            opObj.put("mode", mode);
            opObj.put("title_or_text", text);
            opObj.put("styleHint", styleHint);
            opObj.put("durationMsHint", durationMs);
            opObj.put("clipId", clipId);
            opObj.put("htmlUri", Uri.fromFile(htmlFile).toString());
            opObj.put("contentHash", hash);
            if (usedModel != null) opObj.put("sourceModel", usedModel);
            if (insertIndex >= 0) opObj.put("insertAtClipIndex", insertIndex);
            if (SlideContract.MODE_OVERLAY.equals(mode)) opObj.put("startMs", startMs);

            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Add generated slide: " + text);
            scriptObj.put("operations", new JSONArray().put(opObj));

            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            applier.setContext(context);
            String validationError = applier.validate(proj, script);
            if (validationError != null) return "Validation failed: " + validationError;
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Apply failed: " + result.error;

            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Created animated slide \"" + text + "\" (clip " + clipId + ", "
                    + w + "x" + h + ", " + durationMs + "ms, "
                    + (usedModel != null ? "model-authored" : "built-in template")
                    + "). It will render to video on export." + SlideActions.webWords(context, projectId, html, null);
        } catch (Exception e) {
            FLog.e(TAG, "generate_slide failed", e);
            return "Error: " + e.getMessage();
        }
    }

    /**
     * @return [html, usedModelOrNull] — model is null when the built-in fallback
     *         template was used (no API key, or two failed validations).
     */
    @NonNull
    private String[] authorSlideHtml(@NonNull String mode, @NonNull String text,
                                     @NonNull String styleHint, long durationMs,
                                     int w, int h, @NonNull String kind, @NonNull String mood,
                                     boolean builtIn) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        String apiKey = AiKey.get(context);
        String model = prefs.sharedPreferences.getString("ai_model", "openrouter/free");

        // built_in: the phone's own design, no model call (BOT-7: a new project's first card).
        if (builtIn || !AiService.ready(context, apiKey)) {
            return new String[]{builtInSlide(w, h, mode, text, durationMs, kind, mood), null};
        }

        String system = SlideContract.buildSystemPrompt(w, h, mode, text, styleHint, durationMs);
        if (SlideOffline.askedFor(AIChatState.liveAsk, "a place nobody named")) {
            system += "\n\nThe person asked for something from the web. Only that may be loaded, from an https:// address "
                    + "they gave or one you are sure of. Their words: " + AIChatState.liveAsk;
        }
        String reply = callOpenRouterForHtml(apiKey, model, system, text);
        if (reply != null) {
            String html = SlideContract.stripFences(reply);
            String reason = SlideContract.validate(html);
            // Joybot never puts in something from the web that the person didn't ask for (owner, 12-23).
            if (reason == null && SlideActions.webNotAskedFor(html, null).isEmpty()) {
                return new String[]{html, model};
            }
            if (reason == null) reason = "it loads something from the internet that nobody asked for. Everything must be inside the one file";
            String correction = system + "\n\nYour previous output violated: " + reason
                    + ". Fix and resend, raw HTML only.";
            String reply2 = callOpenRouterForHtml(apiKey, model, correction, text);
            if (reply2 != null) {
                String html2 = SlideContract.stripFences(reply2);
                if (SlideContract.validate(html2) == null && SlideActions.webNotAskedFor(html2, null).isEmpty()) {
                    return new String[]{html2, model};
                }
            }
        }
        // Never let a bad model response break the user's project.
        return new String[]{builtInSlide(w, h, mode, text, durationMs, kind, mood), null};
    }

    /**
     * The no-model slide: Joybot's designed kind × mood when the request names them (the slide
     * wizard does), else the plain fade. Overlays keep the plain fade: the designs paint a
     * background, and an overlay must stay see-through.
     */
    @NonNull
    private static String builtInSlide(int w, int h, @NonNull String mode, @NonNull String text,
                                       long durationMs, @NonNull String kind, @NonNull String mood) {
        if (com.fadcam.ui.faditor.slides.SlideDesigns.knows(kind, mood)) {
            return com.fadcam.ui.faditor.slides.SlideDesigns.build(w, h, kind, mood, text, durationMs,
                    SlideContract.MODE_OVERLAY.equals(mode));
        }
        return SlideContract.buildFallbackHtml(w, h, mode, text, durationMs);
    }

    @Nullable
    private String callOpenRouterForHtml(@NonNull String apiKey, @NonNull String model,
                                         @NonNull String system, @NonNull String user) {
        try {
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system").put("content", system));
            messages.put(new JSONObject().put("role", "user").put("content", user));
            return AiRequest.complete(context, model, apiKey, messages, 4096, 0.6, 90);
        } catch (Exception e) {
            FLog.e(TAG, "callOpenRouterForHtml failed", e);
            return null;
        }
    }

    // ── AI narrative + b-roll suggestions (read-only; propose then confirm) ──

    private static final String NARRATIVE_PROMPT = """
        You are an editorial assistant restructuring a single continuous recording
        into the clearest, most persuasive sequence of segments.
        INPUT: a transcript as words with [startMs-endMs] in source time, excluding
        already-removed spans.
        TASK:
        1. Segment into coherent chunks (one complete thought each). Prefer natural
           pauses; never split mid-sentence.
        2. One-sentence summary per chunk.
        3. KEEP or DROP each chunk. Drop only chunks you're confident weaken the
           argument (redundant restatements, tangents, false starts). When unsure, keep.
        4. Order KEPT chunks for the strongest case (may differ from recording order).
        OUTPUT: ONLY a JSON array, no commentary:
        [ { "startMs":12000, "endMs":47000, "summary":"...", "keep":true, "order":1 } ]
        "order" is 1-based among kept chunks; dropped chunks get null.
        """;

    private static final String BROLL_PROMPT = """
        You are a documentary editor choosing supplementary b-roll footage.
        INPUT: the narration transcript with timestamps, and a catalog of available
        b-roll assets (filename, type).
        TASK: Identify moments that would benefit from a visual cutaway (the narrator
        describes something visually demonstrable, references a concrete object/place/
        process, or a long static stretch needs a visual break). For each, choose the
        single best-matching available asset by filename. Do not use the same asset
        more than twice. Never suggest a cutaway shorter than 1.5s or longer than 8s,
        nor inside the first or last 2s of the recording.
        OUTPUT: ONLY a JSON array, no commentary:
        [ { "atMs":64000, "durationMs":3500, "assetName":"sunset.mp4", "reason":"..." } ]
        """;

    private String toolAnalyzeNarrativeStructure(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String hostId = clipId;
        if (hostId.isEmpty()) {
            // Do not default to getClip(0) — on a music project that is the auto-blank
            // black spacer ("Blank (auto)"), which never has a transcript. Follow
            // correct_transcript's precedent: the first clip of either kind that actually
            // HAS a transcript.
            for (int i = 0; i < proj.getTimeline().getClipCount(); i++) {
                String cid = proj.getTimeline().getClip(i).getId();
                if (findActiveTranscript(proj, cid) != null) { hostId = cid; break; }
            }
            if (hostId.isEmpty()) {
                for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
                    if (ac != null && findActiveTranscript(proj, ac.getId()) != null) {
                        hostId = ac.getId(); break;
                    }
                }
            }
            if (hostId.isEmpty())
                return "Error: no clip with a transcript found. Generate a transcript first. (The first video clip is often \"Blank (auto)\" and never has one — a transcript on an audio clip is valid.)";
        }
        boolean isVideo = findClip(proj, hostId) != null;
        boolean isAudio = findAudioClip(proj, hostId) != null;
        if (!isVideo && !isAudio) return "Error: clip not found: " + clipId;
        NamedTranscript nt = findActiveTranscript(proj, hostId);
        if (nt == null || nt.transcript.words.isEmpty())
            return "Error: clip has no transcript. Run generate_transcript first.";
        long inPoint; long outPoint;
        if (isVideo) {
            Clip c = findClip(proj, hostId);
            inPoint = c.getInPointMs(); outPoint = c.getOutPointMs();
        } else {
            com.fadcam.ui.faditor.model.AudioClip ac = findAudioClip(proj, hostId);
            inPoint = ac.getInPointMs(); outPoint = ac.getOutPointMs();
        }
        com.fadcam.ui.faditor.transcript.Transcript windowed =
                nt.transcript.windowed(inPoint, outPoint);
        if (windowed.words.isEmpty())
            return "Error: no transcript words in clip's visible region. Run generate_transcript first.";

        StringBuilder words = new StringBuilder();
        for (var w : windowed.words) {
            if (w.struck) continue;
            words.append("[").append(w.startMs).append("-").append(w.endMs).append("] ")
                    .append(w.text).append("\n");
        }
        String[] km = apiKeyModel();
        if (km == null) return "Error: no AI API key configured (Settings → AI).";

        String reply = callOpenRouterForHtml(km[0], km[1], NARRATIVE_PROMPT, words.toString());
        if (reply == null) return "Error: model call failed.";
        String json = SlideContract.stripFences(reply).trim();
        // Machine-parseable sentinel so the chat layer can render a visual KEEP/DROP card; the
        // human text below keeps the transcript readable and the conversational apply path working.
        String payload = "{\"clipId\":\"" + hostId + "\",\"chunks\":" + json + "}";
        return "@@PROPOSAL:narrative@@" + payload + "\n"
                + "NARRATIVE PROPOSAL for clip " + hostId
                + " (read-only — confirm before applying):\n" + json
                + "\n\nA confirmation card is shown to the user — WAIT for them to review and tap Apply."
                + " If they instead tell you to apply in chat, call apply_narrative_proposal with"
                + " {\"clipId\":\"" + hostId + "\",\"chunks\":<this array>} (it builds the"
                + " splits+reorder with matching ids). Drop a chunk by setting keep:false.";
    }

    /**
     * Apply a CONFIRMED narrative proposal: split one clip into chunks at the proposed boundaries and
     * reorder/drop them. Builds a deterministic {@code [SPLIT_CLIP_AT_TIME×(N-1), REORDER_CLIPS]}
     * script with matching ids (the second-half id of each split is pinned, so REORDER can reference
     * it) and applies it atomically via {@link EditScriptApplier} (which validates structural scripts
     * by simulation). Clips other than the target are preserved in their original positions.
     */
    /**
     * Decision 5 (narrative spec): snap a proposed chunk boundary to the middle
     * of the nearest detected silence gap within 300ms — cutting mid-silence is
     * the cleanest possible cut. Returns the original boundary when no gap is
     * near or the gap's midpoint would leave the clip trim.
     */
    private static long snapBoundaryToSilence(long boundary,
                                              @Nullable java.util.List<long[]> gaps,
                                              long inPoint, long outPoint) {
        if (gaps == null || gaps.isEmpty()) return boundary;
        long best = boundary;
        long bestDist = 301;
        for (long[] g : gaps) {
            long nearest = Math.max(g[0], Math.min(g[1], boundary));
            long dist = Math.abs(nearest - boundary);
            if (dist < bestDist) {
                long mid = (g[0] + g[1]) / 2;
                if (mid > inPoint + 100 && mid < outPoint - 100) {
                    best = mid;
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    private String toolApplyNarrativeProposal(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String clipId = args.optString("clipId", "");
        Timeline tl = proj.getTimeline();
        String hostId = clipId;
        if (hostId.isEmpty()) {
            // Same trap as the other transcript tools: getClip(0) is the auto-blank
            // black spacer on a music project. Search for the first video clip that
            // actually has a transcript, then audio.
            for (int i = 0; i < tl.getClipCount(); i++) {
                String cid = tl.getClip(i).getId();
                if (findActiveTranscript(proj, cid) != null) { hostId = cid; break; }
            }
            if (hostId.isEmpty()) {
                for (com.fadcam.ui.faditor.model.AudioClip ac : tl.getAudioClips()) {
                    if (ac != null && findActiveTranscript(proj, ac.getId()) != null) {
                        hostId = ac.getId(); break;
                    }
                }
            }
            if (hostId.isEmpty())
                return "Error: no clip with a transcript found for apply_narrative_proposal.";
        }
        // This tool edits the VIDEO spine (SPLIT_CLIP_AT_TIME / REORDER_CLIPS).
        // For an audio clip the operation has no meaning — audio clips live on a
        // separate track with their own offsetMs/in-point and are not split/reordered
        // by this EditScript. Refuse with a reason rather than silently acting on the
        // wrong (video) clip.
        // W1-P006: a sound clip used to be refused here. It now gets the same proposal as video,
        // through its own validated op (RECUT_AUDIO_CLIP): kept chunks, in the proposed order,
        // laid end to end where the clip started.
        if (findAudioClip(proj, hostId) != null) {
            return applyNarrativeToAudio(proj, findAudioClip(proj, hostId), args.optJSONArray("chunks"));
        }
        Clip clip = findClip(proj, hostId);
        if (clip == null) return "Error: clip not found: " + clipId;
        clipId = clip.getId();

        JSONArray chunks = args.optJSONArray("chunks");
        if (chunks == null || chunks.length() == 0) return "Error: 'chunks' array is required";

        // Parse + sort chunks by source start time.
        java.util.List<long[]> spans = new java.util.ArrayList<>(); // [startMs, endMs]
        java.util.List<Boolean> keep = new java.util.ArrayList<>();
        java.util.List<Integer> order = new java.util.ArrayList<>();
        java.util.List<Integer> idxOrder = new java.util.ArrayList<>();
        for (int i = 0; i < chunks.length(); i++) {
            JSONObject c = chunks.optJSONObject(i);
            if (c == null) continue;
            spans.add(new long[]{c.optLong("startMs", -1), c.optLong("endMs", -1)});
            keep.add(c.optBoolean("keep", true));
            order.add(c.has("order") && !c.isNull("order") ? c.optInt("order", Integer.MAX_VALUE)
                    : Integer.MAX_VALUE);
            idxOrder.add(spans.size() - 1);
        }
        int n = spans.size();
        if (n == 0) return "Error: no usable chunks";
        // Sort chunk indices by start time so piece i ↔ chunk i.
        idxOrder.sort((a, b) -> Long.compare(spans.get(a)[0], spans.get(b)[0]));

        int keptCount = 0;
        for (boolean k : keep) if (k) keptCount++;
        if (keptCount == 0) return "Error: proposal drops every chunk — refusing to empty the clip.";
        if (n == 1) {
            return keep.get(0)
                    ? "Proposal keeps the whole clip unchanged — nothing to apply."
                    : "Error: cannot drop the only chunk of a single-chunk clip.";
        }

        // Deterministic piece ids (sorted order) + intermediate "rest" ids.
        String[] pieceId = new String[n];
        for (int i = 0; i < n; i++) pieceId[i] = clipId + "__nr" + i;

        long inPoint = clip.getInPointMs();
        long outPoint = clip.getOutPointMs();
        try {
            JSONArray ops = new JSONArray();
            String restId = clipId;
            java.util.List<long[]> silenceGaps = clip.getSilenceCandidates();
            long prevBoundary = inPoint;
            for (int i = 0; i < n - 1; i++) {
                long boundary = spans.get(idxOrder.get(i))[1]; // this chunk's end == next chunk's start
                // Decision 5: word-timestamp boundaries are rarely clean cut points —
                // snap to the middle of the nearest detected silence gap within 300ms
                // (skipping any snap that would break boundary monotonicity).
                long snapped = snapBoundaryToSilence(boundary, silenceGaps, inPoint, outPoint);
                if (snapped > prevBoundary + 100) boundary = snapped;
                prevBoundary = boundary;
                if (boundary <= inPoint + 100 || boundary >= outPoint - 100) {
                    return "Error: chunk boundary " + boundary + " is not strictly inside the clip "
                            + "trim [" + inPoint + "," + outPoint + "]. Re-run analyze_narrative_structure.";
                }
                String firstId = pieceId[i];
                String secondId = (i == n - 2) ? pieceId[n - 1] : (clipId + "__rest" + (i + 1));
                JSONObject op = new JSONObject();
                op.put("type", "SPLIT_CLIP_AT_TIME");
                op.put("clipId", restId);
                op.put("atSourceMs", boundary);
                op.put("firstClipId", firstId);
                op.put("secondClipId", secondId);
                ops.put(op);
                restId = secondId;
            }

            // Then: the dropped pieces go, by name, and the rest stand in the proposed order.
            int oIndex = indexOfClipId(tl, clipId);
            java.util.List<String> before = new java.util.ArrayList<>(), after = new java.util.ArrayList<>();
            for (int i = 0; i < tl.getClipCount(); i++) {
                if (i != oIndex) (i < oIndex ? before : after).add(tl.getClip(i).getId());
            }
            boolean[] keepPiece = new boolean[n];
            int[] rank = new int[n];
            for (int i = 0; i < n; i++) {
                keepPiece[i] = keep.get(idxOrder.get(i));
                rank[i] = order.get(idxOrder.get(i));
            }
            JSONArray rest = new JSONArray(ClipOrderOps.dropAndOrder(before,
                    java.util.Arrays.asList(pieceId), keepPiece, rank, after).toString());
            for (int i = 0; i < rest.length(); i++) ops.put(rest.get(i));

            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Apply narrative proposal (" + keptCount + " of " + n
                    + " chunks kept)");
            scriptObj.put("operations", ops);

            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            applier.setContext(context);
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Apply failed: " + result.error;
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Restructured the recording: split into " + n + " chunks, kept " + keptCount
                    + " in the proposed order (" + result.appliedCount + " ops applied).";
        } catch (Exception e) {
            return "Error building narrative script: " + e.getMessage();
        }
    }

    /** W1-P006: the narrative proposal for a sound clip, as one RECUT_AUDIO_CLIP op. */
    private String applyNarrativeToAudio(@NonNull FaditorProject proj,
                                         @NonNull com.fadcam.ui.faditor.model.AudioClip ac,
                                         @Nullable JSONArray chunks) {
        if (chunks == null || chunks.length() == 0) return "Error: 'chunks' array is required";
        java.util.List<long[]> kept = new java.util.ArrayList<>();   // {start, end, order, index}
        int total = 0;
        for (int i = 0; i < chunks.length(); i++) {
            JSONObject c = chunks.optJSONObject(i);
            if (c == null) continue;
            total++;
            if (!c.optBoolean("keep", true)) continue;
            long order = c.has("order") && !c.isNull("order") ? c.optInt("order", Integer.MAX_VALUE)
                    : Integer.MAX_VALUE;
            long s = Math.max(ac.getInPointMs(), c.optLong("startMs", -1));
            long e = Math.min(ac.getOutPointMs(), c.optLong("endMs", -1));
            kept.add(new long[]{s, e, order, i});
        }
        if (total == 0) return "Error: no usable chunks";
        if (kept.isEmpty()) return "Error: proposal drops every chunk — refusing to empty the clip.";
        // Proposed order first; chunks with no order keep their place in the recording.
        kept.sort((a, b) -> a[2] != b[2] ? Long.compare(a[2], b[2]) : Long.compare(a[0], b[0]));
        try {
            JSONArray pieces = new JSONArray();
            for (long[] k : kept) pieces.put(new JSONArray().put(k[0]).put(k[1]));
            JSONObject op = new JSONObject();
            op.put("type", "RECUT_AUDIO_CLIP");
            op.put("audioClipId", ac.getId());
            op.put("pieces", pieces);
            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Apply narrative proposal to a sound clip (" + kept.size()
                    + " of " + total + " chunks kept)");
            scriptObj.put("operations", new JSONArray().put(op));
            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            applier.setContext(context);
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Apply failed: " + result.error;
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Restructured the sound clip: kept " + kept.size() + " of " + total
                    + " chunks in the proposed order, end to end from where it started.";
        } catch (Exception e) {
            return "Error building narrative script: " + e.getMessage();
        }
    }

    private static int indexOfClipId(@NonNull Timeline tl, @NonNull String id) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (id.equals(tl.getClip(i).getId())) return i;
        }
        return -1;
    }

    /**
     * Apply CONFIRMED b-roll cutaways: build one {@code INSERT_BROLL_CUTAWAY} op per accepted item
     * and apply atomically. Cutaways preserve total timeline duration (split before/broll/after +
     * narration audio underneath), so multiple inserts don't shift each other's {@code atMs}; the
     * structural-simulation apply path validates them sequentially.
     */
    private String toolApplyBrollProposal(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        JSONArray cutaways = args.optJSONArray("cutaways");
        if (cutaways == null || cutaways.length() == 0) return "Error: 'cutaways' array is required";
        try {
            JSONArray ops = new JSONArray();
            int n = 0;
            for (int i = 0; i < cutaways.length(); i++) {
                JSONObject c = cutaways.optJSONObject(i);
                if (c == null) continue;
                long atMs = c.optLong("atMs", -1);
                long dur = c.optLong("durationMs", -1);
                String uri = c.optString("assetUri", "");
                if (atMs < 0 || dur <= 0 || uri.isEmpty()) continue;
                JSONObject op = new JSONObject();
                op.put("type", "INSERT_BROLL_CUTAWAY");
                op.put("atMs", atMs);
                op.put("durationMs", dur);
                op.put("assetUri", uri);
                ops.put(op);
                n++;
            }
            if (n == 0) return "Error: no usable cutaways (each needs atMs, durationMs, assetUri).";
            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Apply " + n + " b-roll cutaway(s)");
            scriptObj.put("operations", ops);

            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            applier.setContext(context);
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Apply failed: " + result.error;
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Inserted " + result.appliedCount + " b-roll cutaway(s) (narration kept underneath).";
        } catch (Exception e) {
            return "Error building b-roll script: " + e.getMessage();
        }
    }

    private String toolSuggestBrollPlacements(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String hostId = clipId;
        if (hostId.isEmpty()) {
            // Do not default to getClip(0) — that is often "Blank (auto)" on an audio-
            // first project. Find the first VIDEO clip that actually has a transcript;
            // audio clips are not valid b-roll targets (INSERT_BROLL_CUTAWAY needs video).
            for (int i = 0; i < proj.getTimeline().getClipCount(); i++) {
                String cid = proj.getTimeline().getClip(i).getId();
                if (findActiveTranscript(proj, cid) != null) { hostId = cid; break; }
            }
            if (hostId.isEmpty()) {
                // No video clip has a transcript — see if the project only has an audio transcript.
                for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
                    if (ac != null && findActiveTranscript(proj, ac.getId()) != null) {
                        return "Error: suggest_broll_placements inserts video b-roll cutaways (INSERT_BROLL_CUTAWAY) over the video track, which has no meaning for an audio clip id=" + ac.getId()
                                + " (\"" + (ac.getLabel() == null ? "Audio" : ac.getLabel()) + "\")."
                                + " With no clipId the tool searched for the first video clip with a transcript and found none; the only transcript is on audio. Provide a video clip id, or use analyze_narrative_structure which does support audio.";
                    }
                }
                return "Error: no video clip with a transcript found. Generate a transcript first. (The first video clip is often \"Blank (auto)\" and never has one.)";
            }
        }
        // b-roll cutaways are VIDEO edits (INSERT_BROLL_CUTAWAY). For an audio clip the
        // operation has no meaning — there is no visible frame to replace. Refuse with
        // a reason rather than silently suggesting placements on the wrong (video) clip.
        if (findAudioClip(proj, hostId) != null) {
            com.fadcam.ui.faditor.model.AudioClip ac = findAudioClip(proj, hostId);
            return "Error: suggest_broll_placements inserts video b-roll cutaways (INSERT_BROLL_CUTAWAY) over the video track, which has no meaning for an audio clip id=" + hostId
                    + " (\"" + (ac.getLabel() == null ? "Audio" : ac.getLabel()) + "\" at offsetMs=" + ac.getOffsetMs()
                    + ", trim [" + ac.getInPointMs() + "," + ac.getOutPointMs() + "])."
                    + " The narration transcript is on audio; b-roll cutaways require a video clip target. Use analyze_narrative_structure if you want to segment the audio transcript.";
        }
        Clip clip = findClip(proj, hostId);
        if (clip == null) return "Error: clip not found: " + clipId;
        NamedTranscript nt = findActiveTranscript(proj, hostId);
        if (nt == null || nt.transcript.words.isEmpty())
            return "Error: clip has no transcript. Run generate_transcript first.";
        com.fadcam.ui.faditor.transcript.Transcript windowed =
                nt.transcript.windowed(clip.getInPointMs(), clip.getOutPointMs());
        if (windowed.words.isEmpty())
            return "Error: no transcript words in clip's visible region. Run generate_transcript first.";

        BRollBucket bucket = new BRollBucket(context);
        java.util.List<BRollBucket.AssetEntry> assets = bucket.listAssets();
        java.util.Map<String, BRollBucket.AssetEntry> byName = new java.util.HashMap<>();
        // Phase 3: cached vision tags ride along so the model matches on CONTENT,
        // not just filenames (tag_broll_assets builds/refreshes the cache).
        org.json.JSONObject tagIndex = bucket.loadTagIndex();
        StringBuilder catalog = new StringBuilder("AVAILABLE B-ROLL:\n");
        for (BRollBucket.AssetEntry a : assets) {
            if (a.isFont) continue;
            byName.put(a.name, a);
            catalog.append("  ").append(a.name).append(" (").append(a.type).append(")");
            String tags = bucket.tagsSummaryFor(tagIndex, a);
            if (tags != null) catalog.append(" — ").append(tags);
            catalog.append('\n');
        }
        if (byName.isEmpty()) return "Error: no b-roll assets. " + bucket.getAssetsSummary();

        StringBuilder words = new StringBuilder();
        for (var w : windowed.words) {
            if (w.struck) continue;
            words.append("[").append(w.startMs).append("] ").append(w.text).append(" ");
        }
        String[] km = apiKeyModel();
        if (km == null) return "Error: no AI API key configured (Settings → AI).";

        String user = catalog + "\nTRANSCRIPT:\n" + words;
        String reply = callOpenRouterForHtml(km[0], km[1], BROLL_PROMPT, user);
        if (reply == null) return "Error: model call failed.";

        long total = clip.getTrimmedDurationMs();
        java.util.Map<String, Integer> useCount = new java.util.HashMap<>();
        JSONArray accepted = new JSONArray();
        try {
            JSONArray arr = new JSONArray(SlideContract.stripFences(reply).trim());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject s = arr.optJSONObject(i);
                if (s == null) continue;
                long atMs = s.optLong("atMs", -1);
                long dur = s.optLong("durationMs", -1);
                String name = s.optString("assetName", "");
                if (dur < 1500 || dur > 8000) continue;            // guardrail: duration
                if (atMs < 2000 || atMs + dur > total - 2000) continue; // guardrail: edges
                BRollBucket.AssetEntry a = byName.get(name);
                if (a == null) continue;                            // guardrail: real asset
                int c = useCount.getOrDefault(name, 0);
                if (c >= 2) continue;                               // guardrail: ≤2 uses
                useCount.put(name, c + 1);
                JSONObject out = new JSONObject();
                out.put("atMs", atMs);
                out.put("durationMs", dur);
                out.put("assetName", name);
                out.put("assetUri", a.uri);
                out.put("reason", s.optString("reason", ""));
                accepted.put(out);
            }
        } catch (Exception e) {
            return "Error: could not parse model suggestions: " + e.getMessage();
        }
        if (accepted.length() == 0)
            return "No guardrail-compliant b-roll suggestions for this clip.";
        String payload = "{\"cutaways\":" + accepted + "}";
        return "@@PROPOSAL:broll@@" + payload + "\n"
                + "B-ROLL SUGGESTIONS for clip " + clip.getId()
                + " (read-only — confirm before applying):\n" + accepted
                + "\n\nA confirmation card is shown to the user — WAIT for them to review and tap Apply."
                + " If they instead tell you to apply in chat, call apply_broll_proposal with"
                + " {\"cutaways\":<the accepted array>} (each item already has assetUri).";
    }

    @Nullable
    private String[] apiKeyModel() {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        String apiKey = AiKey.get(context);
        String model = prefs.sharedPreferences.getString("ai_model", "openrouter/free");
        if (!AiService.ready(context, apiKey)) return null;
        return new String[]{apiKey, model};
    }

    // ── B-roll Phase 3: vision tagging of the asset bucket ──────────

    private static final String VISION_TAG_PROMPT = """
        You are indexing b-roll footage for a video editor's search catalog.
        Look at the supplied frame and output ONLY a JSON object, no commentary:
        { "tags": ["5-12 short lowercase tags: subjects, setting, mood, colors, motion"],
          "description": "one sentence a documentary editor would search by" }
        """;

    /**
     * Vision-tag untagged bucket assets via the configured multimodal model; results are
     * cached in the bucket's sidecar index ({@link BRollBucket#loadTagIndex()}) keyed by
     * filename + size, and automatically enrich list_broll / suggest_broll_placements.
     */
    private String toolTagBrollAssets(@NonNull JSONObject args) {
        boolean force = args.optBoolean("force", false);
        String[] km = apiKeyModel();
        if (km == null) return "Error: no AI API key configured (Settings → AI).";
        // Free models allow a handful of requests a minute: smaller batches, spaced out, and a
        // polite stop when the service asks us to slow down (owner, 2026-10-14).
        boolean free = km[1].endsWith(":free") || km[1].startsWith("openrouter/free");
        int maxAssets = Math.max(1, Math.min(free ? 6 : 20, args.optInt("maxAssets", free ? 6 : 10)));
        BRollBucket bucket = new BRollBucket(context);
        org.json.JSONObject index = bucket.loadTagIndex();
        java.util.List<BRollBucket.AssetEntry> assets = bucket.listAssets();
        int tagged = 0, failed = 0, cached = 0, attempted = 0;
        StringBuilder report = new StringBuilder();
        for (BRollBucket.AssetEntry a : assets) {
            if (a.isFont) continue;
            if (!force && bucket.tagsSummaryFor(index, a) != null) {
                cached++;
                continue;
            }
            if (attempted >= maxAssets) break;
            if (attempted > 0 && free) {
                try { Thread.sleep(3200); } catch (InterruptedException ie) { break; }
            }
            attempted++;
            notifyProgress("Tagging " + a.name, (attempted * 100) / maxAssets);
            String b64 = assetThumbnailBase64(a);
            if (b64 == null) {
                failed++;
                report.append("  ").append(a.name).append(": could not extract a frame\n");
                continue;
            }
            String reply = callOpenRouterVision(km[0], km[1], VISION_TAG_PROMPT,
                    "Filename: " + a.name + (a.isVideo ? " (a frame from a video)" : " (an image)"),
                    b64);
            if (reply == null) {
                failed++;
                if (lastVisionHttpCode == 429) {
                    report.append("  The AI service asked me to slow down; the rest can be tagged next time.\n");
                    break;
                }
                report.append("  ").append(a.name)
                        .append(": model call failed (is the configured model multimodal?)\n");
                continue;
            }
            try {
                JSONObject parsed = new JSONObject(SlideContract.stripFences(reply).trim());
                JSONArray tagsArr = parsed.optJSONArray("tags");
                StringBuilder tags = new StringBuilder();
                if (tagsArr != null) {
                    for (int i = 0; i < tagsArr.length(); i++) {
                        String t = tagsArr.optString(i, "").trim();
                        if (t.isEmpty()) continue;
                        if (tags.length() > 0) tags.append(", ");
                        tags.append(t);
                    }
                }
                JSONObject entry = new JSONObject();
                entry.put("tags", tags.toString());
                entry.put("description", parsed.optString("description", ""));
                entry.put("sizeBytes", a.sizeBytes);
                entry.put("taggedAtMs", System.currentTimeMillis());
                index.put(a.name, entry);
                tagged++;
                report.append("  ").append(a.name).append(" → ").append(tags).append('\n');
            } catch (Exception e) {
                failed++;
                report.append("  ").append(a.name).append(": unparseable model reply\n");
            }
        }
        bucket.saveTagIndex(index);
        boolean more = attempted >= maxAssets;
        return "B-roll vision tagging: " + tagged + " newly tagged, " + cached
                + " already cached, " + failed + " failed.\n" + report
                + (more ? "(Batch cap reached — call tag_broll_assets again for the rest.)" : "");
    }

    // ── Library-wide B-roll index (BOT-4 M8): every picture and video in the Library, tagged once ──

    private java.util.List<LibraryTagIndex.Candidate> libraryCandidates(
            @NonNull java.util.List<com.fadcam.ui.library.LibraryMediaScan.Media> media) {
        java.util.List<LibraryTagIndex.Candidate> out = new java.util.ArrayList<>();
        for (com.fadcam.ui.library.LibraryMediaScan.Media m : media) {
            out.add(new LibraryTagIndex.Candidate(m.key, m.name, m.size, m.modified, m.video));
        }
        return out;
    }

    private String toolTagLibraryMedia(@NonNull JSONObject args) {
        String[] km = apiKeyModel();
        if (km == null) return "Error: no AI API key configured (Settings → AI).";
        LibraryTagStore store = new LibraryTagStore(context).load();
        long now = System.currentTimeMillis();
        if (!LibraryTagIndex.mayRun(now, store.cooldownUntilMs)) {
            return "The AI service asked me to slow down. I will wait "
                    + LibraryTagIndex.waitText(now, store.cooldownUntilMs) + " before looking at more pictures.";
        }
        boolean free = km[1].endsWith(":free") || km[1].startsWith("openrouter/free");
        int cap = LibraryTagIndex.batchSize(free);
        int maxAssets = Math.max(1, Math.min(cap, args.optInt("maxAssets", free ? 6 : 10)));
        java.util.List<com.fadcam.ui.library.LibraryMediaScan.Media> media =
                com.fadcam.ui.library.LibraryMediaScan.read(context);
        java.util.Map<String, com.fadcam.ui.library.LibraryMediaScan.Media> byKey = new java.util.HashMap<>();
        for (com.fadcam.ui.library.LibraryMediaScan.Media m : media) byKey.put(m.key, m);
        java.util.List<LibraryTagIndex.Candidate> all = libraryCandidates(media);
        for (String k : LibraryTagIndex.gone(all, store.entries)) store.entries.remove(k);
        java.util.List<LibraryTagIndex.Candidate> batch =
                LibraryTagIndex.plan(all, store.entries, maxAssets, false);
        int tagged = 0, failed = 0, attempted = 0;
        boolean slowed = false;
        StringBuilder report = new StringBuilder();
        for (LibraryTagIndex.Candidate c : batch) {
            if (attempted > 0 && LibraryTagIndex.gapMs(free) > 0) {
                try { Thread.sleep(LibraryTagIndex.gapMs(free)); } catch (InterruptedException ie) { break; }
            }
            attempted++;
            notifyProgress("Looking at " + c.name, (attempted * 100) / batch.size());
            com.fadcam.ui.library.LibraryMediaScan.Media m = byKey.get(c.key);
            String b64 = assetThumbnailBase64(new BRollBucket.AssetEntry(c.name, m.uri, c.size, c.video));
            if (b64 == null) {
                failed++;
                report.append("  ").append(c.name).append(": could not get a picture from it\n");
                continue;
            }
            String reply = callOpenRouterVision(km[0], km[1], VISION_TAG_PROMPT,
                    "Filename: " + c.name + (c.video ? " (a frame from a video)" : " (an image)"), b64);
            if (reply == null) {
                failed++;
                if (lastVisionHttpCode == 429) { slowed = true; break; }
                report.append("  ").append(c.name).append(": the model could not read it (is it a seeing model?)\n");
                continue;
            }
            try {
                JSONObject parsed = new JSONObject(SlideContract.stripFences(reply).trim());
                JSONArray ta = parsed.optJSONArray("tags");
                java.util.List<String> tags = new java.util.ArrayList<>();
                if (ta != null) for (int i = 0; i < ta.length(); i++) tags.add(ta.optString(i, ""));
                store.entries.put(c.key, new LibraryTagIndex.Entry(c.key, c.size, c.modified, tags,
                        parsed.optString("description", ""), System.currentTimeMillis()));
                tagged++;
                store.strikes = 0;
            } catch (Exception e) {
                failed++;
                report.append("  ").append(c.name).append(": the model's answer was not readable\n");
            }
        }
        if (slowed) {
            store.strikes++;
            store.cooldownUntilMs = LibraryTagIndex.cooldownUntil(System.currentTimeMillis(), store.strikes);
        }
        store.save();
        LibraryTagIndex.Counts n = LibraryTagIndex.count(all, store.entries);
        StringBuilder sb = new StringBuilder("Library index: ").append(tagged).append(" newly tagged, ")
                .append(failed).append(" failed. ").append(n.tagged).append(" of ").append(n.total)
                .append(" pictures and videos are indexed.\n").append(report);
        if (slowed) {
            sb.append("The AI service asked me to slow down; I will carry on in ")
                    .append(LibraryTagIndex.waitText(System.currentTimeMillis(), store.cooldownUntilMs)).append(".\n");
        } else if (n.waiting > 0) {
            sb.append("(").append(n.waiting).append(" still waiting: call tag_library_media again.)");
        }
        return sb.toString();
    }

    private String toolFindLibraryMedia(@NonNull JSONObject args) {
        String q = args.optString("query", "").trim();
        if (q.isEmpty()) return "Error: say what to look for (query).";
        int limit = Math.max(1, Math.min(20, args.optInt("limit", 8)));
        LibraryTagStore store = new LibraryTagStore(context).load();
        java.util.List<com.fadcam.ui.library.LibraryMediaScan.Media> media =
                com.fadcam.ui.library.LibraryMediaScan.read(context);
        java.util.Map<String, com.fadcam.ui.library.LibraryMediaScan.Media> byKey = new java.util.HashMap<>();
        for (com.fadcam.ui.library.LibraryMediaScan.Media m : media) byKey.put(m.key, m);
        java.util.List<LibraryTagIndex.Candidate> all = libraryCandidates(media);
        LibraryTagIndex.Counts n = LibraryTagIndex.count(all, store.entries);
        if (n.total == 0) return "The Library has no pictures or videos yet.";
        java.util.List<LibraryTagIndex.Hit> hits = LibraryTagIndex.search(q, all, store.entries, limit);
        StringBuilder sb = new StringBuilder();
        for (LibraryTagIndex.Hit h : hits) {
            LibraryTagIndex.Entry e = store.entries.get(h.key);
            com.fadcam.ui.library.LibraryMediaScan.Media m = byKey.get(h.key);
            sb.append("  ").append(m.name).append(" (").append(m.video ? "video" : "image").append(") — ")
                    .append(String.join(", ", e.tags));
            if (!e.description.isEmpty()) sb.append("; ").append(e.description);
            sb.append('\n');
        }
        if (hits.isEmpty()) sb.append("Nothing matched \"").append(q).append("\".\n");
        if (n.waiting > 0) {
            sb.append(n.waiting).append(" of ").append(n.total)
                    .append(" items are not looked at yet; tag_library_media will index them.");
        }
        return sb.toString();
    }

    /**
     * A small JPEG thumbnail of the asset as base64 (image decode or a video frame at
     * ~1s), longest edge ≤512px. Null when nothing decodable.
     */
    @Nullable
    private String assetThumbnailBase64(@NonNull BRollBucket.AssetEntry a) {
        android.graphics.Bitmap bmp = null;
        try {
            android.net.Uri uri = android.net.Uri.parse(a.uri);
            if (a.isVideo) {
                android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                try {
                    mmr.setDataSource(context, uri);
                    bmp = mmr.getFrameAtTime(1_000_000L,
                            android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (bmp == null) bmp = mmr.getFrameAtTime();
                } finally {
                    try { mmr.release(); } catch (Exception ignored) {}
                }
            } else {
                try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                    android.graphics.BitmapFactory.Options opts =
                            new android.graphics.BitmapFactory.Options();
                    opts.inSampleSize = 4; // bucket assets can be large; a rough decode is plenty
                    bmp = android.graphics.BitmapFactory.decodeStream(in, null, opts);
                }
            }
            if (bmp == null) return null;
            int longEdge = Math.max(bmp.getWidth(), bmp.getHeight());
            if (longEdge > 512) {
                float s = 512f / longEdge;
                bmp = android.graphics.Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * s)),
                        Math.max(1, Math.round(bmp.getHeight() * s)), true);
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out);
            return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
        } catch (Exception e) {
            FLog.w(TAG, "assetThumbnailBase64 failed for " + a.name, e);
            return null;
        }
    }

    /** HTTP status of the last vision call (429 = slow down). */
    private int lastVisionHttpCode;

    /** Chat-completions call with an image part (OpenRouter multimodal convention). */
    @Nullable
    private String callOpenRouterVision(@NonNull String apiKey, @NonNull String model,
                                        @NonNull String system, @NonNull String userText,
                                        @NonNull String base64Jpeg) {
        try {
            JSONArray content = new JSONArray();
            content.put(new JSONObject().put("type", "text").put("text", userText));
            content.put(new JSONObject().put("type", "image_url").put("image_url",
                    new JSONObject().put("url", "data:image/jpeg;base64," + base64Jpeg)));
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system").put("content", system));
            messages.put(new JSONObject().put("role", "user").put("content", content));
            String reply = AiRequest.complete(context, model, apiKey, messages, 600, 0.2, 90);
            lastVisionHttpCode = 200;
            return reply;
        } catch (AiRequest.HttpError e) {
            lastVisionHttpCode = e.code;
            FLog.e(TAG, "Vision tag API error " + e.getMessage());
            return null;
        } catch (Exception e) {
            FLog.e(TAG, "callOpenRouterVision failed", e);
            return null;
        }
    }

    // ── Sprite / avatar AI authoring (FF-B + A5) ─────────────────────

    /**
     * FF-B describe_sprite_sheet: a deterministic, no-network structured read of a
     * sprite sheet (project sheet by id, or a raw image by uri) for the model —
     * dimensions, grid, and per-cell bounding boxes + alpha occupancy + names. Grid
     * geometry is the single authority ({@link com.fadcam.ui.faditor.sprite.SpriteSheetRenderer#cellRectSource});
     * a raw image gets an auto-detected grid ({@link com.fadcam.ui.faditor.sprite.SpriteGridDetector}).
     */
    /**
     * SPEC_IMAGE_SEQUENCE §7a — read a sequence's timing. Deterministic, no network.
     * Omit {@code objectId} to list the project's sequences.
     */
    private String toolDescribeSequence(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String id = args.optString("objectId", "");
        if (id.isEmpty()) return SequenceAiOps.listSequences(proj);
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem item = SequenceAiOps.itemById(proj, id);
        if (item == null) {
            return "Error: no object with id '" + id + "'.\n" + SequenceAiOps.listSequences(proj);
        }
        try {
            return SequenceAiOps.describe(proj, item);
        } catch (Exception e) {
            FLog.e(TAG, "describe_sequence failed", e);
            return "Error: " + e.getMessage();
        }
    }

    /**
     * SPEC_IMAGE_SEQUENCE §7b — edit a sequence's timing.
     *
     * <p>Saves and signals exactly like the other mutating tools, which is this app's ONE-undo-
     * step granularity for AI edits: the editor reloads the whole project on
     * {@code signalModified}, so an AI edit reverses in a single press with the history behind
     * it intact (LEDGER §4). The audit re-verified in 2026-08-05 that AI edits already undo from
     * whole-project snapshots, so routing these through a bespoke EditScript operation would add
     * a second snapshot discipline without adding safety.</p>
     */
    private String toolEditSequence(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String id = args.optString("objectId", "");
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem item = SequenceAiOps.itemById(proj, id);
        if (item == null) {
            return "Error: no object with id '" + id + "'.\n" + SequenceAiOps.listSequences(proj);
        }
        try {
            String result = SequenceAiOps.edit(proj, item, args);
            // Only persist when the op actually succeeded. Saving after an error string would
            // write whatever half-state the failed branch left — and then report the failure,
            // which is the worst of both.
            if (result.startsWith("Error:")) return result;
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return result;
        } catch (Exception e) {
            FLog.e(TAG, "edit_sequence failed", e);
            return "Error: " + e.getMessage();
        }
    }

    private String toolDescribeSpriteSheet(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        String imageUri = args.optString("imageUri", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = null;
        String decodeUri;
        if (!sheetId.isEmpty()) {
            sheet = proj.spriteSheetById(sheetId);
            if (sheet == null) {
                return "Error: no sprite sheet with id '" + sheetId + "'. "
                        + availableSheetsLine(proj);
            }
            decodeUri = sheet.getSheetUri();
        } else if (!imageUri.isEmpty()) {
            decodeUri = imageUri;
        } else {
            // No target — list the project's sheets so the model can pick one.
            return availableSheetsLine(proj);
        }

        try {
            android.net.Uri uri = android.net.Uri.parse(decodeUri);
            // Bounds decode → true source dimensions.
            android.graphics.BitmapFactory.Options bounds =
                    new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            int trueW = bounds.outWidth, trueH = bounds.outHeight;
            if (trueW <= 0 || trueH <= 0) return "Error: could not decode image at " + decodeUri;

            int maxEdge = 1024;
            int sample = 1;
            while (Math.max(trueW, trueH) / (sample * 2) >= maxEdge) sample *= 2;
            android.graphics.BitmapFactory.Options opts =
                    new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            android.graphics.Bitmap bmp;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                bmp = android.graphics.BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return "Error: could not decode image at " + decodeUri;

            boolean detected = false;
            if (sheet == null) {
                // Raw image: auto-detect a grid (in decoded space) → scale to source.
                sheet = com.fadcam.ui.faditor.sprite.SpriteSheet.create("scan", decodeUri);
                com.fadcam.ui.faditor.sprite.SpriteGridDetector.Result r =
                        com.fadcam.ui.faditor.sprite.SpriteGridDetector.detect(bmp, 0);
                if (r != null) {
                    sheet.setGrid(r.cols, r.rows);
                    sheet.setMargins(r.marginX * sample, r.marginY * sample);
                    sheet.setSpacing(r.spacingX * sample, r.spacingY * sample);
                    detected = true;
                } else {
                    sheet.setGrid(1, 1); // no confident grid → whole image is one cell
                }
            }

            JSONObject out = new JSONObject();
            out.put("source", sheetId.isEmpty() ? "image" : ("sheet:" + sheetId));
            // Names and tags FIRST (AN-05): what the sheet already knows about its cells is what
            // the next step builds on, and it is kept even when per-cell detail is cut (over 256).
            // Indexed as the tools number cells (display order); a name can live in the sheet's
            // name map without a cell record, so read both stores.
            JSONObject known = new JSONObject();
            for (int i = 0, n = Math.min(sheet.cellCount(), 1024); i < n; i++) {
                String nm = sheet.getCellNames().get(sheet.sourceCell(i));
                com.fadcam.ui.faditor.sprite.SpriteSheet.Cell c = sheet.cellAt(i);
                if ((nm == null || nm.isEmpty()) && c != null && !c.name.isEmpty()) nm = c.name;
                boolean hasTags = c != null && !c.tags.isEmpty(), hidden = c != null && !c.enabled;
                com.fadcam.ui.faditor.sprite.SpriteSheet.CellXf xf = sheet.cellTransform(i);
                boolean moved = xf != null && !xf.isIdentity();
                if ((nm == null || nm.isEmpty()) && !hasTags && !hidden && !moved) continue;
                JSONObject k = new JSONObject();
                if (nm != null && !nm.isEmpty()) k.put("name", nm);
                if (hasTags) k.put("tags", new JSONArray(c.tags));
                if (hidden) k.put("hidden", true);
                if (moved) k.put("alignment", new JSONObject().put("x", xf.dx).put("y", xf.dy).put("scale", xf.scale).put("rotate", xf.rot));
                known.put(String.valueOf(i), k);
            }
            if (known.length() > 0) out.put("namesAndTags", known);
            if (sheet.getBgKeyColor() != 0) out.put("backgroundKey", String.format(java.util.Locale.US, "#%06X", sheet.getBgKeyColor() & 0xFFFFFF));
            if (sheet.hasCustomOrder()) out.put("cellsReordered", true);
            // The dope sheet (BOT-A31): each animation's cells, how long each holds, and its length.
            JSONArray dope = new JSONArray();
            for (com.fadcam.ui.faditor.sprite.DopeSheet.Row r
                    : com.fadcam.ui.faditor.sprite.DopeSheet.of(sheet)) {
                JSONObject rj = new JSONObject();
                rj.put("id", r.id);
                rj.put("name", r.name);
                rj.put("type", r.type);
                rj.put("fps", r.fps);
                JSONArray fr = new JSONArray();
                for (int i = 0; i < r.frames.length; i++) {
                    fr.put(new JSONArray().put(r.frames[i]).put(r.holds[i]));   // [cell, ticks held]
                }
                rj.put("frames", fr);
                rj.put("ticks", r.ticks);
                rj.put("seconds", r.seconds);
                dope.put(rj);
            }
            if (dope.length() > 0) out.put("animationTiming", dope);
            out.put("imageWidth", trueW);
            out.put("imageHeight", trueH);
            JSONObject grid = new JSONObject();
            grid.put("cols", sheet.getCols());
            grid.put("rows", sheet.getRows());
            grid.put("marginX", sheet.getMarginX());
            grid.put("marginY", sheet.getMarginY());
            grid.put("spacingX", sheet.getSpacingX());
            grid.put("spacingY", sheet.getSpacingY());
            grid.put("detected", detected);
            out.put("grid", grid);

            int cellCount = sheet.cellCount();
            if (cellCount > 256) {
                out.put("note", "grid has " + cellCount
                        + " cells — per-cell detail omitted (over 256).");
            } else {
                JSONArray cells = new JSONArray();
                int bw = bmp.getWidth(), bh = bmp.getHeight();
                for (int i = 0; i < cellCount; i++) {
                    android.graphics.Rect src =
                            com.fadcam.ui.faditor.sprite.SpriteSheetRenderer
                                    .cellRectSource(sheet, i, trueW, trueH);
                    JSONObject cj = new JSONObject();
                    cj.put("index", i);
                    com.fadcam.ui.faditor.sprite.SpriteSheet.Cell named = sheet.cellAt(i);
                    if (named != null && !named.name.isEmpty()) cj.put("name", named.name);
                    if (named != null && !named.tags.isEmpty()) cj.put("tags", new JSONArray(named.tags));
                    cj.put("x", src.left);
                    cj.put("y", src.top);
                    cj.put("w", src.width());
                    cj.put("h", src.height());
                    cj.put("occupancy", Math.round(
                            cellOccupancy(bmp, src, sample, bw, bh) * 100f) / 100f);
                    cells.put(cj);
                }
                out.put("cells", cells);
            }
            bmp.recycle();
            return "Sprite sheet description:\n" + out.toString();
        } catch (Exception e) {
            FLog.e(TAG, "describe_sprite_sheet failed", e);
            return "Error: " + e.getMessage();
        }
    }

    /** Fraction (0..1) of non-transparent pixels in {@code srcRect}, scanned on the
     *  decoded (downsampled) bitmap with a bounded, deterministic sample step. */
    private static float cellOccupancy(@NonNull android.graphics.Bitmap bmp,
                                       @NonNull android.graphics.Rect srcRect,
                                       int sample, int bw, int bh) {
        int l = Math.max(0, srcRect.left / sample);
        int t = Math.max(0, srcRect.top / sample);
        int r = Math.min(bw, srcRect.right / sample);
        int b = Math.min(bh, srcRect.bottom / sample);
        if (r <= l || b <= t) return 0f;
        int cw = r - l, ch = b - t;
        int step = Math.max(1, (int) Math.sqrt((cw * (long) ch) / 4096.0)); // ≤ ~4096 samples
        long total = 0, opaque = 0;
        for (int y = t; y < b; y += step) {
            for (int x = l; x < r; x += step) {
                total++;
                if (android.graphics.Color.alpha(bmp.getPixel(x, y)) > 24) opaque++;
            }
        }
        return total == 0 ? 0f : (float) opaque / total;
    }

    /**
     * A sheet by its id, or by its name when the model used the name it sees ("Sprite") as the id: one match
     * only, any case. Null when neither finds exactly one.
     */
    @Nullable
    private static com.fadcam.ui.faditor.sprite.SpriteSheet sheetByIdOrName(@NonNull FaditorProject proj,
                                                                           @NonNull String ref) {
        com.fadcam.ui.faditor.sprite.SpriteSheet byId = proj.spriteSheetById(ref);
        if (byId != null) return byId;
        com.fadcam.ui.faditor.sprite.SpriteSheet found = null;
        for (com.fadcam.ui.faditor.sprite.SpriteSheet s : proj.getSpriteSheets()) {
            if (s.getName() != null && s.getName().trim().equalsIgnoreCase(ref.trim())) {
                if (found != null) return null;   // two sheets share that name: the id has to say which
                found = s;
            }
        }
        return found;
    }

    @NonNull
    private static String availableSheetsLine(@NonNull FaditorProject proj) {
        java.util.List<com.fadcam.ui.faditor.sprite.SpriteSheet> sheets = proj.getSpriteSheets();
        if (sheets.isEmpty()) return "This project has no sprite sheets yet.";
        StringBuilder sb = new StringBuilder("Project sprite sheets: ");
        for (int i = 0; i < sheets.size(); i++) {
            com.fadcam.ui.faditor.sprite.SpriteSheet s = sheets.get(i);
            if (i > 0) sb.append(", ");
            sb.append('"').append(s.getName()).append("\" (id ").append(s.getId())
                    .append(", ").append(s.getCols()).append('×').append(s.getRows()).append(')');
        }
        return sb.toString();
    }

    /** The 'rig' arg may arrive as a nested JSON object or a JSON string. */
    @Nullable
    private static String extractRigJson(@NonNull JSONObject args) {
        Object r = args.opt("rig");
        if (r instanceof JSONObject) return r.toString();
        if (r instanceof String) {
            String s = ((String) r).trim();
            return s.isEmpty() ? null : s;
        }
        return null;
    }

    /**
     * A5 author_avatar_rig (PROPOSE): validate model-emitted rig JSON against the biped
     * template and, if clean, hand the user a confirm card. Reject-with-reasons on any
     * problem so the model can fix and re-emit — never crash, never auto-insert.
     */
    private String toolAuthorAvatarRig(@NonNull JSONObject args) {
        String rigJsonStr = extractRigJson(args);
        if (rigJsonStr == null)
            return "Error: 'rig' (the rig JSON) is required. Emit it against the biped template "
                    + "(parts head/body/armL/armR/handL/handR/mouth, each with a project sheetId).";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        com.google.gson.JsonObject rj;
        try {
            rj = com.google.gson.JsonParser.parseString(rigJsonStr).getAsJsonObject();
        } catch (Exception e) {
            return "Error: rig is not valid JSON: " + e.getMessage();
        }
        com.fadcam.ui.faditor.avatar.AvatarRig rig =
                com.fadcam.ui.faditor.avatar.AvatarRig.fromJson(rj);

        java.util.Set<String> sheetIds = new java.util.HashSet<>();
        for (com.fadcam.ui.faditor.sprite.SpriteSheet s : proj.getSpriteSheets())
            sheetIds.add(s.getId());
        java.util.List<String> reasons =
                com.fadcam.ui.faditor.avatar.AvatarRigValidator.validate(rig, sheetIds);
        if (!reasons.isEmpty()) {
            StringBuilder sb = new StringBuilder("Rig validation failed — fix and re-emit:\n");
            for (String r : reasons) sb.append("  • ").append(r).append('\n');
            sb.append(availableSheetsLine(proj));
            return sb.toString();
        }

        try {
            JSONObject payload = new JSONObject();
            payload.put("rig", new JSONObject(rig.toJson().toString()));
            payload.put("name", rig.getName());
            payload.put("partCount", rig.getParts().size());
            payload.put("domainCount", rig.getDomains().size());
            return "@@PROPOSAL:avatar_rig@@" + payload + "\n"
                    + "AVATAR RIG PROPOSAL \"" + rig.getName() + "\" ("
                    + rig.getParts().size() + " parts, " + rig.getDomains().size()
                    + " pose domains — extremes unauthored, ready to tune in Avatar Studio).\n"
                    + "A confirmation card is shown to the user — WAIT for them to tap Apply. "
                    + "If they instead tell you to apply in chat, call apply_avatar_rig with "
                    + "{\"rig\":<this rig JSON>}.";
        } catch (Exception e) {
            return "Error building proposal: " + e.getMessage();
        }
    }

    /**
     * A5 apply_avatar_rig (CONFIRM): register a validated rig in the project as one
     * undoable step (the editor reloads on signalModified, exactly like the narrative /
     * b-roll apply tools). Idempotent by rig id — re-applying replaces the same rig.
     */
    /**
     * FF-B: set a sprite sheet's GRID (PLAN_SPRITE_ANIMATION Fast-Follow B).
     *
     * <p>The natural companion to {@code describe_sprite_sheet}, which already reports an
     * auto-detected grid suggestion for a raw image but had no way to act on it. Reading a
     * suggestion the model cannot apply is a conversation that always ends in the user typing
     * numbers by hand.</p>
     *
     * <p>Every field is OPTIONAL and absent means "leave it alone", so a call that only fixes
     * the column count cannot silently reset margins someone tuned by eye.</p>
     */
    private String toolSetSpriteGrid(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = proj.spriteSheetById(sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }

        int cols = args.optInt("cols", sheet.getCols());
        int rows = args.optInt("rows", sheet.getRows());
        if (cols < 1 || rows < 1) return "Error: cols and rows must both be at least 1.";
        // A cell index is (row * cols + col), so changing the grid RENUMBERS every cell. Presets
        // hold cell indices, so silently reshaping a sheet that animations already reference
        // would scramble them — refuse instead, and say what to do about it.
        if ((cols != sheet.getCols() || rows != sheet.getRows())
                && !sheet.getPresets().isEmpty()) {
            return "Error: this sheet has " + sheet.getPresets().size() + " saved animation(s) "
                    + "whose frames are cell INDICES; changing the grid renumbers every cell and "
                    + "may scramble them. Use slice_sprite_sheet: it asks the person first.";
        }

        StringBuilder changed = new StringBuilder();
        if (cols != sheet.getCols() || rows != sheet.getRows()) {
            sheet.setGrid(cols, rows);
            changed.append("grid ").append(cols).append("x").append(rows).append("; ");
        }
        if (args.has("marginX") || args.has("marginY")) {
            sheet.setMargins(args.optInt("marginX", sheet.getMarginX()),
                    args.optInt("marginY", sheet.getMarginY()));
            changed.append("margins; ");
        }
        if (args.has("spacingX") || args.has("spacingY")) {
            sheet.setSpacing(args.optInt("spacingX", sheet.getSpacingX()),
                    args.optInt("spacingY", sheet.getSpacingY()));
            changed.append("spacing; ");
        }
        if (args.has("fps")) {
            sheet.setFps((float) args.optDouble("fps", sheet.getFps()));
            changed.append("fps ").append(sheet.getFps()).append("; ");
        }
        if (changed.length() == 0) return "No change — every field matched the current grid.";
        storage.save(proj);
        AIChatState.signalModified(projectId);   // SpriteLab reloads on this (2026-10-15)
        return "Updated '" + sheet.getName() + "': " + changed
                + "now " + sheet.getCols() + "x" + sheet.getRows()
                + " (" + (sheet.getCols() * sheet.getRows()) + " cells) at " + sheet.getFps()
                + " fps.";
    }

    /**
     * FF-B: author a named ANIMATION (a {@code SpriteSheet.Preset}) — an ordered run of cells
     * with a cadence, optionally with per-frame weights.
     *
     * <p>This is the tool the sprite plan's Fast-Follow B was actually about: everything else
     * could be done by hand, but building a twelve-frame walk cycle by typing cell indices into
     * a UI is the job people give up on.</p>
     *
     * <p>Frames are validated against the sheet's own cell count BEFORE anything is saved. An
     * out-of-range index would resolve to a blank cell at render time, which reads as a
     * flickering animation rather than as a bad number.</p>
     */
    private String toolAuthorSpriteAnimation(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", args.optString("sheet", ""));   // place_sprite calls it "sheet"
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        String name = args.optString("name", "").trim();
        if (name.isEmpty()) return "Error: 'name' is required (what to call this animation).";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = sheetByIdOrName(proj, sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }

        // Owner's Note 20, 12-03: a four-cell list sent as text ("0,1,2,3"), a range or the cells' names was
        // refused every time, and Joybot gave up. Every honest shape is read; only a cell not on the sheet is
        // refused, and the refusal says which cells are (SpriteFrameArgs). A sequence counts its frames.
        SpriteFrameArgs.Result parsed = SpriteFrameArgs.parse(args.opt("frames"), sheet);
        if (!parsed.ok()) return "Error: " + parsed.error;
        java.util.List<Integer> frames = parsed.frames;

        String type = args.optString("type", "loop");
        if (!"loop".equals(type) && !"pingpong".equals(type) && !"once".equals(type)) {
            return "Error: 'type' must be loop, pingpong or once.";
        }

        // Weights are OPTIONAL and stay empty when uniform — an unweighted preset then
        // serialises byte-identically to one authored before weights existed, and resolves down
        // the identical code path (SPEC_IMAGE_SEQUENCE §2).
        java.util.List<Integer> weights = new java.util.ArrayList<>();
        org.json.JSONArray weightsJson = args.optJSONArray("weights");
        if (weightsJson != null && weightsJson.length() > 0) {
            if (weightsJson.length() != frames.size()) {
                return "Error: 'weights' has " + weightsJson.length() + " entries but 'frames' "
                        + "has " + frames.size() + "; they must be parallel.";
            }
            boolean anyNonDefault = false;
            for (int i = 0; i < weightsJson.length(); i++) {
                int w = weightsJson.optInt(i, 1);
                if (w < 1) return "Error: weight " + i + " is " + w + "; a frame must be held "
                        + "at least one tick.";
                weights.add(w);
                if (w != 1) anyNonDefault = true;
            }
            if (!anyNonDefault) weights.clear();
        }

        com.fadcam.ui.faditor.sprite.SpriteSheet.Preset preset =
                new com.fadcam.ui.faditor.sprite.SpriteSheet.Preset(
                        java.util.UUID.randomUUID().toString(), name);
        preset.type = type;
        preset.fps = (float) args.optDouble("fps", 0d);   // 0 = inherit the sheet's fps
        preset.frames.addAll(frames);
        preset.weights.addAll(weights);
        sheet.getPresets().add(preset);
        storage.save(proj);
        AIChatState.signalModified(projectId);   // SpriteLab reloads on this (2026-10-15)

        return "Added animation '" + name + "' to '" + sheet.getName() + "': "
                + frames.size() + " frames, " + type
                + (preset.fps > 0 ? " at " + preset.fps + " fps" : " at the sheet's fps")
                + (weights.isEmpty() ? "" : ", weighted")
                + ". id=" + preset.id;
    }

    /**
     * FF-B: NAME cells — "idle", "walk_01", "blink".
     *
     * <p>Names are what make {@code author_sprite_animation} conversational: "loop the walk
     * frames" is only answerable if something on the sheet knows which cells those are. The
     * model can see the art through {@code describe_sprite_sheet}'s per-cell occupancy and
     * bounding boxes, so it is well placed to propose them.</p>
     *
     * <p>Out-of-range cells are REPORTED, not skipped. A silently dropped name would look like
     * the tool worked, and the mistake would only surface much later as an animation that
     * cannot find its frames.</p>
     */
    /**
     * {"0":"happy",...} is the documented shape, but free models sent a list of names, a list of
     * {cell,name} pairs, or the object as a string, and failed three times in a row on the phone
     * (2026-10-15) before claiming success. Every one of those says the same thing; take them all.
     */
    @Nullable
    static JSONObject labelsAsObject(@Nullable Object raw) {
        try {
            if (raw instanceof String) {
                String s = ((String) raw).trim();
                if (s.startsWith("{")) raw = new JSONObject(s);
                else if (s.startsWith("[")) raw = new JSONArray(s);
                else return null;
            }
            if (raw instanceof JSONObject) {
                JSONObject o = (JSONObject) raw;
                JSONObject inner = o.optJSONObject("labels");   // {"labels":{...}} nested once
                return inner != null ? inner : o;
            }
            if (raw instanceof JSONArray) {
                JSONArray a = (JSONArray) raw;
                JSONObject out = new JSONObject();
                for (int i = 0; i < a.length(); i++) {
                    Object e = a.opt(i);
                    if (e instanceof JSONObject) {
                        JSONObject p = (JSONObject) e;
                        Object idx = p.has("cell") ? p.opt("cell") : p.has("index") ? p.opt("index")
                                : p.has("cellIndex") ? p.opt("cellIndex") : null;
                        String name = p.optString("name", p.optString("label", ""));
                        if (idx != null) out.put(String.valueOf(idx).trim(), name);
                    } else if (e != null && e != JSONObject.NULL) {
                        out.put(String.valueOf(i), String.valueOf(e));   // a plain list, in cell order
                    }
                }
                return out;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private String toolLabelSpriteCells(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        JSONObject labels = labelsAsObject(args.opt("labels"));
        if (labels == null || labels.length() == 0) {
            return "Error: 'labels' must be an object of cellIndex -> name, "
                    + "e.g. {\"0\":\"idle\",\"1\":\"walk_01\"}.";
        }
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = proj.spriteSheetById(sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }

        int named = 0, cleared = 0;
        java.util.List<String> rejected = new java.util.ArrayList<>();
        java.util.Iterator<String> keys = labels.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            int cell;
            try {
                cell = Integer.parseInt(k.trim());
            } catch (NumberFormatException e) {
                rejected.add(k + " (not a cell index)");
                continue;
            }
            String name = labels.optString(k, "");
            if (!sheet.setCellName(cell, name)) {
                rejected.add(String.valueOf(cell));
                continue;
            }
            if (name.trim().isEmpty()) cleared++; else named++;
        }
        if (named == 0 && cleared == 0) {
            return "Error: nothing applied. Rejected: " + rejected + ". This sheet has "
                    + (sheet.getCols() * sheet.getRows()) + " cells.";
        }
        storage.save(proj);
        AIChatState.signalModified(projectId);   // SpriteLab reloads on this (2026-10-15)
        StringBuilder out = new StringBuilder("Named " + named + " cell(s)");
        if (cleared > 0) out.append(", cleared ").append(cleared);
        out.append(" on '").append(sheet.getName()).append("'.");
        if (!rejected.isEmpty()) {
            out.append(" REJECTED (outside the ")
               .append(sheet.getCols() * sheet.getRows()).append("-cell grid): ")
               .append(rejected).append('.');
        }
        return out.toString();
    }

    /**
     * BOT-A31: line up the drawings in a sheet's cells, the arithmetic of SpriteLab's Auto-centre /
     * Feet ({@link com.fadcam.ui.faditor.ai.joybot.InkAlign}). The drawing in each cell is measured
     * on the sheet's own picture (decoded small, measured back in source pixels) and the cell's
     * offset is SET, not added to, so the result is the same however often it runs.
     */
    private String toolAlignSpriteCells(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        Boolean feet = com.fadcam.ui.faditor.ai.joybot.InkAlign.feetMode(args.optString("mode", "centre"));
        if (feet == null) return "Error: mode is \"centre\" or \"feet\".";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = proj.spriteSheetById(sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }
        if (sheet.isSequence()) return "Error: '" + sheet.getName() + "' is a picture sequence; line it up in Sprite Lab.";
        int count = sheet.cellCount();
        java.util.List<Integer> cells = new java.util.ArrayList<>();
        JSONArray want = args.optJSONArray("cells");
        if (want != null) {
            for (int i = 0; i < want.length(); i++) {
                int c = want.optInt(i, -1);
                if (c < 0 || c >= count) return "Error: cell " + want.opt(i) + " is outside 0.." + (count - 1) + ". Nothing changed.";
                if (!cells.contains(c)) cells.add(c);
            }
        } else {
            for (int i = 0; i < count; i++) cells.add(i);
        }
        android.graphics.Bitmap bmp = null;
        try {
            android.net.Uri uri = android.net.Uri.parse(sheet.getSheetUri());
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            int trueW = bounds.outWidth, trueH = bounds.outHeight;
            if (trueW <= 0 || trueH <= 0) return "Error: the sheet's picture couldn't be read. Nothing changed.";
            int sample = 1;
            while (Math.max(trueW, trueH) / (sample * 2) >= 2048) sample *= 2;
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inMutable = true;   // for the background key
            try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
                bmp = android.graphics.BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return "Error: the sheet's picture couldn't be read. Nothing changed.";
            // Measured as Sprite Lab shows it: on a keyed sheet the raw picture is one full block, and nothing would line up.
            if (sheet.getBgKeyColor() != 0) com.fadcam.ui.faditor.sprite.SpriteSheetRenderer.applyColorKey(bmp, sheet.getBgKeyColor(), sheet.getKeyTolerance());
            float toSrc = trueW / (float) bmp.getWidth();
            java.util.Map<Integer, com.fadcam.ui.faditor.ai.joybot.InkAlign.Box> boxes = new java.util.LinkedHashMap<>();
            for (int c : cells) {
                android.graphics.Rect src = com.fadcam.ui.faditor.sprite.SpriteSheetRenderer.cellRectSource(sheet, c, trueW, trueH);
                float[] ink = inkBox(bmp, Math.round(src.left / toSrc), Math.round(src.top / toSrc),
                        Math.round(src.right / toSrc), Math.round(src.bottom / toSrc));
                if (ink == null) continue;   // an empty cell stays where it is
                boxes.put(c, new com.fadcam.ui.faditor.ai.joybot.InkAlign.Box(ink[0] * toSrc, ink[1] * toSrc,
                        ink[2] * toSrc, ink[3] * toSrc, src.width(), src.height()));
            }
            if (boxes.isEmpty()) return "Error: those cells have no drawing to line up. Nothing changed.";
            java.util.Map<Integer, float[]> moves = com.fadcam.ui.faditor.ai.joybot.InkAlign.shifts(
                    boxes, sheet.getPivotX(), sheet.getPivotY(), feet);
            for (java.util.Map.Entry<Integer, float[]> e : moves.entrySet()) {
                com.fadcam.ui.faditor.sprite.SpriteSheet.CellXf t = sheet.cellTransform(e.getKey());
                com.fadcam.ui.faditor.sprite.SpriteSheet.CellXf xf = t == null
                        ? new com.fadcam.ui.faditor.sprite.SpriteSheet.CellXf() : t.copy();
                xf.dx = e.getValue()[0];
                xf.dy = e.getValue()[1];
                sheet.setCellTransform(e.getKey(), xf);
            }
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return (feet ? "Lined up the feet of " : "Centred ") + moves.size() + " cell(s) on '" + sheet.getName() + "'"
                    + (cells.size() > moves.size() ? " (" + (cells.size() - moves.size()) + " empty left as they were)." : ".");
        } catch (Exception e) {
            FLog.e(TAG, "align_sprite_cells failed", e);
            return "Error: couldn't line the cells up: " + e.getMessage();
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    /** {left, top, right, bottom} of the non-transparent pixels in a rectangle of {@code bmp}, cell-local; null when empty. */
    @Nullable
    private static float[] inkBox(@NonNull android.graphics.Bitmap bmp, int left, int top, int right, int bottom) {
        int x0 = Math.max(0, left), y0 = Math.max(0, top);
        int x1 = Math.min(bmp.getWidth(), right), y1 = Math.min(bmp.getHeight(), bottom);
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0) return null;
        int[] px = new int[w];
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            bmp.getPixels(px, 0, w, x0, y0 + y, w, 1);
            for (int x = 0; x < w; x++) {
                if (((px[x] >>> 24) & 0xFF) <= 16) continue;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }
        }
        if (maxX < 0) return null;
        return new float[]{minX + (x0 - left), minY + (y0 - top), maxX + 1 + (x0 - left), maxY + 1 + (y0 - top)};
    }

    /**
     * BOT-A31: a sheet's pivot, background key and lip-sync mouth shapes in one call, through the
     * sheet's own setters ({@code setPivot}, {@code setBgKey}, {@code assignViseme}) so the rules are
     * SpriteLab's. Everything is checked before anything changes; one save.
     */
    private String toolSetSpriteOptions(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = proj.spriteSheetById(sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }
        int count = sheet.cellCount();
        java.util.List<String> said = new java.util.ArrayList<>();
        // Read and check everything first: a half-applied sheet is worse than a refusal.
        Float px = null, py = null;
        JSONObject pivot = args.optJSONObject("pivot");
        if (pivot != null) {
            double x = pivot.optDouble("x", sheet.getPivotX()), y = pivot.optDouble("y", sheet.getPivotY());
            if (Double.isNaN(x) || Double.isNaN(y) || x < 0 || x > 1 || y < 0 || y > 1) {
                return "Error: pivot x and y are 0..1 of a cell (0.5,1 = bottom centre). Nothing changed.";
            }
            px = (float) x; py = (float) y;
        }
        Integer key = null;
        if (args.has("key")) {
            key = com.fadcam.ui.faditor.ai.joybot.SpriteOptions.keyColour(args.optString("key", ""));
            if (key == null) return "Error: key is \"#RRGGBB\", a colour name (green, blue, magenta, white, black) or \"none\". Nothing changed.";
        }
        java.util.LinkedHashMap<String, Integer> vis = new java.util.LinkedHashMap<>();
        JSONObject v = args.optJSONObject("visemes");
        if (v != null) {
            java.util.Iterator<String> it = v.keys();
            while (it.hasNext()) {
                String k = it.next();
                String name = com.fadcam.ui.faditor.ai.joybot.SpriteOptions.viseme(k);
                if (name == null) {
                    return "Error: '" + k + "' is not a mouth shape. Use REST, AA, EE, OO, CLOSURE (m b p) or FRIC (f v s). Nothing changed.";
                }
                int cell = v.optInt(k, Integer.MIN_VALUE);
                if (cell == Integer.MIN_VALUE || cell >= count || cell < -1) {
                    return "Error: " + name + " needs a cell 0.." + (count - 1) + " (or -1 to clear). Nothing changed.";
                }
                vis.put(name, cell);
            }
        }
        if (px == null && key == null && vis.isEmpty() && !args.has("tolerance")) {
            return "Error: give a pivot, a key or visemes to change.";
        }
        if (px != null) {
            sheet.setPivot(px, py);
            said.add("pivot " + Math.round(px * 100) + "%, " + Math.round(py * 100) + "%");
        }
        if (key != null || args.has("tolerance")) {
            int colour = key != null ? key : sheet.getBgKeyColor();
            Double pct = args.has("tolerance") ? args.optDouble("tolerance") : null;
            float tol = colour == 0 ? 0f : com.fadcam.ui.faditor.ai.joybot.SpriteOptions.tolerance(pct, sheet.getKeyTolerance());
            sheet.setBgKey(colour, tol);
            said.add(colour == 0 ? "no background key" : String.format(java.util.Locale.US,
                    "background key #%06X at %d%%", 0xFFFFFF & colour, Math.round(tol * 100)));
        }
        for (java.util.Map.Entry<String, Integer> e : vis.entrySet()) {
            sheet.assignViseme(e.getKey(), e.getValue());
            said.add(e.getValue() < 0 ? e.getKey() + " cleared" : e.getKey() + " = cell " + e.getValue());
        }
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Set on '" + sheet.getName() + "': " + android.text.TextUtils.join(", ", said) + ".";
    }

    /**
     * AN-05: write cell TAGS, the second half of STATE 9 #12 (names were the first). Rules in
     * {@link com.fadcam.ui.faditor.ai.joybot.CellTags}; the record is made under the SOURCE cell, as
     * SpriteLab's own tag chips do ({@code SpriteSheetEditorActivity.ensureCell}), so a rearranged
     * sheet keeps each tag on its picture.
     */
    private String toolTagSpriteCells(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        JSONObject tags = labelsAsObject(args.opt("tags"));
        if (tags == null || tags.length() == 0) {
            return "Error: 'tags' must be an object of cellIndex -> tags, "
                    + "e.g. {\"0\":[\"mouth\",\"closed\"],\"1\":\"mouth, open\"}.";
        }
        com.fadcam.ui.faditor.ai.joybot.CellTags.Mode mode =
                com.fadcam.ui.faditor.ai.joybot.CellTags.modeOf(args.optString("mode", "add"));
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = proj.spriteSheetById(sheetId);
        if (sheet == null) {
            return "Error: no sprite sheet with id '" + sheetId + "'. " + availableSheetsLine(proj);
        }
        int count = sheet.cellCount();
        int changed = 0;
        java.util.List<String> rejected = new java.util.ArrayList<>();
        java.util.Iterator<String> keys = tags.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            int cell;
            try {
                cell = Integer.parseInt(k.trim());
            } catch (NumberFormatException e) {
                rejected.add(k + " (not a cell index)");
                continue;
            }
            if (cell < 0 || cell >= count) { rejected.add(String.valueOf(cell)); continue; }
            java.util.List<String> given = new java.util.ArrayList<>();
            Object v = tags.opt(k);
            if (v instanceof JSONArray) {
                JSONArray a = (JSONArray) v;
                for (int i = 0; i < a.length(); i++) given.add(a.optString(i, ""));
            } else if (v != null && v != JSONObject.NULL) {
                given.add(String.valueOf(v));
            }
            given = com.fadcam.ui.faditor.ai.joybot.CellTags.parse(given);
            com.fadcam.ui.faditor.sprite.SpriteSheet.Cell meta = sheet.cellAt(cell);
            java.util.List<String> now = meta != null ? meta.tags : java.util.Collections.<String>emptyList();
            java.util.List<String> next = com.fadcam.ui.faditor.ai.joybot.CellTags.apply(now, given, mode);
            if (next.equals(now)) continue;
            if (meta == null) {
                meta = new com.fadcam.ui.faditor.sprite.SpriteSheet.Cell(sheet.sourceCell(cell), "");
                sheet.getCells().add(meta);
            }
            meta.tags.clear();
            meta.tags.addAll(next);
            changed++;
        }
        if (changed == 0) {
            return rejected.isEmpty()
                    ? "Nothing to change: those cells already have those tags on '" + sheet.getName() + "'."
                    : "Error: nothing applied. Rejected: " + rejected + ". This sheet has " + count + " cells.";
        }
        storage.save(proj);
        AIChatState.signalModified(projectId);   // SpriteLab reloads on this, as for names
        StringBuilder out = new StringBuilder("Tagged " + changed + " cell(s) on '" + sheet.getName() + "'.");
        if (!rejected.isEmpty()) {
            out.append(" REJECTED (outside the ").append(count).append("-cell grid): ").append(rejected).append('.');
        }
        return out.toString();
    }

    /**
     * FF-B: apply a whole PROPOSAL in one call — grid, names and animations together.
     *
     * <p>The point is atomicity of INTENT. A model that has just looked at a sheet wants to say
     * "it is 8x4, these are the walk frames, here is the cycle" as one thought; making it place
     * three separate calls invites a half-applied sheet when one of them is rejected. Everything
     * is validated before anything is saved.</p>
     *
     * <p>Deliberately reuses the individual tools' own validation by calling them, rather than
     * restating the rules — a second copy of "is this cell in range" is how the two would come
     * to disagree.</p>
     */
    /** A proposal that stopped half way: what was already done stays done, and the answer must say both. */
    private static String partly(@NonNull CharSequence done, @NonNull String part, @NonNull String why) {
        return done.length() == 0 ? "Error: " + part + ": " + why
                : "Error: stopped at " + part + ": " + why + " Already done, and still there: " + done.toString().trim();
    }

    private String toolApplySpriteProposal(@NonNull JSONObject args) {
        String sheetId = args.optString("sheetId", "");
        if (sheetId.isEmpty()) return "Error: 'sheetId' is required.";
        JSONObject proposal = args.optJSONObject("proposal");
        if (proposal == null) {
            return "Error: 'proposal' is required — an object with any of "
                    + "\"grid\", \"labels\", \"animations\".";
        }
        StringBuilder log = new StringBuilder();

        if (proposal.has("grid")) {
            JSONObject grid = proposal.optJSONObject("grid");
            if (grid == null) return "Error: proposal.grid must be an object.";
            try {
                grid.put("sheetId", sheetId);
            } catch (org.json.JSONException e) {
                return "Error: could not read proposal.grid: " + e.getMessage();
            }
            String r = toolSetSpriteGrid(grid);
            if (r.startsWith("Error")) return "Stopped before any change — grid: " + r;
            log.append(r).append(' ');
        }
        if (proposal.has("labels")) {
            JSONObject wrap = new JSONObject();
            try {
                wrap.put("sheetId", sheetId);
                wrap.put("labels", proposal.optJSONObject("labels"));
            } catch (org.json.JSONException e) {
                return "Error: could not read proposal.labels: " + e.getMessage();
            }
            String r = toolLabelSpriteCells(wrap);
            if (r.startsWith("Error")) return partly(log, "labels", r);
            log.append(r).append(' ');
        }
        org.json.JSONArray anims = proposal.optJSONArray("animations");
        if (anims != null) {
            for (int i = 0; i < anims.length(); i++) {
                JSONObject a = anims.optJSONObject(i);
                if (a == null) continue;
                try {
                    a.put("sheetId", sheetId);
                } catch (org.json.JSONException e) {
                    return partly(log, "animation " + (i + 1), e.getMessage());
                }
                String r = toolAuthorSpriteAnimation(a);
                if (r.startsWith("Error")) return partly(log, "animation " + (i + 1), r);
                log.append(r).append(' ');
            }
        }
        if (log.length() == 0) {
            return "Nothing in the proposal — expected \"grid\", \"labels\" or \"animations\".";
        }
        return log.toString().trim();
    }

    private String toolApplyAvatarRig(@NonNull JSONObject args) {
        String rigJsonStr = extractRigJson(args);
        if (rigJsonStr == null) return "Error: 'rig' (the rig JSON) is required.";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        com.google.gson.JsonObject rj;
        try {
            rj = com.google.gson.JsonParser.parseString(rigJsonStr).getAsJsonObject();
        } catch (Exception e) {
            return "Error: rig is not valid JSON: " + e.getMessage();
        }
        com.fadcam.ui.faditor.avatar.AvatarRig rig =
                com.fadcam.ui.faditor.avatar.AvatarRig.fromJson(rj);

        java.util.Set<String> sheetIds = new java.util.HashSet<>();
        for (com.fadcam.ui.faditor.sprite.SpriteSheet s : proj.getSpriteSheets())
            sheetIds.add(s.getId());
        java.util.List<String> reasons =
                com.fadcam.ui.faditor.avatar.AvatarRigValidator.validate(rig, sheetIds);
        if (!reasons.isEmpty()) {
            StringBuilder sb = new StringBuilder("Refusing to apply an invalid rig:\n");
            for (String r : reasons) sb.append("  • ").append(r).append('\n');
            return sb.toString();
        }

        com.fadcam.ui.faditor.avatar.AvatarRig existing = proj.avatarRigById(rig.getId());
        if (existing != null) proj.getAvatarRigs().remove(existing);
        proj.getAvatarRigs().add(rig);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Created avatar rig \"" + rig.getName() + "\" (" + rig.getParts().size()
                + " parts, " + rig.getDomains().size() + " pose domains). Open Avatar Studio "
                + "to arm the pose extremes and fine-tune pivots.";
    }

    // ── D9: AI verbs for what is ACTUALLY BUILT — volume/envelope, fades, strike-cuts, silence, C2 baked ──
    // Do NOT add verbs for ducking, pan or FX — those engines do not exist yet and would be silent lies (§0 rule 6).

    private String toolSetAudioVolume(@NonNull JSONObject args) {
        String audioId = args.optString("audioClipId", "");
        String clipId = args.optString("clipId", audioId);
        if (clipId.isEmpty()) clipId = audioId;
        float vol = (float) args.optDouble("volume", 1.0);
        vol = Math.max(0f, Math.min(2f, vol));
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        // Try AudioClip first
        for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
            if (ac.getId().equals(clipId)) {
                ac.setVolumeLevel(vol);
                if (vol > 0) ac.setMuted(false);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Audio volume set to " + (int)(vol*100) + "% on " + clipId;
            }
        }
        // Fallback: video clip's audio
        com.fadcam.ui.faditor.model.Clip c = proj.getTimeline().findClipById(clipId);
        if (c != null) {
            c.setVolumeLevel(vol);
            if (vol > 0 && c.isOverlayClip()) c.setOverlayAudioEnabled(true);   // else a floating video stays silent
            if (vol > 0) c.setAudioMuted(false);
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Volume set to " + (int)(vol*100) + "% on " + clipId;
        }
        return "Error: audio clip not found: " + clipId;
    }

    private String toolSetAudioFade(@NonNull JSONObject args) {
        String audioId = args.optString("audioClipId", "");
        String clipId = args.optString("clipId", audioId);
        if (clipId.isEmpty()) clipId = audioId;
        long fadeIn = args.optLong("fadeInMs", -1);
        long fadeOut = args.optLong("fadeOutMs", -1);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
            if (ac.getId().equals(clipId)) {
                if (fadeIn >= 0) ac.setFadeInMs(fadeIn);
                if (fadeOut >= 0) ac.setFadeOutMs(fadeOut);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Fade set on " + clipId + " in=" + ac.getFadeInMs() + "ms out=" + ac.getFadeOutMs() + "ms";
            }
        }
        return "Error: audio clip not found: " + clipId + " (fade for video clip\u2019s audio not yet via AI — use the Level tab)";
    }

    private String toolRemoveSilence(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", args.optString("audioClipId", ""));
        if (clipId.isEmpty()) return "Error: clipId required";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.model.Clip clip = findClip(proj, clipId);
        if (clip == null) {
            for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
                if (ac.getId().equals(clipId)) return com.fadcam.ui.faditor.ai.actions.StudioActions.cutQuiet(context, storage, projectId, args);
            }
            return "Error: clip not found: " + clipId;
        }
        return cutSilences(clipId, (float) args.optDouble("sensitivity", 0.5), args);
    }

    /**
     * Finds and cuts the quiet places of a film clip in one save: found stretches are not kept with the project, so a second tool never
     * saw them. The same move as tapping a yellow silence band in the editor: each becomes a cut that can be tapped back.
     */
    private String cutSilences(@NonNull String clipId, float sensitivity, @NonNull JSONObject args) {
        notifyProgress("Detecting silence", 0);
        com.fadcam.ui.faditor.ai.actions.OthersTalk others = new com.fadcam.ui.faditor.ai.actions.OthersTalk(context);
        for (int go = 1; go <= 3; go++) {   // the person may have edited while he listened: then what was heard is laid on the project as it is now
            FaditorProject proj = storage.load(projectId);
            Clip clip = proj == null ? null : findClip(proj, clipId);
            if (clip == null) return "Error: that clip was removed while it was being checked for silences, so nothing was saved.";
            com.fadcam.ui.faditor.ai.actions.OthersTalk.Answer a;
            try {
                a = others.gaps(proj, proj.getTimeline().getClips().indexOf(clip), sensitivity, args);
            } catch (com.fadcam.ui.faditor.ai.actions.ActionError e) {
                return "Error: " + e.getMessage();
            }
            if (others.heardNew()) continue;
            if (a.stop != null) return "Error: " + a.stop;
            List<long[]> spans = new ArrayList<>(clip.getRemovedSpans());
            int cut = 0;
            long cutMs = 0;
            for (long[] g : a.go) {
                if (g[1] <= g[0] || com.fadcam.ui.faditor.ai.joybot.Fillers.isCut(g[0], g[1], spans)) continue;
                spans.add(new long[]{g[0], g[1]});
                cut++;
                cutMs += g[1] - g[0];
            }
            notifyProgress("Silences cut", 100);
            if (cut == 0) return "No silences to cut in clip " + clipId + "." + a.said();
            clip.setRemovedSpans(mergeSpans(spans));
            clip.setSilenceCandidates(new ArrayList<>());
            storage.save(proj);
            AIChatState.signalModified(projectId, "Remove " + cut + " silences");
            return String.format(java.util.Locale.US, "Cut %d silent spans (%.1fs) from clip %s. Each cut can be tapped back on the timeline.",
                    cut, cutMs / 1000.0, clipId) + a.said();
        }
        return "Error: the project kept changing while it was listened to, so nothing was cut. Try again.";
    }

    /** Sort and merge touching/overlapping spans, the way the editor stores removed spans. */
    @NonNull
    private static List<long[]> mergeSpans(@NonNull List<long[]> in) {
        List<long[]> spans = new ArrayList<>(in);
        java.util.Collections.sort(spans, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> merged = new ArrayList<>();
        for (long[] s : spans) {
            if (!merged.isEmpty() && s[0] <= merged.get(merged.size() - 1)[1] + 1) {
                merged.get(merged.size() - 1)[1] = Math.max(merged.get(merged.size() - 1)[1], s[1]);
            } else {
                merged.add(new long[]{s[0], s[1]});
            }
        }
        return merged;
    }

    // ── Fades, timing and names for ANY item (owner, 2026-10-14) ───────────────────────────
    // "Give all my clips a two second fade in from black and out" failed: the fade HANDLES (a
    // property of each clip/layer) had no tool at all, only TRANSITIONS (between two clips).
    // These tools reach every kind of item by id, so batches and "this one" both work.

    /** Every timed thing in the project, by id: spine clip, overlay clip, layer, sound. */
    private static final class Item {
        final String id, kind, name;
        @Nullable final Clip clip;                 // spine or overlay video/picture clip
        final boolean spine;
        final long timelineStart;                  // where it starts on the timeline
        @Nullable final Object obj;                // the layer object otherwise

        Item(String id, String kind, String name, @Nullable Clip clip, boolean spine, long start,
             @Nullable Object obj) {
            this.id = id; this.kind = kind; this.name = name; this.clip = clip; this.spine = spine;
            this.timelineStart = start; this.obj = obj;
        }
    }

    @NonNull
    private List<Item> allItems(@NonNull FaditorProject proj) {
        List<Item> out = new ArrayList<>();
        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            out.add(new Item(c.getId(), c.isImageClip() ? "picture clip" : c.isGeneratedSlide() ? "slide" : "video clip",
                    friendlyClipName(c), c, true, tl.getClipStartMs(i), null));
        }
        for (Clip oc : tl.getOverlayClips()) {
            out.add(new Item(oc.getId(), "video layer", friendlyClipName(oc), oc, false, oc.getOverlayStartMs(), null));
        }
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
            out.add(new Item(o.getId(), o.isImage() ? "image layer" : "text layer",
                    o.getName() != null ? o.getName() : o.isImage() ? "image" : o.getText(),
                    null, false, o.getStartMs(), o));
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem s : tl.getSpriteOverlays()) {
            out.add(new Item(s.getId(), "sprite layer", s.getName() != null ? s.getName() : "sprite",
                    null, false, s.getStartMs(), s));
        }
        for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            out.add(new Item(w.getId(), "visualizer", w.getName() != null ? w.getName() : "visualizer",
                    null, false, w.getStartMs(), w));
        }
        for (com.fadcam.ui.faditor.model.AdjustmentLayer a : tl.getAdjustmentLayers()) {
            out.add(new Item(a.getId(), "adjustment layer", a.getName(), null, false, a.getStartMs(), a));
        }
        for (com.fadcam.ui.faditor.model.AudioClip ac : tl.getAudioClips()) {
            out.add(new Item(ac.getId(), "audio clip", ac.getLabel(), null, false, ac.getOffsetMs(), ac));
        }
        return out;
    }

    /** The items named by {"ids":[…]} or {"which":"clips|layers|everything"}. */
    @NonNull
    private List<Item> pick(@NonNull FaditorProject proj, @NonNull JSONObject args) {
        List<Item> all = allItems(proj);
        List<Item> out = new ArrayList<>();
        JSONArray ids = args.optJSONArray("ids");
        String one = args.optString("id", "");
        if (ids != null || !one.isEmpty()) {
            java.util.Set<String> want = new java.util.HashSet<>();
            if (!one.isEmpty()) want.add(one);
            if (ids != null) for (int i = 0; i < ids.length(); i++) want.add(ids.optString(i));
            for (Item it : all) if (want.contains(it.id)) out.add(it);
            return out;
        }
        String which = args.optString("which", "clips");
        for (Item it : all) {
            boolean isClip = it.spine;
            if ("everything".equals(which) || ("clips".equals(which) && isClip)
                    || ("layers".equals(which) && !isClip && !"audio clip".equals(it.kind))
                    || ("audio".equals(which) && "audio clip".equals(it.kind))) {
                out.add(it);
            }
        }
        return out;
    }

    /** Duration of an item on the timeline. */
    private static long itemLength(@NonNull Item it) {
        if (it.clip != null) return it.clip.getVisualDurationMs();
        if (it.obj instanceof com.fadcam.ui.faditor.model.TextOverlayItem) {
            com.fadcam.ui.faditor.model.TextOverlayItem o = (com.fadcam.ui.faditor.model.TextOverlayItem) it.obj;
            return o.getEndMs() == Long.MAX_VALUE ? Long.MAX_VALUE : o.getEndMs() - o.getStartMs();
        }
        if (it.obj instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem) {
            com.fadcam.ui.faditor.sprite.SpriteOverlayItem s = (com.fadcam.ui.faditor.sprite.SpriteOverlayItem) it.obj;
            return s.getEndMs() - s.getStartMs();
        }
        if (it.obj instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance) {
            com.fadcam.ui.faditor.model.WaveformOverlayInstance w = (com.fadcam.ui.faditor.model.WaveformOverlayInstance) it.obj;
            return w.getEndMs() - w.getStartMs();
        }
        if (it.obj instanceof com.fadcam.ui.faditor.model.AdjustmentLayer) {
            return ((com.fadcam.ui.faditor.model.AdjustmentLayer) it.obj).getDurationMs();
        }
        if (it.obj instanceof com.fadcam.ui.faditor.model.AudioClip) {
            return ((com.fadcam.ui.faditor.model.AudioClip) it.obj).getTrimmedDurationMs();
        }
        return 0;
    }

    /**
     * Fade handles: fade in from black (or from nothing, for a layer) at the start and out at
     * the end of each item. NOT transitions — those sit BETWEEN two clips (remove_transitions).
     */
    private String toolSetFades(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        long in = args.has("fadeInMs") ? Math.max(0, args.optLong("fadeInMs", 0)) : -1;
        long out = args.has("fadeOutMs") ? Math.max(0, args.optLong("fadeOutMs", 0)) : -1;
        if (in < 0 && out < 0) return "Error: give fadeInMs and/or fadeOutMs (0 removes a fade)";
        List<Item> items = pick(proj, args);
        if (items.isEmpty()) return "Error: nothing matched (use ids from the project context, or which=clips|layers|audio|everything)";
        int done = 0;
        StringBuilder skipped = new StringBuilder();
        for (Item it : items) {
            long len = itemLength(it);
            if (it.clip != null) {
                if (in >= 0) it.clip.setMasterFadeInMs(Math.min(in, len / 2));
                if (out >= 0) it.clip.setMasterFadeOutMs(Math.min(out, len / 2));
                done++;
            } else if (it.obj instanceof com.fadcam.ui.faditor.model.TextOverlayItem) {
                com.fadcam.ui.faditor.model.TextOverlayItem o = (com.fadcam.ui.faditor.model.TextOverlayItem) it.obj;
                if (len == Long.MAX_VALUE) {
                    if (in >= 0) o.setImageFadeInMs(in);
                    if (out >= 0) o.setImageFadeOutMs(out);
                } else {
                    if (in >= 0) o.setImageFadeInMs(in, len);
                    if (out >= 0) o.setImageFadeOutMs(out, len);
                }
                done++;
            } else if (it.obj instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem) {
                com.fadcam.ui.faditor.sprite.SpriteOverlayItem s = (com.fadcam.ui.faditor.sprite.SpriteOverlayItem) it.obj;
                if (in >= 0) s.setFadeInMs(Math.min(in, len / 2));
                if (out >= 0) s.setFadeOutMs(Math.min(out, len / 2));
                done++;
            } else if (it.obj instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance) {
                com.fadcam.ui.faditor.model.WaveformOverlayInstance w = (com.fadcam.ui.faditor.model.WaveformOverlayInstance) it.obj;
                if (in >= 0) w.setFadeInMs(Math.min(in, len / 2));
                if (out >= 0) w.setFadeOutMs(Math.min(out, len / 2));
                done++;
            } else if (it.obj instanceof com.fadcam.ui.faditor.model.AudioClip) {
                com.fadcam.ui.faditor.model.AudioClip a = (com.fadcam.ui.faditor.model.AudioClip) it.obj;
                if (in >= 0) a.setFadeInMs(Math.min(in, len / 2));
                if (out >= 0) a.setFadeOutMs(Math.min(out, len / 2));
                done++;
            } else {
                if (skipped.length() > 0) skipped.append(", ");
                skipped.append(it.kind);
            }
        }
        if (done == 0) return "Error: those items have no fade handles (" + skipped + ")";
        storage.save(proj);
        AIChatState.signalModified(projectId, "Set fades on " + done + " item" + (done == 1 ? "" : "s"));
        return "Fade handles set on " + done + " item(s): "
                + (in >= 0 ? "fade in " + in + "ms " : "") + (out >= 0 ? "fade out " + out + "ms" : "")
                + " (capped at half of each item's length)."
                + (skipped.length() > 0 ? " Skipped (no fade handles): " + skipped + "." : "");
    }

    /** Remove transitions (the effects between clips), all or just the fade kinds, or at given seams. */
    private String toolRemoveTransitions(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        // Say what to remove: an empty call (a cut-off reply arrives as {}) used to mean "all"
        // and wiped every transition (audit 2026-10-18 J1).
        if (!args.has("kind") && !args.has("seams")) {
            return "Error: say which transitions: seams [n, …] for some, or kind \"all\" / \"fades\". Nothing was removed.";
        }
        String kind = args.optString("kind", "all");
        JSONArray seams = args.optJSONArray("seams");
        java.util.Set<Integer> only = null;
        if (seams != null) {
            only = new java.util.HashSet<>();
            for (int i = 0; i < seams.length(); i++) only.add(seams.optInt(i));
        }
        List<com.fadcam.ui.faditor.model.Transition> ts = proj.getTimeline().getTransitions();
        int removed = 0;
        // STU-5 choice A: taking a blend away moves the later clips (and the layers above with them).
        java.util.Map<String, Long> anchorsBefore = proj.getTimeline().beginStructural();
        try {
            for (int i = ts.size() - 1; i >= 0; i--) {
                com.fadcam.ui.faditor.model.Transition t = ts.get(i);
                if ("fades".equals(kind) && !t.isFade()) continue;
                if (only != null && !only.contains(t.clipIndex)) continue;
                proj.getTimeline().removeTransition(i);
                removed++;
            }
        } finally {
            proj.getTimeline().endStructural(anchorsBefore);
        }
        if (removed == 0) return "No matching transitions to remove.";
        storage.save(proj);
        AIChatState.signalModified(projectId, "Remove " + removed + " transitions");
        return "Removed " + removed + " transition(s).";
    }

    /**
     * When an item starts and ends on the timeline. "Make it end here" = endMs at the playhead.
     * Spine clips trim their own source (the video gets shorter or longer); layers just move edges.
     */
    private String toolSetItemTime(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String id = args.optString("id", "");
        Item it = null;
        for (Item x : allItems(proj)) if (x.id.equals(id)) { it = x; break; }
        if (it == null) return "Error: no item with id '" + id + "'";
        boolean hasStart = args.has("startMs"), hasEnd = args.has("endMs");
        if (!hasStart && !hasEnd) return "Error: give startMs and/or endMs (timeline milliseconds)";
        long start = hasStart ? Math.max(0, args.optLong("startMs")) : it.timelineStart;
        long len = itemLength(it);
        long end = hasEnd ? args.optLong("endMs") : (len == Long.MAX_VALUE ? Long.MAX_VALUE : it.timelineStart + len);
        if (end != Long.MAX_VALUE && end <= start + 50) return "Error: it would end before it starts";
        if (it.clip != null && it.spine) {
            // A spine clip's place is set by the clips before it; trim its own source instead.
            Clip c = it.clip;
            com.fadcam.ui.faditor.model.ClipKeys keys = com.fadcam.ui.faditor.model.ClipKeys.of(c);
            if (hasEnd) {
                long local = Math.max(50, end - it.timelineStart);
                if (local > c.getVisualDurationMs()) return "Error: a clip can't end later than its footage; it already ends at "
                        + (it.timelineStart + c.getVisualDurationMs()) + "ms";
                // Its own end already: nothing to trim (mapping that point gives -1, audit J11).
                if (local < c.getVisualDurationMs()) c.setOutPointMs(c.mapToSourceMs(local));
            }
            if (hasStart && start > it.timelineStart) {
                c.setInPointMs(c.mapToSourceMs(start - it.timelineStart));
            }
            keys.follow(c);
        } else if (it.clip != null) {
            // A floating video: its length is the FINAL end minus the FINAL start (audit J11).
            Clip c = it.clip;
            if (hasEnd && end != Long.MAX_VALUE) {
                long want = Math.max(50, end - start), have = c.getVisualDurationMs();
                if (want < have) {
                    c.setOutPointMs(c.mapToSourceMs(want));
                } else if (want > have) {
                    // Longer: more of the source after its out point, at its speed, if the file has it.
                    if (c.hasLoopExtension()) {
                        return "Error: this video loops, so it can't be lengthened by its end time; change its loop instead.";
                    }
                    long more = PreviewClock.mediaSpan(c.getSpeedMultiplier(), (want - have));
                    long room = c.getSourceDurationMs() - c.getOutPointMs();
                    if (more > room) {
                        return "Error: the video's footage runs out; from " + clock(start) + " it can last at most "
                                + clock(have + (long) (room / Math.max(0.01f, c.getSpeedMultiplier()))) + ".";
                    }
                    c.setOutPointMs(c.getOutPointMs() + more);
                }
            }
            if (hasStart) c.moveOverlayTo(start);
        } else if (it.obj instanceof com.fadcam.ui.faditor.model.TextOverlayItem) {
            ((com.fadcam.ui.faditor.model.TextOverlayItem) it.obj).setTimeRange(start, end);
        } else if (it.obj instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem) {
            ((com.fadcam.ui.faditor.sprite.SpriteOverlayItem) it.obj).setTimeRange(start, end);
        } else if (it.obj instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance) {
            ((com.fadcam.ui.faditor.model.WaveformOverlayInstance) it.obj).moveTimeRange(start, end);
        } else if (it.obj instanceof com.fadcam.ui.faditor.model.AdjustmentLayer) {
            com.fadcam.ui.faditor.model.AdjustmentLayer a = (com.fadcam.ui.faditor.model.AdjustmentLayer) it.obj;
            a.setStartMs(start);
            if (end != Long.MAX_VALUE) a.setDurationMs(end - start);
        } else if (it.obj instanceof com.fadcam.ui.faditor.model.AudioClip) {
            com.fadcam.ui.faditor.model.AudioClip a = (com.fadcam.ui.faditor.model.AudioClip) it.obj;
            // Its length is the FINAL end minus the FINAL start (it used the old start, audit J11).
            long newStart = hasStart ? start : a.getOffsetMs();
            if (hasEnd && end != Long.MAX_VALUE) a.setOutPointMs(a.getInPointMs() + PreviewClock.mediaSpanRound(a.getSpeed(), Math.max(50, end - newStart)));   // STU-8p: timeline length at its speed
            if (hasStart) a.setOffsetMs(start);
        } else {
            return "Error: can't retime a " + it.kind;
        }
        storage.save(proj);
        AIChatState.signalModified(projectId, "Retime " + it.kind);
        // Say what it IS now, read back from the project, not what was asked for (audit J11).
        Item now = null;
        for (Item x : allItems(proj)) if (x.id.equals(id)) { now = x; break; }
        long nowStart = now != null ? now.timelineStart : start;
        long nowLen = now != null ? itemLength(now) : Long.MAX_VALUE;
        String until = nowLen == Long.MAX_VALUE ? (end == Long.MAX_VALUE ? "the end" : clock(end)) : clock(nowStart + nowLen);
        return "The " + it.kind + " “" + it.name + "” now runs from " + clock(nowStart) + " to " + until
                + (it.spine ? " (it's on the main track, so it was trimmed and the video's length changed)." : ".");
    }

    /** "1:02.35" — minutes, seconds and hundredths, for sentences people read. */
    @NonNull
    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(java.util.Locale.US, "%d:%02d.%02d", s / 60, s % 60, (Math.max(0, ms) % 1000) / 10);
    }

    /** A name of your choosing for any clip or layer (shown to Joybot, and where the app shows names). */
    private String toolRenameItem(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String ref = args.optString("id", "");
        if (ref.isEmpty()) ref = args.optString("item", "");
        String name = args.optString("name", "").trim();
        if (name.isEmpty()) return "Error: 'name' is required";
        Object found = resolveNamedItem(proj, ref, false);
        if (found instanceof String) return (String) found;
        Item it = (Item) found;
        applyGivenName(it, name);
        storage.save(proj);
        AIChatState.signalModified(projectId, "Rename to " + name);
        return "Renamed the " + it.kind + " to \"" + name + "\".";
    }

    /**
     * The person's own name for an item, or null when it has none. For clips and layers this is the
     * new {@code name} field; audio clips and adjustment layers keep their existing label/name.
     * Never {@code Clip.displayName}: that is the original FILE name (relinking, "Blank (auto)").
     */
    @Nullable
    private static String givenName(@NonNull Item it) {
        if (it.clip != null) return it.clip.getName();
        Object o = it.obj;
        if (o instanceof com.fadcam.ui.faditor.model.TextOverlayItem) return ((com.fadcam.ui.faditor.model.TextOverlayItem) o).getName();
        if (o instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem) return ((com.fadcam.ui.faditor.sprite.SpriteOverlayItem) o).getName();
        if (o instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance) return ((com.fadcam.ui.faditor.model.WaveformOverlayInstance) o).getName();
        if (o instanceof com.fadcam.ui.faditor.model.AudioClip) return ((com.fadcam.ui.faditor.model.AudioClip) o).getLabel();
        if (o instanceof com.fadcam.ui.faditor.model.AdjustmentLayer) return ((com.fadcam.ui.faditor.model.AdjustmentLayer) o).getName();
        return null;
    }

    /** Writes the name into the right field for the item's kind (no rendering state is touched). */
    private static void applyGivenName(@NonNull Item it, @NonNull String name) {
        Object o = it.obj;
        if (it.clip != null) it.clip.setName(name);
        else if (o instanceof com.fadcam.ui.faditor.model.TextOverlayItem) ((com.fadcam.ui.faditor.model.TextOverlayItem) o).setName(name);
        else if (o instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem) ((com.fadcam.ui.faditor.sprite.SpriteOverlayItem) o).setName(name);
        else if (o instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance) ((com.fadcam.ui.faditor.model.WaveformOverlayInstance) o).setName(name);
        else if (o instanceof com.fadcam.ui.faditor.model.AudioClip) ((com.fadcam.ui.faditor.model.AudioClip) o).setLabel(name);
        else if (o instanceof com.fadcam.ui.faditor.model.AdjustmentLayer) ((com.fadcam.ui.faditor.model.AdjustmentLayer) o).setName(name);
    }

    /**
     * Resolve "Cat 2" or an id to ONE item. An id always wins. Otherwise the person's names are
     * compared (case-insensitive, whole name). Two items with the same name are allowed (owner
     * ruling 10-14), so a name that fits several returns a question to relay, never a guess.
     *
     * @return the {@link Item}, or an "Error: ..." / "Which one?" String to hand back as-is
     */
    @NonNull
    private Object resolveNamedItem(@NonNull FaditorProject proj, @NonNull String ref, boolean clipsOnly) {
        if (ref.trim().isEmpty()) return "Error: say which item (its id, or the name you gave it)";
        List<Item> all = allItems(proj);
        for (Item x : all) {
            if (x.id.equals(ref) && (!clipsOnly || x.clip != null)) return x;
        }
        List<Item> hits = new ArrayList<>();
        for (Item x : all) {
            if (clipsOnly && x.clip == null) continue;
            String g = givenName(x);
            if (g != null && g.trim().equalsIgnoreCase(ref.trim())) hits.add(x);
        }
        if (hits.isEmpty()) return "Error: no item with id or name '" + ref + "'";
        if (hits.size() == 1) return hits.get(0);
        StringBuilder q = new StringBuilder("Which one? ").append(hits.size()).append(" items are called \"")
                .append(ref).append("\":");
        for (Item h : hits) {
            q.append("\n  - the ").append(h.kind).append(" at ").append(clock(h.timelineStart))
                    .append(" (id=").append(h.id).append(")");
        }
        q.append("\nAsk the person which, then call again with that id. Nothing was changed.");
        return q.toString();
    }

    /** A visualizer over an audio clip (or a video clip's sound), the length of that clip. */
    private String toolAddVisualizer(@NonNull JSONObject args) {
        String id = args.optString("audioClipId", args.optString("clipId", ""));
        String style = args.optString("style", "spectrum_mirror");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();
        long start = -1, dur = 0;
        if (id.isEmpty() && !tl.getAudioClips().isEmpty()) id = tl.getAudioClips().get(0).getId();
        for (com.fadcam.ui.faditor.model.AudioClip ac : tl.getAudioClips()) {
            if (ac != null && ac.getId().equals(id)) {
                start = ac.getOffsetMs();
                dur = ac.getTrimmedDurationMs();
                break;
            }
        }
        if (start < 0) {
            for (int i = 0; i < tl.getClipCount(); i++) {
                Clip c = tl.getClip(i);
                if (c.getId().equals(id)) {
                    start = tl.getClipStartMs(i);
                    dur = c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
                    break;
                }
            }
        }
        if (start < 0 || dur <= 0) return "Error: no clip with sound found for id '" + id + "'";
        com.fadcam.ui.faditor.model.WaveformOverlayInstance wo =
                new com.fadcam.ui.faditor.model.WaveformOverlayInstance(style);
        wo.setAudioSourceRef(id);
        wo.setTimeRange(start, start + dur);
        wo.setCenter(0.5f, 0.78f);
        wo.setSize(0.85f, 0.22f);
        tl.addWaveformOverlay(wo);
        storage.save(proj);
        AIChatState.signalModified(projectId, "Add a visualizer");
        return "Visualizer added (" + style + ") for " + (dur / 1000) + "s, reading clip " + id + ".";
    }

    private String toolSplitClip(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        long splitMs = args.optLong("splitMs", -1);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (tl.getClip(i).getId().equals(clipId)) {
                int result = tl.splitAt(i, splitMs);
                if (result >= 0) {
                    tl.shiftTransitionsAfterSplit(result);   // as the scissors do: a transition stays on its own seam
                    storage.save(proj);
                    AIChatState.signalModified(projectId);
                    return "Clip split at " + splitMs + "ms. New clips: "
                            + tl.getClip(result).getId() + ", "
                            + tl.getClip(result + 1).getId();
                }
                return "Error: split point out of range";
            }
        }
        return "Error: clip not found: " + clipId;
    }

    private String toolDeleteClip(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (tl.getClip(i).getId().equals(clipId)) {
                // As the Studio's bin: never the last clip, never half of a recorded pair, and the transitions and
                // the layers over later clips keep their places.
                if (tl.getClipCount() <= 1) return "Error: it is the only clip, and a video needs one. Nothing changed.";
                Clip partner = tl.findLinkedClip(tl.getClip(i));
                if (partner != null) return "Error: that clip was recorded together with another one, and the Studio deletes the two together."
                        + " Nothing changed: ask the person to delete it with the bin, so they choose.";
                java.util.Map<String, Long> before = tl.beginStructural();
                tl.removeClip(i);
                tl.removeTransitionsForDeletedClip(i);
                tl.endStructural(before);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Clip deleted: " + clipId;
            }
        }
        return "Error: clip not found: " + clipId;
    }

    private String toolSetClipSpeed(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        float speed = (float) args.optDouble("speed", 1.0);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();
        for (com.fadcam.ui.faditor.model.AudioClip s : tl.getAudioClips()) {
            if (!s.getId().equals(clipId)) continue;
            // As the Speed sheet does for a sound: slowing stops where the next sound on its row starts.
            float was = s.getSpeed(), can = com.fadcam.ui.faditor.model.SoundSpeed.allowed(s, tl.getAudioClips(), speed);
            com.fadcam.ui.faditor.model.ItemOpsBind.SoundState keep = com.fadcam.ui.faditor.model.ItemOpsBind.state(s);
            s.setSpeed(can);
            com.fadcam.ui.faditor.model.ItemOpsBind.followSpeed(s, keep, was);
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Speed set to " + s.getSpeed() + "x for the sound " + clipId + (Math.abs(s.getSpeed() - speed) < 0.001f ? ""
                    : " (" + speed + "x was asked for; there is no room or it is past the limit. Tell the person.)");
        }
        Clip clip = tl.findClipById(clipId);   // a floating video has a speed too
        if (clip == null) return "Error: clip not found: " + clipId;
        float asked = speed;
        speed = Math.max(0.25f, Math.min(4f, speed));
        com.fadcam.ui.faditor.undo.ClipSpeedEdit edit = new com.fadcam.ui.faditor.undo.ClipSpeedEdit(tl, clip);
        java.util.Map<String, Long> before = tl.beginStructural();   // a new length moves what comes after, titles and all
        edit.set(speed);
        tl.endStructural(before);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Speed set to " + speed + "x for clip " + clipId
                + (asked == speed ? "" : " (" + asked + "x was asked for; the fastest is 4x and the slowest 0.25x. Tell the person.)");
    }

    private String toolSetClipMuted(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        boolean muted = args.optBoolean("muted", false);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        for (com.fadcam.ui.faditor.model.AudioClip s : proj.getTimeline().getAudioClips()) {
            if (!s.getId().equals(clipId)) continue;
            s.setMuted(muted);
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Sound " + clipId + " " + (muted ? "muted" : "unmuted");
        }
        Clip clip = proj.getTimeline().findClipById(clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        clip.setAudioMuted(muted);
        if (!muted && clip.isOverlayClip()) clip.setOverlayAudioEnabled(true);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Clip " + clipId + " " + (muted ? "muted" : "unmuted");
    }

    private String toolToggleCaptions(@NonNull JSONObject args) throws org.json.JSONException {
        String clipId = args.optString("clipId", "");
        boolean enabled = args.optBoolean("enabled", true);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        if (enabled && clip.getActiveNamedTranscript() == null && clip.getTranscripts().isEmpty()) {
            // Captions ARE the transcript on screen, so a request for captions on a clip with no
            // words yet means "transcribe it, then show them" (owner, 2026-10-14) — not an error.
            String t = toolGenerateTranscript(new JSONObject().put("clipId", clipId).put("engine", "whisper"));
            if (t == null || t.startsWith("Error")) return t == null ? "Error: transcription failed" : t;
            proj = storage.load(projectId);
            clip = proj == null ? null : findClip(proj, clipId);
            if (clip == null) return "Error: clip not found after transcribing: " + clipId;
        }
        clip.setCaptionsEnabled(enabled);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Captions " + (enabled ? "enabled" : "disabled") + " for clip " + clipId;
    }

    private String toolSetCaptionStyle(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String style = args.optString("style", "pop");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        clip.setCaptionStyleId(style);
        clip.setCaptionsEnabled(true);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Caption style set to " + style + " for clip " + clipId;
    }

    private String toolSetCanvasPreset(@NonNull JSONObject args) {
        String said = args.optString("preset", "original").trim();
        // The Studio's own key ("9_16"): stored as "9:16" the preview changed shape and the exported film did not.
        String preset = com.fadcam.ui.faditor.ai.joybot.Shape.canvasKey(said);
        if (preset == null) return "Error: “" + said + "” is no shape I know. Say one like 16:9, 9:16, 1:1, 4:5 or 1920x640, or original. Nothing changed.";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        if (preset.equals(proj.getCanvasPreset())) return "The canvas is already " + said + ". Nothing changed.";
        proj.setCanvasPreset(preset);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Canvas set to " + said;
    }

    private String toolAddTextOverlay(@NonNull JSONObject args) {
        String text = args.optString("text", "Text");
        float cx = (float) args.optDouble("centerX", 0.5);
        float cy = (float) args.optDouble("centerY", 0.5);
        float size = (float) args.optDouble("sizeFraction", 0.1);
        long startMs = args.optLong("startMs", 0);
        long endMs = args.optLong("endMs", Long.MAX_VALUE);
        int color = args.optInt("colorInt", Studio.INK);

        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        com.fadcam.ui.faditor.model.TextOverlayItem item =
                new com.fadcam.ui.faditor.model.TextOverlayItem(text, color, cx, cy, size, 0f);
        item.setTimeRange(startMs, endMs);
        proj.getTimeline().addTextOverlay(item);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Text overlay added: id=" + item.getId() + " text=\"" + text + "\"";
    }

    private String toolRemoveTextOverlay(@NonNull JSONObject args) {
        String overlayId = args.optString("overlayId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        for (com.fadcam.ui.faditor.model.TextOverlayItem o
                : proj.getTimeline().getTextOverlays()) {
            if (o.getId().equals(overlayId)) {
                proj.getTimeline().removeTextOverlay(o);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Overlay removed: " + overlayId;
            }
        }
        return "Error: overlay not found: " + overlayId;
    }

    private String toolRemoveSpan(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        long startMs = args.optLong("startMs", -1);
        long endMs = args.optLong("endMs", -1);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        if (startMs < 0 || endMs <= startMs) return "Error: invalid span";
        String said;
        // A cut really cuts: it goes through the validated EditScript path, which turns the clip
        // into the pieces that stay and closes up everything behind it (like Studio's Clean).
        try {
            JSONObject opObj = new JSONObject();
            opObj.put("type", "REMOVE_SPAN");
            opObj.put("clipId", clipId);
            opObj.put("startMs", startMs);
            opObj.put("endMs", endMs);
            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Cut part of a clip");
            scriptObj.put("operations", new JSONArray().put(opObj));
            EditScript script = EditScript.fromJson(scriptObj.toString());
            com.fadcam.ui.faditor.ai.actions.OtherMics mics = com.fadcam.ui.faditor.ai.actions.OtherMics.of(context, () -> storage.load(projectId), script, args);
            if (mics.stop != null || mics.project == null) return "Error: " + mics.stop;
            proj = mics.project;
            said = mics.said;
            EditScriptApplier applier = new EditScriptApplier();
            applier.setAlongWithFilm(mics.along);
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Error: " + result.error;
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Cut removed: " + startMs + "-" + endMs + "ms of clip " + clipId
                + ". The rest closes up; the clip may now be several clips (list the clips again)." + said;
    }

    private String toolAddOpacityKeyframe(@NonNull JSONObject args) {
        String overlayId = args.optString("overlayId", "");
        long timelineMs = args.optLong("timelineMs", 0);
        float opacity = (float) args.optDouble("opacity", 1.0);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        for (com.fadcam.ui.faditor.model.TextOverlayItem o
                : proj.getTimeline().getTextOverlays()) {
            if (o.getId().equals(overlayId)) {
                o.addOpacityKeyframeAt(timelineMs, opacity);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Opacity keyframe added: " + timelineMs + "ms opacity=" + opacity
                        + " on overlay " + overlayId;
            }
        }
        return "Error: overlay not found: " + overlayId;
    }

    private String toolAddTransition(@NonNull JSONObject args) {
        String typeStr = args.optString("type", "FADE_IN_FROM_BLACK");
        long durationMs = args.optLong("durationMs", 500);
        int clipIndex = args.optInt("clipIndex", 0);
        float fuzziness = (float) args.optDouble("fuzziness", 0.0);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        try {
            com.fadcam.ui.faditor.model.Transition.Type type =
                    com.fadcam.ui.faditor.model.Transition.Type.valueOf(typeStr);
            com.fadcam.ui.faditor.model.Transition t =
                    new com.fadcam.ui.faditor.model.Transition(type, durationMs, clipIndex, fuzziness);
            // STU-5 choice A: a new blend moves the later clips (and the layers above with them).
            java.util.Map<String, Long> anchorsBefore = proj.getTimeline().beginStructural();
            try {
                proj.getTimeline().addTransition(t);
            } finally {
                proj.getTimeline().endStructural(anchorsBefore);
            }
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Transition added: " + typeStr + " duration=" + durationMs
                    + "ms fuzziness=" + fuzziness + " on clip " + clipIndex;
        } catch (IllegalArgumentException e) {
            return "Error: unknown transition type: " + typeStr
                    + ". Valid types: FADE_IN_FROM_BLACK, FADE_OUT_TO_BLACK, "
                    + "FADE_IN_FROM_WHITE, FADE_OUT_TO_WHITE, CROSS_DISSOLVE, "
                    + "WIPE_LEFT, WIPE_RIGHT, WIPE_UP, WIPE_DOWN, "
                    + "PUSH_LEFT, PUSH_RIGHT, PUSH_UP, PUSH_DOWN";
        }
    }

    private String toolListBRoll() {
        BRollBucket bucket = new BRollBucket(context);
        return bucket.getAssetsSummary();
    }

    private String toolAddBRollOverlay(@NonNull JSONObject args) {
        String assetName = args.optString("assetName", "");
        float cx = (float) args.optDouble("centerX", 0.5);
        float cy = (float) args.optDouble("centerY", 0.5);
        float size = (float) args.optDouble("sizeFraction", 0.3);
        long startMs = args.optLong("startMs", 0);
        long endMs = args.optLong("endMs", Long.MAX_VALUE);

        if (assetName.isEmpty()) return "Error: assetName is required";

        BRollBucket bucket = new BRollBucket(context);
        BRollBucket.AssetEntry found = null;
        for (BRollBucket.AssetEntry a : bucket.listAssets()) {
            if (a.name.equals(assetName)) {
                found = a;
                break;
            }
        }
        if (found == null) return "Error: asset not found: " + assetName
                + ". Use list_broll to see available assets.";

        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        com.fadcam.ui.faditor.model.TextOverlayItem item =
                com.fadcam.ui.faditor.model.TextOverlayItem.createImage(found.uri, cx, cy, size);
        item.setTimeRange(startMs, endMs);
        proj.getTimeline().addTextOverlay(item);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "B-roll overlay added from asset '" + assetName + "': id=" + item.getId();
    }

    private String toolExportProject(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        // Export is handled by the editor's ExportService — the AI can't
        // trigger it directly from a background thread, but it can tell
        // the user to press Export. Return a helpful message.
        return "Export must be triggered from the editor. Close this chat and tap the Export button (green upload icon). "
                + "The project is saved and ready with " + proj.getTimeline().getClipCount() + " clips.";
    }

    private String toolHealthCheck() {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        StringBuilder sb = new StringBuilder();
        sb.append("Project health check:\n");
        Timeline tl = proj.getTimeline();
        int issues = 0;

        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            // Check for missing media
            if (c.getSourceUri() == null) {
                sb.append("  ⚠ Clip ").append(i).append(": no source URI\n");
                issues++;
            }
            // Check for invalid trim
            if (c.getOutPointMs() <= c.getInPointMs()) {
                sb.append("  ⚠ Clip ").append(i).append(": invalid trim (out<=in)\n");
                issues++;
            }
            // Check for overlays outside timeline range
            long clipDur = c.getTrimmedDurationMs();
            if (clipDur <= 0) {
                sb.append("  ⚠ Clip ").append(i).append(": zero duration\n");
                issues++;
            }
        }

        // Check overlays
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
            if (o.getEndMs() != Long.MAX_VALUE && o.getEndMs() <= o.getStartMs()) {
                sb.append("  ⚠ Overlay ").append(o.getId()).append(": invalid time range\n");
                issues++;
            }
        }

        if (issues == 0) {
            sb.append("  ✓ No issues found. ");
            sb.append(tl.getClipCount()).append(" clips, ");
            sb.append(tl.getTextOverlays().size()).append(" overlays, ");
            sb.append(tl.hasAudioClips() ? tl.getAudioClipCount() + " audio clips" : "no audio clips");
            sb.append("\n");
        }
        return sb.toString();
    }

    private String toolAutoChapters(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        java.util.List<NamedTranscript> versions = clip.getTranscripts();
        if (versions.isEmpty()) return "Error: no transcript. Generate one first.";
        NamedTranscript nt = clip.getActiveNamedTranscript();
        if (nt == null) nt = versions.get(0);

        // A chapter starts after a real break: a long pause, or a sentence end once the current
        // chapter has run at least MIN_MS. The first version split on EVERY sentence end, so a
        // ten-minute talk came back as two hundred "chapters". The longest pauses win when there
        // are more candidates than MAX.
        final long MIN_MS = 30_000;
        final int MAX = 12;
        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> kept = new ArrayList<>();
        for (var w : nt.transcript.words) {
            if (w.struck || com.fadcam.ui.faditor.ai.joybot.Fillers.isCut(w.startMs, w.endMs, clip.getRemovedSpans())) continue;
            kept.add(w);
        }
        if (kept.isEmpty()) return "Error: the transcript has no words left in the video.";
        java.util.List<long[]> starts = new ArrayList<>();   // {wordIndex, pauseMs}
        starts.add(new long[]{0, Long.MAX_VALUE});
        long chapterStart = kept.get(0).startMs;
        for (int i = 1; i < kept.size(); i++) {
            com.fadcam.ui.faditor.transcript.TranscriptWord prev = kept.get(i - 1), curr = kept.get(i);
            long gap = curr.startMs - prev.endMs;
            boolean sentenceEnd = prev.text.endsWith(".") || prev.text.endsWith("!") || prev.text.endsWith("?");
            if (curr.startMs - chapterStart >= MIN_MS && (gap > 2000 || (sentenceEnd && gap > 600))) {
                starts.add(new long[]{i, gap});
                chapterStart = curr.startMs;
            }
        }
        if (starts.size() > MAX) {
            java.util.List<long[]> byPause = new ArrayList<>(starts.subList(1, starts.size()));
            byPause.sort((a, b) -> Long.compare(b[1], a[1]));
            java.util.List<long[]> keepStarts = new ArrayList<>(byPause.subList(0, MAX - 1));
            keepStarts.add(starts.get(0));
            keepStarts.sort((a, b) -> Long.compare(a[0], b[0]));
            starts = keepStarts;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(starts.size()).append(" chapters for clip ").append(clipId)
                .append(" (source time, from pauses and sentence ends):\n");
        for (int c = 0; c < starts.size(); c++) {
            int wi = (int) starts.get(c)[0];
            long s = kept.get(wi).startMs / 1000;
            StringBuilder first = new StringBuilder();
            for (int k = wi; k < Math.min(kept.size(), wi + 7); k++) first.append(kept.get(k).text).append(' ');
            sb.append(c + 1).append(". ").append(s / 60).append(':')
                    .append(String.format(java.util.Locale.US, "%02d", s % 60))
                    .append(" — ").append(first.toString().trim()).append("…\n");
        }
        if (!args.optBoolean("titles", false)) {
            sb.append("\n(Ask me to add these as chapter titles if you want them on screen.)");
            return sb.toString();
        }
        // P002 lecture mode: each chapter after the first gets a short title card near the top (captions own the
        // bottom), in the spine clip's place on the timeline. A title already there is not added twice.
        Timeline tl = proj.getTimeline();
        int ci = -1;
        for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(clipId)) { ci = i; break; }
        if (ci < 0) return sb.append("\n(Chapter titles go on clips in the main row only.)").toString();
        long clipStart = tl.getClipStartMs(ci);
        int added = 0;
        for (int c = 1; c < starts.size(); c++) {
            int wi = (int) starts.get(c)[0];
            java.util.List<String> words = new ArrayList<>();
            for (int k = wi; k < Math.min(kept.size(), wi + 12); k++) words.add(kept.get(k).text);
            String title = com.fadcam.ui.faditor.ai.joybot.ChapterTitles.titleFrom(words);
            long at = com.fadcam.ui.faditor.ai.joybot.ChapterTitles.toTimeline(clipStart, clip.getLoopBeforeMs(),
                    clip.getInPointMs(), clip.getOutPointMs(), clip.getSpeedMultiplier(), kept.get(wi).startMs);
            if (title.isEmpty() || at < 0) continue;
            boolean there = false;
            for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
                if (title.equals(o.getText()) && Math.abs(o.getStartMs() - at) < 1000) { there = true; break; }
            }
            if (there) continue;
            com.fadcam.ui.faditor.model.TextOverlayItem item =
                    new com.fadcam.ui.faditor.model.TextOverlayItem(title, Studio.INK, 0.5f, 0.12f, 0.055f, 0f);
            item.setTimeRange(at, at + com.fadcam.ui.faditor.ai.joybot.ChapterTitles.SHOW_MS);
            item.setName("Chapter " + (c + 1));
            tl.addTextOverlay(item);
            added++;
        }
        if (added > 0) {
            storage.save(proj);
            AIChatState.signalModified(projectId, "Add " + added + " chapter titles");
        }
        sb.append("\nAdded ").append(added).append(" chapter title").append(added == 1 ? "" : "s").append(" on screen.");
        return sb.toString();
    }

    private String toolGetTranscript(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        boolean known = findClip(proj, clipId) != null || findAudioClip(proj, clipId) != null;
        if (!known) return "Error: clip not found: " + clipId;
        NamedTranscript nt = findActiveTranscript(proj, clipId);
        if (nt == null) return "Error: no transcript for clip " + clipId;

        StringBuilder sb = new StringBuilder();
        sb.append("Transcript for clip ").append(clipId).append(" (").append(nt.engine).append("):\n");
        for (var w : nt.transcript.words) {
            sb.append("[").append(w.startMs).append("-").append(w.endMs).append("] ")
                    .append(w.text);
            if (w.struck) sb.append(" [CUT]");
            if (w.bold) sb.append(" [BOLD]");
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * Correct transcription errors (which also fixes the on-screen captions): find a run of words by
     * text and replace it with corrected text, redistributing the run's time across the new words. Fixes
     * cases like ASR dropping/mangling words ("the" → "In the day you"). `replace` empty = delete the run.
     */
    private String toolCorrectTranscript(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String find = args.optString("find", "").trim();
        String replace = args.optString("replace", "").trim();
        if (find.isEmpty()) return "Error: 'find' (the wrong text to fix) is required";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        String hostId = clipId;
        if (hostId.isEmpty()) {
            // No id given: the first thing in the project that actually HAS a transcript,
            // video or audio. Defaulting to clip 0 picked the auto-blank spine filler on a
            // music-video project and reported there were no captions to correct.
            if (proj.getTimeline().getClipCount() > 0) {
                hostId = proj.getTimeline().getClip(0).getId();
                if (findActiveTranscript(proj, hostId) == null) hostId = "";
            }
            if (hostId.isEmpty()) {
                for (com.fadcam.ui.faditor.model.AudioClip ac
                        : proj.getTimeline().getAudioClips()) {
                    if (ac != null && findActiveTranscript(proj, ac.getId()) != null) {
                        hostId = ac.getId();
                        break;
                    }
                }
            }
        }
        if (findClip(proj, hostId) == null && findAudioClip(proj, hostId) == null)
            return "Error: clip not found: " + clipId;
        NamedTranscript nt = findActiveTranscript(proj, hostId);
        if (nt == null || nt.transcript.words.isEmpty())
            return "Error: clip has no transcript. Run generate_transcript first.";
        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> words = nt.transcript.words;

        String[] findTokens = normalizeTokens(find);
        if (findTokens.length == 0) return "Error: 'find' has no usable words";

        // Locate the first run of consecutive UN-STRUCK words whose text matches findTokens
        // (case- and punctuation-insensitive).
        int from = -1, to = -1;
        for (int i = 0; i < words.size() && from < 0; i++) {
            if (words.get(i).struck) continue;
            int k = 0, j = i, last = i;
            while (j < words.size() && k < findTokens.length) {
                if (words.get(j).struck) { j++; continue; }
                if (!normalizeToken(words.get(j).text).equals(findTokens[k])) break;
                last = j; k++; j++;
            }
            if (k == findTokens.length) { from = i; to = last; }
        }
        if (from < 0) {
            return "Could not find \"" + find + "\" in the transcript (word-level, case/punctuation-"
                    + "insensitive match). Call get_transcript to see the exact words.";
        }

        long spanStart = words.get(from).startMs;
        long spanEnd = words.get(to).endMs;
        String[] newTexts = replace.isEmpty() ? new String[0] : replace.split("\\s+");
        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> replacement =
                new java.util.ArrayList<>();
        if (newTexts.length > 0) {
            long total = Math.max(1, spanEnd - spanStart);
            int totalChars = 0;
            for (String t : newTexts) totalChars += Math.max(1, t.length());
            long cursor = spanStart;
            for (int x = 0; x < newTexts.length; x++) {
                long dur = (x == newTexts.length - 1) ? (spanEnd - cursor)
                        : Math.max(1, total * Math.max(1, newTexts[x].length()) / totalChars);
                long wEnd = Math.min(spanEnd, cursor + dur);
                replacement.add(new com.fadcam.ui.faditor.transcript.TranscriptWord(
                        newTexts[x], cursor, wEnd, false));
                cursor = wEnd;
            }
        }

        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> rebuilt =
                new java.util.ArrayList<>(words.subList(0, from));
        rebuilt.addAll(replacement);
        rebuilt.addAll(words.subList(to + 1, words.size()));
        words.clear();
        words.addAll(rebuilt);

        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Corrected \"" + find + "\" → \"" + replace + "\" in clip " + hostId
                + " (" + newTexts.length + " word(s) over " + spanStart + "-" + spanEnd + "ms). "
                + "Captions + transcript updated.";
    }

    private static String[] normalizeTokens(@NonNull String s) {
        String[] raw = s.trim().split("\\s+");
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String r : raw) {
            String n = normalizeToken(r);
            if (!n.isEmpty()) out.add(n);
        }
        return out.toArray(new String[0]);
    }

    private static String normalizeToken(@NonNull String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /**
     * Retime words: anchor specific words to exact timeline times and interpolate
     * the in-between words. Mirrors the anchor pattern from
     * {@code correct_transcript} but for TIMING rather than text.
     */
    private String toolRetimeWords(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String distribute = args.optString("distribute", "by-length");
        JSONArray anchors = args.optJSONArray("anchors");
        if (anchors == null || anchors.length() < 2)
            return "Error: at least 2 anchors required (first and last word of a span)";
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        NamedTranscript nt = clip.getActiveNamedTranscript();
        if (nt == null || nt.transcript.words.isEmpty())
            return "Error: clip has no transcript. Run generate_transcript first.";
        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> words = nt.transcript.words;
        int n = words.size();

        // Resolve each anchor to a word index + target time.
        // Each anchor: {word:"...", timeMs:N} or {index:N, timeMs:N}
        java.util.List<int[]> anchorIdxAndTime = new java.util.ArrayList<>(); // [wordIndex, targetTimeMs]
        for (int a = 0; a < anchors.length(); a++) {
            JSONObject an = anchors.optJSONObject(a);
            if (an == null) continue;
            long timeMs = an.optLong("timeMs", -1);
            if (timeMs < 0) return "Error: anchor " + a + " missing timeMs";
            int wordIdx = -1;
            if (an.has("index")) {
                wordIdx = an.optInt("index", -1);
            } else if (an.has("word")) {
                String wordText = an.optString("word", "").trim();
                String norm = normalizeToken(wordText);
                for (int i = 0; i < n; i++) {
                    if (!words.get(i).struck && normalizeToken(words.get(i).text).equals(norm)) {
                        wordIdx = i;
                        break;
                    }
                }
                if (wordIdx < 0)
                    return "Error: word \"" + wordText + "\" not found in transcript";
            }
            if (wordIdx < 0 || wordIdx >= n)
                return "Error: invalid anchor index " + wordIdx + " at anchor " + a;
            anchorIdxAndTime.add(new int[]{wordIdx, (int) timeMs});
        }

        // Sort anchors by word index
        java.util.Collections.sort(anchorIdxAndTime, (a, b) -> Integer.compare(a[0], b[0]));
        int m = anchorIdxAndTime.size();

        // For each consecutive pair of anchors, redistribute the words between them
        // (exclusive of the anchors themselves).
        for (int s = 0; s < m - 1; s++) {
            int fromIdx = anchorIdxAndTime.get(s)[0];
            int toIdx = anchorIdxAndTime.get(s + 1)[0];
            long fromTime = anchorIdxAndTime.get(s)[1];
            long toTime = anchorIdxAndTime.get(s + 1)[1];
            if (toIdx <= fromIdx + 1) continue; // no in-between words
            int gapWords = toIdx - fromIdx - 1;
            long totalSpan = toTime - fromTime;
            if (totalSpan <= 0) continue;

            if ("even".equals(distribute)) {
                long gapMs = totalSpan / (gapWords + 1);
                long cursor = fromTime + gapMs;
                for (int w = fromIdx + 1; w < toIdx; w++) {
                    long dur = Math.max(1, words.get(w).endMs - words.get(w).startMs);
                    long end = Math.min(toTime, cursor + dur);
                    words.set(w, new com.fadcam.ui.faditor.transcript.TranscriptWord(
                            words.get(w).text, cursor, end, words.get(w).struck));
                    cursor = end;
                }
            } else {
                // "by-length": proportional to each word's character length
                int totalChars = 0;
                for (int w = fromIdx + 1; w < toIdx; w++) {
                    totalChars += Math.max(1, words.get(w).text.length());
                }
                long consumed = 0;
                for (int w = fromIdx + 1; w < toIdx; w++) {
                    int len = Math.max(1, words.get(w).text.length());
                    long dur = (w == toIdx - 1)
                            ? (totalSpan - consumed)
                            : Math.max(1, totalSpan * len / totalChars);
                    long start = fromTime + consumed;
                    long end = Math.min(toTime, start + dur);
                    words.set(w, new com.fadcam.ui.faditor.transcript.TranscriptWord(
                            words.get(w).text, start, end, words.get(w).struck));
                    consumed += dur;
                }
            }
        }

        // Set the anchor words' own positions
        for (int[] pair : anchorIdxAndTime) {
            int wIdx = pair[0];
            long t = pair[1];
            com.fadcam.ui.faditor.transcript.TranscriptWord w = words.get(wIdx);
            long dur = Math.max(1, w.endMs - w.startMs);
            words.set(wIdx, new com.fadcam.ui.faditor.transcript.TranscriptWord(
                    w.text, t, t + dur, w.struck));
        }

        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Retimed " + m + " anchor(s) and interpolated " + (n - m)
                + " words (distribute=" + distribute + "). Captions + transcript updated.";
    }

    private String toolSynthesizeTranscript(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        boolean runSilence = args.optBoolean("runSilence", true);
        float sensitivity = (float) args.optDouble("sensitivity", 0.5);

        notifyProgress("Synthesizing transcripts", 0);
        TranscriptSynthesizer synth = new TranscriptSynthesizer(context, projectId);
        TranscriptSynthesizer.Result result = synth.synthesize(
                clipId, "vosk", "whisper", runSilence, sensitivity);

        if (!result.success) {
            notifyProgress("Synthesis failed", 100);
            return "Synthesis failed: " + result.error;
        }

        notifyProgress("Synthesis complete", 100);
        return TranscriptSynthesizer.describeResult(result);
    }

    private String toolCutAllFillers(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        com.fadcam.ui.faditor.ai.actions.OthersTalk others = new com.fadcam.ui.faditor.ai.actions.OthersTalk(context);
        for (int go = 1; go <= 3; go++) {
            String did = cutFillers(clipId, others, args);
            if (did != null) return did;
        }
        return "Error: the project kept changing while its sounds were listened to, so nothing was cut. Try again.";
    }

    /** Null when something was listened to meanwhile: the project may be another by now, so once more. */
    @Nullable
    private String cutFillers(@NonNull String clipId, @NonNull com.fadcam.ui.faditor.ai.actions.OthersTalk others, @NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        notifyProgress("Cutting filler words", 0);
        // The transcript the user is looking at (the one captions read), else the first that has
        // marked words. Fillers are the words the synthesizer MARKED plus plain hesitation sounds
        // ("um", "uh") — the same definition Joybot counts with, so his "12 filler words" is
        // exactly the 12 cuts this makes.
        NamedTranscript target = clip.getActiveNamedTranscript();
        if (target == null || target.transcript == null) {
            for (NamedTranscript nt : clip.getTranscripts()) {
                for (var w : nt.transcript.words) {
                    if (w.struck) { target = nt; break; }
                }
                if (target != null) break;
            }
        }
        if (target == null || target.transcript == null) {
            return "No transcript on this clip yet. Run generate_transcript first.";
        }

        List<long[]> spans = new ArrayList<>(clip.getRemovedSpans()), over = new ArrayList<>();
        long in = clip.getInPointMs(), out = clip.getOutPointMs(), was = clip.getEffectiveDurationMs();
        int cutCount = 0;
        // Words marked beforehand are the person's wish; of the ums he finds himself, those somebody talks over stay.
        List<long[]> found = new ArrayList<>();
        for (var w : target.transcript.words) {
            if (w.endMs <= in || w.startMs >= out || w.struck || w.endMs <= w.startMs || !com.fadcam.ui.faditor.ai.joybot.Fillers.isFiller(w.text)
                    || com.fadcam.ui.faditor.ai.joybot.Fillers.isCut(w.startMs, w.endMs, spans)) continue;
            found.add(new long[]{w.startMs, w.endMs});
        }
        String left = "";
        java.util.Set<Long> go = new java.util.HashSet<>();
        if (!found.isEmpty()) {
            com.fadcam.ui.faditor.ai.actions.OthersTalk.Answer a = others.ums(proj, proj.getTimeline().getClips().indexOf(clip), found, args);
            if (others.heardNew()) return null;
            if (a.stop != null) return "Error: " + a.stop;
            for (long[] s : a.go) go.add(s[0]);
            left = a.said();
        }
        for (var w : target.transcript.words) {
            if (w.endMs <= in || w.startMs >= out) continue;   // a clip keeps the words of its whole recording
            boolean filler = w.struck || com.fadcam.ui.faditor.ai.joybot.Fillers.isFiller(w.text);
            if (!filler || w.endMs <= w.startMs) continue;
            if (com.fadcam.ui.faditor.ai.joybot.Fillers.isCut(w.startMs, w.endMs, spans)) continue;
            if (!w.struck && !go.contains(w.startMs)) continue;   // somebody talks over it
            w.struck = true;
            // By hand a word over the clip's edge stays; of an um, what the clip plays of it goes.
            if (w.startMs < in || w.endMs > out) over.add(new long[]{w.startMs, w.endMs});
            cutCount++;
        }
        if (cutCount == 0 && !left.isEmpty()) return "Nothing was cut." + left;
        if (cutCount == 0) {
            return "No filler words left to cut. (Speech engines often drop ums; synthesize_transcript"
                    + " finds hidden ones by comparing two transcriptions.)";
        }
        // The hand's own road for struck words (STU-botstrike): cut to the bare word, a bit of every um was still heard.
        over.addAll(com.fadcam.ui.faditor.transcript.WordCuts.of(target.transcript, in, out, spans));
        clip.setRemovedSpans(mergeSpans(over));

        storage.save(proj);
        String cut = "Cut " + cutCount + (cutCount == 1 ? " filler word" : " filler words")
                + String.format(java.util.Locale.US, " (%.1f s)", (was - clip.getEffectiveDurationMs()) / 1000.0);
        AIChatState.signalModified(projectId, cut);
        notifyProgress("Filler cuts saved", 100);
        return cut + " from clip " + clipId
                + ". The cuts are non-destructive — tap them in the timeline to undo." + left;
    }

    /**
     * AI-driven merge: sends both transcripts to the AI model and asks it to
     * produce the best merged version. Unlike the algorithmic merge, the AI
     * can read the sentence context and pick whichever word is better.
     */
    private String toolMergeTranscripts(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        // Find both transcripts
        NamedTranscript voskNt = null, whisperNt = null;
        for (NamedTranscript nt : clip.getTranscripts()) {
            String label = (nt.engine + " " + nt.label).toLowerCase();
            if (label.contains("vosk") && voskNt == null) voskNt = nt;
            if (label.contains("whisper") && whisperNt == null) whisperNt = nt;
        }

        if (voskNt == null && whisperNt == null) {
            return "Error: Need at least two transcripts to merge. Generate Vosk and Whisper first.";
        }

        // Run algorithmic synthesis as a base
        TranscriptSynthesizer synth = new TranscriptSynthesizer(context, projectId);
        boolean hasBoth = voskNt != null && whisperNt != null;

        if (hasBoth) {
            TranscriptSynthesizer.Result result = synth.synthesize(
                    clipId, "vosk", "whisper", true, 0.5f);
            if (result.success) {
                return TranscriptSynthesizer.describeResult(result)
                        + "\n\nNOTE: The AI can now review both transcripts contextually. "
                        + "Ask the user if they want you to review specific sections and "
                        + "correct words where the synthesis chose poorly.";
            } else {
                return "Synthesis failed: " + result.error;
            }
        } else {
            return "Need both Vosk and Whisper transcripts. Currently have: "
                    + (voskNt != null ? "Vosk" : "")
                    + (whisperNt != null ? "Whisper" : "");
        }
    }

    /**
     * One-button AI enhance: does everything needed to enhance a project.
     * 1. Generates missing transcripts (Vosk first, then Whisper if available)
     * 2. Runs silence detection
     * 3. Synthesizes transcripts
     * 4. Cuts fillers
     * Returns a summary of what was done.
     */
    private String toolAIEnhance(@NonNull JSONObject args) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";

        StringBuilder summary = new StringBuilder();
        summary.append("AI Enhancement Report:\n");
        Timeline tl = proj.getTimeline();
        int totalActions = 0;

        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip clip = tl.getClip(i);
            if (clip.isImageClip()) continue;

            boolean hasVosk = false, hasWhisper = false;
            for (NamedTranscript nt : clip.getTranscripts()) {
                if (nt.engine.equalsIgnoreCase("vosk")) hasVosk = true;
                if (nt.engine.equalsIgnoreCase("whisper")) hasWhisper = true;
            }
            if (!hasVosk) totalActions++;
            if (!hasWhisper) totalActions++;
            totalActions++; // silence detection
            if (hasVosk && hasWhisper) totalActions += 2; // synthesis + filler cuts
        }

        if (totalActions == 0) {
            return "No video clips found to enhance.";
        }

        int completedActions = 0;
        int compared = 0;
        String snag = null;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip clip = tl.getClip(i);
            if (clip.isImageClip()) continue;

            summary.append("\nClip ").append(i).append(" (").append(clip.getId()).append("):\n");

            boolean hasVosk = false, hasWhisper = false;
            for (NamedTranscript nt : clip.getTranscripts()) {
                if (nt.engine.equalsIgnoreCase("vosk")) hasVosk = true;
                if (nt.engine.equalsIgnoreCase("whisper")) hasWhisper = true;
            }

            if (!hasVosk) {
                summary.append("  ⏳ Generating Vosk transcript...\n");
                JSONObject tArgs = new JSONObject();
                try {
                    tArgs.put("clipId", clip.getId());
                    tArgs.put("engine", "vosk");
                    tArgs.put("thisEngineOnly", true);
                } catch (Exception ignored) { }
                notifyProgress("AI Enhance: Generating Vosk transcript", completedActions * 100 / totalActions);
                String result = toolGenerateTranscript(tArgs);
                summary.append("  ").append(result).append("\n");
                completedActions++;
                notifyProgress("AI Enhance", completedActions * 100 / totalActions);
                hasVosk = result.contains("successfully");
                if (!hasVosk) snag = result;
            }

            if (!hasWhisper) {
                summary.append("  ⏳ Generating Whisper transcript...\n");
                JSONObject tArgs = new JSONObject();
                try {
                    tArgs.put("clipId", clip.getId());
                    tArgs.put("engine", "whisper");
                    tArgs.put("thisEngineOnly", true);
                } catch (Exception ignored) { }
                notifyProgress("AI Enhance: Generating Whisper transcript", completedActions * 100 / totalActions);
                String result = toolGenerateTranscript(tArgs);
                summary.append("  ").append(result).append("\n");
                completedActions++;
                notifyProgress("AI Enhance", completedActions * 100 / totalActions);
                hasWhisper = result.contains("successfully");
                if (!hasWhisper) snag = result;
            }

            summary.append("  ⏳ Detecting silence...\n");
            JSONObject sArgs = new JSONObject();
            try {
                sArgs.put("clipId", clip.getId());
                sArgs.put("sensitivity", 0.5);
            } catch (Exception ignored) { }
            notifyProgress("AI Enhance: Detecting silence", completedActions * 100 / totalActions);
            String sResult = toolDetectSilence(sArgs);
            summary.append("  ").append(sResult.split("\n")[0]).append("\n");
            completedActions++;
            notifyProgress("AI Enhance", completedActions * 100 / totalActions);

            if (hasVosk && hasWhisper) {
                summary.append("  ⏳ Synthesizing transcripts...\n");
                JSONObject synArgs = new JSONObject();
                try {
                    synArgs.put("clipId", clip.getId());
                    synArgs.put("runSilence", true);
                    synArgs.put("sensitivity", 0.5);
                } catch (Exception ignored) { }
                notifyProgress("AI Enhance: Synthesizing transcripts", completedActions * 100 / totalActions);
                String synResult = toolSynthesizeTranscript(synArgs);
                if (synResult.startsWith("Synthesis failed")) snag = synResult; else compared++;
                summary.append("  ").append(synResult).append("\n");
                completedActions++;
                notifyProgress("AI Enhance", completedActions * 100 / totalActions);

                summary.append("  ⏳ Cutting filler words...\n");
                JSONObject cutArgs = new JSONObject();
                try {
                    cutArgs.put("clipId", clip.getId());
                } catch (Exception ignored) { }
                notifyProgress("AI Enhance: Cutting filler words", completedActions * 100 / totalActions);
                String cutResult = toolCutAllFillers(cutArgs);
                summary.append("  ").append(cutResult).append("\n");
                completedActions++;
                notifyProgress("AI Enhance", completedActions * 100 / totalActions);
            }
        }

        if (compared == 0 && snag != null) {
            return "Error: I couldn't listen to it a second time, and hidden ums only show up by comparing two listens. ("
                    + snag.replaceFirst("^(Error transcribing|Error|Synthesis failed): *", "") + ")";
        }
        summary.append("\n✅ Enhancement complete! ").append(totalActions)
                .append(" actions performed. Close this chat to see the results in the editor.");
        notifyProgress("AI Enhance complete", 100);
        return summary.toString();
    }


    private String toolSetClipZoom(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        float zoom = (float) args.optDouble("zoom", 2.0f);
        float cx = (float) args.optDouble("centerX", 0.5f);
        float cy = (float) args.optDouble("centerY", 0.5f);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;
        clip.setZoomLevel(zoom);
        clip.setZoomCenter(cx, cy);
        storage.save(proj);
        AIChatState.signalModified(projectId);
        return "Punch-in zoom set to " + zoom + "x centered at (" + cx + ", " + cy
                + ") on clip " + clipId;
    }

    /**
     * Automatically detect important words in the transcript and apply punch-in
     * zoom to those moments. Uses sentence boundaries, long pauses, and
     * keyword detection to find emphasis points.
     */
    private String toolAutoZoom(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        float zoomLevel = (float) args.optDouble("zoom", 2.0f);
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Clip clip = findClip(proj, clipId);
        if (clip == null) return "Error: clip not found: " + clipId;

        java.util.List<NamedTranscript> versions = clip.getTranscripts();
        if (versions.isEmpty()) {
            return "Error: no transcript for clip " + clipId
                    + ". Generate a transcript first.";
        }
        NamedTranscript nt = clip.getActiveNamedTranscript();
        if (nt == null) nt = versions.get(0);
        if (nt.transcript.words.isEmpty()) {
            return "Error: transcript is empty for clip " + clipId;
        }

        notifyProgress("Auto-zoom: analyzing transcript", 10);

        // Find important word positions:
        // 1. First word of each sentence (after . ! ?)
        // 2. First word after a long pause (>1.5s gap)
        // 3. Words that are longer than average (emphasis)
        java.util.List<long[]> zoomPoints = new java.util.ArrayList<>();
        long avgWordLen = 0;
        for (var w : nt.transcript.words) {
            avgWordLen += (w.endMs - w.startMs);
        }
        avgWordLen /= Math.max(1, nt.transcript.words.size());

        boolean newSentence = true;
        for (int i = 0; i < nt.transcript.words.size(); i++) {
            var w = nt.transcript.words.get(i);
            boolean important = false;

            if (newSentence) {
                important = true;
                newSentence = false;
            }

            if (i > 0) {
                var prev = nt.transcript.words.get(i - 1);
                long gap = w.startMs - prev.endMs;
                if (gap > 1500) important = true;
                if (prev.text.endsWith(".") || prev.text.endsWith("!")
                        || prev.text.endsWith("?")) {
                    important = true;
                    newSentence = true;
                }
            }

            // Long words (possible emphasis)
            long wordLen = w.endMs - w.startMs;
            if (wordLen > avgWordLen * 1.8) important = true;

            if (important) {
                zoomPoints.add(new long[]{w.startMs, w.endMs});
            }
        }

        // Limit to reasonable number of zoom points
        if (zoomPoints.size() > 20) {
            // Keep every Nth point to avoid too many zoom changes
            int step = (zoomPoints.size() + 19) / 20;
            java.util.List<long[]> filtered = new java.util.ArrayList<>();
            for (int i = 0; i < zoomPoints.size(); i += step) {
                filtered.add(zoomPoints.get(i));
            }
            zoomPoints = filtered;
        }

        notifyProgress("Auto-zoom: applying " + zoomPoints.size() + " zoom points", 50);

        // Apply zoom to the clip — set a base zoom level and center
        // (For now, we set the clip's zoom level. Future: per-word zoom keyframes
        //  via a zoom keyframe track, similar to opacity keyframes.)
        clip.setZoomLevel(zoomLevel);
        clip.setZoomCenter(0.5f, 0.5f);

        // Store zoom points as metadata in the clip's removedSpans? No.
        // For now, store as a comment in the transcript (struck = false).
        // Future: add a zoomKeyframes list to Clip.

        storage.save(proj);
        AIChatState.signalModified(projectId);
        notifyProgress("Auto-zoom complete", 100);

        return "Auto-zoom applied to clip " + clipId + ": " + zoomPoints.size()
                + " important moments detected, zoom set to " + zoomLevel
                + "x. (Per-word zoom keyframes coming soon — currently sets clip-wide zoom.)";
    }

    // ── Move / reorder / resize tools ─────────────────────────────────

    private String toolMoveClipTo(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String namePattern = args.optString("namePattern", "");
        String position = args.optString("position", "end");
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();

        Clip clip = null;
        if (!clipId.isEmpty()) {
            clip = findClip(proj, clipId);
        } else if (!namePattern.isEmpty()) {
            List<Clip> fits = clipsCalled(proj, namePattern);
            if (fits.size() > 1) return whichClip(proj, namePattern, fits);
            if (!fits.isEmpty()) clip = fits.get(0);
        }
        if (clip == null) {
            if (!clipId.isEmpty()) return "Error: clip not found: " + clipId;
            if (!namePattern.isEmpty()) return "Error: no clip matching: " + namePattern;
            return "Error: provide clipId or namePattern";
        }

        int fromIndex = -1;
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (tl.getClip(i).getId().equals(clip.getId())) { fromIndex = i; break; }
        }
        if (fromIndex < 0) return "Error: clip not in timeline";

        int toIndex;
        switch (position) {
            case "start":
            case "first":
            case "1":
                toIndex = 0;
                break;
            case "end":
            case "last":
                toIndex = tl.getClipCount() - 1;
                break;
            default:
                try {
                    int pos = Integer.parseInt(position) - 1; // 1-based to 0-based
                    toIndex = Math.max(0, Math.min(pos, tl.getClipCount() - 1));
                } catch (NumberFormatException e) {
                    return "Error: invalid position '" + position + "'. Use 'start', 'end', or a number.";
                }
                break;
        }

        // Build and apply edit script
        try {
            JSONObject opObj = new JSONObject();
            opObj.put("type", "REORDER_CLIPS");
            java.util.List<String> ids = new java.util.ArrayList<>();
            for (int i = 0; i < tl.getClipCount(); i++) ids.add(tl.getClip(i).getId());
            opObj.put("newOrder", new JSONArray(ClipOrderOps.moved(ids, fromIndex, toIndex)));

            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Move clip to " + position);
            scriptObj.put("operations", new JSONArray().put(opObj));

            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Error: " + result.error;

            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Moved clip " + friendlyClipName(clip) + " to position " + (toIndex + 1) + ".";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    private String toolReorderClipsByName(@NonNull JSONObject args) {
        JSONArray nameOrder = args.optJSONArray("nameOrder");
        if (nameOrder == null || nameOrder.length() == 0) {
            return "Error: 'nameOrder' array is required";
        }
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();

        // Collect all clip names for reference
        int n = tl.getClipCount();
        Clip[] ordered = new Clip[n];
        boolean[] placed = new boolean[n];
        int placedCount = 0;

        for (int i = 0; i < nameOrder.length() && placedCount < n; i++) {
            String pattern = nameOrder.optString(i, "").trim();
            if (pattern.isEmpty()) continue;
            List<Clip> fits = clipsCalled(proj, pattern);
            if (fits.isEmpty()) return "Error: no clip matching: " + pattern;
            // The same name given as often as it fits means each of them, in the order they stand.
            int said = 0;
            for (int k = 0; k < nameOrder.length(); k++) if (pattern.equalsIgnoreCase(nameOrder.optString(k, "").trim())) said++;
            if (fits.size() > said) return whichClip(proj, pattern, fits);
            for (int j = 0; j < n; j++) {
                if (placed[j] || !fits.contains(tl.getClip(j))) continue;
                ordered[placedCount++] = tl.getClip(j);
                placed[j] = true;
                break;
            }
        }

        // Place remaining (unmatched) clips in original order
        for (int j = 0; j < n; j++) {
            if (!placed[j]) ordered[placedCount++] = tl.getClip(j);
        }

        // Check if any clips are on different layers (future-proof)
        // Currently all clips are layer 1, but add a warning for future
        boolean hasMultiLayer = false; // Future: check layer field

        try {
            JSONArray newOrder = new JSONArray();
            for (Clip c : ordered) newOrder.put(c.getId());

            JSONObject opObj = new JSONObject();
            opObj.put("type", "REORDER_CLIPS");
            opObj.put("newOrder", newOrder);

            JSONObject scriptObj = new JSONObject();
            scriptObj.put("version", 1);
            scriptObj.put("description", "Reorder clips by name");
            scriptObj.put("operations", new JSONArray().put(opObj));

            EditScript script = EditScript.fromJson(scriptObj.toString());
            EditScriptApplier applier = new EditScriptApplier();
            EditScriptApplier.Result result = applier.apply(proj, script);
            if (!result.success) return "Error: " + result.error;

            storage.save(proj);
            AIChatState.signalModified(projectId);
            String msg = "Reordered " + n + " clips by name.";
            if (hasMultiLayer) {
                msg += " Note: Some clips are on different layers. "
                        + "I kept them on their current layers. "
                        + "Say 'put them all on the main layer' if you want them merged.";
            }
            return msg;
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    private String toolResizeOverlay(@NonNull JSONObject args) {
        String overlayId = args.optString("overlayId", "");
        if (overlayId.isEmpty()) return "Error: overlayId is required";

        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();

        // Find the overlay
        com.fadcam.ui.faditor.model.TextOverlayItem overlay = null;
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
            if (o.getId().equals(overlayId)) { overlay = o; break; }
        }
        if (overlay == null) return "Error: overlay not found: " + overlayId;

        try {
            if (args.has("percentChange")) {
                double pct = args.getDouble("percentChange");
                float oldSize = overlay.getSizeFraction();
                float newSize = (float) Math.max(0.02, Math.min(0.6, oldSize * (1.0 + pct / 100.0)));
                overlay.setSizeFraction(newSize);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Resized overlay from " + Math.round(oldSize * 100) + "% to "
                        + Math.round(newSize * 100) + "% of screen height.";
            } else if (args.has("sizeFraction")) {
                double size = args.getDouble("sizeFraction");
                float clamped = (float) Math.max(0.02, Math.min(0.6, size));
                overlay.setSizeFraction(clamped);
                storage.save(proj);
                AIChatState.signalModified(projectId);
                return "Set overlay size to " + Math.round(clamped * 100) + "% of screen height.";
            } else {
                return "Error: provide 'percentChange' or 'sizeFraction'";
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    /** Derive a friendly display name from a clip (renamed label, URI filename, or fallback). */
    @NonNull
    private String friendlyClipName(@NonNull Clip clip) {
        // The person's own name ("Cat 1") wins over everything derived from files.
        String given = clip.getName();
        if (given != null && !given.isEmpty()) return given;
        // Use the renamed display name if one has been set (via asset rename dialog)
        String dn = clip.getDisplayName();
        if (dn != null && !dn.isEmpty()) {
            int dot = dn.lastIndexOf('.');
            return dot > 0 ? dn.substring(0, dot) : dn;
        }
        String uriStr = clip.getSourceUri().toString();
        int slash = uriStr.lastIndexOf('/');
        if (slash >= 0) {
            String name = uriStr.substring(slash + 1);
            int q = name.indexOf('?');
            if (q > 0) name = name.substring(0, q);
            if (name.startsWith("faditor_")) name = name.substring(8);
            if (name.startsWith("tmp_")) name = name.substring(4);
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
            try { name = java.net.URLDecoder.decode(name, "UTF-8"); } catch (Exception ignored) {}
            if (!name.isEmpty()) return name;
        }
        return "Video";
    }

    /** The clips a name fits: those called exactly that, else those whose name has it in it, else the longest name in it. */
    @NonNull
    private List<Clip> clipsCalled(@NonNull FaditorProject proj, @NonNull String pattern) {
        Timeline tl = proj.getTimeline();
        String want = pattern.trim().toLowerCase(java.util.Locale.ROOT);
        List<Clip> same = new ArrayList<>(), has = new ArrayList<>(), in = new ArrayList<>();
        int longest = 1;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            String name = friendlyClipName(c).toLowerCase(java.util.Locale.ROOT);
            if (name.equals(want)) same.add(c);
            else if (name.contains(want)) has.add(c);
            else if (want.contains(name) && name.length() >= longest) {
                if (name.length() > longest) in.clear();
                longest = name.length();
                in.add(c);
            }
        }
        return !same.isEmpty() ? same : !has.isEmpty() ? has : in;
    }

    /** A name that fits several clips: a question to pass on, never a guess ({@link #resolveNamedItem}). */
    @NonNull
    private String whichClip(@NonNull FaditorProject proj, @NonNull String pattern, @NonNull List<Clip> fits) {
        StringBuilder q = new StringBuilder("Which one? ").append(fits.size()).append(" clips fit \"").append(pattern).append("\":");
        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (fits.contains(c)) q.append("\n  - \"").append(friendlyClipName(c)).append("\" at ").append(clock(tl.getClipStartMs(i)))
                    .append(" (id=").append(c.getId()).append(")");
        }
        return q.append("\nAsk the person which, then call again with that id. Nothing was changed.").toString();
    }

    // ── Helpers ─────────────────────────────────────────────────────

    @Nullable
    private Clip findClip(@NonNull FaditorProject proj, @NonNull String clipId) {
        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            if (tl.getClip(i).getId().equals(clipId)) return tl.getClip(i);
        }
        return null;
    }

    /**
     * The AUDIO clip with this id, or null. Audio clips carry transcripts exactly as video
     * clips do, and every transcript tool used to look only at the video spine — so a music or
     * voice track's transcript was invisible to the assistant. JoyRaptor hit this comparing a Vosk
     * transcription against a lyric sheet: the assistant reported "clip not found" and listed
     * only the video clip and the black spine filler as the project's contents.
     */
    @Nullable
    private com.fadcam.ui.faditor.model.AudioClip findAudioClip(
            @NonNull FaditorProject proj, @NonNull String clipId) {
        for (com.fadcam.ui.faditor.model.AudioClip ac : proj.getTimeline().getAudioClips()) {
            if (ac != null && clipId.equals(ac.getId())) return ac;
        }
        return null;
    }

    /**
     * The active transcript on the video OR audio clip with this id, or null if neither has
     * one. One resolver for both kinds, so a tool cannot support one and quietly miss the other.
     */
    @Nullable
    private NamedTranscript findActiveTranscript(
            @NonNull FaditorProject proj, @NonNull String clipId) {
        Clip c = findClip(proj, clipId);
        if (c != null) {
            NamedTranscript nt = c.getActiveNamedTranscript();
            if (nt == null && !c.getTranscripts().isEmpty()) nt = c.getTranscripts().get(0);
            return nt;
        }
        com.fadcam.ui.faditor.model.AudioClip ac = findAudioClip(proj, clipId);
        if (ac != null) {
            NamedTranscript nt = ac.getActiveNamedTranscript();
            if (nt == null && !ac.getTranscripts().isEmpty()) nt = ac.getTranscripts().get(0);
            return nt;
        }
        return null;
    }

    @NonNull
    private String buildProjectSummary(@NonNull FaditorProject proj) {
        StringBuilder sb = new StringBuilder();
        sb.append("Project: ").append(proj.getName()).append("\n");
        Timeline tl = proj.getTimeline();
        sb.append("Clips: ").append(tl.getClipCount()).append("\n");
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            String friendlyName = friendlyClipName(c);
            sb.append("Clip ").append(i).append(": id=").append(c.getId())
                    .append(" name=\"").append(friendlyName).append("\"")
                    .append(" dur=").append(c.getTrimmedDurationMs()).append("ms")
                    .append(" speed=").append(c.getSpeedMultiplier())
                    .append(" muted=").append(c.isAudioMuted())
                    .append(" captions=").append(c.isCaptionsEnabled());
            if (!c.getRemovedSpans().isEmpty()) {
                sb.append(" cuts=").append(c.getRemovedSpans().size());
            }
            sb.append("\n");

            // Include transcript if available
            java.util.List<NamedTranscript> versions = c.getTranscripts();
            if (!versions.isEmpty()) {
                NamedTranscript active = c.getActiveNamedTranscript();
                if (active == null) active = versions.get(0);
                sb.append("  Transcript (").append(active.engine).append("):\n");
                for (int w = 0; w < active.transcript.words.size(); w++) {
                    var word = active.transcript.words.get(w);
                    sb.append("    [").append(word.startMs).append("-")
                            .append(word.endMs).append("] ")
                            .append(word.text);
                    if (word.struck) sb.append(" [CUT]");
                    sb.append("\n");
                }
            }
        }
        if (tl.hasAudioClips()) {
            // IDS AND TRANSCRIPTS, not just a count. A bare count told the assistant audio
            // existed but gave it nothing it could address, so asked about a music track it
            // listed the video clips instead and declared the id did not exist.
            sb.append("Audio clips: ").append(tl.getAudioClipCount()).append("\n");
            java.util.List<com.fadcam.ui.faditor.model.AudioClip> acs = tl.getAudioClips();
            for (int i = 0; i < acs.size(); i++) {
                com.fadcam.ui.faditor.model.AudioClip ac = acs.get(i);
                if (ac == null) continue;
                sb.append("Audio ").append(i).append(": id=").append(ac.getId())
                        .append(" name=\"")
                        .append(ac.getLabel() == null ? "Audio" : ac.getLabel()).append("\"")
                        .append(" startMs=").append(ac.getOffsetMs())
                        .append(" dur=").append(ac.getTrimmedDurationMs()).append("ms")
                        .append(" muted=").append(ac.isMuted())
                        .append("\n");
                java.util.List<NamedTranscript> avs = ac.getTranscripts();
                if (!avs.isEmpty()) {
                    NamedTranscript active = ac.getActiveNamedTranscript();
                    if (active == null) active = avs.get(0);
                    sb.append("  Transcript (").append(active.engine).append("):\n");
                    for (int w = 0; w < active.transcript.words.size(); w++) {
                        var word = active.transcript.words.get(w);
                        sb.append("    [").append(word.startMs).append("-")
                                .append(word.endMs).append("] ").append(word.text);
                        if (word.struck) sb.append(" [CUT]");
                        sb.append("\n");
                    }
                }
            }
        }
        if (tl.hasTextOverlays()) {
            sb.append("Overlays: ").append(tl.getTextOverlays().size()).append("\n");
        }
        // Names the person gave to clips and layers ("Cat 1"), so "move Cat 2" can be answered.
        // The same name can sit on two items, so each line carries its id and start time.
        StringBuilder named = new StringBuilder();
        for (Item x : allItems(proj)) {
            String g = givenName(x);
            if (g == null || x.kind.equals("audio clip")) continue; // clips + audio are listed above
            named.append("  - id=").append(x.id).append(" ").append(x.kind)
                    .append(" name=\"").append(g).append("\" at ").append(clock(x.timelineStart)).append("\n");
        }
        if (named.length() > 0) {
            sb.append("Named layers (the person's own names; two may share one, then ask which):\n").append(named);
        }
        // Sprite sheets, image sequences and avatar rigs — PLAN_SPRITE_ANIMATION's fast-follow B
        // and SPEC_IMAGE_SEQUENCE §7a both say these belong here, and neither was emitting them.
        // Without this the model cannot answer "what animation objects does this project have"
        // without being told an id it has no way to learn.
        if (!proj.getSpriteSheets().isEmpty()) {
            sb.append("Sprite sheets / image sequences:\n");
            for (com.fadcam.ui.faditor.sprite.SpriteSheet sh : proj.getSpriteSheets()) {
                sb.append("  - id=").append(sh.getId())
                        .append(" name=\"").append(sh.getName()).append("\"");
                if (sh.isSequence()) {
                    sb.append(" SEQUENCE frames=").append(sh.cellCount())
                            .append(" fps=").append(sh.getFps())
                            .append(" resize=").append(sh.getResizeMode().name());
                } else {
                    sb.append(" grid=").append(sh.getCols()).append("x").append(sh.getRows())
                            .append(" fps=").append(sh.getFps());
                }
                if (!sh.getPresets().isEmpty()) {
                    sb.append(" presets=").append(sh.getPresets().size());
                }
                sb.append("\n");
            }
        }
        java.util.List<com.fadcam.ui.faditor.sprite.SpriteOverlayItem> placed =
                tl.getSpriteOverlays();
        if (!placed.isEmpty()) {
            sb.append("Placed animation objects (use these ids with describe_sequence / "
                    + "edit_sequence):\n");
            for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem so : placed) {
                com.fadcam.ui.faditor.sprite.SpriteSheet sh = proj.spriteSheetById(so.getSheetId());
                sb.append("  - objectId=").append(so.getId())
                        .append(" sheet=\"").append(sh == null ? "?" : sh.getName()).append("\"")
                        .append(sh != null && sh.isSequence() ? " (image sequence)" : " (sprite)")
                        .append(" ").append(so.getStartMs()).append("ms→")
                        .append(so.getEndMs() == Long.MAX_VALUE ? "open" : so.getEndMs() + "ms");
                if (so.getAvatarRigId() != null) sb.append(" avatarRig=").append(so.getAvatarRigId());
                sb.append("\n");
            }
        }
        if (!proj.getAvatarRigs().isEmpty()) {
            sb.append("Avatar rigs:\n");
            for (com.fadcam.ui.faditor.avatar.AvatarRig rig : proj.getAvatarRigs()) {
                sb.append("  - id=").append(rig.getId())
                        .append(" name=\"").append(rig.getName()).append("\"")
                        .append(" parts=").append(rig.getParts().size()).append("\n");
            }
        }
        sb.append("Canvas: ").append(proj.getCanvasPreset()).append("\n");
        return sb.toString();
    }

    private String toolRenameClip(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        String newName = args.optString("newName", "");
        if (clipId.isEmpty() || newName.isEmpty()) {
            return "Error: 'clipId' and 'newName' are required";
        }
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        // Writes Clip.name, NOT displayName (the original file name kept for relinking). The clip
        // may be given by id or by the name it already has; two with one name get a question.
        Object found = resolveNamedItem(proj, clipId, true);
        if (found instanceof String) return (String) found;
        Item it = (Item) found;
        applyGivenName(it, newName.trim());
        storage.save(proj);
        AIChatState.signalModified(projectId, "Rename to " + newName.trim());
        return "Renamed clip " + it.id + " to \"" + newName.trim() + "\"";
    }

    private String toolRenameAsset(@NonNull JSONObject args) {
        String pattern = args.optString("namePattern", "");
        String newName = args.optString("newName", "");
        int startIndex = args.optInt("startIndex", 1);
        if (pattern.isEmpty() || newName.isEmpty()) {
            return "Error: 'namePattern' and 'newName' are required";
        }
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();
        int counter = startIndex;
        int renamed = 0;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            String name = friendlyClipName(c).toLowerCase();
            if (name.contains(pattern.toLowerCase())) {
                c.setDisplayName(newName + " " + counter);
                counter++;
                renamed++;
            }
        }
        if (renamed > 0) {
            storage.save(proj);
            AIChatState.signalModified(projectId);
            return "Renamed " + renamed + " clips to \"" + newName + " N\"";
        }
        return "No clips matched pattern '" + pattern + "'";
    }

    private String toolDescribeClip(@NonNull JSONObject args) {
        String clipId = args.optString("clipId", "");
        if (clipId.isEmpty()) {
            return "Error: 'clipId' is required";
        }
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return "Error: project not found";
        Timeline tl = proj.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (c.getId().equals(clipId)) {
                StringBuilder sb = new StringBuilder();
                sb.append("Clip: ").append(friendlyClipName(c)).append("\n");
                sb.append("  ID: ").append(c.getId()).append("\n");
                sb.append("  Duration: ").append(c.getTrimmedDurationMs()).append("ms");
                if (c.hasLoopExtension()) {
                    sb.append(" (loop visual: ").append(c.getVisualDurationMs()).append("ms)");
                }
                sb.append("\n");
                sb.append("  Speed: ").append(c.getSpeedMultiplier()).append("x\n");
                sb.append("  Muted: ").append(c.isAudioMuted()).append("\n");
                sb.append("  Captions: ").append(c.isCaptionsEnabled()).append("\n");
                sb.append("  Source URI: ").append(c.getSourceUri()).append("\n");
                if (!c.getRemovedSpans().isEmpty()) {
                    sb.append("  Silent cuts: ").append(c.getRemovedSpans().size()).append("\n");
                }
                java.util.List<NamedTranscript> transcripts = c.getTranscripts();
                if (!transcripts.isEmpty()) {
                    NamedTranscript active = c.getActiveNamedTranscript();
                    if (active == null) active = transcripts.get(0);
                    sb.append("  Transcript: ").append(active.transcript.words.size())
                            .append(" words (").append(active.engine).append(")\n");
                } else {
                    sb.append("  Transcript: none\n");
                }
                return sb.toString();
            }
        }
        return "Error: clip '" + clipId + "' not found";
    }
}

