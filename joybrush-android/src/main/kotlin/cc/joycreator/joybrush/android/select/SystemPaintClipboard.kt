package cc.joycreator.joybrush.android.select

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.FileProvider
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintClipPicture
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.SelectionMask
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * SEL-f: Copy and Cut of paint or lines also put a PNG of them on the phone's clipboard, so they paste into other apps
 * (messages, notes, another painting app). Joy Brush's own [PaintClipboard] and [LineSelectionClipboard] stay the source for
 * pasting inside Joy Brush (exact tiles, editable lines). The picture is made off the UI thread; a failure here never
 * touches the in-app copy. The newest copy always wins, and when it can't be offered the older picture is taken back, so
 * another app never pastes something copied before it.
 */
object SystemPaintClipboard {
    private const val FOLDER = "jb-clipboard"
    private const val LABEL = "Joy Brush "
    private const val LINES = "lines"
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "jb-clipboard-png").apply { isDaemon = true } }
    private val newest = AtomicInteger()

    fun offer(context: Context, clip: PaintClip) = offer(context, "paint") { clip }

    /** The copied lines alone, as the pixels they are drawn with. */
    fun offerLines(context: Context, tiles: Map<Long, ByteArray>) = offer(context, LINES) {
        PaintClip(tiles, SelectionMask.rect(RectPx(0, 0, 1, 1))).ink?.let { PaintClip(tiles, SelectionMask.rect(it)) }
    }

    /** [uri], one of ours, is a picture of copied lines. */
    fun isLines(uri: Uri): Boolean = uri.lastPathSegment?.endsWith("$LABEL$LINES.png") == true

    private fun offer(context: Context, what: String, clip: () -> PaintClip?) {
        val app = context.applicationContext
        val mine = newest.incrementAndGet()
        worker.execute {
            if (mine != newest.get()) return@execute
            val uri = try { clip()?.let(PaintClipPicture::png)?.let { write(app, it, what) } }
                catch (e: Exception) { Log.w("JoyBrushSelect", "$what not offered to other apps", e); null }
                catch (e: OutOfMemoryError) { Log.w("JoyBrushSelect", "$what too large for other apps", e); null }
            Handler(Looper.getMainLooper()).post {
                if (mine != newest.get()) return@post
                try {
                    val board = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    if (uri != null) board.setPrimaryClip(ClipData.newUri(app.contentResolver, LABEL + what, uri))
                    else if (Build.VERSION.SDK_INT >= 28 && board.primaryClipDescription?.label?.startsWith(LABEL) == true) board.clearPrimaryClip()
                } catch (e: RuntimeException) { Log.w("JoyBrushSelect", "$what not offered to other apps", e) }
            }
        }
    }

    /** A fresh file each time; the last few stay for an app still reading one. */
    private fun write(app: Context, png: ByteArray, what: String): Uri {
        val dir = File(app.cacheDir, FOLDER).apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() }
        val file = File(dir, "${System.currentTimeMillis()}-$LABEL$what.png")
        file.writeBytes(png)
        return FileProvider.getUriForFile(app, app.packageName + ".provider", file)
    }
}
