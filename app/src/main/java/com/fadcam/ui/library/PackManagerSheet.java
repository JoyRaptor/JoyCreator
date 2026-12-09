package com.fadcam.ui.library;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.PackManager;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * PACK-1's pack manager: the Joy packs you installed, what each holds, Remove, and Put back right after a removal (one
 * Undo step). The brain is {@link PackManager} (tested on a plain JVM); this is only the sheet. Removing moves the pack's
 * folder to Recently Deleted, never deletes it, and never touches the person's own saved copies.
 */
final class PackManagerSheet {
    private final Context c;
    private final BottomSheetDialog d;
    private final LinearLayout body;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The removal just made, for the Put back strip: its name in Trash and the pack's name. */
    @Nullable private String undoTrash, undoName;

    /** Each pack's tiny cover picture (by pack folder), read off the main thread with every list. */
    private final java.util.Map<String, Bitmap> covers = new java.util.HashMap<>();
    private final Runnable pickFile;

    private PackManagerSheet(@NonNull Context c, @NonNull Runnable pickFile) {
        this.c = c;
        this.pickFile = pickFile;
        d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, null);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.packs_title), null);
        header.addTrailing(SheetKit.closeButton(c, d::dismiss));
        root.addView(header.view);
        root.addView(SheetKit.subtitle(c, c.getString(R.string.packs_subtitle)));
        body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        ScrollView sv = new ScrollView(c);
        sv.addView(body);
        root.addView(sv);
        d.setContentView(SheetKit.fitNavBar(root));
        // Coming back from the install question (it sits over this sheet): the list shows the new or updated pack.
        d.getWindow().getDecorView().getViewTreeObserver().addOnWindowFocusChangeListener(focus -> {
            if (focus && d.isShowing() && opened) reload();
        });
    }

    private boolean opened;

    /** {@code pickFile} opens the system file picker; the picked file comes back through {@link #openFile}. */
    static void show(@NonNull Context c, @NonNull Runnable pickFile) {
        PackManagerSheet s = new PackManagerSheet(c, pickFile);
        s.d.show();
        s.opened = true;
        s.reload();
    }

    /** A .joypack picked from the manager: the same "new / update / same / older" question as opening it from a file manager. */
    static void openFile(@NonNull Context c, @NonNull android.net.Uri uri) {
        android.content.Intent in = new android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                .setClass(c, cc.joycreator.textlab.PackOpenActivity.class)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startActivity(in);
    }

    private void reload() {
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(c);
            List<PackManager.Row> rows = jf == null ? null : PackManager.list(jf.fs);
            java.util.Map<String, Bitmap> pics = new java.util.HashMap<>();
            if (rows != null) {
                for (PackManager.Row r : rows) {
                    String cover = r.coverPath();
                    if (cover == null) continue;
                    Bitmap b = decodeCover(jf, cover);
                    if (b != null) pics.put(r.dir, b);
                }
            }
            main.post(() -> {
                if (!d.isShowing()) return;
                covers.clear();
                covers.putAll(pics);
                fill(rows);
            });
        });
    }

    /** A small square-ish thumbnail of the cover; null when it cannot be read (the row then shows its icon). */
    @Nullable
    private static Bitmap decodeCover(@NonNull JoyFolder jf, @NonNull String path) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = jf.fs.open(path)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 192) sample *= 2;
            BitmapFactory.Options real = new BitmapFactory.Options();
            real.inSampleSize = sample;
            try (java.io.InputStream in = jf.fs.open(path)) {
                return BitmapFactory.decodeStream(in, null, real);
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private void fill(@Nullable List<PackManager.Row> rows) {
        body.removeAllViews();
        if (undoTrash != null) body.addView(undoStrip());
        if (rows == null) {
            body.addView(SheetKit.subtitle(c, c.getString(R.string.packs_choose_folder)));
            return;
        }
        LinearLayout file = SheetKit.detailRow(c, "upload_file", SheetKit.ROW_LABEL, c.getString(R.string.packs_file_row),
                c.getString(R.string.packs_file_desc), null, true);
        SheetKit.label(file, c.getString(R.string.hover_packs_file_row));
        file.setOnClickListener(v -> pickFile.run());
        body.addView(file);
        if (rows.isEmpty()) {
            body.addView(SheetKit.subtitle(c, c.getString(R.string.packs_none)));
            return;
        }
        long bytes = 0;
        for (PackManager.Row r : rows) bytes += r.bytes;
        body.addView(SheetKit.subtitle(c, c.getString(R.string.packs_total, rows.size(), Formatter.formatShortFileSize(c, bytes))));
        for (PackManager.Row r : rows) body.addView(rowFor(r));
    }

    private View rowFor(@NonNull PackManager.Row r) {
        StringBuilder desc = new StringBuilder();
        if (r.pack != null) {
            if (!r.pack.author.isEmpty()) {
                desc.append(r.pack.version.isEmpty() ? c.getString(R.string.textlab_pack_by, r.pack.author)
                        : c.getString(R.string.packs_by_version, r.pack.author, r.pack.version));
            } else if (!r.pack.version.isEmpty()) {
                desc.append(c.getString(R.string.packs_version, r.pack.version));
            }
            if (!r.pack.about.isEmpty()) append(desc, r.pack.about);
        }
        switch (r.state) {
            case NEEDS_NEWER:
                append(desc, c.getString(R.string.packs_state_newer));
                break;
            case UNREADABLE:
                append(desc, c.getString(R.string.packs_state_unreadable));
                break;
            default:
                append(desc, holdsLine(r));
                if (r.waitingItems > 0) {
                    append(desc, c.getString(r.waitingItems == 1 ? R.string.packs_waits_one : R.string.packs_waits_many, r.waitingItems));
                }
        }
        TextView remove = SheetKit.pillButton(c, c.getString(R.string.packs_remove), false, v -> remove(r));
        SheetKit.label(remove, c.getString(R.string.hover_packs_remove));
        View trailing = remove;
        if (r.pack != null && r.state != PackManager.State.UNREADABLE) {
            // P092: pick a newer .joypack of this pack; the open card shows the version change and the old folder goes to Recently Deleted
            TextView update = SheetKit.pillButton(c, c.getString(R.string.packs_update), false, v -> pickUpdate(r));
            SheetKit.label(update, c.getString(R.string.hover_packs_update));
            LinearLayout both = new LinearLayout(c);
            both.setOrientation(LinearLayout.HORIZONTAL);
            both.setGravity(Gravity.CENTER_VERTICAL);
            both.addView(update);
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gap.setMarginStart(SheetKit.dp(c, 8));
            both.addView(remove, gap);
            trailing = both;
        }
        LinearLayout row = SheetKit.detailRow(c, "inventory_2", SheetKit.ROW_LABEL, r.name(), desc, trailing, false);
        Bitmap cover = covers.get(r.dir);
        if (cover != null && row.getChildCount() > 0) {
            // the pack's own cover in place of the generic icon: a small rounded picture, same 32dp slot
            ImageView img = new ImageView(c);
            img.setImageBitmap(cover);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setClipToOutline(true);
            img.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), SheetKit.dp(c, 6));
                }
            });
            img.setContentDescription(c.getString(R.string.hover_packs_cover));
            SheetKit.label(img, c.getString(R.string.hover_packs_cover));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(SheetKit.dp(c, 40), SheetKit.dp(c, 40));
            lp.setMarginEnd(SheetKit.dp(c, 12));
            row.removeViewAt(0);
            row.addView(img, 0, lp);
        }
        return row;
    }

    /** "1 title look, 3 fonts  ·  1.2 MB": what the pack holds in the person's words, then its size. */
    private String holdsLine(@NonNull PackManager.Row r) {
        String size = Formatter.formatShortFileSize(c, r.bytes);
        StringBuilder what = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : r.holds().entrySet()) {
            if (what.length() > 0) what.append(", ");
            what.append(cc.joycreator.textlab.PackOpenActivity.counted(c, e.getKey(), e.getValue()));
        }
        return what.length() == 0 ? c.getString(R.string.packs_holds_nothing, size)
                : c.getString(R.string.packs_holds_list, what, size);
    }

    private void pickUpdate(@NonNull PackManager.Row r) {
        if (r.pack == null) return;
        android.content.Intent i = new android.content.Intent(c, cc.joycreator.textlab.PackOpenActivity.class)
                .setAction(cc.joycreator.textlab.PackOpenActivity.ACTION_PICK_UPDATE)
                .putExtra(cc.joycreator.textlab.PackOpenActivity.EXTRA_PACK_ID, r.pack.id);
        if (!(c instanceof android.app.Activity)) i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        d.dismiss();
        c.startActivity(i);
    }

    private static void append(StringBuilder sb, String more) {
        if (sb.length() > 0) sb.append("\n");
        sb.append(more);
    }

    private View undoStrip() {
        TextView back = SheetKit.pillButton(c, c.getString(R.string.packs_put_back), true, v -> putBack());
        SheetKit.label(back, c.getString(R.string.hover_packs_put_back));
        LinearLayout row = SheetKit.detailRow(c, "delete_outline", SheetKit.ROW_LABEL,
                c.getString(R.string.packs_removed, undoName), null, back, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private void remove(@NonNull PackManager.Row r) {
        final String name = r.name();
        JoyFolderHome.io().execute(() -> {
            String trashed = null, why = null;
            try {
                JoyFolder jf = JoyFolderHome.open(c);
                if (jf == null) throw new java.io.IOException(c.getString(R.string.packs_choose_folder));
                trashed = PackManager.remove(jf, r.dir, System.currentTimeMillis());
                changed();
            } catch (Exception e) {
                why = e.getMessage();
            }
            String t = trashed, w = why;
            main.post(() -> {
                if (t != null) {
                    undoTrash = t;
                    undoName = name;
                } else {
                    JoyToast.error(c, c.getString(R.string.packs_failed, w), android.widget.Toast.LENGTH_LONG).show();
                }
                reload();
            });
        });
    }

    private void putBack() {
        final String t = undoTrash, name = undoName;
        if (t == null) return;
        JoyFolderHome.io().execute(() -> {
            String why = null;
            try {
                JoyFolder jf = JoyFolderHome.open(c);
                if (jf == null) throw new java.io.IOException(c.getString(R.string.packs_choose_folder));
                PackManager.putBack(jf, t);
                changed();
            } catch (Exception e) {
                why = e.getMessage();
            }
            String w = why;
            main.post(() -> {
                if (w == null) {
                    undoTrash = null;
                    JoyToast.done(c, c.getString(R.string.packs_put_back_done, name), android.widget.Toast.LENGTH_SHORT).show();
                } else {
                    JoyToast.error(c, c.getString(R.string.packs_failed, w), android.widget.Toast.LENGTH_LONG).show();
                }
                reload();
            });
        });
    }

    /** Every wing that reads packs sees the change (Studio's copies, VisLab's shelf), as an install does. */
    private void changed() {
        com.fadcam.joyfolder.studio.PackSuppliesSync.sync(c);
        com.fadcam.vislab.room.VisLabSession.packsChanged(c);
    }
}
