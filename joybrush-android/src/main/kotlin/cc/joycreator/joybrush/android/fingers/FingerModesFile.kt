package cc.joycreator.joybrush.android.fingers

import android.util.Log
import cc.joycreator.joybrush.core.input.FingerModes
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Placement

/**
 * The person's finger modes in the Joy Creator folder (JB-FINGERS): `Supplies/Brushes/Finger modes.json`, plain words, one
 * gesture a line, so they come back after a reinstall, can be edited by hand, and another room can read them. The app keeps
 * its own copy too ([FingerModesHost]); whichever was changed last wins. A file that cannot be read is set aside, never
 * overwritten. Folder thread only.
 */
class FingerModesFile(private val folder: () -> JoyFolder?) {
    private var unreadable: ByteArray? = null

    fun read(): FingerModes? {
        val jf = folder() ?: return null
        return try {
            val rel = Placement.join(Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.BRUSH, jf.roles).dir, FILE)
            if (jf.fs.stat(rel) == null) null else {
                val bytes = jf.readAll(rel)
                FingerModes.fromJson(bytes.decodeToString())
                    ?: run { unreadable = bytes; Log.w(TAG, "$rel could not be read"); null }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "$FILE could not be read from the Joy Creator folder", t)
            null
        }
    }

    fun write(modes: FingerModes) {
        val jf = folder() ?: return
        try {
            val dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.BRUSH)
            unreadable?.let {
                jf.writeAtomic(Placement.join(dir, jf.freeName(dir, "$BASE (could not read).json")), it)
                unreadable = null
            }
            jf.writeAtomic(Placement.join(dir, FILE), modes.toJson().encodeToByteArray())
        } catch (t: Throwable) {
            Log.w(TAG, "$FILE not written to the Joy Creator folder", t)
        }
    }

    companion object {
        private const val TAG = "JoyBrushFingers"
        private const val BASE = "Finger modes"
        const val FILE = "$BASE.json"
    }
}
