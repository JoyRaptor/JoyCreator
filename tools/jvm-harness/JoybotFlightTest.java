import com.fadcam.ui.lobby.arrival.Flight;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Joybot's arrival flight (BOT-5, owner's picks 15 Nov 2026), off device: every packed path with every
 * final approach, plus the hop, on a phone-sized and a tablet-sized window.
 *
 * <p>Checks what the owner ruled: he ends on his seat, upright, facing front, unsquashed; the reverse-
 * thrust burst never happens on a skim and is over before touchdown; no step jumps (a broken path or a
 * NaN); the flight takes a sensible time.</p>
 *
 * <p>Usage: {@code bash tools/jvm-harness/run-joybot-flight.sh}</p>
 */
public class JoybotFlightTest {

    private static int fails = 0;

    private static void check(boolean ok, String what) {
        if (!ok) { fails++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws Exception {
        String j = new String(Files.readAllBytes(Paths.get("app/src/main/assets/joybot/paths.json")), StandardCharsets.UTF_8);
        List<float[]> paths = new ArrayList<>();
        int at = 0;
        while ((at = j.indexOf("\"uv\"", at)) >= 0) {
            int open = j.indexOf('[', at), depth = 0, end = open;
            for (int k = open; k < j.length(); k++) {
                char ch = j.charAt(k);
                if (ch == '[') depth++;
                else if (ch == ']' && --depth == 0) { end = k; break; }
            }
            Matcher n = Pattern.compile("-?\\d+(\\.\\d+)?").matcher(j.substring(open, end + 1));
            List<Float> v = new ArrayList<>();
            while (n.find()) v.add(Float.parseFloat(n.group()));
            float[] p = new float[v.size()];
            for (int i = 0; i < p.length; i++) p[i] = v.get(i);
            paths.add(p);
            at = end;
        }
        check(paths.size() == 7, "seven paths (the owner's six and the dive and skim), got " + paths.size());
        // {button x, button y, seat x, seat floor y}, dp: a phone full sheet and a tablet card
        float[][] windows = {{330, 52, 42, 684}, {1450, 60, 1110, 900}};
        float peg = 32f;
        int flights = 0;
        float deepest = 1f;
        for (float[] w : windows) {
            float ex = w[2], ey = w[3] - 4f - peg;
            for (int i = 0; i <= paths.size(); i++) {
                for (Flight.Approach ap : Flight.Approach.values()) {
                    float[] uv = i < paths.size() ? paths.get(i) : null;
                    String name = (uv == null ? "hop" : "path " + i) + " " + ap + " @" + (int) w[0];
                    for (boolean shorter : new boolean[]{false, true}) {
                        Flight f = new Flight(w[0], w[1], ex, ey, peg, uv, ap, Flight.Landing.DOUBLE, shorter);
                        Flight.Player pl = new Flight.Player(f);
                        Flight.Pose o = new Flight.Pose();
                        float px = Float.NaN, py = 0f;
                        long lastBurst = -1;
                        boolean nan = false;
                        float maxStep = 0f, maxScale = 0f, scaleStep = 0f, landedOff = 0f, ps = Float.NaN;
                        for (long t = 0; t <= f.tSettle() + 200; t += 8) {
                            pl.pose(t, o);
                            if (!o.visible) continue;
                            if (Float.isNaN(o.x) || Float.isNaN(o.y) || Float.isNaN(o.rot) || Float.isNaN(o.sx)) nan = true;
                            if (o.mode == Flight.Mode.BURST) lastBurst = t;
                            if (!Float.isNaN(px)) maxStep = Math.max(maxStep, (float) Math.hypot(o.x - px, o.y - py));
                            px = o.x;
                            py = o.y;
                            if (t > Flight.T0 + 200) {                       // past the pop out of the button
                                maxScale = Math.max(maxScale, o.scale);
                                if (!Float.isNaN(ps)) scaleStep = Math.max(scaleStep, Math.abs(o.scale / ps - 1f));
                            }
                            ps = o.scale;
                            if (o.down) landedOff = Math.max(landedOff, Math.abs(o.scale - 1f));
                        }
                        // depth (owner, 11-15 midday): closer to us in the loops, exactly his own size on the ground
                        check(maxScale <= 1f + Flight.DEPTH + .001f, name + ": swells to " + maxScale);
                        check(scaleStep < .06f, name + ": his size jumps " + Math.round(scaleStep * 100f) + "% in 8 ms");
                        check(landedOff == 0f, name + ": not his own size on the ground");
                        pl.pose(f.tLand() - 8, o);
                        check(Math.abs(o.scale - 1f) < .03f, name + ": touches down at size " + o.scale);
                        deepest = Math.max(deepest, maxScale);
                        check(!nan, name + ": a NaN in his pose");
                        check(maxStep < 40f, name + ": jumps " + maxStep + " dp in 8 ms");
                        check(f.dur >= 400 && f.dur <= 4000, name + ": flight " + f.dur + " ms");
                        if (ap == Flight.Approach.SCOOT || uv == null) check(lastBurst < 0, name + ": a reverse-thrust burst on a skim");
                        if (lastBurst >= 0) check(lastBurst < f.tLand(), name + ": the burst runs to touchdown");
                        pl.pose(f.tSettle(), o);
                        check(Math.abs(o.x - ex) < .01f && Math.abs(o.y - ey) < .01f, name + ": ends at " + o.x + "," + o.y);
                        check(Math.abs(o.rot) < .01f, name + ": ends turned " + o.rot);
                        check(o.face == 1, name + ": ends facing away from the front");
                        check(Math.abs(o.sx - 1f) < .001f && Math.abs(o.sy - 1f) < .001f, name + ": ends squashed");
                        check(o.down, name + ": not down at settle");
                        // he lands on his seat, then lifts to his hover before the chat takes over (owner, 11-15 evening)
                        Flight fr = new Flight(w[0], w[1], ex, ey, peg, uv, ap, Flight.Landing.DOUBLE, shorter).withRise(8f);
                        Flight.Pose ro = new Flight.Pose();
                        new Flight.Player(fr).pose(fr.tSettle(), ro);
                        check(Math.abs(ro.y - (ey - 8f)) < .01f, name + ": does not lift to his hover (" + ro.y + ")");
                        flights++;
                    }
                    if (uv == null) break;
                }
            }
        }
        check(deepest > 2f, "no flight zooms toward us (deepest " + deepest + ")");
        System.out.println("deepest swing toward us: " + deepest);

        // A pop-up's flight from his button (UI-DIALOGS, BOT-5 12-04; DialogFlight): the shorter show, swelling toward
        // us mid-flight on EVERY path ("grows to about 300% toward the camera"), not only where a path loops, and still
        // exactly his own size on landing. {button centre x, y, seat centre x, y}, dp: a phone upright (Studio's button
        // top right, the corner seat low on the left), a tablet, and a phone on its side (little height to swell in).
        float[][] pops = {{385, 30, 66, 700}, {1180, 40, 300, 760}, {820, 26, 120, 300}};
        float swellLow = 99f;
        int popFlights = 0;
        for (float[] w : pops) {
            float pegP = 50f;
            for (int i = 0; i < paths.size(); i++) {
                for (Flight.Approach ap : Flight.Approach.values()) {
                    String name = "pop-up path " + i + " " + ap + " @" + (int) w[0];
                    Flight f = new Flight(w[0], w[1], w[2], w[3], pegP, paths.get(i), ap, Flight.Landing.DOUBLE, true)
                            .withSwell(0.75f);
                    Flight plain = new Flight(w[0], w[1], w[2], w[3], pegP, paths.get(i), ap, Flight.Landing.DOUBLE, true);
                    Flight.Player pl = new Flight.Player(f), pp = new Flight.Player(plain);
                    Flight.Pose o = new Flight.Pose(), q = new Flight.Pose();
                    float maxScale = 0f, maxPlain = 0f, scaleStep = 0f, ps = Float.NaN, landedOff = 0f;
                    boolean nan = false;
                    for (long t = 0; t <= f.tSettle() + 200; t += 8) {
                        pl.pose(t, o);
                        pp.pose(t, q);
                        if (!o.visible) continue;
                        if (Float.isNaN(o.x) || Float.isNaN(o.scale)) nan = true;
                        if (t > Flight.T0 + 200) {
                            maxScale = Math.max(maxScale, o.scale);
                            maxPlain = Math.max(maxPlain, q.scale);
                            if (!Float.isNaN(ps)) scaleStep = Math.max(scaleStep, Math.abs(o.scale / ps - 1f));
                        }
                        ps = o.scale;
                        if (o.down) landedOff = Math.max(landedOff, Math.abs(o.scale - 1f));
                    }
                    check(!nan, name + ": a NaN in his pose");
                    check(maxScale <= 1f + Flight.DEPTH + .001f, name + ": swells to " + maxScale);
                    check(maxScale >= maxPlain - .001f, name + ": the swell made him smaller (" + maxScale + " < " + maxPlain + ")");
                    check(scaleStep < .06f, name + ": his size jumps " + Math.round(scaleStep * 100f) + "% in 8 ms");
                    check(landedOff == 0f, name + ": not his own size on the ground");
                    pl.pose(f.tLand() - 8, o);
                    check(Math.abs(o.scale - 1f) < .03f, name + ": touches down at size " + o.scale);
                    pl.pose(f.tSettle(), o);
                    check(Math.abs(o.x - w[2]) < .01f && Math.abs(o.y - w[3]) < .01f, name + ": ends at " + o.x + "," + o.y + ", not his seat");
                    check(f.dur == plain.dur, name + ": the swell changed the flight's length");
                    check(Math.abs(f.peakDepth() - maxScale) < .05f, name + ": peakDepth " + f.peakDepth() + " but he reached " + maxScale);
                    popFlights++;
                }
            }
            // The flight a pop-up takes (Flight.popUp, as DialogFlight calls it): from whichever path and approach his
            // turn starts on, upright and on a tablet he always grows to at least 2.2 times his size; on a phone on its
            // side, the path that grows most.
            for (int i = 0; i < paths.size(); i++) {
                for (int a2 = 0; a2 < Flight.Approach.values().length; a2++) {
                    Flight f = Flight.popUp(w[0], w[1], w[2], w[3], pegP, paths, i, a2, 0.75f, 2.2f);
                    String name = "pop-up from path " + i + " approach " + a2 + " @" + (int) w[0];
                    check(f.pathIndex() >= 0 && !f.quick, name + ": no path taken");
                    if (w[3] - w[1] > 500f) {
                        check(f.peakDepth() >= 2.2f, name + ": only swells to " + f.peakDepth() + " (about 3x wanted)");
                        swellLow = Math.min(swellLow, f.peakDepth());
                    }
                    Flight.Pose o = new Flight.Pose();
                    new Flight.Player(f).pose(f.tSettle(), o);
                    check(Math.abs(o.x - w[2]) < .01f && Math.abs(o.y - w[3]) < .01f, name + ": ends off his seat");
                }
            }
        }
        check(Flight.popUp(385, 30, 66, 700, 50f, new java.util.ArrayList<>(), 0, 0, .75f, 2.2f).quick, "no paths: not the hop");
        System.out.println(popFlights + " pop-up flights; a pop-up's chosen flight swells to at least " + swellLow + " upright or on a tablet");
        flights += popFlights;
        System.out.println(flights + " flights, " + (fails == 0 ? "all pass" : fails + " FAILED"));
        if (fails > 0) System.exit(1);
    }
}
