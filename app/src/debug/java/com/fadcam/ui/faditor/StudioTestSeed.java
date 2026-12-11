package com.fadcam.ui.faditor;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColour;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.util.Locale;

/**
 * DEBUG BUILDS ONLY. Phone-queue checks make their own Studio project and remove it afterwards, so they never open or
 * change anyone's work (STU-UNDO-a). Used by RoomDoorActivity:
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test "TEST ... (agent)"</pre>
 * makes a project of that name holding one 5 s colour clip and opens it;
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio-cleanup-test --es project "TEST ... (agent)"</pre>
 * moves every project of exactly that name to Trash. Both refuse a name that does not start with TEST.
 */
public final class StudioTestSeed {
    private static final String TAG = "StudioTestSeed";

    private StudioTestSeed() {}

    static boolean isTestName(@Nullable String name) {
        return name != null && name.trim().toUpperCase(Locale.ROOT).startsWith("TEST");
    }

    /** @return the new project's id, or null (logged) when the name is not a TEST name or the save failed. */
    @Nullable
    public static String seed(@NonNull Context app, @Nullable String name) { return seed(app, name, null); }

    /**
     * Like {@link #seed(Context, String)}, plus extras named by {@code kinds} (comma separated): <b>sprite</b> a 2x2 sprite sheet
     * (cell 0 solid magenta) with one sprite in the middle of the picture; <b>puppet</b> the rigged figure picture (PuppetFingerProbe);
     * <b>sound</b> a 5 s tone as a sound-lane clip. STU-4 looks: the warp net, popover faces, Audio and Puppet tabs.
     */
    @Nullable
    public static String seed(@NonNull Context app, @Nullable String name, @Nullable String kinds) {
        if (!isTestName(name)) { Log.w(TAG, "seed refused, not a TEST name: " + name); return null; }
        Uri still = SolidColourFile.ensure(app, 0xFF2F6FDF, 0f);
        if (still == null) { Log.w(TAG, "seed: could not write the colour still"); return null; }
        FaditorProject p = new FaditorProject(name.trim());
        Clip c = new Clip(still, 5_000L);
        c.setSourceDurationMs(60 * 60 * 1000L);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName(SolidColour.displayName(0xFF2F6FDF));
        p.getTimeline().addClip(c);
        String k = kinds == null ? "" : kinds.toLowerCase(Locale.ROOT);
        try {
            if (k.contains("sprite")) addSprite(app, p);
            if (k.contains("puppet")) com.fadcam.ui.faditor.puppet.PuppetFingerProbe.addFigure(app, p);
            if (k.contains("sound")) addSound(app, p);
        } catch (Exception e) { Log.w(TAG, "seed extras failed: " + e); return null; }
        boolean ok = new ProjectStorage(app).save(p);
        Log.i(TAG, "seeded project=" + p.getId() + " name=\"" + p.getName() + "\" clips=1 saved=" + ok);
        return ok ? p.getId() : null;
    }

    private static java.io.File assetsDir(Context app, FaditorProject p) {
        java.io.File d = new java.io.File(new ProjectStorage(app).projectDir(p.getId()), "assets");
        if (!d.exists() && !d.mkdirs()) Log.w(TAG, "could not make " + d);
        return d;
    }

    /** A 2x2 sheet (magenta, cyan, yellow, green cells, each a solid square) and one sprite on cell 0 in the picture's middle. */
    private static void addSprite(Context app, FaditorProject p) throws java.io.IOException {
        java.io.File png = new java.io.File(assetsDir(app, p), "stu4-sheet.png");
        int cell = 128;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(cell * 2, cell * 2, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        android.graphics.Paint pt = new android.graphics.Paint();
        int[] cols = {0xFFFF00FF, 0xFF00FFFF, 0xFFFFFF00, 0xFF00FF00};
        for (int i = 0; i < 4; i++) {
            pt.setColor(cols[i]);
            float x = (i % 2) * cell, y = (i / 2) * cell;
            cv.drawRect(x + 8, y + 8, x + cell - 8, y + cell - 8, pt);
        }
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(png)) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out); }
        b.recycle();
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = com.fadcam.ui.faditor.sprite.SpriteSheet.create("Test squares", Uri.fromFile(png).toString());
        sheet.setGrid(2, 2);
        p.getSpriteSheets().add(sheet);
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem s = com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create(sheet.getId());
        s.setCenter(0.5f, 0.5f);
        s.setSizeFraction(0.35f);
        s.setCellAspect(1f);
        s.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofCell(0, 0));
        p.getTimeline().addSpriteOverlay(s);
    }

    /** A 5 s 220 Hz tone (16-bit mono WAV) as a sound-lane clip. */
    private static void addSound(Context app, FaditorProject p) throws java.io.IOException {
        java.io.File wav = new java.io.File(assetsDir(app, p), "stu4-tone.wav");
        int rate = 22050, n = rate * 5;
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) bb.putShort((short) (Math.sin(2 * Math.PI * 220 * i / rate) * 9000));
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(wav)) { out.write(bb.array()); }
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(Uri.fromFile(wav), 5_000L);
        a.setLabel("TEST tone");
        p.getTimeline().addAudioClip(a);
    }

    /** Moves every project named exactly {@code name} (a TEST name) to Trash, off the main thread. */
    public static void cleanup(@NonNull Context app, @Nullable String name) {
        if (!isTestName(name)) { Log.w(TAG, "cleanup refused, not a TEST name: " + name); return; }
        final String want = name.trim();
        new Thread(() -> {
            ProjectStorage st = new ProjectStorage(app);
            int n = 0;
            for (ProjectStorage.ProjectSummary s : st.listProjects()) {
                if (s.name != null && s.name.trim().equals(want) && st.delete(s.id)) n++;
            }
            Log.i(TAG, "cleanup name=\"" + want + "\" removed=" + n);
        }, "studio-test-cleanup").start();
    }
}
