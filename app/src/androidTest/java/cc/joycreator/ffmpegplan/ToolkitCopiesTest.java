package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * P105: today's copies and join, with the app's own arguments (FragmentedMp4Remuxer, ExportManager with JoinList). A replacement
 * toolkit runs this same class.
 */
@RunWith(AndroidJUnit4.class)
public class ToolkitCopiesTest {

    private static void standardCopy(String name) throws Exception {
        File out = Film.out(name + "-standard-toolkit.mp4");
        Toolkit.run("standard copy of " + name, "-i", Film.asset(name + ".mp4").getPath(), "-c", "copy", "-movflags", "+faststart", "-y", out.getPath());
        Film.Facts is = Film.read(out);
        Film.say("toolkit standard copy of " + name + ": " + is);
        assertTrue(is.toString(), is.forward() && is.indexFirst);
    }

    @Test
    public void aRecordingInFragmentsBecomesAnOrdinaryFile() throws Exception { standardCopy("film"); }

    @Test
    public void soDoesAFilmWithBFrames() throws Exception { standardCopy("bfilm"); }

    @Test
    public void aLongExportsPartsAndSoundAreJoined() throws Exception {
        File list = Film.out("concat_list.txt"), out = Film.out("joined-toolkit.mp4");
        String text = "ffconcat version 1.0\nfile '" + Film.asset("part1.mp4") + "'\nduration 3.000\nfile '" + Film.asset("part2.mp4") + "'\n";
        try (FileOutputStream o = new FileOutputStream(list)) { o.write(text.getBytes("UTF-8")); }
        Toolkit.run("join", "-f", "concat", "-safe", "0", "-i", list.getPath(), "-i", Film.asset("sound.m4a").getPath(),
                "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-f", "mp4", "-movflags", "+faststart", "-y", out.getPath());
        Film.Facts is = Film.read(out);
        Film.say("toolkit join: " + is);
        assertTrue(is.toString(), is.forward() && is.indexFirst);
    }
}