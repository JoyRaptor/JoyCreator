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
 * closing without an edit leaves it byte for byte the same. An Edit | Read switch in the top bar shows the words as a page
 * drawn by the shared document drawer ({@link DocReadView}, Clean dark); the side last chosen is remembered, Edit at
 * first. Reading never writes; unsaved words are shown as they are on screen.</p>
 */
public final class DocEditActivity extends AppCompatActivity {

    /** The document's path in the Joy Creator folder ("Scripts/Intro.md"). */
    public static final String EXTRA_PATH = "doc_path";
    /** DOC-1v: the heading to open at, and the document whose link led here (Back goes there). */
    private static final String EXTRA_HEADING = "doc_heading", EXTRA_FROM = "doc_from", STATE_AT = "read_at";

    private static final long AUTOSAVE_MS = 2500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable autosave = () -> save(false);
    private String rel;
    private DocText.Text opened;
    private EditText words;
    private TextView state;
    private TextView editSide, readSide;
    private ScrollView scroll;
    private DocReadView reader;
    private boolean reading;
    private static final String PREFS = "doc_edit", KEY_READ = "read";
    private boolean loaded, saving;
    /** A save was asked for while one was being written: the words typed since still have to go in. */
    private boolean saveAgain;
    /** Back was pressed and the app could not keep the words: leave once the folder has them, else ask. */
    private boolean leaveWhenSaved;
    /** The same file open in another app (Obsidian beside this one): its changes come in as they are saved. */
    private com.fadcam.doc.DocWatch watch;

    public static Intent intent(@NonNull Context c, @NonNull String rel) {
        return new Intent(c, DocEditActivity.class).putExtra(EXTRA_PATH, rel);
    }

