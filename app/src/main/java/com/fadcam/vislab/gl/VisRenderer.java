package com.fadcam.vislab.gl;

import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.audio.Land;
import com.fadcam.vislab.audio.Score;
import com.fadcam.vislab.audio.Signals;
import com.fadcam.vislab.audio.SongMap;
import com.fadcam.vislab.model.CompiledScene;
import com.fadcam.vislab.model.KnobSet;
import com.fadcam.vislab.model.VisMap;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The VisLab engine, Android host (OpenGL ES 3.0). Structural twin of the web pilot's
 * {@code VisEngine} (tools/vislab-web/vislab-engine.js): same shaders, same pass order, same
 * fixed 1/60 s simulation tick, same knob packing. Keep them in step.
 *
 * <p>Frame order:
 * <ol>
 *   <li>sound into the Audio uniform block and the spectrum / wave / history textures</li>
 *   <li>living layers (particles, slime, reaction-diffusion) step on the 60 Hz grid</li>
 *   <li>ECHO: last frame warped and faded becomes this frame's canvas (when the look has it)</li>
 *   <li>layers draw in order, all with ONE, ONE_MINUS_SRC_ALPHA (premultiplied)</li>
 *   <li>bloom</li>
 *   <li>FINISH: lens, glitch, film, colour, framing, background, into the output</li>
 * </ol></p>
 *
 * <p>Single-threaded: every call except the setters must come from the GL thread that called
 * {@link #init()}. Setters are safe from any thread; they take effect on the next frame.</p>
 */
public final class VisRenderer {

    private static final String TAG = "VisRenderer";
    private static final int NB = Features.NB, NW = Features.NW, NH = Features.NH;

    /** Supplies pictures for image layers (logo, album art, a Joy Brush drawing). */
    public interface ImageSource {
        /** @param ref the layer's {@code image} value, or null for the default logo */
        @Nullable Bitmap bitmap(@Nullable String ref);

        /**
         * True when {@code ref} is a MOVING picture (a video, R12; a Studio sprite or clip, R9):
         * then {@link #frame} is asked on every frame the clock moves, instead of {@link #bitmap}
         * once.
         */
        default boolean moves(@Nullable String ref) {
            return false;
        }

        /**
         * A moving picture's frame at {@code seconds} of the look's clock (GL thread), BORROWED
         * until the next call, or null to keep showing the last one.
         */
        @Nullable
        default Bitmap frame(@NonNull String ref, double seconds) {
            return null;
        }

        /**
         * Which picture the frame just returned by {@link #frame} is: the same number twice means the same pixels, so
         * the renderer need not send them to the GPU again (R3-VIS-02). -1 (the default) means "cannot say": the
         * pixels are sent every time, as a source that reuses one bitmap for changing pictures needs.
         */
        default long frameGeneration(@NonNull String ref) {
            return -1L;
        }
    }

    /** Supplies sprite sheets for Sprite layers, drawn into a GPU-ready grid. Called on the GL thread. */
    public interface SpriteSource {
        /**
         * @param sheet the layer's {@code sheet} (a Sprite Lab sheet), or null for the built-in one
         * @param clip  the layer's {@code clip} (one of the sheet's animations), or "" for every frame
         */
        @Nullable SpriteAtlas atlas(@Nullable com.google.gson.JsonObject sheet, @NonNull String clip);
    }

    /** Exact counts of the sound's beats and kicks at this moment, -1 where not known yet. */
    public interface HitCounter {
        long beats();

        long kicks();
    }

    /**
     * What the look heard on earlier ticks of its clock (Studio: the song is a file). With it, the ticks between two
     * frames and a jump's pre-roll hear their own moment. Without it (the room, live sound) they hear the frame's:
     * a jump to a loud moment then sent every star off as if the last seconds had all been that loud (STU-1tp).
     */
    public interface TickSound {
        /** Make the last {@code ticks} ticks known; false when they cannot be (no sound yet). */
        boolean reach(int ticks);

        /** The sound {@code ticksBack} ticks before this frame's, into {@code out}: its numbers, not its curves. */
        void at(int ticksBack, @NonNull Features out);
    }

    /**
     * The land the song has made by this frame (Studio: the song is a file, so it is the same however the frame was
     * reached). Without it, or when it cannot say yet, the renderer goes by what it has heard.
     */
    public interface LandSource {
        boolean land(@NonNull Land out, double lookSeconds);
    }

    /**
     * The whole song, where the host has it as a file: a look made of the song can then show what is still to come.
     * Without it, or until it is known, such a look goes by what it has heard. All on the GL thread.
     */
    public interface SongSource {
        /** The whole song's map, or null while it is not known. Only asked for by a look that reads it. */
        @Nullable SongMap map();

        /** How far into the song this frame is, seconds; of a song that goes round, counted on from its first turn. */
        double seconds(double lookSeconds);

        /** Seconds in one turn of a song that goes round; 0 = it plays once. */
        default double loop() {
            return 0;
        }

        /**
         * The look was already running when the song became known (the room): the land goes over to it in its own time.
         * Otherwise (Studio) a moment is the same picture however it was reached.
         */
        default boolean slowly() {
            return false;
        }
    }

    private final ShaderLib lib;
    private final VisTypes types;

    // ---- settings (any thread) ----
    private volatile VisScene pendingScene;
    private volatile String[] brand;
    private volatile boolean transparent;
    private volatile int alphaMode = -1;     // -1 auto, 0 additive, 1 screen
    private volatile int forceFrame = -1;    // -1 = the look's own edges
    private volatile float renderScale = 1f;
    private volatile boolean profile;
    @Nullable private volatile com.fadcam.vislab.words.WordFeed words;
    /**
     * Words layers that carry their own words ("text": typed, saved in the look) get ONE feed per
     * distinct text and font, made by the host's maker (font key -> an empty feed in that font).
     * One shared feed swapped between two texts rebuilt the glyph sheet twice every frame (audit
     * 10-18 V2). A layer showing the SONG's words in its own font gets a copy of the song's feed in
     * that font, kept in step with it. GL thread only.
     */
    @Nullable private volatile java.util.function.Function<String, com.fadcam.vislab.words.WordFeed> wordsMaker;
    private final java.util.Map<String, com.fadcam.vislab.words.WordFeed> typedFeeds = new java.util.HashMap<>();
    private final java.util.Map<String, SongCopy> songFeeds = new java.util.HashMap<>();

    /** The song's words in another font, and which version of which song feed it copied. */
    private static final class SongCopy {
        final com.fadcam.vislab.words.WordFeed feed;
        @Nullable com.fadcam.vislab.words.WordFeed of;
        int version = -1;

        SongCopy(@NonNull com.fadcam.vislab.words.WordFeed feed) {
            this.feed = feed;
        }
    }
    private volatile double wordsTime = Double.NaN;
    @Nullable private GpuTimer gpu;
    private volatile ImageSource images;
    private volatile SpriteSource spriteSource;
    @Nullable private volatile HitCounter hitCounter;
    @Nullable private volatile TickSound tickSound;
    private final Features tickF = new Features();
    @Nullable private volatile LandSource landSource;
    private final Land land = new Land();
    @Nullable private volatile SongSource songSource;
    /** The song is another one: what was heard of the last one is forgotten. */
    private volatile boolean songAnew;
    private SongMap heardMap = new SongMap(false);
    /** The whole song's map, once it is known. */
    @Nullable private SongMap songMap;
    private final Score score = new Score();
    /** 0 = only heard, 1 = known ahead; between, the view turns to face what is coming. */
    private double ahead;
    /** The land is on its way from what was heard to what is known. */
    private boolean songComes;
    /** Added to the song's seconds so the ground under the car stays where it is when they change. */
    private double songShift, songShown;
    /** Seconds the view takes to turn. */
    private static final double TURN = 5;
    /** The Reactivity the land on the GPU was scaled by. */
    private float landReact = 1f, scoreReact = 1f;
    @Nullable private volatile float[] layerFollow;
    @Nullable private volatile String[] layerImages;
    private final SpriteLayers sprites = new SpriteLayers();
    /** This frame's sound, for layers that keep time on the CPU (sprites). */
    private Features frameF = new Features();
    private volatile boolean resetRequested;

    // ---- GL state ----
    GlTarget.Format hdrFormat = GlTarget.RGBA8;
    GlTarget.Format stateFormat = null;
    private int vao, ubo;
    private int texSpec, texWave, texHist, texLand, texScore, texBlack;
    /** The land's texture unit: past any a layer counts up to from {@link #useBare}. */
    private static final int LAND_UNIT = 15, SCORE_UNIT = 14;
    private final FloatBuffer uboBuf = buf(32);
    private final FloatBuffer specBuf = buf(NB * 4), waveBuf = buf(NW * 4), histBuf = buf(NB * NH);
    private final FloatBuffer landBuf = buf(Land.ROWS * Land.LEVELS * Land.BANDS);
    /** Made for the first look that reads the song. */
    @Nullable private FloatBuffer scoreBuf;
    private final Map<String, GlProgram> programs = new HashMap<>();
    private final Map<String, String> brokenPrograms = new HashMap<>();
    private GlTarget main, half, echoA, echoB;
    private final Bloom bloom = new Bloom();
    private boolean echoFresh = true;
    private int w, h, outW, outH, outFbo;
    private float pxScene;
    /** How many of a 720-line picture's pixels go in one of this one's, turned over: 1 at 720 lines ({@code uLookPx}). */
    private float lookScale = 1f;

    // ---- per look ----
    private VisScene scene;
    private String[] compiledBrand;
    private CompiledScene compiled;
    private final IdentityHashMap<Object, LivingLayers.State> living = new IdentityHashMap<>();
    private final IdentityHashMap<Object, String> brokenLayers = new IdentityHashMap<>();
    /** The small pictures a layer draws for itself before every frame ({@link VisMap}), in order. */
    private final IdentityHashMap<Object, GlTarget[]> maps = new IdentityHashMap<>();
    private final IdentityHashMap<Object, int[]> imageTex = new IdentityHashMap<>();   // {tex, w, h}
    /** Particles born off a picture: each layer's birthplaces (TX-i). */
    private final ShapeEmitters shapes = new ShapeEmitters();
    private final IdentityHashMap<Object, Object> imageRef = new IdentityHashMap<>();
    /** The clock time each moving picture's texture was last filled at (R12), per layer. */
    private final IdentityHashMap<Object, Double> movingAt = new IdentityHashMap<>();
    /** R3-VIS-02: the content generation of the frame last uploaded to a moving layer's texture. */
    private final IdentityHashMap<Object, Long> movingGen = new IdentityHashMap<>();
    private final Signals signals = new Signals();
    private double time;
    /**
     * STU-8m: the drawn frame's clock. {@link #time} is the clock of the tick being stamped into the echo, which runs
     * a little behind it; moving pictures keep the frame's clock, so no extra video frame is decoded per stamp.
     */
    private double frameTime;
    private long lastTick = Long.MIN_VALUE;

    /** GL thread: what moved before {@code seconds} of the look's clock is skipped, so a frame after a wait costs no more. */
    public void skipTo(double seconds) {
        if (lastTick != Long.MIN_VALUE) lastTick = Math.max(lastTick, TickPlan.tickOf(seconds));
    }
    // STU-8m: each jump (a pre-roll), and a second's frames, jumps, ticks, resizes and stepping time when it had a jump or
    // spent over 20 ms stepping: what a pre-roll costs on the phone.
    private long logAt;
    private int logFrames, logJumps, logTicks, logResizes;
    /** In a pre-roll, the GPU gets its queued work every this many ticks. */
    private static final int PREROLL_FLUSH = 30;
    private long logStepNs;
    private float lastMs;
    @Nullable private String lastError;
    private boolean initialised;

    public VisRenderer(@NonNull ShaderLib lib, @NonNull VisTypes types) {
        this.lib = lib;
        this.types = types;
    }

    // ================================================================== settings

    public void setScene(@Nullable VisScene s) {
        pendingScene = s;
    }

    /** Re-colour every look with these five stops (brand lock); null = each look's own. */
    public void setBrandPalette(@Nullable String[] stops) {
        brand = stops;
    }

    /** See-through output (over video or the screen) even when the look has a background. */
    public void setTransparent(boolean t) {
        transparent = t;
    }

    /** -1 auto (screen when see-through), 0 light adds, 1 screen-like. */
    public void setAlphaMode(int m) {
        alphaMode = m;
    }

    /** -1 the look's own edges, 0 bleed, 1 soft box, 2 circle, 3 oval. */
    public void setForceFrame(int f) {
        forceFrame = f;
    }

    private volatile float hostReact = 1f;
    // The music as the look hears it under a host Reactivity (render thread).
    private final Features heard = new Features();
    private boolean heardScaled;
    private float heardBassAcc, heardLevelAcc, lastBassAcc = Float.NaN, lastLevelAcc = Float.NaN;

    private volatile float lookBright = 1f, lookHue = 0f, lookSize = 1f, lookSpeed = 1f;

    /**
     * Studio's look-wide key knobs (not part of the look): every layer's Brightness x
     * {@code bright}, Colour shift + {@code hue}, size x {@code size} and every running motion
     * x {@code speed} (smoothly). The room never sets them: 1, 0, 1, 1 changes nothing.
     */
    private java.util.Map<String, Float> keyKnobs;

    /** Studio's strengths on a look's own key knobs, by "type.knob" ({@link com.fadcam.vislab.model.KeyKnobs}). */
    public void setKeyKnobs(@Nullable java.util.Map<String, Float> values) {
        keyKnobs = values;
    }

    public void setLookControls(float bright, float hue, float size, float speed) {
        lookBright = Math.max(0f, bright);
        lookHue = hue;
        lookSize = Math.max(0.05f, size);
        lookSpeed = Math.max(0f, speed);
    }

    /** Where Sprite layers read the sound's beats and kicks (Studio); null = count as they land. */
    public void setHitCounter(@Nullable HitCounter c) {
        hitCounter = c;
    }

    /** Render thread: the next frame starts the look's memory afresh, as after a jump. */
    public void forget() {
        lastTick = Long.MIN_VALUE;
    }

    /** What the look heard on earlier ticks (Studio); null = every tick hears its frame's sound. */
    public void setTickSound(@Nullable TickSound s) {
        tickSound = s;
    }

    /** Where rolling land gets the song's past (Studio); null = from what the look has heard. */
    public void setLandSource(@Nullable LandSource s) {
        landSource = s;
    }

    /** Another song, and where its map comes from; null = live sound, known only as it is heard. */
    public void setSongSource(@Nullable SongSource s) {
        songSource = s;
        songAnew = true;
    }

    /**
     * How strongly the look hears the music: 0 as if silent, 1 as it is, 2 twice as loud
     * (Studio's keyframable Reactivity on a visualizer; not part of the look). It scales what the
     * look HEARS, so every part reacts less or more: music links, and the spectrum, waveform and
     * history the shaders read directly.
     */
    public void setReactivity(float r) {
        hostReact = Math.max(0f, r);
    }

    /**
     * {@code f} as heard under {@link #hostReact}: every amount scaled (levels, hits, spectrum,
     * waveform, history; capped where louder would leave the 0..1 range), never the timing (beat
     * and bar phase, tempo, kick ages). The two running totals (bass and level travelled) grow by
     * scaled steps, so a change of Reactivity changes speed, never position. The room never sets
     * a Reactivity, and until one is set the frame passes through untouched.
     */
    @NonNull
    private Features heard(@NonNull Features f) {
        float r = hostReact;
        if (r != 1f) heardScaled = true;
        if (!heardScaled) return f;
        f.copyTo(heard);
        Features h = heard;
        if (Float.isNaN(lastBassAcc) || f.bassAcc < lastBassAcc || f.levelAcc < lastLevelAcc) {
            heardBassAcc = f.bassAcc * r;   // a fresh start or a jump back: as if it had heard so all along
            heardLevelAcc = f.levelAcc * r;
        } else {
            heardBassAcc += (f.bassAcc - lastBassAcc) * r;
            heardLevelAcc += (f.levelAcc - lastLevelAcc) * r;
        }
        lastBassAcc = f.bassAcc;
        lastLevelAcc = f.levelAcc;
        h.bassAcc = heardBassAcc;
        h.levelAcc = heardLevelAcc;
        louderNumbers(f, h, r);
        for (int i = 0; i < Features.NB; i++) {
            h.spec[i] = louder(f.spec[i], r);
            h.peak[i] = louder(f.peak[i], r);
            h.raw[i] = louder(f.raw[i], r);
        }
        for (int i = 0; i < h.hist.length; i++) h.hist[i] = louder(f.hist[i], r);
        for (int i = 0; i < Features.NW; i++) {
            h.waveL[i] = Math.max(-1f, Math.min(1f, f.waveL[i] * r));
            h.waveR[i] = Math.max(-1f, Math.min(1f, f.waveR[i] * r));
        }
        return h;
    }

    /** {@code v} scaled by {@code r}; louder never past 1 (or past {@code v}, if it already was). */
    /** An earlier tick's numbers under the host Reactivity, as {@link #heard} makes the frame's. */
    private void hearTick(@NonNull Features h) {
        if (!heardScaled) return;
        float r = hostReact;
        h.bassAcc = heardBassAcc + (h.bassAcc - lastBassAcc) * r;
        h.levelAcc = heardLevelAcc + (h.levelAcc - lastLevelAcc) * r;
        louderNumbers(h, h, r);
    }

    private static void louderNumbers(@NonNull Features f, @NonNull Features h, float r) {
        h.bass = louder(f.bass, r); h.low = louder(f.low, r); h.mid = louder(f.mid, r);
        h.high = louder(f.high, r); h.air = louder(f.air, r); h.level = louder(f.level, r);
        h.voice = louder(f.voice, r); h.energy = louder(f.energy, r);
        h.kick = louder(f.kick, r); h.snare = louder(f.snare, r); h.hat = louder(f.hat, r);
        h.beat = louder(f.beat, r); h.punch = louder(f.punch, r);
        h.lift = louder(f.lift, r);
        h.mood = f.mood * Math.min(1f, r);
        if (r <= 0.001f) h.shockCount = 0;   // silence lands no kicks
    }

    private static float louder(float v, float r) {
        float s = v * r;
        return r > 1f ? Math.min(s, Math.max(v, 1f)) : s;
    }

    /** Internal resolution as a share of the output (0.45..1). */
    public void setRenderScale(float s) {
        renderScale = Math.max(0.3f, Math.min(1f, s));
    }

    public float renderScale() {
        return renderScale;
    }

    public void setImageSource(@Nullable ImageSource src) {
        images = src;
    }

    public void setSpriteSource(@Nullable SpriteSource src) {
        spriteSource = src;
    }

    /**
     * Studio (roadmap R8): layers that follow another Studio object, packed
     * {@code [layerIndex, x, y, sizeMul, turnDeg, by]} per layer, x / y in scene units; {@code by} 1
     * = move the layer by x / y from its own Place (it keeps its place), 0 = put it at x / y. Null
     * or empty: every layer keeps its own Place. Read on the next frame.
     */
    public void setLayerFollow(@Nullable float[] follow) {
        layerFollow = follow;
    }

    /**
     * Studio (roadmap R9): picture layers showing a Studio picture or title instead of their own,
     * packed {@code [layerIndex, ref, ...]}; the ref goes to the {@link ImageSource}. Null: every
     * layer shows its own picture.
     */
    public void setLayerImages(@Nullable String[] pairs) {
        layerImages = pairs;
    }

    /**
     * GL thread: the birthplaces texture for a Particles layer born off a picture (Born from 9 or 10: its
     * picture's outline and inside), or an empty one for any other emitter.
     */
    int shapeTexture(@NonNull CompiledScene.Layer L) {
        if (L.knobs.value(L.type, "emitter", 1f) < 8.5f) return shapes.empty();
        return shapes.texture(L.source, imageRefOf(L), images);
    }

    /** The picture reference layer {@code L} shows this frame: Studio's (R9), else its own. */
    @Nullable
    private String imageRefOf(@NonNull CompiledScene.Layer L) {
        String[] p = layerImages;
        if (p != null) {
            String idx = Integer.toString(L.index);
            for (int i = 0; i + 1 < p.length; i += 2) if (idx.equals(p[i])) return p[i + 1];
        }
        return L.image;
    }

    /** Forget all memory (particles, trails, echo) so the next frame starts clean (a seek). */
    public void reset() {
        resetRequested = true;
    }

    @Nullable
    public String lastError() {
        return lastError;
    }

    /** Where words layers get their words (a transcript, the demo lyrics); null = no words. */
    public void setWords(@Nullable com.fadcam.vislab.words.WordFeed feed) {
        words = feed;
    }

    /**
     * How to make an empty word feed in a font (the font key a Words layer keeps, "" = the
     * default; see VisFonts). Needed for a layer's own typed words and for any font but the
     * default; null = only the song's words, in the default font.
     */
    public void setWordsMaker(@Nullable java.util.function.Function<String, com.fadcam.vislab.words.WordFeed> maker) {
        wordsMaker = maker;
    }

    /** GL thread: the feed for this typed text in this font at this pace, made on first use. */
    @Nullable
    private com.fadcam.vislab.words.WordFeed typedFeed(@NonNull String text, @NonNull String font, double beat) {
        String key = com.fadcam.vislab.words.TypedPace.key(text, font, beat);
        com.fadcam.vislab.words.WordFeed f = typedFeeds.get(key);
        if (f != null) return f;
        java.util.function.Function<String, com.fadcam.vislab.words.WordFeed> maker = wordsMaker;
        if (maker == null) return null;
        f = maker.apply(font);
        f.setTyped(text, beat);
        typedFeeds.put(key, f);
        return f;
    }

    /** GL thread: the song's words in {@code font} ("" = the song's feed itself). */
    @Nullable
    private com.fadcam.vislab.words.WordFeed songFeed(@NonNull String font) {
        com.fadcam.vislab.words.WordFeed base = words;
        if (font.isEmpty() || base == null) return base;
        SongCopy copy = songFeeds.get(font);
        if (copy == null) {
            java.util.function.Function<String, com.fadcam.vislab.words.WordFeed> maker = wordsMaker;
            if (maker == null) return base;
            copy = new SongCopy(maker.apply(font));
            songFeeds.put(font, copy);
        }
        if (copy.of != base || copy.version != base.version()) {
            copy.of = base;
            copy.version = base.version();
            copy.feed.setWords(base.words(), base.period());
        }
        return copy.feed;
    }

    /** A Words layer's font key ("" = the default). */
    @NonNull
    private static String fontOf(@NonNull CompiledScene.Layer L) {
        com.google.gson.JsonElement fe = L.source.get("font");
        return fe != null && fe.isJsonPrimitive() ? fe.getAsString().trim() : "";
    }

    /** A Words layer's Word pace (W1-P041) as last drawn: the key its typed-words feed is kept under. */
    private static double paceOf(@NonNull CompiledScene.Layer L) {
        int i = L.type.indexOf("pace");
        return com.fadcam.vislab.words.TypedPace.beat(i >= 0 ? L.knobs.values[i] : 0.6f);
    }

    @NonNull
    private static String typedText(@NonNull CompiledScene.Layer L) {
        com.google.gson.JsonElement te = L.source.get("text");
        return te != null && te.isJsonPrimitive() ? te.getAsString().trim() : "";
    }

    /**
     * The song's own clock, seconds, so words land when they are sung (the demo song's playhead,
     * Studio's clip time). NaN = use the look's clock.
     */
    public void setWordsTime(double seconds) {
        wordsTime = seconds;
    }

    /** Time each stage on the GPU (debug builds); read with {@link #gpuReport()}. */
    public void setProfiling(boolean on) {
        profile = on;
    }

    /** GPU ms per stage, averaged since the last call ("" when off or unsupported). GL thread. */
    @NonNull
    public String gpuReport() {
        return gpu != null ? gpu.report() : "";
    }

    /** CPU time of the last frame, ms (GPU time is not visible from here). */
    public float lastFrameMs() {
        return lastMs;
    }

    public int width() {
        return w;
    }

    public int height() {
        return h;
    }

    // ================================================================== lifecycle

    /** Call once on the GL thread with an ES 3 context current. */
    public void init() {
        String ext = GLES30.glGetString(GLES30.GL_EXTENSIONS);
        if (ext == null) ext = "";
        String ver = GLES30.glGetString(GLES30.GL_VERSION);
        boolean es32 = ver != null && ver.contains("OpenGL ES 3.2");
        boolean f32 = es32 || ext.contains("GL_EXT_color_buffer_float");
        boolean f16 = f32 || ext.contains("GL_EXT_color_buffer_half_float");
        hdrFormat = f16 ? GlTarget.RGBA16F : GlTarget.RGBA8;
        stateFormat = f32 ? GlTarget.RGBA32F : (f16 ? GlTarget.RGBA16F : null);
        int[] ids = new int[1];
        GLES30.glGenVertexArrays(1, ids, 0);
        vao = ids[0];
        GLES30.glGenBuffers(1, ids, 0);
        ubo = ids[0];
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, ubo);
        GLES30.glBufferData(GLES30.GL_UNIFORM_BUFFER, 32 * 4, null, GLES30.GL_DYNAMIC_DRAW);
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, ubo);
        texSpec = dataTex(NB, 1, GLES30.GL_RGBA16F, GLES30.GL_RGBA);
        texWave = dataTex(NW, 1, GLES30.GL_RGBA16F, GLES30.GL_RGBA);
        texHist = dataTex(NB, NH, GLES30.GL_R16F, GLES30.GL_RED);
        texLand = dataTex(Land.ROWS, Land.LEVELS, GLES30.GL_RGBA16F, GLES30.GL_RGBA);
        land.touch();
        // Times and places, never blended: RGBA32F as it is.
        texScore = dataTex(Score.COLS, Score.ROWS, GLES30.GL_RGBA32F, GLES30.GL_RGBA);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
        score.touch();
        texBlack = dataTex(1, 1, GLES30.GL_RGBA8, GLES30.GL_RGBA);
        gpu = profile ? new GpuTimer("living", "layers", "bloom", "finish") : null;
        initialised = true;
        Log.i(TAG, "init " + ver + " hdr=" + hdrFormat.name + " state=" + (stateFormat == null ? "none" : stateFormat.name));
    }

    /** Free everything this renderer made. GL thread, context current. */
    public void release() {
        freeLook();
        for (GlProgram p : programs.values()) p.delete();
        programs.clear();
        brokenPrograms.clear();
        GlTarget.free(main);
        GlTarget.free(half);
        GlTarget.free(echoA);
        GlTarget.free(echoB);
        main = half = echoA = echoB = null;
        bloom.free();
        if (gpu != null) gpu.release();
        gpu = null;
        com.fadcam.vislab.words.WordFeed wf = words;
        if (wf != null) wf.release();
        for (com.fadcam.vislab.words.WordFeed f : typedFeeds.values()) f.release();
        typedFeeds.clear();
        for (SongCopy s : songFeeds.values()) s.feed.release();
        songFeeds.clear();
        if (initialised) {
            GLES30.glDeleteTextures(6, new int[]{texSpec, texWave, texHist, texLand, texScore, texBlack}, 0);
            GLES30.glDeleteBuffers(1, new int[]{ubo}, 0);
            GLES30.glDeleteVertexArrays(1, new int[]{vao}, 0);
        }
        initialised = false;
        w = h = 0;
    }

    /** The GL context was lost (surface destroyed): forget ids without deleting them. */
    public void contextLost() {
        programs.clear();
        brokenPrograms.clear();
        living.clear();
        maps.clear();
        imageTex.clear();
        shapes.contextLost();
        imageRef.clear();
        movingAt.clear();
        movingGen.clear();
        sprites.contextLost();
        main = half = echoA = echoB = null;
        bloom.free();
        gpu = null;
        com.fadcam.vislab.words.WordFeed wf = words;
        if (wf != null) wf.contextLost();
        for (com.fadcam.vislab.words.WordFeed f : typedFeeds.values()) f.contextLost();
        typedFeeds.clear();
        for (SongCopy s : songFeeds.values()) s.feed.contextLost();
        songFeeds.clear();
        initialised = false;
        w = h = 0;
    }

    private void freeLook() {
        for (LivingLayers.State s : living.values()) s.free();
        living.clear();
        for (GlTarget[] m : maps.values()) freeMaps(m);
        maps.clear();
        for (int[] t : imageTex.values()) GLES30.glDeleteTextures(1, new int[]{t[0]}, 0);
        imageTex.clear();
        shapes.free();
        imageRef.clear();
        movingAt.clear();
        movingGen.clear();
        sprites.free();
        brokenLayers.clear();
        echoFresh = true;
    }

    // ================================================================== frame

    /**
     * Draw one frame.
     * @param f        what the music is doing at this moment
     * @param timeSec  the look's clock: seconds since the look started (live) or clip time (Studio)
     * @param dtSec    seconds since the previous frame (0 when paused)
     * @param fbo      framebuffer to finish into (0 = the window)
     */
    public void render(@NonNull Features f, double timeSec, double dtSec, int fbo, int outWidth, int outHeight) {
        if (!initialised) return;
        LandSource past = landSource;
        if (past == null || !past.land(land, timeSec)) land.hear(f, dtSec);
        long t0 = SystemClock.elapsedRealtimeNanos();
        lastError = null;
        outFbo = fbo;
        outW = outWidth;
        outH = outHeight;
        refreshLook();
        standInSong(f, timeSec, dtSec);
        f = heard(f);   // under a host Reactivity (Studio); untouched in the room
        if (compiled == null) {
            bindTarget(null);
            GLES30.glClearColor(0, 0, 0, transparent ? 0 : 1);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            return;
        }
        int nw = Math.max(16, Math.round(outW * renderScale));
        int nh = Math.max(16, Math.round(outH * renderScale));
        ensureTargets(nw, nh);
        double dt = Math.max(0, Math.min(0.25, dtSec));
        time = timeSec;
        frameTime = timeSec;
        frameF = f;
        signals.set(f, time);
        uploadTextures(f);
        uploadLand();
        if (compiled.readsSong) uploadScore();
        GLES30.glBindVertexArray(vao);
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glBlendEquation(GLES30.GL_FUNC_ADD);
        float lb = lookBright, lh = lookHue, ls = lookSize, lsp = lookSpeed;
        float[] follow = layerFollow;
        for (CompiledScene.Layer L : compiled.layers) {
            L.mark();
            L.knobs.host(lb, lh, lsp, 1f);     // a type's own "size" is not the layer's size
            L.common.host(1f, 0f, lsp, ls);
            L.knobs.keyScale(com.fadcam.vislab.model.KeyKnobs.scales(L.type, keyKnobs));
            L.eval(signals);
            L.follow(Float.NaN, 0f, 1f, 0f);
            if (follow != null) {
                for (int i = 0; i + 5 < follow.length; i += 6) {
                    if ((int) follow[i] != L.index) continue;
                    if (follow[i + 5] > 0.5f) L.followBy(follow[i + 1], follow[i + 2], follow[i + 3], follow[i + 4]);
                    else L.follow(follow[i + 1], follow[i + 2], follow[i + 3], follow[i + 4]);
                }
            }
        }

        // 2 + 3. living layers and the echo on the absolute 60 Hz grid (STU-8m, TickPlan): the same moment gives
        // the same picture scrubbed, played or exported. A jump (seek, scrub back, an export's first frame) forgets
        // and pre-rolls; a gap forward catches up every tick (a slow device shows what 60 fps would); a frame on the
        // same tick runs nothing, so a paused redraw no longer piles trails up.
        if (gpu != null) gpu.begin(0);
        pxScene = 2f / Math.min(w, h);
        lookScale = Math.min(w, h) / 720f;
        KnobSet e = compiled.echo;
        int echoWindow = 0;
        if (e != null) {
            e.mark();
            e.eval(signals);
            echoWindow = TickPlan.echoWindow(e.params[0]);
            if (echoA == null || echoA.w != w || echoA.h != h) {
                GlTarget.free(echoA);
                GlTarget.free(echoB);
                logResizes++;
                echoA = GlTarget.create(w, h, hdrFormat, 1, true);
                echoB = GlTarget.create(w, h, hdrFormat, 1, true);
                echoFresh = true;
            }
        }
        // Trails lost with their buffer (a new size) grow back by pre-rolling, never from black.
        if (echoFresh && e != null) lastTick = Long.MIN_VALUE;
        long tick = TickPlan.tickOf(timeSec);
        long lastTickBefore = lastTick;
        TickPlan plan = TickPlan.of(lastTick, tick, preroll(echoWindow));
        long stepStart = System.nanoTime();
        logFrames++;
        logTicks += plan.ticks;
        if (plan.jump) {
            logJumps++;
            if (logJumps <= 8) {
                Log.d("VisTick", String.format(java.util.Locale.ROOT, "jump %s: tick %s -> %d, %d ticks, %dx%d, echo %d",
                        Integer.toHexString(System.identityHashCode(this)),
                        lastTickBefore == Long.MIN_VALUE ? "none" : Long.toString(lastTickBefore), tick, plan.ticks, w,
                        h, echoWindow));
            }
        }
        lastTick = tick;
        if (plan.jump) {
            for (LivingLayers.State st : living.values()) st.restart();
        }
        // Older trail than the echo's window has faded under 2%: cleared, then laid from its window (cheap and exact).
        if (e != null && plan.echoRestarts(echoWindow)) echoFresh = true;
        if (e != null && echoFresh) {
            clear(echoA);
            clear(echoB);
            echoFresh = false;
        }
        // Several ticks in this frame: each one hears its own moment, where the host knows it.
        TickSound earlier = plan.ticks > 1 && preroll(echoWindow) > 1 ? tickSound : null;
        if (earlier != null && !earlier.reach(plan.ticks - 1)) earlier = null;
        if (earlier != null) {
            for (CompiledScene.Layer L : compiled.layers) L.rewind();
            if (e != null) e.rewind();
        }
        boolean above = false;
        for (CompiledScene.Layer L : compiled.layers) if (!L.underEcho) above = true;
        for (int k = 0; k < plan.ticks; k++) {
            float punch = plan.last(k) ? f.punch : 0f;
            time = plan.secondsAt(k);
            Features tf = f;
            if (earlier != null) {
                if (!plan.last(k)) {
                    earlier.at(plan.ticks - 1 - k, tickF);
                    passage(tickF, (frameTime - time) * land.rate());
                    hearTick(tickF);
                    tf = tickF;
                }
                punch = tf.punch;
                evalAll(tf, time);
            }
            uploadAudio(tf, LivingLayers.TICK, punch);
            for (CompiledScene.Layer L : compiled.layers) {
                if (plan.step(k, livingWindow(L))) stepGuarded(L, punch);
            }
            if (e != null && plan.echo(k, echoWindow)) echoTick(e, plan.stamp(k, echoWindow));
            // A long pre-roll hands its work to the GPU in pieces, never as one queue of hundreds of ticks
            // (the emulator's GL died after one, 12-16; a phone driver keeps less memory waiting too).
            if (plan.ticks > PREROLL_FLUSH && (k + 1) % PREROLL_FLUSH == 0) GLES30.glFlush();
        }
        time = timeSec;
        if (earlier != null) evalAll(f, time);
        logStepNs += System.nanoTime() - stepStart;
        long nowMs = SystemClock.uptimeMillis();
        if (nowMs - logAt >= 1000) {
            // Only a second with a jump or slow stepping (a pre-roll's cost on the phone): quiet while playing.
            if (logAt != 0 && (logJumps > 0 || logStepNs > 20_000_000L)) {
                Log.d("VisTick", String.format(java.util.Locale.ROOT,
                        Integer.toHexString(System.identityHashCode(this)) + " %d frames, %d jumps, %d ticks, %d resizes, %.1f ms stepping, last tick %d, %dx%d",
                        logFrames, logJumps, logTicks, logResizes, logStepNs / 1e6, tick, w, h));
            }
            logAt = nowMs;
            logFrames = logJumps = logTicks = logResizes = 0;
            logStepNs = 0;
        }

        uploadAudio(f, (float) dt, f.punch);

        // 4. the layers above the echo, or every layer when the look has none
        if (gpu != null) gpu.begin(1);
        GlTarget canvas;
        if (e != null) {
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
            GlTarget cur = echoA;
            if (above) {
                clear(main);
                blit(cur.tex(), main, 1f);
                for (CompiledScene.Layer L : compiled.layers) if (!L.underEcho) drawGuarded(L, main);
                canvas = main;
            } else {
                canvas = cur;
            }
        } else {
            clear(main);
            for (CompiledScene.Layer L : compiled.layers) drawGuarded(L, main);
            canvas = main;
        }

        // 5. bloom
        KnobSet post = compiled.post;
        post.eval(signals);
        VisType pt = types.post;
        float bloomAmt = post.value(pt, "bloom", 0.8f);
        boolean bloomOn = bloomAmt > 0.001f;
        if (gpu != null) gpu.begin(2);
        if (bloomOn) bloom.run(this, canvas, post.value(pt, "bloomThreshold", 0.6f), post.value(pt, "bloomRadius", 0.75f));

        // 6. finish
        if (gpu != null) gpu.begin(3);
        bindTarget(null);
        GLES30.glDisable(GLES30.GL_BLEND);
        float[] P = finishParams;
        System.arraycopy(post.params, 0, P, 0, 48);
        // The upsample chain sums every level: average it so Bloom means the same at any size.
        if (bloomOn) P[1] = bloomAmt * 1.6f / bloom.used;
        float[] bg = compiled.background;
        boolean see = transparent || bg == null;
        P[28] = bg != null ? bg[0] : 0f;
        P[29] = bg != null ? bg[1] : 0f;
        P[30] = bg != null ? bg[2] : 0f;
        P[31] = see ? 0f : 1f;
        // See-through output handed to a compositor we do not control (an Android window,
        // a browser) must be screen alpha: light with zero coverage is clamped to black there.
        P[32] = alphaMode >= 0 ? alphaMode : (see ? 1f : 0f);
        if (forceFrame >= 0) P[24] = forceFrame;
        GlProgram cp = program("fullscreen.vert", "composite.frag");
        int unit = useParams(cp, P, compiled.palette, pxScene, 0f, 1f, 1f);
        tex(cp, "uScene", canvas.tex(), unit++);
        tex(cp, "uBloom", bloomOn ? bloom.result() : texBlack, unit);
        drawFullscreen();
        if (gpu != null) gpu.frameDone();
        lastMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6f;
    }

    private final float[] finishParams = new float[48];

    /** STU-8m: one echo tick: last tick's trail warped and faded by 1/60 s, then (when stamped) the under-echo layers at this tick's time. */
    private void echoTick(@NonNull KnobSet e, boolean stamp) {
        GlTarget prev = echoA, cur = echoB;
        clear(cur);
        bindTarget(cur);
        GLES30.glDisable(GLES30.GL_BLEND);
        GlProgram p = program("fullscreen.vert", "echo.frag");
        int unit = useParams(p, e.params, compiled.palette, pxScene, 0f, 1f, 1f);
        tex(p, "uPrev", prev.tex(), unit);
        drawFullscreen();
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        if (stamp) for (CompiledScene.Layer L : compiled.layers) if (L.underEcho) drawGuarded(L, cur);
        echoA = cur;
        echoB = prev;
    }

    /** The look's clock on the tick being run. */
    double stepSeconds() {
        return time;
    }

    /** Every layer's knobs and the echo's, for the sound {@code f} at {@code t}. */
    private void evalAll(@NonNull Features f, double t) {
        signals.set(f, t);
        for (CompiledScene.Layer L : compiled.layers) L.eval(signals);
        if (compiled.echo != null) compiled.echo.eval(signals);
    }

    /** STU-8m: how many ticks before a jump a living layer must run to look as it does in play (TickPlan). */
    private static int livingWindow(@NonNull CompiledScene.Layer L) {
        String draw = L.type.draw;
        if (VisType.DRAW_PARTICLES.equals(draw)) {
            return TickPlan.particleWindow(L.knobs.value(L.type, "life", 2.5f), L.knobs.value(L.type, "lifeVar", 0f));
        }
        if (VisType.DRAW_SLIME.equals(draw) || VisType.DRAW_RD.equals(draw)) return TickPlan.HEAVY;
        return 0;
    }

    /** STU-8m: a jump's pre-roll: the longest any living layer or the echo needs. */
    private int preroll(int echoWindow) {
        int n = Math.max(1, echoWindow);
        for (CompiledScene.Layer L : compiled.layers) n = Math.max(n, livingWindow(L));
        return n;
    }

    private void refreshLook() {
        VisScene want = pendingScene;
        String[] b = brand;
        if (want != scene) {
            scene = want;
            freeLook();
            compiled = null;
            lastTick = Long.MIN_VALUE;
        }
        if (resetRequested) {
            resetRequested = false;
            freeLook();
            lastTick = Long.MIN_VALUE;
        }
        if (scene == null) return;
        if (compiled == null || compiled.edits != scene.edits() || b != compiledBrand) {
            try {
                CompiledScene before = compiled;
                compiled = new CompiledScene(scene, types, b);
                compiled.carryFrom(before);
                compiledBrand = b;
                // Layers that were removed must not keep GPU memory.
                java.util.Set<Object> alive = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                for (CompiledScene.Layer L : compiled.layers) alive.add(L.source);
                java.util.Iterator<Map.Entry<Object, LivingLayers.State>> it = living.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<Object, LivingLayers.State> en = it.next();
                    if (!alive.contains(en.getKey())) {
                        en.getValue().free();
                        it.remove();
                    }
                }
                java.util.Iterator<Map.Entry<Object, GlTarget[]>> mi = maps.entrySet().iterator();
                while (mi.hasNext()) {
                    Map.Entry<Object, GlTarget[]> en = mi.next();
                    if (alive.contains(en.getKey())) continue;
                    freeMaps(en.getValue());
                    mi.remove();
                }
                // A removed picture layer gives its texture back now, not at the next look switch
                // (audit 10-18 V7: twenty of them could hold ~100 MB of GPU memory).
                java.util.Iterator<Map.Entry<Object, int[]>> ii = imageTex.entrySet().iterator();
                while (ii.hasNext()) {
                    Map.Entry<Object, int[]> en = ii.next();
                    if (alive.contains(en.getKey())) continue;
                    GLES30.glDeleteTextures(1, new int[]{en.getValue()[0]}, 0);
                    imageRef.remove(en.getKey());
                    movingAt.remove(en.getKey());
                    movingGen.remove(en.getKey());
                    ii.remove();
                }
                sprites.prune(alive);
                shapes.prune(alive);
                // Word feeds (typed text, or the song's words in a font) no layer shows any more.
                java.util.Set<String> texts = new java.util.HashSet<>();
                java.util.Set<String> fonts = new java.util.HashSet<>();
                for (CompiledScene.Layer L : compiled.layers) {
                    if (!VisType.DRAW_WORDS.equals(L.type.draw)) continue;
                    String text = typedText(L);
                    if (text.isEmpty()) fonts.add(fontOf(L));
                    else texts.add(com.fadcam.vislab.words.TypedPace.key(text, fontOf(L), paceOf(L)));
                }
                java.util.Iterator<Map.Entry<String, com.fadcam.vislab.words.WordFeed>> ti = typedFeeds.entrySet().iterator();
                while (ti.hasNext()) {
                    Map.Entry<String, com.fadcam.vislab.words.WordFeed> en = ti.next();
                    if (texts.contains(en.getKey())) continue;
                    en.getValue().release();
                    ti.remove();
                }
                java.util.Iterator<Map.Entry<String, SongCopy>> si = songFeeds.entrySet().iterator();
                while (si.hasNext()) {
                    Map.Entry<String, SongCopy> en = si.next();
                    if (fonts.contains(en.getKey())) continue;
                    en.getValue().feed.release();
                    si.remove();
                }
                if (compiled.echo == null) echoFresh = true;
            } catch (RuntimeException e) {
                lastError = "look: " + e.getMessage();
                Log.w(TAG, lastError, e);
                compiled = null;
            }
        }
    }

    private void ensureTargets(int nw, int nh) {
        if (nw == w && nh == h && main != null) return;
        w = nw;
        h = nh;
        GlTarget.free(main);
        GlTarget.free(half);
        GlTarget.free(echoA);
        GlTarget.free(echoB);
        echoA = echoB = null;
        main = GlTarget.create(w, h, hdrFormat, 1, true);
        half = GlTarget.create(Math.max(1, w >> 1), Math.max(1, h >> 1), hdrFormat, 1, true);
        bloom.ensure(w, h, hdrFormat);
        echoFresh = true;
    }

    // ================================================================== layers

    private void stepGuarded(@NonNull CompiledScene.Layer L, float punch) {
        if (brokenLayers.containsKey(L.source)) return;
        String draw = L.type.draw;
        if (!VisType.DRAW_PARTICLES.equals(draw) && !VisType.DRAW_SLIME.equals(draw) && !VisType.DRAW_RD.equals(draw)) return;
        if (stateFormat == null) {
            broken(L, "this phone cannot simulate " + L.type.label);
            return;
        }
        try {
            LivingLayers.State st = living.get(L.source);
            if (VisType.DRAW_PARTICLES.equals(draw)) {
                if (st == null) living.put(L.source, st = new LivingLayers.Particles());
                ((LivingLayers.Particles) st).step(this, L, punch);
            } else if (VisType.DRAW_SLIME.equals(draw)) {
                if (st == null) living.put(L.source, st = new LivingLayers.Slime());
                ((LivingLayers.Slime) st).step(this, L);
            } else {
                if (st == null) living.put(L.source, st = new LivingLayers.Rd());
                ((LivingLayers.Rd) st).step(this, L, punch);
            }
        } catch (RuntimeException e) {
            broken(L, e.getMessage());
        }
    }

    private void drawGuarded(@NonNull CompiledScene.Layer L, @NonNull GlTarget target) {
        if (brokenLayers.containsKey(L.source)) return;
        try {
            drawLayer(L, target);
        } catch (RuntimeException e) {
            broken(L, e.getMessage());
        }
    }

    /** One broken layer is reported once and skipped; every other layer keeps playing. */
    private void broken(@NonNull CompiledScene.Layer L, @Nullable String why) {
        brokenLayers.put(L.source, why);
        lastError = L.type.label + ": " + why;
        Log.w(TAG, "layer off: " + lastError);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
    }

    private void drawLayer(@NonNull CompiledScene.Layer L, @NonNull GlTarget target) {
        VisType t = L.type;
        float opacity = L.opacity();
        if (opacity <= 0.001f) return;
        String draw = t.draw;
        boolean fullscreenLike = VisType.DRAW_FULLSCREEN.equals(draw) || VisType.DRAW_IMAGE.equals(draw)
                || VisType.DRAW_SPRITE.equals(draw) || VisType.DRAW_SLIME.equals(draw) || VisType.DRAW_RD.equals(draw) || VisType.DRAW_WORDS.equals(draw);
        GlTarget dst = target;
        float px = pxScene;
        // Moved / sized / turned needs nothing here: the layer is made in that space (useDrawn).
        // Only softness needs the layer on its own first, at half size (cheaper; the softening
        // hides it).
        GlTarget[] own = t.maps.isEmpty() ? null : drawMaps(L, px);
        boolean soft = L.soft() > 0.001f;
        if (soft || (fullscreenLike && L.res < 0.99f)) {
            dst = half;
            px = pxScene * 2f;
            clear(dst);
        }
        bindTarget(dst);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        float drawOpacity = dst == target ? opacity : 1f;
        if (VisType.DRAW_FULLSCREEN.equals(draw)) {
            GlProgram p = program("fullscreen.vert", t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            if (own != null) bindMaps(p, own, own.length, unit);
            drawFullscreen();
        } else if (VisType.DRAW_IMAGE.equals(draw)) {
            int[] img = imageTexture(L);
            GlProgram p = program("fullscreen.vert", t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uImage", img[0], unit);
            GLES30.glUniform1f(p.u("uImageAspect"), img[2] > 0 ? (float) img[1] / img[2] : 1f);
            drawFullscreen();
        } else if (VisType.DRAW_SPRITE.equals(draw)) {
            SpriteLayers.Frame fr = sprites.frame(L, spriteSource, frameF, time, hitCounter);
            GlProgram p = program("fullscreen.vert", t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uSheet", fr.tex, unit);
            GLES30.glUniform4f(p.u("uCell"), fr.rect[0], fr.rect[1], fr.rect[2], fr.rect[3]);
            GLES30.glUniform1f(p.u("uCellAspect"), fr.aspect);
            drawFullscreen();
        } else if (VisType.DRAW_WORDS.equals(draw)) {
            // The layer's own words (typed, kept in the look) win over the song's.
            String text = typedText(L);
            String font = fontOf(L);
            com.fadcam.vislab.words.WordFeed feed = text.isEmpty() ? songFeed(font)
                    : typedFeed(text, font, com.fadcam.vislab.words.TypedPace.beat(L.knobs.value(t, "pace", 0.6f)));
            if (feed == null) return;
            // The song's clock, moved with the echo tick being stamped (STU-8m: time - frameTime is 0 outside it).
            double now = text.isEmpty() && !Double.isNaN(wordsTime) ? wordsTime + (time - frameTime) : time;
            // Words = a path, a behaviour and a letter style (see words.frag). Keep each word in
            // view as long as its behaviour needs: smoke and sparkle linger after the word, a
            // burst's rocket climbs before it.
            int path = Math.round(L.knobs.value(t, "path", 0f));
            int beh = Math.round(L.knobs.value(t, "behaviour", 0f));
            double back = 4.0;
            double lead = L.knobs.value(t, "lead", 3f);
            if (beh == 3) back = Math.max(back, 3.2 / Math.max(L.knobs.value(t, "smoke", 1f), 0.2f));
            if (beh == 4 || beh == 5) back = Math.max(back, 3.0);
            if (path == 1) back = Math.max(back, 14.0);   // the spiral fills with the lines already sung
            if (beh == 4) lead = Math.max(lead, 0.8);
            if (beh == 5) lead = Math.max(lead, 1.3);
            // A ribbon carrying the words away shows the ones already sung, far off: keep those.
            if (path == 0 && L.knobs.value(t, "travel", 0f) > 0.5f) {
                back = Math.max(lead, back);
                lead = 1.5;
            }
            back += L.knobs.value(t, "back", 0f);   // Look behind: keep the sung words longer
            feed.update(now, lead, back);
            // One small program per scene and letter style: all of them in one ran at 5 fps.
            // Letters arrive (W1-P040): Studio's letter animations, one small program each; 0 = none of it compiled
            int letterIn = Math.round(L.knobs.value(t, "letterIn", 0f));
            String defs = "#define WPATH " + path + "\n#define BEHAVIOUR " + beh + "\n#define LETTER_STYLE "
                    + Math.round(L.knobs.value(t, "letters", 0f)) + "\n#define LETTER_IN " + letterIn + "\n";
            GlProgram p = program("fullscreen.vert", t.frag, defs);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uWords", feed.texture(), unit++);
            if (letterIn > 0) tex(p, "uLetterEdges", feed.edgeTexture(), unit);
            GLES30.glUniform4fv(p.u("uWord"), com.fadcam.vislab.words.WordFeed.SLOTS, feed.u, 0);
            GLES30.glUniform4fv(p.u("uWordB"), com.fadcam.vislab.words.WordFeed.SLOTS, feed.ub, 0);
            GLES30.glUniform1f(p.u("uWordCount"), feed.count);
            GLES30.glUniform1f(p.u("uFlowNow"), feed.flowNow);
            // Where words enter and leave the window: Fade softens both (words.frag edgeFade).
            GLES30.glUniform2f(p.u("uWordWin"), (float) lead, (float) back);
            drawFullscreen();
        } else if (VisType.DRAW_INSTANCED.equals(draw)) {
            GlProgram p = program(t.vert, t.frag);
            useDrawn(p, L, px, drawOpacity);
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, t.verts, instances(L));
        } else if (VisType.DRAW_PARTICLES.equals(draw)) {
            LivingLayers.State st = living.get(L.source);
            if (!(st instanceof LivingLayers.Particles) || ((LivingLayers.Particles) st).cur == null) return;
            LivingLayers.Particles ps = (LivingLayers.Particles) st;
            // Look = Sprite builds its own variant of the program (PSPRITE in both stages), so
            // the other looks' program stays exactly as it was: no extra size on the Note 9.
            boolean sprite = ParticleSpriteFrames.isSpriteLook(L.knobs.value(t, "look", 0f));
            GlProgram p = sprite ? program(t.vert, t.frag, PSPRITE, PSPRITE) : program(t.vert, t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uState0", ps.cur.texs[0], unit++);
            tex(p, "uState1", ps.cur.texs[1], unit++);
            if (sprite) particleSheet(p, L, unit);
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, 6, ps.n);
        } else if (VisType.DRAW_SLIME.equals(draw)) {
            LivingLayers.State st = living.get(L.source);
            if (!(st instanceof LivingLayers.Slime) || ((LivingLayers.Slime) st).trailA == null) return;
            GlProgram p = program("fullscreen.vert", t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uTrail", ((LivingLayers.Slime) st).trailA.tex(), unit);
            drawFullscreen();
        } else if (VisType.DRAW_RD.equals(draw)) {
            LivingLayers.State st = living.get(L.source);
            if (!(st instanceof LivingLayers.Rd) || ((LivingLayers.Rd) st).a == null) return;
            GlProgram p = program("fullscreen.vert", t.frag);
            int unit = useDrawn(p, L, px, drawOpacity);
            tex(p, "uState", ((LivingLayers.Rd) st).a.tex(), unit);
            drawFullscreen();
        }
        if (soft) soften(dst, target, L.soft(), opacity);
        else if (dst != target) blit(dst.tex(), target, opacity);
    }

    /**
     * Draws the small pictures layer {@code L} works from, each with the layer's own knobs and the ones before it in
     * hand. They hold nothing from frame to frame, so a jump needs no run-up.
     */
    @NonNull
    private GlTarget[] drawMaps(@NonNull CompiledScene.Layer L, float px) {
        java.util.List<VisMap> want = L.type.maps;
        GlTarget[] have = maps.get(L.source);
        if (have == null || have.length != want.size()) {
            if (hdrFormat == GlTarget.RGBA8) throw new IllegalStateException("this phone cannot draw " + L.type.label);
            if (have != null) freeMaps(have);
            maps.put(L.source, have = new GlTarget[want.size()]);
        }
        GLES30.glDisable(GLES30.GL_BLEND);
        for (int i = 0; i < have.length; i++) {
            VisMap m = want.get(i);
            if (have[i] == null) {
                have[i] = GlTarget.create(m.w, m.h, hdrFormat, 1, true);
                if (m.mips) {
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, have[i].tex());
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
                }
            }
            bindTarget(have[i]);
            GlProgram p = program(VisMap.VERT, m.frag);
            bindMaps(p, have, i, useDrawn(p, L, px, 1f));
            drawFullscreen();
            if (m.mips) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, have[i].tex());
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
            }
        }
        return have;
    }

    /** The first {@code n} of a layer's small pictures as {@code uMap0}, {@code uMap1}... from {@code unit} up. */
    private void bindMaps(@NonNull GlProgram p, @NonNull GlTarget[] own, int n, int unit) {
        for (int i = 0; i < n; i++) tex(p, "uMap" + i, own[i].tex(), unit++);
    }

    private static void freeMaps(@NonNull GlTarget[] own) {
        for (GlTarget m : own) GlTarget.free(m);
    }

    /** Lay a layer drawn on its own onto {@code target}, softened (0 sharp .. 1 very soft). */
    private void soften(@NonNull GlTarget src, @NonNull GlTarget target, float soft, float opacity) {
        bindTarget(target);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GlProgram p = program("fullscreen.vert", "soften.frag");
        int unit = useBare(p);
        tex(p, "uSrc", src.tex(), unit);
        GLES30.glUniform1f(p.u("uOpacity"), opacity);
        GLES30.glUniform1f(p.u("uSoft"), soft);
        drawFullscreen();
    }

    /** The Particles program's sprite variant (Look = Sprite): particles.vert / .frag PSPRITE. */
    private static final String PSPRITE = "#define PSPRITE 1\n";
    private final float[] sprOrder = new float[ParticleSpriteFrames.MAX_ORDER];

    /**
     * A Particles layer drawing its sprite sheet: the whole atlas on {@code unit}, the play order
     * and the grid as uniforms; each particle works out its own frame from its age in the shader
     * (ParticleSpriteFrames' maths). No sheet chosen = the built-in record, as a Sprite layer.
     */
    private void particleSheet(@NonNull GlProgram p, @NonNull CompiledScene.Layer L, int unit) {
        SpriteLayers.Sheet sh = sprites.sheet(L, spriteSource);
        tex(p, "uSheet", sh.tex, unit);
        SpriteAtlas a = sh.atlas;
        VisType t = L.type;
        int n = 0;
        float fps = 0f, mode = 0f, cols = 1f, aspect = 1f;
        float stepX = 0f, stepY = 0f, gutX = 0.5f, gutY = 0.5f, cellW = 0f, cellH = 0f;
        if (a != null) {
            n = ParticleSpriteFrames.packOrder(a.order, sprOrder);
            fps = ParticleSpriteFrames.packedFps(a.order.length, a.fps, L.knobs.value(t, "spriteFps", 0f));
            mode = ParticleSpriteFrames.mode(Math.round(L.knobs.value(t, "spritePlay", 0f)), a.pingpong);
            float bw = a.bitmap.getWidth(), bh = a.bitmap.getHeight();
            cols = a.cols;
            aspect = a.aspect();
            stepX = (a.cellW + 2f * a.gutter) / bw;
            stepY = (a.cellH + 2f * a.gutter) / bh;
            gutX = a.gutter / bw;
            gutY = a.gutter / bh;
            cellW = a.cellW / bw;
            cellH = a.cellH / bh;
        }
        int l;
        if ((l = p.u("uSprA")) >= 0) GLES30.glUniform4f(l, n, fps, mode, L.knobs.value(t, "spriteLife", 0f) > 0.5f ? 1f : 0f);
        if ((l = p.u("uSprB")) >= 0) GLES30.glUniform4f(l, L.knobs.value(t, "spriteTurn", 0f) > 0.5f ? 1f : 0f,
                Math.max(0f, Math.min(1f, L.knobs.value(t, "spriteTint", 0f))), cols, aspect);
        if ((l = p.u("uSprGrid")) >= 0) GLES30.glUniform4f(l, stepX, stepY, gutX, gutY);
        if ((l = p.u("uSprCell")) >= 0) GLES30.glUniform2f(l, cellW, cellH);
        if ((l = p.u("uSprOrder[0]")) >= 0 && n > 0) GLES30.glUniform4fv(l, (n + 3) / 4, sprOrder, 0);
    }

    private int instances(@NonNull CompiledScene.Layer L) {
        long n = 1;
        for (Object x : L.type.instances) {
            if (x instanceof Integer) n *= (Integer) x;
            else n *= Math.max(1, (int) Math.floor(L.knobs.value(L.type, (String) x, 1f)));
        }
        return (int) Math.min(n, 4_000_000L);
    }

    @NonNull
    private int[] imageTexture(@NonNull CompiledScene.Layer L) {
        int[] t = imageTex.get(L.source);
        String want = imageRefOf(L);
        ImageSource moving = images;
        if (want != null && moving != null && moving.moves(want)) return movingTexture(L, want, moving, t);
        Object ref = want == null ? "" : want;
        if (t != null && ref.equals(imageRef.get(L.source))) return t;
        if (t != null) GLES30.glDeleteTextures(1, new int[]{t[0]}, 0);
        ImageSource src = images;
        Bitmap bmp = src != null ? src.bitmap(want) : null;
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        int bw = 1, bh = 1;
        if (bmp != null && !bmp.isRecycled()) {
            // GLUtils uploads Android's premultiplied bitmap as-is: premultiplied, as the shader expects.
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
            bw = bmp.getWidth();
            bh = bmp.getHeight();
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        } else {
            ByteBuffer clear = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, clear);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        t = new int[]{ids[0], bw, bh};
        imageTex.put(L.source, t);
        imageRef.put(L.source, ref);
        movingAt.remove(L.source);
        movingGen.remove(L.source);
        return t;
    }

    /**
     * A moving picture's texture (R12; R9's Studio sprites and clips): made once per layer and
     * reference, its pixels replaced whenever the clock has moved since the last fill. No
     * mipmaps, which would be rebuilt every frame.
     */
    @NonNull
    private int[] movingTexture(@NonNull CompiledScene.Layer L, @NonNull String want,
                                @NonNull ImageSource src, @Nullable int[] t) {
        boolean fresh = t == null || !want.equals(imageRef.get(L.source));
        Double at = movingAt.get(L.source);
        if (!fresh && at != null && at == frameTime) return t;
        // The Video element's own speed (1 for a picture layer showing a video).
        Bitmap bmp = src.frame(want, frameTime * Math.max(0f, L.knobs.value(L.type, "speed", 1f)));
        boolean have = bmp != null && !bmp.isRecycled();
        if (!fresh && !have) return t;
        if (fresh) {
            if (t != null) GLES30.glDeleteTextures(1, new int[]{t[0]}, 0);
            int[] ids = new int[1];
            GLES30.glGenTextures(1, ids, 0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            if (!have) {
                // Nothing yet: clear until the first frame arrives.
                ByteBuffer clear = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, clear);
            }
            t = new int[]{ids[0], 1, 1};
            imageTex.put(L.source, t);
            imageRef.put(L.source, want);
        }
        if (have) {
            long gen = src.frameGeneration(want);
            Long sent = movingGen.get(L.source);
            if (!fresh && gen >= 0 && sent != null && sent == gen) {
                movingAt.put(L.source, frameTime);   // the same picture as the texture already holds
                return t;
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0]);
            if (gen >= 0) movingGen.put(L.source, gen); else movingGen.remove(L.source);
            if (!fresh && bmp.getWidth() == t[1] && bmp.getHeight() == t[2]) {
                GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bmp);
            } else {
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
            }
            t[1] = bmp.getWidth();
            t[2] = bmp.getHeight();
            movingAt.put(L.source, frameTime);
        }
        return t;
    }

    // ================================================================== GL helpers (package)

    @NonNull
    GlProgram program(@NonNull String vert, @NonNull String frag) {
        return program(vert, frag, "");
    }

    /** {@code defines}: lines put ahead of the fragment shader to build a smaller variant of it. */
    GlProgram program(@NonNull String vert, @NonNull String frag, @NonNull String defines) {
        return program(vert, frag, "", defines);
    }

    /** As above, with lines ahead of the vertex shader too ({@code vertDefines}). */
    GlProgram program(@NonNull String vert, @NonNull String frag, @NonNull String vertDefines, @NonNull String defines) {
        String key = vert + "|" + frag + (defines.isEmpty() ? "" : "|" + defines)
                + (vertDefines.isEmpty() ? "" : "|v:" + vertDefines);
        GlProgram p = programs.get(key);
        if (p != null) return p;
        String bad = brokenPrograms.get(key);
        if (bad != null) throw new IllegalStateException(bad);
        try {
            p = GlProgram.link(key, lib.assemble(vert, vertDefines), lib.assemble(frag, defines));
        } catch (RuntimeException e) {
            brokenPrograms.put(key, String.valueOf(e.getMessage()));
            throw e;
        }
        programs.put(key, p);
        return p;
    }

    void bindTarget(@Nullable GlTarget t) {
        if (t != null) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, t.fb);
            GLES30.glViewport(0, 0, t.w, t.h);
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outFbo);
            GLES30.glViewport(0, 0, outW, outH);
        }
    }

    void clear(@NonNull GlTarget t) {
        bindTarget(t);
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glClearColor(0, 0, 0, 0);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
    }

    void drawFullscreen() {
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
    }

    void tex(@NonNull GlProgram p, @NonNull String name, int texId, int unit) {
        int l = p.u(name);
        if (l < 0) return;
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId);
        GLES30.glUniform1i(l, unit);
    }

    /** Use a program with only the sound textures bound. Returns the next free texture unit. */
    int useBare(@NonNull GlProgram p) {
        GLES30.glUseProgram(p.id);
        tex(p, "uSpec", texSpec, 0);
        tex(p, "uWave", texWave, 1);
        tex(p, "uHist", texHist, 2);
        tex(p, "uLand", texLand, LAND_UNIT);
        int l = p.u("uLandNow");
        // An earlier tick stamped into the echo stands that much further back in the song.
        if (l >= 0) GLES30.glUniform2f(l, (float) (land.held() - (frameTime - time) * land.rate()), land.rate());
        tex(p, "uScore", texScore, SCORE_UNIT);
        if ((l = p.u("uScoreNow")) >= 0) {
            double back = (frameTime - time) * land.rate();
            GLES30.glUniform4f(l, (float) (score.intoSlot() - back), (float) (score.intoHalf() - back),
                    (float) (1 - ahead * ahead * (3 - 2 * ahead)), (float) (songShown - back));
        }
        return 3;
    }

    /** Use a program for a layer: its knobs, palette, seed, light/paint and opacity. */
    int useLayer(@NonNull GlProgram p, @NonNull CompiledScene.Layer L, float px, float opacity, @Nullable float[] pal) {
        // A layer's own colours, unless the brand lock is on: then everything is in the brand.
        float[] own = L.palette != null && compiledBrand == null ? L.palette : null;
        return useParams(p, L.knobs.params, pal != null ? pal : (own != null ? own : compiled.palette),
                px, L.seed, L.add, opacity);
    }

    /**
     * A layer being drawn on screen: its knobs, plus where it sits (moved / sized / turned). The
     * layer is MADE in that space (common.glsl placeIn / placeOut), not drawn and then moved like
     * a card. Never for a living layer's simulation step: that runs in the layer's own space.
     */
    private int useDrawn(@NonNull GlProgram p, @NonNull CompiledScene.Layer L, float px, float opacity) {
        float size = L.size();
        int unit = useLayer(p, L, px / size, opacity, null);
        int l = p.u("uView");
        if (l >= 0) GLES30.glUniform4f(l, L.x(), L.y(), (float) (Math.log(size) / Math.log(2)), (float) Math.toRadians(L.turn()));
        return unit;
    }

    int useParams(@NonNull GlProgram p, @NonNull float[] params, @NonNull float[] pal, float px, float seed, float add, float opacity) {
        int unit = useBare(p);
        int l;
        if ((l = p.u("uP")) >= 0) GLES30.glUniform4fv(l, 12, params, 0);
        if ((l = p.u("uPal[0]")) >= 0) GLES30.glUniform3fv(l, 5, pal, 0);
        if ((l = p.u("uPx")) >= 0) GLES30.glUniform1f(l, px);
        if ((l = p.u("uLookPx")) >= 0) GLES30.glUniform1f(l, px * lookScale);
        if ((l = p.u("uSeed")) >= 0) GLES30.glUniform1f(l, seed);
        if ((l = p.u("uAdd")) >= 0) GLES30.glUniform1f(l, add);
        if ((l = p.u("uOpacity")) >= 0) GLES30.glUniform1f(l, opacity);
        return unit;
    }

    private void blit(int texId, @NonNull GlTarget target, float opacity) {
        bindTarget(target);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GlProgram p = program("fullscreen.vert", "copy.frag");
        int unit = useBare(p);
        tex(p, "uSrc", texId, unit);
        GLES30.glUniform1f(p.u("uOpacity"), opacity);
        drawFullscreen();
    }

    // ================================================================== sound

    private void uploadAudio(@NonNull Features f, float dt, float punch) {
        FloatBuffer u = uboBuf;
        u.clear();
        u.put(f.bass).put(f.low).put(f.mid).put(f.high);
        u.put(f.air).put(f.level).put(f.voice).put(f.bright);
        u.put(f.kick).put(f.snare).put(f.hat).put(f.beat);
        u.put((float) time).put(dt).put(f.beatPhase).put(f.barPhase);
        u.put(f.bassAcc).put(f.levelAcc).put(f.energy).put(punch);
        float m = Math.max(1, Math.min(w, h));
        u.put(w).put(h).put(w / m).put(h / m);
        for (int i = 0; i < 8; i++) u.put(f.shockAge(i));
        u.flip();
        // Claimed every time, not once: in Studio several looks take turns on one GL context, and the look made last would
        // otherwise lend its clock and sound to all the others.
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, ubo);
        GLES30.glBufferSubData(GLES30.GL_UNIFORM_BUFFER, 0, 32 * 4, u);
    }

    private void uploadTextures(@NonNull Features f) {
        FloatBuffer s = specBuf;
        s.clear();
        for (int i = 0; i < NB; i++) s.put(f.spec[i]).put(f.peak[i]).put(f.raw[i]).put(0f);
        s.flip();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSpec);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, NB, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, s);
        FloatBuffer wv = waveBuf;
        wv.clear();
        for (int i = 0; i < NW; i++) wv.put(f.waveL[i]).put(f.waveR[i]).put(0f).put(0f);
        wv.flip();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWave);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, NW, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, wv);
        FloatBuffer hb = histBuf;
        hb.clear();
        hb.put(f.hist);
        hb.flip();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texHist);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, NB, NH, GLES30.GL_RED, GLES30.GL_FLOAT, hb);
    }

    /** The land as the look hears it: softer or stronger under a host Reactivity. Sent only when it changed. */
    private void uploadLand() {
        float r = hostReact;
        if (!land.takeFresh() && r == landReact) return;
        landReact = r;
        FloatBuffer b = landBuf;
        b.clear();
        if (r == 1f) b.put(land.rows);
        else for (float v : land.rows) b.put(louder(v, r));
        b.flip();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texLand);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, Land.ROWS, Land.LEVELS, GLES30.GL_RGBA, GLES30.GL_FLOAT, b);
    }

    /**
     * Where this frame is in the song, and the map around it: the whole song's where the host knows it, else what has
     * been heard. Sets {@code f}'s passage signals.
     */
    private void standInSong(@NonNull Features f, double lookSec, double dtSec) {
        boolean anew = songAnew;       // before the source is read: it is set after it
        if (anew) songAnew = false;
        SongSource src = songSource;
        if (anew) {
            heardMap = new SongMap(false);
            songMap = null;
            ahead = 0;
            songComes = false;
            songShift = src != null && src.slowly() ? songShown : 0;
        }
        SongMap whole = src != null && compiled != null && compiled.readsSong ? src.map() : null;
        if (whole == null || songComes) heardMap.hear(f, dtSec);
        if (whole != songMap) {
            songComes = whole != null && songMap == null && src.slowly() && heardMap.seconds() > 1;
            if (!songComes) ahead = whole != null ? 1 : 0;
            if (whole != null) songShift = src.slowly() ? heardMap.seconds() + songShift - src.seconds(lookSec) : 0;
            songMap = whole;
        }
        if (songComes) {
            ahead = Math.min(1, ahead + Math.max(0, dtSec) / TURN);
            if (ahead >= 1) songComes = false;
        }
        double now = whole != null ? src.seconds(lookSec) : heardMap.seconds();
        score.stand(whole != null ? whole : heardMap, now, whole != null ? src.loop() : 0, songComes ? heardMap : null, ahead);
        songShown = now + songShift;
        passage(f, 0);
    }

    /** The passage's signals {@code back} song seconds before this frame. */
    private void passage(@NonNull Features f, double back) {
        f.lift = score.half(Score.PART, 0, back);
        f.mood = score.half(Score.MOOD, 0, back);
    }

    /** The picture of the song as the look hears it: softer or stronger under a host Reactivity. Sent only when it changed. */
    private void uploadScore() {
        float r = hostReact;
        if (!score.takeFresh() && r == scoreReact) return;
        scoreReact = r;
        if (scoreBuf == null) scoreBuf = buf(score.rows.length);
        FloatBuffer b = scoreBuf;
        b.clear();
        b.put(score.rows);
        if (r != 1f) {
            // How strong each thing is, never when it comes. Nothing heard: nothing stands there.
            for (int i = 0; i < Score.TUNE * Score.COLS; i++) {
                float v = score.rows[i * 4 + 1], kind = (float) Math.floor(v);
                b.put(i * 4 + 1, r <= 0.001f ? 0f : kind + Math.min(0.99f, louder(v - kind, r)));
            }
            for (int i = 0; i < Score.COLS; i++) {
                int t = (Score.TUNE * Score.COLS + i) * 4, a = (Score.LAND * Score.COLS + i) * 4, p = (Score.PART * Score.COLS + i) * 4, m = (Score.MOOD * Score.COLS + i) * 4;
                b.put(t + 1, louder(score.rows[t + 1], r));
                for (int j = 0; j < 4; j++) b.put(a + j, louder(score.rows[a + j], r));
                b.put(p, louder(score.rows[p], r));
                b.put(m + 1, louder(score.rows[m + 1], r));
            }
        }
        b.flip();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texScore);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, Score.COLS, Score.ROWS, GLES30.GL_RGBA, GLES30.GL_FLOAT, b);
    }

    private static int dataTex(int w, int h, int internal, int format) {
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        int type = internal == GLES30.GL_RGBA8 ? GLES30.GL_UNSIGNED_BYTE : GLES30.GL_FLOAT;
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, null);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        return ids[0];
    }

    @NonNull
    private static FloatBuffer buf(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
}
