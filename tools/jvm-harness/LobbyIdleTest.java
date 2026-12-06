package com.fadcam.ui.lobby;

/**
 * The lobby draws only when something visibly moves (orchestrator, 12-05: "the lobby redrawing about 60 times a second
 * while idle"). Joybot's idle hover was the cause: it moved his button three hundredths of a pixel a frame, and each
 * move made the whole lobby draw again. Run: {@code bash tools/jvm-harness/run-lobbyidle.sh}.
 */
public final class LobbyIdleTest {
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        hover(79f);    // the Note 9's 40 dp button
        hover(110f);   // a denser screen's
        System.out.println("lobby idle: " + pass + " checks, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** One whole hover at 60 frames a second, the way JoybotView's animator steps it. */
    static void hover(float h) {
        int frames = (int) (JoybotHover.PERIOD_MS * 60 / 1000), moves = 0;
        float last = Float.NaN, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, worst = 0f;
        for (int i = 0; i <= frames; i++) {
            float phase = (float) (Math.PI * 2 * i / frames);
            float raw = JoybotHover.raw(phase, h), shown = JoybotHover.drawn(raw);
            if (i > 0 && shown != last) moves++;   // a new place: one more drawing of the lobby
            last = shown;
            lo = Math.min(lo, shown);
            hi = Math.max(hi, shown);
            worst = Math.max(worst, Math.abs(shown - raw));
        }
        float amp = h * JoybotHover.FRACTION, perSecond = moves * 1000f / JoybotHover.PERIOD_MS;
        check("an idle hover draws the lobby a few times a second, not every frame (" + h + " px: " + perSecond + "/s)",
                perSecond <= 8f);
        check("he is never drawn more than half a step from where the maths puts him (" + h + " px)",
                worst <= JoybotHover.STEP_PX / 2 + 1e-4f);
        check("he still floats his whole height up and down (" + h + " px)",
                hi - lo >= 2 * amp - JoybotHover.STEP_PX);
        check("the steps are finer than a pixel, so the float stays smooth (" + h + " px)", JoybotHover.STEP_PX < 0.5f);
    }
}
