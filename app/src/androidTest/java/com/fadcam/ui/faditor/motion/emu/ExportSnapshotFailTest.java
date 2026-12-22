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

            // Every window (the dialog is its own), as the avatar emulator tests read dialogs
            String shown = "";
            for (int i = 0; i < 40 && !shown.contains("Couldn't export"); i++) {
                Thread.sleep(1000);
                shown = screenText();
            }
            Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (screen != null) MotionEmu.save(screen, new File(dir, "failure-dialog.png"));
            MotionEmu.log("export-snapshot-fail dialog: " + shown.replace("\n", " | "));
            String report = "";
            try {
                assertTrue("the editor shows \"Couldn't export\" (got: " + shown + ")", shown.contains("Couldn't export"));
                assertTrue("it names the cause in plain words (got: " + shown + ")",
                        shown.contains("could not read your project"));
                assertTrue("it offers Retry (got: " + shown + ")", hasLine(shown, "Retry"));

                // Details: the report names the cause, says Retry is worth trying, and carries the real error
                AccessibilityNodeInfo details = node("Details");
                assertTrue("a Details button", details != null);
                details.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                for (int i = 0; i < 15 && !report.contains("Cause:"); i++) {
                    Thread.sleep(700);
                    report = screenText();
                }
                Bitmap screen2 = MotionEmu.ins().getUiAutomation().takeScreenshot();
                if (screen2 != null) MotionEmu.save(screen2, new File(dir, "failure-details.png"));
                MotionEmu.log("export-snapshot-fail details: " + report.replace("\n", " | "));
                assertTrue("the report names the cause (got: " + report + ")",
                        report.contains("Cause: " + ExportFailureCause.SNAPSHOT_UNREADABLE.name()) && !report.contains("UNKNOWN"));
                assertTrue("the report says Retry is worth trying (got: " + report + ")", report.contains("Retry: worth trying again"));
            } finally {
                // Both dialogs are not cancellable: close them, so the editor can close after a failure too
                for (int i = 0; i < 3; i++) {
                    AccessibilityNodeInfo close = node("Close");
                    if (close == null) break;
                    close.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    Thread.sleep(600);
                }
            }
        }
        // The unreadable file is kept (for a bug report), not deleted as a used one is
        boolean kept = false;
        File[] left = snaps.listFiles((d, n) -> n.startsWith("export_snapshot_") && n.endsWith(".json"));
        if (left != null) for (File f : left) if (f.lastModified() >= before - 1000) kept = true;
        assertTrue("the unreadable snapshot is kept", kept);
        if (left != null) for (File f : left) if (f.lastModified() >= before - 1000) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** The roots of every window on screen (dialogs included); needs the interactive-windows flag. */
    private static List<AccessibilityNodeInfo> roots() {
        android.app.UiAutomation ui = MotionEmu.ins().getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
        if (info != null && (info.flags & android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
        }
        List<AccessibilityNodeInfo> out = new java.util.ArrayList<>();
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : ui.getWindows()) {
                if (w.getRoot() != null) out.add(w.getRoot());
            }
        } catch (RuntimeException ignored) {
        }
        if (out.isEmpty() && ui.getRootInActiveWindow() != null) out.add(ui.getRootInActiveWindow());
        return out;
    }

    /** All words on screen, one text per line. */
    private static String screenText() {
        StringBuilder sb = new StringBuilder();
        for (AccessibilityNodeInfo r : roots()) collect(r, sb, 0);
        return sb.toString();
    }

    private static boolean hasLine(String text, String line) {
        for (String l : text.split("\n")) if (l.trim().equalsIgnoreCase(line)) return true;
        return false;
    }

    /** The first node on screen whose text is exactly {@code label} (any case), or null. */
    private static AccessibilityNodeInfo node(String label) {
        for (AccessibilityNodeInfo r : roots()) {
            AccessibilityNodeInfo hit = find(r, label, 0);
            if (hit != null) return hit;
        }
        return null;
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo n, String label, int depth) {
        if (n == null || depth > 40) return null;
        if (n.getText() != null && n.getText().toString().trim().equalsIgnoreCase(label)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = find(n.getChild(i), label, depth + 1);
            if (hit != null) return hit;
        }
        return null;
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
