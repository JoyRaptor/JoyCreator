package cc.joycreator.joybrush.androidkit.gl

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * MED-d (12-11): linked shader programs kept as the driver's own binaries in the app's storage, so a start after an app
 * update loads them instead of compiling. The phone's shader cache is emptied by every install, and refilling it took two
 * starts (Note 9 queue 118: the first wash waited 1.3 s on both). A binary that the driver refuses (new driver, new
 * shader source) just falls back to compiling, and is replaced.
 */
class GlProgramBinary(val format: Int, val bytes: ByteArray)

interface GlProgramBinaryStore {
    fun read(key: String): GlProgramBinary?
    fun write(key: String, binary: GlProgramBinary)
    fun forget(key: String)
}

object GlProgramBinaries {
    /** Set once by the canvas with its app folder; null = compile every time. */
    @Volatile @JvmStatic var store: GlProgramBinaryStore? = null
    /** Bench `jb_gl_binaries` A/B; shipped true. */
    @Volatile @JvmStatic var enabled = true
    @Volatile @JvmStatic var loaded = 0
    @Volatile @JvmStatic var compiled = 0

    fun active(): GlProgramBinaryStore? = if (enabled) store else null

    /** One key per driver and exact shader pair (sources hashed, so an edited shader never loads an old binary). */
    fun key(identity: String, vertex: String, fragment: String): String {
        val d = MessageDigest.getInstance("SHA-256")
        for (part in arrayOf(identity, vertex, fragment)) { d.update(part.toByteArray(Charsets.UTF_8)); d.update(0) }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}

/** One file per program in [dir]; the oldest-used are dropped when the folder passes [capBytes]. */
class FileProgramBinaryStore(private val dir: File, private val capBytes: Long = 24L shl 20) : GlProgramBinaryStore {
    private var pruned = false

    private fun file(key: String) = File(dir, "$key.bin")

    override fun read(key: String): GlProgramBinary? {
        val f = file(key)
        if (!f.isFile) return null
        return try {
            val b = DataInputStream(f.inputStream().buffered()).use { s ->
                if (s.readInt() != MAGIC) return@use null
                val format = s.readInt()
                val n = s.readInt()
                if (n <= 0 || n.toLong() != f.length() - HEADER) return@use null
                GlProgramBinary(format, ByteArray(n).also { s.readFully(it) })
            }
            if (b == null) f.delete() else f.setLastModified(System.currentTimeMillis())
            b
        } catch (_: Exception) { f.delete(); null }
    }

    override fun write(key: String, binary: GlProgramBinary) {
        try {
            if (!pruned) { pruned = true; prune() }
            dir.mkdirs()
            val tmp = File(dir, "$key.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { s ->
                s.writeInt(MAGIC); s.writeInt(binary.format); s.writeInt(binary.bytes.size); s.write(binary.bytes)
            }
            if (!tmp.renameTo(file(key))) tmp.delete()
        } catch (_: Exception) { /* a lost binary only means compiling next time */ }
    }

    override fun forget(key: String) { file(key).delete() }

    private fun prune() {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        files.filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        var total = files.filter { it.exists() }.sumOf { it.length() }
        for (f in files.filter { it.exists() }.sortedBy { it.lastModified() }) {
            if (total <= capBytes) break
            total -= f.length(); f.delete()
        }
    }

    private companion object {
        const val MAGIC = 0x4A425042 // "JBPB"
        const val HEADER = 12L
    }
}
