package com.fadcam.ui.studio.templates;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.util.HashMap;
import java.util.List;

/**
 * DEBUG ONLY. P095 device check without the picker (tools/phone-queue/entries/template-no-picker.ps1): makes a NEW
 * project from one built-in template with its bundled stand-ins, through the gallery's own path
 * ({@link TemplatePlan#of} with no picks, {@link TemplateLibrary#homeOf}, {@link TemplateMaker#make}), then opens
 * Studio on it as "Make my project" does. The project is named "TEST &lt;template&gt; (agent)" so it reads as a test.
 * <pre>
 * adb shell am start -n com.fadcam.beta/com.fadcam.ui.studio.templates.TemplateBenchActivity -\-es template slideshow
 *     [-\-ez open false]
 * </pre>
 * Logs to tag {@code TemplateBench}: "made template=.. project=.. clips=.. copies=.. assets=.. dir=..", then "done".
 */
public class TemplateBenchActivity extends Activity {

    private static final String TAG = "TemplateBench";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        handle(getIntent());
    }

    /** A second call reaching this activity while it is still open (its own task, see the manifest) runs too. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent intent) {
        final String id = intent.getStringExtra("template");
        final boolean open = intent.getBooleanExtra("open", true);
        final Context app = getApplicationContext();
        Log.i(TAG, "start template=" + id);
        new Thread(() -> {
            String made = null;
            try {
                made = make(app, id);
            } catch (Throwable t) {
                Log.e(TAG, "failed template=" + id, t);
            }
            final String pid = made;
            runOnUiThread(() -> {
                if (pid != null && open) {
                    // Studio goes to the app's own task (this bench runs in a task of its own), so the bench's task
                    // never ends up holding Studio and swallowing the next call.
                    startActivity(new Intent(this, FaditorEditorActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, pid));
                }
                Log.i(TAG, "done template=" + id);
                finish();
            });
        }, "TemplateBench").start();
    }

    private static String make(Context app, String id) throws Exception {
        if (id == null) {
            Log.w(TAG, "no template extra");
            return null;
        }
        TemplateShelf.Item item = null;
        List<TemplateShelf.Item> all = TemplateLibrary.load(app);
        for (TemplateShelf.Item i : all) {
            if (i.builtIn() && id.equals(i.spec.id)) { item = i; break; }
        }
        if (item == null) {
            Log.w(TAG, "no built-in template " + id + " among " + all.size());
            return null;
        }
        TemplatePlan plan = TemplatePlan.of(item.spec, new HashMap<>(), new HashMap<>(),
                raw -> TemplateLibrary.words(app, raw));
        String name = "TEST " + TemplateLibrary.words(app, item.spec.name) + " (agent)";
        String pid = TemplateMaker.make(app, plan, TemplateLibrary.homeOf(app, item), name);
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = storage.load(pid);
        File dir = storage.projectDir(pid);
        File[] assets = new File(dir, TemplatePlan.ASSETS).listFiles();
        Timeline tl = p == null ? null : p.getTimeline();
        Log.i(TAG, "made template=" + id + " project=" + pid
                + " name=\"" + (p == null ? "?" : p.getName()) + "\""
                + " clips=" + (tl == null ? -1 : tl.getClipCount())
                + " audio=" + (tl == null ? -1 : tl.getAudioClips().size())
                + " texts=" + (tl == null ? -1 : tl.getTextOverlays().size())
                + " copies=" + plan.copies.size()
                + " assets=" + (assets == null ? 0 : assets.length)
                + " dir=" + dir.getAbsolutePath());
        return pid;
    }
}
