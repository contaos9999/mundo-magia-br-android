package br.com.mundomagia.domain

import org.junit.Test
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

/** Hand-like traces: tremor, tilt, uneven corners, slow drawing and pauses. Simulated, not recorded from people. */
class TouchShapeTest {
    private val now=100_000L
    private val calibration=MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
    private fun recognize(points:List<Point>,minimum:Double=.85)=
        TrajectoryRecognizer.recognize(GestureTrace("p",Source.SIMULATED,points,true),calibration,now,minimum).spellId
    private fun Random.gauss(sd:Double)=sd*sqrt(-2*ln(1-nextDouble()))*cos(2*PI*nextDouble())

    private fun draw(random:Random,duration:Long,shape:(Double)->Pair<Double,Double>,pause:Long=0):List<Point>{
        val size=random.nextDouble(.3,.9);val n=(duration/9).toInt().coerceIn(12,1100);val step=duration.toDouble()/(n-1)
        return (0 until n).map{i->
            val (x,y)=shape(i.toDouble()/(n-1))
            Point(size*x+random.gauss(.004),size*y+random.gauss(.004),
                now-duration+(i*step).toLong()-if(i<n/2)pause else 0)
        }
    }
    private fun hand(g:LabGesture,r:Random):(Double)->Pair<Double,Double> = when(g){
        LabGesture.CIRCLE->{
            val from=r.nextDouble(0.0,2*PI);val way=if(r.nextBoolean())1 else -1
            val squash=r.nextDouble(.78,1.25);val turn=r.nextDouble(.92,1.2);val drift=r.gauss(.05)
            ({u:Double->val a=from+way*2*PI*turn*u;(squash*cos(a)/2+drift*u) to sin(a)/2})
        }
        LabGesture.ZIGZAG->{
            val high=r.nextDouble(.25,.7);val first=if(r.nextBoolean())1 else -1;val way=if(r.nextBoolean())1 else -1
            val legs=r.nextInt(4,7);val y=(0..legs).map{(if(it%2==1)high*first else 0.0)+r.gauss(high*.09)}
            val x=(0..legs).map{way*(it+r.gauss(.1))/legs}
            ({u:Double->val k=(u*legs).toInt().coerceAtMost(legs-1);val f=u*legs-k
                (x[k]+(x[k+1]-x[k])*f) to (y[k]+(y[k+1]-y[k])*f)})
        }
        else->{
            val base=when(g){LabGesture.UP->PI/2;LabGesture.DOWN->-PI/2;LabGesture.LEFT->PI;else->0.0}
            val a=base+r.gauss(.13);val bow=r.gauss(.06)
            ({u:Double->val b=bow*sin(PI*u);(cos(a)*u-sin(a)*b) to (sin(a)*u+cos(a)*b)})
        }
    }

    @Test fun handDrawnMovementsAreAcceptedAndNeverSwapped(){
        for(g in LabGesture.entries){
            val r=Random(42+g.ordinal);val total=3000
            val seen=(1..total).map{recognize(draw(r,r.nextLong(150,9000),hand(g,r),if(it%4==0)900 else 0))}
            val right=seen.count{it==g.id}
            println("TOUCH_ACCEPTANCE $g $right/$total")
            assertTrue(right>=total*95/100,"$g accepted $right of $total")
            assertEquals(0,seen.count{it!=null&&it!=g.id},"$g taken for another movement")
        }
    }
    @Test fun circleCountsFromAnyPointInBothDirections(){
        for(start in 0..11)for(way in listOf(1,-1)){
            val points=draw(Random(1),900,{u->val a=PI*start/6+way*2*PI*u;cos(a)/2 to sin(a)/2})
            assertEquals(LabGesture.CIRCLE.id,recognize(points,.95),"start $start way $way")
        }
    }
    @Test fun otherDrawingsAreRefused(){
        fun lines(vararg p:Pair<Double,Double>):(Double)->Pair<Double,Double> ={u->
            val k=(u*(p.size-1)).toInt().coerceAtMost(p.size-2);val f=u*(p.size-1)-k
            (p[k].first+(p[k+1].first-p[k].first)*f) to (p[k].second+(p[k+1].second-p[k].second)*f)}
        val drawings=mapOf(
            "diagonal" to lines(0.0 to 0.0,1.0 to 1.0),"L" to lines(0.0 to 1.0,0.0 to 0.0,1.0 to 0.0),
            "V" to lines(0.0 to 1.0,.5 to 0.0,1.0 to 1.0),"Z" to lines(0.0 to 1.0,1.0 to 1.0,0.0 to 0.0,1.0 to 0.0),
            "back and forth" to lines(0.0 to 0.0,1.0 to 0.0,0.0 to 0.02),
            "half circle" to {u:Double->cos(PI*u)/2 to sin(PI*u)/2},
            "eight" to {u:Double->sin(2*PI*u)/2 to sin(4*PI*u)/2},
            "spiral" to {u:Double->u*cos(8*PI*u)/2 to u*sin(8*PI*u)/2})
        for((name,shape) in drawings)assertNull(recognize(draw(Random(3),1200,shape)),name)
        val r=Random(9);val accepted=mutableListOf<String>()
        repeat(3000){
            val k=(0..6).map{r.nextDouble() to r.nextDouble()}
            recognize(draw(r,1500,lines(*k.toTypedArray())))?.let{accepted+=it}
        }
        assertTrue(accepted.size<=60,"scribbles accepted: ${accepted.groupingBy{it}.eachCount()} of 3000")
    }
    @Test fun everyBookSpellCanBeCastByCopyingItsDrawing(){
        for(record in CanonicalSpell62.records)for(step in record.steps){
            val form=TrajectoryRecognizer.drawing(step)
            val points=form.mapIndexed{i,(x,y)->Point(x*.6,y*.6,now-1200+i*50L)}
            assertEquals(step.id,recognize(points,.95),record.spell.id)
        }
    }
    @Test fun hintsAreShortAndNameTheProblem(){
        assertEquals("Quase! Faça um desenho maior.",GestureCoach.hint(LabGesture.CIRCLE,(0..9).map{Point(it*.001,0.0,it*10L)}))
        val half=(0..30).map{Point(cos(PI*it/30)/2,sin(PI*it/30)/2,it*20L)}
        assertTrue("volta toda" in GestureCoach.hint(LabGesture.CIRCLE,half))
        for(g in LabGesture.entries)assertTrue(GestureCoach.hint(g,half).length<=60)
    }
}
