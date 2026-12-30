package cc.joycreator.joybrush.androidkit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewestOnlyTest {
    @Test fun aBusyThreadDrawsTheLastOfFortyNotEachOfThem() {
        val queue = ArrayDeque<() -> Unit>(); val drawn = ArrayList<Int>(); val looks = NewestOnly<Int>()
        fun slide(n: Int) { if (looks.offer(n)) queue += { looks.take()?.let(drawn::add) } }
        (1..40).forEach(::slide)
        assertEquals(1, queue.size)
        while (queue.isNotEmpty()) queue.removeFirst()()
        (41..42).forEach(::slide)
        while (queue.isNotEmpty()) queue.removeFirst()()
        assertEquals(listOf(40, 42), drawn)
    }

    @Test fun whatWasDroppedIsNotDrawn() {
        val looks = NewestOnly<Int>()
        assertTrue(looks.offer(1)); looks.drop()
        assertNull(looks.take())
        assertTrue(looks.offer(2), "the next one is asked for again")
    }
}
