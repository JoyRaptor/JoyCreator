package com.fadcam.ui.faditor.markers;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.tools.ObjectDrawer.Kit;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Bookmarks and regions in Studio's own drawer: two tabs, every job on the row it belongs to. The film keeps
 * playing while bookmarks are dropped; jumping to one stops it there, as it always has.
 */
public final class MarksDrawer {
    public interface Host {
        MarkerWorkspace.State snapshot();
        void apply(MarkerWorkspace.State next, String undoLabel);
        long playheadMs();
        long durationMs();
        float fps();
        void seek(long ms);
        void exportRegions(List<MarkerWorkspace.Region> regions);
        /** FOLD-1: offer the moments Detect found in this project's recordings as marks (one undo step). */
        void addDetectedMoments();
        /** Loud moments of the sound, offered as marks the same way. */
        void addLoudMoments();
        /** The half-made region. Owned by the editor so closing the drawer never loses it. */
        RegionDraft draft();
        /** Called after the draft changed so the ruler flag and the floating End chip update. */
        void draftChanged();
        ObjectDrawer drawer();
    }

    private static final int COLOURS = 4;

    private final Context context;
    private final Host host;
    @Nullable private LinearLayout points;
    @Nullable private LinearLayout regions;
    @Nullable private ScrollView pointList;
    /** The bookmark whose colour choice is open. */
    @Nullable private String colourFor;
    /** The bookmark the drawer was opened on, or the last one touched. */
    @Nullable private String marked;
    @Nullable private androidx.appcompat.app.AlertDialog editorDialog;

    public MarksDrawer(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
    }

    public boolean isShowing() { return host.drawer().owner() == this; }

    /** Opens the drawer, with the bookmark held on the ruler marked and its colours out. */
    public void show(@Nullable String focusId) {
        marked = focusId;
        colourFor = focusId;
        String title = context.getString(R.string.marks_drawer_title);
        List<ObjectDrawer.Tab> tabs = new ArrayList<>();
        tabs.add(new ObjectDrawer.Tab(title, context.getString(R.string.timeline_marks_bookmarks),
                R.drawable.ic_marker_flag_start, c -> {
            points = page();
            fillPoints();
            return points;
        }));
        tabs.add(new ObjectDrawer.Tab(title, context.getString(R.string.timeline_marks_regions),
                R.drawable.ic_marker_flag_span, c -> {
            regions = page();
            fillRegions();
            return regions;
        }));
        ObjectDrawer drawer = host.drawer();
        drawer.setAccent(Studio.ARMED);
        drawer.openOnTab(0);   // dropping is the common job, so it always opens on the bookmarks
        drawer.show(tabs, Collections.<ObjectDrawer.Toggle>emptyList(), false);
        drawer.setOwner(this);
    }

    public void dismiss() {
        if (editorDialog != null) editorDialog.dismiss();
        if (isShowing()) host.drawer().hide();
    }

    /** The marks changed (here, on the ruler, or by Undo): redraw whatever is on screen. */
    public void refresh() {
        if (!isShowing()) return;
        if (points != null && points.isAttachedToWindow()) fillPoints();
        if (regions != null && regions.isAttachedToWindow()) fillRegions();
    }

    // ── bookmarks ──────────────────────────────────────────────────────────────────────

