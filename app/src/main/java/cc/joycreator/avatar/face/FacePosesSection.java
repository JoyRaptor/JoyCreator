package cc.joycreator.avatar.face;

import android.content.Context;
import android.widget.LinearLayout;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * The face mask's Poses panel (FACE-2; the pilot's {@code al-mask-screen.js} {@code posesPanel} and {@code posePanel}): the list of
 * poses (Open, Add your own, Directly), then one pose: its name, <b>Make the face</b> (count three at the camera, keep your face's
 * points), <b>Pose him</b> (drag his points on the drawing shown; Start from your face, Clear here, See it at), Swap a drawing, and
 * Remove this pose (your own ones). The model is {@link MaskPoses}; every change is one named undo step (the host makes them).
 */
final class FacePosesSection extends LinearLayout {

    interface Host {
        JSONObject head();

        String angle();

        /** The drawing of the head shown now (its parts may swap), or null. */
        JSONObject kid();

        /** The pose open, or null (the list). */
        String pose();

        void openPose(String id);

        double see();

        /** See it at: how strong the open pose shows (a view, no undo step). */
        void setSee(double v);

        void addPose();

        void removePose(String id);

        void renamePose(String id, String name);

        /** Make the face: three, two, one, then keep your face's points. */
        void capture();

        /** The count while capturing (3, 2, 1), or 0. */
        int capturing();

        void guess();

        void clearHere();

        void swap(String setId, String kidId);

        void setDirect(double v);
    }

    /** The usual five stay (the pilot keeps them: only your own poses can be removed). */
    static boolean usual(String id) {
        for (String[] d : MaskPoses.DEFAULTS) if (d[0].equals(id)) return true;
        return false;
    }

    private final Host host;

    FacePosesSection(Context c, Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        JSONObject set = host.head();
        if (set == null) return;
        JSONObject p = host.pose() == null ? null : MaskPoses.get(set, host.pose());
        if (p != null) pose(set, p);
        else list(set);
    }

    private void list(JSONObject set) {
        Context c = getContext();
        addView(FaceKit.body(c, c.getString(R.string.face_poses_intro)));
        JSONArray l = MaskPoses.list(set);
        for (int i = 0; i < l.length(); i++) {
            JSONObject p = l.optJSONObject(i);
            String id = p.optString("id"), name = p.optString("name");
            JSONObject at = p.optJSONObject("at");
            int on = 0;
            for (String a : MaskModel.keys(at)) if (at.optJSONObject(a) != null && at.optJSONObject(a).length() > 0) on++;
            String said = c.getString(p.optJSONObject("face") != null ? R.string.face_poses_face_kept : R.string.face_poses_face_not) + " · "
                    + (on > 0 ? c.getResources().getQuantityString(R.plurals.face_poses_posed_on, on, on) : c.getString(R.string.face_poses_not_posed));
            addView(FaceKit.label(c, name + " · " + said));
            LinearLayout r = FaceKit.row(c);
            r.addView(FaceKit.chip(c, c.getString(R.string.face_poses_open, name), false, c.getString(R.string.face_poses_hover_open, name), v -> host.openPose(id)));
            addView(FaceKit.scroll(r));
        }
        LinearLayout r = FaceKit.row(c);
        r.addView(FaceKit.chip(c, c.getString(R.string.face_poses_add), false, c.getString(R.string.face_poses_hover_add), v -> host.addPose()));
        addView(FaceKit.scroll(r));
        JSONObject f = set.optJSONObject("face");
        double dg = f == null || !f.has("direct") || f.isNull("direct") ? 1 : f.optDouble("direct", 1);
        addView(FaceKit.slider(c, c.getString(R.string.face_poses_direct), dg, 0, 1, 0.05, c.getString(R.string.face_poses_hover_direct),
                v -> Math.round(v * 100) + "%", null, host::setDirect));
    }

