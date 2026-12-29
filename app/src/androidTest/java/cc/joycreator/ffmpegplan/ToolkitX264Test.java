package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** P105: the bundled toolkit really encodes with libx264 (notes in the code said that it is not there). */
@RunWith(AndroidJUnit4.class)
public class ToolkitX264Test {
    @Test
    public void aFewFramesWithX264() throws Exception {
        File out = Film.out("toolkit-x264.mp4");
        Toolkit.run("x264", "-i", Film.asset("film.mp4").getPath(), "-an", "-frames:v", "30", "-c:v", "libx264", "-preset", "veryfast",
                "-crf", "23", "-pix_fmt", "yuv420p", "-y", out.getPath());
        assertEquals("frames written", 30, Film.times(out).length);
    }
}