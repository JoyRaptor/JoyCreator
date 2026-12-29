package cc.joycreator.joybrush.core.brush

import cc.joycreator.joybrush.core.chrome.BrushKnobs
import cc.joycreator.joybrush.core.chrome.BrushShelf
import cc.joycreator.joybrush.core.chrome.BrushTuning
import cc.joycreator.joybrush.core.media.EdgeMode
import cc.joycreator.joybrush.core.media.EndsMode
import cc.joycreator.joybrush.core.media.PasteBrushes
import cc.joycreator.joybrush.core.media.Sticks
import cc.joycreator.joybrush.core.media.WetBrushes
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Media brushes as brush files (brush version 8, MEDIA_ENGINE_PLAN §4): the shipped set is the lab's tables, each one
 * round-trips and validates, every wrong file is refused in words, they land on Pencils / Watercolour / Oils, and every
 * knob is wired and stays inside a usable brush.
 */
class MediaBrushTest {

    private val all = MediaPresets.ALL
    private fun byId(id: String) = all.single { it.id == id }

    @Test fun theShippedSetIsTheLabTables() {
        assertEquals(Sticks.ALL.size + WetBrushes.ALL.size + PasteBrushes.ALL.size, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size, "ids are unique")
        assertEquals(all.size, all.map { it.name }.toSet().size, "the All shelf never shows two the same")
        assertEquals("All-round (watercolour)", byId("media:wet:All-round").name)
        assertEquals("All-round (oil)", byId("media:paste:All-round").name)
        assertEquals(PasteBrushes.ALL["Palette knife 2"], byId("media:paste:Palette knife 2").media?.paste)
        for (p in all) assertEquals(ENGINE_MEDIA, p.engine, p.id)
    }

    @Test fun everyShippedBrushValidatesAndRoundTrips() {
        for (p in all) {
            assertEquals(emptyList(), BrushValidate.validate(p), p.id)
            val json = BrushJson.encode(p)
            // The lowest version that can say it: a stick with an edge blend or a build-up needs 11, the rest stay 8.
            val v = p.media?.stick?.let { if (it.blend != 0.0 || it.build != 1.0) VERSION_PENCIL_BLEND else null } ?: VERSION_MEDIA
            assertTrue("\"version\": $v" in json, p.id)
            assertEquals(p.copy(version = v), BrushJson.decodeChecked(json), p.id)
        }
    }

    @Test fun proto2IsTheBlendedSlowerPencilAndProtoStaysBesideIt() {
        // The owner, 2026-10-14: finer point, smaller side when tilted, one blended footprint, slower black.
        val proto = byId("media:dry:Proto").media!!.stick!!
        val p2 = byId("media:dry:Proto 2").media!!.stick!!
        assertTrue(p2.tipMax < proto.tipMax && p2.tipR < proto.tipR, "a finer point")
        assertTrue(p2.side1 < proto.side1 && p2.side2 < proto.side2, "a smaller side when tilted")
        assertEquals(1.0, p2.blend)
        assertTrue(p2.build < 1.0, "black builds more slowly")
        assertEquals(0.0, proto.blend, "the old pencil is unchanged, to compare")
        assertEquals(1.0, proto.build)
    }

    @Test fun protoPencilIsTheFlagshipWithEveryTunedNumberAndItsCurves() {
        // The owner, 2026-10-15: "pretty dialed in now - lets make it the flagship".
        val pencils = BrushShelf.shelves(all).single { it.first == BrushShelf.Kind.PENCILS }.second
        assertEquals("media:dry:Proto Pencil", pencils.first().id, "first on the Pencils shelf")
        val pp = byId("media:dry:Proto Pencil")
        val tu = pp.media!!.stick!!.tuning!!
        assertEquals(61.0, tu.tiltReachDeg)
        assertEquals(listOf(0.533494, 0.112884, 0.470578, 0.890346), tu.pointCurve)
        assertEquals(listOf(0.754175f, 0.240418f, 0.551931f, 1f), pp.response.pressure, "its pressure curve rides on the brush")
        assertTrue("\"version\": $VERSION_PENCIL_BLEND" in BrushJson.encode(pp))
        for (id in listOf("media:dry:Proto", "media:dry:Proto 2")) assertTrue(id in all.map { it.id }, "$id stays beside it")
    }

