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
