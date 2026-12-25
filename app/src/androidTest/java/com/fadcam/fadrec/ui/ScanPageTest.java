package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.ins;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.ui.miniapps.QRScannerActivity;
import com.fadcam.utils.RecordingStoragePaths;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The scanner, by what a person touches; its parts are found by name, so the same test asks the old one and the new one.
 * What the old one did not do fails there (FREE-1, "Small tools"). The code comes from a picture: no camera sees one here.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class ScanPageTest {
    private HoverRig rig;
    private Activity open;
    private File picture;
    private Instrumentation.ActivityMonitor gallery;
    private final Set<String> before = new HashSet<>();

    @Before public void ready() {
        rig = new HoverRig();
        ins().getUiAutomation().grantRuntimePermission(rig.app.getPackageName(), Manifest.permission.CAMERA);
        picture = new File(rig.app.getFilesDir(), "test-scan.png");
        before.addAll(Arrays.asList(scans()));
        open = ins().startActivitySync(new Intent(rig.app, QRScannerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the scanner", 15_000, () -> open.hasWindowFocus());
        sleep(2500);
    }

    @After public void away() {
        if (gallery != null) ins().removeMonitor(gallery);
        main(() -> { open.finish(); return null; });
        picture.delete();
        for (String s : scans()) if (!before.contains(s)) {
            File d = new File(folder(), s);
            File[] in = d.listFiles();
            if (in != null) for (File f : in) f.delete();
            d.delete();
        }
        sleep(500);
    }

    private File folder() {
        return new File(new File(RecordingStoragePaths.getInternalBaseDir(rig.app), Constants.RECORDING_SUBDIR_MINIAPPS),
                Constants.RECORDING_SUBDIR_MINIAPPS_QR);
    }

    private String[] scans() {
        String[] s = folder().list();
        return s == null ? new String[0] : s;
    }

    private View part(String name) {
        int id = rig.app.getResources().getIdentifier(name, "id", rig.app.getPackageName());
        return id == 0 ? null : byId(id);
    }

    private String said(String name) {
        View v = part(name);
        return !shown(v) ? null : main(() -> ((TextView) v).getText().toString());
    }

    private static Bitmap code(String words, BarcodeFormat kind, int w, int h, int ink, int paper) throws Exception {
        BitMatrix m = new MultiFormatWriter().encode(words, kind, w, h);
        Bitmap b = Bitmap.createBitmap(m.getWidth(), m.getHeight(), Bitmap.Config.ARGB_8888);
        for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) b.setPixel(x, y, m.get(x, y) ? ink : paper);
        return b;
    }

    /** The Gallery button, and this picture picked in it. */
    private void pick(Bitmap b) throws Exception {
        try (FileOutputStream o = new FileOutputStream(picture)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        if (gallery != null) ins().removeMonitor(gallery);
        IntentFilter f = new IntentFilter(Intent.ACTION_GET_CONTENT);
        f.addCategory(Intent.CATEGORY_OPENABLE);
        f.addDataType("image/*");
        gallery = ins().addMonitor(f, new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(picture))), true);
        tap(part("qr_gallery"));
        until("the gallery is asked", 5000, () -> gallery.getHits() > 0);
    }

    // ---- what it always did

    @Test public void a1_aPictureIsReadKeptAndCopied() throws Exception {
        rig.shot("scan_looking");
        pick(code("TEST hello 1225", BarcodeFormat.QR_CODE, 500, 500, Color.BLACK, Color.WHITE));
        until("its words", 8000, () -> "TEST hello 1225".equals(said("qr_result_text")));
        sleep(900);
        rig.shot("scan_words");
        assertEquals("QR CODE", said("qr_result_format"));
        until("it is kept", 5000, () -> scans().length > before.size());
        sleep(1000);
        String mine = null;
        for (String s : scans()) if (!before.contains(s)) mine = s;
        assertNotNull(mine);
        assertTrue(mine, mine.matches("\\d{8}_\\d{6}"));
        JSONObject j = new JSONObject(new String(Files.readAllBytes(new File(new File(folder(), mine), "metadata.json").toPath()), StandardCharsets.UTF_8));
        assertEquals("TEST hello 1225", j.getString("rawValue"));
        assertEquals("QR_CODE", j.getString("format"));
        assertEquals(mine, j.getString("timestamp"));
        assertTrue("its picture", new File(new File(folder(), mine), "FadCam_MiniApps_QRScanner_" + mine + ".jpg").length() > 500);
        tap(part("qr_btn_copy"));
        sleep(500);
        assertEquals("TEST hello 1225", main(() -> String.valueOf(rig.app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText())));
        tap(part("qr_btn_scan_again"));
        until("it looks again", 4000, () -> said("qr_result_text") == null);
    }

    @Test public void a2_aBarcodeIsRead() throws Exception {
        pick(code("4006381333931", BarcodeFormat.EAN_13, 600, 240, Color.BLACK, Color.WHITE));
        until("its number", 8000, () -> "4006381333931".equals(said("qr_result_text")));
        assertEquals("EAN 13", said("qr_result_format"));
    }

    @Test public void a3_aPictureWithoutACode() throws Exception {
        Bitmap b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF7C3AED);
        pick(b);
        sleep(1200);
        rig.shot("scan_nothing");
        assertEquals(null, said("qr_result_text"));
        assertFalse(open.isFinishing());
    }

    // ---- new

    @Test public void b1_aLinkCanBeOpened() throws Exception {
        pick(code("https://example.com/a?b=1", BarcodeFormat.QR_CODE, 500, 500, Color.BLACK, Color.WHITE));
        until("the link", 8000, () -> "https://example.com/a?b=1".equals(said("qr_result_text")));
        sleep(900);
        rig.shot("scan_link");
        IntentFilter f = new IntentFilter(Intent.ACTION_VIEW);
        f.addDataScheme("https");
        Instrumentation.ActivityMonitor web = ins().addMonitor(f, new Instrumentation.ActivityResult(Activity.RESULT_OK, null), true);
        assertTrue("a button to open it", shown(part("qr_btn_open")));
        tap(part("qr_btn_open"));
        until("it is opened", 5000, () -> web.getHits() > 0);
        ins().removeMonitor(web);
    }

    @Test public void b2_aBarcodeOnItsSide() throws Exception {
        Bitmap b = code("4006381333931", BarcodeFormat.EAN_13, 600, 240, Color.BLACK, Color.WHITE);
        Matrix turn = new Matrix();
        turn.postRotate(90);
        pick(Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), turn, false));
        until("its number", 8000, () -> "4006381333931".equals(said("qr_result_text")));
    }

    @Test public void b3_whiteOnBlack() throws Exception {
        pick(code("TEST at night", BarcodeFormat.QR_CODE, 500, 500, Color.WHITE, Color.BLACK));
        until("its words", 8000, () -> "TEST at night".equals(said("qr_result_text")));
    }
}
