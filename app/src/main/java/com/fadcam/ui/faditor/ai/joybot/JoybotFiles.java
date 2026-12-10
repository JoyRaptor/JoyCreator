package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.joyfolder.studio.StudioMirror;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * W1-P071: files in and out of Joybot. What the AI writes (an SVG, lyrics, a subtitle file) and what the person shares into
 * the chat (a sound, a document) are kept in the Joy Creator folder beside the project, like a generated picture; a short
 * text file can be read back for the AI; a video the person shares reaches the AI as one contact sheet of frames with their
 * times, since chat models take pictures and not video.
 */
public final class JoybotFiles {
    private JoybotFiles() { }

    /** Text the AI may read back in one go; longer files are cut and the reply says so. */
    public static final int MAX_TEXT = 20_000;
    /** Endings the AI may write as text. */
    public static final String[] TEXT_ENDINGS = {"txt", "md", "svg", "json", "csv", "srt", "vtt", "html", "css", "js", "xml", "lrc"};

    /** Keeps [bytes] as "[name].[ending]" in the Joy Creator folder (the project's folder when there is one). */
    @WorkerThread
    @NonNull
    public static JoybotPictures.Saved keep(@NonNull Context c, @Nullable String projectId, @NonNull InputStream bytes,
                                            @NonNull String name, @NonNull String ending, @NonNull String what)
            throws JoybotPictures.Problem {
        if (!JoyFolderHome.isReachable(c)) {
            throw new JoybotPictures.Problem(JoyFolderHome.isChosen(c)
                    ? "I can't reach your Joy Creator folder right now, so I didn't keep the " + what + ". Reconnect it and try again."
                    : "Choose your Joy Creator folder first (Settings → Storage) so the " + what + " has a home.");
        }
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) throw new JoybotPictures.Problem("I can't open your Joy Creator folder.");
            String workRel = projectId == null ? null : StudioMirror.folderPathOf(c, projectId);
            String dir = jf.prepareDir(Placement.What.IMPORT, workRel, null, null);
            String clean = ReadableNames.sanitize(name.trim().isEmpty() ? "Joybot " + what : name.trim());
            String rel = jf.addFile(dir, clean + "." + ending.replaceFirst("^\\.", ""), bytes, "joybot");
            jf.saveIndex();
            Uri u = saf.documentUri(rel);
            if (u == null) throw new JoybotPictures.Problem("The " + what + " was saved, but I can't find it again.");
            return new JoybotPictures.Saved(u, dir, Placement.nameOf(rel));
        } catch (JoybotPictures.Problem p) {
            throw p;
        } catch (Exception e) {
            throw new JoybotPictures.Problem("I couldn't save the " + what + ": " + e.getMessage());
        }
    }

    /** The ending of [name] ("song.mp3" → "mp3"), lower case, or "" when it has none. */
    @NonNull
    public static String endingOf(@Nullable String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1 || name.length() - dot > 6) return "";
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    /** "song.mp3" → "song". */
    @NonNull
    public static String baseOf(@NonNull String name) {
        String e = endingOf(name);
        return e.isEmpty() ? name : name.substring(0, name.length() - e.length() - 1);
    }

    public static boolean isTextEnding(@NonNull String ending) {
        for (String t : TEXT_ENDINGS) if (t.equals(ending)) return true;
        return false;
    }

    /** A text file's words, at most [MAX_TEXT] characters; [cut] tells whether there was more. */
    public static final class Text {
        @NonNull public final String words;
        public final boolean cut;
        Text(@NonNull String words, boolean cut) { this.words = words; this.cut = cut; }
    }

    @WorkerThread
    @NonNull
    public static Text readText(@NonNull Context c, @NonNull Uri uri) throws java.io.IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("the file can't be opened");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() <= MAX_TEXT * 4) out.write(buf, 0, n);
            String s = out.toString("UTF-8");
            boolean cut = s.length() > MAX_TEXT;
            return new Text(cut ? s.substring(0, MAX_TEXT) : s, cut);
        }
    }

    /** Evenly spread moments across [durationMs] for [n] frames: the middle of each nth, never the black first frame. */
    @NonNull
    public static long[] sampleTimes(long durationMs, int n) {
        long[] t = new long[Math.max(1, n)];
        for (int i = 0; i < t.length; i++) t[i] = Math.max(0, Math.round(durationMs * (i + 0.5) / t.length));
        return t;
    }

    /** "1:05" for 65,000 ms. */
    @NonNull
    public static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** A video as the AI can see it: up to four frames in a 2×2 sheet, each stamped with its time. */
    public static final class Sheet {
        @NonNull public final Bitmap bitmap;
        public final long durationMs;
        public final int frames;
        Sheet(@NonNull Bitmap bitmap, long durationMs, int frames) { this.bitmap = bitmap; this.durationMs = durationMs; this.frames = frames; }
    }

    @WorkerThread
    @NonNull
    public static Sheet contactSheet(@NonNull Context c, @NonNull Uri video) throws java.io.IOException {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, video);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long dur = d == null ? 0 : Long.parseLong(d);
            if (dur <= 0) throw new java.io.IOException("that doesn't look like a video");
            long[] times = sampleTimes(dur, 4);
            final int cellW = 480;
            Bitmap[] got = new Bitmap[times.length];
            int cellH = 270, count = 0;
            for (int i = 0; i < times.length; i++) {
                Bitmap f = r.getFrameAtTime(times[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (f == null) continue;
                int h = Math.max(1, Math.round(cellW * (float) f.getHeight() / f.getWidth()));
                if (count == 0) cellH = Math.min(h, 860);
                got[i] = Bitmap.createScaledBitmap(f, cellW, cellH, true);
                if (got[i] != f) f.recycle();
                count++;
            }
            if (count == 0) throw new java.io.IOException("no frames could be read from that video");
            Bitmap sheet = Bitmap.createBitmap(cellW * 2, cellH * 2, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(sheet);
            cv.drawColor(Color.BLACK);
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(Color.WHITE);
            text.setTextSize(28f);
            Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
            pill.setColor(0xB0000000);
            for (int i = 0; i < got.length; i++) {
                if (got[i] == null) continue;
                float x = (i % 2) * cellW, y = (i / 2) * cellH;
                cv.drawBitmap(got[i], x, y, null);
                String label = clock(times[i]);
                float w = text.measureText(label);
                cv.drawRoundRect(new RectF(x + 8, y + 8, x + 24 + w, y + 46), 10, 10, pill);
                cv.drawText(label, x + 16, y + 38, text);
                got[i].recycle();
            }
            return new Sheet(sheet, dur, count);
        } catch (RuntimeException e) {
            throw new java.io.IOException(e.getMessage() == null ? "that video can't be read" : e.getMessage());
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
