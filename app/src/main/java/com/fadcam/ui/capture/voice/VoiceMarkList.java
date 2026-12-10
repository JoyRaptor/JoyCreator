package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * The saved view's bookmarks, two ways (the LIST / BOOKMARK toggle): BOOKMARK shows them as a
 * row of named pills, LIST as one row each with its time. A tap jumps there; a hold names or
 * removes it ({@link VoiceNameDialog}).
 */
final class VoiceMarkList extends FrameLayout {
    interface Actions {
        void jump(VoiceBookmark b);

        void rename(VoiceBookmark b);
    }

    private final HorizontalScrollView pillScroll;
    private final LinearLayout pills;
    private final ScrollView listScroll;
    private final LinearLayout rows;
    private final TextView empty;
    private Actions actions;
    private List<VoiceBookmark> shown = new ArrayList<>();
    private boolean listMode;

    VoiceMarkList(Context c) {
        super(c);
        int gap = VoiceUi.dp(c, 12);
        pills = new LinearLayout(c);
        pills.setGravity(Gravity.CENTER_VERTICAL);
        pills.setPadding(gap, 0, gap, 0);
        pillScroll = new HorizontalScrollView(c);
        pillScroll.setHorizontalScrollBarEnabled(false);
        pillScroll.addView(pills, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(pillScroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, VoiceUi.dp(c, 48), Gravity.TOP));
        rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        listScroll = new ScrollView(c);
        listScroll.addView(rows, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(listScroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        empty = new TextView(c);
        empty.setText(R.string.voice_play_no_marks);
        empty.setTextColor(Studio.INK_FAINT);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(gap, gap, gap, gap);
        addView(empty, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        setListMode(false);
    }

    void setActions(Actions a) { actions = a; }

    boolean listMode() { return listMode; }

    void setListMode(boolean list) {
        listMode = list;
        rebuild();
    }

    void show(List<VoiceBookmark> marks) {
        if (marks.equals(shown)) return;
        shown = marks;
        rebuild();
    }

    private void rebuild() {
        pills.removeAllViews();
        rows.removeAllViews();
        boolean none = shown.isEmpty();
        empty.setVisibility(none ? VISIBLE : GONE);
        pillScroll.setVisibility(!none && !listMode ? VISIBLE : GONE);
        listScroll.setVisibility(!none && listMode ? VISIBLE : GONE);
        for (VoiceBookmark b : shown) {
            if (listMode) rows.addView(row(b)); else pills.addView(pill(b));
        }
    }

    private View pill(VoiceBookmark b) {
        Context c = getContext();
        TextView t = VoiceUi.pill(c, R.string.voice_play_mark_tip);
        t.setText(b.name.isEmpty() ? VoiceRules.clock(b.atMs) : VoiceRules.clock(b.atMs) + "  " + b.name);
        t.setMaxWidth(VoiceUi.dp(c, 220));
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextColor(b.newAudio ? Studio.CAREFUL : Studio.INK);
        VoiceUi.label(t, t.getText() + ". " + c.getString(R.string.voice_play_mark_tip));
        wire(t, b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = VoiceUi.dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    private View row(VoiceBookmark b) {
        Context c = getContext();
        int gap = VoiceUi.dp(c, 12);
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(gap, gap, gap, gap);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Studio.RAISED);
        bg.setCornerRadius(VoiceUi.dp(c, 10));
        r.setBackground(bg);
        TextView time = new TextView(c);
        time.setText(VoiceRules.clock(b.atMs));
        time.setTextColor(Studio.ARMED);
        time.setFontFeatureSettings("tnum");
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        r.addView(time, new LinearLayout.LayoutParams(VoiceUi.dp(c, 64), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView name = new TextView(c);
        name.setText(b.name.isEmpty() ? c.getString(R.string.voice_play_unnamed) : b.name);
        name.setTextColor(b.name.isEmpty() ? Studio.INK_FAINT : (b.newAudio ? Studio.CAREFUL : Studio.INK));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        VoiceUi.label(r, time.getText() + " " + name.getText() + ". " + c.getString(R.string.voice_play_mark_tip));
        // Step 6 hook: "Record from here" (OverwriteGuard, behind a warning) belongs on this row,
        // beside jump and rename. Not built yet: recording always appends.
        wire(r, b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(gap, 0, gap, VoiceUi.dp(c, 6));
        r.setLayoutParams(lp);
        return r;
    }

    private void wire(View v, VoiceBookmark b) {
        v.setOnClickListener(x -> { if (actions != null) actions.jump(b); });
        v.setOnLongClickListener(x -> {
            if (actions != null) actions.rename(b);
            return true;
        });
    }
}
