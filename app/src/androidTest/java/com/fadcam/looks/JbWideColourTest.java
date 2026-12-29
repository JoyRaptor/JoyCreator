package com.fadcam.looks;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorSpace;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

import cc.joycreator.joybrush.android.picture.PictureDecode;

/** A phone's wide-colour photo keeps its colour in JoyBrush: the paint is sRGB, so the picture is turned into sRGB as it is read. */
@RunWith(AndroidJUnit4.class)
public class JbWideColourTest {

    @Test public void aWideColourPhotoKeepsItsRed() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap wide = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3));
        wide.eraseColor(Color.RED);
        File file = new File(app.getCacheDir(), "TEST_wide.png");
        try {
            try (FileOutputStream out = new FileOutputStream(file)) { wide.compress(Bitmap.CompressFormat.PNG, 100, out); }
            Bitmap read = PictureDecode.INSTANCE.decode(app.getContentResolver(), Uri.fromFile(file), 100);
            // the bytes as the paint takes them (SizedDrawing copies them into tiles)
            ByteBuffer b = ByteBuffer.allocate(read.getByteCount());
            read.copyPixelsToBuffer(b);
            int r = b.get(0) & 0xFF, g = b.get(1) & 0xFF, bl = b.get(2) & 0xFF;
            assertTrue("read as " + r + " " + g + " " + bl, r >= 252 && g <= 4 && bl <= 4);
        } finally {
            file.delete();
        }
    }
}
