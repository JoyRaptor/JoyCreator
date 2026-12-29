package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.core.widget.NestedScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Material bottom sheet for choosing canvas (output aspect ratio).
 * Shows visual previews of each aspect ratio preset.
 */
public class CanvasPickerBottomSheet extends BottomSheetDialogFragment {

    /** Callback when user picks a canvas preset. */
    public interface Callback {
        void onCanvasSelected(@NonNull String preset);
    }

    /**
     * Canvas preset definitions.
     * Format: {key, label string-resource id (as text), ratioW, ratioH}
     * ratioW=0, ratioH=0 means "original" (no canvas change).
     */
    private static final String[][] CANVAS_PRESETS = {
        {"original", String.valueOf(R.string.studio_sheet_canvas_original), "0",  "0"},
        {"16_9",     String.valueOf(R.string.studio_sheet_canvas_16_9), "16", "9"},
        {"9_16",     String.valueOf(R.string.studio_sheet_canvas_9_16), "9",  "16"},
        {"1_1",      String.valueOf(R.string.studio_sheet_canvas_1_1), "1",  "1"},
        {"4_3",      String.valueOf(R.string.studio_sheet_canvas_4_3), "4",  "3"},
        {"3_4",      String.valueOf(R.string.studio_sheet_canvas_3_4), "3",  "4"},
        {"4_5",      String.valueOf(R.string.studio_sheet_canvas_4_5), "4",  "5"},
        {"21_9",     String.valueOf(R.string.studio_sheet_canvas_21_9), "21", "9"},
    };

    /** Prefix for a custom-resolution preset key, e.g. "custom_1080_1920". */
    private static final String CUSTOM_PREFIX = "custom_";

