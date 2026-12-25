import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackFlags;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.TimerSpec;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;

/**
 * R-ST7 and R-ST10 through the real chat loop: each thing asked for is done, his Undo has its name, and one press puts the
 * project back exactly; what can't be done is said and changes nothing.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --rows
 */
public final class RowsE2E {
    private RowsE2E() { }

    private static TrackFlags flags(String p, String id) {
        TrackFlags f = EffectsE2E.tl(p).getTrackFlags(id);
        return f == null ? new TrackFlags() : f;
    }

    /** The title on a row of its own above the others, and an empty row above that. */
    private static String[] rows() throws Exception {
        String p = TroubleE2E.project(), empty, own;
        String[] ids = new String[2];
        EffectsE2E.person(p, pr -> {
            Timeline t = pr.getTimeline();
            ids[0] = t.createLayerTrack(TrackKind.TEXT, "Text");
            ids[1] = t.createLayerTrack(TrackKind.TEXT, "Text");
            for (TextOverlayItem o : t.getTextOverlays()) if (o.getId().equals("t-title")) o.setLayerId(ids[0]);
            t.getOrCreateTrackFlags(ids[0]).zIndex = 1;
            t.getOrCreateTrackFlags(ids[1]).zIndex = 2;
        });
        own = ids[0];
        empty = ids[1];
        return new String[]{p, own, empty};
    }

    private static String order(String p) {
        StringBuilder b = new StringBuilder();
        for (Track t : EffectsE2E.tl(p).getVisualBand()) b.append(t.getId()).append(' ');
        return b.toString().trim();
    }

