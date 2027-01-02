package com.fadcam.ui.lobby.arrival;

import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;

/**
 * Joybot's chat in a short window (a phone held sideways, under {@link #UNDER_DP}): the same chat with its parts closer together, so
 * the conversation keeps most of the height. No big title; the buttons, the AI's name and the X in one row; Joybot smaller, in the
 * typing line at its left, where the picture button was, and that button before the microphone. Nothing lies under him. Turned
 * upright, everything is back where it was. (Designer's request, 1-2, from the Note 9 held sideways.)
 */
final class ShortChat {
    /** A window lower than this is short, dp. */
    static final int UNDER_DP = 480;
    /** His size and how far he floats over his seat here, dp: with these his head stays inside the typing line. */
    static final float ACTOR_DP = 42f, HOVER_DP = 4f;

    private final View root;
    private final float d;
    private final View header, buttons, seat, attach, mic, fade;
    private final ViewGroup titleBlock, row, bar;
    private final TextView model, input;
    private final int inputLines;
    private final ScrollView scroll;
    private final View title, chips, messages;
    private boolean on;

    ShortChat(@NonNull View chatRoot) {
        root = chatRoot;
        d = chatRoot.getResources().getDisplayMetrics().density;
        header = chatRoot.findViewById(R.id.chat_header);
        buttons = chatRoot.findViewById(R.id.chat_header_buttons);
        titleBlock = chatRoot.findViewById(R.id.chat_title_block);
        title = chatRoot.findViewById(R.id.chat_title);
        model = chatRoot.findViewById(R.id.chat_model_label);
        row = chatRoot.findViewById(R.id.chat_row);
        seat = chatRoot.findViewById(R.id.chat_seat);
        chips = chatRoot.findViewById(R.id.chat_chips_scroll);
        bar = chatRoot.findViewById(R.id.chat_input_bar);
        attach = chatRoot.findViewById(R.id.chat_attach);
        input = chatRoot.findViewById(R.id.chat_input);
        inputLines = input.getMaxLines();
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int at, int n, int after) { }
            @Override public void onTextChanged(CharSequence s, int at, int before, int n) { }
            @Override public void afterTextChanged(android.text.Editable s) { inputLines(); }
        });
        mic = chatRoot.findViewById(R.id.chat_mic);
        scroll = chatRoot.findViewById(R.id.chat_scroll);
        messages = chatRoot.findViewById(R.id.chat_messages);
        fade = chatRoot.findViewById(R.id.chat_scroll_fade);
        buttons.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (on && r - l != or - ol) v.post(this::besideButtons);
        });
    }

    boolean on() { return on; }

    /** Lays the chat out for the window as it is now. True when that changed something. */
    boolean fit() {
        Configuration c = root.getResources().getConfiguration();
        boolean now = c.screenHeightDp != Configuration.SCREEN_HEIGHT_DP_UNDEFINED && c.screenHeightDp < UNDER_DP;
        if (now == on) return false;
        on = now;
        title.setVisibility(on ? View.GONE : View.VISIBLE);
        header.setPaddingRelative(header.getPaddingStart(), header.getPaddingTop(), header.getPaddingEnd(), px(on ? 2 : 10));
        LinearLayout.LayoutParams ml = (LinearLayout.LayoutParams) model.getLayoutParams();
        ml.topMargin = on ? 0 : px(4);
        ml.height = on ? px(36) : ViewGroup.LayoutParams.WRAP_CONTENT;
        model.setLayoutParams(ml);
        model.setEllipsize(on ? TextUtils.TruncateAt.END : null);
        besideButtons();
        inputLines();

        // his seat, and the picture button that gives him its place
        if (seat.getParent() != null) ((ViewGroup) seat.getParent()).removeView(seat);
        bar.removeView(attach);
        bar.setClipToPadding(!on);
        if (on) {
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(46), px(40));
            sl.gravity = Gravity.BOTTOM;
            sl.bottomMargin = -px(6);
            bar.addView(seat, 0, sl);
            bar.addView(attach, bar.indexOfChild(mic));
        } else {
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(px(66), px(44), Gravity.BOTTOM | Gravity.START);
            sl.setMarginStart(px(9));
            row.addView(seat, 0, sl);
            bar.addView(attach, 0);
        }
        ViewGroup.LayoutParams rl = row.getLayoutParams();
        rl.height = on ? ViewGroup.LayoutParams.WRAP_CONTENT : px(44);      // no suggestions, no row
        row.setLayoutParams(rl);
        FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) chips.getLayoutParams();
        cl.setMarginStart(px(on ? 8 : 76));
        chips.setLayoutParams(cl);

        // he is not over the conversation here: no room kept for his head, and shorter fades
        messages.setPaddingRelative(messages.getPaddingStart(), messages.getPaddingTop(), messages.getPaddingEnd(), px(on ? 8 : 44));
        scroll.setFadingEdgeLength(px(on ? 16 : 44));
        ViewGroup.LayoutParams fl = fade.getLayoutParams();
        fl.height = px(on ? 16 : 56);
        fade.setLayoutParams(fl);
        return true;
    }

    /** With nothing typed, one line when short: at the largest text the grey words alone took three. */
    private void inputLines() {
        int n = on && input.length() == 0 ? 1 : inputLines;
        if (input.getMaxLines() == n) return;
        input.setMaxLines(n);
        input.setEllipsize(n == 1 ? TextUtils.TruncateAt.END : null);       // the grey words only heed the limit when they may be cut
    }

    /** The AI's name: after the buttons and before the X when short, else under them. */
    private void besideButtons() {
        FrameLayout.LayoutParams tl = (FrameLayout.LayoutParams) titleBlock.getLayoutParams();
        int start = 0;
        if (on) {
            int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            buttons.measure(any, any);
            start = buttons.getMeasuredWidth();
        }
        tl.topMargin = on ? 0 : px(38);
        tl.setMarginStart(start);
        tl.setMarginEnd(on ? px(40) : 0);
        titleBlock.setLayoutParams(tl);
    }

    private int px(float dp) { return Math.round(dp * d); }
}
