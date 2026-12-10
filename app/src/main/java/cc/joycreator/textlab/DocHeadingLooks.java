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
            t.light = TitleLook.STILL;   // a still picture: the look's light at rest, not mid-sway
            byLevel.put(e.getKey(), t);
        }
        this.onReady = onReady;
    }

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

    @Nullable
    private DocDrawer.Picture draw(@NonNull TitleLook look, @NonNull String text, float em) {
        try {
            StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking(RENDER_KEY, look, text, 0L, em);
            if (f == null) return null;
            return new DocDrawer.Picture(f.bitmap, (float) f.em);
        } catch (Exception e) {
            Log.w(TAG, "heading look not drawn: " + look.name, e);   // the heading stays plain
            return null;
        }
    }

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