    @Test fun aBrokenTuningIsRefusedInWords() {
        val pp = byId("media:dry:Proto Pencil")
        val m = pp.media!!
        fun with(tu: cc.joycreator.joybrush.core.media.StickTuning) = refusals(pp.copy(media = m.copy(stick = m.stick!!.copy(tuning = tu))))
        val tu = m.stick!!.tuning!!
        assertTrue("sizeCurve must be four finite numbers" in with(tu.copy(sizeCurve = listOf(0.1, 0.2))))
        assertTrue("pointCurve handles' x must be 0..1" in with(tu.copy(pointCurve = listOf(1.4, 0.2, 0.5, 0.5))))
        assertTrue("tiltReachDeg 5.0 must be 20..90" in with(tu.copy(tiltReachDeg = 5.0)))
        assertTrue("pileLo 0.9 is above pileHi" in with(tu.copy(pileLo = 0.9)))
    }

    @Test fun anOlderVersionCannotSayBlendOrBuild() {
        val json = BrushJson.encode(byId("media:dry:Proto 2")).replace("\"version\": $VERSION_PENCIL_BLEND", "\"version\": 8")
        val thrown = assertFailsWith<BrushException> { BrushJson.decode(json) }
        assertEquals("media.stick.blend needs brush version $VERSION_PENCIL_BLEND", thrown.message)
        val tooMuch = byId("media:dry:Proto 2").let { it.copy(media = it.media!!.copy(stick = it.media!!.stick!!.copy(blend = 1.5))) }
        assertTrue("media.stick.blend 1.5 must be 0..1" in refusals(tooMuch))
    }

    @Test fun anOlderVersionCannotSayMedia() {
        val json = BrushJson.encode(byId("media:dry:HB")).replace("\"version\": 8", "\"version\": 7")
        val thrown = assertFailsWith<BrushException> { BrushJson.decode(json) }
        assertEquals("engine \"media\" needs brush version 8", thrown.message)
    }

    @Test fun aBrushWithoutMediaSaysNothingNew() {
        val ink = BrushPreset(id = "ink", name = "Ink", size = Param(6f), version = 1)
        assertTrue("\"version\": 1" in BrushJson.encode(ink), "an ordinary pen stays an old file")
    }

    private fun refusals(p: BrushPreset) = BrushValidate.validate(p).joinToString(" | ")

    @Test fun wrongMediaFilesAreRefusedInWords() {
        val hb = byId("media:dry:HB")
        val m = hb.media!!
        assertTrue("needs a media section" in refusals(hb.copy(media = null)))
        assertTrue("only read by engine \"media\"" in refusals(hb.copy(engine = "stamp")))
        assertTrue("media.medium \"chalk\" must be one of" in refusals(hb.copy(media = m.copy(medium = "chalk"))))
        assertTrue("media.tool is empty" in refusals(hb.copy(media = m.copy(tool = " "))))
        val swapped = refusals(hb.copy(media = m.copy(medium = MEDIUM_WET)))
        assertTrue("media.medium is \"wet\" but media.wet is missing" in swapped, swapped)
        assertTrue("media.stick is set but media.medium is \"wet\"" in swapped, swapped)
        assertTrue("media.wetness 5 must be 0..4" in refusals(hb.copy(media = m.copy(wetness = 5))))
        assertTrue("media.thinner -1 must be 0..3" in refusals(hb.copy(media = m.copy(thinner = -1))))
        assertTrue("media.belly \"plaid\"" in refusals(hb.copy(media = m.copy(belly = "plaid"))))
        val bad = refusals(hb.copy(media = m.copy(stick = m.stick!!.copy(tipR = -0.1, side2 = Double.NaN))))
        assertTrue("media.stick.tipR -0.1" in bad && "media.stick.side2 NaN" in bad, bad)
        val knife = byId("media:paste:Palette knife 2")
        val k = knife.media!!
        assertTrue("media.paste.riseMaxMm Infinity" in refusals(knife.copy(media = k.copy(paste = k.paste!!.copy(riseMaxMm = Double.POSITIVE_INFINITY)))))
    }

