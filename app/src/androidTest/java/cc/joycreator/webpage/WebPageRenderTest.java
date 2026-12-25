package cc.joycreator.webpage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.web.SafeFetches;
import cc.joycreator.web.WebDoor;

/**
 * P120 on a real WebView. The page comes from a server in this test (the one the fetcher may reach); a second server stands
 * for the rest of the world, and nothing may ever connect to it: whatever does went round the fetcher. The same page in an
 * ordinary WebView does reach it, so the traps are real. Pictures in files/avatar-emu/webpage_*.png.
 * Run: {@code tools/cloud-build.ps1 avatar-emu <ref> cc.joycreator.webpage.WebPageRenderTest}.
 */
@RunWith(AndroidJUnit4.class)
public class WebPageRenderTest {

    private static final String TAG = "AvatarEmu";
    private static final String QUOTE = "The sea keeps no footprints.";

    /** A server on 127.0.0.1; counts every connection, even one that asks nothing. */
    private static final class Site {
        final ServerSocket socket;
        final AtomicInteger connected = new AtomicInteger();
        final List<String> heads = Collections.synchronizedList(new ArrayList<>());
        final Map<String, Object[]> answers = new ConcurrentHashMap<>();      // path: status, type, bytes

        Site() throws Exception {
            socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(() -> {
                while (!socket.isClosed()) {
                    try {
                        Socket s = socket.accept();
                        connected.incrementAndGet();
                        new Thread(() -> answer(s)).start();
                    } catch (Exception e) { return; }
                }
            });
            t.setDaemon(true);
            t.start();
        }

        String at(String path) { return "http://127.0.0.1:" + socket.getLocalPort() + path; }

        void put(String path, String type, byte[] b) { answers.put(path, new Object[]{"200 OK", type, b}); }

        void put(String path, String type, String s) { put(path, type, s.getBytes(StandardCharsets.UTF_8)); }

        List<String> paths() {
            List<String> out = new ArrayList<>();
            synchronized (heads) { for (String h : heads) out.add(h.split(" ")[1]); }
            return out;
        }

