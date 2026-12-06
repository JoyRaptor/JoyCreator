package com.fadcam.ui.lobby;

/**
 * Joybot's idle hover in his button (pure Java, tested on the PC by {@code run-lobbyidle.sh}).
 *
 * <p>The hover is tiny: {@link #FRACTION} of his 40 dp button, about 1.3 px up and down over {@link #PERIOD_MS}, so
 * at 60 frames a second he moves three hundredths of a pixel per frame. Each of those invisible moves used to make
 * the phone draw the whole lobby again, sixty times a second, while nothing else moved (owner's 12-05 lobby check).
 * He now takes his new place only when it has moved {@link #STEP_PX}, a quarter of a pixel: the hover looks exactly
 * the same and the lobby is drawn a few times a second instead.</p>
 */
final class JoybotHover {
    /** How far he floats up and down: this share of his height. */
    static final float FRACTION = 0.016f;
    /** One float up and down. */
    static final long PERIOD_MS = 4000L;
    /** The smallest move he is redrawn for: a quarter of a pixel (finer than any screen shows). */
    static final float STEP_PX = 0.25f;

    private JoybotHover() {}

    /** His hover offset in px at {@code phase} (0 to 2 pi) for a button {@code heightPx} tall, as raw maths. */
    static float raw(float phase, float heightPx) {
        return (float) Math.sin(phase) * heightPx * FRACTION;
    }

    /** The offset he is drawn at: the raw one to the nearest {@link #STEP_PX}, so a frame that moves him less is skipped. */
    static float drawn(float rawPx) {
        return Math.round(rawPx / STEP_PX) * STEP_PX;
    }
}
