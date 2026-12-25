package com.fadcam.ui.faditor.ai.actions;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColour;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.roomsend.LastPlayhead;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import cc.joycreator.avatar.scene.SceneToStudio;
import cc.joycreator.avatar.studio.StudioCharacter;
import cc.joycreator.avatar.studio.StudioScene;
import cc.joycreator.avatar.studio.StudioSceneMotion;

import java.io.File;

/** An Avatar Studio character or scene put into a project's file, laid as the editor lays them (a black clip first in an empty one). */
final class AvatarLanding {
    private AvatarLanding() { }

    private static final long STILL_MAX_MS = 3_600_000L;

    @NonNull
    static RoomSend.Land character(@NonNull String ref) {
        return (app, storage, p) -> {
            StudioCharacter.Prepared c = StudioCharacter.prepareNow(app, ref, assets(storage, p));
            if (c == null) throw new IllegalStateException("character not read");
            long at = start(app, p, c.lengthMs, null);
            return put(p, c.sheetId(), c.name, c.picture, c, at, c.lengthMs, 0.5f, 0.5f, 0.6f, false).getId();
        };
    }

    @NonNull
    static RoomSend.Land scene(@NonNull File kept) {
        return (app, storage, p) -> {
            StudioScene.Prepared s = StudioScene.prepareNow(app, kept, assets(storage, p));
            if (s == null || s.layers.isEmpty()) throw new IllegalStateException("scene not read");
            long at = start(app, p, s.lengthMs, SceneToStudio.studioCanvas(s.shape));
            String first = null;
            for (int i = s.layers.size() - 1; i >= 0; i--) {              // the front-most first: each lane is laid under the ones there
                StudioScene.Layer l = s.layers.get(i);
                SpriteOverlayItem it = put(p, l.sheetId(), l.name, l.picture, l.character, at, s.lengthMs, (float) l.plan.cx, (float) l.plan.cy, (float) l.plan.height, l.plan.flip);
                StudioSceneMotion.dress(it, l.motion);
                if (first == null) first = it.getId();
            }
            return first;
        };
    }

    private static File assets(ProjectStorage storage, FaditorProject p) {
        return new File(storage.projectDir(p.getId()), "assets");
    }

    /** Where it starts: at the project's last playhead, or at 0 on a black clip made for an empty project. */
    private static long start(Context app, FaditorProject p, long lengthMs, @Nullable String canvas) {
        Timeline tl = p.getTimeline();
        if (tl.getClipCount() > 0) return Math.max(0, Math.min(LastPlayhead.get(app, p.getId()), tl.getTotalDurationMs()));
        if (canvas != null) p.setCanvasPreset(canvas);
        Uri black = SolidColourFile.ensure(app, 0xFF000000, 0f);
        if (black == null) throw new IllegalStateException("no room for the black picture");
        Clip c = new Clip(black, lengthMs);
        c.setSourceDurationMs(STILL_MAX_MS);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName(SolidColour.displayName(0xFF000000));
        tl.addClip(c);
        return 0L;
    }

    /** One picture on its own lane, a character's with its take and voice. */
    @NonNull
    static SpriteOverlayItem put(@NonNull FaditorProject p, @NonNull String sheetId, @NonNull String name, @NonNull File picture, @Nullable StudioCharacter.Prepared c,
                                 long at, long lengthMs, float cx, float cy, float height, boolean flip) {
        Timeline tl = p.getTimeline();
        SpriteSheet sheet = p.spriteSheetById(sheetId);
        if (sheet == null) {
            sheet = new SpriteSheet(sheetId, name, Uri.fromFile(picture).toString());
            sheet.setGrid(1, 1);
            p.getSpriteSheets().add(sheet);
        } else {
            sheet.setSheetUri(Uri.fromFile(picture).toString());
        }
        SpriteOverlayItem item = SpriteOverlayItem.create(sheet.getId());
        item.setLayerId(Timeline.spriteLayerIdFor(item));
        item.getFrameTrack().put(FrameTrack.Key.ofCell(0, 0));
        item.setTimeRange(at, at + lengthMs);
        item.setName(name);
        item.setSizeFraction(height);
        item.setCenter(cx, cy);
        item.setFlipH(flip);
        if (c != null) {
            item.setCharacterRef(c.ref);
            item.setCharacterUid(c.uid);
            item.setCharacterTake(c.takeJson);
        }
        tl.addSpriteOverlay(item);
        if (c != null && c.voice != null) {
            AudioClip v = new AudioClip(Uri.fromFile(c.voice), c.lengthMs);
            v.setLabel(name + "'s voice");
            v.setOffsetMs(at);
            tl.addAudioClip(v);
        }
        return item;
    }
}
