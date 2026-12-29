package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.arthenica.ffmpegkit.FFmpegKitConfig;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;

/** P105: what the bundled toolkit says about itself: version, build date, licence, encoders. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ToolkitStartsTest {

    private static void keep(String name, String text) throws Exception {
        try (FileOutputStream o = new FileOutputStream(Film.out(name))) { o.write(text.getBytes("UTF-8")); }
    }

    @Test
    public void aItsVersion() {
        Film.say("toolkit: loading");
        Film.say("toolkit: FFmpeg " + FFmpegKitConfig.getFFmpegVersion() + ", kit " + FFmpegKitConfig.getVersion() + ", built " + FFmpegKitConfig.getBuildDate());
    }

    @Test
    public void bItsLicence() throws Exception {
        String s = Toolkit.run("licence", "-hide_banner", "-L");
        keep("toolkit-licence.txt", s);
        assertTrue(s, s.contains("GNU General Public License"));
    }

    @Test
    public void cItsEncodersHoldX264() throws Exception {
        String s = Toolkit.run("encoders", "-hide_banner", "-encoders");
        keep("toolkit-encoders.txt", s);
        assertTrue(s, s.contains("libx264"));
    }

    @Test
    public void dItsFilters() throws Exception {
        File f = Film.out("toolkit-filters.txt");
        keep(f.getName(), Toolkit.run("filters", "-hide_banner", "-filters"));
        assertTrue(f.length() > 1000);
    }
}