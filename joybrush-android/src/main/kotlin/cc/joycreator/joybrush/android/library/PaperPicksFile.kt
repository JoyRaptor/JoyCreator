package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.paper.PaperFlags
import com.fadcam.joyfolder.JoyFolder
import java.io.File

/** STUB (failing-first commit): the real file store lands in the next commit. */
class PaperPicksFile(private val privateFile: File, private val folder: () -> JoyFolder?) {
    var flags: PaperFlags = PaperFlags.EMPTY
        private set
    var folderFileUnreadable = false
        private set
    fun load(): PaperFlags = flags
    fun save(next: PaperFlags) { }
}
