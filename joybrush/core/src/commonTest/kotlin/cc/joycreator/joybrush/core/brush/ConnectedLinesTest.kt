package cc.joycreator.joybrush.core.brush

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.DabPlacer
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.*

/**
 * Connected lines (brush version 19, [ConnectSpec]). The first two tests are the fail-first pair: the
 * first fails if links leak into any brush that did not ask for them (or `placer()` drifts from the
 * hand-built placer every caller used before), the second fails if the field does nothing.
 */
class ConnectedLinesTest {
    private val modes = UnibrushModes.presets().associateBy { it.id.removePrefix("unibrush.") }

    /** Four passes back and forth over the same band, each a wave, so the stroke curves and crosses itself. */
    private val stroke: List<PenSample> = buildList {
        var t = 0.0
        for (pass in 0 until 4) for (i in 0..24) {
            val u = i / 24f
            val x = 20f + (if (pass % 2 == 0) u else 1f - u) * 90f
            val y = 40f + pass * 5f + 9f * sin(u * 2f * PI.toFloat() + pass)
            add(PenSample(x, y, t, pressure = .25f + .7f * u, tilt = .5f, azimuth = 1f + pass * .3f))
            t += 7.0
        }
    }

    /** Hand-made brushes beside the built-ins: jitter on every channel the dabber draws for, and a plain pen. */
    private val handMade = listOf(
        BrushPreset(id = "jitter", name = "Jitter", size = Param(14f, listOf(InputCurve(BrushInput.pressure,
            listOf(listOf(0f, .3f), listOf(1f, 1f))))), sizeJitter = .4f, angleJitter = 30f, spacing = .08f),
        BrushPreset(id = "pen", name = "Pen", size = Param(4f), version = 1),
    )

    private fun masks(images: List<String>) = images.map { assertNotNull(UnibrushModes.imageMask(it), it) }

    /** One prepared tip set per brush and seed, shared by every dabber, as the engine shares it: dabs hold the set itself. */
    private val prepared = HashMap<Pair<String, Long>, Pair<SampledTipSet?, DualMask?>>()

    private fun dabber(p: BrushPreset, seed: Long = SEED): BrushDabber {
        val (sampled, dual) = prepared.getOrPut(p.id to seed) {
            p.tip.sampled?.let { SampledTipSet(it.images, masks(it.images), it.coverage, it.invert) } to
                p.tip.dual?.let { d ->
                    DualTips.bake(d, seed, d.image?.sampledRecipe()?.let { SampledTipSet(it.images, masks(it.images), it.coverage, it.invert) })
                }
        }
        return BrushDabber(p, seed, StrokeColors(0xFF336699.toInt(), 0xFFFFCC00.toInt()), sampled, dual)
    }

    /** The placer every caller built by hand before `placer()` existed. */
    private fun plain(p: BrushPreset, seed: Long = SEED): List<Dab> {
        val d = dabber(p, seed)
        return DabPlacer(spacing = d.spacing, look = d::look).add(stroke)
    }

    private fun placed(p: BrushPreset, seed: Long = SEED): List<Dab> = dabber(p, seed).placer().add(stroke)

    /** True when [main] appears in [all] in order (the links sit between main dabs). */
    private fun isSubsequence(main: List<Dab>, all: List<Dab>): Boolean {
        var i = 0
        for (dab in all) if (i < main.size && dab == main[i]) i++
        return i == main.size
    }

    @Test fun everyBrushWithoutConnectPlacesExactlyTheDabsItPlacedBefore() {
        val presets = UnibrushModes.presets().map { it.copy(connect = null) } + handMade
        assertTrue(presets.size >= 31)
        for (p in presets) {
            assertNull(p.connect)
            val before = plain(p)
            assertTrue(before.isNotEmpty(), p.id)
            assertEquals(before, placed(p), "${p.id}: placer() must be the old placer, dab for dab")
        }
        // The built-ins that never asked: untouched, not just their copies.
        for (p in UnibrushModes.presets().filter { it.connect == null }) assertEquals(plain(p), placed(p), p.id)
    }

