package cc.joycreator.joybrush.androidkit.gl

import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.paint.UndoLog
import kotlin.test.*

class GlRegionStateTest {
    private var serial=0
    private fun ids()="id-${++serial}"
    private fun doc():JbDocument {
        val base=DocOps.newDocument("doc","Art",256,256,::ids)
        return RegionDocumentOps.create(base,"Loop",RectPx(17,23,100,90),::ids).doc
    }
    @Test fun undoAddressesPhysicalCelsIndependentlyAndRetainsInactiveFrames() {
        val doc=doc();val layer=doc.layers.single();val e=GlPaintEngine();e.addLayer(layer.id);e.setBoardDocument(doc)
        val shared=layer.sharedCelId!!;val current=layer.regions.single().frameCel.values.single()
        e.undo.push(UndoLog.Step(listOf(UndoLog.TileChange(layer.id,0,null,41,shared),UndoLog.TileChange(layer.id,0,null,42,current))))
        assertTrue(e.undoStep());assertTrue(e.celTileKeys(layer.id,shared).isEmpty())
        assertTrue(e.redoStep());assertEquals(listOf(0L),e.celTileKeys(layer.id,shared));assertEquals(listOf(0L),e.celTileKeys(layer.id,current))
        assertEquals(2,e.heldTextureNames())
        val blank=RegionDocumentOps.addFrame(doc,doc.boards.last().id,NewFrame.BLANK,::ids).doc
        e.setBoardDocument(blank)
        assertEquals(listOf(0L),e.celTileKeys(layer.id,current))
        assertTrue(e.celTileKeys(layer.id,blank.layers.single().cels.last().id).isEmpty())
        assertEquals(2,e.heldTextureNames())
    }
    @Test fun metadataUndoRestoresEachBoardsSavedFrameWithoutTextureAllocation() {
        val first=doc();val next=RegionDocumentOps.addFrame(first,first.boards.last().id,NewFrame.BLANK,::ids).doc
        val layer=first.layers.single();val e=GlPaintEngine();e.addLayer(layer.id);e.setBoardDocument(next)
        e.undo.push(UndoLog.Step(emptyList(),documentBefore=first,documentAfter=next))
        assertTrue(e.undoStep());assertEquals(first,e.boardDocument)
        assertTrue(e.redoStep());assertEquals(next,e.boardDocument);assertEquals(0,e.heldTextureNames())
    }

    @Test fun deletingLayerAndUndoingRetainsSharedAndInactiveFrameTextures() {
        val first=doc(); val layer=first.layers.single()
        val current=layer.regions.single().frameCel.values.single()
        val next=RegionDocumentOps.addFrame(first,first.boards.last().id,NewFrame.BLANK,::ids).doc
        val inactive=next.layers.single().regions.single().frameCel.values.last()
        val e=GlPaintEngine();e.addLayer(layer.id);e.setBoardDocument(next)
        e.undo.push(UndoLog.Step(listOf(UndoLog.TileChange(layer.id,0,null,41,layer.sharedCelId),
            UndoLog.TileChange(layer.id,0,null,42,current),UndoLog.TileChange(layer.id,0,null,43,inactive))))
        assertTrue(e.undoStep());assertTrue(e.redoStep())
        val before=e.stack(layer.id);val after=before.add("other")
        e.pushStackStep(before,after)
        val removal=after.delete(layer.id)!!
        e.deleteLayerStep(layer.id,after,removal)
        assertEquals(listOf("other"),e.boardDocument!!.layers.map{it.id})
        assertTrue(e.undoStep())
        assertEquals(listOf(0L),e.celTileKeys(layer.id,current))
        assertEquals(listOf(0L),e.celTileKeys(layer.id,inactive))
        assertEquals(listOf(0L),e.celTileKeys(layer.id,layer.sharedCelId!!))
        assertEquals(3,e.heldTextureNames())
        assertTrue(e.redoStep());assertEquals(listOf("other"),e.boardDocument!!.layers.map{it.id})
        assertTrue(e.undoStep());assertEquals(3,e.heldTextureNames())
    }

