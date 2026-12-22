package cc.joycreator.joybrush.android.handoff

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.puppet.PuppetLook
import java.io.ByteArrayOutputStream

/** The character's pictures (rules: [PuppetLook]): the body without the boards lying on it, and each board's look with the body. */
internal class PuppetPictures(bodyPng: ByteArray, holes: List<RectPx>) {
    private val body: Bitmap = decode(bodyPng)
    private val bodyInk: RectPx?

    /** art.png: the body's picture as it came when nothing lies on it. */
    val art: ByteArray

    init {
        val ink = PuppetLook.Ink()
        val row = IntArray(body.width)
        for (y in 0 until body.height) {
            body.getPixels(row, 0, row.size, 0, y, row.size, 1)
            if (holes.isNotEmpty()) {
                PuppetLook.cutRow(row, y, holes)
                body.setPixels(row, 0, row.size, 0, y, row.size, 1)
            }
            ink.row(row, y)
        }
        bodyInk = ink.box
        art = if (holes.isEmpty()) bodyPng else encode(body)
    }

    /** The look of a [board] whose picture is [png] (the body's size, from the board's top-left). */
    fun look(png: ByteArray, board: RectPx): ByteArray {
        val top = decode(png)
        try {
            val row = IntArray(top.width)
            val ink = PuppetLook.Ink()
            for (y in 0 until top.height) {
                top.getPixels(row, 0, row.size, 0, y, row.size, 1)
                PuppetLook.keepRow(row, y, board.w, board.h)
                ink.row(row, y)
                top.setPixels(row, 0, row.size, 0, y, row.size, 1)
            }
            if (!PuppetLook.standsAlone(bodyInk, ink.box)) {
                val under = IntArray(body.width)
                for (y in 0 until top.height) {
                    top.getPixels(row, 0, row.size, 0, y, row.size, 1)
                    body.getPixels(under, 0, under.size, 0, y, under.size, 1)
                    PuppetLook.overRow(under, row)
                    top.setPixels(row, 0, row.size, 0, y, row.size, 1)
                }
            }
            return encode(top)
        } finally {
            top.recycle()
        }
    }

    fun close() = body.recycle()

    private fun decode(png: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(png, 0, png.size, BitmapFactory.Options().apply { inMutable = true; inScaled = false })
            ?: throw IllegalStateException("The picture could not be made.")

    private fun encode(b: Bitmap): ByteArray = ByteArrayOutputStream().also {
        if (!b.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IllegalStateException("The picture could not be made.")
    }.toByteArray()
}
