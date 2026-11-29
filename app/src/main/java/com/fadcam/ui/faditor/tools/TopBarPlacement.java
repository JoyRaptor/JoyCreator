package com.fadcam.ui.faditor.tools;

import android.app.Activity;
import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.fadcam.R;

/**
 * UI-TOPBAR: moves Studio's five top-bar controls into the play row, and back (owner picks A4 B1 C4 D1 E1, direction 4).
 *
 * <p>The SAME views move (same ids, same click handlers): Back, the pin and the title go to the start of the play row,
 * Export and Joybot to its end. The top bar stays in the layout as an empty spacer, so the status-bar inset it already
 * absorbs (fitsSystemWindows) is still absorbed and everything under it is unchanged; its 56 dp floor is lifted while
 * it is empty, which is the height the picture and timeline get back. {@link TopBarRule} decides when.</p>
 *
 * <p>Idempotent and live: call it again on a rotation or window change; nothing is rebuilt and nothing is lost.</p>
 */
public final class TopBarPlacement {
    private final Activity a;
    private LinearLayout lead;
    private LinearLayout tail;
    private boolean inRow;
    private int barMinHeight = -1;
    private final ViewGroup.LayoutParams[] saved = new ViewGroup.LayoutParams[5];
    /** The five views themselves: once removed from the screen they cannot be found by id, so they are held here. */
    private final View[] moved = new View[5];

    private static final int[] IDS = {R.id.btn_close, R.id.btn_asset_browser, R.id.editor_title, R.id.btn_export, R.id.btn_ai_assistant};

    public TopBarPlacement(Activity activity) { this.a = activity; }

    public boolean isInPlayRow() { return inRow; }

    /** Bring the placement in line with the current window. */
    public void apply() {
        Configuration c = a.getResources().getConfiguration();
        boolean portrait = c.orientation == Configuration.ORIENTATION_PORTRAIT;
        boolean want = TopBarRule.inPlayRow(c.smallestScreenWidthDp, portrait);
        if (want) moveToRow(c.screenWidthDp); else moveBack();
    }

    private void moveToRow(int widthDp) {
        View time = a.findViewById(R.id.time_current);
        View timeTotal = a.findViewById(R.id.time_total);
        View bar = a.findViewById(R.id.editor_top_bar);
        if (time == null || timeTotal == null || bar == null || !(time.getParent() instanceof RelativeLayout)) return;
        RelativeLayout row = (RelativeLayout) time.getParent();
        float d = a.getResources().getDisplayMetrics().density;
        if (lead == null) {
            lead = new LinearLayout(a);
            tail = new LinearLayout(a);
            lead.setOrientation(LinearLayout.HORIZONTAL);
            tail.setOrientation(LinearLayout.HORIZONTAL);
            lead.setId(View.generateViewId());
            tail.setId(View.generateViewId());
            lead.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            tail.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        }
        if (!inRow) {
            for (int i = 0; i < IDS.length; i++) {
                View v = a.findViewById(IDS[i]);
                moved[i] = v;
                if (v != null) saved[i] = v.getLayoutParams();
            }
            if (barMinHeight < 0) barMinHeight = bar.getMinimumHeight();
            for (int i = 0; i < 3; i++) put(lead, IDS[i], d);
            for (int i = 3; i < 5; i++) put(tail, IDS[i], d);
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.addRule(RelativeLayout.ALIGN_PARENT_START);
            lp.addRule(RelativeLayout.CENTER_VERTICAL);
            row.addView(lead, lp);
            RelativeLayout.LayoutParams tp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.addRule(RelativeLayout.ALIGN_PARENT_END);
            tp.addRule(RelativeLayout.CENTER_VERTICAL);
            row.addView(tail, tp);
            // the time readouts step in from the ends
            RelativeLayout.LayoutParams t1 = (RelativeLayout.LayoutParams) time.getLayoutParams();
            t1.removeRule(RelativeLayout.ALIGN_PARENT_START);
            t1.addRule(RelativeLayout.END_OF, lead.getId());
            t1.setMarginStart(Math.round(10 * d));      // a gap between the title and the time
            time.setLayoutParams(t1);
            RelativeLayout.LayoutParams t2 = (RelativeLayout.LayoutParams) timeTotal.getLayoutParams();
            t2.removeRule(RelativeLayout.ALIGN_PARENT_END);
            t2.addRule(RelativeLayout.START_OF, tail.getId());
            t2.setMarginEnd(Math.round(6 * d));
            timeTotal.setLayoutParams(t2);
            bar.setMinimumHeight(0);
            // The emptied bar still kept the status-bar strip (fitsSystemWindows padding): remove it entirely.
            bar.setVisibility(View.GONE);
            inRow = true;
        }
        TextView title = a.findViewById(R.id.editor_title);
        if (title != null) {
            title.setMaxWidth(Math.round(TopBarRule.titleMaxDp(widthDp) * d));
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        }
        bar.requestLayout();
    }

    private void moveBack() {
        if (!inRow) return;
        View bar = a.findViewById(R.id.editor_top_bar);
        View time = a.findViewById(R.id.time_current);
        View timeTotal = a.findViewById(R.id.time_total);
        if (bar instanceof ViewGroup && lead != null && tail != null) {
            ViewGroup b = (ViewGroup) bar;
            lead.removeAllViews();
            tail.removeAllViews();
            for (int i = 0; i < IDS.length; i++) {
                View v = moved[i];
                if (v == null) continue;
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
                if (saved[i] != null) v.setLayoutParams(saved[i]);
                b.addView(v);
            }
            if (lead.getParent() instanceof ViewGroup) ((ViewGroup) lead.getParent()).removeView(lead);
            if (tail.getParent() instanceof ViewGroup) ((ViewGroup) tail.getParent()).removeView(tail);
            TextView title = moved[2] instanceof TextView ? (TextView) moved[2] : null;
            if (title != null) {
                title.setMaxWidth(Integer.MAX_VALUE);
                title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
                title.setGravity(Gravity.CENTER);
            }
            if (time != null && time.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams t1 = (RelativeLayout.LayoutParams) time.getLayoutParams();
                t1.removeRule(RelativeLayout.END_OF);
                t1.addRule(RelativeLayout.ALIGN_PARENT_START);
                t1.setMarginStart(0);
                time.setLayoutParams(t1);
            }
            if (timeTotal != null && timeTotal.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams t2 = (RelativeLayout.LayoutParams) timeTotal.getLayoutParams();
                t2.removeRule(RelativeLayout.START_OF);
                t2.addRule(RelativeLayout.ALIGN_PARENT_END);
                t2.setMarginEnd(0);
                timeTotal.setLayoutParams(t2);
            }
            if (barMinHeight >= 0) bar.setMinimumHeight(barMinHeight);
            bar.setVisibility(View.VISIBLE);
            bar.requestLayout();
        }
        inRow = false;
    }

    private void put(LinearLayout into, int id, float d) {
        View v = a.findViewById(id);
        if (v == null) return;
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        boolean title = id == R.id.editor_title;
        int w = title ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round((id == R.id.btn_close ? 44 : 40) * d);
        int h = title ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round((id == R.id.btn_close ? 44 : 40) * d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        if (title) { lp.setMarginStart(Math.round(4 * d)); lp.setMarginEnd(Math.round(4 * d)); }
        into.addView(v, lp);
    }
}