    @Test fun newAndDuplicatedLayerFrameIdentitiesSurviveUndoRedo() {
        val doc=doc();val layer=doc.layers.single();val e=GlPaintEngine()
        e.addLayer(layer.id);e.setBoardDocument(doc)
        val before=e.stack(layer.id);val added=before.add("other")
        e.pushStackStep(before,added)
        val addedDoc=e.boardDocument!!
        assertTrue(addedDoc.layers.last().regions.single().frameCel.isNotEmpty())
        assertTrue(e.undoStep());assertEquals(doc,e.boardDocument)
        assertTrue(e.redoStep());assertEquals(addedDoc,e.boardDocument)
        val after=added.duplicate(layer.id,"copy")!!
        e.duplicateLayerStep(layer.id,"copy",added,after)
        val duplicated=e.boardDocument!!
        val clone=duplicated.layers.first{it.id=="copy"}
        assertEquals(layer.regions.map{it.boardId},clone.regions.map{it.boardId})
        assertNotEquals(layer.sharedCelId,clone.sharedCelId)
        assertTrue(e.undoStep());assertEquals(addedDoc,e.boardDocument)
        assertTrue(e.redoStep());assertEquals(duplicated,e.boardDocument)
    }

    @Test fun playbackNeverChangesSavedCursorOrHistoryAndRejectsForeignFramesAtomically() {
        val first = doc()
        val boardId = first.boards.last().id
        val next = RegionDocumentOps.addFrame(first, boardId, NewFrame.BLANK, ::ids).doc
        val board = next.boards.last()
        val e = GlPaintEngine()
        e.addLayer(next.layers.single().id); e.setBoardDocument(next)
        val preview = mapOf(boardId to board.frames.first().id)
        e.setFramePreviews(preview)
        assertEquals(preview, e.previewFrames)
        assertEquals(next, e.boardDocument)
        assertFalse(e.undo.canUndo); assertFalse(e.undo.canRedo)
        assertFailsWith<DocException> { e.setFramePreviews(mapOf(boardId to "foreign")) }
        assertEquals(preview, e.previewFrames)
        assertEquals(next, e.boardDocument)
        e.setFramePreviews(emptyMap())
        assertTrue(e.previewFrames.isEmpty())
        assertEquals(0, e.heldTextureNames())
    }

    @Test fun unrelatedUndoKeepsLaterNavigationAndStopsPlayback() {
        val first = doc(); val boardId = first.boards.last().id
        val before = RegionDocumentOps.addFrame(first, boardId, NewFrame.BLANK, ::ids).doc
        val after = BoardDocumentOps.rename(before, boardId, "Renamed")
        val selected = before.boards.last().frames.first().id
        val live = RegionDocumentOps.selectFrame(after, boardId, selected)
        val e = GlPaintEngine(); e.addLayer(before.layers.single().id); e.setBoardDocument(live)
        e.undo.push(UndoLog.Step(emptyList(), documentBefore = before, documentAfter = after))
        e.setFramePreviews(mapOf(boardId to before.boards.last().frames.last().id))
        assertTrue(e.undoStep())
        assertTrue(e.previewFrames.isEmpty())
        assertEquals(RegionDocumentOps.selectFrame(before, boardId, selected), e.boardDocument)
        assertTrue(e.redoStep())
        assertEquals(live, e.boardDocument)
    }

    @Test fun deletingPreviewedFrameDropsOnlyThatTransientOverride() {
        val first = doc(); val boardId = first.boards.last().id
        val next = RegionDocumentOps.addFrame(first, boardId, NewFrame.BLANK, ::ids).doc
        val board = next.boards.last()
        val e = GlPaintEngine(); e.addLayer(next.layers.single().id); e.setBoardDocument(next)
        e.setFramePreviews(mapOf(boardId to board.frames.first().id))
        val removed = RegionDocumentOps.deleteFrame(next, boardId, board.frames.first().id).doc
        e.setBoardDocument(removed)
        assertTrue(e.previewFrames.isEmpty())
        assertEquals(removed, e.boardDocument)
    }