    private void pose(JSONObject set, JSONObject p) {
        Context c = getContext();
        String id = p.optString("id"), a = host.angle(), st = MaskPoses.statusOn(set, id, a);
        JSONObject kid = host.kid();
        String kidName = kid == null ? "" : kid.optString("name", "").isEmpty() ? kid.optString("id") : kid.optString("name");

        LinearLayout top = FaceKit.row(c);
        top.addView(FaceKit.chip(c, c.getString(R.string.face_poses_all), false, c.getString(R.string.face_poses_hover_all), v -> host.openPose(null)));
        top.addView(FaceKit.chip(c, c.getString(R.string.face_poses_rename), false, c.getString(R.string.face_poses_hover_rename),
                v -> FaceKit.askName(c, R.string.face_poses_rename_title, p.optString("name"), s -> host.renamePose(id, s))));
        addView(FaceKit.scroll(top));
        addView(FaceKit.label(c, p.optString("name")));

        // 1 · Make the face
        boolean made = p.optJSONObject("face") != null;
        addView(FaceKit.heading(c, c.getString(made ? R.string.face_poses_made : R.string.face_poses_make)));
        addView(FaceKit.body(c, c.getString(R.string.face_poses_make_note, p.optString("cue"))));
        int n = host.capturing();
        LinearLayout cap = FaceKit.row(c);
        cap.addView(FaceKit.chip(c, n > 0 ? c.getString(R.string.face_poses_hold, n) : c.getString(made ? R.string.face_poses_again : R.string.face_poses_capture),
                n > 0, c.getString(R.string.face_poses_hover_capture), v -> host.capture()));
        addView(FaceKit.scroll(cap));

        // 2 · Pose him
        addView(FaceKit.heading(c, kidName.isEmpty() ? c.getString(R.string.face_poses_pose) : c.getString(R.string.face_poses_pose_on, kidName)));
        int stWords = "you".equals(st) ? R.string.face_poses_st_you : "carried".equals(st) ? R.string.face_poses_st_carried : R.string.face_poses_st_none;
        addView(FaceKit.body(c, c.getString(R.string.face_poses_pose_note, p.optString("idea"), c.getString(stWords))));
        LinearLayout acts = FaceKit.row(c);
        if (made) acts.addView(FaceKit.chip(c, c.getString(R.string.face_poses_from_face), false, c.getString(R.string.face_poses_hover_from_face), v -> host.guess()));
        if ("you".equals(st)) acts.addView(FaceKit.chip(c, c.getString(R.string.face_poses_clear), false, c.getString(R.string.face_poses_hover_clear), v -> host.clearHere()));
        if (acts.getChildCount() > 0) addView(FaceKit.scroll(acts));
        addView(FaceKit.slider(c, c.getString(R.string.face_poses_see), host.see(), 0, 1, 0.05, c.getString(R.string.face_poses_hover_see),
                v -> Math.round(v * 100) + "%", host::setSee, null));

        // Swap a drawing (optional)
        List<JSONObject> parts = kid == null ? java.util.Collections.emptyList() : MaskPoses.swappable(kid);
        if (!parts.isEmpty()) {
            addView(FaceKit.heading(c, c.getString(R.string.face_poses_swap)));
            addView(FaceKit.body(c, c.getString(R.string.face_poses_swap_note)));
            JSONObject sw = p.optJSONObject("swap"), cur = sw == null ? null : sw.optJSONObject(a);
            for (JSONObject sp : parts) {
                String sid = sp.optString("id"), now = cur == null ? null : cur.optString(sid, null);
                addView(FaceKit.label(c, sp.optString("name", "").isEmpty() ? c.getString(R.string.face_poses_part) : sp.optString("name")));
                LinearLayout r = FaceKit.row(c);
                r.addView(FaceKit.chip(c, c.getString(R.string.face_poses_as_painted), now == null, c.getString(R.string.face_poses_hover_as_painted),
                        v -> { if (now != null) host.swap(sid, null); }));
                JSONArray ks = sp.optJSONArray("kids");
                for (int i = 0; ks != null && i < ks.length(); i++) {
                    JSONObject k2 = ks.optJSONObject(i);
                    if (k2 == null) continue;
                    String kid2 = k2.optString("id"), nm = MaskPoses.nameOrShape(k2);
                    r.addView(FaceKit.chip(c, nm.isEmpty() ? c.getString(R.string.face_poses_drawing) : nm, kid2.equals(now), c.getString(R.string.face_poses_hover_swap),
                            v -> { if (!kid2.equals(now)) host.swap(sid, kid2); }));
                }
                addView(FaceKit.scroll(r));
            }
        }

        if (!usual(id)) {
            LinearLayout r = FaceKit.row(c);
            r.addView(FaceKit.chip(c, c.getString(R.string.face_poses_remove), false, c.getString(R.string.face_poses_hover_remove), v -> host.removePose(id)));
            addView(FaceKit.scroll(r));
        }
    }
}
