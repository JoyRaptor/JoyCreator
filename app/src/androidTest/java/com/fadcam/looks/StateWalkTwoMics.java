package com.fadcam.looks;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-botlanes): a talk of two people, each with a microphone, and music under it. Joybot takes five short stretches out of
 * the film. The second microphone must lose the same five, so that what it heard is still heard with the picture it belongs to; the music
 * plays on whole. Each microphone is silence with a click at known moments, so "in step" is a number: where a click is, against where
 * the film's own moment went. Asked of the timeline, which the preview plays from, and of the exported film's sound.
 */
abstract class StateWalkTwoMics {
    /** In film A's own file. */
    static final long[][] CUTS = {{300, 500}, {800, 1000}, {1300, 1500}, {1800, 2000}, {2300, 2500}};
    private static final int RATE = 44100;

    /** A microphone of the walk; its clicks are moments of the film as it was, counted in the recording's own time. */
    static final class Mic {
        final String name;
        final long from, to;
        final int[] clicks;
        final float speed;
        final boolean muted;

        /** @param from,to where it lies, in the film's recorded time */
        Mic(String name, long from, long to, float speed, boolean muted, int... clicks) {
            this.name = name;
            this.from = from;
            this.to = to;
            this.speed = speed;
            this.muted = muted;
            this.clicks = clicks;
        }
    }

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private static Uri wav(String name, long ms, int[] clicks, long from, boolean music) throws Exception {
        File w = new File(Look.app().getFilesDir(), "TEST_walk_mics_" + name + ".wav");
        int n = (int) (RATE * ms / 1000);
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) {
            double v = music ? 2500 * Math.sin(2 * Math.PI * 300 * i / RATE) : 0;
            for (int c : clicks) {
                double since = i / (double) RATE - (c - from) / 1000.0;
                if (since >= 0 && since < 0.03) v = 26000 * Math.sin(2 * Math.PI * 3000 * since);
            }
            b.putShort((short) v);
        }
        try (FileOutputStream o = new FileOutputStream(w)) { o.write(b.array()); }
        return Uri.fromFile(w);
    }

    private static long before(double ms) {
        long gone = 0;
        for (long[] c : CUTS) if (c[1] <= ms) gone += c[1] - c[0];
        return gone;
    }

    private List<AudioClip> lane(String name) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : f.timeline().getAudioClips()) if (name.equals(a.getLayerId())) out.add(a);
        return out;
    }

    /** Where each click of a microphone is on the timeline now, against where its moment of the film is. */
    private void inStep(String when, Mic m, boolean cut) {
        StringBuilder told = new StringBuilder(when + ", " + m.name + " in " + lane(m.name).size() + " pieces:"), wrong = new StringBuilder();
        for (int c : m.clicks) {
            double due = (c - (cut ? before(c) : 0)) / (double) m.speed;
            List<Double> at = new ArrayList<>();
            for (AudioClip a : lane(m.name)) {
                long in = c - m.from;
                if (in >= a.getInPointMs() && in < a.getOutPointMs()) at.add(a.getOffsetMs() + (in - a.getInPointMs()) / (double) a.getSpeed());
            }
            String line = " click of " + c + " due " + Math.round(due) + (at.size() == 1 ? ", " + Math.round(at.get(0) - due) + " ms off;" : ", is at " + at + ";");
            told.append(line);
            if (at.size() != 1 || Math.abs(at.get(0) - due) > 5) wrong.append(line);
        }
        h.look.info(told.toString());
        if (wrong.length() > 0) throw new AssertionError(when + ", " + m.name + ":" + wrong);
    }

    private void music(String when, long ms) {
        List<AudioClip> is = lane("music");
        String told = when + ": the music is in " + is.size() + " pieces" + (is.isEmpty() ? "" : ", from " + is.get(0).getOffsetMs() + " to " + is.get(0).getEndOnTimelineMs());
        h.look.info(told);
        if (is.size() != 1 || is.get(0).getOffsetMs() != 0 || is.get(0).getEndOnTimelineMs() != ms) throw new AssertionError(told);
    }

    private void each(String step, String when, boolean cut, long music, Mic[] mics) {
        for (Mic m : mics) h.look.step(step + "-" + m.name, () -> inStep(when, m, cut));
        if (music > 0) h.look.step(step + "-music", () -> music(when, music));
    }

    /** @param music how long the music is, 0 for none */
    final void walk(String walk, float speed, long music, Mic... mics) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(walk)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST " + walk);
            p.getTimeline().addClip(films.getTimeline().getClip(0));
            p.getTimeline().addClip(films.getTimeline().getClip(1));
            p.getTimeline().getClip(0).setSpeedMultiplier(speed);
            p.setTrueLayerOrder(true);
            for (Mic m : mics) {
                AudioClip a = new AudioClip(m.name, wav(walk + m.name, m.to - m.from, m.clicks, m.from, false), m.to - m.from);
                a.setLayerId(m.name);
                a.setSpeed(m.speed);
                a.setOffsetMs(Math.round(m.from / m.speed));
                a.setMuted(m.muted);
                p.getTimeline().addAudioClip(a, false);
            }
            if (music > 0) {
                AudioClip a = new AudioClip("music", wav(walk + "music", music, new int[0], 0, true), music);
                a.setLayerId("music");
                p.getTimeline().addAudioClip(a, false);
            }
            h.open(p);
            Look.sleep(4000);
            for (Mic m : mics) inStep("NOTHING PROVEN unless in step as made", m, false);
            int before = h.steps();
            StringBuilder ops = new StringBuilder();
            Clip film = f.timeline().getClip(0);
            for (long[] c : CUTS) {
                ops.append(ops.length() == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"").append(film.getId())
                        .append("\",\"startMs\":").append(c[0]).append(",\"endMs\":").append(c[1]).append('}');
            }
            AIChatState.liveWriteRequest = walk;
            DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(Idea.Step.of("apply_edit_script", "script",
                    "{\"version\":1,\"description\":\"Take these words out\",\"operations\":[" + ops + "]}")), "Joybot: cut", null, null);
            AIChatState.liveWriteRequest = "";
            if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
            h.look.info("he says: " + r.details);
            for (int i = 0; i < 20 && h.steps() == before; i++) Look.sleep(500);
            Look.sleep(1500);
            h.look.shot("1-cut");
            h.look.step("1-the-film-is-cut", () -> {
                long is = Math.round(f.length()), due = Math.round(3000 / speed) + StateWalkFilmHand.B_MS;
                if (Math.abs(is - due) > 6 || h.steps() != before + 1) throw new AssertionError("the film is " + is + " ms, not " + due + "; " + (h.steps() - before) + " steps");
            });
            each("2-cut", "cut by him", true, music, mics);
            h.look.step("3-the-film", () -> heard(h.export(), mics));
            h.look.step("4-one-undo", () -> {
                h.undoTo(before);
                for (Mic m : mics) {
                    inStep("undone", m, false);
                    if (lane(m.name).size() != 1) throw new AssertionError("undone, " + m.name + " is still in " + lane(m.name).size() + " pieces");
                }
                if (music > 0) music("undone", music);
                h.redoTo(before + 1);
            });
            Look.sleep(4000);                                        // saved by the clock
            h.leaveAndReopen();
            each("5-opened-again", "opened again", true, music, mics);
            h.end();
        }
    }

    /** The exported film's clicks are those of the microphones that are not muted, each at its moment of the film. */
    private void heard(String film, Mic[] mics) throws Exception {
        List<Double> due = new ArrayList<>();
        for (Mic m : mics) if (!m.muted) for (int c : m.clicks) due.add((c - before(c)) / (double) m.speed);
        Collections.sort(due);
        List<Double> at = clicks(film);
        StringBuilder told = new StringBuilder();
        boolean bad = at.size() != due.size();
        for (int i = 0; i < Math.min(at.size(), due.size()); i++) {
            told.append(Math.round(at.get(i) - due.get(i))).append(' ');
            bad |= Math.abs(at.get(i) - due.get(i)) > 30;
        }
        String line = "the film's clicks at " + at + ", due " + due + ", ms off: " + told;
        h.look.info(line);
        if (bad) throw new AssertionError(line);
    }

    /** When the clicks of a film are heard, in ms: each place as loud as a third of the loudest, 150 ms and more after the one before. */
    private static List<Double> clicks(String film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<double[]> loud = new ArrayList<>();
        double top = 0;
        try {
            if (film.startsWith("content:")) x.setDataSource(Look.app(), Uri.parse(film), null);
            else x.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            MediaFormat is = null;
            for (int i = 0; i < x.getTrackCount() && is == null; i++) {
                if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) { is = x.getTrackFormat(i); x.selectTrack(i); }
            }
            if (is == null) throw new AssertionError("the film has no sound");
            MediaCodec c = MediaCodec.createDecoderByType(is.getString(MediaFormat.KEY_MIME));
            try {
                c.configure(is, null, null, 0);
                c.start();
                int rate = is.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = is.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
                long until = System.currentTimeMillis() + 90_000;
                for (boolean fed = false; ; ) {
                    if (System.currentTimeMillis() > until) throw new AssertionError("the film's sound took too long to read");
                    int in = fed ? -1 : c.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        int n = x.readSampleData(c.getInputBuffer(in), 0);
                        fed = n < 0;
                        c.queueInputBuffer(in, 0, Math.max(0, n), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        x.advance();
                    }
                    int o = c.dequeueOutputBuffer(b, 5000);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        rate = c.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        ch = c.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    if (o < 0) continue;
                    java.nio.ShortBuffer s = c.getOutputBuffer(o).order(ByteOrder.nativeOrder()).asShortBuffer();
                    int step = rate / 1000, frames = b.size / 2 / ch;
                    for (int i = 0; i < frames; i += step) {
                        double most = 0;
                        for (int k = i; k < Math.min(frames, i + step); k++) most = Math.max(most, Math.abs(s.get(k * ch)));
                        loud.add(new double[]{b.presentationTimeUs / 1000.0 + i * 1000.0 / rate, most});
                        top = Math.max(top, most);
                    }
                    c.releaseOutputBuffer(o, false);
                    if ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            } finally { c.release(); }
        } finally { x.release(); }
        List<Double> at = new ArrayList<>();
        double last = -1000;
        for (double[] l : loud) {
            if (top < 6000 || l[1] < top / 3) continue;              // louder than the music alone
            if (l[0] - last > 150) at.add(l[0]);
            last = l[0];
        }
        return at;
    }
}
