package com.fadcam.looks;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AIToolExecutor;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-botlanes): Joybot takes ums and quiet places out on his own judgement, and a guest has a microphone too. The film's
 * voice is a tone, a quarter of it reaches the guest's microphone; where the guest talks over an um, or in the film's quiet place, it
 * stays, and he says for whose sake. All else goes.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTalkOverTest {
    private static final int RATE = 44100;
    /** Of film A: the ums, each 80 ms long, its voice, and when the guest talks by themself. */
    private static final int[] UMS = {370, 870, 1370, 1870, 2370};
    private static final double VOICE_FROM = 0.1, VOICE_TO = 2.9, OWN_FROM = 4.3, OWN_TO = 6.0;

    /** @param from,to when the guest talks over the film, in seconds; none when equal */
    private void walk(String name, String tool, double from, double to, int cuts, int left) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(name)) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST " + name);
            File voice = new File(Look.app().getFilesDir(), "TEST_walk_film_A_voice.mp4");
            StateWalkLateSound.withSound(new File(films.getTimeline().getClip(0).getSourceUri().getPath()), voice,
                    s -> s >= VOICE_FROM && s < VOICE_TO ? 20000 * Math.sin(2 * Math.PI * 300 * s) : 0);
            Clip film = new Clip(Uri.fromFile(voice), StateWalkFilmHand.A_MS);
            film.setOutPointMs(StateWalkFilmHand.A_MS);
            film.addTranscript(ums(UMS));
            p.getTimeline().addClip(film);
            p.getTimeline().addClip(films.getTimeline().getClip(1));
            AudioClip guest = new AudioClip("guest", wav(name, 6500, s -> {
                boolean talks = s >= from && s < to || s >= OWN_FROM && s < OWN_TO;
                return (talks ? 20000 * Math.sin(2 * Math.PI * 500 * s) : 0) + (s >= VOICE_FROM && s < VOICE_TO ? 5000 * Math.sin(2 * Math.PI * 300 * s) : 0);
            }), 6500);
            guest.setLabel("guest");
            guest.setLayerId("guest");
            p.getTimeline().addAudioClip(guest, false);
            h.open(p);
            Look.sleep(3000);
            int before = h.steps();
            double was = f.length();
            AIChatState.liveWriteRequest = name;
            DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(),
                    Collections.singletonList(Idea.Step.of(tool, "clipId", f.timeline().getClip(0).getId())), "Joybot: cut", null, null);
            AIChatState.liveWriteRequest = "";
            h.look.info("he says: " + r.details + " / " + r.error);
            for (int i = 0; i < 20 && cuts > 0 && h.steps() == before; i++) Look.sleep(500);
            Look.sleep(1500);
            h.look.shot("1-cut");
            h.look.step("2-what-went", () -> {
                List<long[]> gone = f.timeline().getClip(0).getRemovedSpans();
                StringBuilder told = new StringBuilder("gone:");
                boolean over = false;
                for (long[] g : gone) {
                    told.append(' ').append(g[0]).append('-').append(g[1]);
                    over |= g[0] < to * 1000 - 20 && g[1] > from * 1000 + 20;
                }
                h.look.info(told.toString());
                if (gone.size() != cuts) throw new AssertionError(told + ", not " + cuts);
                if (over) throw new AssertionError(told + ", and the guest talks from " + from + " to " + to + " s");
            });
            h.look.step("3-he-says-so", () -> {
                String said = String.valueOf(r.details);
                if (r.error != null) throw new AssertionError(r.error);
                if (left == 0 ? said.contains("Left ") : !said.contains("Left " + left + " in") || !said.contains("guest")) throw new AssertionError(said);
            });
            if (cuts > 0) {
                double is = f.length();
                h.look.step("4-the-film", () -> {
                    MediaMetadataRetriever m = new MediaMetadataRetriever();
                    try {
                        String out = h.export();
                        if (out.startsWith("content:")) m.setDataSource(Look.app(), Uri.parse(out));
                        else m.setDataSource(out.startsWith("file:") ? Uri.parse(out).getPath() : out);
                        long ms = Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        h.look.info("the film was " + Math.round(was) + " ms, is " + Math.round(is) + "; exported " + ms);
                        if (is > was - 50 || Math.abs(ms - is) > 80) throw new AssertionError("the film was " + was + " ms, is " + is + "; exported " + ms);
                    } finally { m.release(); }
                });
                h.look.step("5-one-undo", () -> {
                    h.undoTo(before);
                    if (!f.timeline().getClip(0).getRemovedSpans().isEmpty()) throw new AssertionError("some are still cut");
                });
            }
            h.end();
        }
    }

    @Test public void theRoomHearsTheUms() throws Exception { walk("walk-talk-room", "cut_all_fillers", 0, 0, 5, 0); }

    @Test public void theGuestTalksOverOne() throws Exception { walk("walk-talk-over", "cut_all_fillers", 1.2, 1.6, 4, 1); }

    @Test public void theFilmsQuietPlaceGoes() throws Exception { walk("walk-talk-quiet", "remove_silence", 0, 0, 1, 0); }

    @Test public void theGuestTalksInTheQuietPlace() throws Exception { walk("walk-talk-in-quiet", "remove_silence", 2.95, 3.95, 0, 1); }

    /** What a person waits for: an um cut out of a talk this long, with one other microphone. Nothing to see, so no screen. */
    @Test public void tenMinutes() throws Exception { waits(10); }

    @Test public void fiftyFourMinutes() throws Exception { waits(54); }

    private static void waits(int minutes) throws Exception {
        File ten = new File(Look.app().getFilesDir(), "TEST_walk_talk_ten.m4a"), film = new File(Look.app().getFilesDir(), "TEST_walk_talk_film.m4a"),
                mic = new File(Look.app().getFilesDir(), "TEST_walk_talk_mic.m4a");
        ProjectStorage st = new ProjectStorage(Look.app());
        FaditorProject p = new FaditorProject("TEST walk-talk-time");
        try {
            StateWalkTwoMicsCasesTest.tenMinutes(ten);
            long ms = minutes * 60_000L;
            again(ten, film, ms);
            again(ten, mic, ms);
            Clip c = new Clip(Uri.fromFile(film), ms);
            c.setOutPointMs(ms);
            int[] ums = new int[minutes * 5];
            for (int i = 0; i < ums.length; i++) ums[i] = i * 12_000 + 400;   // the tone is on in every even second
            c.addTranscript(ums(ums));
            p.getTimeline().addClip(c);
            AudioClip a = new AudioClip("guest", Uri.fromFile(mic), ms);
            a.setLayerId("guest");
            p.getTimeline().addAudioClip(a, false);
            st.save(p);
            for (String tool : new String[]{"cut_all_fillers", "remove_silence"}) {
                long from = System.currentTimeMillis();
                String said = new AIToolExecutor(Look.app(), p.getId(), null).executeTool(tool, new JSONObject().put("clipId", c.getId()));
                Log.i("OwedLook", "INFO  walk-talk-time: " + tool + " on " + minutes + " minutes with one other microphone: " + (System.currentTimeMillis() - from) + " ms; " + said);
                if (!said.startsWith("Cut ")) throw new AssertionError(tool + ", " + minutes + " minutes: " + said);
            }
        } finally {
            st.delete(p.getId());
            ten.delete();
            film.delete();
            mic.delete();
        }
    }

    /** The same recording again and again until it is this long; not encoded anew. */
    private static void again(File ten, File out, long ms) throws Exception {
        MediaMuxer m = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1;
        ByteBuffer b = ByteBuffer.allocate(1 << 16);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (long at = 0; at < ms; at += 600_000) {
            MediaExtractor x = new MediaExtractor();
            try {
                x.setDataSource(ten.getPath());
                x.selectTrack(0);
                if (track < 0) {
                    track = m.addTrack(x.getTrackFormat(0));
                    m.start();
                }
                for (int size; (size = x.readSampleData(b, 0)) >= 0; x.advance()) {
                    long t = x.getSampleTime();
                    if (t >= 600_000_000L - 25_000 || at * 1000 + t >= ms * 1000) break;
                    info.set(0, size, at * 1000 + t, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    m.writeSampleData(track, b, info);
                }
            } finally { x.release(); }
        }
        m.stop();
        m.release();
    }

    private static NamedTranscript ums(int... at) {
        Transcript t = new Transcript();
        for (int ms : at) t.words.add(new TranscriptWord("um", ms, ms + 80));
        return new NamedTranscript("words", "vosk", t);
    }

    private static Uri wav(String name, long ms, StateWalkLateSound.Sound s) throws Exception {
        File w = new File(Look.app().getFilesDir(), "TEST_" + name + ".wav");
        int n = (int) (RATE * ms / 1000);
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) s.at(i / (double) RATE));
        try (FileOutputStream o = new FileOutputStream(w)) { o.write(b.array()); }
        return Uri.fromFile(w);
    }
}
