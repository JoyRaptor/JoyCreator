package com.fadcam.ui.faditor;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.export.ComposedFrame;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

/**
 * DOOR-4: Studio to JoyBrush. The frame the playhead shows, drawn by the export's own composer ({@link ComposedFrame},
 * as Save frame and Joybot's eyes), becomes a new JoyBrush drawing that remembers this project
 * ({@code StudioReturn}); JoyBrush's "Back to Studio" then puts the drawing back here as a new layer
 * ({@code JoyBrushBoardImportActivity}, the same door as Send to Studio). The frame is the size of the project's
 * canvas, so the drawing comes back exactly over what was painted on.
 */
public final class StudioFramePaint {
    private StudioFramePaint() {}

    /** Main thread. {@code projectJson} is this moment's project; the render works on its own copy. */
    public static void start(@NonNull Activity from, @NonNull String projectJson, @NonNull String projectId,
                             String projectName, long atMs) {
        final Context app = from.getApplicationContext();
        final String name = from.getString(R.string.studio_addimage_paint_name,
                projectName == null || projectName.trim().isEmpty()
                        ? from.getString(R.string.studio_addimage_paint_untitled) : projectName.trim());
        JoyToast.makeText(from, R.string.studio_addimage_paint_working, Toast.LENGTH_SHORT).show();
        final String noDrawing = from.getString(R.string.studio_addimage_paint_no_drawing);
        final String noFrame = from.getString(R.string.studio_addimage_paint_no_frame);
        new Thread(() -> {
            Intent open = null;
            String problem = null;
            File png = new File(app.getCacheDir(), "studio-frame-" + UUID.randomUUID() + ".png");
            try {
                FaditorProject copy = new ProjectStorage(app).fromJson(projectJson);
                Bitmap frame = copy == null ? null : ComposedFrame.render(app, copy, atMs);
                if (frame == null) {
                    problem = ComposedFrame.lastProblem;
                } else {
                    try (FileOutputStream out = new FileOutputStream(png)) {
                        frame.compress(Bitmap.CompressFormat.PNG, 100, out);
                    } finally {
                        frame.recycle();
                    }
                    open = cc.joycreator.joybrush.android.handoff.StudioReturn.drawingFromFrame(app, png, name, projectId);
                    if (open == null) problem = noDrawing;
                }
            } catch (Exception e) {
                problem = e.getMessage();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                png.delete();
            }
            final Intent go = open;
            final String why = problem == null || problem.isEmpty() ? noFrame : problem;
            from.runOnUiThread(() -> {
                if (from.isFinishing() || from.isDestroyed()) return;
                if (go != null) from.startActivity(go);
                else JoyToast.error(from, from.getString(R.string.studio_addimage_paint_failed,
                        cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(why)), Toast.LENGTH_LONG).show();
            });
        }, "studio-frame-paint").start();
    }

    /**
     * W1-P027: one picture layer, at its own size, becomes a new JoyBrush drawing that remembers the picture
     * ({@code StudioReturn.EXTRA_ITEM}); "Back to Studio" then puts the painting in its place, where it sits and as big
     * (the layer keeps its position, size, turn and blend). Main thread.
     */
    public static void startPicture(@NonNull Activity from, @NonNull android.net.Uri picture, @NonNull String projectId,
                                    @NonNull String itemId, String projectName) {
        final Context app = from.getApplicationContext();
        final String name = from.getString(R.string.studio_addimage_paint_name,
                projectName == null || projectName.trim().isEmpty()
                        ? from.getString(R.string.studio_addimage_paint_untitled) : projectName.trim());
        JoyToast.makeText(from, R.string.studio_addimage_paint_working, Toast.LENGTH_SHORT).show();
        final String noDrawing = from.getString(R.string.studio_addimage_paint_no_drawing);
        final String noPicture = from.getString(R.string.studio_picture_paint_unreadable);
        new Thread(() -> {
            Intent open = null;
            String problem = null;
            File png = new File(app.getCacheDir(), "studio-picture-" + UUID.randomUUID() + ".png");
            try {
                Bitmap bmp;
                try (java.io.InputStream in = app.getContentResolver().openInputStream(picture)) {
                    bmp = in == null ? null : android.graphics.BitmapFactory.decodeStream(in);
                }
                if (bmp == null) {
                    problem = noPicture;
                } else {
                    try (FileOutputStream out = new FileOutputStream(png)) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
                    } finally {
                        bmp.recycle();
                    }
                    open = cc.joycreator.joybrush.android.handoff.StudioReturn.drawingFromFrame(app, png, name, projectId, itemId);
                    if (open == null) problem = noDrawing;
                }
            } catch (Exception e) {
                problem = e.getMessage();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                png.delete();
            }
            final Intent go = open;
            final String why = problem == null || problem.isEmpty() ? noPicture : problem;
            from.runOnUiThread(() -> {
                if (from.isFinishing() || from.isDestroyed()) return;
                if (go != null) from.startActivity(go);
                else JoyToast.error(from, from.getString(R.string.studio_addimage_paint_failed,
                        cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(why)), Toast.LENGTH_LONG).show();
            });
        }, "studio-picture-paint").start();
    }
}
