package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.ui.ImageViewerActivity;
import com.fadcam.ui.library.DetailsFacts;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryVideoActions;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;

/**
 * The picture viewer, by what a person sees and touches: its controls are found by their hover labels, so the same test asks
 * the old viewer and the new one. What the old one did not do fails there (FREE-1, "Small tools").
 */
@RunWith(AndroidJUnit4.class)
public class PictureViewerTest {
    private HoverRig rig;
    private File photo, broken;
    private ImageViewerActivity open;

    @Before public void ready() throws Exception {
        rig = new HoverRig();
        File dir = new File(rig.app.getFilesDir(), "test-viewer");
        dir.mkdirs();
        photo = new File(dir, "TEST hill.png");
        Bitmap b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 900, 0xFFFDBA74, 0xFF7C3AED, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1200, 900, p);
        p.setShader(null);
        p.setColor(0xFF14532D);
        c.drawOval(-200, 560, 900, 1400, p);
        p.setColor(0xFF166534);
        c.drawOval(500, 620, 1500, 1400, p);
        p.setColor(Color.WHITE);
        c.drawCircle(860, 240, 70, p);
        try (FileOutputStream o = new FileOutputStream(photo)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        broken = new File(dir, "TEST broken.png");
        try (FileOutputStream o = new FileOutputStream(broken)) { o.write("not a picture".getBytes("UTF-8")); }
    }

    @After public void away() {
        if (open != null) main(() -> { open.finish(); return null; });
        photo.delete();
        broken.delete();
        sleep(500);
    }

