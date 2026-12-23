package com.fadcam.ui.library;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;

/**
 * The item sheet's Tags, in place of its action rows (as Rename does): every tag the person uses in one
 * row of chips, ON (solid cyan, icon cut out) where this project carries it; a tap puts a tag on or takes
 * it off, and is saved at once to Tags.json (one press, one change; a second tap undoes it). Below, a
 * field for a new tag. W1-P082.
 */
final class LibraryTagEditor {

    interface Changed {
        void onTags(@NonNull ProjectTags tags);
    }

    private final Context c;
    private final LibraryItem it;
    private final Changed changed;
    private final List<String> mine;
    private final List<String> all;
    private final LinearLayout chips;
    private boolean busy;

    private LibraryTagEditor(@NonNull Context c, @NonNull LibraryItem it, @NonNull List<String> allTags,
                             @NonNull LinearLayout chips, @NonNull Changed changed) {
        this.c = c;
        this.it = it;
        this.changed = changed;
        this.chips = chips;
        mine = new ArrayList<>(it.tags);
        all = new ArrayList<>(allTags);
        for (String t : mine) addIfNew(all, t);
    }

    /** Replace the sheet's actions with the tag editor. */
    static void show(@NonNull Context c, @NonNull BottomSheetDialog d, @NonNull LinearLayout actions,
                     @NonNull LibraryItem it, @NonNull List<String> allTags, @NonNull Changed changed) {
        actions.removeAllViews();
        actions.addView(SheetKit.subtitle(c, c.getString(R.string.library_tags_help)));

        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(HorizontalScrollView.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SheetKit.dp(c, SheetKit.ROW_INSET_DP), SheetKit.dp(c, 6), SheetKit.dp(c, SheetKit.ROW_INSET_DP), SheetKit.dp(c, 6));
        scroll.addView(row);
        actions.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LibraryTagEditor ed = new LibraryTagEditor(c, it, allTags, row, changed);
        ed.paint();

        // ── a new tag ──
        LinearLayout add = new LinearLayout(c);
        add.setOrientation(LinearLayout.HORIZONTAL);
        add.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.setMargins(SheetKit.dp(c, SheetKit.ROW_INSET_DP), SheetKit.dp(c, 6), SheetKit.dp(c, SheetKit.ROW_INSET_DP), 0);
        actions.addView(add, aLp);
        EditText field = new EditText(c);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint(R.string.library_tags_new_hint);
        field.setHintTextColor(Studio.INK_FAINT);
        field.setTextColor(Studio.INK);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, SheetKit.ROW_SP);
        Type.body(field, Type.REGULAR);
        field.setBackground(LibraryViews.fill(Studio.RAISED, SheetKit.dp(c, SheetKit.ROW_RADIUS_DP)));
        field.setPadding(SheetKit.dp(c, 14), SheetKit.dp(c, 10), SheetKit.dp(c, 14), SheetKit.dp(c, 10));
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(ProjectTags.MAX_TAG)});
        SheetKit.label(field, c.getString(R.string.library_tags_new_hint));
        add.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Runnable addTyped = () -> {
            String tag = ProjectTags.clean(field.getText().toString());
            if (tag.isEmpty()) return;
            field.setText("");
            ed.set(tag, true);
        };
        android.view.View addBtn = SheetKit.pillButton(c, c.getString(R.string.library_tags_add), false, v -> addTyped.run());
        SheetKit.label(addBtn, c.getString(R.string.library_tags_add_tip));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.setMarginStart(SheetKit.dp(c, 8));
        add.addView(addBtn, bLp);
        field.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_DONE || LibraryViews.enterKey(ev)) { addTyped.run(); return true; }
            return false;
        });

        android.view.View done = SheetKit.pillButton(c, c.getString(R.string.library_tags_done), true, v -> d.dismiss());
        SheetKit.label(done, c.getString(R.string.library_tags_done));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.gravity = Gravity.END;
        dLp.setMargins(0, SheetKit.dp(c, 10), SheetKit.dp(c, SheetKit.ROW_INSET_DP), 0);
        actions.addView(done, dLp);
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    /** One press: put {@code tag} on ({@code on}) or take it off, saved at once; the chips show it straight away. */
    private void set(@NonNull String tag, boolean on) {
        if (busy) return;   // presses wait for the last one to be saved, so they land in order
        if (on == LibraryFilter.hasTag(withTags(mine), tag)) return;
        busy = true;
        final List<String> before = new ArrayList<>(mine);
        if (on) { addIfNew(mine, tag); addIfNew(all, tag); } else removeFolded(mine, tag);
        paint();
        final String id = it.projectId, name = ProjectTags.nameFor(it);
        LibraryTags.change(c, t -> on ? t.add(id, name, tag) : t.remove(id, name, tag), (tags, why) -> {
            busy = false;
            if (tags == null) {
                mine.clear();
                mine.addAll(before);
                paint();
                JoyToast.error(c, why != null ? why : c.getString(R.string.library_tags_failed), Toast.LENGTH_LONG).show();
                return;
            }
            mine.clear();
            mine.addAll(tags.tagsOf(id, name));
            for (String t : tags.allTags()) addIfNew(all, t);
            paint();
            changed.onTags(tags);
        });
    }

    private void paint() {
        chips.removeAllViews();
        List<String> sorted = new ArrayList<>(all);
        sorted.sort(LibraryFilter::naturalCompare);
        if (sorted.isEmpty()) {
            android.widget.TextView none = LibraryViews.line(c, 12f, Studio.INK_FAINT, false, Type.REGULAR);
            none.setText(R.string.library_tags_none_yet);
            chips.addView(none);
            return;
        }
        boolean first = true;
        for (String t : sorted) {
            boolean on = LibraryFilter.hasTag(withTags(mine), t);
            LinearLayout chip = LibrarySubChips.chip(c, on ? "label" : "add", t, first, v -> set(t, !on));
            LibrarySubChips.paint(chip, on, false, first, null);
            SheetKit.label(chip, c.getString(on ? R.string.library_tags_take_off : R.string.library_tags_put_on, t));
            chips.addView(chip);
            first = false;
        }
    }

    private static LibraryItem withTags(@NonNull List<String> tags) {
        LibraryItem probe = new LibraryItem("probe", LibraryKind.PROJECTS, "", 0, -1, false);
        probe.tags = tags;
        return probe;
    }

    private static void addIfNew(@NonNull List<String> list, @NonNull String tag) {
        String f = LibraryFilter.fold(tag);
        for (String t : list) if (LibraryFilter.fold(t).equals(f)) return;
        list.add(tag);
    }

    private static void removeFolded(@NonNull List<String> list, @NonNull String tag) {
        String f = LibraryFilter.fold(tag);
        for (int i = list.size() - 1; i >= 0; i--) if (LibraryFilter.fold(list.get(i)).equals(f)) list.remove(i);
    }
}
