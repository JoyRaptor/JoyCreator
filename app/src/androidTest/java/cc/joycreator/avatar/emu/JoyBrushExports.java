package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.view.View;
import android.webkit.WebView;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The ways out of JoyBrush: every kind of file there is, each held against what the canvas shows. */
abstract class JoyBrushExports extends JoyBrushDaily {
    /** The most a place may be off, of 255: what is written without loss, and what is not. */
    private static final int WHOLE = 4, LOSSY = 12;

    int[] canvasShows;

    private Set<String> exports() throws Exception {
        Set<String> s = new HashSet<>();
        io(() -> {
            String dir = folder().prepareDir(Placement.What.EXPORT, null, null, null);
            for (JoyFs.Entry e : folder().fs.list(dir)) if (!e.dir) s.add(Placement.join(dir, e.name));
        });
        return s;
    }

    private void menu() {
        joybot("Files");
        press("Export…");
    }

    /** Presses the last button of an export, waits for its file in the Joy Creator folder and gives its bytes. */
    private byte[] file(String kind, String ends, Runnable go) throws Exception {
        Set<String> had = exports(), now = new HashSet<>();
        go.run();
        until(120_000, () -> {
            try {
                now.clear();
                now.addAll(exports());
                now.removeAll(had);
                return !now.isEmpty();
            } catch (Exception e) {
                return false;
            }
        });
        Emu.sleep(2000);
        check(now.size() == 1 && now.iterator().next().endsWith(ends), kind + ": one file ending in " + ends + " is in the Joy Creator folder " + now);
        if (now.isEmpty()) throw new AssertionError(kind + ": no file came");
        byte[][] raw = {null};
        String at = now.iterator().next();
        io(() -> raw[0] = folder().readAll(at));
        io(() -> folder().trash(at, System.currentTimeMillis()));
        return raw[0];
    }

    /** The file's picture at the same places of the drawing as the canvas was read, against what the canvas shows. */
    private void against(String kind, Bitmap b, int by) throws Exception {
        if (b == null) throw new AssertionError(kind + ": the file does not open as a picture");
        Emu.save(b, new java.io.File(out, "file-" + kind + ".png"));
        int[] r = pageRect();
        double k = b.getWidth() / (double) r[2];
        check(Math.abs(b.getHeight() - r[3] * k) <= 1, kind + ": the page's shape (" + b.getWidth() + " x " + b.getHeight() + " for a page of " + r[2] + " x " + r[3] + ")");
        int[] is = new int[places().length];
        for (int i = 0; i < is.length; i++)
            is[i] = around(b, (float) ((places()[i][0] - r[0]) * k), (float) ((places()[i][1] - r[1]) * k));
        same(canvasShows, is, by, kind + ": the file is what the canvas shows");
    }

    /** The page: {left, top, wide, tall}, in the drawing's own pixels. */
    int[] pageRect() throws Exception {
        Object r = call(get(jb, "canvas"), "getPageRect");
        return new int[]{(Integer) call(r, "getX"), (Integer) call(r, "getY"), (Integer) call(r, "getW"), (Integer) call(r, "getH")};
    }

    private static Bitmap decode(byte[] b) { return BitmapFactory.decodeByteArray(b, 0, b.length); }

    /** A new drawing, and a Joy Creator folder of the test's own for what is exported. */
    void newDrawingWithFolder(String dir) throws Exception {
        newDrawing(dir);
        jb.finish();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        openIt();
    }

    /** The file's picture on white paper: a PNG carries the paper only when Paper says so, and is see-through where nothing is painted. */
    private static Bitmap onPaper(Bitmap b) {
        if (b == null) return null;
        Bitmap p = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        p.eraseColor(0xFFFFFFFF);
        new Canvas(p).drawBitmap(b, 0, 0, null);
        return p;
    }

    /** Exported as a PNG, the page is what the canvas shows. */
    void exported(String shot) throws Exception {
        canvasShows = page(shot);
        int[] r = pageRect();
        for (int i = 0; i < canvasShows.length; i++) {                                      // (a place beside the page is not in the file)
            float x = places()[i][0] - r[0], y = places()[i][1] - r[1];
            if (x < 8 || y < 8 || x > r[2] - 8 || y > r[3] - 8) canvasShows[i] = 0;
        }
        menu();
        press("Choose a format");
        Emu.sleep(1500);
        against("png", onPaper(decode(file("PNG", ".png", () -> Emu.clickText("Export ", 10_000)))), WHOLE);
    }

