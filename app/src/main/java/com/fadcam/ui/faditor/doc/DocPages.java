package com.fadcam.ui.faditor.doc;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocLookShelf;
import com.fadcam.doc.DocPage;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.MdParser;
import com.fadcam.ui.faditor.model.DocObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DOC-1j: laid-out pages for Studio document objects, for ONE drawing thread (the preview's main thread, or one export).
 * The file in the Joy Creator folder is the truth: its words are read and parsed once per file (again only when the file
 * changed), and a page is laid out once per words, look, background and text size. Scrolling, zoom and aspect never lay out
 * again ({@link DocWindow}).
 */
public final class DocPages {

    private static final String TAG = "DocPages";

    private final Context app;
    private final boolean dark;
    private final Map<String, Words> words = new HashMap<>();
    private final Map<String, DocPage> pages = new HashMap<>();
    private final Map<String, DocLook> looks = new HashMap<>();

    private static final class Words {
        final long size, modified;
        final List<Block> blocks;

        Words(long size, long modified, List<Block> blocks) {
            this.size = size;
            this.modified = modified;
            this.blocks = blocks;
        }
    }

    public DocPages(@NonNull Context c) {
        this.app = c.getApplicationContext();
        this.dark = true;   // Studio is a dark room; a theme file's dark half
    }

    /** The page as it is known now (no reading): null until {@link #load} has run for these words and settings. */
    @Nullable
    public synchronized DocPage cached(@NonNull DocObject d) {
        return pages.get(pageKey(d));
    }

    /**
     * The page for {@code d}: reads the file when it is new or changed, then lays out when needed. Null when there is no
     * folder or the file is gone or too big. Blocks on the folder: a worker thread (an export), or the folder thread with the
     * result handed to the main thread ({@link #loadAsync}).
     */
    @WorkerThread
    @Nullable
    public synchronized DocPage load(@NonNull DocObject d) {
        Words w = read(d.rel);
        if (w == null) return null;
        String key = pageKey(d);
        DocPage p = pages.get(key);
        if (p != null) return p;
        DocLook look = looks.get(d.lookKey);
        if (look == null) {
            look = DocLookShelf.look(app, d.lookKey, dark);
            looks.put(d.lookKey, look);
        }
        if (!d.background) {
            look = look.copy(look.id + "+clear", look.name);
            look.background = 0x00000000;   // only the words (code boxes and table bands keep their own colours)
        }
        // a measurer per page: the page keeps it and the drawing thread paints with its Paints, never the thread laying out
        p = DocPage.of(w.blocks, DocWindow.layoutWidth(d.textSize), DocWindow.REF_WIDTH, look, new AndroidTextMeasurer());
        pages.put(key, p);
        return p;
    }

    /** {@link #load} on the folder thread; {@code done} on the main thread with the page (null when it cannot be read). */
    public void loadAsync(@NonNull DocObject d, @NonNull java.util.function.Consumer<DocPage> done) {
        final DocObject snap = d.copy();
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        JoyFolderHome.io().execute(() -> {
            DocPage p = null;
            try {
                p = load(snap);
            } catch (RuntimeException e) {
                FLog.w(TAG, "document not laid out: " + snap.rel, e);
            }
            final DocPage got = p;
            main.post(() -> done.accept(got));
        });
    }

    /** Forget the words of {@code rel} (edited in the app): the next load reads the file again. */
    public synchronized void forget(@NonNull String rel) {
        words.remove(rel);
        pages.keySet().removeIf(k -> k.startsWith(rel + "|"));
    }

    @Nullable
    private Words read(@NonNull String rel) {
        try {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return null;
            JoyFs.Entry e = jf.fs.stat(rel);
            if (e == null || e.dir || e.size > DocText.MAX_EDIT_BYTES) return null;
            Words w = words.get(rel);
            if (w != null && w.size == e.size && w.modified == e.modified) return w;
            w = new Words(e.size, e.modified, MdParser.parse(DocText.decode(jf.readAll(rel)).body));
            words.put(rel, w);
            pages.keySet().removeIf(k -> k.startsWith(rel + "|"));
            return w;
        } catch (Exception ex) {
            FLog.w(TAG, "document not read: " + rel, ex);
            return null;
        }
    }

    @NonNull
    private static String pageKey(@NonNull DocObject d) {
        return d.rel + "|" + d.lookKey + "|" + d.background + "|" + d.textSize;
    }
}
