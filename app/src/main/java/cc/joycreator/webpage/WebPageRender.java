package cc.joycreator.webpage;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ClientCertRequest;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.net.http.SslError;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import cc.joycreator.webpage.WebPageGate.Problem;

/**
 * Turns a link into a {@link WebPageFile}. The page is laid out by a WebView nobody sees whose own network is closed: all it
 * asks for is answered from {@link WebPageGate} or refused. The page's scripts never run; only {@code measure.js}, handed
 * in from here, does. Then its picture is taken strip by strip, one in memory at a time. Used once, on the main thread.
 */
final class WebPageRender {

    interface Watcher {
        /** 0 to 100. */
        void going(int percent);
        /** The file is whole and in its place. */
        void saved(@NonNull File file);
        void failed(@NonNull Problem why);
    }

    /** The window the page is laid out in, in picture px (432 x 768 of the page's own: a phone's). */
    private static final int VIEW = 1920, SCALE = 250;
    /** What the page's own part may take before it counts as hung: one answer, and all of the drawing. */
    private static final long ANSWER_MS = 12_000L, DRAW_MS = 60_000L;
    private static final long MOST_PIXELS = 40_000_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Activity host;
    private final ViewGroup stage;
    private final File to;
    private final WebPageGate gate;
    private final Watcher watcher;
    @Nullable private WebView view;
    @Nullable private WebPageFile.Writer writer;
    private WebPageGate.Page page;
    private String script, link;
    private boolean over;
    private volatile boolean pageGiven;

    /** {@code stage}: somewhere in {@code host}'s window, behind something: a WebView outside a window does not draw. */
    WebPageRender(@NonNull Activity host, @NonNull ViewGroup stage, @NonNull WebPageGate.Web web, @NonNull File to, @NonNull Watcher watcher) {
        this.host = host;
        this.stage = stage;
        this.to = to;
        this.watcher = watcher;
        gate = new WebPageGate(web);
    }

