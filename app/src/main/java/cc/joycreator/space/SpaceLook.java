package cc.joycreator.space;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.fadcam.R;
import com.fadcam.joyfolder.SpaceParts;
import com.fadcam.joyfolder.SpaceParts.Part;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;

/**
 * The picture on the "Films and space" page: how much film still fits, and a bar of what takes the room. It has no card: the owner
 * wants the graffiti to shine (12-25), so its small words are the lighter grey of what stands on a picture.
 */
final class SpaceLook extends ScrollView {

    /** Small words on the print. */
    private static final int SMALL = Studio.DRAWER_DIM;

    private final TextView number, about, promise;
    private final Bar bar;
    private final LinearLayout names;

    SpaceLook(@NonNull Context c) {
        super(c);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setVerticalFadingEdgeEnabled(true);         // at the biggest text it scrolls, and has no edge to be cut by
        setFadingEdgeLength(dp(20));
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(14));
        addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        number = words(c, 34f, Studio.INK);
        number.setId(R.id.space_page_number);
        Type.display(number, Type.EXTRA);
        number.setLetterSpacing(-0.02f);
        number.setMaxLines(1);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(number, 16, 34, 1, TypedValue.COMPLEX_UNIT_SP);
        col.addView(number, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, number.getLineHeight() + dp(4)));
        about = words(c, 13f, SMALL);
        Type.body(about, Type.REGULAR);
        col.addView(about);

        bar = new Bar(c);
        bar.setId(R.id.space_page_bar);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        bp.topMargin = dp(12);
        col.addView(bar, bp);

        names = new LinearLayout(c);
        names.setId(R.id.space_page_names);
        names.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        np.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        np.topMargin = dp(10);
        col.addView(names, np);

        promise = words(c, 12.5f, SMALL);
        promise.setId(R.id.space_page_promise);
        promise.setGravity(Gravity.CENTER);
        promise.setLineSpacing(0, 1.1f);
        Type.body(promise, Type.SEMIBOLD);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(18);
        col.addView(promise, pp);
    }

    /** @param seconds how long can still be filmed; below zero: not known yet */
    void left(long seconds, @NonNull CharSequence under) {
        int n = SpaceParts.count(seconds);
        CharSequence said;
        switch (SpaceParts.unit(seconds)) {
            case DAYS: said = getResources().getQuantityString(R.plurals.space_page_days, n, n); break;
            case HOURS: said = getContext().getString(R.string.space_page_hours, n); break;
            case MINUTES: said = getContext().getString(R.string.space_page_minutes, n); break;
            case NONE: said = getContext().getString(R.string.space_page_full); break;
            default: said = "…";
        }
        number.setText(said);
        number.setTextColor(seconds >= 0 && seconds < 1800 ? Studio.CAREFUL : Studio.INK);
        about.setText(under);
    }

    void promise(@NonNull CharSequence said, boolean careful) {
        promise.setText(said);
        promise.setTextColor(careful ? Studio.CAREFUL : SMALL);
    }

    void show(@NonNull SpaceParts parts) {
        Context c = getContext();
        bar.show(parts.all());
        names.removeAllViews();
        List<View> cells = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        for (Part p : Part.values()) {
            if (parts.of(p) <= 0 && !SpaceParts.always(p)) continue;
            String size = Formatter.formatShortFileSize(c, parts.of(p));
            cells.add(cell(c, p, size));
            all.append(all.length() == 0 ? "" : ", ").append(c.getString(name(p))).append(' ').append(size);
        }
        bar.setContentDescription(all);
        // Two beside each other; one under another where big text leaves no room for two.
        boolean two = getResources().getConfiguration().fontScale < 1.4f;
        for (int i = 0; i < cells.size(); i += two ? 2 : 1) {
            LinearLayout line = new LinearLayout(c);
            for (int k = i; k < i + (two ? 2 : 1); k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (k > i) lp.setMarginStart(dp(14));
                line.addView(k < cells.size() ? cells.get(k) : new View(c), lp);
            }
            names.addView(line);
        }
    }

    private View cell(Context c, Part p, String size) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, dp(6), 0, dp(6));
        View dot = new View(c);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(colour(c, p));
        dot.setBackground(round);
        l.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        TextView name = words(c, 13f, Studio.INK), value = words(c, 12f, SMALL);
        Type.body(name, Type.REGULAR);
        Type.mono(value, Type.REGULAR);
        name.setText(name(p));
        value.setText(size);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        np.setMargins(dp(8), 0, dp(6), 0);
        l.addView(name, np);
        l.addView(value);
        return l;
    }

    static int name(Part p) {
        switch (p) {
            case FILMS: return R.string.space_page_films;
            case PROJECTS: return R.string.space_page_projects;
            case EXPORTS: return R.string.space_page_exports;
            case DRAWINGS: return R.string.space_page_drawings;
            case PICTURES: return R.string.space_page_pictures;
            case PREVIEWS: return R.string.space_page_previews;
            case TRASH: return R.string.space_page_trash;
            case FREE: return R.string.space_page_free;
            default: return R.string.space_page_other;
        }
    }

    @ColorInt private static int colour(Context c, Part p) {
        switch (p) {
            case FILMS: return ContextCompat.getColor(c, R.color.s_room_capture);
            case PROJECTS: return ContextCompat.getColor(c, R.color.s_room_studio);
            case EXPORTS: return ContextCompat.getColor(c, R.color.s_room_viz);
            case DRAWINGS: return ContextCompat.getColor(c, R.color.s_room_textlab);
            case PICTURES: return ContextCompat.getColor(c, R.color.s_slice);
            case PREVIEWS: return ContextCompat.getColor(c, R.color.s_guide);
            case TRASH: return Studio.INK_FAINT;
            case FREE: return Studio.OFF;           // lighter than the print's lines, so the empty part is still a bar
            default: return Studio.INK_OFF;
        }
    }

    /** Two buttons beside each other; under each other where big text leaves no room for two. */
    static View pair(Context c, View one, View two) {
        LinearLayout l = new LinearLayout(c);
        boolean under = c.getResources().getConfiguration().fontScale >= 1.4f;
        l.setOrientation(under ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.addView(one);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (under) lp.topMargin = SheetKit.dp(c, 8);
        else lp.setMarginStart(SheetKit.dp(c, 8));
        l.addView(two, lp);
        return l;
    }

    private static TextView words(Context c, float sp, int colour) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        return t;
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    /** The parts side by side, by size. They slide to their new sizes when some room was freed. */
    private static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path round = new Path();
        private float[] from = new float[Part.values().length], to = from.clone(), now = from.clone();
        private long[] bytes = new long[Part.values().length];
        private ValueAnimator move;

        Bar(Context c) { super(c); }

        void show(long[] sizes) {
            bytes = sizes;
            aim(true);
        }

        private void aim(boolean gently) {
            if (getWidth() == 0) return;
            to = SpaceParts.widths(bytes, getWidth(), SheetKit.dp(getContext(), 3), SheetKit.dp(getContext(), 4));
            if (move != null) move.cancel();
            if (!gently || !isShown()) {
                now = to.clone();
                invalidate();
                return;
            }
            from = now.clone();
            move = ValueAnimator.ofFloat(0f, 1f).setDuration(420);
            move.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                for (int i = 0; i < now.length; i++) now[i] = from[i] + (to[i] - from[i]) * t;
                invalidate();
            });
            move.start();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            round.reset();
            float r = SheetKit.dp(getContext(), 11);
            round.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
            aim(false);
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            canvas.clipPath(round);
            boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float gap = SheetKit.dp(getContext(), 3), x = 0;
            boolean any = false;
            for (Part p : Part.values()) {
                float w = now[p.ordinal()];
                if (w <= 0) continue;
                any = true;
                paint.setColor(colour(getContext(), p));
                float left = mirrored ? getWidth() - x - w : x;
                canvas.drawRect(left, 0, left + w, getHeight(), paint);
                x += w + gap;
            }
            if (any) return;
            paint.setColor(colour(getContext(), Part.FREE));
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
    }
}