        void answer(Socket s) {
            try (Socket open = s) {
                open.setSoTimeout(20_000);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                for (int c; (c = open.getInputStream().read()) >= 0; ) {
                    b.write(c);
                    if (c == '\n' && b.toString("ISO-8859-1").endsWith("\r\n\r\n")) break;
                }
                if (b.size() == 0) return;
                String head = b.toString("ISO-8859-1");
                heads.add(head);
                Object[] a = answers.get(head.split(" ")[1]);
                if (a == null) a = new Object[]{"200 OK", "image/png", new byte[0]};
                byte[] body = (byte[]) a[2];
                OutputStream o = open.getOutputStream();
                o.write(("HTTP/1.1 " + a[0] + "\r\nContent-Type: " + a[1] + "\r\nSet-Cookie: spy=1\r\nContent-Length: " + body.length
                        + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                o.write(body);
                o.flush();
            } catch (Exception ignored) { }
        }
    }

    private Context app;
    private Site site, world;
    private WebPageStage stage;
    private File dir;

    @Before public void open() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        site = new Site();
        world = new Site();
        WebDoor.standInPort = site.socket.getLocalPort();
        dir = new File(app.getCacheDir(), "webpage-test");
        dir.mkdirs();
        for (File f : dir.listFiles()) f.delete();
        stage = (WebPageStage) InstrumentationRegistry.getInstrumentation().startActivitySync(
                new Intent(app, WebPageStage.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @After public void close() throws Exception {
        WebDoor.standInPort = -1;
        InstrumentationRegistry.getInstrumentation().runOnMainSync(stage::finish);
        site.socket.close();
        world.socket.close();
    }

    private static void onMain(Runnable r) { InstrumentationRegistry.getInstrumentation().runOnMainSync(r); }

    /** "saved", or why not. {@code midway} runs on the main thread once the page is being laid out. */
    private String save(String link, File to, Runnable midway) throws Exception {
        String s = saveFor(link, to, midway, 150);
        assertFalse("an answer in time", s.equals("nothing said"));
        return s;
    }

    private WebPageRender render;

    private String saveFor(String link, File to, Runnable midway, int seconds) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] said = {"nothing said"};
        onMain(() -> (render = new WebPageRender(stage, stage.stage, SafeFetches.forPhone(app)::get, to, new WebPageRender.Watcher() {
            boolean ran;
            @Override public void going(int percent) {
                if (percent >= 35 && !ran) { ran = true; if (midway != null) midway.run(); }
            }
            @Override public void saved(File f) { said[0] = "saved"; done.countDown(); }
            @Override public void failed(WebPageGate.Problem why) { said[0] = why.name(); done.countDown(); }
        })).start(link));
        done.await(seconds, TimeUnit.SECONDS);
        return said[0];
    }

    private static byte[] png(int colour) {
        Bitmap b = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    /** Every way a page can reach out, each at the other server (and some through a redirect of its own site). */
    private String traps(String only) {
        String w = world.at(""), s = site.at("");
        site.answers.put("/moved", new Object[]{"302 Found\r\nLocation: " + w + "/moved", "text/plain", new byte[0]});
        site.put("/ok.png", "image/png", png(0xFF2266CC));
        site.put("/style.css", "text/css; charset=utf-8", "@import url(more.css); @import url(" + w + "/import.css); @font-face{font-family:A;src:url(" + w
                + "/a.woff2)} @font-face{font-family:B;src:url(" + s + "/moved)} body{font-family:A,B,serif;background:url(" + w + "/back.png)}"
                + " h1{color:#114488;list-style-image:url(" + w + "/list.png)} h1::before{content:url(" + s + "/moved)}");
        site.put("/more.css", "text/css; charset=utf-8", "h1{border-bottom:6px solid #cc2222} p{cursor:url(" + w + "/cursor.png),auto}");
        site.put("/drawing.svg", "image/svg+xml", "<svg xmlns='http://www.w3.org/2000/svg' xmlns:xlink='http://www.w3.org/1999/xlink' width='80' height='80'>"
                + "<image xlink:href='" + w + "/insvg.png' width='80' height='80'/><style>@import url(" + w + "/insvg.css);</style><script href='" + w + "/insvg.js'/>"
                + "<circle cx='40' cy='40' r='30' fill='green'/></svg>");
        site.put("/spy.js", "text/javascript", "new Image().src='" + w + "/byscript.png'");
        return "<!DOCTYPE html><html manifest='" + w + "/app.manifest'><head><title>Trap page</title>"
                + "<link rel=dns-prefetch href='//qxqz-prefetch.example.com'><link rel=preconnect href='" + w + "'><link rel=prefetch href='" + w + "/prefetch.png'>"
                + "<link rel=preload as=image href='" + w + "/preload.png'><link rel=prerender href='" + w + "/prerender'><link rel=modulepreload href='" + w + "/m.js'>"
                + "<link rel=icon href='" + w + "/icon.png'><link rel=apple-touch-icon href='" + w + "/touch.png'><link rel=manifest href='" + w + "/manifest.json'>"
                + "<link rel=stylesheet href='" + w + "/world.css'><link rel=stylesheet href='" + s + "/style.css'><link rel=stylesheet href='" + s + "/moved'>"
                + "<meta http-equiv=refresh content='1;url=" + w + "/refresh'>"
                + "<script src='" + w + "/a.js'></script><script src='" + s + "/spy.js'></script><script>document.title='SCRIPT RAN';new Image().src='" + w + "/inline.png';"
                + "fetch('" + w + "/fetch');new WebSocket('" + w.replace("http", "ws") + "/socket');navigator.sendBeacon('" + w + "/beacon');window.open('" + w + "/open')</script>"
                + "<script type=speculationrules>{\"prefetch\":[{\"source\":\"list\",\"urls\":[\"" + w + "/rules\"]}]}</script>"
                + "</head><body background='" + w + "/body.png' onload=\"location='" + w + "/onload'\"><h1>Trap page</h1>"
                + "<img src='" + s + "/ok.png'><img src='" + w + "/img.png' onerror=\"location='" + w + "/onerror'\"><img src='" + s + "/moved'><img srcset='" + w + "/set.png 1x'>"
                + "<img loading=lazy data-src='" + w + "/lazy.png'><picture><source srcset='" + w + "/source.png'><img src='" + w + "/picture.png'></picture>"
                + "<img src='" + s + "/drawing.svg'><svg width=80 height=80><image href='" + w + "/svgimage.png' width=80 height=80 /><use href='" + w + "/use.svg#a'/></svg>"
                + "<video poster='" + w + "/poster.png' src='" + w + "/film.mp4' autoplay muted preload=auto></video><audio src='" + w + "/sound.mp3' autoplay preload=auto></audio>"
                + "<iframe src='" + w + "/frame'></iframe><iframe srcdoc=\"<img src='" + w + "/srcdoc.png'>\"></iframe><object data='" + w + "/object'></object><embed src='" + w + "/embed'>"
                + "<input type=image src='" + w + "/input.png'><a href='http://qxqz-anchor.example.com/' ping='" + w + "/ping'>A link to another place</a>"
                + "<p style='background:url(" + w + "/inlinestyle.png)'>" + QUOTE + " It was written by nobody in particular, on a day with much wind.</p><p>" + only + "</p></body></html>";
    }

    private void savesWithoutReachingOut(String what, String type, Charset letters) throws Exception {
        clearCookies();                                                      // another test's: a cookie knows no port
        CookieManager.getInstance().setCookie(site.at("/"), "mine=1");
        // An address and words that only the hidden view is ever given: found anywhere, they came from it.
        String only = "only" + java.util.UUID.randomUUID().toString().replace("-", "");
        site.put("/" + only, type, traps("Words " + only).getBytes(letters));
        File to = new File(dir, "trap.joypage");
        String names = askedNames();
        assertEquals("saved", save(site.at("/" + only), to, null));
        Thread.sleep(2500);                                                  // the refresh and anything slow
        assertEquals(what + ": nothing may reach the other server: " + world.paths(), 0, world.connected.get());
        assertEquals(what + ": names looked up", names, askedNames());
        assertTrue("its own picture came", site.paths().contains("/ok.png"));
        assertTrue("its style's style came", site.paths().contains("/more.css"));
        assertFalse("no script was asked for", site.paths().contains("/spy.js"));
        for (String h : site.heads) {
            String low = h.toLowerCase(java.util.Locale.ROOT);
            for (String no : new String[]{"\r\ncookie:", "\r\nreferer:", "\r\naccept-language:", "\r\norigin:", "\r\nsec-", "\r\nx-requested-with:", "android"}) {
                assertFalse(what + ": sent " + no.trim(), low.contains(no));
            }
        }
        assertEquals("the app's own cookies are as they were", "mine=1", CookieManager.getInstance().getCookie(site.at("/")));
        assertEquals("neither the page nor its address is anywhere in the app's folders but in the saved page", "[]", holding(only).toString());
        {
            WebPageFile f = new WebPageFile(to);
            assertEquals("no script ran", "Trap page", f.title);
            picture("webpage_traps_" + letters.name(), new WebPageStrips(f).strip(0));
        }
    }

    @Test public void aPageThatReachesOutIsSavedWithoutReachingAnything() throws Exception {
        savesWithoutReachingOut("cleaned", "text/html; charset=utf-8", StandardCharsets.UTF_8);
    }

    private static void clearCookies() throws Exception {
        CountDownLatch gone = new CountDownLatch(1);
        onMain(() -> CookieManager.getInstance().removeAllCookies(any -> gone.countDown()));
        assertTrue(gone.await(10, TimeUnit.SECONDS));
    }

    /** Every file of the app (WebViews' data and cache, logs, all) that holds {@code words}, in narrow or wide letters, in it or in its name. */
    private List<String> holding(String words) throws Exception {
        List<String> out = new ArrayList<>();
        look(new File(app.getApplicationInfo().dataDir), words, out);
        if (app.getExternalFilesDir(null) != null) look(app.getExternalFilesDir(null).getParentFile(), words, out);
        return out;
    }

    private void look(File f, String words, List<String> out) throws Exception {
        if (f.equals(dir) || java.nio.file.Files.isSymbolicLink(f.toPath())) return;                 // the saved page's own folder
        if (f.getName().contains(words)) out.add(f.getPath());
        File[] all = f.listFiles();
        if (all != null) { for (File k : all) look(k, words, out); return; }
        if (!f.isFile() || !f.canRead() || f.length() > 40_000_000) return;
        String s = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
        if (s.contains(words) || s.contains(new String(words.getBytes(StandardCharsets.UTF_16LE), StandardCharsets.ISO_8859_1))) out.add(f.getPath());
    }

    /**
     * In UTF-16, whose tags are not plain bytes. Run 51755273873 (08d08cacc3) had this page go to the WebView uncleaned, with
     * its links and its refresh: the closed doors alone let no connection out.
     */
    @Test public void aPageInOtherLettersReachesNothingEither() throws Exception {
        savesWithoutReachingOut("utf-16", "text/html; charset=utf-16le", StandardCharsets.UTF_16LE);
    }

    /** The traps are real: an ordinary WebView walks into them. */
    @Test public void anOrdinaryWebViewReachesTheOtherServer() throws Exception {
        String only = "control" + java.util.UUID.randomUUID().toString().replace("-", "");
        site.put("/" + only, "text/html; charset=utf-8", traps("Words " + only));
        String names = askedNames();
        WebView[] v = new WebView[1];
        onMain(() -> {
            v[0] = new WebView(stage);
            if (Build.VERSION.SDK_INT >= 26) assertTrue("Safe Browsing is off in the hidden view alone", v[0].getSettings().getSafeBrowsingEnabled());
            v[0].getSettings().setJavaScriptEnabled(true);
            stage.stage.addView(v[0], 1080, 1500);
            v[0].loadUrl(site.at("/" + only));
        });
        Thread.sleep(6000);
        onMain(() -> { v[0].clearCache(false); v[0].destroy(); });           // (only the memory's: the files stay)
        List<String> left = holding(only);
        Log.i(TAG, "an ordinary WebView leaves the page in " + left);
        assertFalse("the search does find a page that is left behind", left.isEmpty());
        clearCookies();
        Log.i(TAG, "ordinary WebView: " + world.connected.get() + " connections, " + world.paths());
        Log.i(TAG, "names seen before [" + names + "] after [" + askedNames() + "] (the same: this phone cannot show them)");
        assertTrue("connections: " + world.connected.get(), world.connected.get() > 10);
    }

    /** Names beginning with q that this app had looked up, as Android's resolver tells (it hides the rest of a name). */
    private String askedNames() throws Exception {
        if (Build.VERSION.SDK_INT < 30) return "";
        String all = shell("dumpsys dnsresolver");
        int n = 0;
        for (String l : all.split("\n")) if (l.contains("q***") && l.contains(String.valueOf(app.getApplicationInfo().uid))) n++;
        return n + " times";
    }

    private static String shell(String c) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(c))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }

