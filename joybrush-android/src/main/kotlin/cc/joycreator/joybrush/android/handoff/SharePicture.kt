package cc.joycreator.joybrush.android.handoff

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * JBF-1: the drawing as one picture to another app (a message, an email, a photo app) through Android's share sheet.
 * The picture is a file of its own in the cache (FolderExport.stage, which clears old ones), so sharing needs no
 * Joy Creator folder and no save screen.
 */
object SharePicture {
    /** Android's share sheet for the finished [picture]. The chosen app may read it, nothing else. */
    fun chooser(context: Context, picture: File): Intent {
        val link = FileProvider.getUriForFile(context, "${context.packageName}.provider", picture)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, link)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(picture.name, link)
        return Intent.createChooser(send, "Share this picture").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
