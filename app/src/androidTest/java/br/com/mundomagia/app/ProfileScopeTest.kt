package br.com.mundomagia.app
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import br.com.mundomagia.domain.ProtectedSessionAuthority
import br.com.mundomagia.domain.PolicyDecision

@RunWith(AndroidJUnit4::class)
class ProfileScopeTest{
    @get:Rule val compose=createComposeRule()
    @Test fun switchingProfileDisposesOldSessionAndResetsChildState(){
        val disposed=mutableListOf<String>()
        compose.setContent{
            Column{
                var active by remember{mutableStateOf("a")}
                Button(onClick={active=if(active=="a")"b" else "a"}){Text("Trocar perfil")}
                ProfileScopedContent(active){
                    var value by remember{mutableIntStateOf(0)}
                    val id=active
                    DisposableEffect(Unit){onDispose{disposed.add(id)}}
                    Button(onClick={value++}){Text("Sessão "+id+" "+value)}
                }
            }
        }
        compose.onNodeWithText("Sessão a 0").performClick()
        compose.onNodeWithText("Sessão a 1").assertIsDisplayed()
        compose.onNodeWithText("Trocar perfil").performClick()
        compose.onNodeWithText("Sessão b 0").assertIsDisplayed()
        compose.runOnIdle{assertEquals(listOf("a"),disposed)}
        compose.onNodeWithText("Trocar perfil").performClick()
        compose.onNodeWithText("Sessão a 0").assertIsDisplayed()
        compose.runOnIdle{assertEquals(listOf("a","b"),disposed)}
    }
    @Test fun m01ProfileConsumerUsesPolicyDecisionForRealRoomMutation()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val authority=ProtectedSessionAuthority{100L}
        try{
            val one=ProfileRow("a","Perfil A","LEFT")
            val two=ProfileRow("b","Perfil B","RIGHT")
            val parent=authority.securityContext()
            assertTrue(ProfileSnapshots.createAuthorized(db,one,authority,parent))
            assertTrue(ProfileSnapshots.createAuthorized(db,two,authority,parent))
            authority.bindProfile("a");val live=authority.securityContext()
            val edited=one.copy(nickname="Atualizado")
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="b"))){
                assertFalse(ProfileSnapshots.updateAuthorized(db,edited,authority,bad))
                assertFalse(ProfileSnapshots.recordAuthorized(db,PracticeRow("bad","a","lab.line.up",true,true,1),authority,bad))
                assertFalse(ProfileSnapshots.favoriteAuthorized(db,FavoriteRow("a","lumos"),false,authority,bad))
            }
            assertEquals(one,db.dao().profiles().single{it.id=="a"})
            assertEquals(0,db.dao().attempts("a"));assertTrue(db.dao().favorites("a").isEmpty())
            assertFalse(ProfileSnapshots.updateAuthorized(db,two.copy(nickname="Invasão"),authority,live))
            assertEquals(PolicyDecision.LOCAL_ONLY,authority.decisionForLocalContext(live))
            assertTrue(ProfileSnapshots.updateAuthorized(db,edited,authority,live))
            assertTrue(ProfileSnapshots.recordAuthorized(db,PracticeRow("good","a","lab.line.up",true,true,1),authority,live))
            assertTrue(ProfileSnapshots.favoriteAuthorized(db,FavoriteRow("a","lumos"),false,authority,live))
            assertEquals(edited,db.dao().profiles().single{it.id=="a"})
            authority.revokeAll()
            assertFalse(ProfileSnapshots.favoriteAuthorized(db,FavoriteRow("a","lumos"),true,authority,live))
            assertEquals(listOf("lumos"),db.dao().favorites("a"))
            assertEquals(1,db.dao().attempts("a"))
            assertEquals(two,db.dao().profiles().single{it.id=="b"})
        }finally{db.close()}
        Unit
    }

    @Test fun m01ProfileConsumerRejectsAbsentOldInvalidAndWrongProfileSecurityContext()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val authority=ProtectedSessionAuthority{100L}
        try{
            val one=ProfileRow("a","Perfil A","LEFT")
            val two=ProfileRow("b","Perfil B","RIGHT")
            db.dao().createProfile(one);db.dao().createProfile(two)
            db.dao().addFavorite(FavoriteRow("a","lumos"));db.dao().addFavorite(FavoriteRow("b","nox"))
            authority.bindProfile("a");val first=authority.securityContext()
            for(bad in listOf(null,first.copy(schemaVersion=0),first.copy(schemaVersion=2),first.copy(generation=-1),first.copy(profileId="b"))){
                assertNull(ProfileSnapshots.loadAuthorized(db,"a",authority,bad))
            }
            assertNull(ProfileSnapshots.loadAuthorized(db,"b",authority,first))
            val valid=checkNotNull(ProfileSnapshots.loadAuthorized(db,"a",authority,first))
            assertEquals(one,valid.active);assertEquals(setOf("lumos"),valid.favorites)
            authority.bindProfile("b")
            assertNull(ProfileSnapshots.loadAuthorized(db,"a",authority,first))
            assertNull(ProfileSnapshots.loadAuthorized(db,"b",authority,first))
            val second=checkNotNull(ProfileSnapshots.loadAuthorized(db,"b",authority,authority.securityContext()))
            assertEquals(two,second.active);assertEquals(setOf("nox"),second.favorites)
            authority.revokeAll();assertNull(ProfileSnapshots.loadAuthorized(db,"b",authority,first))
        }finally{db.close()}
        Unit
    }

    @Test fun snapshotNeverMixesProfileProgressAndPreferences()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            val a=ProfileRow("a","Perfil A","LEFT");val b=ProfileRow("b","Perfil B","RIGHT")
            db.dao().createProfile(a);db.dao().createProfile(b)
            db.dao().recordAttempt(PracticeRow("a1","a","lab.line.up",true,true,1))
            db.dao().recordAttempt(PracticeRow("b1","b","lab.line.down",false,true,2))
            db.dao().addFavorite(FavoriteRow("a","lumos"));db.dao().addFavorite(FavoriteRow("b","nox"))
            val first=ProfileSnapshots.load(db,"a")
            val second=ProfileSnapshots.load(db,"b")
            assertEquals(a,first.active);assertEquals(setOf("lumos"),first.favorites);assertEquals(1,first.successes)
            assertEquals(b,second.active);assertEquals(setOf("nox"),second.favorites);assertEquals(0,second.successes)
            assertEquals(first,ProfileSnapshots.load(db,"a"))
            val unknown=ProfileSnapshots.load(db,"none")
            assertNull(unknown.active);assertTrue(unknown.favorites.isEmpty());assertEquals(0,unknown.attempts)
        }finally{db.close()}
        Unit
    }
}