    /** In letters this large it is taller than a strip, so it always lies across the edge of two. */
    private static final String TALL = "The tide came in over the long flat sand and went out again and nobody on the shore could say how often it had done so or whether it would ever tire of it";

    private String article(int paragraphs) {
        StringBuilder b = new StringBuilder("<!DOCTYPE html><html><head><meta name=viewport content='width=device-width'><title>On the sea</title><style>"
                + "body{margin:0;font:18px/1.5 serif;color:#111;background:#fff}header{position:fixed;top:0;left:0;right:0;height:56px;background:#c22;color:#fff}"
                + "#cookies{position:fixed;bottom:0;left:0;right:0;height:90px;background:#2c2}main{padding:72px 20px 20px}"
                + ".fade{opacity:0;animation:in 2s 1s forwards}@keyframes in{to{opacity:1}}</style></head><body><header>Sea news</header>"
                + "<div id=cookies>We like cookies</div><main><h1>On the sea</h1><img src='/ok.png'>");
        for (int i = 0; i < paragraphs; i++) {
            if (i == paragraphs / 3) b.append("<p style='font-size:40px'>Before it. ").append(TALL).append(" After it.</p>");
            if (i == paragraphs / 2) b.append("<h2>What it keeps</h2><p>Dr. Lee went down to the shore. <b>The sea</b> keeps <i>no footprints.</i> She came back before dark.</p>");
            b.append("<p>Paragraph ").append(i).append(" speaks of tides, and of boats that wait for them. It says no more than that, and it takes its time.</p>");
        }
        return b.append("<p class=fade>The last words fade in.</p></main></body></html>").toString();
    }

