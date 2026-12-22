package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * "Did you know?" — one cool thing about the app each time Joybot opens empty (owner, 10-28). Works
 * with no internet and no AI. Every tip is a feature STATE.md says is built (🟢 or 🟡 ✔ as of
 * 10-28) and on joy-creator; never a plan. Tips lean toward the wings the person really uses, with
 * a few from the others so they discover them. Pure Java (tested in IdeaEngineTest).
 */
public final class TipBook {
    private TipBook() { }

    /** The parts of the app a tip can be about (also the usage buckets). */
    public enum Wing { STUDIO, VISLAB, JOYBRUSH, SPRITELAB, CAPTURE, LIBRARY, JOYBOT, TEXTLAB }

    public static final class Tip {
        @NonNull public final String id;
        @NonNull public final Wing wing;
        @NonNull public final String text;
        /** Where "Take me there" goes (the chat's route() names), or null. */
        @Nullable public final String route;

        Tip(@NonNull String id, @NonNull Wing wing, @NonNull String text, @Nullable String route) {
            this.id = id;
            this.wing = wing;
            this.text = text;
            this.route = route;
        }
    }

    private static Tip t(String id, Wing w, String text, String route) {
        return new Tip(id, w, text, route);
    }

    public static final List<Tip> TIPS = Collections.unmodifiableList(Arrays.asList(
            // ── Studio ──
            t("studio_undo", Wing.STUDIO, "every press of Undo takes back exactly one step, and your undo history is still there after you close and reopen a project.", "studio"),
            t("studio_transitions", Wing.STUDIO, "the Studio has more than 35 transitions, and you can drop your own .glsl transitions into a folder to add more.", "studio"),
            t("studio_greenscreen", Wing.STUDIO, "the Studio can key out a green screen right on your phone.", "studio"),
            t("studio_bend", Wing.STUDIO, "pictures and sprites can bend: warp them with a mesh, or pin their corners onto something in the video.", "studio"),
            t("studio_keyframes", Wing.STUDIO, "almost anything can be keyframed with easing, so titles and pictures can glide, grow and fade on their own.", "studio"),
            t("studio_motion_blur", Wing.STUDIO, "the Streak preset in Motion Blur leaves a long trail behind anything that moves: open More and pick Copies for ghosts instead of a smear.", "studio"),
            t("studio_masks", Wing.STUDIO, "masks let one clip show through a shape in another.", "studio"),
            t("studio_fx_layer", Wing.STUDIO, "an adjustment layer puts one look over everything under it, for as long as you stretch it.", "studio"),
            t("studio_vislab_fx", Wing.STUDIO, "MusicScape's finishes work in the Studio too: VHS, glitch, scanlines, kaleidoscope, CRT bend and more, and their sliders can follow the music.", "studio"),
            t("studio_hold_drawer", Wing.STUDIO, "holding a picture or a title opens its drawer, with everything you can change about it.", "studio"),
            t("studio_export_name", Wing.STUDIO, "the name you type when you export is the file's real name.", "studio"),
            // ── Sound and words ──
            t("sound_transcribe", Wing.STUDIO, "transcription runs on your phone, with no account and no upload; English downloads its speech files once, then needs no internet.", "studio"),
            t("sound_ums", Wing.STUDIO, "I can find every um and uh in your talking and cut them all in one go, offline.", "studio"),
            t("sound_silences", Wing.STUDIO, "I can find the long quiet gaps in a recording and cut them out for you.", "studio"),
            t("sound_fix", Wing.STUDIO, "one tap cleans up speech: it cuts the rumble, lowers the hiss and evens out the loudness.", "studio"),
            t("sound_captions", Wing.STUDIO, "captions come in five animated styles, timed word by word from your own transcript.", "studio"),
            t("sound_beats", Wing.STUDIO, "the Studio can find the beats in your music, so cuts land right on them.", "studio"),
            t("sound_voiceover", Wing.STUDIO, "you can record a voice-over straight onto the timeline while the video plays.", "studio"),
            // ── VisLab ──
            t("textlab_room", Wing.TEXTLAB, "TitleScreen makes words look like a film poster: chrome, gold, neon, fire, ice and more, drawn live on your phone.", "textlab"),
            t("textlab_title", Wing.TEXTLAB, "any title in Studio can wear a TitleScreen look: tap the text, then pick a picture in the Look row.", "studio"),
            t("textlab_pieces", Wing.TEXTLAB, "a TitleScreen look is built from pieces: tap + Pieces to add fire, rust, glass or lightning to any look.", "textlab"),
            t("textlab_tilt", Wing.TEXTLAB, "the light on TitleScreen's letters can follow your hand: tap Live and tilt your phone.", "textlab"),
            t("textlab_export", Wing.TEXTLAB, "TitleScreen's export button makes a picture, a video or a moving sprite sheet of your words, in any size up to 4K.", "textlab"),
            // 11-13 (BOT-A38): STATE 5.55 rows agent-checked on the Note 9 and on joy-creator.
            t("textlab_edit_title", Wing.TEXTLAB, "a Studio title wearing a look has Edit in TitleScreen: change the look there, and Use on the title brings it back as one undo step.", "studio"),
            t("textlab_in_vislab", Wing.TEXTLAB, "a MusicScape picture layer can show your own words in a TitleScreen look: Edit, the Picture layer, then Words in a look.", "vislab"),
            t("textlab_saved_move", Wing.TEXTLAB, "a look you save from TitleScreen moves on its card in the Library, and the lobby's TitleScreen room opens the last one again.", "library"),
            t("textlab_packs", Wing.TEXTLAB, "one .joypack file can bring a whole pack of looks, fonts and colour grades into the app: open it and tap Install.", "library"),
            t("vislab_room", Wing.VISLAB, "MusicScape has 42 looks that move to music: play the demo song, your microphone or any song.", "vislab"),
            t("vislab_build", Wing.VISLAB, "you can build a MusicScape look from nothing: stack bars, particles, lasers, stars and words, then make any ♪ slider follow the beat.", "vislab"),
            t("vislab_words", Wing.VISLAB, "MusicScape turns a song's words into art: spirals, ribbons, tunnels and flights, each line in its own font.", "vislab"),
            t("vislab_midi", Wing.VISLAB, "a MIDI or .mod file can drive a MusicScape look with its exact drum hits; .kar files even bring the lyrics.", "vislab"),
            t("vislab_float", Wing.VISLAB, "a visualiser can float over any app while you record your screen.", "record"),
            t("vislab_in_studio", Wing.VISLAB, "any MusicScape look can be a layer in your video: add a Visualizer in the Studio and pick it in the Style tab.", "studio"),
            t("vislab_parts", Wing.VISLAB, "you can save one layer of a MusicScape look as a part and reuse it in any other look.", "vislab"),
            t("vislab_follow", Wing.VISLAB, "parts of a MusicScape look can follow a picture or title in your video as it moves.", "vislab"),
            t("vislab_show", Wing.VISLAB, "a picture layer in a MusicScape look can show a picture, a title, a sprite or the main video from your Studio project.", "studio"),
            t("vislab_video", Wing.VISLAB, "you can play one of your own videos inside a MusicScape look.", "vislab"),
            t("vislab_heat", Wing.VISLAB, "MusicScape watches your phone's temperature and eases off by itself if it gets hot.", "vislab"),
            // ── JoyBrush ──
            t("joybrush_layers", Wing.JOYBRUSH, "a JoyBrush drawing can have up to 40 layers, so sketch, colour and shading never mix.", "joybrush"),
            t("joybrush_reference", Wing.JOYBRUSH, "you can pin a reference picture beside your JoyBrush drawing; hold the pin for its options.", "joybrush"),
            t("joybrush_brush_settings", Wing.JOYBRUSH, "holding the Brush, Smudge or Eraser button opens that tool's settings straight away.", "joybrush"),
            t("joybrush_joybot", Wing.JOYBRUSH, "I can help inside JoyBrush too: add or rename layers, make animation frames, or draw simple shapes.", "joybrush"),
            // 11-13 (BOT-A38): STATE 5.6 rows on joy-creator and agent-checked on the Note 9.
            t("joybrush_layer_menu", Wing.JOYBRUSH, "tapping the ringed layer in JoyBrush opens its options: Lock, Merge down, Freeze layer and Flatten, each one Undo.", "joybrush"),
            t("joybrush_symmetry", Wing.JOYBRUSH, "JoyBrush's Tools button has Symmetry: mirror your brush across a line, eight ways round, or as a 16-copy kaleidoscope.", "joybrush"),
            t("joybrush_to_project", Wing.JOYBRUSH, "JoyBrush's Send to Studio can drop your drawing straight into a project you already have.", "joybrush"),
            t("joybrush_water_fast", Wing.JOYBRUSH, "watercolour can run faster if it feels slow: tap Joybot, Paint physics, then Water detail. Fast runs the water about twice as fast and keeps the paint sharp.", "joybrush"),
            // 11-24 (BOT-A38): tips for features STATE lists since 11-13, each with a help topic.
            t("joybrush_import_brushes", Wing.JOYBRUSH, "you can bring brushes in from Photoshop, Procreate, Krita and MyPaint: open the brush drawer and tap Import.", "joybrush"),
            t("joybrush_guides", Wing.JOYBRUSH, "JoyBrush's Tools button has rulers and guides: grid, isometric, one to three-point perspective, and radial symmetry.", "joybrush"),
            t("joybrush_pencil_colour", Wing.JOYBRUSH, "the realistic pencils draw in any colour you pick, and colours layer the way coloured pencils do.", "joybrush"),
            t("joybrush_brush_editor", Wing.JOYBRUSH, "holding any brush shows a live test stroke, its pressure and tilt curves and its footprint while you tune it.", "joybrush"),
            t("studio_strike_words", Wing.STUDIO, "you can strike words out of the video in the transcript: hold a word and drag across it, and tap it again to bring it back.", "studio"),
            t("joybot_tricks", Wing.JOYBOT, "I do tricks? Ask me for a backflip, to roll over or to go to sleep.", null),
            // ── SpriteLab and puppets ──
            t("sprite_grid", Wing.SPRITELAB, "Sprite Lab finds the grid of a sprite sheet for you, and remembers a name for every cell.", "spritelab"),
            t("sprite_animations", Wing.SPRITELAB, "a sprite sheet can hold saved animations, ready to drop into a video.", "spritelab"),
            t("sprite_dope", Wing.SPRITELAB, "Sprite Lab has a dope sheet for timing every frame.", "spritelab"),
            t("puppet_bend", Wing.SPRITELAB, "a plain picture can become a puppet: pin it, add bones, and it bends smoothly.", "studio"),
            t("puppet_keys", Wing.SPRITELAB, "you can perform a puppet live and keep the take as keyframes.", "studio"),
            // ── Capture ──
            t("capture_screen", Wing.CAPTURE, "Capture records your screen, with your face in a webcam bubble if you like.", "record"),
            t("capture_background", Wing.CAPTURE, "Capture can keep recording video with the screen off.", "record"),
            t("capture_dual", Wing.CAPTURE, "Capture can film with the front and back cameras at the same time.", "record"),
            t("capture_remote", Wing.CAPTURE, "you can control Capture from another device on the same Wi-Fi.", "remote"),
            // ── Library and your files ──
            t("library_everything", Wing.LIBRARY, "the Library shows everything you've made in one place: projects, drawings, sprite sheets, recordings and exports.", "library"),
            t("library_folder", Wing.LIBRARY, "your work lives in your own Joy Creator folder, as files you can see, so most of it stays on your phone even if the app is removed.", "library"),
            t("library_share_in", Wing.LIBRARY, "you can share pictures and videos into Joy Creator from any other app, and drop them straight onto your timeline.", "library"),
            t("library_trash", Wing.LIBRARY, "deleted things wait in Trash, so you can bring them back.", "trash"),
            // 11-13 (BOT-A38): STATE section 7 rows on joy-creator and agent-checked on the Note 9.
            t("library_recordings_filter", Wing.LIBRARY, "in the Library, choosing Recordings shows a second row so you can see just Camera, Screen, Stream or Dual recordings.", "library"),
            t("library_hold_item", Wing.LIBRARY, "holding anything in the Library gives you Save to gallery, Open in Studio, Share and Details.", "library"),
            t("library_lobby_recents", Wing.LIBRARY, "the lobby's recent work shows your sprite sheets, characters and MusicScape looks too, not just videos.", null),
            t("library_zip", Wing.LIBRARY, "a whole project can be zipped up with all its pictures, sounds and fonts, and opened on another phone.", "library"),
            // ── Joybot himself ──
            t("joybot_offline", Wing.JOYBOT, "most of my buttons work with no internet and no AI at all: transcribing, cutting ums, captions, transitions and slides.", null),
            t("joybot_recipes", Wing.JOYBOT, "after I do something for you, Save as a recipe lets you run it again on any project in one tap.", null),
            t("joybot_plan", Wing.JOYBOT, "for a big job I show you a short plan first, and afterwards a list of every change with Undo from here.", null),
            t("joybot_one_undo", Wing.JOYBOT, "everything I do for one request is a single Undo.", null),
            t("joybot_locked", Wing.JOYBOT, "if you lock something, I won't change it unless you tell me to unlock it.", null),
            t("joybot_bridge", Wing.JOYBOT, "Claude Code or Codex on your computer can use all my tools over your own Wi-Fi, with your own subscription.", "bridge"),
            t("joybot_how", Wing.JOYBOT, "you can ask me “how do I…” about anything in the app, and I'll show you the way.", null)));

