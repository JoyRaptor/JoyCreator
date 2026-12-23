package com.fadcam.ui.faditor;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.ui.type.Type;

import java.util.List;

/**
 * A sheet's choices as tiles, all in view: a picture over a short name, the full name on hover. The one in use is
 * filled cyan with its picture cut out, as everywhere else.
 */
final class SheetTiles {

    private SheetTiles() {}

    /** One tile. {@code art} sits over {@code name}; {@code full} is the hover and spoken label. */
    @NonNull
    static LinearLayout tile(@NonNull Context c, @NonNull View art, @NonNull CharSequence name,
                             @NonNull CharSequence full, boolean on, @NonNull Runnable onTap) {
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setMinimumHeight(SheetKit.dp(c, 66));
        tile.setPadding(SheetKit.dp(c, 3), SheetKit.dp(c, 8), SheetKit.dp(c, 3), SheetKit.dp(c, 7));
        tile.setBackground(on ? SheetKit.litBackground(c) : SheetKit.rowBackground(c));
        tile.setClickable(true);
        tile.setFocusable(true);
        SheetKit.press(tile);
        tile.addView(art);
        TextView t = new TextView(c);
        t.setText(name);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextColor(on ? Studio.ON_GO : Studio.INK);
        Type.body(t, on ? Type.SEMIBOLD : Type.REGULAR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = SheetKit.dp(c, 4);
        tile.addView(t, lp);
        SheetKit.label(tile, full);
        tile.setSelected(on);
        tile.setOnClickListener(v -> onTap.run());
        return tile;
    }

    /** A material glyph as a tile's picture. */
    @NonNull
    static TextView glyph(@NonNull Context c, @NonNull String ligature, boolean on) {
        TextView g = new TextView(c);
        g.setTypeface(SheetKit.icons(c));
        g.setText(ligature);
        g.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        g.setGravity(Gravity.CENTER);
        g.setTextColor(on ? Studio.ON_GO : Studio.INK);
        g.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return g;
    }

    /** The tiles in rows of {@code columns}, each the same width; a short last row keeps that width. */
    @NonNull
    static LinearLayout grid(@NonNull Context c, @NonNull List<View> tiles, int columns) {
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        int gap = SheetKit.dp(c, 3), side = SheetKit.dp(c, 9);
        grid.setPadding(side, 0, side, 0);
        for (int from = 0; from < tiles.size(); from += columns) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            for (int i = from; i < from + columns; i++) {
                View v = i < tiles.size() ? tiles.get(i) : new View(c);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(gap, gap, gap, gap);
                row.addView(v, lp);
            }
            grid.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return grid;
    }
}