    /**
     * Parses a custom-resolution preset key ({@code "custom_<w>_<h>"}) into literal
     * pixel dimensions, or {@code null} if {@code preset} isn't a custom key.
     */
    @Nullable
    private static int[] parseCustomDims(@NonNull String preset) {
        return com.fadcam.ui.faditor.model.FilmSize.custom(preset);
    }
        }
    }

    /** Builds a custom-resolution preset key from literal pixel dimensions. */
    @NonNull
    public static String customPresetKey(int w, int h) {
        return CUSTOM_PREFIX + w + "_" + h;
    }

    /** A human-readable label for any preset key, including custom ones (e.g. "1080×1920"). */
    @NonNull
    public static String displayLabel(@NonNull android.content.Context ctx, @NonNull String preset) {
        int[] dims = parseCustomDims(preset);
        if (dims != null) return dims[0] + "×" + dims[1];
        if ("original".equals(preset)) return ctx.getString(R.string.studio_sheet_canvas_original);
        return preset.replace("_", ":");
    }

    @Nullable private Callback callback;
    @Nullable private java.util.function.Consumer<Boolean> layerOrderCallback;
    private boolean trueLayerOrder;

    void setLayerOrder(boolean enabled, @NonNull java.util.function.Consumer<Boolean> callback) {
        trueLayerOrder = enabled;
        layerOrderCallback = callback;
    }
    @NonNull private String currentPreset = "original";

    /**
     * Create a new CanvasPickerBottomSheet.
     *
     * @param currentPreset the currently selected canvas preset
     * @return a new instance
     */
    /** The first clip's size, which a shape's pixel size is worked out from; 0 when it cannot be read. */
    private int srcW, srcH;

    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset) {
        return newInstance(currentPreset, 0, 0);
    }

    /**
     * STU-g1: with the first clip's size, so every shape is written with the pixel size it gives this film
     * ({@link com.fadcam.ui.faditor.model.FilmSize}). Without one (0, 0) the rows show the shapes alone.
     */
    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset, int srcW, int srcH) {
        CanvasPickerBottomSheet sheet = new CanvasPickerBottomSheet();
        Bundle args = new Bundle();
        args.putString("currentPreset", currentPreset);
        args.putInt("srcW", srcW);
        args.putInt("srcH", srcH);
        sheet.setArguments(args);
        return sheet;
    }

    /**
     * Set the callback for canvas selection events.
     *
     * @param callback the callback to notify
     */
    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        // E6 (bug hunt 11-15): Android rebuilt the editor (unfolding the Fold, a dark-mode
        // switch, a font-size change) and restored this sheet without its owner, so every
        // button would do nothing. Close it; the person opens it again from the editor.
        if (savedInstanceState != null && callback == null) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (isAdded()) dismissAllowingStateLoss();
            });
        }
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (getArguments() != null) {
            currentPreset = getArguments().getString("currentPreset", "original");
            srcW = getArguments().getInt("srcW", 0);
            srcH = getArguments().getInt("srcH", 0);
        }

        float dp = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 16));

        root.addView(SheetKit.header(requireContext(),
                getString(R.string.studio_film_shape_title), null).view);

        // STU-g1: the film's size as it stands, in pixels, said first (the owner, 12-27: "I don't know what my
        // projects dimensions are in pixels").
        String now = sizeWords(currentPreset);
        if (!now.isEmpty()) {
            root.addView(SheetKit.subtitle(requireContext(), getString(R.string.studio_film_shape_now, now)));
        }

        // One row a shape: its picture, its name, and at the right the pixel size it gives THIS film. The size is
        // plain grey text, not a button.
        int previewSize = (int) (28 * dp);
        for (String[] preset : CANVAS_PRESETS) {
            String key = preset[0];
            String label = "original".equals(key) ? getString(R.string.studio_film_shape_first_clip)
                    : getString(Integer.parseInt(preset[1]));
            int ratioW = Integer.parseInt(preset[2]);
            int ratioH = Integer.parseInt(preset[3]);
            boolean selected = key.equals(currentPreset);
            SheetKit.Row row = SheetKit.row(requireContext(), null, label, selected, SheetKit.Trail.CHECK, v -> {
                if (callback != null) {
                    callback.onCanvasSelected(key);
                }
                dismiss();
            });
            LinearLayout.LayoutParams shapeLp = new LinearLayout.LayoutParams(previewSize, previewSize);
            shapeLp.setMarginEnd((int) (14 * dp));
            row.view.addView(createAspectPreview(ratioW, ratioH, previewSize, selected, dp), 0, shapeLp);
            String size = sizeWords(key);
            if (!size.isEmpty()) {
                TextView px = new TextView(requireContext());
                px.setText(size);
                px.setTextColor(SheetKit.ROW_DESC);
                px.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, SheetKit.DESC_SP);
                px.setSingleLine(true);
                row.view.addView(px, row.view.getChildCount() - 1, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                SheetKit.label(row.view, label + ", " + size);
            }
            root.addView(row.view);
        }

        // Custom W×H row (road_map "canvas custom-resolution input"). Mirrors the
        // crop toolbar's Custom-ratio chip pattern (numeric-entry AlertDialog).
        boolean customSelected = currentPreset.startsWith(CUSTOM_PREFIX);
        SheetKit.Row customRow = SheetKit.row(requireContext(), "aspect_ratio",
                customSelected ? sizeWords(currentPreset)
                        : getString(R.string.studio_film_shape_own),
                customSelected, SheetKit.Trail.CHECK, v -> showCustomResolutionDialog());
        if (customRow.icon != null) {
            // Same 40dp slot as the previews above, so every label starts on one line.
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(previewSize, previewSize);
            iconLp.setMarginEnd((int) (14 * dp));
            customRow.icon.setLayoutParams(iconLp);
        }
        root.addView(customRow.view);

        // What choosing here does, against Crop, which cuts one clip.
        TextView note = SheetKit.subtitle(requireContext(), getString(R.string.studio_film_shape_note));
        note.setPadding(note.getPaddingLeft(), SheetKit.dp(requireContext(), 10), note.getPaddingRight(), 0);
        root.addView(note);
        if (layerOrderCallback != null) {
            var order = new androidx.appcompat.widget.AppCompatCheckBox(requireContext());
            order.setText(R.string.studio_true_layer_order);
            order.setChecked(trueLayerOrder);
            SheetKit.styleCheckbox(order);
            int inset = SheetKit.dp(requireContext(), 16);
            var orderLayout = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            orderLayout.setMargins(inset, inset, inset, 0);
            root.addView(order, orderLayout);
            order.setOnCheckedChangeListener((button, checked) -> layerOrderCallback.accept(checked));
        }

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.addView(root);
        return SheetKit.fitNavBar(scroll);
    }

    /**
     * Prompt for a custom W×H output resolution (road_map "canvas custom-resolution
     * input"), mirroring FaditorEditorActivity#showCustomCropRatioDialog's numeric-entry
     * AlertDialog pattern. On confirm, builds a {@code "custom_<w>_<h>"} preset key and
     * notifies the callback exactly like a normal preset tap. Invalid/blank input is
     * ignored (dialog just closes, nothing changes).
     */
    /**
     * "1920 × 1080  Full HD": the pixel size {@code preset} gives this film, with the name people know it by
     * when it has one. "" when the first clip's size is unknown and the shape is not a typed size.
     */
    @NonNull
    private String sizeWords(@NonNull String preset) {
        int[] d = com.fadcam.ui.faditor.model.FilmSize.of(preset, srcW, srcH);
        if (d[0] <= 0 || d[1] <= 0) return "";
        String name = com.fadcam.ui.faditor.model.FilmSize.name(d[0], d[1]);
        return com.fadcam.ui.faditor.model.FilmSize.text(d[0], d[1]) + (name.isEmpty() ? "" : "  " + name);
    }

    private void showCustomResolutionDialog() {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout rowLayout = new LinearLayout(requireContext());
        rowLayout.setOrientation(LinearLayout.HORIZONTAL);
        rowLayout.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (20 * dp);
        rowLayout.setPadding(pad, (int) (8 * dp), pad, 0);

        int[] existing = parseCustomDims(currentPreset);

        android.widget.EditText wField = new android.widget.EditText(requireContext());
        wField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        wField.setHint(R.string.studio_canvas_width_hint);
        wField.setGravity(Gravity.CENTER);
        if (existing != null) wField.setText(String.valueOf(existing[0]));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        wField.setLayoutParams(wLp);
        rowLayout.addView(wField);

        TextView x = new TextView(requireContext());
        x.setText("×");
        x.setTextSize(20);
        x.setTextColor(Studio.INK_DIM);
        x.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        rowLayout.addView(x);

        android.widget.EditText hField = new android.widget.EditText(requireContext());
        hField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        hField.setHint(R.string.studio_canvas_height_hint);
        hField.setGravity(Gravity.CENTER);
        if (existing != null) hField.setText(String.valueOf(existing[1]));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hField.setLayoutParams(hLp);
        rowLayout.addView(hField);

        StudioDialog.builder(requireContext()).kind(DialogKind.NUMBER)
                .setTitle(R.string.faditor_canvas_custom_res_title)
                .setView(rowLayout)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    try {
                        int w = Integer.parseInt(wField.getText().toString().trim());
                        int h = Integer.parseInt(hField.getText().toString().trim());
                        if (w > 0 && h > 0) {
                            // Even-align, matching resolveCanvasDimensions' encoder constraint.
                            w = (w / 2) * 2;
                            h = (h / 2) * 2;
                            if (w > 0 && h > 0 && callback != null) {
                                callback.onCanvasSelected(customPresetKey(w, h));
                            }
                            dismiss();
                        }
                    } catch (NumberFormatException ignored) { /* keep current selection */ }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Creates a View that visually shows the aspect ratio as a rectangle.
     * For "original", shows "crop_free" style icon.
     */
    @NonNull
    private View createAspectPreview(int ratioW, int ratioH, int containerSize,
                                     boolean selected, float dp) {
        return new View(requireContext()) {
            private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                borderPaint.setStyle(Paint.Style.STROKE);
                borderPaint.setStrokeWidth(1.5f * dp);
                borderPaint.setColor(selected ? Studio.ON_GO : Studio.INK_DIM);

                fillPaint.setStyle(Paint.Style.FILL);
                fillPaint.setColor(selected ? Studio.alpha(Studio.ON_GO, 0x33) : Studio.alpha(Studio.INK, 0x22));
            }

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float w = getWidth();
                float h = getHeight();
                float margin = 4 * dp;

                float rectW, rectH;
                if (ratioW == 0 || ratioH == 0) {
                    // Original: draw a dashed/outlined frame
                    rectW = w - margin * 2;
                    rectH = h - margin * 2;
                    borderPaint.setStyle(Paint.Style.STROKE);
                    float cx = w / 2f;
                    float cy = h / 2f;
                    RectF r = new RectF(cx - rectW / 2, cy - rectH / 2,
                            cx + rectW / 2, cy + rectH / 2);
                    float corner = 3 * dp;
                    canvas.drawRoundRect(r, corner, corner, fillPaint);
                    canvas.drawRoundRect(r, corner, corner, borderPaint);
                    return;
                }

                // Calculate proportional rectangle
                float maxW = w - margin * 2;
                float maxH = h - margin * 2;
                float aspect = (float) ratioW / ratioH;

                if (aspect >= 1f) {
                    // Wider: fit to width
                    rectW = maxW;
                    rectH = rectW / aspect;
                    if (rectH > maxH) {
                        rectH = maxH;
                        rectW = rectH * aspect;
                    }
                } else {
                    // Taller: fit to height
                    rectH = maxH;
                    rectW = rectH * aspect;
                    if (rectW > maxW) {
                        rectW = maxW;
                        rectH = rectW / aspect;
                    }
                }

                float cx = w / 2f;
                float cy = h / 2f;
                RectF r = new RectF(cx - rectW / 2, cy - rectH / 2,
                        cx + rectW / 2, cy + rectH / 2);

                float corner = 2 * dp;
                canvas.drawRoundRect(r, corner, corner, fillPaint);
                canvas.drawRoundRect(r, corner, corner, borderPaint);
            }
        };
    }

    /**
     * Resolves a canvas preset key to output dimensions based on source video size.
     * A ratio keeps the source's shorter side, raised to a standard step, and takes the other side from the ratio.
     *
     * @param preset    canvas preset key (e.g., "16_9", "9_16", "1_1")
     * @param srcWidth  source video width
     * @param srcHeight source video height
     * @return int[2] = {outputWidth, outputHeight}, even-aligned for encoding
     */
    public static int[] resolveCanvasDimensions(@NonNull String preset,
                                                 int srcWidth, int srcHeight) {
        // STU-g1 (12-29): the rule lives in FilmSize. A shape now keeps the clip's SHORTER side, raised to a standard
        // step (a 1440 x 1080 clip in a 16:9 film is 1920 x 1080, not 1440 x 810).
        return com.fadcam.ui.faditor.model.FilmSize.of(preset, srcWidth, srcHeight);
    }
    }
}