    @Test fun mediaBrushesLandOnPencilsWatercolourAndOils() {
        assertEquals(BrushShelf.Kind.PENCILS, BrushShelf.kindOf(byId("media:dry:Proto")))
        assertEquals(BrushShelf.Kind.WATERCOLOUR, BrushShelf.kindOf(byId("media:wet:Wash")))
        assertEquals(BrushShelf.Kind.OILS, BrushShelf.kindOf(byId("media:paste:Scraper")))
        val kinds = BrushShelf.shelves(all).map { it.first }
        assertEquals(listOf(BrushShelf.Kind.ALL, BrushShelf.Kind.PENCILS, BrushShelf.Kind.WATERCOLOUR, BrushShelf.Kind.OILS), kinds)
    }

    @Test fun sizeScalesTheTool() {
        for (p in all) assertEquals(1.0, p.mediaScale(), 1e-6, p.id)
        val hb = byId("media:dry:HB")
        assertEquals(0.5, hb.copy(size = Param(hb.size.base / 2)).mediaScale(), 1e-6)
        assertEquals(90f, byId("media:wet:All-round").media!!.referencePx, 1e-4f, "the belly's width: 4.5 mm at 20 px/mm")
    }

    @Test fun everyMediaKnobIsWiredAndKeepsTheBrushUsable() {
        for (p in all) {
            val knobs = BrushKnobs.forBrush(p)
            assertEquals(knobs.size, knobs.map { it.key }.toSet().size, "${p.id}: knob keys are unique")
            assertTrue(knobs.none { it.key.startsWith("paper.") }, "${p.id}: the media engine has its own paper")
            for (k in knobs) {
                if (!k.slider) continue
                // At either end the brush is still one the validator accepts: no slider can write a broken file.
                for (end in listOf(0f, 1f)) {
                    val moved = k.set(p, end)
                    assertEquals(emptyList(), BrushValidate.validate(moved), "${p.id} ${k.key} at $end")
                    assertTrue(abs(k.get(moved) - end) < 1e-3f, "${p.id} ${k.key}: set $end, reads ${k.get(moved)}")
                }
                // And the shipped value sits inside the slider's range, so opening the sheet changes nothing it shows.
                assertEquals(k.show(p), k.show(k.set(p, k.get(p))), "${p.id} ${k.key}: the shipped value is outside the range")
            }
        }
    }

    @Test fun eachMediumShowsItsOwnControls() {
        fun keys(id: String) = BrushKnobs.forBrush(byId(id)).map { it.key }
        assertTrue("media.wetness" in keys("media:wet:Round"))
        assertTrue("media.stick.rInf" in keys("media:dry:6B"))
        val oil = keys("media:paste:Oil flat")
        assertTrue("media.thinner" in oil && "media.belly" in oil && "media.paste.orient" !in oil, oil.toString())
        val knife = keys("media:paste:Palette knife 2")
        assertTrue("media.paste.orient" in knife && "media.paste.press" in knife && "media.paste.face" in knife && "media.belly" !in knife, knife.toString())
        val scraper = keys("media:paste:Scraper")
        assertTrue("media.thinner" !in scraper && "media.paste.press" !in scraper && "media.paste.thickMm" !in scraper, scraper.toString())
        val trowel = keys("media:paste:Palette knife 1")
        assertTrue("media.belly" !in trowel && "media.paste.hairDepth" !in trowel, trowel.toString())
        // Stroke ends: every hair brush and the trowel; a blade keeps its sharp edge and has no such knob.
        assertTrue("media.paste.ends" in oil && "media.paste.ends" in trowel && "media.paste.ends" !in knife && "media.paste.ends" !in scraper)
    }

