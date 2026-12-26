package cc.joycreator.portal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which transfers are not finished, kept on disk so that it survives the process, and when to look in on them again.
 * No Android here, so it is tested on the PC.
 */
final class PortalUnfinished {

    /** A transfer nobody finishes in this long is left for the next time Portal is opened. */
    static final long GIVE_UP_MS = 48L * 60 * 60 * 1000;
    private static final long[] DELAYS_S = {60, 120, 300, 600, 900, 1800, 3600};

    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private final File file;

    PortalUnfinished(File file) {
        this.file = file;
    }

    /** How long to wait after the nth look in a row that moved nothing. */
    static long delayMs(int attempt) {
        return DELAYS_S[Math.max(0, Math.min(attempt, DELAYS_S.length - 1))] * 1000;
    }

    /** A job's news. True when the list changed. Copies being made ("copy-…") die with the app: not kept. */
    synchronized boolean note(String id, String state, long now) {
        if (id.isEmpty() || id.startsWith("copy-")) return false;
        Map<String, Long> all = read();
        boolean over = "done".equals(state) || "failed".equals(state);
        boolean changed = over ? all.remove(id) != null : !all.containsKey(id);
        if (changed) {
            if (!over) all.put(id, now);
            write(all);
        }
        return changed;
    }

    /** True while something unfinished is still young enough to try for. */
    synchronized boolean waiting(long now) {
        Map<String, Long> all = read();
        if (all.values().removeIf(since -> now - since > GIVE_UP_MS)) write(all);
        return !all.isEmpty();
    }

    private Map<String, Long> read() {
        Map<String, Long> out = new LinkedHashMap<>();
        // java.io, not java.nio.file: that needs Android 8 and the app runs from 7.
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                int at = line.indexOf(' ');
                if (at > 0) out.put(line.substring(at + 1), Long.parseLong(line.substring(0, at)));
            }
        } catch (IOException | NumberFormatException e) {
            // Nothing kept, or unreadable: nothing to come back for.
        }
        return out;
    }

    private void write(Map<String, Long> all) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Long> e : all.entrySet()) out.append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return;
        File next = new File(file.getPath() + ".new");
        // A failure means the old behaviour: it goes on when Portal is opened.
        try (FileOutputStream to = new FileOutputStream(next)) {
            to.write(out.toString().getBytes(UTF_8));
        } catch (IOException e) {
            return;
        }
        if (!next.renameTo(file) && file.delete() && !next.renameTo(file)) next.delete();
    }
}