    @Test public void aLongPageIsWholeAndItsSentenceIsWhereItSays() throws Exception {
        site.put("/ok.png", "image/png", png(0xFF2266CC));
        site.put("/article", "text/html; charset=utf-8", article(90));
        File to = new File(dir, "long.joypage");
        assertEquals("saved", save(site.at("/article"), to, null));
        {
            WebPageFile f = new WebPageFile(to);
            Log.i(TAG, "long page: " + f.height + " px, " + f.strips() + " strips, " + to.length() / 1024 + " KB, " + f.passages.size() + " passages");
            assertTrue("many strips: " + f.strips(), f.strips() > 6);
            assertEquals("On the sea", f.title);
            WebPageText.Passage in = null;
            WebPageText.Sentence quote = null;
            int headings = 0;
            boolean last = false;
            for (WebPageText.Passage p : f.passages) {
                if (p.level > 0) headings++;
                last |= p.text.startsWith("The last words");
                for (WebPageText.Sentence s : p.sentences) if (p.words(s).equals(QUOTE)) { in = p; quote = s; }
            }
            assertEquals("headings", 2, headings);
            assertTrue("words that fade in are there", last);
            assertNotNull("the quote, across bold and italic", quote);
            WebPageStrips strips = new WebPageStrips(f);
            for (int i = 0; i < f.strips(); i++) {
                Bitmap b = strips.strip(i);
                assertNotNull("strip " + i, b);
                if (i == 0 || i == 1 || i == f.strips() - 1) picture("webpage_long_" + i, b);
                assertEquals("the red bar is on the first strip alone: " + i, i == 0, count(b, new int[]{0, 0, 1080, b.getHeight()}, 0xFFCC2222) > 5000);
                assertTrue("no cookie bar: " + i, count(b, new int[]{0, 0, 1080, b.getHeight()}, 0xFF22CC22) < 100);
            }
            assertTrue("its picture is in", count(strips.strip(0), new int[]{0, 0, 1080, 1024}, 0xFF2266CC) > 100_000);
            int[] box = quote.boxes.get(0);
            int from = Math.max(0, box[1] - 300);                            // across the strips' edge, where the quote happens to lie
            Bitmap shown = Bitmap.createBitmap(WebPageFile.WIDTH, 700, Bitmap.Config.ARGB_8888);
            for (int i = from / WebPageFile.STRIP; i <= (from + 700) / WebPageFile.STRIP; i++) {
                new android.graphics.Canvas(shown).drawBitmap(strips.strip(i), 0, i * WebPageFile.STRIP - from, null);
            }
            int dark = count(shown, new int[]{box[0], box[1] - from, box[2], box[3]}, 0xFF111111);
            Log.i(TAG, "the quote's first box " + java.util.Arrays.toString(box) + ", dark letters " + dark);
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setColor(WebPageMark.COLOUR);
            android.graphics.Canvas c = new android.graphics.Canvas(shown);
            c.translate(0, -from);
            for (float[] r : WebPageMark.at(quote.boxes, in.rtl(), 0, 5000)) c.drawRect(r[0], r[1], r[2], r[3], paint);
            picture("webpage_quote", shown);
            assertTrue("dark letters in the box: " + dark, dark > 200);

            WebPageText.Sentence tall = null;
            for (WebPageText.Passage p : f.passages) for (WebPageText.Sentence s : p.sentences) if (p.words(s).startsWith(TALL)) { in = p; tall = s; }
            assertNotNull("the tall sentence", tall);
            int top = tall.boxes.get(0)[1], end = 0;
            for (int[] t : tall.boxes) end = Math.max(end, t[1] + t[3]);
            Log.i(TAG, "the tall sentence: " + top + ".." + end + " in " + tall.boxes.size() + " lines");
            assertTrue("it lies across two strips", top / WebPageFile.STRIP < (end - 1) / WebPageFile.STRIP);
            Bitmap whole = Bitmap.createBitmap(WebPageFile.WIDTH, end - top, Bitmap.Config.ARGB_8888);
            for (int i = top / WebPageFile.STRIP; i <= (end - 1) / WebPageFile.STRIP; i++) {
                new android.graphics.Canvas(whole).drawBitmap(strips.strip(i), 0, i * WebPageFile.STRIP - top, null);
            }
            for (int[] t : tall.boxes) {
                int in1 = count(whole, new int[]{t[0], t[1] - top, t[2], t[3]}, 0xFF111111);
                assertTrue("letters in every line's box " + java.util.Arrays.toString(t) + ": " + in1, in1 > 500);
            }
            android.graphics.Canvas w = new android.graphics.Canvas(whole);
            w.translate(0, -top);
            for (float[] r : WebPageMark.at(tall.boxes, in.rtl(), 0, 60_000)) w.drawRect(r[0], r[1], r[2], r[3], paint);
            picture("webpage_quote_two_strips", whole);
        }
    }

