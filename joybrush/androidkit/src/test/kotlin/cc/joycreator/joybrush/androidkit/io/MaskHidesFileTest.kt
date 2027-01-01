package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.androidkit.layers.FlattenPlan
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.layers.LayerStack
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** JB-maskselect, in the files: only the save with such a mask is a version 19, also among the earlier versions and for a restore. */
class MaskHidesFileTest {
    private fun drawing(hides: Boolean, mask: Boolean = hides): JbContents {
        var next = 0
        val base = DocOps.newDocument("drawing", "drawing", 128, 96) { "id${next++}" }
        val layer = base.layers.single()
        val cel = layer.cels.single().copy(tiles = listOf("0_0"))
        val layers = listOf(layer.copy(cels = listOf(cel), mask = if (mask) Cel("mask", listOf("0_0")) else null, maskHides = hides))
        val tiles = HashMap<Triple<String, String, String>, ByteArray>()
        tiles[Triple(layer.id, cel.id, "0_0")] = ByteArray(TILE_BYTES) { -1 }
        if (mask) tiles[Triple(layer.id, "mask", "0_0")] = ByteArray(TILE_BYTES) { -1 }
        return JbContents(base.copy(version = DocOps.versionForWords(base.version, layers), layers = layers), tiles, emptyMap())
    }

    private fun inDirectory(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("joybrush-mask-").toFile()
        try { test(dir) } finally { dir.walkBottomUp().forEach { it.delete() } }
    }

    private fun versionOf(file: File): Int = JbArchive.open(file).doc.also { assertEquals(it.version == 19, it.layers.any { l -> l.maskHides }) }.version

    @Test fun eachSaveHasTheVersionItNeeds() = inDirectory { dir ->
        val file = File(dir, "hen.joybrush")
        val recovery = DrawingRecovery(File(dir, "joybrush-recovery-x.joybrush"))
        JbArchive.save(file, drawing(hides = true)); recovery.rememberWorking(file)
        assertEquals(19, versionOf(file))
        recovery.read("drawing").let { assertEquals(19, it.doc.version); DeferredMedia.release(it) }
        val earlier = assertNotNull(DrawingVersions.keep(file, 0L))
        // The mask deleted, and saved again: this file is an 18, and so is what a restore gives; the earlier version still has its mask.
        JbArchive.save(file, drawing(hides = false)); recovery.rememberWorking(file)
        assertEquals(18, versionOf(file))
        recovery.read("drawing").let { assertEquals(18, it.doc.version); DeferredMedia.release(it) }
        assertEquals(19, versionOf(earlier))
        assertEquals(19, versionOf(File(file.path + ".bak")))
    }

    @Test fun aRestoreOfAnOpenedDrawingHasItToo() = inDirectory { dir ->
        val recovery = DrawingRecovery(File(dir, "joybrush-recovery-x.joybrush"))
        for (hides in listOf(true, false)) {
            val opened = drawing(hides, mask = true)
            recovery.rememberOpened(opened)
            recovery.read("drawing").let { assertEquals(opened.doc, it.doc); assertEquals(if (hides) 19 else 18, it.doc.version); DeferredMedia.release(it) }
        }
    }

    @Test fun flattenedItIsAnOrdinaryDrawingAgain() {
        val stack = LayerStack.single("a", "a").withMask("a", true, hides = true).add("b")
        val flat = (FlattenPlan.decide(stack, discardHidden = false) { FlattenPlan.Facts() } as FlattenPlan.Result.Flatten).after
        assertTrue(flat.layers.none { it.maskHides || it.hasMask }, flat.toString())
    }

    /** This app's own 19 is not "from a newer app": it opens, by itself and when a save of it was cut short before its last move. */
    @Test fun itsOwnNewestIsNotNewer() = inDirectory { dir ->
        val file = File(dir, "hen.joybrush")
        JbArchive.save(file, drawing(hides = true))
        assertEquals(19, versionOf(file))
        assertFalse(JbArchive.isNewer(file))
        assertFalse(JbArchive.isNewer(file.inputStream()))
        assertNotNull(DrawingHistory.readWorking(file)).let { assertEquals(19, it.contents.doc.version); assertFalse(it.recoveredBackup); DeferredMedia.release(it.contents) }
        assertTrue(file.renameTo(File(dir, "hen.joybrush.tmp")))
        assertNotNull(DrawingHistory.readWorking(file)).let { assertEquals(19, it.contents.doc.version); DeferredMedia.release(it.contents) }
    }

    /** What an app does with a file newer than it reads: says so, and leaves it as it lies. */
    @Test fun aNewerFileIsRefusedInWordsAndLeftAlone() = inDirectory { dir ->
        val file = File(dir, "hen.joybrush")
        JbArchive.save(file, drawing(hides = true))
        val newer = File(dir, "newer.joybrush")
        java.util.zip.ZipFile(file).use { zip ->
            java.util.zip.ZipOutputStream(newer.outputStream()).use { out ->
                for (e in zip.entries()) {
                    var bytes = zip.getInputStream(e).readBytes()
                    if (e.name == "document.json") bytes = bytes.toString(Charsets.UTF_8).replace("\"version\": 19", "\"version\": 20").toByteArray()
                    val put = java.util.zip.ZipEntry(e.name)
                    if (e.method == java.util.zip.ZipEntry.STORED) {
                        put.method = java.util.zip.ZipEntry.STORED; put.size = e.size; put.crc = e.crc
                    }
                    out.putNextEntry(put); out.write(bytes); out.closeEntry()
                }
            }
        }
        val before = newer.readBytes()
        val said = assertFailsWith<JbArchiveException> { DrawingHistory.readWorking(newer) }.message.orEmpty()
        assertTrue("document is from a newer Joy Brush (version 20, this build reads 19)" in said, said)
        assertContentEquals(before, newer.readBytes())
    }
}
