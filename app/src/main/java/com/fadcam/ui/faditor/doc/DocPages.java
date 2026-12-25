package com.fadcam.ui.faditor.doc;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.R;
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

import cc.joycreator.textlab.DocHeadingLooks;
import cc.joycreator.textlab.TitleLook;
import cc.joycreator.webpage.WebPageFile;
import cc.joycreator.webpage.WebPageStrips;
import cc.joycreator.webpage.WebPageText;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DOC-1j: laid-out pages for Studio document objects, for ONE drawing thread (the preview's main thread, or one export).
 * The file in the Joy Creator folder is the truth: its words are read and parsed once per file (again only when the file
 * changed), and a page is laid out once per words, look, background and text size. Scrolling, zoom and aspect never lay out
 * again ({@link DocWindow}).
 *
 * <p>DOC-1m: a document whose headings wear a TextLab look gets one {@link DocHeadingLooks} per look ({@link #headings}),
 * shared by every page wearing it. On screen its pictures arrive on their own and {@link #setOnHeadingReady} hears it; an
 * export ({@code export} true) draws every heading of a page before the page is handed back, so no frame shows a plain one.</p>
 */
public final class DocPages {

    private static final String TAG = "DocPages";

    private final Context app;
    private final boolean dark;
    private final Map<String, Words> words = new HashMap<>();
    private final Map<String, DocPage> pages = new HashMap<>();
    private final Map<String, DocLook> looks = new HashMap<>();
    private final Map<String, DocHeadingLooks> headings = new HashMap<>();
    /** Page key + heading look pairs whose headings were drawn for the export. */
    private final java.util.Set<String> prepared = new java.util.HashSet<>();
    private final boolean export;
    @Nullable private volatile Runnable onHeadingReady;

    private static final class Words {
        final long size, modified;
        final List<Block> blocks;
        final com.fadcam.doc.DocPictures pictures;

        Words(long size, long modified, List<Block> blocks, com.fadcam.doc.DocPictures pictures) {
            this.pictures = pictures;
            this.size = size;
            this.modified = modified;
            this.blocks = blocks;
        }
    }

    public DocPages(@NonNull Context c) {
        this(c, false);
    }

    /** {@code export}: {@link #load} draws every looked heading before it hands the page back. */
    public DocPages(@NonNull Context c, boolean export) {
        this.app = c.getApplicationContext();
        this.dark = true;   // Studio is a dark room; a theme file's dark half
        this.export = export;
    }

    /** Runs on the main thread when a heading picture arrives (repaint the strips of every document on screen). */
    public void setOnHeadingReady(@Nullable Runnable r) {
        onHeadingReady = r;
    }

    /** The heading pictures for {@code d}'s heading look (# and ##); null when its headings are plain. */
    @Nullable
    public synchronized DocHeadingLooks headings(@NonNull DocObject d) {
        if (d.headingLook == null) return null;
        String key = d.headingLook.signature();
        DocHeadingLooks h = headings.get(key);
        if (h == null) {
            Map<Integer, TitleLook> by = new HashMap<>();
            for (int level : HEADING_LEVELS) by.put(level, d.headingLook);
            h = new DocHeadingLooks(app, by, () -> {
                Runnable r = onHeadingReady;
                if (r != null) r.run();
            });
            headings.put(key, h);
        }
        return h;
    }

    /** The heading levels a heading look goes on: the title and the parts (smaller headings stay in the page's look). */
    static final int[] HEADING_LEVELS = {1, 2};

    /** Every heading picture freed (the export ended, the editor closed). */
    public synchronized void release() {
        for (DocHeadingLooks h : headings.values()) h.release();
        headings.clear();
        prepared.clear();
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
    /**
     * DOC-1m: the colour the host paints under {@code d}'s VisLab look (its page look's own), or 0 when none is painted
     * (no look, Page background off, or the look not read yet: the page is not drawn before it is).
     */
    public synchronized int underColour(@NonNull DocObject d) {
        if (!d.underColour()) return 0;
        DocLook look = looks.get(d.lookKey);
        return look == null ? 0 : look.background;
    }

    @WorkerThread
    @Nullable
    public synchronized DocPage load(@NonNull DocObject d) {
        if (d.web) return webPage(d);
        Words w = read(d.rel);
        if (w == null) return null;
        String key = pageKey(d);
        DocPage p = pages.get(key);
        if (p != null) return prepareHeadings(d, key, p);
        DocLook look = looks.get(d.lookKey);
        if (look == null) {
            look = DocLookShelf.look(app, d.lookKey, dark);
            looks.put(d.lookKey, look);
        }
        if (!d.pageColour()) {   // no background, or a VisLab look stands behind the words
            look = look.copy(look.id + "+clear", look.name);
            look.background = 0x00000000;   // only the words (code boxes and table bands keep their own colours)
        }
        // a measurer per page: the page keeps it and the drawing thread paints with its Paints, never the thread laying out
        p = DocPage.of(w.blocks, DocWindow.layoutWidth(d.textSize), DocWindow.REF_WIDTH, look, new AndroidTextMeasurer(), w.pictures);
        pages.put(key, p);
        return prepareHeadings(d, key, p);
    }

    /**
     * P120: a saved web page, from its file in the project. When that cannot be read the preview's page says so; an export
     * gets null and leaves it out, as it does a document that is gone.
     */
    @Nullable
    private DocPage webPage(@NonNull DocObject d) {
        DocPage p = pages.get(pageKey(d));
        if (p != null) return p;
        DocLook look = DocLookShelf.look(app, DocObject.DEFAULT_LOOK, dark);
        try {
            if (d.webFile() == null) throw new java.io.FileNotFoundException();
            WebPageFile f = new WebPageFile(d.webFile());
            java.util.List<WebPageText.Passage> heads = new java.util.ArrayList<>();
            for (WebPageText.Passage h : f.passages) if (h.level > 0) heads.add(h);
            int[] levels = new int[heads.size()];
            String[] titles = new String[heads.size()];
            float[] ys = new float[heads.size()];
            for (int i = 0; i < titles.length; i++) {
                levels[i] = heads.get(i).level;
                titles[i] = heads.get(i).text;
                ys[i] = heads.get(i).top();
            }
            look = look.copy(look.id + "+white", look.name);
            look.background = 0xFFFFFFFF;   // under a strip that is damaged
            p = DocPage.ofStrips(com.fadcam.markdoc.DocLayout.ofStrips(WebPageFile.WIDTH, f.height, WebPageFile.STRIP, levels, titles, ys),
                    new WebPageStrips(f), look, new AndroidTextMeasurer());
        } catch (java.io.IOException e) {
            if (export) return null;
            boolean newer = e instanceof WebPageFile.Unreadable && ((WebPageFile.Unreadable) e).why == WebPageFile.Why.NEWER;
            boolean gone = d.webFile() == null || !d.webFile().isFile();
            p = DocPage.of(app.getString(newer ? R.string.web_page_newer : gone ? R.string.web_page_gone : R.string.web_page_damaged),
                    DocWindow.REF_WIDTH, look, new AndroidTextMeasurer());
        }
        pages.put(pageKey(d), p);
        return p;
    }

    /** The export draws a page's looked headings once, before its first frame. */
    @NonNull
    private DocPage prepareHeadings(@NonNull DocObject d, @NonNull String key, @NonNull DocPage p) {
        if (!export || d.headingLook == null || !prepared.add(key + "|" + d.headingLook.signature())) return p;
        DocHeadingLooks h = headings(d);
        if (h != null) h.prepare(p);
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
            List<Block> blocks = MdParser.parse(DocText.decode(jf.readAll(rel)).body);
            w = new Words(e.size, e.modified, blocks, com.fadcam.doc.DocPictures.read(app, rel, blocks));
            words.put(rel, w);
            pages.keySet().removeIf(k -> k.startsWith(rel + "|"));
            return w;
        } catch (Exception ex) {
            FLog.w(TAG, "document not read: " + rel, ex);
            return null;
        }
    }

    /** What a laid-out page depends on (not the heading look: that changes only the pictures, never the layout). */
    @NonNull
    public static String pageKey(@NonNull DocObject d) {
        return d.rel + "|" + d.lookKey + "|" + d.pageColour() + "|" + d.textSize;
    }
}
