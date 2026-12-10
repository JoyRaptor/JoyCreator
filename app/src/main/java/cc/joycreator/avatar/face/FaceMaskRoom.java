package cc.joycreator.avatar.face;

import android.content.Context;

import org.json.JSONObject;

import java.util.List;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.solve.MaskBend;
import cc.joycreator.avatar.solve.Pics;

/**
 * The face mask screen's state in the Avatar room (FACE-2): which drawing of the head it is on, the picked point, Show all, Add a
 * point. It is both the stage layer's and the card's host, so the room only hands it a few things ({@link Room}) and asks
 * {@link #isOpen} when it picks the stage's layer. Every change is one named undo step; the room rebuilds the card after each.
 */
public final class FaceMaskRoom implements FaceMaskLayer.Host, FaceMaskSection.Host {

    /** What the room gives the mask screen. */
    public interface Room {
        Context context();

        CharacterDoc doc();

        double[] matrix(String id);

        /** The character's pictures as drawn now, or null. */
        Pics pics();

        /** One named undo step on the character. */
        void apply(int stepName, Change c);

        /** Show this drawing of a set while placing (null: back to normal). */
        void force(String setId, String kidId);

        /** The stage's layer or the card may have changed (no edit made). */
        void refresh();

        void say(String s);

        /** Repaint the stage only (a view change while a finger is on a slider: the card is not rebuilt). */
        void repaint();

        /** The face camera runs. */
        boolean cameraOn();

        /** Start the face camera for Test (asking for it first when needed), or let go of it. */
        void camera(boolean on);

        /** How each mask point moves with your face now (point number to {x, y}, mask units), or null when no face is seen. */
        java.util.Map<String, double[]> faceRaw();
    }

    /** An edit of the head that wears the mask. */
    public interface Change {
        void run(JSONObject head, MaskModel.Sizes sizes);
    }

    private final Room room;
    private final FaceMaskLayer layer = new FaceMaskLayer(this);
    private final FacePosesRoom poses = new FacePosesRoom(this);
    private boolean open, all, adding, adj, testing, camOurs, posesTab;
    private String angle;
    private int sel = -1;

    public FaceMaskRoom(Room room) {
        this.room = room;
    }

    public boolean isOpen() {
        return open && maskHead() != null;
    }

    public FaceMaskLayer layer() {
        return layer;
    }

    Room room() {
        return room;
    }

    /** Test is on: your face drives the head (the room runs the face camera in Set up meanwhile). */
    public boolean testing() {
        return open && testing;
    }

    /** While a pose is open in Set up, the head shows it at See it at (the lanes for the still frame), else null. */
    public java.util.Map<String, Object> stillLanes() {
        return isOpen() && posesTab && !testing ? poses.stillLanes() : null;
    }

    /** The card's section, or null when the character has no turning head. */
    public FaceMaskSection section() {
        return maskHead() == null ? null : new FaceMaskSection(room.context(), this);
    }

    /** Picture sizes as drawn now (Snap to parts and the fallback fit measure the drawings with them). */
    public MaskModel.Sizes sizes() {
        Pics p = room.pics();
        return img -> p != null && img != null && p.has(img) ? new double[]{p.w(img), p.h(img)} : null;
    }

    // ── FaceMaskSection.Host ──

    @Override
    public JSONObject maskHead() {
        CharacterDoc d = room.doc();
        return d == null ? null : MaskBend.headSet(d.json.optJSONObject("root"));
    }

    @Override
    public boolean maskOpen() {
        return isOpen();
    }

    @Override
    public void setMaskOpen(boolean on) {
        JSONObject set = maskHead();
        if (set == null) {
            room.say(room.context().getString(com.fadcam.R.string.face_mask_no_head));
            return;
        }
        if (on) {
            if (!MaskModel.has(set)) room.apply(com.fadcam.R.string.avatar_step_mask_on, MaskModel::create);
            set = maskHead();
            List<JSONObject> kids = MaskModel.angles(set);
            if (kids.isEmpty()) return;
            String rest = set.optJSONObject("pick") == null ? null : set.optJSONObject("pick").optString("rest", null);
            angle = kids.get(0).optString("id");
            for (JSONObject k : kids) if (k.optString("id").equals(rest)) angle = rest;
            sel = -1;
            adding = false;
            posesTab = false;
            poses.reset();
            open = true;
            room.force(set.optString("id"), angle);
        } else close();
        room.refresh();
    }

    /** Leave the mask screen (the head turns normally again; Test stops). */
    public void close() {
        if (!open) return;
        stopTest();
        poses.reset();
        open = false;
        adding = false;
        adj = false;
        sel = -1;
        JSONObject set = maskHead();
        if (set != null) room.force(set.optString("id"), null);
    }

    @Override
    public String maskAngle() {
        return angle;
    }

    @Override
    public void maskGoTo(String angleId) {
        angle = angleId;
        sel = -1;
        adding = false;
        JSONObject set = maskHead();
        if (set != null && !testing) room.force(set.optString("id"), angle);
        room.refresh();
    }

    @Override
    public int maskSel() {
        return sel;
    }

    @Override
    public boolean maskAll() {
        return all;
    }

    @Override
    public void setMaskAll(boolean on) {
        all = on;
        room.refresh();
    }

    @Override
    public boolean maskAdding() {
        return adding;
    }

    @Override
    public void setMaskAdding(boolean on) {
        adding = on;
        room.refresh();
    }

