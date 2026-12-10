package com.fadcam.vislab.packs;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;

/**
 * DEBUG ONLY. VL-k: a VisLab pack element's turn-on test ({@link ElementTester}, the one the editor runs) on this
 * phone's real GPU, without the editor. Three elements, one after another:
 * <ol>
 *   <li>{@code glowgrid}: the sample pack's element. Should pass.</li>
 *   <li>{@code heavy}: the planted fault for speed, 3000 trig steps a pixel. Should be judged too slow.</li>
 *   <li>{@code broken}: the planted fault for building, a shader with a typo. Should be judged not to build.</li>
 * </ol>
 * Logs each verdict to tag {@code PackElementBench} ("verdict id=... outcome=... detail=..."), then "done".
 * {@code adb shell am start -n com.fadcam.beta/com.fadcam.vislab.packs.PackElementBenchActivity}
 */
public class PackElementBenchActivity extends Activity {

    private static final String TAG = "PackElementBench";

    private static final String ENTRY = "{\"id\": \"%s\", \"label\": \"%s\", \"draw\": \"fullscreen\", "
            + "\"frag\": \"elements/%s.frag\", \"res\": 1, \"params\": ["
            + "{\"id\": \"speed\", \"label\": \"Speed\", \"slot\": \"0x\", \"rate\": true, \"min\": 0, \"max\": 3, \"def\": 0.4},"
            + "{\"id\": \"cells\", \"label\": \"Cells\", \"slot\": \"0y\", \"min\": 2, \"max\": 24, \"def\": 8},"
            + "{\"id\": \"brightness\", \"label\": \"Brightness\", \"slot\": \"0z\", \"min\": 0, \"max\": 2, \"def\": 1},"
            + "{\"id\": \"palShift\", \"label\": \"Colour shift\", \"slot\": \"0w\", \"min\": 0, \"max\": 1, \"def\": 0},"
            + "{\"id\": \"pulse\", \"label\": \"Bass pulse\", \"slot\": \"1x\", \"music\": true, \"min\": 0, \"max\": 2, \"def\": 0.8}]}";

    private static final String HEAD = "in vec2 vUv;\nin vec2 vPos;\nout vec4 o;\n"
            + "#define SPEEDF uP[0].x\n#define CELLS uP[0].y\n#define BRIGHTN uP[0].z\n#define PALSHIFT uP[0].w\n#define PULSE uP[1].x\n";

    /** The sample pack's shader (tools/cloud/emulator/assets/vislab_pack_element/elements/glowgrid.frag). */
    private static final String GLOWGRID = HEAD
            + "void main() {\n"
            + "    vec2 p = vPos * CELLS;\n"
            + "    p.y += TIME * SPEEDF;\n"
            + "    vec2 g = abs(fract(p) - 0.5);\n"
            + "    float line = 0.5 - max(g.x, g.y);\n"
            + "    float w = max(uPx * CELLS, 1e-4);\n"
            + "    float glow = smoothstep(w * 1.5, 0.0, line) + 0.35 * exp(-line / (w * 6.0));\n"
            + "    float beat = 1.0 + BASS * PULSE;\n"
            + "    vec3 col = palw(floor(p.x) * 0.13 + floor(p.y) * 0.07 + PALSHIFT) * glow * beat * BRIGHTN;\n"
            + "    o = vec4(col, clamp(glow, 0.0, 1.0) * (1.0 - uAdd)) * uOpacity;\n"
            + "}\n";

    /** Planted fault: far too much work a pixel. */
    private static final String HEAVY = HEAD
            + "void main() {\n"
            + "    float a = vPos.x + TIME * SPEEDF;\n"
            + "    for (int i = 0; i < 3000; i++) { a = sin(a * 1.0001 + vPos.y) + cos(a * CELLS * 0.01); }\n"
            + "    o = vec4(vec3(0.5 + 0.5 * a) * BRIGHTN, 1.0) * uOpacity;\n"
            + "}\n";

    /** Planted fault: a typo, so the program does not build. */
    private static final String BROKEN = HEAD
            + "void main() {\n"
            + "    vec3 col = palw(vPos.x + PALSHIFT) * BRIGHTN\n"
            + "    o = vec4(col, 1.0) * uOpacity;\n"
            + "}\n";

    private final String[][] cases = {
            {"glowgrid", "Glow grid", GLOWGRID},
            {"heavy", "Heavy (planted fault)", HEAVY},
            {"broken", "Broken (planted fault)", BROKEN},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Log.i(TAG, "start");
        next(0);
    }

    private void next(int i) {
        if (i >= cases.length) {
            Log.i(TAG, "done");
            finish();
            return;
        }
        String id = cases[i][0], label = cases[i][1], frag = cases[i][2];
        ElementReader.Result r = ElementReader.read("agent.glow-elements", "TEST glow elements", id,
                String.format(ENTRY, id, label, id), path -> frag);
        PackElement e = r.element;
        if (e == null) {
            Log.i(TAG, "verdict id=" + id + " outcome=REFUSED detail=" + r.reason);
            next(i + 1);
            return;
        }
        long t0 = System.currentTimeMillis();
        ElementTester.run(getApplicationContext(), e, v -> {
            Log.i(TAG, "verdict id=" + id + " outcome=" + v.outcome + " passed=" + v.passed()
                    + " ms=" + (System.currentTimeMillis() - t0) + " detail=" + v.detail);
            next(i + 1);
        });
    }
}
