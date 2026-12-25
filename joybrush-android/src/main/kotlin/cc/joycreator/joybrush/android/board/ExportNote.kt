package cc.joycreator.joybrush.android.board

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The exports being made right now, written down (12-24). Android's save screen makes the file before the picture is made and
 * it can only be written in place, so JoyBrush closed part-way (swept away, out of memory, a flat battery) left an empty or
 * cut-off file under the person's chosen name and nobody said so. The next time JoyBrush opens, [leftOver] takes such a file
 * away and says which export has to be made again. A file is removed only when it is known to be cut off: empty, or shorter
 * than what was being written. One the person had there before, not yet written over, is never touched.
 */
class ExportNote(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("joybrush_exports_in_hand", Context.MODE_PRIVATE)
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    /** [uri] is being exported. Asked nothing of the place itself, which may be slow: this is written before anything else. */
    fun begin(uri: Uri) {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT)   // so the file can still be reached after a restart
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        change { it.put(JSONObject().put("uri", uri.toString()).put("run", RUN)) }
    }

    /** The first of [length] bytes is about to go to [uri]: from now on what was there before is gone. */
    fun writing(uri: Uri, length: Long) = each(uri) { it.put("length", length) }

    /** The new [folder] made for the files of the export to the place [uri]. */
    fun folder(uri: Uri, folder: Uri) = each(uri) { it.put("folder", folder.toString()) }

    /** It is over, well or badly: nothing is owed for [uri]. */
    fun end(uri: Uri) {
        change { all -> for (i in all.length() - 1 downTo 0) if (all.getJSONObject(i).getString("uri") == uri.toString()) all.remove(i) }
        if (uri.scheme == ContentResolver.SCHEME_CONTENT && !DocumentsContract.isTreeUri(uri))
            runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }

    /** What an earlier run of the app left half done, cleaned up: one sentence for each. Asked once, it is forgotten. */
    fun leftOver(sizeOf: (Uri) -> Long? = ::size, nameOf: (Uri) -> String? = ::name, remove: (Uri) -> Boolean = ::remove): List<String> {
        val said = ArrayList<String>()
        val old = ArrayList<JSONObject>()
        read().let { all -> for (i in 0 until all.length()) all.getJSONObject(i).let { if (it.optString("run") != RUN) old += it } }
        for (note in old) {
            val uri = Uri.parse(note.getString("uri"))
            val name = nameOf(uri)?.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "Your export"
            val again = "Your drawing is safe, so export it again whenever you like."
            val closed = "$name wasn't finished, because JoyBrush was closed while it was being exported."
            val folder = note.optString("folder").takeIf { it.isNotEmpty() }?.let(Uri::parse)
            val length = note.optLong("length", -1L)
            when {
                uri.scheme == ContentResolver.SCHEME_FILE -> { uri.path?.let { File(it).parentFile?.deleteRecursively() }; said += "$closed $again" }
                folder != null -> said += if (remove(folder)) "$closed Its half-made folder was removed. $again" else "$closed Delete its half-made folder. $again"
                else -> {
                    val size = sizeOf(uri)
                    when {
                        length >= 0 && size == length -> Unit   // it was all there: only the "exported" was missed
                        size == null -> said += "$closed If the file is there, it is cut off: delete it. $again"
                        length < 0 && size > 0 -> said += "$closed $again"   // what was there before it, untouched
                        remove(uri) -> said += "$closed The cut-off file was removed. $again"
                        else -> said += "$closed The file is cut off: delete it. $again"
                    }
                }
            }
            end(uri)
        }
        return said
    }

    private fun size(uri: Uri): Long? = sizeOf(resolver, uri)
    private fun remove(uri: Uri): Boolean = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)

    private fun name(uri: Uri): String? = when {
        uri.scheme == ContentResolver.SCHEME_FILE -> uri.lastPathSegment
        DocumentsContract.isTreeUri(uri) -> null
        else -> runCatching { resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
    }

    private fun each(uri: Uri, edit: (JSONObject) -> Unit) =
        change { all -> for (i in 0 until all.length()) all.getJSONObject(i).let { if (it.getString("uri") == uri.toString()) edit(it) } }

    private fun read(): JSONArray = try { JSONArray(prefs.getString(KEY, "[]")) } catch (_: Exception) { JSONArray() }
    /** Written to disk before it returns: what comes next may be the end of the app. */
    private fun change(edit: (JSONArray) -> Unit) = synchronized(LOCK) { val all = read(); edit(all); prefs.edit().putString(KEY, all.toString()).commit(); Unit }

    companion object {
        private const val KEY = "in_hand"
        private val LOCK = Any()
        /** This run of the app; a note with another one is from a run that ended without finishing. */
        internal var RUN: String = UUID.randomUUID().toString()

        /** The empty file at [uri] taken away; a file with anything in it is left alone. */
        fun removeEmpty(resolver: ContentResolver, uri: Uri): Boolean =
            isEmpty(resolver, uri) && runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)

        /** Whether the file at [uri] is the empty one the save screen made: never one the person already had there. */
        fun isEmpty(resolver: ContentResolver, uri: Uri): Boolean = sizeOf(resolver, uri) == 0L

        /** How long the file at [uri] is; null when the place cannot say or be reached. */
        fun sizeOf(resolver: ContentResolver, uri: Uri): Long? =
            if (uri.scheme == ContentResolver.SCHEME_FILE) uri.path?.let(::File)?.takeIf { it.isFile }?.length()
            else runCatching { resolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull()?.takeIf { it >= 0L }
    }
}
