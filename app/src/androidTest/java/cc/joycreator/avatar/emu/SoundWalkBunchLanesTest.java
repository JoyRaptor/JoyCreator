package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.LONG;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.PLACES;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.belong;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.cuts;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.films;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.off;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.playTo;
import static cc.joycreator.avatar.emu.SoundWalkBunchPreviewTest.told;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.live.LaneMixer;
import com.fadcam.ui.faditor.audio.live.LiveLanesSetting;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/** STATE, STU-bunchcut: the films of {@link SoundWalkBunchPreviewTest} as sounds on lanes. It measures only. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBunchLanesTest {
    /** The same pieces as sounds of their own, in the one mix of the lanes. */
    @Test public void lanes() throws Exception {
        SoundWalkRig w = new SoundWalkRig("bunch-lanes");
        String mode = LiveLanesSetting.mode(w.app);
        LiveLanesSetting.setMode(w.app, "on");
        try {
            w.step("the sound lanes", () -> {
                List<SoundWalkHolesTest.Made> all = films(w);
                long end = SoundWalkHolesTest.SECONDS * 1000;
                long[][] cuts = cuts();
                for (SoundWalkHolesTest.Made m : all) {
                    FaditorProject p = SoundWalkHolesTest.project(w, all.get(0), 1f, new long[][]{{0, end}, {0, end}, {0, end}});
                    for (int i = 0; i < 3; i++) p.getTimeline().getClip(i).setAudioMuted(true);
                    for (int i = 0; i < PLACES; i++) {
                        AudioClip a = new AudioClip(Uri.fromFile(m.file), end);
                        a.setOutPointMs(cuts[i][1]);
                        a.setInPointMs(cuts[i][0]);
                        a.setLabel("piece " + i);
                        a.setLayerId("voice");
                        a.setOffsetMs(i * (long) LONG);
                        p.getTimeline().addAudioClip(a, false);
                    }
                    double[] x = new double[(PLACES * LONG / 1000 + 2) * LaneMixer.RATE];
                    w.open(p);
                    LaneMixer.debugTap = (from, stereo, frames) -> {
                        for (int i = 0; i < frames; i++) if (from + i >= 0 && from + i < x.length) x[(int) from + i] = stereo[i * 2];
                    };
                    try {
                        playTo(w, PLACES * (long) LONG);
                    } finally {
                        LaneMixer.debugTap = null;
                    }
                    List<SoundWalkBunchPreviewTest.Click> came = new ArrayList<>();
                    for (int[] c : SoundWalkHolesTest.every(x, LaneMixer.RATE)) came.add(new SoundWalkBunchPreviewTest.Click(c[0], c[1] * 1000.0 / LaneMixer.RATE));
                    told(w, "lanes, " + m.name + ", cut at 40 places", off(belong(cuts), came, 0), m == all.get(0));
                    SoundWalkRig.ui(() -> { w.a.finish(); return null; });
                    Emu.sleep(1500);
                }
            });
        } finally {
            LaneMixer.debugTap = null;
            LiveLanesSetting.setMode(w.app, mode);
        }
        w.end();
    }
}
