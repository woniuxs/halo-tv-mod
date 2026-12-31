package app.orchard.tv.wallpaper

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Layout takes the whole available stage, with a notch for the status bar.
 * The first photo anchors the layout. Do not move any of the user's crop points. */
internal object FamilyLayout {
    const val GALLERY = 0
    const val FRAGMENTS = 1
    const val PRINTS = 2
    const val BUBBLES = 3
    const val DEFAULT = FRAGMENTS
    data class Frame(val x:Float,val y:Float,val w:Float,val h:Float,val angle:Float=0f,
                     val contour:List<Pair<Float,Float>>?=null)

    fun frames(style:Int,n:Int,width:Float,height:Float,notchX:Float=1f,notchY:Float=0f):List<Frame> {
        require(n in 1..10 && style in 0..3 && width>0 && height>0)
        val gap=min(width,height)*.023f
        val aspect=width/height
        val notch=notchY.coerceIn(0f,.42f)
        val edge=notchX.coerceIn(.36f,1f)
        if(style==BUBBLES) return bubbles(n,width,height,width*edge,height*notch,gap)
        if(style==PRINTS) {
            if(notch>0f && aspect in 1.05f..2.45f) {
                // Staggered snapshot stacks: a full-height left anchor with one or
                // two lower stacks under the shortcuts. Position 0 remains the hero.
                val out=ArrayList<Frame>()
                fun stack(l:Float,r:Float,t:Float,k:Int,hero:Boolean) {
                    val zone=(1f-t)*height
                    val step=zone/k
                    val size=min((r-l)*width*.974f,step*(if(k==1).79f else .854f))
                    for(i in 0 until k) {
                        val cx=width*(l+r)*.5f+size*(if(k==1) 0f else if(i%2==0) -.023f else .028f)
                        val cy=height*t+step*(i+.5f)
                        val a=if(i%2==0) (if(hero)-6.5f else 5.5f) else (if(hero)4.5f else -3.5f)
                        out.add(Frame(cx-size/2,cy-size*.561f,size,size*1.122f,a))
                    }
                }
                if (n==3) {
                    stack(.012f,.585f,notch*.44f,1,true)
                    stack(.53f,.99f,notch,2,false)
                } else if(n in 4..6) {
                    stack(.012f,.41f,0f,2,true)
                    if(n==4) {
                        stack(.414f,.747f,notch*.74f,1,false)
                        stack(.708f,.999f,notch*1.22f,1,true)
                    } else {
                        stack(.379f,.713f,notch*.92f,n-4,false)
                        stack(.685f,.996f,notch,2,false)
                    }
                } else if(n>=7) {
                    val k=if(n==10)4 else 3
                    stack(.015f,.38f,0f,k,true)
                    stack(.35f,.695f,notch*.9f,(n-k+1)/2,false)
                    stack(.67f,.99f,notch,(n-k)/2,false)
                }
                if(out.size==n) return out
            }
            val rows=when {
                n==1 -> 1
                n<=3 && aspect>=1.46f -> 1
                n<=4 && aspect>=2.3f -> 1
                n<=6 && aspect>.94f -> 2
                n<=3 -> 2
                n>=8 && aspect<.9f -> 4
                else -> 3
            }
            val top=height*notch
            val rowH=(height-top)/rows
            val out=ArrayList<Frame>()
            for(r in 0 until rows) {
                val count=n/rows+if(r<n%rows)1 else 0
                val size=min(width/(count*.935f+.18f),rowH*.765f)
                val mid=(count-1)*.5f
                for(j in 0 until count) {
                    val main=r==0 && j==count/2
                    val s=size*(if(main)1.035f else .944f)
                    val cx=width*.5f+(j-mid)*size*.928f
                    val cy=top+rowH*(r+.50f)+(if(main)-.022f else .02f)*size
                    val angle=when {
                        main -> 2.6f
                        j<mid -> -7f+r*1.7f
                        j>mid -> 6.5f-r*1.7f
                        else -> -3f
                    }
                    val card=Frame(cx-s*.5f,cy-s*.561f,s,s*1.122f,angle)
                    if(main) out.add(0,card) else out.add(card)
                }
            }
            return out
        }
        if(n==1) return listOf(Frame(0f,height*notch,width,height*(1f-notch)))
        val columns=when {
            aspect<.92f && n<=3 -> 1
            aspect>=2.6f && n>=7 -> 5
            aspect>=2.4f && n>=5 -> 4
            n>=8 && aspect>=1.38f -> 4
            n>=5 || (aspect>=2.35f && n>=3) -> 3
            else -> 2
        }
        val counts=IntArray(columns)
        val feature=columns>1 && n<columns*3
        counts[0]=if(columns==1)n else if(feature && n<=5)1 else maxOf(1,n/columns)
        var remaining=n-counts[0]
        for(i in 1 until columns) {
            counts[i]=remaining/(columns-i)
            remaining-=counts[i]
        }
        val cuts=FloatArray(columns+1){it.toFloat()/columns}
        if(columns==2) cuts[1]=if(counts[0]==1) .572f else .505f
        if(columns==3) {
            cuts[1]=if(feature).406f else .333f
            cuts[2]=(1+cuts[1])*.5f
        }
        if(columns==4) {
            cuts[1]=.302f; cuts[2]=.54f; cuts[3]=.774f
        }
        if(columns>1 && notch>0f) {
            val k=(1 until columns).minByOrNull{abs(cuts[it]-edge)}!!
            cuts[k]=edge.coerceIn(cuts[k-1]+.126f,cuts[k+1]-.126f)
        }
        val out=ArrayList<Frame>()
        for(i in counts.indices) {
            val left=cuts[i]*width
            val right=cuts[i+1]*width
            val top=if(cuts[i+1]>edge+.0001f) height*notch else 0f
            val m=counts[i]
            fun boundary(j:Int):Float {
                val bias=if(j==0 || j==m)0f else (if((i+j)%2==0)1f else -1f)*.12f/m
                return top+(height-top)*(j.toFloat()/m+bias)
            }
            for(j in 0 until m) {
                val y0=boundary(j); val y1=boundary(j+1)
                if(style==GALLERY) {
                    out.add(Frame(left+gap/2,y0+gap/2,right-left-gap,y1-y0-gap))
                } else {
                    // Both sides of a seam share the same sloped line, even for
                    // columns with different numbers of photos.
                    fun point(col:Int,row:Int,side:Int):Pair<Float,Float> {
                        val dx=if(row==0 || row==m)0f else (if(row%2==0)1f else -1f)*.074f*height/m
                        val y=boundary(row)+side*dx
                        val slope=if(col==0 || col==columns)0f else if(col%2==0) .071f else -.071f
                        val x=cuts[col]*width+(y-height*.50f)*slope
                        return x to y
                    }
                    val corners=listOf(point(i,j,-1),point(i+1,j,1),point(i+1,j+1,1),point(i,j+1,-1))
                    val x=corners.minOf{it.first};val y=corners.minOf{it.second}
                    val w=corners.maxOf{it.first}-x;val h=corners.maxOf{it.second}-y
                    val contour=corners.map { (px,py) ->
                        val insetX=(gap*.39f/w).coerceAtMost(.08f)
                        val insetY=(gap*.39f/h).coerceAtMost(.08f)
                        insetX+(px-x)/w*(1f-insetX*2) to insetY+(py-y)/h*(1f-insetY*2)
                    }
                    out.add(Frame(x,y,w,h,contour=contour))
                }
            }
        }
        return out
    }

