import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sound.Seams;
import com.fadcam.ui.faditor.sound.StretchCut;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** W1-P014: a 20 minute talk in hundreds of pieces holds and saves its words and its drawn wave once, not once for each. */
public class LongTalkTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else fails++;
        System.out.println((ok ? "  ok " : "FAIL ") + what);
    }

    static int lists(FaditorProject p) {
        Map<Object, Object> m = new IdentityHashMap<>();
        for (AudioClip a : p.getTimeline().getAudioClips()) for (NamedTranscript n : a.getTranscripts()) m.put(n.transcript, n);
        return m.size();
    }

    static int waves(FaditorProject p) {
        Map<Object, Object> m = new IdentityHashMap<>();
        for (AudioClip a : p.getTimeline().getAudioClips()) m.put(a.getWaveform(), a);
        return m.containsKey(null) ? -1 : m.size();
    }

    static List<AudioClip> sounds(FaditorProject p) { return p.getTimeline().getAudioClips(); }

    public static void main(String[] args) throws Exception {
        final File root = new File(System.getProperty("java.io.tmpdir"), "longtalk-test");
        root.mkdirs();
        ProjectStorage ps = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });
        int words = 3000, cuts = 300;
        AudioClip v = new AudioClip(android.net.Uri.parse("file:///talk.m4a"), 1_200_000);
        Transcript t = new Transcript();
        for (int i = 0; i < words; i++) t.words.add(new TranscriptWord("word" + i, i * 400L, i * 400L + 300));
        v.addTranscript(new NamedTranscript("One", "vosk", t));
        int[] wave = new int[60_000];
        for (int i = 0; i < wave.length; i++) wave[i] = i * 7 % 256;
        v.setWaveform(wave);
        v.setLayerId("v");
        FaditorProject p = new FaditorProject("long");
        Timeline tl = p.getTimeline();
        tl.addAudioClip(v, false);
        int whole = ps.toJson(p).length();
        List<long[]> gaps = new ArrayList<>();
        for (int i = 0; i < cuts; i++) gaps.add(new long[]{i * 4000L + 2000, i * 4000L + 2500});
        StretchCut c = StretchCut.cut(tl, v, gaps, Collections.<AudioClip>emptyList());
        check(sounds(p).size() == cuts + 1, "pieces: " + sounds(p).size());
        check(lists(p) == 1, "one list of words in memory: " + lists(p));
        String cut = "";
        try { cut = ps.toJson(p); } catch (OutOfMemoryError e) { check(false, "OUT OF MEMORY saving the cut talk"); }
        long each = cut.isEmpty() ? -1 : (cut.length() - whole) / cuts;
        check(each >= 0 && each < 3000, "whole " + whole + " letters, cut " + cut.length() + ": " + each + " more for each piece");
        if (cut.isEmpty() || each > 10_000) { System.out.println(passes + " passed, " + fails + " FAILED"); System.exit(1); }

        // Opened again.
        FaditorProject q = ps.fromJson(cut);
        check(sounds(q).size() == cuts + 1 && lists(q) == 1 && waves(q) == 1, "opened again: words " + lists(q) + ", waves " + waves(q));
        boolean same = true;
        for (AudioClip a : sounds(q)) {
            same &= a.getTranscript() != null && a.getTranscript().words.size() == words && java.util.Arrays.equals(a.getWaveform(), wave);
        }
        check(same, "every piece has all its words and its wave");
        String again = ps.toJson(q);
        // Loading gives each piece its (switched off) caption settings, some 300 letters; nothing more, and no more the next time.
        check((again.length() - cut.length()) / cuts < 400 && ps.toJson(ps.fromJson(again)).length() == again.length(),
                "saved again it is as small: " + again.length());

        // Saved by an older build: every piece with its own.
        JsonObject o = JsonParser.parseString(cut).getAsJsonObject();
        com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.expand(o);
        JsonArray arr = o.getAsJsonObject("timeline").getAsJsonArray("audioClips");
        while (arr.size() > 12) arr.remove(arr.size() - 1);
        for (int i = 1; i < 12; i++) {
            arr.get(i).getAsJsonObject().remove("waveformOf");
            arr.get(i).getAsJsonObject().add("waveform", arr.get(0).getAsJsonObject().get("waveform"));
        }
        JsonObject own = JsonParser.parseString(o.toString()).getAsJsonObject();   // now each has a copy of its own
        own.getAsJsonObject("timeline").getAsJsonArray("audioClips").get(5).getAsJsonObject().getAsJsonArray("transcripts").get(0)
                .getAsJsonObject().getAsJsonArray("words").get(77).getAsJsonObject().addProperty("x", true);
        FaditorProject old = ps.fromJson(own.toString());
        check(sounds(old).size() == 12 && waves(old) == 1, "an older save: one wave");
        check(lists(old) == 2, "and one list of words, and the one struck by itself: " + lists(old));
        check(sounds(old).get(5).getTranscript().words.get(77).struck && !sounds(old).get(4).getTranscript().words.get(77).struck,
                "a word struck in one piece alone stays so");

        // Put back beside the changed piece, and undone: the left piece's words are as they were.
        Seams.Seam seam = null;
        for (Seams.Seam s : Seams.of(sounds(old), null)) if (s.right == sounds(old).get(5)) seam = s;
        StretchCut back = StretchCut.back(old.getTimeline(), seam);
        int right = (int) (seam.right.getInPointMs() / 400) + 1;
        check(right < words && back.next != null, "put back");
        back.undo();
        check(!sounds(old).get(4).getTranscript().words.get(77).struck, "undone, the left piece's words are its own");
        check(lists(old) == 2, "and no list was added: " + lists(old));

        // One Undo in the same visit.
        c.undo();
        check(sounds(p).size() == 1 && sounds(p).get(0) == v && v.getTranscript() == t, "Undo: the talk it was");
        System.out.println(fails == 0 ? passes + " passed" : passes + " passed, " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
