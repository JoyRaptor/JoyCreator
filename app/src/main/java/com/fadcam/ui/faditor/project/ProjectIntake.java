package com.fadcam.ui.faditor.project;

import java.io.IOException;
import java.util.Locale;

/**
 * How much of a project from outside is let in. A zip's own size says nothing about what it unpacks to (a few MB of it can
 * fill a phone), so what counts is what is written, as it is written: a very large project is the person's to say yes to,
 * and one that would leave the phone without room stops before it does. Pure Java: BundleRoundTripTest.
 */
public final class ProjectIntake {

    /** Asked on the importing thread, which waits for the answer. */
    public interface Ask {
        /** {@code bytes}: how big it is, or, when {@code atLeast}, how much has come out of it so far. */
        boolean bringIn(long bytes, boolean atLeast, long free);
    }

    /** It ends here, and the words are for the person. */
    static final class Stop extends IOException {
        final boolean saidNo;
        Stop(String words, boolean saidNo) { super(words); this.saidNo = saidNo; }
    }

    static final long MB = 1024L * 1024, GB = 1024 * MB;
    /** A long film with its clips is a few of these; under it nobody is asked. */
    static final long LARGE = 2 * GB;
    /** Far more than any project holds, and far less than would trouble the phone's storage. */
    static final int MOST_FILES = 50_000;
    /** The project's own page is read whole, so it has to fit in memory. */
    static final long LARGEST_PAGE = 100 * MB;

    private final long fileSize, free, room, large;
    private final Ask ask;
    private long written, askAt;
    private int files;

    /** {@code fileSize}: the zip's, or -1; {@code free}: the phone's free space, or 0 when it can't be told. */
    ProjectIntake(long fileSize, long free, Ask ask) { this(fileSize, free, ask, LARGE); }

    /** {@code large}: above this it asks (tests ask sooner). */
    public ProjectIntake(long fileSize, long free, Ask ask, long large) {
        this.fileSize = fileSize;
        this.free = free;
        this.ask = ask;
        this.large = large;
        // Some is left for the phone itself; a phone that is nearly full may still take a small project.
        room = free <= 0 ? Long.MAX_VALUE : free - Math.min(500 * MB, free / 10);
        // Clips hardly pack smaller, so a project unpacks to about its own size. One that swells is asked about sooner.
        askAt = fileSize <= 0 ? large : Math.min(large, Math.max(large / 4, 20 * fileSize));
    }

    /** Before anything is unpacked. */
    void open() throws Stop {
        if (fileSize > room) throw noRoom(size(fileSize));
        if (fileSize > large) {
            askFor(fileSize, false);
            askAt = 2 * fileSize;
        }
    }

    void file() throws Stop {
        if (++files > MOST_FILES) throw new Stop("It holds more than " + MOST_FILES + " files, so it isn't a project from Joy Creator.", false);
    }

    /** {@code more} is about to be written; {@code ofFile}: with it, how much of this one file. */
    void adding(int more, long ofFile, boolean page) throws Stop {
        written += more;
        if (page && ofFile > LARGEST_PAGE) throw new Stop("It isn't a project from Joy Creator.", false);
        if (written > room) throw noRoom("more than " + size(written));
        if (written <= askAt) return;
        askFor(written, true);
        askAt = Long.MAX_VALUE;   // asked and answered; from here only the room counts
    }

    private void askFor(long bytes, boolean atLeast) throws Stop {
        if (ask == null || !ask.bringIn(bytes, atLeast, free)) throw new Stop("It was stopped.", true);
    }

    private Stop noRoom(String takes) {
        return new Stop("There isn't room for it. It takes " + takes + "; the phone has " + size(free) + " free and needs some of that itself.", false);
    }

    static String size(long bytes) {
        return bytes >= GB ? String.format(Locale.US, "%.1f GB", bytes / (double) GB) : Math.max(1, bytes / MB) + " MB";
    }
}
