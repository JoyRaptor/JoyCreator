package cc.joycreator.joybrush.android

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.DocOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.lang.reflect.InvocationTargetException

/** A drawing interrupted at the worst moment: split screen, dark mode, a call, a destination that gives out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InterruptionTest {
    /** Each of these rebuilds the screen unless the room says it handles it, and a rebuild mid-save drops the newest marks. */
    @Test fun splitScreenDarkModeAndTextSizeDoNotRebuildTheRoom() {
        val manifest = sequenceOf("../app/src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map { File(it) }.first { it.isFile }.readText()
        for (screen in listOf("cc.joycreator.joybrush.android.JoyBrushActivity", "cc.joycreator.joybrush.android.picture.NewDrawingActivity")) {
            val entry = manifest.substringAfter("android:name=\"$screen\"").substringBefore(">")
            val handled = entry.substringAfter("android:configChanges=\"", "").substringBefore("\"").split("|")
            for (change in listOf("orientation", "screenSize", "smallestScreenSize", "screenLayout", "uiMode", "density",
                    "fontScale", "keyboard", "keyboardHidden", "navigation", "locale", "layoutDirection")) {
                assertTrue("$screen rebuilds on $change", change in handled)
            }
        }
    }

    @Test fun aStrokeUnderTheFingerIsKeptWhenTheScreenGoes() {
        val controller = Robolectric.buildActivity(JoyBrushActivity::class.java).setup()
        val view = JoyBrushActivity::class.java.getDeclaredField("canvas")
            .also { it.isAccessible = true }.get(controller.get()) as JbCanvasView
        view.preset = BrushPreset(id = "fill", name = "Fill", engine = "fill", size = Param(12f), smoothing = 0f)
        JbCanvasView::class.java.declaredMethods.single { it.name == "startStroke" && it.parameterCount == 2 }
            .also { it.isAccessible = true }.invoke(view, false, null)
        assertTrue(view.strokeInProgress)
        var finished = 0
        view.onStrokeEnded = {
            finished++
            // Both a kept and a thrown-away stroke end here; only a kept one comes through finishStroke.
            assertTrue("the stroke was thrown away, not kept",
                Thread.currentThread().stackTrace.any { it.methodName == "finishStroke" })
        }
        controller.pause()
        assertFalse("the stroke was left for Android to cancel", view.strokeInProgress)
        assertEquals(1, finished)
    }

    private class Destination : ContentProvider() {
        val deleted = ArrayList<String>()
        lateinit var file: File
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri) = "application/octet-stream"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int { deleted.add(uri.toString()); return 1 }
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            if (method == "android:deleteDocument") deleted.add(method)
            return Bundle()
        }
        // Read-only, so the first byte written into it fails, as a full card does part-way through.
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    @Test fun aCopyThatFailsPartWayDoesNotLeaveAFileThatLooksFinished() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).get()
        val provider = Destination()
        provider.file = File(activity.cacheDir, "half.joybrush").apply { writeBytes(ByteArray(0)) }
        provider.attachInfo(activity, ProviderInfo().apply { authority = "interrupted.copy" })
        ShadowContentResolver.registerProviderInternal("interrupted.copy", provider)
        val contents = JbContents(DocOps.newDocument("d", "Copy", 1, 1) { java.util.UUID.randomUUID().toString() }, emptyMap(), emptyMap())
        val writeCopy = JoyBrushActivity::class.java.getDeclaredMethod("writeCopy", Uri::class.java, JbContents::class.java)
            .apply { isAccessible = true }
        val problem = try { writeCopy.invoke(activity, Uri.parse("content://interrupted.copy/document/1"), contents); null }
            catch (e: InvocationTargetException) { e.targetException }
        assertTrue("the failure must come back to the save", problem != null)
        assertEquals("the cut-off file is taken away", 1, provider.deleted.size)
    }

    @Test fun anExportAsksWhereWhenTheJoyFolderHasGone() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        // Chosen, but Android no longer lets us write there (card out, folder renamed, permission taken back).
        activity.getSharedPreferences("joy_folder", 0).edit().putString("tree_uri", "content://gone.folder/tree/x").commit()
        JoyBrushActivity::class.java.getDeclaredMethod("launch", android.content.Intent::class.java, Int::class.javaPrimitiveType)
            .also { it.isAccessible = true }.invoke(activity, android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT), 4104)
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, shadowOf(activity).nextStartedActivity?.action)
    }

    @Test fun backWhileAnExportIsBeingMadeDoesNotDropIt() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        JoyBrushActivity::class.java.getDeclaredMethod("saveCopyTo", Uri::class.java)
            .also { it.isAccessible = true }.invoke(activity, Uri.parse("content://somewhere/copy"))
        @Suppress("DEPRECATION") activity.onBackPressed()
        assertFalse("the screen closed and the export went with it", activity.isFinishing)
    }

    /** The folder goes while the export is being written: the finished file must survive to be saved elsewhere. */
    @Test fun anExportTheFolderRefusesIsKept() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).get()
        val staged = cc.joycreator.joybrush.android.board.FolderExport.stage(activity.cacheDir, "Board 1.psd")
        staged.writeBytes(ByteArray(64) { 1 })
        val refused = try { cc.joycreator.joybrush.android.board.FolderExport.file(activity, staged); false }
            catch (e: Exception) { true }
        assertTrue("no folder is chosen, so it must be refused", refused)
        assertTrue("the finished export was thrown away", staged.isFile)
    }

    /** A picture picked in Android's own picker comes back while the drawing is still being opened again. */
    @Test fun aPickedPictureWaitsForTheDrawingToOpenInsteadOfBeingDropped() {
        val controller = Robolectric.buildActivity(JoyBrushActivity::class.java).setup()
        val activity = controller.get()
        val field = { name: String -> JoyBrushActivity::class.java.getDeclaredField(name).also { it.isAccessible = true } }
        val view = field("canvas").get(activity) as JbCanvasView
        JbCanvasView::class.java.getDeclaredField("pageW").also { it.isAccessible = true }.setInt(view, 100)
        field("loadingDrawing").setBoolean(activity, true)
        var opens = 0
        val source = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
            override fun getType(uri: Uri) = "image/png"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor { opens++; throw java.io.FileNotFoundException("test") }
        }
        source.attachInfo(activity, ProviderInfo().apply { authority = "picked.picture" })
        ShadowContentResolver.registerProviderInternal("picked.picture", source)
        JoyBrushActivity::class.java.getDeclaredMethod("importPictures", List::class.java, Int::class.javaPrimitiveType, Pair::class.java)
            .also { it.isAccessible = true }.invoke(activity, listOf(Uri.parse("content://picked.picture/1")), 0, null)
        shadowOf(Looper.getMainLooper()).idle()
        field("loadingDrawing").setBoolean(activity, false)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        val io = Class.forName("cc.joycreator.joybrush.android.JoyBrushActivityKt").getDeclaredField("referenceIo")
            .also { it.isAccessible = true }.get(null) as java.util.concurrent.ExecutorService
        io.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue("the picked picture was thrown away", opens > 0)
    }
}
