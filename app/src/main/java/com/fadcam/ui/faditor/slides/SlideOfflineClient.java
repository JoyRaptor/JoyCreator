package com.fadcam.ui.faditor.slides;

import android.content.Context;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

/**
 * Keeps a slide's page on the phone (rules in {@link SlideOffline}), the same way in the preview and in the film.
 * Refuses everything outside, answers a refused picture with a plain note, never lets the page go elsewhere, and
 * puts the guard in front of the slide's own page as it loads (the file on disk stays as it was written).
 */
final class SlideOfflineClient extends WebViewClient {

    private final String note;

    private SlideOfflineClient(@NonNull Context context) {
        note = SlideOffline.note(context.getString(R.string.slide_picture_left_out),
                context.getString(R.string.slide_picture_left_out_why));
    }

    /** Every WebView that draws a slide calls this before it loads one. */
    static void guard(@NonNull WebView view) {
        view.getSettings().setBlockNetworkLoads(true);   // even what this client is never asked about
        view.setWebViewClient(new SlideOfflineClient(view.getContext()));
    }

    @Override
    public boolean shouldOverrideUrlLoading(@NonNull WebView view, @NonNull WebResourceRequest request) {
        return true;   // a slide never goes anywhere
    }

    @Nullable
    @Override
    public WebResourceResponse shouldInterceptRequest(@NonNull WebView view, @NonNull WebResourceRequest request) {
        String url = request.getUrl().toString();
        if (!SlideOffline.isOutside(url)) return request.isForMainFrame() ? guardedPage(request) : null;
        String accept = null;
        Map<String, String> asked = request.getRequestHeaders();
        if (asked != null) {
            for (Map.Entry<String, String> h : asked.entrySet()) {
                if ("accept".equalsIgnoreCase(h.getKey())) accept = h.getValue();
            }
        }
        if (!request.isForMainFrame() && SlideOffline.isPicture(accept, url)) return answer(200, "OK", "image/svg+xml", note);
        return answer(403, "Kept on the phone", "text/plain", "");
    }

    /** The slide's own file with the guard in front; null (the WebView reads it itself) for anything that isn't a file. */
    @Nullable
    private static WebResourceResponse guardedPage(@NonNull WebResourceRequest request) {
        String path = request.getUrl().getPath();
        if (!"file".equalsIgnoreCase(request.getUrl().getScheme()) || path == null || path.startsWith("/android_asset/")) return null;
        String html = SlideHtmlReader.read(new File(path));
        return html == null ? null : answer(200, "OK", "text/html", SlideOffline.guarded(html));
    }

    @NonNull
    private static WebResourceResponse answer(int code, @NonNull String reason, @NonNull String type, @NonNull String body) {
        return new WebResourceResponse(type, "utf-8", code, reason,
                Collections.singletonMap("Access-Control-Allow-Origin", "*"),
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }
}
