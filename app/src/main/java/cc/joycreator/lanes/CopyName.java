package cc.joycreator.lanes;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.ItemLabel;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * What a copy of a layer is called: "Cat copy", the next one "Cat copy 2" (owner's ruling of 12-30: the copy's name says that it is
 * a copy). A layer nobody has named goes by its words, else by its kind. The editor and Joybot both ask here.
 */
public final class CopyName {
    private static final int MOST = 24;

    private CopyName() {}

    /** The name for a copy of this layer. To be asked before the copy is on the timeline. */
    @NonNull
    public static String of(@NonNull Context c, @NonNull Timeline tl, @NonNull String original) {
        String base = c.getString(R.string.move_name_clip);
        Set<String> taken = new HashSet<>();
        for (Track lane : tl.getVisualBand()) {
            for (TimedItem it : lane.getItems()) {
                String own = own(it);
                if (own != null) taken.add(own);
                if (original.equals(it.getId())) base = own != null ? own : words(c, it);
            }
        }
        return next(base, taken, (name, n) -> n < 2 ? c.getString(R.string.copy_name, name) : c.getString(R.string.copy_name_again, name, n));
    }

    /** The first free one; a copy of "Cat copy" is "Cat copy 2" and not "Cat copy copy". */
    @NonNull
    static String next(@NonNull String base, @NonNull Set<String> taken, @NonNull BiFunction<String, Integer, String> named) {
        String stem = base;
        for (int n = 1; n <= taken.size() + 1; n++) {
            String tail = named.apply("", n);
            if (base.length() > tail.length() && base.endsWith(tail)) stem = base.substring(0, base.length() - tail.length());
        }
        int n = 1;
        while (taken.contains(named.apply(stem, n))) n++;
        return named.apply(stem, n);
    }

    @Nullable
    private static String own(TimedItem it) {
        if (it.getTextOverlay() != null) return ItemLabel.clean(it.getTextOverlay().getName());
        if (it.getSprite() != null) return ItemLabel.clean(it.getSprite().getName());
        if (it.getAdjustment() != null) return ItemLabel.clean(it.getAdjustment().getName());
        return it.getClip() == null ? null : ItemLabel.clean(it.getClip().getName());
    }

    private static String words(Context c, TimedItem it) {
        boolean picture = it.getTextOverlay() != null ? it.getTextOverlay().isImage() : it.getClip() != null && it.getClip().isImageClip();
        if (it.getTextOverlay() != null && !picture) {
            String said = ItemLabel.clean(it.getTextOverlay().getText());
            if (said != null) return ItemLabel.cut(said.replaceAll("\\s+", " "), MOST);
        }
        String kind = c.getString(picture ? R.string.move_name_picture : it.getTextOverlay() != null ? R.string.move_name_title
                : it.getSprite() != null ? R.string.move_name_sprite : it.getAdjustment() != null ? R.string.move_name_adjustment : R.string.move_name_clip);
        return kind.substring(0, 1).toUpperCase(Locale.getDefault()) + kind.substring(1);
    }
}
