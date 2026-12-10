package com.fadcam.ui.faditor.project;

import com.fadcam.ui.faditor.model.NoFilmCanvas;

import java.util.List;

/**
 * Which picture stands for a project on the lobby and in the Library (DOOR-2 DR2-d, 12-09).
 *
 * <p>The cards used the first clip's file. A blank audio project with a picture laid on it keeps the editor's
 * generated black spacer ({@link NoFilmCanvas#SPACER_FILE}, "Blank (auto)") as its first clip, so the project's
 * picture was a black square: the hero and its Recent card were plain black boxes (Fold, coordinator, 12-09).</p>
 *
 * <p>The cover is the first clip that is not the spacer; failing that, the first picture laid on the project;
 * failing that, nothing (the card's own stand-in shows). Plain Java, so the host harness can test it.</p>
 */
public final class ProjectCover {

    private ProjectCover() {}

    /**
     * @param clipUris    the spine's clip addresses, in order (nulls allowed)
     * @param pictureUris the addresses of pictures laid on the project as layers, in order (nulls allowed)
     * @return the address to show, or null when the project has nothing to picture
     */
    public static String pick(List<String> clipUris, List<String> pictureUris) {
        if (clipUris != null) {
            for (String u : clipUris) {
                if (u != null && !u.isEmpty() && !NoFilmCanvas.isSpacer(u)) return u;
            }
        }
        if (pictureUris != null) {
            for (String u : pictureUris) {
                if (u != null && !u.isEmpty() && !NoFilmCanvas.isSpacer(u)) return u;
            }
        }
        return null;
    }
}