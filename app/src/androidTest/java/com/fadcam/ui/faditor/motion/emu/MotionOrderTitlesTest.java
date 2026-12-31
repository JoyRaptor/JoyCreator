package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest.*;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * {@link MotionOrderParityTest}, continued: titles and sprites.
 * The paused preview must draw what the export draws, in the true layer order. A class of its own because one
 * class on the cloud emulator has fifteen minutes.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderTitlesTest {

    /**
     * STU-7g, styled titles: the order project plus a white title with an outline, a glow and a shadow on the
     * lane beneath the Invert layer. True order inverts it with the green picture; the paused preview draws
     * the true-order export.
     *
     * <p>Fails first on the rule that refused true order for a title with an outline, glow or shadow
     * ("title ..."): the true-order export then equalled the old one.</p>
     */
    @Test public void aStyledTitleDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-styled-title");
        FaditorProject p = styledTitleProject(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap old = small(MotionFootageTransitionTest.render(app, styledTitleProject(film, green, magenta, false), MS));
        Bitmap preview = pausedPreview(app, p, MS);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-styled-title at " + MS + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a styled title: the export draws true order (it differs from the old order): " + line,
                orders > 0.03);
        assertTrue("a styled title: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * STU-7g, sprites with a frame preset: the order project plus a two-cell sprite (white, then
     * yellow) playing a one-frame-a-second loop on the lane beneath the Invert layer. At 1000 ms it
     * shows the yellow cell; true order inverts it with the green picture. The paused preview opens
     * at 0 ms on the white cell and must show the yellow one at 1000 ms, as the export does.
     *
     * <p>Fails first on the rule that refused true order for a sprite with a frame preset
     * ("sprite ..."): the true-order export then equalled the old one.</p>
     */
    @Test public void aPresetSpriteDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File cells = new File(app.getCacheDir(), "motion-emu-order-cells.png");
        Bitmap sheetArt = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheetArt);
        c.clipRect(0, 0, 100, 100);
        c.drawColor(Color.WHITE);
        c = new Canvas(sheetArt);
        c.clipRect(100, 0, 200, 100);
        c.drawColor(Color.YELLOW);
        try (FileOutputStream out = new FileOutputStream(cells)) {
            sheetArt.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        File dir = MotionEmu.dir("order-parity-preset-sprite");
        FaditorProject p = presetSpriteProject(film, green, magenta, cells, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap old = small(MotionFootageTransitionTest.render(app, presetSpriteProject(film, green, magenta, cells, false), MS));
        Bitmap preview = pausedPreview(app, p, MS);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-preset-sprite at " + MS + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a preset sprite: the export draws true order (it differs from the old order): " + line,
                orders > 0.03);
        assertTrue("a preset sprite: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * STU-7g, per-letter animated titles: the order project plus a white "HELLO" whose letters
     * scatter in one by one (UNSCRAMBLE, per letter, half the title's span as the in-zone), on the
     * lane beneath the Invert layer, at 400 ms: some letters landed, some still flying, some not
     * there yet. True order inverts it with the green picture; the paused preview, which opened at
     * 0 ms where no letter shows, must draw the letters as they are at 400 ms, as the export does.
     *
     * <p>Fails first on the rule that refused true order for a title with a letter animation
     * ("title ..."): the true-order export then equalled the old one.</p>
     */
    @Test public void aLetterAnimatedTitleDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-letter-title");
        long at = 400;
        FaditorProject p = letterTitleProject(film, green, magenta, true);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap old = small(MotionFootageTransitionTest.render(app, letterTitleProject(film, green, magenta, false), at));
        FaditorProject still = letterTitleProject(film, green, magenta, true);
        still.setName("motion-emu-order-letter-title-still");
        for (TextOverlayItem t : still.getTimeline().getTextOverlays()) {
            if (!t.isImage()) t.setTextAnimPreset("NONE");
        }
        Bitmap settled = small(MotionFootageTransitionTest.render(app, still, at));
        Bitmap preview = pausedPreview(app, p, at);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        double moving = differsInTitleBand(export, settled);
        String line = "order-parity-letter-title at " + at + " ms: true vs old export differ on " + pct(orders)
                + "%; preview vs true export " + pct(off) + "%; animated vs still letters differ on "
                + pct(moving) + "% of the title band (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a letter-animated title: the export draws true order (it differs from the old order): " + line,
                orders > 0.03);
        assertTrue("a letter-animated title: the letters are mid-animation at 400 ms: " + line, moving > 0.01);
        assertTrue("a letter-animated title: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * STU-8o, a TextLab title: the order project plus "Hi" wearing the built-in TextLab look "candy" (no particles, so
     * nothing random), on the lane beneath the Invert layer. The export must draw the look (it differs from the same
     * title in plain words) and the paused preview must draw what the export draws, whichever route the title takes.
     */
    @Test public void aTextLabTitleShowsAsInItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        parity("order-parity", 1f, MS, false);   // writes the film and pictures
        File film = new File(app.getCacheDir(), "motion-emu-order-slide.mp4");
        File green = new File(app.getCacheDir(), "motion-emu-order-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-order-magenta.png");
        File dir = MotionEmu.dir("order-parity-textlab-title");
        String lookJson;
        try (java.io.InputStream in = app.getAssets().open("textlab/looks/candy.text.json")) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            for (int n; (n = in.read(chunk)) > 0; ) buf.write(chunk, 0, n);   // API 24: no readAllBytes
            lookJson = new String(buf.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        }
        FaditorProject p = textLabTitleProject(film, green, magenta, lookJson);
        Bitmap export = small(MotionFootageTransitionTest.render(app, p, MS));
        Bitmap plain = small(MotionFootageTransitionTest.render(app, textLabTitleProject(film, green, magenta, null), MS));
        Bitmap preview = pausedPreview(app, p, MS);
        MotionEmu.save(export, new File(dir, "export-look.png"));
        MotionEmu.save(plain, new File(dir, "export-plain.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double drew = MotionFootageTransitionTest.differs(export, plain);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-textlab-title at " + MS + " ms: look vs plain export differ on " + pct(drew)
                + "%; preview vs export " + pct(off) + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a TextLab title: the export draws the look (it differs from plain words): " + line, drew > 0.003);
        assertTrue("a TextLab title: the paused preview draws the export: " + line, off < 0.03);
    }
}
