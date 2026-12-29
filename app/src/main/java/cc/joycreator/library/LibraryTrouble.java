package cc.joycreator.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Why something from the online library didn't come. It names the kind of trouble only: never the address, which may hold a token. */
public final class LibraryTrouble extends Exception {

    public enum Kind {
        /** What was typed is no web address. */
        BAD_ADDRESS,
        /** The address holds a name and a password. */
        HAS_PASSWORD,
        /** The address is at home or on this phone. */
        HOME_NETWORK,
        /** No list file in that folder. */
        NO_LIST,
        /** The list names nothing a card can use. */
        EMPTY_LIST,
        /** Every name in the list has letters that can't be read. */
        UNREADABLE_LIST,
        NO_INTERNET,
        /** The website said no. */
        REFUSED,
        NOT_THERE,
        TOO_BIG,
        TOO_SLOW,
        SITE_ERROR,
        /** The website passed the request on to another one, which was not asked. */
        SENT_ELSEWHERE,
        /** The website is only to be had over plain http, which the app does not use. */
        NO_HTTPS,
        /** The file is not the kind its name says, or is broken. */
        NOT_THAT_KIND,
        /** A picture that moves by itself, which the film can't show rightly. */
        MOVES,
        /** The copy couldn't be written. */
        NOT_SAVED
    }

    @NonNull public final Kind kind;

    /** With {@link Kind#SENT_ELSEWHERE}: the other website's name, when it is known. It was never asked. */
    @Nullable public final String sentTo;

    public LibraryTrouble(@NonNull Kind kind) { this(kind, null); }

    public LibraryTrouble(@NonNull Kind kind, @Nullable String sentTo) {
        super(kind.name());
        this.kind = kind;
        this.sentTo = sentTo;
    }
}
