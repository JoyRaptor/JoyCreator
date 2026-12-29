package cc.joycreator.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/** One line of the person's list: a file beside it, and the name they gave it. */
public final class LibraryItem {

    public enum Kind {
        STYLE(512 * 1024, "css"),
        PICTURE(16 * 1024 * 1024, "png", "jpg", "jpeg", "webp", "gif", "svg"),
        FONT(10 * 1024 * 1024, "ttf", "otf", "woff", "woff2");

        public final int mostBytes;
        private final String[] endings;

        Kind(int mostBytes, String... endings) {
            this.mostBytes = mostBytes;
            this.endings = endings;
        }

        /** What a file of this name is, or null when it is nothing a card can use. */
        @Nullable
        static Kind of(@NonNull String path) {
            String p = path.toLowerCase(Locale.ROOT);
            for (Kind k : values()) for (String e : k.endings) if (p.endsWith("." + e)) return k;
            return null;
        }
    }

    @NonNull public final Kind kind;
    /** From the list's own folder, with plain slashes: "pictures/cat.png". */
    @NonNull public final String path;
    @NonNull public final String label;

    LibraryItem(@NonNull Kind kind, @NonNull String path, @NonNull String label) {
        this.kind = kind;
        this.path = path;
        this.label = label;
    }
}
