package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The FFmpeg run for one player-toolkit edit (PTK-1): the arguments, tried in turn until one works (the phone's own
 * H.264 encoder first, then MPEG-4, both in our GPL {@code ffmpeg-kit-full} build), and the new copy's
 * file ending. Pure: the runner reads {@link MediaFacts} first and gives the paths.
 *
 * <p>Clean my voice ({@link QuickEdits#CLEAN_VOICE}) is not here: Studio's Clean-up bake makes its sound
 * ({@code VoiceCleanFile}) and {@link #withSound} puts it back with the picture. The silences ask Studio's
 * {@code SilenceDetector} for what to keep, then {@link #keep} cuts.</p>
 */
public final class EditRecipe {

    /**
     * Picture encoders, best first: the phone's own H.264 encoder fed NV12 (its native layout) with a key frame every
     * second, the same fed yuv420p, then MPEG-4 (always built in). The Note 9 refuses the encoder when FFmpeg leaves
     * those out (PTK-p bench 12-18: "MediaCodec configure failed"; Studio's reverse cache found the same, see
     * ReversedSegmentCache). Nothing sits between, though our GPL build does have x264 (the check of 12-17 missed it: it
     * is in the library, and the reverse bake ran on it on the Note 9 on 2026-07-02). OpenH264 it has not.
     * Written "encoder/pixel layout".
     */
    public static final List<String> ENCODERS = Collections.unmodifiableList(
            Arrays.asList("h264_mediacodec/nv12", "h264_mediacodec/yuv420p", "mpeg4"));

    /** A plain reason an edit cannot be made ("That's already the start."). */
    public static final class Refused extends RuntimeException {
        public Refused(String why) { super(why); }
    }

    /** The runs to try, first that works wins, and the ending of the copy they write. */
    public static final class Plan {
        public final List<List<String>> tries;
        public final String ext;

        Plan(List<List<String>> tries, String ext) {
            this.tries = Collections.unmodifiableList(tries);
            this.ext = ext;
        }
    }

    private EditRecipe() {}

    /** The ending the copy of an edit of this file gets, before it is made (for its name). */
    public static String extFor(QuickEdit e, MediaFacts f) {
        if (QuickEdits.GIF.equals(e.id)) return "gif";
        if (f.soundOnly()) return QuickEdits.CUT_AFTER.equals(e.id) && !f.ext.isEmpty() ? f.ext : "m4a";
        return "mp4";
    }

    /**
     * @param values the sliders' values by {@link QuickEdit.Value#arg} (seconds for times); a missing one takes its
     *               start (the playhead for times, so {@code playheadS} is needed)
     */
    public static Plan plan(QuickEdit e, Map<String, Double> values, double playheadS, MediaFacts f,
                            String in, String out) {
        if (e.needsPicture && !f.hasVideo) throw new Refused("That needs a video with a picture.");
        double len = f.seconds();
        switch (e.id) {
            case QuickEdits.CUT_BEFORE: {
                double at = v(e, values, "at", playheadS, len);
                if (at <= 0.05) throw new Refused("That's already the start: move the playhead to where it should begin.");
                if (at >= len - 0.05) throw new Refused("That would delete everything: move the playhead back a little.");
                return encode(f, in, out, Arrays.asList("-ss", n(at)), null, null, f.width, f.height);
            }
            case QuickEdits.CUT_AFTER: {
                double at = v(e, values, "at", playheadS, len);
                if (at >= len - 0.05) throw new Refused("That's already the end: move the playhead to where it should stop.");
                if (at <= 0.05) throw new Refused("That would delete everything: move the playhead on a little.");
                List<String> a = start(in, Collections.emptyList());
                a.addAll(Arrays.asList("-t", n(at)));
                a.addAll(maps(f));
                a.addAll(Arrays.asList("-c", "copy", "-map_metadata", "0"));
                a.addAll(tail(out, extFor(e, f)));
                return new Plan(Collections.singletonList(a), extFor(e, f));
            }
            case QuickEdits.CUT_BIT: {
                double from = v(e, values, "from", playheadS, len), to = v(e, values, "to", playheadS, len);
                double a0 = Math.min(from, to), b0 = Math.max(from, to);
                if (b0 - a0 < 0.1) throw new Refused("Pick a bit at least a tenth of a second long.");
                if (a0 <= 0.05 && b0 >= len - 0.05) throw new Refused("That's the whole thing: pick a smaller bit.");
                return keep(f, in, out, KeepCut.without(a0, b0, len));
            }
            case QuickEdits.TURN_RIGHT:
                return encode(f, in, out, null, "transpose=1", null, f.height, f.width);
            case QuickEdits.TURN_LEFT:
                return encode(f, in, out, null, "transpose=2", null, f.height, f.width);
            case QuickEdits.TURN_OVER:
                return encode(f, in, out, null, "hflip,vflip", null, f.width, f.height);
            case QuickEdits.STRAIGHTEN: {
                double deg = v(e, values, "angle", playheadS, len);
                if (Math.abs(deg) < 0.25) throw new Refused("It's level already: drag the slider to tilt it.");
                double z = FrameMath.straightenZoom(f.width, f.height, deg);
                int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
                String vf = "rotate=" + n(Math.toRadians(deg)) + ":c=black,scale=" + FrameMath.even(w * z) + ":"
                        + FrameMath.even(h * z) + ",crop=" + w + ":" + h;
                return encode(f, in, out, null, vf, null, w, h);
            }
            case QuickEdits.MUTE: {
                if (!f.hasAudio) throw new Refused("There's no sound in it to take out.");
                List<String> a = start(in, Collections.emptyList());
                a.addAll(Arrays.asList("-map", "0:v:0", "-an", "-c", "copy", "-map_metadata", "0"));
                a.addAll(tail(out, "mp4"));
                return new Plan(Collections.singletonList(a), "mp4");
            }
            case QuickEdits.EVEN_SOUND:
                throw new IllegalStateException("Even out the sound is two passes: see EditRecipe.evenSound");
            case QuickEdits.MUSIC:
                throw new IllegalStateException("Add music needs its song and the voice found first: see EditRecipe.music");
            case QuickEdits.SOUND_LOOK:
                throw new IllegalStateException("A music look is drawn frame by frame: see EditRecipe.lookOver");
            case QuickEdits.TITLE:
                throw new IllegalStateException("Title or logo needs its files first: see EditRecipe.title");
            case QuickEdits.STEADY:
                throw new IllegalStateException("Steady it needs the tracked path first: see EditRecipe.steady");
            case QuickEdits.BLUR_FACES:
                throw new IllegalStateException("Blur faces needs the faces found first: see EditRecipe.blurFaces");
            case QuickEdits.CAPTIONS:
                throw new IllegalStateException("Captions need the words heard first: see EditRecipe.captions");
            case QuickEdits.AUTO_FIX:
                throw new IllegalStateException("Auto fix needs the clip measured first: see EditRecipe.autoFix");
            case QuickEdits.CROP_TALL: return crop(f, in, out, 9, 16);
            case QuickEdits.CROP_SQUARE: return crop(f, in, out, 1, 1);
            case QuickEdits.CROP_WIDE: return crop(f, in, out, 16, 9);
            case QuickEdits.LOOK_BW: case QuickEdits.LOOK_WARM: case QuickEdits.LOOK_COOL:
            case QuickEdits.LOOK_FILM: case QuickEdits.LOOK_PUNCHY: case QuickEdits.LOOK_FADED: {
                double amount = v(e, values, "amount", playheadS, len) / 100.0;
                return encode(f, in, out, null, LookFilters.of(e.id, amount), null, f.width, f.height);
            }
            case QuickEdits.SHRINK:
                return shrink(f, in, out, v(e, values, "mb", playheadS, len));
            case QuickEdits.GIF:
                return gif(f, in, out, v(e, values, "from", playheadS, len), v(e, values, "to", playheadS, len));
            case QuickEdits.LOOP:
                return loop(f, in, out, v(e, values, "from", playheadS, len), v(e, values, "to", playheadS, len));
            case QuickEdits.FAST: return speed(f, in, out, 2.0, false);
            case QuickEdits.SLOW: return speed(f, in, out, 0.5, false);
            case QuickEdits.TIMELAPSE: return speed(f, in, out, v(e, values, "times", playheadS, len), true);
            case QuickEdits.SPEED: {
                double s = v(e, values, "times", playheadS, len);
                if (Math.abs(s - 1.0) < 0.01) throw new Refused("That's its normal speed: drag the slider faster or slower.");
                return speed(f, in, out, s, false);
            }
            default:
                throw new Refused("I can't do that one from the player yet.");
        }
    }

    /** Keeps these stretches (seconds) and closes up the rest. */
    public static Plan keep(MediaFacts f, String in, String out, List<double[]> keep) {
        List<double[]> k = KeepCut.tidy(keep, f.seconds());
        if (k.isEmpty()) throw new Refused("That would leave nothing.");
        if (k.size() == 1 && k.get(0)[0] <= 0.02 && k.get(0)[1] >= f.seconds() - 0.02)
            throw new Refused("There was nothing to cut.");
        return encode(f, in, out, null, f.hasVideo ? KeepCut.video(k) : null, f.hasAudio ? KeepCut.audio(k) : null,
                f.width, f.height);
    }

    /** The picture of {@code in} with the sound of {@code sound} (Clean my voice): nothing is encoded again. */
    public static Plan withSound(MediaFacts f, String in, String sound, String out) {
        List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-y", "-i", in, "-i", sound,
                "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-map_metadata", "0", "-shortest"));
        a.addAll(tail(out, "mp4"));
        return new Plan(Collections.singletonList(a), "mp4");
    }

    // ── the pieces ──────────────────────────────────────────────────────────

    /** Steady it's 0..1 strength from the slider's percent. */
    public static double steadyAmount(Map<String, Double> values) {
        Double p = values == null ? null : values.get("amount");
        return Math.max(0.2, Math.min(1.0, (p == null ? 60 : p) / 100.0));
    }

    /**
     * Steady it, once the shake is tracked ({@link SteadyPath}): {@code cmdFile} holds each frame's shift and turn;
     * the picture is zoomed a little so the moving window never shows an edge, same size and sound as before.
     */
    public static Plan steady(MediaFacts f, String in, String out, String cmdFile, double amount) {
        return shifted(f, in, out, cmdFile, FrameMath.steadyZoom(amount));
    }

    /** Blur faces, once the faces are found ({@link FaceBlur}): each window blurred where its face is. */
    public static Plan blurFaces(MediaFacts f, String in, String out, String cmdFile, FaceBlur.Plan p, double strength) {
        return encode(f, in, out, null, FaceBlur.filter(cmdFile, p, strength), null, f.width, f.height);
    }

    /** How many times louder a quiet moment may become, for "how much" 0..1. */
    public static double evenGain(double amount) { return 2 + 8 * Math.max(0, Math.min(1, amount)); }

    /**
     * Even out the sound, first half: quiet stretches come up to meet the loud ones, kept lossless (FLAC). Studio's
     * LoudnessAnalyzer then sets the overall level.
     */
    public static Plan evenSound(String in, String outFlac, double amount) {
        List<String> a = start(in, Collections.emptyList());
        a.addAll(Arrays.asList("-map", "0:a:0", "-vn", "-af", String.format(Locale.ROOT, "dynaudnorm=f=200:g=9:p=0.9:m=%.1f", evenGain(amount)),
                "-ar", "48000", "-c:a", "flac", outFlac));
        return new Plan(Collections.singletonList(a), "flac");
    }

    /**
     * Add music: {@code song} looped under the whole clip at the level {@code bedFile} says ({@link MusicBed}), faded
     * out at the end. The picture is copied as it is; a limiter keeps voice plus music from clipping.
     */
    public static Plan music(MediaFacts f, String in, String song, String bedFile, String out) {
        double len = f.seconds(), fade = Math.min(2, len / 4);
        String even = "aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo";
        String g = "[1:a:0]" + even + ",atrim=0:" + n(len) + ",asetnsamples=n=960:p=0,asendcmd=f=" + filterPath(bedFile)
                + ",volume@bed=volume=0,afade=t=out:st=" + n(len - fade) + ":d=" + n(fade)
                + (f.hasAudio ? "[bed];[0:a:0]" + even + "[own];[own][bed]amix=inputs=2:duration=longest:normalize=0," : ",")
                + "alimiter=limit=0.95:level=0[a]";
        List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-y", "-i", in, "-stream_loop", "-1", "-i", song, "-filter_complex", g));
        if (f.hasVideo) a.addAll(Arrays.asList("-map", "0:v:0", "-c:v", "copy"));
        a.addAll(Arrays.asList("-map", "[a]", "-c:a", "aac", "-b:a", "192k", "-t", n(len), "-map_metadata", "0"));
        String ext = f.hasVideo ? "mp4" : "m4a";
        a.addAll(tail(out, ext));
        return new Plan(Collections.singletonList(a), ext);
    }

    /** Title or logo over the first {@code seconds} ({@link TitleCard}): a logo, the words as a picture, or both. */
    public static Plan title(MediaFacts f, String in, String logo, String out, String words, double seconds) {
        double s = Math.min(seconds, f.seconds());
        List<String> more = new ArrayList<>();
        if (logo != null) more.addAll(logoInput(logo, s));
        if (words != null) more.addAll(logoInput(words, s));
        return drawn(f, in, more, out, TitleCard.filter(FrameMath.even(f.width), FrameMath.even(f.height), s, logo != null, words != null, false));
    }

    private static List<String> logoInput(String logo, double s) {
        return Arrays.asList("-loop", "1", "-framerate", "30", "-t", n(s), "-i", logo);
    }

    /** Raw RGBA pictures (a pipe or a file) as an input. */
    private static List<String> pictures(String frames, int w, int h, double fps) {
        return Arrays.asList("-f", "rawvideo", "-pix_fmt", "rgba", "-s", w + "x" + h, "-r", n(fps), "-i", frames);
    }

    /** {@link #title} with the words drawn by a TitleScreen look: {@code frames} are w x h pictures of them. */
    public static Plan styledTitle(MediaFacts f, String in, String logo, String out, String frames, int w, int h, double fps, double seconds) {
        double s = Math.min(seconds, f.seconds());
        List<String> more = new ArrayList<>(logo == null ? Collections.emptyList() : logoInput(logo, s));
        more.addAll(pictures(frames, w, h, fps));
        return drawn(f, in, more, out, TitleCard.filter(FrameMath.even(f.width), FrameMath.even(f.height), s, logo != null, true, true));
    }

    /** A MusicScape look over the whole clip ({@link LookOver}): {@code frames} are its w x h pictures. */
    public static Plan lookOver(MediaFacts f, String in, String frames, int w, int h, double fps, double strength, String out) {
        return drawn(f, in, pictures(frames, w, h, fps), out, LookOver.filter(FrameMath.even(f.width), FrameMath.even(f.height), strength));
    }

    /** The video and {@code more} inputs through a graph ending in [v], each encoder in turn, the sound kept. */
    private static Plan drawn(MediaFacts f, String in, List<String> more, String out, String graph) {
        int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
        List<List<String>> tries = new ArrayList<>();
        for (String enc : ENCODERS) {
            List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-y", "-i", in));
            a.addAll(more);
            a.addAll(Arrays.asList("-filter_complex", graph, "-map", "[v]"));
            if (f.hasAudio) {
                a.addAll(Arrays.asList("-map", "0:a:0"));
                a.addAll("aac".equals(f.audioCodec) ? Arrays.asList("-c:a", "copy") : Arrays.asList("-c:a", "aac", "-b:a", "192k"));
            }
            a.addAll(venc(enc, FrameMath.bitrate(f, w, h), f.fps));
            a.addAll(Arrays.asList("-fps_mode", "vfr", "-map_metadata", "0"));
            a.addAll(tail(out, "mp4"));
            tries.add(a);
        }
        return new Plan(tries, "mp4");
    }

    /** Captions, once the words are heard ({@link CaptionCues}): the timed list of line pictures laid along the bottom. */
    public static Plan captions(MediaFacts f, String in, String out, String list) {
        return drawn(f, in, Arrays.asList("-f", "concat", "-safe", "0", "-i", list), out,
                "[1:v]format=rgba[lines];[0:v:0][lines]overlay=x=0:y=H-h:eof_action=pass[v]");
    }

    /**
     * A path as a filter option's value. FFmpeg unescapes it twice: first the filter graph (where \\ ' , ; [ ] are
     * special), then the filter's options (where \\ ' : are special). So it is escaped for the options first, then that
     * result for the graph. Windows (the PC tests) takes / for \\.
     */
    static String filterPath(String p) {
        StringBuilder opt = new StringBuilder();
        for (char c : p.replace('\\', '/').toCharArray()) {
            if (c == ':' || c == '\'' || c == '\\') opt.append('\\');
            opt.append(c);
        }
        StringBuilder b = new StringBuilder();
        for (char c : opt.toString().toCharArray()) {
            if (c == '\\' || c == '\'' || c == ',' || c == ';' || c == '[' || c == ']') b.append('\\');
            b.append(c);
        }
        return b.toString();
    }

    /** Auto fix, once the clip is measured ({@link AutoFix}): its one colour correction, same size and sound. */
    public static Plan autoFix(MediaFacts f, String in, String out, AutoFix.Fix fix) {
        return encode(f, in, out, null, fix.filter(), null, f.width, f.height);
    }

    /** Steady it and Lock on my eyes alike: zoom by {@code z}, then each frame turned and moved by {@code cmdFile}. */
    public static Plan shifted(MediaFacts f, String in, String out, String cmdFile, double z) {
        int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
        return encode(f, in, out, null, SteadyPath.filter(cmdFile, w, h, z), null, w, h);
    }

    /** Crop follows the face: a cw x ch window moved each frame by {@code cmdFile} ({@link FacePath#followCommands}). */
    public static Plan follow(MediaFacts f, String in, String out, String cmdFile, int cw, int ch, int x0, int y0) {
        return encode(f, in, out, null, FacePath.followFilter(cmdFile, cw, ch, x0, y0), null, cw, ch);
    }

    private static Plan crop(MediaFacts f, String in, String out, int aw, int ah) {
        if (FrameMath.hasShape(f.width, f.height, aw, ah))
            throw new Refused("It's already " + aw + ":" + ah + ".");
        int[] c = FrameMath.crop(f.width, f.height, aw, ah);
        return encode(f, in, out, null, "crop=" + c[0] + ":" + c[1] + ":" + c[2] + ":" + c[3], null, c[0], c[1]);
    }

    private static Plan shrink(MediaFacts f, String in, String out, double mb) {
        if (f.sizeBytes > 0 && f.sizeBytes <= mb * 1_000_000.0)
            throw new Refused(String.format(Locale.ROOT, "It's already %.1f MB, under %.0f MB.", f.sizeBytes / 1e6, mb));
        FrameMath.Shrink s = FrameMath.shrink(f, mb);
        if (s.refusal != null)
            throw new Refused(String.format(Locale.ROOT, "It's too long to fit under %.0f MB and still look like anything."
                    + " Try a bigger size, or trim it first.", mb));
        if (!f.hasVideo) {
            List<String> a = start(in, Collections.emptyList());
            a.addAll(maps(f));
            a.addAll(Arrays.asList("-c:a", "aac", "-b:a", String.valueOf(s.audioBitrate), "-map_metadata", "0"));
            a.addAll(tail(out, "m4a"));
            return new Plan(Collections.singletonList(a), "m4a");
        }
        String vf = s.longSide > 0 ? FrameMath.scaleLongSide(f, s.longSide) : null;
        List<List<String>> tries = new ArrayList<>();
        for (String enc : ENCODERS) {
            List<String> a = start(in, Collections.emptyList());
            a.addAll(maps(f));
            if (vf != null) a.addAll(Arrays.asList("-vf", vf));
            // mpeg4 cannot hold a bitrate as tightly; it is still told the target
            a.addAll(Arrays.asList("-c:v", codec(enc), "-b:v", String.valueOf(s.videoBitrate),
                    "-maxrate", String.valueOf(s.videoBitrate), "-bufsize", String.valueOf(s.videoBitrate * 2)));
            a.addAll(keyAndPixels(enc, f.fps));
            if (f.hasAudio) a.addAll(Arrays.asList("-c:a", "aac", "-b:a", String.valueOf(s.audioBitrate)));
            a.addAll(Arrays.asList("-map_metadata", "0"));
            a.addAll(tail(out, "mp4"));
            tries.add(a);
        }
        return new Plan(tries, "mp4");
    }

    /** The longest GIF and loop, in seconds (a loop is held in memory to play it backwards). */
    public static final double GIF_MAX_S = 15, LOOP_MAX_S = 6;

    /** What to say when the bit picked for a GIF or a loop was longer than one can be, else null. */
    public static String shortened(QuickEdit e, Map<String, Double> values, double playheadS, MediaFacts f) {
        boolean gif = QuickEdits.GIF.equals(e.id);
        if (!gif && !QuickEdits.LOOP.equals(e.id)) return null;
        double max = gif ? GIF_MAX_S : LOOP_MAX_S, len = f.seconds();
        double bit = Math.abs(v(e, values, "to", playheadS, len) - v(e, values, "from", playheadS, len));
        return bit <= max + 0.05 ? null : String.format(Locale.ROOT, " (the first %.0f s of the bit you picked: that's as long as a %s can be)", max, gif ? "GIF" : "loop");
    }

    private static double[] section(MediaFacts f, double from, double to, double max, String what) {
        double a = Math.max(0, Math.min(from, to)), b = Math.min(f.seconds(), Math.max(from, to));
        if (b - a < 0.3) throw new Refused("Pick a bit at least a third of a second long for the " + what + ".");
        if (b - a > max) b = a + max;
        return new double[]{a, b - a};
    }

    private static Plan gif(MediaFacts f, String in, String out, double from, double to) {
        double[] s = section(f, from, to, GIF_MAX_S, "GIF");
        int w = Math.min(f.width >= f.height ? 480 : 360, FrameMath.even(f.width));   // a tall one at 480 wide is three times the file
        List<String> a = start(in, Arrays.asList("-ss", n(s[0]), "-t", n(s[1])));
        a.addAll(Arrays.asList("-filter_complex",
                "[0:v]fps=12,scale=" + w + ":-1:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];"
                        + "[b][p]paletteuse=dither=bayer:bayer_scale=4[v]",
                "-map", "[v]", "-loop", "0"));
        a.addAll(tail(out, "gif"));
        return new Plan(Collections.singletonList(a), "gif");
    }

    private static Plan loop(MediaFacts f, String in, String out, double from, double to) {
        double[] s = section(f, from, to, LOOP_MAX_S, "loop");
        int longSide = Math.min(1280, Math.max(f.width, f.height));
        String size = FrameMath.scaleLongSide(f, FrameMath.even(longSide));
        int ow = f.width >= f.height ? FrameMath.even(longSide) : FrameMath.even(longSide * f.width / (double) f.height);
        int oh = f.width >= f.height ? FrameMath.even(longSide * f.height / (double) f.width) : FrameMath.even(longSide);
        List<List<String>> tries = new ArrayList<>();
        for (String enc : ENCODERS) {
            List<String> a = start(in, Arrays.asList("-ss", n(s[0]), "-t", n(s[1])));
            a.addAll(Arrays.asList("-filter_complex",
                    "[0:v]" + (f.fps > 31 ? "fps=30," : "") + size + ",split[f][r0];[r0]reverse[r];[f][r]concat=n=2:v=1:a=0[v]",
                    "-map", "[v]", "-an"));
            a.addAll(venc(enc, FrameMath.bitrate(f, ow, oh), Math.min(30, f.fps)));   // every frame is held in memory: 60 a second is twice the room
            a.addAll(tail(out, "mp4"));
            tries.add(a);
        }
        return new Plan(tries, "mp4");
    }

    private static Plan speed(MediaFacts f, String in, String out, double times, boolean silent) {
        double s = Math.max(0.25, Math.min(20, times));
        String vf = null, af = null;
        if (f.hasVideo) {
            vf = "setpts=PTS/" + n(s);
            // Said outright: left to the encoder, the frames it drops put the picture a frame or two behind its sound.
            double most = silent ? 30 : s > 1 && f.fps >= 1 ? Math.min(60, f.fps) : 60;
            if (f.fps * s > most) vf += ",fps=" + n(most);
        }
        if (f.hasAudio && !silent) af = atempo(s);
        if (!f.hasVideo && af == null) throw new Refused("There's nothing to speed up.");
        return encode(f, in, out, null, vf, af, f.width, f.height, silent);
    }

    /** {@code atempo} steps that make {@code s} (each step between 0.5 and 2, as every FFmpeg build takes). */
    static String atempo(double s) {
        StringBuilder b = new StringBuilder();
        double left = s;
        while (left < 0.5 - 1e-9) { b.append(b.length() > 0 ? "," : "").append("atempo=0.5"); left /= 0.5; }
        while (left > 2.0 + 1e-9) { b.append(b.length() > 0 ? "," : "").append("atempo=2.0"); left /= 2.0; }
        b.append(b.length() > 0 ? "," : "").append("atempo=").append(n(left));
        return b.toString();
    }

    private static Plan encode(MediaFacts f, String in, String out, List<String> before, String vf, String af,
                               int outW, int outH) {
        return encode(f, in, out, before, vf, af, outW, outH, false);
    }

    /**
     * Re-encodes: the picture through each encoder in turn (with {@code vf}), the sound with {@code af} (or copied
     * when it is AAC and unfiltered), timestamps kept as they are (a phone's frame times are uneven).
     */
    private static Plan encode(MediaFacts f, String in, String out, List<String> before, String vf, String af,
                               int outW, int outH, boolean dropSound) {
        String ext = f.soundOnly() ? "m4a" : "mp4";
        boolean sound = f.hasAudio && !dropSound;
        List<List<String>> tries = new ArrayList<>();
        List<String> encs = f.hasVideo ? ENCODERS : Collections.singletonList("");
        for (String enc : encs) {
            List<String> a = start(in, before == null ? Collections.emptyList() : before);
            a.add("-map");
            a.add(f.hasVideo ? "0:v:0" : "0:a:0");
            if (f.hasVideo && sound) { a.add("-map"); a.add("0:a:0?"); }
            if (f.hasVideo) {
                if (vf != null) { a.add("-vf"); a.add(vf); }
                a.addAll(venc(enc, FrameMath.bitrate(f, Math.max(2, outW), Math.max(2, outH)), f.fps));
                a.addAll(Arrays.asList("-fps_mode", "vfr"));
            }
            if (sound) {
                if (af != null) a.addAll(Arrays.asList("-af", af));
                boolean copy = af == null && "aac".equals(f.audioCodec) && (before == null || f.hasVideo);
                a.addAll(copy ? Arrays.asList("-c:a", "copy") : Arrays.asList("-c:a", "aac", "-b:a", "192k"));
            } else if (f.hasVideo) {
                a.add("-an");
            }
            a.addAll(Arrays.asList("-map_metadata", "0"));
            a.addAll(tail(out, ext));
            tries.add(a);
        }
        return new Plan(tries, ext);
    }

    private static List<String> venc(String enc, long bitrate, double fps) {
        if ("mpeg4".equals(enc)) return Arrays.asList("-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p");
        List<String> a = new ArrayList<>(Arrays.asList("-c:v", codec(enc), "-b:v", String.valueOf(bitrate)));
        a.addAll(keyAndPixels(enc, fps));
        return a;
    }

    /** "h264_mediacodec/nv12" -> "h264_mediacodec". */
    static String codec(String enc) { int i = enc.indexOf('/'); return i < 0 ? enc : enc.substring(0, i); }

    /** The pixel layout (and, for the phone's encoder, a key frame every second). */
    private static List<String> keyAndPixels(String enc, double fps) {
        int i = enc.indexOf('/');
        String pix = i < 0 ? "yuv420p" : enc.substring(i + 1);
        if (codec(enc).endsWith("_mediacodec"))
            return Arrays.asList("-g", String.valueOf((int) Math.max(1, Math.round(fps))), "-pix_fmt", pix);
        return Arrays.asList("-pix_fmt", pix);
    }

    private static List<String> start(String in, List<String> beforeInput) {
        List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-y", "-hide_banner"));
        a.addAll(beforeInput);
        a.add("-i");
        a.add(in);
        return a;
    }

    private static List<String> maps(MediaFacts f) {
        if (!f.hasVideo) return Arrays.asList("-map", "0:a:0");
        return Arrays.asList("-map", "0:v:0", "-map", "0:a:0?");
    }

    private static List<String> tail(String out, String ext) {
        List<String> a = new ArrayList<>();
        if ("mp4".equals(ext) || "m4a".equals(ext)) a.addAll(Arrays.asList("-movflags", "+faststart"));
        a.add(out);
        return a;
    }

    /** A slider's value, or its start when it was not given (the playhead for a time). */
    /** A step's value as its recipe reads it (the slider's, else the playhead or the usual amount, kept in range). */
    public static double value(QuickEdit e, Map<String, Double> values, String arg, double playheadS, double len) {
        return v(e, values, arg, playheadS, len);
    }

    private static double v(QuickEdit e, Map<String, Double> values, String arg, double playheadS, double len) {
        QuickEdit.Value spec = e.value(arg);
        Double got = values == null ? null : values.get(arg);
        if (spec == null) {
            if (got == null) throw new Refused("Missing " + arg + ".");
            return got;
        }
        double x = got != null ? got : e.start(spec, playheadS, len);
        return Math.max(spec.min, Math.min(spec.top(len), x));
    }

    static String n(double v) { return String.format(Locale.ROOT, "%.3f", v); }
}
