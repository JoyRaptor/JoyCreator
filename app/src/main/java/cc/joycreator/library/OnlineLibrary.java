package cc.joycreator.library;

import androidx.annotation.NonNull;

import java.io.File;

/**
 * The person's own web folder as a place to pick from. It is asked for the list when they open it and for one file when
 * they pick it; nothing is ever sent. What they pick becomes the project's own, so the card never needs the folder again.
 */
public final class OnlineLibrary {

    /** The card with the picked thing in it. */
    public static final class Picked {
        @NonNull public final String html;
        /** How many things the style wanted from elsewhere. */
        public final int leftOut;

        private Picked(@NonNull String html, int leftOut) {
            this.html = html;
            this.leftOut = leftOut;
        }
    }

    private final LibraryAddress address;
    private final LibraryFetch web;

    public OnlineLibrary(@NonNull LibraryAddress address, @NonNull LibraryFetch web) {
        this.address = address;
        this.web = web;
    }

    @NonNull
    public LibraryList open() throws LibraryTrouble {
        try {
            return LibraryList.read(web.get(address.listUrl(), LibraryList.MOST_BYTES), address.listName());
        } catch (LibraryTrouble t) {
            throw t.kind == LibraryTrouble.Kind.NOT_THERE ? new LibraryTrouble(LibraryTrouble.Kind.NO_LIST) : t;
        }
    }

    /** Brings {@code item} into the cards' folder and into {@code card}. When it can't, nothing has changed. */
    @NonNull
    public Picked pick(@NonNull LibraryItem item, @NonNull File slides, @NonNull String card) throws LibraryTrouble {
        LibraryCheck.Good good = LibraryCheck.check(item.kind, web.get(address.fileUrl(item.path), item.kind.mostBytes));
        String file = LibraryCopy.put(slides, item.path, good.ending, good.body);
        return new Picked(CardParts.with(card, item.kind, file), good.leftOut);
    }
}
