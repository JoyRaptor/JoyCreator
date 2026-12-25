package cc.joycreator.film;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.utils.SafPaths;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The copy of a recording in pieces ({@link RawFilm}) that Studio and the export work with: the same picture and sound,
 * nothing encoded again, with the list of its frames in front. One copy for a recording, made once however many ask.
 *
 * <p>They live with the app's own files, not in its cache: Android emptied that at 28 minutes into a 48-minute export
 * (09-21). A copy gets its name only when it is whole, so an app that is stopped halfway leaves nothing that looks done.
 */
public final class FlatCopies {
    // the old name on purpose: the emulator's walk of a long film looks for it
    private static final String TAG = "FMp4Remuxer";
    private static final String HALF = ".part.mp4";
    /** One being made is written to all the time; one this long untouched was left by an app that is gone. */
    private static final long LEFT_MS = 10 * 60_000L;
    private static final long DAY_MS = 24 * 60 * 60_000L;
    /** The export has a process of its own and may copy the same film: each writes its own half. */
    private static final String US = Long.toHexString(UUID.randomUUID().getMostSignificantBits());

    /** Told on a thread of its own. */
    public interface Asker {
        void copied(@Nullable File copy);
        void percent(int done);
    }

    private static final Map<String, List<Asker>> MAKING = new HashMap<>();
    private static final Set<String> WAITING = new HashSet<>();
    private static final AtomicBoolean CLEANED = new AtomicBoolean();
    private static final ScheduledExecutorService LATER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "flat-copy-later");
        t.setDaemon(true);
        return t;
    });

    private final Context app;

    public FlatCopies(@NonNull Context context) { app = context.getApplicationContext(); }

    // ---- which films, and where their copies are

    /** Whether this film is one that needs a copy. Quick. */
    public static boolean needed(@Nullable File film) {
        return film != null && film.getName().toLowerCase(Locale.ROOT).endsWith(".mp4") && RawFilm.inPieces(film);
    }

    /** Where this film's copy is, or would be. */
    @NonNull
    public File place(@NonNull File film) {
        String name = film.getName();
        int dot = name.lastIndexOf('.');
        int where = Math.abs(film.getAbsolutePath().hashCode() % 10000);     // two films of one name in two folders
        return new File(folder(), (dot < 0 ? name : name.substring(0, dot)) + "-remuxed-" + where + ".mp4");
    }

    /** Whether a whole copy of the film as it is now is there. One that is not whole, or of an older film, is removed. */
    public boolean ready(@NonNull File film) {
        File copy = place(film);
        if (!copy.exists()) return false;
        String wrong = copy.lastModified() < film.lastModified() ? "of an older film"
                : copy.length() < film.length() * 0.9 ? "too small"
                : !whole(copy) ? "not whole" : null;
        if (wrong == null) return true;
        FLog.w(TAG, "a copy is " + wrong + ", removed: " + copy.delete());
        return false;
    }

    /** How much room the copy of this film takes. */
    public long bytes(@Nullable Uri film) {
        String path = film == null ? null : "file".equals(film.getScheme()) ? film.getPath() : SafPaths.pathOf(film);
        return path == null ? 0 : place(new File(path)).length();
    }

    private File folder() {
        File f = new File(app.getFilesDir(), "faditor/remuxed");
        if (!f.isDirectory() && !f.mkdirs()) FLog.w(TAG, "no folder for the copies");
        if (CLEANED.compareAndSet(false, true)) clean(f);
        return f;
    }

    /** Once in a run: takes over the copies of the time they were kept in the cache, and clears away the halves left behind. */
    private void clean(File folder) {
        for (File f : files(new File(app.getCacheDir(), "remuxed"))) {
            File to = new File(folder, f.getName());
            if (!f.getName().endsWith(HALF) && !to.exists() && !f.renameTo(to)) FLog.w(TAG, "an older copy stayed in the cache");
        }
        long now = System.currentTimeMillis();
        for (File f : files(folder)) {
            if (f.getName().endsWith(HALF) && now - f.lastModified() >= LEFT_MS) {
                FLog.i(TAG, "a half copy left behind, " + f.length() / 1_000_000 + " MB, removed: " + f.delete());
            }
        }
    }

    private static File[] files(File folder) {
        File[] all = folder.listFiles(File::isFile);
        return all == null ? new File[0] : all;
    }

    /** The list of frames before the film itself, and the last box ending where the file does: a copy cut short has neither. */
    private static boolean whole(File copy) {
        try (FileInputStream in = new FileInputStream(copy)) {
            Boxes boxes = new Boxes(in.getChannel(), 32);
            boolean list = false;
            long end = 0;
            for (Boxes.Box b = boxes.at(0, boxes.length); b != null; b = boxes.at(end, boxes.length)) {
                if (b.is("moov")) list = true;
                if (b.is("mdat") && !list) return false;
                end = b.end;
            }
            return list && end == boxes.length;
        } catch (IOException e) {
            FLog.w(TAG, "a copy could not be looked at", e);
            return false;
        }
    }

    // ---- making them

    /** The film's copy, made now if there is none; waits for one being made. Null when it cannot be. Not on the main thread. */
    @Nullable
    public File make(@NonNull File film) {
        CountDownLatch made = new CountDownLatch(1);
        AtomicReference<File> copy = new AtomicReference<>();
        ask(film, new Asker() {
            @Override public void copied(@Nullable File f) { copy.set(f); made.countDown(); }
            @Override public void percent(int done) { }
        });
        boolean stopped = false;
        while (true) {
            try {
                made.await();
                break;
            } catch (InterruptedException e) {       // the copy goes on for whoever else waits: so do we
                stopped = true;
            }
        }
        if (stopped) Thread.currentThread().interrupt();
        return copy.get();
    }

    /** The same without waiting. */
    public void ask(@NonNull File film, @NonNull Asker asker) {
        File copy = place(film);
        if (ready(film)) {
            asker.copied(copy);
            return;
        }
        synchronized (MAKING) {
            List<Asker> others = MAKING.get(copy.getPath());
            if (others != null) {
                others.add(asker);
                return;
            }
            MAKING.put(copy.getPath(), new ArrayList<>(Arrays.asList(asker)));
        }
        File half = new File(copy.getParentFile(), copy.getName().replace(".mp4", "." + US + HALF));
        long size = Math.max(1, film.length());
        FLog.i(TAG, "Remuxing: a film of " + size / 1_000_000 + " MB");
        try {
            FFmpegKit.executeWithArgumentsAsync(new String[]{"-nostdin", "-i", film.getAbsolutePath(), "-c", "copy",
                            "-movflags", "+faststart", "-y", half.getAbsolutePath()},
                    s -> done(copy, kept(s, half, copy)), line -> { },
                    s -> { for (Asker a : askers(copy)) a.percent((int) Math.min(99, 100 * s.getSize() / size)); });
        } catch (RuntimeException | LinkageError e) {
            FLog.e(TAG, "the copy could not be started", e);
            done(copy, false);
        }
    }

    private static boolean kept(FFmpegSession s, File half, File copy) {
        if (ReturnCode.isSuccess(s.getReturnCode()) && whole(half) && half.renameTo(copy)) {
            FLog.i(TAG, "copied, " + copy.length() / 1_000_000 + " MB");
            return true;
        }
        FLog.e(TAG, "no copy (" + s.getReturnCode() + "), the half removed: " + half.delete() + "\n" + s.getOutput());
        return false;
    }

    private static List<Asker> askers(File copy) {
        synchronized (MAKING) {
            List<Asker> all = MAKING.get(copy.getPath());
            return all == null ? new ArrayList<>() : new ArrayList<>(all);
        }
    }

    private static void done(File copy, boolean good) {
        List<Asker> all;
        synchronized (MAKING) { all = MAKING.remove(copy.getPath()); }
        if (all != null) for (Asker a : all) a.copied(good ? copy : null);
    }

    /**
     * The copy in a while, whether or not the screen that asked is still open; asked twice, made once. If the app ends
     * first, the film's next opening asks again. Not when it would fill the phone: the film plays without it.
     */
    public void later(@NonNull File film, long inMs) {
        String key = film.getAbsolutePath();
        synchronized (WAITING) {
            if (!WAITING.add(key)) return;
        }
        LATER.schedule(() -> {
            try {
                boolean room = folder().getUsableSpace() > film.length() + film.length() / 8;
                if (!room) FLog.w(TAG, "no room for a copy of " + film.length() / 1_000_000 + " MB");
                if (room && film.exists()) make(film);
            } catch (RuntimeException e) {
                FLog.w(TAG, "the later copy failed", e);
            } finally {
                synchronized (WAITING) { WAITING.remove(key); }
            }
        }, inMs, TimeUnit.MILLISECONDS);
    }

    // ---- tidying

    /** After an export: removes copies made more than {@code days} ago, then the oldest while all take over {@code mostBytes}. */
    public int tidy(int days, long mostBytes) {
        long now = System.currentTimeMillis(), all = 0;
        List<File> copies = new ArrayList<>();
        int gone = 0;
        for (File f : files(folder())) {
            boolean half = f.getName().endsWith(HALF);
            if (now - f.lastModified() > (half ? 1 : days) * DAY_MS) {
                if (f.delete()) gone++;
            } else if (!half) {
                copies.add(f);
                all += f.length();
            }
        }
        copies.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : copies) {
            if (all <= mostBytes) break;
            long size = f.length();
            if (f.delete()) {
                all -= size;
                gone++;
            }
        }
        if (gone > 0) FLog.i(TAG, gone + " copies tidied away");
        return gone;
    }
}
