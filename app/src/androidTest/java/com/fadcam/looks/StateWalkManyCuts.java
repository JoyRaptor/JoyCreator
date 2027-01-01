package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;

/**
 * STATE walk (STU-joybotcuts): five words taken out of one clip in one go, the first from the clip's beginning and not. Film A is
 * 0-4000, film B 4000-7000; a title, a sound and a bookmark lie late over A, a second title over B. Each stays on the word it was put
 * on, in the preview and in the film, and one Undo brings all back. By hand the words are struck out in the transcript: a jump, so the
 * timeline keeps its length and the film skips them; there film A is 8000 long. By Joybot they are cut out for good, with Studio open; once only one of them, in
 * the middle. There a title also lies over the last three cuts: it begins and ends on its words, as the same cut by hand (Clean) has it. (That cut
 * leaves nothing shorter than a second, or than it was: so this one is long enough to be over a second afterwards.)
 *
 * <p>Each walk exports a film, which takes an emulator minutes, and a class has 15 of them: so four classes walk it.</p>
 */
abstract class StateWalkManyCuts {
    private static final int TITLE = 3000, SOUND = 3200, MARK = 3400, GONE = 1000, OVER = 1050, OVER_END = 2900;
    /** By hand film A is twice as long and its title stands four seconds: played, the picture must have time to catch up with the playhead. */
    private int filmA = StateWalkFilmHand.A_MS, titleEnd = TITLE + 800, NEXT = filmA + 500;

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;
    private String made;
    private boolean over;

    static long[][] cuts(boolean beginning) {
        return new long[][]{beginning ? new long[]{0, 200} : new long[]{300, 500}, {800, 1000}, {1300, 1500}, {1800, 2000}, {2300, 2500}};
    }

    static final long[][] ONE = {{2300, 2500}};

    private static long gone(long[][] cuts) {
        long all = 0;
        for (long[] c : cuts) all += c[1] - c[0];
        return all;
    }

    private MarkerWorkspace.State marks() { return (MarkerWorkspace.State) Look.get(h.a, "markerState"); }

    private long[] places() {
        long[] at = new long[4];
        Look.main(() -> {
            at[0] = h.item("title").getStartMs();
            at[1] = f.timeline().getAudioClips().get(0).getOffsetMs();
            at[2] = marks().points.get(0).timeMs;
            at[3] = h.item("next").getStartMs();
        });
        return at;
    }

    /** All four are {@code gone} ms earlier than they were put; how far each is off its word is told either way. */
    private void onTheirWords(String when, long gone) {
        long[] is = places();
        String told = when + ": off its word by: title " + (is[0] - TITLE + gone) + " ms, sound " + (is[1] - SOUND + gone) + " ms, bookmark "
                + (is[2] - MARK + gone) + " ms, title over the next clip " + (is[3] - NEXT + gone) + " ms";
        h.look.info(told + "; " + f.told());
        for (long off : new long[]{is[0] - TITLE + gone, is[1] - SOUND + gone, is[2] - MARK + gone, is[3] - NEXT + gone}) if (Math.abs(off) > 2) throw new AssertionError(told);
    }

    private static void title(FaditorProject p, String name, String words, int z, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(words, Color.WHITE, 0.5f, 0.72f, 0.12f, 0f);   // between the films' squares and the "1 mark" line, which lies over the picture
        o.setName(name);
        o.setLayerId(name);
        o.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags(name).zIndex = z;
    }

