package cc.joycreator.joybrush.android.board

import android.app.Activity
import android.app.Dialog
import android.content.ContentResolver
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import cc.joycreator.joybrush.androidkit.io.*
import cc.joycreator.joybrush.core.chrome.BoardChromeIdentity
import cc.joycreator.joybrush.core.chrome.BoardChromeLayout
import cc.joycreator.joybrush.core.chrome.BoardExportLayout as Export
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.export.AnimExport
import cc.joycreator.joybrush.core.render.MAX_REGION_PX
import java.io.File
import java.util.UUID

/** K6 host: presentation is shared; file writing remains serialized by the Activity's save queue. */
class BoardExportCoordinator(private val activity: Activity,
    private val choose: (BoardExportRequest, String, String) -> Unit,
    private val refusal: (String) -> Unit,
    private val frost: (android.graphics.Canvas,android.view.View) -> Unit = { _,_ -> },
    private val refreshBackdrop: (() -> Unit) -> Unit = {},
    /** The sheet's parts each time they are placed, and none once it has closed (BRD-sheet). */
    private val covering: (List<android.view.View>) -> Unit = {}) {
    private var dialog: Dialog? = null
    private val panels=BoardPanels(activity)

    fun dismiss() { panels.close(); dialog?.dismiss(); dialog = null }

    fun show(doc: JbDocument, boardId: String) {
        dismiss()
        val board = doc.boards.firstOrNull { it.id == boardId } ?: return refusal("That board no longer exists")
        if(board.kind !in listOf(BoardKind.CANVAS,BoardKind.ANIMATION,BoardKind.SPRITE,BoardKind.DOCUMENT))
            return refusal("This board's export is not connected yet")
        val animated = board.kind == BoardKind.ANIMATION
        val frames = if(animated) board.frames.map { it.id } else listOf(board.id)
        if(frames.isEmpty()) return refusal("This Animation board has no frames")
        var scope = if(animated) Export.Scope.ANIMATION else Export.Scope.BOARD
        var format = when(board.kind) { BoardKind.ANIMATION -> Export.Format.GIF; BoardKind.SPRITE -> Export.Format.SPRITE_SHEET; else -> Export.Format.PNG }
        var start = frames.first(); var end = frames.last()
        val density = activity.resources.displayMetrics.density
        val dp = { value: Int -> (value*density+.5f).toInt() }
        val sheet = ExportChoiceSheet(activity)
        val paper = CheckBox(activity).apply {
            textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START   // right to left, an English name stood beside the next box
            text = "Include paper"; setTextColor(Color.WHITE)
            isChecked = doc.paper.includeInExport && !doc.paper.screenTransparent
            isEnabled = !doc.paper.screenTransparent
            contentDescription = "Include paper in exported images"
            setPadding(paddingLeft, 0, dp(12), 0)   // the words ran into the backing's right edge
        }
        cc.joycreator.joybrush.android.chrome.ChromeKit(activity).surface(paper,12f)
        // For Studio the paper goes by where the drawing lands until the person taps the box (StudioPaper.onPaper).
        val own = activity.getSharedPreferences(cc.joycreator.joybrush.android.CHROME_PREFS, Activity.MODE_PRIVATE)
        val pickKey = cc.joycreator.joybrush.android.PREF_STUDIO_PAPER_PICK + doc.id
        val forFile = paper.isChecked
        var fileChoice: Boolean? = null
        fun followPaper() {
            if(doc.paper.screenTransparent) return
            val studio = format == Export.Format.STUDIO
            val pick = own.getString(pickKey, null)
            paper.isChecked = if(studio) pick == "on" else fileChoice ?: forFile
            paper.text = if(studio && pick == null) "Paper: automatic" else "Include paper"
        }
        paper.setOnClickListener {
            if(format == Export.Format.STUDIO) own.edit().putString(pickKey, if(paper.isChecked) "on" else "off").apply()
            else fileChoice = paper.isChecked
            followPaper()
        }
        val container = FrameLayout(activity)
        container.addView(paper, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,dp(36),Gravity.TOP).apply { leftMargin = dp(14) })
        container.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(236),Gravity.BOTTOM))
        lateinit var refresh: () -> Unit
        fun editRange() {
            panels.formValidated("Frames 1–${frames.size}",listOf("First frame" to "${frames.indexOf(start)+1}","Last frame" to "${frames.indexOf(end)+1}"),
                { values ->
                    val a=values[0].toIntOrNull(); val b=values[1].toIntOrNull()
                    if(a == null || b == null || a !in 1..frames.size || b !in a..frames.size) "Choose a range from 1 to ${frames.size}" else null
                }) { values ->
                start=frames[values[0].toInt()-1]; end=frames[values[1].toInt()-1]; refresh()
            }
        }
        sheet.host = object : ExportChoiceSheet.Host {
            override fun frost(canvas: android.graphics.Canvas,element: BoardChromeLayout.Element) = frost(canvas,sheet)
            override fun refused(reason: String) = refusal(reason)
            override fun scope(board: BoardChromeIdentity, scope: Export.Scope) {
                if(board.boardId != boardId) return
                selectScope(scope)
            }
            private fun selectScope(next: Export.Scope) {
                scope = next
                format = when { next == Export.Scope.ALL_IMAGES -> Export.Format.PNG
                    next == Export.Scope.FRAME -> if(format in Export.stillFormats) format else Export.Format.PNG
                    animated && format in Export.stillFormats -> Export.Format.GIF                    else -> format }
                refresh()
                if(next == Export.Scope.RANGE) editRange()
            }
            override fun format(board: BoardChromeIdentity, format: Export.Format) { if(board.boardId == boardId) selectFormat(format) }
            private fun selectFormat(next: Export.Format) { format = next; refresh() }
            override fun export(choice: Export.Choice) {
                try {
                    val request = BoardExportRequest.capture(doc,choice,paper.isChecked)
                    val base = AnimExport.safeBaseName(board.name)
                    val still = request.format.pictureFormat()
                    val mime = if(request.format == Export.Format.GIF) "image/gif" else still?.mime ?: "image/png"
                    val extension = if(request.format == Export.Format.GIF) ".gif" else still?.extension ?: ".png"
                    dismiss(); choose(request,base + if(request.folder) "" else extension,mime)
                } catch(e: Exception) { refusal(e.message ?: "Could not prepare this export") }
            }
        }
        refresh = {
            followPaper()
            val scopes = when(board.kind) {
                BoardKind.ANIMATION -> listOf(Export.Scope.ANIMATION,Export.Scope.RANGE,Export.Scope.FRAME)
                BoardKind.CANVAS -> listOf(Export.Scope.BOARD,Export.Scope.ALL_IMAGES)
                else -> listOf(Export.Scope.BOARD)
            }
            val formats = when {
                scope == Export.Scope.FRAME -> Export.stillFormats
                // Owner, 16 Nov: a plain image board had only "export to a file". It goes to Studio too, as a picture
                // (one board at a time; "All image boards" stays a file export). Studio always gets the PNG.
                // P028: JPEG and WebP beside PNG for a single picture; under "All image boards" they stay greyed (PNG files).
                board.kind == BoardKind.CANVAS -> if(scope == Export.Scope.BOARD) Export.stillFormats + Export.Format.STUDIO
                    else Export.stillFormats
                board.kind == BoardKind.SPRITE -> listOf(Export.Format.SPRITE_SHEET,Export.Format.SPRITE_LAB)
                else -> Export.chipFormats
            }
            val count = when(scope) {
                Export.Scope.FRAME -> 1; Export.Scope.RANGE -> frames.indexOf(end)-frames.indexOf(start)+1; else -> frames.size
            }
            val cellPixels = board.rect.w.toLong()*board.rect.h
            val decoded = when(format) {
                Export.Format.GIF -> cellPixels*count
                Export.Format.SPRITE_SHEET, Export.Format.STUDIO, Export.Format.SPRITE_LAB -> if(animated) {
                    val cols = AnimExport.sheetCols(count)
                    cellPixels*(count + ((count.toLong()+cols-1)/cols)*cols)
                } else cellPixels*2
                else -> cellPixels
            }
            // A still picture of an image board renders in bands, so it holds what one picture can (a page from a
            // photo, A4 at 300 dpi). Everything else is still one render.
            val banded = board.kind == BoardKind.CANVAS && format in Export.stillFormats
            val oneRender = if(banded) ExportPicture.MAX_PICTURE_PX else MAX_REGION_PX
            val limit = if(format in Export.stillFormats) oneRender else MAX_REGION_PX*2L
            val available = if(scope in Export.stillScopes) formats.toSet() else formats.toSet() - Export.Format.JPEG - Export.Format.WEBP
            val width = container.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            sheet.show(Export.Input(BoardChromeLayout.Rect(0f,0f,width.toFloat(),dp(236).toFloat()),density,
                board.id,board.name,frames,board.currentFrameId ?: frames.first(),start,end,board.rect.w,board.rect.h,
                if(animated) board.fps.toInt().toString() else "",doc.layers.size,(decoded.toDouble()/limit).toFloat().coerceIn(0f,1f),
                scope,format,scopes.toSet(),available,decoded <= limit && cellPixels <= oneRender,
                rangePreviewStart = frames.indexOf(start).toFloat()/frames.size,
                rangePreviewEnd = (frames.indexOf(end)+1).toFloat()/frames.size,
                displayedScopes = scopes,displayedFormats = formats,
                cellCount=board.grid?.let { it.cols*it.rows }))
            refreshBackdrop { sheet.invalidateBackdrop() }
        }
        dialog = Dialog(activity).apply {
            setContentView(container,ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(272)))
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setOnDismissListener { closed ->
                panels.close(); sheet.stopInteractions()
                // A sheet opened again straight away has its own say.
                if(dialog == null || dialog === closed) covering(emptyList())
            }
            show()
            window?.setGravity(Gravity.BOTTOM)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        container.viewTreeObserver.addOnGlobalLayoutListener { if(container.isShown) covering(listOf(sheet,paper)) }
        container.post { refresh() }
    }

    fun showScene(doc: JbDocument) {
        dismiss()
        val board=doc.boards.firstOrNull { it.kind == BoardKind.ANIMATION } ?: return refusal("Add an Animation clip to export Play all")
        panels.menu("Export Play all",listOf("Longest clip", "Full loop (up to 600 frames)")) { length ->
            try {
                val plan=cc.joycreator.joybrush.core.export.SceneAnimExportPlan.build(doc,length == 1)
                panels.menu(if(plan.capped) "Full loop capped at 600 frames" else "${plan.previews.size} frames",listOf("GIF (up to 50 fps)", "PNG frames")) { format ->
                    val request=BoardExportRequest(doc.id,board.id,board.kind,Export.Scope.ANIMATION,
                        if(format == 0) Export.Format.GIF else Export.Format.PNG_FRAMES,
                        board.currentFrameId,null,null,board.frames.map { it.id },emptyList(),
                        doc.paper.includeInExport && !doc.paper.screenTransparent,
                        scene=true,fullLoop=length == 1,sceneSignature=BoardExportRequest.sceneSignature(doc))
                    dismiss(); choose(request,if(format == 0) "Play all.gif" else "Play all","image/${if(format == 0) "gif" else "png"}")
                }
            } catch(e:Exception) { refusal(e.message ?: "Could not prepare Play all export") }
        }
    }

    companion object {
        fun save(request: BoardExportRequest) = Bundle().apply {
            putString("document",request.documentId); putString("board",request.boardId)
            putString("kind",request.kind.name); putString("scope",request.scope.name); putString("format",request.format.name)
            putString("frame",request.frameId); putString("start",request.startId); putString("end",request.endId)
            putStringArrayList("frames",ArrayList(request.frameIds)); putStringArrayList("images",ArrayList(request.imageIds))
            putBoolean("paper",request.includePaper)
            putBoolean("scene",request.scene); putBoolean("fullLoop",request.fullLoop); putString("sceneSignature",request.sceneSignature)
            putString("playMode",request.playMode.name)
        }
        fun restore(bundle: Bundle?): BoardExportRequest? = try {
            bundle?.let { BoardExportRequest(it.getString("document")!!,it.getString("board")!!,
                BoardKind.valueOf(it.getString("kind")!!),Export.Scope.valueOf(it.getString("scope")!!),Export.Format.valueOf(it.getString("format")!!),
                it.getString("frame"),it.getString("start"),it.getString("end"),it.getStringArrayList("frames")!!.toList(),
                it.getStringArrayList("images")!!.toList(),it.getBoolean("paper"),
                playMode = it.getString("playMode")?.let { m -> cc.joycreator.joybrush.core.anim.PlayMode.valueOf(m) } ?: cc.joycreator.joybrush.core.anim.PlayMode.LOOP,
                scene = it.getBoolean("scene"), fullLoop = it.getBoolean("fullLoop"), sceneSignature = it.getString("sceneSignature")) }
        } catch(_: Exception) { null }

        /** A fresh subfolder avoids overwriting files from earlier exports or somebody else's work.
         * Return actual encoder warnings for the host's UI-thread completion message. A GIF can
         * acquire a Full loop cap only after its cadence is reduced, after the picker was shown. */
        fun write(resolver: ContentResolver, uri: Uri, contents: JbContents, request: BoardExportRequest, cache: File,
            progress: (Int,Int) -> Unit = { _, _ -> },
            /** TWEEN-LIVE: the live engine's in-between tiles for this board; null exports no tweens (a tween clip is refused). */
            tweenTiles: ((cc.joycreator.joybrush.core.anim.TweenFrameSample) -> Map<Triple<String,String,String>,ByteArray?>)? = null,
            /** TWEEN-LIVE: Play all's in-betweens for every clip; null when no clip tweens. */
            sceneTweenTiles: SceneTweenTiles? = null,
            /** Told when the bytes start and which folder was made, for an export the app is closed in the middle of. */
            note: ExportNote? = null): List<String> =
            // One file: the save screen has already made it empty. A refusal (the drawing changed, a frame range gone,
            // content this export cannot draw) or a failed copy removes it, so no empty or cut-off picture is left
            // under the chosen name (EXP 12-16). A folder export removes its own half-made folder below.
            // A file the person already had there and chose to write over is not empty: a refusal leaves it as it was.
            if(request.folder) stageAndWrite(resolver,uri,contents,request,cache,progress,tweenTiles,sceneTweenTiles,note)
            else ExportWrite.orRemove({ ExportNote.isEmpty(resolver,uri) && removeChosen(resolver,uri) }) {
                stageAndWrite(resolver,uri,contents,request,cache,progress,tweenTiles,sceneTweenTiles,note)
            }

        /** Removes the single file at [uri] that the save screen made; true when it went. */
        private fun removeChosen(resolver: ContentResolver, uri: Uri): Boolean = runCatching {
            when(uri.scheme) {
                ContentResolver.SCHEME_CONTENT -> DocumentsContract.deleteDocument(resolver,uri)
                ContentResolver.SCHEME_FILE -> File(requireNotNull(uri.path)).delete()
                else -> false
            }
        }.getOrDefault(false)

        private fun stageAndWrite(resolver: ContentResolver, uri: Uri, contents: JbContents, request: BoardExportRequest, cache: File,
            progress: (Int,Int) -> Unit,
            tweenTiles: ((cc.joycreator.joybrush.core.anim.TweenFrameSample) -> Map<Triple<String,String,String>,ByteArray?>)?,
            sceneTweenTiles: SceneTweenTiles?, note: ExportNote?): List<String> {
            val warnings=linkedSetOf<String>()
            val tween=tweenTiles?.let { TweenExportRenderer(it) { w -> warnings.add(w) } }
            // DOC-1h: a document board exports its page as shown, under the paint.
            val page = contents.doc.boards.firstOrNull { it.id == request.boardId && it.kind == BoardKind.DOCUMENT }
                ?.let { DocBoardPageExport.underlay(it) }
            BoardExport.stage(contents,request,cache,onWarning = { warnings.add(it) },onFrame = progress,tweenRenderer = tween,
                sceneTweens = sceneTweenTiles, pageUnderlay = page).use { staged ->
                if(!request.folder) {
                    require(staged.files.size == 1)
                    val made = staged.files.single().file
                    ExportWrite.write(made, { resolver.openOutputStream(uri,"wt")?.also { note?.writing(uri,made.length()) } },
                        { ExportNote.sizeOf(resolver,uri) }, { removeChosen(resolver,uri) }, note?.before(uri))
                } else {
                    val parent = DocumentsContract.buildDocumentUriUsingTree(uri,DocumentsContract.getTreeDocumentId(uri))
                    val base = if(request.scene) "Play all" else AnimExport.safeBaseName(contents.doc.boards.first { it.id == request.boardId }.name)
                    val folder = DocumentsContract.createDocument(resolver,parent,DocumentsContract.Document.MIME_TYPE_DIR,
                        "$base export ${UUID.randomUUID().toString().take(8)}") ?: throw JbArchiveException("the export folder could not be created")
                    note?.folder(uri,folder)
                    var written = 0
                    try {
                        staged.files.forEach { file ->
                            val child = DocumentsContract.createDocument(resolver,folder,file.mime,file.file.name)
                                ?: throw JbArchiveException("${file.file.name} could not be created")
                            val output = resolver.openOutputStream(child,"wt") ?: throw JbArchiveException("${file.file.name} could not be opened")
                            output.use { out -> file.file.inputStream().use { it.copyTo(out) } }
                            written++
                        }
                    } catch(e: Exception) {
                        val removed = try { DocumentsContract.deleteDocument(resolver,folder) } catch(_: Exception) { false }
                        throw JbArchiveException("Wrote $written of ${staged.files.size} files. " +
                            if(removed) "The incomplete export was removed. ${e.message}" else "An incomplete export folder remains. ${e.message}")
                    }
                }
            }
            return warnings.toList()
        }
    }
}
