package cc.joycreator.joybrush.core.chrome

/**
 * JBO-10 (12-22, emulator walk job_photo): a photo opens on its own layer with an empty one above it in hand, so the paint
 * stays safe. Smudging, warping or erasing there did nothing and said nothing. This says where the paint is.
 */
object EmptyLayerHint {
    enum class Does(val word: String) { SMUDGE("smudge"), WARP("warp"), ERASE("erase") }

    /** The sentence, or null when the layer in hand has paint, or when no visible layer has any (a blank page needs no telling). */
    fun sentence(does: Does, paintHere: Boolean, paintOnAnotherVisible: Boolean): String? =
        if (paintHere || !paintOnAnotherVisible) null
        else "There is nothing on this layer to ${does.word}. The paint is on another layer: open Layers and tap it."
}
