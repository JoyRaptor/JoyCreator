package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The row on the picture, at the foot of the stage (the pilot's stages.bar, al-stages.js; lane F, checklist 28 and 29).
 * <ul>
 *   <li><b>Arrange</b>: the stance this fit is for, as the pilot's frosted switch: Standing, each stance, and a plus for a new
 *       one, each with a little picture of the character in it ({@link StanceThumbs}).</li>
 *   <li><b>Motion</b>: Back to Arrange and Hold this pose as frosted pills, then the same row alive: it lights the stance the
 *       character is in right now, and a tap sends it there (Standing gets it up). Only stances with a button are listed.</li>
 * </ul>
 * Set up and Perform show nothing here. The room puts this at the bottom of the stage and fits the character above it.
 */
public final class StageFoot {

    public interface Host {
        int stageIndex();

        CharacterDoc doc();

        /** Arrange: the stance being worked on (its id), or null for Standing. */
        String poseEditing();

        void editStance(String idOrNull);

        void addStance();

        /** Motion: is this stance's button down now? */
        boolean stanceOn(String trig);

        /** Motion: into this stance (its button down, the others up); null stands it up. */
        void sendToStance(String idOrNull);

        void backToArrange();

        void holdThisPose();
    }

    /** The pilot's .seg.poses button: 32 tall, 13 to each side, the picture 26 and pulled 8 to the left. */
    static final int SEG_H_DP = 32, SEG_PAD_DP = 13, PIC_DP = 26;

    private final Context c;
    private final Host host;
    private final float dp;
    private final LinearLayout root;
    private final StanceThumbs thumbs = new StanceThumbs();
    private final java.util.List<TextView> liveRow = new java.util.ArrayList<>();
    private final java.util.List<String> liveTrig = new java.util.ArrayList<>();
    private String shownSig;

    public StageFoot(Context c, Host host) {
        this.c = c;
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
    }

    public View view() {
        return root;
    }

    /** Builds the row again when the stage, the stances or the one in hand changed; cheap to call often. */
    public void refresh() {
        CharacterDoc d = host.doc();
        int st = host.stageIndex();
        JSONArray poses = d == null ? null : d.json.optJSONArray("poses");
        String sig = st + "|" + (d == null ? 0 : System.identityHashCode(d)) + "|" + host.poseEditing();   // (every edit is a new doc)
        if (sig.equals(shownSig)) {
            relight();
            return;
        }
        shownSig = sig;
        root.removeAllViews();
        liveRow.clear();
        liveTrig.clear();
        if (d == null || (st != 1 && st != 2)) {
            root.setVisibility(View.GONE);
            return;
        }
        root.setVisibility(View.VISIBLE);
        if (st == 2) {
            LinearLayout pills = new LinearLayout(c);
            pills.addView(pill(c.getString(R.string.avatar_back_to_arrange), R.drawable.av_ic_back, c.getString(R.string.avatar_hover_back_to_arrange), v -> host.backToArrange()));
            View hold = pill(c.getString(R.string.avatar_hold_this_pose), R.drawable.av_ic_pin, c.getString(R.string.avatar_hover_hold_this_pose), v -> host.holdThisPose());
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hl.leftMargin = px(8);
            pills.addView(hold, hl);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.bottomMargin = px(8);
            root.addView(pills, pl);
        }
        LinearLayout seg = new LinearLayout(c);
        seg.setPadding(px(2), px(2), px(2), px(2));
        seg.setBackground(veil(999));
        String editing = host.poseEditing();
        if (st == 1) {
            seg.addView(stance(d, null, c.getString(R.string.avatar_stance_standing), editing == null,
                    c.getString(R.string.avatar_hover_fit_standing), v -> host.editStance(null)));
            for (int i = 0; poses != null && i < poses.length(); i++) {
                JSONObject p = poses.optJSONObject(i);
                if (p == null) continue;
                final String id = p.optString("id"), name = p.optString("name", id);
                seg.addView(stance(d, p, name, id.equals(editing), c.getString(R.string.avatar_hover_fit_stance, name), v -> host.editStance(id)));
            }
            android.widget.ImageView add = new android.widget.ImageView(c);   // (the pilot's plus, lane D's drawable)
            add.setImageResource(R.drawable.av_ic_plus);
            add.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            add.setPadding(px(9), px(8), px(9), px(8));
            label(add, c.getString(R.string.avatar_hover_add_stance_stage));
            SheetKit.press(add);
            add.setOnClickListener(v -> host.addStance());
            seg.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(SEG_H_DP)));
        } else {
            boolean any = false;
            for (int i = 0; poses != null && i < poses.length(); i++) if (!poses.optJSONObject(i).optString("trig").isEmpty()) any = true;
            if (!any) {                                          // (no stance has a button: nothing to send it into)
                if (root.getChildCount() == 0) root.setVisibility(View.GONE);
                return;
            }
            TextView stand = stance(d, null, c.getString(R.string.avatar_stance_standing), false, c.getString(R.string.avatar_hover_stand_up), v -> host.sendToStance(null));
            seg.addView(stand);
            liveRow.add(stand);
            liveTrig.add(null);
            for (int i = 0; i < poses.length(); i++) {
                JSONObject p = poses.optJSONObject(i);
                if (p == null || p.optString("trig").isEmpty()) continue;
                final String id = p.optString("id"), name = p.optString("name", id);
                TextView b = stance(d, p, name, false, c.getString(R.string.avatar_hover_go_into_stance, name), v -> host.sendToStance(id));
                seg.addView(b);
                liveRow.add(b);
                liveTrig.add(p.optString("trig"));
            }
            relight();
        }
        HorizontalScrollView sc = new HorizontalScrollView(c);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.addView(seg);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Motion: the stance it is in now is lit (it may change by itself, pushed low onto all fours). */
    private void relight() {
        if (liveRow.isEmpty()) return;
        int on = 0;
        for (int i = 1; i < liveTrig.size(); i++) if (host.stanceOn(liveTrig.get(i))) on = i;
        for (int i = 0; i < liveRow.size(); i++) paint(liveRow.get(i), i == on);
    }

    private TextView stance(CharacterDoc d, JSONObject pose, String name, boolean on, String hover, View.OnClickListener tap) {
        TextView t = new TextView(c);
        t.setText(name);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.SEMIBOLD);
        Bitmap pic = thumbs.of(d, pose, px(PIC_DP) * 2);
        if (pic != null) {
            android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(c.getResources(), pic);
            bd.setBounds(0, 0, px(PIC_DP), px(PIC_DP));
            t.setCompoundDrawables(bd, null, null, null);
            t.setCompoundDrawablePadding(px(5));
        }
        t.setPadding(px(pic != null ? SEG_PAD_DP - 8 : SEG_PAD_DP), 0, px(SEG_PAD_DP), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(SEG_H_DP)));
        label(t, hover);
        SheetKit.press(t);
        t.setOnClickListener(tap);
        paint(t, on);
        return t;
    }

    /** On = solid cyan with the words cut out (house rule); off = the ink on the frosted switch. */
    private void paint(TextView t, boolean on) {
        if (Boolean.valueOf(on).equals(t.getTag())) return;     // item 43: relit every frame; only a change repaints
        t.setTag(on);
        t.setSelected(on);
        t.setTextColor(on ? Studio.GROUND : Studio.INK);
        if (on) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Studio.ARMED);
            g.setCornerRadius(px(999));
            t.setBackground(g);
        } else t.setBackground(null);
    }

    /** A frosted pill with an icon (the pilot's ui.chip with cls veil). */
    private View pill(String text, int iconId, String hover, View.OnClickListener tap) {
        LinearLayout p = new LinearLayout(c);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(px(12), 0, px(14), 0);
        p.setBackground(veil(999));
        p.setMinimumHeight(px(RoomLook.CHIP_H_DP + 4));
        android.widget.ImageView ic = new android.widget.ImageView(c);   // (the pilot's icon set, lane D's drawables)
        ic.setImageResource(iconId);
        p.addView(ic, new LinearLayout.LayoutParams(px(RoomChip.ICON_DP), px(RoomChip.ICON_DP)));
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTextColor(Studio.INK);
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.SEMIBOLD);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.leftMargin = px(6);
        p.addView(t, tl);
        label(p, hover);
        SheetKit.press(p);
        p.setOnClickListener(tap);
        return p;
    }

    /** The stage tools' frosted ground: panel grey at 55% with a faint white rim (as the room's own stage buttons). */
    private GradientDrawable veil(int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor((0x8C << 24) | (Studio.SURFACE & 0xFFFFFF));
        g.setStroke(Math.max(1, px(1)), 0x0FFFFFFF);
        g.setCornerRadius(px(radiusDp));
        return g;
    }

    private static void label(View v, String s) {
        TooltipCompat.setTooltipText(v, s);
        v.setContentDescription(s);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