    @Test fun strokeEndsSwitchBetweenTheLoadedBrushAndTheOldCut() {
        val round = byId("media:paste:Oil round")
        assertTrue(round.media!!.paste!!.loadedEnds, "a shipped hair brush paints a loaded brush's ends")
        val ends = BrushKnobs.forBrush(round).single { it.key == "media.paste.ends" }
        assertEquals("loaded brush", ends.show(round))
        val cut = ends.set(round, 1f)
        assertEquals(EndsMode.CUT, cut.media!!.paste!!.ends)
        assertFalse(cut.media!!.paste!!.loadedEnds)
        assertEquals("clean cut", ends.show(cut))
        assertFalse(byId("media:paste:Palette knife 2").media!!.paste!!.loadedEnds, "a blade keeps its edge")
    }

    @Test fun steppedKnobsSnapToTheirNamedLevels() {
        val round = byId("media:wet:Round")
        val water = BrushKnobs.forBrush(round).single { it.key == "media.wetness" }
        val dry = water.set(round, 0.1f)
        assertEquals(0, dry.media!!.wetness)
        assertEquals("dry", water.show(dry))
        assertEquals("runny", water.show(water.set(round, 1f)))
        val knife = byId("media:paste:Palette knife 2")
        val edge = BrushKnobs.forBrush(knife).single { it.key == "media.paste.orient" }
        assertEquals(EdgeMode.ACROSS, edge.set(knife, 0.5f).media!!.paste!!.orient)
    }

    @Test fun aSavedTuningIsLaidOverTheShippedBrush() {
        val hb = byId("media:dry:HB")
        val tuned = BrushTuning.apply(hb, mapOf(hb.id to mapOf("media.stick.tipR" to 1f, "media.wetness" to 0f)))
        assertEquals(1.0, tuned.media!!.stick!!.tipR, 1e-9)
        assertEquals(hb.media!!.wetness, tuned.media!!.wetness, "a knob this brush does not have is ignored")
    }

    /** JB-g2: what the tilt pad shows for. */
    @Test fun onlyPaintWithWaterOrThinnerRunsDownhill() {
        for (p in all) when (p.media!!.medium) {
            MEDIUM_WET -> assertTrue(p.media!!.runsDownhill, p.id)
            MEDIUM_DRY -> assertTrue(!p.media!!.runsDownhill, p.id)
        }
        val oil = all.first { it.media!!.isHair }.media!!
        assertTrue(!oil.copy(thinner = 0).runsDownhill)
        assertTrue(oil.copy(thinner = 1).runsDownhill)
        assertTrue(!byId("media:paste:Palette knife 2").media!!.copy(thinner = 0).runsDownhill)
    }

    @Test fun halfTheSizeIsHalfTheToolAcrossTheShippedValueAtOne() {
        val hb = byId("media:dry:HB").media!!
        assertEquals(hb, hb.scaled(1.0))
        val half = hb.scaled(0.5)
        assertEquals(hb.stick!!.tipMax / 2, half.stick!!.tipMax, 1e-12)
        assertEquals(hb.stick!!.rInf, half.stick!!.rInf, "darkness is not a length")
        val knife = byId("media:paste:Palette knife 2").media!!.scaled(2.0).paste!!
        assertEquals(44.0, knife.bladeLenMm, 1e-9)
        assertEquals(1.1, knife.thickMm, 1e-9, "a bigger knife is not a thicker paint")
        assertEquals(0.9, knife.bladeHmax, 1e-9, "nor a deeper reach")
        val wash = byId("media:wet:Wash").media!!.scaled(2.0).wet!!
        assertEquals(260.0 * 4, wash.capacityMm3, 1e-9, "a brush holds water by its area")
        for (p in all) assertEquals(emptyList(), BrushValidate.validate(p.copy(media = p.media!!.scaled(3.0))), p.id)
    }
}
