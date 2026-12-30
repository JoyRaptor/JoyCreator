package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.provider.MediaStore;

import androidx.documentfile.provider.DocumentFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.utils.PhotoStorageHelper;
import com.fadcam.utils.PhotoStorageHelper.ShotSource;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Where a photo is kept, under what name and as what, for every way one is taken and every place a person can choose: none may ever
 * end up anywhere new. Emulator only: it empties the app's own picture folders and the folder JoyTest.
 */
@RunWith(AndroidJUnit4.class)
public class PhotoPlacesTest {
    private static final String TIME = " \\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d( \\d+| \\(\\d+\\))?\\.jpg";
    private static final ShotSource[] ALL = {ShotSource.BACK, ShotSource.SELFIE, ShotSource.FADREC};
    private static final String[] ROOM = {"FadShot/Back", "FadShot/Selfie", "FadShot/FadRec"}, NAME = {"Photo", "Selfie", "Screenshot"};

    private final Context app = Emu.ins().getTargetContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final File own = new File(app.getExternalFilesDir(null), "Joy Creator"), out = Emu.dir("photos");
    private final Bitmap picture = picture();

    @Before public void clean() {
        Assume.assumeTrue("SKIPPED: emulators only", android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"));
        tidy();
    }

    @After public void tidy() {
        prefs.setCustomStorageUri(null);
        prefs.sharedPreferences.edit().remove(Constants.PREF_WATERMARK_OPTION).remove(Constants.PREF_WATERMARK_CUSTOM_TEXT).commit();
        clear(new File(own, "FadShot"));
    }

    @Test public void inTheAppsOwnFolder() {
        for (int i = 0; i < ALL.length; i++) {
            isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), i);
            isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), i);
            assertEquals("two in one minute are two files", 2, new File(own, ROOM[i]).list().length);
        }
        isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture), 0);
        isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, true), 0);
        isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, true, ShotSource.SELFIE, "f/1.8"), 1);
        assertFalse("the picture is the caller's to let go", picture.isRecycled());
    }

    @Test public void inAFolderOfThePersons() throws Exception {
        Uri tree = folder();
        prefs.setCustomStorageUri(tree.toString());
        for (int i = 0; i < ALL.length; i++) {
            isPicked(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), "", i);
            isPicked(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), "", i);
        }
        // with a Recordings folder in it, that is where they may go
        DocumentFile root = DocumentFile.fromTreeUri(app, tree);
        assertNotNull(root.createDirectory("Recordings"));
        for (int i = 0; i < ALL.length; i++) {
            isPicked(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), "(Recordings/)?", i);
        }
        // the same folder picked in the days when each kind had a room
        SharedPreferences joy = app.getSharedPreferences("joy_folder", Context.MODE_PRIVATE);
        joy.edit().putString("tree_uri", "content://nowhere/tree/none").commit();
        try {
            for (int i = 0; i < ALL.length; i++) {
                isPicked(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), ROOM[i] + "/", i);
                isPicked(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), ROOM[i] + "/", i);
            }
        } finally {
            joy.edit().putString("tree_uri", tree.toString()).commit();
        }
        assertFalse("nothing went into the app's own folder", new File(own, "FadShot").exists());

        // a save that fails there leaves nothing behind
        int before = root.listFiles().length + count(root.findFile("Recordings"));
        assertNull(PhotoStorageHelper.saveJpegBitmap(app, gone(), false, ShotSource.BACK));
        assertEquals("no empty picture stays in the picked folder", before, root.listFiles().length + count(root.findFile("Recordings")));
    }

    @Test public void aFolderOutOfReachMeansTheAppsOwn() {
        String[] away = {"content://nowhere/tree/none", "content://com.android.externalstorage.documents/tree/primary%3ANotOurs", "junk", " "};
        for (String lost : away) {
            prefs.setCustomStorageUri(lost);
            for (int i = 0; i < ALL.length; i++) isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ALL[i]), i);
        }
    }

    @Test public void whenNoFolderCanBeMade() throws Exception {
        own.mkdirs();
        File inTheWay = new File(own, "FadShot");
        assertTrue(inTheWay.createNewFile());
        try {
            for (ShotSource s : ALL) assertNull("no folder can be made", PhotoStorageHelper.saveJpegBitmap(app, picture, true, s));
        } finally {
            inTheWay.delete();
        }
        isOwn(PhotoStorageHelper.saveJpegBitmap(app, picture, false, ShotSource.BACK), 0);
    }

    @Test public void aPictureThatCannotBeWrittenLeavesNoFile() {
        assertNull(PhotoStorageHelper.saveJpegBitmap(app, gone(), false, ShotSource.BACK));
        assertEquals("leaves no empty file", 0, new File(own, ROOM[0]).list().length);
    }

    /** The files are kept with the run: the same picture and words must give the same bytes before and after a change to the code. */
    @Test public void theStamp() throws Exception {
        byte[] plain = kept("plain", "badge_fadcam", "", false, null);
        assertArrayEquals("no stamp when none is wanted", plain, kept("none", "no_watermark", "Words", true, "f/1.8"));
        byte[] badge = kept("badge", "badge_fadcam", "", true, null), words = kept("words", "badge_fadcam", " Second row\nThird ", true, "f/1.8  ISO 100");
        assertFalse("the stamp is drawn", java.util.Arrays.equals(plain, badge));
        assertFalse("with the person's words", java.util.Arrays.equals(badge, words));
        kept("time", "timestamp", "", true, null);
        kept("both", "timestamp_fadcam", "Second row", true, "f/1.8");
        kept("unknown", "something_else", "", true, null);
        Bitmap small = Bitmap.createScaledBitmap(picture, 320, 240, true);
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, "badge_fadcam").commit();
        copy(PhotoStorageHelper.saveJpegBitmap(app, small, true), "small");
    }

    // ----

    private byte[] kept(String as, String option, String words, boolean stamp, String more) throws Exception {
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, option).putString(Constants.PREF_WATERMARK_CUSTOM_TEXT, words).commit();
        return copy(PhotoStorageHelper.saveJpegBitmap(app, picture, stamp, ShotSource.BACK, more), as);
    }

    private byte[] copy(Uri photo, String as) throws Exception {
        assertNotNull(as, photo);
        byte[] all = bytes(photo);
        try (FileOutputStream o = new FileOutputStream(new File(out, as + ".jpg"))) { o.write(all); }
        return all;
    }

    private void isOwn(Uri photo, int i) {
        assertNotNull(photo);
        assertEquals("file", photo.getScheme());
        String at = photo.getPath(), start = app.getExternalFilesDir(null).getPath() + "/Joy Creator/" + ROOM[i] + "/";
        assertTrue(at, at.startsWith(start) && at.substring(start.length()).matches(NAME[i] + TIME));
        isPicture(photo);
        assertEquals("not told to the gallery", 0, inGallery(new File(at).getName(), "%/Android/data/%"));
        note("own: " + ROOM[i] + "/" + new File(at).getName());
    }

    private void isPicked(Uri photo, String room, int i) {
        assertNotNull(photo);
        assertEquals("com.android.externalstorage.documents", photo.getAuthority());
        String at = Uri.decode(photo.toString());
        at = at.substring(at.indexOf("/document/") + 10);
        assertTrue(at, at.matches("primary:JoyTest/" + room + NAME[i] + TIME));
        assertEquals("image/jpeg", app.getContentResolver().getType(photo));
        isPicture(photo);
        note("picked: " + at);
    }

    private void isPicture(Uri photo) {
        byte[] b = bytes(photo);
        assertTrue("a JPEG", b.length > 1000 && b[0] == (byte) 0xFF && b[1] == (byte) 0xD8);
        Bitmap read = BitmapFactory.decodeByteArray(b, 0, b.length);
        assertEquals(picture.getWidth() + "x" + picture.getHeight(), read.getWidth() + "x" + read.getHeight());
    }

    private int inGallery(String name, String path) {
        try (Cursor c = app.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"_id"},
                "_display_name=? AND _data LIKE ?", new String[]{name, path}, null)) {
            return c == null ? 0 : c.getCount();
        }
    }

    private byte[] bytes(Uri u) {
        try (InputStream in = app.getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] some = new byte[16384];
            for (int n; (n = in.read(some)) > 0; ) b.write(some, 0, n);
            return b.toByteArray();
        } catch (Exception e) {
            throw new AssertionError(u.toString(), e);
        }
    }

    /** Each place a photo went, without the time, for holding one run against another. */
    private void note(String line) {
        try (FileOutputStream o = new FileOutputStream(new File(out, "places.txt"), true)) {
            o.write((line.replaceAll("\\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d", "DATE") + "\n").getBytes("UTF-8"));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private Uri folder() throws Exception {
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        return JoyFolderHome.treeUri(app);
    }

    private static int count(DocumentFile dir) { return dir == null ? 0 : dir.listFiles().length; }

    private static Bitmap gone() {
        Bitmap b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        b.recycle();
        return b;
    }

    private static Bitmap picture() {
        Bitmap b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 1200, 900, 0xFF204060, 0xFFE0A040, Shader.TileMode.CLAMP));
        new Canvas(b).drawRect(0, 0, 1200, 900, p);
        return b;
    }

    private static void clear(File dir) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) clear(f);
        dir.delete();
    }
}
