package cc.joycreator.joybrush.androidkit.gl

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MED-d: the program constructor's saved-binary path, with a fake driver and store (not a GPU result). */
class GlProgramBinariesTest {
    private class Store : GlProgramBinaryStore {
        val map = HashMap<String, GlProgramBinary>()
        val forgotten = mutableListOf<String>()
        override fun read(key: String) = map[key]
        override fun write(key: String, binary: GlProgramBinary) { map[key] = binary }
        override fun forget(key: String) { forgotten += key; map.remove(key) }
    }

    private class Driver(var identity: String? = "adreno|1") : GlProgramDriver {
        var binaryOk = true
        var shadersMade = 0
        var hinted = 0
        val loaded = mutableListOf<Int>()
        val deleted = mutableListOf<Pair<String, Int>>()
        private var nextProgram = 20
        private val fromBinary = HashSet<Int>()
        override fun current() = true
        override fun createShader(type: Int) = 10 + shadersMade++
        override fun compile(shader: Int, source: String) {}
        override fun shaderCompiled(shader: Int) = true
        override fun shaderLog(shader: Int) = ""
        override fun createProgram() = nextProgram++
        override fun attach(program: Int, shader: Int) {}
        override fun link(program: Int) {}
        override fun linked(program: Int) = program !in fromBinary || binaryOk
        override fun programLog(program: Int) = ""
        override fun deleteShader(shader: Int) { deleted += "shader" to shader }
        override fun deleteProgram(program: Int) { deleted += "program" to program }
        override fun binaryIdentity() = identity
        override fun hintRetrievable(program: Int) { hinted++ }
        override fun loadBinary(program: Int, binary: GlProgramBinary) { fromBinary += program; loaded += program }
        override fun binaryOf(program: Int) = GlProgramBinary(0x8E21, byteArrayOf(1, 2, program.toByte()))
    }

    private fun build(d: Driver, s: Store, frag: String = "fragment") =
        GlProgramConstruction.build("vertex", frag, "binary test", d, s)

    @Test fun aSecondBuildOfTheSamePairLoadsTheSavedBinaryAndCompilesNothing() {
        val s = Store()
        val first = Driver()
        build(first, s)
        assertEquals(2, first.shadersMade); assertEquals(1, first.hinted); assertEquals(1, s.map.size)
        val second = Driver()
        val p = build(second, s)
        assertEquals(0, second.shadersMade)
        assertEquals(listOf(p), second.loaded)
        assertTrue(second.deleted.isEmpty())
    }

    @Test fun aRefusedBinaryIsForgottenThenCompiledAndSavedAgain() {
        val s = Store()
        build(Driver(), s)
        val key = s.map.keys.single()
        val d = Driver().apply { binaryOk = false }
        val p = build(d, s)
        assertEquals(listOf(key), s.forgotten)
        assertEquals(listOf("program" to 20, "shader" to 10, "shader" to 11), d.deleted)
        assertEquals(21, p)
        assertEquals(2, d.shadersMade)
        assertEquals(p.toByte(), s.map.getValue(key).bytes.last())
    }

    @Test fun anEditedShaderOrAnotherDriverNeverLoadsAnOldBinary() {
        val s = Store()
        build(Driver(), s)
        val edited = Driver()
        build(edited, s, frag = "fragment v2")
        assertEquals(2, edited.shadersMade); assertTrue(edited.loaded.isEmpty())
        val newDriver = Driver("adreno|2")
        build(newDriver, s)
        assertEquals(2, newDriver.shadersMade); assertTrue(newDriver.loaded.isEmpty())
        assertEquals(3, s.map.size)
        assertNotEquals(GlProgramBinaries.key("a", "v", "f"), GlProgramBinaries.key("a", "vf", ""))
    }

    @Test fun aDriverWithoutBinariesNeitherReadsNorWrites() {
        val s = Store()
        val d = Driver(identity = null)
        build(d, s); build(d, s)
        assertEquals(4, d.shadersMade); assertEquals(0, d.hinted); assertTrue(s.map.isEmpty())
    }

    @Test fun theFileStoreRoundTripsDropsDamagedFilesAndKeepsUnderItsCap() {
        val dir = Files.createTempDirectory("jb-binaries").toFile()
        try {
            val store = FileProgramBinaryStore(dir, capBytes = 250)
            store.write("a", GlProgramBinary(7, ByteArray(100) { it.toByte() }))
            val back = store.read("a")!!
            assertEquals(7, back.format); assertContentEquals(ByteArray(100) { it.toByte() }, back.bytes)
            assertNull(store.read("missing"))

            File(dir, "b.bin").writeBytes(byteArrayOf(1, 2, 3))
            assertNull(store.read("b")); assertFalse(File(dir, "b.bin").exists())

            File(dir, "a.bin").setLastModified(1_000)
            File(dir, "old.bin").writeBytes(ByteArray(200)); File(dir, "old.bin").setLastModified(2_000)
            FileProgramBinaryStore(dir, capBytes = 250).write("c", GlProgramBinary(7, ByteArray(10)))
            assertFalse(File(dir, "a.bin").exists()) // oldest went first
            assertTrue(File(dir, "c.bin").exists())
        } finally { dir.deleteRecursively() }
    }
}
