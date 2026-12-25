package com.fadcam.ui.faditor.sprite;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import com.fadcam.ui.faditor.StudioDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.CanvasPickerBottomSheet;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.fadcam.ui.dialogkit.DialogKind;
import cc.joycreator.joybrush.android.handoff.StudioPaper;

/**
 * Internal receiver: make the existing SpriteLab/Studio model durable before opening either editor.
 *
 * Sent to Studio, the board can start a NEW project or go INTO one that already exists (as one more sprite layer over what
 * is there, see {@link BoardAttachPlan}); with no project yet there is nothing to ask.
 */
public final class JoyBrushBoardImportActivity extends Activity {
    /** FX-1: Joybot carries the board to Studio or SpriteLab. Null: no show (switched off, or no picture of JoyBrush), and all is as before. */
    private cc.joycreator.handoff.HandoffHost handoff;
    /** A plain image board: one picture, no sheet. It becomes a picture in Studio, not a sprite. */
    private boolean image;
    /** As Studio's own still pictures (FaditorEditorActivity.IMAGE_CLIP_DURATION_MS). */
    private static final long STILL_MS=5000L;
    /** DOOR-4: the project a drawing started from in Studio ("Paint on this frame in JoyBrush"), or null. */
    private String returnTo;
    /** W1-P027: the picture layer of {@link #returnTo} the drawing was painted from: it is replaced, or null. */
    private String returnItem;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        final String bundle=getIntent().getStringExtra("joybrush_board_bundle");
        final boolean studio=getIntent().getBooleanExtra("joybrush_board_studio",false);
        image=studio && getIntent().getBooleanExtra("joybrush_board_image",false);
        returnTo=image ? getIntent().getStringExtra("joybrush_board_return_project") : null;
        returnItem=returnTo == null ? null : getIntent().getStringExtra("joybrush_board_return_item");
        handoff=state == null ? cc.joycreator.handoff.HandoffHost.open(this,studio) : null;
        if(handoff == null) Toast.makeText(this,com.fadcam.R.string.board_opening,Toast.LENGTH_SHORT).show();
        new Thread(() -> choose(bundle,studio),"joybrush-board-import").start();
    }
    /** Studio with projects on the phone asks where the board goes; everything else goes straight in. */
    private void choose(String path,boolean studio) {
        List<ProjectStorage.ProjectSummary> projects=null;
        if(studio) {
            try { projects=new ProjectStorage(this).listProjects(); } catch(Exception ignored) { projects=null; }
        }
        if(projects == null || projects.isEmpty()) {
            runOnUiThread(() -> { if(handoff != null) handoff.go(); });
            receive(path,studio,null); return;
        }
        // DOOR-4: back into the project the frame came from, no question (it is gone: ask as before).
        if(returnTo != null) {
            List<String> ids=new java.util.ArrayList<>();
            for(ProjectStorage.ProjectSummary p: projects) ids.add(p.id);
            final String back=BoardReturn.target(returnTo,ids);
            if(back == null) returnTo=null;
            else {
                runOnUiThread(() -> { if(handoff != null) handoff.go(); });
                receive(path,true,back); return;
            }
        }
        final List<ProjectStorage.ProjectSummary> list=projects;
        runOnUiThread(() -> {
            if(isFinishing() || isDestroyed()) { discardStage(path); return; }
            final String[] labels=new String[list.size()+1];
            labels[0]="New project";
            for(int i=0;i<list.size();i++) labels[i+1]=list.get(i).name.isEmpty() ? "Untitled" : list.get(i).name;
            // With the show, Joybot is out beside this question and it is his to ask (owner, 16 Nov).
            // ...so the kit's own corner Joybot stays away (two Joybots, the kit's on the last row: emulator 12-11).
            AlertDialog dialog=StudioDialog.builder(this).kind(handoff != null ? DialogKind.SETTING_LIST : DialogKind.PICK).setTitle(handoff != null ? "Where should I take it?" : "Send to Studio")
                .setItems(labels,(d,which) -> {
                    final String target=which == 0 ? null : list.get(which-1).id;
                    if(handoff != null) handoff.go();
                    new Thread(() -> receive(path,true,target),"joybrush-board-import").start();
                })
                .setOnCancelListener(d -> {
                    new Thread(() -> discardStage(path),"joybrush-board-discard").start();
                    // With the show, Joybot flies back into his button first; then the screen closes as before.
                    if(handoff != null) handoff.cancel(() -> { finish(); overridePendingTransition(0,0); }); else finish();
                })
                .create();
            if(handoff != null) handoff.present(dialog); else dialog.show();
        });
    }
    /** The staged bundle belongs to this receiver; a board given up (back out of the chooser) leaves nothing behind. */
    private void discardStage(String path) {
        try {
            if(path == null) return;
            File stage=new File(path).getCanonicalFile();
            if(stage.getParentFile().equals(getCacheDir().getCanonicalFile()) && stage.getName().startsWith("jb-board-export-")) deleteOwned(stage);
        } catch(Exception ignored) { }
    }
    /**
     * A plain image board sent to Studio. Into an existing project it goes in as a picture layer by the
     * editor's own "Image as new layer" (fitted, selected, undoable, copied into the project), queued for
     * when the editor opens. With no project chosen it becomes a new one made of the picture, five seconds
     * long, on a canvas of the picture's own size.
     */
    private void receiveImage(String path,String targetId) {
        File stage=null;
        File ownProject=null;
        boolean ownsStage=false;
        try {
            if(path == null) throw new IllegalArgumentException("No board files were supplied");
            stage=new File(path).getCanonicalFile();
            if(!stage.getParentFile().equals(getCacheDir().getCanonicalFile()) || !stage.getName().startsWith("jb-board-export-"))
                throw new IllegalArgumentException("Invalid board bundle");
            ownsStage=true;
            File onPaper=onPaperIn(stage);
            File[] files=stage.listFiles((dir,n) -> !n.endsWith(StudioPaper.ON_PAPER));
            if(files == null || files.length != 1 || !files[0].getName().endsWith(".png")) throw new IllegalArgumentException("Incomplete board picture");
            File png=files[0];
            android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds=true; android.graphics.BitmapFactory.decodeFile(png.getPath(),bounds);
            if(bounds.outWidth < 1 || bounds.outHeight < 1) throw new IllegalArgumentException("The board picture could not be read");
            String name=png.getName().substring(0,png.getName().length()-4);
            ProjectStorage storage=new ProjectStorage(this);
            final FaditorProject existing=targetId == null ? null : storage.load(targetId);
            if(targetId != null && existing == null) throw new IllegalStateException("That project could not be opened");
            final String projectId;
            // Which of the two goes in: a choice made by hand, else by whether there is a film or picture to go over.
            final boolean papered=onPaper != null && StudioPaper.onPaper(getIntent().getStringExtra(StudioPaper.EXTRA_PICK),somethingUnder(existing,null));
            final File shown=papered ? onPaper : png;
            final File other=onPaper == null ? null : papered ? png : onPaper;
            Uri shownUri=null, otherUri=null;
            if(existing != null) {
                // Pictures left here by earlier sends have been copied into their projects long since.
                File[] old=getCacheDir().listFiles((dir,n) -> n.startsWith("jb-board-image-") && n.endsWith(".png"));
                if(old != null) for(File f: old) if(System.currentTimeMillis()-f.lastModified() > 24L*60*60*1000) f.delete();
                File keep=new File(getCacheDir(),"jb-board-image-"+UUID.randomUUID()+".png");
                copySynced(shown,keep);
                if(other != null) {
                    File second=new File(getCacheDir(),"jb-board-image-"+UUID.randomUUID()+".png");
                    copySynced(other,second);
                    shownUri=Uri.fromFile(keep); otherUri=Uri.fromFile(second);
                }
                // W1-P027: back from painting one picture layer, it takes that picture's place (the editor checks it is
                // still there, else adds it as a layer); otherwise a new layer as before.
                if(returnItem != null && existing.getId().equals(returnTo))
                    com.fadcam.ui.faditor.ai.AIChatState.putPictureReplace(existing.getId(),returnItem,Uri.fromFile(keep));
                else com.fadcam.ui.faditor.ai.AIChatState.putLayerInsert(existing.getId(),Uri.fromFile(keep));
                projectId=existing.getId();
            } else {
                FaditorProject project=StudioLayerOrder.newProject(this, name);
                File projectDir=storage.projectDir(project.getId());
                ownProject=projectDir;
                File assets=new File(projectDir,"assets");
                if(!assets.isDirectory() && !assets.mkdirs()) throw new IllegalStateException("Could not create board assets");
                File picture=new File(assets,"picture-"+UUID.randomUUID()+".png");
                copySynced(shown,picture);
                if(other != null) {
                    File second=new File(assets,"picture-"+UUID.randomUUID()+".png");
                    copySynced(other,second);
                    shownUri=Uri.fromFile(picture); otherUri=Uri.fromFile(second);
                }
                Clip clip=new Clip(Uri.fromFile(picture),STILL_MS);
                clip.setSourceDurationMs(BoardAttachPlan.STILL_MAX_MS);
                clip.setImageClip(true); clip.setAudioMuted(true); clip.setDisplayName(name);
                project.getTimeline().addClip(clip);
                project.setCanvasPreset(CanvasPickerBottomSheet.customPresetKey(bounds.outWidth,bounds.outHeight));
                if(!storage.save(project)) throw new IllegalStateException("The board project could not be saved");
                FaditorProject saved=storage.load(project.getId());
                if(saved == null || saved.getTimeline().getClipCount() != 1) throw new IllegalStateException("The saved board could not be reopened");
                projectId=project.getId();
                ownProject=null;
            }
            if(otherUri != null) com.fadcam.ui.faditor.ai.AIChatState.putPaperChoice(projectId,shownUri.toString(),otherUri.toString(),papered);
            final Intent intent=new Intent(this,FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID,projectId);
            // DOOR-4: going back, the editor that opened JoyBrush is still underneath: bring it forward (JoyBrush closes)
            // rather than open a second editor on the same project over it.
            if(returnTo != null && returnTo.equals(projectId))
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            runOnUiThread(() -> {
                if(!isFinishing() && !isDestroyed()) {
                    // No item id: the room says where the picture landed (its new layer, or the picture that is the project).
                    if(handoff != null) { handoff.into(intent,null); handoff.start(intent); }
                    else startActivity(intent);
                } else if(handoff != null) handoff.fail();
                finish();
            });
        } catch(Exception e) {
            final String message=e.getMessage();
            runOnUiThread(() -> { if(handoff != null) handoff.fail(); Toast.makeText(this,cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(getString(com.fadcam.R.string.board_could_not_open,message)),Toast.LENGTH_LONG).show(); finish(); });
        } finally {
            if(ownsStage) deleteOwned(stage);
            if(ownProject != null) deleteOwned(ownProject);
        }
    }
    private static File onPaperIn(File stage) {
        File[] found=stage.listFiles((dir,n) -> n.endsWith(StudioPaper.ON_PAPER));
        return found == null || found.length != 1 ? null : found[0];
    }
    /** Is there a film or a picture in the project for the drawing to go over? The black this receiver lays is none. */
    private static boolean somethingUnder(FaditorProject project,String sheetId) {
        if(project == null) return false;
        Timeline t=project.getTimeline();
        for(int i=0;i<t.getClipCount();i++) if(!"Canvas".equals(t.getClip(i).getDisplayName())) return true;
        for(com.fadcam.ui.faditor.model.TextOverlayItem o: t.getTextOverlays()) if(o.isImage()) return true;
        for(SpriteOverlayItem o: t.getSpriteOverlays()) if(sheetId == null || !sheetId.equals(o.getSheetId())) return true;
        return false;
    }
    private static void copySynced(File from,File to) throws java.io.IOException {
        try(FileInputStream in=new FileInputStream(from);FileOutputStream out=new FileOutputStream(to)) {
            byte[] buffer=new byte[65536]; int n; while((n=in.read(buffer)) != -1) out.write(buffer,0,n);
            out.getFD().sync();
        }
    }
    private void receive(String path,boolean studio,String targetId) {
        if(image) { receiveImage(path,targetId); return; }
        File stage=null;
        File ownProject=null;
        File unsavedImage=null;
        boolean ownsStage=false;
        String arriving=null;
        try {
            if(path == null) throw new IllegalArgumentException("No board files were supplied");
            stage=new File(path).getCanonicalFile();
            if(!stage.getParentFile().equals(getCacheDir().getCanonicalFile()) || !stage.getName().startsWith("jb-board-export-"))
                throw new IllegalArgumentException("Invalid board bundle");
            ownsStage=true;
            File onPaper=onPaperIn(stage);
            File[] files=stage.listFiles((dir,n) -> !n.endsWith(StudioPaper.ON_PAPER));
            if(files == null || files.length != 2) throw new IllegalArgumentException("Incomplete board bundle");
            File png=null,sidecar=null;
            for(File f: files) {
                if(f.getName().endsWith(".sprite.json")) sidecar=f;
                else if(f.getName().endsWith(".png")) png=f;
            }
            if(png == null || sidecar == null || sidecar.length() > 4*1024*1024) throw new IllegalArgumentException("Incomplete board bundle");
            byte[] json;
            try(FileInputStream in=new FileInputStream(sidecar);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192]; int n; while((n=in.read(buffer)) != -1) out.write(buffer,0,n); json=out.toByteArray();
            }
            JsonObject metadata=JsonParser.parseString(new String(json,StandardCharsets.UTF_8)).getAsJsonObject();
            ProjectStorage storage=new ProjectStorage(this);
            // Into an existing project: open it first (a project that cannot be opened stops here, nothing written), and
            // give the sheet an id the project does not already use, so a board sent twice never replaces its earlier self.
            final FaditorProject existing=targetId == null ? null : storage.load(targetId);
            if(targetId != null && existing == null) throw new IllegalStateException("That project could not be opened");
            // DOOR-4: a board's sheet id is the board's own id, so the same board sent again is recognised: same picture
            // adds nothing, a changed picture updates its sheet in place (never a second copy of the file or layer).
            BoardAttachPlan.Resend resend=null;
            SpriteSheet heldSheet=null;
            // Which of the two goes in: a choice made by hand, else by whether there is a film or picture to go over.
            final boolean papered=studio && onPaper != null && StudioPaper.onPaper(getIntent().getStringExtra(StudioPaper.EXTRA_PICK),
                    somethingUnder(existing,metadata.has("id") ? metadata.get("id").getAsString() : null));
            final File otherSheet=!studio || onPaper == null ? null : papered ? png : onPaper;
            if(papered) png=onPaper;
            if(existing != null) {
                java.util.Map<String,String> prints=new java.util.HashMap<>();
                for(SpriteSheet s: existing.getSpriteSheets()) prints.put(s.getId(),printOf(s.getSheetUri()));
                String wanted=metadata.has("id") ? metadata.get("id").getAsString() : null;
                resend=BoardAttachPlan.onSend(wanted,printOf(Uri.fromFile(png).toString()),prints,() -> UUID.randomUUID().toString());
                metadata.addProperty("id",resend.sheetId);
                if(resend.kind != BoardAttachPlan.Resend.NEW) heldSheet=existing.spriteSheetById(resend.sheetId);
            }
            SpriteSheet sheet=SpriteSheet.fromJson(metadata);
            android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds=true; android.graphics.BitmapFactory.decodeFile(png.getPath(),bounds);
            if(bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth % sheet.getCols() != 0 || bounds.outHeight % sheet.getRows() != 0)
                throw new IllegalArgumentException("The sheet image does not match its grid");
            FaditorProject project=existing != null ? existing : StudioLayerOrder.newProject(this, sheet.getName());
            // Only a project made here is deleted if the import fails; an existing one is never ours to remove.
            File projectDir=storage.projectDir(project.getId());
            if(existing == null) ownProject=projectDir;
            File assets=new File(projectDir,"assets");
            if(!assets.isDirectory() && !assets.mkdirs()) throw new IllegalStateException("Could not create board assets");
            final boolean unchanged=resend != null && resend.kind == BoardAttachPlan.Resend.UNCHANGED && heldSheet != null;
            if(unchanged) {
                // Already here, byte for byte: keep the one file and the sheet the project holds.
                sheet=heldSheet;
            } else {
                File image=new File(assets,"sheet-"+UUID.randomUUID()+".png");
                try(FileInputStream in=new FileInputStream(png);FileOutputStream out=new FileOutputStream(image)) {
                    byte[] buffer=new byte[65536]; int n; while((n=in.read(buffer)) != -1) out.write(buffer,0,n);
                    out.getFD().sync();
                }
                unsavedImage=image;
                sheet.setSheetUri(Uri.fromFile(image).toString());
                if(heldSheet != null) {
                    // The same board, drawn further: replace its sheet where it is, so its layers keep their place.
                    int at=project.getSpriteSheets().indexOf(heldSheet);
                    project.getSpriteSheets().set(at,sheet);
                    resetTracks(project,sheet);
                } else project.getSpriteSheets().add(sheet);
            }
            SpriteOverlayItem here=null;
            if(unchanged || heldSheet != null) for(SpriteOverlayItem o: project.getTimeline().getSpriteOverlays()) if(sheet.getId().equals(o.getSheetId())) { here=o; break; }
            if(here != null) {
                // The layer is already in the project: nothing is added, the room just lands on it.
                arriving=here.getId();
            } else if(studio) {
                SpriteOverlayItem item=SpriteOverlayItem.create(sheet.getId());
                item.setLayerId(Timeline.spriteLayerIdFor(item)); item.setCenter(.5f,.5f); item.setSizeFraction(1f);
                long animMs=Math.max(1,Math.round(1000.0/sheet.getFps()));
                String type="once";
                if(!sheet.getPresets().isEmpty()) {
                    SpriteSheet.Preset preset=sheet.getPresets().get(0);
                    item.getFrameTrack().put(FrameTrack.Key.ofPreset(0,preset.id));
                    animMs=SheetToStudio.passMs(sheet,preset);
                    type=preset.type;
                } else item.getFrameTrack().put(FrameTrack.Key.ofCell(0,0));
                if(existing != null && (project.getTimeline().getClipCount() > 0 || project.getTimeline().getTotalDurationMs() > 0)) {
                    // One more layer over what is already there: the whole project long, looping, half the canvas.
                    BoardAttachPlan.Placement at=BoardAttachPlan.onExisting(project.getTimeline().getTotalDurationMs(),animMs);
                    item.setTimeRange(at.startMs,at.endMs);
                    item.setEndBehavior(at.endBehavior);
                    item.setSizeFraction(at.sizeFraction);
                } else {
                    // The whole film: long enough to see it move (four drawings are a third of a second).
                    BoardAttachPlan.Placement at=BoardAttachPlan.onEmpty(animMs,type);
                    item.setTimeRange(at.startMs,at.endMs);
                    item.setEndBehavior(at.endBehavior);
                    // Studio's existing image timeline supplies playback and video-export timing.
                    // A durable blank canvas makes this a complete animation project on arrival.
                    File canvasFile=new File(assets,"Canvas.png");
                    android.graphics.Bitmap canvas=android.graphics.Bitmap.createBitmap(1,1,android.graphics.Bitmap.Config.ARGB_8888);
                    try(FileOutputStream out=new FileOutputStream(canvasFile)) {
                        canvas.eraseColor(android.graphics.Color.BLACK);
                        if(!canvas.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out)) throw new IllegalStateException("Could not create the Studio canvas");
                        out.getFD().sync();
                    } finally { canvas.recycle(); }
                    Clip canvasClip=new Clip(Uri.fromFile(canvasFile),item.getEndMs());
                    canvasClip.setSourceDurationMs(Math.max(item.getEndMs(),BoardAttachPlan.STILL_MAX_MS));
                    canvasClip.setImageClip(true); canvasClip.setAudioMuted(true); canvasClip.setDisplayName("Canvas");
                    project.getTimeline().addClip(canvasClip);
                    project.setCanvasPreset(CanvasPickerBottomSheet.customPresetKey(bounds.outWidth/sheet.getCols(),bounds.outHeight/sheet.getRows()));
                }
                project.getTimeline().addSpriteOverlay(item);
                arriving=item.getId();
            }
            File second=null;
            if(otherSheet != null) {
                second=new File(assets,"sheet-"+UUID.randomUUID()+".png");
                copySynced(otherSheet,second);
            }
            if(!storage.save(project)) throw new IllegalStateException("The board project could not be saved");
            if(second != null) com.fadcam.ui.faditor.ai.AIChatState.putPaperChoice(project.getId(),sheet.getSheetUri(),Uri.fromFile(second).toString(),papered);
            // Loading the saved model proves IDs and asset registration before launching the editor.
            FaditorProject saved=storage.load(project.getId());
            if(saved == null || saved.spriteSheetById(sheet.getId()) == null) throw new IllegalStateException("The saved board could not be reopened");
            final Intent intent=studio ? new Intent(this,FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID,project.getId()) : new Intent(this,SpriteSheetEditorActivity.class)
                .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID,project.getId()).putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID,sheet.getId());
            ownProject=null;
            unsavedImage=null;
            final String landed=arriving;
            runOnUiThread(() -> {
                if(!isFinishing() && !isDestroyed()) {
                    // The board is saved and placed: only now does the show get to finish in the room it opens.
                    if(handoff != null) { handoff.into(intent,landed); handoff.start(intent); }
                    else startActivity(intent);
                } else if(handoff != null) handoff.fail();
                finish();
            });
        } catch(Exception e) {
            final String message=e.getMessage();
            runOnUiThread(() -> { if(handoff != null) handoff.fail(); Toast.makeText(this,cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(getString(com.fadcam.R.string.board_could_not_open,message)),Toast.LENGTH_LONG).show(); finish(); });
        } finally {
            if(ownsStage) deleteOwned(stage);
            if(ownProject != null) deleteOwned(ownProject);
            // The picture copied into an EXISTING project stays only if the project was saved with it.
            if(unsavedImage != null && ownProject == null) unsavedImage.delete();
        }
    }
    /** {@code Fingerprint} of a sheet picture given by its file URI, or null when it is not a readable file. */
    private static String printOf(String uri) {
        try {
            File f=new File(Uri.parse(uri).getPath());
            if(!f.isFile()) return null;
            try(FileInputStream in=new FileInputStream(f)) { return com.fadcam.joyfolder.Fingerprint.of(in,f.length()); }
        } catch(Exception e) { return null; }
    }
    /** A sheet updated in place may have other presets or cells: its layers start again at its first one. */
    private static void resetTracks(FaditorProject project,SpriteSheet sheet) {
        for(SpriteOverlayItem o: project.getTimeline().getSpriteOverlays()) {
            if(!sheet.getId().equals(o.getSheetId())) continue;
            o.getFrameTrack().keys().clear();
            if(!sheet.getPresets().isEmpty()) o.getFrameTrack().put(FrameTrack.Key.ofPreset(0,sheet.getPresets().get(0).id));
            else o.getFrameTrack().put(FrameTrack.Key.ofCell(0,0));
        }
    }
    private static void deleteOwned(File file) {
        File[] children=file.listFiles(); if(children != null) for(File child:children) deleteOwned(child);
        file.delete();
    }
}
