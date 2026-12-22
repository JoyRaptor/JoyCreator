package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * "How do I…?" for the whole studio, answered on the phone with no AI.
 *
 * <p>Every answer names controls by the words on screen. The Studio's tool-strip labels come from
 * {@code FaditorToolRegistry} and the Add sheet's from {@code AddAssetBottomSheet} (read
 * 2026-10-14); wing entry points from tasks/joybot/WINGS_INVENTORY_20261014.md. When a label
 * changes there, change it here — a help answer that names a button that isn't there is worse
 * than no answer.</p>
 *
 * <p>Each topic can carry a way to act: a {@code route} (take me there) and/or an {@code ideaKey}
 * (Joybot can just do it). Pure Java so the matching is tested off-device.</p>
 */
public final class HelpBook {

    private HelpBook() {}

    public static final class Topic {
        @NonNull public final String id;
        @NonNull final String[] keys;
        @NonNull public final String answer;
        /** Where "Take me there" goes ("studio", "record", "library", "setup", "joybrush", "spritelab", "avatar", "space", "remote", "finder"...), or null. */
        @Nullable public final String route;
        /** An idea key Joybot can run for them ("transcribe"…), a flow ("slide", "picture"), or null. */
        @Nullable public final String doIt;
        /**
         * The FaditorToolRegistry id of the Studio tool-strip button this answer is about ("speed",
         * "sticker"…), or null. "Show me how" points at that button so the person taps it themselves.
         */
        @Nullable public final String tool;

        Topic(@NonNull String id, @NonNull String keys, @NonNull String answer,
              @Nullable String route, @Nullable String doIt) {
            this(id, keys, answer, route, doIt, null);
        }

        Topic(@NonNull String id, @NonNull String keys, @NonNull String answer,
              @Nullable String route, @Nullable String doIt, @Nullable String tool) {
            this.id = id;
            this.keys = keys.split("\\|");
            this.answer = answer;
            this.route = route;
            this.doIt = doIt;
            this.tool = tool;
        }
    }

    private static final String STRIP = "the Studio's tool strip (tap “more” at its end to see every tool)";

