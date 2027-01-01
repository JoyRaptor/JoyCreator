package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;

/**
 * Unsaved changes to a Studio title's look: a {@link TlDraft} for each title, offered when that title is opened in the
 * room again. It goes once Studio has saved the title with the changes, or when the person says no to them.
 * A project in the Trash can come back for 30 days, so its drafts wait as long. Pure Java: the JVM harness tests it.
 */
final class TlTitleDraft {
    /** A day longer than the Trash keeps a project. */
    static final long KEPT_MS = 31L * 24 * 60 * 60 * 1000;
    private static final String END = ".json", GONE = ".gone";

    private TlTitleDraft() {}

    /** Asks whether a project is on the phone. */
    interface Projects { boolean has(@NonNull String projectId); }

    /** The name a title's draft goes by, or null when the ids would not make a file name. */
    @Nullable
    static String place(@Nullable String projectId, @Nullable String titleId) {
        if (projectId == null || titleId == null || !projectId.matches("[A-Za-z0-9_-]+") || !titleId.matches("[A-Za-z0-9-]+")) return null;
        return projectId + "_" + titleId;
    }

    @NonNull
    private static File dir(@NonNull File filesDir) { return new File(new File(filesDir, "textlab"), "titles"); }

    /** Where the draft lies; one that waited for its project to come back is put in its place first. */
    @NonNull
    static File file(@NonNull File filesDir, @NonNull String place) {
        File f = new File(dir(filesDir), place + END), waited = new File(dir(filesDir), place + END + GONE);
        if (!f.exists() && waited.exists()) {
            //noinspection ResultOfMethodCallIgnored
            waited.renameTo(f);
        }
        return f;
    }

    /** Drafts of projects that are not on the phone: set aside when that is first seen, deleted {@link #KEPT_MS} later. */
    static void sweep(@NonNull File filesDir, @NonNull Projects projects, long now) {
        File[] all = dir(filesDir).listFiles();
        if (all == null) return;
        for (File f : all) {
            String n = f.getName();
            boolean waits = n.endsWith(GONE);
            String place = waits ? n.substring(0, n.length() - GONE.length()) : n;
            if (!place.endsWith(END) || place.lastIndexOf('_') < 1) continue;
            place = place.substring(0, place.length() - END.length());
            boolean has = projects.has(place.substring(0, place.lastIndexOf('_')));
            if (has && waits) file(filesDir, place);
            else if (!has && !waits) {
                // the mark first: a draft set aside under its old date could be deleted the next time
                if (f.setLastModified(now)) {
                    //noinspection ResultOfMethodCallIgnored
                    f.renameTo(new File(f.getParentFile(), n + GONE));
                }
            } else if (!has && now - f.lastModified() > KEPT_MS) TlDraft.delete(f);
        }
    }

    /** What the room does with a draft it finds as it opens on the title. */
    enum Found { OFFER, OFFER_TITLE_CHANGED, IN_THE_TITLE }

    /** {@code look}, {@code words}: the title as it is now. */
    @NonNull
    static Found found(@NonNull TlDraft d, @NonNull String look, @NonNull String words) {
        boolean sameLook = same(d.savedLook, look);
        // used, and the title is no longer what it was: the changes arrived. Used and as it was: Studio never saved them.
        if (d.used && !sameLook) return Found.IN_THE_TITLE;
        return sameLook && d.savedWords.equals(words) ? Found.OFFER : Found.OFFER_TITLE_CHANGED;
    }

    /** Studio has saved the title: its used draft goes. One begun since then stays. */
    static void saved(@NonNull File filesDir, @NonNull String place) {
        synchronized (TlDraft.class) {
            File f = file(filesDir, place);
            TlDraft d = TlDraft.read(f);
            if (d != null && d.used) TlDraft.delete(f);
        }
    }

    /** The same look, in whatever order its parts stand and however its numbers are written. */
    static boolean same(@NonNull String a, @NonNull String b) {
        if (a.equals(b)) return true;
        try {
            return same(new JSONObject(a), new JSONObject(b));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean same(@Nullable Object a, @Nullable Object b) {
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x = (JSONObject) a, y = (JSONObject) b;
            if (x.length() != y.length()) return false;
            for (Iterator<String> i = x.keys(); i.hasNext(); ) {
                String k = i.next();
                if (!y.has(k) || !same(x.opt(k), y.opt(k))) return false;
            }
            return true;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x = (JSONArray) a, y = (JSONArray) b;
            if (x.length() != y.length()) return false;
            for (int i = 0; i < x.length(); i++) if (!same(x.opt(i), y.opt(i))) return false;
            return true;
        }
        if (a instanceof Number && b instanceof Number) return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        return String.valueOf(a).equals(String.valueOf(b));
    }
}
