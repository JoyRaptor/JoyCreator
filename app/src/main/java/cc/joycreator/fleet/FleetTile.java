package cc.joycreator.fleet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.capture.LensRow;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StorageGauge;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.util.List;

/**
 * One phone on the Remote screen (picks B3, C2, D1, E3): its live picture with battery, storage and memory as a thin
 * edge around it, a tick for whether it films, its name and what it is doing, and its camera icons underneath.
 */
final class FleetTile extends LinearLayout {

    private static final int CORNER_DP = 12;

    final MaterialCheckBox films;
    final LensRow lenses;
    @Nullable final ImageView picture;
    final FrameLayout frame;
    private final TextView doing;
    private final Edge edge;
    private boolean setting;
    private String lensKey = "";

    /** @param own this phone's own live view, or null for a phone whose picture is sent */
    FleetTile(@NonNull Context c, @NonNull String name, @Nullable View own) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        frame = new FrameLayout(c) {
            @Override
            protected void onMeasure(int w, int h) {
                int width = MeasureSpec.getSize(w);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(width * 1.05f), MeasureSpec.EXACTLY));
            }
        };
        frame.setBackgroundColor(Studio.SUNK);
        frame.setClipToOutline(true);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(CORNER_DP));
            }
        });
        if (own != null) {
            picture = null;
            frame.addView(own, new FrameLayout.LayoutParams(-1, -1));
        } else {
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(VERTICAL);
        foot.setPadding(dp(10), dp(6), dp(10), dp(8));
        foot.setBackgroundColor(0x8C050507);
        TextView title = new TextView(c);
        title.setText(name);
        title.setTextSize(13);
        title.setTextColor(Studio.INK);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        foot.addView(title);
        doing = new TextView(c);
        doing.setTextSize(11);
        doing.setTypeface(Typeface.MONOSPACE);
        doing.setTextColor(Studio.INK_DIM);
        doing.setSingleLine(true);
        doing.setEllipsize(android.text.TextUtils.TruncateAt.END);
        foot.addView(doing);
        frame.addView(foot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        edge = new Edge(c);
        frame.addView(edge, new FrameLayout.LayoutParams(-1, -1));

        films = SheetKit.tickBox(c);
        films.setMinimumWidth(dp(44));
        films.setMinimumHeight(dp(44));
        SheetKit.label(films, c.getString(R.string.fleet_films, name));
        frame.addView(films, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        addView(frame, new LayoutParams(-1, -2));

        lenses = new LensRow(c);
        HorizontalScrollView slide = new HorizontalScrollView(c);
        slide.setHorizontalScrollBarEnabled(false);
        slide.addView(lenses);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        addView(slide, lp);
    }

    void onFilms(@NonNull java.util.function.Consumer<Boolean> told) {
        films.setOnCheckedChangeListener((b, on) -> {
            if (!setting) told.accept(on);
        });
    }

    void show(boolean ticked, @NonNull String what, int colour, boolean faded) {
        setting = true;
        films.setChecked(ticked);
        setting = false;
        if (!what.contentEquals(doing.getText())) doing.setText(what);
        doing.setTextColor(colour);
        doing.setVisibility(what.isEmpty() ? GONE : VISIBLE);
        if (picture != null) picture.setAlpha(faded ? 0.35f : 1f);
    }

    void showLenses(@NonNull List<Lens> row, @Nullable String on, boolean canPick) {
        StringBuilder key = new StringBuilder();
        for (Lens l : row) key.append(l).append(LensRule.canSwitch(l)).append(' ');
        if (!key.toString().equals(lensKey)) {                     // rebuilt only when that phone's lenses changed
            lensKey = key.toString();
            lenses.setLenses(row);
        }
        lenses.setActive(on);
        lenses.setEnabled(canPick);
        ((View) lenses.getParent()).setVisibility(LensRule.worthShowing(row) ? VISIBLE : GONE);
    }

    void showLevels(float battery, float storage, float memory) {
        edge.set(battery, storage, memory);
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    /** The big ring's three arcs, bent around the picture: battery left, storage and memory used. */
    private static final class Edge extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path round = new Path(), part = new Path();
        private final PathMeasure measure = new PathMeasure();
        private final float[] level = new float[3];
        private final float thick;

        Edge(Context c) {
            super(c);
            thick = 3 * c.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(thick);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(float a, float b, float c) {
            if (level[0] == a && level[1] == b && level[2] == c) return;
            level[0] = a;
            level[1] = b;
            level[2] = c;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float r = SheetKit.dp(getContext(), CORNER_DP), i = thick / 2;
            round.reset();
            round.addRoundRect(i, i, w - i, h - i, r - i, r - i, Path.Direction.CW);
            measure.setPath(round, true);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (level[0] <= 0 && level[1] <= 0 && level[2] <= 0) return;
            float whole = measure.getLength(), third = whole / 3, gap = thick * 2;
            for (int i = 0; i < 3; i++) {
                float from = i * third + gap / 2, full = third - gap, on = Math.max(0, Math.min(1, level[i]));
                stroke(canvas, from, full, Studio.LINE);
                // Battery is good when full; storage and memory are good when empty.
                stroke(canvas, from, full * on, StorageGauge.colour(i == 0 ? on : 1 - on));
            }
        }

        private void stroke(Canvas canvas, float from, float length, int colour) {
            if (length <= 0) return;
            part.reset();
            measure.getSegment(from, from + length, part, true);
            paint.setColor(colour);
            canvas.drawPath(part, paint);
        }
    }
}
