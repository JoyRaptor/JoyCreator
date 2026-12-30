package cc.joycreator.textlab;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.doc.DocDrawer;


import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * DOC-1 E2: TextLab title looks on a document's headings, for the shared {@link DocDrawer}. Each heading line's
 * picture is drawn once by TextLab's engine ({@link StudioTextLab#renderBlocking}, the path Studio titles and
 * JoyBrush words take) with the look's light at rest, kept, and baked into the drawer's strips: never per frame,
 * never on body text (card gap 10).
 *
 * <p>On screen: {@link #picture} answers from what is ready and fetches the rest on one worker; {@code onReady} runs
 * on the main thread when a picture arrives (invalidate the drawer there). For an export or a still,
 * {@link #prepare} draws every heading first, so no frame shows a plain heading.</p>
 */
public final class DocHeadingLooks implements DocDrawer.HeadingPictures {

    private static final String TAG = "DocHeadingLooks";
    private static final String RENDER_KEY = "doc-heading";

    private final Context app;
    private final Map<Integer, TitleLook> byLevel = new HashMap<>();
    @Nullable private final Runnable onReady;
    private final Map<String, DocDrawer.Picture> ready = new HashMap<>();
    private final Set<String> asked = new HashSet<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "doc-heading-looks"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean released;

    /** [looks]: heading level (1-6) to the look it wears; a level not in it stays plain. */
    public DocHeadingLooks(@NonNull Context c, @NonNull Map<Integer, TitleLook> looks, @Nullable Runnable onReady) {
        app = c.getApplicationContext();
        for (Map.Entry<Integer, TitleLook> e : looks.entrySet()) {
            TitleLook t = e.getValue().copy();
            t.holdReadable();
            t.light = TitleLook.STILL;   // a still picture: the look's light at rest, not mid-sway
            byLevel.put(e.getKey(), t);
        }
        this.onReady = onReady;
    }

    /** The look settled (or later, for many letters: {@link TitleLook#settledMs}), as JoyBrush's titles and saved pictures have it. At 0 its letters are still arriving: grey, or not there at all. */
    static final long AT_MS = Math.round(LookExport.PICTURE_AT * 1000);
    /** A look's first picture builds its shaders, which takes a phone some seconds. */
    static final long WAIT_MS = 30_000;

    /** Pictures are drawn at the heading's size rounded up to 16 px: crisp, and a zoom step reuses most of them. */
    static float renderEm(float sizePx) {
        return Math.max(16f, (float) Math.ceil(sizePx / 16f) * 16f);
    }

    static String key(@NonNull TitleLook look, @NonNull String text, float em) {
        return look.signature() + '\u0000' + text + '\u0000' + (int) em;
    }

    @Nullable
    @Override
    public DocDrawer.Picture picture(int level, @NonNull String text, float sizePx) {
        TitleLook look = byLevel.get(level);
        if (look == null || text.isEmpty() || released) return null;
        float em = renderEm(sizePx);
        String k = key(look, text, em);
        synchronized (this) {
            DocDrawer.Picture p = ready.get(k);
            if (p != null) return p;
            if (!asked.add(k)) return null;
        }
        worker.execute(() -> {
            DocDrawer.Picture p = draw(look, text, em);
            if (p == null) return;
            synchronized (this) {
                if (released) { p.bitmap.recycle(); return; }
                ready.put(k, p);
            }
            if (onReady != null) main.post(onReady);
        });
        return null;
    }

    /** Every looked heading of {@code page} drawn now (an export, a still). Blocks; never on the main thread. */
    @WorkerThread
    public void prepare(@NonNull com.fadcam.doc.DocPage page) {
        for (com.fadcam.markdoc.DocLayout.Line line : page.layout.lines) {
            int level = page.headingLevel(line);
            if (level <= 0 || line.runs.isEmpty()) continue;
            TitleLook look = byLevel.get(level);
            if (look == null) continue;
            StringBuilder sb = new StringBuilder();
            for (com.fadcam.markdoc.DocLayout.Run run : line.runs) sb.append(run.text);
            String text = sb.toString().trim();
            float em = renderEm(line.runs.get(0).font.size);
            String k = key(look, text, em);
            synchronized (this) { if (ready.containsKey(k) || released) continue; }
            DocDrawer.Picture p = draw(look, text, em);
            if (p == null) continue;
            synchronized (this) {
                if (released) { p.bitmap.recycle(); return; }
                ready.put(k, p);
                asked.add(k);
            }
        }
    }

    /**
     * The heading's picture at {@code em}; when TextLab cannot draw it there (a low-memory phone runs out building the
     * letters), again at half the size and half again, down to {@link #MIN_EM}: a softer heading that still wears its
     * look, never a silent fall back to plain words. Each step down is logged.
     */
    @Nullable
    private DocDrawer.Picture draw(@NonNull TitleLook look, @NonNull String text, float em) {
        for (float at = em; ; at = Math.max(MIN_EM, at / 2f)) {
            try {
                StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking(RENDER_KEY, look, text, look.settledMs(text, AT_MS), at, WAIT_MS, null);
                if (f != null) {
                    if (at < em) Log.w(TAG, "heading look " + look.name + " drawn at " + (int) at + " px instead of " + (int) em
                            + " (TextLab could not draw it bigger here, likely memory): it is shown softer, scaled up");
                    return new DocDrawer.Picture(f.bitmap, (float) f.em);
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "heading look " + look.name + " not drawn at " + (int) at + " px", e);
            }
            if (at <= MIN_EM) break;
        }
        Log.w(TAG, "heading look " + look.name + " not drawn at any size down to " + (int) MIN_EM
                + " px: this heading shows in the page's own look");
        return null;
    }

    /** The smallest picture a heading is drawn at before it is left plain (scaled up on the page). */
    static final float MIN_EM = 16f;

    /** Pictures freed; the worker stops. A drawer still holding this draws plain headings. */
    public void release() {
        synchronized (this) {
            released = true;
            for (DocDrawer.Picture p : ready.values()) p.bitmap.recycle();
            ready.clear();
            asked.clear();
        }
        worker.shutdown();
    }
}
