package com.fadcam.ui.faditor.compositor.lane;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.FaditorProject;

/**
 * True layer order's rollout gate: the project control, new projects, and the normal editor render
 * routes.
 *
 * <p>STU-7 S4 (owner 11-28: built work is never hidden behind a launch key): True layer order is on
 * in every build. The Canvas sheet's tick reaches release, and a project that has it ticked exports
 * through the ordered route there. The debug-only switch that used to gate this is gone (no test
 * tool set it). S9 (12-05): new projects start in true layer order. Old projects keep the order they
 * were saved with (a file with no {@code layerOrder} loads legacy), and the Canvas tick switches
 * either way with one undo. Every path that makes a project calls {@link #newProject}.
 */
public final class StudioLayerOrder {
    private StudioLayerOrder() {}

    /** How the id of a film made by a room begins ({@link #roomFilm}). */
    public static final String ROOM_FILM = "room-film-";

    /** True layer order can be chosen and is honoured, in release and debug alike. */
    public static boolean enabled(@NonNull Context context) {
        return true;
    }

    /** A new project, in true layer order (S9). */
    @NonNull
    public static FaditorProject newProject(@NonNull Context context, @NonNull String name) {
        var project = new FaditorProject(name);
        project.setTrueLayerOrder(true);
        project.getTimeline().setTapeLook(cc.joycreator.tape.TapeDefault.get(context));
        com.fadcam.ui.faditor.model.JustAdded.of(project.getId()).made();   // its first clips come out in the order they are added
        com.fadcam.ui.lobby.JoybotFirsts.reached(context, com.fadcam.ui.lobby.JoybotFirsts.FIRST_PROJECT);   // BOT5-d: once ever
        return project;
    }

    /**
     * A film a room makes without a stop in Studio, in the same order (MusicScape's Share a video). It is handed to the export
     * and saved nowhere, so it is not the person's first project; its id says so to the export's notices.
     */
    @NonNull
    public static FaditorProject roomFilm(@NonNull String name) {
        long now = System.currentTimeMillis();
        var project = new FaditorProject(ROOM_FILM + java.util.UUID.randomUUID(), name, now, now);
        project.setTrueLayerOrder(true);
        return project;
    }
}
