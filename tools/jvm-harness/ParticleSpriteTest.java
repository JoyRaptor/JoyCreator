import com.fadcam.vislab.gl.ParticleSpriteFrames;
import com.fadcam.vislab.gl.SheetRenderPlan;

public class ParticleSpriteTest {
    static int pass, fail;
    static void eq(String n, long a, long b) {
        if (a == b) pass++; else { fail++; System.out.println("FAIL " + n + ": got " + a + " want " + b); }
    }
    static void ok(String n, boolean c) { eq(n, c ? 1 : 0, 1); }

    public static void main(String[] x) {
        int L = ParticleSpriteFrames.LOOP, P = ParticleSpriteFrames.PINGPONG, R = ParticleSpriteFrames.RANDOM_START;
        // loop at 10 fps, 4 frames
        eq("loop0", ParticleSpriteFrames.frame(L, 4, 10, 0.00f, 2f, 0f, false), 0);
        eq("loop1", ParticleSpriteFrames.frame(L, 4, 10, 0.15f, 2f, 0f, false), 1);
        eq("loopwrap", ParticleSpriteFrames.frame(L, 4, 10, 0.45f, 2f, 0f, false), 0);
        // ping-pong 0 1 2 3 2 1 0 1
        int[] want = {0, 1, 2, 3, 2, 1, 0, 1};
        for (int i = 0; i < want.length; i++)
            eq("pp" + i, ParticleSpriteFrames.frame(P, 4, 10, i * 0.1f + 0.05f, 2f, 0f, false), want[i]);
        // random start: seed shifts the first frame, same seed same frame
        eq("rand seed .5 start", ParticleSpriteFrames.frame(R, 4, 10, 0f, 2f, 0.5f, false), 2);
        eq("rand seed 0 start", ParticleSpriteFrames.frame(R, 4, 10, 0f, 2f, 0f, false), 0);
        eq("rand seed .99 max", ParticleSpriteFrames.frame(R, 4, 10, 0f, 2f, 0.99f, false), 3);
        eq("rand advances", ParticleSpriteFrames.frame(R, 4, 10, 0.1f, 2f, 0.5f, false), 3);
        // tied to life: whole sheet plays once across the life, whatever the fps
        eq("life start", ParticleSpriteFrames.frame(L, 4, 10, 0f, 2f, 0f, true), 0);
        eq("life mid", ParticleSpriteFrames.frame(L, 4, 10, 1.1f, 2f, 0f, true), 2);
        eq("life end clamps", ParticleSpriteFrames.frame(L, 4, 10, 2.0f, 2f, 0f, true), 3);
        eq("life over clamps", ParticleSpriteFrames.frame(L, 4, 10, 9f, 2f, 0f, true), 3);
        eq("life pingpong peak", ParticleSpriteFrames.frame(P, 5, 10, 1.0f, 2f, 0f, true), 4);
        eq("life pingpong end", ParticleSpriteFrames.frame(P, 5, 10, 1.99f, 2f, 0f, true), 0);
        // safety
        eq("one frame", ParticleSpriteFrames.frame(L, 1, 10, 5f, 2f, 0.3f, false), 0);
        eq("zero frames", ParticleSpriteFrames.frame(L, 0, 10, 5f, 2f, 0.3f, false), 0);
        eq("negative age", ParticleSpriteFrames.frame(L, 4, 10, -1f, 2f, 0f, false), 0);
        eq("zero life tied", ParticleSpriteFrames.frame(L, 4, 10, 1f, 0f, 0f, true), 0);
        eq("zero fps", ParticleSpriteFrames.frame(L, 4, 0, 1f, 2f, 0f, false), 0);

        // render a loop to a sheet
        eq("frames 2s@12", SheetRenderPlan.frameCount(2f, 12f), 24);
        eq("frames min 1", SheetRenderPlan.frameCount(0.001f, 12f), 1);
        eq("frames capped", SheetRenderPlan.frameCount(60f, 60f), SheetRenderPlan.MAX_FRAMES);
        float[] t = SheetRenderPlan.frameTimes(2f, 4, 10f);
        ok("times len", t.length == 4);
        ok("t0 offset", t[0] == 10f);
        ok("t1", Math.abs(t[1] - 10.5f) < 1e-6);
        ok("last frame short of loop end", t[3] < 12f);   // so the loop does not repeat its first frame
        int[] d = SheetRenderPlan.delaysMs(2f, 4);
        eq("delay each", d[0], 500);
        int[] d3 = SheetRenderPlan.delaysMs(1f, 3);
        eq("delay sum keeps loop length", d3[0] + d3[1] + d3[2], 1000);
        eq("fps of sheet", Math.round(SheetRenderPlan.fps(2f, 24)), 12);

        System.out.println("ParticleSpriteTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
