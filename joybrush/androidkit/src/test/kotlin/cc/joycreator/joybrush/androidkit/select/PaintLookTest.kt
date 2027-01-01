package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.ColourPick
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** DAY-13: the paint is looked at beside the drawing thread, which reads a few tiles at a time and is free in between. */
class PaintLookTest {
    private val drawing = Executors.newSingleThreadExecutor()
    private val side = 8
    private val page = RectPx(0, 0, side * Tiles.SIZE, side * Tiles.SIZE)
    private val gone = AtomicBoolean()
    private val reads = ArrayList<Long>()
    private val turns = AtomicInteger()
    /** What the clock says; every read takes [cost]. */
    private var clock = 0L
    private var cost = 2_000_000L
    private var longest = 0L

    @After fun stop() { drawing.shutdownNow() }

    /** Blue all over, with one yellow line from top to bottom at 1000..1002. */
    private fun paint(key: Long) = ByteArray(Tiles.SIZE * Tiles.SIZE * 4).also { t ->
        for (i in 0 until Tiles.SIZE * Tiles.SIZE) {
            val line = Tiles.tx(key) * Tiles.SIZE + i % Tiles.SIZE in 1000..1002
            t[i * 4] = if (line) -1 else 0; t[i * 4 + 1] = if (line) -1 else 90; t[i * 4 + 2] = if (line) 0 else -1; t[i * 4 + 3] = -1
        }
    }

    private val all = (0 until side * side).map { Tiles.key(it % side, it / side) }

    private fun look(keys: List<Long> = all, inFrame: Boolean = true, due: () -> Boolean = { false }, onRead: (Int) -> Unit = {}) = PaintLook(keys, gone::get, { work ->
        drawing.execute { turns.incrementAndGet(); val from = clock; work(inFrame); longest = maxOf(longest, clock - from) }
    }, { key -> reads += key; clock += cost; onRead(reads.size); paint(key) }, due, { clock })

    @Test fun theAnswerIsTheSameAsWithoutThePauses() {
        for (x in listOf(20f, 1001.5f, 1500f)) {
            val look = look()
            assertEquals(ColourPick.loop(page, x, 700f, .1f) { paint(it) }, ColourPick.loop(page, x, 700f, .1f) { look.tile(it) })
        }
    }

    @Test fun theDrawingThreadReadsAFewAtATimeAndEachOnce() {
        val look = look()
        ColourPick.loop(page, 20f, 700f, .1f) { look.tile(it) }
        drawing.submit {}.get()
        assertEquals("no tile twice", reads.size, reads.toSet().size)
        assertTrue("one turn lasted ${longest / 1_000_000} ms", longest <= PaintLook.TURN_NS + cost)
        assertTrue("${turns.get()} turns", turns.get() >= reads.size / 4)
    }

    /** No picture is due: many tiles for the price of one turn, and still never long enough to be felt. */
    @Test fun besideTheFramesATurnReadsMore() {
        cost = 5_000_000L
        val look = look(inFrame = false)
        ColourPick.loop(page, 20f, 700f, .1f) { look.tile(it) }
        drawing.submit {}.get()
        assertEquals("no tile twice", reads.size, reads.toSet().size)
        assertTrue("one turn lasted ${longest / 1_000_000} ms", longest in PaintLook.ALONE_NS..PaintLook.ALONE_NS + cost)
    }

    /** The pen came down in the middle of a turn: it waits for one tile, not for the turn. */
    @Test fun aPictureThatIsDueEndsTheTurnAfterTheTileBegun() {
        val look = look(inFrame = false, due = { true })
        ColourPick.loop(page, 20f, 700f, .1f) { look.tile(it) }
        drawing.submit {}.get()
        assertEquals("one tile a turn", cost, longest)
    }

    /** It was asked for while it was being read ahead: read again, it cost the drawing thread twice and the look a place. */
    @Test(timeout = 10_000) fun aTileAskedForWhileItIsReadIsReadOnce() {
        val begun = CountDownLatch(1)
        val look = look { if (it == 2) { begun.countDown(); Thread.sleep(300) } }
        look.tile(all[0])
        begun.await()
        val busy = reads[1]
        look.tile(busy)
        for (key in all) if (key != busy) look.tile(key)
        drawing.submit {}.get()
        assertEquals("reads of the tile", 1, reads.count { it == busy })
    }

    @Test fun aThinLineDoesNotReadTheWholePage() {
        val look = look()
        ColourPick.loop(page, 1001.5f, 20f, .1f) { look.tile(it) }
        drawing.submit {}.get()
        assertTrue("${reads.size} tiles read for a line through $side", reads.size <= 3 * side + PaintLook.AHEAD)
    }

    @Test fun aTileThatIsNotThereIsNeverAskedFor() {
        val look = look(all.filter { Tiles.tx(it) != 1 })
        assertNull(look.tile(Tiles.key(1, 3)))
        drawing.submit {}.get()
        assertEquals(emptyList<Long>(), reads)
    }

    @Test(timeout = 10_000) fun paintThatChangedEndsTheLook() {
        val look = look { if (it == 5) gone.set(true) }
        try { ColourPick.loop(page, 20f, 700f, .1f) { look.tile(it) }; fail("the look went on") } catch (_: PaintLook.Dropped) {}
        drawing.submit {}.get()
        assertTrue("${reads.size} tiles read", reads.size <= 6)
    }

    /** The app left: the drawing thread has stopped and answers nothing. */
    @Test(timeout = 10_000) fun aDrawingThreadThatStoppedDoesNotHoldTheLook() {
        val look = PaintLook(all, gone::get, {}, { paint(it) })
        Thread { Thread.sleep(300); gone.set(true) }.start()
        try { look.tile(all[0]); fail("a tile nobody read") } catch (_: PaintLook.Dropped) {}
    }

    @Test(timeout = 10_000) fun aFailedReadIsSaidToTheLooker() {
        val look = PaintLook(all, gone::get, { work -> drawing.execute { work(true) } }, { throw IllegalStateException("no graphics") })
        try { look.tile(all[0]); fail("a tile that could not be read") } catch (e: IllegalStateException) { assertEquals("no graphics", e.message) }
    }
}
