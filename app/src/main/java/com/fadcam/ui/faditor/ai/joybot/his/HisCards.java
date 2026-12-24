package com.fadcam.ui.faditor.ai.joybot.his;

import android.content.Context;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.joybot.JoybotChatViews;

import java.util.List;
import java.util.Locale;

/**
 * The list of what Joybot changed in this project, in his chat (the owner, 12-23: "if he has his own little history, well,
 * I'll be able to see exactly what things that I'm doing that are mine versus his"): what, when, and its own named Undo, or
 * why there is none. And the question before an Undo that touches something newer.
 */
public final class HisCards {
    private HisCards() { }

    /** Rows at a time; "Show older" brings the next. */
    public static final int PAGE = 6;

    public interface Host {
        void undo(@NonNull HisBack.Row row);

        void older();
    }

    /** Whether the person asks for it: "what did you change?", "show Joybot's history". */
    public static boolean asks(@NonNull String text) {
        String t = text.toLowerCase(Locale.US).replace("’", "'").replaceAll("[?!.,]+", " ").replaceAll("\\s+", " ").trim();
        return t.matches("(so )?what (have|did|all did) you (do|done|change|changed|edit|edited)( (here|so far|to|in|with|on)( (this|my|the) (project|video|film|edit))?)?")
                || t.matches("(please )?((can|could) (you|i) )?(show|see|open|list)( me)? (all )?(your|joybot'?s?) (own )?(little )?(history|changes|edits|undos?)( (here|please))?")
                || t.matches("(your|joybot'?s?) (own )?(little )?(history|changes|edits)");
    }

    /** Fills {@code card} (its buttons row is not used). */
    public static void history(@NonNull Context c, @NonNull JoybotChatViews.Card card, @NonNull List<HisBack.Row> rows, boolean older, @NonNull Host host) {
        for (HisBack.Row r : rows) card.root.addView(row(c, r, host));
        if (older) card.root.addView(padded(c, JoybotChatViews.cardButton(c, "Show older", "The changes I made before these", v -> {
            v.setVisibility(View.GONE);
            host.older();
        })));
    }

    private static View row(Context c, HisBack.Row r, Host host) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 12), 0, 0);
        boolean there = r.plan.state == HisUndo.State.THERE;
        String what = UndoWords.what(r.entry.parts);
        box.addView(text(c, r.entry.parts.isEmpty() && !r.entry.asked.isEmpty() ? "“" + r.entry.asked + "”" : what, 14, there ? Studio.INK : Studio.INK_DIM));
        String state = there ? "still there" : r.plan.state == HisUndo.State.BACK ? "taken back" : "";
        box.addView(text(c, when(c, r.entry.when) + (state.isEmpty() ? "" : " · " + state), 12, Studio.INK_FAINT));
        if (!r.plan.why.isEmpty()) box.addView(text(c, r.plan.why, 12, Studio.INK_DIM));
        if (there) box.addView(padded(c, JoybotChatViews.undoButton(c, UndoWords.full(r.entry.parts), v -> host.undo(r))));
        return box;
    }

    /** "If I take that back: …": what else it would touch, one line each. */
    @NonNull
    public static String question(@NonNull HisBack.Row r) {
        StringBuilder b = new StringBuilder("Before I take that back:");
        for (String h : r.plan.heads) b.append("\n• ").append(h);
        return b.toString();
    }

    private static View padded(Context c, View button) {
        LinearLayout l = new LinearLayout(c);
        l.setPadding(0, dp(c, 6), 0, 0);
        l.addView(button);
        return l;
    }

    private static TextView text(Context c, String s, int sp, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        return t;
    }

    /** "Just now", "5 minutes ago", "Today 3:05 PM", "Dec 12, 3:05 PM". */
    private static String when(Context c, long at) {
        long ago = System.currentTimeMillis() - at;
        if (ago < 60_000L) return "Just now";
        if (ago < DateUtils.HOUR_IN_MILLIS) return DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
        if (DateUtils.isToday(at)) return "Today " + DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_TIME);
        return DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL);
    }

    private static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
}
