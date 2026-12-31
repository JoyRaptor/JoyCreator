package com.fadcam.ui.faditor.effects;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;

import com.fadcam.FLog;

import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * STU-lookprev: a look's colour table (Warm, Cool, a grade from a pack) in the editor's preview, drawn as the film draws it.
 *
 * <p>The film hands the table to media3's {@code SingleColorLut} ({@link EffectStack#toEffects}). This runs the SAME shader file out
 * of media3's own assets, over the same table: {@link LutManager#loadBitmap}, mixed to the look's strength by
 * {@link LutManager#applyIntensity} and uploaded by the call {@code SingleColorLut} makes. media3's own class is not used because it
 * builds a program for every table, and a pull on the Strength slider is a new table at every step.</p>
 *
 * <p><b>What it costs.</b> One pass over the picture with two reads of the table, only while a look is on. A table is read from its
 * file once and uploaded once for each strength; the last {@link #KEPT} stay, so playing over cuts between looks loads nothing
 * again.</p>
 *
 * <p>Every method on the GL thread of one context, {@link #release} too.</p>
 */
public final class LookTablePass {

    private static final String TAG = "LookTablePass";
    /** Uploaded tables, and tables as read from their files, that are kept. */
    private static final int KEPT = 8, KEPT_FILES = 4;

    /** Which table, and how strongly it is mixed in. */
    public record Look(@NonNull String id, float strength) {
        /** The table the film would put on a clip with this stack, or null for none. */
        @Nullable public static Look of(@NonNull EffectStack s) {
            return s.hasLut() ? new Look(s.getLutId(), s.getLutIntensity()) : null;
        }
    }

    @NonNull private final Context context;
    @Nullable private GlProgram program;
    private boolean unavailable;
    /** The look whose table could not be read: the film leaves it out too. Not asked for again until another look came between. */
    @Nullable private Look missing;
    /** {texture, side}, the longest unused first. */
    private final LinkedHashMap<Look, int[]> tables = new LinkedHashMap<>(16, 0.75f, true);
    private final LinkedHashMap<String, Bitmap> files = new LinkedHashMap<>(8, 0.75f, true);

    public LookTablePass(@NonNull Context context) { this.context = context.getApplicationContext(); }

    /** Whether {@link #draw} would draw this look: its table is there, loaded now if it was not. */
    public boolean ready(@NonNull Look look) {
        if (unavailable || look.equals(missing)) return false;
        if (tables.get(look) != null) return true;
        try {
            clearErrors();
            if (program == null) program = program();
            int[] t = upload(look);
            missing = t == null ? look : null;
            if (t == null) return false;
            tables.put(look, t);
            if (tables.size() > KEPT) {
                Iterator<int[]> oldest = tables.values().iterator();
                GlUtil.deleteTexture(oldest.next()[0]);
                oldest.remove();
            }
            return true;
        } catch (IOException | GlUtil.GlException | RuntimeException e) {
            unavailable = true;
            FLog.w(TAG, "the look's colour table is not drawn on this device", e);
            return false;
        }
    }

    /** {@code texture} through the look's table into the frame buffer and viewport bound now. Only after {@link #ready} said yes. */
    public void draw(@NonNull Look look, int texture) {
        int[] t = tables.get(look);
        if (t == null || program == null) return;
        try {
            clearErrors();
            program.use();
            program.setSamplerTexIdUniform("uTexSampler", texture, 0);
            program.setSamplerTexIdUniform("uColorLut", t[0], 1);
            program.setFloatUniform("uColorLutLength", t[1]);
            program.bindAttributesAndUniforms();
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        } catch (GlUtil.GlException | RuntimeException e) {
            unavailable = true;   // the next frame is drawn without it
            FLog.w(TAG, "the look's colour table did not draw", e);
        }
    }

    /** media3's calls take any error left over from earlier drawing for their own. */
    private static void clearErrors() {
        for (int i = 0; i < 8 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
    }

    @NonNull
    private GlProgram program() throws IOException, GlUtil.GlException {
        GlProgram p = new GlProgram(context, "shaders/vertex_shader_transformation_es2.glsl", "shaders/fragment_shader_lut_es2.glsl");
        p.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
        float[] identity = GlUtil.create4x4IdentityMatrix();
        p.setFloatsUniform("uTransformationMatrix", identity);
        p.setFloatsUniform("uTexTransformationMatrix", identity);
        return p;
    }

    /** Null for a table the film would leave out: no such file, or not one of N by N*N. */
    @Nullable
    private int[] upload(@NonNull Look look) throws GlUtil.GlException {
        Bitmap file = files.get(look.id());
        if (file == null) {
            long from = System.nanoTime();
            file = LutManager.loadBitmap(context, look.id());
            if (file == null) return null;
            FLog.i(TAG, "colour table read in " + (System.nanoTime() - from) / 1_000_000 + " ms");
            files.put(look.id(), file);
            if (files.size() > KEPT_FILES) {
                Iterator<Map.Entry<String, Bitmap>> oldest = files.entrySet().iterator();
                oldest.next();
                oldest.remove();
            }
        }
        int side = file.getWidth();
        if (file.getHeight() != side * side || file.getConfig() != Bitmap.Config.ARGB_8888) return null;
        return new int[]{GlUtil.createTexture(LutManager.applyIntensity(file, look.strength())), side};
    }

    public void release() {
        try {
            for (int[] t : tables.values()) GlUtil.deleteTexture(t[0]);
            if (program != null) program.delete();
        } catch (GlUtil.GlException e) {
            FLog.w(TAG, "release: " + e);
        }
        tables.clear();
        files.clear();
        program = null;
    }
}
