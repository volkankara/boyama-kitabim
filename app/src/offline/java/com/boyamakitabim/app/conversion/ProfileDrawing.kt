package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry

/** Full side views often have no reliable 478-point fit. Locate the one exposed eye from the
 * brow indentation and the projecting nose in the actual outside silhouette. */
internal object ProfileDrawing {
    fun draw(page:FramedPortrait, target:Mat, m:NativeImages, fields:Mat?=null, pupils:Mat?=null):Boolean {
        val skin=m.equalsLabel(page.classes,3)
        val b=Geometry.boundingRect(skin)
        if (b.width<46 || b.height<70) return false
        val wb=b.width.toDouble();val hb=b.height.toDouble()
        val face=ByteArray(ART_W*ART_H).also{skin.get(0,0,it)}
        val outline=ByteArray(face.size).also{page.silhouette.get(0,0,it)}
        val tones=PhotoTones(page.reference)
        fun row(v:Double)=(b.y+hb*v).roundToInt().coerceIn(0,ART_H-1)
        fun rim(y:Int,sign:Int):Int? {
            val xs=if(sign>0)(b.x+b.width-1 downTo b.x) else (b.x until b.x+b.width)
            return xs.firstOrNull{face[y*ART_W+it].toInt()!=0}
        }
        fun outside(x:Int,y:Int,sign:Int)=outline[y*ART_W+(x+sign*4).coerceIn(0,ART_W-1)].toInt()==0
        data class Side(val sign:Int,val y:Int,val prominence:Double)
        val side=listOf(-1,1).mapNotNull{s->
            val samples=(row(.49)..row(.67) step 2).mapNotNull{y->rim(y,s)?.takeIf{outside(it,y,s)}?.let{x->x to y}}
            val nose=samples.maxByOrNull{it.first*s}?:return@mapNotNull null
            val notch=(row(.36)..row(.50) step 2).mapNotNull{y->rim(y,s)?.takeIf{outside(it,y,s)}}.sorted()
            if(notch.size<hb*.027)return@mapNotNull null
            val x=notch[if(s>0)notch.size/5 else notch.size*4/5]
            Side(s,nose.second,(nose.first-x)*s/wb)
        }.maxByOrNull{it.prominence}?:return false
        if(side.prominence !in .042.. .41)return false
        val s=side.sign
        val eyeY=side.y-hb*.159
        val pen=(hb*.0068).coerceIn(1.5,4.6)
        fun trace(y:Double,from:Double,to:Double,r:Double,arch:Double):List<Point>{
            val x=rim(y.roundToInt().coerceIn(0,ART_H-1),s)?:return emptyList()
            val guide=(0..12).map{i->
                val t=i/12.0
                Point(x-s*wb*(from+(to-from)*t),y+arch*hb*sin(t*PI))
            }
            val d=(hb*.010).coerceIn(2.0,9.0)
            val path=FeatureCurves.trace(guide,hb*r,maxOf(1.1,hb*.0024)){q,_,_->
                val ix=q.x.roundToInt().coerceIn(0,ART_W-1);val iy=q.y.roundToInt().coerceIn(0,ART_H-1)
                if(face[iy*ART_W+ix].toInt()==0) -150.0 else
                    (tones.light(Point(q.x,q.y-d))* .61+tones.light(Point(q.x,q.y+d))*.39-tones.light(q))
            }
            return path.indices.map{i->
                val a=path[maxOf(0,i-1)];val c=path[minOf(path.lastIndex,i+1)]
                Point(path[i].x,.25*a.y+.5*path[i].y+.25*c.y)
            }
        }
        val eye=trace(eyeY,.032,.150,.032,-.006)
        if(eye.size<4)return false
        val p=eye[6]
        val contrast=tones.light(Point(p.x,p.y-hb*.017))-tones.light(p)
        if(contrast<3.5)return false
        val below=eye.indices.map{i->
            val u=i.toDouble()/eye.lastIndex
            Point(eye[i].x,eye[i].y+minOf(wb*.018,hb*.014)*sin(PI*u))
        }
        val aperture=eye+below.asReversed().drop(1).dropLast(1)
        fields?.let { out->
            val mask=m.keep(Mat.zeros(ART,CvType.CV_8U))
            VectorPaths.fill(mask,VectorPaths.smooth(aperture,true),WHITE)
            org.opencv.imgproc.Imgproc.threshold(mask,mask,127.0,255.0,org.opencv.imgproc.Imgproc.THRESH_BINARY)
            out.setTo(Scalar.all(1.0),mask)
        }
        VectorPaths.stroke(target,PenCurve(aperture,true),pen*.53)
        FeatureCurves.tapered(target,eye,pen*1.15)
        val iris=eye.subList(3,10).minBy{tones.light(Point(it.x,it.y+pen))}
        val center = Point(iris.x, iris.y + pen * .53)
        val radius = maxOf(1, (pen * .79).roundToInt())
        org.opencv.imgproc.Imgproc.circle(target, center, radius, BLACK, -1, org.opencv.imgproc.Imgproc.LINE_AA)
        pupils?.let { org.opencv.imgproc.Imgproc.circle(it, center, radius, WHITE, -1, org.opencv.imgproc.Imgproc.LINE_AA) }
        val brow=trace(eyeY-hb*.084,.017,.16,.030,-.009)
        if(brow.isNotEmpty()) FeatureCurves.tapered(target,brow,pen*2.05)
        val lips=trace(side.y+hb*.147,.0,.094,.036,.008)
        if(lips.size>3){
            val y=lips.first().y.roundToInt()
            val edge=rim(y,s)
            FeatureCurves.tapered(target, if(edge!=null)listOf(Point(edge.toDouble(),y.toDouble()))+lips else lips,pen)
        }
        val nostril=trace(side.y+.013*hb,.026,.110,.024,-.004)
        if(nostril.size>3)FeatureCurves.tapered(target,nostril,pen*1.18)
        val rear = if (s>0) b.x.toDouble() else (b.x+b.width-1).toDouble()
        fun at(u:Double,v:Double)=Point(rear+s*wb*u,b.y+v*hb)
        fun localStats(u:Double,v:Double):Pair<Double,Double>{
            val values=ArrayList<Double>();val texture=ArrayList<Double>()
            for(i in -3..3)for(j in -3..3){
                val pt=at(u+.012*i,v+.008*j);val x=pt.x.roundToInt().coerceIn(0,ART_W-1);val y=pt.y.roundToInt().coerceIn(0,ART_H-1)
                if(face[y*ART_W+x].toInt()==0)continue
                val l=tones.light(pt);values+=l
                texture+=abs(l-(tones.light(Point(pt.x-2,pt.y))+tones.light(Point(pt.x+2,pt.y))+tones.light(Point(pt.x,pt.y-2))+tones.light(Point(pt.x,pt.y+2)))*.25)
            }
            if(values.isEmpty())return 255.0 to 0.0
            return values.sorted()[values.size/2] to texture.average()
        }
        // Shadow on the lit cheek alone cannot create a beard.
        val bare=localStats(.58,.53);val jaw=localStats(.61,.90)
        if (bare.first-jaw.first>13 && jaw.second>bare.second*1.25+.25) {
            val lowerY=row(.80);val upperY=row(.695)
            val root=rim(lowerY,-s);val top=rim(upperY,s)
            if(root!=null && top!=null){
                val knots=listOf(Point(root.toDouble(),lowerY.toDouble()),at(.22,.69),at(.21,.52),
                    at(.31,.64),at(.47,.74),at(.64,.79),at(.80,.745),Point(top.toDouble(),upperY.toDouble()))
                val guide=FeatureCurves.regular(VectorPaths.smooth(knots,false),4.8)
                val fitted=FeatureCurves.trace(guide,(hb*.020).coerceIn(3.0,13.0),2.0,true){q,normal,_->
                    val d=wb*.024
                    abs(tones.light(Point(q.x+normal.x*d,q.y+normal.y*d))-tones.light(Point(q.x-normal.x*d,q.y-normal.y*d)))
                }
                VectorPaths.stroke(target,PenCurve(VectorPaths.simplify(fitted,false,3.1),false),pen*.82)
            }
        }
        val ear=localStats(.12,.53);val temple=localStats(.33,.47)
        if(ear.first+9<temple.first){
            val earKnots=listOf(at(.06,.56),at(.055,.49),at(.12,.446),at(.18,.468),
                at(.19,.526),at(.14,.55),at(.15,.586))
            val guide=FeatureCurves.regular(VectorPaths.smooth(earKnots,false),4.0)
            val fitted=FeatureCurves.trace(guide,hb*.018,2.1){q,_,_->-tones.light(q)*.48}
            FeatureCurves.tapered(target,VectorPaths.simplify(fitted,false,2.7),pen*1.16)
        }
        return true
    }
}
