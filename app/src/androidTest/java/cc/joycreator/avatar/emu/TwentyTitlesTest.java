package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.fadcam.R;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Twenty titles in one film (edge hunt 12-24). On its own because the emulator's video encoder gives up on the old code and the new
 * when a slow machine draws the first picture for more than three seconds; it is asked again.
 */
@RunWith(AndroidJUnit4.class)
public class TwentyTitlesTest extends ImpatientChecks {
    private static final int TRIES = 10;
    /** Makes every try, to count how often the encoder gives up. */
    private static final boolean ALL = false;

    @Test
    public void twentyTitles() throws Exception {
        out = Emu.dir("twenty-titles");
        TitleScreenImpatientTest titles = new TitleScreenImpatientTest();
        titles.out = out;
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        step("twenty titles at once in a film", () -> {
            FaditorProject p = titles.project("16_9", 0xFF000000);
            p.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
            long began = System.currentTimeMillis();
            for (int i = 0; i < 20; i++) {
                TextOverlayItem t = titles.land(p, "Marquee", String.valueOf(i + 10));
                t.setCenter(0.1f + 0.2f * (i % 5), 0.14f + 0.24f * (i / 5));
                t.setTimeRange(0, 1000);
            }
            if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
            AtomicReference<String> at = new AtomicReference<>();
            log.append("INFO  the titles took ").append((System.currentTimeMillis() - began) / 1000.0).append(" s to land\n");
            long from = System.currentTimeMillis();
            File f = null;
            for (int go = 1; go <= TRIES && (f == null || ALL); go++) try {
                f = AvatarKeyVideoTest.export(app, p, at);
                log.append("INFO  try ").append(go).append(": a film\n");
            } catch (Exception e) {                              // the emulator's own encoder gives up when it waits three seconds for the drawing ("Timed out waiting on input fence")
                if (!String.valueOf(e).contains("Codec exception")) throw e;
                log.append("INFO  try ").append(go).append(": the encoder gave up\n");
            }
            Assert.assertNotNull("no film in " + TRIES + " tries", f);
            log.append("INFO  the film took ").append((System.currentTimeMillis() - from) / 1000).append(" s\n");
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getAbsolutePath());
                Bitmap b = r.getFrameAtTime(900_000, MediaMetadataRetriever.OPTION_CLOSEST);
                Emu.save(b, new File(out, "3-twenty.png"));
                StringBuilder missing = new StringBuilder();
                for (int i = 0; i < 20; i++) {
                    int cx = (int) ((0.1f + 0.2f * (i % 5)) * b.getWidth()), cy = (int) ((0.14f + 0.24f * (i / 5)) * b.getHeight()), n = 0;
                    for (int y = cy - 20; y < cy + 20; y++) for (int x = cx - 25; x < cx + 25; x++) if ((b.getPixel(x, y) >> 16 & 255) > 110) n++;
                    if (n < 40) missing.append(' ').append(i + 10);
                }
                check(missing.length() == 0, "all twenty are in the film (missing:" + missing + ")");
            } finally {
                r.release();
                Emu.trashExported(app, at.get());
            }
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