    @Override
    public void maskSnap() {
        final int[] n = {0};
        final String a = angle;
        room.apply(com.fadcam.R.string.avatar_step_mask_snap, (s, sz) -> n[0] = MaskModel.snapAngle(s, a, sz));
        Context c = room.context();
        room.say(n[0] > 0 ? c.getString(com.fadcam.R.string.face_mask_snapped, n[0]) : c.getString(com.fadcam.R.string.face_mask_none_named));
    }

    @Override
    public void maskFollow(int i) {
        final String a = angle;
        room.apply(com.fadcam.R.string.avatar_step_mask_follow, (s, sz) -> MaskModel.follow(s, a, i, sz));
    }

    @Override
    public void maskHide(int i, String state) {
        final String a = angle;
        room.apply(com.fadcam.R.string.avatar_step_mask_hide, (s, sz) -> MaskModel.hide(s, a, i, state, sz));
    }

    @Override
    public void maskRemovePoint(int i) {
        sel = -1;
        room.apply(com.fadcam.R.string.avatar_step_mask_remove_point, (s, sz) -> MaskModel.removePoint(s, i, sz));
    }

    @Override
    public void maskOk(boolean on) {
        final String a = angle;
        room.apply(com.fadcam.R.string.avatar_step_mask_ok, (s, sz) -> MaskModel.setOk(s, a, on));
    }

    @Override
    public void maskReset() {
        final String a = angle;
        sel = -1;
        room.apply(com.fadcam.R.string.avatar_step_mask_reset, (s, sz) -> MaskModel.resetAngle(s, a, sz));
    }

    @Override
    public boolean maskTesting() {
        return testing();
    }

    /** Test (the pilot's {@code ms.test}): the camera on if it was off, the head let go so it turns with you; Stop puts it back. */
    @Override
    public void setMaskTesting(boolean on) {
        if (on == testing || !isOpen()) return;
        if (on) {
            testing = true;
            camOurs = !room.cameraOn();
            if (camOurs) {
                room.camera(true);
                room.say(room.context().getString(com.fadcam.R.string.face_mask_neutral));
            }
            room.force(maskHead().optString("id"), null);
        } else stopTest();
        room.refresh();
    }

    private void stopTest() {
        if (!testing) return;
        testing = false;
        if (camOurs) room.camera(false);
        camOurs = false;
        JSONObject set = maskHead();
        if (set != null && open) room.force(set.optString("id"), angle);
    }

    @Override
    public boolean maskPoses() {
        return posesTab;
    }

    @Override
    public void setMaskPoses(boolean on) {
        if (on == posesTab) return;
        posesTab = on;
        sel = -1;
        adding = false;
        if (on) poses.opened();
        else poses.reset();
        room.refresh();
    }

    @Override
    public FacePosesSection.Host poses() {
        return poses;
    }

    @Override
    public String maskPoseOpen() {
        return posesTab ? poses.pose() : null;
    }

    @Override
    public boolean maskAdj() {
        return adj;
    }

    @Override
    public void setMaskAdj(boolean on) {
        adj = on;
        room.refresh();
    }

    @Override
    public MaskModel.Angle maskSolved() {
        JSONObject set = maskHead();
        return set == null || angle == null ? null : MaskModel.solve(set, sizes()).angles.get(angle);
    }

    @Override
    public void maskTurn(double[] t) {
        final String a = angle;
        room.apply(t == null ? com.fadcam.R.string.avatar_step_mask_turn_worked : com.fadcam.R.string.avatar_step_mask_turn, (s, sz) -> MaskModel.setTurn(s, a, t, sz));
    }

    @Override
    public void maskRename(int i, String name) {
        if (name == null || name.isEmpty()) return;
        room.apply(com.fadcam.R.string.avatar_step_mask_rename, (s, sz) -> MaskModel.rename(s, i, name));
    }

    @Override
    public void maskHandle(int i, boolean on) {
        room.apply(com.fadcam.R.string.avatar_step_mask_handle, (s, sz) -> MaskModel.setHandle(s, i, on));
    }

    @Override
    public void maskTakeOff() {
        close();
        room.apply(com.fadcam.R.string.avatar_step_mask_off, (s, sz) -> MaskModel.remove(s));
    }

    // ── FaceMaskLayer.Host ──

    @Override
    public CharacterDoc doc() {
        return room.doc();
    }

    @Override
    public double[] matrix(String id) {
        return room.matrix(id);
    }

    @Override
    public void maskPick(int i) {
        sel = i;
        room.refresh();
    }

    @Override
    public boolean maskPosing() {
        return maskPoseOpen() != null;
    }

    @Override
    public double[] maskPoseOffset(int i) {
        return maskPosing() ? poses.offset(i) : null;
    }

    @Override
    public void maskPlace(int i, double x, double y) {
        final String a = angle;
        sel = i;
        if (maskPosing()) {                                     // posing: the point's move in this pose, at full strength
            poses.move(i, x, y);
            return;
        }
        room.apply(com.fadcam.R.string.avatar_step_mask_place, (s, sz) -> MaskModel.place(s, a, i, x, y, sz));
    }

    @Override
    public void maskAddAt(double x, double y) {
        final String a = angle;
        final int[] made = {-1};
        adding = false;
        room.apply(com.fadcam.R.string.avatar_step_mask_add, (s, sz) -> made[0] = MaskModel.addPoint(s, a, x, y, null, sz));
        sel = made[0];
        room.refresh();
    }
}
