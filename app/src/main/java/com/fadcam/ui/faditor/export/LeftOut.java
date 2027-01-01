package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

/**
 * STU-exportfolder: a layer whose file is gone is not in the film. The finished screen names it ({@link ExportNotes}); before, only the
 * log knew. Asked on every frame it is missing from: the same name counts once.
 */
final class LeftOut {
    private LeftOut() { }

    static void document(@NonNull DocObject d) { note(d.rel.substring(d.rel.lastIndexOf('/') + 1)); }

    static void picture(@NonNull Context c, @NonNull TextOverlayItem o) { note(named(o.getName(), c, R.string.details_picture)); }

    static void sprite(@NonNull Context c, @NonNull SpriteOverlayItem o) { note(named(o.getName(), c, R.string.sprite_editor_default_name)); }

    private static String named(@Nullable String name, Context c, int kind) { return name == null || name.trim().isEmpty() ? c.getString(kind) : name.trim(); }

    private static void note(String name) { ExportNotes.current().add(ExportNotes.Kind.LEFT_OUT, name); }
}