    private Intent of(File f) {
        return new Intent(rig.app, ImageViewerActivity.class).setData(Uri.fromFile(f))
                .putExtra("item_display_name", f.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private void show(Intent i) {
        open = (ImageViewerActivity) HoverRig.ins().startActivitySync(i);
        until("the viewer", 15_000, this::inFront);
        sleep(1500);
        until("the viewer, still", 15_000, this::inFront);
    }

    /** The one that stands now: a screen that turns while it opens makes it anew. */
    private boolean inFront() {
        return main(() -> {
            for (android.app.Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                if (a instanceof ImageViewerActivity) open = (ImageViewerActivity) a;
            }
            return !open.isDestroyed() && open.hasWindowFocus();
        });
    }

    // ---- what it always did

    @Test public void itShowsThePictureWholeWithItsName() {
        show(of(photo));
        assertNotNull("its name", said("TEST hill.png"));
        float[] m = matrix();
        assertEquals("as wide as the screen", picture().getWidth(), wide() * m[Matrix.MSCALE_X], 3f);
        assertEquals("in the middle", (picture().getHeight() - wide() * 0.75f * m[Matrix.MSCALE_Y]) / 2f, m[Matrix.MTRANS_Y], 3f);
        rig.shot("viewer_photo");
    }

    @Test public void fingersZoomToFiveTimesAndNoFurther() {
        show(of(photo));
        float whole = matrix()[Matrix.MSCALE_X];
        for (int i = 0; i < 4; i++) spread(60, 480);
        float[] m = matrix();
        assertEquals("five times", 5f, m[Matrix.MSCALE_X] / whole, 0.1f);
        for (int i = 0; i < 9; i++) HoverRig.quickDrag(200, rig.h / 2f, rig.w - 100, rig.h / 2f);
        assertEquals("a drag stops at its edge", 0f, matrix()[Matrix.MTRANS_X], 2f);
        doubleTap(rig.w / 2f, rig.h / 2f);
        assertEquals("a double tap: whole again", whole, matrix()[Matrix.MSCALE_X], 0.01f);
    }

    @Test public void aTapHidesTheControlsAndBringsThemBack() {
        show(of(photo));
        View name = said("TEST hill.png");
        HoverRig.quickTap(rig.w / 2f, rig.h / 2f);
        until("they go", 3000, () -> !shown(name));
        rig.shot("viewer_bare");
        HoverRig.quickTap(rig.w / 2f, rig.h / 2f);
        until("they come back", 3000, () -> shown(name));
    }

    @Test public void aFoundPictureSaysWhatHowSureAndWhen() {
        show(of(photo).putExtra(ImageViewerActivity.EXTRA_CLASS_NAME, "person").putExtra(ImageViewerActivity.EXTRA_EVENT_TYPE, "PERSON")
                .putExtra(ImageViewerActivity.EXTRA_CONFIDENCE, 0.87f).putExtra(ImageViewerActivity.EXTRA_CAPTURED_AT, 1_766_600_000_000L)
                .putExtra(ImageViewerActivity.EXTRA_SOURCE_VIDEO_URI, Uri.fromFile(photo).toString())
                .putExtra(ImageViewerActivity.EXTRA_MOMENT, "TEST-none"));
        String s = main(() -> ((TextView) open.findViewById(R.id.imageViewerMeta)).getText().toString());
        assertTrue(s, s.startsWith("PERSON") && s.contains("87%") && s.contains("2025"));
        assertTrue("it can go to the film", shown(called(rig.app.getString(R.string.detect_play_from_here))));
        rig.shot("viewer_found");
        tap(details());
        until("Detect's own sheet", 5000, () -> said(rig.app.getString(R.string.detect_info_copy)) != null);
    }

    // ---- what it did not do

    @Test public void aDoubleTapGoesCloseWhereTheFingerIs() {
        show(of(photo));
        float whole = matrix()[Matrix.MSCALE_X];
        doubleTap(rig.w * 0.25f, rig.h / 2f);
        float[] m = matrix();
        assertTrue("closer: " + m[Matrix.MSCALE_X] / whole, m[Matrix.MSCALE_X] > whole * 1.8f);
        assertNotEquals("there, not in the middle", (rig.w - wide() * m[Matrix.MSCALE_X]) / 2f, m[Matrix.MTRANS_X], 20f);
        rig.shot("viewer_close");
        doubleTap(rig.w / 2f, rig.h / 2f);
        assertEquals("and back", whole, matrix()[Matrix.MSCALE_X], 0.01f);
    }

    @Test public void aPhotosDetailsAreItsOwn() {
        show(of(photo));
        tap(details());
        until("its size in dots", 8000, () -> holding("1200") != null && holding("900") != null);
        until("the picture itself", 8000, () -> small() != null && !shown(said("image")));
        assertNull("no film camera on a picture", said("videocam"));
        rig.shot("viewer_details");
    }

    /** Its dots lie on their side in the file, as a phone held upright writes them. */
    @Test public void aTurnedPhotoStandsUprightInItsDetails() throws Exception {
        File turned = new File(photo.getParentFile(), "TEST turned.jpg");
        Bitmap b = android.graphics.BitmapFactory.decodeFile(photo.getPath());
        try (FileOutputStream o = new FileOutputStream(turned)) { b.compress(Bitmap.CompressFormat.JPEG, 95, o); }
        ExifInterface e = new ExifInterface(turned.getPath());
        e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_ROTATE_90));
        e.saveAttributes();
        try {
            show(of(turned));
            tap(details());
            until("the picture itself", 8000, () -> small() != null);
            Bitmap s = small();
            assertTrue("no larger than its box: " + s.getWidth(), s.getWidth() <= box() && s.getHeight() <= box());
            int left = s.getPixel(s.getWidth() / 20, s.getHeight() / 2), right = s.getPixel(s.getWidth() * 19 / 20, s.getHeight() / 2);
            assertTrue("the hills left: " + Integer.toHexString(left), Color.green(left) > Color.red(left) + 20);
            assertTrue("the sky right: " + Integer.toHexString(right), Color.red(right) > 180 && Color.red(right) > Color.green(right) + 20);
            rig.shot("viewer_details_turned");
        } finally {
            turned.delete();
        }
    }

    /**
     * Odd places as a camera or another program may leave them in a photo: name, the letter and the three parts of the
     * latitude, the same of the longitude (null = the tag is not there), and what the Details must say of the place: "" for
     * none, the numbers, or "?" where only what always holds is asked (and what stands there is logged). A part written over
     * nought is no number: the readers hand it on as nought (run 52659129506: "Gabon, 0.000000, 11.566667"), the sheet does not.
     */
    private static final String[][] ODD_PLACES = {
            {"nought over nought", "N", "0/0,0/0,0/0", "E", "0/0,0/0,0/0", ""},
            {"nought", "N", "0/1,0/1,0/1", "E", "0/1,0/1,0/1", ""},
            {"no letters", null, "48/1,8/1,0/1", null, "11/1,34/1,0/1", ""},
            {"latitude alone", "N", "48/1,8/1,0/1", null, null, ""},
            {"past the pole", "N", "91/1,0/1,0/1", "E", "11/1,34/1,0/1", ""},
            {"degrees over nought", "N", "48/0,8/1,0/1", "E", "11/1,34/1,0/1", ""},
            {"latitude nought over nought", "N", "0/0,0/0,0/0", "E", "11/1,34/1,0/1", ""},
            {"seconds over nought", "N", "48/1,8/1,0/0", "E", "11/1,34/1,0/1", ""},
            {"seconds in hundredths", "S", "48/1,8/1,2793/100", "E", "11/1,34/1,0/1", "-48.141092, 11.566667"},
            {"a real place", "N", "48/1,8/1,0/1", "W", "11/1,34/1,0/1", "48.133333, -11.566667"}};

