package cc.joycreator.updates;

import android.app.Dialog;
import android.content.Context;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.KitSheet;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.size.ContentColumn;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** The slide-up "there is a newer version" prompt, for a stable release or a beta. */
public class UpdateSheet extends BottomSheetDialogFragment {

    private static final String ARG_VERSION = "version";
    private static final String ARG_URL = "url";
    private static final String ARG_BETA = "beta";
    private static final String LATEST_PAGE = "https://github.com/JoyRaptor/JoyCreator/releases/latest";

    private BackgroundLoad<LoadedNotes> loading;

    public static UpdateSheet stable(String version, String url) {
        return create(version, url, false);
    }

    public static UpdateSheet beta(String version, String url) {
        return create(version, url, true);
    }

    private static UpdateSheet create(String version, String url, boolean beta) {
        Bundle args = new Bundle();
        args.putString(ARG_VERSION, version);
        args.putString(ARG_URL, url);
        args.putBoolean(ARG_BETA, beta);
        UpdateSheet sheet = new UpdateSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        if (dialog instanceof BottomSheetDialog) {
            // Fully open at once: sideways on a phone a half-open sheet hides its button.
            BottomSheetBehavior<?> behaviour = ((BottomSheetDialog) dialog).getBehavior();
            behaviour.setSkipCollapsed(true);
            behaviour.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        KitSheet.skin(getDialog());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context c = requireContext();
        Bundle args = requireArguments();
        boolean beta = args.getBoolean(ARG_BETA);
        String version = args.getString(ARG_VERSION);
        String page = WebLinks.orElse(args.getString(ARG_URL), LATEST_PAGE);

        LinearLayout root = column(c);
        SheetKit.Header header = SheetKit.header(c,
                getString(beta ? R.string.update_beta_title : R.string.update_available_title), null);
        TextView close = SheetKit.iconButton(c, "close", Studio.INK_DIM, getString(R.string.desc_close));
        close.setOnClickListener(v -> dismissAllowingStateLoss());
        header.addTrailing(close);
        root.addView(header.view);

        TextView versions = VersionLine.view(c, RunningVersion.of(c), version == null ? "" : version);
        versions.setPadding(dp(13), 0, dp(13), dp(8));
        root.addView(versions);

        LinearLayout body = column(c);
        CappedScrollView scroll = new CappedScrollView(c);
        scroll.addView(body);
        root.addView(scroll);

        if (beta) {
            body.addView(betaWords(c));
            addButton(root, SheetKit.pillButton(c, getString(R.string.update_get_beta), true, v -> {
                LinkOpener.open(v.getContext(), page);
                dismissAllowingStateLoss();
            }));
            addButton(root, SheetKit.pillButton(c, getString(R.string.update_maybe_later), false,
                    v -> dismissAllowingStateLoss()));
        } else {
            loadNotes(c, body);
            addButton(root, SheetKit.pillButton(c, getString(R.string.visit_github), true,
                    v -> LinkOpener.open(v.getContext(), page)));
        }

        root.setPadding(0, 0, 0, dp(12));
        SheetKit.fitNavBar(root);
        ContentColumn.keep(root);
        return root;
    }

    @Override
    public void onDestroyView() {
        if (loading != null) loading.cancel();
        loading = null;
        super.onDestroyView();
    }

    private View betaWords(Context c) {
        TextView words = new TextView(c);
        words.setText(R.string.update_beta_desc);
        words.setTextColor(Studio.INK_DIM);
        words.setTextSize(13f);
        words.setLineSpacing(0, 1.2f);
        Type.body(words, Type.REGULAR);
        words.setPadding(dp(13), 0, dp(13), dp(6));
        return words;
    }

    /** The body stays empty unless the notes arrive while this view is still here. */
    private void loadNotes(Context c, LinearLayout body) {
        AssetManager assets = c.getApplicationContext().getAssets();
        loading = BackgroundLoad.start(() -> LoadedNotes.online(assets), notes -> {
            body.addView(SheetKit.sectionLabel(c, getString(R.string.changelog_label), 0));
            LinearLayout words = NotesView.build(c, notes);
            words.setPadding(dp(13), 0, dp(13), dp(6));
            body.addView(words);
        });
    }

    private void addButton(LinearLayout root, View button) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(13), dp(8), dp(13), 0);
        root.addView(button, lp);
    }

    private static LinearLayout column(Context c) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return column;
    }

    private int dp(float value) {
        return SheetKit.dp(requireContext(), value);
    }
}
