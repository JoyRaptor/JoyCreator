package com.fadcam.ui.library;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * Long-press on a card: what it is, where it lives, and what can be done to it ({@link LibraryActions}
 * decides which). Also shown on a tap when nothing in the app opens the thing (a font).
 *
 * <p>Move to Trash takes two taps on the same row, the second one where the thumb already is; no
 * dialog in the way. Rename turns the sheet into a name field in place.</p>
 */
final class LibraryItemSheet {

    interface Listener {
        void onOpen(@NonNull LibraryItem it);
        void onDone(@NonNull String message, boolean changed);
        /** After Move to Trash: {@code added} is what went to Trash, for Undo. */
        default void onTrashed(@NonNull String message, boolean changed, @NonNull java.util.List<com.fadcam.model.TrashItem> added) {
            onDone(message, changed);
        }
        /** LIB-m3: a rename done, with one Undo that takes it (and everything that followed it) back. */
        default void onUndoable(@NonNull String message, @NonNull LibraryActions.Undo undo) { onDone(message, true); }
        /** Tags were saved (once per press); the list reads them again when the sheet closes. */
        default void onTagsChanged(@NonNull ProjectTags tags) { }
    }

    private LibraryItemSheet() {}

    static void show(@NonNull Context c, @NonNull LibraryItem it, @NonNull Listener l) {
        show(c, it, java.util.Collections.emptyList(), l);
    }

