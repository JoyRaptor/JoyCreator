package cc.joycreator.joybrush.android.picture

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.util.Log
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.library.DrawingLibrary
import java.io.File

/**
 * EVD-d / EVD-a / EVD-q: the door for a new drawing. A plain New ([intent]) makes a screen-size page at once, with
 * no question, so a quick sketch costs no extra tap. "New at size…" and a hold on New ([atSize]) show the pop-up
 * over whatever was behind: the page sizes of [NewDrawingSizes] (the screen first), "From a photo…" (the photo
 * becomes the bottom layer at its own size), and a few fixed pages. A picture another screen hands over
 * ([EXTRA_PICTURE]: Share-in's and the Library's "Paint in JoyBrush") makes a drawing at its size straight away. It
 * makes the drawing, opens JoyBrush and leaves; nothing of it shows.
 */
class NewDrawingActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return   // the photo picker's answer comes to onActivityResult
        val given = pictureOf(intent) ?: debugPicture()
        if (given != null) { make(Plan.Picture(given)); return }
        if (intent?.getBooleanExtra(EXTRA_ASK_SIZE, false) != true) { make(Plan.Screen); return }
        val sizes = NewDrawingSizes.choices
        JbPopups.ask(this, JbAsk.Kind.MENU)
            .title("New drawing")
            .items(sizes.map { it.label }) { i -> choose(sizes[i]) }
            .onCancel { finish() }
            .show()
    }

    private fun choose(c: NewDrawingSizes.Choice) {
        when (c.id) {
            NewDrawingSizes.SCREEN -> make(Plan.Screen)
            NewDrawingSizes.PHOTO -> askForPhoto()
            else -> make(Plan.Sized(c.w, c.h))
        }
    }

    private fun askForPhoto() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try { startActivityForResult(pick, REQUEST_PHOTO) }
        catch (_: ActivityNotFoundException) { JbPopups.note(this, "This phone has no way to pick a photo."); finish() }
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PHOTO) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { finish(); return }
        make(Plan.Picture(uri))
    }

    private sealed interface Plan {
        object Screen : Plan
        class Sized(val w: Int, val h: Int) : Plan
        class Picture(val uri: Uri) : Plan
    }

    private fun make(plan: Plan) {
        val app = applicationContext
        Thread({
            val (go, problem) = try { open(app, plan) } catch (_: OutOfMemoryError) {
                null to "This phone ran out of memory reading that photo. Try a smaller one."
            } catch (e: Exception) { Log.w(TAG, "new drawing not made", e); null to null }
            runOnUiThread {
                // Back pressed while it was being made: it is in the list, and nothing failed.
                if (go == null) JbPopups.note(app, problem ?: "A new drawing could not be made. Your phone may be out of space.")
                else if (!isFinishing) startActivity(go)
                finish()
            }
        }, "jb-new-drawing").start()
    }

    /** File thread: the drawing made and the intent that opens it, or why not. */
    private fun open(context: Context, plan: Plan): Pair<Intent?, String?> = when (plan) {
        Plan.Screen -> DrawingLibrary.create(context)?.let { DrawingLibrary.openIntent(context, it) } to null
        is Plan.Sized -> SizedDrawing.empty(context, plan.w, plan.h, null) to null
        is Plan.Picture -> {
            val read = PictureDecode.decode(context.contentResolver, plan.uri, NewDrawingSizes.MAX_SIDE)
            // a page no bigger than one exported picture: a 12-megapixel photo is made a little smaller
            val bmp = read?.let { r ->
                val (pw, ph) = NewDrawingSizes.photoPage(r.width, r.height)
                if (pw == r.width && ph == r.height) r
                else android.graphics.Bitmap.createScaledBitmap(r, pw, ph, true).also { if (it !== r) r.recycle() }
            }
            if (bmp == null) null to "That photo could not be read."
            else try {
                val name = PictureDecode.name(context.contentResolver, plan.uri) ?: "Photo"
                Log.i(TAG, "new drawing from a picture: ${bmp.width}x${bmp.height}")
                SizedDrawing.fromPicture(context, bmp, name) to null
            } finally { bmp.recycle() }
        }
    }

    /** Debug builds only: a picture in the app's own files folder, so a test can make a drawing from it with no picker. */
    private fun debugPicture(): Uri? {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
        val name = intent?.getStringExtra(EXTRA_TEST_PICTURE)?.takeIf { it.isNotBlank() } ?: return null
        val f = File(getExternalFilesDir(null) ?: return null, name)
        return if (f.isFile) Uri.fromFile(f) else null.also { Log.w(TAG, "test picture missing: $f") }
    }

    companion object {
        private const val TAG = "JoyBrushImport"
        private const val REQUEST_PHOTO = 4131

        /** A picture link (Uri) to make the drawing from, with no question. */
        const val EXTRA_PICTURE = "cc.joycreator.joybrush.extra.PICTURE"
        /** Ask the page size first (the pop-up). Without it a new drawing is the screen's size at once (EVD-q). */
        const val EXTRA_ASK_SIZE = "cc.joycreator.joybrush.extra.ASK_SIZE"
        /** Debug builds: a file name in the app's external files folder (tests). */
        const val EXTRA_TEST_PICTURE = "jb_test_picture"

        /** A plain New: a screen-size drawing at once. */
        @JvmStatic fun intent(context: Context): Intent = Intent(context, NewDrawingActivity::class.java)

        /** "New at size…": the page-size pop-up first. */
        @JvmStatic fun atSize(context: Context): Intent = intent(context).putExtra(EXTRA_ASK_SIZE, true)

        @JvmStatic fun fromPicture(context: Context, picture: Uri): Intent =
            intent(context).putExtra(EXTRA_PICTURE, picture).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        @Suppress("DEPRECATION")
        private fun pictureOf(i: Intent?): Uri? = i?.getParcelableExtra(EXTRA_PICTURE) as? Uri
    }
}
