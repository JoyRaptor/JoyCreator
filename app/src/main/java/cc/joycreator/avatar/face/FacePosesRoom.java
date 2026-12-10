package cc.joycreator.avatar.face;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Poses panel's state (FACE-2; the pilot's {@code al-mask-screen.js} {@code W.pose}, {@code W.see}, {@code capture}): the pose
 * open, how strong it shows (See it at), the Make the face count. Edits go through the mask screen's room, one named undo step
 * each; while a pose is open a dragged point is that pose's move on the drawing shown ({@link #move}).
 */
final class FacePosesRoom implements FacePosesSection.Host {
    static final long COUNT_MS = 700;

    private final FaceMaskRoom mask;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String pose;
    private double see = 1;
    private int capturing;
    private Runnable tick;

    FacePosesRoom(FaceMaskRoom mask) {
        this.mask = mask;
    }

    private FaceMaskRoom.Room room() {
        return mask.room();
    }

    /** The Poses tab opened: the usual five the first time (one undo step with the opening), the list shown. */
    void opened() {
        JSONObject set = head();
        if (set != null && MaskPoses.list(set).length() == 0)
            room().apply(R.string.avatar_step_mask_poses, (s, sz) -> { MaskPoses.ensure(s); MaskPoses.carry(s); });
        pose = null;
        see = 1;
    }

    /** Leaving the Poses tab or the mask: nothing open, no count running. */
    void reset() {
        pose = null;
        see = 1;
        stopCount();
    }

    private void stopCount() {
        if (tick != null) main.removeCallbacks(tick);
        tick = null;
        capturing = 0;
    }

    /** The head shows the open pose at See it at while you place (Set up otherwise holds still), or null. */
    Map<String, Object> stillLanes() {
        if (pose() == null) return null;
        Map<String, Object> m = new HashMap<>();
        m.put("mp." + pose, see);
        return m;
    }

    /** The open pose's move of point i on the drawing shown, times See it at (head frame), or null. */
    double[] offset(int i) {
        JSONObject set = head(), p = point(set, i);
        if (pose() == null || p == null) return null;
        double[] o = MaskPoses.offsetOf(set, pose, angle(), String.valueOf(p.optInt("n")));
        return o == null ? null : new double[]{o[0] * see, o[1] * see};
    }

    /** Point i dropped at (x, y) in the head's frame while posing: that pose's move there, at full strength (one undo step). */
    void move(int i, double x, double y) {
        JSONObject set = head(), p = point(set, i);
        JSONObject mk = set == null ? null : set.optJSONObject("marks").optJSONObject("");
        JSONArray row = mk == null || mk.optJSONObject("at") == null ? null : mk.optJSONObject("at").optJSONArray(angle());
        JSONArray q0 = row == null ? null : row.optJSONArray(i);
        if (p == null || q0 == null || pose() == null) return;
        final String id = pose, a = angle(), n = String.valueOf(p.optInt("n"));
        final double k = Math.max(0.1, see), dx = (x - q0.optDouble(0)) / k, dy = (y - q0.optDouble(1)) / k;
        room().apply(R.string.avatar_step_mask_pose_move, (s, sz) -> MaskPoses.move(s, id, a, n, dx, dy));
    }

    private static JSONObject point(JSONObject set, int i) {
        JSONObject mk = set == null || set.optJSONObject("marks") == null ? null : set.optJSONObject("marks").optJSONObject("");
        return mk == null || i < 0 ? null : mk.optJSONArray("pts").optJSONObject(i);
    }

    // ── FacePosesSection.Host ──

    @Override
    public JSONObject head() {
        return mask.maskHead();
    }

    @Override
    public String angle() {
        return mask.maskAngle();
    }

    @Override
    public JSONObject kid() {
        JSONObject set = head();
        if (set == null) return null;
        for (JSONObject k : MaskModel.angles(set)) if (k.optString("id").equals(angle())) return k;
        return null;
    }

    @Override
    public String pose() {
        JSONObject set = head();
        if (pose != null && (set == null || MaskPoses.get(set, pose) == null)) pose = null;   // (an undo took it away)
        return pose;
    }

    @Override
    public void openPose(String id) {
        pose = id;
        see = 1;
        stopCount();
        mask.maskPick(-1);
    }

    @Override
    public double see() {
        return see;
    }

    @Override
    public void setSee(double v) {
        see = Math.max(0, Math.min(1, v));
        room().repaint();
    }

    @Override
    public void addPose() {
        final String[] id = {null};
        room().apply(R.string.avatar_step_mask_pose_add, (s, sz) -> id[0] = MaskPoses.add(s, null));
        if (id[0] != null) openPose(id[0]);
    }

    @Override
    public void removePose(String id) {
        pose = null;
        room().apply(R.string.avatar_step_mask_pose_remove, (s, sz) -> MaskPoses.remove(s, id));
    }

    @Override
    public void renamePose(String id, String name) {
        if (name == null || name.isEmpty()) return;
        room().apply(R.string.avatar_step_mask_pose_rename, (s, sz) -> MaskPoses.rename(s, id, name));
    }

    @Override
    public int capturing() {
        return capturing;
    }

    /** Make the face: Test on (the camera, if it was off), three, two, one, then keep how the mask's face points moved. */
    @Override
    public void capture() {
        if (capturing > 0 || pose() == null) return;
        final String id = pose;
        final boolean ours = !mask.maskTesting();
        if (ours) mask.setMaskTesting(true);
        capturing = 3;
        room().refresh();
        tick = new Runnable() {
            @Override
            public void run() {
                if (!mask.isOpen() || tick != this) return;
                capturing--;
                if (capturing > 0) {
                    room().refresh();
                    main.postDelayed(this, COUNT_MS);
                    return;
                }
                tick = null;
                Map<String, double[]> raw = room().faceRaw();
                final Map<String, double[]> keep = raw == null ? null : new LinkedHashMap<>(raw);
                final boolean[] ok = {false};
                if (keep != null) room().apply(R.string.avatar_step_mask_pose_face, (s, sz) -> ok[0] = MaskPoses.capture(s, id, keep));
                Context c = room().context();
                room().say(c.getString(ok[0] ? R.string.face_poses_kept : R.string.face_poses_no_face));
                if (ours) mask.setMaskTesting(false);                         // (back on the drawing, to pose him)
                else room().refresh();
            }
        };
        main.postDelayed(tick, COUNT_MS);
    }

    @Override
    public void guess() {
        final String id = pose(), a = angle();
        if (id == null) return;
        room().apply(R.string.avatar_step_mask_pose_guess, (s, sz) -> MaskPoses.guess(s, id, a));
    }

    @Override
    public void clearHere() {
        final String id = pose(), a = angle();
        if (id == null) return;
        room().apply(R.string.avatar_step_mask_pose_clear, (s, sz) -> MaskPoses.clearAngle(s, id, a));
    }

    @Override
    public void swap(String setId, String kidId) {
        final String id = pose(), a = angle();
        if (id == null) return;
        room().apply(R.string.avatar_step_mask_pose_swap, (s, sz) -> MaskPoses.swapSet(s, id, a, setId, kidId));
    }

    @Override
    public void setDirect(double v) {
        room().apply(R.string.avatar_step_mask_direct, (s, sz) -> MaskModel.put(MaskModel.data(s), "direct", v));
    }
}
