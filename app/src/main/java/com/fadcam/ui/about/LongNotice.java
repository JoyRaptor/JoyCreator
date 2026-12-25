package com.fadcam.ui.about;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** A long licence notice in pieces, so that only what can be seen is laid out. Looks like the plain box in {@link AboutCredits}. */
final class LongNotice extends RecyclerView {
    private static final int PIECE = 1500;       // letters, or a little more: a piece ends at an empty line

    LongNotice(@NonNull Context c, @NonNull String text) {
        super(c);
        setLayoutManager(new LinearLayoutManager(c));
        int pad = AboutKit.dp(c, 16);
        setPadding(pad, pad, pad, pad);
        setClipToPadding(false);
        setAdapter(new Pieces(pieces(text)));
    }

    /** All of the text, in order: put together again it is the same but for the line break each piece ends in. */
    static List<String> pieces(String text) {
        List<String> out = new ArrayList<>();
        int from = 0;
        while (from < text.length()) {
            int end = text.indexOf("\n\n", Math.min(from + PIECE, text.length()));
            if (end < 0) end = text.length() - 1;
            out.add(text.substring(from, Math.min(end + 1, text.length())));
            from = end + 1;
        }
        return out;
    }

    /** The pop-up lets its content be as tall as it likes: a list would then lay out every piece. */
    @Override protected void onMeasure(int w, int h) {
        int most = getResources().getDisplayMetrics().heightPixels * 6 / 10;
        if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) most = Math.min(most, MeasureSpec.getSize(h));
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.EXACTLY));
    }

    private static final class Pieces extends Adapter<ViewHolder> {
        private final List<String> pieces;

        Pieces(List<String> pieces) { this.pieces = pieces; }

        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            TextView t = AboutCredits.noticeText(parent.getContext());
            t.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            return new ViewHolder(t) { };
        }

        @Override public void onBindViewHolder(@NonNull ViewHolder h, int at) {
            String s = pieces.get(at);
            // its own last line break would show as an empty line more than there is
            ((TextView) h.itemView).setText(s.endsWith("\n") ? s.substring(0, s.length() - 1) : s);
        }

        @Override public int getItemCount() { return pieces.size(); }
    }
}
