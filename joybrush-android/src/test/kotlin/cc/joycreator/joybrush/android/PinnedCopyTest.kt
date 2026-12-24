package cc.joycreator.joybrush.android

import android.graphics.Bitmap
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PinnedCopyTest {
    private val dir: File = Files.createTempDirectory("pin").toFile()

    @Test fun thePinnedPictureIsStillThereWithoutItsAddressAndGoesWhenUnpinned() {
        val copy = PinnedCopy(dir)
        assertNull(copy.read())
        copy.keep(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
        assertNotNull(PinnedCopy(dir).read())
        copy.forget()
        assertNull(copy.read())
    }
}
