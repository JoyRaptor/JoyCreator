package cc.joycreator.joybrush.core.paper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/**
 * The owner's paper picks (12-05): a flag per paper (keep, maybe a pack, don't like) kept as a small hand-editable JSON
 * file in his Joy Creator folder, so it survives reinstalls and can be pulled off the phone to remove papers later.
 */
class PaperFlagsTest {
    @Test fun aFlagIsSetReadReplacedAndClearedById() {
        var f = PaperFlags.EMPTY
        assertNull(f.flagOf("eval_linen_1"))
        f = f.set("eval_linen_1", "Linen canvas 1", PaperFlag.KEEP, "2026-12-05")
        assertEquals(PaperFlag.KEEP, f.flagOf("eval_linen_1"))
        f = f.set("eval_linen_1", "Linen canvas 1", PaperFlag.CUT, "2026-12-06")
        assertEquals(PaperFlag.CUT, f.flagOf("eval_linen_1"))
        assertEquals(1, f.entries.size, "one line per paper, never two")
        assertEquals("2026-12-06", f.entries.single().date)
        f = f.set("eval_linen_1", "Linen canvas 1", null, "2026-12-06")
        assertNull(f.flagOf("eval_linen_1"))
        assertTrue(f.entries.isEmpty(), "clearing a flag removes its line")
    }

    @Test fun oneTapCyclesNoneKeepPackCutNone() {
        assertEquals(PaperFlag.KEEP, PaperFlag.after(null))
        assertEquals(PaperFlag.PACK, PaperFlag.after(PaperFlag.KEEP))
        assertEquals(PaperFlag.CUT, PaperFlag.after(PaperFlag.PACK))
        assertNull(PaperFlag.after(PaperFlag.CUT))
    }

    @Test fun theFileRoundTripsWithReadableWords() {
        val f = PaperFlags.EMPTY
            .set("eval_silk_2", "Silk 2", PaperFlag.CUT, "2026-12-05")
            .set("eval_linen_1", "Linen canvas 1", PaperFlag.KEEP, "2026-12-05")
            .set("eval_papyrus_3", "Papyrus 3", PaperFlag.PACK, "2026-12-04")
        val text = f.toJson()
        assertTrue("\"flag\": \"keep\"" in text, text)
        assertTrue("\"flag\": \"maybe pack\"" in text, text)
        assertTrue("\"flag\": \"don't like\"" in text, text)
        assertTrue("\"name\": \"Linen canvas 1\"" in text, text)
        assertTrue(text.lines().size > 6, "pretty printed, so it can be read and edited by hand")
        val back = assertNotNull(PaperFlags.parseOrNull(text))
        assertEquals(f.entries.toSet(), back.entries.toSet())
        // Grouped keep, maybe pack, don't like: the file reads as a list of decisions.
        assertEquals(listOf("eval_linen_1", "eval_papyrus_3", "eval_silk_2"), back.entries.map { it.id })
    }

    @Test fun aHandEditedFileIsReadLeniently() {
        val text = """
            {
              "papers": [
                { "id": "a", "name": "A", "flag": "Keep", "date": "2026-12-05", "note": "lovely" },
                { "id": "b", "name": "B", "flag": "dont like" },
                { "id": "c", "name": "C", "flag": "DON'T LIKE", "date": "" },
                { "id": "d", "name": "D", "flag": "maybe pack" },
                { "id": "e", "name": "E", "flag": "pack" },
                { "id": "f", "name": "F", "flag": "cut" }
              ]
            }
        """.trimIndent()
        val f = assertNotNull(PaperFlags.parseOrNull(text))
        assertEquals(PaperFlag.KEEP, f.flagOf("a"))
        assertEquals(PaperFlag.CUT, f.flagOf("b"))
        assertEquals(PaperFlag.CUT, f.flagOf("c"))
        assertEquals(PaperFlag.PACK, f.flagOf("d"))
        assertEquals(PaperFlag.PACK, f.flagOf("e"))
        assertEquals(PaperFlag.CUT, f.flagOf("f"))
    }

    @Test fun aWordTheAppDoesNotKnowIsKeptNotLost() {
        val f = assertNotNull(PaperFlags.parseOrNull("""{"papers":[{"id":"a","name":"A","flag":"ask my wife"}]}"""))
        assertNull(f.flagOf("a"))
        val saved = f.set("b", "B", PaperFlag.KEEP, "2026-12-05").toJson()
        assertTrue("ask my wife" in saved, "his own word survives the next save")
    }

    @Test fun anUnreadableFileIsReportedNotTreatedAsEmpty() {
        assertNull(PaperFlags.parseOrNull("{ papers: [ oops"))
        assertNull(PaperFlags.parseOrNull("[1, 2]"))
        assertNotNull(PaperFlags.parseOrNull("{}"))
        assertTrue(PaperFlags.parseOrNull("{}")!!.entries.isEmpty())
    }

    @Test fun theSharedTextListsEachGroupWithNamesAndIds() {
        val text = PaperFlags.EMPTY
            .set("eval_silk_2", "Silk 2", PaperFlag.CUT, "2026-12-05")
            .set("eval_linen_1", "Linen canvas 1", PaperFlag.KEEP, "2026-12-05")
            .set("eval_papyrus_3", "Papyrus 3", PaperFlag.PACK, "2026-12-05")
            .shareText("2026-12-05")
        assertTrue(text.startsWith("My paper picks"), text)
        val keep = text.indexOf("Keep (1)"); val pack = text.indexOf("Maybe a pack (1)"); val cut = text.indexOf("Don't like (1)")
        assertTrue(keep in 0 until pack && pack < cut, text)
        assertTrue("Linen canvas 1 (eval_linen_1)" in text, text)
        assertTrue("Silk 2 (eval_silk_2)" in text, text)
        assertFalse("ask" in PaperFlags.EMPTY.shareText("2026-12-05"))
        assertTrue("No papers flagged yet" in PaperFlags.EMPTY.shareText("2026-12-05"))
    }
}
