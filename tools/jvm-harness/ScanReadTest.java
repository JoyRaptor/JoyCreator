import cc.joycreator.scan.CodeKind;
import cc.joycreator.scan.CodeReader;
import cc.joycreator.scan.CodeWords;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** The scanner without a phone: every kind of code, however the camera or the picture is turned, and what is made of the words. */
public final class ScanReadTest {
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    private static byte[] luma(BitMatrix m, int w, int h) {
        byte[] out = new byte[w * h];
        Arrays.fill(out, (byte) 225);
        int x0 = (w - m.getWidth()) / 2, y0 = (h - m.getHeight()) / 2;
        for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) if (m.get(x, y)) out[(y + y0) * w + x + x0] = 30;
        return out;
    }

    /** As a camera held the other way would give it: turning it by {@code turn} makes it upright. Its rows are longer than the picture. */
    private static ByteBuffer camera(byte[] up, int w, int h, int turn, int stride) {
        boolean side = turn % 180 != 0;
        int cw = side ? h : w, ch = side ? w : h;
        byte[] out = new byte[(ch - 1) * stride + cw];         // the last row ends with the picture
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int cx = turn == 90 ? y : turn == 180 ? w - 1 - x : turn == 270 ? cw - 1 - y : x;
            int cy = turn == 90 ? ch - 1 - x : turn == 180 ? h - 1 - y : turn == 270 ? x : y;
            out[cy * stride + cx] = up[y * w + x];
        }
        return ByteBuffer.wrap(out);
    }

    private static boolean is(Result r, String words, BarcodeFormat kind) {
        return r != null && words.equals(r.getText()) && r.getBarcodeFormat() == kind;
    }

    private static CodeKind kind(String words, String format, CodeKind.Kind want, String big) {
        CodeKind k = CodeKind.of(words, format);
        check(want + ": " + words.replace('\n', ' ') + " -> " + k.kind + ", " + k.big, k.kind == want && java.util.Objects.equals(big, k.big));
        return k;
    }

    public static void main(String[] a) throws Exception {
        Object[][] all = {{BarcodeFormat.QR_CODE, "https://example.com/a", 300, 300}, {BarcodeFormat.EAN_8, "96385074", 300, 120},
                {BarcodeFormat.EAN_13, "4006381333931", 400, 160}, {BarcodeFormat.UPC_A, "036000291452", 400, 160},
                {BarcodeFormat.UPC_E, "04252614", 300, 120}, {BarcodeFormat.CODE_39, "JOY-39", 460, 140},
                {BarcodeFormat.CODE_93, "JOY93", 400, 140}, {BarcodeFormat.CODE_128, "Joy 128", 400, 140},
                {BarcodeFormat.AZTEC, "Aztec joy", 300, 300}, {BarcodeFormat.PDF_417, "A ticket", 460, 200}};
        MultiFormatWriter pen = new MultiFormatWriter();
        for (Object[] o : all) {
            BarcodeFormat kind = (BarcodeFormat) o[0];
            BitMatrix m = pen.encode((String) o[1], kind, (Integer) o[2], (Integer) o[3]);
            check(kind + " is read", is(CodeReader.frame(luma(m, 640, 480), 640, 480), (String) o[1], kind));
        }
        check("Data Matrix is among them", CodeReader.KINDS.contains(BarcodeFormat.DATA_MATRIX) && CodeReader.KINDS.size() == 11);

        BitMatrix bar = pen.encode("4006381333931", BarcodeFormat.EAN_13, 400, 160);
        byte[] up = luma(bar, 480, 360);
        for (int turn : new int[]{0, 90, 180, 270}) {
            boolean side = turn % 180 != 0;
            int cw = side ? 360 : 480, ch = side ? 480 : 360;
            byte[] back = CodeReader.upright(camera(up, 480, 360, turn, cw + 24), cw + 24, cw, ch, turn);
            check("a camera turned by " + turn + " is set upright", Arrays.equals(up, back));
        }

        int[] dots = new int[360 * 480], night = new int[300 * 300];
        for (int y = 0; y < 360; y++) for (int x = 0; x < 480; x++) dots[x * 360 + 359 - y] = 0xFF000000 | (up[y * 480 + x] & 255) * 0x010101;
        check("a barcode on its side in a picture", is(CodeReader.picture(dots, 360, 480), "4006381333931", BarcodeFormat.EAN_13));
        BitMatrix q = pen.encode("at night", BarcodeFormat.QR_CODE, 300, 300);
        for (int i = 0; i < night.length; i++) night[i] = q.get(i % 300, i / 300) ? 0xFFFFFFFF : 0xFF101010;
        check("white on black", is(CodeReader.picture(night, 300, 300), "at night", BarcodeFormat.QR_CODE));
        boolean nightSeen = false, sideSeen = false;
        byte[] dark = new byte[300 * 300], side = new byte[360 * 480];
        for (int i = 0; i < dark.length; i++) dark[i] = (byte) night[i];
        for (int i = 0; i < side.length; i++) side[i] = (byte) dots[i];
        for (int nth = 0; nth < 2; nth++) {
            nightSeen |= is(CodeReader.frame(dark, 300, 300, nth), "at night", BarcodeFormat.QR_CODE);
            sideSeen |= is(CodeReader.frame(side, 360, 480, nth), "4006381333931", BarcodeFormat.EAN_13);
        }
        check("the camera reads white on black within two pictures", nightSeen);
        check("and a barcode on its side", sideSeen);
        java.util.Random grain = new java.util.Random(7);
        BitMatrix big = pen.encode("a large dim photo", BarcodeFormat.QR_CODE, 1200, 1200);
        int[] rough = new int[1200 * 1200];
        for (int i = 0; i < rough.length; i++) {
            int v = Math.max(0, Math.min(255, (big.get(i % 1200, i / 1200) ? 60 : 170) + (int) (grain.nextGaussian() * 30)));
            rough[i] = 0xFF000000 | v * 0x010101;
        }
        check("a large picture full of grain", is(CodeReader.picture(rough, 1200, 1200), "a large dim photo", BarcodeFormat.QR_CODE));

        kind("https://example.com/a?b=1", "QR_CODE", CodeKind.Kind.LINK, "example.com");
        kind("https://bank.example@evil.example/x", "QR_CODE", CodeKind.Kind.LINK, "evil.example");
        CodeKind wifi = kind("WIFI:T:WPA;S:Studio Net;P:joy\\;123;;", "QR_CODE", CodeKind.Kind.WIFI, "Studio Net");
        check("its password", "joy;123".equals(wifi.password()) && "WPA".equals(wifi.security()));
        check("an open network has none", CodeKind.of("WIFI:T:nopass;S:Cafe;;", "QR_CODE").password() == null);
        kind("tel:+15550100", "QR_CODE", CodeKind.Kind.PHONE, "+15550100");
        kind("smsto:+15550100:hello", "QR_CODE", CodeKind.Kind.MESSAGE, "+15550100");
        kind("mailto:joy@example.com?subject=Hi", "QR_CODE", CodeKind.Kind.EMAIL, "joy@example.com");
        kind("geo:48.8584,2.2945", "QR_CODE", CodeKind.Kind.PLACE, "48.858400,2.294500");
        kind("BEGIN:VCARD\nVERSION:3.0\nN:Bot;Joy\nFN:Joy Bot\nTEL:+15550100\nEND:VCARD", "QR_CODE", CodeKind.Kind.PERSON, "Joy Bot");
        kind("BEGIN:VEVENT\nSUMMARY:Premiere\nDTSTART:20270101T200000Z\nEND:VEVENT", "QR_CODE", CodeKind.Kind.EVENT, "Premiere");
        kind("4006381333931", "EAN_13", CodeKind.Kind.PRODUCT, null);
        kind("9783161484100", "EAN_13", CodeKind.Kind.BOOK, null);
        kind("4006381333931", "CODE_128", CodeKind.Kind.WORDS, null);
        for (String s : new String[]{"hello", "javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/a", "market://details?id=x", "BEGIN:VEVENT\nSUMMARY:half"}) {
            check("only words: " + s.replace('\n', ' '), CodeKind.of(s, "QR_CODE").kind == CodeKind.Kind.WORDS && CodeKind.of(s, "QR_CODE").big == null);
        }
        check("a kind of code nobody knows", CodeKind.of("hello", "ODD").kind == CodeKind.Kind.WORDS);

        check("nothing in an empty picture", CodeReader.picture(new int[10000], 100, 100) == null && CodeReader.frame(new byte[10000], 100, 100) == null);

        check("the badge", "EAN 13".equals(CodeWords.badge("EAN_13")) && "QR CODE".equals(CodeWords.badge("QR_CODE")));
        check("a link can be opened", "https://example.com/a?b=1".equals(CodeWords.link(" https://example.com/a?b=1 "))
                && "HTTP://EXAMPLE.COM".equals(CodeWords.link("HTTP://EXAMPLE.COM")) && "https://www.example.com".equals(CodeWords.link("www.example.com")));
        check("anything else cannot", CodeWords.link("hello") == null && CodeWords.link("javascript:alert(1)") == null && CodeWords.link("intent://x") == null
                && CodeWords.link("file:///sdcard/a") == null && CodeWords.link("see https://example.com") == null && CodeWords.link("https://a.b\nc") == null
                && CodeWords.link("https://") == null && CodeWords.link("") == null);
        check("kept as before", "{\"rawValue\":\"a \\\"b\\\" \\\\ \\n\\u0007 \u00e9\",\"format\":\"QR_CODE\",\"timestamp\":\"20261225_101112\"}"
                .equals(CodeWords.kept("a \"b\" \\ \n\u0007 \u00e9", "QR_CODE", "20261225_101112")));

        System.out.println("ScanReadTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