    private static Uri tone() throws Exception {
        File w = new File(Look.app().getFilesDir(), "TEST_walk_many_cuts.wav");
        int rate = 44100, n = rate / 2;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) (6000 * Math.sin(2 * Math.PI * 440 * i / rate)));
        try (FileOutputStream o = new FileOutputStream(w)) { o.write(b.array()); }
        return Uri.fromFile(w);
    }

    /** The film as said above, its words where the cuts are, open in Studio. */
    private void open(String name, boolean beginning) throws Exception {
        FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST walk " + name);
        p.getTimeline().addClip(filmA == StateWalkFilmHand.A_MS ? films.getTimeline().getClip(0) : StateWalkFilmHand.longA(filmA));
        p.getTimeline().addClip(films.getTimeline().getClip(1));
        p.setTrueLayerOrder(true);
        title(p, "title", "WORD", 1, TITLE, titleEnd);
        title(p, "next", "NEXT", 2, NEXT, NEXT + 800);
        if (over) title(p, "over", "OVER", 3, OVER, OVER_END);
        AudioClip s = new AudioClip("tone", tone(), 500);
        s.setOffsetMs(SOUND);
        p.getTimeline().addAudioClip(s, false);
        Transcript t = new Transcript();
        // The editor cuts a struck word from 70 ms before it to 50 ms after it: so these five are cut exactly as Joybot is told to.
        for (long[] c : cuts(beginning)) t.words.add(new TranscriptWord("um", c[0] == 0 ? 0 : c[0] + 70, c[1] - 50));
        t.words.add(new TranscriptWord("word", TITLE, TITLE + 400));
        p.getTimeline().getClip(0).addTranscript(new NamedTranscript("words", "vosk", t));
        h.open(p);
        MarkerWorkspace.State m = marks().copy();
        m.points.add(new MarkerWorkspace.Point("here", MARK, 1));
        Look.call(h.a, "changeMarkerState", m, "TEST marks");
        Look.sleep(1000);
        onTheirWords("as made", 0);
    }

    /** The title over the last cuts, which begins and ends between two of them. */
    private void over(String when, long[][] cuts) {
        long before = 0, all = 0;
        for (long[] c : cuts) { if (c[1] <= OVER) before += c[1] - c[0]; if (c[1] <= OVER_END) all += c[1] - c[0]; }
        long[] is = new long[2];
        Look.main(() -> { is[0] = h.item("over").getStartMs(); is[1] = h.item("over").getEndMs(); });
        String told = when + ": the title over the cut is off its first word by " + (is[0] - OVER + before) + " ms and off its last by " + (is[1] - OVER_END + all) + " ms";
        h.look.info(told);
        if (Math.abs(is[0] - OVER + before) > 2 || Math.abs(is[1] - OVER_END + all) > 2) throw new AssertionError(told);
    }

    final void joybot(String walk, boolean beginning, long[][] cuts) throws Exception {
        final long GONE = gone(cuts);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(walk)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            over = true;
            open(walk, beginning);
            over("as made", new long[0][]);
            Look.sleep(4000);                                        // what came before is saved by the clock
            Bitmap word = f.preview("0-title", 1, TITLE + 200), next = f.preview("0-next", 1, NEXT + 200);
            int before = h.steps();
            StringBuilder ops = new StringBuilder();
            for (long[] c : cuts) {
                ops.append(ops.length() == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"").append(f.timeline().getClip(0).getId())
                        .append("\",\"startMs\":").append(c[0]).append(",\"endMs\":").append(c[1]).append('}');
            }
            AIChatState.liveWriteRequest = walk;
            DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(Idea.Step.of("apply_edit_script", "script",
                    "{\"version\":1,\"description\":\"Take the ums out\",\"operations\":[" + ops + "]}")), "Joybot: \u201Ctake the ums out\u201D", null, null);
            AIChatState.liveWriteRequest = "";
            if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
            for (int i = 0; i < 20 && h.steps() == before; i++) Look.sleep(500);
            Look.sleep(1500);
            h.look.shot("1-cut");
            h.look.step("1-they-are-gone", () -> {
                long all = f.timeline().getTotalDurationMs();
                if (Math.abs(all - (7000 - GONE)) > 2 || h.steps() != before + 1) throw new AssertionError(all + " ms, " + (h.steps() - before) + " steps; " + f.told());
            });
            h.look.step("2-all-on-their-words", () -> onTheirWords("cut by Joybot", GONE));
            h.look.step("2-over-the-cut", () -> over("cut by Joybot", cuts));
            long[] at = {TITLE + 200 - GONE, NEXT + 200 - GONE};
            Bitmap[] seen = f.previews("3-after", 1, at);
            h.look.step("3-the-same-pictures", () -> {
                h.same("the title's word", seen[0], word);
                h.same("the next title's picture", seen[1], next);
            });
            h.look.step("4-the-film-is-the-preview", () -> filmIsThePreview(at, seen));
            h.look.step("4-the-sound-in-the-film", () -> soundStarts(made, SOUND - GONE));
            h.look.step("5-one-undo-one-redo", () -> {
                h.undoTo(before);
                onTheirWords("undone", 0);
                h.redoTo(before + 1);
                onTheirWords("done again", GONE);
                over("done again", cuts);
            });
            Look.sleep(4000);                                        // saved by the clock
            h.leaveAndReopen();
            h.look.step("6-saved-and-opened-again", () -> {
                onTheirWords("opened again", GONE);
                over("opened again", cuts);
            });
            h.end();
        }
    }

    final void byHand(String walk, boolean beginning) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(walk)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            filmA = 8000;
            titleEnd = TITLE + 4000;
            NEXT = filmA + 500;
            open(walk, beginning);
            Bitmap word = f.preview("0-title", 1, TITLE + 200), next = f.preview("0-next", 1, NEXT + 200), mark = f.preview("0-bookmark", 1, MARK);
            f.tapClip(0, 700);
            View tool = h.a.findViewById(R.id.tool_transcript);
            Look.main(() -> tool.requestRectangleOnScreen(new Rect(0, 0, tool.getWidth(), tool.getHeight()), true));
            Look.sleep(900);
            h.look.tap(tool);
            Look.sleep(1500);
            int before = h.steps();
            Object open = Look.get(h.a, "currentTranscript");
            if (open == null) throw new AssertionError("the words did not open");
            Look.call(h.a, "strikeWords", open, Arrays.asList(0, 1, 2, 3, 4));
            Look.sleep(1500);
            h.look.shot("1-struck");
            h.look.step("1-five-are-struck", () -> {
                long skipped = 0;
                for (long[] c : f.timeline().getClip(0).getRemovedSpans()) skipped += c[1] - c[0];
                if (skipped != GONE || h.steps() != before + 1) throw new AssertionError(skipped + " ms struck, " + (h.steps() - before) + " steps");
            });
            h.look.step("2-all-on-their-words", () -> onTheirWords("five struck by hand", 0));
            View[] apply = {null};                                   // it puts the words away, which lie over the picture
            Look.main(() -> apply[0] = Look.first(v -> v.hasOnClickListeners() && Look.says(v, "Apply", true)));
            if (apply[0] == null) throw new AssertionError("the words have no Apply");
            h.press(apply[0]);
            Look.sleep(1500);
            h.look.step("3-the-film-skips-them-and-all-keep-their-words", () -> {
                String film = made = h.export();
                long is = StateWalkMaskHand.length(film);
                h.look.info("the film is " + is + " ms");
                long due = filmA + StateWalkFilmHand.B_MS - GONE;
                if (Math.abs(is - due) > 150) throw new AssertionError("the film is " + is + " ms, not " + due);
                h.same("the title's word in the film", bare(frame(film, "3-title", TITLE + 200 - GONE)), bare(word));
                h.same("the next title's picture in the film", bare(frame(film, "3-next", NEXT + 200 - GONE)), bare(next));
                // The film has no bookmarks: what is asked is that its moment is still the same picture there.
                h.same("the bookmark's moment in the film", bare(frame(film, "3-bookmark", MARK - GONE)), bare(mark));
            });
            h.look.step("3-the-sound-in-the-film", () -> soundStarts(made, SOUND - GONE));
            h.look.step("3-playing", () -> playing(word));
            f.tapClip(0, 2700);
            h.look.step("4-one-undo", () -> {
                h.undoTo(before);
                onTheirWords("undone", 0);
                Clip a = f.timeline().getClip(0);
                if (a.hasRemovedSpans()) throw new AssertionError(a.getRemovedSpans().size() + " words still out");
            });
            h.end();
        }
    }

    /** The first loud moment of the finished film is the tone's start: film A and B have no sound of their own. */
    private void soundStarts(String film, long due) throws Exception {
        if (film == null) throw new AssertionError("there is no film");
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        try {
            if (film.startsWith("content:")) x.setDataSource(Look.app(), Uri.parse(film), null);
            else x.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            MediaFormat is = null;
            for (int i = 0; i < x.getTrackCount() && is == null; i++) {
                if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) { is = x.getTrackFormat(i); x.selectTrack(i); }
            }
            if (is == null) throw new AssertionError("the film has no sound");
            c = MediaCodec.createDecoderByType(is.getString(MediaFormat.KEY_MIME));
            c.configure(is, null, null, 0);
            c.start();
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            boolean fed = false;
            long first = -1;
            for (long until = System.currentTimeMillis() + 60_000; first < 0; ) {
                if (System.currentTimeMillis() > until) throw new AssertionError("the film's sound took too long to read");
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    fed = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int o = c.dequeueOutputBuffer(b, 5000);
                if (o < 0) continue;
                MediaFormat now = c.getOutputFormat();
                int rate = now.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = now.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                java.nio.ByteBuffer raw = c.getOutputBuffer(o);
                raw.position(b.offset).limit(b.offset + b.size);
                java.nio.ShortBuffer s = raw.slice().order(ByteOrder.nativeOrder()).asShortBuffer();
                for (int i = 0; i < s.remaining() && first < 0; i++) if (Math.abs(s.get(i)) > 2000) first = (b.presentationTimeUs + 1_000_000L * (i / ch) / rate) / 1000;
                c.releaseOutputBuffer(o, false);
                if ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
            h.look.info("the sound starts in the film at " + first + " ms, due " + due + ": " + (first < 0 ? "never" : (first - due) + " ms off"));
            if (first < 0 || Math.abs(first - due) > 60) throw new AssertionError("the sound starts in the film at " + first + " ms, its word at " + due);
        } finally {
            if (c != null) c.release();
            x.release();
        }
    }

    /** White letters where the titles stand. */
    private static int letters(Bitmap b) {
        int n = 0;
        for (int y = b.getHeight() * 2 / 3; y < b.getHeight() * CLEAR / 100; y += 2) for (int x = 0; x < b.getWidth(); x += 2) {
            int p = b.getPixel(x, y);
            if (Color.red(p) > 200 && Color.green(p) > 200 && Color.blue(p) > 200) n++;
        }
        return n;
    }

    /** Played over the five jumps: the title is up when film A shows its word and not before, and the playhead is where the picture is. */
    private void playing(Bitmap word) throws Exception {
        int due = letters(word), on = 0, before = 0, late = 0;
        long behind = 0, behindUnder = 0;
        if (due < 50) throw new AssertionError("NOTHING PROVEN: only " + due + " white points in the title's own picture");
        StringBuilder wrong = new StringBuilder();
        for (int go = 0; go < 6 && (on < 2 || before < 2); go++) {
            // Each look costs an emulator half a second, in which its film falls further behind: so once enough is seen before the title,
            // it plays over the last jump unwatched and is then looked at once in a while.
            boolean seldom = before >= 2;
            h.letGo();
            h.playhead(go % 2 == 0 ? 0 : 2100);
            Look.sleep(1500);
            View play = h.a.findViewById(R.id.btn_play_pause);
            Look.main(play::performClick);
            try {
                for (int i = 0; i < 150 && seldom && head() < TITLE + 1000; i++) Look.sleep(100);
                for (int i = 0; i < 80; i++) {
                    if (seldom && i > 0) Look.sleep(900);
                    long head = head();
                    if (head > filmA - 50) break;
                    Bitmap b = h.glance();
                    long after = head();
                    StateWalkFilmHand.Seen s = StateWalkFilmHand.read(b);
                    if (s.film != 'A') continue;
                    long ms = Math.round(s.frame * 1000 / StateWalkFilmHand.FPS);
                    boolean up = letters(b) > due / 2, should = ms >= TITLE && ms < titleEnd;
                    h.look.info("playing: film A at " + ms + " ms, the playhead " + head + " to " + after + ", the title is " + (up ? "up" : "not up"));
                    behind = Math.max(behind, head - ms);
                    if (head >= TITLE + 2500) behindUnder = Math.max(behindUnder, head - ms);
                    if (Math.abs(ms - TITLE) < 120 || ms > titleEnd - 120) continue;   // a picture on the edge says nothing
                    // After each jump an emulator shows the old picture for a second or more while it looks for the new one: that is the
                    // machine, and says nothing about the title. How long a phone stands there is for a phone to tell.
                    if (ms < head - 250 || ms > after + 250) { late++; continue; }
                    if (should) on++; else before++;
                    if (up != should) wrong.append("film A at ").append(ms).append(" ms: the title is ").append(up ? "up; " : "not up; ");
                }
            } finally {
                Look.main(() -> { if (((com.fadcam.ui.faditor.player.FaditorPlayerManager) Look.get(h.a, "playerManager")).isPlaying()) play.performClick(); });
            }
        }
        h.look.info("playing: " + before + " pictures before the title, " + on + " under it, " + late + " stood still and were left out; the film's picture was up to "
                + behind + " ms behind the playhead, and from three seconds after the last jump on up to " + behindUnder + " ms");
        if (wrong.length() > 0) throw new AssertionError(wrong.toString());
        if (on < 2 || before < 2) throw new AssertionError("NOTHING PROVEN: seen " + before + " times before the title and " + on + " times under it");
    }

    /** The "1 mark" line covers the picture from here down, in hundredths of its height. */
    private static final int CLEAR = 76;

    /** A picture without what Studio draws over the preview, which no film has: the "1 mark" line below and the sound meter at the right. */
    private static Bitmap bare(Bitmap of) {
        Bitmap b = of.copy(Bitmap.Config.ARGB_8888, true);
        int w = b.getWidth(), h = b.getHeight();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (y >= h * CLEAR / 100 || x >= w * 94 / 100 && y < h * 14 / 100) b.setPixel(x, y, Color.BLACK);
        return b;
    }

    /** The film Joybot's cuts make is the paused preview at these moments, and as long as the project. */
    private void filmIsThePreview(long[] at, Bitmap[] seen) throws Exception {
        made = h.export();
        long is = StateWalkMaskHand.length(made), want = f.timeline().getTotalDurationMs();
        h.look.info("the film is " + is + " ms, the project " + want);
        if (Math.abs(is - want) > 150) throw new AssertionError("the film is " + is + " ms long, the project " + want);
        for (int i = 0; i < at.length; i++) h.same("the film at " + at[i] + " against the preview", bare(frame(made, "4", at[i])), bare(seen[i]));
    }

    private long head() {
        long[] at = {0};
        Look.main(() -> at[0] = f.strip().getPlayheadPositionMs());
        return at[0];
    }

    private Bitmap frame(String film, String name, long at) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap b = r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("no frame at " + at);
            Bitmap s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
            h.save(s, name + "-film-" + at);
            return s;
        } finally { r.release(); }
    }
}