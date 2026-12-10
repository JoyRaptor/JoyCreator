package com.fadcam.ui.library;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.type.Type;

/**
 * DOC-1c: a plain document ({@code .md}, {@code .txt}) in the Joy Creator folder, edited as plain text.
 *
 * <p>The file is the source of truth: it is written only when the words changed (on leaving, and a moment after
 * typing stops), atomically, keeping its line endings and the replaced copy as an earlier version. Opening and
 * closing without an edit leaves it byte for byte the same. The rendered preview arrives with DOC-1a's engine.</p>
 */
public final class DocEditActivity extends AppCompatActivity {

    /** The document's path in the Joy Creator folder ("Scripts/Intro.md"). */
    public static final String EXTRA_PATH = "doc_path";

    private static final long AUTOSAVE_MS = 2500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable autosave = () -> save(false);
    private String rel;
    private DocText.Text opened;
    private EditText words;
    private TextView state;
    private boolean loaded, saving;

    public static Intent intent(@NonNull Context c, @NonNull String rel) {
        return new Intent(c, DocEditActivity.class).putExtra(EXTRA_PATH, rel);
    }

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        rel = getIntent().getStringExtra(EXTRA_PATH);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Studio.GROUND);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets b = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(10), dp(6));
        TextView back = icon("arrow_back", getString(R.string.doc_edit_back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = LibraryViews.line(this, 16f, Studio.INK, false, Type.SEMIBOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        title.setText(rel == null ? "" : Placement.nameOf(rel));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginStart(dp(4));
        bar.addView(title, tLp);
        state = LibraryViews.line(this, 11f, Studio.INK_FAINT, true, Type.MEDIUM);
        state.setText(R.string.doc_edit_opening);
        bar.addView(state);
        TextView other = icon("open_in_new", getString(R.string.doc_edit_open_with));
        other.setOnClickListener(v -> openWithOther());
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        oLp.setMarginStart(dp(4));
        bar.addView(other, oLp);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        words = new EditText(this);
        words.setBackground(null);
        words.setGravity(Gravity.TOP | Gravity.START);
        words.setTextColor(Studio.INK);
        words.setHintTextColor(Studio.INK_FAINT);
        words.setHint(R.string.doc_edit_hint);
        words.setTypeface(Typeface.MONOSPACE);
        words.setTextSize(15f);
        words.setLineSpacing(0, 1.2f);
        words.setPadding(dp(16), dp(8), dp(16), dp(24));
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        words.setHorizontallyScrolling(false);
        words.setEnabled(false);
        scroll.addView(words, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        load();
    }

    private void load() {
        if (rel == null || !DocText.isDoc(rel)) { fail(R.string.doc_edit_not_doc); return; }
        JoyFolderHome.io().execute(() -> {
            DocText.Text t = null;
            int why = 0;
            try {
                JoyFolder jf = JoyFolderHome.open(this);
                if (jf == null) why = R.string.doc_edit_no_folder;
                else {
                    com.fadcam.joyfolder.JoyFs.Entry e = jf.fs.stat(rel);
                    if (e == null) why = R.string.doc_edit_gone;
                    else if (e.size > DocText.MAX_EDIT_BYTES) why = R.string.doc_edit_too_big;
                    else t = DocText.decode(jf.readAll(rel));
                }
            } catch (Exception ex) {
                FLog.w("DocEdit", "could not read " + rel, ex);
                why = R.string.doc_edit_gone;
            }
            final DocText.Text text = t;
            final int problem = why;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (text == null) { fail(problem); return; }
                opened = text;
                words.setText(text.body);
                words.setEnabled(true);
                loaded = true;
                state.setText(R.string.doc_edit_saved);
                words.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void afterTextChanged(Editable s) {
                        state.setText(R.string.doc_edit_unsaved);
                        main.removeCallbacks(autosave);
                        main.postDelayed(autosave, AUTOSAVE_MS);
                    }
                });
                if (text.body.isEmpty()) {
                    words.requestFocus();
                    android.view.inputmethod.InputMethodManager imm = getSystemService(android.view.inputmethod.InputMethodManager.class);
                    if (imm != null) words.post(() -> imm.showSoftInput(words, 0));
                }
            });
        });
    }

    /** Write the words if they changed; {@code leaving} saves on the way out (no state shown afterwards). */
    private void save(boolean leaving) {
        main.removeCallbacks(autosave);
        if (!loaded || saving || opened == null) return;
        final String body = words.getText().toString();
        if (opened.body.equals(body)) { if (!leaving) state.setText(R.string.doc_edit_saved); return; }
        saving = true;
        final DocText.Text was = opened;
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            boolean ok;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) throw new java.io.IOException("folder unreachable");
                DocText.save(jf, rel, was, body);
                jf.saveIndex();
                ok = true;
            } catch (Exception ex) {
                FLog.w("DocEdit", "could not save " + rel, ex);
                ok = false;
            }
            final boolean done = ok;
            main.post(() -> {
                saving = false;
                if (done) opened = new DocText.Text(body, was.bom, was.newline);
                else JoyToast.error(app, R.string.doc_edit_save_failed, Toast.LENGTH_LONG).show();
                if (leaving || isDestroyed()) return;
                state.setText(done ? (opened.body.equals(words.getText().toString()) ? R.string.doc_edit_saved : R.string.doc_edit_unsaved)
                        : R.string.doc_edit_unsaved);
                if (done && !opened.body.equals(words.getText().toString())) main.postDelayed(autosave, AUTOSAVE_MS);
            });
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        save(true);
    }

    private void fail(int why) {
        state.setText("");
        words.setEnabled(false);
        words.setText("");
        words.setHint(why == 0 ? R.string.doc_edit_gone : why);
    }

    private void openWithOther() {
        save(true);
        LibraryItem it = new LibraryItem("folder:" + rel, LibraryKind.DOCUMENTS, FileKind.baseOf(Placement.nameOf(rel)),
                System.currentTimeMillis(), -1, true);
        it.fileKind = FileKind.DOCUMENT;
        it.fileName = Placement.nameOf(rel);
        it.folderPath = rel;
        JoyFolderHome.io().execute(() -> {   // the folder opens off the main thread
            com.fadcam.joyfolder.android.SafJoyFs fs = JoyFolderHome.fsOf(JoyFolderHome.open(this));
            android.net.Uri found = null;
            try {
                found = fs == null ? null : fs.documentUri(rel);
            } catch (java.io.IOException e) {
                FLog.w("DocEdit", "no link for " + rel, e);
            }
            final android.net.Uri u = found;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (u == null) { JoyToast.error(this, R.string.library_file_gone, Toast.LENGTH_LONG).show(); return; }
                it.uri = u.toString();
                LibraryOpener.openWithChooser(this, it);
            });
        });
    }

    private TextView icon(String ligature, String label) {
        TextView v = LibraryViews.glyph(this, 22f, Studio.INK_DIM);
        v.setText(ligature);
        v.setGravity(Gravity.CENTER);
        v.setBackground(LibraryViews.pressable(Studio.GROUND, dp(99)));
        v.setClickable(true);
        v.setFocusable(true);
        SheetKit.label(v, label);
        SheetKit.press(v);
        return v;
    }

    private int dp(float v) {
        return LibraryViews.dp(this, v);
    }
}
