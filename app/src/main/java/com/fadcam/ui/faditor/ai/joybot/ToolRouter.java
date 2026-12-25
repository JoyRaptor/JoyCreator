package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which of Joybot's tools a request is sent with. Pure Java (tested in IdeaEngineTest).
 *
 * <p>Measured on the Note 9 (2026-10-16): every round sent all ~100 tool definitions — 75k of a
 * 90k-character request, ~22k tokens, for "how long is my video". Slow on free models, costly on
 * paid ones. Now a request carries the {@link #CORE} family (reading, looking, planning, rooms)
 * plus the families its words point to; {@code more_tools} lets the model load any other family
 * mid-request. A tool not sent can still run if called — the router only decides what is
 * advertised, never what is allowed.</p>
 */
public final class ToolRouter {
    private ToolRouter() { }

    public static final String CORE = "core";
    /** The meta-tool that loads another family for the rest of the request. */
    public static final String MORE_TOOLS = "more_tools";

    /** Family → what it covers (shown to the model in more_tools). Order = how they're listed. */
    public static final Map<String, String> FAMILIES;
    private static final Map<String, Pattern> WORDS = new LinkedHashMap<>();

    static {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("clips", "the video clips: split, delete, trim, speed, mute, move, crop, rotate, flip, loop, zoom, join a split again");
        f.put("transcript", "what's said: transcribe, words, ums and fillers, silences, chapters, fix or strike words, who speaks, versions; a stretch quiet, bleeped or cleaned");
        f.put("text", "text layers: add, words, how lines break, running timers, font, colour, outline, shadow, glow, text animation");
        f.put("captions", "captions / subtitles: on, off, style, look, tracks, saved styles");
        f.put("audio", "sound: volume, fades, cross-fades, pan, channels, groups, music under the voice (ducking), clean-up, beats, lining up recordings, visualizers");
        f.put("transitions", "transitions between clips");
        f.put("slides", "AI title slides: make, read, rewrite");
        f.put("media", "pictures and video to add: B-roll, the Library's media, relinking missing files");
        f.put("motion", "movement over time: keyframes for position, size, rotation, opacity; a picture that pans, zooms (Ken Burns), slides, fits or fills");
        f.put("looks", "how things look: colour grade, LUTs, blend modes, green screen, position and size of layers");
        f.put("effects", "effect cards on pictures and sounds: blur, glow, vignette, VHS, shake, echo, reverb, equaliser, tones and noise; add, skip, order, strength, keys");
        f.put("organise", "layers and the rows they are on: order, duplicate, hide, lock, mute or hear only one row, delete a row, link, markers");
        f.put("sprites", "sprite sheets: grid, order, cell names and tags, baking, a character from one, pivot, background key, mouth shapes, animations, sequences, placing a sprite on the video");
        f.put("avatar", "Avatar Studio, the character room: a part's settings, name and kind, stances, colour sets, looks, scenes, takes, sending to Studio; avatar puppet rigs");
        f.put("story", "the story: structure, best parts, B-roll and chapter proposals");
        f.put("project", "the whole project: its name, export, canvas shape, gap mode, true layer order, health check");
        f.put("library", "the Library's things: rename, move to a folder, Trash, pin to the Story Board, save to the gallery, tags, order, earlier copies");
        f.put("vislab", "MusicScape, the music visualiser room: its looks, their layers, saved parts and knobs, music links, brand colours, what plays, sending a look to Studio");
        f.put("textlab", "TitleScreen, the film-poster words room: its looks, their sliders and pieces, words, font, background, light, saving, renaming or deleting a look, a picture or video of it, sending it to Studio");
        f.put("capture", "Capture: record with the camera or the screen, take a photo, camera, lens, zoom, light, film quality and stamp, the voice recorder, the teleprompter");
        f.put("joybot", "your own tricks: sleep, hop, backflip, beg, roll over, shake");
        f.put("joybrush", "JoyBrush, the drawing room: the open drawing's layers (add, rename, hide, reorder, blend, merge, masks), animation frames and boards, brush and colour, colour sets, tuning brushes and making new ones (each tried with a trial stroke), drawing simple shapes, filling and gradients, picking paint up and adjusting it, words in the drawing, exporting it to a file, a new drawing, symmetry and guides, paper, undo / redo, selecting and changing lines, tracing paint into lines, Send to Studio");
        f.put("pictures", "pictures themselves: cut a picture out of its plain background (a see-through PNG)");
        FAMILIES = Collections.unmodifiableMap(f);

        w("clips", "clips?|cut|split|trim|speed|faster|slower|slow( it)?|mute|unmute|crop|rotate|flip|mirror|loop|"
                + "zoom|delete|remove the|freeze|pitch|reorder|shorten|lengthen|first|second|last|join|heal|rejoin");
        w("transcript", "transcri\\w*|words?|said|says|saying|ums?|uhs?|filler\\w*|silen\\w*|pauses?|chapters?|"
                + "enhance|spoken|talk\\w*|speak\\w*|strike|struck|bleep\\w*|beep|swear\\w*|srt|vtt|stretch|who");
        w("text", "text|title|font|typeface|bold|italic|outline|shadow|glow|letters?|headline|label|wording|wrap\\w*|lines?|timers?|count ?(down|up)|countdown|clock");
        w("captions", "captions?|subtitles?|cc|srt|vtt");
        w("audio", "audio|sound|music|song|volume|loud\\w*|quiet\\w*|duck\\w*|fades?|fading|voice|noise|"
                + "visuali[sz]er|bass|mix|echo\\w*|nois\\w*|hiss|hum|clean\\w*|mic(rophone)?|pan\\w*|channels?|mono|stereo|(one|left|right) ear|beats?|"
                + "tempo|bpm|claps?|line .*up|align\\w*|sync\\w*|cross-?fad\\w*|group\\w*");
        w("effects", "effects?|fx|blur\\w*|glow\\w*|vignettes?|vhs|crt|shak\\w*|pixel\\w*|glitch\\w*|glitter|halftone|kaleidoscope|mirror|ripple|swirl|"
                + "scan ?lines|posteri[sz]e|duotone|invert\\w*|echo\\w*|reverb\\w*|equali[sz]er|eq|treble|bass|tone|beep|bleep|buzz\\w*|hiss|"
                + "(white|pink) noise|strength|clean-?up");
        w("transitions", "transitions?|dissolve|wipe|crossfade|between( the)? clips");
        w("slides", "slides?|title card|intro|outro|credits|end card|opening");
        w("media", "b-?roll|colou?r clip|(black|white|green|blue|red|plain|solid) (clip|screen|background)|pictures?|photos?|images?|stock|media|footage|relink|missing|library|recordings?");
        w("motion", "motion|animat\\w*|keyframes?|spin|bounce|fly|slide (it )?in|ken burns|pan|fits?|fill\\w*|zoom (it )?in|zoom out|"
                + "move\\w* .*(over|across|from|to)|grow|shrink");
        w("looks", "looks?|colou?r grade|grade|lut|filter|blend|chroma|green ?screen|key out|mask|warm\\w*|cool\\w*|"
                + "bright\\w*|contrast|saturat\\w*|vintage|cinematic|bigger|smaller|position|corner");
        w("organise", "layers?|order|in front|behind|bring .* front|send .* back|duplicate|copy of|lock|hide|"
                + "unhide|markers?|marks?|bookmarks?|regions?|chapters?|link\\w*|unlink|follow\\w*|attach\\w*|stick to|detach|pins?|group|rows?|solo|only|tidy|empty");
        w("sprites", "sprites?|sprite sheet|sheet|cells?|frames?|walk cycle|character|expressions?|mouths?|visemes?|lip.?sync");
        w("avatar", "avatar|puppet|rig|characters?|stances?|pose|colou?r sets?|scenes?|breath\\w*|blink\\w*|sway\\w*|swing\\w*|wind|haze|(all )?fours|arms?|legs?|perform\\w*");
        w("story", "story|narrative|structure|best (part|bits|moments)|highlights?|b-?roll|chapters?");
        w("library", "library|rename|folders?|trash|bin|delete|throw away|pin|unpin|gallery|tags?|sort|order|(earlier|older|previous) (cop\\w*|versions?)|recordings?|exports?|drawings?|projects?");
        w("vislab", "music ?scape|vislab|vis lab|visuali[sz]er looks?|music visuali[sz]er");
        w("textlab", "title ?screen|text ?lab|film (title|poster) (look|text|words)|poster (look|text|words)|chrome letters|neon letters|gold letters");
        w("capture", "record(ing|er)?|film(ing)?|camera|webcam|photos?|selfie|snapshot|lens(es)?|zoom|torch|flashlight|light|mirror|brightness|exposure|focus|4k|1080p?|720p?|fps|stamp|"
                + "watermark|date|time ?zone|compass|voice (note|memo|recorder)|bookmark|teleprompter|prompter|script|autocue");
        w("joybot", "tricks?|backflip|hop|beg|roll over|sleep|nap|dance|show off");
        w("joybrush", "joy ?brush|draw\\w*|paint\\w*|brush\\w*|sketch\\w*|strokes?|canvas|doodle|circle|rectangle|ellipse|"
                + "symmetr\\w*|mandala|radial|trace|tracing|gradient|bucket|blend\\w*|smoothing|colou?r sets?|palettes?|psd|svg|onion ?skin");
        w("pictures", "cut ?out|cut it out|remove (the )?background|background off|transparent|see.?through|png");
        w("project", "rename|call it|gaps?|layer order|export|render|save|share|post|upload|health|broken|check|canvas|aspect|vertical|"
                + "square|landscape|portrait|tiktok|reels|youtube");
    }

    private static void w(@NonNull String family, @NonNull String words) {
        WORDS.put(family, Pattern.compile("\\b(" + words + ")\\b"));
    }

    /**
     * The families to send for this request: always {@link #CORE}; the families its words name;
     * and, when they name none, the everyday set (clips, text, audio) so a vague request still
     * has hands.
     */
    @NonNull
    public static Set<String> pick(@NonNull String request) {
        return pick(request, false);
    }

    /**
     * As {@link #pick(String)}; asked from inside VisLab, the request is about the look on screen:
     * core + vislab only (more_tools reaches the rest).
     */
    @NonNull
    public static Set<String> pick(@NonNull String request, boolean inVisLab) {
        return pick(request, inVisLab, false);
    }

    /** As above; asked from inside JoyBrush, the request is about the open drawing: core + joybrush only. */
    @NonNull
    public static Set<String> pick(@NonNull String request, boolean inVisLab, boolean inJoyBrush) {
        return pick(request, inVisLab, inJoyBrush, false);
    }

    /** As above; asked from inside TextLab, the request is about the look on screen: core + textlab only. */
    @NonNull
    public static Set<String> pick(@NonNull String request, boolean inVisLab, boolean inJoyBrush, boolean inTextLab) {
        String t = request.toLowerCase(Locale.US);
        Set<String> out = new LinkedHashSet<>();
        out.add(CORE);
        if (inTextLab) {
            // "fire", "light", "font", "deeper" mean the look here, not the Studio's tools of those names.
            out.add("textlab");
            return out;
        }
        if (inJoyBrush) {
            // "layers", "frames", "brush" mean the drawing here, not the Studio's tools of those names.
            out.add("joybrush");
            return out;
        }
        if (inVisLab) {
            // "brighter", "echo", "bass" mean the look here, not the Studio's tools of those names.
            out.add("vislab");
            return out;
        }
        for (Map.Entry<String, Pattern> e : WORDS.entrySet()) {
            if (e.getValue().matcher(t).find()) out.add(e.getKey());
        }
        if (out.size() == 1) {
            out.add("clips");
            out.add("text");
            out.add("audio");
        }
        return out;
    }

    /**
     * The families for a message later in a conversation: its own ({@code picked}) plus those the request before
     * it was sent with ({@code previous}, its own words' families and any it loaded with more_tools; null for a
     * first message). Owner's Note 20, 12-03: Joybot offered to put the whole sheet on the video, he said yes,
     * and "yes" names no family, so the answer went without the sprite tools and Joybot said it had no tool to
     * place a sheet: an offer it could not keep. Pass the previous request's OWN families, never what it carried
     * in itself, so a long chat does not keep growing. Neither set is changed.
     */
    @NonNull
    public static Set<String> followUp(@NonNull Set<String> picked, @androidx.annotation.Nullable Set<String> previous) {
        Set<String> out = new LinkedHashSet<>(picked);
        if (previous != null) out.addAll(previous);
        return out;
    }

    /** Typed actions: their registry family → the router's. */
    private static final Map<String, String> SPEC_FAMILY = new HashMap<>();
    /** The older hand-written tools, by name. Anything not listed is CORE (sent always: safe). */
    private static final Map<String, String> LEGACY = new HashMap<>();

    static {
        String[][] spec = {
                {"audio", "audio"}, {"visualizer", "audio"}, {"captions", "captions"}, {"transcript", "transcript"}, {"care", "project"},
                {"export", "project"}, {"inspect", CORE}, {"library", CORE}, {"library_things", "library"}, {"navigate", CORE},
                {"looks", "looks"}, {"effects", "effects"}, {"transform", "looks"}, {"motion", "motion"}, {"organise", "organise"},
                {"slides", "slides"}, {"sources", "media"}, {"transitions", "transitions"},
                {"text_look", "text"}, {"clip_shape", "clips"}, {"sprite_video", "sprites"}, {"director", CORE}, {"vislab", "vislab"},
                {"joybrush", "joybrush"}, {"capture", "capture"}, {"joybot", "joybot"}, {"pictures", "pictures"},
                // BOT-7: making something new is the lobby's own job, so it is always to hand.
                {"create", CORE}};
        for (String[] p : spec) SPEC_FAMILY.put(p[0], p[1]);

        legacy("transcript", "generate_transcript", "detect_silence", "get_transcript", "correct_transcript",
                "retime_words", "synthesize_transcript", "cut_all_fillers", "merge_transcripts",
                "ai_merge_transcript", "ai_enhance", "remove_span", "remove_silence", "auto_chapters");
        legacy("clips", "split_clip", "delete_clip", "set_clip_speed", "set_clip_muted", "set_clip_zoom",
                "auto_zoom", "move_clip_to", "reorder_clips_by_name", "rename_clip", "describe_clip",
                "apply_edit_script");
        legacy("text", "add_text_overlay", "remove_text_overlay", "resize_overlay", "add_opacity_keyframe");
        legacy("captions", "toggle_captions", "set_caption_style");
        legacy("audio", "set_audio_volume", "set_audio_fade", "set_fades", "add_visualizer");
        legacy("transitions", "add_transition", "remove_transitions");
        legacy("slides", "generate_slide");
        legacy("media", "list_broll", "add_broll_overlay", "tag_broll_assets", "tag_library_media", "find_library_media", "rename_asset");
        legacy("story", "analyze_narrative_structure", "apply_narrative_proposal", "suggest_broll_placements",
                "apply_broll_proposal");
        legacy("sprites", "describe_sprite_sheet", "set_sprite_grid", "label_sprite_cells", "tag_sprite_cells", "set_sprite_options", "align_sprite_cells",
                "author_sprite_animation", "apply_sprite_proposal", "describe_sequence", "edit_sequence");
        legacy("avatar", "author_avatar_rig", "apply_avatar_rig");
        legacy("project", "set_canvas_preset", "export_project", "health_check");
    }

    private static void legacy(@NonNull String family, @NonNull String... tools) {
        for (String t : tools) LEGACY.put(t, family);
    }

    /** The router family of a tool: from its registry family when typed, else by name. */
    @NonNull
    public static String familyOf(@NonNull String tool, @Nullable String specFamily) {
        if (specFamily != null) {
            String f = SPEC_FAMILY.get(specFamily);
            if (f != null) return f;
        }
        String f = LEGACY.get(tool);
        return f != null ? f : CORE;
    }

    /** The more_tools definition (JSON text) — the family names and what each covers. */
    @NonNull
    public static String moreToolsJson() {
        StringBuilder enumJson = new StringBuilder();
        StringBuilder desc = new StringBuilder("Load more of your tools for the rest of this request. You were"
                + " given only the tools this request seemed to need; if the job needs another kind, call this"
                + " with that family, then use its tools. Families: ");
        int i = 0;
        for (Map.Entry<String, String> e : FAMILIES.entrySet()) {
            enumJson.append(i++ > 0 ? "," : "").append('"').append(e.getKey()).append('"');
            desc.append(e.getKey()).append(" (").append(e.getValue()).append("); ");
        }
        return "{\"type\":\"function\",\"function\":{\"name\":\"" + MORE_TOOLS + "\",\"description\":\""
                + desc.toString().trim().replace("\"", "'") + "\",\"parameters\":{\"type\":\"object\",\"properties\":"
                + "{\"family\":{\"type\":\"string\",\"enum\":[" + enumJson + "],\"description\":\"Which kind of"
                + " tools to load\"}},\"required\":[\"family\"],\"additionalProperties\":false}}}";
    }
}
