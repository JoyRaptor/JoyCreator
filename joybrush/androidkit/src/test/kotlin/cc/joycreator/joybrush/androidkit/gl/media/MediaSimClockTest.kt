package cc.joycreator.joybrush.androidkit.gl.media

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * L2 (tasks/joybrush/ROADMAP.md): watercolour in the atlas can only be compared run against run (the park ledger probe's
 * roomy and squeezed runs, which prove T2/T3 of CODEX_REVIEW_WAVE3_20261101) when the water reads ONE clock a bench can fix.
 * 11-01 the probe's two identical roomy runs differed in 87 tiles: the water's wet age (MediaLayerEngine's job start) and the
 * atlas's water ledger (MediaAtlas.nowMs) read the wall clock, and a water measurement was taken whenever the GPU finished it.
 *
 * The pixels need the GPU, so the parity itself is the phone's (MediaAtlasLedgerProbe, `parityProved`). Here, on the host:
 * the seam keeps today's clock unless fixed, puts the old one back, and every clock read that steers the water goes
 * through it (the source, read as text: a new wall-clock read in those places makes the phone's control noisy again).
 */
class MediaSimClockTest {

    @Test fun unfixedItIsTodaysClockAndTheAppNeverWaits() {
        assertFalse(MediaSimClock.waitsForReadings)
        val before = System.nanoTime()
        val read = MediaSimClock.nanoTime()
        val after = System.nanoTime()
        assertTrue(read in before..after, "the system's monotonic clock, as before the seam")
    }

    @Test fun fixedItReadsTheBenchClockAndPutsTheOldOneBackHoweverItEnds() {
        var ms = 1_000L
        val seen = MediaSimClock.fixed({ ms * 1_000_000L }) {
            assertTrue(MediaSimClock.waitsForReadings)
            val a = MediaSimClock.nanoTime(); ms += 16; val b = MediaSimClock.nanoTime()
            // Nested (a probe inside a fixed run): the inner clock, then the outer one again.
            assertEquals(7L, MediaSimClock.fixed({ 7L }) { MediaSimClock.nanoTime() })
            assertEquals(b, MediaSimClock.nanoTime())
            listOf(a, b)
        }
        assertEquals(listOf(1_000_000_000L, 1_016_000_000L), seen, "only the bench's frames move it")
        assertFalse(MediaSimClock.waitsForReadings)
        assertFailsWith<IllegalStateException> { MediaSimClock.fixed({ 1L }) { error("a run that throws") } }
        assertFalse(MediaSimClock.waitsForReadings, "a run that throws leaves today's clock")
        val t = System.nanoTime()
        assertTrue(MediaSimClock.nanoTime() >= t)
    }

    @Test fun everyClockTheWaterSteersByGoesThroughTheSeam() {
        val atlas = source("androidkit", "gl/media/MediaAtlas.kt")
        assertNoWallClock(atlas, "MediaAtlas (the water ledger's quiet times, what may leave)")
        assertTrue("MediaSimClock.nanoTime()" in member(atlas, "private fun nowMs()"), "the atlas's now is the seam's")

        val engine = source("androidkit", "gl/media/MediaLayerEngine.kt")
        val startJob = member(engine, "private fun startJob(")
        assertNoWallClock(startJob, "MediaLayerEngine.startJob (the wet age of a sliced job)")
        assertTrue("MediaSimClock.nanoTime()" in startJob, "the wet age reads the seam")
        assertTrue("MediaSimClock.waitsForReadings" in member(engine, "fun takeWaterActivity()"),
            "on a fixed clock a water measurement is waited for, not raced")

        // The canvas steers by the frame time it is given (the budget, the quiet watch); it reads the wall clock only to profile.
        assertNoWallClock(member(source("androidkit", "gl/media/MediaCanvas.kt"), "private fun frameInner("), "MediaCanvas.frameInner")
        // The pure parts take their times as arguments.
        assertNoWallClock(source("core", "media/MediaAtlasWater.kt"), "MediaAtlasWater")
        assertNoWallClock(source("core", "media/WaterJobBudget.kt"), "WaterJobBudget")

        val probe = source("androidkit", "gl/media/MediaAtlasLedgerProbe.kt")
        assertTrue("MediaSimClock.fixed(" in probe && "\"parityProved\"" in probe, "the phone half runs on the fixed clock and says whether parity was proved")
    }

    private fun assertNoWallClock(text: String, where: String) {
        for (clock in listOf("System.nanoTime", "System.currentTimeMillis", "SystemClock.", "TimeSource", "Clock.System"))
            assertFalse(clock in text, "$where reads $clock: route it through MediaSimClock, or the atlas's watercolour cannot be compared run to run")
    }

    /** From [header] to the next member at the class's indent. */
    private fun member(text: String, header: String): String {
        val start = text.indexOf(header)
        assertTrue(start >= 0, "missing: $header")
        val next = Regex("\r?\n    (/\\*\\*|@|fun |private |internal |override |val |var )").find(text, start + header.length)
        return text.substring(start, next?.range?.first ?: text.length)
    }

    /** A main source file of [module] (androidkit or core), found from the test's working folder (the module, as Gradle runs it). */
    private fun source(module: String, rel: String): String {
        val tail = if (module == "core") "core/src/commonMain/kotlin/cc/joycreator/joybrush/core/$rel"
            else "androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/$rel"
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (c in listOf(File(dir, tail), File(dir, "joybrush/$tail"))) if (c.isFile) return c.readText()
            dir = dir.parentFile
        }
        error("source not found: $tail from ${System.getProperty("user.dir")}")
    }
}
