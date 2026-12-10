package cc.joycreator.avatar.face;

import android.content.Context;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The face mask on the head's card (FACE-2; the pilot's {@code al-mask-screen.js} panel, the owner's design of 11-22): a chip puts
 * the mask on and opens it; Test (your face drives the head) and the Mask / Poses tabs; the strip shows every drawing of the head
 * with its real turn (placed by you: lit); then Snap to parts, Show all points, Add a point; the picked point's Rename, Follow the
 * mask, Hidden / Not here / Shown and A big handle; How this drawing is turned (Adjust); Looks right, Start this drawing again,
 * Take the mask off. The Poses tab is {@link FacePosesSection}. The model is {@link MaskModel}; every change is one named undo step (the room makes them).
 */
public final class FaceMaskSection extends LinearLayout {

    public interface Host {
        /** The turning head (the set that wears the mask), or null. */
        JSONObject maskHead();

        boolean maskOpen();

        void setMaskOpen(boolean on);

        String maskAngle();

        void maskGoTo(String angleId);

        int maskSel();

        boolean maskAll();

        void setMaskAll(boolean on);

        boolean maskAdding();

        void setMaskAdding(boolean on);

        void maskSnap();

        void maskFollow(int i);

        void maskHide(int i, String state);

        void maskRemovePoint(int i);

        void maskOk(boolean on);

        void maskReset();

        void maskTakeOff();

        boolean maskTesting();

        void setMaskTesting(boolean on);

        /** The Poses tab is shown (else the Mask tab). */
        boolean maskPoses();

        void setMaskPoses(boolean on);

        FacePosesSection.Host poses();

        /** The pose open on the Poses tab, or null. */
        String maskPoseOpen();

        boolean maskAdj();

        void setMaskAdj(boolean on);

        /** The drawing shown, as worked out now (its real turn, how sure), or null. */
        MaskModel.Angle maskSolved();

        /** Adjust: this drawing's real turn {across, up}, or null to work it out from the points again. */
        void maskTurn(double[] t);

        void maskRename(int i, String name);

        void maskHandle(int i, boolean on);
    }

    private final Host host;

    public FaceMaskSection(Context c, Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        build();
    }

