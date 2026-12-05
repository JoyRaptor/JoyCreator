package com.fadcam.ui.lobby;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * WHAT THE LOBBY HERO SHOWS WHEN IT HAS NO PICTURE.
 *
 * <p>A project made from a title card, a clip whose frame will not decode, the Capture room (its
 * hero is readiness, not footage), a sheet with no thumbnail: each of these used to leave the hero
 * as a flat near-black rectangle, which reads as a failure on the front door. This is the designed
 * stand-in, drawn inside the same rectangle the picture would have filled.</p>
 *
 * <p>Three layers, and only the first is opaque:</p>
 * <ol>
 *   <li><b>Old black.</b> {@link Studio#GROUND}, fully opaque, so nothing behind the lobby can
 *       ever show through the hero (this drawable reports {@link PixelFormat#OPAQUE}).</li>
 *   <li><b>A soft radial wash in the room's own colours.</b> The room's gradient start at 10%
 *       fading through its end stop at 5% to nothing. Colour guides; it does not shout.</li>
 *   <li><b>A large room icon</b>, centred and faint, in zinc grey: the owner's picked room icon
 *       (ICON-1, {@code studiokit} {@code ic_room_*}), the same one its New chip wears, so the
 *       hero and the chip agree. Faint enough to be a quiet drawing rather than a button.</li>
 * </ol>
 *
 * <p>No JoyBot face and no recorder art on purpose: this is the Lobby's ground, not a preview.</p>
 *
 * <p>It is a plain {@link Drawable} so it can be the hero {@code ImageView}'s image: a real
 * thumbnail simply replaces it when one arrives, and when none ever does it stays.</p>
 */
public final class LobbyHeroPlaceholder extends Drawable {

    /** Wash strength at the centre, from the owner's 8-12% band. */
    private static final int WASH_A = 0x38;   // ~22%
    private static final int WASH_B = 0x1C;   // ~11%
    /** Icon strength: zinc ink, faint (a filled shape, so fainter than the old 1.5dp outline's 0x80). */
    private static final int ICON_ALPHA = 0x55;

    private final int gradA, gradB;
    @Nullable private final Drawable icon;

    private final Paint ground = new Paint();
    private final Paint wash = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * @param gradA    the room's gradient start (the lobby's {@code Room.gradA})
     * @param gradB    the room's gradient end
     * @param icon     the room's icon ({@code Room.icon}, white art); null draws none. It is mutated
     *                 and tinted here, so pass a fresh one.
     */
    public LobbyHeroPlaceholder(int gradA, int gradB, @Nullable Drawable icon) {
        this.gradA = gradA;
        this.gradB = gradB;
        this.icon = icon == null ? null : icon.mutate();
        if (this.icon != null) this.icon.setTint(Studio.alpha(Studio.INK_FAINT, ICON_ALPHA));

        ground.setColor(Studio.GROUND);
        ground.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;

        // The wash sits a little above centre, where the eye rests when the tag is top-left and
        // the name sits below the hero. Wide enough to reach the edges without a visible rim.
        float cx = b.left + w * 0.5f, cy = b.top + h * 0.46f;
        float radius = Math.max(w * 0.6f, h);
        wash.setShader(new RadialGradient(cx, cy, radius,
                new int[]{ Studio.alpha(gradA, WASH_A), Studio.alpha(gradB, WASH_B), Studio.alpha(gradB, 0) },
                new float[]{ 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));

        if (icon != null) {
            // "Large": about 60% of the hero's height, never wider than a third of it (square art).
            int half = Math.round(Math.min(h * 0.6f, w * 0.34f) / 2f);
            icon.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        canvas.drawRect(b, ground);
        if (wash.getShader() != null) canvas.drawRect(b, wash);
        if (icon != null) icon.draw(canvas);
    }

    @Override public void setAlpha(int alpha) { /* fixed look */ }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { /* fixed look */ }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
