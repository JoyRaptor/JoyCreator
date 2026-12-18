package com.fadcam.joyfolder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/** BAK-1 stub: the shapes only (fail-first). */
public final class FolderBackup {

    private FolderBackup() {}

    public static final String MANIFEST = "joycreator-backup.json";

    public interface Progress {
        void at(long doneBytes, long totalBytes);
        boolean cancelled();
    }

    public static final class Item {
        public final String rel;
        public final long size, modified;
        public final String fingerprint;
        Item(String rel, long size, long modified, String fingerprint) {
            this.rel = rel; this.size = size; this.modified = modified; this.fingerprint = fingerprint;
        }
    }

    public static final class Contents {
        public final long made;
        public final List<Item> items;
        Contents(long made, List<Item> items) { this.made = made; this.items = items; }
    }

    public enum Action { ADD, SAME, KEEP_HERE, BESIDE }

    public static final class Plan {
        public final Contents backup;
        final List<Action> actions = new ArrayList<>();
        Plan(Contents backup) { this.backup = backup; }
        public int count(Action a) { return 0; }
    }

    public static final class Result {
        public int added, beside, keptHere, same, refused;
    }

    public static Contents survey(JoyFs fs, long now) throws IOException { return null; }

    public static void write(JoyFs fs, Contents c, OutputStream out, Progress p) throws IOException { }

    public static Contents readContents(InputStream zip) throws IOException { return null; }

    public static Plan plan(JoyFs fs, Contents backup) throws IOException { return new Plan(backup); }

    public static Result restore(JoyFolder jf, Plan plan, InputStream zip, Progress p) throws IOException { return new Result(); }

    public static String suggestedName(long made, TimeZone zone) { return ""; }
}
