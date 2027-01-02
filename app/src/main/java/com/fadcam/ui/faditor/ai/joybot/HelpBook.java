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

    private static final String STRIP = "the Studio's tool strip (swipe up on it to see every tool)";

    public static final List<Topic> TOPICS = Collections.unmodifiableList(java.util.Arrays.asList(
            new Topic("studio_motion_blur", "motion blur|shutter angle|shutter timing|inspect frame|show exact frame|streak|trail|long trail|"
                    + "ghost",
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
            new Topic("transcribe_ask", "stop asking to transcribe|stop asking+transcribe|asks to transcribe|ask to transcribe|asking+transcribe|transcribe+every time",
                    "Each time you add a video, the Studio asks whether to transcribe it. Tick a way of listening and tap Transcribe, "
                            + "or tick none and tap Not now. To stop the question, tick Don't ask me again there, or tap Settings in "
                            + "the tool strip and turn off Ask to transcribe new videos.",
                    "studio", null),
            new Topic("transcribe", "words people say|words+as text|speech+writing|written copy|text of what|write+what i say|talking+text|"
                    + "words i said|words+i said|what i said|what they say+text|into text|everything said|words out of my video|write down+said|"
                    + "transcri|speech to text|words of",
                    "Select a clip and tap Transcript in the Studio's tool strip (swipe up on the strip to see every "
                            + "tool). The first time, pick a speech model: Fast timing, Balanced or Best wording. It downloads "
                            + "once, then runs on the phone with no internet. Or I can do it for you.",
                    "studio", "transcribe", "transcript"),
            new Topic("captions", "spoken words+screen|burn+words|"
                    + "subtitle+on+video|caption+on+video|words at the bottom+talk|text+as spoken|text+spoken|words+while+talk|show what i say|show+words+talk|"
                    + "caption|subtitle",
                    "Captions need a transcript first: select the clip and tap Transcript in the Studio's tool strip "
                            + "(swipe up on the strip to see every tool). Then tap Captions and tap a style in its row (Pop, "
                            + "Zoom, Bounce…): that puts them on the video. The Style and Fit tabs change the look and the "
                            + "size. I can do both in one go.",
                    "studio", "captions_new", "captions"),
            // W1-P014: the sound editor.
            new Topic("sound_project", "podcast|audio only|sound only|just sound|without film|record a voiceover with no|audio project|sound project|"
                    + "record+only my voice|edit+audio file|edit+voice memo",
                    "In the lobby, tap Project in the New row, then Sound. Tap Record and talk, or Bring in a sound for one "
                            + "you have. A big close-up of it opens over the timeline, with Mark, Ums, gaps, Tidy and Words "
                            + "above it.",
                    "studio", null),
            new Topic("sound_cut", "cut a word+recording|cut out of my recording|cut+out of my recording|cut+from my recording|cut a bit of the sound|cut+sentence|remove+sentence|"
                    + "remove a word+recording|close-up|close up of the sound|cut+back in|put+cut back|bring back+cut",
                    "Select the voice or sound clip and tap Close-up in the tool strip. Hold and sweep across the bit you "
                            + "don't want (or tap Mark at each end), then tap Cut: the rest closes up. The + on the join puts "
                            + "it back, even later. Words shows the talk as text, and sweeping works there too.",
                    "studio", null),
            new Topic("sound_tidy", "tidy|clean up my recording|clean up+podcast|clean up+voiceover|all in one go+recording",
                    "Select the voice recording, tap Close-up in the tool strip, then Tidy. Tick what you want: Clean the "
                            + "voice, Trim the quiet ends, and closing the long gaps. Taking out ums is a guess, so it starts "
                            + "off. Tap Do it; one Undo takes it all back.",
                    "studio", null),
            new Topic("ums", "ums|filler words|"
                    + "um |ums|filler|uh |stutter",
                    "Open Transcript (run it first if the clip has none), then tap Clean fillers. It lists the words it "
                            + "found; tap Take out and they are skipped, and one Undo puts them back. For a voice recording, tap Close-up "
                            + "in the tool strip, then Ums, gaps. Or just ask me to cut the ums.",
                    "studio", "cut_ums", "transcript"),
            new Topic("silence", "silen|quiet part|dead air|pause|gap",
                    "Select the clip and tap Clean in the Studio's tool strip (swipe up on the strip to see every "
                            + "tool), then Detect: the quiet gaps turn yellow. Tap a yellow gap to cut it, tap it again to "
                            + "bring it back, or tap Clean again to cut them all. With a song or voice clip selected, Clean "
                            + "offers Cut gaps instead, which takes its quiet gaps out and closes them up; one Undo puts it "
                            + "back.",
                    "studio", "silences", "silence"),
            new Topic("split", "split|cut a clip|cut the clip|cut in two|chop",
                    "Move the playhead to where you want the cut and tap Split in the tool strip.",
                    "studio", null, "split"),
            new Topic("delete", "delete|remove a clip",
                    "Select the clip and tap Delete in the tool row; the gap closes up. To bring it back tap the "
                            + "Undo arrow just left of the Play button.",
                    "studio", null, "delete"),
            new Topic("duplicate", "duplicate|copy a clip|copy the clip",
                    "Select the clip and tap Duplicate in the tool strip.", "studio", null, "duplicate"),
            new Topic("speed", "speed|slow mo|slow-mo|faster|slower|timelapse|slow down|slow+clip|slow+video|slow motion",
                    "Select the clip and tap the speed button in the tool strip (it shows 1x).", "studio", null, "speed"),
            new Topic("volume", "volume|louder|quieter|mute|sound level",
                    "Select the clip and tap Sound in the tool strip for volume and mute. Or tell me, e.g. "
                            + "“make the music quieter”.", "studio", null, "mute"),
            new Topic("fixaudio", "fix audio|clean audio|noise|bad audio|clean voice",
                    "For a voice or sound clip: select it and tap Clean voice (the wand) in the Studio's tool strip "
                            + "(swipe up on the strip to see every tool). It runs Do it all: noise, room echo, hum, a good-mic "
                            + "polish and even loudness, as a new copy (Undo puts the original back). For a video's own sound: "
                            + "select the video, open its Effects tab and tap Do it all under Clean up. Hold any button there "
                            + "to read what it does.", "studio", null, "fix_audio"),
            // VOX-1 (12-17): the clean-up buttons are named by the problem they fix; these answer the same questions.
            new Topic("voice_cleanup", "remove background noise|background noise|noise from my voice|clean up voice|clean my voice|"
                    + "clean up speech|clean the voice|dialogue cleanup|dialogue clean|rain under speech|"
                    + "make my voice clearer|fan noise|traffic noise|air conditioning|hiss|noisy recording|"
                    + "remove noise|less noise|remove+noise|rid+noise|background sound",
                    "Select the clip, open its Effects tab and tap Remove background noise under Clean up. A speech "
                            + "model on the phone keeps the voice and takes away fans, traffic, hiss and room tone. You "
                            + "hear a few seconds first, Before and After; tap Apply to the whole clip to keep it, or Cancel. "
                            + "It makes a new copy: Undo or the card's x puts your original back. It can't remove other people "
                            + "talking, music or echo. For everything in one go, tap Do it all.",
                    "studio", null),
            new Topic("voice_wind", "windy|remove wind noise|wind noise|wind in my|wind on my|wind on the mic|wind from my|remove wind|remove the wind"
                    + "|rid of the wind|rid of wind|recorded outside|filmed outside|outdoor recording",
                    "Open the clip's Effects tab and tap Windy outside under Clean up. It cuts the low rumble first, then the "
                            + "speech model takes the rushing sound away and keeps the voice, then it evens the loudness. You "
                            + "hear about 5 seconds first; Apply makes the whole clip as a new copy (Undo or the card's x puts "
                            + "the original back). A gust that broke the sound up can't be repaired.",
                    "studio", null),
            new Topic("voice_echo", "room echo|echo in my voice|echoey|echoy|echo in my recording|sounds far away"
                    + "|hollow voice|sounds hollow|bathroom sound|reverb on my voice|remove reverb|remove echo|dereverb",
                    "Open the clip's Effects tab and tap Remove room echo under Clean up. It takes the background "
                            + "noise away first, then turns down the sound bouncing off the walls after each word. You hear a "
                            + "few seconds first, Before and After; tap Apply to the whole clip to keep it (Undo or the card's "
                            + "x puts the original back). It shortens echo; a big hall or church won't come out dry. Do it all "
                            + "includes it.",
                    "studio", null),
            new Topic("voice_room", "hum|buzz|mains hum|electrical hum|room ring|ringing room|ring in my voice"
                    + "|hollow sound|ground loop|hum in my recording|buzz in my recording|rid of the hum|rid of the buzz",
                    "Open the clip's Effects tab and tap Cut hum & room ring under Clean up. It listens for "
                            + "electrical hum (50 or 60 Hz) and a note the room rings at, and cuts only those; if it finds "
                            + "neither it leaves the sound alone. You hear a few seconds first; tap Apply to the whole clip to "
                            + "keep it. Do it all includes it.",
                    "studio", null),
            new Topic("voice_mic", "sound like a good mic|good mic|better mic|expensive mic|cheap mic|sound professional"
                    + "|thin voice|boxy voice|boxy sound|podcast sound|radio voice|make my voice sound better|harsh s",
                    "Open the clip's Effects tab and tap Make it sound like a good mic under Clean up: low cut, "
                            + "warmth, less box, presence, air, softer S sounds and a gentle compressor. You hear a few "
                            + "seconds first; tap Apply to the whole clip to keep it, as a new copy. Take the noise away first "
                            + "(or use Do it all, which does both in the right order). It can't invent high notes a cheap mic "
                            + "never recorded.",
                    "studio", null),
            // EQ-1, GEN-1 (12-22): the sound cards that shape and make sound.
            new Topic("sound_eq", "equaliz|sounds muddy|equalis| eq |eq card|an eq|the eq|more bass|less bass|more treble|less treble|muddy voice"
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
            new Topic("sound_stretch", "clean one part|clean a part|clean only|clean one bit|noise in one place|one noisy part|mute a part"
                    + "|mute one part|silence a part|quiet one part|make a cough quiet|cough|lorry|car went past|bleep a part",
                    "Select the sound and tap Close-up. Hold and sweep over the part, then tap Clean to take out the noise, Quiet to "
                            + "silence it, or Bleep to put a tone over it. A bar under the wave shows it; tap the bar and the same "
                            + "button to take it off. Nothing outside that part changes, and your recording is never touched.",
                    "studio", null),
            new Topic("sound_voices", "one person is quieter|someone is too quiet|two people talking|two voices|even out the voices|make the guest louder"
                    + "|volume for each person|balance the speakers|interview is uneven|who is talking|name the speakers|quiet guest|louder than the other",
                    "Select the sound, tap Close-up, then Voices. Even out by itself brings the quiet parts up to the loud ones. For a "
                            + "volume for each person, tap Say who talks and name whoever talks most; then hold and sweep over the "
                            + "others' words and tap Who. Each person then has a slider in Voices.",
                    "studio", null),
            new Topic("sound_send", "send just the sound|send the sound|only the sound|just the audio|as an mp3|as mp3|make an mp3|save as mp3|export the audio"
                    + "|export audio only|podcast file|share my recording|as a wav|podcast loudness",
                    "Select the sound, tap Close-up, then Send. Choose M4A (small, for phones and most apps), MP3 (plays anywhere) or "
                            + "WAV (nothing left out, for editing elsewhere); each says how big it will be. Then choose As it is, or Like "
                            + "a podcast, as loud as other shows. Send makes the file and asks where it should go.",
                    "studio", null),
            new Topic("voice_which", "which clean up|which clean-up|which clean up button|do it all"
                    + "|older clean-ups|older clean ups|fix audio vs|what does each clean",
                    "Clean up, in the clip's Effects tab: Do it all runs every step in order. Remove background "
                            + "noise takes noise from under the voice. Windy outside is for wind on the microphone. Remove room echo makes a voice in a bare room sound "
                            + "closer. Cut hum & room ring cuts a buzz or a ringing note. Make it sound like a good mic fixes "
                            + "a thin or boxy tone. Even out loudness only sets the level. Live voice polish is heard as you "
                            + "play and makes no copy. Hold any button to read what it does, when to use it, what it can't fix "
                            + "and which steps it runs. The earlier Studio Voice, Reduce noise and Fix audio stay under Older "
                            + "clean-ups, to compare.",
                    "studio", null),
            new Topic("text", "text|title text|words on screen|lower third",
                    "Tap Text in the tool strip. For an animated title card, ask me to make a slide.",
                    "studio", null, "text"),
            new Topic("image", "picture on top of|picture+on+video|photo+on+video|picture+top+video|image|picture|photo|logo|sticker",
                    "Tap Image in the tool strip to pick a picture from your phone, or tap Add, then Add image, for "
                            + "Generate, Paste picture or Files. It lands over your video at the playhead: drag it in the "
                            + "picture to place it, pull a corner to resize it. I can also make a picture for you.",
                    "studio", "picture", "sticker"),
            new Topic("add", "add a clip|add video|add audio|voiceover|voice over|black clip|import",
                    "Tap Add in the tool strip: Video clip, Add image, Black clip, Solid colour, Video overlay (PiP), "
                            + "Music or sound, Record voiceover, AI slide and more, all on one screen. From another app, Share → Joy Creator saves "
                            + "the file in your Joy Creator folder and offers to add it to the open project.",
                    "studio", null, "add_asset"),
            new Topic("transitions", "transition|crossfade|wipe",
                    "Tap Transitions in the tool row, then tap a card (Crossfade, Fade to black, Wipe...) to put it "
                            + "at the nearest seam, or drag it onto a cut. You need at least two video clips. Or I can put a "
                            + "gentle crossfade on every cut.",
                    "studio", "transitions", "transitions"),
            new Topic("visualizer", "visuali|waveform|spectrum|bars that move|audio bars",
                    "Select a clip and tap Visualizer in the tool row (swipe up on the row to see every tool). On a "
                            + "music project I can add one for you.",
                    "studio", "visualizer", "visualizer"),
            new Topic("crop", "crop|16:9|aspect",
                    "Crop cuts one clip's picture and leaves the film as it is; Film shape changes the whole film's shape (9:16, 16:9, square…) and shows its size in pixels. "
                            + "Both are in the tool strip.", "studio", null, "crop"),
            new Topic("rotate", "rotate|flip|mirror",
                    "Rotate and Flip are in the tool strip.", "studio", null, "rotate"),
            new Topic("opacity", "opacity|transparen|see through|fade a clip",
                    "Opacity is in the tool strip.", "studio", null, "opacity"),
            new Topic("effects", "filter|color|colour|effect|fx|adjust|grade|blur",
                    "Filter is in the tool strip. Adjust opens the effects for whatever is selected. For a layer "
                            + "that grades everything below it, tap Add, then FX adjustment layer.",
                    "studio", null, "filter"),
            new Topic("snapping", "snapping|snap setting|snaps|magnet|gentle|strong pull|stop snapping|won't line up",
                    "Hold the magnet by the play button for Snapping. Snap is the magnet itself. Timeline edges: moving "
                            + "or trimming catches the playhead and other items' edges. Beats: edges catch the beats in "
                            + "your music. Canvas centre and edges: dragged objects catch them, with a guide line. Other "
                            + "objects: they line up with each other. Rotation: turning catches whole angles. Gentle, "
                            + "Normal and Strong set how hard each one pulls.",
                    "studio", null),
            new Topic("beats", "beat|rhythm|on the beat",
                    "Select a music or sound clip and tap Beats in the tool row (swipe up on the row to see every "
                            + "tool). It finds the beat of the music.", "studio", null, "beats"),
            new Topic("loop", "loop|repeat",
                    "Select the clip and tap Loop in the tool strip.", "studio", null, "loop"),
            new Topic("keyframes", "keyframe|animate|move over time|motion",
                    "Settings that can move over time show a ◆: move the playhead, tap ◆ to pin "
                            + "the value there, then pin another value at a different time.",
                    "studio", null),
            new Topic("slides", "slide|title card|intro card|chapter card|credits|end card",
                    "I can make an animated slide: title, chapter, quote, list or credits, in five moods. "
                            + "Or use Add → AI slide. A slide can use a picture from the web if you ask for one; save a copy and it works without internet.",
                    "studio", "slide"),
            new Topic("export", "mp4|editing+save it|editing+save|done editing|"
                    + "export+video|save+movie|save+film|save+finished|make the file|get the video out|render+out|export quality|export+resolution|"
                    + "export|save the video|render|share the video|post|upload|finished video|save my video|"
                    + "save+video|download my video|finish+video|export my video",
                    "Tap the Export icon at the top right of the Studio, next to me (on a wide or sideways screen it "
                            + "is at the end of the play row). Then tap Export now. The video lands in your Joy Creator "
                            + "folder; find it in the Library.", "studio", null),
            new Topic("export_safety", "cancel an export|cancel the export|stop an export|stop the export"
                    + "|export stuck|export is stuck|export failed|export went wrong|export overwrote|export replaced"
                    + "|same name as|not enough space to export|too full to export",
                    "While a video exports, Cancel stops it and leaves no half-made file. If the phone is clearly too "
                            + "full, you're told before it starts. Exporting again under the same name keeps the first "
                            + "file and saves the new one as “name 2”. If copying into your Joy Creator folder fails, "
                            + "the message says where the finished file is.", "studio", null),
            new Topic("studio_marks", "bookmark|timeline mark|drop a mark|add a mark|marker|marks and regions"
                    + "|marks & regions|a region|regions|in and out point|in point|out point"
                    + "|loop a part|loop a region|loop part of|export a region|export just part|export part of"
                    + "|export only part",
                    "In the Studio, tap the playhead time on the timeline to drop a bookmark in the last colour you "
                            + "used; hold it for the Marks drawer. Tap a colour there to drop one without stopping the "
                            + "film. Each shows as a dot along the top of the mini-map: tap a dot to go to it. Tap a "
                            + "bookmark's colour to change it, or its pencil to rename it. The Regions tab has Set In "
                            + "and Set Out, Loop, and Export for just those parts (video or sound only). Every change "
                            + "is one Undo. Or ask me to drop a mark where the playhead is.", "studio", null),
            new Topic("studio_title_rename", "project title|title at the top|rename this project|rename the project here"
                    + "|change the project name|rename it in the studio|rename in the studio",
                    "Tap the project's title at the top of the Studio: Rename project opens at once (holding it works "
                            + "too).", "studio", null),
            new Topic("studio_arrange_tools", "arrange the tools|arrange my tools|rearrange the tools|rearrange tools|reorder the tools"
                    + "|reorder tools|move a tool|move the tools|pin a tool|pin my tool|tool order|tools in a different order",
                    "Tap Edit at the end of the Studio's tool row. Hold a tool and drag it to a new place, or drag "
                            + "it past the bar to pin it. Tap Done when you're finished. Pinned tools stay where you put them "
                            + "on the left; the rest follow in the order you used them last.",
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
                    "Hold any brush in the drawer to open its editor. Every brush has the same look: a live test "
                            + "stroke on your paper, then one pen row with the pen monitor, the brush's footprint at three "
                            + "tilts and separate Pressure and Tilt curves, then every slider with words and a small picture "
                            + "at each end. Unibrush shows its A and B shapes inside the pen monitor: tap one to reshape it "
                            + "and set its options just under. The small grey corner button makes the monitor big. Changes "
                            + "apply as you make them, and the ✓ closes the editor.",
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
                    + "|save a copy of my drawing",
                    "In JoyBrush the menu is in my chat: tap Joybot, top right (there is no ⋯ button now). Tiles: Brush, Fingers "
                            + "and pen, Tilt, Paint physics, Files, Layers, Screen and Look; tap one for its rows. Files has Share a "
                            + "picture…, Save a copy…, Open… (comes in as a new drawing) and Export…. Smoothing is under Fingers and pen. "
                            + "Once a drawing has some, Earlier versions… sits under the tiles.", "joybrush", null),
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
                    "In the transcript, hold a word and drag across to strike it. Playback and the export then jump "
                            + "over it, picture and every sound together. The word stays on the timeline, darkened, with a "
                            + "small black mark where the jump happens; tap the word, or strike it again, to bring it back. "
                            + "For quiet gaps, tap Clean, then Detect, and tap the yellow gaps on the timeline.", "studio", null),
            new Topic("studio_tablet_drawers", "tablet drawer|drawer on a tablet|editing desk|tall column|wide screen drawer"
                    + "|drawer beside the picture|left hand drawers|left-hand drawers|second drawer",
                    "On a screen 600 dp or wider, an object's drawer can stand beside the picture instead of "
                            + "covering it. The drawer's header has one button: tap it to cycle drop-down, beside the picture, "
                            + "or a tall column. In the Studio's Settings, Drawers on wide screens, Tall column, Left-hand "
                            + "drawers and Second drawer other side set it for good, or tell me, \u201cdrawers beside\u201d or "
                            + "\u201cleft-handed drawers\u201d. A phone held upright keeps the old drawer.", "studio", null),
            new Topic("studio_editor_settings", "editor settings|studio settings|what is in editor settings",
                    "Settings, on the Studio's tool strip, is one line per setting; hold a line, or rest a pen on it, to "
                            + "read what it does. You can also just tell me, \u201cturn the safe zone off\u201d or "
                            + "\u201cdrawers more see-through\u201d, and Undo is on my answer.", "studio", null),
            new Topic("studio_preview_in_step", "preview in step|preview out of step|preview out of sync|sounds missing in the preview"
                    + "|sound missing in the preview|preview skips sounds|sound drifts in the preview",
                    "Preview in step, in the Studio's Settings, plays all your sounds as one mix that stays with the film. "
                            + "Automatic uses it when a project has more than 16 pieces of sound, or when the phone runs out "
                            + "of room for them. On uses it always; Off plays each piece by itself, as before. With dissolves "
                            + "and only a few sounds, Off can sound better. Your exported file is the same whichever you "
                            + "choose. Or tell me, \u201cpreview in step on\u201d.", "studio", null),
            new Topic("undo", "undo|go back|mistake|redo|history|undo a mistake|undo+mistake|go back a step|made a mistake",
                    "In the Studio, the Undo arrow is just left of the Play button; Redo is on its right. Hold Undo "
                            + "to see the history and jump back several steps. My steps have my face on them; yours don't. "
                            + "You can also tell me “undo that”; if the last change is yours, I say what it is and ask first.", "studio", null),
            new Topic("sprites", "sprite|spritelab|sprite sheet|walk cycle|character animation",
                    "Sprite Lab cuts a sprite sheet into named cells and animations. Open it from the lobby, or "
                            + "tap Sprites in the Studio's tool strip to place one on your video.", "spritelab", null, "sprites"),
            new Topic("joybrush", "joybrush|joy brush|draw|paint|sketch|illustrat|brush",
                    "JoyBrush is the painting and animation wing. Open it from the lobby's JoyBrush room, "
                            + "and your drawings open from its library.", "joybrush", null),
            new Topic("avatar", "avatar|puppet|vtuber|face track|lip sync"
                    + "|how does avatar studio work|how do i use avatar studio|avatar studio walkthrough",
                    "Open Avatar from the lobby; Topps opens ready to play. Menu, top left, has a Create new avatar "
                            + "card, then your own characters, then the ready-made ones: Topps, Puddle, Stripes, Bolt, Bramble "
                            + "and Pip. The stages: Set up (parts and pins), Arrange (how it looks), Motion (how it moves), "
                            + "Perform (play and record). The export button, top right, shares it, makes a video or sends it "
                            + "to Studio.", "avatar", null),
            new Topic("record", "record|screen record|camera|film|capture",
                    "Capture records your camera, your screen or just your sound. Open Capture from the lobby, pick "
                            + "Camera, Screen or Audio at the top, and tap the big round button. Recordings land in the "
                            + "Library.",
                    "record", null),
            new Topic("library", "library|recordings|my videos|find my|where are my|where are my videos|videos saved|where+videos|"
                    + "where+video+saved|recording go|where+recording|find+video|find+recording|lost my video|"
                    + "where did it save|where does it save",
                    "Your recordings, exports, drawings and pictures are all in the Library (open it from the "
                            + "lobby). The chips across the top pick a kind, like Recordings. They are also files in your Joy "
                            + "Creator folder. To edit a recording, hold it and tap Open in Studio.",
                    "library", null),
            new Topic("share", "share to|share in|from chatgpt|from gemini|from another app|from gallery",
                    "In any app, tap Share, then Joy Creator. I save it in your Joy Creator folder first. If a "
                            + "project is open I then offer an Add to button that drops it at the playhead; with no project "
                            + "open I offer Start a project with it.", null, null),
            new Topic("backup", "back up|backup|restore|new phone|lost phone|broken phone|another phone|another device|"
                    + "move my work|send a project|send to my tablet|back up my|new device|change phones|move+phone|"
                    + "copy of everything",
                    "Settings › Folder and storage › Back up and restore. Back up now makes one file with everything "
                            + "in your Joy Creator folder; save it to an SD card, a USB drive or Google Drive, OneDrive or "
                            + "Dropbox. On a new phone, install Joy Creator, choose a folder, then Restore from a backup and "
                            + "pick that file: it brings back what is missing and never replaces your files. To send one "
                            + "project or drawing to another device, hold it in the Library and tap Share.", null, null),
            new Topic("syncfolder", "syncthing|sync my|sync the|sync between|sync two|synced folder|same folder on|shared folder|"
                    + "phone and tablet|phone and my tablet|both my phones|both devices|conflict|other device",
                    "Yes: let a sync app (Syncthing, FolderSync) keep your Joy Creator folder the same on both, "
                            + "and choose it on each in Settings › Folder and storage. Work you did on one shows up on the other when you open "
                            + "the lobby. If you changed the same project or drawing on both, you keep both: the other one is "
                            + "beside it with “other device” in its name. Let the sync finish before you switch.", null, null),
            new Topic("folder", "folder|storage|where are my files|sd card",
                    "Your Joy Creator folder is a folder you chose, and your projects, drawings, recordings and "
                            + "exports are ordinary files in it, so nothing there is lost if the app is uninstalled. "
                            + "(Recordings made before you chose a folder stay inside the app.) Change it in Settings › Folder "
                            + "and storage › Joy Creator folder.", "setup", null),
            new Topic("space", "free up|free some|free space|how much space|space left|clear cache|clear the cache"
                            + "|storage full|out of space|takes room|biggest files|room on",
                    "Settings › Films and space shows how much film still fits and what takes the room. On the same page: Empty the "
                            + "Trash, Clear previews, and Films no project uses, which can go to Trash.",
                    "space", null),
            new Topic("trash", "trash|deleted|bin|recover",
                    "Hold the Joy Creator logo at the top of the lobby to open Trash, where things you deleted wait "
                            + "30 days before they go for good. The Library's sliders button, then Trash, opens the same place.", "trash", null),
            new Topic("ai", "api key|key|openrouter|model|ai setting|connect|free ai|need an ai key|ai key|need a key",
                    "Say “connect an AI” and I'll walk you through it, step by step (there's a free one). "
                            + "Or tap ⚙ at the top of this chat: paste an OpenRouter key (the free model costs nothing), "
                            + "or the address of any OpenAI-compatible service. More than one subscription? Tap the "
                            + "model name at the top → Add another AI account, then switch between them there.", null, null),
            new Topic("bridge", "claude code|codex|opencode|hermes|mcp|my computer|from my computer|"
                    + "computer's ai|bridge|my pc|my mac|my laptop",
                    "Claude Code, Codex or any AI app that speaks MCP can use my tools from your computer: your "
                            + "video, MusicScape, JoyBrush. Say “connect an AI”, pick Claude or ChatGPT, tap Connect my "
                            + "computer, then Open the door, and say the words it shows to Claude Code or Codex. Your phone "
                            + "and computer talk over your own Wi-Fi (or a USB cable); nothing goes through us. Locked things "
                            + "stay locked, deletes wait for your tap here, and each burst of changes is one Undo. To talk to "
                            + "OpenCode or Hermes on your computer from this chat, say “talk to OpenCode” (over a USB cable for now, not Wi-Fi): I pass your words "
                            + "on and bring its answers back. Claude Code and Codex can't be talked to from here yet; Claude "
                            + "Code's own Remote Control works from the Claude app.", "bridge", null),
            new Topic("joybot", "what can you do|who are you|help me|what do you do|what can joybot do",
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
                    "Tap Export, then under Range pick Whole project, Playhead to end, Start to playhead, one chip "
                            + "per region you marked (it reads Region: and the region's name), or Custom. Custom has From and "
                            + "To boxes: type a time like 0:12.500 or just seconds like 12.5. Under them it says “Exports” and "
                            + "the length it will make, and tells you in plain words if To is not after From or the range is "
                            + "outside the project.",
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
                            + "|record the screen in landscape|record the screen sideways|screen recording turn with|recording turn with my phone|camera bubble turned|bubble turned|follow the screen|rotation of the recording",
                    "Screen recording follows how you hold the phone: a recording is saved the way your screen was for "
                            + "most of it, whole, with nothing to set. The picture on top of Settings › Recording › "
                            + "Screen recording shows what you will get. Your camera bubble turns with it. Turning the phone in the middle of a take does not "
                            + "resize it.",
                    "record", null),
            new Topic("capture_tablet", "capture looks stretched|capture is stretched|capture stretched|stretched on my tablet"
                            + "|capture on a tablet|capture on my tablet|capture too wide|capture wide screen",
                    "When Capture is wider than it is tall (a tablet, or a phone turned sideways), the picture "
                            + "stands on the left and the buttons in a column on the right. Held upright, the picture is on "
                            + "top with the buttons under it.", "record", null),
            new Topic("avatar_eyelids", "add eyelids|eyelids|eyelid|eye lids|blink with lids|blink with the lids|closing the lids"
                            + "|character blink|make my character blink|avatar blink",
                    "In the Avatar room's Set up, take an eye in hand (tap it, or open the head and tap Eyes) and "
                            + "tap Add eyelids: Invisible (the lid just closes over the eye) or Drawn. Tilt reach and Cheek "
                            + "reach set how far they go, Blink by closing the lids makes the character blink with them, a "
                            + "chip tilts one eye the other way, and Remove eyelids takes them off.",
                    "avatar", null),
            new Topic("avatar_limbs", "flip the elbow|flip elbow|flip the knee|elbow on my avatar|avatar arm|avatar leg"
                            + "|this leg walks|copy this arm|copy this leg|move the whole arm|resting pose|bend to reach"
                            + "|like a hose|at the elbow|mend its pins|avatar limb|arm drawings|leg drawings|hand holds"
                            + "|in its hand|on its foot",
                    "Tap an arm or a leg in the Avatar room. Set up: step through its numbered drawings with ‹ ›, "
                            + "choose the Resting pose, Flip elbow or Flip knee, Copy this arm or leg, Move the whole arm, or "
                            + "set In its hand / On its foot. Motion: pick At the elbow or Like a hose (that one adds Wobble "
                            + "and Thickness), then Stretch, Bend to reach and Step timing; turn on This leg walks for "
                            + "walking, and tap Mend its pins if a pin went wrong. Pins are Shoulder, Elbow and Hand, or Hip, "
                            + "Knee and Foot; tick Foot bar for Heel and Toe.",
                    "avatar", null),
            new Topic("avatar_arrange", "arm behind the body|arm behind|in front or behind|behind the body|half and half"
                            + "|hand comes in front|comes in front from|show only inside|hide where|mask on an avatar|avatar mask|masks on an avatar|what are masks"
                            + "|carried by|loose wrist|turns with it|always in front|its looks|make this its usual look"
                            + "|change its picture|mirror a part|mirror this part",
                    "In the Avatar room, tap a part. Arrange: a limb drawing can sit In front, Behind or Half and "
                            + "half (and you choose where it Changes over); a hand that swings round can come in front from a "
                            + "chosen point; Masks use Show only inside or Hide where, drawn or invisible; Mirror flips the "
                            + "part left to right. Set up: Carried by lets a part turn with another, hang as a Loose wrist, or "
                            + "stay Always in front; Its looks keeps several pictures, and Change its picture swaps one.",
                    "avatar", null),
            new Topic("avatar_colour_sets", "colour sets|color sets|colour set|another colour for my character"
                            + "|another colour on an avatar|give my character another colour|recolour my character|recolor my character"
                            + "|recolour the avatar|different colour|different colours for my avatar|more colour|from a picture or by hand",
                    "In the Avatar room's Set up, take any part in hand and find Colour sets: one character can wear "
                            + "another set of colours. Make a set with From a picture… (it pairs the main colours, biggest to "
                            + "biggest) or Add by hand, then rename or remove it. For each colour choose what it Becomes, how "
                            + "far it Reaches, More colour or Lighter, and How it arrives; slide See it to preview. Its button "
                            + "is in Perform. Keeps its own colours leaves one part out.",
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
                            + "Frames saves numbered PNGs into a new folder in the project each time. Pictures keep their "
                            + "order and detail; if memory forced a smaller size, the message says so.",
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
                    "Select two or more pictures, sprites or sounds, long-press, and tap Fade selected…. Pick Fade "
                            + "in, Fade out or Fade in and out, then a length (none up to 2 seconds). It is one Undo step, and "
                            + "a fade never runs past half an object's length.",
                    "studio", null),
            new Topic("sprite_name_from_clips", "name my sprite cells from the clips|name the cells from the clips|name cells from clips|name from clips"
                            + "|copy cell names|copy names to another sheet|copy the names to|copy names to other sheets|copy names to",
                    "In Sprite Lab, Slice tab, beside Name many: Name from clips names each cell after its clip (Walk 1,"
                            + " Walk 2\u2026) and never overwrites a name you typed. Copy names to\u2026 sends the names to another"
                            + " sheet, and shows an Undo.",
                    "spritelab", null),
            new Topic("ai_apps", "ai apps buttons|ai apps button|the ai apps|keep a button in joybot|open chatgpt from joybot|open gemini from joybot"
                            + "|open claude from joybot|buttons for chatgpt|launch chatgpt|launch an ai app|ai app launcher|button for chatgpt",
                    "In the Joybot chat, the AI apps button in the header lists the buttons you keep (ChatGPT, "
                            + "Gemini, Claude, OpenArt, Copilot, or your own web address from Add your own). Apps you haven't "
                            + "kept are in the list too: tap one and it becomes a button and opens. Tap a button: what you "
                            + "typed in the chat box is copied with the project's size, shape and “No watermark.”, then the "
                            + "app opens (or the browser if it is not installed). When you first share something in from one "
                            + "of those apps, the save card offers “Keep a ChatGPT button in Joybot” (or Gemini, Claude…); "
                            + "nothing is kept unless you tap.",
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
                    "In Studio, hold your finger on the playhead time on the timeline (a plain tap drops a bookmark) "
                            + "to open the Marks drawer, then tap Loud moments in the sound: a list of the loudest bangs, claps "
                            + "and shouts in your clips, each with a small picture, the best ones ticked. Add marks drops them "
                            + "as “Loud 0:42” in one Undo step. Nothing is added unless you tap.",
                    "studio", null),
            new Topic("chapters_from_bookmarks", "chapters from my bookmarks|chapters from bookmarks|bookmarks into regions|bookmarks to regions"
                            + "|turn my bookmarks into|bookmarks into chapters|chapters from my marks",
                    "In Studio, hold your finger on the playhead time on the timeline (a plain tap drops a bookmark) "
                            + "to open the Marks drawer, then tap Regions and Chapters from my bookmarks: each bookmark starts a region "
                            + "that runs to the next one (an Intro before the first, the last one to the end). It is one Undo "
                            + "step, your existing regions are left alone, and the new ones show on the Regions tab and as "
                            + "bands on the ruler.",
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
                    "Round buttons stand along the right edge of the Avatar room's stage; hold one for its name. "
                            + "Onion skin (the layers button, in Set up and Arrange) draws the part's other drawings faintly "
                            + "behind the one in hand, so you can line them up. Hold this pose (the pause button, in Motion "
                            + "and Perform) freezes the living pose so you can mend a pin against it; the Held pose chip lets "
                            + "it go. It is not kept when you leave the room.",
                    "avatar", null),
            new Topic("double_tap_drawer", "double tap close|double tap closes|double tap to close|double-tap closes|double tap the object|double tap a drawer"
                            + "|double tap an object|close a drawer by double|close the drawer by double|tap twice to close",
                    "In Studio, double-tap an object to open its drawer, and double-tap the same object again to "
                            + "close it. This works for text, pictures, captions, sprites, visualizers and adjustments. Sound "
                            + "has its own open and close button, and on the timeline a picture-in-picture does too.",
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
                    "In the Avatar room's Motion card, take a part in hand, find Stream and tick Send it out as a "
                            + "stream of copies: hover rings, bubbles, sparks or steam. How many sets how many are in the air "
                            + "at once, Each lasts how long one lives, Drifts up / down which way it floats, and Starts at "
                            + "size and Ends at size how it grows or shrinks. Fades out over and Turns as it goes finish the "
                            + "look.",
                    "avatar", null),
            new Topic("avatar_stance_pictures", "stance button picture|picture on a stance|picture on my stance|picture on my stance button|stance button|new stance sheet|a new stance|add a stance|name this stance",
                    "Stances are in Arrange, each button with a picture of its stance. Tap + New and pick a starting "
                            + "point (Sitting, Crouch, Lying down, a blank one…), then place the parts for it. Rename, Copy "
                            + "and Remove are on the stance's own card. A stance is kept with the character.",
                    "avatar", null),
            new Topic("avatar_turn_round", "turn right round|turn my avatar right round|turn my avatar round|turn round|turn the whole character|turn my avatar round|turn my character round|turn pads|turn slider",
                    "In Set up, take a part in hand, find Round shape, tick It turns like a round thing, then It can "
                            + "be turned right round. Perform then has a Turn right round slider that spins the whole "
                            + "character to its side and back. The ready-made characters aren't set up for it.",
                    "avatar", null),
            new Topic("avatar_show_off", "show-off loop|show off loop|show off|the character performs by itself|voice meter|mouth meter|how open the mouth",
                    "In the Avatar room's Perform stage, Show-off loop makes the character perform by itself: it looks around,"
                            + " tilts, sways and talks. The voice meter shows how open the mouth is now. Anything you hold is yours.",
                    "avatar", null),

            // ── Wing help (G3, 2026-10-15): every answer names a control confirmed in the code or strings ──
            new Topic("sprite_open", "open sprite|sprite lab|new sprite sheet|make a sprite sheet",
                    "Open the Sprite Lab room from the lobby. It opens your last sheet; with none yet, tap Pick a picture, "
                            + "or Try this one to play with an example. Or in the Studio, tap Sprites in the tool strip, then + New sprite "
                            + "sheet. New always starts another one: pick a picture, GIF or video.",
                    "spritelab", null, "sprites"),
            new Topic("sprite_slice", "slice my sprite sheet|slice a sprite sheet|slice the sprite sheet|slice the sheet"
                            + "|slice my sheet|slice|cut up the sheet|cut the sheet|split the sheet|sprite grid"
                            + "|grid on the sheet|find the grid|detect the grid|set the grid",
                    "In Sprite Lab, the Slice tab (first icon at the top) has Grid & slicing. Tap Detect to find the "
                            + "grid. If it guesses wrong, drag or tap the cols and rows pills to set them. Under drag, choose "
                            + "Pan, Pivot, Swap or Ripple to move cells.",
                    "spritelab", null),
            new Topic("sprite_names", "name the cells in|name cells in|name the cells|name cells|name each cell"
                            + "|name the cell|label the cells|label each cell|cell names|name the frames|expression",
                    "In Sprite Lab, on the Slice tab, tap Name many… to name cells one after another. To name just "
                            + "one, tap that cell, then type in its Cell name box.",
                    "spritelab", null),
            new Topic("sprite_animation", "make a sprite animation|sprite animation|animate the sprite"
                            + "|animate a sprite|save an animation|sequence of frames|play the frames",
                    "In Sprite Lab, tap cells on the sheet in the order you want them; they line up in the strip. "
                            + "Tap a frame there, then Hold + or Hold − to make it last longer or shorter. Press the play "
                            + "button to watch it. On the Play tab, tap Save clip and name it to keep the animation. Careful: "
                            + "Play all plays every cell and replaces your order.",
                    "spritelab", null),
            new Topic("sprite_onion", "onion skin on|onion on my sprite|onion on the sprite|onion on a sprite"
                            + "|onion skin|onion|ghost the frames|ghost frames|tracing paper|see the frame before",
                    "In Sprite Lab, open the Play tab. In the bar under the preview, tap the Onion skin button (hold "
                            + "it for its name) to see faint frames before and after the current one. Drag the two number "
                            + "pills up or down to choose how many ghosts (0 to 6), and tap a pill to pick its colour.",
                    "spritelab", null),
            new Topic("sprite_bake", "bake a clean sprite sheet|bake a sprite sheet|bake my sprite sheet"
                            + "|bake the sprite sheet|bake a clean sheet|bake a new sheet|bake the sheet|bake|clean sheet"
                            + "|flatten the sheet",
                    "In Sprite Lab, open Bake a new sheet and pick Fit to art, Keep cell size or Fill. Choose PNG or "
                            + "JPG, then tap Bake sheet + JSON. The original sheet is never changed.",
                    "spritelab", null),
            new Topic("sprite_export", "sprite json|export a sprite|export the sprite|export sprite|export my sprite"
                            + "|sprite file|sidecar|save the sprite",
                    "In Sprite Lab, open the Out tab and tap Write .sprite.json. The file is saved next to the sheet "
                            + "image, and the JSON shows further down with a Copy button.",
                    "spritelab", null),
            new Topic("sprite_place", "place a sprite|place the sprite|place my sprite|put a sprite|put the sprite"
                            + "|sprite on my video|sprite on the video|sprite onto",
                    "Tap Sprites in the Studio's tool strip, pick your sheet, and tap Place on video. "
                            + "Then drag the sprite on the preview.", "studio", null, "sprites"),
            new Topic("joybrush_open", "open a drawing|open my drawing|my drawings|drawing library|saved drawing"
                            + "|open joy brush|open joybrush",
                    "Open JoyBrush from the lobby: the big picture (Carry on) opens your last drawing, and the "
                            + "Drawings row under it has the rest, newest first. Tap one to open it. Your drawings also sit in "
                            + "your Joy Creator folder, and the Library shows them under Drawings.", "joybrush", null),
            new Topic("record_screen", "capture+phone+display|capture+phone+video|filming+display|film my screen|film+screen|tutorial+phone|record+display|"
                    + "screen recording|record my screen|record the screen|record a screen|record my phone|"
                    + "screen recorder|record+screen",
                    "Open Capture from the lobby, pick Screen at the top, then tap the big round button. Android "
                            + "asks first; say yes. Stop it with the same button or from the notification.", "record", null),
            // The floating recorder's switch and asking once (12-23): LobbyFragment.toggleOverlay, fragment_settings_screen_recording
            new Topic("record_floating", "floating+top bar|floating thing|thing that floats|"
                    + "floating recorder|floating record|floating button|floating menu|floating toolbar|floating bubble"
                    + "|record bubble|recorder bubble|recording bubble|overlay switch|overlay button|floats over|hover widget"
                    + "|record+other apps|recorder+other apps|record+on top of|recorder+on top of|record+over other|record+over my"
                    + "|button+other apps|button+over other|bubble+other apps|switch+bubble|switch+overlay|record+while in"
                    + "|record a game|record my game|record gameplay|quick settings|record from another app|record in another app",
                    "The floating recorder is a small button that stays on top of every app, so you can record from anywhere. "
                            + "Tap the dot and arrow at the top of the lobby, beside the search, to switch it on; it turns "
                            + "cyan, and another tap puts it away. The Capture room's Overlay button does the same. The first time, "
                            + "Android asks to let Joy Creator show over other apps. You can also add the Floating recorder "
                            + "tile to Android's quick settings.",
                    null, null),
            new Topic("record_stay_ready", "stay ready|ready to record|asks every time|asks each time|ask every time|asks+every|ask+every"
                    + "|asks+every time+record|ask+every time+record|asking+every|asks+each|ask+each|keeps asking|keep asking|asks+permission+record|ask+permission+record"
                    + "|asking+permission+record|asks permission to record|ask permission to record the screen|permission every time"
                    + "|casting permission|only ask once|ask once|asks once|ask+once|stop asking+record|stop asking+screen"
                    + "|still sharing my screen|sharing my screen|screen is being shared|sharing+screen+not recording",
                    "Turn on Stay ready to record, in Settings › Recording › Screen recording. Android then asks once, and you "
                            + "can stop and record again without the question. While it is ready, Android shows that your screen "
                            + "is being shared, but nothing is saved between recordings. To end it, tap Turn off on the Ready to "
                            + "record your screen notice. Android asks again after Joy Creator has been closed, and on Android "
                            + "15 and newer after the phone was locked.",
                    "setup", null),
            new Topic("record_webcam", "camera+small window|camera+window+screen recording|face cam+gameplay|face cam overlay|me+bubble+screen|me+talking+corner|"
                    + "show my face+record|my face+record+screen|my face+record|my face+screen|my face+recording|me+corner+record|selfie bubble|selfie+screen|camera+little window|camera+corner|face+circle|"
                    + "webcam bubble|webcam overlay|camera bubble|webcam|face cam|facecam|facecam+record|selfie bubble+record|show my face|bubble",
                    "First switch on the floating recorder: tap the dot and arrow at the top of the lobby, beside the "
                            + "search (the first time, Android asks to let Joy Creator show over other apps). While you record "
                            + "your screen, open the floating recorder and tap Webcam to turn your camera bubble "
                            + "On or Off.", "record", null),
            new Topic("record_background", "with the screen off|record+screen off|screen off|background recording|record in background|keep recording"
                            + "|phone in my pocket|lock the screen",
                    "Camera recordings keep going with the screen off, so you can put the phone away. "
                            + "Start one in Capture as usual.", "record", null),
            new Topic("library_open_studio", "edit a recording|edit my recording|edit a video|edit my video"
                            + "|open a recording|open my recording|recording in the studio|recording into the studio",
                    "In the Studio, tap Add, then Video clip, and pick the recording from Your recordings.",
                    "studio", null, "add_asset"),
            new Topic("export_finished", "export finished|export+finished|finished exporting|done exporting|done exporting+video|exporting+done|export is done"
                    + "|export+done|after exporting|after the export|after an export|exported+now what|done+now what|finished+now what"
                    + "|watch+finished|watch the export|watch my export|watch+share|share it after|show in library|done screen|finished screen"
                    + "|where did my export|exported+where|where+exported|where+export+go",
                    "When an export is done, its screen has three buttons. Watch plays the film, Share sends it to another app, "
                            + "and Show in Library shows where it is. If you have already closed that screen, the film is in the Library, "
                            + "and in your Joy Creator folder too.",
                    "library", null),
            new Topic("library_exports", "where is my export|my exports|exported video|exported file"
                            + "|find my export|export file",
                    "Recordings and exports both show in the Library. An export is also saved in your Joy Creator folder.",
                    "library", null),
            new Topic("trash_restore", "restore a|restore something|restore my|restore|put back|bring back|recently deleted|get back|"
                    + "undo delete|undo a delete|deleted by accident|deleted+accident|deleted+back|get it back|"
                    + "deleted my|deleted something|undelete|recover",
                    "Right after you delete something in the Library, tap Undo at the bottom. Later: Settings › "
                            + "Folder and storage › Trash (or hold the Joy Creator logo at the top of the lobby). Press and "
                            + "hold the thing you want back, then tap Restore. Things wait there 30 days. In a room, the Undo "
                            + "button takes back your last steps.",
                    "setup", null),
            new Topic("chroma", "green screen|greenscreen|chroma|blue screen|key out|remove the green"
                    + "|luma key|black see through|black see-through|white see through|white see-through"
                    + "|remove the black|remove black background|remove the white|remove white background"
                    + "|key out black|key out white|key out the dark|key out the bright",
                    "Double-tap a picture or video overlay, open its Green screen tab, turn on Key out a colour, "
                            + "then pick Colour (for a green screen: tap the green swatch or Pick from video, then tap the "
                            + "green), Dark (black turns see-through) or Bright (white turns see-through). Adjust Tolerance, "
                            + "Edge softness and Choke / spread until the edges look clean.",
                    "studio", null),
            new Topic("mask", "mask|spotlight|show only inside|shape over|cut out a shape|circle around",
                    "Double-tap a picture or video overlay, open its Mask tab and tap + (Add a mask shape). Set "
                            + "Centre X, Centre Y, Width and Height. The shape cuts that part out; turn on Show only inside "
                            + "the box to keep only that part instead.",
                    "studio", null),
            new Topic("puppet", "puppet|bend a picture|bend the picture|bend my picture|bend a photo|rig a picture"
                            + "|rig a character|pins on|make a character move|move a character"
                    + "|puppet tab is short|puppet drawer is short|puppet controls missing|puppet controls are gone",
                    "Double-tap a picture and open its Puppet tab. Pick the Pin tool, then tap the picture on each "
                            + "joint. Then pick Grab and drag a pin to bend it. In landscape the tab opens short so the "
                            + "picture stays clear: tap More for the rest. Start over, near the bottom of the tab, asks first, "
                            + "then clears the rig; one Undo brings it back.",
                    "studio", null),
            new Topic("text_animation", "text animation|animate text|animate the text|animated text|title animation"
                            + "|animate a title|text motion",
                    "Double-tap the title, and in its Text tab tap the Motion button (the letter A with little "
                            + "motion lines, top row) to pick an animation. An Animation row then appears with Start here, "
                            + "Span whole and End here, which set when it starts and ends.", "studio", null),
            new Topic("text_font", "text's font|text font|texts font|change the font|change a font|font style"
                            + "|choose a font|pick a font|import a font|typeface|new font|different font",
                    "Double-tap the title, then tap the font name at the top of its Text drawer to pick a font. "
                            + "Import font… adds one of your own.", "studio", null),
            new Topic("voiceover", "record a voiceover|record voiceover|record my voice|record voice|narrate|narration|"
                    + "talk over the video|my voice over|voice over the video|talk over|narrat",
                    "Tap Add in the tool strip, then Record voiceover (or the little mic by the time). The video "
                            + "plays from the playhead while you talk, so your words line up with the picture; tap the red "
                            + "Stop, where Play was, to stop. Without headphones the playback is muted so it isn't recorded too.", "studio", null, "add_asset"),
            new Topic("extract_audio", "extract audio|extract the audio|separate the audio|split the audio"
                            + "|audio from the video|audio from a video|take the sound out|pull the sound out",
                    "Select the video clip and tap Extract audio in the tool strip to split its sound onto its own track.",
                    "studio", null, "audio"),
            new Topic("blend", "blend mode|blend|blending|multiply|screen mode|overlay mode",
                    "Double-tap a picture, a video overlay or a visualizer, open its Blend mode tab, tap the "
                            + "mode chip and pick one such as Multiply or Screen. Pictures and visualizers show their blend in "
                            + "the preview too; a video overlay's blend shows only in the export.", "studio", null),
            new Topic("fx_layer", "adjustment layer|fx layer|fx adjustment|effect over everything|effects over everything"
                            + "|effect on everything|effects on everything|grade everything|adjust everything",
                    "Tap Add in the tool strip, then FX adjustment layer. It grades everything beneath it, over the "
                            + "whole project to start with, and its drawer opens with Effects, Mask, Green screen and Blend "
                            + "mode tabs. The Start here and End here chips in the Effects tab shorten it.", "studio", null, "add_asset"),
            new Topic("share_add", "add to timeline|drop it on the timeline|onto the timeline|shared clip|shared video"
                            + "|shared picture|after sharing"
                    + "|start a project with|share to start a project|start a project from shared"
                    + "|start a project by sharing",
                    "Share pictures, clips or sounds into Joy Creator. With a project open, tap Add to on the share "
                            + "screen to put them at the playhead. With none open, tap Start a project with it (or with these):"
                            + " sounds go on the sound lane. They are saved in your Joy Creator folder either way.",
                    null, null),
            new Topic("recipes", "recipe|routine|do it again|every time",
                    "After I carry out a request for you, tap Save as a recipe, give it a name and tap Save. Later, "
                            + "tap My recipes (one of my buttons once you have one) and tap Run beside it: it runs again, on "
                            + "any project. Recipes are kept as small files in your Joy Creator folder, under Joybot/recipes.", null, null),
            // ── JoyBrush, Sprite Lab and Library (BOT-2, 11-04; from STATE 5.6, 5.6b, 5, 7.5, 7.6) ──
            new Topic("joybrush_brushes", "brush settings|hold a brush|hold the brush|brush options|smudge settings"
                    + "|eraser settings|unibrush|sharp turns|palette knife|which brushes",
                    "In JoyBrush, hold the Brush, Smudge or Eraser button to open that brush's settings. Unibrush's "
                            + "settings are one list with sections (Quick, Tip, Pen behavior, Dynamics and more). Oil brushes, "
                            + "the fan and Palette knife 1 fold under the pen at a sharp corner; a brush's settings → Sharp "
                            + "turns keeps the old swing instead.",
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
                            + "Move, resize or turn it. The row has Duplicate, Delete and Flip, plus Fill for paint or Nudge "
                            + "for lines, and More has Cut, Copy and Paste paint. Tap Select again for “A drag selects with” "
                            + "Lasso or Box. For lines, More also has Same colour and Same brush.",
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
                    "In JoyBrush, a Tile board, or the pattern switch on an Image board, repeats your art round the "
                            + "board so you can see the seams, and every stroke wraps into it. Realistic pencil, watercolour "
                            + "and oil can't wrap yet: if you paint with one, tiling switches off and says so. Tap Tile to "
                            + "repeat again.",
                    "joybrush", null),
            new Topic("joybrush_sprite_roll", "sprite cells in joy|joybrush sprite|roll the cells|roll cells|cell order in joy"
                    + "|swap cells in joy|arm a swap|size the cells",
                    "In JoyBrush, select a Sprite board and size its cells. Lock the board, then tap cells with a "
                            + "finger in the order you want; Preview plays them in that order. Rearrange, which swaps cells, "
                            + "is armed separately, and the stylus keeps painting.",
                    "joybrush", null),
            new Topic("joybrush_export", "drawing+to studio|drawing+to the studio|"
                    + "send to studio|send a drawing to studio|send to the studio|export a board"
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
                            + "to start). The × number beside the line sets how many: drag it sideways, or tap it for one "
                            + "more. Drag the line's ends or body, or turn it with two fingers; Undo puts a moved line back. "
                            + "Tap one copy to select the whole set.",
                    "joybrush", null),
            new Topic("joybrush_layers", "lock a layer|lock the layer|lock my layer|lock layer|unlock a layer"
                    + "|unlock the layer|merge down|merge layers|merge a layer|merge two layers|flatten|flatten lower"
                    + "|freeze layer|freeze a layer|freeze the layer|freeze my layer|clip to layer|clip to the layer"
                    + "|clear a layer|clear the layer|clear layer|layer options|layer menu|joybrush layer",
                    "In JoyBrush, tap the Layers button at the top to show the layer column; its + adds a layer. Tap "
                            + "a layer to paint on it, then tap it again (the ringed one) for its options: Lock keeps its "
                            + "paint and lines from changing (opacity, blend and hiding still work); Merge down joins it into "
                            + "the layer under it; Freeze layer turns its editable lines and realistic paint into plain pixels "
                            + "and frees memory; Flatten makes every visible layer one, exactly as it looks (it asks about "
                            + "hidden layers first); there are also Clip to layer below, Duplicate, Clear layer and Delete "
                            + "layer. Each is one Undo. In the Studio, a layer's drawer has its own Lock.",
                    "joybrush", null),
            new Topic("sprite_align", "align the frames|align my frames|align each frame|line up the frames|centre the sprite"
                    + "|center the sprite|plant feet|plant the feet|auto-centre|auto centre|auto-center|frame alignment"
                    + "|jitter between frames",
                    "In Sprite Lab, open the Play tab and find Alignment. Drag a number pill to change it or tap it "
                            + "to type a value. Auto-centre centres the frame, Plant feet lines up the feet, Reset clears one "
                            + "frame and Reset all clears the sheet. Alignment is saved with the sheet as numbers; no pixels "
                            + "are changed.",
                    "spritelab", null),
            new Topic("sprite_sheets", "sheets in this project|manage sprite sheets|rename a sprite sheet|rename a sheet"
                    + "|remove a sprite sheet|remove a sheet|delete a sprite sheet|cant remove sheet|can't remove sheet",
                    "In Sprite Lab, open the Out tab: the Sheets in this project panel lists every sheet. Tap one, "
                            + "then Open, Rename or Remove. Remove is refused while a sprite on the timeline or an avatar rig "
                            + "still uses the sheet; the button then says In use by… and names what.",
                    "spritelab", null),
            new Topic("sprite_reorder", "reorder the frames|reorder frames|reorder my frames|drag to reorder|reorder clips"
                    + "|reorder the clips|film strip",
                    "In Sprite Lab, hold a frame in the film strip and drag it sideways to a new place (drag it up "
                            + "to take it out). On the Clips tab, hold a clip and drag it to a new place on the shelf.",
                    "spritelab", null),
            new Topic("library_find", "filter my library|search my library|search the library|find in the library"
                    + "|library chips|sort the library|sort my library|grid or list|list view|library view|shared in"
                    + "|find a recording|classic records",
                    "In the Library, the chips across the top filter by kind and show a count for each; Recordings "
                            + "adds a second row (All, Camera, Screen, Stream, Dual). Search sits above the keyboard, and "
                            + "“shared in” shows what you shared into Joy Creator. The header buttons cycle the sort and "
                            + "switch between grid and list. The old Records tab is still there as Classic Library.",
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
                    "In the Library, open the Supplies and presets chip, pick the Looks shelf and tap a look file "
                            + "(.vis.json) to open MusicScape on that look.",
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
                    "In Settings, under Recording, the “Location in video files” row opens Location & Privacy > Save "
                            + "location in the video, the switch that puts the GPS position in your videos.",
                    "setup", null),
            new Topic("settings_tips", "camera tips|tips carousel|tips in settings|the tips row|tips row",
                    "In Settings, under About and help, the Tips row opens 11 tips about Joy Creator: your folder, "
                            + "Trash, Library search, sharing in, Joybot, TitleScreen, packs, Space, Settings "
                            + "search and MusicScape. Settings search finds it too.",
                    "setup", null),
            new Topic("remote_lan", "remote+browser|remote+connect|code+type+pc|code+type+computer|find+code+pc|"
                    + "remote on|remote page|remote let|remote wont|remote won't|remote+let me in|remote+wifi|remote+wi-fi|camera+laptop|camera+computer|camera+my pc|camera+from my pc|camera+browser|code+pc+phone|phone+from+browser|"
                    + "remote control|remote camera|watch my phone camera|control the phone camera|lan remote"
                    + "|remote streaming|stream to my computer|stream to a browser|server room|remote studio"
                    + "|pairing code|remote code|unlock remote|remote password|remote is locked|sign in to remote|is remote private|is remote safe",
                    "Remote (on the lobby floor, or Settings › Labs › Remote Studio) lets a browser on the same Wi-Fi "
                            + "watch and control this phone. Tap the ring (Turn Remote on), open the address it shows in the "
                            + "browser, and type the six-digit Pairing code. Picture and sound come through while the "
                            + "camera records, never your screen. New code signs every browser out. Nothing goes over the "
                            + "internet, but the page isn't encrypted, so use a Wi-Fi you trust and turn Remote off after.",
                    "remote", null),
            new Topic("remote_trust", "trust this wi-fi|trust this wifi|trust the wi-fi|trust my wifi|trusted wifi"
                    + "|remote without a code|why does remote need my location",
                    "Trust this Wi-Fi, on the Remote screen, lets anyone on that Wi-Fi watch and control this phone "
                            + "without a code. It is off until you turn it on, only this phone can turn it on, and it goes off "
                            + "by itself on another network. A Wi-Fi with no password can't be trusted. Android asks for "
                            + "location because that is how an app reads the Wi-Fi's name; the name stays on the phone.",
                    "remote", null),
            new Topic("remote_phones", "2 phones|3 phones|three phones|4 phones|four phones|film+phones|film+phone+too|film+friends phone|film+friend's phone|phones+film|connect+phone+film|add another phone|another phone+angle|phone+remote+show up|other phone+remote|phone doesn't show up|second angle|few phones|switch+angles|"
                    + "two phones|several phones|more phones|other phone as a camera|old phone as a camera"
                    + "|another phone as a camera|second phone|phone as a camera|join as a camera|add a phone|multicam|multi camera"
                    + "|cut between angles|camera angles",
                    "Film with up to four phones on the same Wi-Fi. On the other phone open Remote and tap Join as a "
                            + "camera; here, open Remote and tap Add a phone. Both show a number: if it is the same, tap Yes "
                            + "here and Let it in on the other phone, within a minute. Tick who films and press record. After you "
                            + "stop, each phone sends its recording here, locked so only your two phones can read it. Then tap Cut "
                            + "the angles in Studio. "
                            + "Keep Join as a camera open: leaving it stops the take.",
                    "remote", null),
            new Topic("earlier_versions", "yesterday+version|yesterdays version|earlier saves|earlier save+drawing|roll back|rollback|was better before|go back+version|"
                    + "go back+drawing|go back+picture|go back+painting|go back+project|before+drawing|drawing+before|ruined+drawing|ruined+picture|restore+version|get+version+back|earlier one|earlier+back|undo everything+yesterday|yesterdays drawing|yesterday's drawing|yesterdays+drawing|bring back an old|"
                    + "earlier version|earlier versions|older version|old version|previous version"
                    + "|version history|how it looked before|recent drawings|go back to how my drawing",
                    "In JoyBrush, tap Joybot, then Earlier versions… to see how the drawing looked before, up to eight "
                            + "of them; pick one to go back. In the Library, a project, drawing or look in your Joy Creator folder "
                            + "has Earlier versions too: up to twenty, kept in that folder, and one comes back as a copy. "
                            + "Delete the item and its earlier versions go to Trash with it; put it back and they come back.",
                    "library", null),
            new Topic("joybrush_share", "mail this picture|mail+picture+friend|mail+drawing|give+drawing|show+drawing+friend|"
                    + "share+drawing|share+painting|share+picture+this|share a picture of this|share+art|post my art|post+art|post+drawing|send+drawing|send+painting|send my art|text+drawing|text the picture|text+painting|email+drawing|email+painting|drawing+whatsapp|painting+whatsapp|"
                    + "share my drawing|share a drawing|send my drawing to a friend|send a drawing to a friend"
                    + "|send my drawing to someone|email my drawing|share a picture of my drawing|text my drawing",
                    "In JoyBrush, tap Joybot, then Files, then Share a picture…. Pick the app to send it with, such as "
                            + "messages or email. It sends a picture (PNG) of the board you chose, or of the page; paint outside "
                            + "it is left out.",
                    "joybrush", null),
            // ── Capture and Settings (BOT-A6, 11-15; labels checked in the strings and layouts) ──
            new Topic("capture_modes", "camera or screen|switch to screen recording|switch to camera recording|switch to screen|switch to camera|camera mode"
                    + "|home recorder|recording mode|the recorder|start recording|pause recording|switch camera"
                    + "|front camera|back camera|torch|flashlight|wake the camera|preview is black"
                    + "|profiles",
                    "Capture is the recorder. The switch at the top picks Camera, Screen or Audio (sound only). The "
                            + "big round button starts and stops. Beside it: Take a photo, Torch, Switch camera, and Pause "
                            + "while recording. The eye on the picture hides or shows it; tap to focus, pinch to zoom, slide "
                            + "to brighten. When to record picks Always, On motion or On sound. Recordings land in the Library.",
                    "record", null),
            new Topic("capture_photo", "take a photo|take a picture|snap a photo|snap a picture|photo button|selfie|take photos|"
                    + "take pictures|still photo|photo with the camera|photo while recording|take+picture|take+photo",
                    "In Capture, in Camera mode, tap Take a photo (the camera icon under the picture); it works "
                            + "while you're recording too. You can also hold Joy Creator's icon on your home screen and tap "
                            + "Photo or Selfie.",
                    "record", null),
            new Topic("capture_screenshot", "screenshot|screen shot|screengrab|screen grab|picture of my screen",
                    "Hold Joy Creator's icon on your home screen and tap Screenshot, or pin it there from Settings › "
                            + "Tools › Shortcuts and widgets › Screenshot › Add to Home screen. It needs Joy Creator "
                            + "switched on in Android's Accessibility settings; the first time, it takes you there.",
                    "setup", null),
            new Topic("dual_camera", "dual camera|dual cam|both cameras|front and back|back and front|front and rear"
                    + "|two cameras|picture in picture camera|pip camera|camera pip"
                    + "|two camera files|cameras in separate files|front and back as two files|two separate videos",
                    "In Capture, Camera, touch Both at the end of the lens row (it is there only if your phone can). Tap the "
                            + "small picture to swap the cameras, drag it to a corner, pinch it to size it, also while filming. "
                            + "Hold it for its border, its margin, and One picture or Two files: with two files the second "
                            + "camera gets its own silent video, Studio's Add offers them as a pair, and the cameras can't be "
                            + "swapped during the take.",
                    "setup", null),
            new Topic("watermark", "watermark|stamp on my video|stamp the time|time stamp on|timestamp on"
                    + "|burn the time|captured by|recorded by joy",
                    "Settings › Recording › Watermark. Words picks what's stamped on camera recordings, "
                            + "photos and screen recordings: Date and time, Joy Creator, Both, or None (the default). The live "
                            + "picture shows it as your film will have it. Your own words, the place, speed, compass and "
                            + "weather are on the same page.",
                    "setup", null),
            new Topic("film_settings", "film in 4k|record in 4k|4k video|camera settings|video settings|camera resolution|video quality of the camera"
                    + "|frame rate of the camera|60 frames|film square|square video from the camera|shape of my film|film sideways|film upright"
                    + "|starting zoom|new file every|h.265|hevc|film settings",
                    "Settings › Recording › Camera and video. The live picture on top is what your next film gets. Quality, "
                            + "Pictures a second, Detail, Shape and Way up change it as you tap; Start a new file and File "
                            + "type are below. Only what your phone can really film is offered.",
                    "setup", null),
            new Topic("mic_settings", "test my microphone|check my microphone|microphone level|mic level|quieten noise|noise while filming|which microphone"
                    + "|bluetooth microphone|headset microphone|sound of my films|no sound in my films|films have no sound",
                    "Settings › Recording › Sound shows what your microphone hears, moving. Hear the last 5 seconds plays it "
                            + "back. Pick the Microphone there, tick Quieten noise for fans and traffic, and check that "
                            + "Record sound is ticked.",
                    "setup", null),
            new Topic("about", "about joy creator|about the app|about this app|app version|what version|which version"
                    + "|version number|licences|licenses|open source|who made",
                    "Settings › About and help › About Joy Creator shows the version and build, the wings, privacy, "
                            + "the open-source credits (Joy Creator is built on FadCam by FadSec Lab) and who made it.",
                    "setup", null),
            new Topic("lobby_floor", "floor words|words on the floor|words at the bottom|bottom of the lobby"
                    + "|what is bits|what is detect|what is packs|what is setup|bits word|packs word",
                    "The words along the bottom of the lobby are doors: Detect opens Smart Detection, Remote opens "
                            + "Remote Studio, Bits opens Settings on its tools (Torch, QR scanner, shortcuts), Packs opens the "
                            + "Library's Supplies and presets, and Setup opens Settings.",
                    "setup", null),
            new Topic("smart_detection", "smart detection|finder|detect tab|detect people|detection|find people in|find a person"
                    + "|find cars|find a car|find my pet|events timeline|activity summary|snapshot gallery|who came",
                    "Smart Detection (Detect on the lobby floor) keeps snapshots of people, vehicles, pets and "
                            + "objects your camera saw while it recorded. Open one to jump to that moment in the video. The "
                            + "menu button at the top has Activity summary and Export pictures. Switch it on in Settings › Labs "
                            + "› Smart Detection › Enable Smart Detection; it also needs Motion Lab turned on.",
                    "finder", null),
            // ── 11-13 (BOT-A7): STATE rows that had "help mapping pending" ──
            new Topic("library_item", "hold an item|hold a card|save to gallery|save it to my gallery|details of"
                    + "|item options|choose several|pick several|select several|several at once|batch",
                    "In the Library, hold anything for its options: Open, Save to gallery, Open in Studio, Details "
                            + "(videos), Rename, Move, Save the sound (videos), Share and Move to Trash (tap it twice). Choose "
                            + "several, at the top, lets you pick many: the bar at the bottom saves them to the gallery, opens "
                            + "one video in the Studio or moves them to Trash, where you can put them back.",
                    "library", null),
            new Topic("vislab_words_look", "words in a look|textlab look in vislab|my words in a look|title look in vislab"
                    + "|chrome words in vislab|poster words in vislab",
                    "In MusicScape tap Edit, open a Logo / picture layer and tap Words in a look: pick a TitleScreen "
                            + "look and type your words; they move with the look. Change the words edits them, and Joy emblem "
                            + "goes back to the built-in picture. Each change is one Undo.",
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
            new Topic("joybrush_keeps_water", "keeps its water|keep its water|keeps water|brush dry out|brush dries out|brush runs dry"
                    + "|brush run dry|run out of water|runs out of water|refill the brush|fill the brush|dry out over|dip the brush",
                    "In JoyBrush, hold a watercolour brush and tick Keeps its water. Each stroke then starts with the water the "
                            + "last one left, so the brush dries out into broken, dry marks. Tap the water drop to fill it again. "
                            + "Untick it and every stroke starts with a full brush.",
                    "joybrush", null),
            new Topic("joybrush_picks_up", "picks up colour underneath|picks up color underneath|pick up colour|pick up color"
                    + "|picking up the colour|picking up the color|picking up colour|picking up color|colour underneath"
                    + "|color underneath|oil brush getting dirty|oil brush gets dirty|dirty brush|muddy paint",
                    "In JoyBrush, an oil brush picks up a little of the colour it crosses, ink and dried paint too, and carries "
                            + "it along. To keep your colour clean, hold the brush and untick Picks up colour underneath.",
                    "joybrush", null),
            new Topic("joybrush_oil", "oil paint|oil brush|oil brushes|oil settings|thick paint|heaped paint"
                    + "|wet paint pulled|pull the paint|hairs varied|bristle marks|crossing strokes|knife passage",
                    "In JoyBrush, hold an oil brush for its settings. Hair brushes: Hairs (Varied or Even), Wet "
                            + "paint (Pulled along or Left lying) and Thick paint (Heaped up or Picked up flat). Knives and "
                            + "the Scraper: Passage (Soft drags the paint it crosses, Hard planes it off). Covers, Carries and "
                            + "Leans are sliders in the same settings.",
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
                            + "drawn live on your phone. Open TitleScreen from the lobby, type your words and pick a look from "
                            + "the pictures. Adjust this look brings every slider; there, + Pieces adds fire, rust, glass or "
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
                    "In TitleScreen, tap the Save icon (the disk at the top) to keep your look in the Joy Creator "
                            + "folder, Supplies, Looks. Change a built-in look and save it, and your copy takes its place; the "
                            + "⋮ menu's Back to the original brings the original back. Rename… and Delete are in the ⋮ menu "
                            + "too (deleted looks wait 30 days in the Trash).",
                    "textlab", null),
            new Topic("textlab_export", "export a title|export the look|title as a video|title as a picture"
                    + "|sprite sheet of a title|transparent title|title png",
                    "In TitleScreen, tap Share, or the export icon at the top: pick Picture, Video or Sheet (a moving sprite "
                            + "sheet), the shape (Wide, Square or Tall) and the size (720, 1080 or 4K; a sheet's frames are "
                            + "Small, Medium or Large), then tap Export. A picture or sheet can be See-through. It lands in "
                            + "your Joy Creator folder, and Share on the note that it is ready sends it on.",
                    "textlab", null),
            new Topic("textlab_pack", "joy pack|joypack|install a pack|look pack|more looks|pack of looks|from a pack|pack's looks|pack fonts",
                    "A Joy pack (.joypack) brings new looks. Open the file on your phone (or share it to Joy "
                            + "Creator) and tap Install: its looks join TitleScreen and Studio's Look row. A pack can also "
                            + "bring MusicScape looks (in MusicScape's strip; change one and you get your own copy, Revert to "
                            + "default puts the pack's back) and parts, fonts (Studio's text and caption fonts, MusicScape "
                            + "words), colour grades (Studio's LUT list) and caption styles. Packs live in your Joy Creator "
                            + "folder under Supplies, Packs; the Library's Supplies and presets shows them.",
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
                    "In MusicScape tap Edit, then on the Layers tab tap + Add a layer: bars, particles, lasers, "
                            + "stars, words and more. Stack them, and any slider with a ♪ can follow the music. Looks save "
                            + "themselves as files in your Joy Creator folder, under Supplies/Looks. Save as a part keeps a "
                            + "layer to reuse in any look.",
                    "vislab", null),
            new Topic("vislab_music", "follow the music|move with the music|react to the kick|hit on the kick"
                    + "|kick drum|music link|bass hit|pulse to the beat",
                    "In MusicScape, tap the ♪ at the end of a slider and pick what it listens to (Bass, Kick, Snare, "
                            + "Hi-hat, Beat, Loudness…) and how hard. Sliders marked ♪ only act on the music, so they dim "
                            + "while it's quiet. In Studio it is on adjustment layers: open the layer's effects and each "
                            + "effect slider has a “♪ music” row.",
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
                    "A visualiser can float over any app, in a box or full screen: open the floating "
                            + "recorder (the dot and arrow at the top of the lobby) and tap Visualiser, or ask me. It needs Android's “Display over "
                            + "other apps” (Samsung calls it “Appear on top”), which only you can switch on; I can open that "
                            + "page for you.",
                    "record", null),
            new Topic("vislab_in_studio", "vislab look in studio|look on my video|visualiser style"
                    + "|visualizer style|vislab in studio|look as a layer",
                    "In Studio, tap Visualizer in the tool strip, then double-tap the visualiser and open its Style tab: "
                            + "pick any MusicScape look, and keyframe which look shows when. Its Blend mode tab mixes it with "
                            + "the video (Screen, Difference…), and the preview matches the export.",
                    "studio", null, "visualizer"),
            new Topic("vislab_follow", "follow a dummy|follow an object|follows an object|logo follow|move the logo"
                    + "|look layer follow|keep its place|snaps to it|follow my picture|follow a sprite",
                    "In Studio, double-tap a visualiser and open its Style tab: under “Layers can follow an object”, pick "
                            + "a proxy, picture, title or sprite for any part of the look (its logo, rings, sparks…). Animate "
                            + "the object and that part goes with it. The chip beside it chooses Snaps to it, or Keeps its "
                            + "place (it stays where the look draws it and moves only as the object moves). The “copies” row "
                            + "under it picks what goes with it: Position, Size, Rotation.",
                    "studio", null, "visualizer"),
            new Topic("vislab_show", "picture in the look|title in the look|sprite in the look|video in the logo"
                    + "|logo shows|show my picture in|show a studio picture|look shows|put my title in the look",
                    "A look's picture layer can show something from your project: double-tap the visualiser, Style tab, "
                            + "then that layer's “shows” row. Pick a picture, title, sprite, video overlay or the main "
                            + "video; it plays inside the look with the look's pump, shake, halo and colour effects.",
                    "studio", null, "visualizer"),
            new Topic("vislab_video", "video in a look|video inside the look|video in vislab|video clip layer"
                    + "|use a video|my video in the visual",
                    "In MusicScape tap Edit, then + Add a layer › Video clip, and Use a video to pick one of your "
                            + "videos: it plays round and round inside the look, at its own speed. Any Logo / picture layer "
                            + "can Use a video too.",
                    "vislab", null),
            new Topic("vislab_effects", "glitch tear|vhs|scanline|kaleidoscope|crt bend|zoom blur|wet floor"
                    + "|lens split|echo trail|vhs effect|vhs look|retro effect",
                    "Studio has MusicScape's finishes as effects for any clip or adjustment layer: Lens Color Split, "
                            + "Scanlines, Zoom Blur, Glitch Tear, VHS, CRT Bend, Kaleidoscope, Mirror, Shake, Wet Floor, Glow, "
                            + "Flash, Vignette and more. Open the clip's or adjustment layer's Effects tab and tap Add effect. "
                            + "On an adjustment layer their sliders can follow the music too (the ♪ music row).",
                    "studio", null),
            new Topic("director", "big job|whole video|do it all|plan first|step by step|director mode"
                    + "|show me a plan|several changes",
                    "For a big job I first show a short plan. Tap Go ahead and I do it, up to 40 steps. If it made "
                            + "two or more changes, a Review card lists each one with Show me and Undo Joybot from here.",
                    null, null),
            new Topic("hands_free", "hands free|hands-free|voice only|without touching|talk to you|out loud|talk+joybot|speak to you",
                    "Hold the mic in this chat, say what you want and stop talking: it sends itself. I read my "
                            + "answer out, then listen for a few seconds for “yes”, “undo” or “stop”. Or tap the mic to talk, "
                            + "tap it again to stop, and press Send yourself.", null, null),
            // HYG-5 / BOT-2 job 14 (11-23): features STATE lists as built whose help was pending. Wording follows STATE.
            new Topic("joybrush_import", "import brush|import a brush|bring in brushes|bring in a brush|photoshop brush|procreate brush|"
                    + "brushset|krita brush|mypaint|abr file|brush file|procreate|import+brush|brushes from",
                    "In JoyBrush, open the brush drawer (tap the Brush button, then tap it again), tap Import… under "
                            + "the shelf names and pick a file: Photoshop (.abr), Procreate (.brush, .brushset), Krita (.kpp, "
                            + ".bundle) or MyPaint (.myb), up to 32 to 64 MB, depending on your phone's memory. A big set counts as it goes; Stop takes back what it "
                            + "had added. At the end I say how many came in and which couldn't, and for a few seconds a button "
                            + "takes the whole import back. They land on the Imported shelf, and each is a file in your Joy "
                            + "Creator folder, so they survive an uninstall. Bristle brushes and Photoshop pattern textures "
                            + "aren't brought in yet.", "joybrush", null),
            new Topic("joybrush_guides", "rulers and guides|perspective guide|perspective grid|isometric|vanishing point"
                    + "|one point perspective|two point perspective|three point perspective|radial symmetry|drawing grid",
                    "In JoyBrush, tap Tools at the top. Under Rulers and guides you'll find Grid, Isometric, one, "
                            + "two and three-point Perspective, Ruler, Symmetry and Radial symmetry (six copies round a centre "
                            + "to start; drag the × number beside the line for more or fewer).", "joybrush", null),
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
                            + "above. Then the Studio button at the top left, or Back, puts what you painted in the same project "
                            + "as a new layer at the playhead, exactly over the frame and without it, so the film goes on moving "
                            + "under it (paint past the frame's edge stays in JoyBrush).", "studio", null),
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
                    "A picture-in-picture video comes in with its own sound on, if it has any. Double-tap it to open "
                            + "its drawer and tap the speaker (Mute) to turn its sound off or on; Undo puts it back. While it "
                            + "is selected, the Sound tool changes its volume, not the clip under it.",
                    "studio", null),
            new Topic("studio_pingpong", "clip ping pong|clip ping-pong|ping pong a clip|ping-pong a clip|ping pong video|ping-pong video|pingpong|play backwards|plays backward|play it backwards|forwards and backwards"
                    + "|back and forth clip|reverse leg",
                    "Select the clip, tap Loop in the tool strip, choose Ping-pong, then make it longer: drag its edge, "
                            + "or tap Extend to end, which adds a second each time. After the clip's own pass it plays backward, then forward again, each leg "
                            + "starting where the last one ended, and the export does the same. This works for a clip up to 30 "
                            + "seconds long; a longer one plays its tail forward and I say so. In the preview, a seek far into "
                            + "the extension may show a stale picture; the exported video is right.",
                    "studio", null, "loop"),
            new Topic("studio_audio_only", "audio only|just the audio|only the audio|export the audio|export audio|m4a|sound only export"
                    + "|save the sound|music only|extract the soundtrack",
                    "Tap Export (the arrow icon in the top bar, beside Joybot), tick Export audio only (.m4a), then "
                            + "tap Export now. It saves the project's whole sound, including the parts of video clips that "
                            + "have none (they stay silent), as one audio file with no video. The file lands in your Joy "
                            + "Creator folder; find it in the Library.",
                    "studio", null),
            new Topic("studio_text_width", "text width|fit to width|fit text|wrap text|wide text|narrow text|text case|upper case|lower case"
                    + "|capital letters|capitals|all caps",
                    "Tap Text in the tool strip to add a title (or double-tap one you have) and open its Text tab. "
                            + "In the top row the width chip cycles Auto width, Wrap · wide, Wrap · medium, Wrap · narrow, Fit "
                            + "to width and back to Auto; Wrap and Fit show a slider beside the chip. The Aa button changes "
                            + "the letters' case one tap at a time: normal, Capitalize first letters (Tt), All caps (TT), "
                            + "Small caps.",
                    "studio", null, "text"),
            new Topic("studio_voice", "studio voice",
                    "Studio Voice is now called Studio Voice (older). It is under Older clean-ups in the clip's "
                            + "Effects tab, kept to compare. Remove background noise (under Clean up) takes away much more "
                            + "noise and keeps the voice brighter. Studio Voice (older) makes a cleaned copy and keeps your "
                            + "original: Undo or the card's x puts it back. A clip that is already quiet is left as it is.",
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
                            + "cycle Keep, Pack? (maybe a pack), Don't like or none; the paper you're on has buttons at the "
                            + "top. Tick Only flagged to see just those, or tap Share my picks. Picks are saved in your Joy "
                            + "Creator folder.",
                    "joybrush", null),
            new Topic("joybrush_tilt_pad", "tilt pad|tip the paper|make paint run|paint run downhill|tilt with phone|water gauge"
                    + "|drier brush|wetter brush",
                    "In JoyBrush, tap Joybot, Tilt, then Tilt pad. It shows while the brush in hand lays paint that runs: "
                            + "watercolour, or oil with thinner. Its toggle picks Phone (the puck follows how you "
                            + "tip the phone; hold it to override) or Manual (it stays where you put it; double-tap levels). "
                            + "With a watercolour brush a water drop sits on the pad: drag it down for drier, up for wetter.",
                    "joybrush", null),
            new Topic("joybrush_look_settings", "joybrush look|look sheet|change how joybrush looks|strip backing|invisible strip"
                    + "|chosen style|brush swash|size button|mono caps",
                    "In JoyBrush, tap Joybot, then Look. Tap a row to change it: Headings, Chosen style, "
                            + "Chosen colour, Size button (Number or Wedge), Strip + layers backing (Very dark, Glass, "
                            + "Invisible or Pure black), Edge and Pen hover outline. Each changes at once.",
                    "joybrush", null),
            new Topic("joybrush_peek", "peek|see the drawing behind the settings|settings cover my drawing"
                    + "|sheet fades|brush settings see through|slider fades the panel",
                    "In JoyBrush, hold any slider in a brush's settings (or Unibrush) and the panel fades away except "
                            + "that row, so you see the drawing while you set it. Let go and the panel comes back.",
                    "joybrush", null),
            new Topic("joybot_language", "joybot language|other language|speak spanish|in my language|change language"
                    + "|answer in french|idioma|langue|sprache|translate joybot",
                    "Settings › Studio › Joybot's language: Automatic answers in your phone's language when I speak "
                            + "it, or pick one of 23. You can also just write to me in your language and I answer in it. "
                            + "Button and menu names stay in English, as they are on screen.", null, null),
            new Topic("joybrush_palettes", "palette in joybrush|colour palette|color palette|colour set|swatches"
                    + "|my colours in joybrush|palette from a pack",
                    "In JoyBrush, tap the colour button: your colour sets show under the wheel, one tap per colour. "
                            + "Tap + New colour set to start one with the colour in hand, + at the end of a set to add to it, "
                            + "hold a colour to take it out, and tap a set's name to rename or delete it; each can be undone. "
                            + "They are kept in your Joy Creator folder under Supplies, Palettes; sets from Joy packs show "
                            + "there too, and you can copy one to change it.", "joybrush", null),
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
            new Topic("capture_prompter", "teleprompter|prompter|autocue|read a script while recording|read my script|"
                    + "script on screen while filming|words under the lens|read a script|script while|script+film|"
                    + "script+record|read+film",
                    "In Capture, Camera mode, tap the lines button at the top left of the picture and choose a "
                            + "script (a .md or .txt in the Joy Creator folder, or New script). The words roll near the "
                            + "top, close to the lens, past a reading line; only the camera is recorded, never the words. "
                            + "Under the picture: the look sheet (looks, word size, width, how clear it is behind the words, Mirror), back to top, slower, "
                            + "start or stop, faster. The strip along the bottom of the picture sets the speed: the further from its "
                            + "middle, the faster. Rehearse rolls the words without recording; a take starts with 3, 2, 1. "
                            + "A finger scrubs the words, and Bluetooth remote or keyboard keys work too.", "record", null),
            new Topic("studio_document", "document in studio|script on the video|markdown on the video"
                    + "|scroll a document|notes on the video|lesson on the video|document object",
                    "In Studio, tap Add, then Document: pick a .md or .txt from your folder (or New script). It "
                            + "lands at the playhead with its drawer open. The Document tab has the look chips, Heading look, "
                            + "Page background, Background look, Text (size), then Scroll, Zoom and Aspect rows: put a Scroll "
                            + "key at two times and the page scrolls between those two places. The Outline tab lists the "
                            + "headings: move the playhead, tap one, and the page glides to it. Tap Edit words, change "
                            + "the words, and the video follows the file.", "studio", null),
            new Topic("joybrush_document_board", "document board|paint over my notes|draw over a document"
                    + "|script in joybrush|notes in joybrush|markdown in joybrush|page board",
                    "In JoyBrush, Tools (the set square), Boards, Document board: drag out its shape and pick a .md "
                            + "or .txt (or New document). A finger scrolls the page like a web page, your paint goes over "
                            + "it, and its export holds page and paint. The board's lines button has Look, Another "
                            + "document, Read the file again (it also follows the file by itself), Shape and Collapse to an icon (tap the icon to open it). Its "
                            + "lock: locked it scrolls, unlocked it moves and resizes. With the buttons hidden (four "
                            + "fingers), a one-finger tap plays or stops an animation board.", "joybrush", null),
            new Topic("joybrush_pen_button", "pen button|s pen button|side button|pen side button|button on the pen"
                    + "|remote button|knife scrape|flip the knife|swap colours|swap colors|pen buttons",
                    "In JoyBrush, tap Joybot, then Fingers and pen, then the Pen buttons rows: tap a row to change what the "
                            + "S Pen's buttons do. Holding the side button while you draw selects, or nudges. Quick presses of it "
                            + "work while the pen hovers, and the remote button has its own rows. Choices include flipping a "
                            + "palette knife between laying and scraping, swapping to your previous colour, undo, play or "
                            + "pause and onion skin. A press does nothing in the middle of a line.",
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
                            + "softer warp, tap More, Bend: a 3 by 3 net of dots to drag. "
                            + "Each drag is one Undo.",
                    "joybrush", null),
            new Topic("joybrush_quick_sketch", "quick sketch|sketch from the lock screen|draw from the lock screen"
                    + "|lock screen sketch|sketch on the lock screen|without unlocking|notes button|notes app shortcut",
                    "In JoyBrush, tap Joybot, then Fingers and pen, and tick Quick sketch from the lock screen. Then the phone's "
                            + "notes button (choose Joy Creator as your Notes app in Android settings) starts a drawing while "
                            + "the phone stays locked. Only the drawing opens, it is saved as Quick sketch with the date, and "
                            + "it ends when the screen goes off. That needs Android 14. On an older phone the row is called Quick "
                            + "sketch shortcut: hold Joy Creator's icon and choose Quick sketch.",
                    "joybrush", null),
            new Topic("joybrush_screen_on", "screen stay on|screen stays on|screen turn off|screen go dark|screen going dark"
                    + "|screen timeout in joybrush|screen goes off while i draw|keep the screen on|screen sleep while drawing",
                    "JoyBrush keeps the screen on while you are drawing, so it does not go dark between strokes. Leave "
                            + "JoyBrush and the phone's own timeout applies again. A Quick sketch from the lock screen is the "
                            + "exception: it lets the screen time out, and the sketch saves by itself.",
                    "joybrush", null),
            new Topic("joybrush_brush_drag", "brush size|drag the brush button|resize the brush|bigger brush|smaller brush|eyedropper|"
                    + "pick a colour from the drawing|pick a color from the drawing|unibrush lines|brush bigger|"
                    + "brush smaller|brush+bigger|brush+smaller|thicker line|thicker brush|thinner line",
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
                    "On a tablet or sideways phone my chat can stand beside your work as a see-through panel, and "
                            + "you can keep working in every room. In ⚙, "
                            + "“The chat on a wide screen” picks Side panel or Floating card. On an upright phone ⚙ has a tick "
                            + "box instead: “A card I can move and size, instead of the full screen”.",
                    null, null),
            new Topic("joybot_record", "ask joybot to record|joybot record|can you record my screen|can you start recording"
                    + "|start a recording for me|show my webcam|hide my webcam|move the camera bubble"
                    + "|shrink the camera bubble",
                    "With an AI connected, say “record my screen”: Android asks and you tap Start now. I can pause "
                            + "or stop it, and show, hide, shrink, grow or move your camera bubble to a corner. I only turn "
                            + "the camera on when you ask in your own words, and permissions are yours to allow.",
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
                    "In this chat, tap the model name at the top, then Find and star more models…, then the Models "
                            + "for each step button. Choose a model for Planning (the first step), Quick steps (later ones) "
                            + "and Looking (a picture step). Leave one on “Same as mine” to use the model you picked.",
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
            new Topic("studio_clip_place", "where does a new clip go|where do new clips go|new clip went|clip went first|clip went to the front"
                    + "|clip went in front|clips in the wrong order|clips out of order|add clips in order|move it to the end",
                    "A new clip goes right after the one you just added, so several in a row keep their order. Once you "
                            + "move the playhead or play, the next clip goes to the cut nearest the playhead instead. If it does not "
                            + "land last, a note offers Move it to the end. Undo takes it back.",
                    "studio", null),
            new Topic("studio_song_longer", "song is longer|song longer than|music is longer|music longer than|longer than the film"
                    + "|longer than my film|past the film|end it with the film|song runs past|end the song with",
                    "A song stays whole, and the film grows with black until it ends. The note that says how far it runs "
                            + "past the film has End it with the film: the song then fades out where the film ends. The rest is "
                            + "only hidden, so you can pull the song's end back out, and one Undo brings it all back.",
                    "studio", null),
            new Topic("studio_look_missing", "look not found|look can't draw|look cant draw|showing the classic style|classic style"
                    + "|visualizer looks different|visualiser looks different",
                    "“Look not found” or “Look can't draw here” means the visualiser's MusicScape look is missing or "
                            + "can't draw, so the classic style shows, in the export too. Double-tap the visualiser, open its Style "
                            + "tab and pick another look.",
                    "studio", null, "visualizer"),
            new Topic("studio_layer_order", "true layer order|layer order|old layer order|which layer is on top"
                    + "|layers draw in the wrong order|picture behind the video|lane order",
                    "Tap Film shape in the tool strip and tick True layer order: layers then draw in the order of their "
                            + "lanes, in preview and export. New projects start with it on; one Undo switches back. If a line "
                            + "says Old layer order here, it names what still needs the old order at that spot.",
                    "studio", null, "canvas"),
            new Topic("studio_effect_picker", "effect picker|add effect|generate effect|stained glass|led board|flag wave|steamed glass"
                    + "|burn away|glitter effect|brushed metal|chipped wear|caustics|halftone|textlab effects",
                    "Open an item's Effects tab and tap ＋ Add effect: a grid of pictures, in groups. Under Generate: "
                            + "Tiles, Cells, Halftone / Stripes / Checks, Brushed Metal, Chipped Wear, Caustics, Glitter. Also "
                            + "Burn Away, Stained Glass, LED Board, Flag Wave and Steamed Glass. Each added effect's card "
                            + "shows a live swatch.",
                    "studio", null),
            new Topic("studio_link_pin", "link to a pin|follow a pin|follow what|stick to the hand|stick it to a hand|link button"
                    + "|link tool|link two objects|link an object|make one object follow"
                    + "|name a pin|rename a pin|link by name|list of names",
                    "Select a text, picture or sprite, tap the Link button beside the magnet, then tap what it should"
                            + " follow, or tap Names for a list of everything with its pins under it. The pencil beside a pin"
                            + " names it, like left hand. Tapping a bent or puppeted picture asks Follow what?: The picture itself"
                            + " or one of its pins.",
                    "studio", null),
            new Topic("studio_sprite_effects", "effects on a sprite|effects on my sprite|effect on a sprite|sprite effect|filter on a sprite"
                    + "|filter on my sprite|sprite glow|blur a sprite",
                    "Double-tap the sprite on the timeline to open its drawer, go to the Effects tab and tap ＋ Add effect. "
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
                    "Put a voice or music layer under the picture (not muted). Double-tap the picture, open its "
                            + "Puppet tab and select a pin (Selected is the default view). Scroll to the Follow voice rows: "
                            + "pick A little, Medium or A lot, then tap Down, Up, Left or Right. The pin moves with the "
                            + "loudness of the sound; one Undo removes it. It isn't offered for Dangle or Stiff pins.",
                    "studio", null),
            new Topic("studio_trim_edge", "trim a clip|shorten a clip|make a clip shorter|make a clip longer|drag the end|drag the edge"
                    + "|clip got shorter|trimmed by accident|swipe trimmed",
                    "Tap a clip, title or sound, then drag either end. The new length shows as you drag, and one Undo puts it "
                            + "back. A quick flick that starts on an end only moves along the film. To trim fast, rest on the end "
                            + "for a moment first; then it follows at any speed.",
                    "studio", null),
            new Topic("studio_trim_selected", "trim selected|trim several|trim multiple|trim many objects|trim all selected|trim them all"
                    + "|trim at the playhead",
                    "Use Select to pick several pictures, titles, sprites or visualizers, then long-press the "
                            + "selection and tap Trim selected…. Choose Trim the start or Trim the end, then To the playhead "
                            + "or a set length. To the playhead cuts only the things the playhead is inside; a set length cuts them all. It is one Undo step; nothing else "
                            + "shifts. Frame-sequence sprites are trimmed by dragging their edge.",
                    "studio", null, "select"),
            new Topic("studio_export_small", "smaller file|small file|low bandwidth|draft export|export a draft|faster export"
                    + "|export faster|play on an old phone|old phone|file is too big|file too big"
                    + "|reduce the file size",
                    "Tap Export, then tap Draft (fast) for a 720p, low-quality export, or set Quality to Low "
                            + "yourself. It makes a smaller file, and Low is also made to play on older phones and players.",
                    "studio", null),
            new Topic("studio_add_image", "add image|generate a picture|generate an image|add a picture from files|add several pictures"
                    + "|import a picture into studio|add a picture to my video",
                    "Tap Add in the tool strip, then Add image: Generate asks Joybot for a picture (needs a "
                            + "connected AI), Paint on this frame in JoyBrush opens the frame at the playhead to paint on, "
                            + "Paste picture brings in one you copied, Files picks from your phone. Each lands as a new layer.",
                    "studio", null, "add_asset"),
            new Topic("vislab_key_knobs", "this look's own|this looks own|look's own sliders|looks own sliders|visualizer sliders"
                    + "|visualiser sliders|tweak the look in studio|keyframe the look's",
                    "In Studio, double-tap the visualiser and open its Style tab: This look's own has the few sliders that "
                            + "matter most in that look. 100% is the look as made, and each one can be keyframed.",
                    "studio", null, "visualizer"),
            // HYG-5 / BOT-2 (12-05), Avatar Studio: rows STATE marked help pending. Words read from the code.
            new Topic("avatar_new_character", "make a character|new character|create a character|new avatar|create an avatar|make an avatar|"
                    + "make my own avatar|bring in my art|bring my art|bring art into|character from my drawing|"
                    + "parts sheet|sheet of parts|whole drawing|add pictures to my character|make my own character",
                    "In Avatar Studio, open Menu (top left) and tap the Create new avatar card. Pick how you start: "
                            + "a blank page, a layered file (.psd), a sheet of parts (tap each part), cut out parts, one whole "
                            + "drawing (tap its head, hands and feet) or separate pictures. Add pictures, further down the "
                            + "Menu, puts more drawings into the open one.",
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
                    "In Avatar Studio tap the export button, top right. Video: pick the colour behind it, then Make the "
                            + "video, which opens a new Studio project ready to export. One frame: keep See-through ticked "
                            + "for no background, then Share the picture. Editable copy: Share the copy, for someone who has "
                            + "Joy Creator. Send to Studio puts the character with its take and voice in a project. Menu, then "
                            + "the save icon, keeps the character in your Joy Creator folder.",
                    "avatar", null),
            new Topic("avatar_face_pins", "face pin|face pins|point of my face|pin my face|my smile pull|my face pull",
                    "In Avatar Studio's Set up, pick a part (not an arm or leg) and tap Face pins. Pick a point on "
                            + "the map of your face, then tap the character where it should pull. Drag a pin to move it; tap it"
                            + " for Strength or Remove. All pins turns every one up or down. Turn on Face in Perform to try "
                            + "them.",
                    "avatar", null),
            new Topic("avatar_shrug", "shrug|character+shrug|my shoulders|shoulder sensitivity|arms lift|head sinks",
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
                    "In Studio tap Add, then Character (Avatar Studio), and pick a ready-made one (Topps, Puddle, "
                            + "Stripes, Bolt, Bramble or Pip) or one of yours. It lands at the playhead on its own lane with "
                            + "its recorded performance and voice. Move, size and turn it like a sprite.",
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
                            + "sound tick Lips, Head, Eyes and blinks, Brows or Leaning, nudge Earlier or Later, then tap "
                            + "Read. Keep as driver leaves the video hidden and re-reads it if you move or trim it; Lock in "
                            + "keeps the keyframes.",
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
                    "With a scene open in Avatar Studio, tap the export button, top right. Video: Make the "
                            + "video, made in Studio at the scene's shape, as long as the longest take. One frame: Share the "
                            + "picture. Editable copy: Share the copy, for someone who has Joy Creator. Send to Studio puts "
                            + "each thing on its own layer with camera moves, takes and voices.",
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
            new Topic("avatar_mouth_sheet", "mouth sheet|sheet of mouths|mouths from a sheet|mouth chart|drawn mouths|wrong mouth|change which mouth",
                    "In Avatar Studio's Set up, pick the mouth, or the head, and tap Mouth sheet, then the picture with your "
                            + "mouths on it. Each is cut out, matched to its sound and put on at every head angle. If one is "
                            + "wrong, tap it there and pick its sound. Or give me the picture here and say which "
                            + "character it is for.",
                    "avatar", null),
            new Topic("avatar_rig_talk", "pins follow|pin follow|pin+shoulders|pins+shoulders|pin+sway|pins+sway|name a pin|rig by talking|rig my character",
                    "Tell me here, with your character open in Avatar Studio: \"pins 1 and 2 follow my shoulders, 4 and 5 sway\". "
                            + "I wire them, say which pins are missing and offer a fix; \"undo that\" takes back "
                            + "the last one. By hand: in Set up pick the part, find Shapes, and choose what blends each in.",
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
                    "Turn on Settings › Recording › Screen recording › Webcam as its own film (only shown if "
                            + "your phone can). Have the camera bubble open when you start. Then add either file in Studio and "
                            + "tap Add as linked pair; trimming and splitting follow both.",
                    "setup", null),
            new Topic("capture_when", "record on motion|record only on motion|record on sound|record only on sound|record only when"
                    + "|when to record|on motion or on sound|sound activated|voice activated|motion activated"
                    + "|record when something moves|record when there is sound",
                    "In Capture's Camera mode tap the quality (Full HD), then When to record: Always, On motion or On sound. On sound waits "
                            + "paused, records when it hears something and pauses after it goes quiet. Its Sensitivity and "
                            + "Post-roll are in Settings › Labs › Motion Lab.",
                    "record", null),
            new Topic("sprite_merge", "merge sprite sheets|merge sheets|merge my sheets|combine sprite sheets|combine my sheets"
                    + "|bake several sheets|bake all my sheets|sheets into one",
                    "In Sprite Lab's Export section, open Bake a new sheet and tap the sheets under merge in. All "
                            + "and None set them all (shown with two or more other sheets); hold a sheet to switch the whole "
                            + "run from the last one you tapped. Then tap Bake sheet + JSON.",
                    "spritelab", null),
            new Topic("sprite_rig", "build a rig|build a rig from my sprite sheet|build a rig from a sprite sheet"
                    + "|rig from a sprite sheet|rig from my sheet|avatar from a sprite sheet|avatar from my sheet"
                    + "|avatar from a sheet|viseme|mouth shapes for an avatar",
                    "In Sprite Lab, pick a cell and tag its mouth sound under Mouth shape. Then in the Export "
                            + "section open JSON and tap Build a rig: it makes an avatar in this project with those mouth "
                            + "shapes already matched, and opens Avatar Studio.",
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
                            + "Remove moves one to Trash, with Put back right there. To update, tap Update from a "
                            + "file, pick the newer .joypack and tap Update; the same button adds a new pack too. With no "
                            + "packs yet, the page says how to get one.",
                    "library", null),
            new Topic("shortcut_picture", "shortcut+picture|shortcut+icon|picture of a shortcut|home screen icon|home screen button|launcher icon"
                    + "|app icon|change the icon",
                    "Settings › Tools › Shortcuts and widgets: tap a button, then Picture. Take Its own, Joy Creator's, or A "
                            + "picture of yours…. A button already on your home screen changes too. The app itself keeps its "
                            + "own icon.",
                    "setup", null),
            new Topic("live_pill", "recording pill|export pill|exporting pill|live pill|little pill|pill at the top|pill at top"
                    + "|still exporting|export still running",
                    "While an export or other job runs, a small pill at the top of the lobby, Capture, "
                            + "Library and Settings shows its progress. It's only a status. A finished one fades after "
                            + "a few seconds; a failed one stays until you tap it.",
                    null, null),
            new Topic("joybot_red", "joybot is red|joybot red|why are you red|red joybot|joybot turned red|joybot blinking|joybot is yellow|yellow joybot"
                    + "|am i recording|is it recording|still recording|recording pill",
                    "When I'm red on a black circle, something is being recorded. Yellow and blinking means it's paused or "
                            + "waiting. Tap me: the first buttons stop it, show you what is being recorded, or pause it.",
                    null, null),
            new Topic("sprite_bg_key", "bg key|background key|sprite background|sheet background|background of my sheet"
                    + "|background from my sprite|key colour on a sheet|key color on a sheet|sprite eyedropper",
                    "In Sprite Lab, open Grid & slicing, tap Bg key, then tap the background colour on the sheet. "
                            + "Drag tol to catch more or less of it. Clear bg key brings the background back.",
                    "spritelab", null),
            // UX-GRP (12-22): picking, moving and pushing several things.
            new Topic("studio_pick_several", "move several|move everything|move them together|together+move|move+at once|move+several"
                    + "|pick several|select several|select more than one|pick more than one|multi select|select all",
                    "In the Studio, hold a clip, title, picture or sound on the timeline and let go: it's picked. Tap more, or "
                            + "slide a finger across them. Hold an empty spot and slide for a box. Drag any one of them and "
                            + "they all move; one Undo puts them back. After, at the bottom, picks everything from the "
                            + "playhead on. Tap an empty spot when you're done. Select, in the play row, starts it too.",
                    "studio", null, "select"),
            new Topic("studio_pick_settings", "picking settings|picking+setting|holding select|select settings|select+setting|hold select|hold+opens its drawer"
                    + "|buttons by my thumb|buttons by the thumb|what a box takes",
                    "In the Studio, hold Select, in the play row. There you choose what holding something on the timeline does "
                            + "(Picks it, or Opens its drawer), where the buttons for what is picked sit (By the thumb, or "
                            + "Above it), and what dragging a box takes (All it touches, or Only what is fully inside).",
                    "studio", null, "select"),
            new Topic("studio_together", "keep together|kept together|stay together|group things|group+objects|group+clips|ungroup|make a group"
                    + "|link objects|tie together|stick together|tied together|coloured line|colored line",
                    "In the Studio, pick two things or more (hold one, tap the others), then tap Together at the bottom. "
                            + "Or hold one, drag it onto another and wait for the yellow light. Nothing moves, but from then on they're picked and moved as one, and a coloured line ties "
                            + "them. Tap one again to pick just that one, and once more to work on it. To free them, tap "
                            + "one and tap Together again; to let only one go, pick just that one and tap Take out.",
                    "studio", null, "select"),
            new Topic("studio_stitch", "stitch|music moves when|music+moves with|sound moves when|sound+stay put|sound+own time|stop+music+moving"
                    + "|tie sound|sound+goes with",
                    "In the Studio, the small round stitch at the start of a sound says whether it goes with the clip above it. "
                            + "Closed, the sound moves whenever that clip does. Tap it to open it, and the sound keeps its own "
                            + "time whatever you do to the film; tap again to stitch it back. A short sound shows its stitch "
                            + "once you zoom in.",
                    "studio", null),
            new Topic("studio_push_tab", "everything after|make room|open a gap|close a gap|close the gap|push+along|slide everything|insert+space",
                    "Put the playhead where the gap should start, then drag the small arrow tab beside the playhead's time. "
                            + "Everything after it slides together, clips and sounds too: right opens a gap, left closes one. "
                            + "Whatever is under the playhead stays where it is. One Undo puts it back.",
                    "studio", null),
            new Topic("studio_pile", "behind another|behind+picture|behind+something|under another|covered by|reach+behind|what is on top",
                    "Hold the spot in the picture. If things overlap there, a list of them comes up, front to back: slide "
                            + "down to the one you want and let go, or let go first and tap it.",
                    "studio", null),
            // 12-22: what a new person asks first, in their words (tools/jvm-harness/help_questions.txt).
            new Topic("lost_drawing", "where did my drawing go|where are my drawings|where is my drawing|lost my drawing|"
                    + "drawing disappeared|drawing+gone|find+drawing|where+drawing|old drawing",
                    "Your drawing saved itself. In the lobby's JoyBrush room, the big picture (Carry on) opens your "
                            + "last one, and the Drawings row under it has the rest. The Library shows them too, under "
                            + "Drawings. If it was deleted: Settings › Folder and storage › Trash, hold it, then Restore.",
                    "joybrush", null),
            new Topic("uninstall_keep", "uninstall|delete the app|remove the app|reinstall|lose everything|lose my work|lose my stuff",
                    "Everything in your Joy Creator folder stays on the phone if the app is removed. Install it "
                            + "again, choose the same folder, and your work is back in the list. What goes is what lives only "
                            + "inside the app: your settings, and recordings made before you chose a folder. Settings › Folder "
                            + "and storage › Back up and restore makes a copy to keep somewhere else.",
                    "setup", null),
            new Topic("phone_full", "phone is full|phone+full|storage full|no space left|free up space|free up room|free+space|"
                    + "running out of space|taking up space|out of storage",
                    "Settings › Folder and storage › Films and space (or tap the storage line at the top of the lobby). Clear previews "
                            + "clears only what can be made again; your work is not touched. Films no project uses can go to Trash. "
                            + "Empty the Trash is what really frees that room.",
                    "space", null),
            new Topic("crash_report", "app crashed|crashed|crash report|crash+report|keeps crashing|keeps closing|app froze|app+closed|"
                    + "stopped working|app+freez",
                    "Just open it again: your work saves by itself. I then ask “Send this crash report?”. It holds "
                            + "the error, the app version, your phone's model and the Android version, never your pictures, "
                            + "words or file names. Send lets you pick where it goes, Not now throws it away, and See what's "
                            + "in it shows it first. Nothing is sent unless you tap Send.",
                    null, null),
            new Topic("privacy_app", "private|privacy|stuff+private|do you spy|collect my data|my data|tracking|who can see|"
                    + "see my videos|need an account",
                    "Your work stays on your phone, in the folder you chose. There is no account, no ads and no "
                            + "tracking. If you connect an AI, what you ask me goes to that AI service. Remote shows this phone to "
                            + "browsers on your Wi-Fi only while you turn it on. Videos can hold where "
                            + "you filmed them, but only if you switch on Settings › Recording › Location in video files. "
                            + "Settings › Privacy can lock the app.",
                    null, null),
            new Topic("offline_use", "need the internet|need internet|need+wifi|work offline|works offline|offline|without internet|"
                    + "without wifi|no internet",
                    "Recording, drawing, editing and backups all work with no internet. It is only needed for "
                            + "talking to an AI through me, downloading a speech model the first time you make captions, and "
                            + "checking for updates.",
                    null, null),
            new Topic("app_cost", "cost money|costs money|does this cost|does it cost|is it free|is this free|how much is|"
                    + "how much does|have to pay|subscription|cost+app",
                    "There is no subscription, no account and no ads. Talking to me in your own words needs an AI "
                            + "service, and there are free ones: say “connect an AI” and I'll set one up with you. Some "
                            + "services charge you directly. Everything on the buttons, and questions like this one, work "
                            + "without it.",
                    null, null),
            new Topic("app_theme", "app look different|look+app|change the theme|app theme|dark mode|light mode|app colours|"
                    + "app colors|colour of the app|color of the app",
                    "Settings › Appearance › Theme and language, then Theme: Joy Creator (black and greys, "
                            + "with colour where you act) or Faded Night (pure black, no colour). There is no light theme. The "
                            + "same screen has the language.",
                    "setup", null),
            new Topic("app_language", "app's language|app language|change the language|language of the app|change+language|"
                    + "app in spanish|app in my language",
                    "Settings › Appearance › Theme and language, then Language, and pick one; the app starts "
                            + "again in it. My own language is separate: Settings › Studio › Joybot's language.",
                    "setup", null),
            new Topic("new_project", "start a new video|start+video|new video|new project|start+project|make a video|make a movie|"
                    + "edit a video|start editing|edit my video|video from photos|video from a photo|video+from pictures|movie+photos",
                    "In the lobby, tap Project in the New row. Start new project asks what you start from: "
                            + "Browse device (photos or videos), Your recordings, Sound or Start from a template. Pick one and the Studio opens. "
                            + "Sound is for a podcast, a voiceover or music with no film. Already have the video in the Library? Hold it and tap Open in Studio.",
                    "studio", null),
            new Topic("send_video", "share+movie|share+film|video+someone|video+to someone else|clip+whatsapp|video+whatsapp|"
                    + "send+video|send+finished+video|share+finished+video|send+friend|share+video|share+friend|send it to|email+video|whatsapp|post it|"
                    + "post+video|email+movie|send+movie|send+film|send+clip|give+video+friend|text+video",
                    "In the Library, hold it and tap Share, then pick the app. Too big to send? Open the video, tap "
                            + "me and pick Shrink to send. (If Location in video files is on in Settings, "
                            + "the video says where it was filmed.)",
                    "library", "player_share"),
            new Topic("rename_file", "rename a video|rename+video|rename+recording|rename a file|rename+file|rename+drawing|"
                    + "change+name+video|change the name of",
                    "In the Library, hold it, tap Rename and type the new name. Everything that uses it follows, and "
                            + "one Undo takes it back.",
                    "library", "player_rename"),
            new Topic("to_gallery", "my gallery|phone's gallery|to the gallery|in gallery|save to gallery|camera roll|photos app|"
                    + "google photos",
                    "In the Library, hold the video and tap Save to gallery: a copy goes where your gallery app can "
                            + "see it, and yours stays. For many at once, tap Choose several at the top first.",
                    "library", null),
            new Topic("player_tools", "scissors|quick edit|quick edits|edit in the player|flags|finish flag",
                    "Open a video from the Library and tap me: Clean my voice, the two flags "
                            + "(Delete before here and Delete after here), Cut out this bit, Remove the silences, Steady it, "
                            + "turning, cropping, looks, captions, speed, a GIF and more. Want them on the player itself? In "
                            + "Player look… tap Scissors on the player. Your original is never changed.",
                    "library", null),
            new Topic("player_look", "player look|look+player|graffiti|black+around|ambient|light around|glow+film|round play|slanted play|"
                    + "play+middle|earlier look|old look+player|new look+player|sound wave+player|old sound wave|coloured sound wave|colored sound wave",
                    "Open a video, tap me, then Player look…: Light around the film, Graffiti around it or Black around it, "
                            + "Slanted play buttons or Round play button, and Coloured sound wave or Old sound wave. The earlier "
                            + "look puts play back in the middle of the film; The new look takes it away again. It stays like "
                            + "that for every video.",
                    "library", "player_look"),
            new Topic("player_buttons", "small window|picture in picture|floating video|loop+video+player|play+over and over|play again and again|"
                    + "captions+player|subtitles+player|fill the screen|frame by frame|exact frame|find+frame",
                    "Tap the film and its buttons show. Beside play: loop, Save this frame, turn, and the speed. Above the "
                            + "bar: small window, Captions and Fill the screen. Captions listen to the film once, on your phone. For one "
                            + "exact frame, slide on the bar, then move your finger up: the higher, the finer, and the frames beside "
                            + "it show.",
                    "library", null),
            new Topic("player_trim", "trim a video quickly|trim+quick|trim+video|cut the start|cut the beginning|cut the end off|"
                    + "cut+beginning|shorten+video|make+video+shorter|delete before|delete after",
                    "Open the video from the Library, stop where it should start, tap me, then "
                            + "Delete before here. For the end, stop where it should finish and tap Delete after here. Your "
                            + "original is never changed, and Undo in my row takes a cut back.",
                    "library", null),
            new Topic("player_cut_middle", "middle of a video|out of the middle|cut+middle|cut a bit out|cut+bit+video|remove+middle|"
                    + "remove a part of a video",
                    "Open the video from the Library, stop where the bit starts, tap me, then "
                            + "Cut out this bit. Slide From and To round the bit and tap Do it: the rest closes up. Your "
                            + "original is never changed. In the Studio: Split at both ends of the bit, select it and tap "
                            + "Delete.",
                    "library", null),
            new Topic("player_turn", "right way up|video+sideways|video+upside|upside down|turn my video|rotate+video|turn+video|"
                    + "video is sideways|turn it round|straighten",
                    "Open the video from the Library, tap me, then Turn or straighten…: Turn right, Turn left, "
                            + "Upside down, or Straighten for a crooked horizon. Your original is never changed. In the "
                            + "Studio, select the clip and tap Rotate.",
                    "library", null),
            new Topic("player_speed", "speed+player|watch it faster|watch+faster|play it faster|playback speed",
                    "In the player, tap the 1× button beside play and pick a speed: it changes how it plays, and nothing is saved. "
                            + "To make the video itself faster or slower, tap me, then Speed, GIF, loop…: 2× speed, Slow motion, "
                            + "Time-lapse or Any speed. Your original is never changed.",
                    "library", null),
            new Topic("player_clean", "clean+voice+player|clean+sound+player|preview the clean|before keeping|hear it before|"
                    + "wind noise|wind+noise|background noise|remove+noise|rid+noise",
                    "Open the video from the Library, tap me, then Clean my voice: it takes out "
                            + "noise, like wind and fans, room echo and hum. It plays the cleaned one straight away. Tap "
                            + "“Edited · see original” at the top left to hear the two in turn. Undo takes it off; Save as new "
                            + "video keeps it as a file.",
                    "library", null),
            new Topic("player_original", "edited copy|is my original safe|original safe|original video|back to the original|"
                    + "back to original|where does my edit|where+edit+go|undo+player|undo+edit+video|see original|undo",
                    "Your original is never changed. The player only remembers your edits and plays the video with "
                            + "them; “Edited · see original” at the top left flips between the two. Undo in my row takes back "
                            + "the last one, and Back to original takes off all of them. Save as new video makes a real file "
                            + "beside the original.",
                    "library", "player_undo"),
            new Topic("player_words", "captions+player|title+player|music+player|blur+player|auto fix|fix+dark|caption|add+title|"
                    + "add+music",
                    "Open the video from the Library and tap me. Captions, title, blur… has Captions, Title or logo "
                            + "and Blur faces. Sound… has Even out the sound, Add music and Take out the sound. Black & white, "
                            + "looks… has Auto fix, for a dark or tinted video. Each is an edit you can Undo; Save as new "
                            + "video makes a file.",
                    "library", null),
            new Topic("capture_self", "switch to the front camera|film myself|film me|record myself|front camera|selfie|switch camera|switch+camera|other camera|"
                    + "turn the camera round|flip the camera",
                    "In Capture, pick Camera at the top and tap Switch camera, beside the big round button; tap it "
                            + "again to go back. Then tap the big button to start. The picture shows you while you record.",
                    "record", null),
            new Topic("capture_audio", "microphone button|microphone|record sound|only sound|just sound|sound only|record audio|"
                    + "record my voice|audio recorder|voice memo|record+song",
                    "Open Capture and pick Audio at the top: it records only sound. Tap Record; you can Pause, drop "
                            + "a Bookmark, then Stop and save. It lands in the Library under Recordings. To record your voice "
                            + "over a video, use the Studio's Add, then Record voiceover.",
                    "record", null),
            new Topic("capture_wont", "won't record|wont record|won't it record|not recording|can't record|cant record|doesn't record|"
                    + "didn't record|recording+work|camera+not work|camera is black|camera+black",
                    "Look at what Capture says. If it asks for the camera or microphone, tap Allow and say yes. If "
                            + "the camera didn't start, another app may be using it: close that and try again. If the phone is "
                            + "full, free some room in Settings › Folder and storage › Films and space. If it only waits, set When to "
                            + "record to Always. For the screen, Android asks first and you say yes.",
                    "record", null),
            new Topic("studio_vertical", "vertical|tiktok|reel|9:16|shorts|portrait video|make+tall|instagram|make this square|"
                    + "square video|shape of my video",
                    "Tap Film shape in the tool strip and pick 9:16 Portrait. A wide video then sits in the middle with "
                            + "black bars; to fill the screen, tap Crop and drag the box to the part you want. Undo puts it "
                            + "back.",
                    "studio", null, "canvas"),
            new Topic("studio_music", "music or sound|add a sound|sound effect|add+sound|own+mp3|background tune|background+tune|add a tune|"
                    + "music behind|music under|add music|put music|background music|add a song|song+video|put+song|"
                    + "my own music|music+video",
                    "Move the playhead to where the music should start, tap Add in the tool strip, then Music or "
                            + "sound, and pick the song. It lands on its own lane. Select it and tap Sound to make it quieter or louder.",
                    "studio", null, "add_asset"),
            new Topic("studio_duck", "music+quieter when|quieter+talk|music+when i talk|"
                    + "quieter when|music quieter|music+quieter|music+talk|lower the music|duck|music too loud|"
                    + "music is too loud|hear my voice over",
                    "Music you add goes down by itself while somebody talks, in the video or on another lane, and comes back "
                            + "after. How far is on its card, Step back for a voice, in the music's Effects tab; add the card there "
                            + "to older music. To turn music down everywhere, select it and tap Sound. Duck under…, on the "
                            + "menu of the music lane's name, writes it as volume points you can move by hand.",
                    "studio", null, "mute"),
            new Topic("studio_cut_mistake", "mess up|messed up|cut out the part|cut out a part|cut+mistake|remove+mistake|cut+part|"
                    + "remove a part|take out a part|cut out the bit",
                    "Stop where the bad part starts and tap Split; stop where it ends and tap Split again. Select "
                            + "the piece between and tap Delete: the gap closes up. Or open Transcript and strike the words "
                            + "you don't want. The Undo arrow, left of Play, brings it back.",
                    "studio", null, "split"),
            new Topic("studio_join", "join two|join+video|two videos together|put+videos+together|combine+video|merge+video|"
                    + "stick+together|another clip after",
                    "Tap Add in the tool strip, then Video clip, tap the videos in the order you want them, then "
                            + "Add. They line up one after another. For a soft change between two, tap Transitions and pick "
                            + "Crossfade.",
                    "studio", null, "add_asset"),
            new Topic("studio_colours", "colours look better|colors look better|colour+better|color+better|brighter|too dark|lighting|"
                    + "colour correct|color correct|contrast|saturation|look warmer|more colourful|more colorful",
                    "Select the clip and tap Filter in the tool strip. Pick a look, or slide Exposure, Contrast, "
                            + "Saturation, Temperature and more. To grade everything at once, tap Add, then FX adjustment "
                            + "layer.",
                    "studio", null, "filter"),
            new Topic("studio_fade", "fade in|fade out|fade+out|fade to black|fade the music|fade+music|fade+sound|fade a clip",
                    "Sound: open the clip's drawer and slide Fade in and Fade out. Pictures and titles: drag the "
                            + "little knob at the start or end of its bar on the timeline. Between two video clips: tap "
                            + "Transitions, then Crossfade or Fade to black.",
                    "studio", null, "transitions"),
            new Topic("studio_blur_face", "blur a face|blur+face|hide a face|hide+face|blur something|blur+out|pixelate|censor a face|"
                    + "blur+number plate|blur part",
                    "Quickest: open the video from the Library, tap me, then Captions, title, blur… and Blur faces. The "
                            + "blur follows each face, and your original is never changed. For anything else, in the Studio: "
                            + "tap Add, then FX adjustment layer, add Gaussian Blur, then in its Mask tab tap + and turn on "
                            + "Show only inside the box. That one stays where you put it.",
                    "studio", null),
            new Topic("studio_zoom", "zoom in|zoom on|zoom+video|zoom+clip|zoom+picture|ken burns|slow zoom|close up",
                    "A picture: double-tap it, tap the animation button on its Transform tab and pick Zoom In or "
                            + "Zoom Out. A video that slowly zooms: add it with Add, then Video overlay (PiP), open its "
                            + "Transform tab, tap the ◇ beside Scale, then move the playhead and change Scale. A main clip can "
                            + "only be made bigger the whole way through: tap it and pull a corner.",
                    "studio", null),
            new Topic("studio_place", "move something|move+screen|resize|make+bigger|make+smaller|move a picture|move the picture|"
                    + "move the title|move+text|move+picture|place it|position",
                    "Tap it, in the picture or on the timeline, and handles appear: drag inside to move it, pull a "
                            + "corner to resize it, use the arc above it to turn it. For exact numbers, double-tap it and use "
                            + "its Transform tab. To move it in time, drag its bar on the timeline, or use its Move tab.",
                    "studio", null),
            new Topic("studio_move_tab", "move tab|lanes tab|move in time|line up|change lanes|another lane|start here",
                    "Double-tap a picture, title, video overlay, sprite or sound and open its Move tab. Lane puts it "
                            + "in front of or behind others, Time has Start here, End here and Full length, and Line up snaps "
                            + "it to its neighbours. To move it on the screen, drag it in the picture instead.",
                    "studio", null),
            new Topic("studio_remove_background", "remove the background|remove+background|background+video|green screen|greenscreen|"
                    + "cut out a person|background+gone|change the background",
                    "If the background is one plain colour, like a green screen: tap Add, then Video overlay (PiP), "
                            + "and pick that video. Double-tap it, open its Green screen tab, turn on Key out a colour, tap "
                            + "Pick from video and tap the colour, then slide Tolerance until it's gone. In a video I can't cut "
                            + "a person out of an ordinary background; a Mask can hide the edges. In a photo I can, and a picture "
                            + "on a plain background too: ask me.",
                    "studio", null, "add_asset"),
            new Topic("photo_person", "person+photo|person+picture|cut out my mom|cut out my dad|cut+my mom|cut+my dad|someone+photo|"
                    + "hearts+around|stars+around|cut us out",
                    "Put the photo in your Library, then ask me here, by its name: who to cut out, and hearts or stars round "
                            + "them if you like. Say where they stand, like the one on the left. Each comes back as its own "
                            + "see-through picture you can lay over the photo, and the photo stays as it was. It needs an AI "
                            + "connected to me.",
                    "library", null),
            new Topic("studio_reverse", "reverse|backward|rewind a video|play+back to front",
                    "There is no reverse yet. The nearest: select the clip, tap Loop, pick Ping-pong and extend it. "
                            + "It plays forward, then backward (for clips up to 30 seconds), and the export does the same.",
                    "studio", null, "loop"),
            new Topic("studio_freeze", "freeze frame|freeze+frame|freeze the picture|freeze+video|pause on a frame|hold a frame|"
                    + "hold the last frame|still frame",
                    "Stop on the frame you want and tap Split. Select the piece before the cut, tap Loop and pick "
                            + "Still, then extend it: its last frame holds for as long as you make it.",
                    "studio", null, "loop"),
            new Topic("studio_no_sound", "nothing comes out|speaker+nothing|out of the speaker|"
                    + "audio+missing|sound+gone|why is it silent|video+silent|hear anything|"
                    + "no sound|can't hear|cant hear|no audio|sound is gone|sound+gone|sound not working|sound+missing|"
                    + "silent video|video is silent",
                    "Select the clip and look at the Sound tool: if it says Muted, tap it and tap the speaker, and "
                            + "raise the bar. For a video overlay or a sound, double-tap it and check Mute at the top. A lane "
                            + "has its own speaker too. While you record a voiceover, playback is muted unless headphones are "
                            + "in. Then check the phone's own volume.",
                    "studio", null, "mute"),
            new Topic("studio_overlay", "video on top|video over|video on top of|two videos at once|side by side|picture in picture|"
                    + "picture-in-picture|pip|small video|split screen",
                    "Tap Add, then Video overlay (PiP), and pick the second video. It lands on top as its own layer: "
                            + "drag it to place it, pull a corner to size it, and double-tap it for its drawer. Its own sound "
                            + "is on; Mute, in the drawer, turns it off.",
                    "studio", null, "add_asset"),
            new Topic("studio_hide_lock", "hide a layer|hide+layer|lock a layer|lock+layer|lock+clip|stop it moving|hide+clip|hide+picture",
                    "Double-tap the picture, title, overlay, sprite or visualizer. In the round buttons at the top "
                            + "of its drawer, Hide (the eye) takes it out of the picture without deleting it, and Lock (the "
                            + "padlock) stops it being moved. Each is one Undo. Sounds have Lock and Mute.",
                    "studio", null),
            new Topic("joybrush_new", "start a drawing|start+drawing|new drawing|make a drawing|start drawing|new canvas|new page",
                    "In the lobby's JoyBrush room, tap New: a page the size of your screen. Hold it instead to pick "
                            + "a size: square, wide, tall, A4 or from a photo. Already in JoyBrush: Joybot → Files → New "
                            + "drawing.",
                    "joybrush", null),
            new Topic("joybrush_colour", "change the colour|change the color|change colour|change color|change+colour|change+color|"
                    + "pick a colour|pick a color|choose+color|choose+colour|colour wheel|color wheel|other colour",
                    "In JoyBrush, tap the round colour button on the tool strip. Turn the ring for the colour, and "
                            + "use the triangle for how rich and how light. Recent colours are one tap on the strip. To take a "
                            + "colour from your picture, drag the colour button onto it and lift.",
                    "joybrush", null),
            new Topic("joybrush_erase", "erase|eraser|rub out|rubber|remove a line",
                    "In JoyBrush, tap the Eraser on the tool strip and rub out. Tap it again for the other erasers, "
                            + "and hold it for its settings. To empty a whole layer, tap the layer, tap it again, then Clear "
                            + "layer. Undo brings anything back.",
                    "joybrush", null),
            new Topic("joybrush_add_layer", "add a layer|add+layer|new layer|add another layer|make a layer",
                    "In JoyBrush, tap the Layers button at the top right, then the + at the top of the column: a new "
                            + "layer lands above the one you're on. Tap a layer to draw on it; tap it again for its options.",
                    "joybrush", null),
            new Topic("joybrush_straight", "straight line|straight+line|draw straight|ruler|straight edge|draw a circle|draw a square|"
                    + "draw+shape",
                    "In JoyBrush, tap Tools at the top, then Ruler under Rulers and guides. Drag its ends where you "
                            + "want them, then draw along it. The same list has Grid and Perspective. I can also draw a shape "
                            + "for you if you ask me.",
                    "joybrush", null),
            new Topic("joybrush_photo", "photo in my drawing|photo+drawing|picture in my drawing|picture+drawing|image+drawing|"
                    + "put a photo|import a picture|trace|draw over a photo|paint over+photo|photo+draw",
                    "In JoyBrush, tap Joybot, Files, then Bring in pictures…, and pick your photos. Each lands on "
                            + "its own layer, ready to move and size, and one Undo takes them away. To paint on a photo at its "
                            + "own size, hold it in the Library and tap Paint in JoyBrush.",
                    "joybrush", null),
            new Topic("joybrush_save_picture", "save my drawing as a picture|drawing as a picture|save+drawing+picture|drawing+png|save+png|export my drawing|export+drawing|"
                    + "drawing+gallery|drawing as an image|drawing as a photo",
                    "In JoyBrush, tap Joybot, Files, Export…. Pick Whole drawing and Flat picture, then Export ›. "
                            + "The PNG goes in your Joy Creator folder and shows in the Library. The drawing itself saves by "
                            + "itself, so you never need this just to keep it.",
                    "joybrush", null),
            new Topic("joybrush_animate", "make an animation|make+animation|animate my drawing|animate+drawing|animate|draw an animation|"
                    + "flipbook|flip book|frame by frame|add a frame",
                    "In JoyBrush, tap Tools at the top, then Animation board, and drag out where it goes. Draw your "
                            + "first frame, tap + under the board for the next one, and draw again. The play button under the "
                            + "board shows it moving, and the onion skin button shows the frames beside it faintly. Its export "
                            + "icon makes a GIF, or sends it to the Studio.",
                    "joybrush", null),
            new Topic("joybrush_hide_ui", "hide the buttons|hide+button|hide the menu|hide+tools|full screen|fullscreen|buttons are gone|"
                    + "buttons+gone|buttons disappeared|tools disappeared",
                    "In JoyBrush, tap the drawing with four fingers at once: the buttons go and only your picture "
                            + "stays. Four fingers again brings them back.",
                    "joybrush", null),
            new Topic("joybrush_undo", "undo+drawing|undo a stroke|undo+joybrush|redo|undo+finger|two finger|undo a mistake|undo",
                    "In JoyBrush, Undo and Redo are at the top left. Or tap the drawing with two fingers to undo, "
                            + "and three to redo.",
                    "joybrush", null),
            new Topic("joybrush_turn_page", "turn the page|turn+page|rotate the page|rotate+drawing|rotate+canvas|move the page|move+canvas|"
                    + "turn+drawing|move around",
                    "In JoyBrush, use two fingers on the drawing: drag to move the page, pinch to zoom, twist to "
                            + "turn it. One finger paints until you use a pen; after that it selects. To make one finger move the "
                            + "page, tap Joybot, then Fingers and pen, then Present.",
                    "joybrush", null),
            new Topic("joybrush_fingers", "finger mode|finger modes|finger+settings|pen settings|fingers+do|finger+do|present mode|kids mode|"
                    + "draw mode|lock+turning|lock+rotation|lock+zoom|stop+turning|page+keeps turning|page+turns by itself|"
                    + "finger+paint|finger+draw|fingers+paint|change+gesture|what+gestures|toddler+draw|child+draw|kid+draw|kids+draw|"
                    + "palm+draw|three fingers|four fingers",
                    "In JoyBrush, your fingers and pen have three modes. Draw: the pen draws, one finger "
                            + "selects and two move the page (one finger paints until you use a pen). Present: one finger moves the "
                            + "page and never paints, and zooming and turning are locked. Kids: every finger paints, and one Undo takes back the "
                            + "lot. Tap Joybot, then Fingers and pen, to switch. Or tell me here: "
                            + "“switch to present”, “lock turning”.",
                    "joybrush", null),
            new Topic("delete_drawing", "delete a drawing|delete+drawing|throw away a drawing|remove+drawing",
                    "In the lobby's JoyBrush room, open Drawings, hold the drawing and tap Delete. Or hold it in the "
                            + "Library and tap Move to Trash. It waits in Trash, so you can get it back.",
                    "joybrush", null),
            new Topic("avatar_me", "cartoon of me|cartoon+me|cartoon+talk|character that talks|cartoon that talks|animated me|"
                    + "talking character|avatar of me|looks like me",
                    "I can't turn a photo into a cartoon, but a character can move and talk as you do. In Avatar "
                            + "Studio, tap Menu and pick one (Topps, Puddle, Stripes, Bolt, Bramble or Pip), then in Perform "
                            + "tap Face to drive it with your own face, or Mic for just your voice. The red dot records it, "
                            + "and the export button makes a video. For one that looks like you, draw it, then Menu, Create "
                            + "new avatar.",
                    "avatar", null),
            new Topic("avatar_ready_made", "ready made|ready-made|readymade|starter+character|built in character|built-in character|topps|"
                    + "puddle|stripes|bolt|bramble|characters+come with",
                    "There are six: Topps, Puddle, Stripes, Bolt, Bramble and Pip. In Avatar Studio, tap Menu, top "
                            + "left: they stand after your own characters. Tap one to open it, then play it in Perform. In the "
                            + "Studio: Add, then Character (Avatar Studio).",
                    "avatar", null),
            new Topic("avatar_change_look", "character's face|character's hair|character's clothes|change+character|change+face|change+hair|"
                    + "change+clothes|change+outfit|dress up|dress+character|new clothes",
                    "In Avatar Studio's Set up, tap the part, then Change its picture for another drawing, or Its "
                            + "looks if it has several. Colour sets recolours hair or clothes. Edit in JoyBrush paints on the "
                            + "part. There is no dress-up screen with ready clothes yet.",
                    "avatar", null),
            new Topic("avatar_delete", "delete a character|delete+character|remove a character|remove+character|delete+avatar|"
                    + "remove+avatar",
                    "In Avatar Studio tap Menu, hold the character's card and tap Remove, then Remove again. The "
                            + "ready-made ones stay.",
                    "avatar", null),
            new Topic("avatar_mouth_still", "mouth moving|mouth+move|mouth not moving|mouth doesn't|lips+move|not talking|doesn't talk|"
                    + "won't talk",
                    "In Perform, hold Hold to talk. If the mouth moves, turn on Mic or Face and allow the microphone "
                            + "or camera. If it doesn't, no part is marked as the mouth: in Set up tap the mouth drawing, tap "
                            + "What is this? and pick Mouth. In the Studio, tap the character, then Lip sync to the voice.",
                    "avatar", null),
            new Topic("title_cool", "cool title|nice title|fancy title|movie title|title look|make a cool title|fancy words|"
                    + "fancy text|3d text|metal text|gold text|fire text|neon text",
                    "Open TitleScreen from the lobby, type your words and pick a look from the pictures. Adjust this look "
                            + "brings the sliders, and + Pieces there adds fire, rust, glass or lightning. Then tap Use in "
                            + "Studio to put it on a video, or Share for a picture or video of it.",
                    "textlab", null),
            new Topic("studio_words_on_video", "words on my video|words on+video|words+video|text on+video|text+video|put a title|"
                    + "title on my video|title+video|write on my video|write+video|add text|add words|add a title",
                    "Move the playhead to where the words should appear, tap Text in the tool strip and type. Drag "
                            + "the words to place them. The Look row in the drawer dresses them like a film title. For the "
                            + "words you speak, use Transcript, then Captions.",
                    "studio", null, "text"),
            new Topic("music_video", "music video|video for my song|video from a song|lyric video|video to music",
                    "In the lobby tap Project, then Start from a template, and pick Music visualiser: add a cover "
                            + "picture, your song and its name, and it builds a video that moves to the music. Or in "
                            + "MusicScape tap A song, pick a look and tap Share a video. To add your own clips, tap Use in "
                            + "Studio instead.",
                    "vislab", null),
            new Topic("vislab_export", "this look on|look on+video|export+vislab|save+vislab|vislab+video|vislab as a video|look as a video|record+vislab|"
                    + "visualizer+video|visualiser+video|export this look|export",
                    "In MusicScape tap A song and pick your song, choose a look, then tap Share a video on the picture: "
                            + "Tall, Square or Wide, 15 seconds up to the whole song, from the beginning or from where it is "
                            + "now. Tap Share when it is ready. To add clips or words first, tap Use in Studio.",
                    "vislab", null),
            new Topic("vislab_song", "my own song|use my song|own music|play my song|choose a song|pick a song|different song|"
                    + "change the song|change+song|change the music",
                    "In MusicScape, tap A song and pick one from your phone (MIDI and .mod files too), or Microphone "
                            + "to follow the sound in the room.",
                    "vislab", null),
            new Topic("make_gif", "a gif|make+gif|animated gif|gif+video|gif from|video into a gif",
                    "From a video: open it from the Library, tap me, then Speed, GIF, loop… and Make a GIF, slide From "
                            + "and To (up to 15 seconds) and tap Do it. From a drawing: a JoyBrush Animation board's export "
                            + "icon has GIF. From a sprite: in Sprite Lab's Clips tab, tap a clip, then Send as GIF.",
                    "spritelab", null),
            new Topic("sprite_from_video", "sprite sheet from a video|sheet from a video|video into a sprite|video+into+sprite|sprite+from+video|frames from a video|"
                    + "frames+from+video|turn+video+sprite",
                    "Start a new sprite sheet and pick a video instead of a picture. Drag the ends of the strip to the part "
                            + "you want, choose how many frames, and tap a frame to leave it out. The box below it takes a "
                            + "plain background away. Import makes the sheet, with a clip that plays it.",
                    "spritelab", null),
            new Topic("sprite_studio", "sprite in studio|sprite into studio|use in studio|sprite in a video|animation into my video",
                    "In Sprite Lab, open the Out tab (last icon at the top) and tap Use in Studio: what the strip plays "
                            + "becomes a layer of this project and Studio opens on it. For a saved clip, tap it in the Clips "
                            + "tab first; Use in Studio is there too.",
                    "spritelab", null),
            new Topic("drawings_to_sprite", "drawings into a sprite|drawing+sprite|picture+into+sprite|make a sprite|make+sprite sheet|"
                    + "create a sprite|make a game character",
                    "In JoyBrush, tap Tools, then Sprite board, and draw one picture in each square. Its export icon "
                            + "has Open in SpriteLab. For drawings you already have as separate pictures: in the Studio tap "
                            + "Sprites, then Image sequence from files…. For one picture with a grid of drawings: open it in "
                            + "Sprite Lab, and on the Slice tab tap Detect.",
                    "spritelab", null),
            new Topic("joybot_off", "turn you off|turn joybot off|turn+joybot+off|hide you|hide joybot|hide+joybot|get rid of you|"
                    + "get rid of joybot|stop talking|be quiet|shut up|stop reading|leave me alone",
                    "You can quiet me: the speaker icon at the top of this chat stops me reading out loud, and in ⚙, "
                            + "under How Joybot arrives, I can come in more quickly and quietly. My button itself stays; there "
                            + "is no switch that hides it. I never do anything until you ask.",
                    null, null),
            new Topic("joybot_private", "tell you private|what i tell you|do you share|do you store|who sees this chat|is this chat|"
                    + "chat+private|where do my messages",
                    "With no AI connected, nothing you type leaves your phone. With one connected, your message, an "
                            + "outline of the open project and any picture you attach go straight to the service you chose, "
                            + "and its own privacy rules apply. Your key is kept locked on your phone. We have no servers.",
                    null, null),
            new Topic("joybot_undo", "undo what you|undo+joybot|undo+you did|take back what you|you broke|you did it wrong|your history"
                            + "|joybot history|list+you changed|what+you changed|which edits are mine|which edits are yours",
                    "The button on the card under what I did says what it takes back, like “Undo Joybot's title”. Your own "
                            + "edits stay. Ask “what did you change?” for everything I changed in this project, each with its "
                            + "own Undo. After a big job, the Review card has Undo Joybot from here for each change.",
                    null, null),
            new Topic("joybot_clear_chat", "delete the chat|delete+chat|clear the chat|clear+chat|new chat|start over+chat|chat history",
                    "There is no button for that yet. A project's chat lives with the project and goes when it does. "
                            + "In the lobby and the other rooms, the chat starts fresh when you close Joy Creator completely.",
                    null, null)));

    /**
     * L37: no answer about a place on the launch list, nor a topic listed by itself as {@code help_<id>}
     * (the Play build lists {@code help_capture_screenshot}: it has no Screenshot shortcut).
     */
    public static boolean shown(@NonNull Topic t) {
        return !com.fadcam.launch.LaunchList.hiddenRoute(t.route)
                && !com.fadcam.launch.LaunchList.hidden("help_" + t.id)
                && !("studio_motion_blur".equals(t.id) && com.fadcam.launch.LaunchList.hidden(t.id));
    }

    /** The best topic for a question asked nowhere in particular, or null. */
    @Nullable
    public static Topic find(@NonNull String question) {
        return find(question, JoybotWords.english(), IdeaEngine.Room.LOBBY);
    }

    /**
     * P074: the best topic for a question in Joybot's language: the English words, or the language's own words for each
     * topic ({@link JoybotWords#helpScore}), whichever fits longer. Between topics that fit about as well, the one about
     * the {@code room} the person is standing in wins: "how do I change the colour" is a different question in each.
     */
    @Nullable
    public static Topic find(@NonNull String question, @NonNull JoybotWords words, @NonNull IdeaEngine.Room room) {
        boolean english = words.isEnglish() || words.helpKeyCount() == 0;
        String q = english ? normalise(question) : spaced(question);   // another language's words are not English ones misspelt
        String local = english ? null
                : " " + question.toLowerCase(Locale.ROOT).replaceAll("[“”\"?!.,¿¡？！。，、«»„:;]", " ")
                .replaceAll("\\s+", " ") + " ";
        Topic best = null;
        int bestLen = 0;
        for (Topic t : TOPICS) {
            if (!shown(t)) continue;
            int s = score(t, q);
            if (local != null) s = Math.max(s, words.helpScore(t.id, local));
            if (s > 0) s += here(t, room);
            if (s > bestLen) {
                best = t;
                bestLen = s;
            }
        }
        // Better to say he doesn't know than to answer another question.
        if (best != null && english && HelpWords.beside(best, q)) return null;
        return best;
    }

    /** {@link #find(String, JoybotWords, IdeaEngine.Room)} asked nowhere in particular. */
    @Nullable
    public static Topic find(@NonNull String question, @NonNull JoybotWords words) {
        return find(question, words, IdeaEngine.Room.LOBBY);
    }

    /** What a topic about the room the person is in is worth on top of its words. */
    private static final int HERE = 6;

    /** {@link #HERE} for a topic about {@code room}, else 0. The player's topics are named player_…: it has no route. */
    static int here(@NonNull Topic t, @NonNull IdeaEngine.Room room) {
        if (room == IdeaEngine.Room.LOBBY) return 0;
        if (room == IdeaEngine.Room.PLAYER) return t.id.startsWith("player_") ? 2 * HERE : 0;
        return room.name().toLowerCase(Locale.US).equals(t.route) ? HERE : 0;
    }

    /** The question as {@link #score} reads it: misspelt words put right, lower case, padded, punctuation as spaces. */
    @NonNull
    static String normalise(@NonNull String question) { return spaced(HelpWords.mend(question)); }

    private static String spaced(String question) {
        // NAME-1 (12-18): the rooms' names MusicScape and TitleScreen read as their ids, so every vislab / textlab key fits them
        return " " + question.toLowerCase(Locale.US).replaceAll("[“”\"?!.,]", " ")
                .replaceAll("\\bmusic ?scapes?\\b", "vislab").replaceAll("\\btitle ?screens?\\b", "textlab")
                .replaceAll("\\s+", " ") + " ";
    }

    /**
     * How well a topic fits a {@link #normalise normalised} question: its longest matching key, 0 for none.
     * A key with a + is words in any order, each at the start of a word: "undo+mistake" fits "I made a mistake,
     * how do I undo it". It is worth all its letters.
     */
    static int score(@NonNull Topic t, @NonNull String q) {
        int best = 0;
        for (String k : t.keys) best = Math.max(best, fit(k, q));
        return best;
    }

    /** How well one key fits: all its letters word for word, a little less with its words apart ({@link HelpWords#loose}). */
    static int fit(@NonNull String k, @NonNull String q) {
        if (k.indexOf('+') > 0) {
            int letters = 0;
            for (String w : k.split("\\+")) {
                if (!q.contains(" " + w)) return 0;
                letters += w.length();
            }
            return letters;
        }
        // Only at the start of a word: "ums" is not in "drums", nor "title on my video" in "subtitle on my video".
        if (q.contains(k.charAt(0) == ' ' ? k : " " + k)) return k.length();
        return k.indexOf(' ') > 0 ? HelpWords.loose(k, q) : 0;
    }

    /**
     * The person is ASKING, whatever the sentence ends with: "how do I cut the pauses", "why is it paused". Such words
     * get an answer (and a button that does it), never the thing done to their work. "Can you cut the pauses?" and
     * "cut the pauses?" are requests.
     */
    public static boolean asksOnly(@NonNull String text) {
        String t = plain(text);
        if (t.matches("(?s).*\\bhow (to|do i|do you|can i|does)\\b.*|(?s).*\\b(how|where)[ ?!.]*")) return true;
        return t.matches("(so |ok |okay |hey |hi |joybot |and |but )*(how|hows|where|wheres|why|whys|what|whats|which|when|who|whos|can i|could i|is there"
                + "|is it|is my|are my|are there|does|do i|will|won't|should i|help)\\b(?s).*") && !t.startsWith("how about");
    }

    /** Lower case, with slips of the thumb put right ("hwo do i"). */
    private static String plain(String text) { return HelpWords.mend(text).toLowerCase(Locale.US).trim(); }

    /**
     * Words that name something Joybot can do are an order to do it: "cut the silences", "captions", "can you find the
     * ums". "Stop asking to transcribe", "captions won't show" and "my captions are the wrong colour" name it too, but
     * nobody asked for it: they get the answer, with a button that does it.
     */
    public static boolean orders(@NonNull String text) {
        String t = plain(text).replaceAll("['’]", "");
        if (asksOnly(text) || t.matches("(?s).*\\b(stop|dont|do not|never|no|not|without|wont|cant|doesnt|didnt|isnt|arent|missing|wrong"
                + "|broken|gone|too|by itself)\\b.*")) return false;
        return wantsChange(t) || t.split("\\s+").length <= 3
                || t.matches("(can you|could you|please|i want|i need|lets|get rid|take out|clean|find|do)\\b(?s).*");
    }

    /** True for "how do I…", "where is…", "can I…" — a question, not an order. */
    public static boolean isQuestion(@NonNull String text) {
        String t = plain(text);
        return t.startsWith("how") || t.startsWith("where") || t.startsWith("can i") || t.startsWith("what")
                || t.startsWith("is there") || t.startsWith("why") || t.endsWith("?") || t.endsWith("؟") || t.endsWith("？")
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

    /** {@link #wantsChange} with slips of the thumb put right: "mkae teh title say Hello". */
    public static boolean ordersChange(@NonNull String text) { return wantsChange(text) || wantsChange(HelpWords.mend(text)); }

    private static final String ASKED = "^((hey|hi|ok|okay|so|and|joybot)[ ,]+)*(can|could|will|would) (you|u|ya) (please |pls )?";
    private static final java.util.regex.Pattern TWO = java.util.regex.Pattern.compile("(?i)(?:[,;.] *|\\s)(?:(?:and|then|also|&) +)+|[,;.] +");
    private static final String VERB = "(please |pls |also )?(turn|make|cut|add|remove|delete|put|set|mute|unmute|hide|show|switch|lock|unlock|trim|split"
            + "|fade|move|rename|name|crop|zoom|speed|slow|transcribe|export|save|change|create|stop|open)\\b.*";

    /**
     * Two orders in one sentence, each as it was typed: "turn the safe zone off and delete the second clip". Null for one
     * order, however long ("make the title red and bigger").
     */
    @androidx.annotation.Nullable
    public static String[] twoOrders(@NonNull String text) {
        if (asksOnly(text)) return null;
        java.util.regex.Matcher m = TWO.matcher(text);
        while (m.find()) {
            String one = text.substring(0, m.start()).trim(), two = text.substring(m.end()).trim();
            if (one.indexOf(' ') > 0 && two.indexOf(' ') > 0 && plain(one).replaceFirst(ASKED, "").matches(VERB) && plain(two).matches(VERB)) {
                return new String[]{one, two};
            }
        }
        return null;
    }

    /** An order asked as a question: "can you make the title bigger?". "Can you tell me what a fade is?" is not one. */
    public static boolean politeOrder(@NonNull String text) {
        String t = plain(text), order = t.replaceFirst(ASKED, "");
        return !order.equals(t) && wantsChange(order.replaceFirst("[ ?!.]+$", ""));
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
        String t = plain(text);
        return t.startsWith("how do") || t.startsWith("how can i") || t.startsWith("how to")
                || t.startsWith("how would i") || t.startsWith("where is") || t.startsWith("where's") || t.startsWith("wheres")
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