    /** A note a link in {@code from} names: the same screen on top of that one, which keeps its place. */
    static Intent linked(@NonNull Context c, @NonNull String rel, @Nullable String heading, @NonNull String from) {
        return intent(c, rel).putExtra(EXTRA_HEADING, heading).putExtra(EXTRA_FROM, from);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (reading && reader != null) out.putFloat(STATE_AT, reader.progress());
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
        String from = getIntent().getStringExtra(EXTRA_FROM);
        TextView back = icon("arrow_back", from == null ? getString(R.string.doc_edit_back)
                : getString(R.string.doc_link_back, FileKind.baseOf(Placement.nameOf(from))));
        back.setOnClickListener(v -> leave());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = LibraryViews.line(this, 16f, Studio.INK, false, Type.SEMIBOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        title.setText(rel == null ? "" : Placement.nameOf(rel));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginStart(dp(4));
        if (from == null) bar.addView(title, tLp);
        else {                                                          // came here by a link: say from where, Back returns there
            LinearLayout names = new LinearLayout(this);
            names.setOrientation(LinearLayout.VERTICAL);
            names.addView(title);
            TextView came = LibraryViews.line(this, 11f, Studio.INK_FAINT, false, Type.MEDIUM);
            came.setSingleLine(true);
            came.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            came.setText(getString(R.string.doc_link_from, FileKind.baseOf(Placement.nameOf(from))));
            names.addView(came);
            bar.addView(names, tLp);
        }
        state = LibraryViews.line(this, 11f, Studio.INK_FAINT, true, Type.MEDIUM);
        state.setText(R.string.doc_edit_opening);
        bar.addView(state);
        // Edit | Read: two halves of one pill, the chosen half solid cyan with its icon cut out (as the prompter's shape)
        LinearLayout sides = new LinearLayout(this);
        sides.setBackground(pill(Studio.RAISED));
        editSide = SheetKit.iconButton(this, "edit_note", Studio.INK, getString(R.string.doc_edit_side_edit));
        editSide.setOnClickListener(v -> showReading(false, true));
        readSide = SheetKit.iconButton(this, "chrome_reader_mode", Studio.INK, getString(R.string.doc_edit_side_read));
        readSide.setOnClickListener(v -> showReading(true, true));
        sides.addView(editSide, new LinearLayout.LayoutParams(dp(40), dp(36)));
        sides.addView(readSide, new LinearLayout.LayoutParams(dp(40), dp(36)));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        sLp.setMarginStart(dp(6));
        bar.addView(sides, sLp);
        TextView other = icon("open_in_new", getString(R.string.doc_edit_open_with));
        other.setOnClickListener(v -> openWithOther());
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        oLp.setMarginStart(dp(4));
        bar.addView(other, oLp);
        root.addView(bar);

        scroll = new ScrollView(this);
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
        android.widget.FrameLayout body = new android.widget.FrameLayout(this);
        body.addView(scroll);
        reader = new DocReadView(this);
        reader.setVisibility(View.GONE);
        DocLinks links = new DocLinks(this, rel == null ? "" : rel, reader);
        reader.onLink(links::follow);
        if (saved != null) reader.beginAt(saved.getFloat(STATE_AT, -1f));
        else reader.beginAt(getIntent().getStringExtra(EXTRA_HEADING));
        body.addView(reader);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        reading = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_READ, false);
        paintSides();
        setContentView(root);
        watch = new com.fadcam.doc.DocWatch(this, new com.fadcam.doc.DocWatch.Room() {
            @Override public java.util.Collection<String> documents() {
                return loaded ? java.util.Collections.singletonList(rel) : java.util.Collections.emptyList();
            }

            @Override public void changed(@NonNull String r) { changedOutside(); }
        });
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });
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
                    drafts().reserve();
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
                final String kept = drafts().read(rel);
                words.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void afterTextChanged(Editable s) {
                        state.setText(R.string.doc_edit_unsaved);
                        main.removeCallbacks(autosave);
                        main.postDelayed(autosave, AUTOSAVE_MS);
                    }
                });
                if (kept != null && !kept.equals(text.body)) words.setText(kept);   // could not be saved last time: saved now
                if (reading && !text.body.isEmpty()) showReading(true, false);
                else if (text.body.isEmpty()) {
                    showReading(false, false);
                    words.requestFocus();
                    android.view.inputmethod.InputMethodManager imm = getSystemService(android.view.inputmethod.InputMethodManager.class);
                    if (imm != null) words.post(() -> imm.showSoftInput(words, 0));
                }
            });
        });
    }

    // ── words the folder would not take ──
    //
    // The folder can be out of reach (its SD card out, access taken away, the phone full) just as the person leaves: the words
    // then existed only on this screen and went with it (edge hunt 12-22). They wait inside the app and go in at the next open.

    private DocDrafts drafts() {
        return new DocDrafts(new java.io.File(getApplicationContext().getFilesDir(), "doc_drafts"));
    }

    /** Back: the words are kept in the app first, which is quick; only when nowhere will take them is the person asked. */
    private void leave() {
        if (reading && reader.goBack()) return;                          // DOC-1v: a heading link was followed: back to it first
        if (!loaded || opened == null || opened.body.equals(words.getText().toString())
                || drafts().keep(rel, words.getText().toString())) { finish(); return; }
        leaveWhenSaved = true;
        save(false);
    }

    private void askToLeave() {
        com.fadcam.ui.faditor.StudioDialog.danger(this)
                .setTitle(R.string.doc_edit_no_room_title)
                .setMessage(R.string.doc_edit_no_room)
                .setPositiveButton(R.string.doc_edit_leave, (d, w) -> finish())
                .setNegativeButton(R.string.doc_edit_stay, null)
                .show();
    }

    /** Write the words if they changed; {@code leaving} saves on the way out (no state shown afterwards). */
    private void save(boolean leaving) {
        main.removeCallbacks(autosave);
        if (!loaded || opened == null) return;
        if (saving) { saveAgain = true; return; }
        final String body = words.getText().toString();
        if (opened.body.equals(body)) { if (!leaving) state.setText(R.string.doc_edit_saved); return; }
        saving = true;
        final DocText.Text was = opened;
        final Context app = getApplicationContext();
        final DocDrafts keep = drafts();
        JoyFolderHome.io().execute(() -> {
            boolean ok, twoChanged = false;
            String write = body;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) throw new java.io.IOException("folder unreachable");
                // another app may have saved it since: its words stay, unless both changed the same place
                if (jf.fs.stat(rel) != null) {
                    String now = DocText.decode(jf.readAll(rel)).body;
                    if (!now.equals(was.body)) {
                        String both = DocText.merge(was.body, body, now);
                        if (both != null) write = both;
                        else twoChanged = true;
                    }
                }
                DocText.saveAs(jf, rel, write, was);
                jf.saveIndex();
                ok = true;
            } catch (Exception ex) {
                FLog.w("DocEdit", "could not save " + rel, ex);
                ok = false;
            }
            final boolean done = ok, clash = twoChanged;
            final String written = write;
            if (ok) keep.drop(rel);
            else if (!keep.keep(rel, body)) FLog.w("DocEdit", "no room to keep the unsaved words of " + rel);
            main.post(() -> {
                saving = false;
                if (done) {
                    opened = new DocText.Text(written, was.bom, was.newline);
                    if (clash) JoyToast.error(app, R.string.doc_edit_two_changed, Toast.LENGTH_LONG).show();
                    String here = words.getText().toString();
                    String shown = DocText.merge(body, here, written);              // typed on while it was being written
                    if (shown != null && !shown.equals(here) && !isDestroyed()) bringIn(shown);
                }
                else JoyToast.error(app, R.string.doc_edit_save_failed, Toast.LENGTH_LONG).show();
                // Back pressed while this was being written: the words typed after it began were lost (edge hunt 12-22).
                boolean more = saveAgain && !words.getText().toString().equals(body);
                saveAgain = false;
                if (more) { save(leaving || isFinishing() || isDestroyed()); return; }
                if (leaveWhenSaved && !isFinishing() && !isDestroyed()) {
                    leaveWhenSaved = false;
                    if (done) { finish(); return; }
                    askToLeave();
                }
                if (leaving || isDestroyed()) return;
                state.setText(done ? (opened.body.equals(words.getText().toString()) ? R.string.doc_edit_saved : R.string.doc_edit_unsaved)
                        : R.string.doc_edit_unsaved);
                if (done && !opened.body.equals(words.getText().toString())) main.postDelayed(autosave, AUTOSAVE_MS);
            });
        });
    }

    /** Another app saved this file while it is open here: its words come in, and what was being read or typed stays put. */
    private void changedOutside() {
        if (!loaded || opened == null) return;
        if (saving) { main.postDelayed(this::changedOutside, 800); return; }
        JoyFolderHome.io().execute(() -> {
            DocText.Text t = null;
            try {
                JoyFolder jf = JoyFolderHome.open(this);
                if (jf != null) t = DocText.decode(jf.readAll(rel));
            } catch (Exception e) {
                FLog.w("DocEdit", "changed outside but could not be read: " + rel, e);
            }
            final DocText.Text now = t;
            main.post(() -> {
                if (now == null || isFinishing() || isDestroyed() || saving || now.body.equals(opened.body)) return;
                String here = words.getText().toString(), both = DocText.merge(opened.body, here, now.body);
                if (both == null) return;                                        // the same place: the next save asks again and says so
                opened = now;
                FLog.i("DocEdit", "changed outside: " + rel + " brought in");
                bringIn(both);
            });
        });
    }

    /** Put {@code body} in the editor by changing only what differs, so the cursor and the line on screen stay. */
    private void bringIn(@NonNull String body) {
        String here = words.getText().toString();
        if (here.equals(body)) return;
        int[] d = DocText.change(here, body);
        android.text.Layout l = words.getLayout();
        int top = Math.max(0, scroll.getScrollY() - words.getTotalPaddingTop());
        int line = l == null ? 0 : l.getLineForVertical(top);
        int at = l == null ? 0 : l.getLineStart(line), into = l == null ? 0 : top - l.getLineTop(line);
        int to = at < d[0] ? at : at >= d[1] ? at + d[2] - d[1] : d[0];
        words.getText().replace(d[0], d[1], body, d[0], d[2]);
        words.post(() -> {
            android.text.Layout n = words.getLayout();
            if (n == null) return;
            int y = n.getLineTop(n.getLineForOffset(Math.min(to, n.getText().length()))) + into;
            scroll.scrollTo(0, Math.max(0, y + (l != null && at == 0 && into == 0 ? 0 : words.getTotalPaddingTop())));
        });
        if (reading) reader.setText(rel, body);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (watch != null) watch.start();
    }

    /** Show the page (true) or the plain words (false); {@code remember} keeps the choice for the next document. */
    private void showReading(boolean read, boolean remember) {
        if (remember) getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_READ, read).apply();
        reading = read;
        paintSides();
        if (read && loaded) {
            android.view.inputmethod.InputMethodManager imm = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(words.getWindowToken(), 0);
            reader.setText(rel, words.getText().toString());
            reader.setVisibility(View.VISIBLE);
            scroll.setVisibility(View.GONE);
            FLog.i(DocReadView.TAG, "side read");
        } else {
            reader.setVisibility(View.GONE);
            reader.releaseStrips();
            scroll.setVisibility(View.VISIBLE);
            if (!read) FLog.i(DocReadView.TAG, "side edit");
        }
    }

    private void paintSides() {
        lit(editSide, !reading);
        lit(readSide, reading);
    }

    private void lit(TextView b, boolean on) {
        b.setBackground(on ? pill(Studio.ARMED) : null);
        b.setTextColor(on ? androidx.core.content.ContextCompat.getColor(this, R.color.s_on_go) : Studio.INK);
        b.setSelected(on);
    }

    private android.graphics.drawable.GradientDrawable pill(int colour) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(99));
        return g;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (watch != null) watch.stop();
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
