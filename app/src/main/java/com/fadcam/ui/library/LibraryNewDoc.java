package com.fadcam.ui.library;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

/**
 * DOC-1c: the Documents chip's New document. An empty "Untitled.md" ("Untitled 2.md" when taken) at the top of the
 * Joy Creator folder, where new work goes, then the editor on it.
 */
final class LibraryNewDoc {

    private LibraryNewDoc() {}

    static void start(@NonNull Fragment f) {
        Activity a = f.getActivity();
        if (a == null) return;
        final Context app = a.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        JoyFolderHome.io().execute(() -> {
            String rel = null;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, null);
                    rel = DocText.create(jf, dir, app.getString(R.string.library_new_document_name), null);
                    jf.saveIndex();
                }
            } catch (Exception e) {
                FLog.w("LibraryNewDoc", "could not make a new document", e);
            }
            final String made = rel;
            main.post(() -> {
                Activity now = f.getActivity();
                if (now == null || now.isFinishing()) return;
                if (made == null) {
                    JoyToast.error(now, R.string.library_new_document_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                FLog.i("LibraryDoor", "new document " + made);
                now.startActivity(DocEditActivity.intent(now, made));
            });
        });
    }
}