    @Test fun aBrushThatAsksDrawsLinksAndKeepsEveryMainDabInPlace() {
        val asking = listOf(modes.getValue("webs"), modes.getValue("chrome"),
            modes.getValue("round").copy(connect = ConnectSpec()), handMade[0].copy(connect = ConnectSpec(density = 1f)))
        for (p in asking) {
            val main = plain(p)
            val all = placed(p)
            assertTrue(all.size > main.size, "${p.id}: connected lines drew no links (${all.size} vs ${main.size})")
            assertTrue(isSubsequence(main, all), "${p.id}: the main dabs changed or moved out of order")
            // Every extra dab is a link: no wider than the link width says, and no stronger than the flow says.
            val spec = p.connect!!
            val links = ArrayList(all).also { rest -> main.forEach { rest.remove(it) } }
            val widest = main.maxOf { it.radius }
            for (link in links) {
                assertTrue(link.radius <= maxOf(cc.joycreator.joybrush.core.paint.DabLinker.MIN_LINK_RADIUS_PX, widest * spec.width) + 1e-4f, "${p.id}: link radius ${link.radius}")
                assertTrue(link.flow <= spec.flow + 1e-4f, "${p.id}: link flow ${link.flow}")
            }
        }
    }

    /**
     * A long thread is drawn whole: its dabs spread out to fit the per-link budget instead of the
     * budget cutting it off. Fails first on the version that stepped every link at the brush spacing
     * (a 0.5 px step and 64 dabs could never reach past 31.5 px); now one source spends at most 32 dabs in all.
     */
    @Test fun aLongLinkIsDrawnWholeNotCutOffByTheBudget() {
        val p = modes.getValue("webs").copy(connect = ConnectSpec(reach = 64f, width = .3f, flow = .5f, density = 1f, maxLinks = 1, everyPx = 3f))
        // Out 120 px, then back 50 px lower: the way back links straight across a 50 px gap.
        val uTurn = (0..40).map { i -> PenSample(10f + 3f * i, 20f, i * 7.0, pressure = .6f) } +
            (0..40).map { i -> PenSample(130f - 3f * i, 70f, 300.0 + i * 7.0, pressure = .6f) }
        val d = dabber(p)
        val main = DabPlacer(spacing = d.spacing, look = d::look).add(uTurn)
        val all = dabber(p).placer().add(uTurn)
        var farthest = 0f
        var from: Dab? = null
        val rest = ArrayList(main)
        for (dab in all) {
            if (rest.isNotEmpty() && dab == rest[0]) { from = rest.removeAt(0); continue }
            val m = from ?: continue
            farthest = maxOf(farthest, kotlin.math.hypot(dab.x - m.x, dab.y - m.y))
        }
        assertTrue(farthest > 45f, "the longest link reached only $farthest px of the 50 px gap")
    }

    /**
     * The cost is bounded per source point, whatever the brush asks: never more than
     * [cc.joycreator.joybrush.core.paint.DabLinker.DABS_PER_SOURCE] link dabs follow one main dab. Fails first on the
     * version where every link could spend 64 dabs (maxLinks 32 x 64 = 2048 per point; the Note 9 took 3.3 s frames).
     */
    @Test fun linksSpendAFixedSmallBudgetPerPointWhateverTheBrushAsks() {
        val greedy = modes.getValue("webs").copy(size = Param(8f),
            connect = ConnectSpec(reach = 64f, width = 1f, flow = 1f, density = 1f, maxLinks = 32, everyPx = .5f))
        for (p in listOf(modes.getValue("webs"), modes.getValue("chrome"), greedy)) {
            val main = plain(p)
            val all = placed(p)
            var i = 0
            var run = 0
            var worst = 0
            for (dab in all) {
                if (i < main.size && dab == main[i]) { i++; run = 0 } else { run++; worst = maxOf(worst, run) }
            }
            assertTrue(worst <= cc.joycreator.joybrush.core.paint.DabLinker.DABS_PER_SOURCE,
                "${p.id}: $worst link dabs after one point")
            assertTrue(all.size > main.size, "${p.id}: still draws links")
        }
    }

    @Test fun linksAreTheSameHoweverThePenSamplesArrive() {
        for (p in listOf(modes.getValue("webs"), modes.getValue("chrome"))) {
            val whole = placed(p)
            val one = dabber(p).placer().let { placer -> stroke.flatMap { placer.add(listOf(it)) } }
            assertEquals(whole, one, "${p.id}: one sample at a time")
            val chunks = ArrayList<Dab>()
            val placer = dabber(p).placer()
            for (chunk in stroke.chunked(5)) placer.addTo(chunk) { chunks += it }
            assertEquals(whole, chunks, "${p.id}: five at a time through addTo")
        }
    }

