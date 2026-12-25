package com.fadcam.joyfolder.studio;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.fadcam.ui.dialogkit.DialogKind;

import cc.joycreator.space.Previews;

import static cc.joycreator.space.Previews.sizeOf;

/**
 * "Space": where the room on the phone goes, and a deliberate way to get some back.
 *
 * <p>The owner's "free up space" (INBOX 2026-09-09): show sizes and let people reclaim space on purpose, rather
 * than asking at import time. Three parts: the Joy Creator folder by kind (and its Trash, emptied in the existing
 * Recently deleted screen); what the app keeps inside itself, with its rebuildable caches clearable; and the
 * biggest files in the folder, each saying whether any project uses it, so an unused one can go to Trash.</p>
 *
 * <p>Clearing caches refuses while an export runs or a project is open: those are the moments a cache is in use.</p>
 */
public class SpaceActivity extends AppCompatActivity {

    private static final int GROUND = 0xFF050507;
    private static final int PANEL = 0xFF111114;
    private static final int PANEL_2 = 0xFF1C1C22;
    private static final int TEXT = 0xFFE9E9EE;
    private static final int MUTED = 0xFFA1A1AC;
    private static final int CAREFUL = 0xFFFBBF24;

    private LinearLayout col;
    private boolean busy;

    /** The page that took this one's place ("Films and space", 12-25). */
    public static Intent intent(Context c) {
        return cc.joycreator.space.FilmsSpaceActivity.intent(c);
    }

    /** This page: one touch away at the foot of the new one. */
    public static Intent old(Context c) {
        return new Intent(c, SpaceActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(GROUND);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(GROUND);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    // ── Reading ──────────────────────────────────────────────────────────

    private static final class Report {
        boolean folder;
        String folderWhere;
        final Map<String, Long> byKind = new LinkedHashMap<>();
        long folderTotal, trash;
        final List<FolderIndex.Item> biggest = new ArrayList<>();
        final List<Boolean> biggestUsed = new ArrayList<>();
        long working, caches, otherInside;
        /** PTK-r: the player toolkit's edited versions (a part of {@link #caches}). */
        long edits;
        /** FR2-d: recordings kept only inside the app, which go with an uninstall, and their move to the folder. */
        RecordingsMoveRun.Status takes;
    }

    private void load() {
        col.removeAllViews();
        header();
        col.addView(text("Measuring…", 14, MUTED, false));
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            Report r = measure(app);
            runOnUiThread(() -> {
                if (!isFinishing()) paint(r);
            });
        });
    }

    private static Report measure(Context c) {
        Report r = new Report();
        for (String k : new String[]{"Projects", "Drawings", "Recordings", "Exports", "Pictures, clips and sounds", "Other"}) {
            r.byKind.put(k, 0L);
        }
        JoyFolder jf = JoyFolderHome.open(c);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        if (jf != null) {
            r.folder = true;
            r.folderWhere = JoyFolderHome.describe(JoyFolderHome.treeUri(c));
            try {
                jf.index.scan(jf.fs);
                List<FolderIndex.Item> items = new ArrayList<>(jf.index.items());
                for (FolderIndex.Item it : items) {
                    String k = kindOf(it);
                    r.byKind.put(k, r.byKind.get(k) + it.size);
                    r.folderTotal += it.size;
                }
                for (long size : jf.trashSizes().values()) r.trash += Math.max(0, size);
                items.sort((a, b) -> Long.compare(b.size, a.size));
                Set<String> used = StudioMirror.usedByAnyProject(c);
                for (FolderIndex.Item it : items) {
                    if (r.biggest.size() >= 8) break;
                    FileKind kind = FileKind.of(Placement.nameOf(it.path));
                    if (kind == FileKind.PROJECT || kind == FileKind.DRAWING) continue;   // the work itself
                    // the person's project tags: tiny, never "unused", never offered for Trash (W1-P082)
                    if (com.fadcam.ui.library.ProjectTagsFile.isTagsFile(it.path)) continue;
                    r.biggest.add(it);
                    boolean u = saf != null && used.contains(StudioMirror.usageKey(saf.documentUri(it.path).toString()));
                    r.biggestUsed.add(u);
                }
            } catch (Exception ignored) {
            }
        }
        r.caches = Previews.size(c);
        r.edits = sizeOf(new File(c.getCacheDir(), "ptk-render"));
        r.working = sizeOf(new File(c.getFilesDir(), "faditor/projects"));
        File jb = c.getExternalFilesDir("joybrush");
        if (jb != null) r.working += sizeOf(jb);
        long inside = sizeOf(c.getFilesDir());
        File ext = c.getExternalFilesDir(null);
        if (ext != null) inside += sizeOf(ext);
        r.otherInside = Math.max(0, inside - Previews.inFiles(c) - r.working);
        r.takes = RecordingsMoveRun.status(c);
        return r;
    }

