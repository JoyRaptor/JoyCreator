package com.fadcam.ui.library;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Details of a recording, a photo or a sound: its picture with the three things people look for written large beside it,
 * and the rest in quiet lines below. Nothing here is a button but the map, Copy all and the close.
 *
 * <p>Every line is on the sheet from the first frame; what has to be read from the file fills in where it stands.</p>
 */
final class DetailsSheet {

    private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> new Thread(r, "library-details"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int PICTURE_DP = 132;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Context c;
    private final LibraryItem it;
    private final BottomSheetDialog d;
    private final TextView[] big = new TextView[3];
    private final Map<Integer, TextView> lines = new LinkedHashMap<>();
    @Nullable private TextView map;
    /** "Taken" and "Made" are said only of a date the file itself carries; else it is the day it was saved. */
    private TextView whenLabel;
    private boolean gone;

    private DetailsSheet(Context c, LibraryItem it) {
        this.c = c;
        this.it = it;
        d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
    }

    static void show(@NonNull Context c, @NonNull LibraryItem it) { new DetailsSheet(c, it).open(); }

    private void open() {
        SheetKit.install(d, sheet -> {
            BottomSheetBehavior<View> b = BottomSheetBehavior.from(sheet);
            b.setSkipCollapsed(true);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, dp(16));

        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.library_action_details), null);
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);
        root.addView(top());

