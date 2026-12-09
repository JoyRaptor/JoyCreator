package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.export.*
import cc.joycreator.joybrush.core.render.*
import kotlin.test.*
import javax.imageio.ImageIO
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt
import org.w3c.dom.Node

class SceneAnimExportTest {
    private var n=0
    private fun id()="export-${++n}"
    private fun sceneGif(board: Board, fullLoop: Boolean = false, warnings: MutableList<String> = arrayListOf()): ByteArray {
        val doc=JbDocument(id="d",name="Scene",boards=listOf(board),layers=emptyList())
        var result: ByteArray?=null
        SceneAnimExportRunner.write(JbContents(doc,emptyMap(),emptyMap()),SceneAnimExportPlan.build(doc,fullLoop),true,false,
            AnimFileSink { _,_,bytes -> result=bytes },onWarning={ warnings.add(it) })
        return result ?: error("No GIF was written")
    }
    private fun delaysCs(bytes: ByteArray): List<Int> = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
        val reader=ImageIO.getImageReadersByFormatName("gif").next()
        try {
            reader.input=input
            (0 until reader.getNumImages(true)).map { i ->
                val tree=reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0")
                fun control(node: Node): Node? {
                    if(node.nodeName == "GraphicControlExtension") return node
                    for(j in 0 until node.childNodes.length) control(node.childNodes.item(j))?.let { return it }
                    return null
                }
                control(tree)!!.attributes.getNamedItem("delayTime").nodeValue.toInt()
            }
        } finally { reader.dispose() }
    }
    @Test fun staticOneSecondAt60FpsIsOneGifFrameWithOneSecondDelay() {
        val board=Board("clip","Clip",BoardKind.ANIMATION,RectPx(0,0,1,1),fps=60f,
            frames=listOf(Frame("f",holdFrames=60)),currentFrameId="f")
        val warnings=arrayListOf<String>()
        val bytes=sceneGif(board,warnings=warnings)
        assertEquals(listOf(100),delaysCs(bytes))
        assertTrue(warnings.any { "50 frames per second" in it })
    }
    @Test fun gifUsesCumulativeCentisecondBoundariesInsteadOfRoundingEveryDrawing() {
        val board=Board("clip","Clip",BoardKind.ANIMATION,RectPx(0,0,1,1),fps=24f,
            frames=List(24) { Frame("f-$it") },currentFrameId="f-0")
        val delays=delaysCs(sceneGif(board))
        assertEquals(List(24) { i -> ((i+1)*100.0/24).roundToInt()-(i*100.0/24).roundToInt() },delays)
        assertEquals(100,delays.sum())
    }
    @Test fun gifSplitsLongHoldsWithoutLosingAOneCentisecondTail() {
        val board=Board("clip","Clip",BoardKind.ANIMATION,RectPx(0,0,1,1),fps=999000f/655360f,
            frames=listOf(Frame("f",holdFrames=999)),currentFrameId="f")
        assertEquals(listOf(65_534,2),delaysCs(sceneGif(board)))
    }
    @Test fun fullLoopDoesNotLoopGifWhenEveryClipEndsWithHold() {
        val board=Board("clip","Clip",BoardKind.ANIMATION,RectPx(0,0,1,1),end="hold",
            frames=listOf(Frame("f")),currentFrameId="f")
        assertFalse(sceneGif(board,true).toString(Charsets.ISO_8859_1).contains("NETSCAPE2.0"))
    }
    @Test fun independentClipsAndBlankRenderCorrectPixelsAndKeepSavedFrames() {
        var d=DocOps.newDocument("doc","Scene",4,4,::id)
        val bottom=d.layers.single().copy(id="bg",name="Sky")
        val top=Layer("ch","Character",LayerKind.PAINT,cels=listOf(Cel("ch-shared")))
        d=BoardDocumentOps.createAnimation(d.copy(layers=listOf(bottom,top),activeLayerId="ch"),"Walk",RectPx(0,0,2,2),::id).doc
        val walk=d.boards.last()
        d=BoardDocumentOps.createAnimation(d.copy(activeLayerId="bg"),"Sky",RectPx(1,1,2,2),::id).doc
        val sky=d.boards.last()
        d=d.copy(boards=d.boards.map { when(it.id) { walk.id -> it.copy(fps=12f,end="blank"); sky.id -> it.copy(fps=24f,frames=it.frames.map { f -> f.copy(holdFrames=3) }); else -> it } })
        fun colour(r:Int,g:Int,b:Int)=ByteArray(256*256*4).also { out -> for(i in out.indices step 4) { out[i]=r.toByte();out[i+1]=g.toByte();out[i+2]=b.toByte();out[i+3]=255.toByte() } }
        val wc=d.layers.first { it.id=="ch" }.regions.first { it.boardId==walk.id }.frameCel.values.first()
        val sc=d.layers.first { it.id=="bg" }.regions.first { it.boardId==sky.id }.frameCel.values.first()
        val contents=JbContents(d,mapOf(Triple("ch",wc,"0_0") to colour(255,0,0),Triple("bg",sc,"0_0") to colour(0,255,0)),emptyMap())
        val plan=SceneAnimExportPlan.build(d)
        val files=ArrayList<AnimFile>()
        SceneAnimExportRunner.write(contents,plan,false,false,AnimFileSink { name,mime,bytes -> files += AnimFile(name,mime,bytes) })
        val first=ImageIO.read(ByteArrayInputStream(files.first().bytes))
        val last=ImageIO.read(ByteArrayInputStream(files[2].bytes))
        assertEquals(0xffff0000.toInt(),first.getRGB(1,1)); assertEquals(0xff00ff00.toInt(),last.getRGB(1,1))
        assertEquals(0,last.getRGB(0,0),"blank suppresses the character instead of showing its saved frame")
        assertEquals(walk.currentFrameId,d.boards.first { it.id==walk.id }.currentFrameId)
        assertEquals("timing.csv",files.last().name)
    }
    /** TWEEN-LIVE (TWN-c): Play all carries a clip's in-betweens, drawn from the engine's redrawn tiles, as the screen plays them. */
    private fun tweenScene(): Pair<JbContents, Triple<String,String,String>> {
        val base=JbDocument(id="d",name="D",boards=listOf(Board("page","Page",BoardKind.CANVAS,RectPx(0,0,512,512))),
            layers=listOf(Layer("paint","Paint",LayerKind.PAINT,cels=listOf(Cel("shared")))))
        var k=0
        var doc=RegionDocumentOps.create(base,"Clip",RectPx(0,0,256,256)) { "t-${++k}" }.doc
        val clip=doc.boards.last().id
        doc=RegionDocumentOps.addFrame(doc,clip,NewFrame.BLANK) { "t-${++k}" }.doc
        val first=doc.boards.last().frames.first().id
        doc=RegionDocumentOps.setTween(RegionDocumentOps.setHold(doc,clip,first,4),clip,first,true)
        val cel=doc.layers.single().regions.single().frameCel.getValue(first)
        val key=Triple("paint",cel,DocOps.key(0,0))
        val red=ByteArray(256*256*4).also { a -> for(i in a.indices step 4) { a[i]=255.toByte(); a[i+3]=255.toByte() } }
        return JbContents(doc,mapOf(key to red),emptyMap()) to key
    }
    private fun pngFrames(c: JbContents, tiles: SceneTweenTiles?, warnings: MutableList<String> = arrayListOf()): List<AnimFile> {
        val files=ArrayList<AnimFile>()
        SceneAnimExportRunner.write(c,SceneAnimExportPlan.build(c.doc),false,false,AnimFileSink { n,m,b -> files += AnimFile(n,m,b) },
            onWarning={ warnings.add(it) },tweenTiles=tiles)
        return files.filter { it.name.endsWith(".png") }
    }
    @Test fun playAllCarriesEveryInBetweenOfATweeningClip() {
        val (c,key)=tweenScene()
        val asked=ArrayList<Double>()
        val blue=ByteArray(256*256*4).also { a -> for(i in a.indices step 4) { a[i+2]=255.toByte(); a[i+3]=255.toByte() } }
        val frames=pngFrames(c,{ _,s -> asked += s.fraction; mapOf(key to blue) })
        assertEquals(5,frames.size)
        assertEquals(listOf(0.25,0.5,0.75),asked,"one engine redraw per in-between, never for the frame itself")
        val rgb=frames.map { ImageIO.read(ByteArrayInputStream(it.bytes)).getRGB(10,10) }
        assertEquals(0xffff0000.toInt(),rgb[0],"tick 0 is the frame itself")
        assertEquals(List(3) { 0xff0000ff.toInt() },rgb.subList(1,4),"ticks 1-3 are the in-betweens")
        assertEquals(0,rgb[4],"the blank next frame")
    }
    @Test fun playAllWithoutTheEngineSaysTweensExportPlain() {
        val (c,_)=tweenScene()
        val warnings=arrayListOf<String>()
        val rgb=pngFrames(c,null,warnings).map { ImageIO.read(ByteArrayInputStream(it.bytes)).getRGB(10,10) }
        assertEquals(List(4) { 0xffff0000.toInt() },rgb.subList(0,4))
        assertTrue(warnings.any { "plain frames" in it })
    }
    @Test fun aGifKeepsEachInBetweenAsItsOwnPicture() {
        val (c,key)=tweenScene()
        var gif: ByteArray?=null
        SceneAnimExportRunner.write(c,SceneAnimExportPlan.build(c.doc),true,false,AnimFileSink { _,_,b -> gif=b },
            tweenTiles={ _,_ -> mapOf(key to null) })
        assertEquals(5,delaysCs(gif!!).size,"frame, three in-betweens, blank: none merged as a repeat")
    }
    @Test fun gifLoopFlagFollowsClipEnd() {
        val b=Board("clip","Clip",BoardKind.ANIMATION,RectPx(0,0,1,1),frames=listOf(Frame("f")),currentFrameId="f")
        val layer=Layer("l","Layer",LayerKind.PAINT,cels=listOf(Cel("c")),animatedIn=b.id,frameCel=mapOf("f" to "c"))
        for(end in BoardEnd.ALL) {
            val board=b.copy(end=end); val d=JbDocument(id="d",name="D",boards=listOf(board),layers=listOf(layer))
            val bytes=AnimExportRunner.encodeOne(AnimFormat.GIF,JbContents(d,emptyMap(),emptyMap()),b.id,AnimExport.plan(board,"Clip"),false).single().bytes
            assertEquals(end in listOf("loop","pingpong"),bytes.toString(Charsets.ISO_8859_1).contains("NETSCAPE2.0"),end)
        }
    }
}
