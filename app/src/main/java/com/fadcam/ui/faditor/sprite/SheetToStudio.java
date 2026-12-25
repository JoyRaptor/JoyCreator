package com.fadcam.ui.faditor.sprite;

import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.CanvasPickerBottomSheet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

/**
 * Sprite Lab's "Use in Studio": one of the sheet's clips as a layer of its own project, ready to play when Studio opens.
 * An empty project becomes a short film of the sprite ({@link BoardAttachPlan#onEmpty}); over other things it lands as a sent
 * board does ({@link BoardAttachPlan#onExisting}).
 */
final class SheetToStudio {
    private SheetToStudio() {}

    /**
     * @param cellW the sprite's own size in pixels (one cell of the sheet)
     * @return false when the clip is on the timeline already: nothing is added
     */
    static boolean place(@NonNull FaditorProject project, @NonNull File projectDir, @NonNull SpriteSheet sheet,
                         @NonNull SpriteSheet.Preset clip, int cellW, int cellH) throws java.io.IOException {
        Timeline line = project.getTimeline();
        for (SpriteOverlayItem o : line.getSpriteOverlays()) {
            if (!sheet.getId().equals(o.getSheetId())) continue;
            for (FrameTrack.Key k : o.getFrameTrack().keys()) if (clip.id.equals(k.presetId)) return false;
        }
        long pass = passMs(sheet, clip);
        boolean empty = line.getClipCount() == 0 && line.getTotalDurationMs() <= 0;
        BoardAttachPlan.Placement at = empty ? BoardAttachPlan.onEmpty(pass, clip.type)
                : BoardAttachPlan.onExisting(line.getTotalDurationMs(), pass);
        SpriteOverlayItem item = SpriteOverlayItem.create(sheet.getId());
        item.setLayerId(Timeline.spriteLayerIdFor(item));
        item.setCenter(.5f, .5f);
        item.setSizeFraction(at.sizeFraction);
        item.getFrameTrack().put(FrameTrack.Key.ofPreset(0, clip.id));
        item.setTimeRange(at.startMs, at.endMs);
        item.setEndBehavior(at.endBehavior);
        if (empty) {
            int[] film = BoardAttachPlan.canvas(cellW, cellH);
            item.setSizeFraction(at.sizeFraction * film[2] / film[1]);
            line.addClip(canvas(projectDir, item.getEndMs(), film[0], film[1]));
            project.setCanvasPreset(CanvasPickerBottomSheet.customPresetKey(film[0], film[1]));
        }
        line.addSpriteOverlay(item);
        return true;
    }

    static long passMs(@NonNull SpriteSheet sheet, @NonNull SpriteSheet.Preset clip) {
        return BoardAttachPlan.passMs(clip.weights, clip.frames.size(), clip.type, clip.fps > 0f ? clip.fps : sheet.getFps());
    }

    /** Studio's image timeline supplies playback and export timing: a black still, the film's size, as long as the sprite plays. */
    private static Clip canvas(File projectDir, long ms, int w, int h) throws java.io.IOException {
        File assets = new File(projectDir, "assets");
        if (!assets.isDirectory() && !assets.mkdirs()) throw new java.io.IOException("no assets folder");
        File f = new File(assets, "Canvas-" + UUID.randomUUID() + ".png");
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.eraseColor(android.graphics.Color.BLACK);
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new java.io.IOException("canvas not written");
        } finally {
            b.recycle();
        }
        Clip c = new Clip(Uri.fromFile(f), ms);
        c.setSourceDurationMs(Math.max(ms, BoardAttachPlan.STILL_MAX_MS));
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName("Canvas");
        return c;
    }
}