    private static String kindOf(FolderIndex.Item it) {
        String name = Placement.nameOf(it.path);
        FileKind k = FileKind.of(name);
        if (k == FileKind.PROJECT) return "Projects";
        if (k == FileKind.DRAWING) return "Drawings";
        if ("export".equals(it.origin)) return "Exports";
        if ("recording".equals(it.origin) || com.fadcam.utils.RecordingStoragePaths.JoyKind.ofName(name) != null) return "Recordings";
        if (k == FileKind.VIDEO || k == FileKind.AUDIO || k == FileKind.IMAGE) return "Pictures, clips and sounds";
        return "Other";
    }

    // ── Showing ──────────────────────────────────────────────────────────

    private void header() {
        TextView back = text("‹ Back", 15, MUTED, false);
        back.setPadding(0, dp(4), 0, dp(12));
        back.setOnClickListener(v -> finish());
        tip(back, "Back");
        col.addView(back);
        col.addView(text("Space", 26, TEXT, true));
        TextView why = text("Where the room on your phone goes, and a way to get some back on purpose.", 15, MUTED, false);
        why.setPadding(0, dp(8), 0, dp(8));
        col.addView(why);
    }

    private void paint(Report r) {
        col.removeAllViews();
        header();

        // 1. The folder
        LinearLayout folder = panel();
        folder.addView(text(r.folder ? "Your Joy Creator folder · " + size(r.folderTotal) : "Your Joy Creator folder", 15, TEXT, true));
        if (!r.folder) {
            folder.addView(line("Can't be reached right now. Nothing has been lost."));
        } else {
            folder.addView(line(r.folderWhere));
            for (Map.Entry<String, Long> e : r.byKind.entrySet()) {
                if (e.getValue() > 0) folder.addView(row(e.getKey(), size(e.getValue())));
            }
            if (r.trash > 0) {
                folder.addView(row("In Trash", size(r.trash)));
                folder.addView(line("Empty it in Settings → Trash."));
            }
        }
        col.addView(folder);

        // 2. Inside the app
        LinearLayout inside = panel();
        inside.addView(text("Inside the app · " + size(r.working + r.caches + r.otherInside), 15, TEXT, true));
        inside.addView(row("Working copies of projects and drawings", size(r.working)));
        inside.addView(row("Older recordings and app files", size(r.otherInside)));
        paintTakes(inside, r.takes);
        inside.addView(row("Made again when needed (previews, waveforms, playback copies)", size(r.caches)));
        inside.addView(line("Clearing that part is safe: it's made again when needed, which takes a little longer the first time."));
        if (r.caches > 0) {
            LinearLayout b = buttons();
            b.addView(pill("Clear " + size(r.caches), true, v -> clearCaches()));
            inside.addView(b);
        }
        // PTK-r (12-18): the player's quick edits keep one playback version per edited video, under a size limit
        inside.addView(row("Of that, edited videos' playback versions", size(r.edits)));
        inside.addView(line("Your edits themselves are kept in your folder; a cleared version is made again the next time you play it."));
        if (r.edits > 0) {
            LinearLayout b = buttons();
            b.addView(pill("Clear saved edit previews", false, v -> clearEditCache()));
            inside.addView(b);
        }
        col.addView(inside);

        // 3. Biggest files
        if (!r.biggest.isEmpty()) {
            LinearLayout big = panel();
            big.addView(text("Biggest files in your folder", 15, TEXT, true));
            big.addView(line("Tap one no project uses to move it to Trash."));
            for (int i = 0; i < r.biggest.size(); i++) {
                FolderIndex.Item it = r.biggest.get(i);
                boolean used = r.biggestUsed.get(i);
                // The name gives way, never the size or the note: on one shared line they ran into each other.
                String name = Placement.nameOf(it.path);
                LinearLayout t = row(name, size(it.size) + (used ? "" : "  ·  no project uses it"));
                TextView n = (TextView) t.getChildAt(0);
                n.setSingleLine(true);
                n.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                if (!used) {
                    n.setTextColor(CAREFUL);
                    ((TextView) t.getChildAt(1)).setTextColor(CAREFUL);
                    t.setPadding(0, dp(10), 0, dp(10));
                    t.setOnClickListener(v -> confirmTrash(it));
                    tip(t, "Move " + name + " to Trash");
                }
                big.addView(t);
            }
            // Unused files, for the bulk button below.
            List<FolderIndex.Item> unused = new ArrayList<>();
            for (int i = 0; i < r.biggest.size(); i++) {
                if (!r.biggestUsed.get(i)) unused.add(r.biggest.get(i));
            }
            if (!unused.isEmpty()) {
                LinearLayout unusedRow = buttons();
                unusedRow.addView(pill("Move unused to Trash…", false, v -> confirmTrashUnused(unused)));
                big.addView(unusedRow);
            }
            col.addView(big);
        }
    }

