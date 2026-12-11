package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.google.gson.JsonObject;

import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * P017: the one "Saved looks" row a Studio drawer drops in to save its settings as a preset and
 * reuse them. A "＋ Save look" chip names and keeps the current settings; each saved one is a
 * chip — tap puts it on, long-press deletes it (asked first). The drawer says what its settings
 * are ({@link Tool}); the store and the row are shared, so the next drawer is a few lines.
 */
public final class PresetRow {

    /** What a drawer hands the row. */
    public interface Tool {
        /** The current settings to save. */
        @NonNull JsonObject capture();
        /** Put saved settings on; false when they cannot be read (the row says so). */
        boolean apply(@NonNull JsonObject settings, @NonNull String name);
    }

    private PresetRow() { }

    /**
     * @param kind    the tool's store entry, e.g. {@code "textlook"}
     * @param rebuild re-draw the drawer (called after a save or delete; an apply asks the tool)
     */
    @NonNull
    public static View build(@NonNull Context ctx, @NonNull String kind, @NonNull Tool tool,
                             @NonNull Runnable rebuild) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(TextOverlayDrawer.Kit.sectionLabel(ctx, ctx.getString(R.string.preset_row_label)));

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.HORIZONTAL);

        TextView save = TextOverlayDrawer.Kit.chip(ctx, ctx.getString(R.string.preset_row_save));
        ObjectDrawer.Kit.describe(save, ctx.getString(R.string.preset_row_save_hint));
        save.setOnClickListener(v -> askName(ctx, kind, tool, rebuild));
        list.addView(save);

        List<String> names = UserPresets.names(ctx, kind);
        for (String name : names) {
            TextView c = TextOverlayDrawer.Kit.chip(ctx, name);
            // Description only, no tooltip: long-press is this chip's delete gesture, and the
            // compat tooltip rides the long-click below API 26 (same reason as FxPanel's looks).
            c.setContentDescription(ctx.getString(R.string.preset_row_chip_desc, name));
            c.setOnClickListener(v -> {
                JsonObject s = UserPresets.load(ctx, kind, name);
                if (s == null || !tool.apply(s, name)) {
                    JoyToast.error(ctx, ctx.getString(R.string.preset_row_cannot_read, name),
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            });
            c.setOnLongClickListener(v -> {
                StudioDialog.danger(ctx).kind(DialogKind.DELETE)
                        .setTitle(ctx.getString(R.string.preset_row_delete_confirm, name))
                        .setPositiveButton(R.string.universal_delete, (dlg, w) -> {
                            UserPresets.delete(ctx, kind, name);
                            rebuild.run();
                        })
                        .setNegativeButton(R.string.universal_cancel, null)
                        .show();
                return true;
            });
            list.addView(c);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(list);
        wrap.addView(scroll);
        return wrap;
    }

    private static void askName(@NonNull Context ctx, @NonNull String kind, @NonNull Tool tool,
                                @NonNull Runnable rebuild) {
        final android.widget.EditText input = new android.widget.EditText(ctx);
        input.setHint(R.string.preset_row_name_hint);
        input.setSingleLine(true);
        StudioDialog.builder(ctx).kind(DialogKind.NAME)
                .setTitle(R.string.preset_row_save)
                .setView(input)
                .setPositiveButton(R.string.preset_row_keep, (dlg, w) -> {
                    String name = PresetBlob.cleanName(input.getText().toString());
                    if (name == null) return;
                    UserPresets.save(ctx, kind, name, tool.capture());
                    rebuild.run();
                    JoyToast.done(ctx, ctx.getString(R.string.preset_row_saved, name),
                            android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.universal_cancel, null)
                .show();
    }
}