    /** A new drawing, in a Joy Creator folder of the test's own: a photo, a layer in Multiply over it, words on top. */
    void aDrawing(String dir) throws Exception {
        newDrawingWithFolder(dir);
        step("a photo, Multiply over it, words on top", () -> {
            aPhoto();
            letGo();
            layers(true);
            press("Add a layer above");
            gradient();
            options();
            press("Blend: ");
            act(() -> press("Blend mode Multiply"));
            layers(false);
            press("Text: type words");
            Emu.clickText("The words to place on the drawing", 15_000);
            for (int i = 0; i < 24; i++) Emu.shell("input keyevent 67");
            Emu.shell("input text Joy");
            until(60_000, () -> Emu.focusedSays("Joy"));
            Emu.sleep(1000);
            Emu.clickText("=Place", 10_000);
            Emu.sleep(5000);
            letGo();
            canvasShows = page("1-canvas");
        });
    }

    void everyKind() {
        step("PNG", () -> {
            menu();
            press("Choose a format");
            Emu.sleep(1500);
            shot("2-formats");
            against("png", decode(file("PNG", ".png", () -> Emu.clickText("Export ", 10_000))), WHOLE);
        });
        for (String[] k : new String[][]{{"JPEG", ".jpg"}, {"WebP", ".webp"}}) step(k[0], () -> {
            menu();
            against(k[0], decode(file(k[0], k[1], () -> press("Export as " + k[0]))), LOSSY);
        });
        step("PSD", () -> {
            menu();
            against("psd", merged(file("PSD", ".psd", () -> press("Export as Photoshop"))), WHOLE);
        });
        step("SVG", () -> {
            menu();
            byte[] svg = file("SVG", ".svg", () -> press("Export as SVG"));
            int[] r = pageRect();
            against("svg", drawn(svg, r[2], r[3]), LOSSY);
        });
        step("the whole drawing, layers and all", () -> {
            menu();
            press("○  Layered file");
            byte[] ora = file("OpenRaster", ".ora", () -> press("Export  ›"));
            byte[] flat = null;
            int layers = 0;
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(ora))) {
                for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    if (e.getName().startsWith("data/")) layers++;
                    if (!e.getName().equals("mergedimage.png")) continue;
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[65536];
                    for (int n; (n = z.read(buf)) > 0; ) o.write(buf, 0, n);
                    flat = o.toByteArray();
                }
            }
            check(layers >= 3, "OpenRaster: each layer has a picture of its own (" + layers + ")");
            against("ora", flat == null ? null : decode(flat), WHOLE);
        });
    }

    /** A Photoshop file's own flat picture (8 bits a colour, rows packed or plain). */
    private static Bitmap merged(byte[] f) throws Exception {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(f));
        byte[] sign = new byte[4];
        in.readFully(sign);
        if (!new String(sign, "US-ASCII").equals("8BPS")) throw new AssertionError("not a Photoshop file");
        in.skipBytes(8);
        int planes = in.readUnsignedShort(), h = in.readInt(), w = in.readInt();
        in.skipBytes(4);
        for (int i = 0; i < 3; i++) in.skipBytes(in.readInt());
        boolean packed = in.readUnsignedShort() == 1;
        if (packed) in.skipBytes(2 * h * planes);
        byte[][] p = new byte[planes][w * h];
        for (int c = 0; c < planes; c++) {
            if (!packed) { in.readFully(p[c]); continue; }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; ) {
                int n = in.readByte();
                if (n >= 0) { in.readFully(p[c], y * w + x, n + 1); x += n + 1; }
                else if (n != -128) { byte v = in.readByte(); java.util.Arrays.fill(p[c], y * w + x, y * w + x + 1 - n, v); x += 1 - n; }
            }
        }
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (p[0][i] & 255) << 16 | (p[1][i] & 255) << 8 | p[2][i] & 255;
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    /** The SVG as a browser draws it, half the page's size. */
    private Bitmap drawn(byte[] svg, int w, int h) throws Exception {
        java.io.File at = new java.io.File(app.getCacheDir(), "daily.svg"), page = new java.io.File(app.getCacheDir(), "daily.html");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(at)) { o.write(svg); }
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(page)) {
            o.write(("<body style='margin:0;background:#fff'><img src='daily.svg' style='display:block;width:100vw'></body>").getBytes("UTF-8"));
        }
        WebView[] v = {null};
        boolean[] ready = {false};
        Emu.ins().runOnMainSync(() -> {
            WebView.enableSlowWholeDocumentDraw();
            v[0] = new WebView(jb);
            v[0].getSettings().setAllowFileAccess(true);
            v[0].setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            v[0].setWebViewClient(new android.webkit.WebViewClient() {
                @Override public void onPageFinished(WebView x, String u) { ready[0] = true; }
            });
            v[0].measure(View.MeasureSpec.makeMeasureSpec(w / 2, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h / 2, View.MeasureSpec.EXACTLY));
            v[0].layout(0, 0, w / 2, h / 2);
            v[0].loadUrl("file://" + page.getPath());
        });
        check(until(60_000, () -> ready[0]), "svg: a browser opens it");
        Emu.sleep(8000);
        Bitmap b = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888);
        Emu.ins().runOnMainSync(() -> { v[0].draw(new Canvas(b)); v[0].destroy(); });
        return b;
    }
}