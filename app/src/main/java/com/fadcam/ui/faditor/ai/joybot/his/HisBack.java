package com.fadcam.ui.faditor.ai.joybot.his;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.ChatMarks;
import com.fadcam.ui.faditor.ai.joybot.JoybotStorage;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.ai.joybot.MarkBook;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.project.BookmarkStore;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Joybot's history of one project against the project as it is now, and taking one change of his back out of it
 * ({@link HisUndo}): the person's newer work stays. It is itself one undo step ("Joybot's transcript, taken back").
 */
public final class HisBack {
    private HisBack() { }

    /** One of his changes, and what can be done about it. */
    public static final class Row {
        @NonNull public final HisLog.Entry entry;
        @NonNull public final HisUndo.Plan plan;

        Row(@NonNull HisLog.Entry entry, @NonNull HisUndo.Plan plan) {
            this.entry = entry;
            this.plan = plan;
        }
    }

    /** His changes, newest first: {@code count} of them after the first {@code skip}. Null when the project can't be read. */
    @WorkerThread
    @Nullable
    public static List<Row> rows(@NonNull Context app, @NonNull String projectId, int skip, int count) {
        try {
            List<HisLog.Entry> all = HisLog.read(app, projectId);
            JSONObject now = now(new JoybotStorage(app), projectId);
            if (now == null) return null;
            List<Row> out = new ArrayList<>();
            for (int i = all.size() - 1 - skip; i >= 0 && out.size() < count; i--) out.add(new Row(all.get(i), HisUndo.plan(all, all.get(i), now)));
            return out;
        } catch (Exception e) {
            FLog.w("JoybotHistory", "could not read it against the project: " + e);
            return null;
        }
    }

    /** One request's change; null when it is not in his history. */
    @WorkerThread
    @Nullable
    public static Row row(@NonNull Context app, @NonNull String projectId, @NonNull String request) {
        List<HisLog.Entry> all = request.isEmpty() ? new ArrayList<>() : HisLog.read(app, projectId);
        for (HisLog.Entry e : all) {
            if (!e.id.equals(request)) continue;
            try {
                JSONObject now = now(new JoybotStorage(app), projectId);
                return now == null ? null : new Row(e, HisUndo.plan(all, e, now));
            } catch (Exception x) {
                FLog.w("JoybotHistory", "could not plan it: " + x);
            }
        }
        return null;
    }

    /** Takes it out of the project, planned afresh against the project as it is this moment. False: nothing was written. */
    @WorkerThread
    public static boolean takeBack(@NonNull Context app, @NonNull String projectId, @NonNull String request) {
        Row r = row(app, projectId, request);
        if (r == null || r.plan.state != HisUndo.State.THERE || r.plan.project == null) return false;
        try {
            JoybotStorage st = new JoybotStorage(app);
            File dir = st.projectDir(projectId);
            FaditorProject was = st.load(projectId);
            FaditorProject next = st.fromJson(ProjectDelta.write(r.plan.project), projectId);
            if (was == null || next == null) return false;
            String before = ChatMarks.with(dir, st.toJson(was));
            String label = UndoWords.whose(r.entry.parts) + ", taken back";
            List<Long> old = BookmarkStore.load(dir), marks = ProjectDelta.marks(r.plan.project);
            boolean moved = marks != null && !marks.equals(old), live = JoybotStorage.isLive(projectId);
            // Names, colours and regions, when the project has them; markers that come or go by time alone fit in.
            MarkerWorkspace.State pagesOld = MarkBook.kept(dir) ? MarkBook.load(dir) : null;
            MarkerWorkspace.State pages = pagesOld == null ? null : ProjectDelta.state(r.plan.project, pagesOld);
            if (pages != null) {
                List<Long> times = MarkBook.times(pages);
                if (moved) {
                    for (long t : old) if (!marks.contains(t)) times.remove((Long) t);
                    for (long t : marks) if (!old.contains(t) && !times.contains(t)) times.add(t);
                    java.util.Collections.sort(times);
                    MarkBook.fit(pages, times);
                }
                next.setBookmarksMs(times);
                moved = false;
                if (live && !MarkBook.save(dir, pages)) return false;
            }
            // The open Studio reads its markers from beside the file as it takes the change in (StudioActions does the same).
            if (moved && live) BookmarkStore.save(dir, marks);
            if (!st.saveAs(next, label, "")) {
                if (moved && live) BookmarkStore.save(dir, old);
                if (pages != null && live) MarkBook.save(dir, pagesOld);
                return false;
            }
            if (moved && !live) BookmarkStore.save(dir, marks);
            if (pages != null && !live) MarkBook.save(dir, pages);
            if (!live) {
                AIChatState.pushTakenBack(projectId, label, before);
                AIChatState.signalModified(projectId, label);
            }
            AIChatState.markGone(projectId, request);
            for (HisLog.Entry e : r.plan.also) AIChatState.markGone(projectId, e.id);
            return true;
        } catch (Exception e) {
            FLog.w("JoybotHistory", "could not take it back: " + e);
            return false;
        }
    }

    @Nullable
    private static JSONObject now(JoybotStorage st, String projectId) throws org.json.JSONException {
        FaditorProject p = st.load(projectId);
        if (p == null) return null;
        File dir = st.projectDir(projectId);
        JSONObject o = ProjectDelta.read(st.toJson(p), BookmarkStore.load(dir));
        return MarkBook.kept(dir) ? ProjectDelta.with(o, MarkBook.load(dir)) : o;
    }
}
