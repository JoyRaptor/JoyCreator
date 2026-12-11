package cc.joycreator.joybrush.core.doc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DOC-1h (owner 12-10): a JoyBrush document board. A Markdown or text page shown under the layers inside a board; a finger
 * scrolls it (web-page scroll chaining, pick D1); Lock (the board's own lock) keeps it put and scrollable; Collapse shrinks it
 * to an icon. Saved in document.json from version 15; an older file is untouched; an older build refuses the kind by name.
 */
class DocumentBoardTest {
    private var n = 0
    private fun ids(): () -> String = { "id${n++}" }
    private fun fresh() = DocOps.newDocument("doc", "Test", 800, 600, ids())
    private val rect = RectPx(100, 50, 300, 400)

    private fun withDocBoard(): Pair<JbDocument, String> {
        val made = BoardDocumentOps.createDocument(fresh(), "Script", rect, "Documents/Script.md", "# Hello\n\nWords.", { "board-doc" })
        return made.doc to "board-doc"
    }

    @Test fun aDocumentBoardIsMadeLockedAtTheTopAndValid() {
        val (doc, id) = withDocBoard()
        val b = doc.boards.single { it.id == id }
        assertEquals(BoardKind.DOCUMENT, b.kind)
        assertEquals(rect, b.rect)
        assertTrue(b.locked, "starts locked: a finger scrolls it (owner's Lock)")
        assertEquals(BoardDoc("Documents/Script.md", "# Hello\n\nWords.", BoardDoc.DEFAULT_LOOK, 0f, false), b.doc)
        assertEquals(id, doc.activeBoardId)
        assertEquals(DOC_VERSION, doc.version)
        assertEquals(emptyList(), DocOps.validate(doc))
    }

    @Test fun itSavesAndReadsBackWithEverySetting() {
        var (doc, id) = withDocBoard()
        doc = BoardDocumentOps.setDocLook(doc, id, "paper")
        doc = BoardDocumentOps.setDocScroll(doc, id, 240f, 1000f)
        doc = BoardDocumentOps.setCollapsed(doc, id, true)
        val text = DocJson.encode(doc)
        assertTrue(text.contains("\"kind\": \"DOCUMENT\""), text)
        val back = DocJson.decode(text)
        assertEquals(doc, back)
        assertEquals(BoardDoc("Documents/Script.md", "# Hello\n\nWords.", "paper", 240f, true), back.boards.single { it.id == id }.doc)
    }

    @Test fun anOlderDrawingIsUnchanged_noPageKeyOnOtherBoards() {
        val old = fresh()
        val text = DocJson.encode(old)
        // The key, not the word: this drawing's own id is "doc".
        assertFalse(Regex("\"doc\"\\s*:").containsMatchIn(text), "a board without a page writes no doc key:\n$text")
        assertEquals(old, DocJson.decode(text))
        val v14 = text.replace("\"version\": $DOC_VERSION", "\"version\": 14")
        val back = DocJson.decode(v14)
        assertEquals(14, back.version)
        assertNull(back.boards.single().doc)
        assertEquals(emptyList(), DocOps.validate(back), "a v14 drawing with no document board is still valid")
    }

    @Test fun anOlderBuildRefusesTheKindByName() {
        // An older build's enum has no DOCUMENT. The same refusal path a build takes for any unknown kind (R3): decode throws,
        // it never reads the board as CANVAS and writes it back.
        val (doc, _) = withDocBoard()
        val unknown = DocJson.encode(doc).replace("\"kind\": \"DOCUMENT\"", "\"kind\": \"DOCUMENT_FROM_THE_FUTURE\"")
        assertFailsWith<DocException> { DocJson.decode(unknown) }
        // And a version 15 file reads as "from a newer Joy Brush" to a build whose DOC_VERSION is 14.
        assertEquals(15, DOCUMENT_BOARD_DOC_VERSION)
        assertTrue(DOC_VERSION >= DOCUMENT_BOARD_DOC_VERSION)
    }

    @Test fun validationNamesAMissingOrMisplacedPage() {
        val (doc, id) = withDocBoard()
        val noPage = doc.copy(boards = doc.boards.map { if (it.id == id) it.copy(doc = null) else it })
        assertTrue(DocOps.validate(noPage).any { "has no page" in it }, DocOps.validate(noPage).toString())
        val onCanvas = doc.copy(boards = doc.boards.map { if (it.kind == BoardKind.CANVAS) it.copy(doc = BoardDoc()) else it })
        assertTrue(DocOps.validate(onCanvas).any { "cannot carry a page" in it }, DocOps.validate(onCanvas).toString())
        val badScroll = doc.copy(boards = doc.boards.map { if (it.id == id) it.copy(doc = it.doc!!.copy(scroll = Float.NaN)) else it })
        assertTrue(DocOps.validate(badScroll).any { "scrolled to" in it })
        val tooOld = doc.copy(version = 14)
        assertTrue(DocOps.validate(tooOld).any { "need document version 15" in it }, DocOps.validate(tooOld).toString())
    }

    @Test fun lockIsTheBoardsLock_unlockedItMovesLockedItRefuses() {
        val (doc, id) = withDocBoard()
        assertFailsWith<DocException> { BoardDocumentOps.move(doc, id, 10, 10) }
        val open = BoardDocumentOps.setLocked(doc, id, false)
        val moved = BoardDocumentOps.move(open, id, 10, 10)
        assertEquals(RectPx(10, 10, 300, 400), moved.boards.single { it.id == id }.rect)
    }

    @Test fun scrollIsKeptOnThePage() {
        val (doc, id) = withDocBoard()
        fun scroll(d: JbDocument) = d.boards.single { it.id == id }.doc!!.scroll
        assertEquals(0f, scroll(BoardDocumentOps.setDocScroll(doc, id, -50f, 500f)))
        assertEquals(500f, scroll(BoardDocumentOps.setDocScroll(doc, id, 900f, 500f)))
        assertEquals(0f, scroll(BoardDocumentOps.setDocScroll(doc, id, 30f, 0f)), "a page shorter than the board never scrolls")
        assertEquals(0f, scroll(BoardDocumentOps.setDocScroll(doc, id, Float.NaN, 500f)))
    }

    @Test fun anotherFileStartsAtTheTop_theSameFileKeepsItsPlace() {
        var (doc, id) = withDocBoard()
        doc = BoardDocumentOps.setDocScroll(doc, id, 120f, 1000f)
        val reread = BoardDocumentOps.setDocFile(doc, id, "Documents/Script.md", "# Hello again")
        assertEquals(120f, reread.boards.single { it.id == id }.doc!!.scroll)
        assertEquals("# Hello again", reread.boards.single { it.id == id }.doc!!.text)
        val other = BoardDocumentOps.setDocFile(doc, id, "Documents/Other.md", "Other")
        assertEquals(BoardDoc("Documents/Other.md", "Other", BoardDoc.DEFAULT_LOOK, 0f, false), other.boards.single { it.id == id }.doc)
    }

    @Test fun onlyADocumentBoardTakesPageSettings() {
        val (doc, _) = withDocBoard()
        val canvas = doc.boards.first { it.kind == BoardKind.CANVAS }.id
        assertFailsWith<DocException> { BoardDocumentOps.setCollapsed(doc, canvas, true) }
        assertFailsWith<DocException> { BoardDocumentOps.setDocScroll(doc, canvas, 10f, 100f) }
    }

    @Test fun blankLookReadsAsCleanDark() {
        val (doc, id) = withDocBoard()
        assertEquals(BoardDoc.DEFAULT_LOOK, BoardDocumentOps.setDocLook(doc, id, " ").boards.single { it.id == id }.doc!!.look)
        assertEquals("clean-dark", BoardDoc.DEFAULT_LOOK)
    }

    // ---- web-page scroll chaining (owner D1) ----

    @Test fun aVerticalDragScrollsTheDocumentFirst() {
        // finger up 100 screen px at 2 page px per screen px: 200 page px further down, nothing left for the page
        val r = DocBoardScroll.chain(scroll = 100f, max = 1000f, dx = 0f, dy = -100f, pagePxPerScreenPx = 2f)
        assertEquals(300f, r.scroll)
        assertEquals(0f, r.pageDy)
    }

    @Test fun atTheEndTheRestGoesToThePage() {
        // 40 page px of document left: 20 screen px used, the other 80 pan the page
        val r = DocBoardScroll.chain(scroll = 960f, max = 1000f, dx = 0f, dy = -100f, pagePxPerScreenPx = 2f)
        assertEquals(1000f, r.scroll)
        assertEquals(-80f, r.pageDy, 1e-4f)
        // and at the top, dragging down pans the page whole
        val top = DocBoardScroll.chain(scroll = 0f, max = 1000f, dx = 0f, dy = 60f, pagePxPerScreenPx = 2f)
        assertEquals(0f, top.scroll)
        assertEquals(60f, top.pageDy)
    }

    @Test fun aSidewaysDragAlwaysPansThePage() {
        val r = DocBoardScroll.chain(scroll = 100f, max = 1000f, dx = 75f, dy = -10f, pagePxPerScreenPx = 1f)
        assertEquals(75f, r.pageDx)
        assertEquals(110f, r.scroll)
        assertEquals(0f, r.pageDy)
    }

    @Test fun aShortPageNeverScrolls_andBadNumbersAreSafe() {
        assertEquals(0f, DocBoardScroll.max(300f, 400f))
        assertEquals(500f, DocBoardScroll.max(900f, 400f))
        val r = DocBoardScroll.chain(scroll = 0f, max = 0f, dx = 0f, dy = -50f, pagePxPerScreenPx = 1f)
        assertEquals(0f, r.scroll); assertEquals(-50f, r.pageDy)
        val nan = DocBoardScroll.chain(scroll = 10f, max = 100f, dx = 0f, dy = -5f, pagePxPerScreenPx = Float.NaN)
        assertEquals(10f, nan.scroll); assertEquals(-5f, nan.pageDy)
    }
}
