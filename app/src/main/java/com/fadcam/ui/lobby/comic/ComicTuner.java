package com.fadcam.ui.lobby.comic;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.type.Type;

/**
 * The owner's hidden bench for the page's depth: two fingers held on the page bring it up. Each layer has a line from "behind"
 * to "in front" with the page itself in the middle; the page above goes on moving while it is set. Nothing here is asked of
 * anyone else, so it stands on the page itself and not in Settings.
 */
public final class ComicTuner {

    private ComicTuner() {}

    /** Up over the page; a second call, its own "Done" or Back takes it away. */
    public static void show(@NonNull ComicPage page) {
        ViewGroup over = (ViewGroup) page.getParent();
        View was = over.findViewById(R.id.lobby_comic_tuner);
        if (was != null) { over.removeView(was); return; }
        Context c = page.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        ComicDepth depth = page.depth();
        LinearLayout box = new LinearLayout(c);
        box.setId(R.id.lobby_comic_tuner);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xF20B0B12);
        int pad = Math.round(16 * d);
        box.setPadding(pad, Math.round(10 * d), pad, Math.round(12 * d));
        box.setClickable(true);

        Runnable changed = () -> { depth.write(c); page.tuned(); };
        int[] layer = {ComicDepth.NAME, ComicDepth.WINDOW, ComicDepth.WALL, ComicDepth.PICTURE};
        int[] words = {R.string.lobby_comic_names, R.string.lobby_comic_windows, R.string.lobby_comic_wall, R.string.lobby_comic_pictures};
        Line[] lines = new Line[6];
        for (int i = 0; i < 4; i++) {
            final int k = layer[i];
            lines[i] = new Line(c, words[i], -ComicDepth.MOST, ComicDepth.MOST, true, () -> depth.depth[k], v -> { depth.depth[k] = v; changed.run(); });
            box.addView(lines[i]);
        }
        lines[4] = new Line(c, R.string.lobby_comic_reach, 5, 45, false, () -> depth.reach, v -> { depth.reach = v; changed.run(); });
        lines[5] = new Line(c, R.string.lobby_comic_rest, 1, 30, false, () -> depth.rest, v -> { depth.rest = v; changed.run(); });
        box.addView(lines[4]);
        box.addView(lines[5]);

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView x = word(c, R.string.lobby_comic_flip_x), y = word(c, R.string.lobby_comic_flip_y), base = word(c, R.string.lobby_comic_back),
                copy = word(c, R.string.lobby_comic_copy), done = word(c, R.string.lobby_comic_done);
        Runnable paint = () -> {
            x.setTextColor(depth.flipX ? 0xFFFF2F92 : 0xFFD6D6E0);
            y.setTextColor(depth.flipY ? 0xFFFF2F92 : 0xFFD6D6E0);
            x.setSelected(depth.flipX);
            y.setSelected(depth.flipY);
            for (Line l : lines) l.invalidate();
        };
        x.setOnClickListener(v -> { depth.flipX = !depth.flipX; changed.run(); paint.run(); });
        y.setOnClickListener(v -> { depth.flipY = !depth.flipY; changed.run(); paint.run(); });
        base.setOnClickListener(v -> { depth.back(); changed.run(); paint.run(); });
        copy.setOnClickListener(v -> {
            ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (m == null) return;
            m.setPrimaryClip(ClipData.newPlainText("Joy Creator", depth.words()));
            JoyToast.makeText(c, R.string.lobby_comic_copied, JoyToast.LENGTH_SHORT).show();
        });
        done.setOnClickListener(v -> over.removeView(box));
        for (TextView t : new TextView[]{x, y, base, copy, done}) row.addView(t, new LinearLayout.LayoutParams(0, Math.round(46 * d), 1));
        box.addView(row);
        paint.run();
        over.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    }

    private static TextView word(Context c, @StringRes int says) {
        TextView t = new TextView(c);
        t.setText(says);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        Type.display(t, Type.SEMIBOLD);
        t.setTextColor(0xFFD6D6E0);
        t.setBackgroundResource(android.R.color.transparent);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(t, c.getString(says));
        return t;
    }

    private interface Get { float now(); }

    private interface Set { void to(float v); }

    /** One value: its name, a line to drag on, the number. */
    private static final class Line extends View {
        private final String says;
        private final float lo, hi, d;
        private final boolean middle;
        private final Get get;
        private final Set set;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Line(Context c, @StringRes int says, float lo, float hi, boolean middle, Get get, Set set) {
            super(c);
            this.says = c.getString(says);
            this.lo = lo;
            this.hi = hi;
            this.middle = middle;
            this.get = get;
            this.set = set;
            d = getResources().getDisplayMetrics().density;
            p.setTypeface(Type.display(c, Type.MEDIUM));
            setContentDescription(this.says);
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(36 * d)); }

        private float left() { return 86 * d; }

        private float right() { return getWidth() - 44 * d; }

        @Override protected void onDraw(@NonNull Canvas c) {
            float y = getHeight() / 2f, l = left(), r = right(), v = get.now(), x = l + (v - lo) / (hi - lo) * (r - l), from = middle ? (l + r) / 2 : l;
            p.setTextSize(13 * d);
            p.setColor(0xFFD6D6E0);
            c.drawText(says, 0, y + 4.5f * d, p);
            c.drawText(String.valueOf(Math.round(v)), r + 14 * d, y + 4.5f * d, p);
            p.setColor(0xFF2A2A36);
            c.drawRect(l, y - 1.5f * d, r, y + 1.5f * d, p);
            if (middle) c.drawRect(from - d, y - 6 * d, from + d, y + 6 * d, p);
            p.setColor(0xFFFF2F92);
            c.drawRect(Math.min(from, x), y - 1.5f * d, Math.max(from, x), y + 1.5f * d, p);
            c.drawCircle(x, y, 8 * d, p);
        }

        /** While a value is pulled only its own line stays, so that the whole page can be seen moving. */
        private void alone(boolean on) {
            if (!(getParent() instanceof ViewGroup)) return;
            ViewGroup box = (ViewGroup) getParent();
            if (box.getBackground() != null) box.getBackground().setAlpha(on ? 0 : 255);
            for (int i = 0; i < box.getChildCount(); i++) if (box.getChildAt(i) != this) box.getChildAt(i).setAlpha(on ? 0 : 1);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            int a = e.getActionMasked();
            alone(a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL);
            float q = Math.max(0, Math.min(1, (e.getX() - left()) / (right() - left())));
            set.to(Math.round(lo + q * (hi - lo)));
            invalidate();
            return true;
        }
    }
}
