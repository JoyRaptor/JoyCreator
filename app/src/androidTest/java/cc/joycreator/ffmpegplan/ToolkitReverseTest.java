package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.export.ReversedSegmentCache;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** P105: today's backward copy, by the app's own class: five kinds of FFmpeg run. A replacement toolkit runs this same class. */
@RunWith(AndroidJUnit4.class)
public class ToolkitReverseTest {
    @Test
    public void aClipIsTurnedRound() throws Exception {
        Toolkit.needsItsOwnProcessor();
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File in = Film.asset("film.mp4"), out = Film.out("reversed-toolkit.mp4");
        Film.say("toolkit backward copy: starting");
        long t = SystemClock.elapsedRealtime();
        File made = new ReversedSegmentCache(c).bakeSync(Uri.fromFile(in), in, 0, 6000);
        Film.say("toolkit backward copy: " + made + " in " + (SystemClock.elapsedRealtime() - t) + " ms");
        assertNotNull(made);
        Files.copy(made.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Film.Facts is = Film.read(out);
        Film.say("toolkit backward copy: " + is);
        assertTrue(is.toString(), is.backward() && is.indexFirst);
    }
}