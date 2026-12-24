package com.fadcam.ui.library;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.DocLink;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1v: what a tapped link in a document does. A note opens on top of this one (Back returns, at the same place), a
 * heading is scrolled to, a web address opens in the browser. A note that is not there is said kindly and offered to be
 * made. {@link DocLink} decides which note a link means.
 */
final class DocLinks {

    private static final String TAG = "DocLinks";

    private final Activity a;
    private final String rel;
    private final java.util.function.Predicate<String> toHeading;
    /** Followed from another room ({@link DocLinkActivity}): the screen only stands in for that room, and goes when done. */
    private final boolean passing;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** One tap at a time: a second one while the folder is read would open the note twice. */
    private boolean busy;

    DocLinks(@NonNull Activity a, @NonNull String rel, @NonNull DocReadView page) {
        this(a, rel, page::goToHeading, false);
    }

    DocLinks(@NonNull Activity a, @NonNull String rel, @NonNull java.util.function.Predicate<String> toHeading, boolean passing) {
        this.a = a;
        this.rel = rel;
        this.toHeading = toHeading;
        this.passing = passing;
    }

    void follow(@NonNull String link) {
        DocLink l = DocLink.of(link);
        switch (l.kind) {
            case HEADING: heading(l.heading); return;
            case WEB: web(l.target); return;
            case NOTE: note(l); return;
            default: say(R.string.doc_link_nowhere);
        }
    }

    private void heading(String words) {
        if (!toHeading.test(words)) say(a.getString(R.string.doc_link_no_heading, words));
    }

    private void web(String address) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE));
            leave();
        } catch (ActivityNotFoundException | SecurityException e) {
            say(R.string.doc_link_no_browser);
        }
    }

    private void note(DocLink l) {
        if (busy) return;
        busy = true;
        final Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            String found = null;
            boolean folder = false;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    folder = true;
                    found = find(jf, l.target);
                }
            } catch (Exception e) {
                FLog.w(TAG, "could not look for a linked note", e);
                folder = false;
            }
            final String at = found;
            final boolean looked = folder;
            back(() -> {
                if (at != null) open(at, l.heading);
                else if (!looked) say(R.string.doc_edit_no_folder);
                else offer(l);
            });
        });
    }

    /** From the index first; a note it does not know may have been put there since, so the folder is looked through once. */
    @WorkerThread
    @Nullable
    private String find(@NonNull JoyFolder jf, @NonNull String note) throws java.io.IOException {
        for (int turn = 0; turn < 2; turn++) {
            if (turn == 1) {
                jf.index.scan(jf.fs);
                jf.saveIndex();
            }
            List<String> all = new ArrayList<>();
            for (FolderIndex.Item it : jf.index.items()) all.add(it.path);
            String at = DocLink.find(rel, note, all);
            if (at != null && jf.fs.stat(at) != null) return at;
        }
        return null;
    }

    private void open(@NonNull String at, @Nullable String heading) {
        FLog.i(TAG, "link opens " + at);
        if (!at.equals(rel) || passing && heading != null) {
            a.startActivity(DocEditActivity.linked(a, at, heading, rel));
            leave();
        } else if (heading != null) heading(heading);
        else say(R.string.doc_link_here);
    }

    /** Nobody has written it yet: say so, and offer to begin it. */
    private void offer(DocLink l) {
        String name = DocLink.nameFor(l.target);
        FLog.i(TAG, "link has no note yet: " + name);
        com.fadcam.ui.faditor.StudioDialog.builder(a)
                .setTitle(a.getString(R.string.doc_link_missing_title, FileKind.baseOf(name)))
                .setMessage(R.string.doc_link_missing)
                .setPositiveButton(R.string.doc_link_make, (d, w) -> make(l.target))
                .setNegativeButton(R.string.doc_link_not_now, (d, w) -> leave())
                .setOnCancelListener(d -> leave())
                .show();
    }

    private void make(@NonNull String note) {
        if (busy) return;
        busy = true;
        final Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            String made = null;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    String dir = DocLink.dirFor(rel, note);
                    if (!dir.isEmpty()) jf.fs.mkdirs(dir);
                    made = DocText.create(jf, dir, DocLink.nameFor(note), null);
                    jf.saveIndex();
                }
            } catch (Exception e) {
                FLog.w(TAG, "could not make a linked note", e);
            }
            final String at = made;
            back(() -> {
                if (at == null) say(R.string.library_new_document_failed);
                else open(at, null);
            });
        });
    }

    private void back(@NonNull Runnable then) {
        main.post(() -> {
            busy = false;
            if (!a.isFinishing() && !a.isDestroyed()) then.run();
        });
    }

    private void say(int words) {
        say(a.getString(words));
    }

    private void say(@NonNull String words) {
        if (!passing) { JoyToast.makeText(a, words, Toast.LENGTH_LONG).show(); return; }
        final Context app = a.getApplicationContext();
        leave();
        main.postDelayed(() -> JoyToast.makeText(app, words, Toast.LENGTH_LONG).show(), 400);   // once the room behind is in front again
    }

    private void leave() {
        if (passing) a.finish();
    }
}