    @MainThread
    void start(@NonNull String asked) {
        link = asked.trim();
        watcher.going(2);
        work.execute(() -> {
            WebPageGate.Page p = gate.page(link);
            String js;
            try (InputStream in = host.getAssets().open("webpage/measure.js")) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
                js = b.toString("UTF-8");
            } catch (IOException e) {
                js = "";
            }
            final String read = js;
            main.post(() -> {
                if (over) return;
                if (p.problem != null) { fail(p.problem); return; }
                page = p;
                script = read;
                open();
            });
        });
    }

    /** Ends it now; {@link Watcher} hears nothing more. */
    @MainThread
    void stop() {
        if (over) return;
        end();
    }

    private void fail(Problem why) {
        if (over) return;
        end();
        watcher.failed(why);
    }

    private void end() {
        over = true;
        gate.stop();
        main.removeCallbacksAndMessages(null);
        WebView v = view;
        view = null;
        if (v != null) {
            stage.removeView(v);
            v.stopLoading();
            v.destroy();
        }
        if (workers != null) workers.run();
        workers = null;
        WebPageFile.Writer w = writer;
        writer = null;
        work.execute(() -> {                                                  // after a strip being written
            if (w == null) return;
            try { w.close(); } catch (IOException ignored) { }
        });
        work.shutdown();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void open() {
        watcher.going(15);
        try {
            view = new WebView(host);
        } catch (RuntimeException e) {                                       // no WebView on this phone, or it is being updated
            fail(Problem.CRASHED);
            return;
        }
        WebView v = view;
        v.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        v.setBackgroundColor(Color.WHITE);
        v.setVerticalScrollBarEnabled(false);
        v.setHorizontalScrollBarEnabled(false);
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        v.setFocusable(false);
        v.setInitialScale(SCALE);
        close(v.getSettings());
        closeWorkers();
        CookieManager.getInstance().setAcceptThirdPartyCookies(v, false);
        v.setDownloadListener((url, agent, how, type, length) -> { });       // nothing is downloaded
        v.setWebViewClient(new Guard());
        v.setWebChromeClient(new Silence());
        stage.addView(v, new ViewGroup.LayoutParams(WebPageFile.WIDTH, VIEW));
        v.onResume();
        String url = page.url;
        int hash = url.indexOf('#');
        v.loadUrl(hash < 0 ? url : url.substring(0, hash));                  // answered by Guard, from page
        main.postDelayed(this::hung, WebPageGate.MOST_MS + ANSWER_MS);
    }

    /** All that a WebView may do by itself, off. JavaScript is on for measure.js alone: {@link WebPageGate#RULES} stop the page's. */
    @SuppressWarnings("deprecation")
    private static void close(WebSettings s) {
        s.setBlockNetworkLoads(true);
        s.setJavaScriptEnabled(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setDomStorageEnabled(false);
        s.setDatabaseEnabled(false);
        s.setGeolocationEnabled(false);
        s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);       // the gate asks for these protected, or not at all
        s.setLoadsImagesAutomatically(true);
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(false);
        s.setTextZoom(100);
        // For this one view only: Safe Browsing can ask its maker about the address, a request round SafeFetch and a word
        // about the person. Here it guards nothing: no script runs, no network is open, and only a picture comes out.
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false);
    }

    @Nullable private Runnable workers;

    /**
     * Service workers ask through a door of their own; no page script runs, so there are none, and the door is shut too. It is
     * one door for the whole app: {@link #workers} puts it back as it was, and nothing else in the app hangs a client on it.
     */
    private void closeWorkers() {
        ServiceWorkerController c = ServiceWorkerController.getInstance();
        ServiceWorkerWebSettings s = c.getServiceWorkerWebSettings();
        boolean blocked = s.getBlockNetworkLoads(), files = s.getAllowFileAccess(), content = s.getAllowContentAccess();
        int cache = s.getCacheMode();
        workers = () -> {
            // One that leaves all to the WebView. Never null: on Android 11 the next worker's request then ends the app.
            c.setServiceWorkerClient(new ServiceWorkerClient());
            s.setBlockNetworkLoads(blocked);
            s.setAllowFileAccess(files);
            s.setAllowContentAccess(content);
            s.setCacheMode(cache);
        };
        s.setBlockNetworkLoads(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        c.setServiceWorkerClient(new ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) { return nothing(); }
        });
    }

    private static WebResourceResponse nothing() {
        return new WebResourceResponse("text/plain", "utf-8", 403, "Not brought", WebPageGate.headers(false), new ByteArrayInputStream(new byte[0]));
    }

    private final class Guard extends WebViewClient {
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            try {
                if (r.isForMainFrame()) {
                    if (pageGiven || !"GET".equalsIgnoreCase(r.getMethod())) return nothing();
                    pageGiven = true;
                    return new WebResourceResponse(page.type, "utf-8", 200, "OK",
                            WebPageGate.headers(true), new ByteArrayInputStream(page.html));
                }
                WebPageGate.Piece p = "GET".equalsIgnoreCase(r.getMethod()) ? gate.piece(r.getUrl().toString()) : null;
                if (p == null || tooMany(p)) return nothing();
                return new WebResourceResponse(p.type, p.charset == null ? null : p.charset.name(), 200, "OK",
                        WebPageGate.headers(false), new ByteArrayInputStream(p.bytes));
            } catch (RuntimeException e) {
                return nothing();                                            // never null: that would let the WebView ask by itself
            }
        }

        /** A small file can unpack to a picture that fills the phone. */
        private boolean tooMany(WebPageGate.Piece p) {
            if (!p.type.startsWith("image/")) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.length, o);
            return (long) o.outWidth * o.outHeight > MOST_PIXELS;
        }

        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }   // it goes nowhere

        @Override public void onPageFinished(WebView v, String url) { arrived(); }

        @Override public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) { h.cancel(); }

        @Override public void onReceivedHttpAuthRequest(WebView v, HttpAuthHandler h, String site, String realm) { h.cancel(); }

        @Override public void onReceivedClientCertRequest(WebView v, ClientCertRequest r) { r.cancel(); }

        @RequiresApi(26)
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            fail(Problem.CRASHED);
            return true;                                                     // the app lives on
        }
    }

    /** Whatever a page asks of the person is answered no, unseen. */
    private static final class Silence extends WebChromeClient {
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean tapped, Message m) { return false; }
        @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
        @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) { c.invoke(o, false, false); }
        @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsConfirm(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsBeforeUnload(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsPrompt(WebView v, String u, String m, String d, JsPromptResult r) { r.cancel(); return true; }
        @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) { return true; }       // it may name the address: not logged
    }

    /** Runs {@code measure.js}; no answer in time counts as hung. */
    private void ask(String what, Consumer<String> then) {
        if (over || view == null) return;
        Runnable late = this::hung;
        main.postDelayed(late, ANSWER_MS);
        view.evaluateJavascript(script + "('" + what + "')", said -> {
            main.removeCallbacks(late);
            if (over) return;
            String s = null;
            try { s = JsonParser.parseString(said).getAsString(); } catch (RuntimeException ignored) { }
            then.accept(s == null ? "" : s);
        });
    }

    private void hung() {
        if (over) return;
        if (Build.VERSION.SDK_INT >= 29 && view != null && view.getWebViewRenderProcess() != null) view.getWebViewRenderProcess().terminate();
        fail(Problem.CRASHED);
    }

    private boolean came;

    private void arrived() {
        if (over || came) return;
        came = true;
        watcher.going(35);
        ask("prepare", ok -> {
            if (!ok.equals("ok")) fail(Problem.CRASHED);
            else whenStill(0);
        });
    }

    /** Pictures, styles and fonts in (or known to be missing), three times running: one may ask for the next. */
    private void whenStill(int still) {
        if (over) return;
        if (still >= 3 || gate.outOfTime()) {
            gate.stop();                                                     // from here on nothing comes or moves
            main.postDelayed(this::measure, 300);
            return;
        }
        ask("ready", yes -> main.postDelayed(() -> whenStill(yes.equals("yes") && gate.quiet() ? still + 1 : 0), 150));
    }

    private void measure() {
        watcher.going(55);
        ask("measure", said -> work.execute(() -> {
            WebPageText t = WebPageText.read(said, WebPageFile.WIDTH, WebPageFile.MOST_STRIPS * WebPageFile.STRIP);
            Problem p = WebPageGate.problem(t);
            WebPageFile.Writer w = null;
            if (p == null) {
                try {
                    w = new WebPageFile.Writer(to);
                } catch (IOException e) {
                    p = Problem.NO_ROOM;
                }
            }
            final Problem no = p;
            final WebPageFile.Writer into = w;
            main.post(() -> {
                if (over) {
                    try { if (into != null) into.close(); } catch (IOException ignored) { }
                    return;
                }
                writer = into;
                if (no != null) { fail(no); return; }
                main.removeCallbacksAndMessages(null);
                main.postDelayed(this::hung, DRAW_MS);
                int all = (int) Math.ceil(t.height * WebPageFile.WIDTH / t.width), most = WebPageFile.MOST_STRIPS * WebPageFile.STRIP;
                draw(t, Math.max(1, Math.min(most, all)), all > most, 0);
            });
        }));
    }

    private void draw(WebPageText t, int height, boolean cut, int i) {
        if (over || view == null) return;
        int n = WebPageFile.count(height);
        watcher.going(60 + 38 * i / n);
        if (i == n) {                                                        // lost just now, the last strip would be blank: it answers once more
            ask("ready", still -> { if (still.isEmpty()) fail(Problem.CRASHED); else finish(t, height, cut); });
            return;
        }
        int top = i * WebPageFile.STRIP;
        view.scrollTo(0, Math.max(0, Math.min(top, height - VIEW)));
        view.postVisualStateCallback(i, new WebView.VisualStateCallback() {
            @Override public void onComplete(long id) {
                main.post(() -> {
                    if (over || view == null) return;
                    Bitmap b;
                    try {
                        b = Bitmap.createBitmap(WebPageFile.WIDTH, Math.min(WebPageFile.STRIP, height - top), Bitmap.Config.ARGB_8888);
                        b.eraseColor(Color.WHITE);
                        Canvas c = new Canvas(b);
                        c.translate(0, -top);                                // the WebView draws at the page's own places
                        view.draw(c);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        fail(Problem.CRASHED);
                        return;
                    }
                    WebPageFile.Writer w = writer;
                    work.execute(() -> {
                        boolean good = pack(b, w);
                        main.post(() -> {
                            if (over) return;
                            if (good) draw(t, height, cut, i + 1);
                            else fail(Problem.NO_ROOM);
                        });
                    });
                });
            }
        });
    }

    @SuppressWarnings("deprecation")
    private static boolean pack(Bitmap b, WebPageFile.Writer w) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean good = b.compress(Build.VERSION.SDK_INT >= 30 ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP, 90, out);
        b.recycle();
        try {
            if (good) w.strip(out.toByteArray());
            return good;
        } catch (IOException e) {
            return false;
        }
    }

    private void finish(WebPageText t, int height, boolean cut) {
        WebPageFile.Writer w = writer;
        String at = page.url;
        work.execute(() -> {
            boolean good = true;
            try {
                w.finish(height, cut, System.currentTimeMillis(), t.title.isEmpty() ? WebPageFile.siteOf(at) : t.title, at, t.passages);
            } catch (IOException e) {
                good = false;
            }
            final boolean in = good;
            main.post(() -> {
                if (over) {
                    if (in) to.delete();                                     // stopped at the last moment
                    return;
                }
                if (!in) { fail(Problem.NO_ROOM); return; }
                end();
                watcher.going(100);
                watcher.saved(to);
            });
        });
    }
}
