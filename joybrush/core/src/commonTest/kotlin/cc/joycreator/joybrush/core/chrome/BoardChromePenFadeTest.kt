package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.doc.BoardKind
import kotlin.test.*

class BoardChromePenFadeTest {
    private val input=BoardChromeLayout.Input(BoardChromeLayout.Rect(100f,100f,300f,250f),1f,BoardKind.CANVAS,selected=true)
    private fun alpha(input:BoardChromeLayout.Input)=BoardChromeLayout.layout(input).elements.first {it.id=="pill"}.alpha / BoardChromeLayout.CHROME_ALPHA

    @Test fun restingAnimationAtLowUptimeNeverInventsALiftThatHidesItsControls() {
        val fade=BoardChromePenFade()
        val resting=input.copy(kind=BoardKind.ANIMATION,penLiftElapsedMs=1000)
        val first=fade.apply(resting,10)
        assertEquals(1000L,first.penLiftElapsedMs)
        val layout=BoardChromeLayout.layout(first)
        assertFalse(layout.folded)
        assertTrue(layout.controls.any {it.id=="play-all"})
        assertEquals(4,layout.controls.count {it.id.startsWith("end-")})
        assertEquals(1020L,fade.apply(resting,30).penLiftElapsedMs)
    }
    @Test fun firstRestingFrameRetainsTheAgeOfAGenuineRecentLift() {
        val fade=BoardChromePenFade()
        val recent=input.copy(kind=BoardKind.ANIMATION,penLiftElapsedMs=40)
        assertTrue(BoardChromeLayout.layout(fade.apply(recent,10)).folded)
        assertEquals(60L,fade.apply(recent,30).penLiftElapsedMs)
        assertFalse(BoardChromeLayout.layout(fade.apply(recent,270)).folded)
    }

    @Test fun shortStrokeLiftsWithoutJumpAndReturnsIn300Ms() {
        val fade=BoardChromePenFade()
        assertEquals(1f,alpha(fade.apply(input.copy(penDown=true),1000)),.00001f)
        val before=alpha(fade.apply(input.copy(penDown=true),1030))
        assertEquals(.78f,before,.00001f)
        assertEquals(before,alpha(fade.apply(input,1030)),.00001f)
        assertEquals(.89f,alpha(fade.apply(input,1180)),.00001f)
        assertEquals(1f,alpha(fade.apply(input,1330)),.00001f)
    }
    @Test fun newStrokeInterruptsReturnWithoutJumpAndTakes120Ms() {
        val fade=BoardChromePenFade()
        fade.apply(input.copy(penDown=true),0)
        assertEquals(.12f,alpha(fade.apply(input.copy(penDown=true),120)),.00001f)
        fade.apply(input,120)
        val returning=alpha(fade.apply(input,270))
        assertEquals(.56f,returning,.00001f)
        assertEquals(returning,alpha(fade.apply(input.copy(penDown=true),270)),.00001f)
        assertEquals(.34f,alpha(fade.apply(input.copy(penDown=true),330)),.00001f)
        assertEquals(.12f,alpha(fade.apply(input.copy(penDown=true),390)),.00001f)
    }
    @Test fun rapidRepeatedTapsStayContinuousAndWithinLockedLimits() {
        val fade=BoardChromePenFade()
        var time=1000L
        repeat(100) {
            val before=alpha(fade.apply(input,time))
            assertEquals(before,alpha(fade.apply(input.copy(penDown=true),time)),.00001f)
            time+=10
            val drawn=alpha(fade.apply(input.copy(penDown=true),time))
            assertTrue(drawn in .11999f..1f)
            assertEquals(drawn,alpha(fade.apply(input,time)),.00001f)
            time+=10
        }
        assertEquals(1f,alpha(fade.apply(input,time+300)),.00001f)
    }
    @Test fun defaultInputRetainsLastShortStrokeDurationAtLift() {
        assertEquals(.78f,alpha(input.copy(penDownElapsedMs=30,penLiftElapsedMs=0)),.00001f)
    }
    @Test fun resetRestoresIdleVisibilityAndNewTimeOrigin() {
        val fade=BoardChromePenFade()
        fade.apply(input.copy(penDown=true),1000)
        fade.apply(input.copy(penDown=true),1120)
        fade.reset()
        assertEquals(1f,alpha(fade.apply(input,0)),.00001f)
    }
    // Note 20, 12-03: a full fade from some starting opacities rounds to 0.11999999, just under the floor, and the
    // next lift of the pen failed drawingAlpha's check and closed the app.
    @Test fun aFullFadeNeverRoundsUnderTheFloorAndTheNextLiftIsSafe() {
        val faded=BoardChromeLayout.drawingAlpha(true,BoardChromeLayout.FADE_OUT_MS,.24942471f)
        assertTrue(faded>=BoardChromeLayout.DRAWING_ALPHA,"faded to $faded")
        BoardChromeLayout.drawingAlpha(false,0,faded)
        for (i in 0..2000) {
            val start=BoardChromeLayout.DRAWING_ALPHA+(1f-BoardChromeLayout.DRAWING_ALPHA)*i/2000f
            for (down in listOf(true,false)) for (ms in listOf(0L,30L,60L,120L,300L,1000L)) {
                val a=BoardChromeLayout.drawingAlpha(down,ms,start)
                assertTrue(a in BoardChromeLayout.DRAWING_ALPHA..1f,"start $start down $down ms $ms gave $a")
            }
        }
    }
    @Test fun timeMustBeMonotonicAndOpacityMustBeValid() {
        val fade=BoardChromePenFade();fade.apply(input,100)
        assertFailsWith<IllegalArgumentException> {fade.apply(input,99)}
        assertFailsWith<IllegalArgumentException> {BoardChromeLayout.drawingAlpha(true,0,Float.NaN)}
        assertFailsWith<IllegalArgumentException> {BoardChromeLayout.drawingAlpha(false,0,.1f)}
    }
}