    /**
     * One tip, leaning toward the wings this person uses ({@code uses}: any counts per wing; empty
     * = no idea yet, so every wing alike). About one time in four it's from a wing they haven't
     * touched, so they find it. Tips already seen are skipped until every tip has been seen.
     */
    /** True when the tip is about a place on the launch list (com.fadcam.launch.LaunchList). */
    static boolean launchHidden(@NonNull Tip t) {
        if ("studio_motion_blur".equals(t.id) && com.fadcam.launch.LaunchList.hidden(t.id)) return true;
        if (com.fadcam.launch.LaunchList.hiddenRoute(t.route)) return true;
        switch (t.wing) {
            case VISLAB:    return com.fadcam.launch.LaunchList.hiddenRoute("vislab");
            case JOYBRUSH:  return com.fadcam.launch.LaunchList.hiddenRoute("joybrush");
            case SPRITELAB: return com.fadcam.launch.LaunchList.hiddenRoute("spritelab");
            case CAPTURE:   return com.fadcam.launch.LaunchList.hiddenRoute("record");
            case TEXTLAB:   return com.fadcam.launch.LaunchList.hiddenRoute("textlab");
            default:        return false;
        }
    }

    @NonNull
    public static Tip pick(@NonNull Map<Wing, Integer> uses, @NonNull Set<String> seen, @NonNull Random rnd) {
        // L37: no tip about a place on the launch list (its wing or where "Take me there" goes).
        List<Tip> open = new ArrayList<>();
        for (Tip x : TIPS) if (!launchHidden(x)) open.add(x);
        if (open.isEmpty()) {
            for (Tip x : TIPS) if (!"studio_motion_blur".equals(x.id)) open.add(x);
        }
        List<Tip> fresh = new ArrayList<>();
        for (Tip x : open) if (!seen.contains(x.id)) fresh.add(x);
        if (fresh.isEmpty()) fresh = new ArrayList<>(open);

        int total = 0;
        for (Integer n : uses.values()) total += Math.max(0, n == null ? 0 : n);
        List<Tip> unused = new ArrayList<>();
        for (Tip x : fresh) {
            Integer n = uses.get(x.wing);
            if (x.wing != Wing.JOYBOT && (n == null || n <= 0)) unused.add(x);
        }
        if (total > 0 && !unused.isEmpty() && rnd.nextInt(4) == 0) {
            return unused.get(rnd.nextInt(unused.size()));
        }
        // Weight: 1 for every tip, plus up to 20 by the wing's share of what they make (a wing with
        // few tips, like JoyBrush, still leads for someone who only draws).
        double[] w = new double[fresh.size()];
        double sum = 0;
        for (int i = 0; i < fresh.size(); i++) {
            Tip x = fresh.get(i);
            Integer n = uses.get(x.wing);
            double share = total == 0 ? 0 : Math.max(0, n == null ? 0 : n) / (double) total;
            w[i] = 1 + 20 * share + (x.wing == Wing.JOYBOT ? 0.5 : 0);
            sum += w[i];
        }
        double r = rnd.nextDouble() * sum;
        for (int i = 0; i < fresh.size(); i++) {
            r -= w[i];
            if (r <= 0) return fresh.get(i);
        }
        return fresh.get(fresh.size() - 1);
    }

    /** "Did you know …" as Joybot says it. */
    @NonNull
    public static String said(@NonNull Tip tip) {
        return "Did you know " + tip.text;
    }

    /**
     * The no-internet message, ending on what still works (owner, 10-28: "it's not a world-ending
     * thing"): what Joybot does offline, then a tip.
     */
    @NonNull
    public static String offlineHope(@NonNull String problem, @NonNull Tip tip) {
        return offlineHope(problem, tip, JoybotWords.english());
    }

    /** P074: in Joybot's language ([problem] as the caller words it). */
    @NonNull
    public static String offlineHope(@NonNull String problem, @NonNull Tip tip, @NonNull JoybotWords w) {
        return problem + "\n\n" + w.line(JoybotWords.OFFLINE_HOPE, "But I'm still right here. With no internet I can "
                + "transcribe, cut the ums and silences, add captions and transitions, make slides, and answer “how do I…”.")
                + "\n\n" + w.said(tip);
    }
}
