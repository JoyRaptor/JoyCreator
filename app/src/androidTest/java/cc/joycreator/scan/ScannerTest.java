package cc.joycreator.scan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** The scanner reads codes however they lie, knows what they are, keeps them, and opens nothing by itself. */
@RunWith(AndroidJUnit4.class)
public class ScannerTest {

    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext();
    private final List<File> made = new ArrayList<>();
    private QRScannerActivity open;

    @After public void away() {
        if (open != null) ins.runOnMainSync(() -> open.finish());
        for (File f : made) {
            File[] in = f.listFiles();
            if (in != null) for (File x : in) x.delete();
            f.delete();
        }
    }

    private static Bitmap draw(String text, BarcodeFormat as, int w, int h, boolean light) throws Exception {
        BitMatrix m = new MultiFormatWriter().encode(text, as, w, h, as == BarcodeFormat.QR_CODE
                ? java.util.Collections.singletonMap(com.google.zxing.EncodeHintType.CHARACTER_SET, "UTF-8") : null);
        Bitmap b = Bitmap.createBitmap(m.getWidth(), m.getHeight(), Bitmap.Config.ARGB_8888);
        for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) b.setPixel(x, y, m.get(x, y) != light ? 0xFF101010 : 0xFFF2F2F2);
        return b;
    }

    /** On a table: turned, and with much round it. */
    private static Bitmap scene(Bitmap code, int w, int h, float turn) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(120, 104, 90));
        Matrix m = new Matrix();
        m.postTranslate(-code.getWidth() / 2f, -code.getHeight() / 2f);
        m.postRotate(turn);
        m.postTranslate(w / 2f, h / 2f);
        c.drawBitmap(code, m, null);
        return b;
    }

    @Test public void itReadsThemHoweverTheyLie() throws Exception {
        String t = "TEST grüß 日本 \"quoted\"\nsecond line";
        for (float turn : new float[]{0, 90, 180, 37})
            assertEquals("QR turned " + turn, t, Code.read(scene(draw(t, BarcodeFormat.QR_CODE, 400, 400, false), 1600, 1200, turn)).text);
        assertEquals("light on dark", "TEST light", Code.read(scene(draw("TEST light", BarcodeFormat.QR_CODE, 300, 300, true), 900, 1200, 0)).text);
        assertEquals("stripes", "4006381333931", Code.read(scene(draw("4006381333931", BarcodeFormat.EAN_13, 400, 160, false), 1200, 900, 0)).text);
        assertEquals("stripes on their side", "4006381333931", Code.read(scene(draw("4006381333931", BarcodeFormat.EAN_13, 400, 160, false), 1200, 900, 90)).text);
        assertEquals("AZTEC", Code.read(scene(draw("TEST", BarcodeFormat.AZTEC, 300, 300, false), 900, 900, 0)).format);
        assertNull("a picture of nothing", Code.read(scene(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), 800, 800, 0)));
    }

    /** As the camera gives them: brightness only, on its side, with something at the end of every line. */
    @Test public void itReadsWhatTheCameraSees() throws Exception {
        Bitmap b = scene(draw("4006381333931", BarcodeFormat.EAN_13, 400, 160, false), 720, 1280, 0);       // upright, as held
        int w = 1280, h = 720, stride = 1344;
        ByteBuffer y = ByteBuffer.allocateDirect(stride * h);
        for (int yy = 0; yy < h; yy++) for (int x = 0; x < w; x++)                                          // the sensor lies a quarter turn back
            y.put(yy * stride + x, (byte) Color.green(b.getPixel(h - 1 - yy, x)));
        byte[] light = QRScannerActivity.light(y, stride, w, h);
        Code c = Code.read(light, w, h, 90, 0);
        assertNotNull(c);
        assertEquals("4006381333931", c.text);
        assertNull("white on black is not looked for in the same go", Code.read(light, w, h, 90, 1));
        byte[] four = Code.turned(Code.turned(Code.turned(Code.turned(light, w, h, 90), h, w, 90), w, h, 90), h, w, 90);
        org.junit.Assert.assertArrayEquals("four quarter turns", light, four);
        org.junit.Assert.assertArrayEquals("and back", light, Code.turned(Code.turned(light, w, h, 90), h, w, 270));
        org.junit.Assert.assertArrayEquals("two halves", light, Code.turned(Code.turned(light, w, h, 180), w, h, 180));
    }

    @Test public void itKnowsWhatTheyAre() {
        Code link = Code.of("https://www.example.com/path?x=1", "QR_CODE");
        assertEquals(R.string.scan_kind_link, link.kind);
        assertEquals("the site is what one looks at", "www.example.com", link.big);
        assertEquals("https://www.example.com/path?x=1", link.doing.getDataString());
        for (String bad : new String[]{"javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/x"}) assertNull(bad, Code.of(bad, "QR_CODE").doing);
        Code wifi = Code.of("WIFI:T:WPA;S:TEST net;P:pass\\;word1;;", "QR_CODE");
        assertEquals(R.string.scan_kind_wifi, wifi.kind);
        assertEquals("TEST net", wifi.big);
        assertEquals("pass;word1", wifi.password);
        assertNotNull(wifi.doing);
        assertNull("an open one has no password", Code.of("WIFI:T:nopass;S:TEST;;", "QR_CODE").password);
        assertNotNull("a password no network takes: by hand", Code.of("WIFI:T:WPA;S:TEST;P:x;;", "QR_CODE").doing);
        assertEquals(Intent.ACTION_DIAL, Code.of("tel:+15550100", "QR_CODE").doing.getAction());
        assertEquals(Intent.ACTION_SENDTO, Code.of("mailto:test@example.com?subject=Hi", "QR_CODE").doing.getAction());
        assertEquals(R.string.scan_kind_place, Code.of("geo:48.8582,2.2945", "QR_CODE").kind);
        Code person = Code.of("BEGIN:VCARD\nVERSION:3.0\nN:Tester;Tess\nTEL:+15550100\nEND:VCARD", "QR_CODE");
        assertEquals(R.string.scan_kind_person, person.kind);
        assertEquals("+15550100", person.doing.getStringExtra(ContactsContract.Intents.Insert.PHONE));
        assertEquals(R.string.scan_kind_event, Code.of("BEGIN:VEVENT\nSUMMARY:TEST\nDTSTART:20270101T100000Z\nEND:VEVENT", "QR_CODE").kind);
        assertEquals(R.string.scan_kind_product, Code.of("4006381333931", "EAN_13").kind);
        assertEquals(R.string.scan_kind_book, Code.of("9780306406157", "EAN_13").kind);
        Code words = Code.of("just words", "QR_CODE");
        assertEquals(R.string.scan_kind_text, words.kind);
        assertNull(words.doing);
    }

    @Test public void itKeepsThemAndReadsOldOnes() throws Exception {
        String t = "TEST \"q\" \\ \n tab\t end 日本";
        File jpg = ScanStore.keep(app, Code.of(t, "QR_CODE"), draw("TEST in the picture", BarcodeFormat.QR_CODE, 400, 400, false));
        assertNotNull(jpg);
        made.add(jpg.getParentFile());
        File two = ScanStore.keep(app, Code.of("TEST two", "QR_CODE"), draw("TEST two", BarcodeFormat.QR_CODE, 400, 400, false));
        made.add(two.getParentFile());
        assertFalse("two in one second", jpg.equals(two));
        assertEquals(t, ScanStore.of(app, Uri.fromFile(jpg)).text);
        assertTrue(Math.abs(ScanStore.when(Uri.fromFile(jpg)) - System.currentTimeMillis()) < 60_000);

        File words = new File(jpg.getParentFile(), "metadata.json");
        try (FileOutputStream out = new FileOutputStream(words)) {       // as FadCam wrote it
            out.write("{\"rawValue\":\"TEST \\\"old\\\"\",\"format\":\"EAN_13\",\"timestamp\":\"20250102_030405\"}".getBytes());
        }
        assertEquals("TEST \"old\"", ScanStore.of(app, Uri.fromFile(jpg)).text);
        assertEquals("EAN 13", ScanStore.of(app, Uri.fromFile(jpg)).formatWords());
        assertTrue(words.delete());
        assertEquals("the words gone: read from the picture again", "TEST in the picture", ScanStore.of(app, Uri.fromFile(jpg)).text);
    }

    // ---- the screen ------------------------------------------------------------------------------------

    private View find(int id) {
        AtomicReference<View> at = new AtomicReference<>();
        ins.runOnMainSync(() -> {
            for (View w : WindowInspector.getGlobalWindowViews()) {
                View v = w.findViewById(id);
                if (v != null && v.isShown()) at.set(v);
            }
        });
        return at.get();
    }

    private void until(String what, java.util.concurrent.Callable<Boolean> is) throws Exception {
        for (long end = SystemClock.elapsedRealtime() + 12_000; SystemClock.elapsedRealtime() < end; SystemClock.sleep(100)) if (is.call()) return;
        shot("fail");
        throw new AssertionError(what);
    }

    private List<File> kept() {
        File[] all = new File(com.fadcam.utils.RecordingStoragePaths.getInternalBaseDir(app), "MiniApps/QRScanner").listFiles();
        return new ArrayList<>(all == null ? java.util.Arrays.<File>asList() : java.util.Arrays.asList(all));
    }

    private void shot(String name) throws Exception {
        File dir = new File(app.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "fan");
        dir.mkdirs();
        Bitmap b = ins.getUiAutomation().takeScreenshot();
        if (b == null) return;
        try (FileOutputStream out = new FileOutputStream(new File(dir, "scan_" + name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    @Test public void theCardComesUpAndTheLookingGoesOn() throws Exception {
        List<File> before = kept();
        ins.getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.CAMERA);
        open = (QRScannerActivity) ins.startActivitySync(new Intent(app, QRScannerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the hint", () -> find(R.id.scan_hint) != null && ((TextView) find(R.id.scan_hint)).getText().length() > 0);
        SystemClock.sleep(3000);
        shot("1_looking");
        assertNotNull(find(R.id.scan_picture));
        String[] codes = {"https://www.example.com/menu?table=4", "WIFI:T:WPA;S:TEST cafe;P:latte-1234;;", "TEST only words on this one"};
        int n = 1;
        for (String t : codes) {
            Bitmap b = draw(t, BarcodeFormat.QR_CODE, 400, 400, false);
            Thread by = new Thread(() -> open.keep(Code.of(t, "QR_CODE"), b));
            by.start();
            until("the card", () -> find(R.id.scan_card) != null);
            SystemClock.sleep(1200);
            shot(++n + "_" + (n == 2 ? "link" : n == 3 ? "wifi" : "words"));
            assertEquals(Code.of(t, "QR_CODE").big, ((TextView) find(R.id.scan_card_big)).getText().toString());
            assertEquals("a button only where there is something to do", Code.of(t, "QR_CODE").doing != null, find(R.id.scan_card_do) != null);
            assertTrue("nothing opened by itself", open.hasWindowFocus() || find(R.id.scan_card) != null);
            by.join();
            ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            until("closed", () -> find(R.id.scan_card) == null);
            assertFalse("Back closes the card, not the scanner", open.isFinishing());
        }
        List<File> now = kept();
        now.removeAll(before);
        made.addAll(now);                         // only what this made: the others are somebody's
        assertEquals("each of them kept", 3, now.size());
    }
}
