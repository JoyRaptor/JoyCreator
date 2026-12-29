package cc.joycreator.joybrush.androidkit.io

import java.io.InputStream

/**
 * Opens the packaged paper, grain and watercolour pictures (`/joybrush/assets/...`).
 *
 * Two homes, one reader (SHOW-1, Play's 200 MB limit): the debug and side-loaded APKs carry the pictures inside this
 * library's jar, so the class loader finds them (the JVM tests do the same). The Play bundle leaves them out of the
 * base module and ships them in an install-time asset pack, which Android merges into the app's AssetManager at the
 * same relative path (`joybrush/assets/...`). The app installs [fallback] once at start-up; the class loader is always
 * asked first, so nothing changes where the jar still holds the files.
 */
object PackagedAssets {
    /** Reads a relative path (no leading slash) from Android assets. Null when the file is not there. */
    @Volatile
    var fallback: ((String) -> InputStream?)? = null

    /** [absolutePath] is the class-loader form, e.g. `/joybrush/assets/paper/catalogue.json`. */
    fun open(absolutePath: String): InputStream? {
        PackagedAssets::class.java.getResourceAsStream(absolutePath)?.let { return it }
        val read = fallback ?: return null
        return try { read(absolutePath.removePrefix("/")) } catch (_: Exception) { null }
    }
}