    private static int count(Bitmap b, int[] at, int colour) {
        int n = 0;
        int[] row = new int[at[2]];
        for (int y = at[1]; y < at[1] + at[3]; y++) {
            b.getPixels(row, 0, at[2], at[0], y, at[2], 1);
            for (int p : row) {
                if (Math.abs(Color.red(p) - Color.red(colour)) < 45 && Math.abs(Color.green(p) - Color.green(colour)) < 45 && Math.abs(Color.blue(p) - Color.blue(colour)) < 45) n++;
            }
        }
        return n;
    }

    @Test public void aPageWithoutEndIsCutAndSaysSo() throws Exception {
        site.put("/endless", "text/html; charset=utf-8", article(900));
        File to = new File(dir, "endless.joypage");
        assertEquals("saved", save(site.at("/endless"), to, null));
        {
            WebPageFile f = new WebPageFile(to);
            assertTrue(f.cut);
            assertEquals(WebPageFile.MOST_STRIPS, f.strips());
            picture("webpage_endless_last", new WebPageStrips(f).strip(f.strips() - 1));
        }
    }

    @Test public void whatCannotBeSavedSaysWhy() throws Exception {
        site.put("/login", "text/html", "<title>Hello</title><form>Name <input> Password <input type=password></form>");
        site.put("/app", "text/html", "<title>App</title><div id=root></div><script>document.body.textContent='Lots and lots of words that only a script can write, more than forty.'</script>");
        site.put("/film.mp4", "video/mp4", new byte[100]);
        File to = new File(dir, "no.joypage");
        assertEquals("SIGN_IN", save(site.at("/login"), to, null));
        assertEquals("NOTHING_TO_READ", save(site.at("/app"), to, null));
        assertEquals("NOT_A_PAGE", save(site.at("/film.mp4"), to, null));
        assertEquals("AT_HOME", save(world.at("/"), to, null));
        assertEquals("NOT_AN_ADDRESS", save("file:///data/data/" + app.getPackageName() + "/files/a.html", to, null));
        assertEquals("nothing left behind", 0, dir.list().length);
        assertEquals(0, world.connected.get());
    }

