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

        // The shader's port (particles.vert sprFrame), copied here in float maths as GLSL runs it,
        // must pick the same frame as the Java rules everywhere: every mode, tied or not.
        int mism = 0, tried = 0;
        int[] ns = {1, 2, 3, 4, 7, 8, 13, 64, 128};
        float[] fpss = {0f, 1f, 8f, 12f, 24f, 29.97f};
        for (int mode = 0; mode <= 2; mode++)
            for (int n : ns)
                for (float fps : fpss)
                    for (int tie = 0; tie <= 1; tie++)
                        for (int k = 0; k <= 400; k++) {
                            float life = 0.4f + (k % 7) * 0.9f;
                            float age = k * 0.0173f * life;      // past the end too (frames clamp)
                            float seed = ((k * 37) % 101) / 100f;
                            int java = ParticleSpriteFrames.frame(mode, n, fps, age, life, seed, tie == 1);
                            float got = glslFrame(mode, n, fps, age, life, seed, tie == 1);
                            tried++;
                            if ((int) (got + 0.5f) != java) {
                                if (mism++ < 5) System.out.println("  shader port differs: mode " + mode + " n " + n + " fps " + fps
                                        + " tie " + tie + " age " + age + " life " + life + " seed " + seed + ": " + got + " vs " + java);
                            }
                        }
        eq("shader port = Java rules (" + tried + " cases)", mism, 0);
        // integer steps the GPU's division may land a hair under: the port's wrap stays in range
        for (int st = 0; st < 5000; st++) {
            float f = glslFrame(ParticleSpriteFrames.LOOP, 3, 1f, st + 0.0001f, 1f, 0f, false);
            if (f < 0f || f > 2f || f != st % 3) { eq("wrap step " + st, (long) f, st % 3); break; }
        }

        // what the shader is handed
        ok("look 9 is the sprite", ParticleSpriteFrames.isSpriteLook(9f) && ParticleSpriteFrames.isSpriteLook(8.6f));
        ok("other looks are not", !ParticleSpriteFrames.isSpriteLook(8f) && !ParticleSpriteFrames.isSpriteLook(0f));
        float[] po = new float[ParticleSpriteFrames.MAX_ORDER];
        eq("short order kept", ParticleSpriteFrames.packOrder(new int[]{5, 6, 6, 7}, po), 4);
        ok("short order as is", po[0] == 5 && po[1] == 6 && po[2] == 6 && po[3] == 7);
        eq("empty order", ParticleSpriteFrames.packOrder(new int[0], po), 0);
        int[] longOrder = new int[512];
        for (int i = 0; i < longOrder.length; i++) longOrder[i] = i / 4;   // 128 frames, each held 4
        eq("long order thinned to fit", ParticleSpriteFrames.packOrder(longOrder, po), ParticleSpriteFrames.MAX_ORDER);
        ok("thinned evenly", po[0] == 0 && po[1] == 1 && po[127] == 127);
        ok("sheet fps when knob 0", ParticleSpriteFrames.packedFps(8, 8f, 0f) == 8f);
        ok("knob fps wins", ParticleSpriteFrames.packedFps(8, 8f, 20f) == 20f);
        ok("thinned order plays slower, same loop length", Math.abs(ParticleSpriteFrames.packedFps(512, 24f, 0f) - 6f) < 1e-5);
        eq("loop stays loop", ParticleSpriteFrames.mode(ParticleSpriteFrames.LOOP, false), ParticleSpriteFrames.LOOP);
        eq("pingpong clip makes a loop bounce", ParticleSpriteFrames.mode(ParticleSpriteFrames.LOOP, true), ParticleSpriteFrames.PINGPONG);
        eq("random start kept on a pingpong clip", ParticleSpriteFrames.mode(ParticleSpriteFrames.RANDOM_START, true), ParticleSpriteFrames.RANDOM_START);
        eq("bad mode = loop", ParticleSpriteFrames.mode(7, false), ParticleSpriteFrames.LOOP);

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

    static float floor(float v) { return (float) Math.floor(v); }

    /** particles.vert sprFrame, line for line, in float maths. Keep in step with the shader. */
    static float glslFrame(float mode, float n, float fps, float age, float life, float seed, boolean tie) {
        if (n < 1.5f) return 0f;
        if (!(age > 0f)) age = 0f;
        if (tie) {
            if (!(life > 0f)) return 0f;
            float p = Math.min(1f, age / life);
            if (mode > 0.5f && mode < 1.5f) {
                float q = p < 0.5f ? p * 2f : (1f - p) * 2f;
                return Math.max(0f, Math.min(n - 1f, floor(q * (n - 1f) + 0.5f)));
            }
            return Math.max(0f, Math.min(n - 1f, floor(p * n)));
        }
        if (!(fps > 0f)) return 0f;
        float st = floor(age * fps);
        if (mode > 1.5f) st += Math.min(n - 1f, floor(Math.max(0f, Math.min(1f, seed)) * n));
        if (mode > 0.5f && mode < 1.5f) {
            float period = 2f * n - 2f;
            float k = st - period * floor((st + 0.5f) / period);
            return k < n ? k : period - k;
        }
        return st - n * floor((st + 0.5f) / n);
    }
}
