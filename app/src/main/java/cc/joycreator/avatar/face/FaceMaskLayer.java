package cc.joycreator.avatar.face;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.StageView;
import com.fadcam.ui.faditor.Studio;

/**
 * The face mask on the picture (FACE-2; the pilot's {@code al-mask-screen.js} stage half): every point of the mask on the drawing
 * shown, joined by the mask's lines. Big handles always show; the small points show when placed by you, picked, or with Show all.
 * A point you placed is solid cyan; one that follows the mask is faint; one not on this drawing is grey; hidden ones are drawn
 * dashed by the stage. Drag a point to place it (yours, one undo step on lifting); with Add a point on, a tap adds one there.
 * With a pose open each point sits where the pose puts it (at See it at) and a drag poses him; while testing nothing is drawn.
 */
public final class FaceMaskLayer implements StageView.LandmarkLayer {

    public interface Host {
        CharacterDoc doc();

        /** A part's matrix as drawn (its own space to stage space), or null. */
        double[] matrix(String id);

        /** The drawing of the head the mask is shown on. */
        String maskAngle();

        int maskSel();

        boolean maskAll();

        boolean maskAdding();

        void maskPick(int i);

        /** Point i placed at (x, y) in the head's own frame: one undo step. */
        void maskPlace(int i, double x, double y);

        /** A point of your own added at (x, y) in the head's own frame: one undo step. */
        void maskAddAt(double x, double y);

        /** Test is on: the head turns with your face, so one drawing's mask is not drawn. */
        boolean maskTesting();

        /** A pose is open: its face points show, and a drag is the pose's move (the host turns the drop into it). */
        boolean maskPosing();

        /** The open pose's move of point i here, already times See it at (head frame), or null. */
        double[] maskPoseOffset(int i);
    }

    static final int CYAN = Studio.ARMED, FAINT = (Studio.ARMED & 0x00FFFFFF) | 0x99000000, GREY = Studio.INK_FAINT;

    private final Host host;

    public FaceMaskLayer(Host host) {
        this.host = host;
    }

    private JSONObject set() {
        CharacterDoc d = host.doc();
        return d == null ? null : cc.joycreator.avatar.solve.MaskBend.headSet(d.json.optJSONObject("root"));
    }

    @Override
    public CharacterDoc.Node solid() {
        return null;
    }

    @Override
    public CharacterDoc.Node ghost() {
        return null;
    }

    @Override
    public int ghostTint() {
        return 0;
    }

    @Override
    public boolean loupe() {
        return true;
    }

    static double[] ap(double[] m, double x, double y) {
        return m == null ? new double[]{x, y} : new double[]{m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]};
    }

    static double[] inv(double[] m, double x, double y) {
        if (m == null) return new double[]{x, y};
        double det = m[0] * m[3] - m[1] * m[2];
        if (Math.abs(det) < 1e-9) return new double[]{x, y};
        double ix = x - m[4], iy = y - m[5];
        return new double[]{(m[3] * ix - m[2] * iy) / det, (-m[1] * ix + m[0] * iy) / det};
    }

    /** Each point of the mask on the drawing shown, in stage pixels, with how it is drawn ({@code null}: no place there). */
    List<StageView.Dot> all() {
        List<StageView.Dot> out = new ArrayList<>();
        JSONObject set = set();
        JSONObject mk = set == null || set.optJSONObject("marks") == null ? null : set.optJSONObject("marks").optJSONObject("");
        double[] m = set == null ? null : host.matrix(set.optString("id"));
        if (mk == null || m == null || host.maskTesting()) return out;
        String a = host.maskAngle();
        boolean posing = host.maskPosing();
        JSONArray pts = mk.optJSONArray("pts"), row = mk.optJSONObject("at") == null ? null : mk.optJSONObject("at").optJSONArray(a);
        for (int i = 0; i < pts.length(); i++) {
            JSONArray q = row == null ? null : row.optJSONArray(i);
            if (q == null) { out.add(null); continue; }
            JSONObject p = pts.optJSONObject(i);
            boolean ours = MaskModel.ours(p), mine = !ours || MaskModel.isMine(set, a, i);
            String st = cc.joycreator.avatar.file.Marks.stateOf(q);
            double[] off = posing ? host.maskPoseOffset(i) : null;
            double[] at = ap(m, q.optDouble(0) + (off == null ? 0 : off[0]), q.optDouble(1) + (off == null ? 0 : off[1]));
            StageView.Dot dot = new StageView.Dot();
            dot.x = (float) at[0];
            dot.y = (float) at[1];
            dot.state = st;
            dot.small = !p.optBoolean("handle", false);
            dot.color = "off".equals(st) ? GREY : !ours ? GREY : mine ? CYAN : FAINT;
            dot.ring = host.maskSel() == i ? 16 : 0;
            boolean shown = !ours || p.optBoolean("handle", false) || p.optBoolean("mask", false) || host.maskAll() || host.maskSel() == i || mine
                    || (posing && p.optJSONArray("face") != null && p.optJSONArray("face").length() > 0);
            dot.tag = shown ? i : null;
            out.add(dot);
        }
        return out;
    }

    @Override
    public List<StageView.Dot> dots() {
        List<StageView.Dot> out = new ArrayList<>();
        for (StageView.Dot d : all()) if (d != null && d.tag != null) out.add(d);
        return out;
    }

    @Override
    public float[] outline() {
        JSONObject set = set();
        JSONObject mk = set == null || set.optJSONObject("marks") == null ? null : set.optJSONObject("marks").optJSONObject("");
        if (mk == null) return null;
        List<StageView.Dot> all = all();
        JSONArray pts = mk.optJSONArray("pts");
        Map<String, StageView.Dot> byKey = new HashMap<>();
        for (int i = 0; i < all.size() && i < pts.length(); i++) {
            String k = pts.optJSONObject(i).optString("key", "");
            if (!k.isEmpty() && all.get(i) != null) byKey.put(k, all.get(i));
        }
        float[] seg = new float[MaskModel.EDGES.length * 4];
        int n = 0;
        for (String[] e : MaskModel.EDGES) {
            StageView.Dot p = byKey.get(e[0]), q = byKey.get(e[1]);
            if (p == null || q == null || "off".equals(p.state) || "off".equals(q.state)) continue;
            seg[n++] = p.x; seg[n++] = p.y; seg[n++] = q.x; seg[n++] = q.y;
        }
        return n == 0 ? null : java.util.Arrays.copyOf(seg, n);
    }

    @Override
    public void tap(float x, float y) {
        if (!host.maskAdding()) {
            if (host.maskSel() >= 0) host.maskPick(-1);
            return;
        }
        JSONObject set = set();
        if (set == null) return;
        double[] p = inv(host.matrix(set.optString("id")), x, y);
        host.maskAddAt(p[0], p[1]);
    }

    @Override
    public void picked(StageView.Dot d) {
        host.maskPick((Integer) d.tag);
    }

    @Override
    public void moved(StageView.Dot d, float x, float y, boolean last) {
        if (!last) return;
        JSONObject set = set();
        if (set == null) return;
        double[] p = inv(host.matrix(set.optString("id")), x, y);
        host.maskPlace((Integer) d.tag, Math.round(p[0] * 10) / 10.0, Math.round(p[1] * 10) / 10.0);
    }
}