    /** FR2-d: the recordings an uninstall would delete, and moving them to the folder. */
    private void paintTakes(LinearLayout in, RecordingsMoveRun.Status t) {
        if (RecordingsMoveRun.now() != null) {
            TextView going = line("");
            in.addView(going);
            LinearLayout b = buttons();
            b.addView(pill(getString(com.fadcam.R.string.space_move_stop), false, v -> RecordingsMoveRun.stop(this)));
            in.addView(b);
            going.post(new Runnable() {
                @Override public void run() {
                    if (isFinishing() || !going.isAttachedToWindow()) return;
                    String now = RecordingsMoveRun.now();
                    if (now == null) {
                        load();
                        return;
                    }
                    going.setText(now.isEmpty() ? getString(com.fadcam.R.string.space_move_begins) : now);
                    going.postDelayed(this, 500);
                }
            });
            return;
        }
        if (t.inside > 0) {
            boolean can = t.plan != null && t.plan.takes.size() == t.inside;
            TextView only = line(getResources().getQuantityString(can ? com.fadcam.R.plurals.space_only_inside_move
                    : com.fadcam.R.plurals.space_only_inside, t.inside, t.inside, size(t.insideBytes)));
            only.setTextColor(CAREFUL);
            in.addView(only);
        }
        if (t.plan != null) {
            in.addView(line(getString(com.fadcam.R.string.space_move_room, size(t.plan.bytes), size(t.plan.free))));
            if (t.plan.goes > 1) in.addView(line(getString(com.fadcam.R.string.space_move_goes, t.plan.goes)));
            if ((t.plan.goes > 1 || !t.plan.tooBig.isEmpty()) && t.trashBytes > 0) {
                in.addView(line(getString(com.fadcam.R.string.space_move_trash, size(t.trashBytes))));
            }
            for (File f : t.plan.tooBig) in.addView(line(getString(com.fadcam.R.string.space_move_too_big, f.getName(), size(f.length()))));
            if (t.plan.goes > 0) {
                LinearLayout b = buttons();
                int n = t.plan.takes.size() - t.plan.tooBig.size();
                b.addView(pill(getResources().getQuantityString(com.fadcam.R.plurals.space_move_go, n, n), true, v -> moveTakes(false)));
                in.addView(b);
            }
        }
        for (String why : t.kept) in.addView(line(getString(com.fadcam.R.string.space_move_kept, why)));
        if (t.waiting > 0) {
            in.addView(line(getResources().getQuantityString(com.fadcam.R.plurals.space_move_waiting, t.waiting, t.waiting,
                    android.text.format.DateUtils.formatDateTime(this, t.nextAt, android.text.format.DateUtils.FORMAT_SHOW_TIME
                            | android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY))));
        }
        if (t.undoable > 0) {
            LinearLayout b = buttons();
            b.addView(pill(getString(com.fadcam.R.string.space_move_back), false, v -> moveTakes(true)));
            in.addView(b);
        }
    }