    /** Greedily fit unequal discs around one portrait. Only runs on album generation. */
    private fun bubbles(n:Int,w:Float,h:Float,edge:Float,top:Float,gap:Float):List<Frame> {
        val out=ArrayList<Frame>(n)
        val short=min(w,h)
        val first=short*when(n) { 1 -> .464f; 2,3 -> .326f; 4,5 -> .293f; else -> .228f }
        val cx=if(n==1) w/2 else if(w>=h) w*.393f else w*.46f
        val cy=if(w<h && n>1) h*.345f else h*.526f
        val r=minOf(first,cx,cy,h-cy,if(cx+first>edge)cy-top else first).coerceAtLeast(short*.12f)
        out.add(Frame(cx-r,cy-r,2*r,2*r))
        repeat(n-1) {
            var bx=0f;var by=0f;var br=0f
            for(y in 1 until 42) for(x in 1 until 60) {
                val x0=x*w/60;val y0=y*h/42
                var radius=minOf(x0,w-x0,y0,h-y0)
                if (top>0f && x0+radius>edge) radius=min(radius,maxOf(edge-x0,y0-top))
                if(radius<=br) continue
                for(f in out) {
                    val dx=x0-(f.x+f.w/2);val dy=y0-(f.y+f.h/2)
                    radius=min(radius,sqrt(dx*dx+dy*dy)-f.w/2-gap)
                    if(radius<=br) break
                }
                if(radius>br) { br=radius;bx=x0;by=y0 }
            }
            out.add(Frame(bx-br,by-br,br*2,br*2))
        }
        return out
    }
}
