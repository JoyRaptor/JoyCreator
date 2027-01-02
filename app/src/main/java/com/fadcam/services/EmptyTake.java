package com.fadcam.services;

import android.content.Context;
import android.content.SharedPreferences;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.RecorderSays;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * The file made for a take before its first picture. A take that got no film leaves nothing in the Library: its file is
 * empty, or holds only the opening boxes of a video. Anything else, and anything that cannot be read, is kept.
 * It is noted until its film is whole. A note still there at the next start is told once: cut short, or lost.
 */
public final class EmptyTake {
    private static final String TAG = "EmptyTake";
    private static final String OPEN = "file", PID = "pid", AT = "at", MS = "ms", MORE = "more";
    @Nullable private File file;
    @Nullable private Uri doc;
    /** Other files of the same take came before this one. */
    private boolean more;
    /** The file the storage was still writing when the recorder let go of it. */
    @Nullable private String late;

    public void made(@NonNull Context c, @Nullable File file, @Nullable Uri doc) {
        more = this.file != null || this.doc != null;      // a long take goes on in it: what came before is kept
        this.file = file;
        this.doc = doc;
        String name = name();
        if (name != null) notes(c).edit().putString(OPEN, name).putInt(PID, Process.myPid()).putLong(AT, System.currentTimeMillis())
                .putLong(MS, 0).putBoolean(MORE, more).apply();
    }

    /** It only stands in for a file (a take that is watched and not kept): nobody misses it. */
    public void notMissed(@NonNull Context c) { notes(c).edit().putLong(AT, 0).apply(); }

    /** Stop: so long was the take, whatever becomes of its film. */
    public void ended(@NonNull Context c, long ms) {
        if (name() != null && name().equals(notes(c).getString(OPEN, null))) notes(c).edit().putLong(MS, ms).apply();
    }

    @Nullable private String name() { return file != null ? file.getAbsolutePath() : doc != null ? doc.toString() : null; }

    /** After the recorder has let go of the file. True when one with no film was there and is gone. */
    public boolean removeIfEmpty(@NonNull Context c) { return removeIfEmpty(c, true); }

    /**
     * The same; and when the recorder knows that not one picture reached the file ({@code pictures} false), the file goes
     * whatever else is in it: sound alone is no take, and the person has been told that it did not record.
     * While the storage has not written it all, a file says nothing about its film: it stays, and {@link ClosingFilm} looks later.
     */
    public boolean removeIfEmpty(@NonNull Context c, boolean pictures) {
        File f = file;
        Uri d = doc;
        forget(c, pictures);
        if (late != null) {
            FLog.w(TAG, "the storage is still writing: the take's file stays, unread");
            return false;
        }
        if (pictures) return remove(c, f, d, true);
        boolean gone = false;
        try {
            if (f != null) gone = f.isFile() && f.delete();
            else if (d != null) {
                DocumentFile df = DocumentFile.fromSingleUri(c, d);
                gone = df != null && df.delete();
            }
        } catch (Exception e) {
            FLog.w(TAG, "could not remove the file of a take without pictures; it stays", e);
        }
        if (gone) FLog.i(TAG, "removed the file of a take that got no picture");
        return gone;
    }

    /**
     * For the old camera recorder, whose count missed the pictures it wrote while closing (CAP-shortlost). The count alone
     * never decides: with {@code pictures} false the file is read too, and it goes only when it holds no picture and at most a
     * second of sound. While any file is still being written, and in any doubt, it stays.
     */
    public boolean removeWhenRead(@NonNull Context c, boolean pictures) {
        File f = file;
        Uri d = doc;
        forget(c, true);
        if (!FileLine.allWritten()) {
            FLog.w(TAG, "a file is still being written: the take's file stays, unread");
            return false;
        }
        return remove(c, f, d, pictures);
    }

    private void forget(@NonNull Context c, boolean missed) {
        String name = name();
        late = missed && !FileLine.allWritten() ? name : null;
        file = null;
        doc = null;
        SharedPreferences n = notes(c);
        if (name == null || !name.equals(n.getString(OPEN, null))) return;
        if (missed && !FileLine.allWritten()) keepUntilWritten(c, name, n);
        n.edit().clear().apply();
    }

