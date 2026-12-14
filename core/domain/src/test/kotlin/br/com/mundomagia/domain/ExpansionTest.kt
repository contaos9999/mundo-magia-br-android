package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class ExpansionTest {
 @Test fun rankingCalculatesOnlyUniqueMatches(){
    val m=CompletedDuel("m","a","b",DuelOutcome.FIRST_WINS)
    assertEquals(listOf("a" to 3,"b" to 0),FamilyRanking.scores(listOf(m)))
    assertFails{FamilyRanking.scores(listOf(m,m))}
    assertEquals(listOf("a" to 4,"b" to 0),FamilyRanking.scores(listOf(m,CompletedDuel("n","a","virtual-bot",DuelOutcome.DRAW))))
 }
 @Test fun coachingTargetsWeakGesturesWithoutChangingClassifier(){
    val data=LabGesture.entries.flatMap{g->List(8){PracticeObservation(g,g!=LabGesture.LEFT)}}
    assertEquals(LabGesture.LEFT,AdaptiveCoach.recommend(data).gesture)
    assertEquals(LabGesture.UP,AdaptiveCoach.recommend(emptyList()).gesture)
    assertEquals(1,AdaptiveCoach.recommend(data).rulesVersion)
 }
 @Test fun questBranchesAndRejectsWrongAnswersWithoutPenalty(){
    val q=BranchingQuest();assertTrue(q.advance("start"));assertTrue(q.advance("bridge"))
    q.pause();assertFalse(q.advance("reparo"));q.resume()
    assertFalse(q.advance("nox"));assertEquals(QuestStage.BRIDGE,q.stage)
    assertTrue(q.advance("reparo"));assertFalse(q.advance("reparo"))
    val garden = BranchingQuest()
    assertTrue(garden.advance("start"))
    assertTrue(garden.advance("garden"))
    assertFalse(garden.advance("orchideous"))
    assertEquals(QuestStage.GARDEN, garden.stage)
    assertTrue(garden.advance("aguamenti"))
    assertEquals(QuestStage.COMPLETE, garden.stage)
 }
}
