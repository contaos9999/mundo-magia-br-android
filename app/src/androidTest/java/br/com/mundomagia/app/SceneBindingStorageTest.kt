package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class SceneBindingStorageTest {
    @Test fun versionedBindingRoundTripAndLegacy(){
        val scene=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"America/Bahia"),"lumos")
        assertEquals(scene,ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(scene)))
        val j=JSONObject(ResidentialSceneStorage.encode(scene));j.remove("spell");j.put("version",1)
        assertEquals(scene.copy(spellId=null),ResidentialSceneStorage.decode(j.toString()))
        j.put("version",2);j.put("spell","nox")
        assertTrue(runCatching{ResidentialSceneStorage.decode(j.toString())}.isFailure)
    }
    @Test fun revokedGenerationCannotBeReinstalled(){
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(ctx)
        try{
            vault.revoke()
            val g=vault.generation()
            vault.revoke()
            val scene=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"America/Bahia"))
            val plan=LightingSchedule(scene,600,setOf(1),System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
            val token="token-test".toCharArray()
            try{assertFalse(vault.install(plan,token,"",g){true})}finally{token.fill('\u0000')}
            assertFalse(vault.configured())
        }finally{vault.revoke()}
    }
}
