package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LightingScheduleGateTest {
    @Test fun persistedOccurrenceCannotDispatchAfterReplacementOrRevocation(){
        // Exercise the actual private preferences and vault dispatch boundary.
        // This is an isolated boundary test, not a valid installed schedule or
        // a claim of WorkManager execution, encrypted record or physical action.
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val prefs=ctx.getSharedPreferences("lighting_schedule_v1",Context.MODE_PRIVATE)
        val id=UUID.randomUUID().toString()
        val due=123456L
        val live=AtomicBoolean(true)
        val vault=LightingScheduleVault(ctx)
        assertFalse("test must start without an installed schedule",vault.configured())
        try{
            check(prefs.edit().clear().putString("id",id).putBoolean("ready",true).putLong("claim",due).commit())
            val gate=vault.occurrenceGate(id,due){live.get()}
            val wrong=vault.occurrenceGate(id,due+1){true}
            assertFalse(wrong.allowed())
            assertFalse(wrong.dispatch{error("wrong occurrence")})
            assertNull(wrong.watch{error("wrong occurrence")})
            val cancelled=AtomicBoolean(false)
            val watcher=checkNotNull(gate.watch{cancelled.set(true)})
            try{
                assertNull(gate.watch{error("duplicate watcher")})
                assertTrue(gate.dispatch{true})
                live.set(false)
                assertFalse(gate.dispatch{error("expired occurrence")})
                live.set(true)
                vault.revoke(id)
                assertTrue(cancelled.get())
                assertFalse(gate.dispatch{error("revoked occurrence")})
                assertNull(gate.watch{error("revoked occurrence")})
            }finally{watcher.close()}
        }finally{
            vault.revoke(id)
        }
    }
}
