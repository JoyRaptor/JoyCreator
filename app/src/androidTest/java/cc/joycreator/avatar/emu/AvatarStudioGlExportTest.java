package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.util.Log;

import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.CharacterPoser;
import cc.joycreator.avatar.studio.CharacterPosers;
import cc.joycreator.avatar.studio.SolverPoser;
import cc.joycreator.avatar.studio.StudioCharacter;

/**
 * Codex X6 slice 2 audit, C11 (tasks/audits/codex/Avatar_Studio_X6_Slice2_20261129.md): a character in Studio's GL export.
 * Topps, placed as Studio places him and playing a take that turns his head and opens his mouth, is drawn by the export's own
 * GL effect ({@code SpriteBlendGlEffect}, the object ExportManager puts in the Media3 chain, with the same arguments) on a GL
 * thread whose context belongs to the caller, as Media3's is. Its sprite picture is drawn by the character's puppet, whose
 * GPU drawing ({@code OffscreenCharacterGl}) borrows the thread and must give it back. Eight frames in time order, as an
 * export runs them.
 *
 * <p>Checks, each logged as a PASS or FAIL line:</p>
 * <ul>
 *   <li>the character's pixels appear in the GL export (not a blank frame);</li>
 *   <li>they match Studio's Canvas export ({@code CompositeExportOverlay}) of the same item at the same frame, composited over the
 *   same background, within a tolerance;</li>
 *   <li>after every frame, and after the effect is released, the caller's EGL context and surfaces are the current ones again;</li>
 *   <li>no GL error is left behind and no frame throws;</li>
 *   <li>the real routing: a plain character goes to the Canvas pass, a corner-pinned one to this GL effect, and the pinned one is
 *   drawn once, by GL (the Canvas pass leaves it out, the GL effect draws it).</li>
 * </ul>
 *
 * <p>Planted faults: {@code -e fault glskip} installs a poser that draws nothing for the GL export only (the character's draw
 * skipped), and the pixel checks must fail; {@code -e fault eglleak} installs the real poser but drops the caller's GL context
 * after every character draw (the restore forgotten), and the restore check must fail.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarStudioGlExportTest {
    private static final int W = 720, H = 720, FRAMES = 8;
    /** The video frame under the sprite: an opaque colour the character does not use, so "drawn" is anything else. */
    private static final int BG = 0xFF20A040;
    private static final String EFFECT = "com.fadcam.ui.faditor.export.SpriteBlendGlEffect";

    @After
    public void putBack() {
        CharacterPosers.install(SolverPoser::new);
    }

    @Test
    public void aCharacterExportsThroughGlAsItDoesOnTheCanvas() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("glexport");
        File assets = new File(app.getCacheDir(), "avatar-emu-glexport");
        assets.mkdirs();
        StringBuilder log = new StringBuilder("studio GL export (C11), fault=" + Emu.fault() + "\n");
        List<String> failed = new ArrayList<>();

        StudioCharacter.Prepared p = StudioCharacter.prepareNow(app, CharacterLoader.assetRef(CharacterAssets.TOPPS), assets);
        SpriteSheet sheet = new SpriteSheet(p.sheetId(), p.name, Uri.fromFile(p.picture).toString());
        sheet.setGrid(1, 1);

        // the Canvas export of the item (always with the real poser): the reference
        Bitmap canvasPic = AvatarStudioDrawTest.export(app, AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true)), sheet);
        Bitmap ref = over(canvasPic);

        // the real routing (ExportManager and CompositeExportOverlay ask the same question)
        SpriteOverlayItem plain = AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true));
        SpriteOverlayItem pinned = AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true));
        pinned.setCornerPin(new float[] {0.05f, 0.05f, 0f, 0f, 0f, 0f, 0f, 0f});
        boolean plainGl = routesToGl(plain), pinnedGl = routesToGl(pinned);
        check(failed, log, "routing", !plainGl && pinnedGl,
            "a plain character goes to the Canvas pass (GL " + plainGl + "), a corner-pinned one to the GL effect (GL " + pinnedGl + ")");
        SpriteOverlayItem pinnedForCanvas = AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true));
        pinnedForCanvas.setCornerPin(new float[] {0.05f, 0.05f, 0f, 0f, 0f, 0f, 0f, 0f});
        Bitmap canvasPinned = over(AvatarStudioDrawTest.export(app, pinnedForCanvas, sheet));
        double canvasPinnedDrawn = drawn(canvasPinned);
        check(failed, log, "pinned not on the Canvas", canvasPinnedDrawn < 0.001,
            String.format(Locale.ROOT, "the Canvas pass leaves the pinned character to GL (%.2f%% of the frame drawn there)", canvasPinnedDrawn * 100));

        // the planted faults, for the GL export only
        if ("glskip".equals(Emu.fault())) CharacterPosers.install((doc, pictures) -> new NoDraw());
        if ("eglleak".equals(Emu.fault())) CharacterPosers.install((doc, pictures) -> new LeaksContext(new SolverPoser(doc, pictures)));

        Gl gl = new Gl();
        try {
            Bitmap glPic = gl.export(plain, sheet, "plain", failed, log);
            Bitmap glPinned = gl.export(pinned, sheet, "pinned", failed, log);
            Emu.save(ref, new File(out, "canvas-export.png"));
            Emu.save(glPic, new File(out, "gl-export.png"));
            Emu.save(glPinned, new File(out, "gl-export-pinned.png"));

            double d = drawn(glPic), apart = apart(glPic, ref), dPinned = drawn(glPinned), dRef = drawn(ref);
            check(failed, log, "drawn", d > 0.05,
                String.format(Locale.ROOT, "Topps is drawn in the GL export: %.1f%% of the frame (Canvas export %.1f%%)", d * 100, dRef * 100));
            check(failed, log, "matches Canvas", apart < 0.01,
                String.format(Locale.ROOT, "the GL export matches the Canvas export at frame %d: %.3f%% of the drawn pixels differ by more than 32 levels",
                    FRAMES - 1, apart * 100));
            check(failed, log, "pinned drawn", dPinned > 0.05,
                String.format(Locale.ROOT, "the corner-pinned Topps is drawn by the GL effect: %.1f%% of the frame", dPinned * 100));
        } finally {
            gl.release();
            Log.i(Emu.TAG, log.toString());
            try (FileOutputStream f = new FileOutputStream(new File(out, "glexport.txt"))) { f.write(log.toString().getBytes("UTF-8")); }
        }
        assertTrue("a character exports through GL as it does on the Canvas: " + failed + "\n" + log, failed.isEmpty());
    }

    /** The caller's GL thread: its own context, surface, a video frame (the background) and a target, as Media3 binds them. */
    private static final class Gl {
        final EGLDisplay dpy;
        final EGLContext ctx;
        final EGLSurface surf;
        final int input, target, fbo;

        Gl() {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] ver = new int[2];
            if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) throw new AssertionError("no EGL display");
            EGLConfig[] cfg = new EGLConfig[1];
            int[] n = new int[1];
            // Media3 asks for GLES 3 where it can, 2 otherwise: the same here
            int[] es3 = {EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
            int[] es2 = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
            int version = 3;
            if (!(EGL14.eglChooseConfig(dpy, es3, 0, cfg, 0, 1, n, 0) && n[0] > 0)) {
                version = 2;
                if (!(EGL14.eglChooseConfig(dpy, es2, 0, cfg, 0, 1, n, 0) && n[0] > 0)) throw new AssertionError("no EGL config");
            }
            ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, version, EGL14.EGL_NONE}, 0);
            if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) throw new AssertionError("no EGL context");
            surf = EGL14.eglCreatePbufferSurface(dpy, cfg[0], new int[] {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) throw new AssertionError("EGL make current " + EGL14.eglGetError());
            Bitmap bg = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            bg.eraseColor(BG);
            input = texture(bg);
            target = texture(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
            int[] f = new int[1];
            GLES20.glGenFramebuffers(1, f, 0);
            fbo = f[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, target, 0);
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) throw new AssertionError("framebuffer");
        }

        /** True when the caller's context and surfaces are current on this thread. */
        boolean ours() {
            return ctx.equals(EGL14.eglGetCurrentContext()) && surf.equals(EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW))
                && surf.equals(EGL14.eglGetCurrentSurface(EGL14.EGL_READ));
        }

        /** The export's GL effect over {@code item}, frame by frame in time order; the last frame read back. */
        Bitmap export(SpriteOverlayItem item, SpriteSheet sheet, String name, List<String> failed, StringBuilder log) throws Exception {
            Context app = Emu.ins().getTargetContext();
            GlEffect effect = effect(app, item, sheet);
            int restoredFrames = 0, glError = GLES20.GL_NO_ERROR;
            String threw = null;
            // (GlEffect hands back a GlShaderProgram; this effect's is a BaseGlShaderProgram, as Media3 drives it)
            BaseGlShaderProgram program = (BaseGlShaderProgram) effect.toGlShaderProgram(app, false);
            boolean restoredAfterRelease;
            try {
                program.configure(W, H);
                for (int i = 0; i < FRAMES; i++) {
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
                    GLES20.glViewport(0, 0, W, H);
                    GLES20.glClearColor(0f, 0f, 0f, 0f);
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                    try {
                        program.drawFrame(input, i * 1000_000L / 30);
                    } catch (Exception e) {
                        if (threw == null) threw = "frame " + i + ": " + e;
                        Log.w(Emu.TAG, "GL export frame " + i + " threw", e);
                    }
                    if (ours()) restoredFrames++;
                    else EGL14.eglMakeCurrent(dpy, surf, surf, ctx);      // put it back ourselves, so the rest still runs
                    int e = GLES20.glGetError();
                    if (glError == GLES20.GL_NO_ERROR) glError = e;
                }
                check(failed, log, name + ": context restored", restoredFrames == FRAMES,
                    "the caller's EGL context and surfaces are current after each frame's character draw (" + restoredFrames + " of " + FRAMES + " frames)");
                check(failed, log, name + ": no GL error", glError == GLES20.GL_NO_ERROR && threw == null,
                    "no GL error left behind (0x" + Integer.toHexString(glError) + ") and no frame threw (" + threw + ")");
                return read();
            } finally {
                try {
                    program.release();
                } catch (Exception e) {
                    Log.w(Emu.TAG, "releasing the GL effect", e);
                }
                restoredAfterRelease = ours();
                if (!restoredAfterRelease) EGL14.eglMakeCurrent(dpy, surf, surf, ctx);
                check(failed, log, name + ": context restored after release", restoredAfterRelease,
                    "the caller's EGL context is current after the effect (and the character's GPU drawing) is released");
            }
        }

        /** The target, top row first, as an opaque Bitmap. */
        Bitmap read() {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            ByteBuffer px = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder());
            GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
            int[] argb = new int[W * H];
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int i = (y * W + x) * 4;
                    argb[(H - 1 - y) * W + x] = 0xFF000000 | ((px.get(i) & 0xFF) << 16) | ((px.get(i + 1) & 0xFF) << 8) | (px.get(i + 2) & 0xFF);
                }
            }
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            b.setPixels(argb, 0, W, 0, 0, W, H);
            return b;
        }

        void release() {
            try {
                EGL14.eglMakeCurrent(dpy, surf, surf, ctx);
                GLES20.glDeleteFramebuffers(1, new int[] {fbo}, 0);
                GLES20.glDeleteTextures(2, new int[] {input, target}, 0);
            } finally {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroySurface(dpy, surf);
                EGL14.eglDestroyContext(dpy, ctx);
            }
        }
    }

    /**
     * The export's GL effect for one sprite, built as ExportManager builds it (the whole-project pass: the project's sheets, no
     * old-format rigs, the project's length, no time offset, no motion-blur piece). The class is package-private to the export.
     */
    private static GlEffect effect(Context app, SpriteOverlayItem item, SpriteSheet sheet) {
        try {
            Class<?> k = Class.forName(EFFECT);
            Constructor<?> c = k.getDeclaredConstructor(Context.class, SpriteOverlayItem.class, List.class, List.class,
                long.class, long.class, long.class, long.class);
            c.setAccessible(true);
            return (GlEffect) c.newInstance(app, item, Collections.singletonList(sheet), new ArrayList<>(), 2000L, 0L, 0L, 0L);
        } catch (Exception e) {
            throw new AssertionError("SpriteBlendGlEffect's constructor is gone; update this test", e);
        }
    }

    /** {@code SpriteBlendGlEffect.routesToGl(item, motionBlurEnabled=false)}: the predicate both export passes consult. */
    private static boolean routesToGl(SpriteOverlayItem item) {
        try {
            Method m = Class.forName(EFFECT).getDeclaredMethod("routesToGl", SpriteOverlayItem.class, boolean.class);
            m.setAccessible(true);
            return (Boolean) m.invoke(null, item, false);
        } catch (Exception e) {
            throw new AssertionError("SpriteBlendGlEffect.routesToGl is gone; update this test", e);
        }
    }

    /** The sprite picture (premultiplied, see-through around the character) over the background, as the GL composite does it. */
    private static Bitmap over(Bitmap sprite) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b.eraseColor(BG);
        if (sprite != null) new Canvas(b).drawBitmap(sprite, 0, 0, null);
        return b;
    }

    /** The share of the frame that is not the background (by more than 8 levels in any channel). */
    private static double drawn(Bitmap a) {
        int n = a.getWidth() * a.getHeight(), hit = 0;
        int[] pa = new int[n];
        a.getPixels(pa, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        for (int x : pa) if (diff(x, BG) > 8) hit++;
        return hit / (double) n;
    }

    /** Of the pixels either picture draws, the share where the two differ by more than 32 levels in any channel. */
    private static double apart(Bitmap a, Bitmap b) {
        int n = a.getWidth() * a.getHeight(), drawn = 0, hit = 0;
        int[] pa = new int[n], pb = new int[n];
        a.getPixels(pa, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        b.getPixels(pb, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        for (int i = 0; i < n; i++) {
            if (diff(pa[i], BG) <= 8 && diff(pb[i], BG) <= 8) continue;
            drawn++;
            if (diff(pa[i], pb[i]) > 32) hit++;
        }
        return hit / (double) Math.max(1, drawn);
    }

    private static int diff(int x, int y) {
        int d = 0;
        for (int s = 0; s < 24; s += 8) d = Math.max(d, Math.abs(((x >>> s) & 255) - ((y >>> s) & 255)));
        return d;
    }

    private static int texture(Bitmap b) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        return t[0];
    }

    /** One plain-words line per check: PASS or FAIL, what was checked and what was seen. */
    static void check(List<String> failed, StringBuilder log, String name, boolean ok, String said) {
        log.append(ok ? "PASS " : "FAIL ").append(name).append(": ").append(said).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS " : "FAIL ") + name + ": " + said);
        if (!ok) failed.add(name);
    }

    /** Planted fault glskip: the character's draw is skipped (nothing painted). */
    private static final class NoDraw implements CharacterPoser {
        @Override public void draw(Canvas c, Map<String, Object> signals, double seconds) { }
        @Override public void rewind() { }
        @Override public void release() { }
    }

    /** Planted fault eglleak: the real drawing, then the calling thread is left with no GL context (the restore forgotten). */
    private static final class LeaksContext implements CharacterPoser {
        private final SolverPoser real;

        LeaksContext(SolverPoser real) {
            this.real = real;
        }

        @Override
        public void draw(Canvas c, Map<String, Object> signals, double seconds) {
            real.draw(c, signals, seconds);
            EGLDisplay d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        }

        @Override public void rewind() { real.rewind(); }
        @Override public void release() { real.release(); }
    }
}
