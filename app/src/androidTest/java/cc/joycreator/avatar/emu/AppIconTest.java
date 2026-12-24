package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * The app's icon is whole. Android 7 knows no layered icons and takes the flat picture; until 12-24 that one held only the top
 * half of a clapperboard. The debug build wears an icon of its own: take those files out of app/src/debug to try the real one,
 * and run with CLOUD_EMU_API=24. Pictures: files/avatar-emu/app-icon.
 */
@RunWith(AndroidJUnit4.class)
public class AppIconTest {
    @Test public void theIconIsWhole() throws Exception {
        File out = Emu.dir("app-icon");
        android.content.Context c = Emu.ins().getTargetContext();
        Drawable d = c.getPackageManager().getApplicationIcon(c.getApplicationInfo());
        int n = 432;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, n, n);
        d.draw(new Canvas(b));
        Emu.save(b, new File(out, "icon.png"));
        int lit = 0, all = 0;
        for (int y = n * 2 / 3; y < n * 9 / 10; y += 2) for (int x = n / 8; x < n * 7 / 8; x += 2, all++) {
            int p = b.getPixel(x, y);
            if (Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))) > 100) lit++;
        }
        Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        Emu.sleep(2500);
        try { Emu.tapText("Apps", 5_000); Emu.sleep(2500); } catch (AssertionError e) { /* another Android's home screen */ }
        Emu.save(Emu.screen(), new File(out, "home.png"));
        assertTrue("the icon's lower third is all but empty: " + 100 * lit / all + " % of it shows anything", 100 * lit / all >= 10);
    }
}
