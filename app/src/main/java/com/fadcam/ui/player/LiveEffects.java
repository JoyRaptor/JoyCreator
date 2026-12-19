package com.fadcam.ui.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Effect;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Crop;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.RgbFilter;
import androidx.media3.effect.RgbMatrix;
import androidx.media3.effect.ScaleAndRotateTransformation;

import com.fadcam.ui.player.edit.LiveLook;

import java.util.ArrayList;
import java.util.List;

/**
 * The live end of a quick-edit recipe as the player's GPU effects (PTK-r): a turn, straighten, crop or black and
 * white shows at once, drawn by media3 on the playing picture in the recipe's order, the same picture the render of
 * that step makes. Main thread.
 */
@UnstableApi
final class LiveEffects {

    private LiveEffects() {}

    /** media3 effects for these steps (empty: none). */
    @NonNull
    static List<Effect> of(@Nullable LiveLook look) {
        List<Effect> out = new ArrayList<>();
        if (look == null) return out;
        for (LiveLook.Op op : look.ops) {
            switch (op.kind) {
                case TURN:
                    out.add(new ScaleAndRotateTransformation.Builder().setRotationDegrees((float) op.amount).build());
                    break;
                case STRAIGHTEN:
                    // FFmpeg turns clockwise for a positive angle, grows by zoom and keeps the middle at the same size
                    out.add(new ScaleAndRotateTransformation.Builder().setRotationDegrees((float) -op.amount)
                            .setScale((float) op.zoom, (float) op.zoom).build());
                    out.add(Presentation.createForWidthAndHeight(op.inW, op.inH, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));
                    break;
                case CROP: {
                    float[] n = op.ndc();
                    out.add(new Crop(n[0], n[1], n[2], n[3]));
                    break;
                }
                case GRAY:
                    out.add(op.amount >= 0.995 ? RgbFilter.createGrayscaleFilter() : gray((float) op.amount));
                    break;
                default:
                    break;
            }
        }
        return out;
    }

    /** Part of the way to black and white (FFmpeg's hue=s=1-a): each colour moved toward its own grey by {@code a}. */
    @NonNull
    private static RgbMatrix gray(float a) {
        // BT.709 luma, the weights media3's own grayscale filter uses
        final float r = 0.2126f, g = 0.7152f, b = 0.0722f, k = 1f - a;
        final float[] m = {
                k + a * r, a * r, a * r, 0,
                a * g, k + a * g, a * g, 0,
                a * b, a * b, k + a * b, 0,
                0, 0, 0, 1};
        return (presentationTimeUs, useHdr) -> m;
    }
}
