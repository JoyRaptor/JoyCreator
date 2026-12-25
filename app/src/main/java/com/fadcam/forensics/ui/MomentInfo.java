package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.ImageViewerActivity;
import com.fadcam.ui.VideoPlayerActivity;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.ChipGroup;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** What is known of a picture in the viewer: what was seen, how sure, when, and where in which video (FR1-d5). Only what is known. */
public final class MomentInfo extends BottomSheetDialogFragment {
    private static final String WHAT = "what", KIND = "kind", SURE = "sure", WHEN = "when", AT = "at", FILM = "film",
            FILM_LINK = "film_link", PICTURE = "picture";

    private final StringBuilder words = new StringBuilder();

    @NonNull
    public static MomentInfo of(@Nullable String what, @Nullable String kind, float sure, long when, long at,
                                @Nullable String film, @Nullable Uri filmLink, @NonNull Uri picture) {
        Bundle b = new Bundle();
        b.putString(WHAT, what);
        b.putString(KIND, kind);
        b.putFloat(SURE, sure);
        b.putLong(WHEN, when);
        b.putLong(AT, at);
        b.putString(FILM, film);
        b.putString(FILM_LINK, filmLink == null ? null : filmLink.toString());
        b.putString(PICTURE, picture.toString());
        MomentInfo sheet = new MomentInfo();
        sheet.setArguments(b);
        return sheet;
    }

    @Override
    public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = super.onCreateDialog(state);
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        Bundle b = requireArguments();
        words.setLength(0);
        String kind = kind(b.getString(KIND));
        String what = b.getString(WHAT);
        what = TextUtils.isEmpty(what) ? kind : what.substring(0, 1).toUpperCase(Locale.getDefault()) + what.substring(1);
        boolean moment = !TextUtils.isEmpty(what);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, moment ? what : getString(R.string.detect_info_picture), null);
        header.addTrailing(SheetKit.closeButton(c, this::dismiss));
        root.addView(header.view);
        NestedScrollView scroll = new NestedScrollView(c);
        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(all);
        root.addView(scroll);

        if (moment) {
            words.append(what).append('\n');
            if (!TextUtils.isEmpty(kind) && !kind.equalsIgnoreCase(what)) say(all, "category", R.string.detect_info_kind, kind);
            if (b.getFloat(SURE) > 0) say(all, "verified", R.string.detect_info_sure, Math.round(b.getFloat(SURE) * 100) + "%");
        }
        long when = b.getLong(WHEN);
        if (when > 0) {
            say(all, "schedule", R.string.detect_info_when,
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.getDefault()).format(new Date(when)));
        }
        String link = b.getString(FILM_LINK), film = b.getString(FILM);
        long at = Math.max(0, b.getLong(AT));
        if (!TextUtils.isEmpty(film) || !TextUtils.isEmpty(link)) {
            String name = TextUtils.isEmpty(film) ? Uri.parse(link).getLastPathSegment() : film;
            say(all, "movie", R.string.detect_info_film, moment ? getString(R.string.detect_info_film_at, name, time(at)) : name);
        }
        String picture = b.getString(PICTURE, "");
        String file = Uri.parse(picture).getLastPathSegment();
        say(all, "image", R.string.detect_info_file, file == null ? picture : file.substring(file.lastIndexOf('/') + 1));

        ChipGroup row = new ChipGroup(c);
        row.setChipSpacingHorizontal(SheetKit.dp(c, 8));
        row.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 14), SheetKit.dp(c, 12), 0);
        if (moment && !TextUtils.isEmpty(link)) {
            row.addView(SheetKit.pillButton(c, getString(R.string.detect_play_from_here), true, v -> play(Uri.parse(link), at)));
        }
        row.addView(SheetKit.pillButton(c, getString(R.string.detect_info_copy), false, v -> copy(link, picture)));
        all.addView(row);
        return SheetKit.fitNavBar(root);
    }

    private void say(LinearLayout to, String icon, int what, CharSequence value) {
        words.append(getString(what)).append(": ").append(value).append('\n');
        to.addView(SheetKit.detailRow(requireContext(), icon, Studio.INK_DIM, value, getString(what), null, false));
    }

    @Nullable
    private String kind(@Nullable String type) {
        if (type == null) return null;
        switch (type) {
            case "PERSON": return getString(R.string.forensics_filter_person);
            case "VEHICLE": return getString(R.string.forensics_filter_vehicle);
            case "PET": return getString(R.string.forensics_filter_pet);
            case "OBJECT": return getString(R.string.forensics_filter_object);
            default: return type;
        }
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void play(Uri film, long at) {
        try {
            startActivity(new Intent(requireContext(), VideoPlayerActivity.class)
                    .setData(film)
                    .putExtra(ImageViewerActivity.EXTRA_OPEN_AT_MS, at)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            dismiss();
        } catch (RuntimeException e) {
            FLog.w("MomentInfo", "the video does not open", e);
            JoyToast.warn(requireContext(), R.string.detect_info_no_film, Toast.LENGTH_SHORT).show();
        }
    }

    private void copy(@Nullable String link, String picture) {
        ClipboardManager board = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (board == null) return;
        board.setPrimaryClip(ClipData.newPlainText(getString(R.string.detect_info_picture),
                words + (TextUtils.isEmpty(link) ? "" : link + "\n") + picture));
        JoyToast.done(requireContext(), R.string.detect_info_copied, Toast.LENGTH_SHORT).show();
    }
}
