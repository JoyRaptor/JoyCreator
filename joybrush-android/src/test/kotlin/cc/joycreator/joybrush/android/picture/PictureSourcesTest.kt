package cc.joycreator.joybrush.android.picture

import android.content.Intent
import android.provider.MediaStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** DAY-2: photos come from the phone's photo picker, not a file browser. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PictureSourcesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun thePhotoPickerIsAskedFirstAndTheFileBrowserLast() {
        for (sdk in listOf(29, 33, 36)) {
            val ways = PictureSources.photos(12, sdk)
            assertTrue("$sdk", ways.first().action!!.endsWith("PICK_IMAGES"))
            assertTrue("several at once on $sdk", ways.dropLast(1).all { i -> i.extras!!.keySet().any { it.endsWith("PICK_IMAGES_MAX") && i.getIntExtra(it, 0) == 12 } })
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, ways.last().action)
            assertTrue(ways.last().getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        }
        assertEquals(MediaStore.ACTION_PICK_IMAGES, PictureSources.photos(12, 33).first().action)
    }

    @Test fun theCamerasOldFilesGoAndTheNewestStay() {
        val now = 10_000_000_000L
        val old = PictureSources.freshShot(folder.root, now - 7_200_000).apply { writeText("a"); setLastModified(now - 7_200_000) }
        val recent = File(old.parentFile, "photo-recent.jpg").apply { writeText("b"); setLastModified(now - 60_000) }
        val next = PictureSources.freshShot(folder.root, now)
        assertFalse(old.exists()); assertTrue("one still being laid down stays", recent.exists())
        assertTrue(next != recent && next.parentFile!!.isDirectory)
    }
}
