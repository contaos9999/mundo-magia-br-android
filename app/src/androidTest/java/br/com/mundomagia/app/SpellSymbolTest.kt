package br.com.mundomagia.app

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The symbol in the book must be the movement itself: copying what is drawn has to complete the spell. */
@RunWith(AndroidJUnit4::class)
class SpellSymbolTest {
    @get:Rule val compose=createComposeRule()

    /** A finger following the drawn line, in the same units the touch pad reports. */
    private fun follow(line:List<Offset>,scale:Float,started:Long)=line.mapIndexed{i,p->
        Point((p.x/scale).toDouble(),(-p.y/scale).toDouble(),started+i*25L)}

    @Test fun copyingEachOfThe62BookSymbolsCompletesItsOwnSpellAndNoOther(){
        val sizes=listOf(Size(420f,270f),Size(980f,440f))
        assertEquals(62,CatalogueGuides.entries.size)
        for(size in sizes)for((id,steps) in CatalogueGuides.entries){
            val cells=spellSymbolCells(steps.size,size)
            val practice=CataloguePractice(id,"livro",0)
            var now=1000L
            val drawn=steps.mapIndexed{i,gesture->
                val points=follow(gesturePoints(gesture,cells[i].center,cells[i].span),cells[i].span,now)
                now=points.last().t+20
                val result=practice.submit(GestureTrace("livro",Source.SIMULATED,points,true),now,.85)
                assertEquals("$id etapa ${i+1}",if(i==steps.lastIndex)CataloguePracticeResult.COMPLETED else CataloguePracticeResult.STEP_ACCEPTED,result)
                now+=200 // the next drawing starts after the previous one was accepted
                gesture
            }
            assertEquals(listOf(id),CatalogueGuides.entries.filterValues{it==drawn}.keys.toList())
            // Nothing is drawn outside the symbol, where it would be cut.
            cells.flatMapIndexed{i,c->gesturePoints(steps[i],c.center,c.span)}.forEach{
                assertTrue("$id fora do quadro",it.x in 0f..size.width&&it.y in 0f..size.height)
            }
        }
    }

    @Test fun fingerOverThePadDrawingIsAcceptedForEveryMovement(){
        val target=mutableStateOf(LabGesture.UP)
        var captured:List<Point>?=null
        val journey=GestureGameJourneySupport(compose)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){TouchTrainingPad(target.value,true,{}, {captured=it},motionAllowed=false)}}}
        for(gesture in LabGesture.entries){
            compose.runOnIdle{target.value=gesture;captured=null}
            // Real touchscreen events: the pad times the finger with the device clock.
            journey.draw("Área de treino simulado. Gesto "+gesture.ptName(),gesturePoints(gesture,Offset.Zero,.68f))
            compose.waitUntil(5000){captured!=null}
            val points=compose.runOnIdle{checkNotNull(captured)}
            val calibration=checkNotNull(MotionCalibrator.calibrate("dedo",Source.SIMULATED,TrajectoryRecognizer.stillFixture(points.last().t)))
            val candidate=TrajectoryRecognizer.recognize(GestureTrace("dedo",Source.SIMULATED,points,true),calibration,points.last().t+1,.85)
            assertTrue(gesture.ptName()+": "+candidate,candidate.matches(gesture,.85))
        }
    }

    /** A slow frame delivers the whole stroke in one event with history. It is still the child's stroke. */
    @Test fun strokeDeliveredInOnePacketBySlowPhoneIsStillAccepted(){
        var captured:List<Point>?=null
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){TouchTrainingPad(LabGesture.ZIGZAG,true,{}, {captured=it},motionAllowed=false)}}}
        val journey=GestureGameJourneySupport(compose)
        journey.awaitActivityFocus()
        val pad=compose.onNodeWithContentDescription("Área de treino simulado. Gesto zigue-zague").fetchSemanticsNode()
        val center=pad.positionInWindow+Offset(pad.size.width/2f,pad.size.height/2f)
        val line=gesturePoints(LabGesture.ZIGZAG,center,minOf(pad.size.width,pad.size.height)*.68f)
        fun send(event:MotionEvent)=InstrumentationRegistry.getInstrumentation().runOnMainSync{
            val activity=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single()
            activity.window.decorView.dispatchTouchEvent(event);event.recycle()
        }
        val down=SystemClock.uptimeMillis()
        send(MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,line[0].x,line[0].y,0))
        SystemClock.sleep(line.size*20L+40)
        val packet=MotionEvent.obtain(down,down+20,MotionEvent.ACTION_MOVE,line[1].x,line[1].y,0)
        line.drop(2).forEachIndexed{i,p->packet.addBatch(down+40+i*20L,p.x,p.y,1f,1f,0)}
        send(packet)
        send(MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,line.last().x,line.last().y,0))
        compose.waitUntil(5000){captured!=null}
        val points=checkNotNull(captured)
        val calibration=checkNotNull(MotionCalibrator.calibrate("dedo",Source.SIMULATED,TrajectoryRecognizer.stillFixture(points.last().t)))
        val candidate=TrajectoryRecognizer.recognize(GestureTrace("dedo",Source.SIMULATED,points,true),calibration,points.last().t+1,.85)
        assertTrue(points.size.toString()+" pontos: "+candidate,candidate.matches(LabGesture.ZIGZAG,.85))
    }

    @Test fun symbolSaysTheMovementsInOrder(){
        compose.setContent{MaterialTheme{SpellGestureSymbol(listOf(LabGesture.UP,LabGesture.LEFT,LabGesture.CIRCLE),Modifier.fillMaxWidth().height(120.dp),motion=false)}}
        compose.onNodeWithContentDescription("Movimento: cima, depois esquerda, depois círculo").assertIsDisplayed()
    }
}