    /** @param allTags every tag the person uses, offered for picking in Tags */
    static void show(@NonNull Context c, @NonNull LibraryItem it, @NonNull java.util.List<String> allTags,
                     @NonNull Listener l) {
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        // LIB-sheet (12-11): open all the way, so on a short screen (the Fold's inner panel, a phone turned sideways)
        // nothing waits below the edge behind a half-open sheet; what still does not fit scrolls (below).
        SheetKit.install(d, sheet -> {
            com.google.android.material.bottomsheet.BottomSheetBehavior<View> b =
                    com.google.android.material.bottomsheet.BottomSheetBehavior.from(sheet);
            b.setSkipCollapsed(true);
            b.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        });
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));

        SheetKit.Header header = SheetKit.header(c, it.name, c.getString(LibraryKindStyle.tag(it)));
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);
        root.addView(SheetKit.subtitle(c, details(c, it)));

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.VERTICAL);
        root.addView(actions);

        boolean opens = it.fileKind != FileKind.FONT && it.fileKind != FileKind.PLUGIN;
        if (it.trouble != null) {
            // the line above says why it does not open
        } else if (opens) {
            actions.addView(SheetKit.row(c, "open_in_new", c.getString(R.string.library_action_open), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); l.onOpen(it); }).view);
        } else {
            actions.addView(SheetKit.subtitle(c, c.getString(R.string.library_nowhere_to_open)));
        }
        // DOC-1v: straight to the camera with these words ready under the lens
        if (it.trouble == null && it.folderPath != null && com.fadcam.joyfolder.DocText.isDoc(it.folderPath) && c instanceof android.app.Activity
                && !com.fadcam.launch.LaunchGate.hidden(c, "room_capture")) {
            actions.addView(SheetKit.row(c, "videocam", c.getString(R.string.library_action_film_words), false, SheetKit.Trail.NONE,
                    v -> { d.dismiss(); com.fadcam.ui.capture.CaptureFragment.film((android.app.Activity) c, it.folderPath); }).view);
        }
        if (LibraryActions.canExportLook(it) && c instanceof android.app.Activity) {
            actions.addView(SheetKit.row(c, "ios_share", "Export as a picture, video or sheet", false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryActions.exportLook((android.app.Activity) c, it); }).view);
        }
        if (LibraryActions.canSaveToGallery(it)) {
            actions.addView(SheetKit.row(c, "file_download", c.getString(R.string.library_action_save_gallery), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryActions.saveToGallery(c, it, l::onDone); }).view);
        }
        // REB-REC 12-09: the classic Records' "Open with...": hand a video or picture to another app (always the chooser).
        if (LibraryActions.canOpenWith(it)) {
            actions.addView(SheetKit.row(c, "open_in_browser", c.getString(R.string.video_menu_open_with), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryOpener.openWithChooser(c, it); }).view);
        }
        // EVD-a: a picture becomes a new JoyBrush drawing at its own size, the picture its bottom layer.
        if (it.uri != null && it.isImage()) {
            actions.addView(SheetKit.row(c, "brush", "Paint in JoyBrush", false, SheetKit.Trail.NONE, v -> {
                d.dismiss();
                c.startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.fromPicture(c, android.net.Uri.parse(it.uri)));
            }).view);
        }
        if (LibraryActions.canOpenInStudio(it)) {
            SheetKit.Row studio = SheetKit.row(c, "movie_edit", c.getString(R.string.library_action_open_studio), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryActions.openInStudio(c, it); });
            // ICON-a: the house's Send-to-Studio art (Studio with an arrow), tinted like the other rows' glyphs.
            if (studio.icon != null) {
                com.fadcam.ui.faditor.util.GlyphArt.show(studio.icon, com.fadcam.studiokit.R.drawable.ic_send_to_studio, "movie_edit");
            }
            actions.addView(studio.view);
        }
        if (LibraryStoryPin.applies(it)) LibraryStoryPin.addRow(c, d, actions, it, l);   // FLD-d
        if (LibraryDoor.logRows) {   // debug RoomDoor: say where each row is, once laid out and relabelled
            LibraryDoor.logRows = false;
            actions.postDelayed(() -> LibraryDoor.logRows(actions), 1500);
        }
        if (LibraryActions.canShowDetails(it)) {
            actions.addView(SheetKit.row(c, "info", c.getString(R.string.library_action_details), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryActions.showDetails(c, it); }).view);
        }
        if (LibraryActions.canTag(it)) {
            String words = it.tags.isEmpty() ? c.getString(R.string.library_action_tags_add)
                    : c.getString(R.string.library_action_tags_some, android.text.TextUtils.join(", ", it.tags));
            final ProjectTags[] latest = {null};
            d.setOnDismissListener(x -> { if (latest[0] != null) l.onTagsChanged(latest[0]); });
            actions.addView(SheetKit.row(c, "label", words, false, SheetKit.Trail.NONE,
                    v -> LibraryTagEditor.show(c, d, actions, it, allTags, tags -> latest[0] = tags)).view);
        }
        if (LibraryActions.canRename(it)) {
            actions.addView(SheetKit.row(c, "edit", c.getString(R.string.library_action_rename), false,
                    SheetKit.Trail.NONE, v -> showRename(c, d, actions, it,
                            name -> LibraryActions.rename(c, it, name, new LibraryActions.Done() {
                                @Override public void onDone(@NonNull String message, boolean changed) { l.onDone(message, changed); }
                                @Override public void onUndoable(@NonNull String message, @NonNull LibraryActions.Undo undo) { l.onUndoable(message, undo); }
                            }))).view);
        }
        if (LibraryActions.canMove(it)) {   // LIB-v5: another folder of the Joy Creator folder, one tap
            actions.addView(SheetKit.row(c, "drive_file_move", c.getString(R.string.library_action_move), false,
                    SheetKit.Trail.NONE, v -> {
                        d.dismiss();
                        LibraryMoveSheet.show(c, it, (message, now) -> l.onDone(message, now != null));
                    }).view);
        }
        if (it.isVideo() && it.uri != null) {   // LIB-m1 (owner 12-17): the sound as its own file, beside the video
            for (VideoKeep.Sound kind : VideoKeep.Sound.values()) {
                actions.addView(SheetKit.row(c, "music_note", c.getString(kind == VideoKeep.Sound.M4A
                                ? R.string.keep_save_sound_m4a : R.string.keep_save_sound_mp3), false,
                        SheetKit.Trail.NONE, v -> {
                            d.dismiss();
                            com.fadcam.ui.dialogkit.JoyToast.makeText(c, R.string.keep_sound_working, android.widget.Toast.LENGTH_SHORT).show();
                            VideoKeepRun.saveSound(c, it.uri, it.fileName != null ? it.fileName : it.name, it.folderPath, kind,
                                    (rel, said) -> l.onDone(said, rel != null));
                        }).view);
            }
        }
        if (LibraryActions.canShare(it)) {
            actions.addView(SheetKit.row(c, "share", c.getString(R.string.library_action_share), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); LibraryActions.share(c, it); }).view);
        }
        // A project that was ever saved over somebody else's work keeps what it replaced; this is
        // the way back to it (SAFE-1). Only offered when there is something to bring back.
        if (KeptCopiesSheet.hasAny(c, it)) {
            actions.addView(SheetKit.row(c, "history", c.getString(R.string.kept_copies_row), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); KeptCopiesSheet.show(c, it, l::onDone); }).view);
        }
        // P084: the copies the folder kept each time this was saved over (looked up when tapped: listing the folder
        // here would hold up the sheet)
        if (EarlierVersionsSheet.applies(it)) {
            actions.addView(SheetKit.row(c, "history", c.getString(R.string.versions_row), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); EarlierVersionsSheet.show(c, it, l::onDone); }).view);
        }
        if (LibraryActions.canTrash(it)) {
            final boolean[] armed = {false};
            final SheetKit.Row[] holder = new SheetKit.Row[1];
            holder[0] = SheetKit.row(c, "delete_outline", c.getString(R.string.library_action_trash), false,
                    SheetKit.Trail.NONE, v -> {
                        if (!armed[0]) {
                            armed[0] = true;
                            holder[0].label.setText(R.string.library_action_trash_confirm);
                            SheetKit.label(holder[0].view, c.getString(R.string.library_action_trash_confirm));
                            SheetKit.tintRow(holder[0], Studio.DANGER, true);
                            return;
                        }
                        d.dismiss();
                        LibraryActions.trash(c, it, l::onTrashed);
                    });
            SheetKit.tintRow(holder[0], Studio.CAREFUL, false);
            actions.addView(holder[0].view);
        }
        // LIB-sheet: the rows scroll when the sheet is taller than the screen; before, the last ones (Move to Trash)
        // could not be reached sideways (349 on the Fold found it below the edge)
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(c);
        scroll.setFillViewport(false);
        scroll.addView(root, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        d.setContentView(SheetKit.fitNavBar(scroll));
        d.show();
    }

    /** "In your Joy Creator folder · Recordings", then size and date, one line each. */
    @NonNull
    private static String details(@NonNull Context c, @NonNull LibraryItem it) {
        String where;
        if (it.folderPath != null) {
            String dir = Placement.parentOf(it.folderPath);
            where = dir.isEmpty() ? c.getString(R.string.library_where_folder_top)
                    : c.getString(R.string.library_where_folder, dir);
        } else if (it.parentName != null) {
            where = c.getString(R.string.library_where_project, it.parentName);
        } else if (it.uri != null && it.uri.startsWith("content:")) {
            where = c.getString(R.string.library_where_elsewhere);   // a recording location the user picked
        } else {
            where = c.getString(R.string.library_where_app);
        }
        if (it.inPack && it.parentName != null) where = c.getString(R.string.library_where_pack, it.parentName);
        String size = LibraryFormat.size(c, it.size);
        String when = LibraryFormat.date(c, it.modified);
        String out = where + "\n" + (size.isEmpty() ? when : c.getString(R.string.library_meta, size, when));
        if (it.trouble != null) out += "\n" + LibraryOpener.troubleWords(c, it);
        // A project's voiceovers go with it (owner ruling d), with what they take up (FILE-d second half).
        if (it.voiceovers > 0) {
            String vs = c.getResources().getQuantityString(R.plurals.library_voiceovers, it.voiceovers, it.voiceovers);
            String vb = LibraryFormat.size(c, it.voiceoverBytes);
            out += "\n" + (vb.isEmpty() ? vs : c.getString(R.string.library_meta, vs, vb));
        }
        return out;
    }

    /**
     * LIB-v3/v5: Rename on its own (the player's Joybot button): the same name field as the Library's sheet, in a sheet
     * of its own; {@code onName} gets what was typed when it differs.
     */
    public static void renameOnly(@NonNull Context c, @NonNull LibraryItem it,
                                  @NonNull java.util.function.Consumer<String> onName) {
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, null);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.library_action_rename), it.name);
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);
        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.VERTICAL);
        root.addView(actions);
        d.setContentView(root);
        showRename(c, d, actions, it, onName);
        d.show();
    }

    /** The action rows give way to a name field and one Rename button. */
    private static void showRename(@NonNull Context c, @NonNull BottomSheetDialog d,
                                   @NonNull LinearLayout actions, @NonNull LibraryItem it,
                                   @NonNull java.util.function.Consumer<String> onName) {
        actions.removeAllViews();
        EditText field = new EditText(c);
        field.setText(it.name);
        field.setSelectAllOnFocus(true);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint(R.string.library_rename_hint);
        field.setHintTextColor(Studio.INK_FAINT);
        field.setTextColor(Studio.INK);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, SheetKit.ROW_SP);
        Type.body(field, Type.REGULAR);
        field.setBackground(LibraryViews.fill(Studio.RAISED, SheetKit.dp(c, SheetKit.ROW_RADIUS_DP)));
        field.setPadding(SheetKit.dp(c, 14), SheetKit.dp(c, 12), SheetKit.dp(c, 14), SheetKit.dp(c, 12));
        SheetKit.label(field, c.getString(R.string.library_rename_hint));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.setMargins(SheetKit.dp(c, SheetKit.ROW_INSET_DP), SheetKit.dp(c, 4), SheetKit.dp(c, SheetKit.ROW_INSET_DP), 0);
        actions.addView(field, fLp);

        Runnable save = () -> {
            String name = field.getText().toString().trim();
            if (name.isEmpty() || name.equals(it.name)) { d.dismiss(); return; }
            d.dismiss();
            onName.accept(name);
        };
        View button = SheetKit.pillButton(c, c.getString(R.string.library_action_rename), true, v -> save.run());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.gravity = android.view.Gravity.END;
        bLp.setMargins(0, SheetKit.dp(c, 10), SheetKit.dp(c, SheetKit.ROW_INSET_DP), 0);
        actions.addView(button, bLp);
        field.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_DONE || LibraryViews.enterKey(ev)) { save.run(); return true; }
            return false;
        });
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        field.requestFocus();
        field.post(() -> {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }
}
