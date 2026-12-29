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

import com.fadcam.R;
import com.fadcam.ui.ImageViewerActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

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
        until("the viewer", 15_000, () -> open.hasWindowFocus());
        sleep(1500);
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
        until("Detect's own sheet", 5000, () -> said(rig.app.getString(R.string.forensics_evidence_details)) != null);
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
        until("the player", 15_000, () -> shown(HoverRig.byId(R.id.player_title)));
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
