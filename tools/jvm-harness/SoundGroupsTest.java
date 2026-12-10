import com.fadcam.ui.faditor.export.StemPlan;
import com.fadcam.ui.faditor.model.SoundGroups;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W1-P020 "send sounds to groups": a lane's gain from its group, muting, dropping an empty group,
 * undo snapshots, save/restore, and stems (one file per group holding all of its lanes).
 */
public class SoundGroupsTest {
    static int fails = 0, total = 0;
    static void check(boolean c, String n) {
        total++;
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    public static void main(String[] args) {
        SoundGroups g = new SoundGroups();
        check(g.isEmpty() && g.gainOfLane("audio") == 1f, "no groups: every lane plays as before (gain 1)");

        g.send("music1", "Music");
        g.send("music2", "Music");
        g.send("voice", "Voices");
        check(g.all().size() == 2 && "Music".equals(g.groupOf("music2")), "two groups made by sending lanes");
        check(g.lanesOf("Music").size() == 2, "Music holds both music lanes");
        g.setLevel("Music", 0.5f);
        check(Math.abs(g.gainOfLane("music1") - 0.5f) < 1e-6 && Math.abs(g.gainOfLane("music2") - 0.5f) < 1e-6,
                "the group's level reaches every lane in it");
        check(g.gainOfLane("voice") == 1f && g.gainOfLane("other") == 1f, "other lanes keep their own gain");
        g.setMuted("Music", true);
        check(g.isLaneSilenced("music1") && g.gainOfLane("music1") == 0f, "a muted group silences its lanes");
        check(!g.isLaneSilenced("voice"), "and only its lanes");
        g.setLevel("Voices", 9f);
        check(g.group("Voices").getLevel() == SoundGroups.MAX_LEVEL, "level is held to 200%");
        g.setLevel("Voices", Float.NaN);
        check(g.group("Voices").getLevel() == 1f, "a bad level becomes 100%");

        SoundGroups before = g.copy();
        g.send("voice", null);
        check(g.group("Voices") == null && g.groupOf("voice") == null, "a group left with no lanes is dropped");
        check(!g.sameAs(before), "a change is seen (the sheet records one undo step)");
        g.copyFrom(before);
        check(g.sameAs(before) && "Voices".equals(g.groupOf("voice")) && g.group("Music").isMuted(),
                "undo restores lanes, levels and mutes");
        check(g.copy().sameAs(g), "an untouched visit records nothing");
        g.send("music1", "  ");
        check(g.groupOf("music1") == null && g.group("Music") != null, "a blank name means no group; Music keeps music2");
        check(g.nextName("Group").equals("Group 1"), "new group names count up");

        // save / restore
        Map<String, float[]> lm = new LinkedHashMap<>();
        for (SoundGroups.Group x : g.all()) lm.put(x.name, new float[]{x.getLevel(), x.isMuted() ? 1 : 0});
        lm.put("Ghost", new float[]{0.3f, 0});   // a group no lane is sent to is ignored
        SoundGroups r = new SoundGroups();
        r.restore(g.sends(), lm);
        check(r.sameAs(g), "saved and loaded: the same groups");
        check(r.group("Ghost") == null, "a saved group with no lanes is not brought back");

        // stems: one per group, holding all its lanes; ungrouped lanes keep their own stem
        List<StemPlan.Lane> lanes = new ArrayList<>();
        lanes.add(new StemPlan.Lane("music1", "Song A", true, "Music"));
        lanes.add(new StemPlan.Lane("voice", "Voice", true, null));
        lanes.add(new StemPlan.Lane("music2", "Song B", true, "Music"));
        lanes.add(new StemPlan.Lane("quiet", "Muted", false, "Music"));
        List<StemPlan.Stem> stems = StemPlan.create("Show", true, lanes);
        List<String> keys = new ArrayList<>();
        for (StemPlan.Stem s : stems) keys.add(s.key);
        check(keys.size() == 3 && keys.get(0).equals(StemPlan.FILM) && keys.get(1).equals(StemPlan.GROUP + "Music")
                        && keys.get(2).equals("voice"),
                "stems: film, the Music group (once, at its first lane), the ungrouped voice " + keys);
        check(stems.get(1).fileName.equals("Show - Music"), "the group's stem is named after the group");
        String music = StemPlan.GROUP + "Music";
        check(StemPlan.takesLane(music, "music1", "Music") && StemPlan.takesLane(music, "music2", "Music"),
                "the group stem takes both of its lanes");
        check(!StemPlan.takesLane(music, "voice", null) && !StemPlan.takesLane("music1", "music1", "Music"),
                "a grouped lane is only in its group's stem, never a stem of its own");
        check(StemPlan.takesLane(null, "music1", "Music"), "the normal mix takes everything");
        // control: the old per-lane rule would give a grouped lane its own stem
        check(StemPlan.takesLane("music1", "music1"), "control: without its group, the lane matched its own stem");

        System.out.println("SoundGroupsTest: " + (total - fails) + " passed, " + fails + " failed");
        if (fails != 0) System.exit(1);
    }
}
