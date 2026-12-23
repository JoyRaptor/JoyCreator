package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.util.List;

/**
 * The project the lobby and the Library mean by "the last one you had open", as it is NOW: by the name it has now, and
 * the newest one left when it was deleted. The chat can stand beside either while projects are renamed and deleted there.
 */
public final class LastProject {
    @NonNull public final String id;
    @NonNull public final String name;

    private LastProject(@NonNull String id, @Nullable String name) {
        this.id = id;
        this.name = name == null ? "" : name;
    }

    /** Null when there is no project at all. Reads files. */
    @Nullable
    @WorkerThread
    public static LastProject now(@NonNull Context context, @Nullable String handed) {
        if (handed == null) return null;
        ProjectStorage st = new ProjectStorage(context.getApplicationContext());
        FaditorProject p = st.exists(handed) ? st.load(handed) : null;
        if (p != null) return new LastProject(handed, p.getName());
        List<ProjectStorage.ProjectSummary> left = st.listProjects();
        return left.isEmpty() ? null : new LastProject(left.get(0).id, left.get(0).name);
    }

    /** Whether that project can still be opened. */
    public static boolean there(@NonNull Context context, @NonNull String id) {
        return new ProjectStorage(context.getApplicationContext()).exists(id);
    }
}