    private void moveTakes(boolean back) {
        if (ShareInbox.openProjectId() != null) {
            JoyToast.selectFirst(this, com.fadcam.R.string.space_move_close_project, Toast.LENGTH_LONG).show();
            return;
        }
        if (com.fadcam.ui.faditor.export.ExportService.isRunning(this)) {
            JoyToast.warn(this, com.fadcam.R.string.space_move_export_running, Toast.LENGTH_LONG).show();
            return;
        }
        if (RecordingsMoveRun.recording(this)) {
            JoyToast.warn(this, com.fadcam.R.string.space_move_recording, Toast.LENGTH_LONG).show();
            return;
        }
        Runnable done = () -> {
            if (!isFinishing()) load();
        };
        if (back) RecordingsMoveRun.putBack(this, done);
        else RecordingsMoveRun.move(this, done);
        load();
    }

    // ── Doing ────────────────────────────────────────────────────────────

    private void clearCaches() {
        if (busy) return;
        int why = Previews.inUse(this);
        if (why != 0) {
            JoyToast.warn(this, why, Toast.LENGTH_LONG).show();
            return;
        }
        busy = true;
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            final long f = Previews.clear(app);
            runOnUiThread(() -> {
                busy = false;
                JoyToast.done(this, getString(com.fadcam.R.string.space_freed, size(f)), Toast.LENGTH_LONG).show();
                load();
            });
        });
    }

    /** PTK-r: "Clear edit cache": the player toolkit's playback versions go; the edits (recipes) stay. */
    private void clearEditCache() {
        if (busy) return;
        if (com.fadcam.ui.player.edit.QuickEditRunner.busy()) {
            JoyToast.warn(this, com.fadcam.R.string.ptk_still_working, Toast.LENGTH_LONG).show();
            return;
        }
        busy = true;
        final Context app = getApplicationContext();
        new Thread(() -> {
            com.fadcam.ui.player.edit.RenderCache cache = com.fadcam.ui.player.edit.EditStackStore.cache(app);
            long freed;
            synchronized (com.fadcam.ui.player.edit.EditStackStore.class) {
                freed = sizeOf(new File(app.getCacheDir(), "ptk-render"));
                cache.clear();
            }
            final long f = freed;
            runOnUiThread(() -> {
                busy = false;
                JoyToast.done(this, getString(com.fadcam.R.string.ptk_clear_cache_done, size(f)), Toast.LENGTH_LONG).show();
                load();
            });
        }, "clear-edit-cache").start();
    }

    private void confirmTrash(FolderIndex.Item it) {
        String name = Placement.nameOf(it.path);
        StudioDialog.builder(this).kind(DialogKind.DELETE)
                .setTitle(getString(com.fadcam.R.string.space_move_title, name))
                .setMessage(com.fadcam.R.string.space_move_message)
                .setPositiveButton(com.fadcam.R.string.btn_move_to_trash, (d, w) -> {
                    final Context app = getApplicationContext();
                    JoyFolderHome.io().execute(() -> {
                        String msg;
                        try {
                            java.util.List<String> one = new ArrayList<>();
                            one.add(it.path);
                            msg = StudioMirror.trashFiles(app, one) == 1 ? "Moved to Trash." : "It was already gone.";
                        } catch (Exception e) {
                            msg = "Couldn't move it: " + e.getMessage();
                        }
                        final String m = msg;
                        runOnUiThread(() -> {
                            JoyToast.makeText(this, m, Toast.LENGTH_LONG).show();
                            load();
                        });
                    });
                })
                .setNegativeButton(com.fadcam.R.string.btn_cancel, null)
                .show();
    }

    /** Several unused files at once: tick the ones to send to Trash, then move them in one go. */
    private void confirmTrashUnused(List<FolderIndex.Item> unused) {
        String[] labels = new String[unused.size()];
        boolean[] ticked = new boolean[unused.size()];
        for (int i = 0; i < unused.size(); i++) {
            FolderIndex.Item it = unused.get(i);
            labels[i] = Placement.nameOf(it.path) + " · " + size(it.size);
            ticked[i] = true;
        }
        StudioDialog.builder(this).kind(DialogKind.DELETE)
                .setTitle(com.fadcam.R.string.space_unused_title)
                .setMultiChoiceItems(labels, ticked, (d, which, isChecked) -> ticked[which] = isChecked)
                .setPositiveButton(com.fadcam.R.string.btn_move_to_trash, (d, w) -> {
                    List<String> paths = new ArrayList<>();
                    for (int i = 0; i < unused.size(); i++) {
                        if (ticked[i]) paths.add(unused.get(i).path);
                    }
                    if (paths.isEmpty()) {
                        JoyToast.warn(this, com.fadcam.R.string.space_none_ticked, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final Context app = getApplicationContext();
                    JoyFolderHome.io().execute(() -> {
                        String msg;
                        try {
                            // FILE-1: use is read again NOW (a project may have started using a file since this screen loaded),
                            // and one failure never stops the others or hides what did move (see TrashBatch).
                            JoyFolder jf = JoyFolderHome.open(app);
                            if (jf == null) throw new java.io.IOException("folder not reachable");   // said "Nothing needed moving." (12-24)
                            SafJoyFs saf = JoyFolderHome.fsOf(jf);
                            Set<String> usedNow = new java.util.HashSet<>();
                            if (saf != null) {
                                Set<String> used = StudioMirror.usedByAnyProject(app);
                                for (String path : paths) {
                                    if (used.contains(StudioMirror.usageKey(saf.documentUri(path).toString()))) usedNow.add(path);
                                }
                            }
                            boolean[] allTicked = new boolean[paths.size()];
                            java.util.Arrays.fill(allTicked, true);
                            com.fadcam.joyfolder.TrashBatch.Plan plan = com.fadcam.joyfolder.TrashBatch.plan(paths, allTicked, usedNow);
                            com.fadcam.joyfolder.TrashBatch.Result res = com.fadcam.joyfolder.TrashBatch.run(jf, plan.toTrash, System.currentTimeMillis());
                            msg = com.fadcam.joyfolder.TrashBatch.summary(res, plan.inUse.size());
                        } catch (Exception e) {
                            msg = "Couldn't move them: " + com.fadcam.joyfolder.SpaceErrors.plainHere(e) + ". Nothing was lost.";
                        }
                        final String m = msg;
                        runOnUiThread(() -> {
                            JoyToast.makeText(this, m, Toast.LENGTH_LONG).show();
                            load();
                        });
                    });
                })
                .setNegativeButton(com.fadcam.R.string.btn_cancel, null)
                .show();
    }

    // ── Look ─────────────────────────────────────────────────────────────

    private String size(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }

    private TextView line(String s) {
        TextView t = text(s, 13, MUTED, false);
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private LinearLayout row(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(8), 0, 0);
        TextView l = text(label, 14, TEXT, false);
        r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = text(value, 14, MUTED, false);
        v.setGravity(Gravity.END);
        v.setPadding(dp(12), 0, 0, 0);
        r.addView(v);
        return r;
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(14));
        p.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        p.setLayoutParams(lp);
        return p;
    }

    private LinearLayout buttons() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.END);
        r.setPadding(0, dp(12), 0, 0);
        return r;
    }

    private TextView pill(String label, boolean primary, View.OnClickListener onClick) {
        TextView b = text(label, 15, primary ? GROUND : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? TEXT : PANEL_2);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setOnClickListener(onClick);
        tip(b, label);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static void tip(View v, String label) {
        v.setContentDescription(label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.setTooltipText(label);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
