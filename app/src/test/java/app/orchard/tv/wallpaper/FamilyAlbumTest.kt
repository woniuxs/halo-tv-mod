package app.orchard.tv.wallpaper

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FamilyAlbumTest {
    @Test fun missingSlideCannotMasqueradeAsSuccessfulSwitch() {
        val layout = FamilyAlbum.Layout(0, 300, true, false)
        val dir = FamilyAlbum.prepare(c, List(3) { FamilyAlbum.Crop(input(it)) }, FamilyAlbum.PANORAMA, layout) { true }
        FamilyAlbum.activate(c, dir, FamilyAlbum.PANORAMA)
        val first = checkNotNull(FamilyAlbum.file(c, layout))
        assertTrue(File(dir, "1.jpg").delete())
        assertFalse(FamilyAlbum.prepareSlide(c, dir.name, 1, layout) { true })
        assertFalse(FamilyAlbum.prepareSlide(c, dir.name, 9, layout) { true })
        assertFalse(FamilyAlbum.selectSlide(c, dir.name, 1, layout))
        assertEquals(0, FamilyAlbum.slide(c))
        assertEquals(first, FamilyAlbum.file(c, layout))
        assertTrue(FamilyAlbum.prepareSlide(c, dir.name, 2, layout) { true })
        assertTrue(first.isFile)
        c.getSharedPreferences("family_album", 0).edit().putInt("slide", 1).apply()
        assertNull(FamilyAlbum.file(c, layout))
        assertTrue(first.isFile)
        FamilyAlbum.clear(c)
        FamilyAlbum.jobs.submit {}.get()
    }

    private val c: Context get() = RuntimeEnvironment.getApplication()
    private fun input(i:Int):File {
        val f=File(c.cacheDir,"photo-$i.jpg")
        val img=Bitmap.createBitmap(90+i*20,166,Bitmap.Config.ARGB_8888)
        img.eraseColor(0xff113366.toInt()+i*123458)
        f.outputStream().use {check(img.compress(Bitmap.CompressFormat.JPEG,90,it))}
        img.recycle()
        return f
    }
    @Test fun aPendingClearCannotDeleteTheNextUpload() {
        val release = java.util.concurrent.CountDownLatch(1)
        val previous = File(c.filesDir, "family-album/inbox")
        previous.mkdirs()
        File(previous, "before.jpg").writeText("old")
        FamilyAlbum.jobs.execute { release.await(15, java.util.concurrent.TimeUnit.SECONDS) }
        try {
            FamilyAlbum.clear(c)
            assertEquals(1, FamilyAlbum.receive(c, listOf(input(3))))
        } finally { release.countDown() }
        FamilyAlbum.jobs.submit {}.get()
        assertFalse(previous.exists())
        val file = FamilyAlbum.available(c).single()
        assertTrue(FamilyAlbum.personal(c, file) && file.length() > 0)
        FamilyAlbum.clear(c)
        FamilyAlbum.jobs.submit {}.get()
    }

    @Test fun blurReusesTemporarySpaceWithoutMixingScenes() {
        val scratch = IntArray(144 * 81)
        repeat(3) { seed ->
            val p = IntArray(scratch.size) { it * 991 + seed * 76543 }
            val copy = p.copyOf()
            BoxBlur.apply(p, 144, 81, 5, 3)
            BoxBlur.apply(copy, 144, 81, 5, 3, scratch)
            assertArrayEquals(p, copy)
        }
        assertThrows(IllegalArgumentException::class.java) { BoxBlur.apply(scratch,144,81,5,3,scratch) }
    }

    @Test fun compositionAndDeletionPreserveOriginals(){
        assertEquals(FamilyAlbum.PANORAMA, FamilyAlbum.style(c))
        val pictures=List(5){input(it)}
        val crops=pictures.map{FamilyAlbum.Crop(it)}
        val layout=FamilyAlbum.Layout(0,350,true,false)
        for(n in listOf(0,2,11)){
            assertTrue(runCatching{FamilyAlbum.prepare(c,List(n){crops[0]},1,layout){true}}.isFailure)
        }
        val ready=FamilyAlbum.prepare(c,crops,1,layout){true}
        FamilyAlbum.activate(c,ready,1)
        val old=FamilyAlbum.file(c,layout)!!
        assertEquals(old,FamilyAlbum.file(c,layout))
        assertEquals(1280,android.graphics.BitmapFactory.decodeFile(old.path).width)
        assertTrue(runCatching{FamilyAlbum.prepare(c,crops,0,layout){false}}.isFailure)
        assertTrue(runCatching{FamilyAlbum.prepare(c,crops+FamilyAlbum.Crop(File(c.cacheDir,"absent")),0,layout){true}}.isFailure)
        assertTrue(old.isFile)
        assertNotEquals(old,FamilyAlbum.file(c,layout.copy(position=2)))
        assertEquals(5,FamilyAlbum.saved(c).size)
        FamilyAlbum.clear(c)
        FamilyAlbum.jobs.submit{}.get()
        assertFalse(ready.exists())
        assertTrue(pictures.all { it.exists() })
        assertFalse(FamilyAlbum.exists(c))
    }
    @Test fun templateGeometryIsDeterministicAndNeverLosesASlot() {
        for (kind in 0..3) for(n in 1..10) for(w in listOf(240f,480f,920f)) {
            val layout=FamilyLayout.frames(kind,n,w,314f,.45f,.29f)
            assertEquals(n,layout.size)
            assertEquals(layout,FamilyLayout.frames(kind,n,w,314f,.45f,.29f))
            for (frame in layout) {
                assertTrue("$kind / $n / $frame",frame.x>=-.1f && frame.y>=-.1f &&
                    frame.w>0 && frame.h>0 && frame.x+frame.w<=w+.1f && frame.y+frame.h<=314.1f)
                if(kind==FamilyLayout.BUBBLES) assertEquals(frame.w,frame.h,.01f)
                if(kind==FamilyLayout.FRAGMENTS && n>1) assertEquals(4,frame.contour!!.size)
            }
        }
    }
    @Test fun allTemplatesSupportThreeThroughTen(){
        val photos=List(10){FamilyAlbum.Crop(input(it))}
        for(style in 0..FamilyAlbum.JOURNAL)for(n in 3..10)for(pos in listOf(0,2,3)){
            val b=FamilyAlbum.render(photos.take(n),style,FamilyAlbum.Layout(pos,302,true,false),320){true}
            assertEquals(180,b.height)
            assertEquals(320,b.width)
            b.recycle()
        }
    }
    @Test fun carouselWrapsAndCommitsOnlyTheSelectedPhoto(){
        for(n in 3..10) {
            var cursor=0
            repeat(n){cursor=FamilyStrip.step(cursor,1,n)}
            assertEquals(0,cursor)
            assertEquals(n-1,FamilyStrip.step(0,-1,n))
        }
        val photos=List(10){ FamilyAlbum.Crop(input(it)) }
        val layout=FamilyAlbum.Layout(0,321,true,false)
        val dir=FamilyAlbum.prepare(c,photos,FamilyAlbum.PANORAMA,layout){true}
        FamilyAlbum.activate(c,dir,FamilyAlbum.PANORAMA)
        val old=FamilyAlbum.file(c,layout)!!
        val token=FamilyAlbum.cacheToken(c)
        assertFalse(FamilyAlbum.selectSlide(c,"wrong",2))
        assertEquals(token,FamilyAlbum.cacheToken(c))
        c.getSharedPreferences("family_album",0).edit().putInt("slide",9).apply()
        assertNotEquals(token,FamilyAlbum.cacheToken(c))
        val selected=FamilyAlbum.file(c,layout)!!
        assertNotEquals(old,selected)
        assertTrue(selected.isFile)
        assertFalse(old.exists())
        assertEquals(10,FamilyAlbum.saved(c).size)
        FamilyAlbum.clear(c)
        FamilyAlbum.jobs.submit{}.get()
    }

    @Test fun multipartNamesWithAndWithoutOrdinals() {
        val fields = mapOf("photo22" to "c", "photo0" to "a", "photo11" to "b", "other" to "x")
        assertEquals(listOf("a","b","c"),FamilyAlbum.uploads(fields).map { it.name })
        val ten = (0..9).associate { "photo$it" to "pic$it" }
        assertEquals(ten.values.toList(),FamilyAlbum.uploads(ten).map { it.name })
    }

    @Test fun privateInboxIsSeparateBoundedAndRejectsInvalidPhotos(){
        val inputs=List(10){input(it)}
        assertEquals(0,FamilyAlbum.receive(c, listOf(File(c.cacheDir,"bad"))))
        assertEquals(0,FamilyAlbum.receive(c,inputs+inputs.first()))
        assertEquals(10,FamilyAlbum.receive(c,inputs))
        assertEquals(0,FamilyAlbum.receive(c,inputs.take(1)))
        assertTrue(FamilyAlbum.available(c).all{FamilyAlbum.personal(c,it)})
        assertFalse(File(c.filesDir,"photos").exists())
        val selected = FamilyAlbum.available(c).take(3).map { FamilyAlbum.Crop(it) }
        val dir = FamilyAlbum.prepare(c, selected, 1, FamilyAlbum.Layout(0,340,true,false)) { true }
        FamilyAlbum.activate(c, dir, 1)
        assertEquals(7, FamilyAlbum.available(c,FamilyAlbum.saved(c)).size)
        FamilyAlbum.clear(c)
        FamilyAlbum.jobs.submit{}.get()
        assertTrue(FamilyAlbum.available(c).isEmpty())
        assertTrue(DesktopEdits.changesDesktop("/api/family"))
    }

    @Test fun fullHdPhotoKeepsResolutionAndOldCompositeIsReplacedOnlyAfterSuccess(){
        val source = File(c.cacheDir,"camera.jpg")
        val image = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
        image.eraseColor(0xff44aa88.toInt())
        source.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,96,it)) }
        image.recycle()
        assertEquals(1,FamilyAlbum.receive(c,listOf(source)))
        val photo=FamilyAlbum.available(c).first()
        fun size(file:File):Pair<Int,Int>{
            val opt=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeFile(file.path,opt)
            return opt.outWidth to opt.outHeight
        }
        assertEquals(1920 to 1080,size(photo))
        val l=FamilyAlbum.Layout(0,332,false,true)
        val dir=FamilyAlbum.prepare(c,List(3){FamilyAlbum.Crop(photo)},1,l){true}
        FamilyAlbum.activate(c,dir,1)
        val old=File(dir,"v3-old.jpg")
        assertTrue(File(dir,l.key+".jpg").renameTo(old))
        val fresh=checkNotNull(FamilyAlbum.file(c,l))
        assertEquals(1920 to 1080,size(fresh))
        assertFalse(old.exists())
        assertEquals(3,FamilyAlbum.saved(c).size)
        assertNotEquals(l.key,l.copy(island=true).key)
        assertNotEquals(l.key,l.copy(clock=2).key)
        assertTrue(source.isFile)
    }
}
