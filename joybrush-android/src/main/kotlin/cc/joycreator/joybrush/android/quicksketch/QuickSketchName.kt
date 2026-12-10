package cc.joycreator.joybrush.android.quicksketch

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** "Quick sketch 2026-12-09 14-05": the drawing's name in the Library. No colon, so it is a safe file name too. */
object QuickSketchName {
    const val PREFIX = "Quick sketch"

    fun of(timeMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val c = Calendar.getInstance(zone, Locale.ROOT).apply { timeInMillis = timeMillis }
        return String.format(Locale.ROOT, "%s %04d-%02d-%02d %02d-%02d", PREFIX,
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }
}