    public static final List<Topic> TOPICS = Collections.unmodifiableList(java.util.Arrays.asList(
            new Topic("studio_motion_blur", "motion blur|shutter angle|shutter timing|inspect frame|show exact frame|streak|trail|long trail|ghost|copies|fade",
                    "In Studio, move the playhead to a part where your clip, picture, title or sprite moves. "
                            + "Open its Effects tab (or tap Motion Blur in the tool strip) and add Motion Blur from "
                            + "Add effect. Start with Natural. On the shutter strip, pull an end of the bright bar to "
                            + "make the streak longer or shorter, and drag its middle to move it earlier or later "
                            + "around this frame. Keep pulling past the last frame and it becomes a long trail, up to "
                            + "32 frames back; Streak gives you one in a tap. Under More, Fade thins the old end of "
                            + "the blur and Look picks a smear, separate copies, or both. Mix sets how much blur you "
                            + "see. The diamonds beside Shutter and Mix set keys, so the blur can change over time. "
                            + "Hold the card’s little picture to see the frame sharp, and tap Show exact frame to see "
                            + "it as the export will. If something can’t be blurred yet, the card says why.",
                    "studio", null, "motion_blur"),
            new Topic("transcribe", "transcri|subtitle|speech to text|words of",
                    "Select a clip in the Studio and tap Transcript in " + STRIP + ". It runs on the phone, "
                            + "no internet needed after the one-time model download. Or I can do it for you.",
                    "studio", "transcribe", "transcript"),
            new Topic("captions", "caption",
                    "Tap Captions in " + STRIP + ". Captions need a transcript first — I can do both in one go.",
                    "studio", "captions_new", "captions"),
            new Topic("ums", "um |ums|filler|uh |stutter",
                    "Open Transcript and tap Clean fillers, or just ask me to cut the ums.",
                    "studio", "cut_ums", "transcript"),
            new Topic("silence", "silen|quiet part|dead air|pause|gap",
                    "Tap Clean in " + STRIP + " to find the quiet stretches and cut them. Each cut can be tapped back. "
                            + "With a song or voice clip selected, Clean works on that clip instead: Cut gaps takes its "
                            + "quiet gaps out and closes them up, and one Undo puts it back.",
                    "studio", "silences", "silence"),
            new Topic("split", "split|cut a clip|cut the clip|cut in two|chop",
                    "Move the playhead to where you want the cut and tap Split in the tool strip.",
                    "studio", null, "split"),
            new Topic("delete", "delete|remove a clip|get rid of",
                    "Select the clip and tap Delete in the tool strip. Undo (top bar) brings it back.",
                    "studio", null, "delete"),
            new Topic("duplicate", "duplicate|copy a clip|copy the clip",
                    "Select the clip and tap Duplicate in the tool strip.", "studio", null, "duplicate"),
            new Topic("speed", "speed|slow mo|slow-mo|faster|slower|timelapse",
                    "Select the clip and tap the speed button in the tool strip (it shows 1x).", "studio", null, "speed"),
            new Topic("volume", "volume|louder|quieter|mute|sound level",
                    "Select the clip and tap Sound in the tool strip for volume and mute. Or tell me, e.g. "
                            + "“make the music quieter”.", "studio", null, "mute"),
            new Topic("fixaudio", "fix audio|clean audio|noise|bad audio|clean voice",
                    "Select the clip and tap Clean voice (the wand) in " + STRIP + ": it runs Do it all, which takes "
                            + "the background noise and room echo away, cuts hum and room ring, polishes the voice like a good mic and "
                            + "evens the loudness, as a new copy (Undo puts the original back). For one step at a time, "
                            + "open the clip's Effects tab and pick from Clean up; hold any button there to read what it "
                            + "does, when to use it and what it can't fix.", "studio", null, "fix_audio"),
            // VOX-1 (12-17): the clean-up buttons are named by the problem they fix; these answer the same questions.
            new Topic("voice_cleanup", "remove background noise|background noise|noise from my voice|clean up voice"
                    + "|clean my voice|clean up speech|clean the voice|dialogue cleanup|dialogue clean|rain under speech"
                    + "|make my voice clearer|fan noise|traffic noise|air conditioning|hiss|noisy recording",
                    "Select the clip, open its Effects tab and tap Remove background noise under Clean up. A speech model "
                            + "on the phone keeps the voice and takes away fans, traffic, hiss and room tone, as a new copy; "
                            + "your original is kept (Undo or the card's x puts it back). It can't remove other people "
                            + "talking, music or echo. For everything in one go, tap Do it all.",
                    "studio", null),
            new Topic("voice_wind", "windy|wind noise|wind in my|wind on my|wind on the mic|wind from my|remove wind|remove the wind"
                    + "|rid of the wind|rid of wind|recorded outside|filmed outside|outdoor recording",
                    "Open the clip's Effects tab and tap Windy outside under Clean up. It cuts the low rumble first, then the "
                            + "speech model takes the rushing sound away and keeps the voice, then it evens the loudness. You "
                            + "hear about 5 seconds first; Apply makes the whole clip as a new copy (Undo or the card's x puts "
                            + "the original back). A gust that broke the sound up can't be repaired.",
                    "studio", null),
            new Topic("voice_echo", "room echo|echo in my voice|echoey|echoy|echo in my recording|sounds far away"
                    + "|hollow voice|sounds hollow|bathroom sound|reverb on my voice|remove reverb|remove echo|dereverb",
                    "Open the clip's Effects tab and tap Remove room echo under Clean up. It takes the background noise away "
                            + "first, then a second speech model turns down the sound bouncing off the walls after each word, "
                            + "as a new copy (Undo or the card's x puts the original back). It shortens echo; a big hall "
                            + "or church won't come out dry. Do it all includes it.",
                    "studio", null),
            new Topic("voice_room", "hum|buzz|mains hum|electrical hum|room ring|ringing room|ring in my voice"
                    + "|hollow sound|ground loop|hum in my recording|buzz in my recording|rid of the hum|rid of the buzz",
                    "Open the clip's Effects tab and tap Cut hum & room ring under Clean up. It listens to the whole clip "
                            + "for electrical hum (50 or 60 Hz) and a note the room rings at, and cuts only those; if it "
                            + "finds neither it leaves the sound alone. Do it all includes it.",
                    "studio", null),
            new Topic("voice_mic", "sound like a good mic|good mic|better mic|expensive mic|cheap mic|sound professional"
                    + "|thin voice|boxy voice|boxy sound|podcast sound|radio voice|make my voice sound better|harsh s",
                    "Open the clip's Effects tab and tap Make it sound like a good mic under Clean up: low cut, warmth, "
                            + "less box, presence, air, softer S sounds and a gentle compressor, as a new copy. Take the "
                            + "noise away first (or use Do it all, which does both in the right order). It can't invent "
                            + "high notes a cheap mic never recorded.",
                    "studio", null),
            // EQ-1, GEN-1 (12-22): the sound cards that shape and make sound.
            new Topic("sound_eq", "equaliz|equalis| eq |eq card|an eq|the eq|more bass|less bass|more treble|less treble|muddy voice"
                    + "|voice is muddy|shape the tone|spectrum",
                    "Select the clip, open its Effects tab and add EQ. Low sounds are on the left, high on the right: drag a "
                            + "point up for more of that part, down for less, and pinch to make it wider or narrower. "
                            + "Double-tap empty space for another point. Not sure where to begin? Tap one of the starting "
                            + "points, like Voice is muddy. Before plays it without the EQ, just as loud, so you hear only "
                            + "the change. The diamond adds a key, so the tone can change over time.",
                    "studio", null),
            new Topic("sound_layer", "all the sound|all my sound|every sound|whole mix|reverb on everything|eq on everything|adjustment layer sound"
                    + "|sound on an adjustment layer|effect on all the audio",
                    "Add an adjustment layer, open it, and go to its Sound tab. An EQ, Reverb or Echo there changes all the "
                            + "sound beneath the layer, for as long as the layer lasts, so you can put a whole scene in a big "
                            + "room or make it sound far away. Trim the layer to choose when. The diamond adds keys.",
                    "studio", null),
            new Topic("sound_tone", "test tone|add a tone|make a tone|tone generator|white noise|pink noise|sine wave|add a beep|make a beep"
                    + "|make a buzz",
                    "Tap Add, then Tone or noise, for a sound of its own on the timeline. Or add Tone or noise in a clip's "
                            + "Effects tab to lay it over that sound. Pick the wave, then set Pitch and Volume; Cover turns "
                            + "the clip down underneath. The diamond adds keys, so the pitch can slide.",
                    "studio", null),
            new Topic("sound_bleep", "bleep|censor|swear|cover a word|hide a word|beep out",
                    "Open Transcript, hold the word to open its drawer, and tap the crossed-out speaker beside it. The word is "
                            + "covered by a tone; tap again to bring it back. Your recording is not changed, and all the "
                            + "bleeps sit on one card in the clip's Effects tab.",
                    "studio", null),
            new Topic("voice_which", "which clean up|which clean-up|which clean up button|do it all"
                    + "|older clean-ups|older clean ups|fix audio vs|what does each clean",
                    "Clean up, in the clip's Effects tab: Do it all runs every step in order. Remove background noise takes "
                            + "noise from under the voice. Windy outside is for wind on the microphone. Remove room echo makes a voice in a bare room sound closer. Cut hum & room ring cuts a buzz or a ringing note. Make it sound "
                            + "like a good mic fixes a thin or boxy tone. Even out loudness only sets the level. Live voice "
                            + "polish is heard as you play and makes no copy. Hold any button to read what it does, when to "
                            + "use it, what it can't fix and which steps it runs. The earlier Studio Voice, Reduce noise "
                            + "and Fix audio stay under Older clean-ups, to compare.",
                    "studio", null),
            new Topic("text", "text|title text|words on screen|lower third",
                    "Tap Text in the tool strip. For an animated title card, ask me to make a slide.",
                    "studio", null, "text"),
            new Topic("image", "image|picture|photo|logo|sticker|overlay",
                    "Tap Image in the tool strip, or Add, then Add image (Generate, Paste picture or Files). I can "
                            + "also make a picture for you.",
                    "studio", "picture", "sticker"),
            new Topic("add", "add a clip|add video|add audio|music|voiceover|voice over|black clip|pip|picture in picture|import",
                    "Tap Add in the tool strip: Video clip, Add image, Black clip, Solid colour, Video overlay (PiP),"
                            + " Audio, Record voiceover, AI slide and more. From another app, use Share → Joy Creator.",
                    "studio", null, "add_asset"),
            new Topic("transitions", "transition|crossfade|fade between|wipe",
                    "Tap Transitions in the tool strip. Or I can put a gentle crossfade on every cut.",
                    "studio", "transitions", "transitions"),
            new Topic("visualizer", "visuali|waveform|spectrum|bars that move|audio bars",
                    "Tap Visualizer in " + STRIP + ". On a music project I can add one for you.",
                    "studio", "visualizer", "visualizer"),
            new Topic("crop", "crop|vertical|portrait|9:16|16:9|aspect|tiktok|reel|square",
                    "Crop trims the picture; Canvas changes the video's shape (9:16, 16:9, square…). "
                            + "Both are in the tool strip.", "studio", null, "crop"),
            new Topic("rotate", "rotate|flip|mirror|upside",
                    "Rotate and Flip are in the tool strip.", "studio", null, "rotate"),
            new Topic("opacity", "opacity|transparen|see through|fade a clip",
                    "Opacity is in the tool strip.", "studio", null, "opacity"),
            new Topic("effects", "filter|color|colour|effect|fx|adjust|grade|blur",
                    "Filter is in the tool strip. Adjust opens the effects for whatever is selected. For a layer that "
                            + "grades everything below it, tap Add, then FX Adjustment Layer.",
                    "studio", null, "filter"),
            new Topic("beats", "beat|rhythm|on the beat",
                    "Beats in " + STRIP + " finds the beat of the music.", "studio", null, "beats"),
            new Topic("loop", "loop|repeat",
                    "Select the clip and tap Loop in the tool strip.", "studio", null, "loop"),
            new Topic("keyframes", "keyframe|animate|move over time|motion",
                    "Settings that can move over time show a ◆: move the playhead, tap ◆ to pin "
                            + "the value there, then pin another value at a different time.",
                    "studio", null),
            new Topic("slides", "slide|title card|intro card|chapter card|credits|end card",
                    "I can make an animated slide: title, chapter, quote, list or credits, in five moods. "
                            + "Or use Add → AI slide.", "studio", "slide"),
            new Topic("export", "export|save the video|render|share the video|post|upload",
                    "Tap Export at the top right of the Studio, next to me. Exports land in your "
                            + "Joy Creator folder.", "studio", null),
            new Topic("export_safety", "cancel an export|cancel the export|stop an export|stop the export"
                    + "|export stuck|export is stuck|export failed|export went wrong|export overwrote|export replaced"
                    + "|same name as|not enough space to export|phone is full|too full to export",
                    "While a video exports, Cancel stops it and leaves no half-made file. If the phone is clearly too "
                            + "full, you're told before it starts. Exporting again under the same name keeps the first "
                            + "file and saves the new one as “name 2”. If copying into your Joy Creator folder fails, "
                            + "the message says where the finished file is.", "studio", null),
            new Topic("studio_marks", "bookmark|timeline mark|drop a mark|add a mark|marker|marks and regions"
                    + "|marks & regions|a region|regions|in and out point|in point|out point"
                    + "|loop a part|loop a region|loop part of|export a region|export just part|export part of"
                    + "|export only part",
                    "In the Studio, tap the playhead time on the timeline to drop a bookmark; hold it for Marks & "
                            + "regions. There you can rename a mark, jump Previous / Next, use Set In and Set Out to "
                            + "make a region, turn Loop on to replay a region while it plays, and tick regions to "
                            + "Export just those parts (video or sound only). Every change is one Undo. Or ask me to "
                            + "drop a mark where the playhead is.", "studio", null),
            new Topic("studio_title_rename", "project title|title at the top|rename this project|rename the project here"
                    + "|change the project name|rename it in the studio|rename in the studio",
                    "Tap the project's title at the top of the Studio: Rename project opens at once (holding it works "
                            + "too).", "studio", null),
            new Topic("studio_arrange_tools", "arrange the tools|arrange my tools|rearrange the tools|rearrange tools|reorder the tools"
                    + "|reorder tools|move a tool|move the tools|pin a tool|pin my tool|tool order|tools in a different order",
                    "Tap Edit at the end of the Studio's tool row. Every tool sits on a raised pill: hold one and drag "
                            + "it to a new place, or drag it past the bar to pin it. Tap Done when you're finished. "
                            + "Tool order in the Studio's settings picks your own order or most-recent first.",
                    "studio", null),
            new Topic("studio_drawer_back", "drawer back|drawer again|reopen the drawer|drawer closed|get the drawer"
                    + "|bring back the drawer|open the drawer again",
                    "Closed a text's or picture's drawer? Tap the selected text or picture once more, on its timeline "
                            + "strip or its box in the preview, and its drawer comes back.", "studio", null),
            // STU-A2 (11-24): Studio rows whose help was pending. Wording follows STATE.
            // JBX-49 (11-24): JoyBrush rows whose help was pending. Wording follows STATE.
            new Topic("joybrush_pencil_colour", "coloured pencil|colored pencil|pencil in colour|pencil in color|pencil colour"
                    + "|pencil color|pencils draw black",
                    "In JoyBrush's brush drawer, on the Pencils shelf, pick any colour and the pencil draws in it. "
                            + "Colours layer and mix the way coloured pencils do (yellow over blue reads green); black is "
                            + "graphite, a grey lightens the lead and white is a white pencil.", "joybrush", null),
            new Topic("joybrush_brush_editor", "brush editor|brush settings screen|test stroke|footprint of a brush|sample stroke|stroke preview|preview in brush settings"
                    + "|tilt curve|pressure curve|edit a brush|tune a brush",
                    "Hold any brush in the drawer to open its editor. Every brush has the same look: a live test stroke "
                            + "on your paper, then one pen row with the pen monitor, the brush's footprint at three tilts and "
                            + "separate Pressure and Tilt curves, then every slider with words and a small picture at each "
                            + "end. Unibrush shows its A and B shapes inside the pen monitor: tap one to reshape it and set its "
                            + "options just under. The small grey corner button makes the monitor big. Changes apply as you "
                            + "make them, and the cross closes the editor.",
                    "joybrush", null),
            new Topic("joybrush_new_brushes", "new brushes|brush set|glaze brush|granulating|impasto|charcoal|pastel brush"
                    + "|airbrush|stipple|hatch brush|which brushes",
                    "The brush drawer has watercolour (Glaze, Granulating wash, Bloom, Rigger, Mop, Edge softener), oil "
                            + "(Impasto flat, Filbert, Oil liner) and Unibrush brushes (Chalk, Charcoal, Pastel, Technical, "
                            + "Airbrush, Ribbon, Rainbow, Foliage, Stipple, Dashes, Hatch). Hold one to see its settings.",
                    "joybrush", null),
            new Topic("joybrush_menu_open", "open a file in joybrush|bring a file into joybrush|open a picture in joybrush"
                    + "|import a picture into joybrush|more menu|three dots menu|rename a drawing"
                    + "|joybrush menu|menu in joybrush|where did the menu go|three dots gone"
                    + "|joybot menu in joybrush|joybot panel|where is smoothing|stabilizer|clear drawing"
                    + "|save a copy of my drawing|recent drawings",
                    "In JoyBrush the menu is under Joybot, top right (there is no ⋯ button now). Tiles: Brush, Pen, "
                            + "Tilt, Paint physics, Files, Layers, Screen and Look, with Ask Joybot… below. Files has Save a "
                            + "copy…, Open… (comes in as a new drawing), Recent drawings… and Export…. Smoothing is under Pen.", "joybrush", null),
            new Topic("joybrush_tablet", "joybrush on a tablet|pull out the layer column|layer column on a tablet"
                    + "|star a brush|starred brushes|brush panel|paper beside panels",
                    "On a screen 600 dp or wider, pull JoyBrush's layer column out by the grip on its left edge to "
                            + "see each layer's name, opacity and buttons. On 840 dp or wider the brush button opens a panel "
                            + "that stays open: star a brush and Mine lists it. Joybot → Screen → Paper beside panels slides "
                            + "the drawing aside.", "joybrush", null),
            new Topic("detect_marks", "detect moments|moments detect found|marks from detect|detect marks|smart detection marks"
                    + "|mark where something moved|mark the moments",
                    "If you recorded with Detect switched on, open the timeline marks (tap the time, or hold it) and tap "
                            + "Moments Detect found. Each thing it saw in the recordings of this project becomes a named mark "
                            + "(Person 0:42), all in one Undo. Nothing is added unless you tap it.", "studio", null),
            new Topic("studio_strike_words", "strike a word|strike words|struck word|cut a word|remove a word from the video"
                    + "|skip a word|restore a word|cut words from the transcript",
                    "In the transcript, hold a word and drag across it to strike it, or tap a yellow silence gap. "
                            + "Playback and the export then jump over it, picture and every sound together. The word "
                            + "stays on the timeline, darkened, with a small black mark where the jump happens; tap the "
                            + "word, or strike it again, to bring it back.", "studio", null),
            new Topic("studio_tablet_drawers", "tablet drawer|drawer on a tablet|editing desk|tall column|wide screen drawer"
                    + "|drawer beside the picture|left hand drawers|left-hand drawers|second drawer",
                    "On a screen 600 dp or wider, an object's drawer stands beside the picture instead of covering it. "
                            + "Its header has two switches: Editing desk or Tall column, and which side. Studio Settings → "
                            + "Drawers on a wide screen has Tall column, Left-hand drawers and a second drawer. A phone held "
                            + "upright keeps the old drawer.", "studio", null),
            new Topic("undo", "undo|go back|mistake|redo|history",
                    "The undo arrow is in the Studio's top bar; hold it to see the history. Everything I do is "
                            + "one undo step — or just tell me “undo that”.", "studio", null),
            new Topic("sprites", "sprite|spritelab|sprite sheet|walk cycle|character animation",
                    "SpriteLab cuts a sprite sheet into named cells and animations. Open it from the lobby, or "
                            + "tap Sprites in the Studio's tool strip to place one on your video.", "spritelab", null, "sprites"),
            new Topic("joybrush", "joybrush|joy brush|draw|paint|sketch|illustrat|brush",
                    "JoyBrush is the painting and animation wing. Open it from the lobby's Joy Brush room, "
                            + "and your drawings open from its library.", "joybrush", null),
            new Topic("avatar", "avatar|puppet|vtuber|face track|lip sync"
                    + "|how does avatar studio work|how do i use avatar studio|avatar studio walkthrough",
                    "Open Avatar from the lobby; Topps is ready to play. The stages: Set up (parts and pins), Arrange"
                            + " (how it looks), Motion (how it moves), Perform (play and record). Menu, top left, has your "
                            + "characters and Make a new one. The export button, top right, saves, makes a video or sends to "
                            + "Studio.", "avatar", null),
            new Topic("record", "record|screen record|camera|film|capture",
                    "Capture records your screen or your camera. Recordings land in the Library.",
                    "record", null),
            new Topic("library", "library|recordings|my videos|find my|where are my",
                    "The Library has your recordings and exports. To edit a recording, tap Add in the Studio, "
                            + "then Video clip.",
                    "library", null),
            new Topic("share", "share to|share in|from chatgpt|from gemini|from another app|from gallery",
                    "In any app, tap Share → Joy Creator. It's saved in your Joy Creator folder and, if a "
                            + "project is open, dropped at the playhead.", null, null),
            new Topic("backup", "back up|backup|restore|new phone|lost phone|broken phone|another phone|another device"
                            + "|move my work|send a project|send to my tablet",
                    "Settings → Back up and restore (or the Library's ⋮ menu): Back up now makes one file with "
                            + "everything in your Joy Creator folder; save it to an SD card, a USB drive or Google Drive, "
                            + "OneDrive or Dropbox. Restore brings back what is missing and never replaces your files. To send "
                            + "one project or drawing to another device, open it in the Library and tap Share (Quick Share "
                            + "or a chat app); Joy Creator there opens it as a new item.", null, null),
            new Topic("folder", "folder|storage|where are my files|sd card",
                    "Everything lives in your Joy Creator folder, a folder you chose — so nothing is lost if "
                            + "the app is uninstalled. Change it in Settings → Joy Creator folder.", "setup", null),
            new Topic("space", "free up|free some|free space|how much space|space left|clear cache|clear the cache"
                            + "|storage full|out of space|takes room|biggest files|room on",
                    "Settings → Space shows what takes room on the phone, lets you clear the "
                            + "app's rebuildable caches, and lists your biggest files so an unused one can go to Trash.",
                    "space", null),
            new Topic("trash", "trash|deleted|bin|recover",
                    "Hold the Joy Creator logo at the top of the lobby to open the Trash.", "trash", null),
            new Topic("ai", "api key|key|openrouter|model|ai setting|connect|free ai",
                    "Say “connect an AI” and I'll walk you through it, step by step (there's a free one). "
                            + "Or tap ⚙ at the top of this chat: paste an OpenRouter key (the free model costs nothing), "
                            + "or the address of any OpenAI-compatible service. More than one subscription? Tap the "
                            + "model name at the top → Add another AI account, then switch between them there.", null, null),
            new Topic("bridge", "claude code|codex|opencode|hermes|mcp|my computer|from my computer|"
                    + "computer's ai|bridge|my pc|my mac|my laptop",
                    "Claude Code, Codex or any AI app that speaks MCP can use my tools from your computer: "
                            + "your video, MusicScape, JoyBrush. Open “Connect your computer”, then say the words it "
                            + "shows to Claude Code or Codex. Your phone and computer talk over your own Wi-Fi "
                            + "(or a USB cable); nothing goes through us. Locked things stay locked, deletes wait for "
                            + "your tap here, and each burst of changes is one Undo. To talk to OpenCode or Hermes on your "
                            + "computer from this chat, say “talk to OpenCode”: I pass your words on and bring its "
                            + "answers back. Claude Code and Codex can't be talked to from here yet (their makers "
                            + "haven't said yes); Claude Code's own Remote Control works from the Claude app.", "bridge", null),
            new Topic("joybot", "what can you do|who are you|help me|what do you do",
                    "Right here on the phone I can transcribe, add captions, cut ums and silences, add "
                            + "transitions and visualizers, make slides, and answer “how do I”. With an AI "
                            + "connected I can take on anything you describe, look at pictures, and make new ones.",
                    null, null),

            // ── BOT-7 (11-15): Joybot in the lobby ──
            new Topic("joybot_create", "make something new|create something|start something new|new blank project|"
                            + "blank project|new project at|custom aspect|3:1 project|banner video|what can i make",
                    "Tap Joybot in the lobby, then Create something. Pick what to make (a drawing, perspective, an"
                            + " animation, a tile, a sprite, a video, an audio project, music visuals, titles, a character),"
                            + " answer a question or two with the buttons (or type your own, like 3:1), and I open the right"
                            + " room already set up. It works with no AI, and the things you make most come first.",
                    null, null),
            new Topic("joybot_colours", "joybot colou?rs?|bubble colou?rs?|why is joybot purple|why are the bubbles|"
                            + "colou?rs? mean|message colou?r",
                    "My colours say where something will happen. In the lobby I wear my own purple; inside a room I wear"
                            + " that room's colours (the Studio's greens in the Studio). A message or button about another"
                            + " room wears that room's colours, so you can tell where “Take me there” goes before you tap it.",
                    null, null),
            new Topic("joybot_tour", "show me around|tour|guided tour|walk me through|first time",
                    "Tap Joybot in the lobby, then Show me around: I take you through the rooms one at a time and say"
                            + " what each is for. Tap Next, Take me there to step inside, or Stop the tour.",
                    null, null),

            // ── Gaps named in STATE (cloud job 20, 12-03): each answer names labels read from the strings/code ──
            new Topic("export_range", "export from the playhead|export just from the playhead|playhead to the end"
                            + "|start to the playhead|export from 0|export a range|export range|export a time range|from and to"
                            + "|export between|export only part of my video|export only part of my|export part of my|export a marked region|export a region|export only the start|export the first|export the last part|typed from",
                    "Tap Export, then pick a Range: Whole project, Playhead to end, Start to playhead, Region (one of your"
                            + " marked regions) or Custom. Custom has From and To boxes: type a time like 0:12.500 or just"
                            + " seconds like 12.5. The sheet says “Exports” and the length it will make, and tells you in"
                            + " plain words if To is not after From or the range is outside the project.",
                    "studio", null),
            new Topic("studio_region_chip", "end region here|half-made region|half made region|unfinished region"
                            + "|finish the region|finish my region|next mark|previous mark|jump to the next mark|jump to the previous mark"
                            + "|see all my regions|see all regions|all my regions|region bands|region band|regions on the timeline"
                    + "|name of a mark|mark's name|what is this mark|hover over a mark|which mark is this",
                    "Every region shows as a band on the timeline ruler. Set a region's start and a floating “End "
                            + "region here” chip waits just above the timeline: scrub, then tap it at the playhead to finish, "
                            + "or cancel from the chip. ◀ and ▶ beside it jump between marks. Rest a pen or mouse on a mark to "
                            + "see its name.",
                    "studio", null),
            new Topic("record_orientation", "record my screen in landscape|screen recording is the wrong way round|recording is the wrong way round|screen recording in landscape|record in landscape|record landscape|wrong way round"
                            + "|recording is sideways|recording sideways|recording upside|video is sideways|camera bubble sideways"
                            + "|record the screen in landscape|record the screen sideways|screen recording turn with|recording turn with my phone|camera bubble turned|bubble turned|asks permission to record|ask permission to record the screen"
                            + "|permission every time|casting permission|follow the screen|rotation of the recording",
                    "Screen recording now follows how you hold the phone: in Capture's screen settings, Orientation is"
                            + " “Auto (follow the screen)”, and Portrait or Landscape are still there if you want to force one."
                            + " Your camera bubble turns with it. Turning the phone in the middle of a take does not resize"
                            + " it. On Android 13 and older, Android asks you to allow screen casting once per session; on"
                            + " Android 14 and newer it asks on every take, which Android decides, not me.",
                    "record", null),
            new Topic("capture_tablet", "capture looks stretched|capture is stretched|capture stretched|stretched on my tablet"
                            + "|capture on a tablet|capture on my tablet|capture too wide|capture wide screen",
                    "On a tablet, a wide window or split-screen over about 640 dp, the Capture page sits in a centred column"
                            + " so the preview and cards are not stretched across the screen. A phone held upright looks"
                            + " exactly as before.", "record", null),
            new Topic("avatar_eyelids", "add eyelids|eyelids|eyelid|eye lids|blink with lids|blink with the lids|closing the lids"
                            + "|character blink|make my character blink|avatar blink",
                    "In the Avatar room, open the Eyes card and tap Add eyelids: invisible lids (the lid just closes over the"
                            + " eye) or drawn lids. You can tilt them, set how far they reach across the cheek, make the"
                            + " character blink by closing the lids, tilt one eye the other way, and remove them again.",
                    "avatar", null),
            new Topic("avatar_limbs", "flip the elbow|flip elbow|flip the knee|elbow on my avatar|avatar arm|avatar leg"
                            + "|this leg walks|copy this arm|copy this leg|move the whole arm|resting pose|bend to reach"
                            + "|like a hose|at the elbow|mend its pins|avatar limb|arm drawings|leg drawings|hand holds"
                            + "|in its hand|on its foot",
                    "Tap an arm or a leg in the Avatar room. Set up: swipe its numbered drawings with ‹ ›, choose the Resting"
                            + " pose, Flip elbow or Flip knee, Copy this arm or leg, Move the whole arm, or set In its hand /"
                            + " On its foot. Motion: pick At the elbow or Like a hose, then Stretch, Wobble, Thickness,"
                            + " Bend to reach, Cross-fade and Step timing; turn on This leg walks for walking, and tap Mend"
                            + " its pins if a pin went wrong. Pins are named Shoulder, Elbow, Hand, Heel and Toe.",
                    "avatar", null),
            new Topic("avatar_arrange", "arm behind the body|arm behind|in front or behind|behind the body|half and half"
                            + "|hand comes in front|comes in front from|show only inside|hide where|mask on an avatar|avatar mask|masks on an avatar|what are masks"
                            + "|carried by|loose wrist|turns with it|always in front|its looks|make this its usual look"
                            + "|change its picture|mirror a part|mirror this part",
                    "In the Avatar room, tap a part. Arrange: a limb drawing can sit In front, Behind or Half and half (and"
                            + " you choose where it Changes over); a hand that swings round can come in front from a chosen"
                            + " point; Masks use Show only inside or Hide where, drawn or invisible; Mirror copies a part"
                            + " across. Set up: Carried by lets a part turn with another, hang as a loose wrist, or stay"
                            + " Always in front; Its looks keeps several pictures, and Change its picture swaps one.",
                    "avatar", null),
            new Topic("avatar_colour_sets", "colour sets|color sets|colour set|another colour for my character"
                            + "|another colour on an avatar|give my character another colour|recolour my character|recolor my character"
                            + "|recolour the avatar|different colour|different colours for my avatar|more colour|from a picture or by hand",
                    "In the Avatar room's Set up, Colour sets lets one character wear another set of colours. Make a set"
                            + " From a picture (it pairs the main colours, biggest to biggest) or by hand, then rename or"
                            + " remove it. For each colour choose what it Becomes, how far it Reaches, More colour or"
                            + " Lighter, and How it arrives; tap See it to preview. A part can Keep its own colours.",
                    "avatar", null),
            new Topic("sprite_split_keeps", "splitting a sprite|split a sprite|split my sprite|duplicating a sprite|duplicate a sprite"
                            + "|duplicate my sprite|duplicate an avatar|split an avatar|keep its recorded motion|keep its animation"
                            + "|restart its animation|restart the animation|recorded puppet motion",
                    "Select a sprite or avatar on the timeline, then Split at the playhead or Duplicate. A duplicate keeps"
                            + " its animation and its recorded performance, and the right half of a split carries on exactly"
                            + " from the cut instead of starting over.",
                    "studio", null, "sprites"),
            new Topic("sprite_frames_folder", "sprite frames to a folder|write frames|write the frames|numbered frames|frames folder"
                            + "|bake come out smaller|sprite bake come out smaller|bake came out smaller|bake smaller|bake is smaller|sprite bake smaller|bake at full size|bake detail"
                            + "|reorder an image sequence|sprite export order"
                    + "|sprite frames as files|export the frames",
                    "In Sprite Lab's Export section, open Bake a new sheet: Bake sheet + JSON makes a new sheet, and "
                            + "Frames saves numbered PNGs into a new folder in the project each time. Pictures keep their order"
                            + " and detail; if memory forced a smaller size, the message says so.",
                    "spritelab", null),

            // ── Second batch of STATE rows that said Help: pending (cloud job 20, 12-03) ──
            new Topic("top_bar_play_row", "top bar in the play row|top bar is in the play row|back button and export go|back and export go"
                            + "|where did the back button|where did the top bar|where is the top bar|top bar moved|title and export moved",
                    "On a tablet, and on a phone held sideways, Studio puts Back, the pin, the title, Export and Joybot at the"
                            + " two ends of the play row, so the picture gets the room the top bar used. A phone held upright keeps"
                            + " the bar across the top. They are the same buttons and do the same things.",
                    "studio", null),
            new Topic("avatar_what_is_this", "what is this on an avatar|what is this on a part|what is this do on an avatar|tell the avatar a layer is"
                            + "|layer is an arm|layer is a leg|what part of the body a layer is|pin the tail again|pin it again|pin the tail",
                    "In the Avatar room, Set up, pick a part and tap What is this? Say what it is (arm, leg, head, tail, mouth,"
                            + " nose, jaw, brow, hair, or Something else) and it gets that part's rig, with its pins guessed from the"
                            + " picture, in one Undo step. On a tail, Pin it again guesses the pins afresh.",
                    "avatar", null),
            new Topic("fade_selected", "fade several objects|fade several selected|fade selected|fade many objects|fade more than one"
                            + "|fade two objects|fade all the selected|fade them all at once",
                    "Select two or more pictures, sprites or sounds, long-press, and tap Fade selected\u2026. Pick In, Out or"
                            + " Both and a length (none up to 2 seconds). It is one Undo step, and a fade never runs past half"
                            + " an object's length.",
                    "studio", null),
            new Topic("sprite_name_from_clips", "name my sprite cells from the clips|name the cells from the clips|name cells from clips|name from clips"
                            + "|copy cell names|copy names to another sheet|copy the names to|copy names to other sheets|copy names to",
                    "In Sprite Lab, Slice tab, beside Name many: Name from clips names each cell after its clip (Walk 1,"
                            + " Walk 2\u2026) and never overwrites a name you typed. Copy names to\u2026 sends the names to another"
                            + " sheet, and shows an Undo.",
                    "spritelab", null),
            new Topic("ai_apps", "ai apps buttons|ai apps button|the ai apps|keep a button in joybot|open chatgpt from joybot|open gemini from joybot"
                            + "|open claude from joybot|buttons for chatgpt|launch chatgpt|launch an ai app|ai app launcher|button for chatgpt",
                    "In the Joybot chat, the AI apps button in the header lists the buttons you keep (ChatGPT, Gemini, Claude,"
                            + " OpenArt, Copilot, or your own web address). Tap one: your typed words are copied with the project's"
                            + " size, shape and \u201cno watermark\u201d, then the app opens (or the browser if it is not installed)."
                            + " When you first share something in from one of those apps, the save card offers Keep a button in"
                            + " Joybot; nothing is kept unless you tap.",
                    null, null),
            new Topic("joybot_play", "joybot tumble|joybot when i flick|flick him|flick joybot|pick joybot up|pick him up|lift joybot"
                            + "|joybot walk away from my finger|joybot walks away|scoot joybot|joybot shouts|joybot hits the wall|joybot take notes",
                    "You can play with me. Flick me and I tumble, leaving my shout behind; hit a wall and sparks fly and I say ow. Drag slowly"
                            + " from my body and I lift off, then drop home. A light touch on my edge, or a slow drag along my"
                            + " bottom, makes me walk away from your finger. When you type, I take notes.",
                    null, null),
            new Topic("joybot_idle", "joybot idle|joybot's idle|do things when i leave him alone|do things when i leave joybot alone|when i leave him alone"
                            + "|idle animations|joybot does something when i leave|joybot fidget",
                    "Left alone, I rest calmly. Now and then I paint, read my scroll, jot a note, ponder or look round. After"
                            + " about 45 seconds I take out my book, and after about 3 minutes I fall asleep until you tap me. It is"
                            + " just for company; nothing changes in your project.",
                    null, null),
            new Topic("loud_moments", "loud moments|loud moment|loudest moments|claps and bangs|mark the claps|mark the bangs|mark the loud"
                            + "|find the bangs|find the claps|marks from the sound",
                    "In Studio, tap the time on the timeline to open Marks, then Loud moments in the sound: a list of the loudest"
                            + " bangs, claps and shouts in your clips, each with a small picture, the best ones ticked. Add marks drops"
                            + " them as \u201cLoud 0:42\u201d in one Undo step. Nothing is added unless you tap.",
                    "studio", null),
            new Topic("chapters_from_bookmarks", "chapters from my bookmarks|chapters from bookmarks|bookmarks into regions|bookmarks to regions"
                            + "|turn my bookmarks into|bookmarks into chapters|chapters from my marks",
                    "In Studio, tap the time on the timeline to open Marks, then Chapters from my bookmarks: each bookmark starts"
                            + " a region that runs to the next one (an Intro before the first, the last one to the end). It is one"
                            + " Undo step, your existing regions are left alone, and the new ones show on the Regions tab and as bands"
                            + " on the ruler.",
                    "studio", null),
            new Topic("paste_picture", "paste a picture into studio|paste a picture|paste picture|i copied a picture|copied a picture in another app"
                            + "|paste an image|paste image into studio|add a copied picture",
                    "Copy a picture in another app, then in Studio tap Add, Add image, Paste picture: it comes in as "
                            + "a new layer at the playhead, in one Undo step. If nothing is copied, I tell you how to copy one."
                            + " Android 12 and later also shows its own “pasted from clipboard” notice.",
                    "studio", null),

            // ── Third batch of STATE rows that said Help: pending (cloud job 20, 12-04) ──
            new Topic("joybrush_jpeg_webp", "jpeg from joybrush|export a jpeg|export as jpeg|save as jpeg|save my drawing as a jpeg|jpeg export"
                            + "|webp|export as webp|save as a webp|as a webp|drawing as a webp|jpeg background|jpeg is white|jpeg white|why is my jpeg",
                    "In JoyBrush, open Export and pick Export as JPEG or Export as WebP for a small flat picture. Clear parts"
                            + " become white, because neither keeps see-through, and there are no layers in the file. For layers or"
                            + " see-through, use the other export choices.",
                    "joybrush", null),
            new Topic("avatar_stage_aids", "onion skin in the avatar|onion skin on an avatar|avatar onion|hold this pose|hold the pose"
                            + "|held pose|freeze the pose|freeze my character|round buttons on the avatar stage|avatar stage buttons",
                    "On the Avatar room's stage, two round buttons sit at its right edge. Onion skin (Set up, Arrange) draws the"
                            + " part's other drawings faintly behind the one in hand, so you can line them up. Hold this pose (Motion,"
                            + " Perform) freezes the living pose; a Held pose chip lets it go. The held pose also shows in Set up, so"
                            + " you can mend a pin against it. It is not kept when you leave the room.",
                    "avatar", null),
            new Topic("double_tap_drawer", "double tap close|double tap closes|double tap to close|double-tap closes|double tap the object|double tap a drawer"
                            + "|double tap an object|close a drawer by double|close the drawer by double|tap twice to close",
                    "In Studio, double-tap an object whose drawer is open and the drawer closes. This works for text, captions,"
                            + " sprites, visualizers and adjustments; sound and picture-in-picture keep their own open and close"
                            + " buttons.",
                    "studio", null),
            new Topic("face_tracking", "how does face tracking work|face tracking work|does the camera track my face|track my face"
                            + "|camera track my face|follow my face|my face move the avatar|face move my character|blinks and brows"
                    + "|use my face|drive it with my face|face camera|re-centre|recentre|check directions"
                    + "|face moves the wrong way",
                    "In Avatar Studio's Perform tap Face: your face drives the head, eyes, brows and mouth, on the "
                            + "phone itself. Tap again for Face: while talking (only during Hold to talk), again for off. Face "
                            + "settings has Re-centre (your neutral face), Mirror, Check directions if a move goes the wrong "
                            + "way, and camera choices.",
                    "avatar", null),
            new Topic("avatar_stream", "stream of copies|send a part out as copies|copies of a part|bubbles from my avatar|make bubbles come from|bubbles come from my avatar|sparks from my avatar|steam from my avatar|stream from my avatar|how many copies",
                    "In the Avatar room's Motion card, pick a part and use Stream to send it out as a stream of copies: hover"
                            + " rings, bubbles, sparks or steam. How many sets how many copies are in the air at once, Each lasts"
                            + " how long one copy lives, Drifts up / down sets which way each copy floats, and Starts and Ends at"
                            + " set its size as it goes. Fades out over and Turns as it goes finish the look.",
                    "avatar", null),
            new Topic("avatar_stance_pictures", "stance button picture|picture on a stance|picture on my stance|picture on my stance button|stance button|new stance sheet|a new stance|add a stance|name this stance",
                    "Each stance button in the Avatar room shows a picture of that stance. Tap A new stance to name it and"
                            + " choose the pose; Add, Copy, Rename and Remove a stance are on the stance menu. A stance is kept"
                            + " with the character.",
                    "avatar", null),
            new Topic("avatar_turn_round", "turn right round|turn my avatar right round|turn my avatar round|turn round|turn the whole character|turn my avatar round|turn my character round|turn pads|turn slider",
                    "In the Avatar room's Perform stage, Turn right round spins the whole character to its side and back."
                            + " The slider turns it to any angle. Turn pads on a part drag it round on its own, and each"
                            + " dot is one drawing of that part.",
                    "avatar", null),
            new Topic("avatar_show_off", "show-off loop|show off loop|show off|the character performs by itself|voice meter|mouth meter|how open the mouth",
                    "In the Avatar room's Perform stage, Show-off loop makes the character perform by itself: it looks around,"
                            + " tilts, sways and talks. The voice meter shows how open the mouth is now. Anything you hold is yours.",
                    "avatar", null),

            // ── Wing help (G3, 2026-10-15): every answer names a control confirmed in the code or strings ──
            new Topic("sprite_open", "open sprite|sprite lab|new sprite sheet|make a sprite sheet",
                    "Open Sprite Lab from the lobby's Sprite Lab room. Or in the Studio, tap Sprites in the tool strip, "
                            + "then “+ New sprite sheet”. Sprite Lab works inside a project, so open one first.",
                    "spritelab", null, "sprites"),
            new Topic("sprite_slice", "slice my sprite sheet|slice a sprite sheet|slice the sprite sheet|slice the sheet"
                            + "|slice my sheet|slice|cut up the sheet|cut the sheet|split the sheet|sprite grid"
                            + "|grid on the sheet|find the grid|detect the grid|set the grid",
                    "In Sprite Lab, open Grid & slicing and tap Detect to find the grid. If it guesses wrong, set the "
                            + "rows and columns with the steppers. Drag with Pan, Pivot, Swap or Ripple to move cells.",
                    "spritelab", null),
            new Topic("sprite_names", "name the cells in|name cells in|name the cells|name cells|name each cell"
                            + "|name the cell|label the cells|label each cell|cell names|name the frames|expression",
                    "In Sprite Lab, open Grid & slicing and tap Name many… to name cells one after another. "
                            + "Tap one cell to name just that one.",
                    "spritelab", null),
            new Topic("sprite_animation", "make an animation|make a sprite animation|sprite animation|animate the sprite"
                            + "|animate a sprite|save an animation|sequence of frames|play the frames",
                    "In Sprite Lab, open the Sequence section and tap cells in the order you want them. Use Hold + and "
                            + "Hold − for pauses, then Play all to check it. Tap Save clip and name it to keep the animation.",
                    "spritelab", null),
            new Topic("sprite_onion", "onion skin on|onion on my sprite|onion on the sprite|onion on a sprite"
                            + "|onion skin|onion|ghost the frames|ghost frames|tracing paper|see the frame before",
                    "In Sprite Lab, turn on Onion in the bar under the preview to see faint frames before and after the "
                            + "current one. Slide the past and future number pills to choose how many, and tap a pill to pick its colour.",
                    "spritelab", null),
            new Topic("sprite_bake", "bake a clean sprite sheet|bake a sprite sheet|bake my sprite sheet"
                            + "|bake the sprite sheet|bake a clean sheet|bake a new sheet|bake the sheet|bake|clean sheet"
                            + "|flatten the sheet",
                    "In Sprite Lab, open Bake a new sheet and pick Fit to art, Keep cell size or Fill. Choose PNG or JPG, "
                            + "then tap Bake sheet + JSON. The original sheet is never changed.",
                    "spritelab", null),
            new Topic("sprite_export", "sprite json|export a sprite|export the sprite|export sprite|export my sprite"
                            + "|sprite file|sidecar|save the sprite",
                    "In Sprite Lab, open the Export section and tap Write .sprite.json. The file is saved next to the "
                            + "sheet image, and the JSON shows on screen with a Copy button.",
                    "spritelab", null),
            new Topic("sprite_place", "place a sprite|place the sprite|place my sprite|put a sprite|put the sprite"
                            + "|sprite on my video|sprite on the video|sprite onto",
                    "Tap Sprites in the Studio's tool strip, pick your sheet, and tap Place on video. "
                            + "Then drag the sprite on the preview.", "studio", null, "sprites"),
            new Topic("joybrush_open", "open a drawing|open my drawing|my drawings|drawing library|saved drawing"
                            + "|open joy brush|open joybrush",
                    "Open Joy Brush from the lobby, then tap a drawing in its library to open it. Your drawings also sit "
                            + "in your Joy Creator folder, with thumbnails.", "joybrush", null),
            new Topic("record_screen", "screen recording|record my screen|record the screen|record a screen|record my phone",
                    "Open Capture from the lobby, pick Screen beside Camera and Mic, then start. Stop it from the "
                            + "notification or the floating quick menu.", "record", null),
            new Topic("record_webcam", "webcam bubble|webcam overlay|camera bubble|webcam|face cam|facecam|show my face|bubble",
                    "While you record your screen, open the floating quick menu and tap Webcam overlay to turn your "
                            + "camera bubble On or Off.", "record", null),
            new Topic("record_background", "screen off|background recording|record in background|keep recording"
                            + "|phone in my pocket|lock the screen",
                    "Camera recordings keep going with the screen off, so you can put the phone away. "
                            + "Start one in Capture as usual.", "record", null),
            new Topic("library_open_studio", "edit a recording|edit my recording|edit a video|edit my video"
                            + "|open a recording|open my recording|recording in the studio|recording into the studio",
                    "In the Studio, tap Add, then Video clip, and pick the recording from Your Recordings.",
                    "studio", null, "add_asset"),
            new Topic("library_exports", "where is my export|where did my export|my exports|exported video|exported file"
                            + "|find my export|export file",
                    "Recordings and exports both show in the Library. An export is also saved in your Joy Creator folder.",
                    "library", null),
            new Topic("trash_restore", "restore a|restore something|restore my|restore|put back|bring back"
                            + "|recently deleted|get back|undo delete|undo a delete",
                    "Open Settings → Recently deleted. Pick what you want back and tap restore.",
                    "setup", null),
            new Topic("chroma", "green screen|greenscreen|chroma|blue screen|key out|remove the green"
                    + "|luma key|black see through|black see-through|white see through|white see-through"
                    + "|remove the black|remove black background|remove the white|remove white background"
                    + "|key out black|key out white|key out the dark|key out the bright",
                    "Double-tap a picture or video overlay, open its Chroma key tab, turn on Key out a colour, then "
                            + "pick Colour (green screen), Dark (black turns see-through) or Bright (white turns see-through). "
                            + "Adjust Tolerance, Edge softness and Choke / spread until the edges look clean.",
                    "studio", null),
            new Topic("mask", "mask|spotlight|show only inside|shape over|cut out a shape|circle around",
                    "Double-tap a picture or video overlay and open its Mask tab. Set Center X, Center Y, Width and Height, "
                            + "and turn on Show only inside the box to hide everything outside it. On a picture, the mask "
                            + "is applied when you export.",
                    "studio", null),
            new Topic("puppet", "puppet|bend a picture|bend the picture|bend my picture|bend a photo|rig a picture"
                            + "|rig a character|pins on|make a character move|move a character"
                    + "|puppet tab is short|puppet drawer is short|puppet controls missing|puppet controls are gone",
                    "Double-tap a picture and open its Puppet tab. Drag pins onto the picture's joints, then drag a "
                            + "pin to bend it. In landscape the tab opens short so the picture stays clear: tap More for the "
                            + "rest. Start over, near the bottom of the tab, clears the rig, and one undo brings it back.",
                    "studio", null),
            new Topic("text_animation", "text animation|animate text|animate the text|animated text|title animation"
                            + "|animate a title|text motion",
                    "Double-tap the title, open its Text tab, and pick an Animation under Style. Text motion range sets "
                            + "when the animation starts and ends.", "studio", null),
            new Topic("text_font", "text's font|text font|texts font|change the font|change a font|font style"
                            + "|choose a font|pick a font|import a font|typeface|new font|different font",
                    "Double-tap the title, then tap the font name at the top of its Text drawer to pick a font. "
                            + "Import font… adds one of your own.", "studio", null),
            new Topic("voiceover", "record a voiceover|record voiceover|record my voice|record voice|narrate|narration"
                            + "|talk over the video",
                    "Tap Add in the tool strip, then Record voiceover. The video plays while you talk, so your words "
                            + "line up with the picture.", "studio", null, "add_asset"),
            new Topic("extract_audio", "extract audio|extract the audio|separate the audio|split the audio"
                            + "|audio from the video|audio from a video|take the sound out|pull the sound out",
                    "Select the video clip and tap Extract audio in the tool strip to split its sound onto its own track.",
                    "studio", null, "audio"),
            new Topic("blend", "blend mode|blend|blending|multiply|screen mode|overlay mode",
                    "Double-tap a picture or video overlay (hold a visualizer), open its Blend tab, and pick a mode such as "
                            + "Multiply or Screen. Pictures and visualizers show their blend in the preview too; a video "
                            + "overlay's blend shows in the export.", "studio", null),
            new Topic("fx_layer", "adjustment layer|fx layer|fx adjustment|effect over everything|effects over everything"
                            + "|effect on everything|effects on everything|grade everything|adjust everything",
                    "Tap Add in the tool strip, then FX Adjustment Layer. It grades everything beneath it, and its drawer "
                            + "has Effects, Mask and Blend tabs.", "studio", null, "add_asset"),
            new Topic("share_add", "add to timeline|drop it on the timeline|onto the timeline|shared clip|shared video"
                            + "|shared picture|after sharing"
                    + "|start a project with|share to start a project|start a project from shared"
                    + "|start a project by sharing",
                    "Share pictures, clips or sounds into Joy Creator. With a project open, tap Add to on the share "
                            + "screen to put them at the playhead. With none open, tap Start a project with it (or with these):"
                            + " sounds go on the sound lane. They are saved in your Joy Creator folder either way.",
                    null, null),
            new Topic("recipes", "recipe|routine|do it again|every time",
                    "After I do something for you, tap Save as a recipe. Then My recipes runs it again in one tap, "
                            + "on any project. Recipes are kept as small files in your Joy Creator folder, under "
                            + "Joybot/recipes.", null, null),
            // ── JoyBrush, Sprite Lab and Library (BOT-2, 11-04; from STATE 5.6, 5.6b, 5, 7.5, 7.6) ──
            new Topic("joybrush_brushes", "brush settings|hold a brush|hold the brush|brush options|smudge settings"
                    + "|eraser settings|unibrush|sharp turns|palette knife|which brushes",
                    "In JoyBrush, hold the Brush, Smudge or Eraser button to open that brush's settings. Unibrush has "
                            + "Quick, Tip and All editors, also under a hold. Oil brushes, the fan and Palette knife 1 fold "
                            + "under the pen at a sharp corner; a brush's settings → Sharp turns keeps the old swing instead.",
                    "joybrush", null),
            new Topic("joybrush_lines", "layers hold lines|layer holds lines|which layers have lines|lines mark|editable lines|lines per brush|make lines editable|brush makes lines|brush mode"
                    + "|pixels or lines|lines or pixels|drawer badge",
                    "In JoyBrush, hold a brush and use the switch in its settings to choose whether it draws editable "
                            + "lines (which Select can change) or plain pixels. A little mark on the brush in the drawer, on "
                            + "the strip's Brush, Smudge and Eraser buttons and on any layer that holds lines shows which. "
                            + "Brushes that can only make pixels stay pixels.",
                    "joybrush", null),
            new Topic("joybrush_select", "select lines|select a line|select my lines|move a line|move my lines|resize a line"
                    + "|nudge|copy and paste lines|copy lines|paste lines|select tool|joybrush select|edit a line"
                    + "|same colour|same brush|select by colour|select by color|select all lines of one colour"
                    + "|select paint|select my paint|move paint|move my paint|move my drawing|copy paint"
                    + "|paste paint|cut paint|lasso|box select|select with a box|resize paint|rotate paint"
                    + "|flip paint",
                    "In JoyBrush, tap Select and draw a loop round lines or paint (tap Paint to take the paint). "
                            + "Move, resize or turn it; the row has Fill, Duplicate, Delete and Flip, and More has Cut, Copy "
                            + "and Paste paint. Tap Select again for “A drag selects with” Lasso or Box. Lines also have Nudge,"
                            + " Same colour and Same brush.",
                    "joybrush", null),
            new Topic("joybrush_paper", "paper surface|paper background|drawing paper|paper texture|change the paper"
                    + "|choose paper|paper circle|paper sheet|paper grain|checkerboard"
                    + "|paper colour|paper color|tint the paper|paper tint|colour vs tint|color vs tint"
                    + "|show vs bite|bite slider|paper bite|show slider|paper scale|smooth paper"
                    + "|transparent background|paper in export",
                    "In JoyBrush, tap the Paper circle in the layer column. Background picks a paper, your own "
                            + "Colour, or None (see-through). Tint colours that paper (hold it to undo). Surface is the tooth "
                            + "your brush feels. Show is how visible the paper is; Bite is how strongly the brush feels it. "
                            + "Also Scale, Light and Include in export.",
                    "joybrush", null),
            new Topic("joybrush_boards", "boards menu|make a board|new board|create a board|animation board|image board"
                    + "|sprite board|lock a board|resize a board|size a board|joybrush regions",
                    "In JoyBrush, tap Tools at the top. Under Boards, pick Image board, Animation board, Sprite board"
                            + " or Tile board and drag out where it goes, then size, move and lock it. Boards… lists every "
                            + "board.",
                    "joybrush", null),
            new Topic("joybrush_onion", "onion skin in joy|onion in joy|joybrush onion|onion peg|held layer|hold a layer"
                    + "|layer held|onion on my drawing|onion skin on my drawing|onion on a drawing",
                    "In JoyBrush, select a board: the layer previews, held layers (marked on the layer) and onion skin "
                            + "with its onion peg then apply to that board only.",
                    "joybrush", null),
            new Topic("joybrush_clips", "animation clip|my clips|clips in joy|play all|stop all|combine clips"
                    + "|combine my clips|when it ends|ping-pong|ping pong|flatten clips|overlapping clips|clip end",
                    "A JoyBrush drawing can hold several animation clips, each with its own speed. A clip animates only "
                            + "the layer you are on, and overlapping clips on one layer are refused. Pick When it ends: Loop, "
                            + "Ping-pong, Hold or Blank. Play all runs every clip at once and Stop all stops them. Combine "
                            + "joins clips into one, and Flatten turns overlapping clips into plain frames; each is one Undo.",
                    "joybrush", null),
            new Topic("joybrush_tile", "repeating pattern|tile pattern|pattern preview|seamless|tileable|wrap strokes"
                    + "|pattern limits",
                    "On a JoyBrush Image board, the pattern switch previews a repeating pattern and wraps strokes into "
                            + "it. Realistic pencil, watercolour and oil are refused for wrapping, with a message.",
                    "joybrush", null),
            new Topic("joybrush_sprite_roll", "sprite cells in joy|joybrush sprite|roll the cells|roll cells|cell order in joy"
                    + "|swap cells in joy|arm a swap|size the cells",
                    "In JoyBrush, select a Sprite board and size its cells. Lock the board, then roll cells with a "
                            + "finger to preview their order. Swaps are armed separately, and the stylus keeps painting.",
                    "joybrush", null),
            new Topic("joybrush_export", "send to studio|send a drawing to studio|send to the studio|export a board"
                    + "|export my animation|export an animation|export a gif|gif|animation to studio|send to sprite lab"
                    + "|send to spritelab|export a drawing",
                    "In JoyBrush, the board's export icon exports an image, a range, a frame, an animation, a GIF or a "
                            + "sheet. Send to Studio asks New project or a project by name; in an existing one the "
                            + "animation lands as one more looping sprite layer, half the canvas wide and centred, and the "
                            + "project's clips stay as they were. It can open in Sprite Lab too. A GIF runs up to 50 fps; "
                            + "a scene export stops at 600 frames and says so.",
                    "joybrush", null),
            new Topic("joybrush_symmetry", "symmetry|mirror my brush|mirror the brush|kaleidoscope|radial brush"
                    + "|mirror drawing"
                    + "|move the symmetry line|undo the symmetry|symmetry line moved",
                    "In JoyBrush, tap Tools at the top, then Symmetry (a mirror line) or Radial symmetry (six copies "
                            + "to start; the line's plus and minus set how many). Drag the line's ends or body, or turn it with"
                            + " two fingers; Undo puts a moved line back. Tap one copy to select the whole set.",
                    "joybrush", null),
            new Topic("joybrush_layers", "lock a layer|lock the layer|lock my layer|lock layer|unlock a layer"
                    + "|unlock the layer|merge down|merge layers|merge a layer|merge two layers|flatten|flatten lower"
                    + "|freeze layer|freeze a layer|freeze the layer|freeze my layer|clip to layer|clip to the layer"
                    + "|clear a layer|clear the layer|clear layer|layer options|layer menu|joybrush layer",
                    "In JoyBrush, tap a layer in the layer column to paint on it, then tap it again (the ringed one) "
                            + "for its options: Lock keeps its paint and lines from changing (opacity, blend and "
                            + "hiding still work); Merge down joins it into the layer under it; Freeze layer turns its "
                            + "editable lines and realistic paint into plain pixels and frees memory; Flatten makes "
                            + "every visible layer one, exactly as it looks (it asks about hidden layers first); there "
                            + "are also Clip to layer below, Duplicate, Clear and Delete. Each is one Undo. In the "
                            + "Studio, a layer's drawer has its own Lock.",
                    "joybrush", null),
            new Topic("sprite_align", "align the frames|align my frames|align each frame|line up the frames|centre the sprite"
                    + "|center the sprite|plant feet|plant the feet|auto-centre|auto centre|auto-center|frame alignment"
                    + "|jitter between frames",
                    "In Sprite Lab, open Alignment. Drag a number pill to change it or tap it to type a value. Auto-centre "
                            + "centres the frame, Plant feet lines up the feet, Reset clears one frame and Reset all clears "
                            + "the sheet. Alignment is saved with the sheet as numbers; no pixels are changed.",
                    "spritelab", null),
            new Topic("sprite_sheets", "sheets in this project|manage sprite sheets|rename a sprite sheet|rename a sheet"
                    + "|remove a sprite sheet|remove a sheet|delete a sprite sheet|cant remove sheet|can't remove sheet",
                    "In Sprite Lab, the Export section has a “Sheets in this project” panel: open, rename or remove a "
                            + "sheet. Remove is refused while a sprite on the timeline or an avatar rig still uses the "
                            + "sheet, and it says what does.",
                    "spritelab", null),
            new Topic("sprite_reorder", "reorder the frames|reorder frames|reorder my frames|drag to reorder|reorder clips"
                    + "|reorder the clips|film strip",
                    "In Sprite Lab, drag a frame in the film strip, or a clip on the Clips shelf, to put it in a new "
                            + "order.",
                    "spritelab", null),
            new Topic("library_find", "filter my library|search my library|search the library|find in the library"
                    + "|library chips|sort the library|sort my library|grid or list|list view|library view|shared in"
                    + "|find a recording|classic records",
                    "In the Library, the chips across the top filter by kind and show a count for each; Recordings "
                            + "adds a second row (All, Camera, Screen, Stream, Dual). Search sits above "
                            + "the keyboard, and “shared in” shows what you shared into Joy Creator. The header buttons "
                            + "cycle the sort and switch between grid and list. The old Records tab is still there as "
                            + "Classic Records.",
                    "library", null),
            new Topic("library_projects", "new project|make a project|start a project|create a project|rename a project"
                    + "|rename my project|projects view|my projects",
                    "Open the Library and switch to Projects: the New project pill starts one. To rename a project, hold "
                            + "it and tap Rename; the editor's title follows.",
                    "library", null),
            new Topic("library_import", "import files|import a picture|import pictures|import a video|import a sound"
                    + "|bring files in|bring in files|import from my phone|import media|import row",
                    "In the lobby, tap Import to open the phone's file picker for pictures, videos and sounds. What you "
                            + "pick is filed like a share into Joy Creator, with readable names, in the Assets folder or at "
                            + "the top of your Joy Creator folder, and it shows in the Library at once.",
                    null, null),
            new Topic("library_look", "open a look|look file|vis.json|fonts and supplies|my looks in the library",
                    "In the Library, tap a look file (.vis.json) under “Fonts and supplies” to open MusicScape on that look.",
                    "library", null),
            // ── Settings hub and Remote (BOT-2, 11-04; from STATE Settings hub v2, Remote rows) ──
            new Topic("settings_find", "find a setting|search the settings|search settings|settings search|settings hub"
                    + "|jump chips|classic settings|where is the setting|where are the settings",
                    "Settings (Setup on the lobby floor) groups everything into sections: Folder, Studio, Recording, "
                            + "Appearance, Notifications, Privacy, Tools, Labs and About. The chips across the top jump "
                            + "to a section, search sits above the keyboard, and each row shows its live status. The "
                            + "classic settings screens are still there: About and help › Classic settings.",
                    "setup", null),
            new Topic("settings_location", "location in video|location in my video|gps in|embed location|location metadata"
                    + "|put my location|location in the file",
                    "In Settings, under Recording, the “Location in video files” row opens Location & Privacy > "
                            + "Embed Location Metadata, the switch that puts the GPS position in your videos.",
                    "setup", null),
            new Topic("settings_tips", "camera tips|tips carousel|tips in settings|the tips row|tips row",
                    "In Settings, under About and help, the Tips row opens 11 tips about Joy Creator: your folder, "
                            + "Recently deleted, Library search, sharing in, Joybot, TitleScreen, packs, Space, Settings "
                            + "search and MusicScape. Settings search finds it too.",
                    "setup", null),
            new Topic("remote_lan", "remote control|remote camera|watch my phone camera|control the phone camera|lan remote"
                    + "|remote streaming|stream to my computer|stream to a browser|server room|remote studio"
                    + "|pairing code|remote code|unlock remote|remote password|remote is locked|sign in to remote",
                    "Remote Studio (Remote on the lobby floor, or Settings › Labs › Remote Studio) lets you watch and "
                            + "control the phone's camera from a browser on the same Wi-Fi. Turn on Stream Server and "
                            + "open the Server URL in the browser. It's locked: type the six-digit pairing code shown "
                            + "under Access (or your own password, if you set one). Tapping the code makes a new one "
                            + "and signs every browser out. It works on your own network only; the viewer's computer "
                            + "needs internet for the page to look right.",
                    "remote", null),
            // ── Capture and Settings (BOT-A6, 11-15; labels checked in the strings and layouts) ──
            new Topic("capture_modes", "camera or screen|switch to screen recording|switch to camera recording|switch to screen|switch to camera|camera mode"
                    + "|home recorder|recording mode|the recorder|start recording|pause recording|switch camera"
                    + "|front camera|back camera|torch|flashlight|wake the camera|preview is black"
                    + "|profiles",
                    "Capture is the recorder. The switch at the top picks Camera or Screen (Mic is coming). Start "
                            + "turns into Stop; there's also Pause, Switch camera and Torch. Hold the preview to wake the "
                            + "camera. The ☰ Home Menu has display options; its Profiles row isn't ready yet. Recordings land "
                            + "in the Library.",
                    "record", null),
            new Topic("capture_photo", "take a photo|take a picture|snap a photo|snap a picture|photo button|selfie"
                    + "|take photos|take pictures|still photo|photo with the camera|photo while recording",
                    "In Capture, tap Photo on the camera preview; it works while you're recording too. No Photo "
                            + "button? Turn on ☰ Home Menu › Display › Preview quick actions. You can also hold Joy "
                            + "Creator's icon on your home screen and tap Photo or Selfie.",
                    "record", null),
            new Topic("capture_screenshot", "screenshot|screen shot|screengrab|screen grab|picture of my screen",
                    "Hold Joy Creator's icon on your home screen and tap Screenshot, or pin it there from Settings › "
                            + "Tools › Shortcuts and widgets › Screenshot › Add to Home screen. It needs Joy Creator "
                            + "switched on in Android's Accessibility settings; the first time, it takes you there.",
                    "setup", null),
            new Topic("dual_camera", "dual camera|dual cam|both cameras|front and back|back and front|front and rear"
                    + "|two cameras|picture in picture camera|pip camera|camera pip"
                    + "|two camera files|cameras in separate files|front and back as two files|two separate videos",
                    "Settings › Recording › Camera video › Camera, choose Dual (PiP) (listed only if your phone can)."
                            + " In Dual Camera Settings pick One picture, or Two files: the second camera gets its own silent "
                            + "video, and Studio's Add offers them as a pair. Switch camera swaps them, but not during a "
                            + "two-file take.",
                    "setup", null),
            new Topic("watermark", "watermark|stamp on my video|stamp the time|time stamp on|timestamp on"
                    + "|burn the time|captured by|recorded by joy",
                    "Settings › Recording › Watermark. Watermark Style picks what's stamped on camera recordings, "
                            + "photos and screen recordings: Time with Joy Creator, Brand Label Only, Timestamp, or No "
                            + "Watermark (the default). The same screen can add your location and your own text.",
                    "setup", null),
            new Topic("about", "about joy creator|about the app|about this app|app version|what version|which version"
                    + "|version number|licences|licenses|open source|who made",
                    "Settings › About and help › About Joy Creator shows the version and build, the wings, privacy, "
                            + "the open-source credits (Joy Creator is built on FadCam by FadSec Lab) and who made it.",
                    "setup", null),
            new Topic("lobby_floor", "floor words|words on the floor|words at the bottom|bottom of the lobby"
                    + "|what is bits|what is detect|what is packs|what is setup|bits word|packs word",
                    "The words along the bottom of the lobby are doors: Detect opens Smart Detection, Remote opens "
                            + "Remote Studio, Bits opens Settings on its tools (Torch, QR scanner, shortcuts), Packs "
                            + "opens the Library's Fonts and supplies, and Setup opens Settings.",
                    "setup", null),
            new Topic("smart_detection", "smart detection|finder|detect tab|detect people|detection|find people in|find a person"
                    + "|find cars|find a car|find my pet|events timeline|activity summary|snapshot gallery|who came",
                    "Smart Detection (Detect in the lobby) finds people, vehicles, pets and objects in your camera "
                            + "recordings: an Events Timeline you can filter and jump from to the exact moment, an "
                            + "Activity Summary and a Snapshot Gallery. Switch it on or off in Settings › Smart Detection.",
                    "finder", null),
            // ── 11-13 (BOT-A7): STATE rows that had "help mapping pending" ──
            new Topic("library_item", "hold an item|hold a card|save to gallery|save it to my gallery|details of"
                    + "|item options|choose several|pick several|select several|several at once|batch",
                    "In the Library, hold anything for its options: Open, Save to gallery, Open in Studio, Share, "
                            + "Details (videos) and Move to Trash (tap it twice). Choose several, at the top, lets you "
                            + "pick many: the bar at the bottom saves them to the gallery, opens one video in the "
                            + "Studio or moves them to Trash. Recently deleted brings things back.",
                    "library", null),
            new Topic("vislab_words_look", "words in a look|textlab look in vislab|my words in a look|title look in vislab"
                    + "|chrome words in vislab|poster words in vislab",
                    "In MusicScape tap Edit, open a Picture layer and tap Words in a look: pick a TitleScreen look and type "
                            + "your words; they move with the look. Change the words edits them, and Joy emblem goes "
                            + "back to the built-in picture. Each change is one Undo.",
                    "vislab", null),
            new Topic("joybrush_watercolour", "wet sheet|watercolour mode|watercolor mode|old watercolour|old watercolor"
                    + "|water detail|watercolour slow|watercolor slow|watercolour is slow|watercolor is slow|water is slow"
                    + "|faster water|watercolour fast",
                    "In JoyBrush, watercolour paints on a wet sheet and sets in as it dries. Joybot → Paint physics "
                            + "has Dry the wash now (while wet), Wash, Wash lifts, Paper grain in washes, Paper fibres and "
                            + "Water detail: Detailed or Fast. The old watercolour is under Joybot → Look → Advanced.",
                    "joybrush", null),
            new Topic("joybrush_knife", "palette knife 3|knife 3|real knife|hold the knife|knife tilt|scrape paint|palette knife 2|palette knife 1|knife 2|knife 1|which knife"
                    + "|scrape the paint|carve the paint",
                    "In JoyBrush, Palette knife 3 is held like a real knife: tilt the pen to use its tip, edge or "
                            + "face, press harder to bear down (a light touch breaks over the canvas), and push it "
                            + "point first to scrape. Palette knife 1 and 2 are still there to compare.",
                    "joybrush", null),
            new Topic("joybrush_oil", "oil paint|oil brush|oil brushes|oil settings|thick paint|heaped paint"
                    + "|wet paint pulled|pull the paint|hairs varied|bristle marks|crossing strokes|knife passage",
                    "In JoyBrush, hold an oil brush for its settings. Hair brushes: Hairs (Varied bunches or Even), "
                            + "Wet paint (Pulled along or Left lying) and Thick paint (Heaped up or Picked up flat). "
                            + "Knives and the Scraper: Passage (Soft drags the paint it crosses, Hard planes it off). "
                            + "Covers (Ink), Carries (Colour) and Leans (Pressure & tilt) are sliders in the same settings.",
                    "joybrush", null),
            new Topic("name_layers", "name a layer|name the layer|name my clip|name a clip|call it cat|label a layer"
                    + "|label the clip|rename a layer|rename the layer|rename a clip|rename the clip|name the picture"
                    + "|rename a sound|rename the sound|rename a video layer|rename an effect layer"
                    + "|rename a visualizer|name this item|name on the timeline",
                    "Open the item's drawer and tap the name at its top, type, and tap Rename: main clips, pictures, "
                            + "video layers, sounds, sprites, visualizers and effect layers. The name shows on the timeline; "
                            + "leave it blank for the automatic label. Or ask me, e.g. “name the first clip Intro”.",
                    "studio", null),
            // ── VisLab and Director (BOT-2, 10-28; from STATE 5.5 / 6) ──
            // ── TextLab (TEXT-1, 11-12): film-poster words ──
            new Topic("textlab", "textlab|text lab|film title|poster text|poster words|movie title|chrome text"
                    + "|gold text|neon text|fire text|3d text|fancy title|title look",
                    "TitleScreen makes words look like a film poster: chrome, gold, steel, neon, fire, ice, rust and more, "
                            + "drawn live on your phone. Open TitleScreen from the lobby, pick a look from the pictures, type "
                            + "your words, and change any slider in the tabs below. + Pieces adds fire, rust, glass or "
                            + "lightning to any look. Tap me there and I can change a look for you.",
                    "textlab", null),
            new Topic("textlab_title", "look on a title|look on my text|give my title a look|film look on a title"
                    + "|text look in studio|title wear a look|look row"
                    + "|my own font|look's font|looks font|keep my font",
                    "In Studio, tap your text, then pick a picture in the Look row (Plain takes it off). The words "
                            + "stay editable, and the export matches the preview. Letters: choose Look's font or My font (your "
                            + "title's own font, bold and italic). To change the look itself, tap Edit in TitleScreen.",
                    "studio", null),
            new Topic("textlab_light", "tilt the light|move the light|light follows|record tilt|sway the light"
                    + "|still light|where the light",
                    "A TitleScreen look has a light. Still keeps it where you drag the little pad; Sway lets it drift. In "
                            + "Studio, Record tilt: arm it, hold your thumb on the picture and tilt the phone, and the "
                            + "light follows as the video plays. In the TitleScreen room, Live follows your phone as you "
                            + "tilt it.",
                    "textlab", null),
            new Topic("textlab_save", "save a look|my own look|save my look|rename a look|delete a look"
                    + "|back to the original|reset a look",
                    "In TitleScreen, Save keeps your look in the Joy Creator folder, Supplies, Looks, with a moving "
                            + "picture. Change a built-in look and save it, and your copy takes its place; the menu's "
                            + "Back to the original brings the original back. Rename and Delete are in the menu too "
                            + "(deleted looks wait 30 days in the Trash).",
                    "textlab", null),
            new Topic("textlab_export", "export a title|export the look|title as a video|title as a picture"
                    + "|sprite sheet of a title|transparent title|title png",
                    "In TitleScreen, tap the export button: pick Picture, Video or Sheet (a moving sprite sheet), the "
                            + "shape (wide, square or tall) and the size, up to 4K. A picture or sheet can be "
                            + "see-through. It lands in your Joy Creator folder, where Studio's exports go.",
                    "textlab", null),
            new Topic("textlab_pack", "joy pack|joypack|install a pack|look pack|more looks|pack of looks|from a pack|pack's looks|pack fonts",
                    "A Joy pack (.joypack) brings new looks. Open the file on your phone (or share it to Joy Creator) "
                            + "and tap Install: its looks join TitleScreen and Studio's Look row. A pack can also bring "
                            + "MusicScape looks (in MusicScape's strip; change one and you get your own copy, Revert puts the "
                            + "pack's back) and parts, fonts (Studio's text and caption fonts, MusicScape words), colour "
                            + "grades (Studio's LUT list) and caption styles. Packs live in your Joy Creator folder "
                            + "under Supplies, Packs; the Library's Fonts and supplies shows them.",
                    "supplies", null),
            new Topic("vislab", "vislab|vis lab|viz lab|music visual|visuals that react|react to the music"
                    + "|music video look",
                    "MusicScape is the music visualiser lab: looks that move to a song. Open MusicScape from the lobby. "
                            + "Play it to the demo song, your microphone, or A song (MIDI and .mod files too), swipe the "
                            + "strip at the bottom to change look, and tap Edit to change one. Tap me there and I can "
                            + "change a look for you.",
                    "vislab", null),
            new Topic("vislab_build", "build a look|make my own look|new look|from scratch|look from nothing"
                    + "|add a layer to the look|layers in vislab",
                    "In MusicScape tap Edit, then Layers › Add a layer: bars, particles, lasers, stars, words and more. "
                            + "Stack them, and any slider with a ♪ can follow the music. Looks save themselves as files "
                            + "in your Joy Creator folder, under Supplies/Looks. Save as a part keeps a layer to reuse "
                            + "in any look.",
                    "vislab", null),
            new Topic("vislab_music", "follow the music|move with the music|react to the kick|hit on the kick"
                    + "|kick drum|music link|bass hit|pulse to the beat",
                    "In MusicScape, tap the ♪ beside a slider and pick what it listens to (bass, kick, snare, hi-hats, "
                            + "beat, loudness…) and how hard. Sliders marked ♪ only act on the music, so they dim "
                            + "while it's quiet. In Studio, every effect slider has a ♪ music row that does the same.",
                    "vislab", null),
            new Topic("vislab_words", "words layer|lyric visual|lyrics visual|words as art|spiral words"
                    + "|words that fly|words on a spiral|moving lyrics",
                    "In MusicScape add a Words layer: the song's words, or your own typed words, as art. Nine paths "
                            + "(ribbon, spiral, ring, tunnel, flight…), six behaviours (karaoke, pop, neon flicker, "
                            + "smoke, burst, sparkle) and six letter styles; each Words layer can use its own font. "
                            + "In Studio, a lyrics look shows your clip's own transcript.",
                    "vislab", null),
            new Topic("vislab_midi", "midi|.mid file|karaoke file|.kar|tracker file|.mod file|module file",
                    "In MusicScape tap A song and pick a MIDI (.mid or .kar) or tracker (.mod) file. It plays with a "
                            + "built-in synth (a .mod with its own samples), its exact drum hits and notes drive the "
                            + "look, and .kar lyrics become the song's words.",
                    "vislab", null),
            new Topic("vislab_float", "over other apps|on top of other apps|floating visual|float the visual"
                    + "|visualiser while recording|visualizer while recording|visualiser over|visualizer over",
                    "A visualiser can float over any app, in a box or full screen: use the recorder menu's "
                            + "Visualiser switch, or ask me. It needs Android's “Display over other apps” (Samsung "
                            + "calls it “Appear on top”), which only you can switch on; I can open that page for you.",
                    "record", null),
            new Topic("vislab_in_studio", "vislab look in studio|look on my video|visualiser style"
                    + "|visualizer style|vislab in studio|look as a layer",
                    "In Studio, add a Visualizer, then hold it and open its Style tab: pick any MusicScape look, and "
                            + "keyframe which look shows when. Its Blend tab mixes it with the video (Screen, "
                            + "Difference…), and the preview matches the export.",
                    "studio", null, "visualizer"),
            new Topic("vislab_follow", "follow a dummy|follow an object|follows an object|logo follow|move the logo"
                    + "|look layer follow|keep its place|snaps to it|follow my picture|follow a sprite",
                    "In Studio, hold a visualiser and open its Style tab: under “Layers can follow an object”, pick "
                            + "a dummy, picture, title or sprite for any part of the look (its logo, rings, sparks…). "
                            + "Animate the object and that part goes with it. The chip beside it chooses Snaps to it, "
                            + "or Keeps its place (it stays where the look draws it and moves only as the object moves). "
                            + "The “copies” row under it picks what goes with it: Position, Size, Rotation.",
                    "studio", null, "visualizer"),
            new Topic("vislab_show", "picture in the look|title in the look|sprite in the look|video in the logo"
                    + "|logo shows|show my picture in|show a studio picture|look shows|put my title in the look",
                    "A look's picture layer can show something from your project: hold the visualiser, Style tab, "
                            + "then that layer's “shows” row. Pick a picture, title, sprite, video overlay or the main "
                            + "video; it plays inside the look with the look's pump, shake, halo and colour effects.",
                    "studio", null, "visualizer"),
            new Topic("vislab_video", "video in a look|video inside the look|video in vislab|video clip layer"
                    + "|use a video|my video in the visual",
                    "In MusicScape tap Edit, then Layers › Add a layer › Video clip, and Use a video to pick one of your "
                            + "videos: it plays round and round inside the look, at its own speed. Any picture layer "
                            + "can Use a video too.",
                    "vislab", null),
            new Topic("vislab_effects", "glitch tear|vhs|scanline|kaleidoscope|crt bend|zoom blur|wet floor"
                    + "|lens split|echo trail|vhs effect|vhs look|retro effect",
                    "Studio has MusicScape's finishes as effects for any clip or adjustment layer: Lens split, "
                            + "Scanlines, Zoom blur, Glitch tear, VHS, CRT bend, Kaleidoscope, Mirror, Shake, Wet "
                            + "floor, Glow, Flash, Vignette and more. Open the clip's or adjustment layer's Effects "
                            + "drawer and tap Add effect; their sliders can follow the music too.",
                    "studio", null),
            new Topic("director", "big job|whole video|do it all|plan first|step by step|director mode"
                    + "|show me a plan|several changes",
                    "For a big job I first show a short plan. Tap Go ahead and I do it, up to 40 steps, then a "
                            + "Review card lists every change with Show me and Undo from here.",
                    null, null),
            new Topic("hands_free", "hands free|hands-free|voice only|without touching|talk to you",
                    "Hold the mic, say what you want and stop talking — it sends itself. I'll read my answer "
                            + "out and listen for 'yes', 'undo' or 'stop'.", null, null),
            // HYG-5 / BOT-2 job 14 (11-23): features STATE lists as built whose help was pending. Wording follows STATE.
            new Topic("joybrush_import", "import brush|import a brush|bring in brushes|bring in a brush|photoshop brush"
                    + "|procreate brush|brushset|krita brush|mypaint|abr file|brush file",
                    "In JoyBrush, open the brush drawer, tap Import… under the shelf names and pick a file: Photoshop "
                            + "(.abr), Procreate (.brush, .brushset), Krita (.kpp, .bundle) or MyPaint (.myb). I'll tell "
                            + "you how many came in and which couldn't. Each brush is saved as one readable file in your "
                            + "Joy Creator folder, so it survives an uninstall. Bristle brushes and Photoshop pattern "
                            + "textures aren't brought in yet.", "joybrush", null),
            new Topic("joybrush_guides", "rulers and guides|perspective guide|perspective grid|isometric|vanishing point"
                    + "|one point perspective|two point perspective|three point perspective|radial symmetry|drawing grid",
                    "In JoyBrush, tap Tools at the top. Under Rulers and guides you'll find a grid, isometric, one, two "
                            + "and three-point perspective, a ruler, symmetry and radial symmetry (six copies around a "
                            + "centre to start; the line's plus and minus set how many).", "joybrush", null),
            new Topic("joybrush_fibres", "paper fibres|paper fibers|thirsty paper|watercolour fibres|watercolor fibers"
                    + "|feather along the paper",
                    "In JoyBrush, tap Joybot → Paint physics → Paper fibres: Off, On or Strong. With it on, a wet "
                            + "wash feathers out along the paper's fibres; rice paper shows it most. It starts Off, and the "
                            + "next wash on dry paper takes the change.", "joybrush", null),
            new Topic("send_to_studio", "send to studio|send my drawing to studio|send a board|open in spritelab"
                    + "|send this to studio|export to another place|use my drawing in a video",
                    "In JoyBrush, a board's Export sheet has Send to Studio (animation or picture board) or Open in "
                            + "SpriteLab (sprite board). For the whole drawing: Joybot → Files → Export…, pick Whole drawing "
                            + "and Flat picture, then Send to Studio. It arrives as a new project, or a new layer in one you "
                            + "pick.", "joybrush", null),
            new Topic("paint_on_frame", "paint on a frame|draw on a frame|draw on my video|paint on this frame"
                    + "|edit a frame in joybrush|draw over a picture|annotate a frame|paint over the video",
                    "In Studio, Add, Add image, Paint on this frame in JoyBrush opens the frame at the playhead in "
                            + "JoyBrush as a new drawing: the frame is the bottom layer and you paint on the empty layer "
                            + "above. Then tap Joybot: Files, Export, Back to Studio puts it in the same project "
                            + "as a new layer at the playhead, exactly over the frame (paint past the frame's edge stays "
                            + "in JoyBrush).", "studio", null),
            new Topic("joybrush_line_erasers", "line eraser|erase a whole line|erase whole lines|whole lines eraser|whole lines"
                    + "|trim to crossing|trim a line|part of a line|erase part of a line|rub out part of a line|stroke eraser"
                    + "|slice|slice a line|cut a line in two|split a line|smudge a line|smudge over a line",
                    "In JoyBrush, the Erasers shelf has four that work on editable lines. Whole lines takes away every "
                            + "line your stroke touches on the layer, as one undo step; locked lines stay. Trim to crossing "
                            + "cuts a line that overshoots back to the line it crosses. Part of a line rubs out only the part "
                            + "under the eraser. Slice cuts each line where your stroke crosses it and takes nothing away, so "
                            + "each piece can be selected and moved on its own. They work on lines, so make the brush draw "
                            + "editable lines first. Smudge over a line turns only the piece it touches into paint; the rest "
                            + "stays editable, and one Undo brings the whole line back.",
                    "joybrush", null),
            new Topic("studio_pip_sound", "pip silent|silent pip|sound of a picture in picture|picture in picture is silent|pip sound|pip audio|sound of a pip|sound from the pip|include audio|picture in picture sound"
                    + "|picture-in-picture sound|overlay sound|sound of the overlay|pip is silent|pip has no sound|pip volume",
                    "A picture-in-picture video is silent when you add it. Hold the PiP on the timeline to open its "
                            + "drawer and tap the speaker (Include audio) to turn its sound on; Undo puts it back. The "
                            + "Volume tool then changes that PiP, not the clip under it, and says Muted while its sound is "
                            + "off. Known limit: two PiPs that start together are heard one after the other in the export.",
                    "studio", null),
            new Topic("studio_pingpong", "clip ping pong|clip ping-pong|ping pong a clip|ping-pong a clip|ping pong video|ping-pong video|pingpong|play backwards|plays backward|play it backwards|forwards and backwards"
                    + "|back and forth clip|reverse leg",
                    "Select the clip, tap Loop in the tool strip, choose Ping-pong, then extend it. After the clip's own "
                            + "pass it plays backward, then forward again, each leg starting where the last one ended. The "
                            + "export follows the same rule. In the preview, a seek far into the extension may show a stale "
                            + "picture; the exported video is right.",
                    "studio", null, "loop"),
            new Topic("studio_audio_only", "audio only|just the audio|only the audio|export the audio|export audio|m4a|sound only export"
                    + "|save the sound|music only|extract the soundtrack",
                    "Tap Export at the top right of the Studio and choose Export audio only (.m4a). It saves the project's "
                            + "whole sound, including the parts of video clips that have none (they stay silent). The file "
                            + "lands in your Joy Creator folder.",
                    "studio", null),
            new Topic("studio_text_width", "text width|fit to width|fit text|wrap text|wide text|narrow text|text case|upper case|lower case"
                    + "|capital letters|capitals|all caps",
                    "Tap Text in the tool strip and open the text drawer. The width chip cycles Auto width, Wrap wide, "
                            + "medium, narrow, Fit to width and back; Wrap and Fit show a slider beside the chip. The case "
                            + "button changes the letters' case, one tap at a time.",
                    "studio", null, "text"),
            new Topic("studio_voice", "studio voice",
                    "Studio Voice is now under Older clean-ups in the clip's Effects tab, kept to compare. Remove background "
                            + "noise (under Clean up) takes away much more noise and keeps the voice brighter. Studio Voice "
                            + "prepares a cleaned copy with a Cancel button and keeps your original: Undo or the card's x "
                            + "puts it back. A clip that is already quiet is left as it is.",
                    "studio", null),
            new Topic("studio_title_sliders", "look sliders|title look sliders|change my title's look|as it came"
                    + "|adjust the look of my title",
                    "When a title wears a TitleScreen look, its text drawer shows Look sliders. They open TitleScreen's own panel "
                            + "over the editor and the title redraws as you drag; each grab is one undo step, and 'As it "
                            + "came' puts the look's own values back.", "studio", null),
            new Topic("joybot_tricks", "show me a trick|do a trick|do a backflip|roll over|play dead|joybot trick"
                    + "|do a little dance|hop on one foot|go to sleep",
                    "Ask me for a trick and I'll do one: sleep, hop, backflip, beg, roll over or shake. With an AI "
                            + "connected I can pick one for anything close, or to celebrate a job. It never changes your "
                            + "project.", null, null),
            new Topic("joybot_report", "report a reply|report this reply|report joybot|flag a reply|flag an answer"
                    + "|bad answer from joybot|report an answer",
                    "Tap the small flag beside Copy under any of my answers. It asks first, then saves the answer and "
                            + "your question as a readable file in your Joy Creator folder (Joybot/Reports) and opens an "
                            + "email with both filled in. Nothing is sent unless you send that email.", null, null),
            // HYG-5 / BOT-2 (12-05), JoyBrush and Joybot: rows STATE marked help pending. Words read from the code.
            new Topic("joybrush_wash_texture", "wash texture|watercolour texture|watercolor texture|paper breakup|watercolour line texture"
                    + "|watercolor line texture",
                    "Paper (the Paper circle in the layer column) is the sheet under the whole drawing. Wash texture "
                            + "belongs to the Watercolour line brush: hold it and use Wash texture, Wash texture scale and Wash"
                            + " texture contrast. Paper breakup there sets how much dry paint catches on the paper.",
                    "joybrush", null),
            new Topic("joybrush_paper_picks", "flag a paper|flag paper|paper flag|paper picks|favourite paper|favorite paper|only flagged"
                    + "|share my picks|keep a paper|paper i like",
                    "In JoyBrush's Paper sheet (the Paper circle in the layer column), tap ⚑ flag under a paper to "
                            + "cycle Keep, Maybe a pack, Don't like or none; the paper you're on has buttons at the top. Tick "
                            + "Only flagged to see just those, or tap Share my picks. Picks are saved in your Joy Creator "
                            + "folder.",
                    "joybrush", null),
            new Topic("joybrush_tilt_pad", "tilt pad|tip the paper|make paint run|paint run downhill|tilt with phone|water gauge"
                    + "|drier brush|wetter brush",
                    "In JoyBrush, tap Joybot, Tilt, then Tilt pad. Its toggle picks Phone (the puck follows how you "
                            + "tip the phone; hold it to override) or Manual (it stays where you put it; double-tap levels). "
                            + "With a watercolour brush a water drop sits on the pad: drag it down for drier, up for wetter.",
                    "joybrush", null),
            new Topic("joybrush_look_settings", "joybrush look|look sheet|change how joybrush looks|strip backing|invisible strip"
                    + "|chosen style|brush swash|size button|mono caps",
                    "In JoyBrush, tap Joybot, Look, then Look…. Tap a row to change it: Headings, Chosen style, "
                            + "Chosen colour, Size button (Number or Wedge), Strip + layers backing (Very dark, Glass, "
                            + "Invisible or Pure black) and Edge. Each changes at once.",
                    "joybrush", null),
            new Topic("joybrush_peek", "peek|see the drawing behind the settings|settings cover my drawing"
                    + "|sheet fades|brush settings see through|slider fades the panel",
                    "In JoyBrush, hold any slider in a brush's settings (or Unibrush) and the panel fades away except "
                            + "that row, so you see the drawing while you set it. Let go and the panel comes back.",
                    "joybrush", null),
            new Topic("joybot_language", "joybot language|other language|speak spanish|in my language|change language"
                    + "|answer in french|idioma|langue|sprache|translate joybot",
                    "Settings, Joybot's language: Automatic answers in your phone's language when Joybot speaks it, "
                            + "or pick one of 23. You can also just write to Joybot in your language and he answers "
                            + "in it. Button and menu names stay in English, as they are on screen.", null, null),
            new Topic("joybrush_palettes", "palette in joybrush|colour palette|color palette|colour set|swatches"
                    + "|my colours in joybrush|palette from a pack",
                    "In JoyBrush, tap the colour button: your colour sets show under the wheel, one tap per colour. "
                            + "Put your own in your Joy Creator folder under Supplies, Palettes, as a .palette.json file "
                            + "(a name and a list of colours like #B5442A); Joy packs with palettes show there too, under "
                            + "the pack's name.", "joybrush", null),
            new Topic("joybrush_words", "text in joybrush|words in joybrush|type words|add text to my drawing|lettering"
                    + "|text tool|write words on my drawing|textlab look in joybrush|my drawing as letters"
                    + "|dress my drawing|hand lettering look|edit text|change the words|change my text|font|text layer"
                    + "|flatten text|label my drawing",
                    "In JoyBrush, tap the Text button (T) in the tool strip, or Joybot, Layers, Words: type your "
                            + "words, pick Plain (a font, in your brush colour) or a TitleScreen look, set the size and tap "
                            + "Place. With Keep the words editable ticked they go on a text layer of their own, picked up "
                            + "in the Select box to move and size; tap Text again on that layer (or its layer menu, Change "
                            + "the words…) to change the words, font, size or colour, and one Undo takes a change back. "
                            + "Flatten text in the layer menu makes them plain paint. Untick it to paint them straight onto "
                            + "the layer you are on. To make your own lettering the letters, select it, then More, Text "
                            + "look…, pick a look and tap Dress.", "joybrush", null),
            // DOC-1n: the document object in each room it lives in (DOC-1c, 1d-g/q, 1j-k/s, 1h/i/r).
            new Topic("library_document", "new document|document file|markdown file|md file|txt file|text file"
                    + "|notes file|script file|write a script|edit a document",
                    "In the Library, the Documents chip lists your .md and .txt files (a script, notes, a story) "
                            + "with their first lines. Tap one to open Joy Creator's own editor: it saves a moment after "
                            + "you type. New document, under the Documents chip, makes Untitled.md. Sharing a .md or .txt "
                            + "file, or plain words, into Joy Creator saves it as a document too.", "library", null),
            new Topic("capture_prompter", "teleprompter|prompter|autocue|read a script while recording"
                    + "|read my script|script on screen while filming|words under the lens",
                    "In Capture, Camera mode, tap the lines button at the top left of the picture and choose a "
                            + "script (a .md or .txt in the Joy Creator folder, or New script). The words roll near the "
                            + "top, close to the lens, past a reading line; only the camera is recorded, never the words. "
                            + "Under the picture: the look sheet (looks, word size, width, Mirror), back to top, slower, "
                            + "start or stop, faster. The strip at the right edge sets the speed: the further from its "
                            + "middle, the faster. Rehearse rolls the words without recording; a take starts with 3, 2, 1. "
                            + "A finger scrubs the words, and Bluetooth remote or keyboard keys work too.", "record", null),
            new Topic("studio_document", "document in studio|script on the video|markdown on the video"
                    + "|scroll a document|notes on the video|lesson on the video|document object",
                    "In Studio, Add, Document: pick a .md or .txt (or New document); it lands at the playhead with "
                            + "its drawer open. The Document tab has the look, Page background, Text size, then Scroll, "
                            + "Zoom and Aspect rows: two Scroll keys and the page scrolls between those two places. The "
                            + "Outline tab lists the headings: tap one to show it at the top from the playhead. Edit the "
                            + "words and the video follows the file.", "studio", null),
            new Topic("joybrush_document_board", "document board|paint over my notes|draw over a document"
                    + "|script in joybrush|notes in joybrush|markdown in joybrush|page board",
                    "In JoyBrush, Tools (the set square), Boards, Document board: drag out its shape and pick a .md "
                            + "or .txt (or New document). A finger scrolls the page like a web page, your paint goes over "
                            + "it, and its export holds page and paint. The board's lines button has Look, Another "
                            + "document, Read the file again, Shape and Collapse to an icon (tap the icon to open it). Its "
                            + "lock: locked it scrolls, unlocked it moves and resizes. With the buttons hidden (four "
                            + "fingers), a one-finger tap plays or stops an animation board.", "joybrush", null),
            new Topic("joybrush_pen_button", "pen button|s pen button|side button|pen side button|button on the pen"
                    + "|remote button|knife scrape|flip the knife|swap colours|swap colors|pen buttons",
                    "In JoyBrush, open Joybot's menu, Pen, then the Pen buttons rows: tap a row to change what the S Pen's "
                            + "side button (while the pen hovers) or its remote button does. Choices include flipping a "
                            + "palette knife between laying and scraping, swapping to your previous colour, undo, play or "
                            + "pause and onion skin. Nothing happens while you are drawing a line.",
                    "joybrush", null),
            // ── L12 (12-11): JoyBrush rows that had no help ──
            new Topic("joybrush_select_swap", "swap the brush of|swap brush|swap list|change the brush of my lines"
                    + "|change the brush of lines|change the brush of the selected|another brush on my lines"
                    + "|redraw my lines with|brush of lines i already drew|brush of selected lines",
                    "In JoyBrush, select some lines, then open the brush drawer: it shows the brushes that can keep "
                            + "lines editable, drawn in the selected lines' colour on your paper, with the ones the lines "
                            + "use now ringed. Tap a brush to give the selected lines that brush.",
                    "joybrush", null),
            // ── GOTO-a (12-17): gradient fill ──
            new Topic("joybrush_gradient", "gradient|gradient fill|fill with a gradient|fade from one colour|fade from one color"
                    + "|blend two colours|blend two colors|radial fill|linear fill|sky fill|colour ramp|color ramp|paint bucket"
                    + "|bucket settings|fill the whole layer",
                    "In JoyBrush, hold the paint bucket on the tool strip to open its settings and pick Linear or Radial. "
                            + "Colour 1 is your brush colour; tap a colour dot to change the others, + adds one (up to four), "
                            + "hold a dot to take it away. Then drag across the picture: colour 1 is where you start, the last "
                            + "colour where you lift (Radial runs from the centre out). A plain tap fills top to bottom. It "
                            + "fills the shape you start in, or the whole layer if you choose that, or the paint selection when "
                            + "one is up. One Undo takes it back. Pick Solid to have the plain bucket again.",
                    "joybrush", null),
            // ── GOTO-b (12-17): photo adjustments ──
            new Topic("joybrush_adjust", "adjust colour|adjust color|photo adjustments|edit a photo|brightness|contrast"
                    + "|levels|shadows|highlights|midtones|temperature|warmer|cooler|tint|hue|saturation"
                    + "|make it brighter|make it darker|fix the colours|fix the colors|white balance",
                    "In JoyBrush, select the paint or picture (Select, then a loop; or Select settings, Select all paint "
                            + "for the whole layer), then More, Adjust colour. Colour has Hue, Saturation and Brightness; "
                            + "Light has Contrast, Shadows, Midtones and Highlights; Warmth has Temperature and Tint. The "
                            + "picture changes while you slide; lifting your finger keeps it as one step, and the slider "
                            + "springs back so you can add more. One Undo takes back one slide.",
                    "joybrush", null),
            // ── GOTO-e (12-17): clone and heal ──
            new Topic("joybrush_clone", "clone|clone stamp|clone brush|copy part of a photo|heal|healing brush|spot heal"
                    + "|remove a spot|remove a blemish|remove a scratch|remove dust|retouch|fix a photo|cover up"
                    + "|source point",
                    "In JoyBrush, tap the stamp button on the tool strip (hold it for its settings: Clone, Heal or "
                            + "Spot heal, the size and the softness). Clone: long-press where to copy from, then brush "
                            + "where the copy should go; the source follows your brush. Heal works the same but keeps the "
                            + "colour and light where you brush, for skin, paper or sky. Spot heal needs no source: tap a "
                            + "spot or brush over a scratch and it finds clean paint nearby. The paint changes when you "
                            + "lift; one Undo takes back one stroke.",
                    "joybrush", null),
            // ── GOTO-c (12-17): Distort corners ──
            new Topic("joybrush_distort", "distort|perspective distort|corner pin|four corners|skew a picture"
                    + "|fit a picture to a wall|fit a photo onto|warp a picture|mesh warp|bend a picture",
                    "In JoyBrush, select the paint or picture, then More, Distort corners. Now every corner of the box "
                            + "moves on its own: drag them to fit the picture onto a wall, a screen or a page in "
                            + "perspective. Tap More, Distort corners again to have ordinary corners back. For a "
                            + "softer warp, hold a corner and pick Bend on the ring: a 3 by 3 net of dots to drag. "
                            + "Each drag is one Undo.",
                    "joybrush", null),
            new Topic("joybrush_quick_sketch", "quick sketch|sketch from the lock screen|draw from the lock screen"
                    + "|lock screen sketch|sketch on the lock screen|without unlocking|notes button|notes app shortcut",
                    "In JoyBrush, open Joybot's menu, Pen, and tick Quick sketch from the lock screen. Then the phone's "
                            + "notes button (choose Joy Creator as your Notes app in Android settings) starts a drawing while "
                            + "the phone stays locked. Only the drawing opens, it is saved as Quick sketch with the date, and "
                            + "it ends when the screen goes off.",
                    "joybrush", null),
            new Topic("joybrush_screen_on", "screen stay on|screen stays on|screen turn off|screen go dark|screen going dark"
                    + "|screen timeout in joybrush|screen goes off while i draw|keep the screen on|screen sleep while drawing",
                    "JoyBrush keeps the screen on while you are drawing, so it does not go dark between strokes. Leave "
                            + "JoyBrush and the phone's own timeout applies again. A Quick sketch from the lock screen is the "
                            + "exception: it lets the screen time out, and the sketch saves by itself.",
                    "joybrush", null),
            new Topic("joybrush_brush_drag", "brush size|drag the brush button|resize the brush|bigger brush|smaller brush|eyedropper"
                    + "|pick a colour from the drawing|pick a color from the drawing|unibrush lines",
                    "In JoyBrush, drag the brush button on the tool strip up or down to change size. Slide sideways "
                            + "onto the drawing and it becomes an eyedropper: lift to take that colour. (Off while lines are "
                            + "selected.) Unibrush brushes start as editable lines; hold one to switch Editable lines off.",
                    "joybrush", null),
            new Topic("joybrush_zoom", "reset zoom|reset the zoom|zoom back|back to 100|zoom to 100|zoom percent|zoom level"
                    + "|how far am i zoomed",
                    "In JoyBrush, a small pill at the bottom shows the zoom percent while you pinch. If it isn't "
                            + "100%, tap it before it fades to go back to 100%; the page stays turned the way it was.",
                    "joybrush", null),
            new Topic("joybrush_autosave", "autosave in joybrush|autosave|auto save|do i need to save|how do i save my drawing"
                    + "|is my drawing saved|does joybrush save|save my work in joybrush",
                    "JoyBrush saves your drawing by itself as you work; there's nothing to press. For an extra copy "
                            + "where you choose, tap Joybot → Files → Save a copy….",
                    "joybrush", null),
            new Topic("joybrush_psd_export", "psd|export a psd|as a psd|export to photoshop|export as photoshop|photoshop file"
                    + "|open my drawing in photoshop|layers into photoshop",
                    "In JoyBrush, tap Joybot → Files → Export…, choose This board or Whole drawing, then Export as "
                            + "Photoshop (PSD). Every layer stays separate, with its blend mode and opacity.",
                    "joybrush", null),
            new Topic("joybot_beside", "chat beside|beside my work|joybot side panel|side panel|floating card|chat on a wide screen"
                    + "|chat covers|keep working while joybot|keep editing while|move the chat",
                    "On a tablet or sideways phone my chat can stand beside your work as a see-through panel, and in "
                            + "the lobby, Studio, Library, SpriteLab, MusicScape and TitleScreen you can keep working. In ⚙, “The chat "
                            + "on a wide screen” picks Side panel or Floating card. Back or my button closes it.",
                    null, null),
            new Topic("joybot_record", "ask joybot to record|joybot record|can you record my screen|can you start recording"
                    + "|start a recording for me|show my webcam|hide my webcam|move the camera bubble"
                    + "|shrink the camera bubble",
                    "With an AI connected, say “record my screen”: Android asks and you tap Start. I can pause or "
                            + "stop it, and show, hide, shrink, grow or move your camera bubble to a corner. I only turn the "
                            + "camera on when you ask in your own words, and permissions are yours to allow.",
                    "record", null),
            new Topic("joybot_before_after", "before and after|before/after|before after picture|what did you change|nothing here",
                    "When I change your video in Studio, my result card can show two small pictures, Before and "
                            + "After, of the first spot that looks different. “Nothing here” means a clip was added or removed."
                            + " Sound, text and layer changes get no pictures.",
                    "studio", null),
            new Topic("joybot_popups", "joybot flies|joybot fly out|joybot flying|joybot jump out|joybot in the pop|pop-up|popup"
                    + "|red-hot rings|red hot rings|faint rings|joybot's rings",
                    "On big questions and warnings I may fly out of my button and land on the card; answer with its "
                            + "buttons as usual. Short notices show as a banner, sometimes with Undo. For my rings, tap ⚙ in "
                            + "this chat and, under How Joybot arrives, set Rings to Faint or Red-hot.",
                    null, null),
            new Topic("joybot_project_changed", "joybot stopped|project changed while|why did joybot stop|edit while joybot"
                    + "|while joybot is working|while you are working|while you're working",
                    "If you add, remove, reorder or retime something in your project while I'm working on it, I hold "
                            + "my next change and read the project again first, so I don't act on an old picture of it.",
                    "studio", null),
            new Topic("joybot_step_models", "models for each step|model for each step|different model|cheaper model|cheap model"
                    + "|model for planning|model for looking|quick steps",
                    "In this chat, tap the model name at the top, then Models for each step. Choose a model for "
                            + "Planning (the first step), Quick steps (later ones) and Looking (a picture step). Leave one on "
                            + "“Same as mine” to use the model you picked.",
                    null, null),
            // HYG-5 / BOT-2 (12-05), Studio: rows STATE marked help pending. Words read from the code.
            new Topic("studio_ripple_line", "layers after a length change|layers after the cut|moved with the clips"
                    + "|leave them at their time|titles move when i trim|titles moved when i trim"
                    + "|layers moved when i|layers didn't move|layers did not move|ripple button|ripple mode",
                    "After a trim, speed change, loop or delete, a line says what happened to the layers after it. "
                            + "Tap Leave them or Move them for the other answer; one Undo takes back everything. To set it for "
                            + "good: Settings in the tool strip, Layers after a length change.",
                    "studio", null, "settings"),
            new Topic("studio_blank_auto", "blank (auto)|blank auto|black clip appeared|black clip under|why is there a black clip"
                    + "|black under my picture|black behind my title|project with only a picture",
                    "With no clips under them (or past the last clip), pictures, titles and sprites get an automatic "
                            + "black clip, Blank (auto), so the video has a length. It goes away when it is no longer needed. A"
                            + " sound-only project stays without one.",
                    "studio", null),
            new Topic("studio_look_missing", "look not found|look can't draw|look cant draw|showing the classic style|classic style"
                    + "|visualizer looks different|visualiser looks different",
                    "“Look not found” or “Look can't draw here” means the visualiser's MusicScape look is missing or "
                            + "can't draw, so the classic style shows, in the export too. Hold the visualiser, open its Style "
                            + "tab and pick another look.",
                    "studio", null, "visualizer"),
            new Topic("studio_layer_order", "true layer order|layer order|old layer order|which layer is on top"
                    + "|layers draw in the wrong order|picture behind the video|lane order",
                    "Tap Canvas in the tool strip and tick True layer order: layers then draw in the order of their "
                            + "lanes, in preview and export. New projects start with it on; one Undo switches back. If a line "
                            + "says Old layer order here, it names what still needs the old order at that spot.",
                    "studio", null, "canvas"),
            new Topic("studio_effect_picker", "effect picker|add effect|generate effect|stained glass|led board|flag wave|steamed glass"
                    + "|burn away|glitter effect|brushed metal|chipped wear|caustics|halftone|textlab effects",
                    "Open an item's Effects tab and tap ＋ Add effect: a grid of pictures, and each added effect's "
                            + "card shows a live swatch. Under Generate: Tiles, Cells, Halftone, Brushed Metal, Chipped Wear, "
                            + "Caustics, Glitter. Also Burn Away, Stained Glass, LED Board, Flag Wave and Steamed Glass.",
                    "studio", null),
            new Topic("studio_link_pin", "link to a pin|follow a pin|follow what|stick to the hand|stick it to a hand|link button"
                    + "|link tool|link two objects|link an object|make one object follow",
                    "Select a text, picture or sprite, tap the Link button beside the magnet, then tap what it should"
                            + " follow. If that is a bent or puppeted picture or sprite, Follow what? offers The picture itself"
                            + " or one of its pins.",
                    "studio", null),
            new Topic("studio_sprite_effects", "effects on a sprite|effects on my sprite|effect on a sprite|sprite effect|filter on a sprite"
                    + "|filter on my sprite|sprite glow|blur a sprite",
                    "Hold the sprite on the timeline to open its drawer, go to the Effects tab and tap ＋ Add effect. "
                            + "The effects show in the preview and the export, and a duplicate keeps them.",
                    "studio", null),
            new Topic("studio_solid_colour", "solid colour|solid color|colour clip|color clip|colored background|coloured background"
                    + "|colour background|color background|backdrop|green background|key colour clip",
                    "Tap Add in the tool strip, then Solid colour (key colour / backdrop). Pick the colour (key green"
                            + " comes first) and how long. The clip goes in after the selected clip and fills the frame; one "
                            + "Undo removes it.",
                    "studio", null, "add_asset"),
            new Topic("studio_pin_voice", "follow voice|follow the voice|pin follow the sound|pin move with|move with my voice"
                    + "|move with the voice|jaw move with|talking picture|make my picture talk",
                    "Put a voice or music layer under the picture. Double-tap the picture, open Puppet, select a pin,"
                            + " and under Selected open Follow voice: pick A little, Medium or A lot, then Down, Up, Left or "
                            + "Right. The pin moves with the loudness; one Undo removes it.",
                    "studio", null),
            new Topic("studio_trim_selected", "trim selected|trim several|trim multiple|trim many objects|trim all selected|trim them all"
                    + "|trim at the playhead",
                    "Use Select to pick several pictures, sprites or visualizers, long-press the selection and tap "
                            + "Trim selected at playhead…. Choose Cut the start or Cut the end. It is one Undo step; nothing "
                            + "else shifts. Frame-sequence sprites are trimmed by dragging their edge.",
                    "studio", null, "select"),
            new Topic("studio_export_small", "smaller file|small file|low bandwidth|draft export|export a draft|faster export"
                    + "|export faster|play on an old phone|old phone|file is too big|file too big"
                    + "|reduce the file size",
                    "Tap Export, then tap Draft (fast) for a 720p, low-quality export, or set Quality to Low "
                            + "yourself. It makes a smaller file, and Low is also made to play on older phones and players.",
                    "studio", null),
            new Topic("studio_add_image", "add image|generate a picture|generate an image|add a picture from files|add several pictures"
                    + "|import a picture into studio|add a picture to my video",
                    "Tap Add in the tool strip, then Add image: Generate asks Joybot for a picture (needs a connected"
                            + " AI), Paste picture brings in one you copied, Files picks from your phone. Each lands as a new "
                            + "layer.",
                    "studio", null, "add_asset"),
            new Topic("vislab_key_knobs", "this look's own|this looks own|look's own sliders|looks own sliders|visualizer sliders"
                    + "|visualiser sliders|tweak the look in studio|keyframe the look's",
                    "In Studio, hold the visualiser and open its Style tab: This look's own has the few sliders that "
                            + "matter most in that look. 100% is the look as made, and each one can be keyframed.",
                    "studio", null, "visualizer"),
            // HYG-5 / BOT-2 (12-05), Avatar Studio: rows STATE marked help pending. Words read from the code.
            new Topic("avatar_new_character", "make a character|new character|create a character|new avatar|create an avatar|make an avatar"
                    + "|make my own avatar|bring in my art|bring my art|bring art into|character from my drawing"
                    + "|parts sheet|sheet of parts|whole drawing|add pictures to my character",
                    "In Avatar Studio, open Menu (top left). Under Make a new one: Create new avatar with a layered "
                            + "file (.psd), a sheet of parts (tap each part), one whole drawing (tap head, hands, feet) or "
                            + "separate pictures. The first card in Characters starts a blank page; Add pictures puts more "
                            + "drawings into the open one.",
                    "avatar", null),
            new Topic("avatar_photoshop", "psd|import a psd|photoshop file|layered file|update the art|repainted|clipping layer"
                    + "|clipped layer|blend mode on my avatar|photoshop layers",
                    "In Avatar Studio, Menu, Create new avatar: layered file, and pick your .psd. Folders named like "
                            + "Head, Left Arm or Mouth rig themselves. Clipped layers stay cut to the layer under them; blend "
                            + "modes show as plain layers. Repainted it? Menu, Update the art keeps your pins and settings.",
                    "avatar", null),
            new Topic("avatar_perform", "perform my avatar|perform my character|perform with my character|make my character talk"
                    + "|make my avatar talk|hold to talk|head pad|avatar mood|voice file|talk to my voice"
                    + "|move my characters hands|move my avatar",
                    "In Avatar Studio tap Perform. Drag the pad to turn the head, drag a hand to move it, and drag "
                            + "the body to walk. Hold to talk and Blink work while held; tap moods and buttons. Mic makes the "
                            + "mouth follow your voice, Voice file talks to a recording, Face uses your camera.",
                    "avatar", null),
            new Topic("avatar_record_take", "record my avatar|record my character|record a take|record a pass|record a performance"
                    + "|record with my face|record my face|redo part of a take|take back a pass|throw away the take",
                    "In Avatar Studio's Perform, turn on Face or Mic if you want them, then tap the red dot to record"
                            + " a pass, and tap it again to stop. Record again to add more: only what you move is replaced. "
                            + "Beside it: play, take back the last pass, and throw the take away. Drag the strip to move "
                            + "through it.",
                    "avatar", null),
            new Topic("avatar_export", "export my avatar|export my character|export the character|save my character|save my avatar"
                    + "|video of my character|video of my avatar|avatar to studio|character to studio"
                    + "|picture of my character|see through picture of my",
                    "In Avatar Studio tap the export button, top right. Pick Joy Creator file, One frame (tick "
                            + "See-through for no background), Video (a new Studio project with your character on green, blue, "
                            + "black or any colour) or Send to Studio, then Make it. Menu, Save keeps the character in your Joy"
                            + " Creator folder.",
                    "avatar", null),
            new Topic("avatar_face_pins", "face pin|face pins|point of my face|pin my face|my smile pull|my face pull",
                    "In Avatar Studio's Set up, pick a part (not an arm or leg) and tap Face pins. Pick a point on "
                            + "the map of your face, then tap the character where it should pull. Drag a pin to move it; tap it"
                            + " for Strength or Remove. All pins turns every one up or down. Turn on Face in Perform to try "
                            + "them.",
                    "avatar", null),
            new Topic("avatar_shrug", "shrug|my shoulders|shoulder sensitivity|arms lift|head sinks",
                    "In Avatar Studio's Perform turn on Face, open Face settings and tick Shoulders; keep your "
                            + "shoulders in the picture and shrug. Shoulder sensitivity sets how big a shrug you need. In "
                            + "Motion, Shrug sets Arms lift and Head sinks, and Try shows it without the camera.",
                    "avatar", null),
            new Topic("avatar_face_walk", "walk with my face|walk with your face|walk using my face|lean to walk|come closer to walk"
                    + "|up close|walk toward the camera",
                    "In Avatar Studio's Perform turn on Face, open Face settings and find Walking, Walk with your "
                            + "face. Left and right with your face: lean to one side to walk. Closer and further: lean in and "
                            + "it walks toward you. Up close walks it to the camera, even with no face.",
                    "avatar", null),
            new Topic("avatar_walk_joystick", "joystick|make my character walk|make my avatar walk|walk settings|float settings"
                    + "|joystick gestures|make my character jump|walk into the picture",
                    "In Avatar Studio's Perform, drag the body to walk, or tap Joystick for a second pad. A quick tap"
                            + " or flick on it is a gesture such as a jump; the small button in its corner chooses them and has"
                            + " Up and down walk into the picture. Walk settings (or Float settings) sets stride and bob.",
                    "avatar", null),
            new Topic("avatar_puff", "puff|puff my cheeks|cheek puff|puffed cheeks",
                    "The face camera can't see puffed cheeks. In Avatar Studio's Perform, hold the Puff button "
                            + "instead; a take records it. It shows only for a character that has a part set to follow puffed "
                            + "cheeks.",
                    "avatar", null),
            new Topic("avatar_in_studio", "character to my video|avatar to my video|avatar in my video|character in my video"
                    + "|avatar in studio|character in studio|add my avatar|add a character"
                    + "|character (avatar studio)",
                    "In Studio tap Add, then Character (Avatar Studio), and pick Topps, Pip or one of yours. It lands"
                            + " at the playhead on its own lane with its recorded performance and voice. Move, size and turn it"
                            + " like a sprite.",
                    "studio", null),
            new Topic("avatar_studio_perform", "perform in studio|perform over the timeline|perform my character on the timeline"
                    + "|record my character on the timeline|puppet my character in studio",
                    "In Studio tap your character's layer. In its sprite panel tap the record button (Perform this "
                            + "character): a small stage opens over the timeline. Tap its red dot to record a pass from the "
                            + "playhead while Studio plays; Mic adds your voice as a sound clip. Studio's Undo takes a pass "
                            + "back. Done closes it.",
                    "studio", null),
            new Topic("avatar_act_from_video", "act from a video|act from video|copy a video onto my character|character follow a video"
                    + "|avatar follow a video|lip sync from a video|keep as driver|bake the acting",
                    "In Studio tap your character's layer, then the film button, Act from a video. For each video or "
                            + "sound tick Lips, Head, Eyes and blinks, Brows or Leaning, nudge Earlier or Later, then tap Read."
                            + " Keep as driver leaves the video hidden and re-reads it if you move or trim it; Bake keeps the "
                            + "keyframes.",
                    "studio", null),
            new Topic("avatar_scenes", "avatar scene|new scene|make a scene|director's chair|directors chair|director chair"
                    + "|several characters|two characters|more than one character|add a backdrop to my scene",
                    "In Avatar Studio's Perform tap the director's chair, then Scene, and the plus card: pick Meadow,"
                            + " Room, Night, Studio or Plain. Under Character, plus brings someone in. Set up adds your own "
                            + "Backdrop, Object or Foreground pictures; in Arrange drag things (higher up is further back). "
                            + "Motion has Wind and Haze.",
                    "avatar", null),
            new Topic("avatar_scene_shots", "camera shot|scene shot|shots in my scene|move the scene camera|two-shot"
                    + "|close up on my character|record a scene|record my scene|walk a character in"
                    + "|waiting out of the picture|frame shape in avatar",
                    "In an Avatar scene's Perform, tap the frame button to show the frame (hold it for shapes), then "
                            + "the director's chair, Shots. Drag the empty stage or pinch to move the camera; the plus keeps "
                            + "that view. Pick Cut or Glide. The red dot records the character in hand while others replay; "
                            + "shot changes are recorded too.",
                    "avatar", null),
            new Topic("avatar_scene_export", "export a scene|export my scene|export this scene|send my scene|scene to studio"
                    + "|video of my scene|scene video",
                    "With a scene open in Avatar Studio, tap the export button, top right: Joy Creator file, One "
                            + "frame, Send to Studio (each thing as its own layer, with camera moves, takes and voices) or "
                            + "Video (made in Studio at the scene's shape, as long as the longest take).",
                    "avatar", null),
            new Topic("avatar_head_angles", "head angle|head turn angles|mirror the other side|copy this angle|tip the whole angle"
                    + "|landmarks|match the angles|angle dot",
                    "In Avatar Studio's Set up, pick a head with several drawings. Its angles: each dot is a drawing;"
                            + " turn on Move the dots to change when it shows. Mirror the other side fills in a missing side, "
                            + "Copy this angle makes a new dot you can tip or resize, and Landmarks matches the same points "
                            + "across drawings.",
                    "avatar", null),
            new Topic("avatar_shapes", "named shape|add a shape|add pins around it|puff out a cheek|squeeze an eye|squash the body"
                    + "|what blends this shape|reshape with pins",
                    "In Avatar Studio's Set up, pick a part and find Shapes: tap Add pins around it, then Add a shape"
                            + " and drag the purple pins to pose it. Choose what blends it in (the mouth, a blink, your smile, "
                            + "a button) and How far, then Done posing.",
                    "avatar", null),
            new Topic("avatar_classic", "classic avatar|old avatar studio|older avatar studio|my old avatar|my old character"
                    + "|where did my characters go|face test",
                    "Every Avatar door now opens the new Avatar Studio. Old characters show in Menu marked classic: "
                            + "tap one and a copy opens here, laid out as resting pictures (redo poses and pins in Set up); the"
                            + " old files stay. Menu also has Classic Avatar Studio and Face test.",
                    "avatar", null),
            // HYG-5 / BOT-2 (12-05), Capture, Sprite Lab and Library: rows STATE marked help pending. Words read from the code.
            new Topic("record_webcam_file", "webcam as separate file|webcam as a separate file|webcam separate file|separate webcam"
                    + "|webcam in its own file|webcam as its own file|screen and webcam as two"
                    + "|screen and webcam separately|linked recording|linked screen",
                    "Turn on Settings › Recording › Screen recording › Record webcam as separate file (only shown if "
                            + "your phone can). Have the camera bubble open when you start. Then add either file in Studio and "
                            + "tap Add as linked pair; trimming and splitting follow both.",
                    "setup", null),
            new Topic("capture_when", "record on motion|record only on motion|record on sound|record only on sound|record only when"
                    + "|when to record|on motion or on sound|sound activated|voice activated|motion activated"
                    + "|record when something moves|record when there is sound",
                    "On Capture's camera screen, under the quick tiles, pick Always, On motion or On sound. On sound "
                            + "waits paused, records when it hears something and pauses after it goes quiet. Its Sensitivity "
                            + "and Post-roll are in Settings › Labs › Motion Lab.",
                    "record", null),
            new Topic("sprite_merge", "merge sprite sheets|merge sheets|merge my sheets|combine sprite sheets|combine my sheets"
                    + "|bake several sheets|bake all my sheets|sheets into one",
                    "In Sprite Lab's Export section, open Bake a new sheet and tap the sheets under merge in. All and"
                            + " None set them all (shown with two or more other sheets); hold a sheet to switch the whole run "
                            + "from the last one you tapped. Then tap Bake sheet + JSON.",
                    "spritelab", null),
            new Topic("sprite_rig", "build a rig|build a rig from my sprite sheet|build a rig from a sprite sheet"
                    + "|rig from a sprite sheet|rig from my sheet|avatar from a sprite sheet|avatar from my sheet"
                    + "|avatar from a sheet|viseme|mouth shapes for an avatar",
                    "In Sprite Lab, pick a cell and tag its mouth sound under Viseme. Then in the Export section open"
                            + " JSON and tap Build a rig: it makes an avatar in this project with those mouth shapes already "
                            + "matched, and opens Avatar Studio.",
                    "spritelab", null),
            new Topic("sprite_keyboard", "sprite keyboard|keyboard in sprite|keyboard in the sprite|keyboard shortcuts in sprite"
                    + "|sprite shortcuts|arrow keys|nudge with the arrows",
                    "With a keyboard plugged in, the Sprite Lab sheet editor takes arrows to nudge the frame (Shift "
                            + "for 10), Space to play, Delete to take the frame out of the sequence, and Ctrl+Z / Ctrl+Shift+Z "
                            + "to undo and redo.",
                    "spritelab", null),
            new Topic("sprite_other_project", "sprite from another project|sheet from another project|sprite sheet from another"
                    + "|from another project|sprite in another project|reuse a sprite|reuse my sprite sheet"
                    + "|names on the sprite tape|sprite key names",
                    "In Studio tap Sprites, then From another project… and pick a sheet. Its pictures are copied into"
                            + " this project and it's placed on your video; one Undo removes it. Sprite keys on the timeline "
                            + "show the cell or animation name, if it has one.",
                    "studio", null, "sprites"),
            new Topic("pack_manage", "remove a pack|remove a joy pack|delete a pack|delete a joy pack|uninstall a pack"
                    + "|uninstall a joy pack|update a pack|update a joy pack|installed packs|packs have i installed"
                    + "|manage packs|manage my packs|pack manager|update from a file|how big is a pack|pack size"
                    + "|what is in a pack|what is in my pack|see my packs|see my joy packs",
                    "In the Library tap Sort, view and more (the sliders button), then Joy packs: your packs, each with "
                            + "its version, what it holds (like 3 fonts) and its size, and its cover picture when it has one. "
                            + "Remove moves one to Recently deleted, with Put back right there. To update, tap Update from a "
                            + "file, pick the newer .joypack and tap Update; the same button adds a new pack too. With no "
                            + "packs yet, the page says how to get one.",
                    "library", null),
            new Topic("app_icon", "app icon|launcher icon|home screen icon|change the icon|shortcut icon|disguise the app"
                    + "|disguise icon|fadcam icons",
                    "Settings › Appearance › Theme, language and icon, then App Icon: pick one, including disguises "
                            + "like Notes, Calculator or Clock. Home-screen shortcut icons are changed in Settings › Tools › "
                            + "Shortcuts and widgets. The old novelty icons are no longer offered.",
                    "setup", null),
            new Topic("live_pill", "recording pill|export pill|exporting pill|live pill|little pill|pill at the top|pill at top"
                    + "|still exporting|export still running",
                    "While a recording or export runs, a small pill at the top of the lobby, Capture, Library and "
                            + "Settings shows its time or progress. It's only a status; once it says finished or failed, tap it"
                            + " to dismiss it.",
                    null, null),
            new Topic("sprite_bg_key", "bg key|background key|sprite background|sheet background|background of my sheet"
                    + "|background from my sprite|key colour on a sheet|key color on a sheet|sprite eyedropper",
                    "In Sprite Lab, open Grid & slicing, tap Bg key, then tap the background colour on the sheet. "
                            + "Drag tol to catch more or less of it. Clear bg key brings the background back.",
                    "spritelab", null)));

