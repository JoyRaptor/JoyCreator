package cc.joycreator.mash;

import static org.junit.Assert.assertNull;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A toddler in SpriteLab ({@link Mash}). */
@RunWith(AndroidJUnit4.class)
public class MashSpriteLabTest {
    @Test
    public void mash() throws Exception {
        Assume.assumeTrue("SKIPPED: emulators only", Mash.emulator());
        assertNull(new Mash("spritelab", sheet(), Mash.seed(1)).run(12));
    }

    /** SpriteLab on a project with one 4 x 2 sheet. */
    private static Intent sheet() throws Exception {
        com.fadcam.ui.faditor.project.ProjectStorage storage = new com.fadcam.ui.faditor.project.ProjectStorage(Mash.ctx());
        com.fadcam.ui.faditor.model.FaditorProject p = new com.fadcam.ui.faditor.model.FaditorProject("TEST mash (agent)");
        java.io.File dir = new java.io.File(storage.projectDir(p.getId()), "assets");
        dir.mkdirs();
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(384, 192, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Paint ink = new android.graphics.Paint();
        for (int i = 0; i < 8; i++) {
            ink.setColor(android.graphics.Color.HSVToColor(new float[]{i * 40f, .8f, .9f}));
            new android.graphics.Canvas(b).drawCircle(i % 4 * 96 + 48, i / 4 * 96 + 48, 24 + i * 2, ink);
        }
        java.io.File png = new java.io.File(dir, "mash.png");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(png)) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
        }
        com.fadcam.ui.faditor.sprite.SpriteSheet s = com.fadcam.ui.faditor.sprite.SpriteSheet.create("TEST dots", android.net.Uri.fromFile(png).toString());
        s.setGrid(4, 2);
        p.getSpriteSheets().add(s);
        storage.save(p);
        return new Intent(Mash.ctx(), com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.class)
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_PROJECT_ID, p.getId())
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_SHEET_ID, s.getId());
    }
}