    @Test fun sameSeedSameLinksAndAnotherSeedChoosesOtherLinks() {
        val webs = modes.getValue("webs")
        assertEquals(placed(webs, 7L), placed(webs, 7L))
        // Webs draws nothing random of its own, so its main dabs are the same for both seeds…
        assertEquals(plain(webs, 7L), plain(webs, 8L))
        // …and the difference is which earlier points got a link.
        assertNotEquals(placed(webs, 7L), placed(webs, 8L))
    }

    @Test fun onlyAnUnshapedStampBrushDrawsLinksAndTheValidatorSaysSo() {
        val round = modes.getValue("round").copy(connect = ConnectSpec())
        val shaped = round.copy(line = LineStyleSpec(taperIn = 1f, taperOut = 1f))
        assertEquals(plain(shaped), placed(shaped))
        assertTrue(BrushValidate.validate(shaped).any { it.contains("line section") })
        val smudge = round.copy(engine = ENGINE_SMUDGE)
        assertTrue(BrushValidate.validate(smudge).any { it.contains("engine stamp") })
        assertEquals(emptyList(), BrushValidate.validate(round))
    }

    @Test fun theValidatorRefusesEveryOutOfRangeNumber() {
        val round = modes.getValue("round")
        val bad = listOf(ConnectSpec(reach = 0f), ConnectSpec(reach = 65f), ConnectSpec(reach = Float.NaN),
            ConnectSpec(width = 0f), ConnectSpec(width = 1.5f), ConnectSpec(flow = -.1f), ConnectSpec(flow = 2f),
            ConnectSpec(density = -1f), ConnectSpec(density = 1.1f), ConnectSpec(inset = .5f), ConnectSpec(inset = -.1f),
            ConnectSpec(maxLinks = 0), ConnectSpec(maxLinks = 33), ConnectSpec(everyPx = .1f), ConnectSpec(everyPx = 100f),
            ConnectSpec(everyPx = Float.POSITIVE_INFINITY))
        for (spec in bad) {
            val problems = BrushValidate.validate(round.copy(connect = spec))
            assertEquals(1, problems.size, "$spec: $problems")
            assertTrue(problems.single().startsWith("connect."), problems.single())
        }
        assertEquals(emptyList(), ConnectSpec().problems())
    }

    @Test fun theFileSaysConnectOnlyWhenTheBrushAsksAndThenNeedsVersion19() {
        // Without the field: no key, and the file keeps the version it had.
        for (p in listOf(handMade[1], modes.getValue("sketchy").copy(version = VERSION_STABILIZER))) {
            val json = BrushJson.encode(p)
            assertFalse(json.contains("\"connect\""), json)
            val again = BrushJson.decode(json)
            assertEquals(p.version, again.version)
            assertEquals(p, again)
        }
        // With it: version 19, and it round-trips through the checked door.
        val webs = modes.getValue("webs").copy(version = 1)
        val json = BrushJson.encode(webs)
        assertTrue(json.contains("\"connect\""))
        val back = BrushJson.decodeChecked(json)
        assertEquals(VERSION_CONNECT, back.version)
        assertEquals(webs.copy(version = VERSION_CONNECT), back)
        // A version-18 file using the word is older than the word.
        val older = json.replace("\"version\": $VERSION_CONNECT", "\"version\": $VERSION_STABILIZER")
        assertNotEquals(json, older)
        assertFailsWith<BrushException> { BrushJson.decode(older) }
    }

    @Test fun websAndChromeAreThinBuildupLinesThatDifferInTheirLinks() {
        val webs = modes.getValue("webs"); val chrome = modes.getValue("chrome")
        for (p in listOf(webs, chrome)) {
            assertEquals("buildup", p.accumulate)
            assertTrue(p.size.base <= 4f)
            assertEquals(emptyList(), p.connect!!.problems())
        }
        assertEquals(0f, webs.connect!!.inset)
        assertTrue(chrome.connect!!.inset > 0f)
        assertTrue(webs.connect!!.reach > chrome.connect!!.reach)
        assertTrue(chrome.connect!!.density > webs.connect!!.density)
    }

    private companion object { const val SEED = 0x5EEDL }
}