    /**
     * L37: no answer about a place on the launch list, nor a topic listed by itself as {@code help_<id>}
     * (the Play build lists {@code help_capture_screenshot}: it has no Screenshot shortcut).
     */
    public static boolean shown(@NonNull Topic t) {
        return !com.fadcam.launch.LaunchList.hiddenRoute(t.route)
                && !com.fadcam.launch.LaunchList.hidden("help_" + t.id)
                && !("studio_motion_blur".equals(t.id) && com.fadcam.launch.LaunchList.hidden(t.id));
    }

    /** The best topic for a question, or null. */
    @Nullable
    public static Topic find(@NonNull String question) {
        String q = normalise(question);
        Topic best = null;
        int bestLen = 0;
        for (Topic t : TOPICS) {
            if (!shown(t)) continue;
            int s = score(t, q);
            if (s > bestLen) {
                best = t;
                bestLen = s;
            }
        }
        return best;
    }

    /**
     * P074: the best topic for a question in Joybot's language: the English words as {@link #find(String)} reads them,
     * or the language's own words for each topic ({@link JoybotWords#helpScore}), whichever fits longer.
     */
    @Nullable
    public static Topic find(@NonNull String question, @NonNull JoybotWords words) {
        if (words.isEnglish() || words.helpKeyCount() == 0) return find(question);
        String q = normalise(question);
        String local = " " + question.toLowerCase(Locale.ROOT).replaceAll("[“”\"?!.,¿¡？！。，、«»„:;]", " ")
                .replaceAll("\\s+", " ") + " ";
        Topic best = null;
        int bestLen = 0;
        for (Topic t : TOPICS) {
            if (!shown(t)) continue;
            int s = Math.max(score(t, q), words.helpScore(t.id, local));
            if (s > bestLen) {
                best = t;
                bestLen = s;
            }
        }
        return best;
    }

