package cc.joycreator.joybrush.android.timelapse

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** JB-TIMELAPSE: which pictures a time-lapse holds, after undo, a full store and a killed app; its timing and its one frame. */
class TimeLapseStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val plenty: () -> Long = { Long.MAX_VALUE }
    private fun dir() = File(tmp.root, "lapse")
    private fun store(most: Int = 400, bytes: Long = 1L shl 30, free: () -> Long = plenty) = TimeLapseStore(dir(), most, bytes, free)
    private fun TimeLapseStore.says() = shown().map { file(it).readText() }

    /** A drawing with an undo list as the canvas reports it, each change pictured. */
    private inner class Drawing(val s: TimeLapseStore) {
        val undo = ArrayList<Any>()
        val redo = ArrayList<Any>()
        fun change(what: String, pictured: Boolean = true) {
            undo += StringBuilder(what); redo.clear(); s.steps(undo, redo)
            if (pictured) assertTrue(s.add(what.toByteArray(), 0, 0, 10, 20, undo.last()))
        }
        fun undo() { redo += undo.removeAt(undo.lastIndex); s.steps(undo, redo) }
        fun redo() { undo += redo.removeAt(redo.lastIndex); s.steps(undo, redo) }
    }

    @Test fun undoneWorkLeavesAndRedoBringsItBack() {
        val d = Drawing(store())
        listOf("a", "b", "c").forEach { d.change(it) }
        assertTrue(d.s.showsNow())
        d.undo(); d.undo()
        assertEquals(listOf("a"), d.s.says())
        d.redo()
        assertEquals(listOf("a", "b"), d.s.says())
        d.change("new")
        assertEquals(listOf("a", "b", "new"), d.s.says())
        assertEquals("the undone one is off the disk", 3, dir().listFiles()!!.size)
    }

    @Test fun aStepWithoutAPictureOfItsOwnIsUndoneAlone() {
        val d = Drawing(store())
        d.change("a"); d.change("b", pictured = false); d.change("c")
        d.undo()
        assertEquals(listOf("a"), d.s.says())
        assertFalse("b has no picture, so the newest is not what the page is", d.s.showsNow())
    }

    @Test fun stepsLetGoForMemoryKeepTheirPictures() {
        val d = Drawing(store())
        listOf("a", "b", "c").forEach { d.change(it) }
        d.undo.removeAt(0); d.undo.removeAt(0); d.s.steps(d.undo, d.redo)
        d.undo()
        assertEquals(listOf("a", "b"), d.s.says())
    }

    @Test fun aStepThatGrewOrWasJoinedTakesItsPictureAlong() {
        val d = Drawing(store())
        listOf("a", "b", "c").forEach { d.change(it) }
        d.undo.removeAt(2); d.undo.removeAt(1); d.undo += StringBuilder("b and c")
        d.s.steps(d.undo, d.redo)
        assertEquals(3, d.s.says().size)
        d.undo()
        assertEquals(listOf("a"), d.s.says())
        d.redo()
        assertEquals(listOf("a", "b", "c"), d.s.says())
    }

    @Test fun aPictureOfAStepUndoneMeanwhileIsNotKept() {
        val s = store()
        val step = Any()
        s.steps(listOf(step), emptyList())
        s.steps(emptyList(), listOf(step))
        assertFalse(s.add("late".toByteArray(), 0, 0, 1, 1, step))
        assertTrue(s.shown().isEmpty())
    }

    @Test fun aFullStoreThinsOutAndStillGoesFromTheFirstToTheLast() {
        val d = Drawing(store(most = 40))
        for (i in 1..1000) d.change("$i", pictured = i % d.s.every == 0)
        val n = d.s.says().map { it.toInt() }
        assertTrue("$n", n.size in 15..40)
        assertEquals(1, n.first())
        assertTrue("$n", n.last() > 1000 - 2 * d.s.every)
        assertTrue("no hole: $n", n.zipWithNext().all { (a, b) -> b - a in 1..2 * d.s.every })
        assertEquals("the same again after opening", d.s.every, store(most = 40).every)
    }

    /** Each picture comes after a second quick stroke was heard of: the first mark is kept, and is the left end. */
    @Test fun twoQuickStrokesAtTheVeryBeginningKeepTheFirstMark() {
        val home = File(dir(), "drawing")
        val all = TimeLapseStores { TimeLapseStore(it, free = { Long.MAX_VALUE }) }
        val one = Any(); val two = Any()
        all.steps(home, listOf(one), emptyList())
        all.steps(home, listOf(one, two), emptyList())
        assertTrue("the first mark", all.of(home, File(home, "b")).add("1".toByteArray(), 0, 0, 9, 9, one))
        assertTrue("the second", all.of(home, File(home, "b")).add("2".toByteArray(), 0, 0, 9, 9, two))
        assertEquals(listOf("1", "2"), all.of(home, File(home, "b")).says())
        all.steps(home, listOf(one), listOf(two))
        assertEquals("undone", listOf("1"), all.of(home, File(home, "b")).says())
    }

    /** Asked for after the first stroke, drawn after the second: it shows both, and is kept. */
    @Test fun aFirstPictureThatCameOneStrokeLateIsKept() {
        val home = File(dir(), "drawing")
        val all = TimeLapseStores { TimeLapseStore(it, free = { Long.MAX_VALUE }) }
        val one = Any(); val two = Any()
        all.steps(home, listOf(one), emptyList())
        all.steps(home, listOf(one, two), emptyList())
        assertTrue(all.of(home, File(home, "b")).add("12".toByteArray(), 0, 0, 9, 9, two))
    }

    @Test fun overThirtyVisitsTheFirstPictureAndTheNewestAlwaysStay() {
        var done = 0
        var thinned = 0
        repeat(30) {
            val d = Drawing(store(most = 40))   // all it knows is on the disk
            val before = d.s.every
            repeat(37) {
                done++
                val pictured = done % d.s.every == 0 || done == 1
                d.change("$done", pictured)
                val n = d.s.says().map { it.toInt() }
                assertEquals("after $done", 1, n.first())
                if (pictured) assertEquals("the newest", done, n.last())
                assertEquals("in order, none twice", n.distinct().sorted(), n)
                assertTrue("after $done", n.size <= 40)
            }
            if (d.s.every > before) thinned++
        }
        val n = store(most = 40).says().map { it.toInt() }
        assertTrue("thinned in several visits: $thinned", thinned >= 4)
        assertTrue("no hole: $n", n.zipWithNext().all { (a, b) -> b - a in 1..2 * store(most = 40).every })
    }

    @Test fun itsBytesAreCappedToo() {
        val s = store(bytes = 1000)
        for (i in 1..50) s.add(ByteArray(100) { 1 }, 0, 0, 1, 1, null)
        assertTrue(s.bytes() <= 1000)
        assertEquals(s.bytes(), dir().listFiles()!!.filter { it.name.endsWith(".jpg") }.sumOf { it.length() })
    }

    @Test fun afterTheAppWasKilledOnlyWholePicturesOfWhatWasNotUndoneAreThere() {
        val d = Drawing(store())
        listOf("a", "b", "c").forEach { d.change(it) }
        d.undo()
        File(dir(), "00000009_0_0_10_20.jpg.half").writeText("ha")
        File(dir(), "00000010_0_0_10_20.jpg").writeText("")
        val again = store()
        assertEquals(listOf("a", "b"), again.says())
        assertEquals(2, dir().listFiles()!!.size)
        val later = Drawing(again)
        later.change("d")
        assertEquals(listOf("a", "b", "d"), again.says())
        later.undo()
        assertEquals("earlier visits cannot be undone", listOf("a", "b"), again.says())
    }

    @Test fun aNearlyFullPhoneKeepsNoPictures() {
        assertFalse(store(free = { TimeLapseStore.LEAST_FREE - 1 }).add(byteArrayOf(1), 0, 0, 1, 1, null))
        assertFalse(dir().exists())
    }

    @Test fun whatIsClearedFromTheTrashGoesAndTheRestStays() {
        fun lapse(name: String, note: String?) = File(tmp.root, name).apply { mkdirs(); if (note != null) File(this, "trashed").writeText(note) }
        val gone = lapse("one", "5\nCat (2).joybrush"); val other = lapse("two", "5\nCat.joybrush"); val open = lapse("three", null)
        TimeLapses.sweep(tmp.root) { _, name -> name in listOf("Cat (2).joybrush") }
        assertFalse(gone.exists()); assertTrue(other.exists()); assertTrue(open.exists())
    }

    @Test fun aPictureWaitsForARestButNotForEver() {
        val r = TimeLapseRhythm()
        assertNull(r.wait(0, 1))
        r.changed(0)
        assertEquals("the very first mark at once", 0L, r.wait(0, 1))
        r.taken(1)
        r.changed(0)
        assertEquals(700L, r.wait(0, 1))
        for (i in 2..9) r.changed(i * 500L)
        assertEquals(700L, r.wait(4500, 1))
        r.changed(5000)
        assertEquals("the tenth stroke without a rest", 0L, r.wait(5000, 1))
        r.taken(10)
        assertNull(r.wait(6000, 1))
        r.changed(6000)
        assertEquals(0L, r.wait(21_000, 1))
        assertNull("one in four is kept", r.wait(21_000, 4))
    }

    @Test fun aPageThatChangesItsSizeStaysWhereItsPaintIs() {
        val f = TimeLapseFrame(listOf(intArrayOf(0, 0, 100, 200), intArrayOf(25, 50, 50, 100), intArrayOf(525, 50, 50, 100)))
        assertEquals(listOf(100, 200), listOf(f.w, f.h))
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), f.place(0), 1e-6f)
        assertArrayEquals(floatArrayOf(.25f, .25f, .75f, .75f), f.place(1), 1e-6f)
        assertArrayEquals("a board moved as a whole is no change", f.place(1), f.place(2), 1e-6f)
    }

    @Test fun filmsLastAsLongAsTheySay() {
        for (n in listOf(1, 2, 7, 400, 2000)) for (s in listOf(15, 30)) {
            val p = TimeLapseFilm.plan(n, s)
            assertEquals(s * 30, p.sumOf { it[1] })
            assertEquals(0, p.first()[0]); assertEquals(n - 1, p.last()[0]); assertTrue(p.last()[1] >= 45)
        }
        for (s in listOf(15, 30)) for (n in 1..60) assertEquals("$n pictures in $s s", TimeLapseFilm.moves(n, s),
            TimeLapseFilm.plan(n, s).dropLast(1).all { it[1] <= 30 } && TimeLapseFilm.plan(n, s).last()[1] <= 30 + 45)
        assertEquals((0 until 400).toList(), TimeLapseFilm.plan(400, null).map { it[0] })
    }
}
