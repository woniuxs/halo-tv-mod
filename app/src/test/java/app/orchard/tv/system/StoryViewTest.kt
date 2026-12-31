package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import app.orchard.tv.ui.home.MagicSky
import app.orchard.tv.ui.home.MagicWeatherLayer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoryViewTest {
    @Test fun musicTakesPrecedenceOutsideTheDockAndPauseReturnsToFocus() {
        val apps=(0..27).map { "app.$it" }
        assertEquals(23,StoryView.selection(apps,2,"app.23"))
        assertEquals(28,StoryView.selection(apps,7,"hidden.player"))
        assertEquals(7,StoryView.selection(apps,7,null))
        assertEquals(0,StoryView.selection(emptyList(),-1,null))
        assertEquals(1,StoryView.selection(apps,0,"app.1"))
    }
    @Test fun sceneCardsNeverReadTheSelectedPhotoWeatherOrClock() {
        val context=RuntimeEnvironment.getApplication()
        val ids=Landscapes.entries(false)+Landscapes.FOLLOW+app.orchard.tv.wallpaper.FamilyAlbum.ID
        assertEquals(9,ids.size)
        ids.forEach {
            val before=checkNotNull(SceneCards.image(context,it))
            assertTrue(before.width>0 && before.height>0)
            SceneCards.trim()
            assertTrue(it,before.sameAs(checkNotNull(SceneCards.image(context,it))))
        }
    }

    @Test fun repeatedReversalsAlwaysLandOnTheExpectedTile() {
        for(i in 0 until 20) for(j in 0 until 20) {
            val (x,y)=BlockScene.target(i,3f,-1f)
            val (u,v)=BlockScene.target(j,x+.375f,y-.5f)
            assertEquals(j, BlockScene.cell(u.toInt(),v.toInt()))
            assertTrue(kotlin.math.abs(u-x-.375f)<=2.5f && kotlin.math.abs(v-y+.5f)<=2f)
        }
    }
    @Test fun neighbourRefreshDoesNotRestartTheChosenTile() {
        val badge=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val face=MagicAppView.face(badge,null,null,60,1)
        val first=BlockScene.Tile(face)
        val second=BlockScene.Tile(face)
        val scene=BlockScene()
        val items=listOf(first,second)
        scene.move(items,0,false,0L,false)
        scene.move(items,1,false,100L,true)
        assertEquals(32L,scene.delay(400L))
        scene.move(listOf(BlockScene.Tile(face),second),1,false,400L,true)
        assertEquals(0L,scene.delay(620L))
        scene.move(items,1,true,750L,true)
        assertEquals(84L,scene.delay(750L))
        scene.move(listOf(first,BlockScene.Tile(face)),1,false,800L,true)
        assertEquals(32L,scene.delay(800L))
        assertEquals(0L,scene.delay(1320L))
    }
    @Test fun haloOnlyKeepsTickingForPlayback() {
        val badge=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val items=listOf(BlockScene.Tile(MagicAppView.face(badge,null,null,60,1)))
        val scene=BlockScene()
        scene.move(items,0,false,0L,false)
        assertEquals(0L,scene.delay(2000L))
        scene.move(items,0,true,2000L,true)
        assertTrue(scene.delay(4000L)>0)
        val light=Bitmap.createBitmap(720,405,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(light).apply { scale(.5f,.5f) }
        scene.draw(canvas,0,0,600f)
        val still=light.copy(light.config!!,false)
        scene.draw(canvas,4200,0,600f)
        assertFalse(still.sameAs(light))
        assertEquals(BlockScene.pulse(0),BlockScene.pulse(8400),.0001f)
        scene.move(items,0,false,5800L,true)
        assertEquals(0L,scene.delay(5800L))
    }
    @Test fun reservedClockAndWeatherZones() {
        for (dock in listOf(400f,500f,600f,700f)) {
            assertTrue(DuoScene.table(dock)+46f < dock)
            for (position in 0..3) {
                val scale=DuoScene.scale(position,dock)
                val center=DuoScene.center(position)
                assertTrue(center-380f*scale>0 && center+380f*scale<1440)
                if(position==0) assertTrue(center-365f*scale>590)
                if(position==2) assertTrue(center-365f*scale>995)
                if(position==3) assertTrue(DuoScene.table(dock)-393*scale>=141)
            }
            assertEquals(0f,BlockScene.visibility(475f,310f,0,dock),0f)
            assertEquals(0f,BlockScene.visibility(720f,310f,2,dock),0f)
            assertEquals(0f,BlockScene.visibility(710f,90f,3,dock),0f)
        }
    }
    @Test fun longWeatherRowsLeaveRoomForBothHeads() {
        for (clock in listOf(0,2)) for (edge in listOf(715f,905f,1120f)) {
            val scale=DuoScene.scale(clock,600f,edge)
            val x=DuoScene.center(clock,edge,scale)
            assertTrue(x-380f*scale>=edge+27)
            assertTrue(x+380f*scale<=1411f)
            assertEquals(0f,BlockScene.visibility(edge-30f,280f,clock,600f,edge),0f)
        }
    }
    @Test fun thumbnailsAndWeatherRenderAcrossLayouts() {
        for (id in listOf(Landscapes.DUO,Landscapes.BLOCKS)) {
            assertTrue(MagicAppView.reactive(id))
            for (lite in listOf(true,false)) assertTrue(id in Landscapes.entries(lite))
            for (clock in listOf(0,2,3)) {
                val art=StoryView.preview(RuntimeEnvironment.getApplication(),Landscapes.variant(id,null),384,216,clock)!!
                assertEquals(255,Color.alpha(art.getPixel(0,0)))
                assertEquals(255,Color.alpha(art.getPixel(383,215)))
                val sheet=Canvas(art).apply { scale(.2f,.2f) }
                for (effect in MagicSky.values()) {
                    val before=art.copy(art.config!!,false)
                    MagicWeatherLayer(effect,false,clock,.74f).draw(sheet,2000L)
                    assertFalse(before.sameAs(art))
                }
            }
        }
    }
    @Test fun movingHeadsTrackSelectionAndIdlePosesStayStillWhenReduced() {
        val scene=DuoScene(RuntimeEnvironment.getApplication())
        fun picture(t: Long, moving: Boolean): Bitmap {
            val result=Bitmap.createBitmap(720,405,Bitmap.Config.ARGB_8888)
            val c=Canvas(result).apply { scale(.5f,.5f) }
            scene.background(c)
            scene.draw(c,t,0,600f,moving)
            return Bitmap.createBitmap(result,320,60,366,160)
        }
        scene.look(135f,0,false)
        assertEquals(1092L, scene.delay(1000L))
        assertEquals(34L, scene.delay(2250L)) // Blink at rest still receives short frames.
        val left=picture(10,false)
        assertTrue(left.sameAs(picture(3010,false)))
        assertTrue(left.sameAs(picture(1210,true)))
        assertFalse(left.sameAs(picture(2250,true))) // The puppy can still blink.
        assertTrue(left.sameAs(picture(2800,true)))
        scene.look(1300f,3020,true)
        assertEquals(33L, scene.delay(3080L))
        assertFalse(left.sameAs(picture(3350,true)))
        val right=picture(4350,false)
        assertFalse(left.sameAs(right))
        assertTrue(right.sameAs(picture(6200,true)))
        assertFalse(right.sameAs(picture(7870,true))) // Kitten blink after settling.
        assertTrue(right.sameAs(picture(8100,true)))
    }
}