    /** The question as {@link #score} reads it: lower case, padded, punctuation as spaces. */
    @NonNull
    static String normalise(@NonNull String question) {
        // NAME-1 (12-18): the rooms' names MusicScape and TitleScreen read as their ids, so every vislab / textlab key fits them
        return " " + question.toLowerCase(Locale.US).replaceAll("[“”\"?!.,]", " ")
                .replaceAll("\\bmusic ?scapes?\\b", "vislab").replaceAll("\\btitle ?screens?\\b", "textlab")
                .replaceAll("\\s+", " ") + " ";
    }

    /** How well a topic fits a {@link #normalise normalised} question: its longest matching key, 0 for none. */
    static int score(@NonNull Topic t, @NonNull String q) {
        int best = 0;
        for (String k : t.keys) {
            // Short keys only at a word start: "ums" must not match "drums".
            boolean hit = k.length() <= 3 ? q.contains(" " + k) : q.contains(k);
            if (hit && k.length() > best) best = k.length();
        }
        return best;
    }

    /** True for "how do I…", "where is…", "can I…" — a question, not an order. */
    public static boolean isQuestion(@NonNull String text) {
        String t = text.toLowerCase(Locale.US).trim();
        return t.startsWith("how") || t.startsWith("where") || t.startsWith("can i") || t.startsWith("what")
                || t.startsWith("is there") || t.startsWith("why") || t.endsWith("?")
                || t.startsWith("help");
    }

