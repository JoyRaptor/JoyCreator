import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.ui.StageAids;
import org.json.JSONObject;

/** Hold this pose (a frozen copy of the living signals) and Onion skin (which set to ghost for the part in hand). */
public class StageAidsTest {
    static int fails = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        Signals live = new Signals();
        live.turnX = 0.4; live.blinkL = 1; live.mouth = 0.7; live.viseme = "Oh"; live.flip = true;
        live.hand.put("L", new Signals.Hand(10, 20));
        live.pin.put("p1", new double[] {3, 4});
        live.pose.put("sit", 0.5);
        live.extra.put("face.smile", 0.9);
        live.anchor.put("armL", new double[] {1, 1});
        Signals held = StageAids.hold(live);
        check("held pose keeps the turn, blink, mouth and flip", held.turnX == 0.4 && held.blinkL == 1 && held.mouth == 0.7 && held.flip && "Oh".equals(held.viseme));
        check("held pose keeps hands, pins, stances and face numbers", held.hand.get("L").x == 10 && held.pin.get("p1")[1] == 4 && held.pose.get("sit") == 0.5 && held.extra.get("face.smile") == 0.9);
        live.turnX = -1; live.hand.get("L").x = 99; live.pin.get("p1")[1] = 77; live.pose.put("sit", 0.0);
        check("the living signals moving on does not move the held pose", held.turnX == 0.4 && held.hand.get("L").x == 10 && held.pin.get("p1")[1] == 4 && held.pose.get("sit") == 0.5);
        check("a held pose has no stale anchors (the solver writes them again)", held.anchor.isEmpty());

        JSONObject root = new JSONObject("{id:'root',type:'group',kids:["
            + "{id:'body',type:'drawing'},"
            + "{id:'eyes',type:'set',kids:[{id:'e1',type:'drawing'},{id:'e2',type:'drawing'}]},"
            + "{id:'lone',type:'set',kids:[{id:'l1',type:'drawing'}]},"
            + "{id:'hat',type:'group',kids:[]}]}");
        check("a set in hand ghosts its own other drawings", "eyes".equals(StageAids.onionSet(root, "eyes")));
        check("a drawing of a set in hand ghosts the set's others", "eyes".equals(StageAids.onionSet(root, "e2")));
        check("a plain drawing has nothing next to it", StageAids.onionSet(root, "body") == null);
        check("a set with one drawing has nothing next to it", StageAids.onionSet(root, "lone") == null && StageAids.onionSet(root, "l1") == null);
        check("nothing in hand, nothing ghosted", StageAids.onionSet(root, null) == null && StageAids.onionSet(root, "zzz") == null);
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
