import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Signals;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * AVA-z probe: how many bytes one frame of Topps walking allocates, in the walker's step and in the solver's eval (the room
 * runs both every frame). Not a pass/fail test: it prints the numbers a change is judged by.
 */
public class WalkerAllocProbe {
    public static void main(String[] a) throws Exception {
        JSONObject doc = CharacterFile.upgrade(WalkerTest.read("app/src/main/assets/avatar/topps.character.json")).doc;
        WalkerTest.Hands hands = new WalkerTest.Hands();
        Walker w = new Walker(doc, hands);
        CharacterSolver sv = new CharacterSolver(doc, new WalkerTest.PngPics(doc));
        w.reset();
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        Map<String, double[]> anchor = new HashMap<>(), tips = new HashMap<>();
        long walk = 0, solve = 0;
        int n = 0;
        for (int i = 0; i < 1200; i++) {
            if (i == 60) w.tx = 1e6;                      // the push to the right, as the scene walk test does
            Signals S = new Signals();
            long t0 = mx.getThreadAllocatedBytes(tid);
            w.step(1 / 60.0, S, anchor, tips);
            long t1 = mx.getThreadAllocatedBytes(tid);
            CharacterSolver.Opt opt = new CharacterSolver.Opt();
            opt.live = true;
            opt.dt = 1 / 60.0;
            sv.eval(S, opt);
            long t2 = mx.getThreadAllocatedBytes(tid);
            anchor = new HashMap<>(S.anchor);
            tips = new HashMap<>(S.tips);
            if (i >= 600) {                                 // warmed up and walking
                walk += t1 - t0;
                solve += t2 - t1;
                n++;
            }
        }
        System.out.printf("per frame: walker %d bytes, solver %d bytes (%d frames); at 60 fps %.1f MB/s%n",
                walk / n, solve / n, n, (walk + solve) / (double) n * 60 / 1e6);
    }
}
