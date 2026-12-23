package cc.joycreator.joybrush.android.select

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.FileProvider
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintClipPicture
import java.io.File

/**
 * SEL-f: Copy and Cut of paint also put it on the phone's clipboard as a PNG, so it pastes into other apps (messages,
 * notes, another painting app). Joy Brush's own [PaintClipboard] stays the source for pasting inside Joy Brush (it keeps
 * the exact tiles). The picture is made off the UI thread; a failure here never touches the in-app copy, it is only logged.
 */
object SystemPaintClipboard {
    private const val FOLDER = "jb-clipboard"
    private const val NAME = "Joy Brush paint.png"

    fun offer(context: Context, clip: PaintClip) {
        val app = context.applicationContext
        Thread({
            try {
                val png = PaintClipPicture.png(clip) ?: return@Thread
                val dir = File(app.cacheDir, FOLDER).apply { mkdirs() }
                // A fresh file each time: an app still reading the last copy keeps its own.
                dir.listFiles()?.forEach { it.delete() }
                val file = File(dir, "${System.currentTimeMillis()}-$NAME")
                file.writeBytes(png)
                val uri = FileProvider.getUriForFile(app, app.packageName + ".provider", file)
                Handler(Looper.getMainLooper()).post {
                    try {
                        val board = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        board.setPrimaryClip(ClipData.newUri(app.contentResolver, "Joy Brush paint", uri))
                    } catch (e: RuntimeException) { Log.w("JoyBrushSelect", "paint not offered to other apps", e) }
                }
            } catch (e: Exception) {
                Log.w("JoyBrushSelect", "paint not offered to other apps", e)
            } catch (e: OutOfMemoryError) {
                Log.w("JoyBrushSelect", "paint too large for other apps", e)
            }
        }, "jb-clipboard-png").start()
    }
}
