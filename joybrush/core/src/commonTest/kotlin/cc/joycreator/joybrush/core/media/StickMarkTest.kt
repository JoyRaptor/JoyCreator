package cc.joycreator.joybrush.core.media

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/** [StickMark] against lines the media lab drew and measured (tools/standin_measure.js, drawing_tooth, 2026-12-25). */
class StickMarkTest {
    private val paper = MediaPaper(DoubleArray(256) { 1 / 256.0 }, .07, .55)
    private val white = doubleArrayOf(246 / 255.0, 245 / 255.0, 240 / 255.0)
    private val black = DoubleArray(3)
    private val red = doubleArrayOf(.69, .165, .118)

    /** The pencil, its colour, then for each press: how wide (px, 20 to the mm) and the colour's three parts. */
    private val lab = listOf(
        Triple("Proto Pencil", black, listOf(.35 to listOf(6, 219, 218, 213), .5 to listOf(6, 202, 201, 197), .75 to listOf(8, 164, 163, 160), 1.0 to listOf(10, 104, 104, 102))),
        Triple("2B", black, listOf(.2 to listOf(8, 234, 233, 228), .35 to listOf(9, 204, 203, 199), .5 to listOf(12, 158, 158, 155), .75 to listOf(16, 114, 114, 113), 1.0 to listOf(20, 96, 96, 95))),
        Triple("2H", black, listOf(.35 to listOf(6, 233, 232, 227), .5 to listOf(7, 214, 214, 210), .75 to listOf(8, 176, 175, 173), 1.0 to listOf(12, 157, 157, 156))),
        Triple("6B", black, listOf(.2 to listOf(10, 225, 225, 220), .35 to listOf(10, 174, 173, 170), .5 to listOf(14, 119, 118, 116), .75 to listOf(20, 81, 81, 80), 1.0 to listOf(24, 66, 66, 66))),
        Triple("Charcoal pencil", black, listOf(.35 to listOf(14, 135, 135, 132), .5 to listOf(18, 76, 76, 74), .75 to listOf(28, 48, 48, 48), 1.0 to listOf(38, 38, 38, 37))),
        Triple("2B", red, listOf(.2 to listOf(10, 235, 48, 43), .35 to listOf(14, 213, 43, 39), .5 to listOf(16, 193, 42, 39), .75 to listOf(20, 182, 42, 39), 1.0 to listOf(24, 178, 42, 39))),
        Triple("Proto Pencil", red, listOf(.2 to listOf(6, 240, 76, 65), .35 to listOf(8, 226, 49, 44), .5 to listOf(10, 218, 47, 43), .75 to listOf(14, 205, 45, 41), 1.0 to listOf(20, 189, 43, 40))),
    )

    @Test fun aLineLooksAsTheLabDrewIt() {
        val off = ArrayList<String>()
        for ((name, rgb, at) in lab) for ((p, l) in at) {
            val m = StickMark.of(Sticks.ALL.getValue(name), rgb, 0.0, p, paper, white)
            val wide = m.wideMm * 20
            val far = sqrt((0..2).sumOf { val d = m.shown[it] * 255 - l[it + 1]; d * d })
            val says = "$name ${if (rgb === red) "red" else "black"} at $p: ${wide.toInt()} px ${m.shown.map { (it * 255).toInt() }}, the lab $l"
            println(says)
            if (abs(wide - l[0]) > 2 + .06 * l[0] || far > 20) off += says
        }
        assertTrue(off.isEmpty(), off.joinToString("\n"))
    }
}
