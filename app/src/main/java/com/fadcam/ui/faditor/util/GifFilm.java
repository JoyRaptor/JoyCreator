package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.gif.GifData;
import com.fadcam.ui.faditor.gif.GifDecoder;
import com.fadcam.ui.faditor.gif.HalfFilms;
import com.fadcam.ui.faditor.model.Clip;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;

/**
 * A GIF as something the film's own track can play (STU-giftrack): a small silent film of its pictures. The player and the exporter
 * read no GIF at all, and a film clip can be cut, sped up and looped like any other. One that goes round is played whole as often as
 * it takes to last as long as a new picture does; one of a single picture, or one this phone cannot film, becomes a still.
 */
public final class GifFilm {
    private static final String TAG = "GifFilm";
    private static final String MIME = MediaFormat.MIMETYPE_VIDEO_AVC;
    /** A small GIF is drawn larger, in whole steps, so its pixels stay sharp: encoders refuse very small films. */
    private static final int LEAST = 240, MOST = 1920;
    /** A GIF file is read whole, and every moment of a round is drawn: past these it stands still. */
    private static final int MOST_BYTES = 64 * 1024 * 1024;
    private static final long MOST_MS = 10 * 60_000;

    /** What became of it. */
    public static final class Made {
        @NonNull public final File file;
        /** 0 for a still. */
        public final long ms;
        /** It moves, but this phone could not make a film of it. */
        public final boolean stoodStill;

        public boolean moves() { return ms > 0; }

        /** Its film as a clip, silent, that knows its GIF. Only for one that moves. */
        @NonNull
        public Clip clip(@NonNull Uri gif) {
            Clip c = new Clip(Uri.fromFile(file), ms);
            c.setAudioMuted(true);
            c.setGif(gif);
            return c;
        }

        Made(@NonNull File file, long ms, boolean stoodStill) {
            this.file = file;
            this.ms = ms;
            this.stoodStill = stoodStill;
        }
    }

    /** Whoever waits for it: shown how far it is, and may say stop. */
    public interface Watch {
        /** @return false to stop: nothing is left of it */
        boolean goOn(float done);
    }

    private GifFilm() { }

    public static boolean isGif(@NonNull Context c, @NonNull Uri picture) { return "image/gif".equals(ImageMime.of(c, picture)); }

