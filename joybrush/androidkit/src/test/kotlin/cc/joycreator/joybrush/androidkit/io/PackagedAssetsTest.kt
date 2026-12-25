package cc.joycreator.joybrush.androidkit.io

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The Play build keeps JoyBrush's pictures in a pack beside the app (SH1-c); every other build inside the library. */
class PackagedAssetsTest {
    @After fun back() { PackagedAssets.fallback = null }

    @Test fun aPictureOnlyThePackHasIsReadFromThePack() {
        PackagedAssets.fallback = { path -> if (path == "joybrush/assets/paper/only_in_the_pack.png") "pack".byteInputStream() else null }
        assertEquals("pack", PackagedAssets.open("/joybrush/assets/paper/only_in_the_pack.png")!!.use { it.reader().readText() })
        assertNull(PackagedAssets.open("/joybrush/assets/paper/nowhere.png"))
    }

    @Test fun theLibraryIsAskedFirst() {
        PackagedAssets.fallback = { "pack".byteInputStream() }
        assertNotNull(PaperResources.shipped.surfaces.firstOrNull())
        assert(PackagedAssets.open("/joybrush/assets/paper/catalogue.json")!!.use { it.reader().readText() }.length > 100)
    }

    /** A picture read straight from the library is missing in the Play build, and nobody would notice until it shipped. */
    @Test fun nobodyReadsThePicturesPastTheDoor() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "joybrush/assets/paper").isDirectory }
        val past = listOf("joybrush/androidkit/src/main", "joybrush/core/src", "joybrush-android/src/main", "app/src/main/java").flatMap { d ->
            File(root, d).walk().filter { (it.extension == "kt" || it.extension == "java") && "Test" !in it.path }
                .filter { Regex("getResource(AsStream)?\\(\\s*\"/?joybrush/assets").containsMatchIn(it.readText()) }.map { it.name }.toList()
        }
        assertEquals(emptyList<String>(), past)
    }
}