        boolean photo = it.isImage(), sound = it.isAudio();
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(10), dp(16), dp(4));
        line(list, R.string.details_name, it.fileName != null ? it.fileName : it.name);
        line(list, photo ? R.string.details_taken : R.string.details_made, null);
        line(list, R.string.details_size, null);
        line(list, R.string.details_kept, keptIn());
        if (!sound) line(list, R.string.details_picture, null);
        if (!photo) line(list, R.string.details_sound, null);
        if (photo) line(list, R.string.details_camera, null);
        if (!sound) line(list, R.string.details_place, null);
        root.addView(list);

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cp.gravity = Gravity.END;
        cp.setMargins(0, dp(10), dp(16), 0);
        root.addView(SheetKit.pillButton(c, c.getString(R.string.details_copy), false, v -> copy((TextView) v)), cp);

        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(c);
        scroll.addView(root, new ViewGroup.LayoutParams(FILL, WRAP));
        d.setContentView(SheetKit.fitNavBar(scroll));
        d.setOnDismissListener(x -> gone = true);
        d.show();
        read();
    }

    // ── the picture, and the three facts beside it ──────────────────────────────────────

    private View top() {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(16), dp(2), dp(16), 0);

        FrameLayout frame = new FrameLayout(c);
        frame.setBackground(LibraryViews.fill(Studio.SUNK, dp(12)));
        frame.setClipToOutline(true);
        TextView glyph = LibraryViews.glyph(c, 34f, Studio.INK_OFF);
        frame.addView(glyph, new FrameLayout.LayoutParams(FILL, FILL));
        ImageView picture = new ImageView(c);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frame.addView(picture, new FrameLayout.LayoutParams(FILL, FILL));
        View corner = new View(c);
        int[] ink = LibraryKindStyle.colours(c, it.kind);
        corner.setBackground(new CornerCut(ink[0], ink[1]));
        frame.addView(corner, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.BOTTOM | Gravity.END));
        LibraryThumbs.bind(it, picture, glyph, dp(PICTURE_DP));
        row.addView(frame, new LinearLayout.LayoutParams(dp(PICTURE_DP), dp(PICTURE_DP)));

        LinearLayout facts = new LinearLayout(c);
        facts.setOrientation(LinearLayout.VERTICAL);
        int[] captions = it.isImage()
                ? new int[] {R.string.details_big_size, R.string.details_big_pixels, R.string.details_big_kind}
                : it.isAudio()
                ? new int[] {R.string.details_big_length, R.string.details_big_channels, R.string.details_big_rate}
                : new int[] {R.string.details_big_length, R.string.details_picture, R.string.details_big_speed};
        for (int i = 0; i < 3; i++) facts.addView(fact(i, captions[i]), new LinearLayout.LayoutParams(FILL, WRAP, 1f));
        facts.setMinimumHeight(dp(PICTURE_DP));   // as tall as the picture, taller with large letters
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        fp.setMarginStart(dp(16));
        row.addView(facts, fp);
        return row;
    }

    private View fact(int i, int caption) {
        LinearLayout one = new LinearLayout(c);
        one.setOrientation(LinearLayout.VERTICAL);
        one.setGravity(Gravity.CENTER_VERTICAL);
        TextView cap = LibraryViews.line(c, 9f, Studio.INK_FAINT, true, Type.REGULAR);
        cap.setText(caption);
        cap.setAllCaps(true);
        cap.setLetterSpacing(0.14f);
        one.addView(cap);
        big[i] = LibraryViews.line(c, 20f, Studio.INK_OFF, false, Type.REGULAR);
        Type.display(big[i], Type.EXTRA);
        big[i].setSingleLine(false);              // large letters: a second line, no dots
        big[i].setEllipsize(null);
        big[i].setText("…");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, WRAP);
        lp.topMargin = dp(3);
        one.addView(big[i], lp);
        return one;
    }

    private void big(int i, @Nullable String value) {
        boolean none = value == null || value.isEmpty();
        big[i].setText(none ? "–" : value);
        big[i].setTextColor(none ? Studio.INK_OFF : Studio.INK);
    }

    // ── the quiet lines ─────────────────────────────────────────────────────────────────

    private void line(LinearLayout list, int label, @Nullable String value) {
        if (list.getChildCount() > 0) {
            View hair = new View(c);
            hair.setBackgroundColor(Studio.LINE);
            list.addView(hair, new LinearLayout.LayoutParams(FILL, Math.max(1, dp(0.5f))));
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(38));
        row.setPadding(0, dp(8), 0, dp(8));
        TextView what = LibraryViews.line(c, 12f, Studio.INK_FAINT, false, Type.REGULAR);
        what.setText(label);
        row.addView(what, new LinearLayout.LayoutParams(dp(84), WRAP));
        if (label == R.string.details_taken || label == R.string.details_made) whenLabel = what;
        TextView v = LibraryViews.line(c, 13f, Studio.INK, false, Type.REGULAR);
        v.setSingleLine(false);
        v.setEllipsize(null);
        v.setLineSpacing(0, 1.2f);
        v.setText(value == null || value.isEmpty() ? "…" : value);
        row.addView(v, new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (label == R.string.details_place) {
            map = SheetKit.iconButton(c, "map", Studio.INK_DIM, c.getString(R.string.details_map));
            map.setVisibility(View.GONE);
            row.addView(map, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        list.addView(row);
        lines.put(label, v);
    }

    private void say(int label, @Nullable String value, int whenNone) {
        TextView v = lines.get(label);
        if (v == null) return;
        boolean none = value == null || value.isEmpty();
        v.setText(none ? c.getString(whenNone) : value);
        v.setTextColor(none ? Studio.INK_FAINT : Studio.INK);
    }

    /** The folder in words a person knows; the whole path is what Copy all gives. */
    @NonNull
    private String keptIn() {
        String s = DetailsFacts.folders(StudioMirror.usageKey(it.uri), c.getString(R.string.details_phone),
                c.getString(R.string.details_card), c.getString(R.string.details_own));
        return s.isEmpty() ? c.getString(R.string.details_elsewhere) : s;
    }

    // ── reading ─────────────────────────────────────────────────────────────────────────

    private void read() {
        final Context app = c.getApplicationContext();
        READER.execute(() -> {
            if (gone) return;   // closed again before its turn came
            final long[] file = it.size >= 0 && it.modified > 0 ? new long[] {it.size, it.modified}
                    : DetailsReader.sizeAndDate(app, Uri.parse(it.uri));
            final DetailsFacts f = DetailsReader.read(app, it);
            if (f == null && LibraryActions.goneFromFolder(app, it)) {   // another app took it away while its card still showed
                MAIN.post(() -> {
                    LibraryShelf.get().gone(it.key);
                    if (gone) return;
                    d.dismiss();
                    JoyToast.error(c, R.string.library_file_gone, Toast.LENGTH_LONG).show();
                });
                return;
            }
            MAIN.post(() -> { if (!gone) fill(file, f); });
            final String town = f == null ? null : DetailsReader.town(app, f);
            if (town != null) MAIN.post(() -> {
                if (!gone) say(R.string.details_place, town + "\n" + f.coordinates(), R.string.details_no_place);
            });
        });
    }

    private void fill(long[] file, @Nullable DetailsFacts f) {
        boolean known = f != null && f.filmedMs > 0;
        long made = known ? f.filmedMs : file[1];
        if (!known) whenLabel.setText(R.string.details_saved);
        String when = made <= 0 ? null : LibraryFormat.date(c, made)
                + (DetailsFacts.saysAgo(made, System.currentTimeMillis()) ? "\n" + LibraryFormat.ago(c, made) : "");
        // a copy keeps the day it was filmed; the day it was put here is worth saying when it is another one
        if (when != null && file[1] - made > DateUtils.DAY_IN_MILLIS) {
            when += "\n" + c.getString(R.string.details_saved_here, LibraryFormat.date(c, file[1]));
        }
        say(it.isImage() ? R.string.details_taken : R.string.details_made, when, R.string.details_unknown);
        String size = LibraryFormat.size(c, file[0]);
        if (f == null) {
            say(R.string.details_size, size, R.string.details_unknown);
            for (int i = 0; i < 3; i++) big(i, null);
            say(R.string.details_picture, null, R.string.details_wont_open);
            say(R.string.details_sound, null, it.isAudio() ? R.string.details_wont_open : R.string.details_unknown);
            say(R.string.details_camera, null, R.string.details_unknown);
            say(R.string.details_place, null, R.string.details_unknown);
            return;
        }
        say(R.string.details_size, it.isImage() ? size : join(size, f.rate()), R.string.details_unknown);
        if (it.isImage()) {
            big(0, f.sizeName(true));
            big(1, f.pixels());
            big(2, f.picture);
        } else {
            big(0, f.length());
            big(1, it.isAudio() ? channels(f) : f.sizeName(false));
            big(2, it.isAudio() ? f.pitch() : f.speed().isEmpty() ? null : c.getString(R.string.details_fps, f.speed()));
        }
        say(R.string.details_picture, join(f.pixels(), f.picture), R.string.details_no_picture);
        say(R.string.details_sound, f.hasSound ? join(f.sound, channels(f), f.pitch()) : null, R.string.details_no_sound);
        say(R.string.details_camera, f.camera, R.string.details_unknown);
        say(R.string.details_place, f.coordinates(), R.string.details_no_place);
        if (map != null && f.hasPlace) {
            map.setVisibility(View.VISIBLE);
            map.setOnClickListener(v -> openMap(f));
        }
    }

    @NonNull
    private String channels(DetailsFacts f) {
        if (f.channels <= 0) return "";
        if (f.channels > 2) return c.getString(R.string.details_channels, f.channels);
        return c.getString(f.channels == 1 ? R.string.details_mono : R.string.details_stereo);
    }

    @NonNull
    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) if (p != null && !p.isEmpty()) b.append(b.length() == 0 ? "" : ", ").append(p);
        return b.toString();
    }

    // ── what can be done ────────────────────────────────────────────────────────────────

    private void openMap(DetailsFacts f) {
        String at = f.coordinates().replace(" ", "");
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at)));
        } catch (ActivityNotFoundException none) {
            d.dismiss();
            JoyToast.makeText(c, c.getString(R.string.details_no_map), Toast.LENGTH_SHORT).show();
        }
    }

    /** The lines as they stand, the length and speed with them, and the whole path instead of the folder's name. */
    private void copy(TextView button) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Integer, TextView> e : lines.entrySet()) {
            int label = e.getKey();
            String said = label == R.string.details_kept ? StudioMirror.usageKey(it.uri)
                    : e.getValue().getText().toString().replace("\n", ", ");
            String speed = label == R.string.details_picture && it.isVideo() ? big[2].getText().toString() : null;
            boolean date = label == R.string.details_taken || label == R.string.details_made;
            b.append(DetailsFacts.copied(date ? whenLabel.getText().toString() : c.getString(label), said, speed));
            if (label == R.string.details_name && !it.isImage()) {
                b.append(DetailsFacts.copied(c.getString(R.string.details_big_length), big[0].getText().toString()));
            }
        }
        ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (m == null) {
            d.dismiss();
            JoyToast.error(c, R.string.videoinfo_no_clipboard, Toast.LENGTH_SHORT).show();
            return;
        }
        m.setPrimaryClip(ClipData.newPlainText(c.getString(R.string.library_action_details), b.toString().trim()));
        // said on the button: a message would come up on the screen under this sheet, where nobody sees it
        button.setText(R.string.details_copied);
        button.setContentDescription(c.getString(R.string.details_copied));
        MAIN.removeCallbacksAndMessages(button);
        MAIN.postAtTime(() -> {
            button.setText(R.string.details_copy);
            button.setContentDescription(c.getString(R.string.details_copy));
        }, button, android.os.SystemClock.uptimeMillis() + 2000);
    }

    private int dp(float v) { return SheetKit.dp(c, v); }
}
