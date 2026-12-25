import com.fadcam.ui.faditor.export.StemPlan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * W1-P020 first slice, "Export stems" (2026-12-09): one sound file per sound lane plus one for the film's own
 * sound (spine clips + picture-in-picture sound), each the whole timeline long, so they line up in any audio
 * program and add back up to the normal mix.
 *
 * <p>Part one runs the real {@link StemPlan} (pure Java): which stems a project gets, their file names, and which
 * parts of the mix each stem keeps. Part two is source checks that the export dialog, the export service and the
 * audio-only composition are wired to it.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-stems.sh}
 */
public class StemsTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** The body of the first method whose declaration contains {@code decl}, braces balanced. */
    static String body(String src, String decl) {
        int at = src.indexOf(decl);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    static List<String> names(List<StemPlan.Stem> stems) {
        List<String> out = new ArrayList<>();
        for (StemPlan.Stem s : stems) out.add(s.fileName);
        return out;
    }

    static List<String> keys(List<StemPlan.Stem> stems) {
        List<String> out = new ArrayList<>();
        for (StemPlan.Stem s : stems) out.add(s.key);
        return out;
    }

    public static void main(String[] args) {
        // ── The plan ──
        List<StemPlan.Lane> lanes = Arrays.asList(
                new StemPlan.Lane("audio", "Audio", true),   // the default lane, default name
                new StemPlan.Lane("l2", "Music", true),
                new StemPlan.Lane("l3", "Voice", false),     // muted (or empty): left out, as in the mix
                new StemPlan.Lane("l4", "Music", true),      // same name twice: the files must not collide
                new StemPlan.Lane("l5", "  ", true));        // blank name
        List<StemPlan.Stem> stems = StemPlan.create("Trip", true, lanes);
        check(names(stems).equals(Arrays.asList("Trip - Film sound", "Trip - Lane 1", "Trip - Music",
                "Trip - Music 2", "Trip - Lane 5")), "file names, got " + names(stems));
        check(keys(stems).equals(Arrays.asList(StemPlan.FILM, "audio", "l2", "l4", "l5")),
                "stem keys, got " + keys(stems));

        List<StemPlan.Stem> noFilm = StemPlan.create("Trip", false, lanes);
        check(!keys(noFilm).contains(StemPlan.FILM), "no spine and no picture-in-picture: no film stem");
        check(noFilm.size() == 4, "audio-first project still gets its lanes, got " + noFilm.size());

        check(StemPlan.create("Trip", true, Arrays.asList(new StemPlan.Lane("l3", "Voice", false))).isEmpty(),
                "no audible sound lane: nothing to stem (the tick box is not offered)");
        check(StemPlan.create("Trip", true, new ArrayList<>()).isEmpty(), "no sound lanes at all: nothing");

        check(names(StemPlan.create("A/B:C?", false, Arrays.asList(new StemPlan.Lane("x", "Dr*ms", true))))
                .equals(Arrays.asList("ABC - Drms")), "file-name characters stripped");
        check(names(StemPlan.create("  ", false, Arrays.asList(new StemPlan.Lane("x", "Drums", true))))
                .equals(Arrays.asList("Export - Drums")), "blank project name falls back");
        check(names(StemPlan.create("T", true, Arrays.asList(new StemPlan.Lane("x", "Film sound", true))))
                .equals(Arrays.asList("T - Film sound", "T - Film sound 2")), "a lane named like the film stem");

        // Which parts of the mix a stem keeps (null = the normal mix, everything).
        check(StemPlan.takesFilm(null) && StemPlan.takesFilm(StemPlan.FILM) && !StemPlan.takesFilm("l2"),
                "takesFilm");
        check(StemPlan.takesLane(null, "l2") && StemPlan.takesLane("l2", "l2")
                && !StemPlan.takesLane("l2", "audio") && !StemPlan.takesLane(StemPlan.FILM, "l2"), "takesLane");

        // ── Wiring ──
        String em = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        // The stem-taking overload builds the mix; the one-argument form reads the stem off the
        // project's export settings (W1-P020 groups: the sub-mix pass calls the overload directly).
        String comp = body(em, "@Nullable final String stem, long stemLengthMsIn)");
        String compEntry = body(em, "private Composition buildAudioOnlyComposition(");
        check(comp.contains("StemPlan.takesFilm("), "audio-only composition drops the film sound for a lane stem");
        check(comp.contains("buildAudioSequences(timeline, stem)"), "audio-only composition keeps only the stem's lane");
        check(compEntry.contains("getStemLengthMs()") && comp.contains("stemLengthMsIn"), "a stem is anchored to the whole timeline length");
        String seqs = body(em, "private List<EditedMediaItemSequence> buildAudioSequences(@NonNull Timeline timeline,");
        check(seqs.contains("StemPlan.takesLane("), "lane sequences filtered by the stem");

        String es = read("app/src/main/java/com/fadcam/ui/faditor/model/ExportSettings.java");
        check(es.contains("transient String stemKey") && es.contains("transient long stemLengthMs"),
                "stem is a one-shot (transient) export setting");

        String svc = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportService.java");
        check(svc.contains("EXTRA_STEM_KEY") && svc.contains("EXTRA_STEM_LENGTH_MS"), "service extras");
        check(svc.contains("setStem("), "service applies the stem to the snapshot");

        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check(act.contains("R.string.export_stems"), "export dialog has the Stems tick box");
        check(act.contains("TooltipCompat.setTooltipText(stemsBox"), "Stems tick box has a hover label");
        String start = body(act, "private void doStartStemExports(");
        check(start.contains("StemLanes.plan(") && read("app/src/main/java/com/fadcam/ui/faditor/export/StemLanes.java").contains("StemPlan.create("), "stem jobs come from the plan");
        check(start.contains("EXTRA_STEM_KEY") && start.contains("EXTRA_STEM_LENGTH_MS"), "each job carries its stem");
        check(start.contains("EXTRA_AUDIO_ONLY, true"), "stems are audio-only");

        String strings = read("app/src/main/res/values/strings.xml");
        check(strings.contains("name=\"export_stems\"") && strings.contains("name=\"export_stems_desc\"")
                && strings.contains("name=\"export_stems_film\""), "strings");

        String all = read("tools/jvm-harness/run-studio-all.sh");
        check(all.matches("(?s).*STUDIO_SUITES=\"[^\"]*\\bstems\\b[^\"]*\".*"), "registered in run-studio-all.sh");

        System.out.println("StemsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