    /** The recorder no longer waits for the storage. The note moves aside, for the next take has its own, and goes when the film is whole. */
    private static void keepUntilWritten(@NonNull Context c, @NonNull String name, @NonNull SharedPreferences n) {
        SharedPreferences l = late(c);
        l.edit().putString(OPEN, name).putInt(PID, n.getInt(PID, 0)).putLong(AT, n.getLong(AT, 0)).putLong(MS, n.getLong(MS, 0))
                .putBoolean(MORE, n.getBoolean(MORE, false)).apply();
        long upTo = FileLine.asked();      // the next take may be writing all the while
        Thread t = new Thread(() -> {
            while (!FileLine.written(upTo)) SystemClock.sleep(1000);
            if (name.equals(l.getString(OPEN, null)) && length(c, name) != 0) l.edit().clear().apply();
        }, "late-take");
        t.setDaemon(true);
        t.start();
    }

    boolean more() { return more; }

    @Nullable String late() { return late; }

    /** That file is written by now: true when nothing of the film got into it. Then it goes, and its note. */
    static boolean gotNothing(@NonNull Context c, @Nullable String late) {
        if (late == null || !remove(c, late)) return false;
        if (late.equals(late(c).getString(OPEN, null))) late(c).edit().clear().apply();
        return true;
    }

    /** The app died in the middle of a take, or while its film was being saved: when no film had reached the file, it goes. Either way it is told. */
    public static void onAppStart(@NonNull Context c) {
        new Thread(() -> {
            tell(c, late(c));
            tell(c, notes(c));
        }, "empty-take").start();
    }

