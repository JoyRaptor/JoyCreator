package cc.joycreator.textlab;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.android.JoyFolderHome;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * DOC-1m: the row of TextLab looks a document's headings can wear (Studio's Document tab). The same chips the title's
 * Look row shows, each with its moving picture: "Plain" first, then every look on the shelf (the built-in ones, then the
 * folder's, the person's own copy of a built-in look standing in its place). Only the look is picked here: a heading is a
 * still picture with the look's light at rest ({@link DocHeadingLooks}).
 */
public final class DocHeadingLookRow {

    private DocHeadingLookRow() {}

    /**
     * The chip row. {@code current} answers the look the headings wear now (null = plain); {@code pick} gets the chosen
     * look (a fresh copy, null = plain). Returns a refresher that lights the current chip again (after an undo).
     */
    @NonNull
    public static Runnable build(@NonNull Context c, @NonNull LookChipRow chips, @NonNull Supplier<TitleLook> current,
                                 @NonNull Consumer<TitleLook> pick) {
        final List<TextLookShelf.Item> shelf = new ArrayList<>(TextLookShelf.builtIn(c));
        final Runnable choose = () -> chips.choose(chosen(shelf, current.get()));
        show(c, chips, shelf, choose);
        chips.setOnPick(i -> {
            TitleLook after = null;
            if (i > 0 && i - 1 < shelf.size()) {
                TextLookShelf.Item it = shelf.get(i - 1);
                after = TitleLook.of(it.key, it.name, it.look.toString());
            }
            pick.accept(after);
        });
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> more = TextLookShelf.inFolder(app);
            if (more.isEmpty()) return;
            List<TextLookShelf.Item> all = TlLookFiles.merged(TextLookShelf.builtIn(app), more);
            chips.post(() -> {
                if (!chips.isAttachedToWindow()) return;
                shelf.clear();
                shelf.addAll(all);
                show(c, chips, shelf, choose);
            });
        });
        return choose;
    }

    private static void show(@NonNull Context c, @NonNull LookChipRow chips, @NonNull List<TextLookShelf.Item> shelf,
                             @NonNull Runnable choose) {
        List<LookChipRow.Chip> list = new ArrayList<>();
        list.add(new LookChipRow.Chip(c.getString(com.fadcam.R.string.textlab_chip_plain)).withIcon(com.fadcam.R.drawable.ic_tl_plain));
        for (TextLookShelf.Item it : shelf) list.add(new LookChipRow.Chip(it.name));
        chips.setChips(list);
        for (int i = 0; i < shelf.size(); i++) {
            final int at = i + 1;
            TextLookShelf.Item it = shelf.get(i);
            TextLabPreviews.get(c).chip(it.look, it.look.optString("sample", "TEXT"), f -> chips.setSheet(at, f));
        }
        choose.run();
    }

    /** 0 = plain; -1 = a look whose pack is gone (the headings keep it, no chip lights). */
    static int chosen(@NonNull List<TextLookShelf.Item> shelf, @Nullable TitleLook t) {
        if (t == null) return 0;
        for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).key.equals(t.key)) return i + 1;
        return -1;
    }
}
