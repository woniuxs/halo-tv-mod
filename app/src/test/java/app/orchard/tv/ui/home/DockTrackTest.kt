package app.orchard.tv.ui.home

import app.orchard.tv.settings.DockSize
import org.junit.Assert.*
import org.junit.Test

class DockTrackTest {
    @Test fun focusedRowAndLastLabelAlwaysClearFooter() {
        for(shape in 0..2) for(cols in 4..(if(shape==0) 8 else 10)) for(size in 0..2)
        for(names in listOf(false,true)) for(single in listOf(false,true)) for(plate in listOf(false,true)){
            val h=DockSize.tileHeight(DockSize.tileWidth(960f,cols,size,shape),shape)
            val shelf=DockSize.Shelf(540f,h,size,single,names,false,plate,true)
            val count=if(single)1 else 2
            val t=DockSize.Track(540f,h+50f,shelf.top+shelf.tileInset,shelf.tileInset,count,shelf.second,shelf.namesHeight)
            val tag="shape=$shape size=$size cols=$cols names=$names single=$single plate=$plate"
            assertEquals(0f,t.target(0,30),0f)
            if(single) assertTrue(tag,shelf.top-t.entry>=0f)
            assertTrue(tag,shelf.top+shelf.height-t.target(t.firstRows+1,30)<=.01f)
            for (step in 1..t.firstRows) assertEquals(tag,t.entry,t.target(step,30),0f)
            assertEquals(tag,t.entry,t.target(t.firstRows+1,count+t.firstRows),0f)
            assertTrue(tag,t.target(t.firstRows+1,count+t.firstRows+1)>t.entry)
            assertEquals(tag,0f,t.target(1,count),0f)
            for(total in count+1..18) {
                var prev=0f
                for(r in count until total){
                    val scroll=t.target(r-count+1,total)
                    val y=t.slot(r)-scroll
                    assertTrue(tag,scroll>=prev && y>=0f && y+h+32f<=t.limit(scroll) && t.limit(scroll)<=493.01f)
                    prev=scroll
                }
            }
        }
    }

    @Test fun titleGlassRemainsLegibleWithoutDock() {
        assertEquals(DockSize.captionFill(1), DockSize.captionFill(2))
        assertEquals(DockSize.captionRim(1), DockSize.captionRim(2))
        val clear = DockSize.captionFill(1) ushr 24
        val frost = DockSize.captionFill(0) ushr 24
        assertTrue(clear in 72..102 && frost in (clear + 1)..120)
    }
    @Test fun visibleLettersStayCentredEvenWithFallbackFontMetrics() {
        for (height in listOf(21, 31, 42, 63)) for (top in -16..-6) for (bottom in 0..5) {
            val base = DockSize.captionBaseline(height, top, bottom, 0)
            val upper = base + top
            val lower = height - base - bottom
            assertTrue(lower - upper in 0..1)
        }
        assertEquals(17, DockSize.captionBaseline(21,0,0,17))
    }
}
