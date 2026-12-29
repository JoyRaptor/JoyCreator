package com.fadcam.ui.faditor.slides;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * Holds a {@link WebView} that gives a live, scrubbable preview of an
 * AI-authored slide inside the editor — the same HTML that gets rasterized at
 * export, driven by the playhead instead of frame-stepped.
 *
 * <p>Load the slide HTML once via {@link #loadSlide}, then call {@link #seekTo}
 * as the playhead moves. Readiness fires once the page calls
 * {@code Faditor.register(...)} (surfaced as the {@code FADITOR_READY} title).</p>
 *
 * <p>Communication is one-directional (Java → JS via {@code evaluateJavascript});
 * there is no JS-to-Java bridge to secure.</p>
 *
 * <p>The page stands IN this view, because Android can take it away (see {@link PageLoss}) and a WebView that lost its
 * page is of no more use. A new one then takes its place, at the same moment, and whoever holds this view sees no
 * change. When that doesn't help, a {@link SlideCalmCard} says so.</p>
 */
public class GeneratedSlideView extends FrameLayout {

    private static final String READY_TITLE = "FADITOR_READY";

    /** Null while there is none: just lost, or not to be drawn. */
    @Nullable private WebView page;
    @Nullable private SlideCalmCard calm;
    /** What {@link #calm} says: the card's page file isn't there. */
    private boolean missing;
    /** Lost while nobody could see it: made anew when it is seen again. */
    private boolean owed;
    private boolean seen;
    private boolean destroyed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable anew = this::makeAnew;
    private final Runnable lookAgain = this::lookForPage;
    private boolean ready;
    @Nullable private Runnable onReadyListener;
    @Nullable private Runnable onDoubleTapListener;
    @Nullable private android.view.GestureDetector gestureDetector;
    private long pendingSeekMs = -1;
    private long lastSeekMs = 0;
    @Nullable private File loaded;
    private int loads;
    /** Every preview alive (main thread only), for {@link #reloadAll}. */
    private static final java.util.Set<GeneratedSlideView> ALL =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    public GeneratedSlideView(@NonNull Context context) {
        super(context);
        ALL.add(this);
        makePage();
    }

    public GeneratedSlideView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        ALL.add(this);
        makePage();
    }

    @SuppressWarnings("SetJavaScriptEnabled")
    private void makePage() {
        final WebView made = new WebView(getContext());
        page = made;
        made.setBackgroundColor(Color.TRANSPARENT);
        made.setVerticalScrollBarEnabled(false);   // it stood at the card's edge for a moment after each load; the film has none
        made.setHorizontalScrollBarEnabled(false);
        WebSettings settings = made.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(true);
        // The fixed-pixel stage is scaled to fit by fitStage(), NOT by page zoom. Overview mode
        // used to do it, but WebView will not zoom out past 25%, and a 1080-wide stage in a
        // ~390px preview needs ~18%: the preview showed the left ~70% of every slide, the title
        // pushed off the right edge (Note 9, 2026-10-15). The capture activity renders 1:1.
        settings.setUseWideViewPort(false);
        settings.setLoadWithOverviewMode(false);

        SlideOfflineClient client = SlideOfflineClient.guard(made);
        client.first = UNSEEN;
        client.lost = crashed -> pageLost(made, crashed);
        made.setWebChromeClient(new SlideChrome() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                super.onReceivedTitle(view, title);
                if (READY_TITLE.equals(title) && page == made) {
                    ready = true;
                    fitStage();
                    if (pendingSeekMs >= 0) {
                        seekTo(pendingSeekMs);
                        pendingSeekMs = -1;
                    }
                    if (onReadyListener != null) onReadyListener.run();
                }
            }
        });
        addView(made, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    // ---- the page is taken away

    private void pageLost(@NonNull WebView gone, boolean crashed) {
        dropPage(gone);
        if (destroyed || page != null) return;
        if (loaded == null) {   // nothing was in it yet
            owed = true;
            return;
        }
        pendingSeekMs = lastSeekMs;
        // While a card is being drawn for the film, the crash may well be that one's: this card isn't blamed for it.
        boolean blamed = crashed && !SlideRenderActivity.drawingNow();
        if (!PageLoss.SHOWN.goesOn(PageLoss.key(loaded), SystemClock.elapsedRealtime(), blamed)) {
            showCalm(false);
            return;
        }
        owed = true;
        if (seen) handler.postDelayed(anew, 400);   // the app's other pages hear of it first; the old process is gone by then
    }

    private void dropPage(@NonNull WebView gone) {
        if (gone == page) {
            page = null;
            ready = false;
        }
        removeView(gone);
        gone.destroy();
    }

    private void makeAnew() {
        if (!owed || destroyed) return;
        owed = false;
        if (loaded != null) loadSlide(loaded);
    }

    private void showCalm(boolean noFile) {
        owed = false;
        handler.removeCallbacks(anew);
        if (page != null) dropPage(page);
        if (calm != null && missing == noFile) return;
        if (calm != null) removeView(calm);
        missing = noFile;
        calm = new SlideCalmCard(getContext(), noFile ? null : this::tryAgain);
        addView(calm, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        lookForPage();
    }

    /** A Relink, an Undo or Joybot can bring the page back: then the card is back by itself. Looked for only while it is missed and seen. */
    private void lookForPage() {
        handler.removeCallbacks(lookAgain);
        if (calm == null || !missing || !seen || destroyed || loaded == null) return;
        if (loaded.isFile()) {
            pendingSeekMs = lastSeekMs;
            loadSlide(loaded);
        } else {
            handler.postDelayed(lookAgain, 1000);
        }
    }

    /** The card's page file isn't there, and it says so. */
    public boolean isMissing() { return calm != null && missing; }

    private void tryAgain() {
        if (loaded == null) return;
        PageLoss.SHOWN.askedFor(PageLoss.key(loaded));
        pendingSeekMs = lastSeekMs;
        loadSlide(loaded);
    }

    /** It couldn't be drawn, and says so. */
    public boolean isCalm() { return calm != null; }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        seen = isVisible;
        if (isVisible && owed) handler.post(anew);
        if (isVisible && isMissing()) handler.post(lookAgain);
    }

    /** For good: the view isn't used after this. */
    public void destroy() {
        destroyed = true;
        ALL.remove(this);
        handler.removeCallbacks(anew);
        handler.removeCallbacks(lookAgain);
        if (page != null) dropPage(page);
    }

    public void evaluateJavascript(@NonNull String script, @Nullable ValueCallback<String> answer) {
        if (page != null) page.evaluateJavascript(script, answer);
        else if (answer != null) answer.onReceiveValue(null);
    }

    public void setOnReadyListener(@Nullable Runnable listener) {
        this.onReadyListener = listener;
    }

    /** Double-tap on the slide preview = the slide's advanced menu (code editor). */
    public void setOnDoubleTapListener(@Nullable Runnable listener) {
        this.onDoubleTapListener = listener;
        if (listener != null && gestureDetector == null) {
            gestureDetector = new android.view.GestureDetector(getContext(),
                    new android.view.GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onDoubleTap(@NonNull android.view.MotionEvent e) {
                            if (onDoubleTapListener != null) {
                                onDoubleTapListener.run();
                                return true;
                            }
                            return false;
                        }
                    });
        }
    }

    /** Touches are this view's own (its owner moves the card by them), but for the button that tries again. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return calm == null || !calm.onButton(event.getX(), event.getY());
    }

    /** This finger is on a card's "Try again". Asked by the layer over the preview that otherwise takes every touch. */
    public static boolean tryAgainAt(@NonNull MotionEvent event) {
        for (GeneratedSlideView v : ALL) if (v.calm != null && v.calm.buttonIsAt(event.getRawX(), event.getRawY())) return true;
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (gestureDetector != null) gestureDetector.onTouchEvent(event);
        return page != null ? page.onTouchEvent(event) : gestureDetector != null || super.onTouchEvent(event);
    }

    /**
     * Load a slide's authored HTML file from its OWN directory, so relative
     * refs (the runtime scripts, and any images the user drops next to the
     * HTML) resolve there. The runtime scripts are copied in first.
     */
    public void loadSlide(@NonNull File htmlFile) {
        ready = false;
        // The same address again keeps its title, so the page's "ready" was not heard: the card stood unscaled and
        // still until the editor built it anew (12-23). A new address each time it is loaded again.
        String again = htmlFile.equals(loaded) ? "?again=" + ++loads : "";
        loaded = htmlFile;
        PageLoss.Show show = PageLoss.SHOWN.show(htmlFile, SystemClock.elapsedRealtime());
        if (show != PageLoss.Show.PAGE) {
            showCalm(show == PageLoss.Show.MISSING);
            return;
        }
        owed = false;
        if (page == null) {
            try {
                makePage();
            } catch (RuntimeException e) {   // the phone is full, or Android is updating its web view
                com.fadcam.FLog.w("GeneratedSlideView", "no new page for a card", e);
                showCalm(false);
                return;
            }
        }
        if (calm != null) {
            removeView(calm);
            calm = null;
        }
        File dir = htmlFile.getParentFile();
        if (dir != null) SlideFiles.ensureRuntimeIn(getContext(), dir);
        page.loadUrl(android.net.Uri.fromFile(htmlFile) + again);
    }

    /** The person changed what cards may use: every card on screen loads again, at the moment it was showing. */
    public static void reloadAll() {
        for (GeneratedSlideView v : new java.util.ArrayList<>(ALL)) {
            if (v.loaded == null || !v.isAttachedToWindow()) continue;
            v.pendingSeekMs = v.lastSeekMs;
            v.loadSlide(v.loaded);
        }
    }

    /**
     * Scale the page so its #stage exactly fills this view — the whole slide, at any preview size.
     * A CSS transform has no minimum, unlike page zoom.
     */
    private void fitStage() {
        evaluateJavascript(FIT_JS + SEEN, null);
    }

    private static final String SEEN = "document.documentElement.style.opacity='';";

    /**
     * Unseen until it is scaled: something from the web can hold "ready" up for seconds, and the card stood there far
     * too big. Not scaled earlier instead: a card that measures itself as it starts would get other numbers than in the
     * film. A card that never says it is ready is shown a second after it loaded.
     */
    private static final String UNSEEN = "<script>document.documentElement.style.opacity='0';"
            + "addEventListener('load',function(){setTimeout(function(){" + SEEN + "},1000)});</script>";

    /**
     * Installs {@code __jbFit} once and runs it. It scales the #stage element (the body when a
     * page has none) — not the root element, whose transform Chromium applied twice (the slide
     * shrank into the top-left corner, Note 9, 2026-10-15). It is re-run on every seek as well as
     * on resize: the view's size can land before or after the page reports ready, and a fit made
     * once raced it (measured: scaled for a 788-wide viewport inside a 197-wide view).
     */
    private static final String FIT_JS = "(function(){if(!window.__jbFit){window.__jbFit=function(){"
            + "var s=document.getElementById('stage')||document.body;if(!s)return;"
            + "var w=s.offsetWidth,h=s.offsetHeight;if(!w||!h||!innerWidth)return;"
            + "var t='scale('+Math.min(innerWidth/w,innerHeight/h)+')';"
            + "if(s.style.transform===t)return;"
            + "s.style.transformOrigin='0 0';s.style.transform=t;"
            + "document.documentElement.style.overflow='hidden';document.body.style.overflow='hidden';};"
            + "addEventListener('resize',window.__jbFit);}window.__jbFit();})();";

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        // innerWidth follows the view; refit once the page has caught up with the new size.
        if (ready) post(this::fitStage);
    }

    /** Seek the slide's GSAP timeline to the given local time (ms). */
    public void seekTo(long ms) {
        lastSeekMs = ms;
        if (!ready) {
            pendingSeekMs = ms;
            return;
        }
        evaluateJavascript("Faditor.seek(" + Math.max(0, ms) + ");window.__jbFit&&__jbFit();", null);
    }

    public boolean isReady() {
        return ready;
    }
}
