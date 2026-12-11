package com.fadcam.ui.faditor.ai;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideCache;
import com.fadcam.ui.faditor.slides.SlideFiles;
import com.fadcam.ui.faditor.slides.SlideRenderer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * STU-2a device check (Note 9 queue): what Joybot's chat does when it adds a title slide (DirectRunner), without the
 * chat: the slide is written into the project on disk, one undo step is parked with the project as it was, and the
 * editor is signalled. Open the project afterwards and its Undo takes the slide out; Redo puts it back. Same steps as
 * {@code motion/emu/StudioUndoPreviewTest}; the slide's render is a copy of the project's first clip (a stand-in).
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.ai.Stu2SlideProbe -e project_id TEST-...</pre>
 * Logs "PROBE stu2slide ok clips=N" or "PROBE stu2slide FAIL ...".
 */
public class Stu2SlideProbe extends BroadcastReceiver {

    private static final String TAG = "Stu2SlideProbe";
    private static final long SLIDE_MS = 2000;

    @Override
    public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra("project_id");
        try {
            if (id == null || !id.startsWith("TEST")) throw new IllegalArgumentException("only TEST projects");
            ProjectStorage storage = new ProjectStorage(context);
            FaditorProject p = storage.load(id);
            if (p == null || p.getTimeline().getClipCount() == 0) throw new IllegalStateException("no such project");
            String before = storage.toJson(p);
            File dir = storage.projectDir(id);
            Uri filmUri = p.getTimeline().getClip(0).getSourceUri();
            File film = resolve(dir, filmUri);
            if (film == null || !film.exists()) throw new IllegalStateException("first clip not a file: " + filmUri);

            File slides = SlideFiles.slidesDir(dir);
            slides.mkdirs();
            Clip c = new Clip(Uri.fromFile(film), SLIDE_MS);
            File html = new File(slides, c.getId() + ".html");
            copy(context.getAssets().open("faditor/sample_slide.html"), html);
            GeneratedSource gs = new GeneratedSource(GeneratedSource.MODE_FULLSCREEN,
                    Uri.fromFile(html).toString(), "stu2", SLIDE_MS, 1280, 720);
            String state = SlideRenderer.renderStateHash(c, gs);
            File baked = new SlideCache(dir).mp4ForState(gs.contentHash, state);
            baked.getParentFile().mkdirs();
            copy(new FileInputStream(film), baked);
            gs.renderStateHash = state;
            gs.renderCacheUri = Uri.fromFile(baked).toString();
            c.setSourceUri(Uri.fromFile(baked));
            c.setGeneratedSource(gs);

            p.getTimeline().addClip(0, c);
            if (!storage.save(p)) throw new IllegalStateException("save failed");
            AIChatState.pushStep(id, "Cinematic title slide", before);
            AIChatState.signalModified(id, "Cinematic title slide");
            FLog.i(TAG, "PROBE stu2slide ok clips=" + p.getTimeline().getClipCount());
        } catch (Exception e) {
            FLog.w(TAG, "PROBE stu2slide FAIL " + e);
        }
    }

    private static File resolve(File dir, Uri u) {
        if (u == null) return null;
        if ("project".equals(u.getScheme())) {
            String rel = u.getSchemeSpecificPart().replaceFirst("^/+", "");
            return new File(dir, rel);
        }
        if ("file".equals(u.getScheme()) && u.getPath() != null) return new File(u.getPath());
        return null;
    }

    private static void copy(InputStream from, File to) throws Exception {
        try (InputStream in = from; OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }
}
