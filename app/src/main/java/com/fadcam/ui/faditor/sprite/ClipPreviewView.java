package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Supplier;

/**
 * P057: the picked clip, moving, at a size you can judge it at. Same frames, holds, ping-pong and
 * speed as the small chip on the shelf, because both ask {@link ClipPlayback}.
 *
 * <p>It asks for the renderer on every draw instead of keeping one: relinking the art or dragging
 * the tolerance pill recycles the renderer, and a kept copy would draw a recycled bitmap (the same
 * crash the shelf chips were fixed for). It plays only while it is on screen, so a hidden section
 * costs nothing.</p>
 */
public final class ClipPreviewView extends View {
    private final SpriteSheet.Preset preset;
    private final Supplier<SpriteSheetRenderer> renderer;
    private final Supplier<Float> sheetFps;
    private final RectF dest = new RectF();
    private long tick;
    private boolean running;

    public ClipPreviewView(@NonNull Context c, @NonNull SpriteSheet.Preset preset,
                           @NonNull Supplier<SpriteSheetRenderer> renderer,
                           @NonNull Supplier<Float> sheetFps) {
        super(c);
        this.preset = preset;
        this.renderer = renderer;
        this.sheetFps = sheetFps;
    }

    /** The tick on show (tests and screenshots read it). */
    public long tick() { return tick; }

    private final Runnable step = new Runnable() {
        @Override public void run() {
            if (!running) return;
            tick++;
            invalidate();
            postDelayed(this, ClipPlayback.tickMs(preset.fps, sheetFps.get()));
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        postDelayed(step, ClipPlayback.tickMs(preset.fps, sheetFps.get()));
    }

    @Override protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(step);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        SpriteSheetRenderer r = renderer.get();
        if (r == null || preset.frames.isEmpty()) return;
        dest.set(1, 1, getWidth() - 1, getHeight() - 1);
        int cell = ClipPlayback.cellAtTick(preset.type, preset.frames, preset.weights, tick, 0);
        r.drawCellFitted(canvas, cell, dest, null);
    }

    /** Which cell is on show right now (for the accessibility description and checks). */
    public int cellNow() {
        return ClipPlayback.cellAtTick(preset.type, preset.frames, preset.weights, tick, 0);
    }

    @Nullable public SpriteSheet.Preset preset() { return preset; }
}
