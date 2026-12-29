package br.com.mundomagia.domain

import kotlin.math.*

/**
 * Measures the form of a finger trace instead of comparing it point by point with a template, so a circle counts
 * wherever it starts and whichever way it turns. Touch only: the wand uses its own trained models.
 * A penalty of 0.15 is the limit accepted at the standard sensitivity (0.85).
 */
class TouchShape private constructor(private val path:List<Pair<Double,Double>>) {
    private val start=path.first()
    private val end=path.last()
    private val length=path.zipWithNext().sumOf{(a,b)->hypot(b.first-a.first,b.second-a.second)}
    private val chord=hypot(end.first-start.first,end.second-start.second)
    private val width=path.maxOf{it.first}-path.minOf{it.first}
    private val height=path.maxOf{it.second}-path.minOf{it.second}

    /** 0 up to [good], 0.15 at [limit], growing linearly beyond it. Works in both directions. */
    private fun penalty(value:Double,good:Double,limit:Double):Double=(LIMIT*(value-good)/(limit-good)).coerceIn(0.0,1.0)

    fun confidence(gesture:LabGesture):Double=1.0-when(gesture){
        LabGesture.UP->line(0.0,1.0)
        LabGesture.DOWN->line(0.0,-1.0)
        LabGesture.RIGHT->line(1.0,0.0)
        LabGesture.LEFT->line(-1.0,0.0)
        LabGesture.CIRCLE->circle()
        LabGesture.ZIGZAG->zigzag()
    }

    private fun line(dx:Double,dy:Double):Double{
        if(chord<1e-6)return 1.0
        val ux=(end.first-start.first)/chord;val uy=(end.second-start.second)/chord
        val angle=Math.toDegrees(acos((ux*dx+uy*dy).coerceIn(-1.0,1.0)))
        val bend=path.maxOf{abs((it.first-start.first)*uy-(it.second-start.second)*ux)}/chord
        return maxOf(penalty(angle,12.0,32.0),penalty(bend,.10,.27),penalty(length/chord,1.10,1.28))
    }

    val turns:Double
    private val steadiness:Double
    private val roundness:Double
    init{
        val cx=(path.maxOf{it.first}+path.minOf{it.first})/2;val cy=(path.maxOf{it.second}+path.minOf{it.second})/2
        val radii=path.map{hypot(it.first-cx,it.second-cy)}
        val mean=radii.average()
        roundness=if(mean<1e-6)1.0 else sqrt(radii.sumOf{(it-mean)*(it-mean)}/radii.size)/mean
        val sweeps=path.zipWithNext().map{(a,b)->
            val d=atan2(b.second-cy,b.first-cx)-atan2(a.second-cy,a.first-cx)
            if(d>PI)d-2*PI else if(d<-PI)d+2*PI else d
        }
        turns=abs(sweeps.sum())/(2*PI)
        steadiness=sweeps.sumOf{abs(it)}.let{if(it<1e-6)0.0 else abs(sweeps.sum())/it}
    }
    private fun circle():Double=maxOf(penalty(turns,.88,.74),penalty(turns,1.5,2.6),penalty(roundness,.17,.29),
        penalty(steadiness,.95,.86),penalty(min(width,height)/max(width,height),.62,.42))

    /** Alternating climbs and descents, ignoring wobble smaller than a quarter of the height. */
    val legs:List<Double>
    init{
        val found=mutableListOf<Double>()
        var anchor=start.second;var extreme=anchor;var direction=0
        val wobble=height*.25
        for((_,y) in path){
            when{
                direction==0->if(abs(y-anchor)>wobble){direction=if(y>anchor)1 else -1;extreme=y}
                (y-extreme)*direction>=0->extreme=y
                abs(y-extreme)>wobble->{found+=abs(extreme-anchor);anchor=extreme;extreme=y;direction=-direction}
            }
        }
        if(direction!=0)found+=abs(extreme-anchor)
        legs=found
    }
    private fun zigzag():Double{
        if(legs.size !in 4..14||width<1e-6||height<1e-6)return 1.0
        val advance=abs(end.first-start.first)/width
        val back=path.zipWithNext().sumOf{(a,b)->abs(b.first-a.first)}/width
        return maxOf(penalty(height/width,.18,.11),penalty(advance,.85,.68),penalty(back,1.12,1.32),
            penalty(legs.min()/height,.45,.27))
    }

    companion object {
        private const val LIMIT=.15
        private const val SAMPLES=96
        const val MIN_SIZE=.15

        fun size(points:List<Point>):Double=if(points.isEmpty())0.0 else
            max(points.maxOf{it.x}-points.minOf{it.x},points.maxOf{it.y}-points.minOf{it.y})

        fun of(points:List<Point>):TouchShape?{
            val scale=size(points)
            if(points.size<2||!scale.isFinite()||scale<MIN_SIZE)return null
            val p=points.map{it.x/scale to it.y/scale}
            val travelled=mutableListOf(0.0)
            p.zipWithNext().forEach{(a,b)->travelled+=travelled.last()+hypot(b.first-a.first,b.second-a.second)}
            val total=travelled.last()
            if(!total.isFinite()||total<.3||total>30)return null
            var j=1
            val even=(0 until SAMPLES).map{i->
                val goal=total*i/(SAMPLES-1)
                while(j<travelled.lastIndex&&travelled[j]<goal)j++
                val span=travelled[j]-travelled[j-1]
                val f=if(span==0.0)0.0 else ((goal-travelled[j-1])/span).coerceIn(0.0,1.0)
                val a=p[j-1];val b=p[j]
                (a.first+(b.first-a.first)*f) to (a.second+(b.second-a.second)*f)
            }
            // Three-point average removes finger tremor; the ends stay where the child put them.
            return TouchShape(even.indices.map{i->
                if(i==0||i==even.lastIndex)even[i] else
                    (even[i-1].first+even[i].first+even[i+1].first)/3 to (even[i-1].second+even[i].second+even[i+1].second)/3
            })
        }
    }
}

/** One short sentence a small child can act on. It never decides whether a trace is accepted. */
object GestureCoach {
    fun hint(target:LabGesture?,points:List<Point>,recognized:LabGesture?=null):String{
        if(points.size<5)return "Quase! Encoste o dedo e arraste devagar."
        val shape=TouchShape.of(points)?:return "Quase! Faça um desenho maior."
        if(target==null)return "Quase! Escolha um movimento e passe o dedo na linha dourada."
        if(recognized!=null&&recognized!=target)return "Esse foi outro movimento. Siga a linha dourada."
        return when(target){
            LabGesture.CIRCLE->if(shape.turns<.88)"Quase! Dê a volta toda, até fechar a bolinha." else "Quase! Faça uma bola bem redonda."
            LabGesture.ZIGZAG->if(shape.legs.size<4)"Quase! Suba, desça, suba e desça." else "Quase! Faça as pontas maiores, andando para o lado."
            LabGesture.UP->"Quase! Suba o dedo bem retinho."
            LabGesture.DOWN->"Quase! Desça o dedo bem retinho."
            LabGesture.RIGHT->"Quase! Siga a seta, bem retinho para o lado."
            LabGesture.LEFT->"Quase! Siga a seta, bem retinho para o lado."
        }
    }
}
