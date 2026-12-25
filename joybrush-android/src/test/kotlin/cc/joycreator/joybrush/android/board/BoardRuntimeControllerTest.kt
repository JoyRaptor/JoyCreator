package cc.joycreator.joybrush.android.board

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import cc.joycreator.joybrush.androidkit.gl.TileLimits
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.view.ViewTransform
import cc.joycreator.joybrush.core.chrome.BoardChromeLayout as Chrome
import cc.joycreator.joybrush.core.chrome.IconInk
import cc.joycreator.joybrush.core.sprite.CellRoll
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w548dp-h1126dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardRuntimeControllerTest {
    /** DOC-1i (emulator 12-16, run 49969162395): a Tile board just made from Tools tiles (armed) but has no wrapped stroke
     *  yet, so its saved flag is off. Hiding the UI turns the repeat off; a finger tap on that board must bring it back,
     *  and a second tap turn it off again, as the card says ("a finger tap on a tiling board toggles its tile"). */
    @Test fun aHiddenTapTogglesTheTileOfTheBoardThatWasTilingWhenTheUiHid() {
        val base=document()
        val host=Host(base.copy(boards=base.boards+Board("tile","Image",BoardKind.CANVAS,RectPx(300,400,100,100))))
        val (controller,_)=setup(host)
        controller.tileChanged("tile")
        controller.hide()
        host.tiles.clear()
        assertTrue("a tap on the board that was tiling is taken",controller.hiddenTap(350f,450f))
        assertEquals(listOf<String?>("tile"),host.tiles)
        controller.tileChanged("tile")
        assertTrue(controller.hiddenTap(350f,450f))
        assertEquals(listOf<String?>("tile",null),host.tiles)
    }
    @Test fun aHiddenTapOnAnImageBoardThatNeverTiledDoesNothing() {
        val base=document()
        val host=Host(base.copy(boards=base.boards+Board("img","Image",BoardKind.CANVAS,RectPx(300,400,100,100))))
        val (controller,_)=setup(host)
        controller.hide()
        host.tiles.clear()
        assertFalse(controller.hiddenTap(350f,450f))
        assertTrue(host.tiles.isEmpty())
    }
    @Test fun lockedSpriteAcceptsUnclassifiedTouchscreenEventsButNeverPenEvents() {
        val host=spriteHost(); host.document=BoardDocumentOps.setLocked(host.document,host.document.boards.last().id,true)
        val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        val unknown=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,0f,0f,0)
        try {
            unknown.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(view.host.acceptsPointer("sprite-cell-0",unknown))
            unknown.source=android.view.InputDevice.SOURCE_STYLUS
            assertFalse(view.host.acceptsPointer("sprite-cell-0",unknown))
        } finally { unknown.recycle() }
    }
    @Test fun singleFrameAnimationHandleRoutesContentInOneEditAndMultipleFramesStayFixed() {
        val host=Host(document()); val (controller,parent)=setup(host)
        val id=host.document.boards.last().id; controller.select(id)
        val view=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().single { it.sceneIdentity?.boardId == id }
        host.deferEdits=true
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),false)
        assertTrue(host.queued.isEmpty())
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),true)
        val change=host.queued.single()(host.document)
        assertEquals(RectPx(100,100,220,110),change.doc.boards.last().rect)
        assertTrue(change.transfers.isNotEmpty())
        host.queued.clear()
        host.document=RegionDocumentOps.addFrame(host.document,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        controller.documentChanged(host.document)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),true)
        assertTrue(host.queued.isEmpty())
    }
    @Test fun playAllUsesOnePreviewMapAndSinglePlayCancelsItWithoutWritingSavedFrames() {
        val host=Host(document()); var d=host.document
        val layer=Layer("other","Other",LayerKind.PAINT,cels=listOf(Cel("other-shared")))
        d=d.copy(layers=d.layers+layer,activeLayerId="other")
        d=BoardDocumentOps.createAnimation(d,"Other clip",RectPx(400,100,100,100)) { UUID.randomUUID().toString() }.doc
        host.document=d
        val (controller,parent)=setup(host)
        controller.playAll()
        val ids=d.boards.filter { it.kind==BoardKind.ANIMATION }.map { it.id }.toSet()
        assertEquals(ids,host.previews.last().keys)
        val view=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId in ids }
        view.host.action("play",false)
        assertEquals(1,host.previews.last().size)
        assertEquals(d,host.document)
        controller.stopPreview()
        assertTrue(host.previews.last().isEmpty())
    }
    @Test fun aTweeningHoldSendsEveryInBetweenTickAndStopClearsThem() {
        var d=document(); val id=d.boards.last().id
        d=RegionDocumentOps.addFrame(d,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        d=d.copy(boards=d.boards.map { b -> if(b.id==id) b.copy(fps=10f,
            frames=b.frames.mapIndexed { index,frame -> if(index==0) frame.copy(holdFrames=4,tween=true) else frame },
            currentFrameId=b.frames.first().id) else b })
        val host=Host(d); val (controller,parent)=setup(host)
        boardView(parent,id).host.action("play",false)
        for(step in 0 until 4) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        val fractions=host.tweens.mapNotNull { it[id]?.fraction }.distinct()
        assertEquals(listOf(0.25,0.5,0.75),fractions.take(3))
        assertTrue("frame two shows no in-between",host.tweens.last().isEmpty())
        assertEquals(d,host.document)
        controller.stopPreview()
        assertTrue(host.previews.last().isEmpty())
    }
    @Test fun frameMenuTweenToggleIsOneEditAndHoldsAOneTickFrameForTwo() {
        var d=document(); val id=d.boards.last().id
        d=RegionDocumentOps.addFrame(d,id,NewFrame.DUPLICATE) { UUID.randomUUID().toString() }.doc
        val first=d.boards.last().frames.first().id
        val host=Host(d); val (controller,_)=setup(host)
        controller.toggleTween(id,first)
        val frame=host.document.boards.last().frames.first()
        assertTrue(frame.tween); assertEquals(2,frame.holdFrames)
        assertTrue(host.messages.last().contains("2 ticks"))
        controller.documentChanged(host.document)
        controller.toggleTween(id,first)
        assertFalse(host.document.boards.last().frames.first().tween)
        assertEquals(2,host.document.boards.last().frames.first().holdFrames)
    }
    @Test fun clipEdgeDragMovesEveryDrawingInOneEditAndLockBlocksIt() {
        val host=Host(document()); val id=host.document.boards.last().id
        host.document=RegionDocumentOps.addFrame(host.document,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        val (controller,parent)=setup(host); controller.select(id)
        val view=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().single { it.sceneIdentity?.boardId==id }
        host.deferEdits=true
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),false)
        assertTrue(host.queued.isEmpty())
        assertEquals(id to RectPx(130,120,200,100),host.clipMoves.last())
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),true)
        val change=host.queued.single()(host.document)
        assertEquals(RectPx(130,120,200,100),change.doc.boards.last().rect)
        assertEquals(2,change.transfers.size)
        assertEquals(null to null,host.clipMoves.last())
        host.queued.clear()
        host.document=BoardDocumentOps.setLocked(host.document,id,true); controller.documentChanged(host.document)
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),true)
        assertTrue(host.queued.isEmpty())
    }
    @Test fun savedHoldAndBlankKeepTheirTerminalPreviewAndRestartWithoutMovingSavedCursor() {
        for(end in listOf("hold","blank")) {
            var d=document(); val id=d.boards.last().id
            d=RegionDocumentOps.addFrame(d,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
            d=d.copy(boards=d.boards.map { b -> if(b.id==id) b.copy(fps=20f,end=end,
                frames=b.frames.mapIndexed { index,frame -> frame.copy(holdFrames=index+1) },
                currentFrameId=b.frames.first().id) else b })
            val host=Host(d); val (controller,parent)=setup(host)
            val view=boardView(parent,id)
            view.host.action("play",false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            val terminal=if(end=="blank") RegionDocumentOps.BLANK_PREVIEW else d.boards.last().frames.last().id
            assertEquals(mapOf(id to terminal),host.previews.last())
            val count=host.previews.size
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            assertEquals(count,host.previews.size)
            assertEquals(d,host.document); assertTrue(host.queued.isEmpty())
            view.host.action("play",false) // Stop retains the saved editing cursor.
            assertTrue(host.previews.last().isEmpty())
            view.host.action("play",false)
            assertEquals(mapOf(id to d.boards.last().frames.first().id),host.previews.last())
            controller.stop()
        }
    }
    @Test fun playAllAndHoverReplaceEachOtherAndStaleHoverExitCannotStopPlayAll() {
        var d=document(); val first=d.boards.last().id
        d=RegionDocumentOps.addFrame(d,first,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        d=BoardDocumentOps.createAnimation(d,"Second",RectPx(400,100,100,100)) { UUID.randomUUID().toString() }.doc
        d=d.copy(boards=d.boards.map { if(it.id==first) it.copy(fps=20f,end="blank") else it })
        val host=Host(d); val (controller,parent)=setup(host); val view=boardView(parent,first)
        val clipIds=d.boards.filter { it.kind==BoardKind.ANIMATION }.map { it.id }.toSet()
        controller.playAll()
        assertEquals(clipIds,host.previews.last().keys)
        view.host.hoverLoop(true,null)
        assertEquals(setOf(first),host.previews.last().keys)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
        assertEquals(mapOf(first to RegionDocumentOps.BLANK_PREVIEW),host.previews.last())
        controller.playAll()
        assertEquals(clipIds,host.previews.last().keys)
        view.host.hoverLoop(false,null)
        assertEquals(clipIds,host.previews.last().keys)
        assertEquals(d,host.document)
        controller.stop()
    }
    @Test fun playAllStopRestoresTheSelectedClipsOnionSetting() {
        val host=Host(document()); val (controller,parent)=setup(host); val id=host.document.boards.last().id
        controller.select(id); val view=boardView(parent,id)
        view.host.action("onion",false)
        assertEquals(id,host.onions.last())
        controller.playAll(); assertNull(host.onions.last())
        controller.stopPreview(); assertEquals(id,host.onions.last())
        view.host.action("play",false); assertNull(host.onions.last())
        controller.stopPreview(); assertEquals(id,host.onions.last())
        controller.stop()
    }
    @Test fun removingAPlayingClipNeverRestoresOnionForItsDeletedId() {
        val host=Host(document()); val (controller,parent)=setup(host); val id=host.document.boards.last().id
        controller.select(id); boardView(parent,id).host.action("onion",false)
        controller.playAll()
        host.document=AnimationBoardOps.remove(host.document,id).doc
        val count=host.onions.size
        controller.documentChanged(host.document)
        assertTrue(host.onions.drop(count).all {it==null})
        assertNull(controller.selectedBoardId)
        controller.stop()
    }
    @Test fun clipMoveCancelRestoresScopeAndChromeAndNeverQueuesAnEdit() {
        val host=Host(document()); val (controller,parent)=setup(host); val id=host.document.boards.last().id
        controller.select(id); val view=boardView(parent,id)
        val original=shownInput(view).board
        host.deferEdits=true
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),false)
        assertEquals(RectPx(130,120,200,100),host.scope)
        assertNotEquals(original,shownInput(view).board)
        view.host.cancel("clip-move-top")
        assertEquals(null to null,host.clipMoves.last())
        assertEquals(host.document.boards.last().rect,host.scope)
        assertEquals(original,shownInput(view).board)
        assertTrue(host.queued.isEmpty())
        controller.stop()
    }
    @Test fun clipMoveOverlapRefusesOncePerGestureAndCanRecoverBeforeRelease() {
        var d=document(); val id=d.boards.last().id
        d=BoardDocumentOps.createAnimation(d,"Neighbour",RectPx(400,100,100,100)) { UUID.randomUUID().toString() }.doc
        val host=Host(d); val (controller,parent)=setup(host); controller.select(id)
        val view=boardView(parent,id); host.deferEdits=true
        repeat(3) { view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(250f,0f),false) }
        assertEquals(1,host.messages.size)
        assertTrue(host.messages.single().contains("Paint"))
        assertTrue(host.messages.single().contains("Animation"))
        assertTrue(host.messages.single().contains("Neighbour"))
        assertTrue(host.queued.isEmpty()); assertEquals(d.boards.first { it.id==id }.rect,host.scope)
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(40f,20f),true)
        assertEquals(1,host.queued.size)
        assertEquals(RectPx(140,120,200,100),host.queued.single()(d).doc.boards.first { it.id==id }.rect)
        host.queued.clear()
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(250f,0f),true)
        assertEquals(2,host.messages.size)
        assertTrue(host.queued.isEmpty())
        controller.stop()
    }
    @Test fun clipMoveQueuesOneEditForDistinctDrawingsBeforeClearingPreviewAndKeepsStillLayers() {
        var d=document(); val id=d.boards.last().id
        d=RegionDocumentOps.addFrame(d,id,NewFrame.LINK) { UUID.randomUUID().toString() }.doc
        d=RegionDocumentOps.addFrame(d,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        d=d.copy(layers=d.layers+Layer("still","Still",LayerKind.PAINT,cels=listOf(Cel("still-cel"))))
        val host=Host(d); val (controller,parent)=setup(host); controller.select(id)
        val view=boardView(parent,id); host.deferEdits=true
        repeat(3) { view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),false) }
        assertTrue(host.queued.isEmpty())
        view.host.drag("clip-move-top",Chrome.Point(0f,0f),Chrome.Point(30f,20f),true)
        assertEquals(1,host.queued.size)
        assertEquals(listOf("edit","clear"),host.clipMoveOrder.takeLast(2))
        val change=host.queued.single()(d)
        assertEquals(2,change.transfers.size)
        assertTrue(change.transfers.all { it.layerId=="paint" })
        assertEquals(d.layers.last(),change.doc.layers.last())
        assertEquals(d,host.document)
        controller.stop()
    }
    @Test fun selectingEitherOverlappingClipBringsItsChromeToTheTop() {
        var d=document(); val first=d.boards.last().id
        d=d.copy(layers=d.layers+Layer("other","Other",LayerKind.PAINT,cels=listOf(Cel("other-cel"))),activeLayerId="other")
        d=BoardDocumentOps.createAnimation(d,"Second",RectPx(150,100,100,100)) { UUID.randomUUID().toString() }.doc
        val host=Host(d); val (controller,parent)=setup(host)
        for(id in listOf(first,d.boards.last().id)) {
            controller.select(id)
            assertSame(boardView(parent,id),parent.getChildAt(parent.childCount-1))
        }
        controller.stop()
    }
    @Test fun endChipClickSavesItsChoiceAndReopenedChromeReadsIt() {
        val host=Host(document()); val (controller,parent)=setup(host); val id=host.document.boards.last().id
        controller.select(id); val view=boardView(parent,id)
        for(end in BoardEnd.ALL) {
            val target=boardControl(view,when(end) {
                "loop" -> "Loop:"; "pingpong" -> "Ping-pong:"; "hold" -> "Hold:"; else -> "Blank:"
            })
            target.performClick()
            assertEquals(end,host.document.boards.last().end)
            host.document=DocJson.decode(DocJson.encode(host.document))
            controller.documentChanged(host.document)
            assertEquals(end,shownInput(view).end)
            assertTrue(target.isSelected)
        }
        controller.stop()
    }
    @Test fun playAllChromeButtonStartsAndStopsAllClipsWithoutEdits() {
        val host=Host(document()); val (controller,parent)=setup(host); val id=host.document.boards.last().id
        controller.select(id); val view=boardView(parent,id); val saved=host.document
        val target=boardControl(view,"Play all clips together")
        target.performClick()
        assertTrue(shownInput(view).playingAll)
        assertFalse("The single-clip button still offers Play during Play all",shownInput(view).playing)
        assertEquals(setOf(id),host.previews.last().keys)
        assertEquals("Stop all clips",target.contentDescription.toString())
        target.performClick()
        assertFalse(shownInput(view).playingAll)
        assertTrue(host.previews.last().isEmpty()); assertEquals(saved,host.document)
        controller.stop()
    }
    @Test fun fingerTapsCycleEveryOverlappingClipWhilePenKeepsThePaintingGap() {
        var d=document(); val first=d.boards.last().id
        for((layerId,x) in listOf("other" to 150,"third" to 175)) {
            d=d.copy(layers=d.layers+Layer(layerId,layerId,LayerKind.PAINT,cels=listOf(Cel("$layerId-shared"))),activeLayerId=layerId)
            d=BoardDocumentOps.createAnimation(d,"$layerId clip",RectPx(x,100,100,100)) {UUID.randomUUID().toString()}.doc
        }
        val host=Host(d); val (controller,parent)=setup(host)
        val order=d.boards.filter {it.kind==BoardKind.ANIMATION}.map {it.id}.reversed()
        val top=boardView(parent,order.first()); val shared=shownInput(top).overlaps.first()
        parent.measure(View.MeasureSpec.makeMeasureSpec(548,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1126,View.MeasureSpec.EXACTLY))
        parent.layout(0,0,548,1126)
        val at=floatArrayOf(shared.cx,shared.cy)
        top.matrix.mapPoints(at); at[0]+=top.left; at[1]+=top.top
        for(id in order+order.first()) {
            assertTrue(penTouch(parent,MotionEvent.ACTION_DOWN,at[0],at[1],MotionEvent.TOOL_TYPE_FINGER))
            assertTrue(penTouch(parent,MotionEvent.ACTION_UP,at[0],at[1],MotionEvent.TOOL_TYPE_FINGER))
            assertEquals(id,controller.selectedBoardId)
            assertSame(boardView(parent,id),parent.getChildAt(parent.childCount-1))
            shownInput(boardView(parent,id))
        }
        assertFalse(penTouch(parent,MotionEvent.ACTION_DOWN,at[0],at[1],MotionEvent.TOOL_TYPE_STYLUS))
        assertEquals(d,host.document)
        assertEquals(first,order.last())
        controller.stop()
    }
    @Test fun combiningFromBoardMenuKeepsNewClipSelectedAndExplainsDifferentSpeeds() {
        var d=document(); val first=d.boards.last().id
        d=d.copy(layers=d.layers+Layer("other","Other",LayerKind.PAINT,cels=listOf(Cel("other-shared"))),activeLayerId="other")
        d=BoardDocumentOps.createAnimation(d,"Neighbour",RectPx(150,100,100,100)) {UUID.randomUUID().toString()}.doc
        d=d.copy(boards=d.boards.map {if(it.id==first)it.copy(fps=24f) else it})
        val host=Host(d); val (controller,parent)=setup(host); controller.select(first)
        boardView(parent,first).host.action("kind",true)
        findButton(ShadowDialog.getLatestDialog(),"Combine with Neighbour").performClick()
        val confirm=ShadowDialog.getLatestDialog()
        assertTrue(panelViews(confirm.window!!.decorView).filterIsInstance<android.widget.TextView>().any {
            it.text.toString().contains("nearest whole number of ticks")
        })
        host.deferEdits=true; findButton(confirm,"Combine").performClick()
        assertEquals(1,host.queued.size)
        host.document=host.queued.single()(d).doc
        controller.documentChanged(host.document)
        assertEquals(host.document.activeBoardId,controller.selectedBoardId)
        assertEquals(1,host.document.boards.count {it.kind==BoardKind.ANIMATION})
        assertTrue(host.messages.none {it.startsWith("Only ")})
        controller.stop()
    }
    @Test fun tileChromeHidesOtherBoardsAndArmingDoesNotChangeSavedMetadata() {
        val host=Host(document()); val (controller,parent)=setup(host)
        val saved=host.document; controller.select("page")
        val views=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>()
        val image=views.single { it.sceneIdentity?.boardId == "page" }
        image.host.action("feature",false)
        assertTrue(shownInput(image).armed)
        assertTrue(shownInput(views.single { it !== image }).otherTileArmed)
        assertEquals(saved,host.document)
        image.host.action("feature",false)
        assertFalse(shownInput(image).armed)
    }
    @Test fun tileToolHintAppearsOnlyAfterFirstSuccessfulArmAndSurvivesPause() {
        val host=Host(document()); val (controller,parent)=setup(host)
        controller.select("page")
        val image=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>()
            .single { it.sceneIdentity?.boardId == "page" }
        host.tileAllowed=false
        image.host.action("feature",false)
        assertTrue(host.messages.isEmpty()); assertFalse(shownInput(image).armed)
        host.tileAllowed=true
        image.host.action("feature",false)
        assertEquals(listOf("Realistic pencil, watercolour and oil do not wrap yet."),host.messages)
        image.host.action("feature",false)
        image.host.action("feature",false)
        controller.stop(); controller.resume()
        image.host.action("feature",false)
        assertEquals(1,host.messages.size)
        assertFalse(host.document.boards.first().tiled)
    }
    private fun armedTileView(host: Host, controller: BoardRuntimeController, parent: FrameLayout): BoardChromeView {
        controller.select("page")
        val image=(0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().single { it.sceneIdentity?.boardId == "page" }
        image.host.action("feature",false)
        assertTrue(shownInput(image).armed)
        return image
    }
    @Test fun armedTileDragPushesEachCandidateRectCommitsOneEditAndClearsAfterIt() {
        val host=Host(document()); val (controller,parent)=setup(host); val view=armedTileView(host,controller,parent)
        host.deferEdits=true
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),false)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(30f,12f),false)
        assertEquals(listOf("page" to RectPx(0,0,568,1136),"page" to RectPx(0,0,578,1138)),host.tilePreviews)
        assertEquals(RectPx(0,0,578,1138),host.scope); assertTrue(host.queued.isEmpty())
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(30f,12f),true)
        // One edit, and the preview is cleared only after it was queued (the host's queue is first-in first-out).
        assertEquals(1,host.queued.size); assertEquals("page" to null,host.tilePreviews.last())
        assertEquals(listOf("edit","clear"),host.order.takeLast(2))
        assertEquals(RectPx(0,0,578,1138),host.queued.single()(host.document).doc.boards.first { it.id=="page" }.rect)
        assertTrue(host.messages.none { it.contains("can't be larger") })
    }
    @Test fun armedTileDragClampsToTheLastFittingSizeAndSaysSoOnceOnFinish() {
        val host=Host(document()); val (controller,parent)=setup(host); val view=armedTileView(host,controller,parent)
        host.messages.clear()   // arming says its one-time "does not wrap yet" hint
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),false)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(5000f,5000f),false)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(9000f,9000f),false)
        val pushed=host.tilePreviews.mapNotNull { it.second }
        assertTrue(pushed.all { TileLimits.fits(it) }); assertEquals(RectPx(0,0,568,1136),pushed.last())
        assertTrue(host.messages.isEmpty())
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(9000f,9000f),true)
        assertEquals(RectPx(0,0,568,1136),host.document.boards.first { it.id=="page" }.rect)
        assertEquals(listOf("The tile can't be larger than this on this phone."),host.messages)
        assertNull(host.tilePreviews.last().second)
    }
    @Test fun armedTileDragCancelAndPlainBoardsNeverTouchThePreview() {
        val host=Host(document()); val (controller,parent)=setup(host); val view=armedTileView(host,controller,parent)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),false)
        view.host.cancel("handle-4")
        assertEquals("page" to null,host.tilePreviews.last()); assertEquals(RectPx(0,0,548,1126),host.document.boards.first { it.id=="page" }.rect)
        // Disarm, then drag the same board as a plain image board: no tile preview traffic at all.
        view.host.action("feature",false); host.tilePreviews.clear()
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),false)
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(20f,10f),true)
        assertTrue(host.tilePreviews.isEmpty())
    }
    private fun spriteHost(): Host {
        var serial = 0
        val base = document()
        return Host(BoardDocumentOps.createSprite(base,"Sprites",RectPx(100,300,120,100),SpriteGrid(4,2,30,50)) { "sprite-${serial++}" }.doc)
    }
    private fun spriteView(controller: BoardRuntimeController, parent: FrameLayout, host: Host): BoardChromeView {
        val id = host.document.boards.last().id
        controller.select(id)
        return (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().single { it.sceneIdentity?.boardId == id }
    }
    @Test fun spriteCountAndPixelSteppersFitWholeCellsWithoutContentCopies() {
        val host = spriteHost(); val (controller,parent) = setup(host); val view = spriteView(controller,parent,host)
        val layers = host.document.layers
        view.host.action("cols-plus",false)
        assertEquals(SpriteGrid(5,2,24,50),host.document.boards.last().grid)
        controller.documentChanged(host.document)
        view.host.action("grid-px",false); view.host.action("cols-plus",false)
        assertEquals(SpriteGrid(5,2,25,50),host.document.boards.last().grid)
        assertEquals(RectPx(100,300,125,100),host.document.boards.last().rect)
        assertEquals(layers,host.document.layers)
    }
    @Test fun rapidQueuedGridStepsUseLatestGridAndOldDrawingCannotReceiveThem() {
        val host = spriteHost(); val (controller,parent) = setup(host); val view = spriteView(controller,parent,host)
        host.deferEdits = true
        view.host.action("cols-plus",false); view.host.action("cols-plus",false)
        val first = host.queued[0](host.document)
        val second = host.queued[1](first.doc)
        assertEquals(6,second.doc.boards.last().grid!!.cols)
        assertTrue(first.copies.isEmpty()); assertTrue(second.copies.isEmpty())
        assertFailsDoc { host.queued.first()(host.document.copy(id="other-drawing")) }
    }
    private fun assertFailsDoc(block: () -> Unit) {
        try { block(); fail("Expected a board refusal") } catch(_: DocException) { }
    }
    @Test fun typedGridRefusesChangedBoardRatherThanResizingFromAnOldDialog() {
        val host = spriteHost(); val (controller,parent) = setup(host); val view = spriteView(controller,parent,host)
        view.host.action("cols",false)
        val dialog = ShadowDialog.getLatestDialog()
        val field = dialog.findViewById<android.widget.EditText>(android.R.id.edit) ?: findEdit(dialog.window!!.decorView)
        field.setText("3")
        host.deferEdits = true
        findButton(dialog,"Apply").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        val changed = BoardDocumentOps.rename(host.document,host.document.boards.last().id,"Changed")
        assertFailsDoc { host.queued.single()(changed) }
    }
    private fun findEdit(view: View): android.widget.EditText {
        if(view is android.widget.EditText) return view
        if(view is android.view.ViewGroup) for(n in 0 until view.childCount) {
            try { return findEdit(view.getChildAt(n)) } catch(_: NoSuchElementException) { }
        }
        throw NoSuchElementException()
    }
    private fun panelViews(view: View): List<View> = listOf(view) + if (view is android.view.ViewGroup)
        (0 until view.childCount).flatMap { panelViews(view.getChildAt(it)) } else emptyList()
    private fun findButton(dialog: Dialog, label: String) = panelViews(dialog.window!!.decorView)
        .filterIsInstance<android.widget.Button>().first { it.text.toString() == label }
    private fun hasLabel(dialog: Dialog, label: String) = panelViews(dialog.window!!.decorView)
        .filterIsInstance<android.widget.TextView>().any { it.text.toString() == label }

    @Test fun typedSpriteCellSizeStaysOpenOnInvalidInputWithoutChangingBoard() {
        val host=spriteHost(); val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        view.host.action("grid-px",false); view.host.action("cols",false)
        val dialog=ShadowDialog.getLatestDialog()
        val field=findEdit(dialog.window!!.decorView)
        val original=host.document
        field.setText("0")
        findButton(dialog,"Apply").performClick()
        assertTrue(dialog.isShowing)
        assertNotNull(field.error)
        assertEquals("0",field.text.toString())
        assertEquals(original,host.document)
        field.setText("41")
        findButton(dialog,"Apply").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        assertFalse(dialog.isShowing)
        assertEquals(SpriteGrid(4,2,41,50),host.document.boards.last().grid)
        controller.stop()
    }
    private fun shownInput(view: BoardChromeView): Chrome.Input {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        return BoardChromeView::class.java.getDeclaredField("input").apply { isAccessible=true }.get(view) as Chrome.Input
    }
    /** Initial Activity layout and the controller's selected scene can settle on successive display frames. */
    private fun boardControl(view:BoardChromeView,labelPrefix:String): View {
        repeat(6) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            panelViews(view).singleOrNull {it.contentDescription?.toString()?.startsWith(labelPrefix)==true}?.let {return it}
        }
        val state=BoardChromeView::class.java.getDeclaredField("input").apply {isAccessible=true}.get(view) as? Chrome.Input
        error("Missing '$labelPrefix' target; selected=${state?.selected}, penDown=${state?.penDown}, penLift=${state?.penLiftElapsedMs}, labels=${panelViews(view).mapNotNull {it.contentDescription?.toString()}}")
    }
    @Test fun spriteHandlePreviewsCellAndBoardSizesWithoutHistoryAndCancelRestores() {
        val host=spriteHost(); val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        val original=host.document
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(9f,7f),false)
        val preview=shownInput(view)
        assertEquals(128,preview.pixelWidth); assertEquals(108,preview.pixelHeight)
        assertEquals(32,preview.cellWidth); assertEquals(54,preview.cellHeight)
        assertEquals(original,host.document); assertTrue(host.queued.isEmpty())
        view.host.cancel("handle-4")
        assertEquals(120,shownInput(view).pixelWidth); assertEquals(original.boards.last().rect,host.scope)
    }
    @Test fun spriteCornerCommitsOneAtomicEditAndQueuedEditRejectsChangedGrid() {
        val host=spriteHost(); val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        host.deferEdits=true
        repeat(4) { view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(9f,7f),false) }
        assertTrue(host.queued.isEmpty())
        view.host.drag("handle-4",Chrome.Point(0f,0f),Chrome.Point(9f,7f),true)
        assertEquals(1,host.queued.size)
        val result=host.queued.single()(host.document)
        assertEquals(SpriteGrid(4,2,32,54),result.doc.boards.last().grid)
        assertEquals(host.document.layers,result.doc.layers)
        assertFailsDoc { host.queued.single()(BoardDocumentOps.rename(host.document,host.document.boards.last().id,"Other")) }
    }
    @Test fun typedCellDimensionsRetainCountsAndGrowTheBoard() {
        val host=spriteHost(); val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        view.host.action("grid-px",false); view.host.action("cols",false)
        val dialog=ShadowDialog.getLatestDialog()
        findEdit(dialog.window!!.decorView).setText("41")
        findButton(dialog,"Apply").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        assertEquals(SpriteGrid(4,2,41,50),host.document.boards.last().grid)
        assertEquals(164,host.document.boards.last().rect.w)
    }
    @Test fun lockedSpriteSequenceIsTransientAndPenStillPassesThrough() {
        val host=spriteHost(); host.document=BoardDocumentOps.setLocked(host.document,host.document.boards.last().id,true)
        val (controller,parent)=setup(host); val view=spriteView(controller,parent,host); val original=host.document
        fun pointer(tool:Int)=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,1,arrayOf(MotionEvent.PointerProperties().apply { id=0;toolType=tool }),
            arrayOf(MotionEvent.PointerCoords().apply { x=0f;y=0f;pressure=1f;size=1f }),0,0,1f,1f,0,0,0,0)
        for(tool in listOf(MotionEvent.TOOL_TYPE_FINGER,MotionEvent.TOOL_TYPE_STYLUS,MotionEvent.TOOL_TYPE_ERASER)) {
            val event=pointer(tool); try { assertEquals(tool == MotionEvent.TOOL_TYPE_FINGER,view.host.acceptsPointer("sprite-cell-0",event)) } finally { event.recycle() }
        }
        view.host.action("sprite-cell-2",false); view.host.action("sprite-cell-0",false); view.host.action("sprite-cell-2",false)
        assertEquals(listOf(2,0,2),shownInput(view).spriteOrder)
        view.host.action("preview-play",false)
        assertTrue(shownInput(view).playing)
        assertTrue(host.previews.isEmpty()); assertEquals(original,host.document)
        view.host.action("preview-clear",false)
        assertFalse(shownInput(view).playing); assertTrue(shownInput(view).spriteOrder.isEmpty())
        assertEquals(original,host.document); controller.stop()
    }
    @Test fun lockedArmedSpriteDragCommitsOneSwapAndCancelCommitsNothing() {
        val host=spriteHost(); host.document=BoardDocumentOps.setLocked(host.document,host.document.boards.last().id,true)
        val (controller,parent)=setup(host); val view=spriteView(controller,parent,host)
        view.host.action("feature",false)
        val input=shownInput(view); val from=Chrome.Point(input.board.left+15,input.board.top+25); val to=Chrome.Point(input.board.left+75,input.board.top+25)
        host.deferEdits=true
        view.host.drag("sprite-cell-0",from,to,false); view.host.cancel("sprite-cell-0")
        assertTrue(host.queued.isEmpty())
        view.host.drag("sprite-cell-0",from,to,false); view.host.drag("sprite-cell-0",from,to,true)
        assertEquals(1,host.queued.size)
        val change=host.queued.single()(host.document)
        assertEquals(host.document,change.doc); assertTrue(change.transfers.isNotEmpty())
        assertEquals(RectPx(100,300,30,50),change.transfers.first().sourceRect)
        assertEquals(RectPx(160,300,30,50),change.transfers.first().destinationRect)
    }
    @Test fun neighboringAnimationCursorInvalidatesSpritePicturesAndRejectsOldReply() {
        val host = spriteHost()
        val spriteId = host.document.boards.last().id
        val animationId = host.document.boards.first { it.kind == BoardKind.ANIMATION }.id
        host.document = RegionDocumentOps.addFrame(host.document, animationId, NewFrame.BLANK) {
            UUID.randomUUID().toString()
        }.doc
        host.document = BoardDocumentOps.move(host.document, spriteId, 100, 100)
        host.document = BoardDocumentOps.setLocked(host.document, spriteId, true)
        val (controller, parent) = setup(host)
        val view = spriteView(controller, parent, host)
        view.host.action("sprite-cell-0", false)
        val old = host.spriteThumbnails.single().second
        val animation = host.document.boards.first { it.id == animationId }
        val next = animation.frames.first { it.id != animation.currentFrameId }.id
        host.document = RegionDocumentOps.selectFrame(host.document, animationId, next)
        controller.documentChanged(host.document)
        assertEquals("Saved frame navigation must refetch overlapping Sprite art", 2, host.spriteThumbnails.size)
        assertEquals(0L, host.revision)
        val fresh = host.spriteThumbnails.last()
        assertEquals(listOf(0), fresh.first)
        fresh.second(mapOf(0 to IntArray(6400) { 0xff00ff00.toInt() }))
        old(mapOf(0 to IntArray(6400) { 0xffff0000.toInt() }))
        val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        view.host.art(Canvas(bitmap), Chrome.Element("preview-art", Chrome.Shape.ROUND_RECT,
            Chrome.Rect(0f, 0f, 80f, 80f), artSlot = true))
        assertEquals(0xff00ff00.toInt(), bitmap.getPixel(40, 40))
        bitmap.recycle(); controller.stop()
    }

    @Test fun pausedSpriteThumbnailReplyDoesNotPreventRefetchOnResume() {
        val host = spriteHost()
        host.document = BoardDocumentOps.setLocked(host.document, host.document.boards.last().id, true)
        val (controller, parent) = setup(host)
        val view = spriteView(controller, parent, host)
        view.host.action("sprite-cell-0", false)
        val old = host.spriteThumbnails.single().second
        controller.stop()
        old(emptyMap())
        controller.resume()
        assertEquals("Paused requests must not leave a cell permanently pending", 2, host.spriteThumbnails.size)
        val fresh = host.spriteThumbnails.last()
        fresh.second(mapOf(0 to IntArray(6400) { 0xff00ff00.toInt() }))
        old(mapOf(0 to IntArray(6400) { 0xffff0000.toInt() }))
        val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        view.host.art(Canvas(bitmap), Chrome.Element("preview-art", Chrome.Shape.ROUND_RECT,
            Chrome.Rect(0f, 0f, 80f, 80f), artSlot = true))
        assertEquals(0xff00ff00.toInt(), bitmap.getPixel(40, 40))
        repeat(3) { controller.refreshTransform() }
        assertEquals(2, host.spriteThumbnails.size)
        bitmap.recycle(); controller.stop()
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun longIdleSpriteSequenceFetchesOnlyCurrentWindowAndSettlesAfterSuccess() {
        val host = spriteHost(); val spriteId = host.document.boards.last().id
        host.document = BoardDocumentOps.setSpriteGrid(host.document, spriteId, SpriteGrid(20, 20, 6, 5))
        host.document = BoardDocumentOps.setLocked(host.document, spriteId, true)
        val (controller, parent) = setup(host)
        // Seed a legitimate session roll without hundreds of native tap dispatches.
        val rolls = BoardRuntimeController::class.java.getDeclaredField("spriteRolls").apply { isAccessible = true }
            .get(controller) as MutableMap<String, CellRoll>
        rolls[spriteId] = CellRoll(List(400) { CellRoll.Entry(it) }, cursor = 350)
        val original = host.document
        val view = spriteView(controller, parent, host)
        val request = host.spriteThumbnails.single()
        assertTrue(request.first.size <= 16)
        assertTrue("The current preview cell must be fetched first", 350 in request.first)
        assertTrue("Idle prefetch must stay within a bounded look-ahead", request.first.all { it in 350..365 })
        request.second(request.first.associateWith { IntArray(6400) { 0xff00ff00.toInt() } })
        repeat(40) { controller.refreshTransform() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals("Completed idle previews must settle without cache eviction/refetch churn", 1, host.spriteThumbnails.size)
        assertEquals(original, host.document); assertTrue(host.queued.isEmpty())
        assertEquals(350, shownInput(view).playingCell ?: -1)
        controller.stop()
    }

    @Test fun spriteGuideAndGridModeAreSessionOnlyAndResetForAnotherDrawing() {
        val host = spriteHost(); val (controller,parent) = setup(host); val view = spriteView(controller,parent,host)
        val original = host.document
        view.host.action("grid-px",false)
        repeat(6) { view.host.action("subgrid",false) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        fun input(v: BoardChromeView) = BoardChromeView::class.java.getDeclaredField("input").apply { isAccessible=true }.get(v) as Chrome.Input
        assertTrue(input(view).gridByPixels); assertEquals(8,input(view).subGrid)
        view.host.action("subgrid",false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        assertEquals(2,input(view).subGrid)
        assertEquals(original,host.document); assertTrue(host.queued.isEmpty())
        val replacement = original.copy(id="another-drawing")
        host.document = replacement; controller.documentChanged(replacement)
        val newView = spriteView(controller,parent,host)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        assertFalse(input(newView).gridByPixels); assertEquals(2,input(newView).subGrid)
    }
    private fun document(): JbDocument {
        val base = JbDocument(id="drawing",name="Drawing",boards=listOf(Board("page","Page",BoardKind.CANVAS,RectPx(0,0,548,1126))),
            layers=listOf(Layer("paint","Paint",LayerKind.PAINT,cels=listOf(Cel("shared")))))
        var n=0
        return RegionDocumentOps.create(base,"Animation",RectPx(100,100,200,100)) { "id-${++n}" }.doc
    }
    private class Host(var document: JbDocument): BoardRuntimeController.Host {
        val clipMoves=mutableListOf<Pair<String?,RectPx?>>()
        val clipMoveOrder=mutableListOf<String>()
        override fun previewClipMove(boardId:String?,rect:RectPx?) { clipMoves += boardId to rect; clipMoveOrder += if(rect==null) "clear" else "show" }
        val onions=mutableListOf<String?>()
        override fun onion(boardId:String?) { onions += boardId }
        var revision = 0L
        val transform = ViewTransform()
        var scope: RectPx? = null
        val previews = mutableListOf<Map<String,String>>()
        val messages = mutableListOf<String>()
        var tileAllowed = true
        val thumbnails = mutableListOf<Pair<List<String>,(Map<String,IntArray>)->Unit>>()
        val spriteThumbnails = mutableListOf<Pair<List<Int>,(Map<Int,IntArray>)->Unit>>()
        var captureScreenSamples = false
        val screenSamples = mutableListOf<Pair<FloatArray,(IntArray)->Unit>>()
        var deferEdits = false
        val queued = mutableListOf<(JbDocument) -> RegionChange>()
        override fun ensureDocument(ready:(JbDocument)->Unit) = ready(document)
        val tilePreviews = mutableListOf<Pair<String,RectPx?>>()
        val order = mutableListOf<String>()
        override fun tilePreviewRect(boardId:String,rect:RectPx?) { tilePreviews += boardId to rect; order += if(rect == null) "clear" else "show" }
        override fun edit(change:(JbDocument)->RegionChange) {
            order += "edit"
            clipMoveOrder += "edit"
            if (deferEdits) queued += change else document = change(document).doc
        }
        override fun selectFrame(boardId:String,frameId:String) { document = RegionDocumentOps.selectFrame(document,boardId,frameId) }
        override fun preview(frames:Map<String,String>) { previews += frames }
        val tweens = mutableListOf<Map<String,cc.joycreator.joybrush.core.anim.TweenFrameSample>>()
        override fun previewTweens(frames:Map<String,String>,tweens:Map<String,cc.joycreator.joybrush.core.anim.TweenFrameSample>) {
            previews += frames; this.tweens += tweens
        }
        val tiles = mutableListOf<String?>()
        override fun tile(boardId:String?,ready:(String?)->Unit) { tiles += boardId; ready(boardId.takeIf { tileAllowed }) }
        override fun transform() = transform
        override fun contentRevision() = revision
        override fun sampleScreen(points:FloatArray,ready:(IntArray)->Unit) {
            if(captureScreenSamples) screenSamples += points.copyOf() to ready else ready(intArrayOf())
        }
        override fun refusal(message:String) { messages += message }
        override fun selectionChanged(bounds:RectPx?) { scope = bounds }
        override fun thumbnails(boardId:String,frames:List<String>,width:Int,height:Int,ready:(Map<String,IntArray>)->Unit) { thumbnails += frames to ready }
        override fun spriteThumbnails(boardId:String,cells:List<Int>,width:Int,height:Int,ready:(Map<Int,IntArray>)->Unit) { spriteThumbnails += cells to ready }
    }
    private fun setup(host:Host): Pair<BoardRuntimeController,FrameLayout> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        parent.measure(View.MeasureSpec.makeMeasureSpec(548,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1126,View.MeasureSpec.EXACTLY))
        parent.layout(0,0,548,1126)
        val controller = BoardRuntimeController(activity,parent,host)
        controller.documentChanged(host.document)
        return controller to parent
    }
    private fun boardView(parent:FrameLayout,id:String) = (0 until parent.childCount)
        .map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().single { it.sceneIdentity?.boardId==id }
    private fun sampledBoardView(parent:FrameLayout,host:Host) = (0 until parent.childCount)
        .map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>()
        .single { it.sceneIdentity?.boardId == host.document.boards.last().id }
    private fun replyInk(request:Pair<FloatArray,(IntArray)->Unit>,colour:Int) =
        request.second(IntArray(request.first.size/2) { colour })

    @Test fun sampledWhitePaperUsesDarkInkAndBlackPaintUsesLightInk() {
        val host=Host(document()).apply { captureScreenSamples=true }
        val (controller,parent)=setup(host)
        val view=sampledBoardView(parent,host)
        assertEquals(1,host.screenSamples.size)
        assertTrue(host.screenSamples.single().first.size >= 2)
        replyInk(host.screenSamples.single(),0xffffffff.toInt())
        assertEquals(IconInk.DARK,view.paperInk)
        host.revision++
        controller.documentChanged(host.document)
        replyInk(host.screenSamples.last(),0xff000000.toInt())
        assertEquals(IconInk.LIGHT,view.paperInk)
        controller.stop()
    }

    @Test fun unchangedSceneDoesNotReadAgainButContentAndTransformChangesDo() {
        val host=Host(document()).apply { captureScreenSamples=true }
        val (controller,_)=setup(host)
        replyInk(host.screenSamples.single(),0xffffffff.toInt())
        repeat(4) { controller.refreshTransform(); controller.documentChanged(host.document) }
        assertEquals(1,host.screenSamples.size)
        host.revision++
        controller.documentChanged(host.document)
        assertEquals(2,host.screenSamples.size)
        replyInk(host.screenSamples.last(),0xff000000.toInt())
        host.transform.panX=15f
        controller.refreshTransform()
        assertEquals(3,host.screenSamples.size)
        controller.stop()
    }

    @Test fun stoppedAndResumedControllerIgnoresEarlierPaperReadback() {
        val host=Host(document()).apply { captureScreenSamples=true }
        val (controller,parent)=setup(host)
        val view=sampledBoardView(parent,host)
        val old=host.screenSamples.single()
        controller.stop()
        replyInk(old,0xffffffff.toInt())
        assertEquals(IconInk.LIGHT,view.paperInk)
        controller.resume()
        assertEquals(2,host.screenSamples.size)
        replyInk(host.screenSamples.last(),0xff000000.toInt())
        replyInk(old,0xffffffff.toInt())
        assertEquals(IconInk.LIGHT,view.paperInk)
        assertEquals(2,host.screenSamples.size)
        controller.stop()
    }

    @Test fun replacingDrawingInvalidatesReadbackEvenWithSameBoardIds() {
        val host=Host(document()).apply { captureScreenSamples=true }
        val (controller,parent)=setup(host)
        val old=host.screenSamples.single()
        host.document=host.document.copy(id="replacement")
        controller.documentChanged(host.document)
        val replacement=sampledBoardView(parent,host)
        assertEquals(2,host.screenSamples.size)
        replyInk(old,0xffffffff.toInt())
        assertEquals(IconInk.LIGHT,replacement.paperInk)
        replyInk(host.screenSamples.last(),0xff000000.toInt())
        replyInk(old,0xffffffff.toInt())
        assertEquals(IconInk.LIGHT,replacement.paperInk)
        assertEquals(2,host.screenSamples.size)
        controller.stop()
    }
    @Test fun passiveSelectionCropsAnyKindWithoutChangingSavedActiveBoard() {
        val host = Host(document()); val saved = host.document
        val (controller,_) = setup(host)
        controller.select("page")
        assertEquals(saved.boards.first().rect,host.scope)
        assertEquals(saved,host.document)
        controller.select(null)
        assertNull(host.scope)
        assertEquals(saved,host.document)
    }
    @Test fun nativePlaybackUsesPreviewAndStopsWithoutChangingCursor() {
        val host = Host(document()); val saved = host.document
        val (controller,parent) = setup(host)
        val animation = saved.boards.last()
        controller.select(animation.id)
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == animation.id }
        view.host.action("play",false)
        assertEquals(mapOf(animation.id to animation.currentFrameId),host.previews.last())
        assertEquals(saved,host.document)
        controller.stopPreview()
        assertEquals(emptyMap<String,String>(),host.previews.last())
        assertEquals(saved,host.document)
    }
    @Test fun addingAndReorderingFramesSurvivesSynchronousCancellationRefresh() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val id = host.document.boards.last().id
        controller.select(id)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == id }
        // This is the production adapter: roll cancellation calls stripGap, which immediately
        // refreshes sceneIdentity again. Add must publish its new identity before that callback.
        view.host.action("add",false)
        controller.documentChanged(host.document)
        assertEquals(2,host.document.boards.last().frames.size)
        assertEquals(host.document.boards.last().frames.map { it.id },view.sceneIdentity?.frameIds)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        val reversed = host.document.boards.last().frames.map { it.id }.reversed()
        host.document = RegionDocumentOps.reorderFrames(host.document,id,reversed)
        controller.documentChanged(host.document)
        assertEquals(reversed,view.sceneIdentity?.frameIds)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        // Selection changes also cancel interactions from applyInput, with the same refreshing host.
        controller.select(null)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        controller.select(id)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        val builds = view.layoutBuildCount
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        assertEquals(builds,view.layoutBuildCount)
        assertEquals(id,controller.selectedBoardId)
        assertEquals(reversed,view.sceneIdentity?.frameIds)
        controller.stop()
    }
    @Test fun oldThumbnailCallbackCannotReplaceNewSceneArt() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val b = host.document.boards.last()
        controller.select(b.id)
        val old = host.thumbnails.last().second
        host.revision++
        controller.documentChanged(host.document)
        val fresh = host.thumbnails.last().second
        val frame = b.frames.first().id
        fresh(mapOf(frame to IntArray(6400) { 0xff00ff00.toInt() }))
        old(mapOf(frame to IntArray(6400) { 0xffff0000.toInt() }))
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == b.id }
        val bitmap = Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888)
        view.host.art(Canvas(bitmap),Chrome.Element("cell-0",Chrome.Shape.ROUND_RECT,Chrome.Rect(0f,0f,80f,80f),artSlot=true))
        assertEquals(0xff00ff00.toInt(),bitmap.getPixel(40,40))
    }
    @Test fun cursorOnlyNavigationRetainsCapturedFrameArt() {
        val source = document(); val id = source.boards.last().id
        val host = Host(RegionDocumentOps.addFrame(source,id,NewFrame.LINK) { UUID.randomUUID().toString() }.doc)
        val (controller,_) = setup(host)
        controller.select(id)
        val count = host.thumbnails.size
        val callback = host.thumbnails.last().second
        host.document = RegionDocumentOps.selectFrame(host.document,id,host.document.boards.last().frames.first().id)
        controller.documentChanged(host.document)
        assertEquals(count,host.thumbnails.size)
        callback(host.document.boards.last().frames.associate { it.id to IntArray(6400) { 0xff00ff00.toInt() } })
        controller.refreshTransform()
        assertEquals(count,host.thumbnails.size)
    }
    @Test fun replacingDocumentClearsPassiveSelectionEvenWithReusedBoardIds() {
        val host = Host(document()); val (controller,_) = setup(host)
        controller.select("page")
        host.document = host.document.copy(id="replacement")
        controller.documentChanged(host.document)
        assertNull(controller.selectedBoardId)
        assertNull(host.scope)
    }
    private fun penTouch(view:View,action:Int,x:Float,y:Float,tool:Int=MotionEvent.TOOL_TYPE_STYLUS): Boolean {
        val property = MotionEvent.PointerProperties().apply { id=0; toolType=tool }
        val coords = MotionEvent.PointerCoords().apply { this.x=x; this.y=y; pressure=1f }
        val event = MotionEvent.obtain(0,20,action,1,arrayOf(property),arrayOf(coords),0,0,1f,1f,0,0,0,0)
        return try { view.dispatchTouchEvent(event) } finally { event.recycle() }
    }
    private fun beginPlacementThroughMenu(controller: BoardRuntimeController, parent: FrameLayout): View {
        controller.showMenu()
        val menu = ShadowDialog.getLatestDialog()
        findButton(menu,"New Image board…").performClick()
        parent.measure(View.MeasureSpec.makeMeasureSpec(548,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1126,View.MeasureSpec.EXACTLY))
        parent.layout(0,0,548,1126)
        return parent.getChildAt(parent.childCount-1)
    }
    @Test fun parentDispatchedPlacementUpDetachesAfterDispatchAndCreatesOnlyOnce() {
        for (tool in listOf(MotionEvent.TOOL_TYPE_STYLUS,MotionEvent.TOOL_TYPE_FINGER)) {
            val host = Host(document()); val (controller,parent) = setup(host)
            val before = parent.childCount
            val overlay = beginPlacementThroughMenu(controller,parent)
            assertTrue(penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f,tool))
            assertTrue(penTouch(parent,MotionEvent.ACTION_MOVE,400f,420f,tool))
            assertTrue(penTouch(parent,MotionEvent.ACTION_UP,400f,420f,tool))
            assertSame(parent,overlay.parent) // No ViewGroup mutation inside its touch dispatch.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            assertNull(overlay.parent)
            assertEquals(before,parent.childCount)
            val form = ShadowDialog.getLatestDialog()
            assertTrue(hasLabel(form,"New board"))
            // A reentrant or repeated terminal event must not schedule another form.
            penTouch(overlay,MotionEvent.ACTION_CANCEL,400f,420f,tool)
            penTouch(overlay,MotionEvent.ACTION_UP,400f,420f,tool)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            assertSame(form,ShadowDialog.getLatestDialog())
            val count = host.document.boards.size
            findButton(form,"Apply").performClick()
            // Let the queued board refresh finish after the synchronous panel action.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            assertEquals(count+1,host.document.boards.size)
            assertEquals(RectPx(320,320,80,100),host.document.boards.last().rect)
            controller.stop()
        }
    }
    /** JB-sel2: choosing a board said so in a banner that was gone in seconds, and a tap then made a board 1 px wide. */
    @Test fun theBoardHintStaysUntilADragAndATapMakesNoBoard() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val overlay = beginPlacementThroughMenu(controller,parent)
        val menu = ShadowDialog.getLatestDialog()
        fun inked(): Boolean { val b=Bitmap.createBitmap(548,1126,Bitmap.Config.ARGB_8888); overlay.draw(Canvas(b))
            val px=IntArray(548*1126); b.getPixels(px,0,548,0,0,548,1126); return px.any { it ushr 24 != 0 } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertEquals("Drag out where the board goes",overlay.contentDescription)
        assertTrue("the words are on the page",inked())
        penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f); penTouch(parent,MotionEvent.ACTION_UP,322f,321f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertSame("a tap keeps waiting for the drag",parent,overlay.parent)
        assertSame(menu,ShadowDialog.getLatestDialog())
        assertTrue(inked())
        penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f); penTouch(parent,MotionEvent.ACTION_UP,400f,420f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertTrue(hasLabel(ShadowDialog.getLatestDialog(),"New board"))
        ShadowDialog.getLatestDialog().dismiss()
        controller.stop()
    }
    @Test fun parentDispatchedPlacementCancelNeverShowsCreationForm() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val before = parent.childCount
        val overlay = beginPlacementThroughMenu(controller,parent)
        val menu = ShadowDialog.getLatestDialog()
        assertTrue(penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f))
        assertTrue(penTouch(parent,MotionEvent.ACTION_CANCEL,400f,420f))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertNull(overlay.parent)
        assertEquals(before,parent.childCount)
        assertSame(menu,ShadowDialog.getLatestDialog())
        assertEquals(document(),host.document)
        controller.stop()
    }
    @Test fun aTapCancelsPlacingInsteadOfMakingABoardOnePixelBig() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val overlay = beginPlacementThroughMenu(controller,parent)
        assertEquals("Drag out the new board. Tap to cancel.",overlay.contentDescription)
        val menu = ShadowDialog.getLatestDialog()
        penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f)
        penTouch(parent,MotionEvent.ACTION_UP,321f,320f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertNull(overlay.parent)
        assertSame(menu,ShadowDialog.getLatestDialog())
        assertEquals(document(),host.document)
        controller.stop()
    }
    @Test fun stoppingBeforeDeferredPlacementCompletionSuppressesItsForm() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val overlay = beginPlacementThroughMenu(controller,parent)
        val menu = ShadowDialog.getLatestDialog()
        penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f)
        penTouch(parent,MotionEvent.ACTION_UP,400f,420f)
        controller.stop()
        controller.resume()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertNull(overlay.parent)
        assertSame(menu,ShadowDialog.getLatestDialog())
        controller.stop()
    }
    @Test fun secondPlacementInvalidatesFirstPendingCreationForm() {
        val host = Host(document()); val (controller,parent) = setup(host)
        val first = beginPlacementThroughMenu(controller,parent)
        penTouch(parent,MotionEvent.ACTION_DOWN,320f,320f)
        penTouch(parent,MotionEvent.ACTION_UP,400f,420f)
        val second = beginPlacementThroughMenu(controller,parent)
        val menu = ShadowDialog.getLatestDialog()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertNull(first.parent)
        assertSame(parent,second.parent)
        assertSame(menu,ShadowDialog.getLatestDialog())
        penTouch(parent,MotionEvent.ACTION_DOWN,330f,330f)
        penTouch(parent,MotionEvent.ACTION_UP,410f,430f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        assertNull(second.parent)
        assertTrue(hasLabel(ShadowDialog.getLatestDialog(),"New board"))
        ShadowDialog.getLatestDialog().dismiss()
        controller.stop()
    }
    @Test fun boardButtonRemainsInteractiveWhileSpriteCellsPassAllPaintingPointersThrough() {
        val host = Host(document())
        host.document = BoardDocumentOps.createSprite(host.document,"Sprite",RectPx(300,300,100,100),SpriteGrid(1,1,100,100)) { "sprite" }.doc
        val (controller,parent) = setup(host)
        val painted = mutableListOf<Int>()
        val canvas = object : View(parent.context) {
            override fun onTouchEvent(event: MotionEvent): Boolean { painted += event.actionMasked; return true }
        }
        parent.addView(canvas,0,FrameLayout.LayoutParams(-1,-1))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        parent.measure(View.MeasureSpec.makeMeasureSpec(548,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1126,View.MeasureSpec.EXACTLY))
        parent.layout(0,0,548,1126)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        val sprite = host.document.boards.last()
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == sprite.id }
        fun point(target: View): FloatArray = floatArrayOf(target.left + target.width/2f,target.top + target.height/2f).also {
            view.matrix.mapPoints(it); it[0] += view.left; it[1] += view.top
        }
        // Use the actual layout's kind button and Sprite cell, not synthetic control IDs.
        val kind = point(view.getChildAt(0))
        assertTrue(penTouch(parent,MotionEvent.ACTION_DOWN,kind[0],kind[1]))
        assertTrue(penTouch(parent,MotionEvent.ACTION_UP,kind[0],kind[1]))
        assertEquals(sprite.id,controller.selectedBoardId)
        assertTrue(painted.isEmpty())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        val cell = point((0 until view.childCount).map { view.getChildAt(it) }.single {
            it.contentDescription?.toString()?.startsWith("Cell 1.") == true
        })
        for (tool in listOf(MotionEvent.TOOL_TYPE_STYLUS,MotionEvent.TOOL_TYPE_ERASER,MotionEvent.TOOL_TYPE_FINGER)) {
            painted.clear()
            assertTrue(penTouch(parent,MotionEvent.ACTION_DOWN,cell[0],cell[1],tool))
            assertTrue(penTouch(parent,MotionEvent.ACTION_MOVE,cell[0]+1,cell[1]+1,tool))
            assertTrue(penTouch(parent,MotionEvent.ACTION_UP,cell[0]+1,cell[1]+1,tool))
            assertEquals(listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP),painted)
        }
        controller.stop()
    }
    @Test fun rotatedHitSurfaceCoversViewportAndParentDoesNotClip() {
        val host = Host(document()); host.transform.rotation = (Math.PI / 4).toFloat()
        val (_,parent) = setup(host)
        assertFalse(parent.clipChildren)
        val child = parent.getChildAt(0)
        val params = child.layoutParams as FrameLayout.LayoutParams
        assertTrue(params.width > parent.width + parent.height)
        assertTrue(params.leftMargin < 0)
        assertEquals(45f,child.rotation,.001f)
    }

    @Test fun rotatedParentDispatchSelectsTheBoardAndPreservesPaintingGaps() {
        for (degrees in listOf(-45f, 45f, 90f)) {
            val host = Host(document())
            host.transform.apply { rotation = Math.toRadians(degrees.toDouble()).toFloat(); panX = 275f; panY = 300f; zoom = .8f }
            val (controller, parent) = setup(host)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            parent.measure(View.MeasureSpec.makeMeasureSpec(548,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1126,View.MeasureSpec.EXACTLY))
            parent.layout(0,0,548,1126)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
            val board = host.document.boards.last()
            val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == board.id }
            // Dispatch at the settled native target, after Activity decor/layout has its actual size.
            // A passive board has one target: its kind button. Android transforms this local point.
            val target = view.getChildAt(0)
            val kind = floatArrayOf(target.left + target.width / 2f, target.top + target.height / 2f)
            view.matrix.mapPoints(kind); kind[0] += view.left; kind[1] += view.top
            assertTrue("down at $degrees", penTouch(parent,MotionEvent.ACTION_DOWN,kind[0],kind[1]))
            assertTrue("up at $degrees", penTouch(parent,MotionEvent.ACTION_UP,kind[0],kind[1]))
            assertEquals(board.id,controller.selectedBoardId)
            val center = host.transform.docToScreen((board.rect.x+board.rect.w/2).toFloat(), (board.rect.y+board.rect.h/2).toFloat())
            assertFalse("paint gap at $degrees", penTouch(parent,MotionEvent.ACTION_DOWN,center.first,center.second))
            controller.stop()
        }
    }

    @Test fun deferredFrameDropRefusesAChangedOrderInsteadOfMovingAnotherFrame() {
        val host = Host(document())
        val id = host.document.boards.last().id
        host.document = RegionDocumentOps.addFrame(host.document,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        host.deferEdits = true
        val (_,parent) = setup(host)
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == id }
        view.host.stripLift(0,0f,0f,false,true)
        view.host.stripLift(0,0f,0f,false,false)
        view.host.stripDrop(0,2,false)
        assertEquals(1,host.queued.size)
        val changed = RegionDocumentOps.reorderFrames(host.document,id,host.document.boards.last().frames.map { it.id }.reversed())
        assertThrows(DocException::class.java) { host.queued.single()(changed) }
    }

    /**
     * JB-ANIM-03 (Codex audit 11-15): a zoomed board 64 000 px wide with 400 frames asked for every frame
     * across its width, more than the cache holds, so answering batches pushed out frames still wanted and
     * it never stopped. Now only the frames on screen are asked for, and once answered it rests.
     */
    @Test fun aWideZoomedBoardAsksOnlyForFramesOnScreenAndThenRests() {
        val base = JbDocument(id="drawing",name="Drawing",boards=listOf(Board("page","Page",BoardKind.CANVAS,RectPx(0,0,548,1126))),
            layers=listOf(Layer("paint","Paint",LayerKind.PAINT,cels=listOf(Cel("shared")))))
        var n = 0
        var doc = RegionDocumentOps.create(base,"Animation",RectPx(0,100,1000,100)) { "id-${++n}" }.doc
        val id = doc.boards.last().id
        repeat(399) { doc = RegionDocumentOps.addFrame(doc,id,NewFrame.BLANK) { "f-${++n}" }.doc }
        val host = Host(doc).apply { transform.zoom = 64f; transform.panX = 0f; transform.panY = -100f * 64f + 200f }
        val (controller,_) = setup(host)
        controller.select(id)
        val asked = mutableSetOf<String>()
        var answered = 0
        while (answered < host.thumbnails.size && answered < 100) {
            val (frames, ready) = host.thumbnails[answered++]
            asked += frames
            ready(frames.associateWith { IntArray(6400) { 0xff00ff00.toInt() } })
        }
        assertTrue("it rests once the frames on screen have pictures", answered < 100)
        assertTrue("the frames on screen get pictures", asked.isNotEmpty())
        // 548 px of screen and a quarter each side, at 44 px a frame: about 19 frames, never hundreds.
        assertTrue("asked for ${asked.size} frames", asked.size <= 30)
        val order = host.document.boards.last().frames.map { it.id }
        val at = asked.map { order.indexOf(it) }.sorted()
        assertEquals("one run of neighbouring frames, the ones on screen", (at.first()..at.last()).toList(), at)
        repeat(3) { controller.refreshTransform() }
        assertEquals("and nothing more while nothing changes", answered, host.thumbnails.size)
        controller.stop()
    }

    @Test fun emptyThumbnailReplyWaitsForNewContentBeforeRetrying() {
        val host = Host(document()); val (controller,_) = setup(host)
        controller.select(host.document.boards.last().id)
        val count = host.thumbnails.size
        host.thumbnails.last().second(emptyMap())
        repeat(3) { controller.refreshTransform() }
        controller.documentChanged(host.document)
        assertEquals(count, host.thumbnails.size)
        host.revision++
        controller.documentChanged(host.document)
        assertEquals(count + 1, host.thumbnails.size)
        host.thumbnails.last().second(emptyMap())
        controller.refreshTransform()
        assertEquals(count + 1, host.thumbnails.size)
    }

    @Test fun partialThumbnailReplyCachesSuccessAndDefersMissingOrInvalidFrames() {
        val source = document(); val id = source.boards.last().id
        var next = source
        repeat(2) { next = RegionDocumentOps.addFrame(next,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc }
        val host = Host(next); val (controller,parent) = setup(host)
        controller.select(id)
        val request = host.thumbnails.single()
        assertEquals(3,request.first.size)
        val first = request.first[0]
        request.second(mapOf(first to IntArray(6400) { 0xff00ff00.toInt() },request.first[1] to IntArray(1)))
        repeat(3) { controller.refreshTransform() }
        assertEquals(1,host.thumbnails.size)
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == id }
        val bitmap = Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888)
        view.host.art(Canvas(bitmap),Chrome.Element("cell-0",Chrome.Shape.ROUND_RECT,Chrome.Rect(0f,0f,80f,80f),artSlot=true))
        assertEquals(0xff00ff00.toInt(),bitmap.getPixel(40,40))
        host.revision++
        controller.documentChanged(host.document)
        assertEquals(2,host.thumbnails.size)
        assertEquals(request.first,host.thumbnails.last().first)
        // A late old reply cannot clear the newer epoch's pending requests.
        request.second(emptyMap())
        controller.refreshTransform()
        assertEquals(2,host.thumbnails.size)
        host.thumbnails.last().second(request.first.associateWith { IntArray(6400) })
        controller.refreshTransform()
        assertEquals(2,host.thumbnails.size)
    }

    @Test fun hoverUsesSavedBlankEndAndPauseStopsAllPreviewScheduling() {
        val host = Host(document())
        val id = host.document.boards.last().id
        host.document = RegionDocumentOps.addFrame(host.document,id,NewFrame.BLANK) { UUID.randomUUID().toString() }.doc
        host.document = BoardDocumentOps.setEnd(host.document,id,"blank")
        val (controller,parent) = setup(host)
        val view = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<BoardChromeView>().first { it.sceneIdentity?.boardId == id }
        view.host.hoverLoop(true,null)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(mapOf(id to RegionDocumentOps.BLANK_PREVIEW),host.previews.last())
        controller.stop()
        val count = host.previews.size
        controller.documentChanged(host.document)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(count,host.previews.size)
        assertTrue(host.previews.last().isEmpty())
    }
    @Test fun stableFrameDropAdjustsOriginalInsertionGap() {
        assertEquals(listOf("b","c","a"),BoardRuntimeController.reordered(listOf("a","b","c"),"a",3))
        assertEquals(listOf("c","a","b"),BoardRuntimeController.reordered(listOf("a","b","c"),"c",0))
        assertEquals(listOf("a","b","c"),BoardRuntimeController.reordered(listOf("a","b","c"),"b",2))
    }
    @Test fun resizeHandlesKeepOppositeEdgeAndNeverInvert() {
        assertEquals(RectPx(5,7,25,33),BoardRuntimeController.resized(RectPx(10,20,20,20),0,-5,-13))
        assertEquals(RectPx(29,39,1,1),BoardRuntimeController.resized(RectPx(10,20,20,20),0,100,100))
        assertEquals(RectPx(10,20,24,20),BoardRuntimeController.resized(RectPx(10,20,20,20),3,4,90))
    }
}