    /**
     * What the film's track can play of this picture, made in {@code dir}; null when it is no GIF, or nothing in it can be read. One
     * too large for this phone's memory, or damaged, stands still on its first picture.
     *
     * @param film the film's picture, {width, height}: a larger GIF is made no larger than that; null when that is not known yet
     * @throws CancellationException when {@code watch} said stop
     */
    @Nullable
    @WorkerThread
    public static Made of(@NonNull Context c, @NonNull Uri picture, @NonNull File dir, long atLeastMs, @Nullable int[] film, @Nullable Watch watch) {
        if (!isGif(c, picture)) return null;
        try (InputStream in = c.getContentResolver().openInputStream(picture)) {
            if (in == null || !(dir.isDirectory() || dir.mkdirs())) return null;
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] some = new byte[64 * 1024];
            for (int n; (n = in.read(some)) > 0; ) {
                all.write(some, 0, n);
                if (all.size() > MOST_BYTES) throw new IOException("a GIF of more than " + MOST_BYTES + " bytes");
            }
            return make(all.toByteArray(), dir, atLeastMs, film, watch);
        } catch (CancellationException stopped) {
            throw stopped;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w(TAG, "No film could be made of a GIF: " + picture, e);
            return firstOf(c, picture, dir);
        }
    }

    /** Its first picture, as the phone itself reads it, small enough for any film. */
    @Nullable
    static Made firstOf(@NonNull Context c, @NonNull Uri picture, @NonNull File dir) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(picture)) {
            BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException e) {
            return null;
        }
        o.inJustDecodeBounds = false;
        for (o.inSampleSize = 1; Math.max(o.outWidth, o.outHeight) / o.inSampleSize > MOST; ) o.inSampleSize *= 2;
        try (InputStream in = c.getContentResolver().openInputStream(picture)) {
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            return b == null ? null : new Made(png(b, dir), 0, true);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w(TAG, "Nor a still: " + picture, e);
            return null;
        }
    }

    /** @param atLeastMs how long a film of a GIF that goes round lasts, at least */
    @NonNull
    @WorkerThread
    public static Made make(@NonNull byte[] gif, @NonNull File dir, long atLeastMs, @Nullable int[] picture, @Nullable Watch watch) throws IOException {
        List<Integer> delays = new ArrayList<>();
        GifData is;
        try {
            is = GifDecoder.decode(gif, (argb, ms) -> {
                delays.add(ms);
                if (watch != null && !watch.goOn(0)) throw new CancellationException();
            });
        } catch (CancellationException stopped) {
            throw stopped;
        } catch (RuntimeException broken) {
            throw new IOException("not a GIF that can be read", broken);
        }
        long round = 0;
        for (int ms : delays) round += ms;
        if (delays.size() > 1 && round <= MOST_MS) {
            File film = new File(dir, UUID.randomUUID() + ".mp4");
            for (int fps : rates(delays)) {
                try {
                    return new Made(film, film(gif, is, delays, fps, film, atLeastMs, sizeOf(is.width, is.height, picture), watch), false);
                } catch (CancellationException stopped) {
                    film.delete();
                    throw stopped;
                } catch (IOException | RuntimeException e) {
                    film.delete();
                    FLog.w(TAG, "No film at " + fps + " a second could be made of a GIF of " + delays.size() + " pictures, " + is.width + " x " + is.height, e);
                }
            }
        }
        return new Made(still(gif, is, dir), 0, delays.size() > 1);
    }

    /** Its first picture. */
    private static File still(byte[] gif, GifData is, File dir) throws IOException {
        Bitmap[] first = {null};
        GifDecoder.decode(gif, (argb, ms) -> {
            if (first[0] == null) first[0] = Bitmap.createBitmap(argb, is.width, is.height, Bitmap.Config.ARGB_8888);
        });
        if (first[0] == null) throw new IOException("a GIF without a picture");
        return png(first[0], dir);
    }

    private static File png(Bitmap b, File dir) throws IOException {
        File png = new File(dir, UUID.randomUUID() + ".png");
        try (FileOutputStream out = new FileOutputStream(png)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("the still could not be written");
        } catch (IOException e) {
            png.delete();
            throw e;
        } finally {
            b.recycle();
        }
        return png;
    }

    // ---- the film: one round is encoded, and written as often as it is played

    private static final class Sample {
        final long at, us;
        final int size, flags;

        Sample(long at, int size, long us, int flags) {
            this.at = at;
            this.size = size;
            this.us = us;
            this.flags = flags;
        }
    }

    /** The rate at which every picture stands for its own time, and a plain one should the phone refuse that. */
    static int[] rates(List<Integer> delays) {
        boolean tenths = true, fiftieths = true;
        for (int ms : delays) {
            tenths &= ms % 100 == 0;
            fiftieths &= ms % 20 == 0;
        }
        return tenths ? new int[]{30} : new int[]{fiftieths ? 50 : 60, 30};
    }

    private static long film(byte[] gif, GifData is, List<Integer> delays, int fps, File out, long atLeastMs, int[] size,
                             @Nullable Watch watch) throws IOException {
        long round = 0;
        for (int ms : delays) round += ms;
        int frames = (int) Math.max(1, Math.round(round * fps / 1000.0));
        File part = new File(out.getPath() + HalfFilms.ROUND);   // the encoded round waits on the disk: at 1080p it may be tens of megabytes
        try (RandomAccessFile keep = new RandomAccessFile(part, "rw")) {
            return film(gif, is, round, frames, fps, out, atLeastMs, size, watch, keep);
        } finally {
            part.delete();
        }
    }

    private static long film(byte[] gif, GifData is, long round, int frames, int fps, File out, long atLeastMs, int[] size,
                             @Nullable Watch watch, RandomAccessFile keep) throws IOException {
        Round r = new Round(size[0], size[1], fps, keep);
        try {
            long[] until = {0};
            int[] done = {0};
            long whole = round;
            GifDecoder.decode(gif, (argb, ms) -> {
                until[0] += ms;
                int to = until[0] >= whole ? frames : (int) Math.round(until[0] * fps / 1000.0);
                if (to > done[0]) r.show(argb, is.width, is.height, to - done[0]);
                done[0] = Math.max(done[0], to);
                if (watch != null && !watch.goOn(done[0] / (float) frames)) throw new CancellationException();
                if (r.failed != null) throw new IllegalStateException(r.failed);
            });
            r.finish();
        } finally {
            r.close();
        }
        if (r.failed != null) throw r.failed;
        if (r.format == null || r.samples.isEmpty()) throw new IOException("the encoder gave nothing");
        long roundUs = frames * 1_000_000L / fps;
        // -1 says nothing of going round: once, as SpriteLab takes it
        int rounds = is.loopCount < 0 ? 1 : (int) Math.max(1, (atLeastMs * 1000 + roundUs - 1) / roundUs);
        if (is.loopCount > 0) rounds = Math.min(rounds, is.loopCount + 1);
        File half = new File(out.getPath() + HalfFilms.FILM);
        try {
            write(half, r, rounds, roundUs, keep);
            if (!half.renameTo(out)) throw new IOException("the film could not be put in its place");
        } finally {
            half.delete();
        }
        return rounds * roundUs / 1000;
    }

    /** Pictures for {@link #ofPictures}, as ARGB and all of the film's size. */
    public interface Pictures {
        @NonNull int[] at(int i);
    }

    /**
     * A silent film of pictures that are no GIF: picture {@code i} for {@code times[i]} of its {@code fps} a second. Even sides.
     *
     * @throws CancellationException when {@code watch} said stop: nothing is left of it
     */
    @WorkerThread
    public static void ofPictures(@NonNull File out, int w, int h, int fps, @NonNull int[] times, @NonNull Pictures pictures, @Nullable Watch watch)
            throws IOException {
        File part = new File(out.getPath() + HalfFilms.ROUND), half = new File(out.getPath() + HalfFilms.FILM);
        int frames = 0;
        for (int t : times) frames += t;
        try (RandomAccessFile keep = new RandomAccessFile(part, "rw")) {
            Round r = new Round(w, h, fps, keep);
            try {
                for (int i = 0; i < times.length && r.failed == null; i++) {
                    r.show(pictures.at(i), w, h, times[i]);
                    if (watch != null && !watch.goOn((i + 1) / (float) times.length)) throw new CancellationException();
                }
                r.finish();
            } finally {
                r.close();
            }
            if (r.failed != null) throw r.failed;
            if (r.format == null || r.samples.isEmpty()) throw new IOException("the encoder gave nothing");
            write(half, r, 1, frames * 1_000_000L / fps, keep);
            if (!half.renameTo(out)) throw new IOException("the film could not be put in its place");
        } finally {
            part.delete();
            half.delete();
        }
    }

    private static void write(File to, Round r, int rounds, long roundUs, RandomAccessFile keep) throws IOException {
        MediaMuxer mux = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            int track = mux.addTrack(r.format);
            mux.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int most = 0;
            for (Sample s : r.samples) most = Math.max(most, s.size);
            byte[] bytes = new byte[most];
            for (int i = 0; i < rounds; i++) {
                for (Sample s : r.samples) {
                    keep.seek(s.at);
                    keep.readFully(bytes, 0, s.size);
                    info.set(0, s.size, i * roundUs + s.us, s.flags);
                    mux.writeSampleData(track, ByteBuffer.wrap(bytes, 0, s.size), info);
                }
            }
            mux.stop();
        } finally {
            mux.release();
        }
    }

    static int bitsPerSecond(int w, int h, int fps) { return (int) Math.min(20_000_000L, Math.max(2_000_000L, (long) w * h * fps / 4)); }

    /** Even sides, whole steps up for a small one, a large one down into the film's picture. */
    static int[] sizeOf(int w, int h, @Nullable int[] film) {
        boolean known = film != null && film.length > 1 && film[0] > 0 && film[1] > 0;
        double most = Math.min((known ? film[0] : MOST) / (double) w, (known ? film[1] : MOST) / (double) h);
        int up = 1;
        while (Math.min(w, h) * up < LEAST && up + 1 <= most) up++;
        double by = most < 1 ? most : up;
        return new int[]{Math.max(2, (int) Math.round(w * by / 2) * 2), Math.max(2, (int) Math.round(h * by / 2) * 2)};
    }

    /** One round through the encoder. */
    private static final class Round {
        final int w, h, fps;
        final RandomAccessFile keep;
        final List<Sample> samples = new ArrayList<>();
        final MediaCodec codec;
        final Bitmap picture;
        final Canvas on;
        final Paint sharp = new Paint();
        final int[] px;
        final byte[] y, u, v;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        MediaFormat format;
        IOException failed;
        private int shown;

        Round(int w, int h, int fps, RandomAccessFile keep) throws IOException {
            this.w = w;
            this.h = h;
            this.fps = fps;
            this.keep = keep;
            px = new int[w * h];
            y = new byte[w * h];
            u = new byte[w * h / 4];
            v = new byte[w * h / 4];
            MediaFormat f = MediaFormat.createVideoFormat(MIME, w, h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            f.setInteger(MediaFormat.KEY_BIT_RATE, bitsPerSecond(w, h, fps));
            f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            f.setInteger(MediaFormat.KEY_COLOR_STANDARD, hd() ? MediaFormat.COLOR_STANDARD_BT709 : MediaFormat.COLOR_STANDARD_BT601_NTSC);
            f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            codec = MediaCodec.createEncoderByType(MIME);
            try {
                codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
            } catch (RuntimeException no) {
                codec.release();
                throw new IOException("the encoder refuses " + w + " x " + h + " at " + fps, no);
            }
            picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            on = new Canvas(picture);
        }

        /** What a player takes a film of this size to be when nothing in it says. */
        private boolean hd() { return h >= 720; }

        void show(int[] argb, int gw, int gh, int times) {
            if (failed != null) return;
            try {
                Bitmap b = Bitmap.createBitmap(argb, gw, gh, Bitmap.Config.ARGB_8888);
                sharp.setFilterBitmap(w < gw);
                on.drawColor(0xFF000000);   // a film has no see-through
                on.drawBitmap(b, null, new Rect(0, 0, w, h), sharp);
                b.recycle();
                picture.getPixels(px, 0, w, 0, 0, w, h);
                toYuv();
                for (int i = 0; i < times; i++) feed(false);
            } catch (IOException e) {
                failed = e;
            } catch (RuntimeException e) {
                failed = new IOException("the encoder stopped", e);
            }
        }

        void finish() {
            if (failed != null) return;
            try {
                feed(true);
            } catch (IOException e) {
                failed = e;
            } catch (RuntimeException e) {
                failed = new IOException("the encoder stopped", e);
            }
        }

        void close() {
            try { codec.stop(); } catch (RuntimeException ignored) { }
            codec.release();
            picture.recycle();
        }

        private void feed(boolean end) throws IOException {
            for (int tries = 0; ; tries++) {
                int i = codec.dequeueInputBuffer(10_000);
                if (i >= 0) {
                    long us = shown * 1_000_000L / fps;
                    if (end) {
                        codec.queueInputBuffer(i, 0, 0, us, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    } else {
                        Image im = codec.getInputImage(i);
                        if (im == null) throw new IOException("the encoder takes no pictures");
                        put(im.getPlanes()[0], y, w, h);
                        put(im.getPlanes()[1], u, w / 2, h / 2);
                        put(im.getPlanes()[2], v, w / 2, h / 2);
                        codec.queueInputBuffer(i, 0, w * h * 3 / 2, us, 0);
                        shown++;
                    }
                    break;
                }
                drain(false);
                if (tries > 500) throw new IOException("the encoder takes no more");
            }
            drain(end);
        }

        private void drain(boolean toEnd) throws IOException {
            for (int waits = 0; ; ) {
                int o = codec.dequeueOutputBuffer(info, toEnd ? 10_000 : 0);
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!toEnd) return;
                    if (++waits > 500) throw new IOException("the encoder did not finish");
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    format = codec.getOutputFormat();
                } else if (o >= 0) {
                    ByteBuffer b = codec.getOutputBuffer(o);
                    if (b != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        byte[] bytes = new byte[info.size];
                        b.position(info.offset);
                        b.get(bytes);
                        long at = keep.length();
                        keep.seek(at);
                        keep.write(bytes);
                        samples.add(new Sample(at, bytes.length, info.presentationTimeUs, info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME));
                    }
                    boolean last = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(o, false);
                    if (last) return;
                }
            }
        }

        private static void put(Image.Plane to, byte[] from, int w, int h) {
            ByteBuffer b = to.getBuffer();
            int row = to.getRowStride(), step = to.getPixelStride();
            for (int r = 0; r < h; r++) {
                if (step == 1) {
                    b.position(r * row);
                    b.put(from, r * w, w);
                } else {
                    for (int c = 0; c < w; c++) b.put(r * row + c * step, from[r * w + c]);
                }
            }
        }

        private void toYuv() {
            double kr = hd() ? 0.2126 : 0.299, kb = hd() ? 0.0722 : 0.114, kg = 1 - kr - kb;
            int ry = fix(219 * kr), gy = fix(219 * kg), by = fix(219 * kb);
            int ru = fix(-112 * kr / (1 - kb)), gu = fix(-112 * kg / (1 - kb)), bu = fix(112);
            int rv = fix(112), gv = fix(-112 * kg / (1 - kr)), bv = fix(-112 * kb / (1 - kr));
            for (int i = 0; i < px.length; i++) {
                int p = px[i], r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
                y[i] = (byte) (16 + (ry * r + gy * g + by * b + 32768 >> 16));
            }
            for (int j = 0, o = 0; j < h; j += 2) {
                for (int i = 0; i < w; i += 2, o++) {
                    int a = px[j * w + i], c = px[j * w + i + 1], d = px[(j + 1) * w + i], e = px[(j + 1) * w + i + 1];
                    int r = (a >> 16 & 255) + (c >> 16 & 255) + (d >> 16 & 255) + (e >> 16 & 255) >> 2;
                    int g = (a >> 8 & 255) + (c >> 8 & 255) + (d >> 8 & 255) + (e >> 8 & 255) >> 2;
                    int b = (a & 255) + (c & 255) + (d & 255) + (e & 255) >> 2;
                    u[o] = (byte) (128 + (ru * r + gu * g + bu * b + 32768 >> 16));
                    v[o] = (byte) (128 + (rv * r + gv * g + bv * b + 32768 >> 16));
                }
            }
        }

        private static int fix(double share) { return (int) Math.round(share * 65536 / 255); }
    }
}