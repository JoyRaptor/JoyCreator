package com.fadcam.ui.player.edit;

import android.content.Context;
import android.graphics.Bitmap;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.fadcam.FLog;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * PTK-15: pictures drawn in the app (a MusicScape look, a TitleScreen title) handed to FFmpeg one after another through
 * a pipe, as the input named {@link #FRAMES} in a plan. One per FFmpeg run: {@link #start} before it, {@link #end} after.
 */
final class FramePipe {

    /** Stands for the pipe in a plan's arguments. */
    static final String FRAMES = "joy-frames";
    private static final String TAG = "FramePipe";

    /** Draws picture {@code i}: a w x h ARGB_8888 bitmap; the pipe recycles it. */
    interface Drawer {
        @NonNull Bitmap draw(int i) throws Exception;
    }

    private final String path;
    private final Thread writer;
    private volatile boolean open, over;
    @Nullable private volatile Exception broke;

    private FramePipe(String path, int count, Drawer drawer) {
        this.path = path;
        writer = new Thread(() -> {
            // opening waits until FFmpeg opens its end (or end() does it instead)
            try (FileOutputStream out = new FileOutputStream(path)) {
                open = true;
                ByteBuffer buf = null;
                for (int i = 0; i < count && !over; i++) {
                    Bitmap b;
                    try {
                        b = drawer.draw(i);
                    } catch (Exception | OutOfMemoryError e) {
                        broke = e instanceof Exception ? (Exception) e : new IllegalStateException("no memory for the look");
                        return;
                    }
                    if (buf == null) buf = ByteBuffer.allocate(b.getByteCount());
                    buf.clear();
                    b.copyPixelsToBuffer(buf);
                    b.recycle();
                    out.write(buf.array(), 0, buf.position());
                }
            } catch (IOException e) {
                // FFmpeg has all it needs (or failed, and says so itself): it closed its end
                FLog.d(TAG, "pipe closed: " + e.getMessage());
            } finally {
                open = true;
            }
        }, "ptk-frames");
    }

    static FramePipe start(@NonNull Context app, int count, @NonNull Drawer drawer) {
        FramePipe p = new FramePipe(FFmpegKitConfig.registerNewFFmpegPipe(app), count, drawer);
        p.writer.start();
        return p;
    }

    String path() { return path; }

    /** After FFmpeg returned. Throws when a picture could not be drawn: the video would have frozen on the last one. */
    void end() throws Exception {
        over = true;
        FileDescriptor fd = null;
        try {
            // FFmpeg may have failed before opening the pipe, leaving the writer waiting: be its reader for a moment
            if (!open) fd = Os.open(path, OsConstants.O_RDONLY | OsConstants.O_NONBLOCK, 0);
            for (int i = 0; i < 100 && !open; i++) Thread.sleep(20);
        } catch (ErrnoException e) {
            FLog.w(TAG, "pipe: " + e.getMessage());
        } finally {
            if (fd != null) try { Os.close(fd); } catch (ErrnoException ignored) { }
        }
        writer.join(65_000);                 // a look's first picture may still be compiling its shaders
        FFmpegKitConfig.closeFFmpegPipe(path);
        if (broke != null) throw broke;
    }
}
