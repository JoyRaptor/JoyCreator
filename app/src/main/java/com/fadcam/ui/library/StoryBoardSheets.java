package com.fadcam.ui.library;

import android.app.Activity;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * The Story Board's sheets and small questions (FLD-d): a card's sheet (open, note, tags, take it off the board),
 * the board switcher under the title (J2: a board per story), and a one-line text box for names, notes and tags.
 */
final class StoryBoardSheets {

    interface Text {
        void done(@NonNull String words);
    }

    interface CardActions {
        void open(@NonNull StoryBoard.Card card);
        void note(@NonNull StoryBoard.Card card);
        void addTag(@NonNull StoryBoard.Card card);
        void removeTag(@NonNull StoryBoard.Card card, @NonNull String tag);
        void takeOff(@NonNull StoryBoard.Card card);
    }

    interface BoardPick {
        void pick(@NonNull StoryBoard b);
        void newBoard();
        /** FLD-d3: two or three cards across. */
        void across(boolean three);
    }

    private StoryBoardSheets() {}

    /** The rows scroll when the sheet is taller than the screen: with a long note, many tags or a sideways phone the last were out of reach. */
    private static android.view.View scrolling(@NonNull LinearLayout root) {
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(root.getContext());
        scroll.addView(root, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        return SheetKit.fitNavBar(scroll);
    }

    @NonNull
    static android.app.Dialog card(@NonNull Activity a, @NonNull StoryBoard.Card card, int place, @Nullable LibraryItem it,
                     @NonNull String shownName, @NonNull CardActions l) {
        BottomSheetDialog d = new BottomSheetDialog(a, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, null);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(a, 16));
        boolean isNote = card.kind == StoryBoard.Kind.NOTE;
        SheetKit.Header header = SheetKit.header(a, isNote ? a.getString(R.string.storyboard_note_title) : shownName,
                a.getString(R.string.storyboard_place, place));
        header.addTrailing(SheetKit.closeButton(a, d::dismiss));
        root.addView(header.view);
        if (card.note != null && !isNote) root.addView(SheetKit.subtitle(a, "“" + card.note + "”"));
        if (it != null && it.uri != null) {
            root.addView(SheetKit.row(a, "open_in_new", a.getString(R.string.library_action_open), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); l.open(card); }).view);
        }
        root.addView(SheetKit.row(a, "sticky_note_2", a.getString(isNote ? R.string.storyboard_edit_note
                        : card.note == null ? R.string.storyboard_add_card_note : R.string.storyboard_edit_card_note),
                false, SheetKit.Trail.NONE, v -> { d.dismiss(); l.note(card); }).view);
        root.addView(SheetKit.row(a, "sell", a.getString(R.string.storyboard_add_tag), false, SheetKit.Trail.NONE,
                v -> { d.dismiss(); l.addTag(card); }).view);
        for (String t : card.tags) {
            final String tag = t;
            root.addView(SheetKit.row(a, "close", a.getString(R.string.storyboard_remove_tag, t), false,
                    SheetKit.Trail.NONE, v -> { d.dismiss(); l.removeTag(card, tag); }).view);
        }
        SheetKit.Row off = SheetKit.row(a, "remove_circle_outline", a.getString(R.string.storyboard_take_off), false,
                SheetKit.Trail.NONE, v -> { d.dismiss(); l.takeOff(card); });
        root.addView(off.view);
        if (!isNote) root.addView(SheetKit.subtitle(a, a.getString(R.string.storyboard_take_off_note)));
        d.setContentView(scrolling(root));
        d.show();
        return d;
    }

    @NonNull
    static android.app.Dialog boards(@NonNull Activity a, @NonNull List<StoryBoard> boards, @Nullable String currentId,
                       boolean three, @NonNull BoardPick l) {
        BottomSheetDialog d = new BottomSheetDialog(a, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, null);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(a, 16));
        SheetKit.Header header = SheetKit.header(a, a.getString(R.string.storyboard_boards_title),
                a.getResources().getQuantityString(R.plurals.storyboard_board_count, boards.size(), boards.size()));
        header.addTrailing(SheetKit.closeButton(a, d::dismiss));
        root.addView(header.view);
        for (int i = boards.size() - 1; i >= 0; i--) {
            final StoryBoard b = boards.get(i);
            int n = b.cards().size();
            SheetKit.Row r = SheetKit.row(a, "dashboard", b.name, b.id.equals(currentId), SheetKit.Trail.NONE,
                    v -> { d.dismiss(); l.pick(b); });
            r.label.setText(b.name + "  ·  " + a.getResources().getQuantityString(R.plurals.storyboard_card_count, n, n));
            root.addView(r.view);
        }
        root.addView(SheetKit.row(a, "add", a.getString(R.string.storyboard_new_board), false, SheetKit.Trail.NONE,
                v -> { d.dismiss(); l.newBoard(); }).view);
        // FLD-d3 (owner 12-29): the size of the cards is the person's to set; the row says what a tap will do
        root.addView(SheetKit.row(a, "view_module", a.getString(three ? R.string.storyboard_across_two
                : R.string.storyboard_across_three), false, SheetKit.Trail.NONE, v -> { d.dismiss(); l.across(!three); }).view);
        root.addView(SheetKit.subtitle(a, a.getString(R.string.storyboard_across_note)));
        d.setContentView(scrolling(root));
        d.show();
        return d;
    }

    /** A one-line (or, for notes, a few-line) text box; Done gives the words when there are any, or none with {@code mayBeEmpty}. */
    @NonNull
    static android.app.Dialog ask(@NonNull Activity a, int title, int hint, @Nullable String start, int max, boolean lines,
                    boolean mayBeEmpty, @NonNull Text l) {
        EditText field = new EditText(a);
        field.setHint(hint);
        field.setTextColor(Studio.INK);
        field.setHintTextColor(Studio.INK_FAINT);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (lines ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (!lines) field.setSingleLine(true);
        else field.setMaxLines(6);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        if (start != null) {
            field.setText(start);
            field.setSelection(field.getText().length());
        }
        int pad = SheetKit.dp(a, 20);
        LinearLayout box = new LinearLayout(a);
        box.setPadding(pad, SheetKit.dp(a, 8), pad, 0);
        box.addView(field, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        androidx.appcompat.app.AlertDialog dlg = StudioDialog.builder(a)
                .setTitle(title)
                .setView(box)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.storyboard_done, (di, w) -> {
                    String t = field.getText().toString().trim();
                    if (mayBeEmpty || !t.isEmpty()) l.done(t);
                })
                .show();
        field.requestFocus();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        return dlg;
    }
}