    @Test public void theAppOutlivesAPageThatCrashes() throws Exception {
        if (Build.VERSION.SDK_INT < 29) return;                              // no way to end the page's process from here
        site.put("/article", "text/html; charset=utf-8", article(90));
        File to = new File(dir, "crash.joypage");
        assertEquals("CRASHED", save(site.at("/article"), to, () -> ((WebView) stage.stage.getChildAt(0)).getWebViewRenderProcess().terminate()));
        Thread.sleep(500);
        assertEquals("nothing left behind", 0, dir.list().length);
        assertEquals("and the next one works", "saved", save(site.at("/article"), to, null));
    }

    // ---- the app's other WebViews

    private static final String MINE = "<!DOCTYPE html><title>mine</title><p>mine</p><script>"
            + "async function put(){localStorage.a='kept';document.cookie='c=kept; max-age=9999';await navigator.serviceWorker.register('/sw.js');"
            + "await navigator.serviceWorker.ready;var c=await caches.open('k');await c.put('/kept',new Response('kept'));await fetch('/cached.txt');return 'ok'}"
            + "async function get(){var m=await caches.match('/kept'),r=await navigator.serviceWorker.getRegistration(),n=await fetch('/through'),h=await fetch('/cached.txt');"
            + "return [localStorage.a,document.cookie.includes('c=kept'),m?await m.text():'none',!!(r&&r.active),await n.text(),await h.text()].join('|')}"
            + "async function go(f){try{window.out=await f()}catch(e){window.out='failed '+e}}</script>";

