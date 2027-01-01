package com.fadcam.services;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.FLog;
import com.fadcam.media.FileLine;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * The file made for a take before its first picture. A take that got no film leaves nothing in the Library: its file is
 * empty, or holds only the opening boxes of a video. Anything else, and anything that cannot be read, is kept.
 */
public final class EmptyTake {
    private static final String TAG = "EmptyTake";
    private static final String OPEN = "file", PID = "pid";
    @Nullable private File file;
    @Nullable private Uri doc;

    public void made(@NonNull Context c, @Nullable File file, @Nullable Uri doc) {
        this.file = file;
        this.doc = doc;
        String name = file != null ? file.getAbsolutePath() : doc != null ? doc.toString() : null;
        if (name != null) notes(c).edit().putString(OPEN, name).putInt(PID, Process.myPid()).apply();
    }

    /** After the recorder has let go of the file. True when one with no film was there and is gone. */
    public boolean removeIfEmpty(@NonNull Context c) { return removeIfEmpty(c, true); }

    /**
     * The same; and when the recorder knows that not one picture reached the file ({@code pictures} false), the file goes
     * whatever else is in it: sound alone is no take, and the person has been told that it did not record.
     */
    public boolean removeIfEmpty(@NonNull Context c, boolean pictures) {
        File f = file;
        Uri d = doc;
        forget(c);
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
        forget(c);
        if (!FileLine.allWritten()) {
            FLog.w(TAG, "a file is still being written: the take's file stays, unread");
            return false;
        }
        return remove(c, f, d, pictures);
    }

    private void forget(@NonNull Context c) {
        String name = file != null ? file.getAbsolutePath() : doc != null ? doc.toString() : null;
        file = null;
        doc = null;
        SharedPreferences n = notes(c);
        if (name != null && name.equals(n.getString(OPEN, null))) n.edit().clear().apply();
    }

    /** The app died in the middle of a take: when no film had reached the file yet, it goes. */
    public static void onAppStart(@NonNull Context c) {
        new Thread(() -> {
            if (cutShort(c.getApplicationContext())) com.fadcam.media.RecorderSays.warn(c, com.fadcam.R.string.record_cut_short);
        }, "empty-take").start();
    }

    /** The app or the phone stopped in the middle of the last take: true when film of it was kept. */
    static boolean cutShort(@NonNull Context c) {
        String name = notes(c).getString(OPEN, null);
        if (name == null || new File("/proc/" + notes(c).getInt(PID, 0)).exists() || sweep(c)) return false;
        return name.startsWith("content:") ? DocumentFile.fromSingleUri(c, Uri.parse(name)).length() > 0 : new File(name).length() > 0;
    }

    static boolean sweep(@NonNull Context c) {
        SharedPreferences n = notes(c);
        String name = n.getString(OPEN, null);
        // The process that wrote it still lives (another part of the app is starting): that take is being filmed.
        if (name == null || new File("/proc/" + n.getInt(PID, 0)).exists()) return false;
        n.edit().clear().apply();
        return name.startsWith("content:") ? remove(c, null, Uri.parse(name), true) : remove(c, new File(name), null, true);
    }

    private static SharedPreferences notes(@NonNull Context c) {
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
