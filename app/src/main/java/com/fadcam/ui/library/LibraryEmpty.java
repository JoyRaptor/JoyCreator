package com.fadcam.ui.library;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * What an empty view says. One friendly line per kind ("No drawings yet. Joy Brush keeps every one
 * here."), or, when a search or the Shared in chip emptied it, what narrowed it, with one quiet
 * button that shows everything again.
 */
final class LibraryEmpty {

    private LibraryEmpty() {}

    /** @param inTrash how many deleted things the search matches: they are one tap away, through {@code trash} */
    static void paint(@NonNull LinearLayout box, @NonNull LibraryFilter f, int inTrash, @NonNull Runnable trash,
                      @NonNull Runnable showAll) {
        Context c = box.getContext();
        box.removeAllViews();
        int[] pair = LibraryKindStyle.colours(c, f.kind());
        TextView glyph = LibraryViews.glyph(c, 34f, Studio.alpha(pair[0], 0x99));
        LibraryKindArt.show(glyph, f.kind(), LibraryKindStyle.glyph(f.kind()));   // ICON-a
        box.addView(glyph);

        String line;
        if (!f.query().isEmpty()) line = c.getString(R.string.library_empty_search, f.query());
        else if (f.shared() == LibraryFilter.Shared.ONLY) line = c.getString(R.string.library_empty_shared_only);
        else line = c.getString(LibraryKindStyle.empty(f.kind()));
        box.addView(words(c, line));

        if (inTrash > 0) {
            android.view.View open = SheetKit.pillButton(c, c.getString(R.string.library_find_in_trash, inTrash), false, v -> trash.run());
            box.addView(open);
            ((LinearLayout.LayoutParams) open.getLayoutParams()).bottomMargin =
                    Math.round(8 * c.getResources().getDisplayMetrics().density);
        }
        if (f.narrowed() || f.kind() != null) {
            View all = SheetKit.pillButton(c, c.getString(R.string.library_empty_show_all), false, v -> showAll.run());
            box.addView(all);
        }
    }

    /** LIB-MESS (12-23): the folder can't be reached (its permission cleared, its card out): the work is safe, and the way back. */
    static void paintAway(@NonNull LinearLayout box, @NonNull Runnable settings) {
        Context c = box.getContext();
        box.removeAllViews();
        box.addView(LibraryViews.glyph(c, 34f, Studio.alpha(Studio.INK_DIM, 0x99)));
        ((TextView) box.getChildAt(0)).setText("folder_open");
        box.addView(words(c, c.getString(R.string.library_empty_away)));
        box.addView(SheetKit.pillButton(c, c.getString(R.string.library_empty_away_open), false, v -> settings.run()));
    }

    @NonNull
    private static TextView words(@NonNull Context c, @NonNull String line) {
        TextView words = new TextView(c);
        words.setText(line);
        words.setTextColor(Studio.INK_DIM);
        words.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f);
        Type.body(words, Type.REGULAR);
        words.setGravity(Gravity.CENTER);
        words.setLineSpacing(0, 1.25f);
        words.setPadding(0, LibraryViews.dp(c, 10), 0, LibraryViews.dp(c, 14));
        return words;
    }
}