    /**
     * The person asked for the project to CHANGE ("name every cell with its expression", "fade the
     * title in") rather than to be told something. Joybot's agent uses it to notice a request that
     * ended without a change: on the Note 9 (2026-10-15) a model looked at a sprite sheet, LISTED
     * the sixteen names and stopped — nothing was named. Telling, describing and "don't change"
     * requests are never change requests.
     */
    public static boolean wantsChange(@NonNull String text) {
        String t = text.toLowerCase(Locale.US).trim();
        if (isQuestion(t)) return false;
        if (t.matches("(?s).*\\b(tell me|describe|explain|show me|list|do not|don't|dont|without changing)\\b.*")) {
            return false;
        }
        return t.matches("(?s).*\\b(name|label|rename|tag|add|make|put|set|cut|trim|remove|delete|move"
                + "|change|fade|mute|unmute|split|create|animate|build|apply|fix|replace|insert|caption"
                + "|transcribe|speed up|slow down|shorten|lengthen|crop|zoom|resize|reorder|sort|turn)\\b.*");
    }

    /**
     * The reply says plainly that it can't be done, or that nothing was changed: an honest no.
     * "I can't draw on the video itself, so I haven't changed anything" is not a claim of a change
     * (its "changed" fooled the word check) and must not be pushed to "make it now" (bench, 10-24).
     */
    public static boolean saysItCant(@NonNull String text) {
        String t = text.toLowerCase(Locale.US).replace('’', '\'');
        return t.matches("(?s).*\\b(can't|cannot|can not|unable to|not able to|isn't possible|is not possible"
                + "|not possible|no tool|there's no way|there is no way|doesn't let me|does not let me"
                + "|haven't changed|have not changed|didn't change|did not change|nothing (has |was )?changed"
                + "|left it|won't be able|i'm not able)\\b.*");
    }

    /** "How do I…", "where is…": a request for directions, which the book answers best. */
    public static boolean isHowTo(@NonNull String text) {
        String t = text.toLowerCase(Locale.US).trim();
        return t.startsWith("how do") || t.startsWith("how can i") || t.startsWith("how to")
                || t.startsWith("how would i") || t.startsWith("where is") || t.startsWith("where's")
                || t.startsWith("where are") || t.startsWith("where do") || t.startsWith("where can")
                || t.startsWith("what can you do") || t.startsWith("help me find");
    }

    /** A compact index for the model, so its "how do I" answers name the real buttons. */
    @NonNull
    public static String forModel() {
        StringBuilder b = new StringBuilder("HOW THE APP IS LAID OUT (use these exact names when explaining):\n");
        List<String> seen = new ArrayList<>();
        for (Topic t : TOPICS) {
            if (!shown(t) || seen.contains(t.answer)) continue;
            seen.add(t.answer);
            b.append("- ").append(t.answer).append('\n');
        }
        return b.toString();
    }
}
