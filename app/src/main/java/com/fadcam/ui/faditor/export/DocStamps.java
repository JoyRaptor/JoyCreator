package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.doc.DocPictures;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.markdoc.MdParser;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.vislab.room.VisLabSession;

import java.util.HashMap;
import java.util.Map;

/**
 * STU-partolddoc: what a film draws that its project only names, as it is now: a document of the Joy Creator folder with the pictures in
 * it, a document look kept there, a MusicScape look. A kept part of a long film is used again only while these are the same
 * ({@link RenderCacheKeys}); before, a document changed after a film stayed in the next film as it had been.
 */
final class DocStamps {
    private static final String TAG = "DocStamps";
    private static final String DOC = RenderCacheKeys.UriStamper.DOC, LOOK = RenderCacheKeys.UriStamper.LOOK, VIS = RenderCacheKeys.UriStamper.VIS;
    private static final String GONE = "gone";

    /** The folder's answers for the export that begins, asked off the main thread. */
    private static volatile Map<String, String> ready = new HashMap<>();

    private DocStamps() { }

    /** Before the parts are planned, which happens on the main thread. */
    @WorkerThread
    static void ready(@NonNull Context c, @NonNull Timeline t) {
        Map<String, String> now = new HashMap<>();
        for (TextOverlayItem o : t.getTextOverlays()) {
            DocObject d = o.getDocObject();
            if (d == null) continue;
            now.computeIfAbsent(DOC + d.rel, k -> ask(c, k));
            if (d.lookKey.startsWith("folder:")) now.computeIfAbsent(LOOK + d.lookKey.substring(7), k -> ask(c, k));
        }
        ready = now;
    }

    @NonNull
    static String of(@NonNull Context c, @NonNull String named) {
        String known = ready.get(named);
        return known != null ? known : ask(c, named);
    }

    @NonNull
    private static String ask(@NonNull Context c, @NonNull String named) {
        try {
            if (named.startsWith(VIS)) {
                String look = VisLabSession.get(c).lookJson(named.substring(VIS.length()));
                return look == null ? GONE : look;
            }
            boolean page = named.startsWith(DOC);
            String rel = named.substring((page ? DOC : LOOK).length());
            JoyFolder f = JoyFolderHome.open(c);
            JoyFs.Entry e = f == null ? null : f.fs.stat(rel);
            if (e == null || e.dir) return GONE;
            String stamp = e.size + "/" + e.modified;
            if (!page || e.size > DocText.MAX_EDIT_BYTES) return stamp;
            return stamp + DocPictures.stamp(f, rel, MdParser.parse(DocText.decode(f.readAll(rel)).body));
        } catch (Exception e) {
            FLog.w(TAG, "not known as it is now, so its parts are made again: " + named, e);
            return "unread " + System.nanoTime();
        }
    }
}
