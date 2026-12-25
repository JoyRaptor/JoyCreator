package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * Everything the thumb reaches for, at the bottom of the screen: the kind chips, and under them the
 * search field, the Shared in chip and the options button.
 *
 * <p>Shared in is ONE button that cycles any, only, hide (the Studio's one-button cycle). Any is a
 * resting grey pill; only and hide are both real filters, so both are ON: solid cyan, words cut
 * out, and a glyph that says which.</p>
 */
final class LibraryDock {

    interface Listener {
        void onKind(@Nullable LibraryKind kind);
        void onSource(@Nullable LibraryCapture.Source source);
        /** A tag (on Projects) or a shelf name (on Supplies); null = All. */
        void onSub(@Nullable String key);
        void onQuery(@NonNull String query);
        void onSharedCycle();
        void onOptions();
        void onNewProject();
        /** DOC-1c: the Documents chip's pill makes a new .md document and opens it. */
        void onNewDocument();
        /** BOT2-d: Joybot's orb at the dock's end opens his chat about the Library. */
        void onJoybot(@NonNull View from);
    }

    /** New project's height, the pill's own: what the grid's floor rises by while it shows. */
    private static final int NEW_PROJECT_DP = 44;

    final LibraryChipsView chips;
    /** Camera / Screen / Stream / Dual, under the kind chips while Recordings is chosen. */
    final LibrarySourceChips sources;
    /** The Projects chip's tags, or the Supplies chip's shelves, under the kind chips (W1-P082, W1-P085). */
    final LibrarySubChips subs;
    private final EditText search;
    private final TextView clear, sharedGlyph, sharedLabel;
    private final LinearLayout shared;
    private final LinearLayout newProject;
    /** The pill's parts, repainted when it switches between New project and New document. */
    private LinearLayout newPill;
    private TextView newWords, newPlus;
    private boolean newIsDoc;

    LibraryDock(@NonNull LinearLayout dock, @NonNull Listener l) {
        Context c = dock.getContext();
        newProject = newProjectRow(c, () -> { if (newIsDoc) l.onNewDocument(); else l.onNewProject(); });
        dock.addView(newProject, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View fade = new View(c);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Studio.alpha(Studio.GROUND, 0x00), Studio.GROUND}));
        dock.addView(fade, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, LibraryViews.dp(c, 24)));

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(Studio.GROUND);
        body.setPadding(0, 0, 0, LibraryViews.dp(c, 10));
        body.setClickable(true);   // taps between controls must not fall through to a card
        body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // it takes taps but is no button
        dock.addView(body);

        chips = new LibraryChipsView(c, l::onKind);
        body.addView(chips, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sources = new LibrarySourceChips(c, l::onSource);
        body.addView(sources, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        subs = new LibrarySubChips(c, l::onSub);
        body.addView(subs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(LibraryViews.dp(c, 12), LibraryViews.dp(c, 8), LibraryViews.dp(c, 12), 0);
        body.addView(controls);

        // ── search ──
        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(LibraryViews.fill(Studio.RAISED, LibraryViews.dp(c, 99)));
        pill.setPadding(LibraryViews.dp(c, 12), 0, LibraryViews.dp(c, 4), 0);
        TextView lens = LibraryViews.glyph(c, 18f, Studio.INK_FAINT);
        lens.setText("search");
        lens.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // decorative: the field beside it speaks
        pill.addView(lens);
        search = new EditText(c);
        search.setBackground(null);
        search.setHint(R.string.library_search_hint);
        search.setHintTextColor(Studio.INK_FAINT);
        search.setTextColor(Studio.INK);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        Type.body(search, Type.REGULAR);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(LibraryViews.dp(c, 8), 0, LibraryViews.dp(c, 4), 0);
        SheetKit.label(search, c.getString(R.string.library_search_hint));
        pill.addView(search, new LinearLayout.LayoutParams(0, LibraryViews.dp(c, 40), 1f));
        clear = SheetKit.iconButton(c, "close", Studio.INK_DIM, c.getString(R.string.library_search_clear));
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> search.setText(""));
        pill.addView(clear, new LinearLayout.LayoutParams(LibraryViews.dp(c, 36), LibraryViews.dp(c, 36)));
        pill.setOnClickListener(v -> {   // the lens and the pill's edges start a search too
            search.requestFocus();
            android.view.inputmethod.InputMethodManager imm = c.getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
        SheetKit.label(pill, c.getString(R.string.library_search_hint));
        controls.addView(pill, new LinearLayout.LayoutParams(0, LibraryViews.dp(c, 42), 1f));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                l.onQuery(s.toString());
            }
        });
        search.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) { hideKeyboard(); return true; }
            return false;
        });

        // ── shared in ──
        shared = new LinearLayout(c);
        shared.setOrientation(LinearLayout.HORIZONTAL);
        shared.setGravity(Gravity.CENTER_VERTICAL);
        shared.setPadding(LibraryViews.dp(c, 11), 0, LibraryViews.dp(c, 13), 0);
        shared.setClickable(true);
        shared.setFocusable(true);
        SheetKit.press(shared);
        sharedGlyph = LibraryViews.glyph(c, 16f, Studio.INK_DIM);
        shared.addView(sharedGlyph);
        sharedLabel = LibraryViews.line(c, 12f, Studio.INK_DIM, false, Type.MEDIUM);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMarginStart(LibraryViews.dp(c, 6));
        shared.addView(sharedLabel, slp);
        shared.setOnClickListener(v -> l.onSharedCycle());
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                LibraryViews.dp(c, 42));
        shLp.setMarginStart(LibraryViews.dp(c, 8));
        controls.addView(shared, shLp);

        // ── options ──
        TextView options = SheetKit.iconButton(c, "tune", Studio.INK_DIM, c.getString(R.string.library_options));
        options.setBackground(LibraryViews.pressable(Studio.RAISED, LibraryViews.dp(c, 99)));
        options.setOnClickListener(v -> l.onOptions());
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(LibraryViews.dp(c, 42), LibraryViews.dp(c, 42));
        oLp.setMarginStart(LibraryViews.dp(c, 8));
        controls.addView(options, oLp);
    
        // ── Joybot (BOT2-d): his orb, the size of the buttons beside it, in the thumb's reach like the rest of the dock ──
        android.widget.ImageView joy = new android.widget.ImageView(c);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        joy.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int jp = LibraryViews.dp(c, 5);
        joy.setPadding(jp, jp, jp, jp);
        SheetKit.label(joy, c.getString(R.string.library_joybot));
        SheetKit.press(joy);
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);
        joy.setOnClickListener(l::onJoybot);
        LinearLayout.LayoutParams jLp = new LinearLayout.LayoutParams(LibraryViews.dp(c, 42), LibraryViews.dp(c, 42));
        jLp.setMarginStart(LibraryViews.dp(c, 8));
        controls.addView(joy, jLp);
        controls.addOnLayoutChangeListener((v, a, b, d, e, f, g, h, i) -> {
            if (d - a != controlsWidth) {
                controlsWidth = d - a;
                controls.post(this::fitShared);
            }
        });
    }

    private int controlsWidth;

    /** Shared in shows its icon alone when its words would leave the search field no room (a small screen, large text). */
    private void fitShared() {
        if (controlsWidth <= 0) return;
        Context c = shared.getContext();
        float words = sharedLabel.getPaint().measureText(sharedLabel.getText().toString());
        float glyph = sharedGlyph.getPaint().getTextSize();
        float room = controlsWidth - LibraryViews.dp(c, 24 + 8 + 11 + 6 + 13 + 50 + 50) - glyph - words;
        sharedLabel.setVisibility(room < LibraryViews.dp(c, 96) ? View.GONE : View.VISIBLE);
    }

    /**
     * New project: the Library's one action, shown while the Projects chip is chosen. A solid cyan
     * pill with its words cut out, the Library's own colour (the chosen chip under it wears the
     * same), at the bottom edge where the thumb rests. The row around it is not a control, so a
     * tap beside the pill lands on the card underneath.
     */
    @NonNull
    private LinearLayout newProjectRow(@NonNull Context c, @NonNull Runnable onTap) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.END);
        row.setPadding(0, 0, LibraryViews.dp(c, 12), 0);
        row.setVisibility(View.GONE);

        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(LibraryViews.dp(c, 14), 0, LibraryViews.dp(c, 18), 0);
        // Studio green: a new project starts in the Studio, and green is the Studio's colour (owner, 2026-10-17).
        pill.setBackground(new com.fadcam.ui.lobby.SlantDrawable(Studio.GO, Studio.GO_END, LibraryViews.dp(c, 10), LibraryViews.dp(c, 3), false, false));
        pill.setClickable(true);
        pill.setFocusable(true);
        SheetKit.press(pill);
        SheetKit.label(pill, c.getString(R.string.projects_new_a11y));
        TextView plus = LibraryViews.glyph(c, 20f, Studio.GROUND);
        plus.setText("add");
        pill.addView(plus);
        TextView words = LibraryViews.line(c, 14f, Studio.GROUND, false, Type.SEMIBOLD);
        words.setText(R.string.projects_new);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.setMarginStart(LibraryViews.dp(c, 6));
        pill.addView(words, wLp);
        pill.setOnClickListener(v -> onTap.run());
        newPill = pill;
        newWords = words;
        newPlus = plus;
        row.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                LibraryViews.dp(c, NEW_PROJECT_DP)));
        return row;
    }

    /**
     * Show New project (Projects chip), New document (Documents chip, DOC-1c) or nothing; returns the height it adds
     * to the dock, in pixels.
     */
    int showNew(@Nullable LibraryKind kind) {
        boolean doc = kind == LibraryKind.DOCUMENTS;
        boolean show = doc || kind == LibraryKind.PROJECTS;
        if (show && doc != newIsDoc) {
            newIsDoc = doc;
            Context c = newPill.getContext();
            // Studio green only for a project (it starts in the Studio); a document is plain work: a raised grey pill.
            newPill.setBackground(doc
                    ? new com.fadcam.ui.lobby.SlantDrawable(Studio.RAISED, Studio.RAISED, LibraryViews.dp(c, 10), LibraryViews.dp(c, 3), false, false)
                    : new com.fadcam.ui.lobby.SlantDrawable(Studio.GO, Studio.GO_END, LibraryViews.dp(c, 10), LibraryViews.dp(c, 3), false, false));
            int ink = doc ? Studio.INK : Studio.GROUND;
            newWords.setTextColor(ink);
            newPlus.setTextColor(ink);
            newWords.setText(doc ? R.string.library_new_document : R.string.projects_new);
            SheetKit.label(newPill, c.getString(doc ? R.string.library_new_document_a11y : R.string.projects_new_a11y));
        }
        newProject.setVisibility(show ? View.VISIBLE : View.GONE);
        return show ? LibraryViews.dp(newProject.getContext(), NEW_PROJECT_DP) : 0;
    }

    void paintShared(@NonNull LibraryFilter.Shared s) {
        Context c = shared.getContext();
        boolean on = s != LibraryFilter.Shared.ANY;
        shared.setBackground(LibraryViews.pressable(on ? Studio.ARMED : Studio.RAISED, LibraryViews.dp(c, 99)));
        int ink = on ? Studio.GROUND : Studio.INK_DIM;
        sharedGlyph.setTextColor(ink);
        sharedLabel.setTextColor(ink);
        Type.body(sharedLabel, on ? Type.SEMIBOLD : Type.MEDIUM);
        sharedGlyph.setText(s == LibraryFilter.Shared.HIDE ? "visibility_off" : "move_to_inbox");
        int label = s == LibraryFilter.Shared.ONLY ? R.string.library_shared_only
                : s == LibraryFilter.Shared.HIDE ? R.string.library_shared_hide : R.string.library_shared_any;
        int tip = s == LibraryFilter.Shared.ONLY ? R.string.library_shared_only_tip
                : s == LibraryFilter.Shared.HIDE ? R.string.library_shared_hide_tip : R.string.library_shared_any_tip;
        sharedLabel.setText(label);
        fitShared();
        SheetKit.label(shared, c.getString(tip));
    }

    /** Posted: on a view that is not attached yet, focus and the keyboard are both refused. */
    void focusSearch() {
        search.post(() -> {
            search.requestFocus();
            InputMethodManager imm = (InputMethodManager) search.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    /** Put words back in the field (a rebuilt view); the watcher passes them on as usual. */
    void setQuery(@NonNull String q) {
        if (!q.contentEquals(search.getText())) search.setText(q);
    }

    /** Back with words in the field clears them first; true when it did. */
    boolean clearSearch() {
        if (search.getText().length() == 0) return false;
        search.setText("");
        return true;
    }

    void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) search.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }
}
