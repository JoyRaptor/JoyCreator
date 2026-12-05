package cc.joycreator.joybrush.android.library

import android.app.Activity
import android.content.Intent
import cc.joycreator.joybrush.android.chrome.PaperSheetView
import cc.joycreator.joybrush.core.paper.PaperFlag
import cc.joycreator.joybrush.core.paper.PaperFlags
import com.fadcam.joyfolder.android.JoyFolderHome
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Paper sheet's picks (owner, 12-05). Flags change at once on the UI thread; each change is written on the folder
 * thread in order. [reload] picks up a hand edit of the file each time the sheet opens.
 */
class PaperPicksHost(private val activity: Activity) : PaperSheetView.Picks {
    private val file = PaperPicksFile(File(activity.filesDir, "paper-picks.json")) { JoyFolderHome.open(activity) }
    private var flags = PaperFlags.EMPTY
    private var edits = 0
    /** Called on the UI thread after a reload changed what the sheet shows. */
    var onChanged: (() -> Unit)? = null

    fun reload() {
        val asked = edits
        JoyFolderHome.io().execute {
            val read = file.load()
            activity.runOnUiThread {
                // A flag tapped while the file was being read is newer than the file: keep it.
                if (edits == asked && !activity.isDestroyed) { flags = read; onChanged?.invoke() }
            }
        }
    }

    override fun flags(): PaperFlags = flags

    override fun set(id: String, name: String, flag: PaperFlag?) {
        flags = flags.set(id, name, flag, today())
        edits++
        val snapshot = flags
        JoyFolderHome.io().execute { file.save(snapshot) }
    }

    override fun share() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "My paper picks")
            putExtra(Intent.EXTRA_TEXT, this@PaperPicksHost.flags.shareText(today()))
        }
        activity.startActivity(Intent.createChooser(send, "Share my paper picks"))
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
