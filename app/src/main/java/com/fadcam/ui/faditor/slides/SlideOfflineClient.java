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
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stands between a card's page and the web, the same way in the preview and in the film (rules in {@link SlideOffline}
 * and {@link SlideWeb}). The page never reaches a server itself: this brings what the person allows (a saved copy
 * first), draws a plain note for a picture that is not there, and never lets the page go elsewhere. The guard is put
 * in front of the page as it loads; the file on disk stays as it was written.
 */
final class SlideOfflineClient extends WebViewClient {

    private final Context context;
    @Nullable private volatile File page;
    private volatile boolean usesWeb;
    /** The app's own piece of page, before the card's. */
    @NonNull volatile String first = "";
    /** Told on the main thread that Android took this page away; the WebView can't be used again. */
    interface Lost { void lost(boolean crashed); }
    @Nullable volatile Lost lost;
    private final List<String> bringing = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> without = ConcurrentHashMap.newKeySet();

    private SlideOfflineClient(@NonNull Context context) { this.context = context; }

    /** Every WebView that draws a slide calls this before it loads one. */
    @NonNull
    static SlideOfflineClient guard(@NonNull WebView view) {
        android.webkit.WebSettings s = view.getSettings();
        s.setBlockNetworkLoads(true);   // even what this client is never asked about
        // Nothing a card brings from the web may reach the app's insides. Not settings: never loosen these.
        s.setDomStorageEnabled(false);   // one store for every card in the app, so it would leak between projects
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        SlideOfflineClient c = new SlideOfflineClient(view.getContext());
        view.setWebViewClient(c);
        return c;
    }

    /** The page asks for something from the web, so a film must wait for it to arrive. */
    boolean usesWeb() { return usesWeb; }

    /** Something is still on its way. */
    boolean waiting() { return !bringing.isEmpty(); }

    /** The addresses this page had to go without; one still on its way when the wait ran out is among them. */
    @NonNull
    Set<String> without() { return without; }

    /** The film starts now: what isn't here yet won't be in it. */
    void waitIsOver() {
        synchronized (bringing) { without.addAll(bringing); }
    }

    /** All web pages of the app share one process. Android ends the app when it is lost, unless every page answers true. */
    @androidx.annotation.RequiresApi(26)
    @Override
    public boolean onRenderProcessGone(@NonNull WebView view, @NonNull android.webkit.RenderProcessGoneDetail detail) {
        com.fadcam.FLog.w("SlideOfflineClient", "a card's page was lost, " + (detail.didCrash() ? "crashed" : "the phone took it back"));
        Lost l = lost;
        if (l != null) l.lost(detail.didCrash());
        return true;
    }

    @Override
    public boolean shouldOverrideUrlLoading(@NonNull WebView view, @NonNull WebResourceRequest request) {
        return true;   // a slide never goes anywhere
    }

    @Nullable
    @Override
    public WebResourceResponse shouldInterceptRequest(@NonNull WebView view, @NonNull WebResourceRequest request) {
        String url = request.getUrl().toString();
        if (!SlideOffline.isOutside(url)) {
            if (request.isForMainFrame()) return guardedPage(request);
            return url.regionMatches(true, 0, "file:", 0, 5) && !beside(request.getUrl().getPath()) ? refuse() : null;
        }
        String accept = null;
        Map<String, String> asked = request.getRequestHeaders();
        if (asked != null) {
            for (Map.Entry<String, String> h : asked.entrySet()) {
                if ("accept".equalsIgnoreCase(h.getKey())) accept = h.getValue();
            }
        }
        File html = page;
        File project = html == null ? null : SlideWeb.projectOf(html);
        // Only something fetched to be looked at: a page that sends, or goes somewhere, gets nothing.
        if (request.isForMainFrame() || project == null || !"GET".equalsIgnoreCase(request.getMethod())
                || !url.toLowerCase(Locale.ROOT).startsWith("http") || SlideWeb.isOwnDoor(request.getUrl())) return refuse();
        usesWeb = true;
        bringing.add(url);
        try {
            return bring(project, url, SlideOffline.isPicture(accept, url));
        } finally {
            bringing.remove(url);
        }
    }

    @NonNull
    private WebResourceResponse bring(@NonNull File project, @NonNull String url, boolean picture) {
        String place = SlideWeb.place(url);
        String id = project.getName();
        File f = SlideWeb.savedCopy(project, url);
        boolean allowed = SlideWeb.allowed(context, id, place);
        if (f == null && allowed) {
            String[] stoppedAt = new String[1];
            f = SlideWeb.fetch(context, project, url, picture, stoppedAt);
            if (f == null && stoppedAt[0] != null) {   // that website passed it on to one the person hasn't allowed
                url = stoppedAt[0];
                place = SlideWeb.place(url);
                allowed = false;
            }
        }
        if (f != null) {
            try {
                return answer(200, "OK", SlideOffline.typeOf(f.getName()), new FileInputStream(f));
            } catch (IOException e) {
                com.fadcam.FLog.w("SlideOfflineClient", "a copy went away", e);
            }
        }
        without.add(url);
        if (allowed) SlideWeb.sayFailed(id, url);
        if (!allowed && !SlideWeb.refused(context, id, place)) SlideWeb.ask(id, place, picture);
        if (!picture) return refuse();
        return answer(200, "OK", "image/svg+xml", bytes(SlideOffline.note(
                context.getString(allowed ? R.string.slide_picture_missing : R.string.slide_picture_left_out),
                context.getString(allowed ? R.string.slide_picture_missing_why : R.string.slide_picture_left_out_why, place))));
    }

    /** In the card's own folder, or the app's published pieces (assets hold nothing secret). */
    private boolean beside(@Nullable String path) {
        File html = page;
        if (path == null || html == null || html.getParentFile() == null) return false;
        try {
            return SlideOffline.isBeside(new File(path).getCanonicalPath(), html.getParentFile().getCanonicalPath());
        } catch (IOException e) {
            return false;
        }
    }

    /** The slide's own file with the guard in front; null (the WebView reads it itself) for anything that isn't a file. */
    @Nullable
    private WebResourceResponse guardedPage(@NonNull WebResourceRequest request) {
        String path = request.getUrl().getPath();
        if (!"file".equalsIgnoreCase(request.getUrl().getScheme()) || path == null || path.startsWith("/android_asset/")) return null;
        File file = new File(path);
        page = file;
        without.clear();
        String html = SlideHtmlReader.read(file);
        usesWeb = html != null && (SlideOffline.wantsOutside(html) || cc.joycreator.library.CardParts.uses(html));
        return html == null ? null : answer(200, "OK", "text/html", bytes(SlideOffline.guarded(html, first)));
    }

    @NonNull
    private static WebResourceResponse refuse() { return answer(403, "Kept on the phone", "text/plain", bytes("")); }

    @NonNull
    private static InputStream bytes(@NonNull String s) { return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }

    @NonNull
    private static WebResourceResponse answer(int code, @NonNull String reason, @NonNull String type, @NonNull InputStream body) {
        boolean words = type.startsWith("text/") || type.endsWith("xml") || type.endsWith("json");
        return new WebResourceResponse(type, words ? "utf-8" : null, code, reason,
                Collections.singletonMap("Access-Control-Allow-Origin", "*"), body);
    }
}
