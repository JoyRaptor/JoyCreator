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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The film's shape: the usual ones drawn to scale, a size typed by hand, and how layers stack. */
public class CanvasPickerBottomSheet extends StudioSheet {

    public interface Callback {
        void onCanvasSelected(@NonNull String preset);
    }

    private static final String NOW = "currentPreset";
    private static final Object[][] OFFERED = {
            {CanvasShape.ORIGINAL, R.string.studio_sheet_canvas_original},
            {"16_9", R.string.studio_sheet_canvas_16_9},
            {"9_16", R.string.studio_sheet_canvas_9_16},
            {"1_1", R.string.studio_sheet_canvas_1_1},
            {"4_3", R.string.studio_sheet_canvas_4_3},
            {"3_4", R.string.studio_sheet_canvas_3_4},
            {"4_5", R.string.studio_sheet_canvas_4_5},
            {"21_9", R.string.studio_sheet_canvas_21_9},
    };
    private static final int PICTURE_DP = 44;

    @Nullable private Callback callback;
    @Nullable private Consumer<Boolean> layerOrder;
    private boolean trueOrder;

    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset) {
        Bundle b = new Bundle();
        b.putString(NOW, currentPreset);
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
        LinearLayout all = titled(R.string.faditor_canvas_title, null);
        all.setPadding(0, 0, 0, px(16));

        List<View> tiles = new ArrayList<>();
        for (Object[] one : OFFERED) {
            String shape = (String) one[0], name = getString((int) one[1]);
            boolean on = shape.equals(now);
            View art = new ShapePicture(requireContext(), CanvasShape.ratio(shape), on);
            art.setLayoutParams(new LinearLayout.LayoutParams(px(PICTURE_DP), px(PICTURE_DP)));
            tiles.add(SheetTiles.tile(requireContext(), art, name.replace("  ", "\n"), name, on, () -> answer(shape)));
        }
        all.addView(SheetTiles.grid(requireContext(), tiles, 4));
        all.addView(ownSize(now));
        if (layerOrder != null) all.addView(order(layerOrder));
        return scrolling(all);
    }

    private void answer(String shape) {
        if (callback != null) callback.onCanvasSelected(shape);
        dismiss();
    }

    private View ownSize(String now) {
        boolean on = CanvasShape.isCustom(now);
        SheetKit.Row r = SheetKit.row(requireContext(), "aspect_ratio",
                on ? displayLabel(requireContext(), now) : getString(R.string.studio_sheet_canvas_custom), on,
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
