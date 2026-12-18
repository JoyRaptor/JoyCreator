package com.fadcam.ui.library;

import android.content.Context;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * The options button's sheet: only the ways out (sort and view live in the header as cycles): Trash, the classic Records
 * screen and the classic Studio list (owner ruling f: they stay whole and reachable until this one
 * is better in every way).
 */
final class LibraryOptionsSheet {

    interface Listener {
        void onTrash();
        void onClassic();
        void onClassicStudio();
        /** Paste a picture copied in another app (SHELL-25). */
        void onPastePicture();
        /** Open (making it first if needed) the demo project (SHELL-38). */
        void onDemoProject();
        /** The pack manager (PACK-1): installed Joy packs, Remove and Put back. */
        void onPacks();
    }

    private LibraryOptionsSheet() {}

    static void show(@NonNull Context c, @NonNull Listener l) {
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, null);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));

        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.library_options_title), null);
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);

        root.addView(SheetKit.sectionLabel(c, c.getString(R.string.library_add), 0));
        SheetKit.Row paste = SheetKit.row(c, "content_paste", c.getString(R.string.library_paste_picture),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onPastePicture(); });
        SheetKit.label(paste.view, c.getString(R.string.hover_library_paste_picture));
        root.addView(paste.view);
        SheetKit.Row demo = SheetKit.row(c, "play_circle", c.getString(R.string.library_demo_project),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onDemoProject(); });
        SheetKit.label(demo.view, c.getString(R.string.hover_library_demo_project));
        root.addView(demo.view);
        root.addView(SheetKit.sectionLabel(c, c.getString(R.string.library_more), 0));
        SheetKit.Row packs = SheetKit.row(c, "inventory_2", c.getString(R.string.library_packs_row),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onPacks(); });
        SheetKit.label(packs.view, c.getString(R.string.hover_library_packs_row));
        root.addView(packs.view);
        SheetKit.Row backup = SheetKit.row(c, "backup", c.getString(R.string.backup_library_row),   // BAK-1
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); c.startActivity(com.fadcam.joyfolder.studio.BackupActivity.intent(c)); });
        SheetKit.label(backup.view, c.getString(R.string.hover_backup_library_row));
        root.addView(backup.view);
        root.addView(SheetKit.row(c, "delete_outline", c.getString(R.string.library_open_trash),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onTrash(); }).view);
        root.addView(SheetKit.row(c, "history", c.getString(R.string.library_classic),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onClassic(); }).view);
        root.addView(SheetKit.row(c, "movie_edit", c.getString(R.string.projects_classic_list),
                false, SheetKit.Trail.CHEVRON, v -> { d.dismiss(); l.onClassicStudio(); }).view);

        d.setContentView(SheetKit.fitNavBar(root));
        d.show();
    }
}
