package com.fadcam.joyfolder.studio;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectBundle;
import com.fadcam.ui.faditor.project.ProjectConsolidator;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;

/**
 * Send one Studio project to another device as a single {@code <Name>.joy} file (BAK-1, 2026-12-18) through Android's
 * share sheet: Quick Share, Nearby, a chat app, a cloud folder. The file is the project bundle ({@link ProjectBundle}:
 * the project and every picture, clip and sound inside it); on the other device Joy Creator opens it
 * ({@code ShareInActivity}) and adds it as a new project, never over one already there.
 *
 * <p>A project that uses files kept outside it is asked about first: they are copied in (Consolidate; the originals stay)
 * so nothing arrives missing.</p>
 */
public final class ProjectSend {

    private static final String TAG = "ProjectSend";

    private ProjectSend() {}

    public static void send(Activity a, String projectId, String name) {
        final Handler main = new Handler(Looper.getMainLooper());
        final String label = name == null || name.trim().isEmpty() ? "Project" : name.trim();
        new Thread(() -> {
            FaditorProject p = new ProjectStorage(a).load(projectId);
            boolean whole = p != null && ProjectBundle.isConsolidated(a, p);
            main.post(() -> {
                if (a.isFinishing()) return;
                if (p == null) {
                    JoyToast.error(a, a.getString(R.string.send_project_failed, label, ""), Toast.LENGTH_LONG).show();
                } else if (whole) {
                    pack(a, projectId, label, false);
                } else {
                    StudioDialog.builder(a).kind(DialogKind.FORK)
                            .setTitle(a.getString(R.string.send_project_outside_title))
                            .setMessage(a.getString(R.string.send_project_outside, label))
                            .setPositiveButton(a.getString(R.string.send_project_copy_and_send), (d, w) -> pack(a, projectId, label, true))
                            .setNegativeButton(a.getString(R.string.backup_cancel), null)
                            .show();
                }
            });
        }, "project-send").start();
    }

    /** A file name any receiving phone accepts: the project's name without the characters file systems refuse. */
    static String fileNameOf(String name) {
        String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        if (clean.isEmpty() || clean.startsWith(".")) clean = "Project" + clean;
        if (clean.length() > 80) clean = clean.substring(0, 80).trim();
        return clean + ".joy";
    }

    /**
     * The project as one {@code <label>.joy} file in {@code dir}. With {@code copyInFirst}, files it uses from outside are copied
     * into it first (Consolidate; the originals stay). Throws with the reason when it cannot be packed.
     */
    public static File packTo(android.content.Context c, String projectId, String label, boolean copyInFirst, File dir)
            throws java.io.IOException {
        if (copyInFirst) {
            FaditorProject p = new ProjectStorage(c).load(projectId);
            if (p == null) throw new java.io.IOException("the project could not be read");
            if (!ProjectBundle.isConsolidated(c, p)) {
                ProjectConsolidator.Result r = ProjectConsolidator.consolidateProject(c, p, null);
                if (r == null || !r.ok) throw new java.io.IOException(r == null || r.error == null ? "its files could not be copied in" : r.error);
            }
        }
        dir.mkdirs();
        File out = new File(dir, fileNameOf(label));
        ProjectBundle.ExportResult r = ProjectBundle.exportToZip(c, projectId, out);
        if (!r.ok) {
            out.delete();
            throw new java.io.IOException(r.error == null ? "it could not be packed" : r.error);
        }
        return out;
    }

    private static void pack(Activity a, String projectId, String label, boolean copyInFirst) {
        final Handler main = new Handler(Looper.getMainLooper());
        JoyToast.makeText(a, a.getString(R.string.send_project_packing, label), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File out = null;
            String problem = null;
            try {
                File dir = new File(a.getCacheDir(), "send");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();   // only the last one sent is kept
                out = packTo(a, projectId, label, copyInFirst, dir);
            } catch (Exception e) {
                Log.w(TAG, "project not packed", e);
                problem = e.getMessage();
                out = null;
            }
            final File f = out;
            final String why = cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(problem == null ? "" : problem);
            main.post(() -> {
                if (a.isFinishing()) return;
                if (f == null) {
                    JoyToast.error(a, a.getString(R.string.send_project_failed, label, why), Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    Uri u = FileProvider.getUriForFile(a, a.getPackageName() + ".provider", f);
                    Intent send = new Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                            .putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TITLE, f.getName())
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(ClipData.newRawUri(f.getName(), u));
                    a.startActivity(Intent.createChooser(send, a.getString(R.string.send_project_title, label)));
                } catch (RuntimeException e) {
                    Log.w(TAG, "share sheet did not open", e);
                    JoyToast.error(a, a.getString(R.string.send_project_failed, label, ""), Toast.LENGTH_LONG).show();
                }
            });
        }, "project-send").start();
    }
}
