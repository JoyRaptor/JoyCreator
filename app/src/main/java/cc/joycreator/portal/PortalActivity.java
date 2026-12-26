package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.fadcam.R;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Joy Portal room: portal/ui (packed into the assets under portalui/) in a WebView that can reach nothing
 * else, joined to the {@link PortalEngine} by bridge.js.
 */
public final class PortalActivity extends AppCompatActivity {

    private static final String HOST = WebViewAssetLoader.DEFAULT_DOMAIN;
    private static final String ORIGIN = "https://" + HOST;
    private static final String START = ORIGIN + "/index.html";
    private static final int GROUND = Color.rgb(5, 3, 15);

    private final PortalEngine engine = PortalEngines.get();
    /** Input has its own single lane: it stays in order and never waits behind a slow command. */
    private final ExecutorService input = Executors.newSingleThreadExecutor();
    private final ExecutorService work = Executors.newCachedThreadPool();
    private final PortalEngine.Listener events = json -> runOnUiThread(() -> post(json));

    @Nullable private WebView web;
    /** How to talk back to the page; known once it has said something. UI thread only. */
    @Nullable private JavaScriptReplyProxy page;

    public static Intent intent(@NonNull Context c) {
        return new Intent(c, PortalActivity.class);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            com.fadcam.ui.dialogkit.JoyToast.error(getApplicationContext(), R.string.portal_old_webview,
                    android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(GROUND);
        web = new WebView(this);
        web.setBackgroundColor(GROUND);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        lockDown(web);
        WebViewCompat.addWebMessageListener(web, "__portalNative", Collections.singleton(ORIGIN),
                (view, message, origin, mainFrame, reply) -> {
                    if (!mainFrame) return;
                    page = reply;
                    PortalWire.Request r = PortalWire.parse(message.getData());
                    // "hello" only tells us where events go.
                    if (r == null || "hello".equals(r.cmd)) return;
                    ExecutorService lane = "input".equals(r.cmd) ? input : work;
                    if (lane.isShutdown()) return;
                    lane.execute(() -> {
                        String answer;
                        try {
                            answer = engine.command(r.engineJson);
                        } catch (RuntimeException e) {
                            com.fadcam.FLog.e("Portal", "command failed: " + r.cmd, e);
                            answer = null;
                        }
                        String out = PortalWire.reply(r.id, answer);
                        runOnUiThread(() -> post(out));
                    });
                });
        engine.addListener(events);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (web == null) {
                    finish();
                    return;
                }
                // An open box in the page closes first.
                web.evaluateJavascript("(function(){var d=document.querySelector('dialog[open]');"
                        + "if(!d)return false;d.close();return true})()", closed -> {
                    if (!"true".equals(closed)) finish();
                });
            }
        });
        web.loadUrl(START);
    }

    private void lockDown(@NonNull WebView view) {
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);   // the page keeps the chosen look here
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setTextZoom(100);             // the look is drawn to size

        WebViewAssetLoader.AssetsPathHandler assets = new WebViewAssetLoader.AssetsPathHandler(this);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/", path -> path.contains("..") ? null : assets.handle("portalui/" + path))
                .build();
        view.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri url = request.getUrl();
                if ("data".equals(url.getScheme()) || "blob".equals(url.getScheme())) return null;
                WebResourceResponse found = local(url) ? loader.shouldInterceptRequest(url) : null;
                if (found == null) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not found",
                            Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                }
                // No sockets, fetches, frames or forms to anywhere else.
                found.setResponseHeaders(Collections.singletonMap("Content-Security-Policy",
                        "connect-src 'self'; frame-src 'none'; object-src 'none'; form-action 'none'"));
                return found;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                return !local(request.getUrl());
            }

            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                finish();               // a dead page must not take the app with it
                return true;
            }
        });
    }

    private static boolean local(@NonNull Uri url) {
        return "https".equals(url.getScheme()) && HOST.equals(url.getAuthority());
    }

    @SuppressLint("RequiresFeature")   // checked in onCreate
    private void post(@NonNull String json) {
        if (page != null && web != null && !isDestroyed()) page.postMessage(json);
    }

    @Override
    protected void onDestroy() {
        engine.removeListener(events);
        input.shutdown();
        work.shutdown();
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