    public void build() {
        Context c = getContext();
        removeAllViews();
        JSONObject set = host.maskHead();
        if (set == null) return;
        boolean has = MaskModel.has(set), open = host.maskOpen();
        addView(chip(c.getString(has ? R.string.face_mask : R.string.face_mask_put_on), open, c.getString(R.string.face_mask_hover), v -> host.setMaskOpen(!open)));
        if (!open || !has) {
            addView(body(c.getString(has ? R.string.face_mask_note_on : R.string.face_mask_note_off)));
            return;
        }
        String a = host.maskAngle();
        JSONObject f = MaskModel.data(set), fit = f.optJSONObject("fit");
        boolean testing = host.maskTesting(), posesTab = host.maskPoses();
        String pose = host.maskPoseOpen();
        LinearLayout head = row();
        head.addView(chip(c.getString(testing ? R.string.face_mask_stop : R.string.face_mask_test), testing,
                c.getString(testing ? R.string.face_mask_hover_stop : R.string.face_mask_hover_test), v -> host.setMaskTesting(!testing)));
        head.addView(chip(c.getString(R.string.face_mask_tab_mask), !posesTab, c.getString(R.string.face_mask_hover_tab_mask), v -> host.setMaskPoses(false)));
        head.addView(chip(c.getString(R.string.face_mask_tab_poses), posesTab, c.getString(R.string.face_mask_hover_tab_poses), v -> host.setMaskPoses(true)));
        addView(scroll(head));
        if (testing) addView(body(c.getString(R.string.face_mask_testing)));
        else if (!posesTab) addView(body(c.getString(host.maskAdding() ? R.string.face_mask_hint_adding : R.string.face_mask_hint)));

        // the strip: every drawing of the head, with its real turn
        LinearLayout strip = row();
        for (JSONObject k : MaskModel.angles(set)) {
            String id = k.optString("id");
            JSONArray t = fit == null ? null : fit.optJSONArray(id);
            String turn = t == null ? "" : MaskModel.turnWords(new double[]{t.optDouble(0), t.optDouble(1)}, false);
            String name = k.optString("name", "").isEmpty() ? id : k.optString("name");
            JSONArray mine = f.optJSONObject("mine").optJSONArray(id);
            boolean you = pose != null ? "you".equals(MaskPoses.statusOn(set, pose, id)) : mine != null && mine.length() > 0;
            String label = name + (turn.isEmpty() ? "" : " · " + turn) + (you ? " ●" : "")
                    + (pose == null && f.optJSONObject("ok").optBoolean(id, false) ? " ✓" : "");
            strip.addView(chip(label, id.equals(a), c.getString(R.string.face_mask_hover_angle, name), v -> host.maskGoTo(id)));
        }
        addView(scroll(strip));
        if (posesTab) {
            addView(new FacePosesSection(c, host.poses()));
            return;
        }

        LinearLayout tools = row();
        tools.addView(chip(c.getString(R.string.face_mask_snap), false, c.getString(R.string.face_mask_hover_snap), v -> host.maskSnap()));
        tools.addView(chip(c.getString(R.string.face_mask_all), host.maskAll(), c.getString(R.string.face_mask_hover_all), v -> host.setMaskAll(!host.maskAll())));
        tools.addView(chip(c.getString(R.string.face_mask_add), host.maskAdding(), c.getString(R.string.face_mask_hover_add), v -> host.setMaskAdding(!host.maskAdding())));
        addView(scroll(tools));

        // the picked point
        int sel = host.maskSel();
        JSONObject mk = set.optJSONObject("marks") == null ? null : set.optJSONObject("marks").optJSONObject("");
        JSONObject p = mk == null || sel < 0 ? null : mk.optJSONArray("pts").optJSONObject(sel);
        if (p != null) {
            addView(label(p.optString("name", c.getString(R.string.face_mask_point, sel + 1))));
            String ptName = p.optString("name", "");
            JSONObject hid = f.optJSONObject("hid").optJSONObject(a);
            String said = hid == null || !hid.has(String.valueOf(sel)) ? null : hid.optString(String.valueOf(sel));
            LinearLayout pr = row();
            pr.addView(chip(c.getString(R.string.face_mask_rename), false, c.getString(R.string.face_mask_hover_rename),
                    v -> FaceKit.askName(c, R.string.face_mask_rename_title, ptName, s -> host.maskRename(sel, s))));
            if (MaskModel.isMine(set, a, sel))
                pr.addView(chip(c.getString(R.string.face_mask_follow), false, c.getString(R.string.face_mask_hover_follow), v -> host.maskFollow(sel)));
            pr.addView(chip(c.getString(R.string.face_mask_hidden), "behind".equals(said), c.getString(R.string.face_mask_hover_hidden),
                    v -> host.maskHide(sel, "behind".equals(said) ? null : "behind")));
            pr.addView(chip(c.getString(R.string.face_mask_not_here), "off".equals(said), c.getString(R.string.face_mask_hover_not_here),
                    v -> host.maskHide(sel, "off".equals(said) ? null : "off")));
            pr.addView(chip(c.getString(R.string.face_mask_shown), "here".equals(said), c.getString(R.string.face_mask_hover_shown),
                    v -> host.maskHide(sel, "here".equals(said) ? null : "here")));
            if (p.optBoolean("mask", false))
                pr.addView(chip(c.getString(R.string.face_mask_remove_point), false, c.getString(R.string.face_mask_hover_remove_point), v -> host.maskRemovePoint(sel)));
            addView(scroll(pr));
            addView(FaceKit.tick(c, c.getString(R.string.face_mask_handle), p.optBoolean("handle", false), c.getString(R.string.face_mask_hover_handle),
                    on -> host.maskHandle(sel, on)));
        }
        turnBox(set, a);

        LinearLayout end = row();
        boolean ok = f.optJSONObject("ok").optBoolean(a, false);
        end.addView(chip(c.getString(R.string.face_mask_ok), ok, c.getString(R.string.face_mask_hover_ok), v -> host.maskOk(!ok)));
        end.addView(chip(c.getString(R.string.face_mask_reset), false, c.getString(R.string.face_mask_hover_reset), v -> host.maskReset()));
        end.addView(chip(c.getString(R.string.face_mask_take_off), false, c.getString(R.string.face_mask_hover_take_off), v -> host.maskTakeOff()));
        addView(scroll(end));
    }

