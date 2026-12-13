package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * One channel's level, drawn as a thin horizontal bar in the sound drawer (owner's notes,
 * 2026-12-13: "reactive equipment measures"). The bar is read in dBFS of the level it is given,
 * from {@link LevelZones#FLOOR_DB} at the left to 0 dBFS at the right, and coloured by
 * {@link LevelZones}: cool blue (nearly inaudible), mint blue (quiet), studio green (normal
 * speaking voice), yellow (shout), pink (loud). Above full scale the WHOLE bar flashes red and
 * keeps flashing for {@link #CLIP_HOLD_MS}, so a one-frame peak is still seen.
 *
 * <p>It holds no clock of its own: whoever owns it hands it a frame callback
 * ({@link #setOnFrame}) that runs once per display frame while the bar is attached and on screen,
 * and that callback pushes the current level with {@link #setLevel}. The loop stops with the view
 * (detach), so a closed drawer costs nothing.</p>
 */
public final class LevelMeterView extends View {

    /** A clip reading stays red this long after the last sample above full scale. */
    public static final long CLIP_HOLD_MS = 1500L;
    private static final long FLASH_HALF_PERIOD_MS = 125L;
    /** Slower polling while the bar exists but is not on screen (another drawer tab). */
    private static final long HIDDEN_POLL_MS = 250L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF bar = new RectF();
    private final float density;

    /** The level shown, linear (1 = full scale), already smoothed. */
    private float shown;
    private long clipUntilMs;
    @Nullable private Runnable onFrame;

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow() || onFrame == null) return;
            if (isShown()) {
                onFrame.run();
                postOnAnimation(this);
            } else {
                postDelayed(this, HIDDEN_POLL_MS);
            }
        }
    };

    public LevelMeterView(@NonNull Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** The per-frame work (read the playhead, push {@link #setLevel}); null stops the loop. */
    public void setOnFrame(@Nullable Runnable r) {
        onFrame = r;
        removeCallbacks(frame);
        if (r != null && isAttachedToWindow()) postOnAnimation(frame);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(frame);
        if (onFrame != null) postOnAnimation(frame);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }

    /**
     * The level now, linear amplitude where 1 = full scale. Rises at once; falls over about a
     * tenth of a second, so it reads as a meter while playing and still follows a slider drag.
     */
    public void setLevel(float linear) {
        if (Float.isNaN(linear) || linear < 0f) linear = 0f;
        long now = SystemClock.uptimeMillis();
        boolean wasClipping = now < clipUntilMs;
        if (LevelZones.clips(linear)) clipUntilMs = now + CLIP_HOLD_MS;
        float next = linear >= shown ? linear : shown * 0.8f + linear * 0.2f;
        if (next < 1e-4f) next = 0f;
        boolean clipping = now < clipUntilMs;
        boolean moved = Math.abs(LevelZones.fraction(next) - LevelZones.fraction(shown)) > 0.002f;
        shown = next;
        if (moved || clipping || wasClipping) invalidate();
    }

    /** True while the red clip flash is showing. */
    public boolean isClipping() {
        return SystemClock.uptimeMillis() < clipUntilMs;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int h = resolveSize(Math.round(10 * density), heightSpec);
        int w = resolveSize(Math.round(120 * density), widthSpec);
        setMeasuredDimension(w, h);
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight();
        if (w < 4f || h < 2f) return;
        float bh = Math.min(h, 6f * density);
        float left = getPaddingLeft();
        bar.set(left, (h - bh) / 2f, left + w, (h + bh) / 2f);
        int save = canvas.save();
        clip.reset();
        clip.addRoundRect(bar, bh / 2f, bh / 2f, Path.Direction.CW);
        canvas.clipPath(clip);

        long now = SystemClock.uptimeMillis();
        if (now < clipUntilMs) {
            boolean bright = ((now / FLASH_HALF_PERIOD_MS) & 1L) == 0L;
            paint.setColor(Studio.alpha(LevelZones.CLIP_COLOUR, bright ? 0xFF : 0x70));
            canvas.drawRect(bar, paint);
            canvas.restoreToCount(save);
            return;
        }
        // The zones are always faintly drawn, so the bar says where "voice" ends and "shout"
        // begins before any sound plays (a meter that shows nothing at rest reads as broken).
        float fillX = left + w * LevelZones.fraction(shown);
        float[] edges = LevelZones.EDGES_DB;
        for (int z = 0; z < LevelZones.COLOURS.length; z++) {
            float zl = left + w * (z == 0 ? 0f : LevelZones.fractionOfDb(edges[z - 1]));
            float zr = left + w * (z == edges.length ? 1f : LevelZones.fractionOfDb(edges[z]));
            paint.setColor(Studio.alpha(LevelZones.COLOURS[z], 0x30));
            canvas.drawRect(zl, bar.top, zr, bar.bottom, paint);
            if (fillX > zl) {
                paint.setColor(LevelZones.COLOURS[z]);
                canvas.drawRect(zl, bar.top, Math.min(zr, fillX), bar.bottom, paint);
            }
        }
        canvas.restoreToCount(save);
    }

    /** Package colour and scale arithmetic, kept free of Android so it can be checked on a JVM. */
    public static final class LevelZones {
        private LevelZones() {}

        /** The bar's left end. Anything quieter reads as empty. */
        public static final float FLOOR_DB = -60f;
        /** Zone boundaries, quiet to loud (dBFS). */
        public static final float[] EDGES_DB = {-50f, -30f, -12f, -4f};
        /** Cool blue, mint blue, studio green, yellow, pink — one per zone. */
        public static final int[] COLOURS = {
                Studio.VIDEO,    // cool blue: nearly inaudible
                Studio.ARMED,    // mint blue: quiet
                Studio.AUDIO,    // studio green: normal speaking voice
                Studio.SLICE,    // yellow: shout
                Studio.LIVE,     // pink: loud
        };
        /** The whole bar, flashing, above full scale. */
        public static final int CLIP_COLOUR = Studio.DANGER;

        /** dBFS of a linear amplitude (1 = full scale); silence is far below the floor. */
        public static float dbOf(float linear) {
            return linear <= 1e-6f ? -120f : (float) (20.0 * Math.log10(linear));
        }

        /** Zone index 0..4 of a level in dBFS (above 0 dBFS is still 4; see {@link #clips}). */
        public static int zoneOf(float db) {
            for (int i = 0; i < EDGES_DB.length; i++) if (db < EDGES_DB[i]) return i;
            return EDGES_DB.length;
        }

        /** True when the level would clip: above full scale. */
        public static boolean clips(float linear) {
            return linear > 1.0001f;
        }

        /** Where a dBFS value sits along the bar, 0..1. */
        public static float fractionOfDb(float db) {
            float f = (db - FLOOR_DB) / -FLOOR_DB;
            return Math.max(0f, Math.min(1f, f));
        }

        /** Where a linear level sits along the bar, 0..1. */
        public static float fraction(float linear) {
            return fractionOfDb(dbOf(linear));
        }

        /**
         * One channel of a clip at the playhead: source peak × gain × the export's equal-power
         * pan gain for that side ({@code PanShape.gainsInto}, the law VolumeAudioProcessor and the
         * preview's pan step share). A negative {@code sourcePeak} means "not analysed yet": the
         * gain alone stands in, as the master meter does.
         *
         * @param right false for the left channel
         */
        public static float channelLevel(float sourcePeak, float gain, float pan, boolean right) {
            float[] g = new float[2];
            com.fadcam.ui.faditor.model.PanShape.gainsInto(g, 2, pan);
            float sig = sourcePeak >= 0f ? sourcePeak : 1f;
            return Math.max(0f, sig * Math.max(0f, gain) * g[right ? 1 : 0]);
        }
    }
}
