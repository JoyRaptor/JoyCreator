package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.DrawingHistory
import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Versions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The versions JoyBrush keeps of a drawing ([DrawingVersions]) when that drawing is deleted: they join its versions in the
 * person's folder, which go to Trash with it and come back with it, and JoyBrush has them again once it is put back.
 */
internal object PutAwayVersions {
    /** In the drawing list: the ids of drawings deleted here, so only those get versions back (not a whole library). */
    const val KEY = "putAway"
    private const val MOST = 200

    /** Moves [working]'s versions beside [rel]'s. Each is deleted here only once its copy is in the folder. Folder I/O. */
    fun toFolder(jf: JoyFolder, rel: String, working: File) {
        val directory = DrawingVersions.directory(working)
        for (version in DrawingHistory.list(directory)) {
            version.inputStream().use { Versions.add(jf, rel, DrawingVersions.timeOf(version), it) }
            version.delete()
        }
        directory.deleteRecursively()   // only their little pictures are left
    }

    /** Copies [rel]'s newest versions in the folder to [working]'s own. One that fails is still in the folder. Folder I/O. */
    fun fromFolder(jf: JoyFolder, rel: String, working: File) {
        val directory = DrawingVersions.directory(working)
        for (version in Versions.list(jf.fs, rel).take(DrawingVersions.KEEP)) {
            if (!directory.isDirectory && !directory.mkdirs()) return
            val copy = File(directory, "${version.at}-${UUID.randomUUID()}.joybrush")
            val part = File(directory, copy.name + ".part")
            try {
                jf.fs.open(version.rel).use { from -> part.outputStream().use { from.copyTo(it) } }
                part.renameTo(copy)
            } finally {
                part.delete()
            }
        }
    }

    fun note(index: JSONObject, id: String?) {
        if (id.isNullOrEmpty()) return
        val had = index.optJSONArray(KEY) ?: JSONArray()
        val ids = (0 until had.length()).map { had.optString(it) }.filter { it != id } + id
        index.put(KEY, JSONArray(ids.takeLast(MOST)))
    }

    fun wasPutAway(index: JSONObject, id: String): Boolean {
        val had = index.optJSONArray(KEY) ?: return false
        return (0 until had.length()).any { had.optString(it) == id }
    }
}
