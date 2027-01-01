package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.VoiceCleanChains;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.tools.sound.CleanUpTarget;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

/**
 * STATE: Clean voice on a film whose recorder lost blocks of its sound (STU-cleanholes), to the exported film. In the project lie
 * a copy from before, under the name as always, and one with the holes kept, under the name of its own. The clip must get the second. On a
 * film without holes the one from before is right and must be taken. The cleaning itself runs on phones only and is NOT proven here.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkCleanHolesTest {
    @Test public void cleaned() throws Exception {
        SoundWalkRig w = new SoundWalkRig("clean-holes");
        List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.films(w);
        long[][] whole = {{0, SoundWalkHolesTest.SECONDS * 1000}};
        // what a right clean-up gives: every click in its place
        File right = new File(w.app.getFilesDir(), "TEST_right.m4a"), early = new File(w.app.getFilesDir(), "TEST_early.m4a"), to = new File(w.app.getCacheDir(), "TEST_holes.m4a");
        Files.copy(SoundWalkHolesTest.made(w, "right.m4a", (x, l) -> x.exportAudioOnly(SoundWalkHolesTest.project(w, all.get(0), 1f, whole), to.getPath(), l)).toPath(),
                right.toPath(), StandardCopyOption.REPLACE_EXISTING);
        w.asCopy(w.tone("early", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, SoundWalkHolesTest.SECONDS), early);
        TreeMap<Integer, Integer> wanted = new TreeMap<>();
        for (int i = 0; i < 2; i++) {
            SoundWalkHolesTest.Made m = all.get(i);
            boolean holes = i == 1;
            String shot = "cleaned-" + i;
            w.step("Clean voice on a film with " + m.name, () -> {
                w.open(SoundWalkHolesTest.project(w, m, 1f, whole));
                CleanUpTarget t = CleanUpTarget.of(w.timeline().getClip(0));
                File project = w.st.projectDir(((FaditorProject) SoundWalkRig.get(w.a, "project")).getId());
                BakedAudioCache.Request r = new BakedAudioCache.Request(t.original(), t.bakeStartMs(), t.bakeEndMs(), VoiceCleanChains.ALL);
                File old = new BakedAudioCache(w.app).fileFor(project, r);
                java.lang.reflect.Method named = BakedAudioCache.class.getDeclaredMethod("filled", File.class, BakedAudioCache.Request.class);
                named.setAccessible(true);
                File own = (File) named.invoke(null, old, r);
                old.getParentFile().mkdirs();
                Files.copy((holes ? early : right).toPath(), old.toPath(), StandardCopyOption.REPLACE_EXISTING);
                if (holes) Files.copy(right.toPath(), own.toPath(), StandardCopyOption.REPLACE_EXISTING);
                byte[] was = Files.readAllBytes(old.toPath());
                String must = (holes ? own : old).getAbsolutePath();
                w.pickClip(0);
                SoundWalkRig.ui(() -> w.a.findViewById(R.id.tool_fix_audio).performClick());
                SoundWalkRig.until(30_000, () -> plays(w) != null);
                w.shot(shot);
                w.check(must.equals(SoundWalkRig.ui(() -> plays(w))), "the clip plays the right copy: " + SoundWalkRig.ui(() -> plays(w)));
                w.check(Arrays.equals(was, Files.readAllBytes(old.toPath())), "the one from before is as it was");
                SoundWalkRig.Film f = w.film(shot);
                TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(f.left, f.rate);
                if (!holes) {
                    wanted.putAll(at);
                    w.check(at.size() == SoundWalkHolesTest.SECONDS - 1, "every click is in the film: " + at.size());
                } else {
                    TreeMap<Integer, Double> off = new TreeMap<>();
                    for (int s : at.keySet()) if (wanted.containsKey(s)) off.put(s, (at.get(s) - wanted.get(s)) * 1000.0 / f.rate);
                    SoundWalkHolesTest.told(w, "the film with holes, cleaned, against the one without", off, SoundWalkHolesTest.SECONDS - 1, SoundWalkHolesTest.MAY);
                }
                w.undo();
                w.check(SoundWalkRig.ui(() -> plays(w)) == null, "one Undo gives the recording back");
                w.redo();
                w.check(must.equals(SoundWalkRig.ui(() -> plays(w))), "Redo the cleaned copy");
                SoundWalkRig.ui(() -> { w.a.finish(); return null; });
                Emu.sleep(1500);
            });
        }
        w.end();
    }

    private static String plays(SoundWalkRig w) throws Exception { return w.timeline().getClip(0).getCleanSoundFile(); }
}