package cc.joycreator.joybrush.android.text

import android.graphics.Bitmap
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.text.TextRecipe
import cc.joycreator.joybrush.core.text.TextStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Edge hunt 12-23, words: every script whole, the size kept through a change of words, names never cut in half. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WordsTest {
    private val black = 0xFF000000.toInt()
    private val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
    private val palette = "\uD83C\uDFA8"
    private val flag = "\uD83C\uDDEB\uD83C\uDDF7"
    private val accent = "e\u0301"

    private fun ink(b: Bitmap): RectPx {
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        var x0 = b.width; var y0 = b.height; var x1 = -1; var y1 = -1
        for (i in px.indices) if (px[i] ushr 24 != 0) {
            val x = i % b.width; val y = i / b.width
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        assertTrue("nothing was drawn", x1 >= 0)
        return RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** Changing the words of a layer nobody resized must not change the size of the letters. */
    @Test fun changingTheWordsKeepsTheSizeOfTheLetters() {
        for (words in listOf("Joy", "aeon", "Hello there")) {
            val b = PlainLetters.render(words, "sans-serif", black, 100.0)!!
            val recipe = TextRecipe(words, font = "sans-serif", argb = black, letterPx = 100.0, w = b.width, h = b.height)
            // a drawing from before the place was kept: the paint alone says where and how big
            val at = ink(b).let { RectPx(it.x + 500, it.y + 300, it.w, it.h) }
            val map = recipe.placeFrom(at, PlainLetters.inkBox(b))
            assertEquals("the letters of $words change size", 100.0, recipe.letterPxOn(map), 0.001)
            assertEquals(500.0, map.m[2], 0.001); assertEquals(300.0, map.m[5], 0.001)
        }
    }

    /** Lines wrap between words at the width asked for, at any letter size alike, and a word is never broken for it. */
    @Test fun longWordsWrapTheSameAtEverySize() {
        val b = PlainLetters.render("the quick brown fox jumps over the lazy dog", "sans-serif", black, 60.0, 8.0)!!
        assertTrue("it is several lines", ink(b).h > 60 * 2.5)
        assertTrue("it keeps to the width", ink(b).w <= 60 * 8 + 4)
        val big = PlainLetters.render("the quick brown fox jumps over the lazy dog", "sans-serif", black, 180.0, 8.0)!!
        assertEquals("the same lines", ink(b).h * 3.0, ink(big).h.toDouble(), 12.0)
    }

    /** Wrapped lines are placed by what is seen: no empty strip beside them, or changed words land off to one side. */
    @Test fun wrappedWordsAreInTheMiddleOfTheirPicture() {
        for (w in listOf("Hello there", "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD")) {
            val one = ink(PlainLetters.render(w, "sans-serif", black, 100.0)!!).w
            val b = PlainLetters.render(w, "sans-serif", black, 100.0, one * 0.95 / 100)!!
            val r = ink(b)
            assertTrue("$w wrapped", r.h > 150)
            assertEquals("$w sits in the middle of its picture ($r of ${b.width})", b.width / 2.0, r.x + r.w / 2.0, 12.0)
        }
    }

    /** Too long for one picture: drawn smaller and shown larger, not refused and not cut. */
    @Test fun aPageOfWordsIsStillDrawn() {
        val words = List(300) { "lorem ipsum" }.joinToString(" ").take(TextStamp.MAX_CHARS)
        val d = PlainLetters.fit(words, "sans-serif", black, 200.0, 12.0)
        assertTrue("a full text layer draws", d != null && d.letterPx <= 200.0)
        ink(d!!.picture)
    }

    /** Nothing of a letter is cut off at the picture's edge, whatever the font and script. */
    @Test fun noLetterIsCutAtTheEdge() {
        val hard = listOf("Joy", "fjfjf", "\u0634\u0643\u0631\u064B\u0627 \u062C\u0632\u064A\u0644\u0627\u064B",
            "\u05E9\u05C1\u05B8\u05DC\u05D5\u05B9\u05DD", "$family $palette", "Z\u0351\u0352\u0357\u0315\u0322\u0327\u0328", "A\u0300\u0301\u0302\u0303\u0304\u0306",
            "\uFDFA")
        for (f in PlainLetters.families) for (w in hard) {
            val b = PlainLetters.render(w, f.key, black, 80.0)!!
            val r = ink(b)
            assertTrue("$w in ${f.name} touches the edge: $r of ${b.width}x${b.height}",
                r.x > 0 && r.y > 0 && r.x + r.w < b.width && r.y + r.h < b.height)
        }
    }

    /** A layer's name is never cut inside a letter: no half emoji, no accent without its letter; and it is one line. */
    @Test fun aLongNameIsNeverCutInsideALetter() {
        for (tail in listOf(palette, family, flag, accent)) for (n in 10..26) {
            val shown = TextTool.layerName("x".repeat(n) + tail.repeat(3) + "y".repeat(200)).removePrefix("T ")
            var rest = shown.dropWhile { it == 'x' }
            while (rest.startsWith(tail)) rest = rest.removePrefix(tail)
            assertTrue("$shown is cut inside a letter ($n)", rest.all { it == 'y' })
        }
        assertFalse("a layer's name is one line", TextTool.layerName("one\ntwo").contains('\n'))
    }

    /** All that was typed is drawn: nothing past the 120th letter was, and nobody was told. */
    @Test fun longTextIsNotCutWithoutAWord() {
        val typed = List(60) { "word" }.joinToString(" ")
        assertEquals(typed, TextStamp.words(typed))
    }

    /** One typed line stays one line, also where Arabic, Hebrew, Latin and emoji meet. */
    @Test fun mixedDirectionsStayOnOneLine() {
        val shalom = "\u05E9\u05DC\u05D5\u05DD"; val marhaba = "\u0645\u0631\u062D\u0628\u0627"
        for (w in listOf("abc $shalom def $marhaba 123", "$marhaba Joy Creator $palette $shalom", "Tel: 03-123 $shalom")) for (px in listOf(24.0, 57.3, 211.0)) {
            val b = PlainLetters.render(w, "serif", black, px)!!
            val one = PlainLetters.render("x", "serif", black, px)!!
            assertTrue("$w at $px px wrapped", b.height < one.height * 1.7)
        }
    }
}
