package br.com.mundomagia.app

import br.com.mundomagia.domain.ProtectedSessionAuthority

/** Both revocation boundaries must run even when cleanup of one consumer fails. */
internal object EmergencyStopCoordinator {
    data class Result(val local:Boolean,val schedule:Boolean)
    fun stop(authority:ProtectedSessionAuthority,vault:LightingScheduleVault,closeLocal:(Int)->Unit):Result{
        val revoked=runCatching{authority.revokeAll()}.isSuccess
        val local=runCatching{closeLocal(authority.generation())}.isSuccess
        val schedule=runCatching{vault.revoke()}.isSuccess
        return Result(revoked&&local,schedule)
    }
}
