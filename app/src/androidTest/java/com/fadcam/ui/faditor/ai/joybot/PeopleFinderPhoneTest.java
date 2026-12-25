package com.fadcam.ui.faditor.ai.joybot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/**
 * P110 on a real phone: the body model finds the three people of a drawn photo, one is cut out and gets hearts and stars.
 * The model's library exists only for ARM, so the cloud emulator cannot run this. Nothing shows on the screen; the pictures
 * go to files/p110-test inside the app.
 */
@RunWith(AndroidJUnit4.class)
public final class PeopleFinderPhoneTest {
    private static final String TAG = "P110Test";
    /** Middles of the three heads and three points of plain background in the drawing (800 x 600). */
    private static final int[][] HEADS = {{187, 140}, {400, 185}, {600, 275}}, BACK = {{300, 60}, {520, 200}, {700, 480}};

    @Test public void findsCutsAndDecorates() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap photo;
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("person/drawn_family.jpg")) {
            photo = BitmapFactory.decodeStream(in);
        }
        int w = photo.getWidth(), h = photo.getHeight();
        long t = System.nanoTime();
        List<PersonCut.Person> people = PeopleFinder.find(app, photo);
        Log.i(TAG, "found " + people.size() + " in " + (System.nanoTime() - t) / 1_000_000 + " ms: " + PersonCut.describe(people));
        File dir = new File(app.getFilesDir(), "p110-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        int[] px = new int[w * h];
        photo.getPixels(px, 0, w, 0, 0, w, h);
        StringBuilder wrong = new StringBuilder();
        for (int i = 0; i < people.size(); i++) {
            int[] cut = PersonCut.cut(px, w, h, people.get(i), people);
            Bitmap marks = SvgPicture.render(AroundPerson.svg(AroundPerson.place(people.get(i), people, w, h, true, true, null), w, h), w).bitmap;
            Bitmap all = Bitmap.createBitmap(2 * w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(all);
            c.drawBitmap(photo, 0, 0, null);
            c.drawBitmap(marks, 0, 0, null);
            c.save();
            c.clipRect(w, 0, 2 * w, h);
            c.drawColor(Color.MAGENTA);
            c.drawBitmap(Bitmap.createBitmap(cut, w, h, Bitmap.Config.ARGB_8888), w, 0, null);
            c.restore();
            try (FileOutputStream o = new FileOutputStream(new File(dir, "person-" + (i + 1) + ".png"))) {
                all.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            if (people.size() != HEADS.length) continue;
            for (int j = 0; j < HEADS.length; j++) {
                int a = cut[HEADS[j][1] * w + HEADS[j][0]] >>> 24;
                if (i == j ? a < 200 : a > 40) wrong.append(" person ").append(i + 1).append(": head ").append(j + 1).append(" alpha ").append(a);
                a = cut[BACK[j][1] * w + BACK[j][0]] >>> 24;
                if (a > 40) wrong.append(" person ").append(i + 1).append(": background ").append(j + 1).append(" alpha ").append(a);
            }
        }
        assertEquals("the people found: " + PersonCut.describe(people), HEADS.length, people.size());
        assertEquals("each cut-out holds its own person and nobody else", "", wrong.toString());
    }
}
