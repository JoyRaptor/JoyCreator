package cc.joycreator.joybrush.android.chrome

import org.robolectric.RuntimeEnvironment
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JbLookTest {

    private lateinit var ctx: Context

    @Before fun clear() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(JbLook.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun defaultsAreTheOwnersPicks() {
        val look = JbLook.of(ctx)
        assertEquals("mono", look.get(JbLook.Setting.HEADINGS).id)
        assertEquals("swash", look.get(JbLook.Setting.CHOSEN_STYLE).id)
        assertEquals("gradient", look.get(JbLook.Setting.CHOSEN_COLOUR).id)
        assertEquals("number", look.get(JbLook.Setting.SIZE_BUTTON).id)
        assertEquals("dark", look.get(JbLook.Setting.STRIP_BACKING).id)
        assertEquals("none", look.get(JbLook.Setting.EDGE).id)
        assertEquals("largest", look.get(JbLook.Setting.HOVER_OUTLINE).id)
        assertTrue(look.largestHoverOutline)
    }

    @Test fun sevenSettingsAsTheSpecListsPlusTheHoverOutline() {
        assertEquals(7, JbLook.Setting.values().size)
        assertEquals(listOf("largest", "smallest"), JbLook.Setting.HOVER_OUTLINE.choices.map { it.id })
        assertEquals(listOf("dark", "glass", "invisible", "black"), JbLook.Setting.STRIP_BACKING.choices.map { it.id })
    }

    @Test fun nextGoesRoundAndTellsListenersLive() {
        val look = JbLook.of(ctx)
        val heard = mutableListOf<JbLook.Setting>()
        val held = look.listen { heard += it }
        assertEquals("glass", look.next(JbLook.Setting.STRIP_BACKING).id)
        assertEquals("invisible", look.next(JbLook.Setting.STRIP_BACKING).id)
        assertEquals("black", look.next(JbLook.Setting.STRIP_BACKING).id)
        assertEquals("dark", look.next(JbLook.Setting.STRIP_BACKING).id)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue(heard.isNotEmpty() && heard.all { it == JbLook.Setting.STRIP_BACKING })
        look.unlisten(held)
    }

    @Test fun anUnknownStoredValueReadsAsTheDefault() {
        ctx.getSharedPreferences(JbLook.PREFS, Context.MODE_PRIVATE).edit().putString("chosen_style", "gone").commit()
        assertTrue(JbLook.of(ctx).swash)
    }
}
