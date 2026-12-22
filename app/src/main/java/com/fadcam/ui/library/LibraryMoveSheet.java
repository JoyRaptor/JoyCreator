package com.fadcam.ui.library;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * LIB-v5 (owner 12-17: "know where it is and move it if I need to"): Move to, as one list of the Joy Creator folder's
 * folders, the one it is in ticked. One tap on another moves it there. Used by the Library's sheet and the player.
 */
public final class LibraryMoveSheet {
    private static final String TAG = "LibraryMoveSheet";

    private LibraryMoveSheet() {}

    /** Lists the folders (on the folder thread), then shows the sheet; {@code done} hears how the move went. */
    public static void show(@NonNull Context c, @NonNull LibraryItem it, @NonNull LibraryActions.Moved done) {
        LibraryActions.places(c, it, (here, folders) -> open(c, it, here, folders, done));
    }

    private static void open(@NonNull Context c, @NonNull LibraryItem it, @NonNull String here,
                             @NonNull List<String> folders, @NonNull LibraryActions.Moved done) {
        if (c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed())) return;
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, sheet -> {
            BottomSheetBehavior<View> b = BottomSheetBehavior.from(sheet);
            b.setSkipCollapsed(true);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.library_move_title), it.name);
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);

        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        String top = c.getString(R.string.library_move_top);
        for (String dir : folders) {
            boolean isHere = dir.equalsIgnoreCase(here);
            String words = LibraryMoves.readable(dir, top);
            SheetKit.Row r = SheetKit.row(c, dir.isEmpty() ? "home" : "folder", words, isHere,
                    isHere ? SheetKit.Trail.CHECK : SheetKit.Trail.NONE, v -> {
                        d.dismiss();
                        if (isHere) return;
                        FLog.i(TAG, "move " + it.folderPath + " -> '" + dir + "'");
                        LibraryActions.move(c, it, dir, done);
                    });
            if (isHere) r.view.setContentDescription(words + ", " + c.getString(R.string.library_move_here));
            rows.addView(r.view);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        root.addView(scroll);
        d.setContentView(root);
        d.show();
        if (com.fadcam.BuildConfig.DEBUG) logRows(rows);
    }

    /** Debug door (emulator checks): where each folder row sits, once laid out. */
    private static void logRows(@NonNull LinearLayout rows) {
        rows.postDelayed(() -> {
            for (int i = 0; i < rows.getChildCount(); i++) {
                View v = rows.getChildAt(i);
                int[] at = new int[2];
                v.getLocationOnScreen(at);
                FLog.d(TAG, "row '" + v.getContentDescription() + "' at " + (at[0] + v.getWidth() / 2) + ","
                        + (at[1] + v.getHeight() / 2));
            }
        }, 700);
    }
}
