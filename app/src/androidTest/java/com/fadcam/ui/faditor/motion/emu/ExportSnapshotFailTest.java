package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportFailureCause;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-8j on the emulator: the export process is handed a project file it cannot read, and the editor says so plainly,
 * names the cause and offers Retry; the details name SNAPSHOT_UNREADABLE and the file is kept.
 *
 * <p>The unreadable file is staged by the debug export door ({@code spoil_snapshot}, debug builds only): it writes this
 * TEST project's export snapshot, then cuts the copy off half way, as a full disk would leave it. The project itself is
 * never touched. The editor is open on the same project, so its export listener shows the report.</p>
 *
 * <p>Before STU-8j (12-15) this case was classed UNKNOWN: a generic message and no Retry (SnapshotFailureTest's
 * control); this test reads the dialog itself.</p>
 */
@RunWith(AndroidJUnit4.class)
public class ExportSnapshotFailTest {

    @Test public void anUnreadableSnapshotIsReportedWithItsCauseAndRetry() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-snapfail.mp4");
        MotionFootageTransitionTest.film(film);
        FaditorProject p = new FaditorProject("TEST snapshot fail");
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 2000));
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        File dir = MotionEmu.dir("export-snapshot-fail");
        File snaps = new File(app.getFilesDir(), "faditor");
        long before = System.currentTimeMillis();

        Intent it = new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                    .putExtra("project_id", p.getId())
                    .putExtra("spoil_snapshot", true);
            MotionEmu.ins().runOnMainSync(() -> ed.get().startActivity(door));

            AccessibilityNodeInfo retry = null;
            String shown = "";
            for (int i = 0; i < 40 && retry == null; i++) {
                Thread.sleep(1000);
                AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
                if (root == null) continue;
                List<AccessibilityNodeInfo> failed = root.findAccessibilityNodeInfosByText("Export failed");
                if (failed.isEmpty()) continue;
                shown = text(root);
                List<AccessibilityNodeInfo> r = root.findAccessibilityNodeInfosByText("Retry");
                if (!r.isEmpty()) retry = r.get(0);
                else break;   // the dialog is up without Retry: fail below
            }
            Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (screen != null) MotionEmu.save(screen, new File(dir, "failure-dialog.png"));
            MotionEmu.log("export-snapshot-fail dialog: " + shown.replace('\n', ' '));
            assertTrue("the editor shows \"Export failed\" (got: " + shown + ")", shown.contains("Export failed"));
            assertTrue("it names the cause in plain words (got: " + shown + ")",
                    shown.contains("could not read your project"));
            assertTrue("it offers Retry (got: " + shown + ")", retry != null);

            // Details: the report names the cause, says Retry is worth trying, and carries the real error
            AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
            List<AccessibilityNodeInfo> details = root.findAccessibilityNodeInfosByText("Details");
            assertTrue("a Details button", !details.isEmpty());
            details.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            String report = "";
            for (int i = 0; i < 10 && !report.contains("Cause:"); i++) {
                Thread.sleep(700);
                AccessibilityNodeInfo r2 = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
                if (r2 != null) report = text(r2);
            }
            Bitmap screen2 = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (screen2 != null) MotionEmu.save(screen2, new File(dir, "failure-details.png"));
            MotionEmu.log("export-snapshot-fail details: " + report.replace('\n', ' '));
            assertTrue("the report names the cause (got: " + report + ")",
                    report.contains("Cause: " + ExportFailureCause.SNAPSHOT_UNREADABLE.name()) && !report.contains("UNKNOWN"));
            assertTrue("the report says Retry is worth trying (got: " + report + ")", report.contains("Retry: worth trying again"));
        }
        // The unreadable file is kept (for a bug report), not deleted as a used one is
        boolean kept = false;
        File[] left = snaps.listFiles((d, n) -> n.startsWith("export_snapshot_") && n.endsWith(".json"));
        if (left != null) for (File f : left) if (f.lastModified() >= before - 1000) kept = true;
        assertTrue("the unreadable snapshot is kept", kept);
        if (left != null) for (File f : left) if (f.lastModified() >= before - 1000) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** Every text and description under {@code n}, one per line. */
    private static String text(AccessibilityNodeInfo n) {
        StringBuilder sb = new StringBuilder();
        collect(n, sb, 0);
        return sb.toString();
    }

    private static void collect(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 40) return;
        if (n.getText() != null) sb.append(n.getText()).append('\n');
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), sb, depth + 1);
    }
}