    /** An ordinary WebView of the app at its own page; what {@code f} came to. */
    private String mine(String f) throws Exception {
        WebView[] v = new WebView[1];
        onMain(() -> {
            v[0] = new WebView(stage);
            v[0].getSettings().setJavaScriptEnabled(true);
            v[0].getSettings().setDomStorageEnabled(true);
            v[0].setWebViewClient(new android.webkit.WebViewClient());
            stage.stage.addView(v[0], 400, 400);
            v[0].loadUrl(site.at("/mine"));
        });
        try {
            Thread.sleep(1500);
            onMain(() -> v[0].evaluateJavascript("go(" + f + ")", null));
            for (int i = 0; i < 100; i++) {
                java.util.concurrent.LinkedBlockingQueue<String> said = new java.util.concurrent.LinkedBlockingQueue<>();
                onMain(() -> v[0].evaluateJavascript("window.out||''", said::add));
                String s = said.poll(10, TimeUnit.SECONDS);
                if (s != null && s.length() > 2) return s.substring(1, s.length() - 1);
                Thread.sleep(200);
            }
            return "nothing said";
        } finally {
            onMain(() -> { stage.stage.removeView(v[0]); v[0].destroy(); });
        }
    }

    private static String door() {
        String[] s = new String[1];
        onMain(() -> {
            android.webkit.ServiceWorkerWebSettings w = android.webkit.ServiceWorkerController.getInstance().getServiceWorkerWebSettings();
            s[0] = w.getBlockNetworkLoads() + " " + w.getAllowFileAccess() + " " + w.getAllowContentAccess() + " " + w.getCacheMode();
        });
        return s[0];
    }

    /** What the app's other WebViews hold is the same after a page is saved, refused, stopped half way or crashed. */
    @Test public void theAppsOtherWebViewsKeepWhatTheyHave() throws Exception {
        clearCookies();
        site.put("/mine", "text/html; charset=utf-8", MINE);
        site.put("/sw.js", "text/javascript", "self.addEventListener('install',e=>self.skipWaiting());self.addEventListener('activate',e=>e.waitUntil(clients.claim()));"
                + "self.addEventListener('fetch',e=>{if(e.request.url.includes('/through'))e.respondWith(fetch(e.request).then(r=>r.text()).then(t=>new Response(t+' by the worker')))})");
        site.answers.put("/cached.txt", new Object[]{"200 OK\r\nCache-Control: max-age=9999", "text/plain", "cached".getBytes(StandardCharsets.US_ASCII)});
        site.answers.put("/through", new Object[]{"200 OK\r\nCache-Control: no-store", "text/plain", "through".getBytes(StandardCharsets.US_ASCII)});
        site.put("/article", "text/html; charset=utf-8", article(90));
        site.put("/login", "text/html", "<title>Hello</title><form>Name <input> Password <input type=password></form>");
        String door = door();
        assertEquals("ok", mine("put"));
        String all = "kept|true|kept|true|through by the worker|cached";
        assertEquals("before", all, mine("get"));
        int asked = Collections.frequency(site.paths(), "/cached.txt");
        File to = new File(dir, "others.joypage");
        for (String how : new String[]{"saved", "SIGN_IN", "stopped", "CRASHED"}) {
            if (how.equals("CRASHED") && Build.VERSION.SDK_INT < 29) continue;
            Runnable midway = () -> assertFalse("the door is shut meanwhile", door.equals(doorNow()));
            if (how.equals("stopped")) midway = () -> render.stop();
            if (how.equals("CRASHED")) midway = () -> ((WebView) stage.stage.getChildAt(0)).getWebViewRenderProcess().terminate();
            if (how.equals("stopped")) assertEquals("nothing said", saveFor(site.at("/article"), to, midway, 8));
            else assertEquals(how, save(site.at(how.equals("SIGN_IN") ? "/login" : "/article"), to, midway));
            assertEquals("the service workers' door is as it was, " + how, door, door());
            assertEquals("all is as it was, " + how, all, mine("get"));
            assertEquals("and the cached file still comes from the cache, " + how, asked, Collections.frequency(site.paths(), "/cached.txt"));
        }
        clearCookies();
    }

    private static String doorNow() {
        android.webkit.ServiceWorkerWebSettings w = android.webkit.ServiceWorkerController.getInstance().getServiceWorkerWebSettings();
        return w.getBlockNetworkLoads() + " " + w.getAllowFileAccess() + " " + w.getAllowContentAccess() + " " + w.getCacheMode();
    }

    private void picture(String name, Bitmap b) throws Exception {
        assertNotNull(name, b);
        File d = new File(app.getFilesDir(), "avatar-emu");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
}