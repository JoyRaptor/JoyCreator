package cc.joycreator.joybrush.android.library

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.text.format.DateUtils
import android.widget.TextView
import cc.joycreator.joybrush.androidkit.io.DrawingHistory
import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import java.io.File

/** What the person sees of a drawing's earlier versions ([DrawingVersions]): when each was, and what it looked like. */
object EarlierVersions {
    class Version(val file: File, val time: Long, val thumbnail: ByteArray?)

    /** This drawing's versions, newest first, then any kept the old way (one list for all drawings). Reads files. */
    fun of(drawing: File): List<Version> =
        (DrawingHistory.list(DrawingVersions.directory(drawing)) + DrawingHistory.list(File(drawing.parentFile, "recent")))
            .map { Version(it, DrawingVersions.timeOf(it), DrawingVersions.thumbnail(it)) }

    fun any(drawing: File): Boolean = DrawingHistory.list(DrawingVersions.directory(drawing)).isNotEmpty() ||
        DrawingHistory.list(File(drawing.parentFile, "recent")).isNotEmpty()

    /** "Today, 3:12 PM", "Yesterday, 9:05 AM", "Dec 3, 9:05 AM" (or 15:12, as the phone's clock goes). */
    fun words(time: Long, now: Long = System.currentTimeMillis()): String {
        val day = DateUtils.getRelativeTimeSpanString(time, now, DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_ABBREV_MONTH)
        val clock = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(time))
        return "$day, $clock"
    }

    /** The version's picture at the start of its row, [side] pixels at its longer edge. */
    fun picture(row: TextView, version: Version, side: Int) {
        val bytes = version.thumbnail ?: return
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        val scale = side.toFloat() / maxOf(bitmap.width, bitmap.height)
        val drawable = BitmapDrawable(row.resources, bitmap)
        drawable.setBounds(0, 0, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt())
        row.setCompoundDrawablesRelative(drawable, null, null, null)
        row.compoundDrawablePadding = side / 5
        row.setPadding(row.paddingLeft, side / 10, row.paddingRight, side / 10)
    }
}