    private void fillPoints() {
        LinearLayout root = points;
        if (root == null) return;
        int scrolled = pointList == null ? 0 : pointList.getScrollY();
        root.removeAllViews();
        List<MarkerWorkspace.Point> all = host.snapshot().sortedPoints();
        // A sideways phone leaves the drawer only a strip: the colours go first there, so dropping is never
        // below the fold.
        boolean shortWindow = context.getResources().getConfiguration().screenHeightDp < 600;
        if (shortWindow) root.addView(dropRow(!all.isEmpty()));
        if (!shortWindow || all.isEmpty()) root.addView(Kit.sectionLabel(context, all.isEmpty()
                ? context.getString(R.string.marks_drawer_first)
                : context.getString(R.string.timeline_marks_bookmarks_count, all.size())));
        pointList = null;
        if (!all.isEmpty()) {
            LinearLayout rows = column();
            View show = null;
            for (MarkerWorkspace.Point p : all) {
                View row = pointRow(p);
                rows.addView(row);
                if (p.id.equals(marked)) show = row;
                if (p.id.equals(colourFor)) rows.addView(colourStrip(p));
            }
            ScrollView list = cappedList(rows);
            pointList = list;
            root.addView(list);
            final View target = show;
            list.post(() -> {
                list.scrollTo(0, scrolled);
                if (target != null) target.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight()), true);
            });
        }
        if (!shortWindow) root.addView(dropRow(!all.isEmpty()));
        LinearLayout more = chipRow(root);
        chip(more, R.string.timeline_marks_add_moments, R.string.timeline_marks_add_moments, v -> host.addDetectedMoments());
        chip(more, R.string.timeline_marks_add_loud, R.string.timeline_marks_add_loud, v -> host.addLoudMoments());
    }

    private View pointRow(MarkerWorkspace.Point point) {
        LinearLayout row = Kit.row(context);
        if (point.id.equals(marked)) row.setBackground(Kit.pill(context, Studio.alpha(Studio.ARMED, 0x26), Studio.ARMED));
        View dot = dot(point.color, false, context.getString(R.string.marks_drawer_recolour));
        dot.setOnClickListener(v -> {
            colourFor = point.id.equals(colourFor) ? null : point.id;
            marked = point.id;
            fillPoints();
        });
        row.addView(dot, new LinearLayout.LayoutParams(dp(40), dp(44)));

        LinearLayout words = column();
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setMinimumHeight(dp(44));
        words.addView(oneLine(point.name, 12, Studio.DRAWER_INK));
        TextView time = oneLine(clock(point.timeMs), 9, Studio.DRAWER_DIM);
        Type.mono(time, Type.MEDIUM);
        words.addView(time);
        String jump = context.getString(R.string.timeline_marks_bookmark_row, point.name, clock(point.timeMs));
        words.setOnClickListener(v -> {
            marked = point.id;
            host.seek(clamp(point.timeMs));
            fillPoints();
        });
        words.setOnLongClickListener(v -> { editPoint(point); return true; });
        words.setContentDescription(jump);
        Kit.pressable(words);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

        row.addView(icon(R.drawable.ic_move_start_here, R.string.marks_drawer_move_here, v -> moveHere(point.id)));
        row.addView(icon(R.drawable.ic_rename, R.string.timeline_marks_edit_bookmark, v -> editPoint(point)));
        row.addView(icon(R.drawable.ic_delete, R.string.marks_drawer_delete_bookmark, v -> delete(point.id, false)));
        return row;
    }

    private View colourStrip(MarkerWorkspace.Point point) {
        LinearLayout strip = new LinearLayout(context);
        strip.setGravity(Gravity.CENTER);
        for (int i = 0; i < COLOURS; i++) {
            final int colour = i;
            View dot = dot(i, i == point.color, context.getString(R.string.mark_colour_swatch, i + 1, COLOURS));
            dot.setOnClickListener(v -> recolour(point.id, colour));
            strip.addView(dot, new LinearLayout.LayoutParams(dp(52), dp(44)));
        }
        return strip;
    }

    /** Previous, the four colours that drop a bookmark at the playhead, next. Nearest the thumb. */
    private View dropRow(boolean canStep) {
        LinearLayout row = Kit.row(context);
        row.setGravity(Gravity.CENTER);
        if (canStep) row.addView(icon(R.drawable.ic_arrow_left, R.string.region_chip_prev, v -> step(false)));
        int last = MarkColour.last(context);
        for (int i = 0; i < COLOURS; i++) {
            final int colour = i;
            View dot = dot(i, i == last, context.getString(R.string.marks_drawer_drop, i + 1, COLOURS));
            dot.setOnClickListener(v -> drop(colour));
            row.addView(dot, new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        if (canStep) row.addView(icon(R.drawable.ic_arrow_right, R.string.region_chip_next, v -> step(true)));
        return row;
    }

    private void step(boolean forward) {
        MarkerWorkspace.State state = host.snapshot();
        MarkStep.Hit hit = MarkStep.step(state, host.playheadMs(), forward, host.draft().pendingMs());
        if (hit == null) {
            toast(forward ? R.string.region_chip_no_next : R.string.region_chip_no_prev);
            return;
        }
        host.seek(clamp(hit.timeMs));
        marked = null;
        for (MarkerWorkspace.Point p : state.points) if (p.timeMs == hit.timeMs) marked = p.id;
        fillPoints();
    }

    private void drop(int colour) {
        MarkColour.remember(context, colour);
        long time = clamp(host.playheadMs());
        MarkerWorkspace.State next = host.snapshot().copy();
        long halfFrame = Math.max(1L, Math.round(500f / Math.max(1f, host.fps())));
        for (MarkerWorkspace.Point there : next.points) {
            // One already at this spot: it takes the colour tapped instead of a twin landing on top of it.
            if (Math.abs(there.timeMs - time) <= halfFrame) {
                marked = there.id;
                if (there.color == colour) { fillPoints(); return; }
                there.color = colour;
                host.apply(next, context.getString(R.string.timeline_marks_undo_edit_bookmark));
                return;
            }
        }
        MarkerWorkspace.Point point = new MarkerWorkspace.Point(
                context.getString(R.string.timeline_marks_bookmark_number, next.points.size() + 1), time, colour);
        next.points.add(point);
        marked = point.id;
        colourFor = null;
        host.apply(next, context.getString(R.string.timeline_marks_undo_add_bookmark));
    }

    private void recolour(String id, int colour) {
        MarkerWorkspace.State next = host.snapshot().copy();
        colourFor = null;
        for (MarkerWorkspace.Point p : next.points) {
            if (p.id.equals(id) && p.color != colour) {
                p.color = colour;
                host.apply(next, context.getString(R.string.timeline_marks_undo_edit_bookmark));
                return;
            }
        }
        fillPoints();
    }

    private void moveHere(String id) {
        long here = clamp(host.playheadMs());
        MarkerWorkspace.State next = host.snapshot().copy();
        for (MarkerWorkspace.Point p : next.points) {
            if (p.id.equals(id) && p.timeMs != here) {
                p.timeMs = here;
                marked = id;
                host.apply(next, context.getString(R.string.marks_drawer_undo_move));
                return;
            }
        }
    }

    // ── regions ────────────────────────────────────────────────────────────────────────

    private void fillRegions() {
        LinearLayout root = regions;
        if (root == null) return;
        root.removeAllViews();
        MarkerWorkspace.State state = host.snapshot();
        List<MarkerWorkspace.Region> all = state.sortedRegions();
        root.addView(Kit.sectionLabel(context, all.isEmpty()
                ? context.getString(R.string.timeline_marks_empty_regions)
                : context.getString(R.string.timeline_marks_regions_count, all.size())));
        if (!all.isEmpty()) {
            LinearLayout rows = column();
            for (MarkerWorkspace.Region r : all) rows.addView(regionRow(r, r.id.equals(state.activeRegionId)));
            root.addView(cappedList(rows));
        }

        RegionDraft draft = host.draft();
        LinearLayout capture = chipRow(root);
        chip(capture, R.string.timeline_marks_set_in, R.string.timeline_marks_set_in, v -> {
            draft.setIn(clamp(host.playheadMs()));
            captured();
        });
        chip(capture, R.string.timeline_marks_set_out, R.string.timeline_marks_set_out, v -> {
            draft.setOut(clamp(host.playheadMs()));
            captured();
        });
        if (draft.isPending()) {
            String waiting = draft.inMs() >= 0
                    ? context.getString(R.string.timeline_marks_draft_in, clock(draft.inMs()))
                    : context.getString(R.string.timeline_marks_draft_out, clock(draft.outMs()));
            TextView cancel = chip(capture, waiting + "  ✕",
                    context.getString(R.string.timeline_marks_cancel_region_capture), v -> {
                draft.clear();
                host.draftChanged();
                fillRegions();
            });
            cancel.setMaxWidth(dp(150));
        }

        LinearLayout more = chipRow(root);
        TextView loop = chip(more, context.getString(R.string.marks_drawer_loop),
                context.getString(R.string.marks_drawer_loop), v -> {
            MarkerWorkspace.State next = host.snapshot().copy();
            next.loopEnabled = !next.loopEnabled;
            host.apply(next, context.getString(R.string.timeline_marks_undo_loop));
        });
        Kit.setChipOn(loop, state.loopEnabled, Studio.ARMED);
        int picked = 0;
        for (MarkerWorkspace.Region r : all) if (r.exportEnabled) picked++;
        String export = context.getString(R.string.timeline_marks_export_count, picked);
        chip(more, export, export, v -> exportPicked());
        chip(more, R.string.timeline_marks_add_chapters, R.string.timeline_marks_add_chapters, v -> addChapters());
    }

    private View regionRow(MarkerWorkspace.Region region, boolean active) {
        LinearLayout row = Kit.row(context);
        if (active) row.setBackground(Kit.pill(context, Studio.alpha(Studio.ARMED, 0x26), Studio.ARMED));
        row.addView(timeButton(region.color, region.inMs, R.string.timeline_marks_region_in));
        String range = context.getString(R.string.timeline_marks_region_row, region.name,
                clock(region.inMs), clock(region.outMs));
        TextView name = oneLine(region.name, 12, Studio.DRAWER_INK);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(dp(6), 0, dp(4), 0);
        name.setContentDescription(range);
        name.setOnClickListener(v -> {
            MarkerWorkspace.State next = host.snapshot().copy();
            if (region.id.equals(next.activeRegionId)) {
                next.activeRegionId = null;
                next.loopEnabled = false;
            } else {
                next.activeRegionId = region.id;
            }
            host.seek(clamp(region.inMs));
            host.apply(next, context.getString(R.string.timeline_marks_undo_active_region));
        });
        name.setOnLongClickListener(v -> { editRegion(region); return true; });
        Kit.pressable(name);
        row.addView(name, new LinearLayout.LayoutParams(0, dp(44), 1));
        row.addView(timeButton(region.color, region.outMs, R.string.timeline_marks_region_out));
        ImageView tick = icon(R.drawable.ic_export_studio, R.string.timeline_marks_toggle_export, v -> {
            MarkerWorkspace.State next = host.snapshot().copy();
            for (MarkerWorkspace.Region r : next.regions) if (r.id.equals(region.id)) r.exportEnabled = !r.exportEnabled;
            host.apply(next, context.getString(R.string.timeline_marks_undo_export_selection));
        });
        if (region.exportEnabled) Kit.setIconOn(tick, true);
        row.addView(tick);
        row.addView(icon(R.drawable.ic_rename, R.string.timeline_marks_edit_region, v -> editRegion(region)));
        row.addView(icon(R.drawable.ic_delete, R.string.marks_drawer_delete_region, v -> delete(region.id, true)));
        return row;
    }

    private View timeButton(int colour, long ms, int name) {
        TextView t = oneLine(clock(ms), 9, Studio.ON_GO);
        Type.mono(t, Type.MEDIUM);
        t.setGravity(Gravity.CENTER);
        GradientDrawable face = gradient(colour);
        face.setCornerRadius(dp(8));
        t.setBackground(new android.graphics.drawable.InsetDrawable(face, dp(1), dp(10), dp(1), dp(10)));
        t.setPadding(dp(2), 0, dp(2), 0);
        Kit.describe(t, context.getString(name) + " " + clock(ms));
        t.setOnClickListener(v -> host.seek(clamp(ms)));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(44)));
        return t;
    }

    private void captured() {
        RegionDraft draft = host.draft();
        host.draftChanged();
        if (draft.isComplete()) {
            MarkerWorkspace.State next = draft.finish(host.snapshot(),
                    context.getString(R.string.timeline_marks_region_number, host.snapshot().regions.size() + 1),
                    3, host.durationMs());
            if (next == null) {
                toast(R.string.timeline_marks_invalid_range);
            } else {
                draft.clear();
                host.draftChanged();
                host.apply(next, context.getString(R.string.timeline_marks_undo_add_region));
                return;
            }
        }
        fillRegions();
    }

    /** One region per stretch between bookmarks (Intro first), one Undo step; existing regions are left alone. */
    private void addChapters() {
        MarkerWorkspace.State next = host.snapshot().copy();
        List<MarkerWorkspace.Region> made = ChapterRegions.plan(next, host.durationMs(), 1_000L);
        if (made.isEmpty()) {
            JoyToast.selectFirst(context, R.string.timeline_marks_chapters_none, Toast.LENGTH_SHORT).show();
            return;
        }
        next.regions.addAll(made);
        host.apply(next, context.getString(R.string.timeline_marks_undo_add_chapters));
        JoyToast.done(context, context.getString(R.string.timeline_marks_chapters_added, made.size()),
                Toast.LENGTH_SHORT).show();
    }

    private void exportPicked() {
        List<MarkerWorkspace.Region> picked = new ArrayList<>();
        for (MarkerWorkspace.Region r : host.snapshot().sortedRegions()) if (r.exportEnabled) picked.add(r.copy());
        if (picked.isEmpty()) { toast(R.string.timeline_marks_nothing_to_export); return; }
        host.exportRegions(picked);
    }

    private void delete(String id, boolean region) {
        MarkerWorkspace.State next = host.snapshot().copy();
        if (region) {
            for (int i = next.regions.size() - 1; i >= 0; i--) {
                if (id.equals(next.regions.get(i).id)) next.regions.remove(i);
            }
            if (id.equals(next.activeRegionId)) {
                next.activeRegionId = null;
                next.loopEnabled = false;
            }
            host.apply(next, context.getString(R.string.timeline_marks_undo_delete_region));
        } else {
            for (int i = next.points.size() - 1; i >= 0; i--) {
                if (id.equals(next.points.get(i).id)) next.points.remove(i);
            }
            host.apply(next, context.getString(R.string.timeline_marks_undo_delete_bookmark));
        }
    }

    // ── the name-and-exact-time card ───────────────────────────────────────────────────

    private void editPoint(MarkerWorkspace.Point source) {
        MarkerWorkspace.Point point = source.copy();
        marked = point.id;
        editDialog(point.name, point.timeMs, -1, point.color, false, point.id, (name, in, out, colour) -> {
            MarkerWorkspace.State next = host.snapshot().copy();
            for (MarkerWorkspace.Point p : next.points) if (p.id.equals(point.id)) {
                p.name = name; p.timeMs = in; p.color = colour; break;
            }
            host.apply(next, context.getString(R.string.timeline_marks_undo_edit_bookmark));
        });
    }

    private void editRegion(MarkerWorkspace.Region source) {
        MarkerWorkspace.Region region = source.copy();
        editDialog(region.name, region.inMs, region.outMs, region.color, true, region.id, (name, in, out, colour) -> {
            MarkerWorkspace.State next = host.snapshot().copy();
            for (MarkerWorkspace.Region r : next.regions) if (r.id.equals(region.id)) {
                r.name = name; r.inMs = in; r.outMs = out; r.color = colour; break;
            }
            next.normalize(host.durationMs());
            host.apply(next, context.getString(R.string.timeline_marks_undo_edit_region));
        });
    }

    private interface EditDone { void save(String name, long inMs, long outMs, int colour); }

    private void editDialog(String currentName, long inMs, long outMs, int colour, boolean region,
                            String targetId, EditDone done) {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(12), dp(20), dp(5));
        EditText name = input(currentName, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                R.string.timeline_marks_name_hint);
        form.addView(name, new LinearLayout.LayoutParams(-1, dp(48)));
        int number = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        EditText start = input(com.fadcam.ui.faditor.util.TypedNumber.shown(seconds(inMs)), number, R.string.timeline_marks_in_ms);
        form.addView(start, new LinearLayout.LayoutParams(-1, dp(44)));
        EditText end = input(region ? com.fadcam.ui.faditor.util.TypedNumber.shown(seconds(outMs)) : "", number, R.string.timeline_marks_out_ms);
        Type.mono(start, Type.REGULAR);
        Type.mono(end, Type.REGULAR);
        end.setVisibility(region ? View.VISIBLE : View.GONE);
        form.addView(end, new LinearLayout.LayoutParams(-1, dp(44)));
        if (region) {
            LinearLayout nearest = chipRow(form);
            chip(nearest, R.string.timeline_marks_use_bookmark_in, R.string.timeline_marks_use_bookmark_in,
                    v -> fillNearestBookmark(start, inMs));
            chip(nearest, R.string.timeline_marks_use_bookmark_out, R.string.timeline_marks_use_bookmark_out,
                    v -> fillNearestBookmark(end, outMs));
        }
        LinearLayout colours = new LinearLayout(context);
        colours.setGravity(Gravity.CENTER);
        final int[] chosen = {Math.max(0, Math.min(COLOURS - 1, colour))};
        for (int i = 0; i < COLOURS; i++) {
            final int index = i;
            View dot = dot(i, i == chosen[0], context.getString(R.string.mark_colour_swatch, i + 1, COLOURS));
            dot.setOnClickListener(v -> {
                chosen[0] = index;
                for (int j = 0; j < colours.getChildCount(); j++) {
                    ((ImageView) colours.getChildAt(j)).setImageDrawable(face(j, j == index));
                }
            });
            colours.addView(dot, new LinearLayout.LayoutParams(dp(52), dp(52)));
        }
        form.addView(colours);
        androidx.appcompat.app.AlertDialog dialog = com.fadcam.ui.faditor.StudioDialog.dangerNeutral(context)
                .kind(DialogKind.NAME)
                .setTitle(region ? R.string.timeline_marks_edit_region : R.string.timeline_marks_edit_bookmark)
                .setView(form)
                .setNegativeButton(R.string.timeline_marks_cancel, null)
                .setNeutralButton(R.string.timeline_marks_delete, null)
                .setPositiveButton(R.string.timeline_marks_save, null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (editorDialog == dialog) editorDialog = null;
        });
        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                final long a;
                final long b;
                try {
                    a = millis(start.getText().toString());
                    b = region ? millis(end.getText().toString()) : -1;
                } catch (NumberFormatException ex) {
                    start.setError(context.getString(R.string.timeline_marks_invalid_time));
                    toast(R.string.timeline_marks_invalid_time);
                    return;
                }
                if (region && b <= a) {
                    end.setError(context.getString(R.string.timeline_marks_invalid_range));
                    toast(R.string.timeline_marks_invalid_range);
                    return;
                }
                String text = name.getText().toString().trim();
                done.save(text.isEmpty() ? context.getString(R.string.timeline_marks_untitled) : text, a, b, chosen[0]);
                dialog.dismiss();
            });
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                delete(targetId, region);
                dialog.dismiss();
            });
        });
        editorDialog = dialog;
        com.fadcam.ui.faditor.util.HoverLabels.watch(dialog);
        dialog.show();
    }

    private void fillNearestBookmark(EditText target, long referenceMs) {
        List<MarkerWorkspace.Point> all = host.snapshot().sortedPoints();
        if (all.isEmpty()) { toast(R.string.timeline_marks_no_bookmarks); return; }
        MarkerWorkspace.Point nearest = all.get(0);
        for (MarkerWorkspace.Point point : all) {
            if (Math.abs(point.timeMs - referenceMs) < Math.abs(nearest.timeMs - referenceMs)) nearest = point;
        }
        target.setText(seconds(nearest.timeMs));
    }

    // ── parts ──────────────────────────────────────────────────────────────────────────

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A tab's outer column, set in from the drawer's edges like the other drawers' tabs. */
    private LinearLayout page() {
        LinearLayout l = column();
        l.setPadding(dp(14), 0, dp(14), dp(4));
        return l;
    }

    /** A list that scrolls on its own past a few rows, so the drop colours under it stay in reach. */
    private ScrollView cappedList(View rows) {
        int screen = context.getResources().getDisplayMetrics().heightPixels;
        final int cap = Math.max(dp(96), Math.min(dp(236), Math.round(screen * 0.27f)));
        ScrollView list = new ScrollView(context) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
            }
        };
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        list.setOnTouchListener((v, e) -> {
            if (v.canScrollVertically(1) || v.canScrollVertically(-1)) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        return list;
    }

    /** A line of chips under {@code parent}; it slides sideways when the words are long. */
    private LinearLayout chipRow(LinearLayout parent) {
        HorizontalScrollView slide = new HorizontalScrollView(context);
        slide.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(context);
        slide.addView(row);
        parent.addView(slide, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView chip(LinearLayout row, int words, int name, View.OnClickListener tap) {
        return chip(row, context.getString(words), context.getString(name), tap);
    }

    private TextView chip(LinearLayout row, String words, String name, View.OnClickListener tap) {
        TextView chip = Kit.chip(context, words);
        chip.setOnClickListener(tap);
        Kit.pressable(chip);
        Kit.describe(chip, name);
        row.addView(chip, Kit.chipLp(context));
        return chip;
    }

    private ImageView icon(int res, int name, View.OnClickListener tap) {
        ImageView v = new ImageView(context);
        v.setImageResource(res);
        v.setColorFilter(Studio.DRAWER_DIM);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(10), dp(12), dp(10), dp(12));
        v.setOnClickListener(tap);
        Kit.pressable(v);
        Kit.describe(v, context.getString(name));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        return v;
    }

    /** A round of the bookmark's colour; the chosen one wears solid cyan with the flag cut out of its middle. */
    private ImageView dot(int colour, boolean chosen, String name) {
        ImageView v = new ImageView(context);
        v.setImageDrawable(face(colour, chosen));
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        Kit.pressable(v);
        Kit.describe(v, name);
        return v;
    }

    private android.graphics.drawable.Drawable face(int colour, boolean chosen) {
        GradientDrawable round = gradient(colour);
        round.setShape(GradientDrawable.OVAL);
        round.setSize(dp(chosen ? 30 : 26), dp(chosen ? 30 : 26));
        if (!chosen) return round;
        GradientDrawable cyan = new GradientDrawable();
        cyan.setShape(GradientDrawable.OVAL);
        cyan.setColor(Studio.ARMED);
        cyan.setSize(dp(38), dp(38));
        android.graphics.drawable.Drawable flag = context.getDrawable(R.drawable.ic_marker_flag_start).mutate();
        flag.setTint(Studio.GROUND);
        android.graphics.drawable.LayerDrawable stack = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{cyan, round, flag});
        stack.setLayerSize(0, dp(38), dp(38));
        stack.setLayerSize(1, dp(30), dp(30));
        stack.setLayerSize(2, dp(18), dp(18));
        for (int i = 0; i < 3; i++) stack.setLayerGravity(i, Gravity.CENTER);
        return stack;
    }

    private static GradientDrawable gradient(int colour) {
        int c = Math.max(0, Math.min(COLOURS - 1, colour));
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{MarkerPalette.start(c), MarkerPalette.end(c)});
    }

    private TextView oneLine(CharSequence words, int sp, int colour) {
        TextView t = new TextView(context);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(colour);
        Type.body(t, Type.REGULAR);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private EditText input(String value, int type, int hint) {
        EditText edit = new EditText(context);
        edit.setSingleLine(true);
        edit.setText(value);
        edit.setInputType(type);
        edit.setHint(hint);
        edit.setTextColor(Studio.INK);
        edit.setHintTextColor(Studio.INK_FAINT);
        edit.setTextSize(14);
        edit.setSelectAllOnFocus(true);
        return edit;
    }

    private long clamp(long value) { return Math.max(0, Math.min(Math.max(0, host.durationMs()), value)); }

    private int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    private static String clock(long millis) {
        long tenths = Math.round(Math.max(0, millis) / 100.0);
        return String.format(Locale.US, "%d:%02d.%d", tenths / 600, (tenths / 10) % 60, tenths % 10);
    }

    private static long millis(String value) {
        double n = com.fadcam.ui.faditor.util.TypedNumber.parse(value);
        if (n < 0) throw new NumberFormatException();
        return Math.round(n * 1000.0);
    }

    private static String seconds(long millis) { return String.format(Locale.US, "%.3f", millis / 1000.0); }

    private void toast(int text) { JoyToast.makeText(context, text, Toast.LENGTH_SHORT).show(); }
}
