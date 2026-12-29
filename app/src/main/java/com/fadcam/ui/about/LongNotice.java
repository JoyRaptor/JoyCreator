package com.fadcam.ui.about;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.text.PrecomputedTextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A licence notice in pieces, so that only what can be seen is laid out. It stands empty at once: the text is read, cut and
 * measured on a thread of its own, and comes in from the top, a little at a time.
 */
final class LongNotice extends RecyclerView {
    /** Pieces put in together: one by one while they fill the screen, more at a time once they lie below it. */
    private static final int FIRST = 12, MANY = 20;

    private final Pieces pieces = new Pieces();
    private volatile boolean closed;

    LongNotice(@NonNull Context c, @NonNull String asset, int fallback) {
        super(c);
        setLayoutManager(new LinearLayoutManager(c));
        setItemAnimator(null);
        int pad = AboutKit.dp(c, 16);
        setPadding(pad, pad, pad, pad);
        setClipToPadding(false);
        setAdapter(pieces);
        PrecomputedTextCompat.Params how = TextViewCompat.getTextMetricsParams(AboutCredits.noticeText(c));
        new Thread(() -> fill(c, asset, fallback, how), "about-notice").start();
    }

    private void fill(Context c, String asset, int fallback, PrecomputedTextCompat.Params how) {
        List<String> all;
        try (InputStream in = c.getAssets().open(asset)) {
            all = NoticeText.pieces(NoticeText.read(in));
        } catch (IOException e) {
            all = Collections.singletonList(c.getString(fallback));
        }
        List<PrecomputedTextCompat> some = new ArrayList<>();
        for (int i = 0; i < all.size() && !closed; i++) {
            some.add(PrecomputedTextCompat.create(all.get(i), how));
            if (i >= FIRST && some.size() < MANY && i < all.size() - 1) continue;
            List<PrecomputedTextCompat> ready = some;
            new Handler(Looper.getMainLooper()).post(() -> pieces.add(ready));
            some = new ArrayList<>();
        }
    }

    @Override protected void onDetachedFromWindow() {
        closed = true;
        super.onDetachedFromWindow();
    }

    /** The pop-up lets its content be as tall as it likes: a list would then lay out every piece. */
    @Override protected void onMeasure(int w, int h) {
        int most = getResources().getDisplayMetrics().heightPixels * 6 / 10;
        if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) most = Math.min(most, MeasureSpec.getSize(h));
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.EXACTLY));
    }

    private static final class Pieces extends Adapter<ViewHolder> {
        private final List<PrecomputedTextCompat> pieces = new ArrayList<>();

        void add(List<PrecomputedTextCompat> more) {
            int at = pieces.size();
            pieces.addAll(more);
            notifyItemRangeInserted(at, more.size());
        }

        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            TextView t = AboutCredits.noticeText(parent.getContext());
            t.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            return new ViewHolder(t) { };
        }

        @Override public void onBindViewHolder(@NonNull ViewHolder h, int at) {
            TextView t = (TextView) h.itemView;
            PrecomputedTextCompat p = pieces.get(at);
            // measured for other letters than the view has now, Android would refuse it
            if (p.getParams().equals(TextViewCompat.getTextMetricsParams(t))) TextViewCompat.setPrecomputedText(t, p);
            else t.setText(p.toString());
        }

        @Override public int getItemCount() { return pieces.size(); }
    }
}