    static void tell(@NonNull Context c, @NonNull SharedPreferences n) {
        long at = n.getLong(AT, 0), ms = n.getLong(MS, 0);
        int words = next(c, n);
        if (words == R.string.record_cut_short) RecorderSays.warn(c, words);
        if (words != R.string.record_lost) return;
        // As the phone writes it, 12 or 24 hours; on a later day with its date.
        String when = DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_TIME | (DateUtils.isToday(at) ? 0 : DateUtils.FORMAT_SHOW_DATE));
        if (ms < 500) RecorderSays.warn(c, words, when);
        else RecorderSays.warn(c, R.string.record_lost_long, when, lasted(c, ms));
    }

    /** The words for a note that was left behind, once: 0 when there is nothing to tell. */
    static int next(@NonNull Context c, @NonNull SharedPreferences n) {
        String name = n.getString(OPEN, null);
        if (name == null || new File("/proc/" + n.getInt(PID, 0)).exists()) return 0;
        boolean missed = n.getLong(AT, 0) > 0, more = n.getBoolean(MORE, false);
        long was = length(c, name);
        if (was < 0 && !folderThere(c, name)) return 0;      // a card that was taken out: asked again at the next start
        if (!sweep(c, n) && was > 0) return R.string.record_cut_short;
        // No file any more: the person threw it away. A note from before says nothing about when.
        return was < 0 || !missed ? 0 : more ? R.string.record_cut_short : R.string.record_lost;
    }

    /** -1 when it is not there. */
    private static long length(@NonNull Context c, @NonNull String name) {
        if (!name.startsWith("content:")) return new File(name).isFile() ? new File(name).length() : -1;
        DocumentFile d = DocumentFile.fromSingleUri(c, Uri.parse(name));
        return d != null && d.exists() ? d.length() : -1;
    }

    private static boolean folderThere(@NonNull Context c, @NonNull String name) {
        if (!name.startsWith("content:")) {
            File in = new File(name).getParentFile();
            return in == null || in.isDirectory();
        }
        try {
            Uri u = Uri.parse(name);
            DocumentFile in = DocumentFile.fromSingleUri(c, DocumentsContract.buildDocumentUriUsingTree(u, DocumentsContract.getTreeDocumentId(u)));
            return in == null || in.exists();
        } catch (RuntimeException e) {          // it lies in no folder that was chosen
            return true;
        }
    }

    /** As the phone's language says it: 15 seconds; 2 minutes, 5 seconds; 1 hour, 3 minutes. */
    private static String lasted(@NonNull Context c, long ms) {
        long s = (ms + 500) / 1000, big = s >= 3600 ? s / 3600 : s / 60, small = s >= 3600 ? s / 60 % 60 : s % 60;
        Measure first = new Measure(big, s >= 3600 ? MeasureUnit.HOUR : MeasureUnit.MINUTE), then = new Measure(small, s >= 3600 ? MeasureUnit.MINUTE : MeasureUnit.SECOND);
        MeasureFormat f = MeasureFormat.getInstance(c.getResources().getConfiguration().getLocales().get(0), MeasureFormat.FormatWidth.WIDE);
        return big == 0 ? f.formatMeasures(then) : small == 0 ? f.formatMeasures(first) : f.formatMeasures(first, then);
    }

    /** The app or the phone stopped in the middle of the last take: true when film of it was kept. */
    static boolean cutShort(@NonNull Context c) { return next(c, notes(c)) == R.string.record_cut_short; }

    static boolean sweep(@NonNull Context c) { return sweep(c, notes(c)); }

    private static boolean sweep(@NonNull Context c, @NonNull SharedPreferences n) {
        String name = n.getString(OPEN, null);
        // The process that wrote it still lives (another part of the app is starting): that take is being filmed.
        if (name == null || new File("/proc/" + n.getInt(PID, 0)).exists()) return false;
        n.edit().clear().commit();      // before a word is said: it is said once
        return remove(c, name);
    }

    private static boolean remove(@NonNull Context c, @NonNull String name) {
        return name.startsWith("content:") ? remove(c, null, Uri.parse(name), true) : remove(c, new File(name), null, true);
    }

    /** The take before, when the storage had not written it as its recorder let go. */
    static SharedPreferences late(@NonNull Context c) { return c.getSharedPreferences("late_take", Context.MODE_PRIVATE); }

    static SharedPreferences notes(@NonNull Context c) {
        return c.getSharedPreferences("open_take", Context.MODE_PRIVATE);
    }

    private static boolean remove(@NonNull Context c, @Nullable File f, @Nullable Uri d, boolean pictures) {
        boolean gone = false;
        try {
            if (f != null) {
                if (!f.isFile()) return false;
                boolean none;
                try (FileInputStream in = new FileInputStream(f)) { none = nothing(in.getChannel(), pictures); }
                gone = none && f.delete();
            } else if (d != null) {
                boolean none = false;
                try (ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(d, "r")) {
                    if (p != null && p.getStatSize() >= 0) {        // -1: not a plain file, so its size means nothing
                        try (FileInputStream in = new FileInputStream(p.getFileDescriptor())) { none = nothing(in.getChannel(), pictures); }
                    }
                }
                DocumentFile df = none ? DocumentFile.fromSingleUri(c, d) : null;
                gone = df != null && df.delete();
            }
        } catch (Exception e) {
            FLog.w(TAG, "could not look at the take's file; it stays", e);
        }
        if (gone) FLog.i(TAG, "removed the file of a take that got no film");
        return gone;
    }

    private static boolean nothing(@NonNull FileChannel in, boolean pictures) throws IOException {
        return pictures ? noFilm(in) : WhatIsIn.nothingWorthKeeping(in);
    }

    /** True only when the whole file was read and it is nothing but a video's opening boxes: no film box, whole or half. */
    static boolean noFilm(@NonNull FileChannel in) throws IOException {
        long size = in.size(), at = 0;
        ByteBuffer head = ByteBuffer.allocate(8);
        while (at < size) {
            head.clear();
            while (head.hasRemaining()) if (in.read(head, at + head.position()) < 0) return false;
            long length = head.getInt(0) & 0xFFFFFFFFL;
            String type = new String(head.array(), 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            boolean opening = type.equals("ftyp") || type.equals("moov") || type.equals("free") || type.equals("styp");
            if (!opening || length < 8 || at + length > size) return false;
            // An ordinary video lists its film in moov; one written piece by piece says so with mvex.
            if (type.equals("moov") && !holds(in, at + 8, at + length, "mvex")) return false;
            at += length;
        }
        return true;
    }

    private static boolean holds(@NonNull FileChannel in, long from, long to, @NonNull String want) throws IOException {
        ByteBuffer head = ByteBuffer.allocate(8);
        while (from + 8 <= to) {
            head.clear();
            while (head.hasRemaining()) if (in.read(head, from + head.position()) < 0) return false;
            long length = head.getInt(0) & 0xFFFFFFFFL;
            if (want.equals(new String(head.array(), 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1))) return true;
            if (length < 8) return false;
            from += length;
        }
        return false;
    }
}
