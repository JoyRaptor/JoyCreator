package com.fadcam.ui.library;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * LIB-x2 (owner 12-16: "it took a long time to show up, and sometimes it appeared, went away, then came back"):
 * what the Library shows from outside the app between two reads of the Joy Creator folder. Plain Java, no Android.
 *
 * <p>Each Library read paints in two passes: the app's own items at once, then the folder and recordings once the
 * slow folder walk lands. The first pass used to carry only the app's own items, so every file in the folder (an
 * export among them) left the screen and came back a moment later. Now:</p>
 * <ul>
 *   <li>the first pass keeps the folder items of the last full read ({@link #firstPass});</li>
 *   <li>a file an exporter has just finished is on the shelf at once ({@link #arrived}), before any walk sees it,
 *       and stays until a full read has it or it has been missing for {@link #NEWS_KEEP_MS};</li>
 *   <li>a full read replaces what the folder holds ({@link #fullPass}).</li>
 * </ul>
 * Process-wide (one per app), guarded by its own lock: exports finish on any thread.
 */
public final class LibraryShelf {

    /** How long a just-finished file waits for a folder read to find it before it is let go. */
    public static final long NEWS_KEEP_MS = 120_000L;

    private static final LibraryShelf INSTANCE = new LibraryShelf();

    public static LibraryShelf get() {
        return INSTANCE;
    }

    /** Told (on the thread that reported the file) that a new file is on the shelf; null when one has left it. */
    public interface Listener {
        void onArrived(LibraryItem item);
    }

    private final Object lock = new Object();
    /** Folder and recordings items of the last full read; null before the first one. */
    private List<LibraryItem> lastOutside;
    /** Files an exporter reported, by key, with when they were reported. */
    private final Map<String, LibraryItem> news = new LinkedHashMap<>();
    private final Map<String, Long> newsAt = new LinkedHashMap<>();
    private final List<Listener> listeners = new ArrayList<>();

    /** A fresh shelf (tests); the app uses {@link #get}. */
    public LibraryShelf() { }

    /** An exporter has finished {@code item}: it shows on the next paint and open Libraries are told. */
    public void arrived(LibraryItem item, long now) {
        if (item == null || item.key == null) return;
        List<Listener> tell;
        synchronized (lock) {
            news.remove(item.key);
            news.put(item.key, item);
            newsAt.put(item.key, now);
            tell = new ArrayList<>(listeners);
        }
        for (Listener l : tell) l.onArrived(item);
    }

    /**
     * LIB-v5: a folder file was renamed or moved: its old card leaves the quick pass at once (the next folder read would
     * drop it anyway), and the new one arrives like a just-finished file, so the list never shows both or neither.
     */
    public void replaced(String oldKey, LibraryItem now, long at) {
        synchronized (lock) {
            news.remove(oldKey);
            newsAt.remove(oldKey);
            if (lastOutside != null) {
                for (Iterator<LibraryItem> it = lastOutside.iterator(); it.hasNext(); ) {
                    if (oldKey != null && oldKey.equals(it.next().key)) it.remove();
                }
            }
        }
        if (now != null) arrived(now, at);
    }

    /** LIB-MESS: a file turned out to be gone (another app deleted or renamed it): its card leaves, and open Libraries read again. */
    public void gone(String key) {
        replaced(key, null, 0L);
        List<Listener> tell;
        synchronized (lock) { tell = new ArrayList<>(listeners); }
        for (Listener l : tell) l.onArrived(null);
    }

    public void addListener(Listener l) {
        synchronized (lock) { if (!listeners.contains(l)) listeners.add(l); }
    }

    public void removeListener(Listener l) {
        synchronized (lock) { listeners.remove(l); }
    }

    /** The first, quick pass: the app's own items, the last read's folder items, and the just-finished files. */
    public List<LibraryItem> firstPass(List<LibraryItem> appItems, long now) {
        synchronized (lock) {
            List<LibraryItem> out = new ArrayList<>(appItems);
            List<LibraryItem> outside = lastOutside == null ? new ArrayList<>() : lastOutside;
            out.addAll(outside);
            addNews(out, keysOf(appItems, outside), now);
            return out;
        }
    }

    /** The full pass: the app's own items, what the folder read found, and just-finished files it did not see yet. */
    public List<LibraryItem> fullPass(List<LibraryItem> appItems, List<LibraryItem> outside, long now) {
        synchronized (lock) {
            lastOutside = new ArrayList<>(outside);
            Set<String> seen = keysOf(appItems, outside);
            // A file the folder read has found is the folder's now: its own card, with everything the read knows.
            for (Iterator<String> it = news.keySet().iterator(); it.hasNext(); ) {
                String k = it.next();
                if (seen.contains(k)) { it.remove(); newsAt.remove(k); }
            }
            List<LibraryItem> out = new ArrayList<>(appItems);
            out.addAll(outside);
            addNews(out, seen, now);
            return out;
        }
    }

    /** A just-finished file's card by its key, or null. */
    public LibraryItem find(String key) {
        if (key == null) return null;
        synchronized (lock) {
            LibraryItem it = news.get(key);
            if (it != null) return it;
            if (lastOutside != null) for (LibraryItem o : lastOutside) if (key.equals(o.key)) return o;
            return null;
        }
    }

    /** Keys still waiting for a folder read (tests, logs). */
    public Set<String> waiting() {
        synchronized (lock) { return new HashSet<>(news.keySet()); }
    }

    private void addNews(List<LibraryItem> out, Set<String> seen, long now) {
        for (Iterator<Map.Entry<String, LibraryItem>> it = news.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, LibraryItem> e = it.next();
            Long at = newsAt.get(e.getKey());
            if (at == null || now - at > NEWS_KEEP_MS) { it.remove(); newsAt.remove(e.getKey()); continue; }
            if (!seen.contains(e.getKey())) out.add(e.getValue());
        }
    }

    private static Set<String> keysOf(List<LibraryItem> a, List<LibraryItem> b) {
        Set<String> s = new HashSet<>();
        for (LibraryItem i : a) s.add(i.key);
        for (LibraryItem i : b) s.add(i.key);
        return s;
    }
}
