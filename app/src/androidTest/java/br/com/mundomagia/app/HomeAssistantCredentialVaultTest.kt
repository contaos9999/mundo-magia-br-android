package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAssistantCredentialVaultTest {
    @Test fun protectedVaultRejectsWrongProfileTargetVersionReplayAndRevokedKey(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=HomeAssistantCredentialVault(context)
        val owner=java.util.UUID.randomUUID().toString()
        val other=java.util.UUID.randomUUID().toString()
        val endpoint=checkNotNull(HomeEndpoint.parse("https://192.168.1.8","light.vault_fixture"))
        val second=checkNotNull(HomeEndpoint.parse(endpoint.base,"light.other_fixture"))
        val secret="synthetic-ha-credential".toCharArray()
        val authority=ProtectedSessionAuthority{1000L}
        val management=ProtectedScope.HOME_ASSISTANT_CREDENTIAL
        val read=ProtectedScope.HOME_ASSISTANT_READ
        fun issue(scope:ProtectedScope,target:String)=checkNotNull(authority.issue(authority.generation(),scope,target,true,true))
        fun readTarget(e:HomeEndpoint)=protectedActionTarget(e.base,e.entity,HomeOperation.READ.name)
        try{
            authority.bindProfile(owner)
            val save=issue(management,haCredentialTarget(endpoint,true))
            val original=authority.securityContext()
            assertFalse(vault.saveAuthorized(second,secret,authority,save,original))
            assertFalse(vault.saveAuthorized(endpoint,secret,authority,save,original.copy(schemaVersion=2)))
            assertTrue(vault.saveAuthorized(endpoint,secret,authority,save,original))
            assertFalse(vault.saveAuthorized(endpoint,secret,authority,save,original))
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,save,original))
            authority.revoke(save)
            val g=issue(read,readTarget(endpoint))
            val security=authority.securityContext()
            assertNull(vault.readForOperation(second,HomeOperation.READ,authority,g,security))
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,g,security.copy(profileId=other)))
            val loaded=checkNotNull(HomeAssistantCredentialVault(context).readForOperation(endpoint,HomeOperation.READ,authority,g,security))
            try{assertArrayEquals(secret,loaded)}finally{loaded.fill('\u0000')}
            val prefs=context.getSharedPreferences("ha_credentials_private_v1",android.content.Context.MODE_PRIVATE)
            val id=protectedActionTarget("ha-credential-v1",owner,endpoint.base,endpoint.entity)
            val raw=checkNotNull(prefs.getString(id,null))
            assertFalse(raw.contains(String(secret)))
            val bytes=android.util.Base64.decode(raw,android.util.Base64.NO_WRAP)
            bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte()
            assertTrue(prefs.edit().putString(id,android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP)).commit())
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,g,security))
            assertTrue(prefs.edit().putString(id,raw).commit())
            authority.bindProfile(other)
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,g,security))
            val wrong=issue(read,readTarget(endpoint))
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,wrong,authority.securityContext()))
            authority.bindProfile(owner)
            val revoke=issue(management,haCredentialTarget(endpoint,false))
            assertTrue(vault.revokeAuthorized(endpoint,authority,revoke,authority.securityContext()))
            authority.revoke(revoke)
            val after=issue(read,readTarget(endpoint))
            assertNull(vault.readForOperation(endpoint,HomeOperation.READ,authority,after,authority.securityContext()))
        }finally{
            authority.revokeAll();authority.bindProfile(owner)
            val revoke=issue(management,haCredentialTarget(endpoint,false))
            vault.revokeAuthorized(endpoint,authority,revoke,authority.securityContext())
            authority.revokeAll();secret.fill('\u0000')
        }
    }
}
