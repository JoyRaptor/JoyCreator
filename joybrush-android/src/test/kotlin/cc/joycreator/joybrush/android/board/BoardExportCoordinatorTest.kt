package cc.joycreator.joybrush.android.board

import android.app.Activity
import android.app.Dialog
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import cc.joycreator.joybrush.androidkit.io.BoardExportRequest
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.export.SceneAnimExportPlan
import cc.joycreator.joybrush.core.chrome.BoardExportLayout as Export
import cc.joycreator.joybrush.core.doc.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import org.junit.Assert.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w411dp-h846dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardExportCoordinatorTest {
    private var id = 0
    private fun ids() = "test-${id++}"
    private fun base() = DocOps.newDocument("art","Art",2,1,::ids)
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
    private fun find(view: View): ExportChoiceSheet? {
        if(view is ExportChoiceSheet) return view
        if(view is ViewGroup) for(index in 0 until view.childCount) find(view.getChildAt(index))?.let { return it }
        return null
    }
    private fun input(sheet: ExportChoiceSheet): Export.Input = ExportChoiceSheet::class.java.getDeclaredField("shown").apply { isAccessible=true }.get(sheet) as Export.Input
    private fun tap(sheet: ExportChoiceSheet, id: String) {
        val target = Export.layout(input(sheet)).controls.single { it.id == id }.visual
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0,10,action,target.cx,target.cy,0)
            try { sheet.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        settle()
    }
    private fun open(doc: JbDocument, selected: String, ready: (BoardExportRequest,String,String) -> Unit): Pair<BoardExportCoordinator,ExportChoiceSheet> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val coordinator = BoardExportCoordinator(activity,ready,{ fail(it) })
        coordinator.show(doc,selected); settle()
        val dialog: Dialog = ShadowDialog.getLatestDialog()
        val sheet = requireNotNull(find(requireNotNull(dialog.window).decorView))
        return coordinator to sheet
    }
    /** A page from a 12-megapixel photo: a still picture renders in bands, so Export is not greyed. */
    @Test fun aPhotoSizedBoardCanStillBeExportedAsAPicture() {
        val doc = DocOps.newDocument("art","Photo",4000,3000,::ids)
        var chosen: BoardExportRequest? = null
        val (coordinator,sheet) = open(doc,doc.boards.single().id) { request,_,_ -> chosen=request }
        try {
            for(format in listOf("png","jpeg","webp")) {
                tap(sheet,"export-format-$format")
                assertTrue(input(sheet).canExport())
            }
            tap(sheet,"export-go"); assertNotNull(chosen)
        } finally { coordinator.dismiss() }
    }
    /** BRD-sheet: the glass sheet shows no tool strip and no board bar through it, and both are back when it closes. */
    @Test fun whatTheSheetCoversIsNotDrawnUntilItCloses() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val strip = View(activity); val top = View(activity)
        val page = android.widget.FrameLayout(activity)
        page.addView(strip, android.widget.FrameLayout.LayoutParams(60,700,android.view.Gravity.BOTTOM))
        page.addView(top, android.widget.FrameLayout.LayoutParams(60,40,android.view.Gravity.TOP))
        var parts = emptyList<View>()
        val boards = BoardUnderChrome(activity) { parts }
        page.addView(boards, android.widget.FrameLayout.LayoutParams(-1,-1))
        activity.setContentView(page); settle()
        val under = UnderSheet { listOf(strip,top) }
        val coordinator = BoardExportCoordinator(activity,{ _,_,_ -> },{ fail(it) },covering = { parts = it; under.covered(it); boards.look() })
        val doc = BoardDocumentOps.createAnimation(base(),"Walk",RectPx(0,0,1,1),::ids).doc
        coordinator.show(doc,doc.boards.last().id); settle()
        assertEquals("the strip shows through the sheet",View.INVISIBLE,strip.visibility)
        assertTrue("the board's bars show through the sheet",boards.holes.any { it.height() >= 200 })
        coordinator.show(doc,doc.boards.last().id); settle()
        assertEquals("opened again",View.INVISIBLE,strip.visibility)
        coordinator.dismiss(); settle()
        assertEquals(View.VISIBLE,strip.visibility)
        assertTrue(boards.holes.isEmpty())
    }
    @Test fun animationFrameExportsCapturedCurrentFrameAsPng() {
        val first = BoardDocumentOps.createAnimation(base(),"Walk",RectPx(0,0,1,1),::ids).doc
        val doc = RegionDocumentOps.addFrame(first,first.boards.last().id,NewFrame.BLANK,::ids).doc
        var chosen: BoardExportRequest? = null
        val (coordinator,sheet) = open(doc,doc.boards.last().id) { request,name,mime ->
            chosen = request; assertEquals("Walk.png",name); assertEquals("image/png",mime)
        }
        try {
            tap(sheet,"export-scope-frame"); tap(sheet,"export-go")
            assertEquals(Export.Scope.FRAME,chosen?.scope); assertEquals(doc.boards.last().currentFrameId,chosen?.frameId)
            assertEquals(Export.Format.PNG,chosen?.format); assertFalse(requireNotNull(chosen).folder)
        } finally { coordinator.dismiss() }
    }
    @Test fun allImagesUseFolderAndSpriteLabHandsOffTheCapturedGrid() {
        val doc = base(); var chosen: BoardExportRequest? = null
        val (images,imageSheet) = open(doc,doc.boards.single().id) { request,_,_ -> chosen=request }
        try { tap(imageSheet,"export-scope-all_images"); tap(imageSheet,"export-go"); assertTrue(requireNotNull(chosen).folder) }
        finally { images.dismiss() }
        val spriteDoc = BoardDocumentOps.createSprite(doc,"Sprite",RectPx(0,0,2,1),SpriteGrid(2,1,1,1),::ids).doc
        chosen = null
        val (sprites,spriteSheet) = open(spriteDoc,spriteDoc.boards.last().id) { request,_,_ -> chosen=request }
        try {
            assertTrue(Export.layout(input(spriteSheet)).controls.single { it.id == "export-format-sprite_lab" }.enabled)
            tap(spriteSheet,"export-format-sprite_lab")
            assertNull(chosen); assertEquals(Export.Format.SPRITE_LAB,input(spriteSheet).format)
            tap(spriteSheet,"export-go"); assertFalse(requireNotNull(chosen).folder)
            assertEquals(BoardKind.SPRITE,chosen?.kind)
            assertEquals(Export.Format.SPRITE_LAB,chosen?.format)
        } finally { sprites.dismiss() }
    }
    @Test fun pickerRecreationPreservesExactFrameRangeAndBoardTarget() {
        val first = BoardDocumentOps.createAnimation(base(),"Walk",RectPx(0,0,1,1),::ids).doc
        val doc = RegionDocumentOps.addFrame(first,first.boards.last().id,NewFrame.BLANK,::ids).doc
        val board = doc.boards.last()
        val request = BoardExportRequest.capture(doc,Export.Choice(board.id,Export.Scope.RANGE,Export.Format.PNG_FRAMES,
            board.currentFrameId!!,board.frames.last().id,board.frames.last().id),false)
        assertEquals(request,BoardExportCoordinator.restore(BoardExportCoordinator.save(request)))
        assertNull(BoardExportCoordinator.restore(android.os.Bundle()))
    }
    /** EXP 12-16: the save screen has already made an empty file; a refused board export must not leave it behind. */
    @Test fun aRefusedBoardExportRemovesTheEmptyFileTheSaveScreenMade() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val doc=base(); val board=doc.boards.single()
        val request=BoardExportRequest.capture(doc,Export.Choice(board.id,Export.Scope.BOARD,Export.Format.PNG,
            board.id,board.id,board.id),false)
        val changed=doc.copy(id="another-drawing")
        val cache=java.nio.file.Files.createTempDirectory("refused-board-export").toFile()
        try {
            val output=java.io.File(cache,"Art.png").apply { createNewFile() }
            val refusal=try {
                BoardExportCoordinator.write(activity.contentResolver,android.net.Uri.fromFile(output),
                    JbContents(changed,emptyMap(),emptyMap()),request,cache); null
            } catch(e: cc.joycreator.joybrush.androidkit.io.JbArchiveException) { e.message }
            assertEquals("the drawing changed; choose the board again",refusal)
            assertFalse("the empty file the save screen made is still there",output.exists())
        } finally { cache.deleteRecursively(); activity.finish() }
    }
    /** 12-24: the save screen lets a person write over a file they already have. A refused export must not take that one. */
    @Test fun aRefusedBoardExportLeavesTheFileThatWasThereBefore() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val doc=base(); val board=doc.boards.single()
        val request=BoardExportRequest.capture(doc,Export.Choice(board.id,Export.Scope.BOARD,Export.Format.PNG,
            board.id,board.id,board.id),false)
        val cache=java.nio.file.Files.createTempDirectory("refused-over-a-file").toFile()
        try {
            val output=java.io.File(cache,"Art.png").apply { writeText("last week's picture") }
            try { BoardExportCoordinator.write(activity.contentResolver,android.net.Uri.fromFile(output),
                JbContents(doc.copy(id="another-drawing"),emptyMap(),emptyMap()),request,cache); fail("it must be refused")
            } catch(e: cc.joycreator.joybrush.androidkit.io.JbArchiveException) { }
            assertEquals("last week's picture",if(output.exists()) output.readText() else "gone")
        } finally { cache.deleteRecursively(); activity.finish() }
    }
    @Test fun aBoardExportThatIsMadeKeepsItsFile() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val doc=base(); val board=doc.boards.single()
        val request=BoardExportRequest.capture(doc,Export.Choice(board.id,Export.Scope.BOARD,Export.Format.PNG,
            board.id,board.id,board.id),false)
        val cache=java.nio.file.Files.createTempDirectory("made-board-export").toFile()
        try {
            val output=java.io.File(cache,"Art.png").apply { createNewFile() }
            BoardExportCoordinator.write(activity.contentResolver,android.net.Uri.fromFile(output),
                JbContents(doc,emptyMap(),emptyMap()),request,cache)
            assertTrue(output.length()>0)
        } finally { cache.deleteRecursively(); activity.finish() }
    }
    @Test fun successfulGifWriteReturnsCapIntroducedAfterPickerCadence() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val frames=List(599) { Frame("f-$it") }
        val board=Board("clip","Loop",BoardKind.ANIMATION,RectPx(0,0,1,1),fps=60f,
            frames=frames,currentFrameId=frames.first().id)
        val layer=Layer("paint","Paint",LayerKind.PAINT,cels=listOf(Cel("shared"),Cel("drawing")),sharedCelId="shared",
            regions=listOf(RegionFrames(board.id,frames.associate { it.id to "drawing" })))
        val doc=JbDocument(id="art",name="Art",boards=listOf(board),layers=listOf(layer))
        // 599 samples fit the initial picker; a complete cycle at GIF's 50 fps needs 2995 samples.
        assertFalse(SceneAnimExportPlan.build(doc,true).capped)
        val request=BoardExportRequest(doc.id,board.id,board.kind,Export.Scope.ANIMATION,Export.Format.GIF,
            board.currentFrameId,null,null,frames.map { it.id },emptyList(),false,
            scene=true,fullLoop=true,sceneSignature=BoardExportRequest.sceneSignature(doc))
        val cache=java.nio.file.Files.createTempDirectory("clip-warning-test").toFile()
        try {
            val output=java.io.File(cache,"scene.gif")
            val warnings=BoardExportCoordinator.write(activity.contentResolver,android.net.Uri.fromFile(output),
                JbContents(doc,emptyMap(),emptyMap()),request,cache)
            assertTrue(output.length()>0)
            assertTrue(warnings.any { it.contains("50 frames per second") })
            assertTrue(warnings.any { it.contains("capped at 600 frames") })
            assertEquals(warnings.distinct(),warnings)
        } finally { cache.deleteRecursively(); activity.finish() }
    }
}
