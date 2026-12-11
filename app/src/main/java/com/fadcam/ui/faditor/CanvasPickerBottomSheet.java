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
        if (!preset.startsWith(CUSTOM_PREFIX)) return null;
        String[] parts = preset.substring(CUSTOM_PREFIX.length()).split("_");
        if (parts.length != 2) return null;
        try {
            int w = Integer.parseInt(parts[0]);
            int h = Integer.parseInt(parts[1]);
            if (w <= 0 || h <= 0) return null;
            return new int[]{w, h};
        } catch (NumberFormatException e) {
            return null;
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
    public static CanvasPickerBottomSheet newInstance(@NonNull String currentPreset) {
        CanvasPickerBottomSheet sheet = new CanvasPickerBottomSheet();
        Bundle args = new Bundle();
        args.putString("currentPreset", currentPreset);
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
        }

        float dp = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 16));

        root.addView(SheetKit.header(requireContext(),
                getString(R.string.faditor_canvas_title), null).view);

        // Presets
        int previewSize = (int) (40 * dp);
        for (String[] preset : CANVAS_PRESETS) {
            String key = preset[0];
            String label = getString(Integer.parseInt(preset[1]));
            int ratioW = Integer.parseInt(preset[2]);
            int ratioH = Integer.parseInt(preset[3]);
            boolean selected = key.equals(currentPreset);

            SheetKit.Row row = SheetKit.row(requireContext(), null, label, selected,
                    SheetKit.Trail.CHECK, v -> {
                        if (callback != null) {
                            callback.onCanvasSelected(key);
                        }
                        dismiss();
                    });

            // Aspect ratio visual preview, leading the row where a glyph would sit.
            FrameLayout previewContainer = new FrameLayout(requireContext());
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                    previewSize, previewSize);
            previewLp.setMarginEnd((int) (14 * dp));
            previewContainer.setLayoutParams(previewLp);
            previewContainer.addView(createAspectPreview(ratioW, ratioH, previewSize, selected, dp));
            row.view.addView(previewContainer, 0);

            root.addView(row.view);
        }

        // Custom W×H row (road_map "canvas custom-resolution input"). Mirrors the
        // crop toolbar's Custom-ratio chip pattern (numeric-entry AlertDialog).
        boolean customSelected = currentPreset.startsWith(CUSTOM_PREFIX);
        SheetKit.Row customRow = SheetKit.row(requireContext(), "aspect_ratio",
                customSelected ? displayLabel(requireContext(), currentPreset)
                        : getString(R.string.studio_sheet_canvas_custom),
                customSelected, SheetKit.Trail.CHECK, v -> showCustomResolutionDialog());
        if (customRow.icon != null) {
            // Same 40dp slot as the previews above, so every label starts on one line.
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(previewSize, previewSize);
            iconLp.setMarginEnd((int) (14 * dp));
            customRow.icon.setLayoutParams(iconLp);
        }
        root.addView(customRow.view);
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
                borderPaint.setColor(selected ? Studio.ARMED : Studio.INK_OFF);

                fillPaint.setStyle(Paint.Style.FILL);
                fillPaint.setColor(selected ? Studio.alpha(Studio.ARMED, 0x33) : Studio.alpha(Studio.INK, 0x22));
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
     * The output resolution maintains the source's largest dimension and adjusts the other.
     *
     * @param preset    canvas preset key (e.g., "16_9", "9_16", "1_1")
     * @param srcWidth  source video width
     * @param srcHeight source video height
     * @return int[2] = {outputWidth, outputHeight}, even-aligned for encoding
     */
    public static int[] resolveCanvasDimensions(@NonNull String preset,
                                                 int srcWidth, int srcHeight) {
        int[] custom = parseCustomDims(preset);
        if (custom != null) {
            // Literal user-entered resolution — already even-aligned at entry time,
            // but re-clamp defensively in case a stale/hand-edited project.json isn't.
            return new int[]{(custom[0] / 2) * 2, (custom[1] / 2) * 2};
        }
        int ratioW, ratioH;
        switch (preset) {
            case "16_9":  ratioW = 16; ratioH = 9;  break;
            case "9_16":  ratioW = 9;  ratioH = 16; break;
            case "1_1":   ratioW = 1;  ratioH = 1;  break;
            case "4_3":   ratioW = 4;  ratioH = 3;  break;
            case "3_4":   ratioW = 3;  ratioH = 4;  break;
            case "4_5":   ratioW = 4;  ratioH = 5;  break;
            case "21_9":  ratioW = 21; ratioH = 9;  break;
            default: return new int[]{srcWidth, srcHeight}; // Original
        }

        // Use the larger source dimension as the base
        int maxDim = Math.max(srcWidth, srcHeight);
        int outW, outH;
        if (ratioW >= ratioH) {
            outW = maxDim;
            outH = Math.round((float) maxDim * ratioH / ratioW);
        } else {
            outH = maxDim;
            outW = Math.round((float) maxDim * ratioW / ratioH);
        }

        // Ensure even dimensions (required by video encoders)
        outW = (outW / 2) * 2;
        outH = (outH / 2) * 2;

        return new int[]{outW, outH};
    }
}
