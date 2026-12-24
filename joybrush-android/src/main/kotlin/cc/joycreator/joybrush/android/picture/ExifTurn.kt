package cc.joycreator.joybrush.android.picture

/**
 * What a photo's stored EXIF orientation (1 to 8) asks for, used on Android 7 and 8 where the decoder does not do it
 * itself: mirror left to right first, then turn clockwise by [degrees].
 */
data class ExifTurn(val mirror: Boolean, val degrees: Int) {
    companion object {
        fun of(orientation: Int): ExifTurn = when (orientation) {
            2 -> ExifTurn(true, 0)
            3 -> ExifTurn(false, 180)
            4 -> ExifTurn(true, 180)
            5 -> ExifTurn(true, 270)
            6 -> ExifTurn(false, 90)
            7 -> ExifTurn(true, 90)
            8 -> ExifTurn(false, 270)
            else -> ExifTurn(false, 0)
        }
    }
}
