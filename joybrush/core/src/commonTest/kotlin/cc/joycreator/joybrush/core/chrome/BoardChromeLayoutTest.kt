package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.doc.*
import kotlin.test.*

class BoardChromeLayoutTest {
    @Test fun liftedFrameMovesItsNumberAndHoldTogether() {
        val i=input().copy(selected=true,holds=listOf(2),liftedFrame=1,reducedMotion=true)
        val cell=element(i,"cell-0")
        for(id in listOf("cell-0","cell-number-0","hold-0")) {
            val e=element(i,id)
            assertEquals(BoardChromeLayout.Point(cell.rect.cx,cell.rect.cy),e.transformOrigin)
            assertEquals(-2f,e.rotationDeg); assertEquals(1.1f,e.scale)
        }
        val sprite=input(BoardKind.SPRITE).copy(selected=true,armed=true,liftedCell=0,reducedMotion=true)
        assertEquals(-3f,element(sprite,"sprite-lift").rotationDeg)
        assertEquals(1.08f,element(sprite,"sprite-lift").scale)
        assertEquals(0f,element(sprite,"sprite-cell-0").rotationDeg)
    }
    private val b=BoardChromeLayout.Rect(100f,100f,324f,226f)
    private fun input(kind:BoardKind=BoardKind.ANIMATION)=BoardChromeLayout.Input(b,1f,kind)
    private fun element(i:BoardChromeLayout.Input,id:String)=BoardChromeLayout.layout(i).elements.first { it.id==id }
    /** 12-25: a 300-frame clip built and drew 900 parts on every step of a scrub, ten of them on the screen. */
    @Test fun aLongStripListsOnlyTheFramesThatShow(){
        for(scroll in listOf(0f,5000f,13000f)) for(pen in listOf(false,true)) for(hold in listOf(1,3)) {
            val i=input().copy(selected=true,holds=List(300){hold},currentFrame=140,stripScrollPx=scroll,penDown=pen)
            val l=BoardChromeLayout.layout(i); val rects=BoardChromeLayout.frameRects(i)
            val listed=l.elements.filter { it.id.startsWith("cell-") && !it.id.startsWith("cell-number-") }.associate { it.id.removePrefix("cell-").toInt() to it.rect }
            assertTrue(listed.size<=(if(pen)30 else 10),"${listed.size} at $scroll pen $pen hold $hold")
            listed.forEach { (n,r) -> assertEquals(rects[n],r) }
            // whatever is left out cannot be seen: with its shadow it lies outside the strip
            rects.forEachIndexed { n,r -> if(n !in listed) assertTrue(r.right+7f<b.left || r.left-7f>b.right,"frame ${n+1} is missing from the strip") }
        }
    }
    @Test fun aFrameLiftedOutOfTheStripIsStillDrawn(){
        val i=input().copy(selected=true,holds=List(300){1},liftedFrame=200)
        assertEquals(BoardChromeLayout.Colour.AMBER,element(i,"cell-199").colour)
        assertEquals(300,BoardChromeLayout.frameRects(i).size)
    }
    @Test fun restKeepsAnimationOutlineAndEveryKindHasItsTab(){for(k in listOf(BoardKind.ANIMATION,BoardKind.CANVAS,BoardKind.SPRITE)){
        val l=BoardChromeLayout.layout(input(k));assertEquals(if(k==BoardKind.ANIMATION)listOf("clip-outline","kind") else listOf("kind"),l.elements.map {it.id});val r=l.elements.first {it.id=="kind"}.rect
        assertEquals(18f,r.width);assertEquals(73f,r.cx);assertEquals(119f,r.cy)
    }}
    private fun tab(i:BoardChromeLayout.Input)=BoardChromeLayout.layout(i).elements.firstOrNull { it.id=="kind" }?.rect
    private val strip=BoardChromeLayout.Rect(0f,50f,66f,300f)
    /**
     * JBW-6: a sliver of the icon stood out beside the tool strip, and the rest showed through it. JB-boardicon: left out,
     * a board near the strip had nothing to open it with after the drawing was opened again; it steps to the other side.
     */
    @Test fun aRestingIconThatWouldTouchTheStripStepsAsideWithItsTapAndNumber(){
        val under=input().copy(currentFrame=3,covers=listOf(strip))
        val l=BoardChromeLayout.layout(under)
        assertEquals(listOf("clip-outline","kind","rest-frame"),l.elements.map { it.id })
        val r=l.elements.first { it.id=="kind" }.rect
        assertEquals(351f,r.cx);assertEquals(119f,r.cy)   // as far from the right edge as it is from the left one
        assertEquals(345f,l.elements.first { it.id=="rest-frame" }.rect.left);assertEquals(131f,l.elements.first { it.id=="rest-frame" }.rect.top)
        assertFalse(l.controls.first { it.id=="kind" }.hit.intersects(strip))
        val beside=under.copy(covers=listOf(BoardChromeLayout.Rect(0f,50f,63f,300f)))
        assertEquals(73f,tab(beside)!!.cx)   // not touched: where it always was
    }
    /** The strip at the left and the layer column open at the right: over the board's edge, or under it. */
    @Test fun withBothSidesTakenTheRestingIconGoesOverOrUnderTheBoard(){
        val column=BoardChromeLayout.Rect(330f,0f,548f,1126f)
        val over=tab(input().copy(covers=listOf(strip.copy(top=90f),column)))
        assertNotNull(over);assertTrue(over.bottom<=b.top && over.left>=b.left && over.right<=b.right,"$over")
        val under=tab(input().copy(covers=listOf(strip,column,BoardChromeLayout.Rect(0f,0f,548f,95f))))
        assertNotNull(under);assertTrue(under.top>=b.bottom && under.left>=b.left && under.right<=b.right,"$under")
    }
    /** JB-boardicon: only then is it left out: never on the drawing, never under the strip. */
    @Test fun aBoardThatFillsTheScreenHasNoPlaceForARestingIcon(){
        val fills=input().copy(board=BoardChromeLayout.Rect(20f,10f,540f,1120f),covers=listOf(strip.copy(top=0f)))
        val l=BoardChromeLayout.layout(fills)
        assertEquals(listOf("clip-outline"),l.elements.map { it.id });assertTrue(l.controls.none { it.id=="kind" })
    }
    /** The owner wants nothing extra on the canvas: the page's own icon stays where it was, or away, as before. */
    @Test fun thePagesOwnIconNeverStepsAside(){
        val page=input(BoardKind.CANVAS).copy(page=true)
        assertNull(tab(page.copy(covers=listOf(strip))))
        assertEquals(tab(page),tab(page.copy(others=listOf(BoardChromeLayout.Rect(0f,0f,90f,300f)))))
        assertEquals(73f,tab(page)!!.cx)
    }
    @Test fun aRestingIconStepsNeitherOntoAnotherBoardNorOntoItsIcon(){
        for(gap in listOf(4f,30f,50f,60f)) {
            val next=BoardChromeLayout.Rect(b.right+gap,b.top,b.right+gap+150f,b.bottom)
            val its=tab(input().copy(board=next))!!
            val mine=tab(input().copy(covers=listOf(strip),others=listOf(next)))
            assertNotNull(mine,"gap $gap");assertFalse(mine.intersects(next),"gap $gap: on the board beside it");assertFalse(mine.intersects(its),"gap $gap: on its icon")
            // and the board beside it: its usual place is on this board when they stand close
            val theirs=tab(input().copy(board=next,others=listOf(b)))
            assertNotNull(theirs,"gap $gap");assertFalse(theirs.intersects(b),"gap $gap: the second one's icon is on the first board")
        }
    }
    /** Strip left or right, layer column open or shut; a phone upright and lying, a tablet; the board anywhere, small and large. */
    @Test fun aRestingIconIsNeverUnderTheStripOrTheColumnAndStaysByItsBoard(){
        var aside=0
        for((w,h,d) in listOf(Triple(1080f,2280f,2.75f),Triple(2280f,1080f,2.75f),Triple(2560f,1600f,2f)))
        for(right in listOf(false,true)) for(open in listOf(false,true)) for(size in listOf(.2f,.5f,.9f)) for(x in 0..9) for(y in 0..9) {
            val column=if(open)BoardChromeLayout.Rect(w-70*d,h*.1f,w,h*.7f) else null
            val stripX=if(right)w-66*d-(if(open)70*d else 0f) else 0f
            val covers=listOfNotNull(BoardChromeLayout.Rect(stripX,h*.17f,stripX+66*d,h*.7f),column)
            val at=BoardChromeLayout.Rect(w*x/10,h*y/10,w*x/10+w*size,h*y/10+h*size)
            val i=BoardChromeLayout.Input(at,d,BoardKind.ANIMATION,covers=covers,currentFrame=2,holds=listOf(1,1),screen=BoardChromeLayout.Rect(0f,0f,w,h))
            val l=BoardChromeLayout.layout(i); val said="$w x $h, strip ${if(right)"right" else "left"}, column $open, board $at"
            val usual=BoardChromeLayout.layout(i.copy(covers=emptyList())).elements.first { it.id=="kind" }.rect
            val now=l.elements.firstOrNull { it.id=="kind" }?.rect
            if(covers.none { it.intersects(usual) }) { assertEquals(usual,now,said); continue }
            val edge=BoardChromeLayout.Rect(at.left-60*d,at.top-60*d,at.right+60*d,at.bottom+60*d)
            if(now==null) continue
            aside++
            for(r in listOf(now,l.elements.first { it.id=="rest-frame" }.rect)) {
                assertTrue(covers.none { it.intersects(r) },"$said: under the strip or the column");assertFalse(at.intersects(r),"$said: on the drawing")
                assertTrue(r.left>=0 && r.top>=0 && r.right<=w && r.bottom<=h,"$said: off the screen")
                assertTrue(r.intersects(edge),"$said: away from its board")
            }
        }
        assertTrue(aside>20,"it stepped aside $aside times")
    }
    /** BRD-col: on a narrow phone the selected board's side column hid under the tool strip. */
    @Test fun theSideColumnStaysReachableWhenTheStripWouldCoverIt(){
        val strip=BoardChromeLayout.Rect(0f,0f,66f,600f)
        fun at(left:Float,width:Float,screenRight:Float,kind:BoardKind=BoardKind.ANIMATION)=BoardChromeLayout.Input(
            BoardChromeLayout.Rect(left,100f,left+width,226f),1f,kind,selected=true,covers=listOf(strip),
            screen=BoardChromeLayout.Rect(0f,0f,screenRight,600f))
        for(kind in listOf(BoardKind.ANIMATION,BoardKind.CANVAS,BoardKind.SPRITE)) {
            // Room on the board's right: the column goes there.
            val right=BoardChromeLayout.layout(at(80f,100f,360f,kind))
            assertEquals(190f,right.elements.first { it.id=="pill" }.rect.left,"$kind")
            // No room there: it comes just past the strip.
            val past=BoardChromeLayout.layout(at(80f,270f,360f,kind))
            assertEquals(69f,past.elements.first { it.id=="pill" }.rect.left,"$kind")
            for(l in listOf(right,past)) for(id in listOf("kind","lock","export"))
                assertFalse(l.controls.first { it.id==id }.hit.intersects(strip),"$kind $id")
        }
        // The board's own edge is far under the strip (zoomed in or panned away): nothing is pinned over the art.
        assertEquals(-24f,BoardChromeLayout.layout(at(20f,300f,360f)).elements.first { it.id=="pill" }.rect.left)
    }
    @Test fun onlyAnimationPastFrameOneHasRestNumber(){assertEquals("3",element(input().copy(currentFrame=3),"rest-frame").text)
        assertEquals(131f,element(input().copy(currentFrame=3),"rest-frame").rect.top)
        assertFalse(BoardChromeLayout.layout(input(BoardKind.SPRITE).copy(currentFrame=3)).elements.any {it.id=="rest-frame"})}
    @Test fun bracketsAt48DpIncludingBoundary(){for(k in listOf(BoardKind.ANIMATION,BoardKind.CANVAS,BoardKind.SPRITE)){
        val near=input(k).copy(pen=BoardChromeLayout.Point(52f,100f));val arms=BoardChromeLayout.layout(near).elements.filter {it.id.startsWith("bracket")}
        assertEquals(8,arms.size);assertEquals(.45f,arms.first().alpha);assertEquals(1f,arms.first().strokePx);assertEquals(14f,arms.first().rect.width);assertEquals(98f,arms.first().rect.left)
        assertEquals(if(k==BoardKind.ANIMATION)2 else 1,BoardChromeLayout.layout(near.copy(pen=BoardChromeLayout.Point(51.99f,100f))).elements.size)
    }}
    @Test fun bracketFadeAfterLeaving(){val i=input().copy(approachWasNear=true,approachExitElapsedMs=150);assertEquals(.225f,element(i,"bracket-0-h").alpha)
        assertEquals(2,BoardChromeLayout.layout(i.copy(approachExitElapsedMs=300)).elements.size)}
    @Test fun pillExactSizesAndNoHop(){val i=input().copy(selected=true);val p=element(i,"pill");assertEquals(34f,p.rect.width);assertEquals(148f,p.rect.height);assertEquals(56f,p.rect.left);assertEquals(100f,p.rect.top);assertEquals(17f,p.radiusPx)
        assertEquals(128f,element(input(BoardKind.CANVAS).copy(selected=true),"pill").rect.height)
        assertEquals(p.rect,element(i.copy(penDown=true),"pill").rect)}
    @Test fun typographyAndBaselines(){val i=input().copy(selected=true,currentFrame=2,holds=listOf(1,1,1));val t=element(i,"title");assertEquals(93f,t.baselinePx);assertEquals(12f,t.sizeSp);assertEquals(700,t.weight);assertEquals(BoardChromeLayout.Font.ARCHIVO,t.font)
        val size=element(i,"size");assertEquals(92f,size.baselinePx);assertEquals(b.right,size.rect.right);assertEquals(9f,size.sizeSp);assertEquals(.6f,size.alpha)
        assertEquals(18f,element(i,"frame").sizeSp);assertEquals(900,element(i,"frame").weight);assertEquals(8.5f,element(i,"frame-prev").sizeSp);assertEquals(.45f,element(i,"frame-next").alpha)}
    @Test fun densityConvertsOnce(){val i=input().copy(board=BoardChromeLayout.Rect(200f,200f,648f,452f),density=2f,selected=true);assertEquals(68f,element(i,"pill").rect.width);assertEquals(112f,element(i,"pill").rect.left);assertEquals(408f,element(i,"peg-tab").rect.width)}
    @Test fun selectionAndHandlesNeverCoverPixels(){val i=input(BoardKind.CANVAS).copy(selected=true,locked=false);val l=BoardChromeLayout.layout(i)
        l.elements.filter {it.id.startsWith("handle")}.forEach {assertFalse(it.rect.intersects(b));if(it.id.startsWith("handle-ring"))assertEquals(1.5f,it.strokePx) else assertEquals(8f,it.rect.width)}
        for(id in listOf("keyline","selection","selection-halo")){val e=l.elements.first {it.id==id};assertTrue(e.rect.left+e.strokePx/2<=b.left);assertTrue(e.rect.top+e.strokePx/2<=b.top)}
        assertEquals(8,l.controls.count {it.id.startsWith("handle-")})}
    @Test fun multiFrameClipCanUnlockAndMoveWhileItsSizeStaysFixed(){val i=input().copy(selected=true,locked=false,holds=listOf(1,1));assertEquals(5f,element(i,"nail").rect.width);assertEquals("lockO",element(i,"lock").glyph)
        val l=BoardChromeLayout.layout(i)
        assertFalse(l.elements.any {it.id.startsWith("handle")});assertTrue(l.controls.first {it.id=="lock"}.tooltip.contains("drag the clip"))
        assertEquals(4,l.controls.count {it.id.startsWith("clip-move")})
        assertFalse(BoardChromeLayout.layout(i.copy(locked=true)).controls.any {it.id.startsWith("clip-move")})}
    @Test fun penFadeAndFoldNumbers(){assertEquals(1f,BoardChromeLayout.drawingAlpha(true,0));assertEquals(.56f,BoardChromeLayout.drawingAlpha(true,60),.00001f);assertEquals(.12f,BoardChromeLayout.drawingAlpha(true,120),.00001f)
        assertEquals(.12f,BoardChromeLayout.drawingAlpha(false,0));assertEquals(.56f,BoardChromeLayout.drawingAlpha(false,150),.00001f);assertEquals(1f,BoardChromeLayout.drawingAlpha(false,300))
        val i=input().copy(selected=true,penDown=true);val l=BoardChromeLayout.layout(i);assertTrue(l.folded);assertFalse(l.elements.any {it.id=="peg-tab"});assertEquals(.35f,element(i,"cell-0").alpha);assertEquals(2f,element(i,"cell-0").rect.width);assertEquals(12f,element(i,"cell-0").rect.height)
        assertFalse(BoardChromeLayout.layout(i.copy(penDown=false,penLiftElapsedMs=300)).folded)}
    @Test fun wheelEveryNineDpWithBounds(){assertEquals(2,BoardChromeLayout.wheelFrame(1,8.99f,1f,9)+1);assertEquals(2,BoardChromeLayout.wheelFrame(1,9f,1f,9));assertEquals(3,BoardChromeLayout.wheelFrame(4,-18f,2f,9));assertEquals(1,BoardChromeLayout.wheelFrame(1,-99f,1f,9));assertEquals(9,BoardChromeLayout.wheelFrame(1,999f,1f,9))}
    @Test fun typedSizeKeepsTopLeft(){assertEquals(RectPx(3,7,500,800),BoardChromeLayout.typedSize(RectPx(3,7,20,40),500,800));assertFailsWith<IllegalArgumentException>{BoardChromeLayout.typedSize(RectPx(0,0,1,1),0,10)}}
    @Test fun pegTabAndControlsExact(){val i=input().copy(selected=true,onion=true,playing=true);val p=element(i,"peg-tab");assertEquals(204f,p.rect.width);assertEquals(24f,p.rect.height);assertEquals(234f,p.rect.top);assertEquals(listOf(11f,11f,3f,3f),p.cornerRadiiPx)
        assertEquals(32f,element(i,"peg-onion").rect.width);assertEquals(12f,element(i,"peg-onion").rect.height);assertEquals(17f,element(i,"peg-play").rect.width);assertEquals(44f,element(i,"peg-play").rect.cx-element(i,"peg-onion").rect.cx);assertEquals(9f,element(i,"onion").rect.width)
        assertEquals(255f,element(i,"sprocket-0-0").clip!!.top);assertEquals(BoardChromeLayout.Colour.CYAN,element(i,"peg-onion").colour);assertEquals("pause",element(i,"play").glyph)}
    @Test fun endChoicesAreLabeledChipsWithOnlyTheSavedChoiceSolidCyan() {
        for(mode in BoardEnd.ALL) {
            val i=input().copy(selected=true,end=mode)
            val l=BoardChromeLayout.layout(i)
            val chips=l.elements.filter { it.shape==BoardChromeLayout.Shape.CHIP }
            assertEquals(listOf("Loop","Ping-pong","Hold","Blank"),chips.map {it.text})
            assertEquals(listOf("end-$mode"),chips.filter {it.colour==BoardChromeLayout.Colour.CYAN}.map {it.id})
            assertTrue(chips.all {it.glyph.isNotEmpty() && it.strokePx==0f})
            assertTrue(chips.all {it.rect.top>element(i,"cell-0").rect.bottom})
            assertTrue(l.controls.filter {it.id.startsWith("end-")}.all {it.tooltip.isNotBlank() && it.hit.height>=40f})
            assertFalse(l.controls.any {it.id=="loop"})
        }
        assertEquals(BoardChromeLayout.Colour.CYAN,element(input().copy(selected=true,end="future-mode"),"end-loop").colour)
    }
    @Test fun narrowScreensWrapEndChipsWithoutClippingTheirLabelsOrHitTargets() {
        val screen=BoardChromeLayout.Rect(0f,0f,240f,800f)
        val l=BoardChromeLayout.layout(input().copy(selected=true,screen=screen))
        val chips=l.controls.filter {it.id.startsWith("end-")}
        assertEquals(2,chips.map {it.visual.top}.distinct().size)
        assertTrue(chips.all {it.hit.left>=screen.left && it.hit.right<=screen.right})
        assertTrue(chips.all {it.visual.width==100f})
    }
    @Test fun playAllIsASeparateLabeledButtonAndStopShowsTheLiveState() {
        val idle=input().copy(selected=true)
        assertEquals("Play all",element(idle,"play-all-label").text)
        val live=idle.copy(playingAll=true)
        assertEquals("Stop all",element(live,"play-all-label").text)
        assertEquals("play",element(live,"play").glyph)
        assertEquals(BoardChromeLayout.Colour.PINK,element(live,"play-all-face").colour)
        assertEquals("Stop all clips",BoardChromeLayout.layout(live).controls.first {it.id=="play-all"}.tooltip)
    }
    @Test fun transportStaysInsideViewportWhenTheClipTouchesOrLeavesAnEdge() {
        val screen=BoardChromeLayout.Rect(0f,0f,548f,800f)
        for(board in listOf(BoardChromeLayout.Rect(-300f,100f,-100f,200f),BoardChromeLayout.Rect(500f,100f,700f,200f),
            BoardChromeLayout.Rect(100f,-300f,300f,-200f),BoardChromeLayout.Rect(100f,900f,300f,1000f))) {
            val l=BoardChromeLayout.layout(input().copy(selected=true,board=board,screen=screen))
            for(id in listOf("onion","play","play-all")) {
                val hit=l.controls.first {it.id==id}.hit
                assertTrue(hit.left>=screen.left && hit.right<=screen.right,"$id stays horizontally reachable")
                assertTrue(hit.top>=screen.top && hit.bottom<=screen.bottom,"$id stays vertically reachable")
            }
        }
    }
    @Test fun compactTransportWrapsTheLabeledAllButtonInsteadOfClippingIt() {
        val screen=BoardChromeLayout.Rect(0f,0f,180f,480f)
        val l=BoardChromeLayout.layout(input().copy(selected=true,screen=screen))
        val controls=l.controls.filter {it.id in listOf("onion","play","play-all")}
        assertEquals(120f,l.elements.first {it.id=="peg-tab"}.rect.width)
        assertTrue(controls.all {it.hit.left>=screen.left && it.hit.right<=screen.right})
        assertTrue(controls.all {it.hit.top>=screen.top && it.hit.bottom<=screen.bottom})
        assertTrue(controls.first {it.id=="play-all"}.visual.top>controls.first {it.id=="play"}.hit.bottom)
        assertEquals("Play all",l.elements.first {it.id=="play-all-label"}.text)
    }
    @Test fun endHeadingAndEveryWrappedRowRemainVisibleWithoutCoveringTransportOrStrip() {
        for(width in listOf(180f,240f,548f)) {
            val screen=BoardChromeLayout.Rect(0f,0f,width,480f)
            for(board in listOf(BoardChromeLayout.Rect(100f,-300f,300f,-200f),BoardChromeLayout.Rect(100f,100f,300f,200f),
                BoardChromeLayout.Rect(100f,340f,300f,440f),BoardChromeLayout.Rect(100f,500f,300f,600f))) {
                val l=BoardChromeLayout.layout(input().copy(selected=true,board=board,screen=screen))
                val heading=l.elements.first {it.id=="end-heading"}.rect
                val chips=l.controls.filter {it.id.startsWith("end-")}
                val block=BoardChromeLayout.Rect(heading.left,heading.top,heading.right,chips.maxOf {it.hit.bottom})
                assertTrue(block.top>=screen.top && block.bottom<=screen.bottom,"All rows visible at $width dp and $board")
                assertTrue(chips.all {it.hit.left>=screen.left && it.hit.right<=screen.right})
                for(control in l.controls.filter {it.id in listOf("onion","play","play-all")}) {
                    assertFalse(block.intersects(control.hit),"End choices stay distinct from ${control.id}")
                }
                val strip=l.elements.first {it.id=="sprocket-0-0"}.clip!!
                assertFalse(block.intersects(strip),"End choices stay distinct from visible frames")
            }
        }
    }
    @Test fun overlapSelectionUsesOnlyTheSharedAreaAndNeverStealsClipControls() {
        val shared=BoardChromeLayout.Rect(150f,120f,280f,200f)
        val passive=BoardChromeLayout.layout(input().copy(overlaps=listOf(shared)))
        assertEquals(shared,passive.controls.first {it.id.startsWith("clip-overlap-")}.hit)
        assertEquals("clip-overlap-0",BoardChromeLayout.hit(passive,BoardChromeLayout.Point(200f,160f))?.id)
        assertNull(BoardChromeLayout.hit(passive,BoardChromeLayout.Point(300f,160f)))
        val active=BoardChromeLayout.layout(input().copy(selected=true,locked=false,overlaps=listOf(b)))
        val edge=active.controls.first {it.id=="clip-move-right"}.visual
        assertEquals("clip-move-right",BoardChromeLayout.hit(active,BoardChromeLayout.Point(edge.cx,edge.cy))?.id)
    }
    @Test fun stripHoldsSprocketsAndInsertion(){val i=input().copy(selected=true,holds=listOf(1,2,1),currentFrame=2,insertionIndex=2,liftedFrame=3);assertEquals(40f,element(i,"cell-0").rect.width);assertEquals(84f,element(i,"cell-1").rect.width);assertEquals(44f,element(i,"cell-1").rect.left-element(i,"cell-0").rect.left);assertEquals(26f,element(i,"cell-0").rect.height)
        assertEquals(4f,element(i,"sprocket-0-0").rect.width);assertEquals(9f,element(i,"sprocket-0-1").rect.left-element(i,"sprocket-0-0").rect.left);assertEquals("×2",element(i,"hold-1").text);assertEquals(1.5f,element(i,"cell-1").strokePx);assertEquals(2f,element(i,"insertion").rect.width);assertEquals(1.1f,element(i,"cell-2").scale);assertEquals(-2f,element(i,"cell-2").rotationDeg)
        assertEquals(b.left+b.width*.82f,BoardChromeLayout.layout(i).stripFadeStartPx);assertTrue(element(i,"add-cell").dashed)}
    @Test fun fpsHoldPanelAbovePeg(){val i=input().copy(selected=true,showFps=true);assertTrue(element(i,"fps-panel").rect.bottom<element(i,"peg-tab").rect.top);assertEquals("12 fps",element(i,"fps").text)}
    @Test fun tileModeSuppressesEverythingExceptRingSwitchAndLock(){val l=BoardChromeLayout.layout(input(BoardKind.CANVAS).copy(selected=true,armed=true));assertTrue(l.tileCanvas);assertTrue(l.suppressOtherBoards);assertEquals(listOf("feature","lock"),l.controls.map {it.id});assertFalse(l.elements.any {it.id=="title"||it.id=="kind"||it.id=="size"||it.id.startsWith("handle")})
        assertEquals("lockC",l.elements.first {it.id=="lock"}.glyph);assertEquals(BoardChromeLabels.LOCKED,l.controls.first {it.id=="lock"}.tooltip)
        assertTrue(BoardChromeLayout.layout(input().copy(otherTileArmed=true)).elements.isEmpty())}
    @Test fun unlockedTileBoardOffersLockAndTheSameEightHandles(){val i=input(BoardKind.CANVAS).copy(selected=true,armed=true,locked=false);val l=BoardChromeLayout.layout(i)
        assertEquals(listOf("feature","lock")+(0..7).map {"handle-$it"},l.controls.map {it.id});assertTrue(l.tileCanvas);assertTrue(l.suppressOtherBoards)
        assertEquals("lockO",l.elements.first {it.id=="lock"}.glyph);assertEquals(BoardChromeLabels.UNLOCKED,l.controls.first {it.id=="lock"}.tooltip);assertTrue(l.elements.any {it.id=="lock-ring"})
        // Byte-for-byte the plain board's handles: same rects, same labels, never over the art.
        val plain=BoardChromeLayout.layout(input(BoardKind.CANVAS).copy(selected=true,locked=false))
        assertEquals(plain.controls.filter {it.id.startsWith("handle-")},l.controls.filter {it.id.startsWith("handle-")})
        assertEquals(plain.elements.filter {it.id.startsWith("handle")}.map {it.rect},l.elements.filter {it.id.startsWith("handle")}.map {it.rect})
        l.controls.filter {it.id.startsWith("handle-")}.forEach {assertEquals("Drag to resize",it.tooltip);assertFalse(it.visual.intersects(b))}
        assertFalse(l.elements.any {it.id=="title"||it.id=="kind"||it.id=="size"||it.id=="size-underline"||it.id=="export"})}
    @Test fun tileLockSitsInsideItsPillAndNeverOffScreen(){val i=input(BoardKind.CANVAS).copy(armed=true)
        val l=BoardChromeLayout.layout(i);val pill=l.elements.first {it.id=="tile-pill"}.rect;val lock=l.elements.first {it.id=="lock"}.rect;val feature=l.elements.first {it.id=="feature"}.rect
        assertTrue(lock.top>=pill.top&&lock.bottom<=pill.bottom);assertEquals(BoardChromeLayout.LOCK_SLOT_DP,lock.cy-feature.cy)
        val s=BoardChromeLayout.Rect(0f,0f,548f,1000f)
        val docked=BoardChromeLayout.layout(i.copy(board=BoardChromeLayout.Rect(200f,1200f,300f,1300f),screen=s))
        val dp=docked.elements.first {it.id=="tile-pill"}.rect;val dl=docked.elements.first {it.id=="lock"}.rect
        assertTrue(dp.bottom<=s.bottom);assertTrue(dl.top>=dp.top&&dl.bottom<=dp.bottom)}
    @Test fun tileHandlesFadeWithThePenButTheLockStays(){val up=BoardChromeLayout.layout(input(BoardKind.CANVAS).copy(armed=true,locked=false))
        val down=BoardChromeLayout.layout(input(BoardKind.CANVAS).copy(armed=true,locked=false,penDown=true,penDownElapsedMs=120))
        assertEquals(1f,up.elements.first {it.id=="handle-0"}.alpha);assertEquals(BoardChromeLayout.DRAWING_ALPHA,down.elements.first {it.id=="handle-0"}.alpha,.00001f)
        assertEquals(1f,down.elements.first {it.id=="lock"}.alpha)}
    @Test fun tileSwitchDocksEightDpFromEachNearestEdge(){val s=BoardChromeLayout.Rect(0f,0f,548f,1000f);for((r,edge) in listOf(BoardChromeLayout.Rect(-300f,200f,-200f,300f) to 0,BoardChromeLayout.Rect(700f,200f,800f,300f) to 1,BoardChromeLayout.Rect(200f,-300f,300f,-200f) to 2,BoardChromeLayout.Rect(200f,1200f,300f,1300f) to 3)){
        val pill=element(input(BoardKind.CANVAS).copy(board=r,armed=true,screen=s),"tile-pill").rect;assertEquals(8f,when(edge){0->pill.left;1->s.right-pill.right;2->pill.top;else->s.bottom-pill.bottom})}}
    @Test fun tileFlagChangesOnlyOnWrappedStrokeAndSurvivesDisarm(){val b=Board("b","B",BoardKind.CANVAS,RectPx(0,0,20,20));assertFalse(BoardChromeLayout.afterWrappedStroke(b,false).tiled);val tiled=BoardChromeLayout.afterWrappedStroke(b,true);assertTrue(tiled.tiled);assertTrue(BoardChromeLayout.afterWrappedStroke(tiled,false).tiled);assertFalse(BoardChromeLayout.afterWrappedStroke(b.copy(kind=BoardKind.ANIMATION),true).tiled);assertEquals("seam",element(input(BoardKind.CANVAS).copy(tiled=true),"kind").glyph)}
    @Test fun hoverStylusAndMouseRestoreStoredFrame(){for(p in listOf(BoardHoverLoop.Pointer.STYLUS,BoardHoverLoop.Pointer.MOUSE)){val state=BoardHoverLoop().enter(p,BoardKind.ANIMATION,false,3);assertTrue(state.playing);assertEquals(3,state.exit().second);assertFalse(state.exit().first.playing);assertEquals(3,state.enter(p,BoardKind.ANIMATION,false,5).savedFrame)}
        assertFalse(BoardHoverLoop().enter(BoardHoverLoop.Pointer.FINGER,BoardKind.ANIMATION,false,3).playing);assertFalse(BoardHoverLoop().enter(BoardHoverLoop.Pointer.STYLUS,BoardKind.ANIMATION,true,3).playing)}
    @Test fun shelfAndSpriteStates(){val i=input(BoardKind.SPRITE).copy(selected=true,armed=true,liftedCell=1,targetCell=2);assertEquals(30f,element(i,"shelf").rect.height);assertEquals(234f,element(i,"shelf").rect.top);assertEquals(22f,element(i,"cols-minus").rect.height);assertEquals(1.08f,element(i,"sprite-lift").scale);assertEquals(-3f,element(i,"sprite-lift").rotationDeg);assertEquals(-2.2f,element(i,"sprite-cell-0").rotationDeg);assertEquals(0f,element(i.copy(reducedMotion=true),"sprite-cell-0").rotationDeg)}
    @Test fun spriteOrderAndPreviewExact(){val i=input(BoardKind.SPRITE).copy(selected=true,spriteOrder=listOf(0,1),playingCell=1);assertEquals(15f,element(i,"order-0").rect.width);assertEquals(2.5f,element(i,"sprite-playing").strokePx);assertEquals(84f,element(i,"preview").rect.width);assertEquals(56f,element(i,"preview-art").rect.height);assertTrue(element(i,"preview").rect.bottom<b.top);assertTrue(element(i,"preview-art").artSlot)}
    @Test fun layerMarkersExact(){val l=BoardChromeLayout.layerMarker(b,1f,true,"Walk");assertEquals(13f,l.elements.single().rect.width);assertEquals(b.left+8,l.elements.single().rect.cx);assertEquals("runner",l.elements.single().glyph);assertEquals("mountain",BoardChromeLayout.layerMarker(b,1f,false,"Walk").elements.single().glyph)}
    @Test fun allControlsAtLeastFortyAndNearestHit(){val l=BoardChromeLayout.layout(input().copy(selected=true,showFps=true,holds=listOf(1,1)));l.controls.forEach {assertTrue(it.hit.width>=40f);assertTrue(it.hit.height>=40f)}
        val kind=l.controls.first {it.id=="kind"};assertEquals("kind",BoardChromeLayout.hit(l,BoardChromeLayout.Point(kind.visual.cx,kind.visual.cy))!!.id)}
    @Test fun invalidInputsRefused(){assertFailsWith<IllegalArgumentException>{BoardChromeLayout.layout(input().copy(density=0f))};assertFailsWith<IllegalArgumentException>{BoardChromeLayout.layout(input().copy(holds=listOf(0)))}}
    @Test fun lockedNumericTokens(){assertEquals(.90f,BoardChromeLayout.CHROME_ALPHA);assertEquals(.55f,BoardChromeLayout.GLASS_ALPHA);assertEquals(.13f,BoardChromeLayout.CHROME_RING_ALPHA);assertEquals(.28f,BoardChromeLayout.STATE_HALO_ALPHA)
        val i=input(BoardKind.CANVAS).copy(selected=true,locked=false);for(id in listOf("feature","lock","export"))assertEquals(16f,element(i,id).rect.width)
        assertEquals(26f,element(i,"lock-ring").rect.width);assertEquals(8f,element(i,"lock-ring").radiusPx);assertEquals(2f,element(i,"title").haloPx);assertEquals(2f,element(i,"handle-0").radiusPx)
        val a=input().copy(selected=true,onion=true);assertEquals(1.5f,element(a,"peg-onion").strokePx);assertEquals(6f,element(a,"peg-onion").radiusPx);assertEquals(3f,element(a,"peg-onion").haloPx)
        val ruler=input().copy(selected=true,penDown=true,holds=listOf(1,2));assertEquals(22f,element(ruler,"cell-0").clip!!.height);assertEquals(14f,element(ruler,"cell-1").rect.left-element(ruler,"cell-0").rect.left)
        val s=input(BoardKind.SPRITE).copy(selected=true);assertEquals(.7f,element(s,"grid-count-on").alpha);assertEquals("▦ 2",element(s,"subgrid").text);assertEquals(300L,BoardChromeLayout.WIGGLE_MS)
    }
    @Test fun completeDocumentSavesTileFlagAndV4Default(){val board=Board("b","B",BoardKind.CANVAS,RectPx(0,0,20,20),tiled=true);val doc=JbDocument(id="d",name="D",boards=listOf(board),layers=emptyList());val saved=DocJson.encode(doc);assertTrue(DocJson.decode(saved).boards.single().tiled)
        val old=saved.replace("\"version\": $DOC_VERSION","\"version\": 4").replace(",\n      \"tiled\": true","");val decoded=DocJson.decode(old);assertEquals(4,decoded.version);assertFalse(decoded.boards.single().tiled)}
    @Test fun tiledSerializationAndOldVersionDefault(){val board=Board("b","B",BoardKind.CANVAS,RectPx(0,0,20,20),tiled=true)
        val json=kotlinx.serialization.json.Json {encodeDefaults=true};val encoded=json.encodeToString(Board.serializer(),board);assertTrue(encoded.contains("\"tiled\":true"));assertTrue(json.decodeFromString(Board.serializer(),encoded).tiled)
        assertFalse(json.decodeFromString(Board.serializer(),"""{"id":"b","name":"B","kind":"CANVAS","rect":{"x":0,"y":0,"w":20,"h":20}}""").tiled);assertTrue(DOC_VERSION >= 5)}
}
