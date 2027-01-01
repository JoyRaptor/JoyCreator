package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk (STU-strikefreeze): what is late against what. Film A with a click in the middle of each of four known pictures, and over it
 * the same recording as a silent webcam. In the exported film each click is looked for in the sound, and the picture on show at that very
 * moment is read, the film's and the webcam's: both must be the click's own.
 */
abstract class StateWalkLateSound {
    /** In the film's own time: half a picture after its pictures 15, 45, 75 and 105 begin; no cut and no piece's first pictures lie there. */
    private static final int[] CLICKS = {517, 1517, 2517, 3517};
    private static final int RATE = 48000;
    private static final float SIZE = 0.4f, DOWN = 0.8f;

    interface Change { void on(StateWalkMaskHand h, StateWalkFilmHand f) throws Exception; }

    /** @param slack pictures that may lie between: at double speed every second one is shown */
    final void walk(String name, boolean webcam, boolean trueOrder, int clicks, double slack, Change change) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(name)) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject p = project(name, webcam);
            p.setTrueLayerOrder(trueOrder);
            String own = Uri.parse(p.getTimeline().getClip(0).getSourceUri().toString()).getPath();
            double[] lag = {0};
            h.look.step("0-the-films-own-clicks", () -> {
                List<Double> at = clicks(own);
                if (at.size() != CLICKS.length) throw new AssertionError("NOTHING PROVEN: the test's film has clicks at " + at);
                for (int i = 0; i < CLICKS.length; i++) lag[0] += (at.get(i) - CLICKS[i]) / CLICKS.length;
                h.look.info("the test's own film: clicks at " + at + ", so " + Math.round(lag[0]) + " ms after the picture they belong to");
                if (Math.abs(lag[0]) > 60) throw new AssertionError("NOTHING PROVEN: its clicks are " + lag[0] + " ms off");
            });
            h.open(p);
            if (h.project().isTrueLayerOrder() != trueOrder) throw new AssertionError("NOTHING PROVEN: opened, the layers' order is another");
            change.on(h, f);
            Look.sleep(2000);
            h.look.shot("1-made");
            h.look.step("2-picture-and-sound-together", () -> {
                String film = h.export();
                List<Double> at = clicks(film);
                h.look.info("the exported film: clicks at " + at);
                if (at.size() != clicks) throw new AssertionError("NOTHING PROVEN: " + at.size() + " clicks in the film, not " + clicks);
                StringBuilder wrong = new StringBuilder();
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
                    else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
                    List<Double> shown = new ArrayList<>();
                    f.frames(film, 0, 60_000, shown);
                    for (double t : at) {
                        int i = -1;
                        while (i + 1 < shown.size() && shown.get(i + 1) <= t - lag[0]) i++;
                        Bitmap b = i < 0 ? null : r.getFrameAtIndex(i);
                        if (b == null) throw new AssertionError("no picture at the click of " + t);
                        String line = "click at " + Math.round(t) + ": ";
                        boolean bad = false;
                        for (boolean cam : webcam ? new boolean[]{false, true} : new boolean[]{false}) {
                            int w = b.getWidth(), high = b.getHeight();
                            StateWalkFilmHand.Seen s = StateWalkFilmHand.read(!cam ? b : Bitmap.createBitmap(b, Math.round(w * (0.5f - SIZE / 2)),
                                    Math.round(high * (DOWN - SIZE / 2)), Math.round(w * SIZE), Math.round(high * SIZE) - 1));
                            double off = 1e9;
                            for (int c : CLICKS) {
                                double late = Math.floor(c * StateWalkFilmHand.FPS / 1000.0) - s.frame;
                                if (Math.abs(late) < Math.abs(off)) off = late;
                            }
                            line += (cam ? ", the webcam " : "the film ") + s + String.format(Locale.US, ", %.0f ms late", off * 1000 / StateWalkFilmHand.FPS);
                            bad |= s.film != 'A' || Math.abs(off) > slack;
                        }
                        h.look.info(line);
                        if (bad) wrong.append(line).append("; ");
                    }
                } finally { r.release(); }
                if (wrong.length() > 0) throw new AssertionError("against the sound: " + wrong);
            });
            h.end();
        }
    }

    private static FaditorProject project(String name, boolean webcam) throws Exception {
        FaditorProject p = new FaditorProject("TEST " + name);
        Clip a = StateWalkFilmHand.project("films").getTimeline().getClip(0);
        File f = new File(Look.app().getFilesDir(), "TEST_walk_film_A_clicks.mp4");
        if (!f.exists()) {
            File part = new File(f.getPath() + ".part");
            withClicks(new File(a.getSourceUri().getPath()), part);
            if (!part.renameTo(f)) throw new AssertionError("the test's film with clicks was not made");
        }
        Clip film = new Clip(Uri.fromFile(f), StateWalkFilmHand.A_MS);
        film.setOutPointMs(StateWalkFilmHand.A_MS);
        p.getTimeline().addClip(film);
        Transcript t = new Transcript();
        for (long[] c : StateWalkStrikeFreeze.THREE) t.words.add(new TranscriptWord("um", c[0] + 70, c[1] - 50));
        film.addTranscript(new NamedTranscript("words", "vosk", t));
        if (!webcam) return p;
        Clip c = new Clip(film.getSourceUri(), film.getSourceDurationMs());
        c.setOutPointMs(film.getOutPointMs());
        c.setAudioMuted(true);
        c.setLayerId("video");
        c.setOverlayStartMs(0);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, DOWN, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, SIZE, Easing.LINEAR);
        c.setOverlayTransform(place);
        Timeline.linkClips(film, c);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        return p;
    }

    /** The pictures of a film as they are, and a sound beside them: silence, and 6 ms of a high tone at each of {@link #CLICKS}. */
    private static void withClicks(File picture, File out) throws Exception {
        withSound(picture, out, s -> {
            for (int at : CLICKS) if (s >= at / 1000.0 && s < at / 1000.0 + 0.006) return 26000 * Math.sin(2 * Math.PI * 3000 * (s - at / 1000.0));
            return 0;
        });
    }

    /** What is heard at this second of the recording, -32767 to 32767. */
    interface Sound { double at(double second); }

    static void withSound(File picture, File out, Sound heard) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(picture.getPath());
        x.selectTrack(0);
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer m = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            long n = 0, all = RATE * (long) StateWalkFilmHand.A_MS / 1000;
            int film = m.addTrack(x.getTrackFormat(0)), sound = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (boolean fed = false; ; ) {
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    ByteBuffer b = c.getInputBuffer(in);
                    long from = n;
                    for (; b.remaining() >= 2 && n < all; n++) {
                        double v = heard.at(n / (double) RATE);
                        b.put((byte) (int) v).put((byte) ((int) v >> 8));
                    }
                    fed = n >= all;
                    c.queueInputBuffer(in, 0, b.position(), from * 1_000_000 / RATE, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int o = c.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sound = m.addTrack(c.getOutputFormat());
                    m.start();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) m.writeSampleData(sound, c.getOutputBuffer(o), info);
                    c.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            ByteBuffer b = ByteBuffer.allocate(4 << 20);
            for (int size; (size = x.readSampleData(b, 0)) >= 0; x.advance()) {
                info.set(0, size, x.getSampleTime(), (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                m.writeSampleData(film, b, info);
            }
            m.stop();
        } finally {
            c.release();
            m.release();
            x.release();
        }
    }

    /** When the clicks of a film are heard, in ms: each place as loud as a third of the loudest, 200 ms and more after the one before. */
    private static List<Double> clicks(String film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<double[]> loud = new ArrayList<>();                     // time, loudest in that half millisecond
        double top = 0;
        try {
            if (film.startsWith("content:")) x.setDataSource(Look.app(), Uri.parse(film), null);
            else x.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            MediaFormat f = null;
            for (int i = 0; i < x.getTrackCount() && f == null; i++) {
                if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) { f = x.getTrackFormat(i); x.selectTrack(i); }
            }
            if (f == null) throw new AssertionError("the film has no sound");
            MediaCodec c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            try {
                c.configure(f, null, null, 0);
                c.start();
                int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                for (boolean fed = false; ; ) {
                    int in = fed ? -1 : c.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        int size = x.readSampleData(c.getInputBuffer(in), 0);
                        fed = size < 0;
                        c.queueInputBuffer(in, 0, Math.max(0, size), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        x.advance();
                    }
                    int o = c.dequeueOutputBuffer(info, 5000);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        rate = c.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        channels = c.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    } else if (o >= 0) {
                        java.nio.ShortBuffer s = c.getOutputBuffer(o).order(ByteOrder.nativeOrder()).asShortBuffer();
                        int step = rate / 2000, frames = info.size / 2 / channels;
                        for (int i = 0; i < frames; i += step) {
                            double most = 0;
                            for (int k = i; k < Math.min(frames, i + step); k++) most = Math.max(most, Math.abs(s.get(k * channels)));
                            loud.add(new double[]{info.presentationTimeUs / 1000.0 + i * 1000.0 / rate, most});
                            top = Math.max(top, most);
                        }
                        c.releaseOutputBuffer(o, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    }
                }
            } finally { c.release(); }
        } finally { x.release(); }
        List<Double> at = new ArrayList<>();
        double last = -1000;
        for (double[] l : loud) {
            if (top < 1000 || l[1] < top / 3) continue;
            if (l[0] - last > 200) at.add(l[0]);
            last = l[0];
        }
        return at;
    }
}