    // Edge hunt 12-22: the screen works a layer change out from the stack it last heard of, and an Undo or a Merge still on
    // its way to the graphics thread has changed it by then. The stale snapshot used to be written over the engine's stack.
    @Test fun aLayerAddedBeforeAnUndoneDeleteIsHeardOfKeepsBoth() {
        val first=doc();val a=first.layers.single();val e=GlPaintEngine();e.addLayer(a.id);e.setBoardDocument(first)
        val one=e.stack(a.id);val two=one.add("b");e.pushStackStep(one,two)
        val b=e.boardDocument!!.layers.first{it.id=="b"}
        e.undo.push(UndoLog.Step(listOf(UndoLog.TileChange("b",0,null,77,b.sharedCelId))));assertTrue(e.undoStep());assertTrue(e.redoStep())
        val without=two.delete("b")!!;e.deleteLayerStep("b",two,without)
        assertTrue(e.undoStep())                                        // b is back; the screen has not heard yet
        e.pushStackStep(without,without.add("c"))                       // so its + starts from a stack with no b
        assertEquals(setOf(a.id,"b","c"),e.boardDocument!!.layers.map{it.id}.toSet())
        assertEquals(e.stack(null).layers.map{it.id},e.boardDocument!!.layers.map{it.id},"the drawing a save writes is the one on the screen")
        assertTrue(e.undoStep());assertEquals(listOf(a.id,"b"),e.stack(null).layers.map{it.id})
        assertEquals(listOf(0L),e.celTileKeys("b",b.sharedCelId!!))
    }

    @Test fun aLayerAddedBeforeADeleteIsHeardOfDoesNotBringAGhostBack() {
        val first=doc();val a=first.layers.single();val e=GlPaintEngine();e.addLayer(a.id);e.setBoardDocument(first)
        val one=e.stack(a.id);val two=one.add("b");e.pushStackStep(one,two)
        e.deleteLayerStep("b",two,two.delete("b")!!)
        e.pushStackStep(two,two.add("c"))
        assertEquals(listOf(a.id,"c"),e.stack(null).layers.map{it.id})
        assertTrue(e.undoStep());assertTrue(e.undoStep());assertEquals(listOf(a.id,"b"),e.stack(null).layers.map{it.id})
        assertEquals(e.stack(null).layers.map{it.id},e.boardDocument!!.layers.map{it.id})
    }

    @Test fun clearingAnAnimatedLayerThatHoldsALineEmptiesOnlyTheFrameOnShowAsWithoutOne() {
        val first=doc();val layer=first.layers.single()
        val next=RegionDocumentOps.addFrame(first,first.boards.last().id,NewFrame.BLANK,::ids).doc
        val frames=next.layers.single().regions.single().frameCel
        val shown=frames.getValue(next.boards.last().currentFrameId!!)
        val other=frames.values.first{it!=shown}
        val e=GlPaintEngine();e.addLayer(layer.id);e.setBoardDocument(next)
        e.undo.push(UndoLog.Step(listOf(UndoLog.TileChange(layer.id,0,null,42,shown),UndoLog.TileChange(layer.id,0,null,43,other))))
        assertTrue(e.undoStep());assertTrue(e.redoStep())
        val lines=GlPaintEngine::class.java.getDeclaredField("nativeLines").also{it.isAccessible=true}.get(e) as cc.joycreator.joybrush.androidkit.gl.lines.NativeLines
        fun plane(cel:String)=cc.joycreator.joybrush.androidkit.lines.LinePlane(layer.id,cel)
        lines.setSlab(plane(shown),2,0L,50,"normal");lines.setSlab(plane(other),2,0L,51,"normal")
        e.clearLayer(layer.id)
        assertTrue(e.celTileKeys(layer.id,shown).isEmpty(),"the frame on show is empty")
        assertFalse(lines.hasItems(plane(shown)),"its lines went too")
        assertEquals(listOf(0L),e.celTileKeys(layer.id,other),"the frame nobody saw keeps its paint")
        assertTrue(lines.hasItems(plane(other)),"and its lines")
    }
}
