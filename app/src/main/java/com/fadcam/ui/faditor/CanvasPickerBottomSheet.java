package com.fadcam.ui.faditor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatCheckBox;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.model.CanvasShape;
import com.fadcam.ui.faditor.model.FilmSize;

import java.util.function.Consumer;

/**
 * The film's shape: the usual ones drawn to scale, each with the pixel size it gives this film (STU-g1), a size typed
 * by hand, and how layers stack.
 */
public class CanvasPickerBottomSheet extends StudioSheet {

    public interface Callback {
        void onCanvasSelected(@NonNull String preset);
    }

    private static final String NOW = "currentPreset", SOURCE_W = "srcW", SOURCE_H = "srcH";
    private static final Object[][] OFFERED = {
            {CanvasShape.ORIGINAL, R.string.studio_film_shape_first_clip},
            {"16_9", R.string.studio_sheet_canvas_16_9},
            {"9_16", R.string.studio_sheet_canvas_9_16},
            {"1_1", R.string.studio_sheet_canvas_1_1},
            {"4_3", R.string.studio_sheet_canvas_4_3},
            {"3_4", R.string.studio_sheet_canvas_3_4},
            {"4_5", R.string.studio_sheet_canvas_4_5},
            {"21_9", R.string.studio_sheet_canvas_21_9},
    };
    private static final int PICTURE_DP = 28;