    private static final java.util.regex.Pattern NUMBERS = java.util.regex.Pattern.compile("-?\\d+\\.\\d{6}, -?\\d+\\.\\d{6}");

    /**
     * What a person sees in the Details for each odd place, and for a date of the year alone: no place and no day is made up,
     * "NaN" never stands there, and the map is offered only with a place. The tags are put into the file byte for byte (the
     * library's own writer turns nought over nought into nought before it writes), and what the app's reader and the phone's
     * own reader make of them is logged.
     */
    @Test public void oddPlacesAndAYearAloneAreNotMadeUpInTheDetails() throws Exception {
        Bitmap b = android.graphics.BitmapFactory.decodeFile(photo.getPath());
        java.io.ByteArrayOutputStream plain = new java.io.ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 90, plain);
        show(of(photo));
        String none = rig.app.getString(R.string.details_no_place), map = rig.app.getString(R.string.details_map);
        for (int i = 0; i < ODD_PLACES.length; i++) {
            String[] p = ODD_PLACES[i];
            File f = new File(photo.getParentFile(), "TEST place " + i + ".jpg");
            try {
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(withNotes(plain.toByteArray(), p[1], p[2], p[3], p[4], i == 0 ? "2019:00:00 00:00:00" : null)); }
                ExifInterface x = new ExifInterface(f.getPath());
                double[] at = x.getLatLong();
                android.media.ExifInterface own = new android.media.ExifInterface(f.getPath());
                float[] ownAt = new float[2];
                boolean ownHas = own.getLatLong(ownAt);
                android.util.Log.i("AvatarEmu", "odd place [" + p[0] + "] written " + p[1] + " " + p[2] + " " + p[3] + " " + p[4]
                        + "; the app's reader: " + (at == null ? "nothing" : at[0] + ", " + at[1])
                        + " (latitude " + x.getAttribute(ExifInterface.TAG_GPS_LATITUDE) + ", longitude " + x.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
                        + "); the phone's own reader: " + (ownHas ? ownAt[0] + ", " + ownAt[1] : "nothing")
                        + " (latitude " + own.getAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE) + ", longitude "
                        + own.getAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE) + ")");
                main(() -> {
                    LibraryVideoActions.showDetails(open, LibraryVideoActions.item(Uri.fromFile(f), f.getName(), null, "image/jpeg"));
                    return null;
                });
                until(p[0] + ": its size in dots", 8000, () -> holding("1200") != null);
                until(p[0] + ": the place is read", 8000, () -> holding(none) != null || numbers() != null);
                sleep(1200);   // a town's name may follow
                String stands = numbers();
                android.util.Log.i("AvatarEmu", "odd place [" + p[0] + "] the Details say: " + (stands == null ? none : stands.replace("\n", " | "))
                        + "; map " + (shown(called(map)) ? "offered" : "not offered"));
                assertNull(p[0] + ": no number stands as a place", holding("NaN"));
                assertNull(p[0] + ": nor an endless one", holding("Infinity"));
                assertEquals(p[0] + ": a map only with a place", stands != null, shown(called(map)));
                if (p[5].isEmpty()) {
                    assertNull(p[0] + ": no place is made up", stands);
                    assertNotNull(p[0] + ": it says there is none", holding(none));
                } else if (!p[5].equals("?")) {
                    assertTrue(p[0] + ": its place: " + stands, stands != null && stands.contains(p[5]));
                }
                if (i == 0) {
                    assertNotNull("the day it was saved, not one it was taken", holding(rig.app.getString(R.string.details_saved)));
                    assertNull("no day of the year before", holding("2018"));
                }
                rig.shot("viewer_details_place_" + i);
                HoverRig.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                until(p[0] + ": closed", 5000, () -> open.hasWindowFocus());
            } finally {
                f.delete();
            }
        }
    }

    /** The place as the open sheet writes it, with a town's name if it has one; null when no numbers stand there. */
    private static String numbers() {
        View v = first(x -> x instanceof TextView && x.isShown() && NUMBERS.matcher(((TextView) x).getText()).find());
        return v == null ? null : main(() -> ((TextView) v).getText().toString());
    }

    /**
     * A JPEG with camera notes exactly as given: each part of a place as "numerator/denominator", a tag left out for null,
     * {@code taken} as the day it was taken.
     */
    private static byte[] withNotes(byte[] jpeg, String latRef, String lat, String lonRef, String lon, String taken) throws Exception {
        java.nio.ByteBuffer t = java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int first = taken == null ? 1 : 2, exifAt = 8 + 2 + first * 12 + 4, gpsAt = exifAt + (taken == null ? 0 : 2 + 12 + 4 + 20);
        int tags = (latRef == null ? 0 : 1) + (lat == null ? 0 : 1) + (lonRef == null ? 0 : 1) + (lon == null ? 0 : 1);
        int data = gpsAt + 2 + tags * 12 + 4;
        t.put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8).putShort((short) first);
        if (taken != null) note(t, 0x8769, 4, 1, exifAt);
        note(t, 0x8825, 4, 1, gpsAt);
        t.putInt(0);
        if (taken != null) {
            t.putShort((short) 1);
            note(t, 0x9003, 2, 20, exifAt + 2 + 12 + 4);
            t.putInt(0).put(taken.getBytes("US-ASCII")).put((byte) 0);
        }
        t.putShort((short) tags);
        if (latRef != null) note(t, 1, 2, 2, latRef.charAt(0));
        if (lat != null) { note(t, 2, 5, 3, data); data += 24; }
        if (lonRef != null) note(t, 3, 2, 2, lonRef.charAt(0));
        if (lon != null) note(t, 4, 5, 3, data);
        t.putInt(0);
        for (String parts : new String[]{lat, lon}) {
            if (parts == null) continue;
            for (String part : parts.split(",")) t.putInt(Integer.parseInt(part.split("/")[0])).putInt(Integer.parseInt(part.split("/")[1]));
        }
        int length = t.position();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write((length + 8) >> 8);
        out.write((length + 8) & 0xFF);
        out.write(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        out.write(t.array(), 0, length);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static void note(java.nio.ByteBuffer t, int tag, int kind, int count, int value) {
        t.putShort((short) tag).putShort((short) kind).putInt(count).putInt(value);
    }

    @Test public void aBrokenPictureHasThePicturesMarkInItsDetails() {
        show(of(broken));
        tap(details());
        until("the picture's mark", 5000, () -> shown(said("image")));
        sleep(2000);
        assertTrue("it stays", shown(said("image")));
        assertNull("no film camera on a picture", said("videocam"));
        rig.shot("viewer_details_broken");
    }

    @Test public void detailsClosedBeforeThePictureIsThere() {
        show(of(photo));
        for (int i = 0; i < 4; i++) {
            tap(details());
            until("the sheet", 3000, () -> !open.hasWindowFocus());
            HoverRig.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            until("the viewer again", 5000, () -> open.hasWindowFocus());
        }
        sleep(1500);
        assertTrue("and it stands", shown(said("TEST hill.png")) && !open.isFinishing());
    }

    /** A file that will not open keeps its mark: a sound's is a note, a film's is still the film camera. */
    @Test public void aSoundsDetailsHaveASoundsMark() throws Exception {
        show(of(photo));
        String[][] all = {{"TEST tone.m4a", "audio/mp4", "music_note", "videocam"}, {"TEST clip.mp4", "video/mp4", "videocam", "music_note"}};
        for (String[] one : all) {
            File f = new File(photo.getParentFile(), one[0]);
            try (FileOutputStream o = new FileOutputStream(f)) { o.write("not a sound or a film".getBytes("UTF-8")); }
            CountDownLatch reading = translated() ? holdTheReader() : new CountDownLatch(1);
            try {
                main(() -> {
                    LibraryVideoActions.showDetails(open, LibraryVideoActions.item(Uri.fromFile(f), one[0], null, one[1]));
                    return null;
                });
                until(one[2], 5000, () -> shown(said(one[2])));
                sleep(1500);
                assertTrue("it stays: " + one[2], shown(said(one[2])));
                assertNull(one[3], said(one[3]));
                rig.shot("details_" + one[2]);
                HoverRig.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                until("closed", 5000, () -> open.hasWindowFocus());
            } finally {
                letGo(reading);
                f.delete();
            }
        }
    }

    /**
     * This emulator translates the app's ARM code and dies on FFmpeg's first command (run 51788837623), and FFmpeg reads a sound
     * or a film for the sheet. What stands there after a reading that failed is therefore seen on a phone only.
     */
    private boolean translated() {
        return rig.app.getApplicationInfo().nativeLibraryDir.contains("arm") && android.os.Build.SUPPORTED_ABIS[0].startsWith("x86");
    }

    /** The sheet's own reader waits until this is let go; a sheet closed by then reads nothing. */
    private static CountDownLatch holdTheReader() throws Exception {
        CountDownLatch until = new CountDownLatch(1);
        Field reader = Class.forName("com.fadcam.ui.library.DetailsSheet").getDeclaredField("READER");
        reader.setAccessible(true);
        ((ExecutorService) reader.get(null)).execute(() -> {
            try { until.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        return until;
    }

    /** Only once the sheet is closed, also after a failure; else it would read after all. */
    private void letGo(CountDownLatch reading) {
        if (!main(() -> open.hasWindowFocus())) {
            HoverRig.shell("input keyevent 4");
            sleep(1500);
        }
        sleep(500);
        if (main(() -> open.hasWindowFocus())) reading.countDown();
    }

    /** A long film's sheet, filled as if FFprobe had answered: the widest words each line can get. */
    private void showAFilm(File f) throws Exception {
        LibraryItem it = LibraryVideoActions.item(Uri.fromFile(f), f.getName(), null, "video/mp4");
        DetailsFacts facts = DetailsFacts.ofProbe("{\"format\":{\"duration\":\"36753.4\",\"bit_rate\":\"148200000\",\"tags\":{"
                + "\"creation_time\":\"2025-11-23T14:02:11.000000Z\",\"location\":\"+37.441900-122.143000/\"}},\"streams\":["
                + "{\"codec_type\":\"video\",\"codec_name\":\"hevc\",\"width\":3840,\"height\":2160,\"avg_frame_rate\":\"60000/1001\"},"
                + "{\"codec_type\":\"audio\",\"codec_name\":\"aac\",\"channels\":2,\"sample_rate\":\"44100\"}]}");
        assertNotNull(facts);
        Class<?> k = Class.forName("com.fadcam.ui.library.DetailsSheet");
        Constructor<?> make = k.getDeclaredConstructor(android.content.Context.class, LibraryItem.class);
        Method opens = k.getDeclaredMethod("open"), fill = k.getDeclaredMethod("fill", long[].class, DetailsFacts.class);
        make.setAccessible(true);
        opens.setAccessible(true);
        fill.setAccessible(true);
        main(() -> {
            Object sheet = make.newInstance(open, it);
            opens.invoke(sheet);
            fill.invoke(sheet, new long[] {4_812_345_678L, f.lastModified()}, facts);
            return null;
        });
    }

    @Test public void copyAllIsReachedOnThisPhone() throws Exception { copyAll("usual", null, 1f, false); }
    @Test public void copyAllIsReachedOnASmallPhone() throws Exception { copyAll("small", "720x1280", 1f, false); }
    @Test public void copyAllIsReachedOnASmallPhoneWithTheLargestLetters() throws Exception { copyAll("small_letters", "720x1280", 2f, false); }
    @Test public void copyAllIsReachedSideways() throws Exception { copyAll("sideways", null, 1f, true); }
    @Test public void copyAllIsReachedSidewaysOnASmallPhoneWithTheLargestLetters() throws Exception { copyAll("sideways_letters", "720x1280", 2f, true); }

    /** Fingers only: the sheet is slid up until the button is whole, then the button is tapped and what it copied is read. */
    private void copyAll(String how, String size, float letters, boolean sideways) throws Exception {
        // The phone's own size, density, letters and turn settings are its owner's: changed on an emulator only, and
        // refused before anything is touched. Said as left out with the reason, never as passed.
        if (size != null || letters != 1f || sideways) org.junit.Assume.assumeTrue("SKIPPED: changes the screen's size, letters or turn, emulators only", cc.joycreator.ScreenSize.emulator());
        String was = HoverRig.shell("settings get system font_scale").trim();
        String wasTurning = HoverRig.shell("settings get system accelerometer_rotation").trim();
        String wasTurned = HoverRig.shell("settings get system user_rotation").trim();
        File film = new File(photo.getParentFile(), "TEST clip.mp4");
        CountDownLatch reading = null;
        try {
            try (FileOutputStream o = new FileOutputStream(film)) { o.write("not a film".getBytes("UTF-8")); }
            if (size != null) {
                HoverRig.shell("wm size " + size);
                HoverRig.shell("wm density 320");       // 360 x 640 dp
            }
            if (letters != 1f) HoverRig.shell("settings put system font_scale " + letters);
            sleep(3000);
            show(of(photo));
            if (sideways) liesDown();
            rig = new HoverRig();
            assertEquals("the screen lies as asked", sideways, rig.w > rig.h);
            assertEquals("the letters", letters, open.getResources().getConfiguration().fontScale, 0.01f);
            tap(details());
            until("its size in dots", 8000, () -> holding("1200") != null);
            walk(how, letters, R.string.details_big_pixels, "TEST hill.png", "1200");
            HoverRig.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            until("closed", 5000, () -> open.hasWindowFocus());
            reading = holdTheReader();
            showAFilm(film);
            until("its shape", 8000, () -> holding("3840") != null);
            walk(how + "_film", letters, R.string.details_big_length, film.getName(), "3840");
            HoverRig.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            until("closed", 5000, () -> open.hasWindowFocus());
        } finally {
            // Each thing is put back by itself: one that fails must not leave the next test a small, turned screen with large letters.
            final CountDownLatch held = reading;
            if (held != null) back("the sheet's reader", () -> letGo(held));
            back("the viewer", () -> { if (open != null) main(() -> { open.finish(); return null; }); });
            if (sideways) {
                back("upright", () -> {
                    HoverRig.ui().setRotation(android.app.UiAutomation.ROTATION_FREEZE_0);
                    sleep(1000);
                    HoverRig.ui().setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
                });
                back("the turn as it was set", () -> {
                    if (number(wasTurned)) HoverRig.shell("settings put system user_rotation " + wasTurned);
                    if (number(wasTurning)) HoverRig.shell("settings put system accelerometer_rotation " + wasTurning);
                });
            }
            if (letters != 1f) back("the letters", () -> HoverRig.shell(was.isEmpty() || was.equals("null")
                    ? "settings delete system font_scale" : "settings put system font_scale " + was));
            if (size != null) {
                back("the size", () -> HoverRig.shell("wm size reset"));
                back("the density", () -> HoverRig.shell("wm density reset"));
            }
            film.delete();
            sleep(2500);
        }
    }

    private static boolean number(String s) { return s.matches("\\d+"); }

    /** A step of the clean-up: what goes wrong in it is written down, and the steps after it still run. */
    private static void back(String what, Runnable step) {
        try {
            step.run();
        } catch (Throwable t) {
            android.util.Log.e("AvatarEmu", "sideways: could not put back " + what, t);
        }
    }

    private boolean lies() {
        android.graphics.Point p = new android.graphics.Point();
        rig.app.getSystemService(android.hardware.display.DisplayManager.class)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(p);
        return p.x > p.y;
    }

    /**
     * Asked with the viewer in front (the phone's own home screen never turns), and asked again until the screen lies and stays
     * lying. One ask is not enough: an ask that falls into the time Android holds the screen still for a new size is lost (runs
     * 52664794532, 52674511266), and a screen that lay down has stood up again 1.7 seconds later (run 52668711900). The turn makes
     * the viewer anew.
     */
    private void liesDown() {
        long start = SystemClock.uptimeMillis(), end = start + 60_000, next = 0, since = 0;
        int asked = 0, stoodUp = 0;
        while (true) {
            long now = SystemClock.uptimeMillis();
            if (lies()) {
                if (since == 0) since = now;
                if (now - since >= 3000) break;
            } else {
                if (since != 0) {
                    stoodUp++;
                    android.util.Log.w("AvatarEmu", "sideways: the screen stood up again " + (now - since) + " ms after it lay down; " + turnState());
                    since = 0;
                    next = 0;
                }
                if (now >= next) {
                    if (now >= end) throw new AssertionError("LOST: the screen lies down (asked " + asked + " times in "
                            + (now - start) + " ms, stood up again " + stoodUp + " times; " + turnState() + ")");
                    HoverRig.ui().setRotation(android.app.UiAutomation.ROTATION_FREEZE_90);
                    asked++;
                    next = now + 4000;
                    android.util.Log.i("AvatarEmu", "sideways: asked for the screen to lie down, time " + asked + ", " + (now - start) + " ms in");
                }
            }
            sleep(200);
        }
        android.util.Log.i("AvatarEmu", "sideways: the screen lies after " + asked + " asks and " + (SystemClock.uptimeMillis() - start)
                + " ms; it stood up again " + stoodUp + " times");
        until("the viewer, lying", 15_000, this::inFront);
    }

    /** What the phone says of its turn, for the log of a run that goes wrong. */
    private static String turnState() {
        StringBuilder b = new StringBuilder();
        try {
            b.append("user_rotation ").append(HoverRig.shell("settings get system user_rotation").trim())
                    .append(", accelerometer_rotation ").append(HoverRig.shell("settings get system accelerometer_rotation").trim());
            for (String line : HoverRig.shell("dumpsys window displays").split("\n")) {
                String l = line.trim();
                if ((l.contains("otation") || l.contains("mLastOrientation") || l.contains("mFocusedApp")) && b.length() < 1500) b.append(" | ").append(l);
            }
        } catch (Throwable t) {
            b.append(" (").append(t).append(')');
        }
        return b.toString();
    }

    /** The open sheet: nothing cut off, and Copy all reached. {@code caption} stands over one of its three facts. */
    private void walk(String how, float letters, int caption, String name, String dots) {
        sleep(2000);                                 // the sheet has come up and is still
        rig.shot("copy_" + how);
        View copy = said(rig.app.getString(R.string.details_copy));
        assertNotNull("Copy all", copy);
        StringBuilder facts = new StringBuilder();
        View fact = said(rig.app.getString(caption));
        assertNotNull("the three facts", fact);
        main(() -> {
            ViewGroup three = (ViewGroup) fact.getParent().getParent();
            assertEquals("three facts", 3, three.getChildCount());
            cut(three, facts);
            View picture = ((ViewGroup) three.getParent()).getChildAt(0);
            assertEquals("the picture is square", picture.getWidth(), picture.getHeight());
            if (letters == 1f) assertEquals("no taller than the picture", picture.getHeight(), three.getHeight(), 2f);
            cut(copy, facts);
            return null;
        });
        assertEquals("words cut off", "", facts.toString());
        int slides = 0;
        while (!whole(copy) && slides < 8) {
            HoverRig.quickDrag(rig.w / 2f, rig.h * 0.8f, rig.w / 2f, rig.h * 0.35f);
            slides++;
        }
        rig.shot("copy_" + how + "_end");
        android.util.Log.i("DetailsFit", how + ": " + rig.w + "x" + rig.h + " letters " + letters + ", whole after " + slides + " slides; cut: " + cut());
        assertTrue("whole after " + slides + " slides", whole(copy));
        Rect r = HoverRig.settled(copy);
        HoverRig.tapAt(r.centerX(), r.centerY());
        String has = main(() -> {
            android.content.ClipData d = open.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            return d == null ? "" : String.valueOf(d.getItemAt(0).getText());
        });
        assertTrue(has, has.contains(name) && has.contains(dots));
    }

    /** All of it on the screen, and none of it under the phone's own bar. */
    private boolean whole(View v) {
        return main(() -> {
            Rect r = new Rect();
            if (!v.isShown() || !v.getGlobalVisibleRect(r) || r.height() < v.getHeight() || r.width() < v.getWidth()) return false;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            android.view.WindowInsets in = open.getWindow().getDecorView().getRootWindowInsets();
            return at[1] >= 0 && at[1] + v.getHeight() <= rig.h - (in == null ? 0 : in.getSystemWindowInsetBottom());
        });
    }

    /** Every word in the sheet that does not fit its place, for the log; the three facts and the button are judged above. */
    private String cut() {
        return main(() -> {
            StringBuilder b = new StringBuilder();
            for (View w : HoverRig.windows()) if (w != open.getWindow().getDecorView()) cut(w, b);
            return b.length() == 0 ? "none" : b.toString();
        });
    }

    private static void cut(View v, StringBuilder b) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getLayout() != null) {
            TextView t = (TextView) v;
            android.text.Layout l = t.getLayout();
            boolean dots = l.getLineCount() > 0 && l.getEllipsisCount(l.getLineCount() - 1) > 0;
            boolean wide = false;
            for (int i = 0; i < l.getLineCount(); i++) wide |= l.getLineMax(i) > t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight() + 1;
            boolean low = l.getHeight() > t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom() + 1;
            boolean out = t.getTop() < 0 || t.getParent() instanceof ViewGroup && t.getBottom() > ((ViewGroup) t.getParent()).getHeight();
            if (dots || wide || low || out) b.append('[').append(t.getText()).append(']');
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) cut(((ViewGroup) v).getChildAt(i), b);
    }

    private int box() { return Math.round(132 * rig.app.getResources().getDisplayMetrics().density) + 1; }

    /** What stands in the sheet's box, once it is there. */
    private Bitmap small() {
        int px = box();
        View v = first(x -> x instanceof ImageView && ((ImageView) x).getDrawable() != null && x.isShown()
                && Math.abs(x.getWidth() - px) <= 2 && Math.abs(x.getHeight() - px) <= 2);
        if (v == null) return null;
        return main(() -> {
            android.graphics.drawable.Drawable d = ((ImageView) v).getDrawable();
            return d instanceof android.graphics.drawable.BitmapDrawable ? ((android.graphics.drawable.BitmapDrawable) d).getBitmap().copy(Bitmap.Config.ARGB_8888, false) : null;
        });
    }

    @Test public void itCanBeShared() {
        show(of(photo));
        assertTrue("Share", shown(called(rig.app.getString(R.string.library_action_share))));
    }

    @Test public void aSwipeDownPutsItAway() {
        show(of(photo));
        HoverRig.quickDrag(rig.w / 2f, rig.h * 0.35f, rig.w / 2f, rig.h * 0.8f);
        until("it closes", 4000, () -> open.isFinishing() || open.isDestroyed());
    }

    @Test public void aBrokenPictureSaysSoAndStays() {
        show(of(broken));
        int words = rig.app.getResources().getIdentifier("look_cannot_open", "string", rig.app.getPackageName());
        if (words == 0) words = rig.app.getResources().getIdentifier("look_cannot_open", "string", "com.fadcam");
        assertTrue("the viewer has its own words for it", words != 0);
        String say = rig.app.getString(words);
        until(say, 6000, () -> shown(said(say)));
        rig.shot("viewer_broken");
    }

    /** Only to look at: the player, whose sister this room is. */
    @Test public void thePlayerBesideIt() {
        rig.app.startActivity(new Intent(rig.app, com.fadcam.ui.player.PlayerActivity.class).setData(Uri.fromFile(photo))
                .putExtra("item_display_name", photo.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the player", 15_000, () -> HoverRig.byId(R.id.player_title) != null);
        sleep(1200);
        rig.shot("viewer_beside_player");
        HoverRig.shell("input keyevent 4");
        sleep(800);
    }

    // ---- finding and touching

    private ImageView picture() {
        ImageView v = (ImageView) called(rig.app.getString(R.string.image_viewer_title));
        assertNotNull("the picture", v);
        return v;
    }

    private float[] matrix() {
        ImageView v = picture();
        return main(() -> {
            float[] m = new float[9];
            v.getImageMatrix().getValues(m);
            return m;
        });
    }

    /** As it was read: the old viewer reads a picture larger than it is. */
    private float wide() {
        ImageView v = picture();
        return main(() -> (float) v.getDrawable().getIntrinsicWidth());
    }

    private View details() {
        View v = called(rig.app.getString(R.string.library_action_details));
        return v != null ? v : called(rig.app.getString(R.string.video_menu_info));
    }

    private interface Like { boolean is(View v); }

    private static View first(Like like) {
        return main(() -> {
            for (View w : HoverRig.windows()) {
                View v = in(w, like);
                if (v != null) return v;
            }
            return null;
        });
    }

    private static View in(View v, Like like) {
        if (like.is(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = in(((ViewGroup) v).getChildAt(i), like);
            if (f != null) return f;
        }
        return null;
    }

    private static View called(String words) {
        return first(v -> v.getContentDescription() != null && words.contentEquals(v.getContentDescription()));
    }

    private static View said(String words) {
        return first(v -> v instanceof TextView && words.contentEquals(((TextView) v).getText()));
    }

    private static View holding(String words) {
        return first(v -> v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().contains(words));
    }

    private static void doubleTap(float x, float y) {
        CameraRoomCase.doubleTap(x, y);
        sleep(900);
    }

    /** Two fingers side by side in the middle, moving apart. */
    private void spread(float from, float to) {
        long down = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] who = {new MotionEvent.PointerProperties(), new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] at = {new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()};
        for (int i = 0; i < 2; i++) {
            who[i].id = i;
            who[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            at[i].pressure = at[i].size = 1;
            at[i].y = rig.h / 2f;
        }
        int second = 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        for (int i = 0; i <= 13; i++) {
            float half = from + (to - from) * Math.max(0, Math.min(10, i - 1)) / 10f;
            at[0].x = rig.w / 2f - half;
            at[1].x = rig.w / 2f + half;
            int action = i == 0 ? MotionEvent.ACTION_DOWN : i == 1 ? MotionEvent.ACTION_POINTER_DOWN | second
                    : i == 12 ? MotionEvent.ACTION_POINTER_UP | second : i == 13 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, i == 0 || i == 13 ? 1 : 2, who, at, 0, 0, 1, 1, 0, 0,
                    InputDevice.SOURCE_TOUCHSCREEN, 0);
            HoverRig.ui().injectInputEvent(e, true);
            e.recycle();
            sleep(20);
        }
        sleep(500);
    }
}
