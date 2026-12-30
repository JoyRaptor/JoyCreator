package com.fadcam.forensics.ui;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.fragment.app.Fragment;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Detect's pictures saved as one ZIP: what will be in it lies on top, one button saves it (FR1-d7). */
public final class MomentExportFragment extends Fragment {
    private static final String TAG = "MomentExport";
    /** One export at a time, and it goes on when the page is left. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** So many are being written, of so many; 0 of 0 when none. For a page that is opened again meanwhile. */
    private static volatile int done, all;
    @Nullable private static MomentExportFragment shown;

    private TextView words, save;
    private MomentFan fan;
    /** Every moment, also one whose picture is gone: the list still says it was seen. */
    private List<ForensicsSnapshotWithMedia> rows = Collections.emptyList();
    private int pictures;

    private final ActivityResultLauncher<String> where =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), this::write);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        LivePage page = new LivePage(c, getString(R.string.detect_export_title), () -> OverlayNavUtil.popLevel(requireActivity()));
        page.setId(R.id.detect_export);
        fan = new MomentFan(c);
        page.stage.addView(fan, new FrameLayout.LayoutParams(-1, -1));
        words = LivePage.glass(c, getString(R.string.detect_export_counting), false);
        words.setId(R.id.detect_export_words);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.setMargins(0, 0, 0, SheetKit.dp(c, 12));
        page.stage.addView(words, p);
        save = SheetKit.pillButton(c, getString(R.string.detect_export_save), true, v -> choose());
        save.setId(R.id.detect_export_save);
        page.foot(save);
        TextView about = new TextView(c);
        about.setText(R.string.detect_export_about);
        about.setTextColor(com.fadcam.ui.faditor.Studio.INK_DIM);
        about.setTextSize(13.5f);
        com.fadcam.ui.type.Type.body(about, com.fadcam.ui.type.Type.REGULAR);
        about.setLineSpacing(0, 1.25f);
        about.setPadding(SheetKit.dp(c, 6), SheetKit.dp(c, 14), SheetKit.dp(c, 6), 0);
        page.foot(about);
        shown = this;
        say(null);
        look();
        return page;
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        if (shown == this) shown = null;
    }

    private void choose() {
        String name = "Detect " + new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(new Date()) + ".zip";
        try {
            where.launch(name);
        } catch (ActivityNotFoundException none) {               // a phone with its file picker switched off
            Uri to = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ? null : inDownloads(requireContext(), name);
            if (to == null) JoyToast.warn(requireContext(), R.string.detect_export_no_picker, Toast.LENGTH_LONG).show();
            else write(to);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Nullable private static Uri inDownloads(Context c, String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, name);
        v.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
        try {
            return c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        } catch (RuntimeException full) {
            FLog.w(TAG, "no place in Downloads", full);
            return null;
        }
    }

    /** What there is. */
    private void look() {
        Context app = requireContext().getApplicationContext();
        boolean hide = SharedPreferencesManager.getInstance(app).isLabHideThumbnailsEnabled();
        new Thread(() -> {
            long size = 0;
            int have = 0;
            List<Uri> top = new ArrayList<>();
            List<ForensicsSnapshotWithMedia> found = ForensicsDatabase.getInstance(app).aiEventSnapshotDao()
                    .getGallerySnapshots(null, 0f, null, 0L, Integer.MAX_VALUE);
            for (ForensicsSnapshotWithMedia r : found) {
                long s = size(app, r.imageUri);
                if (s <= 0) continue;
                have++;
                size += s;
                if (!hide && top.size() < MomentFan.MOST) top.add(Uri.parse(r.imageUri));
            }
            int count = have;
            String said = count == 0 ? null : app.getResources().getQuantityString(R.plurals.detect_pictures, count, count)
                    + "  ·  " + Formatter.formatFileSize(app, size);
            MAIN.post(() -> {
                if (!isAdded() || getView() == null) return;
                rows = found;
                pictures = count;
                fan.show(top, hide ? Math.min(MomentFan.MOST, count) : 0);
                say(said == null ? getString(R.string.detect_export_nothing) : said);
            });
        }, TAG).start();
    }

    /** {@code said} null: leaves the words as they are. */
    private void say(@Nullable CharSequence said) {
        if (said != null) words.setText(said);
        boolean busy = all > 0;
        save.setText(busy ? getString(R.string.detect_export_saving, done, all) : getString(R.string.detect_export_save));
        SheetKit.label(save, save.getText());
        save.setEnabled(!busy && pictures > 0);
        save.setAlpha(save.isEnabled() ? 1f : busy ? 0.75f : 0.4f);
    }

    private static void show(@Nullable CharSequence said) {
        MAIN.post(() -> {
            if (shown != null && shown.isAdded() && shown.getView() != null) shown.say(said);
        });
    }

    private void write(@Nullable Uri to) {
        if (to == null || all > 0) return;
        Context app = requireContext().getApplicationContext();
        List<ForensicsSnapshotWithMedia> what = rows;
        done = 0;
        all = Math.max(1, what.size());
        say(null);
        WORK.execute(() -> {
            String said;
            boolean good = false;
            try {
                int in = save(app, to, what);
                good = true;
                said = app.getResources().getQuantityString(R.plurals.detect_export_saved, in, in);
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "not exported", e);
                remove(app, to);
                said = app.getString(R.string.detect_export_not);
            }
            done = all = 0;
            String end = said;
            boolean ok = good;
            MAIN.post(() -> (ok ? JoyToast.done(app, end, Toast.LENGTH_LONG) : JoyToast.warn(app, end, Toast.LENGTH_LONG)).show());
            show(end);
        });
    }

    private static int save(Context app, Uri to, List<ForensicsSnapshotWithMedia> what) throws IOException {
        ContentResolver files = app.getContentResolver();
        OutputStream out = files.openOutputStream(to, "wt");
        if (out == null) throw new IOException("the chosen place gives no file");
        return MomentExport.write(what, uri -> files.openInputStream(Uri.parse(uri)), out, System.currentTimeMillis(), n -> {
            done = n;
            if (n % 10 == 0) show(null);
            return true;
        });
    }

    /** Half a file helps nobody. */
    private static void remove(Context app, Uri half) {
        try {
            if (MediaStore.AUTHORITY.equals(half.getAuthority())) app.getContentResolver().delete(half, null, null);
            else DocumentsContract.deleteDocument(app.getContentResolver(), half);
        } catch (IOException | RuntimeException stays) {
            FLog.w(TAG, "the half file stays", stays);
        }
    }

    private static long size(Context app, @Nullable String uri) {
        if (uri == null || uri.isEmpty()) return 0;
        Uri u = Uri.parse(uri);
        if ("file".equals(u.getScheme()) && u.getPath() != null) return new File(u.getPath()).length();
        try (AssetFileDescriptor f = app.getContentResolver().openAssetFileDescriptor(u, "r")) {
            return f == null ? 0 : Math.max(1, f.getLength());
        } catch (IOException | RuntimeException gone) {
            return 0;
        }
    }
}
