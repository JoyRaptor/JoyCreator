package cc.joycreator.cards;

import com.fadcam.ui.faditor.slides.SlideContract;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * An HTML file from the phone, as a card's text: its letters, its size, and what isn't one.
 * Run: bash tools/jvm-harness/run-htmlfile.sh
 */
public final class HtmlFileTest {

    private static final String WORDS = "Grüße, café, “ça va” €5", FAR = "日本語のカード", KOREAN = "안녕하세요", RUSSIAN = "Привет, мир", GREEK = "Καλημέρα";
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    private static void same(String what, String want, HtmlFile got) {
        check(what + (want.equals(got.text) ? "" : ": " + got.trouble + " " + (got.text == null ? "" : got.text.substring(0, Math.min(got.text.length(), 160)))), want.equals(got.text));
    }

    private static HtmlFile read(byte[] b) { return HtmlFile.read(new ByteArrayInputStream(b), HtmlFile.BOX_LIMIT); }

    private static String page(String charset, String words) {
        return "<!doctype html>\n<html><head>" + (charset == null ? "" : "<meta charset=\"" + charset + "\">") + "<title>x</title></head><body>" + words + "</body></html>";
    }

    private static byte[] with(int[] front, byte[] rest) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int f : front) o.write(f);
        o.write(rest, 0, rest.length);
        return o.toByteArray();
    }

    public static void main(String[] a) {
        String utf8 = page("utf-8", WORDS + FAR);
        same("UTF-8 as it is", utf8, read(utf8.getBytes(StandardCharsets.UTF_8)));
        same("a byte order mark is no letter", utf8, read(with(new int[]{0xef, 0xbb, 0xbf}, utf8.getBytes(StandardCharsets.UTF_8))));
        same("UTF-16 from Windows", utf8, read(with(new int[]{0xff, 0xfe}, utf8.getBytes(StandardCharsets.UTF_16LE))));
        same("UTF-16 the other way round", utf8, read(with(new int[]{0xfe, 0xff}, utf8.getBytes(StandardCharsets.UTF_16BE))));
        same("UTF-16 with nothing at the front", utf8, read(utf8.getBytes(StandardCharsets.UTF_16LE)));
        same("and the other way round", utf8, read(utf8.getBytes(StandardCharsets.UTF_16BE)));
        same("UTF-16 that says so: a card is saved as UTF-8, and must say that", utf8, read(with(new int[]{0xff, 0xfe}, page("utf-16", WORDS + FAR).getBytes(StandardCharsets.UTF_16LE))));

        String windows = page("utf-8", WORDS);
        same("windows-1252, named", windows, read(page("windows-1252", WORDS).getBytes(Charset.forName("windows-1252"))));
        same("called iso-8859-1, as browsers read it", windows, read(page("ISO-8859-1", WORDS).getBytes(Charset.forName("windows-1252"))));
        same("windows-1252 that names nothing", windows, read(page(null, WORDS).replace("<head>", "<head>").getBytes(Charset.forName("windows-1252"))));
        same("windows-1252 that calls itself utf-8", windows, read(page("utf-8", WORDS).getBytes(Charset.forName("windows-1252"))));
        same("shift_jis", page("utf-8", FAR), read(page("Shift_JIS", FAR).getBytes(Charset.forName("windows-31j"))));
        same("euc-kr", page("utf-8", KOREAN), read(page("euc-kr", KOREAN).getBytes(Charset.forName("euc-kr"))));
        same("gb2312", page("utf-8", "你好"), read(page("gb2312", "你好").getBytes(Charset.forName("gbk"))));
        same("windows-1251", page("utf-8", RUSSIAN), read(page("windows-1251", RUSSIAN).getBytes(Charset.forName("windows-1251"))));
        same("iso-8859-7", page("utf-8", GREEK), read(page("iso-8859-7", GREEK).getBytes(Charset.forName("iso-8859-7"))));
        same("an unknown name is passed over", utf8, read(page("klingon-8", WORDS + FAR).getBytes(StandardCharsets.UTF_8)));

        String long_ = "<html><head><meta http-equiv='Content-Type' content='text/html; charset=windows-1252'></head><body>é</body></html>";
        same("the long way to name it", long_.replace("windows-1252", "utf-8"), read(long_.getBytes(Charset.forName("windows-1252"))));
        String bare = "<html><head><META CHARSET=windows-1252></head><body>é</body></html>";
        same("without quotes, in capitals", bare.replace("windows-1252", "utf-8"), read(bare.getBytes(Charset.forName("windows-1252"))));
        String hidden = "<html><head><!-- <meta charset=\"shift_jis\"> --><meta charset=\"utf-8\"></head><body>é</body></html>";
        same("one in a comment counts for nothing and stays", hidden, read(hidden.getBytes(StandardCharsets.UTF_8)));
        String later = page("utf-8", "<pre>&lt;x</pre><script>var s='<meta charset=\"shift_jis\">é';</script>");
        same("nor does one further down", later, read(later.getBytes(StandardCharsets.UTF_8)));

        same("letters beyond English and no name: it gets one", page(null, "é").replace("<head>", "<head><meta charset=\"utf-8\">"), read(page(null, "é").getBytes(StandardCharsets.UTF_8)));
        same("plain English is left alone", page(null, "Hello"), read(page(null, "Hello").getBytes(StandardCharsets.UTF_8)));
        same("no head", "<!doctype html><meta charset=\"utf-8\"><div>é</div>", read("<!doctype html><div>é</div>".getBytes(StandardCharsets.UTF_8)));
        same("a header isn't a head", "<meta charset=\"utf-8\"><header>é</header>", read("<header>é</header>".getBytes(StandardCharsets.UTF_8)));
        same("lines from Windows and from an old Mac", "a\nb\nc", read("a\r\nb\rc".getBytes(StandardCharsets.UTF_8)));

        check("empty", read(new byte[0]).trouble == HtmlFile.Trouble.EMPTY);
        check("only spaces", read(" \r\n\t ".getBytes(StandardCharsets.UTF_8)).trouble == HtmlFile.Trouble.EMPTY);
        check("only a byte order mark", read(new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf}).trouble == HtmlFile.Trouble.EMPTY && read(new byte[]{(byte) 0xff, (byte) 0xfe}).trouble == HtmlFile.Trouble.EMPTY);
        check("a picture", read(with(new int[]{0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R'}, new byte[40])).trouble == HtmlFile.Trouble.NOT_TEXT);
        byte[] noise = new byte[4000];
        for (int i = 0; i < noise.length; i++) noise[i] = (byte) (1 + (i * 73 + i / 7) % 255);
        check("something packed, without one empty byte", read(noise).trouble == HtmlFile.Trouble.NOT_TEXT);
        check("nothing there", HtmlFile.read(null, 10).trouble == HtmlFile.Trouble.UNREADABLE);
        check("it breaks off", HtmlFile.read(new InputStream() {
            @Override public int read() throws IOException { throw new IOException("gone"); }
        }, 10).trouble == HtmlFile.Trouble.UNREADABLE);
        check("whoever keeps the file fails in its own way", HtmlFile.read(new InputStream() {
            @Override public int read() { throw new SecurityException("no"); }
        }, 10).trouble == HtmlFile.Trouble.UNREADABLE);

        byte[] full = new byte[HtmlFile.BOX_LIMIT];
        java.util.Arrays.fill(full, (byte) 'x');
        check("just as much as the box takes", read(full).text != null);
        byte[] more = java.util.Arrays.copyOf(full, full.length + 1);
        more[full.length] = 'x';
        check("one more is too much", read(more).trouble == HtmlFile.Trouble.TOO_BIG);
        long[] taken = {0};
        check("a film isn't read to its end", HtmlFile.read(new InputStream() {
            @Override public int read() { taken[0]++; return 'x'; }
            @Override public int read(byte[] b, int off, int len) { taken[0] += len; java.util.Arrays.fill(b, off, off + len, (byte) 'x'); return len; }
        }, HtmlFile.BOX_LIMIT).trouble == HtmlFile.Trouble.TOO_BIG && taken[0] < HtmlFile.BOX_LIMIT * 2L);

        // What the box sends people to: Import .html file takes a page with large pictures in it.
        byte[] pixels = new byte[3 * 1024 * 1024];
        new java.util.Random(1).nextBytes(pixels);
        String picture = java.util.Base64.getEncoder().encodeToString(pixels);
        String large = "<!doctype html><html><head><meta charset=\"utf-8\"></head><body><div id=\"stage\"><img id=\"p\" src=\"data:image/png;base64," + picture
                + "\"></div><script>const tl = gsap.timeline({ paused: true });tl.to('#p', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
        HtmlFile big = HtmlFile.read(new ByteArrayInputStream(large.getBytes(StandardCharsets.UTF_8)), HtmlFile.CARD_LIMIT);
        same("4 MB as a new card", large, big);
        String no;
        long began = System.nanoTime();
        try {
            no = big.text == null ? "not read" : SlideContract.validate(SlideContract.stripFences(big.text));
        } catch (Throwable e) {
            no = e.toString();
        }
        check("and the import has nothing against it: " + no, no == null);
        System.out.println("the import's own check of 4 MB: " + (System.nanoTime() - began) / 1_000_000 + " ms");

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
