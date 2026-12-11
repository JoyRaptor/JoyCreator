package com.fadcam.ui.capture.prompter;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * DOC-1d: choose the teleprompter's script from the Joy Creator folder's documents ({@code .md}, {@code .txt}; DOC-1c's
 * kind), or make a new one there and write it in the document editor. Studio's document object (DOC-1j) uses it too. The list shows what the folder's index knows at
 * once, then looks through the folder again (a file copied in from a computer) and adds what it finds.
 */
public final class PrompterPicker {

    public interface Pick {
        void onScript(@NonNull String rel, boolean isNew);
    }

    private final Activity a;
    private final Pick pick;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private BottomSheetDialog dialog;
    @Nullable private LinearLayout list;
    @Nullable private String current;
    /** The sheet's title (Studio's document object asks for "a document", Capture for "a script"). */
    private int title = R.string.capture_prompter_pick;

    public PrompterPicker(@NonNull Activity a, @NonNull Pick pick) {
        this.a = a;
        this.pick = pick;
    }

    /** DOC-1j: the same picker with another title (Studio's Add > Document). */
    @NonNull
    public PrompterPicker titled(int words) {
        title = words;
        return this;
    }

    public void show(@Nullable String currentRel) {
        current = currentRel;
        BottomSheetDialog d = new BottomSheetDialog(a);
        ScrollView scroll = new ScrollView(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, SheetKit.dp(a, 12));
        body.addView(SheetKit.header(a, a.getString(title), null).view);
        body.addView(SheetKit.row(a, "add", a.getString(R.string.capture_prompter_new), false, SheetKit.Trail.NONE,
                v -> makeNew()).view);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
        scroll.addView(body);
        d.setContentView(SheetKit.fitNavBar(scroll));
        SheetKit.install(d, null);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.setOnDismissListener(x -> {
            dialog = null;
            list = null;
        });
        dialog = d;
        list = rows;
        note(R.string.capture_prompter_looking);
        d.show();
        load(false);
    }

    /** Documents from the index; then once more after a walk through the folder. */
    private void load(boolean scanned) {
        final Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<String> docs = null;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    if (scanned) jf.index.scan(jf.fs);
                    docs = new ArrayList<>();
                    for (FolderIndex.Item it : jf.index.items()) {
                        if (DocText.isDoc(it.path) && !it.path.startsWith(JoyFolder.HIDDEN)) docs.add(it.path);
                    }
                    Collections.sort(docs, String.CASE_INSENSITIVE_ORDER);
                    if (scanned) jf.saveIndex();
                }
            } catch (Exception e) {
                FLog.w("Prompter", "could not list the documents", e);
            }
            final List<String> found = docs;
            main.post(() -> {
                fill(found, scanned);
                if (!scanned && found != null) load(true);
            });
        });
    }

    private void fill(@Nullable List<String> docs, boolean final_) {
        LinearLayout rows = list;
        if (rows == null) return;
        rows.removeAllViews();
        if (docs == null) {
            note(R.string.capture_prompter_no_folder);
            return;
        }
        if (docs.isEmpty()) {
            note(final_ ? R.string.capture_prompter_none : R.string.capture_prompter_looking);
            return;
        }
        for (String rel : docs) {
            boolean on = rel.equals(current);
            SheetKit.Row r = SheetKit.row(a, "description", Placement.nameOf(rel), on,
                    on ? SheetKit.Trail.CHECK : SheetKit.Trail.NONE, v -> choose(rel, false));
            rows.addView(r.view);
        }
        FLog.i("Prompter", "picker lists " + docs.size() + (final_ ? " (after a look through the folder)" : ""));
    }

    private void note(int words) {
        LinearLayout rows = list;
        if (rows == null) return;
        rows.removeAllViews();
        TextView t = SheetKit.subtitle(a, a.getString(words));
        rows.addView(t);
    }

    private void choose(@NonNull String rel, boolean isNew) {
        if (dialog != null) dialog.dismiss();
        pick.onScript(rel, isNew);
    }

    /** A new script at the top of the folder (where new work goes), then the editor on it. */
    private void makeNew() {
        final Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            String rel = null;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, null);
                    rel = DocText.create(jf, dir, app.getString(R.string.capture_prompter_new_name), null);
                    jf.saveIndex();
                }
            } catch (Exception e) {
                FLog.w("Prompter", "could not make a new script", e);
            }
            final String made = rel;
            main.post(() -> {
                if (made == null) {
                    note(R.string.capture_prompter_no_folder);
                    return;
                }
                choose(made, true);
            });
        });
    }

    /** Close it (the screen is going away). */
    void dismiss() {
        if (dialog != null) dialog.dismiss();
    }

    static boolean showing(@Nullable PrompterPicker p) {
        return p != null && p.dialog != null && p.dialog.isShowing();
    }
}
