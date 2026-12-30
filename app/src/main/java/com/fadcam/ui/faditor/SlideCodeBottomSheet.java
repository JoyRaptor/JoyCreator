package com.fadcam.ui.faditor;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.cards.HtmlFile;
import cc.joycreator.cards.PickedHtml;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Code view/editor for an AI-authored slide (JoyRaptor 2026-07-16): double-tap a
 * slide in the preview to see its HTML, tweak it in place, or select-all and
 * paste a completely different slide from an external chatbot. Apply feeds the
 * same contract validation + re-render path as paste-import, on the SAME clip.
 */
public class SlideCodeBottomSheet extends BottomSheetDialogFragment {

    /** Receives the edited HTML when the user hits Apply. */
    public interface Callback {
        /** @param pastedWhole a whole card was pasted in, so it may be someone else's */
        void onApply(@NonNull String html, boolean pastedWhole);
    }

    @Nullable private Callback callback;
    @Nullable private String initialHtml;
    @Nullable private EditText codeBox;
    @Nullable private Runnable saveWebCopies;
    @Nullable private Runnable refreshWebCopies;
    @Nullable private java.io.File cardsFolder;
    private boolean pastedWhole;
    @Nullable private TextView openFile, undoFile;
    /** Why a file didn't come in: a line in the sheet, as it says what to do next and a banner fades. */
    @Nullable private TextView fileWords;
    /** What the box held before a file came into it, and whether that was a pasted card. */
    @Nullable private String before;
    private boolean beforePasted;
    private final ActivityResultLauncher<String[]> chooser =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::filePicked);

    public static SlideCodeBottomSheet newInstance() {
        return new SlideCodeBottomSheet();
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    /** Shows "Refresh web copies": the project has copies of things from the web. */
    public void setRefreshWebCopies(@Nullable Runnable refresh) {
        this.refreshWebCopies = refresh;
    }

    /** Shows "Save a copy": something this project's cards use from the web has no copy in it yet. */
    public void setSaveWebCopies(@Nullable Runnable save) {
        this.saveWebCopies = save;
    }

    /** Shows "My online library": what is picked there is copied into {@code cards}, the folder this project's cards are in. */
    public void setOnlineLibrary(@Nullable java.io.File cards) {
        this.cardsFolder = cards;
    }

    public void setInitialHtml(@Nullable String html) {
        this.initialHtml = html;
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        SheetKit.install(dialog, bottomSheet -> {
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheet);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        });
        // The editor activity runs fullscreen-immersive; make sure this sheet's
        // window can actually take the IME — otherwise tapping the code box
        // never raises the keyboard.
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            w.setSoftInputMode(android.view.WindowManager.LayoutParams
                    .SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams
                    .SOFT_INPUT_STATE_HIDDEN);
        }
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        float dp = getResources().getDisplayMetrics().density;

        LinearLayout outer = new LinearLayout(requireContext());
        outer.setOrientation(LinearLayout.VERTICAL);

        undoFile = headerIcon("undo", R.string.html_file_undo, this::swapBack);
        undoFile.setVisibility(View.GONE);
        openFile = headerIcon("", R.string.html_file_open, () -> {
            sayOfFile(0);
            try {
                chooser.launch(HtmlFile.types());
            } catch (android.content.ActivityNotFoundException e) {
                sayOfFile(R.string.html_file_no_chooser);
            }
        });
        drawn(openFile, R.drawable.ic_html_file_24);
        outer.addView(SheetKit.header(requireContext(), getString(R.string.studio_slidecode_title), null)
                .addTrailing(undoFile).addTrailing(openFile).view);
        fileWords = SheetKit.subtitle(requireContext(), "");
        fileWords.setTextColor(Studio.CAREFUL);
        fileWords.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        fileWords.setVisibility(View.GONE);
        outer.addView(fileWords);

        outer.addView(SheetKit.subtitle(requireContext(),
                getString(R.string.studio_slidecode_subtitle)));

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(SheetKit.dp(requireContext(), SheetKit.ROW_INSET_DP), 0,
                SheetKit.dp(requireContext(), SheetKit.ROW_INSET_DP), 0);
        outer.addView(root);

        codeBox = new EditText(requireContext());
        com.fadcam.ui.type.Type.mono(codeBox, com.fadcam.ui.type.Type.REGULAR);
        codeBox.setTextSize(12);
        codeBox.setTextColor(Studio.INK_DIM);
        // A well cut into the panel: the sheet is PANEL now, so a PANEL box would vanish.
        android.graphics.drawable.GradientDrawable well =
                new android.graphics.drawable.GradientDrawable();
        well.setColor(Studio.SUNK);
        well.setCornerRadius(SheetKit.dp(requireContext(), SheetKit.ROW_RADIUS_DP));
        codeBox.setBackground(well);
        codeBox.setPadding((int) (10 * dp), (int) (10 * dp),
                (int) (10 * dp), (int) (10 * dp));
        codeBox.setGravity(Gravity.TOP | Gravity.START);
        codeBox.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeBox.setHorizontallyScrolling(true);
        codeBox.setVerticalScrollBarEnabled(true);
        codeBox.setFocusableInTouchMode(true);
        codeBox.setOnClickListener(v -> {
            codeBox.requestFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) requireContext()
                            .getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(codeBox,
                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        });
        codeBox.setText(initialHtml != null ? initialHtml : "");
        codeBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                // One change that brings a page's opening with it is a paste, not typing.
                if (count > 40 && s.subSequence(start, start + count).toString().toLowerCase(java.util.Locale.ROOT)
                        .contains("<html")) pastedWhole = true;
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        LinearLayout.LayoutParams codeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (340 * dp));
        codeLp.bottomMargin = (int) (12 * dp);
        codeBox.setLayoutParams(codeLp);
        root.addView(codeBox);

        // Not in the part that slides, and on a next line when one is full: with the phone's largest letters Apply was
        // squeezed out past the edge, and sideways it lay under the fold.
        WrapEndRow buttons = new WrapEndRow(requireContext(), (int) (8 * dp));
        buttons.setPadding(SheetKit.dp(requireContext(), SheetKit.ROW_INSET_DP), 0,
                SheetKit.dp(requireContext(), SheetKit.ROW_INSET_DP), (int) (16 * dp));
        buttons.addView(makeButton(getString(R.string.studio_slidecode_copy_all), false, dp, () -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null && codeBox != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(
                        "Studio slide HTML", codeBox.getText().toString()));
                JoyToast.done(requireContext(), R.string.studio_slidecode_copied, Toast.LENGTH_SHORT).show();
            }
        }));
        buttons.addView(makeButton(getString(R.string.studio_slidecode_paste_replace), false, dp, () -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            CharSequence text = null;
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                text = cm.getPrimaryClip().getItemAt(0).coerceToText(requireContext());
            }
            if (text == null || text.toString().trim().isEmpty()) {
                JoyToast.selectFirst(requireContext(),
                        R.string.studio_slidecode_clipboard_empty,
                        Toast.LENGTH_SHORT).show();
            } else if (codeBox != null) {
                codeBox.setText(text);
            }
        }));
        buttons.addView(makeButton(getString(R.string.studio_slidecode_apply), true, dp, () -> {
            if (callback != null && codeBox != null) {
                callback.onApply(codeBox.getText().toString(), pastedWhole);
            }
            dismiss();
        }));
        if (saveWebCopies != null || refreshWebCopies != null) {
            WrapEndRow web = new WrapEndRow(requireContext(), (int) (8 * dp));
            web.setPadding(0, 0, 0, (int) (8 * dp));
            if (refreshWebCopies != null) {
                web.addView(makeButton(getString(R.string.slide_web_refresh), false, dp, () -> {
                    refreshWebCopies.run();
                    dismiss();
                }));
            }
            if (saveWebCopies != null) {
                web.addView(makeButton(getString(R.string.slide_web_save_copy), false, dp, () -> {
                    saveWebCopies.run();
                    dismiss();
                }));
            }
            root.addView(web);
        }
        if (cardsFolder != null) {
            LinearLayout library = new LinearLayout(requireContext());
            library.setGravity(Gravity.END);
            library.setPadding(0, 0, 0, (int) (8 * dp));
            library.addView(makeButton(getString(R.string.online_library), false, dp, () ->
                    cc.joycreator.library.OnlineLibrarySheet.over(codeBox.getText().toString(), cardsFolder, html -> {
                        if (callback != null) callback.onApply(html, pastedWhole);
                        dismissAllowingStateLoss();
                    }).show(getParentFragmentManager(), "onlineLibrary")));
            root.addView(library);
        }

        // The title, the words and the box slide when the sheet is too short for them; the buttons stay under them.
        androidx.core.widget.NestedScrollView scroll =
                new androidx.core.widget.NestedScrollView(requireContext());
        scroll.addView(outer);
        LinearLayout column = new LinearLayout(requireContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        column.addView(buttons, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return SheetKit.fitNavBar(column);
    }

    /** An icon on the title's line, a finger's size. */
    private TextView headerIcon(String icon, int what, @NonNull Runnable onClick) {
        TextView b = SheetKit.iconButton(requireContext(), icon, Studio.INK_DIM, getString(what));
        b.setTextSize(22);
        b.setMinWidth(SheetKit.dp(requireContext(), 48));
        b.setMinHeight(SheetKit.dp(requireContext(), 48));
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    /** Our own drawing in place of an icon letter, the size the letter would be, so it grows with the phone's letters. */
    private static void drawn(TextView icon, int drawing) {
        android.graphics.drawable.Drawable d = java.util.Objects.requireNonNull(
                androidx.appcompat.content.res.AppCompatResources.getDrawable(icon.getContext(), drawing)).mutate();
        d.setTint(icon.getCurrentTextColor());
        android.graphics.drawable.LayerDrawable sized =
                new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{d});
        int side = Math.round(icon.getTextSize());
        sized.setLayerSize(0, side, side);
        icon.setForegroundGravity(Gravity.CENTER);
        icon.setForeground(sized);
    }

    private void sayOfFile(int words) {
        if (fileWords == null) return;
        fileWords.setText(words == 0 ? "" : getString(words));
        fileWords.setVisibility(words == 0 ? View.GONE : View.VISIBLE);
    }

    private void filePicked(@Nullable android.net.Uri file) {
        if (file == null) return;
        if (callback == null) {   // Android closed the app in between, and this sheet no longer knows its card
            JoyToast.error(requireContext(), R.string.html_file_card_gone, Toast.LENGTH_LONG).show();
            dismissAllowingStateLoss();
            return;
        }
        if (openFile != null) openFile.setEnabled(false);
        PickedHtml.read(requireContext(), file, HtmlFile.BOX_LIMIT, got -> {
            if (!isAdded() || codeBox == null || openFile == null) return;
            openFile.setEnabled(true);
            if (got.text == null) {
                sayOfFile(PickedHtml.says(got.trouble, true));
                return;
            }
            String was = codeBox.getText().toString();
            if (was.equals(got.text)) return;
            boolean wasPasted = pastedWhole;
            fill(got.text, true);   // it may be somebody else's page
            if (was.trim().isEmpty()) return;
            before = was;
            beforePasted = wasPasted;
            if (undoFile != null) undoFile.setVisibility(View.VISIBLE);
        });
    }

    /** The text from before the file, and the other way round when tapped again, so neither is lost. */
    private void swapBack() {
        if (codeBox == null || before == null) return;
        String now = codeBox.getText().toString();
        boolean nowPasted = pastedWhole;
        fill(before, beforePasted);
        before = now;
        beforePasted = nowPasted;
    }

    private void fill(@NonNull String html, boolean pasted) {
        if (codeBox == null) return;
        codeBox.getText().replace(0, codeBox.length(), html);   // not setText: that forgets the box's own undo (Ctrl+Z)
        pastedWhole = pasted;
        codeBox.setSelection(0);
        codeBox.scrollTo(0, 0);
    }

    /** A pill: the one primary action (Apply) wears the Studio gradient, the rest are flat. */
    private View makeButton(String label, boolean primary, float dp,
                            @NonNull Runnable onClick) {
        TextView btn = SheetKit.pillButton(requireContext(), label, primary, v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart((int) (8 * dp));
        btn.setLayoutParams(lp);
        return btn;
    }
}