    @Nullable private Callback callback;
    @Nullable private Consumer<Boolean> layerOrder;
    private boolean trueOrder;
    /** The first clip's size, which a shape's pixel size is worked out from; 0 when it cannot be read. */
    private int sourceW, sourceH;

    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset) {
        return newInstance(currentPreset, 0, 0);
    }

    /** With the first clip's size every shape is written with the pixels it gives this film; without, the shapes alone. */
    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset, int sourceW, int sourceH) {
        Bundle b = new Bundle();
        b.putString(NOW, currentPreset);
        b.putInt(SOURCE_W, sourceW);
        b.putInt(SOURCE_H, sourceH);
        CanvasPickerBottomSheet s = new CanvasPickerBottomSheet();
        s.setArguments(b);
        return s;
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    void setLayerOrder(boolean on, @NonNull Consumer<Boolean> changed) {
        trueOrder = on;
        layerOrder = changed;
    }

    /** A shape in words people read: "9:16", "1080×1920", "Original". */
    @NonNull
    public static String displayLabel(@NonNull Context c, @NonNull String shape) {
        int[] own = CanvasShape.customSize(shape);
        if (own != null) return own[0] + "×" + own[1];
        return CanvasShape.ORIGINAL.equals(shape) ? c.getString(R.string.studio_sheet_canvas_original) : shape.replace('_', ':');
    }

    @Override
    protected boolean heard() {
        return callback != null;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        String now = told().getString(NOW, CanvasShape.ORIGINAL);
        sourceW = told().getInt(SOURCE_W, 0);
        sourceH = told().getInt(SOURCE_H, 0);
        LinearLayout all = titled(R.string.studio_film_shape_title, null);
        all.setPadding(0, 0, 0, px(16));

        // The film's size as it stands, said first (the owner, 12-27: "I don't know what my projects dimensions are
        // in pixels").
        String size = sizeWords(now);
        if (!size.isEmpty()) all.addView(SheetKit.subtitle(requireContext(), getString(R.string.studio_film_shape_now, size)));

        for (Object[] one : OFFERED) all.addView(shapeRow((String) one[0], getString((int) one[1]), now));
        all.addView(ownSize(now));
        if (layerOrder != null) all.addView(order(layerOrder));

        // What choosing here does, against Crop, which cuts one clip.
        TextView note = SheetKit.subtitle(requireContext(), getString(R.string.studio_film_shape_note));
        note.setPadding(note.getPaddingLeft(), px(10), note.getPaddingRight(), 0);
        all.addView(note);
        return scrolling(all);
    }

    /** One row a shape: its picture, its name, and at the right, in plain grey, the pixel size it gives this film. */
    private View shapeRow(String shape, String name, String now) {
        boolean on = shape.equals(now);
        SheetKit.Row r = SheetKit.row(requireContext(), null, name, on, SheetKit.Trail.CHECK, v -> answer(shape));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(PICTURE_DP), px(PICTURE_DP));
        lp.setMarginEnd(px(14));
        r.view.addView(new ShapePicture(requireContext(), CanvasShape.ratio(shape), on), 0, lp);
        String size = sizeWords(shape);
        if (!size.isEmpty()) {
            TextView pixels = new TextView(requireContext());
            pixels.setText(size);
            pixels.setTextColor(SheetKit.ROW_DESC);
            pixels.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, SheetKit.DESC_SP);
            pixels.setSingleLine(true);
            r.view.addView(pixels, r.view.getChildCount() - 1, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            SheetKit.label(r.view, name + ", " + size);
        }
        return r.view;
    }

    /**
     * "1920 × 1080  Full HD": the pixels {@code shape} gives this film, with the name people know the size by when it
     * has one. Nothing when the first clip's size is not known and the shape is no typed size.
     */
    @NonNull
    private String sizeWords(@NonNull String shape) {
        int[] d = CanvasShape.pixels(shape, sourceW, sourceH);
        if (d[0] <= 0 || d[1] <= 0) return "";
        String name = FilmSize.name(d[0], d[1]);
        return FilmSize.text(d[0], d[1]) + (name.isEmpty() ? "" : "  " + name);
    }

    private void answer(String shape) {
        if (callback != null) callback.onCanvasSelected(shape);
        dismiss();
    }

    private View ownSize(String now) {
        boolean on = CanvasShape.isCustom(now);
        SheetKit.Row r = SheetKit.row(requireContext(), "aspect_ratio",
                on ? sizeWords(now) : getString(R.string.studio_film_shape_own), on,
                SheetKit.Trail.CHECK, v -> askSize(CanvasShape.customSize(now)));
        if (r.icon != null) {   // as wide as the pictures above, so its words start where theirs do
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(PICTURE_DP), px(PICTURE_DP));
            lp.setMarginEnd(px(14));
            r.icon.setLayoutParams(lp);
        }
        return r.view;
    }

    private View order(Consumer<Boolean> changed) {
        AppCompatCheckBox tick = new AppCompatCheckBox(requireContext());
        tick.setText(R.string.studio_true_layer_order);
        tick.setChecked(trueOrder);
        SheetKit.styleCheckbox(tick);
        tick.setOnCheckedChangeListener((b, on) -> changed.accept(on));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(16), px(16), px(16), 0);
        tick.setLayoutParams(lp);
        return tick;
    }

    /** Width and height typed in. Nothing usable typed changes nothing. */
    private void askSize(@Nullable int[] now) {
        EditText wide = number(R.string.studio_canvas_width_hint, now == null ? 0 : now[0]);
        EditText tall = number(R.string.studio_canvas_height_hint, now == null ? 0 : now[1]);
        TextView by = new TextView(requireContext());
        by.setText("×");
        by.setTextSize(20);
        by.setTextColor(Studio.INK_DIM);
        by.setPadding(px(12), 0, px(12), 0);
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(20), px(8), px(20), 0);
        row.addView(wide);
        row.addView(by);
        row.addView(tall);
        StudioDialog.builder(requireContext()).kind(DialogKind.NUMBER)
                .setTitle(R.string.faditor_canvas_custom_res_title)
                .setView(row)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    int w = CanvasShape.even(typed(wide)), h = CanvasShape.even(typed(tall));
                    if (w > 0 && h > 0) answer(CanvasShape.custom(w, h));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private EditText number(int hint, int now) {
        EditText e = new EditText(requireContext());
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint(hint);
        e.setGravity(Gravity.CENTER);
        if (now > 0) e.setText(String.valueOf(now));
        e.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return e;
    }

    private static int typed(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException nothingUsable) {
            return 0;
        }
    }

    /** A sheet of that shape, as large as the tile lets it be; no shape is the whole tile. */
    private static final class ShapePicture extends View {
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp, wOverH, corner;

        ShapePicture(Context c, @Nullable int[] ratio, boolean on) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            wOverH = ratio == null ? 1f : (float) ratio[0] / ratio[1];
            corner = (ratio == null ? 3 : 2) * dp;
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(1.5f * dp);
            edge.setColor(on ? Studio.ON_GO : Studio.INK_DIM);
            fill.setColor(on ? Studio.alpha(Studio.ON_GO, 0x33) : Studio.alpha(Studio.INK, 0x22));
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float room = getWidth() - 8 * dp;   // the tile is square
            float w = room * Math.min(1f, wOverH), h = room / Math.max(1f, wOverH);
            float x = (getWidth() - w) / 2f, y = (getHeight() - h) / 2f;
            c.drawRoundRect(x, y, x + w, y + h, corner, corner, fill);
            c.drawRoundRect(x, y, x + w, y + h, corner, corner, edge);
        }
    }
}