    private static void timelineRows() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = EffectsE2E.ask(p, "hide the whole text row", "set_row", "{\"row\":\"t-title\",\"hidden\":true}");
        EffectsE2E.did("hide a row", t, flags(p, "text").hidden, "Undo Joybot's hidden row");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "lock the music row", "set_row", "{\"row\":\"music\",\"locked\":true}");
        EffectsE2E.did("lock a row by what is on it", t, flags(p, "audio").locked, "Undo Joybot's locked row");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "mute the music row", "set_row", "{\"row\":\"bottom\",\"muted\":true}");
        EffectsE2E.did("mute a row", t, flags(p, "audio").muted, "Undo Joybot's muted row");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "only the music please", "hear_rows", "{\"row\":\"a-music\"}");
        EffectsE2E.did("hear one row", t, EffectsE2E.clip(p, "c-beach").isAudioMuted() && EffectsE2E.clip(p, "c-city").isAudioMuted() && !flags(p, "audio").muted, "Undo Joybot's solo row");
        EffectsE2E.person(p, pr -> { for (Clip c : pr.getTimeline().getClips()) c.setAudioMuted(true); pr.getTimeline().getOrCreateTrackFlags("audio").muted = true; });
        t = EffectsE2E.ask(p, "let me hear everything again", "hear_rows", "{}");
        EffectsE2E.check("hear all rows again", !EffectsE2E.clip(p, "c-beach").isAudioMuted() && !flags(p, "audio").muted, EffectsE2E.answer(t));

        String[] r = rows();
        String p2 = r[0];
        EffectsE2E.check("the test's rows stand as made", order(p2).equals(r[2] + " " + r[1] + " text"), order(p2));
        t = EffectsE2E.ask(p2, "title row down", "move_row", "{\"row\":\"t-title\",\"to\":\"DOWN\"}");
        EffectsE2E.did("move a row down", t, order(p2).equals(r[2] + " text " + r[1]), "Undo Joybot's row move");
        r = rows();
        String p3 = r[0];
        t = EffectsE2E.ask(p3, "bring the draft row to the top", "move_row", "{\"row\":\"t-draft\",\"to\":\"TOP\"}");
        EffectsE2E.did("move a row to the top", t, order(p3).equals("text " + r[2] + " " + r[1]), "Undo Joybot's row move");
        r = rows();
        String p4 = r[0];
        t = EffectsE2E.ask(p4, "delete the row with the title", "delete_row", "{\"row\":\"t-title\"}");
        EffectsE2E.did("delete a row, keep what is on it", t, EffectsE2E.words(p4, "t-title") != null && EffectsE2E.words(p4, "t-title").getLayerId() == null
                && EffectsE2E.tl(p4).getLayerTrackDef(r[1]) == null, "Undo Joybot's deleted row");
        r = rows();
        String p5 = r[0];
        t = EffectsE2E.ask(p5, "tidy up the empty rows", "delete_row", "{\"row\":\"empty\"}");
        EffectsE2E.did("tidy up", t, EffectsE2E.tl(p5).getLayerTrackDef(r[2]) == null && EffectsE2E.tl(p5).getLayerTrackDef(r[1]) != null, "Undo Joybot's deleted row");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "a new row for sounds", "add_row", "{\"kind\":\"AUDIO\"}");
        java.util.List<LayerTrackDef> defs = EffectsE2E.tl(p).getExtraLayerTracks();
        EffectsE2E.did("a new row", t, defs.size() == 1 && defs.get(0).getKind() == TrackKind.AUDIO, "Undo Joybot's new row");

        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "what rows are there", "list_rows", "{}");
        String a = EffectsE2E.answer(t);
        EffectsE2E.check("the rows are read by what is on them", a.contains("“Title”") && a.contains("the main row") && a.contains("music") && !t.changed(), a.substring(Math.max(0, a.length() - 700)));
        EffectsE2E.refused("hide the main row", EffectsE2E.ask(TroubleE2E.project(), "hide the film", "set_row", "{\"row\":\"main\",\"hidden\":true}"), "can't be hidden");
        EffectsE2E.refused("mute a row without sound", EffectsE2E.ask(TroubleE2E.project(), "mute the titles", "set_row", "{\"row\":\"t-title\",\"muted\":true}"), "no sound");
        EffectsE2E.refused("delete the Studio's own row", EffectsE2E.ask(TroubleE2E.project(), "delete the title row", "delete_row", "{\"row\":\"t-title\"}"), "own rows");
        p = TroubleE2E.project();
        EffectsE2E.person(p, pr -> pr.getTimeline().getOrCreateTrackFlags("text").locked = true);
        EffectsE2E.refused("he never unlocks by himself", EffectsE2E.ask(p, "show the title bigger", "set_row", "{\"row\":\"text\",\"locked\":false}"), "Waiting for your OK");
        t = EffectsE2E.ask(p, "unlock the title row", "set_row", "{\"row\":\"text\",\"locked\":false}");
        EffectsE2E.check("he unlocks when told to", !flags(p, "text").locked, EffectsE2E.answer(t));
    }

    private static void project() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = EffectsE2E.ask(p, "call it Beach day", "set_project_options", "{\"name\":\"Beach day\"}");
        EffectsE2E.did("rename the project", t, TroubleE2E.st.load(p).getName().equals("Beach day"), "Undo Joybot's project name");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "leave a gap when I delete", "set_project_options", "{\"deleting\":\"LEAVE_GAP\"}");
        EffectsE2E.did("gap mode", t, EffectsE2E.tl(p).getRippleMode().equals("gap"), "Undo Joybot's gap change");
        p = TroubleE2E.project();
        boolean was = TroubleE2E.st.load(p).isTrueLayerOrder();
        t = EffectsE2E.ask(p, "true layer order", "set_project_options", "{\"trueOrder\":" + !was + "}");
        EffectsE2E.did("true layer order", t, TroubleE2E.st.load(p).isTrueLayerOrder() != was, "Undo Joybot's layer order change");
    }

    private static void small() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = EffectsE2E.ask(p, "break the title at 8 letters", "set_text_wrap", "{\"text\":\"t-title\",\"width\":8}");
        EffectsE2E.did("wrap a title", t, EffectsE2E.words(p, "t-title").getWrapEm() == 8f, "Undo Joybot's line change on “Title”");
        p = TroubleE2E.project();
        t = EffectsE2E.ask(p, "make the draft a timer, counting up", "set_timer", "{\"text\":\"draft\",\"count\":\"UP\",\"fine\":\"MILLIS\"}");
        TimerSpec s = EffectsE2E.words(p, "t-draft").getTimerSpec();
        EffectsE2E.did("a timer", t, s != null && s.getDirection() == TimerSpec.Direction.COUNT_UP && s.getPrecision() == TimerSpec.Precision.MILLIS, "Undo Joybot's timer change on “draft”");

        p = TroubleE2E.project();
        EffectsE2E.person(p, pr -> pr.getTimeline().splitAt(0, 4000));
        t = EffectsE2E.ask(p, "join the beach clip again", "join_split", "{\"clip\":\"1\"}");
        Clip c = EffectsE2E.tl(p).getClip(0);
        EffectsE2E.did("a split joined", t, EffectsE2E.tl(p).getClipCount() == 2 && c.getInPointMs() == 0 && c.getOutPointMs() == 10000, "Undo Joybot's joined clip “beach.mp4”");
        EffectsE2E.refused("two different films", EffectsE2E.ask(TroubleE2E.project(), "join them", "join_split", "{\"clip\":\"c-beach\"}"), "don't belong together");
        p = TroubleE2E.project();
        EffectsE2E.person(p, pr -> { pr.getTimeline().splitAt(0, 4000); pr.getTimeline().getClip(1).setInPointMs(4100); });
        EffectsE2E.refused("a hole at the cut", EffectsE2E.ask(p, "join them", "join_split", "{\"clip\":\"2\"}"), "bring back 100 ms");

        p = TroubleE2E.project();
        EffectsE2E.person(p, pr -> Timeline.linkClips(pr.getTimeline().getClip(0), pr.getTimeline().getClip(1)));
        t = EffectsE2E.ask(p, "let the two go", "unlink_pair", "{\"clip\":\"c-city\"}");
        EffectsE2E.did("a pair let go", t, !EffectsE2E.clip(p, "c-beach").isLinked() && !EffectsE2E.clip(p, "c-city").isLinked(), "Undo Joybot's unlinked pair");
    }

    /** R-ST8: what the card says and the exports its button starts. Nothing in the project changes. */
    private static void export() throws Exception {
        String p = TroubleE2E.project();
        card("a video for YouTube", p, "{\"name\":\"Beach: day\",\"resolution\":\"720p\",\"loudness\":\"YOUTUBE\",\"cleanAudio\":true}",
                "Export the video?|720p · High quality · full video · Clean audio · Loudness for YouTube\nCalled \"Beach day\"",
                "sound=false name=Beach day loud=YOUTUBE");
        card("the sound for a podcast", p, "{\"what\":\"SOUND\",\"soundFile\":\"mp3-podcast\",\"fromMs\":1000,\"toMs\":4000}",
                "Export the sound?|Only the sound, MP3 · Loudness for podcast · 0:01–0:04", "sound=true file=mp3-podcast 1000-4000 loud=OFF");
        card("one frame", p, "{\"what\":\"FRAME\",\"frameMs\":2500,\"jpeg\":true}", "Save this frame?|One frame at 0:02, JPG · Original", "sound=false frame=2500 jpg=true loud=OFF");
        card("separate sounds", p, "{\"what\":\"SEPARATE_SOUNDS\",\"name\":\"Beach\"}", "Export each sound?|Separate sounds, 2 files\nCalled \"Beach\"",
                "sound=true name=Beach - Film sound stem=@film loud=OFF; sound=true name=Beach - ");
        EffectsE2E.refused("a moment after the end", EffectsE2E.ask(p, "save that frame", "export_video", "{\"what\":\"FRAME\",\"frameMs\":9999999}"), "isn't in the video");
        EffectsE2E.refused("part of the separate sounds", EffectsE2E.ask(p, "each sound", "export_video", "{\"what\":\"SEPARATE_SOUNDS\",\"fromMs\":1000}"), "always come out whole");
        EffectsE2E.refused("a loudness no such file has", EffectsE2E.ask(p, "a wav", "export_video", "{\"what\":\"SOUND\",\"soundFile\":\"wav\",\"loudness\":\"TIKTOK\"}"), "wav-podcast");
        EffectsE2E.person(p, pr -> pr.getTimeline().getOrCreateTrackFlags("audio").muted = true);
        EffectsE2E.refused("nothing to split off", EffectsE2E.ask(p, "each sound", "export_video", "{\"what\":\"SEPARATE_SOUNDS\"}"), "no added sound");
    }

    private static void card(String what, String p, String args, String says, String starts) throws Exception {
        String was = TroubleE2E.json(p), r = com.fadcam.ui.faditor.ai.actions.StudioActions.execute(TroubleE2E.ctx, TroubleE2E.st, p, "export_video", new org.json.JSONObject(args));
        int at = r.indexOf("@@PROPOSAL:export@@");
        EffectsE2E.check(what + ": a card", at >= 0, r);
        if (at < 0) return;
        org.json.JSONObject o = new org.json.JSONObject(r.substring(at + "@@PROPOSAL:export@@".length()));
        String said = com.fadcam.ui.faditor.ai.joybot.ExportCard.title(o) + "|" + com.fadcam.ui.faditor.ai.joybot.ExportCard.line(o);
        EffectsE2E.check(what + ": it says what comes out", said.equals(says), said);
        StringBuilder b = new StringBuilder();
        for (android.content.Intent i : com.fadcam.ui.faditor.ai.joybot.ExportCard.jobs(TroubleE2E.ctx, TroubleE2E.st, TroubleE2E.st.load(p), o)) {
            File snap = new File(i.getStringExtra("project_snapshot_path"));
            EffectsE2E.check(what + ": the snapshot is written", snap.length() > 100, snap.getPath());
            snap.delete();
            b.append(b.length() == 0 ? "" : "; ").append("sound=").append(i.getBooleanExtra("audio_only", false));
            if (i.getStringExtra("sound_file") != null) b.append(" file=").append(i.getStringExtra("sound_file"));
            if (i.getStringExtra("output_file_name") != null) b.append(" name=").append(i.getStringExtra("output_file_name"));
            if (i.getStringExtra("stem_key") != null) b.append(" stem=").append(i.getStringExtra("stem_key"));
            if (i.getBooleanExtra("single_frame", false)) b.append(" frame=").append(i.getLongExtra("frame_time_ms", -1)).append(" jpg=").append(i.getBooleanExtra("frame_jpeg", false));
            if (i.getLongExtra("range_end_ms", -1) > 0) b.append(' ').append(i.getLongExtra("range_start_ms", -1)).append('-').append(i.getLongExtra("range_end_ms", -1));
            b.append(" loud=").append(i.getStringExtra("extra_loudness_target"));
        }
        EffectsE2E.check(what + ": its button starts that", starts.endsWith("- ") ? b.toString().startsWith(starts) : b.toString().equals(starts), b.toString());
        EffectsE2E.check(what + ": the project stays as it was", TroubleE2E.json(p).equals(was), "");
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/rows");
        TroubleE2E.wipe(dir);
        TroubleE2E.ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        TroubleE2E.st = new ProjectStorage(TroubleE2E.ctx);
        TroubleE2E.fixture = JoybotBench.read(new File(JoybotBench.HOME, "fixtures/studio-basic.project.json"));
        timelineRows();
        project();
        small();
        export();
        MarksE2E.all();
        LooksE2E.all();
        WordsE2E.all();
        AppUndoE2E.all();
        System.out.println("\n" + TroubleE2E.pass + " passed, " + TroubleE2E.fail + " failed");
        System.exit(TroubleE2E.fail == 0 ? 0 : 1);
    }
}