    /** How this drawing is turned (the pilot's turnBox): what it works out or what you said; Adjust opens two sliders. */
    private void turnBox(JSONObject set, String a) {
        Context c = getContext();
        MaskModel.Angle A = host.maskSolved();
        JSONObject tn = MaskModel.data(set).optJSONObject("turn");
        JSONArray said = tn == null ? null : tn.optJSONArray(a);
        double[] t = said != null ? new double[]{said.optDouble(0), said.optDouble(1)} : A == null ? new double[]{0, 0} : A.turn;
        addView(FaceKit.heading(c, c.getString(R.string.face_mask_turn_title)));
        String words = MaskModel.turnWords(t, true);
        addView(body((said != null ? c.getString(R.string.face_mask_turn_said, words) : A != null && A.sure ? c.getString(R.string.face_mask_turn_sure, words)
                : c.getString(R.string.face_mask_turn_rough, words)) + " " + c.getString(R.string.face_mask_turn_note)));
        LinearLayout r = row();
        boolean adj = host.maskAdj();
        r.addView(chip(c.getString(R.string.face_mask_adjust), adj, c.getString(R.string.face_mask_hover_adjust), v -> host.setMaskAdj(!adj)));
        if (said != null) r.addView(chip(c.getString(R.string.face_mask_worked), false, c.getString(R.string.face_mask_hover_worked), v -> host.maskTurn(null)));
        addView(scroll(r));
        if (!adj) return;
        long across = Math.round(t[0]), up = Math.round(t[1]);
        addView(FaceKit.slider(c, c.getString(R.string.face_mask_across), across, -90, 90, 1, c.getString(R.string.face_mask_hover_across),
                v -> MaskModel.turnWords(new double[]{v, 0}, false), null, v -> host.maskTurn(new double[]{v, up})));
        addView(FaceKit.slider(c, c.getString(R.string.face_mask_updown), up, -45, 45, 1, c.getString(R.string.face_mask_hover_updown),
                v -> Math.abs(v) < 1 ? c.getString(R.string.face_mask_level)
                        : c.getString(v > 0 ? R.string.face_mask_deg_up : R.string.face_mask_deg_down, (int) Math.round(Math.abs(v))),
                null, v -> host.maskTurn(new double[]{across, v})));
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(getContext());
        r.setOrientation(HORIZONTAL);
        return r;
    }

    private HorizontalScrollView scroll(LinearLayout r) {
        HorizontalScrollView hs = cc.joycreator.avatar.ui.RoomChip.fadeEdges(new HorizontalScrollView(getContext()));   // (fades at its edge, never a cut chip)
        hs.addView(r);
        return hs;
    }

    private TextView label(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Studio.INK_FAINT);
        t.setPadding(0, px(10), 0, px(2));
        return cc.joycreator.avatar.ui.RoomType.label(t);
    }

    private TextView body(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(com.fadcam.ui.faditor.SheetKit.DESC_SP);
        t.setTextColor(Studio.INK_DIM);
        t.setPadding(0, px(4), 0, px(6));
        return cc.joycreator.avatar.ui.RoomType.body(t);
    }

    /** ON = solid cyan with the label punched out; off = the zinc pill. */
    private TextView chip(String text, boolean on, String hover, View.OnClickListener tap) {
        TextView t = cc.joycreator.avatar.ui.RoomChip.make(getContext(), text, on, hover, tap);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
        lp.topMargin = px(4);
        lp.rightMargin = px(6);
        return t;
    }

    private int px(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
