package com.fadcam.ui.faditor.slides;

import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;

import java.io.File;

/** P124: another page for a card that lies on top of the video. */
public final class CardPage {
    private CardPage() { }

    /** {@code before} with {@code html} as its page, written to a file of its own; the old file stays, for Undo. */
    @NonNull
    public static GeneratedSource next(@NonNull File projectDir, @NonNull FaditorProject project, @NonNull String cardId,
                                       @NonNull GeneratedSource before, @NonNull String html) throws Exception {
        long lasts = SlideContract.extractAuthoredDurationMs(html, before.authoredDurationMs > 0 ? before.authoredDurationMs : 3000);
        lasts = Math.max(800, Math.min(20000, lasts));
        int[] size = SlideFiles.dimensionsFor(project);
        String hash = SlideFiles.contentHash(html, size[0], size[1], lasts);
        GeneratedSource after = before.copy();
        after.htmlUri = Uri.fromFile(SlideFiles.writeHtml(projectDir, cardId + "-" + hash.substring(0, Math.min(10, hash.length())), html)).toString();
        after.contentHash = hash;
        after.authoredDurationMs = lasts;
        after.width = size[0];
        after.height = size[1];
        after.sourceModel = "user-edit";
        after.renderStateHash = null;     // drawn again from the new page
        after.renderSequenceDir = null;
        return after;
    }
}
