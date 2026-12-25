package cc.joycreator.joybrush.android.picture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * DAY-2: where a picture comes from. The phone's own photo picker shows the newest photos at once, needs no permission and
 * takes several; the file browser it replaced (12-25) opens on folders and stays for pictures kept among files.
 */
object PictureSources {
    /** AndroidX's name for the picker a phone maker or Google Play services brings to Android 12 and older. */
    private const val BACKPORT = "androidx.activity.result.contract.action.PICK_IMAGES"
    private const val BACKPORT_MAX = "androidx.activity.result.contract.extra.PICK_IMAGES_MAX"
    private const val PLAY = "com.google.android.gms.provider.action.PICK_IMAGES"
    private const val PLAY_MAX = "com.google.android.gms.provider.extra.PICK_IMAGES_MAX"

    /** The ways to ask for photos, best first; a phone without one answers with the next. The last is on every phone. */
    fun photos(most: Int, sdk: Int = Build.VERSION.SDK_INT): List<Intent> = buildList {
        if (sdk >= 33) add(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*").putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, most))
        else {
            add(Intent(BACKPORT).setType("image/*").putExtra(BACKPORT_MAX, most))
            add(Intent(PLAY).setType("image/*").putExtra(PLAY_MAX, most))
        }
        add(files())
    }

    /** The file browser: pictures in folders, on a card, in a cloud drive. */
    fun files(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

    /** A new file for the camera to write; photos taken before, long since on their layers, go. */
    fun freshShot(cache: File, now: Long): File {
        val folder = File(cache, "camera").apply { mkdirs() }
        folder.listFiles()?.filter { now - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
        return File(folder, "photo-$now.jpg")
    }

    fun camera(context: Context, into: File): Intent {
        val link: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", into)
        return Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, link)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = android.content.ClipData.newRawUri("photo", link) }
    }

    private const val KEEP_MS = 60 * 60 * 1000L
}
