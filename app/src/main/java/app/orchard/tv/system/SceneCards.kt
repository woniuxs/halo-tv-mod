package app.orchard.tv.system

import android.content.Context
import android.graphics.*
import app.orchard.tv.wallpaper.FamilyAlbum

/** Immutable picker art. No desktop selection, location, time, private photos or media access. */
internal object SceneCards {
    fun supports(id: String) = MagicAppView.matches(id) || id == Landscapes.FOLLOW ||
        id == FamilyAlbum.ID || (Landscapes.matches(id) && !Landscapes.installed(id))
    private val cache = object : LinkedHashMap<String,Bitmap>(8,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,Bitmap>?) = size > 9
    }
    fun trim() = synchronized(cache) { cache.clear() }

    fun image(c: Context,id: String): Bitmap? {
        val key = if (MagicAppView.matches(id)) MagicAppView.STILL else id
        synchronized(cache) { cache[key] }?.let { return it }
        val result = when (key) {
            MagicAppView.STILL -> MagicAppView.preview(c,0,0)
            Landscapes.SEA -> Landscapes.picture(1,320,180,0)
            Landscapes.VINYL -> Landscapes.picture(Landscapes.RECORD,320,180,0)
            Landscapes.LETTER, Landscapes.FIRE -> Landscapes.still(c,Landscapes.variant(key,null),320,180,0)
            Landscapes.DUO -> StoryView.preview(c,Landscapes.PAWS,320,180,3)
            Landscapes.BLOCKS -> StoryView.preview(c,Landscapes.WALL,320,180,0)
            Landscapes.FOLLOW, FamilyAlbum.ID -> illustration(key == FamilyAlbum.ID)
            else -> null
        } ?: return null
        return synchronized(cache) { cache[key] ?: result.also { cache[key]=it } }
    }
    private fun illustration(album:Boolean): Bitmap {
        val out=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(out)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader=LinearGradient(0f,180f,235f,0f,
            if(album) 0xff7e7396.toInt() else 0xff111f63.toInt(),
            if(album) 0xfff7dbb9.toInt() else 0xff20b3bd.toInt(),Shader.TileMode.CLAMP)
        canvas.drawPaint(p)
        p.shader=null
        for(i in 0..2) {
            canvas.save()
            canvas.translate(162f+(i-1)*(if(album) 68f else 64f),if(i==1) 65f else 77f)
            canvas.rotate((i-1)*(if(album) 10f else -7f))
            val rect=RectF(-42f,-43f,42f,47f)
            p.color=0xfffdfbfb.toInt()
            if(album) {
                canvas.drawRoundRect(rect,5f,5f,p)
                val art=Landscapes.picture(intArrayOf(4,1,2)[i],144,81,2)
                rect.inset(5f,5f); rect.bottom-=8f
                canvas.drawBitmap(art,Rect(28,0,109,81),rect,p)
                art.recycle()
            } else {
                rect.inset(12f,15f)
                p.color=intArrayOf(0xff6990ff.toInt(),0xff32ccad.toInt(),0xfffd826a.toInt())[i]
                canvas.drawRoundRect(rect,16f,16f,p)
                p.style=Paint.Style.STROKE;p.strokeWidth=5f;p.color=Color.WHITE
                if(i==1) canvas.drawCircle(0f,2f,13f,p)
                else if(i==0) canvas.drawRoundRect(RectF(-13f,-8f,13f,12f),5f,5f,p)
                else canvas.drawPath(Path().apply{moveTo(-8f,-11f);lineTo(12f,2f);lineTo(-8f,15f);close()},p)
                p.style=Paint.Style.FILL
            }
            canvas.restore()
        }
        return out
    }
}
