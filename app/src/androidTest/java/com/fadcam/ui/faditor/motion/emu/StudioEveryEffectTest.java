package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.fx.FxEffectDef;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxParam;
import com.fadcam.ui.faditor.fx.FxRegistry;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.ChromaKey;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Every effect, blend, mask, transition and key Studio has: the paused preview against the film's own frame.
 *
 * <p>Cases are taken from the app's own lists, so a new effect is looked at without anyone remembering to add it.
 * Each case has one second of a project of {@link #BATCH} cases on the same kind of object; the editor is opened
 * once and paused in each. Two pictures are "apart" on the share of a quarter-size picture that differs by more
 * than 24 levels, and "off" by the mean difference in levels, which also sees a faint tint. A case that changes
 * nothing in the film is logged as NOTHING. Sheets: columns are cases; rows are untouched film, film, preview.</p>
 *
 * <p>A batch takes three to six minutes on the cloud emulator, and one entry of a run there has fifteen: a sweep is dealt
 * to numbered methods of at most three batches (captions1, captions2), each asked for as an entry of its own. A new
 * effect falls to one of them by itself. All of them together are far too long for one entry.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioEveryEffectTest {
    private static final int BATCH = 6, CW = 320, CH = 180;
    private static final long SLOT = 1000, AT = 500;
    private static final double APART = 0.005, OFF = 5;
    /** A video or title drawn small lands on other pixels in the preview than in the film: its edges differ a little. */
    private static final double APART_SMALL = 0.02;

    enum On { CLIP, STILL, PIP, PICTURE, TITLE, LAYER, TURNED, SPRITE, BENT }

    /** What a case does to its object: its effects, its mask or key, its blend. */
    interface Change { void to(FxStack fx, CompositingSpec cs, String[] blend); }

    private static final class Case {
        final String name;
        final Change change;
        Case(String name, Change change) { this.name = name; this.change = change; }
    }

    private final Context app = MotionEmu.ins().getTargetContext();
    private final List<String> wrong = new ArrayList<>();
    private int looked, batch, part = 1, parts = 1;

    /** This method looks at every {@code of}-th batch only, beginning with number {@code which}. */
    private void part(int which, int of) {
        part = which;
        parts = of;
    }

    /** Asked once before each batch. */
    private boolean mine() { return batch++ % parts == part - 1; }

    // ── Alone ───────────────────────────────────────────────────────────────

    @Test public void effectsOnAClip1() throws Exception { part(1, 3); sweep("fx", On.CLIP, effects()); }
    @Test public void effectsOnAClip2() throws Exception { part(2, 3); sweep("fx", On.CLIP, effects()); }
    @Test public void effectsOnAClip3() throws Exception { part(3, 3); sweep("fx", On.CLIP, effects()); }
    @Test public void effectsOnAStill1() throws Exception { part(1, 3); sweep("fx", On.STILL, effects()); }
    @Test public void effectsOnAStill2() throws Exception { part(2, 3); sweep("fx", On.STILL, effects()); }
    @Test public void effectsOnAStill3() throws Exception { part(3, 3); sweep("fx", On.STILL, effects()); }
    @Test public void effectsOnAPip1() throws Exception { part(1, 3); sweep("fx", On.PIP, effects()); }
    @Test public void effectsOnAPip2() throws Exception { part(2, 3); sweep("fx", On.PIP, effects()); }
    @Test public void effectsOnAPip3() throws Exception { part(3, 3); sweep("fx", On.PIP, effects()); }
    @Test public void effectsOnAPicture1() throws Exception { part(1, 3); sweep("fx", On.PICTURE, effects()); }
    @Test public void effectsOnAPicture2() throws Exception { part(2, 3); sweep("fx", On.PICTURE, effects()); }
    @Test public void effectsOnAPicture3() throws Exception { part(3, 3); sweep("fx", On.PICTURE, effects()); }
    @Test public void effectsOnATitle1() throws Exception { part(1, 3); sweep("fx", On.TITLE, effects()); }
    @Test public void effectsOnATitle2() throws Exception { part(2, 3); sweep("fx", On.TITLE, effects()); }
    @Test public void effectsOnATitle3() throws Exception { part(3, 3); sweep("fx", On.TITLE, effects()); }
    @Test public void effectsOnALayer1() throws Exception { part(1, 3); sweep("fx", On.LAYER, effects()); }
    @Test public void effectsOnALayer2() throws Exception { part(2, 3); sweep("fx", On.LAYER, effects()); }
    @Test public void effectsOnALayer3() throws Exception { part(3, 3); sweep("fx", On.LAYER, effects()); }

    /** A turned video, and a sprite and a picture turned, mirrored and corner pinned: their effects lie in the object, not in the frame. */
    private void effectsWhereTheObjectLies() throws Exception {
        List<Case> some = new ArrayList<>();
        for (Case c : effects()) {
            if (java.util.Arrays.asList("tiles", "caustics", "burn_away", "vignette", "brushed_metal", "flash").contains(c.name)) some.add(c);
        }
        run("fx", On.TURNED, some);
        run("fx", On.SPRITE, some);
        run("fx", On.BENT, some);
        verdict();
    }

    @Test public void effectsWhereTheObjectLies1() throws Exception { part(1, 2); effectsWhereTheObjectLies(); }
    @Test public void effectsWhereTheObjectLies2() throws Exception { part(2, 2); effectsWhereTheObjectLies(); }

    /** The one effect that remembers earlier frames, on everything: it is where a paused preview is likeliest to differ. */
    @Test public void echoTrails() throws Exception {
        for (On on : new On[]{On.CLIP, On.STILL, On.PIP, On.PICTURE, On.TITLE, On.LAYER}) {
            run("echo", on, java.util.Collections.singletonList(new Case("echo_trails", (fx, cs, blend) -> card(fx, "echo_trails"))));
        }
        verdict();
    }

    /** Blends of a video, a picture and a title over the film. */
    private void blendsOfObjects() throws Exception {
        for (On on : new On[]{On.PIP, On.PICTURE, On.TITLE}) run("blend", on, blends());
        verdict();
    }

    @Test public void blendsOfObjects1() throws Exception { part(1, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects2() throws Exception { part(2, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects3() throws Exception { part(3, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects4() throws Exception { part(4, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects5() throws Exception { part(5, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects6() throws Exception { part(6, 7); blendsOfObjects(); }
    @Test public void blendsOfObjects7() throws Exception { part(7, 7); blendsOfObjects(); }

    /** Blends of a whole effect layer, and of one card inside it. */
    private void blendsOfLayers() throws Exception {
        run("blend", On.LAYER, blends());
        run("card", On.LAYER, cardBlends());
        verdict();
    }

    @Test public void blendsOfLayers1() throws Exception { part(1, 4); blendsOfLayers(); }
    @Test public void blendsOfLayers2() throws Exception { part(2, 4); blendsOfLayers(); }
    @Test public void blendsOfLayers3() throws Exception { part(3, 4); blendsOfLayers(); }
    @Test public void blendsOfLayers4() throws Exception { part(4, 4); blendsOfLayers(); }

    /** Not on a clip, a still or a title: there a mask or a key does nothing, in the film and the preview alike (12-25). */
    private void masksAndKeys() throws Exception {
        for (On on : new On[]{On.PIP, On.PICTURE, On.LAYER}) {
            List<Case> all = masks();
            all.addAll(keys(on));
            run("cut", on, all);
        }
        verdict();
    }

    @Test public void masksAndKeys1() throws Exception { part(1, 3); masksAndKeys(); }
    @Test public void masksAndKeys2() throws Exception { part(2, 3); masksAndKeys(); }
    @Test public void masksAndKeys3() throws Exception { part(3, 3); masksAndKeys(); }

    @Test public void transitionsFilmToPicture1() throws Exception { part(1, 3); seams("film-picture", true, false); }
    @Test public void transitionsFilmToPicture2() throws Exception { part(2, 3); seams("film-picture", true, false); }
    @Test public void transitionsFilmToPicture3() throws Exception { part(3, 3); seams("film-picture", true, false); }
    @Test public void transitionsPictureToPicture1() throws Exception { part(1, 3); seams("picture-picture", false, false); }
    @Test public void transitionsPictureToPicture2() throws Exception { part(2, 3); seams("picture-picture", false, false); }
    @Test public void transitionsPictureToPicture3() throws Exception { part(3, 3); seams("picture-picture", false, false); }
    @Test public void transitionsFilmToFilm1() throws Exception { part(1, 5); seams("film-film", true, true); }
    @Test public void transitionsFilmToFilm2() throws Exception { part(2, 5); seams("film-film", true, true); }
    @Test public void transitionsFilmToFilm3() throws Exception { part(3, 5); seams("film-film", true, true); }
    @Test public void transitionsFilmToFilm4() throws Exception { part(4, 5); seams("film-film", true, true); }
    @Test public void transitionsFilmToFilm5() throws Exception { part(5, 5); seams("film-film", true, true); }

    /**
     * Blends between clips that carry something of their own: an effect, a turn, a mirror, a place on the canvas, an
     * opacity, a fade, a crop. Through a blend each keeps it, as beside the blend (12-25: the film dropped them all for
     * the length of every transition, and the editor kept some of the outgoing clip's and none of the incoming one's).
     */
    private void blendsOfTreatedClips() throws Exception {
        for (boolean onlyFilm : new boolean[]{true, false}) {
            for (Transition.Type type : new Transition.Type[]{Transition.Type.CROSS_DISSOLVE, Transition.Type.PUSH_LEFT}) {
                List<String> looks = new ArrayList<>(TREATED.keySet());
                for (int from = 0; from < looks.size(); from += 4) {
                    if (!mine()) continue;
                    List<String> some = looks.subList(from, Math.min(from + 4, looks.size()));
                    int n = some.size();
                    List<Transition> ts = new ArrayList<>();
                    List<String> names = new ArrayList<>();
                    long[] times = new long[n];
                    for (int i = 0; i < n; i++) {
                        ts.add(new Transition(type, 600, 0));
                        names.add(some.get(i) + "-" + type.name());
                        times[i] = 2200L * i + 1100;   // half way of the pair's own blend
                    }
                    look("treated-" + (onlyFilm ? "film" : "picture") + "-" + type.ordinal() + "-" + from / 4, names,
                            treated(ts, some, onlyFilm), treated(null, some, onlyFilm), times);
                }
            }
        }
        verdict();
    }

    @Test public void blendsOfTreatedClips1() throws Exception { part(1, 4); blendsOfTreatedClips(); }
    @Test public void blendsOfTreatedClips2() throws Exception { part(2, 4); blendsOfTreatedClips(); }
    @Test public void blendsOfTreatedClips3() throws Exception { part(3, 4); blendsOfTreatedClips(); }
    @Test public void blendsOfTreatedClips4() throws Exception { part(4, 4); blendsOfTreatedClips(); }

    private interface Treat { void to(Clip c); }
    private static final java.util.Map<String, Treat> TREATED = new java.util.LinkedHashMap<>();
    static {
        TREATED.put("duotone", c -> card(c.getOrCreateFx(), "duotone"));
        TREATED.put("tiles", c -> card(c.getOrCreateFx(), "tiles"));
        TREATED.put("turned", c -> { if (!c.isImageClip()) c.setRotationDegrees(90); });
        TREATED.put("mirrored", c -> { if (!c.isImageClip()) c.setFlipHorizontal(true); });
        TREATED.put("placed", c -> {
            c.setSpineCenter(0.35f, 0.4f);
            c.setSpineScale(0.6f);
            c.setSpineRotationDeg(20f);
        });
        TREATED.put("half-seen", c -> c.addOrUpdateOpacityKeyframe(0, 0.5f));
        TREATED.put("faded", c -> { c.setMasterFadeInMs(700); c.setMasterFadeOutMs(700); });
        TREATED.put("cropped", c -> { if (!c.isImageClip()) c.setCropPreset("9:16"); });
    }

    /** For each look two clips of 1400 ms wearing it, with the blend between them; hard cuts between the pairs. */
    private FaditorProject treated(List<Transition> ts, List<String> looks, boolean onlyFilm) throws Exception {
        FaditorProject p = new FaditorProject("TEST treated" + (ts == null ? " cut" : ""));
        for (int i = 0; i < looks.size(); i++) {
            Clip a = film(0, 0, 1400), b = onlyFilm ? film(1, ts == null ? 600 : 0, ts == null ? 800 : 1400)
                    : still(art(1), ts == null ? 800 : 1400);
            if (ts != null) {
                TREATED.get(looks.get(i)).to(a);
                TREATED.get(looks.get(i)).to(b);
            }
            p.getTimeline().addClip(a);
            p.getTimeline().addClip(b);
        }
        if (ts != null) {
            for (int i = 0; i < ts.size(); i++) {
                ts.get(i).clipIndex = 2 * i;
                p.getTimeline().addTransition(ts.get(i));
            }
        }
        p.setTrueLayerOrder(true);
        return p;
    }

    /** Blends standing on each other: a cropped film under one, one picture's blend over another's, a masked one over both. */
    @Test public void stackedBlends() throws Exception {
        look("stack-blends-0", java.util.Arrays.asList("crop+multiply", "multiply+screen", "multiply+masked-difference"),
                stacked(true), stacked(false), new long[]{AT, SLOT + AT, 2 * SLOT + AT});
        verdict();
    }

    private FaditorProject stacked(boolean with) throws Exception {
        FaditorProject p = new FaditorProject("TEST stacked blends" + (with ? "" : " untouched"));
        Timeline tl = p.getTimeline();
        for (int i = 0; i < 3; i++) {
            tl.addClip(film(0, 0, SLOT));
            if (i == 0) tl.getClip(0).setCropPreset("9:16");
            TextOverlayItem under = picture("under", i * SLOT, (i + 1) * SLOT, i == 0 ? 0.5f : 0.4f, 0.6f);
            if (with) under.setOverlayBlendMode(BlendModes.MULTIPLY);
            tl.addTextOverlay(under);
            if (i == 0) continue;
            TextOverlayItem over = picture("it", i * SLOT, (i + 1) * SLOT, 0.6f, 0.6f);
            if (with) over.setOverlayBlendMode(i == 1 ? BlendModes.SCREEN : BlendModes.DIFFERENCE);
            if (with && i == 2) {
                CompositingSpec cs = new CompositingSpec();
                shape(cs, 0.55f, 0.5f, 0.3f, 0.4f, CompositingSpec.MODE_ADD);
                cs.maskFeather = 0.5f;
                over.setCompositing(cs);
            }
            tl.addTextOverlay(over);
        }
        tl.getOrCreateTrackFlags("under").zIndex = 1;
        tl.getOrCreateTrackFlags("it").zIndex = 5;
        p.setTrueLayerOrder(true);
        return p;
    }

    // ── Captions ────────────────────────────────────────────────────────────

    /**
     * Captions as the screen shows them (12-25, REPORT_20260829_CAPTIONS_GL items 1 to 3): alone and under a video on
     * top, where the preview lays them over its picture, and under an effect layer and a screened picture, where the live
     * preview draws them itself. StudioCaptionsTest compares the caption layers alone, never the live preview's own.
     */
    private void captions() throws Exception {
        com.fadcam.ui.faditor.transcript.CaptionStyleStore.ensureInit(app);
        List<String> names = java.util.Arrays.asList("plain", "boxed-left", "next-word", "long-word", "arabic", "three-tracks");
        long[] times = new long[names.size()];
        for (int i = 0; i < times.length; i++) times[i] = i * SLOT + AT;
        for (String over : new String[]{"nothing", "video", "layer", "screen"}) {
            if (!mine()) continue;
            look("caps-" + over + "-0", names, captioned(over, true), captioned(over, false), times);
        }
        verdict();
    }

    @Test public void captions1() throws Exception { part(1, 2); captions(); }
    @Test public void captions2() throws Exception { part(2, 2); captions(); }

    private static Clip.CaptionBinding words(Clip c, String[] words, String style, float y) {
        com.fadcam.ui.faditor.transcript.NamedTranscript nt = c.addTranscript(
                new com.fadcam.ui.faditor.transcript.NamedTranscript("words at " + y, "vosk", StudioCaptionsTest.words(words, 8, 0)));
        Clip.CaptionBinding b = new Clip.CaptionBinding(nt.id, style, true, 0.5f, y, 0.1f, "Captions");
        c.addCaptionBinding(b);
        return b;
    }

    private FaditorProject captioned(String over, boolean with) throws Exception {
        FaditorProject p = new FaditorProject("TEST captions under " + over + (with ? "" : " untouched"));
        Timeline tl = p.getTimeline();
        for (int i = 0; i < 6; i++) {
            Clip c = film(0, i == 2 ? 300 : 0, SLOT);
            tl.addClip(c);
            if (!with) continue;
            if (i == 0) words(c, StudioCaptionsTest.EN, "pop", 0.7f);
            if (i == 1) {
                Clip.CaptionBinding b = words(c, StudioCaptionsTest.EN, "boxed", 0.6f);
                b.justify = 1;
                b.anchor = 1;
                b.boxWidthFraction = 0.6f;
            }
            if (i == 2) words(c, StudioCaptionsTest.EN, "bright", 0.7f);   // further into the words: another one lit
            if (i == 3) words(c, new String[]{"the", "Donaudampfschifffahrtsgesellschaft", "sails", "again", "today"}, "hot", 0.6f)
                    .boxWidthFraction = 0.7f;
            if (i == 4) words(c, StudioCaptionsTest.AR, "meme", 0.7f);
            if (i == 5) {
                words(c, StudioCaptionsTest.EN, "pop", 0.8f);
                words(c, StudioCaptionsTest.AR, "boxed", 0.5f);
                words(c, StudioCaptionsTest.EN, "hot", 0.2f);
            }
        }
        long all = 6 * SLOT;
        if (over.equals("video")) {
            for (int i = 0; i < 6; i++) {
                Clip c = film(1, 0, SLOT);
                c.setLayerId("it");
                c.setOverlayStartMs(i * SLOT);
                KeyframeSet at = new KeyframeSet();
                at.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
                at.getOrCreate(KeyframeSet.Y).put(0, 0.6f, Easing.LINEAR);
                at.getOrCreate(KeyframeSet.SCALE).put(0, 0.6f, Easing.LINEAR);
                c.setOverlayTransform(at);
                tl.addOverlayClip(c);
            }
        } else if (over.equals("layer")) {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setLayerId("it");
            l.setStartMs(0);
            l.setDurationMs(all);
            FxStack fx = new FxStack();
            fx.add("duotone");
            l.setFx(fx);
            tl.addAdjustmentLayer(l);
        } else if (over.equals("screen")) {
            TextOverlayItem t = picture("it", 0, all, 0.5f, 0.7f);
            t.setOverlayBlendMode("SCREEN");
            tl.addTextOverlay(t);
        }
        tl.getOrCreateTrackFlags("it").zIndex = 5;
        p.setTrueLayerOrder(true);
        return p;
    }

    // ── In pairs ────────────────────────────────────────────────────────────

    /** Two effects on one thing, one pair for each way their code can meet (PAIRS). */
    private void effectPairs() throws Exception {
        for (On on : new On[]{On.CLIP, On.PIP, On.PICTURE, On.TITLE, On.LAYER}) run("fx2", on, pairs());
        verdict();
    }

    @Test public void effectPairs1() throws Exception { part(1, 5); effectPairs(); }
    @Test public void effectPairs2() throws Exception { part(2, 5); effectPairs(); }
    @Test public void effectPairs3() throws Exception { part(3, 5); effectPairs(); }
    @Test public void effectPairs4() throws Exception { part(4, 5); effectPairs(); }
    @Test public void effectPairs5() throws Exception { part(5, 5); effectPairs(); }

    /** Effects under a mask, a key and a blend; and those two at a time. */
    private void mixedPairs() throws Exception {
        for (On on : new On[]{On.PIP, On.PICTURE, On.LAYER}) run("mix", on, mixed(on));
        verdict();
    }

    @Test public void mixedPairs1() throws Exception { part(1, 3); mixedPairs(); }
    @Test public void mixedPairs2() throws Exception { part(2, 3); mixedPairs(); }
    @Test public void mixedPairs3() throws Exception { part(3, 3); mixedPairs(); }

    // ── The cases ───────────────────────────────────────────────────────────

    private static List<Case> effects() {
        List<Case> out = new ArrayList<>();
        for (FxEffectDef d : FxRegistry.all()) out.add(new Case(d.id, (fx, cs, blend) -> card(fx, d.id)));
        return out;
    }

    private static final String[][] PAIRS = {
            {"noise", "vignette"}, {"flash", "tiles"}, {"noise", "burn_away"},   // told the time, with told the shape
            {"gaussian_blur", "zoom_blur"}, {"glow", "rgb_shift"},                 // two that read their neighbours
            {"kaleidoscope", "gaussian_blur"}, {"swirl", "vignette"},              // one that bends where the next one reads
            {"shake", "halftone"},                                                 // bent by the time, then a shape
            {"halftone", "glow"},                                                  // a shape, then its neighbours
            {"echo_trails", "duotone"},                                            // earlier frames, then a colour
    };

    private static Case pair(String[] two) {
        return new Case(two[0] + "+" + two[1], (fx, cs, blend) -> { card(fx, two[0]); card(fx, two[1]); });
    }

    private static List<Case> pairs() {
        List<Case> out = new ArrayList<>();
        for (String[] two : PAIRS) out.add(pair(two));
        return out;
    }

    /** The effect with every value that would leave the picture alone moved off its rest. */
    private static void card(FxStack fx, String id) {
        FxInstance c = fx.add(id);
        for (FxParam p : FxRegistry.require(id).params) {
            if (p.kind != FxParam.Kind.FLOAT) continue;
            float d = p.defaultScalar();
            if (d == p.max) c.set(p, d - 0.3f * (p.max - p.min));
            else if (d == 0f || d == 1f || d == p.min) c.set(p, d + 0.4f * (p.max - d));
        }
    }

    private static List<Case> blends() {
        List<Case> out = new ArrayList<>();
        for (String mode : BlendModes.ALL) out.add(new Case(mode, (fx, cs, blend) -> blend[0] = mode));
        return out;
    }

    private static List<Case> cardBlends() {
        List<Case> out = new ArrayList<>();
        for (String mode : BlendModes.ALL) {
            out.add(new Case(mode, (fx, cs, blend) -> {
                FxInstance c = fx.add("gradient_fill");
                c.blendMode = mode;
                c.opacity = 0.8f;
            }));
        }
        return out;
    }

    private static CompositingSpec.MaskShape shape(CompositingSpec cs, float x, float y, float w, float h, int mode) {
        CompositingSpec.MaskShape m = cs.addShape();
        m.cx = x;
        m.cy = y;
        m.w = w;
        m.h = h;
        m.mode = mode;
        return m;
    }

    private static List<Case> masks() {
        List<Case> out = new ArrayList<>();
        out.add(new Case("hole", (fx, cs, b) -> shape(cs, 0.45f, 0.45f, 0.3f, 0.3f, CompositingSpec.MODE_ADD)));
        out.add(new Case("window", (fx, cs, b) -> {
            shape(cs, 0.45f, 0.45f, 0.4f, 0.4f, CompositingSpec.MODE_ADD);
            cs.invertMasks = true;
        }));
        out.add(new Case("notch", (fx, cs, b) -> {
            shape(cs, 0.45f, 0.45f, 0.4f, 0.4f, CompositingSpec.MODE_ADD);
            shape(cs, 0.5f, 0.5f, 0.15f, 0.2f, CompositingSpec.MODE_SUBTRACT);
        }));
        out.add(new Case("both", (fx, cs, b) -> {
            shape(cs, 0.4f, 0.45f, 0.3f, 0.4f, CompositingSpec.MODE_ADD);
            shape(cs, 0.5f, 0.5f, 0.3f, 0.3f, CompositingSpec.MODE_INTERSECT);
        }));
        out.add(new Case("turned-round", (fx, cs, b) -> {
            CompositingSpec.MaskShape m = shape(cs, 0.48f, 0.5f, 0.4f, 0.25f, CompositingSpec.MODE_ADD);
            m.rotationDeg = 30f;
            m.corner = 1f;
        }));
        out.add(new Case("soft", (fx, cs, b) -> {
            shape(cs, 0.45f, 0.45f, 0.35f, 0.4f, CompositingSpec.MODE_ADD);
            cs.maskFeather = 0.5f;
        }));
        out.add(new Case("soft-window", (fx, cs, b) -> {
            shape(cs, 0.45f, 0.45f, 0.4f, 0.4f, CompositingSpec.MODE_ADD);
            cs.maskFeather = 0.5f;
            cs.invertMasks = true;
        }));
        out.add(new Case("one-soft-one-hard", (fx, cs, b) -> {
            shape(cs, 0.35f, 0.45f, 0.2f, 0.4f, CompositingSpec.MODE_ADD).feather = 0.6f;
            shape(cs, 0.6f, 0.5f, 0.2f, 0.3f, CompositingSpec.MODE_ADD).feather = 0f;
        }));
        return out;
    }

    private static List<Case> keys(On on) {
        // The film's block is cream, the art's middle green, the title white: each loses its own colour.
        int colour = on == On.PICTURE || on == On.STILL ? 0x20C040 : on == On.TITLE ? 0xFFFFFF : 0xF2DA91;
        List<Case> out = new ArrayList<>();
        out.add(new Case("key-colour", (fx, cs, b) -> key(cs, ChromaKey.MODE_COLOR, colour, 0.18f, 0.1f, 0f)));
        out.add(new Case("key-colour-wide", (fx, cs, b) -> key(cs, ChromaKey.MODE_COLOR, colour, 0.4f, 0.4f, 0.15f)));
        out.add(new Case("key-dark", (fx, cs, b) -> key(cs, ChromaKey.MODE_LUMA_DARK, colour, 0.3f, 0.2f, 0f)));
        out.add(new Case("key-bright", (fx, cs, b) -> key(cs, ChromaKey.MODE_LUMA_BRIGHT, colour, 0.3f, 0.2f, 0f)));
        return out;
    }

    private static void key(CompositingSpec cs, int mode, int colour, float tolerance, float soft, float offset) {
        cs.keyEnabled = true;
        cs.keyMode = mode;
        cs.keyColor = colour;
        cs.keyTolerance = tolerance;
        cs.keyFuzziness = soft;
        cs.keyOffset = offset;
    }

    private static List<Case> mixed(On on) {
        List<Case> soft = masks(), out = new ArrayList<>();
        Case mask = soft.get(5), window = soft.get(1), k = keys(on).get(0);
        for (String id : new String[]{"halftone", "gaussian_blur"}) {
            out.add(new Case(id + "+mask", (fx, cs, b) -> { card(fx, id); mask.change.to(fx, cs, b); }));
            out.add(new Case(id + "+key", (fx, cs, b) -> { card(fx, id); k.change.to(fx, cs, b); }));
            out.add(new Case(id + "+multiply", (fx, cs, b) -> { card(fx, id); b[0] = BlendModes.MULTIPLY; }));
        }
        for (int i = 1; i <= 3; i++) {
            Case two = pair(PAIRS[i]);
            out.add(new Case(two.name + "+mask", (fx, cs, b) -> { two.change.to(fx, cs, b); mask.change.to(fx, cs, b); }));
        }
        out.add(new Case("window+luminosity", (fx, cs, b) -> { window.change.to(fx, cs, b); b[0] = BlendModes.LUMINOSITY; }));
        out.add(new Case("key+difference", (fx, cs, b) -> { k.change.to(fx, cs, b); b[0] = BlendModes.DIFFERENCE; }));
        out.add(new Case("mask+key", (fx, cs, b) -> { mask.change.to(fx, cs, b); k.change.to(fx, cs, b); }));
        return out;
    }

    // ── Looking ─────────────────────────────────────────────────────────────

    private void sweep(String kind, On on, List<Case> cases) throws Exception {
        run(kind, on, cases);
        verdict();
    }

    /** Not a check: clears the films an earlier run of this class left in the phone's own Joy Creator folder. */
    @Test public void tidyFilmsLeftOnThePhone() throws Exception {
        MotionEmu.log("EVERY films cleared: " + JoyFolderFilms.tidy(app, "TEST every "));
    }

    private void verdict() {
        MotionEmu.log("EVERY looked at " + looked + ", wrong " + wrong.size());
        // One FAIL line each: tools/cloud/known-red.txt excuses single lines, and no other beside them.
        assertTrue(wrong.size() + " of " + looked + " differ between preview and film:\nFAIL  " + String.join("\nFAIL  ", wrong),
                looked > 0 && wrong.isEmpty());
    }

    private void run(String kind, On on, List<Case> cases) throws Exception {
        for (int from = 0; from < cases.size(); from += BATCH) {
            if (!mine()) continue;
            List<Case> some = cases.subList(from, Math.min(cases.size(), from + BATCH));
            List<String> names = new ArrayList<>();
            for (Case c : some) names.add(c.name);
            long[] times = new long[some.size()];
            for (int i = 0; i < times.length; i++) times[i] = i * SLOT + AT;
            look(kind + "-" + on.name().toLowerCase(java.util.Locale.ROOT) + "-" + from / BATCH, names,
                    objects(on, some, true), objects(on, some, false), times);
        }
    }

    private void look(String sheet, List<String> names, FaditorProject p, FaditorProject bare, long[] times) throws Exception {
        int n = times.length;
        Bitmap[] film = filmed(sheet + " " + String.join(" ", names), p, times), plain = untouched(sheet, bare, times), seen = paused(sheet, names, p, times, film);
        Bitmap all = Bitmap.createBitmap(n * CW, 3 * CH, Bitmap.Config.ARGB_8888);
        all.setDensity(Bitmap.DENSITY_NONE);   // or a phone set to another density has its screenshots drawn larger here
        Canvas c = new Canvas(all);
        double most = 0;
        for (int i = 0; i < n; i++) {
            Bitmap[] rows = {plain[i], film[i], seen[i]};
            for (int r = 0; r < 3; r++) if (rows[r] != null) c.drawBitmap(rows[r], i * CW, r * CH, null);
            looked++;
            String name = sheet + " " + names.get(i);
            if (film[i] == null || plain[i] == null) {
                MotionEmu.log("EVERY " + name + ": NOT FILMED");
                wrong.add(name + ": not filmed");
                continue;
            }
            double apart = MotionFootageTransitionTest.differs(quarter(seen[i]), quarter(film[i])), off = off(seen[i], film[i]);
            double does = off(film[i], plain[i]), shows = off(seen[i], plain[i]);
            boolean bad = bad(sheet, seen[i], film[i], names.get(i).equals("HARD_MIX"));
            most = Math.max(most, does);
            // Words cover little of the frame: what differs is held against what they cover, or missing ones would pass.
            if (sheet.startsWith("caps-")) {
                double covers = MotionFootageTransitionTest.differs(quarter(film[i]), quarter(plain[i]));
                bad |= covers < 0.002 || apart > 0.2 * covers;
                MotionEmu.log("EVERY " + name + ": the words cover " + two(covers * 100) + "%");
            }
            String line = name + ": apart " + two(apart * 100) + "%, off " + two(off) + "; film changed by " + two(does)
                    + ", preview by " + two(shows) + (does < 0.5 ? " NOTHING" : "") + (bad ? " WRONG" : "");
            MotionEmu.log("EVERY " + line);
            if (bad) wrong.add(line);
        }
        // The effects of that short list show on a sprite or a bent picture: none showing means the object was not there
        // (12-25). One faint one is no fault (12-29: a flash at its dimmest).
        if (most < 0.5 && (sheet.contains("-sprite") || sheet.contains("-bent"))) {
            MotionEmu.log("EVERY " + sheet + ": NOTHING shows in any case WRONG");
            wrong.add(sheet + ": no effect shows, the object is missing");
        }
        MotionEmu.save(all, new File(MotionEmu.dir("every"), sheet + ".png"));
    }

    private static double two(double v) { return Math.round(v * 100) / 100.0; }

    static Bitmap quarter(Bitmap b) {
        return Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, CW / 2, CH / 2, true), CW / 4, CH / 4, true);
    }

    /** Mean difference of the quarter-size pictures, in levels, over the three colours. */
    static double off(Bitmap a, Bitmap b) {
        Bitmap x = quarter(a), y = quarter(b);
        int w = x.getWidth(), h = x.getHeight(), n = w * h;
        int[] p = new int[n], q = new int[n];
        x.getPixels(p, 0, w, 0, 0, w, h);
        y.getPixels(q, 0, w, 0, 0, w, h);
        long sum = 0;
        for (int i = 0; i < n; i++) {
            for (int s = 0; s < 24; s += 8) sum += Math.abs(((p[i] >> s) & 255) - ((q[i] >> s) & 255));
        }
        return sum / (3.0 * n);
    }

    /** The film's frames at {@code times}. No whole film fails the check; single frames then still show what the look does. */
    private Bitmap[] filmed(String what, FaditorProject p, long[] times) {
        Bitmap[] out = new Bitmap[times.length];
        try {
            File f = KeyframesFilmTest.export(app, p);
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getAbsolutePath());
                for (int i = 0; i < out.length; i++) {
                    Bitmap b = r.getFrameAtTime(times[i] * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (b != null) out[i] = MotionOrderParityTest.halved(b);
                }
            } finally {
                r.release();
            }
            if (!f.delete()) MotionEmu.log("EVERY could not delete " + f.getName());
        } catch (Exception | AssertionError e) {
            MotionEmu.log("EVERY " + what + ": no whole film, " + e);
            wrong.add(what + ": no whole film, " + e);
        }
        for (int i = 0; i < out.length; i++) {
            if (out[i] != null) continue;
            try {
                out[i] = MotionOrderParityTest.halved(MotionFootageTransitionTest.render(app, p, times[i]));
            } catch (Exception | AssertionError e) {
                MotionEmu.log("EVERY " + what + " at " + times[i] + " ms: no frame, " + e);
            }
        }
        return out;
    }

    /** The untouched objects, filmed once for each kind and number of cases: filming is most of a run's time. */
    private static final java.util.Map<String, Bitmap[]> UNTOUCHED = new java.util.HashMap<>();

    private Bitmap[] untouched(String sheet, FaditorProject bare, long[] times) {
        // "fx-clip-3" and "echo-clip-0" are the same clips, "seam-film-film-1" and "-2" the same cuts.
        String key = sheet.substring(sheet.indexOf('-') + 1, sheet.lastIndexOf('-')) + "/" + times.length;
        Bitmap[] had = UNTOUCHED.get(key);
        if (had == null) UNTOUCHED.put(key, had = filmed(sheet + " untouched", bare, times));
        return had;
    }

    /** @param allOrNothing the case turns each colour full on or off, so one level's difference can turn a pixel over */
    private static boolean bad(String sheet, Bitmap seen, Bitmap film, boolean allOrNothing) {
        boolean small = sheet.contains("-pip") || sheet.contains("-title")
                || sheet.contains("-turned") || sheet.contains("-sprite") || sheet.contains("-bent");
        return MotionFootageTransitionTest.differs(quarter(seen), quarter(film)) > (small || allOrNothing ? APART_SMALL : APART) || off(seen, film) > OFF;
    }

    /**
     * What the paused preview comes to rest on at each moment. Two equal looks may both be old ones while a slow emulator
     * still draws, so a picture that is not the film's is watched for up to 20 s more; one that comes right is logged as late.
     */
    private Bitmap[] paused(String sheet, List<String> names, FaditorProject p, long[] times, Bitmap[] film) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        Bitmap[] out = new Bitmap[times.length];
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(
                new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()))) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            for (int i = 0; i < times.length; i++) {
                final long ms = times[i];
                MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), ms));
                Thread.sleep(1000);
                Bitmap last = null;
                for (int k = 0; k < 10 && out[i] == null; k++) {
                    Thread.sleep(700);
                    Bitmap now = MotionOrderParityTest.halved(onScreen(ed.get()));
                    if (last != null && k > 1 && MotionFootageTransitionTest.differs(now, last) < 0.002) out[i] = now;
                    last = now;
                }
                if (out[i] == null) out[i] = last;
                for (int k = 1; k <= 20 && film[i] != null && bad(sheet, out[i], film[i], names.get(i).equals("HARD_MIX")); k++) {
                    Thread.sleep(1000);
                    out[i] = MotionOrderParityTest.halved(onScreen(ed.get()));
                    if (!bad(sheet, out[i], film[i], names.get(i).equals("HARD_MIX"))) MotionEmu.log("EVERY " + sheet + " " + names.get(i) + ": LATE, right after " + k + " more looks");
                }
            }
        }
        return out;
    }

    /** The editor marks the caption in hand with handles and dims the others; neither belongs to the picture. */
    private static void plainCaptions(View v) {
        if (v instanceof com.fadcam.ui.faditor.transcript.CaptionOverlayView) {
            ((com.fadcam.ui.faditor.transcript.CaptionOverlayView) v).setBoxChromeActive(false);
            if (v.getAlpha() == 0.85f) v.setAlpha(1f);
        }
        if (!(v instanceof android.view.ViewGroup)) return;
        for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) plainCaptions(((android.view.ViewGroup) v).getChildAt(i));
    }

    /** The picture on the screen, whichever view draws it: the live preview's box, or the still picture's. */
    static Bitmap onScreen(FaditorEditorActivity a) {
        int[] at = new int[2], size = new int[2];
        MotionEmu.ins().runOnMainSync(() -> {
            View v = a.findViewById(R.id.fx_preview_view);
            if (v.getWidth() <= 16 || !v.isShown()) {
                View still = a.findViewById(R.id.image_preview);
                v = still.getWidth() > 16 && still.isShown() ? still : (View) still.getParent();
            }
            v.getLocationOnScreen(at);
            size[0] = v.getWidth();
            size[1] = v.getHeight();
            plainCaptions(a.getWindow().getDecorView());
        });
        android.os.SystemClock.sleep(150);
        int w = size[0], h = size[1];
        assertTrue("the preview is on screen (" + w + "x" + h + ")", w > 16 && h > 16);
        if (w * CH > h * CW) w = Math.round(h * CW / (float) CH);
        else h = Math.round(w * CH / (float) CW);
        Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
        return Bitmap.createBitmap(screen, at[0] + (size[0] - w) / 2, at[1] + (size[1] - h) / 2, w, h);
    }

    // ── The projects ────────────────────────────────────────────────────────

    /** One second per case, each on its own object; {@code with} false leaves the same objects untouched. */
    private FaditorProject objects(On on, List<Case> cases, boolean with) throws Exception {
        FaditorProject p = new FaditorProject("TEST every " + on + (with ? "" : " untouched"));
        Timeline tl = p.getTimeline();
        long all = cases.size() * SLOT;
        for (int i = 0; i < cases.size(); i++) tl.addClip(on == On.STILL ? still(art(0), SLOT) : film(0, 0, SLOT));
        if (on == On.LAYER) {   // a layer changes what is under it: the film, a picture and a title
            tl.addTextOverlay(picture("under", 0, all, 0.45f, 0.3f));
            tl.addTextOverlay(title("under-words", 0, all, 0.8f));
            tl.getOrCreateTrackFlags("under").zIndex = 1;
            tl.getOrCreateTrackFlags("under-words").zIndex = 2;
        }
        for (int i = 0; i < cases.size(); i++) {
            long from = i * SLOT;
            FxStack fx = new FxStack();
            CompositingSpec cs = new CompositingSpec();
            String[] blend = {BlendModes.NORMAL};
            if (with) cases.get(i).change.to(fx, cs, blend);
            boolean cut = !cs.isEmpty();
            switch (on) {
                case CLIP:
                case STILL: {
                    Clip c = tl.getClip(i);
                    c.setFx(fx);
                    if (cut) c.setCompositing(cs);
                    break;
                }
                case PIP:
                case TURNED: {
                    Clip c = film(0, 0, SLOT);
                    c.setLayerId("it");
                    c.setOverlayStartMs(from);
                    KeyframeSet at = new KeyframeSet();
                    at.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
                    at.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
                    at.getOrCreate(KeyframeSet.SCALE).put(0, 0.7f, Easing.LINEAR);
                    if (on == On.TURNED) {
                        at.getOrCreate(KeyframeSet.ROTATION).put(0, 25f, Easing.LINEAR);
                        at.getOrCreate(KeyframeSet.X).put(0, 0.45f, Easing.LINEAR);
                        at.getOrCreate(KeyframeSet.Y).put(0, 0.6f, Easing.LINEAR);
                    }
                    c.setOverlayTransform(at);
                    c.setFx(fx);
                    if (cut) c.setCompositing(cs);
                    c.setOverlayBlendMode(blend[0]);
                    tl.addOverlayClip(c);
                    break;
                }
                case PICTURE:
                case BENT:
                case TITLE: {
                    TextOverlayItem t = on != On.TITLE ? picture("it", from, from + SLOT, 0.5f, 0.7f)
                            : title("it", from, from + SLOT, 0.5f);
                    t.setFx(fx);
                    if (cut) t.setCompositing(cs);
                    if (on == On.BENT) {
                        t.setRotationDeg(20f);
                        t.setFlipH(true);
                        t.setCornerPin(0, 0, 0.15f);
                        t.setCornerPin(0, 1, 0.1f);
                    }
                    t.setOverlayBlendMode(blend[0]);
                    tl.addTextOverlay(t);
                    break;
                }
                case SPRITE: {
                    if (i == 0) {
                        p.getSpriteSheets().add(new com.fadcam.ui.faditor.sprite.SpriteSheet("every-sheet", "every-sheet",
                                Uri.fromFile(art(1)).toString()));
                        p.getSpriteSheets().get(0).setGrid(1, 1);
                    }
                    com.fadcam.ui.faditor.sprite.SpriteOverlayItem s =
                            com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create("every-sheet");
                    s.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofCell(0, 0));   // or it shows nothing
                    s.setTimeRange(from, from + SLOT);
                    s.setSizeFraction(0.6f);
                    s.setCenter(0.5f, 0.45f);
                    s.setRotationDeg(20f);
                    s.setFlipH(true);
                    s.setCornerPin(0, 0, 0.15f);
                    s.setCornerPin(0, 1, 0.1f);
                    s.setLayerId("it");
                    s.setFx(fx);
                    tl.addSpriteOverlay(s);
                    break;
                }
                default: {
                    AdjustmentLayer l = new AdjustmentLayer();
                    l.setLayerId("it");
                    l.setStartMs(from);
                    l.setDurationMs(SLOT);
                    // A mask or a blend of a layer shows only through what the layer does.
                    if (with && fx.isEmpty()) fx.add("duotone");
                    l.setFx(fx);
                    l.setCompositing(cs);
                    l.setBlendMode(blend[0]);
                    tl.addAdjustmentLayer(l);
                }
            }
        }
        tl.getOrCreateTrackFlags("it").zIndex = 5;
        p.setTrueLayerOrder(true);
        return p;
    }

    /** Every transition once, at a third of its way, on seams of clips of 1400 ms that share 600 ms with the next. */
    private void seams(String kind, boolean film, boolean onlyFilm) throws Exception {
        List<Transition> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Transition.Type t : Transition.Type.values()) {
            if (t == Transition.Type.GL_SHADER) continue;
            Transition one = new Transition(t, 600, 0);
            all.add(one);
            names.add(t.name());
            if (!one.hasSqueezeChoice()) continue;
            Transition squeezed = one.copy();
            squeezed.squeeze = true;
            all.add(squeezed);
            names.add(t.name() + "-squeeze");
        }
        for (String f : app.getAssets().list("gl_transitions")) {
            if (!f.endsWith(".glsl")) continue;
            Transition t = new Transition(Transition.Type.GL_SHADER, 600, 0);
            t.glTransitionId = f.substring(0, f.length() - 5);
            boolean drawn = false;   // a built-in type above already draws this one
            for (Transition o : all) drawn |= t.resolveGlTransitionId().equals(o.resolveGlTransitionId());
            if (drawn) continue;
            all.add(t);
            names.add(t.glTransitionId);
        }
        for (int from = 0; from < all.size(); from += BATCH) {
            if (!mine()) continue;
            int n = Math.min(all.size() - from, BATCH);
            long[] times = new long[n];
            for (int i = 0; i < n; i++) times[i] = 800L * (i + 1) + 200;
            look("seam-" + kind + "-" + from / BATCH, names.subList(from, from + n),
                    seam(all.subList(from, from + n), film, onlyFilm, n), seam(null, film, onlyFilm, n), times);
        }
        verdict();
    }

    /** {@code n} seams; without {@code ts} the same clips cut hard where each blend would have ended. */
    private FaditorProject seam(List<Transition> ts, boolean film, boolean onlyFilm, int n) throws Exception {
        FaditorProject p = new FaditorProject("TEST seams" + (ts == null ? " cut" : ""));
        for (int i = 0; i <= n; i++) {
            long from = ts == null && i > 0 ? 600 : 0, len = 1400 - from;
            boolean isFilm = film && (onlyFilm || i % 2 == 0);
            p.getTimeline().addClip(isFilm ? film(i % 2, from, len) : still(art(i % 2), len));
        }
        if (ts != null) {
            for (int i = 0; i < n; i++) {
                Transition t = ts.get(i).copy();
                t.clipIndex = i;
                p.getTimeline().addTransition(t);
            }
        }
        p.setTrueLayerOrder(true);
        return p;
    }

    private Clip film(int which, long in, long ms) throws Exception {
        File f = new File(app.getCacheDir(), "every-film-" + which + ".mp4");
        if (!f.exists()) MotionFootageTransitionTest.film(f, 640, 360, 60, which == 0);
        Clip c = new Clip(Uri.fromFile(f), 2000);
        c.setInPointMs(in);
        c.setOutPointMs(in + ms);
        c.setAudioMuted(true);
        return c;
    }

    private static Clip still(File art, long ms) {
        Clip c = new Clip(Uri.fromFile(art), ms);
        c.setSourceDurationMs(60_000L);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setOutPointMs(ms);
        return c;
    }

    private TextOverlayItem picture(String lane, long from, long to, float x, float size) throws Exception {
        TextOverlayItem t = TextOverlayItem.createImage(Uri.fromFile(art(1)).toString(), x, 0.5f, size);
        t.setLayerId(lane);
        t.setTimeRange(from, to);
        t.setCenter(x, 0.5f);
        return t;
    }

    private static TextOverlayItem title(String lane, long from, long to, float y) {
        TextOverlayItem t = new TextOverlayItem("STUDIO", Color.WHITE, 0.5f, y, y == 0.5f ? 0.3f : 0.15f, 0f);
        t.setLayerId(lane);
        t.setTimeRange(from, to);
        return t;
    }

    /** Drawn art with every kind of thing an effect works on: a ramp, hard edges, strong colours, black and white. */
    private File art(int which) throws Exception {
        File f = new File(app.getCacheDir(), "every-art-" + which + ".png");
        if (f.exists()) return f;
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new LinearGradient(0, 0, 640, 360, which == 0 ? Color.rgb(20, 30, 90) : Color.rgb(120, 20, 60),
                which == 0 ? Color.rgb(250, 190, 120) : Color.rgb(120, 220, 250), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 640, 360, q);
        q.setShader(null);
        q.setColor(Color.rgb(32, 192, 64));
        c.drawCircle(320, 180, 90, q);
        q.setColor(Color.rgb(230, 40, 40));
        c.drawRect(60, 60, 200, 150, q);
        q.setColor(Color.WHITE);
        c.drawRect(440, 210, 590, 320, q);
        q.setColor(Color.BLACK);
        c.drawRect(480, 240, 550, 290, q);
        try (FileOutputStream s = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        }
        return f;
    }
}
