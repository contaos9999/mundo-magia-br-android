package br.com.mundomagia.domain

import java.util.concurrent.atomic.AtomicBoolean

/** One object per observed GATT connection. A lost link cannot be reset;
 * a live one may serve a later session, each with its own grant.
 * Loss before, during or after grant installation is fail closed.
 * The authority remains the only place that admits a protected dispatch.
 */
class PhysicalLinkFence(private val authority:ProtectedSessionAuthority){
    private val lost=AtomicBoolean(false)
    fun live()=!lost.get()

    fun bind(grant:ProtectedSessionAuthority.Grant):Boolean{
        if(!authority.bindPhysicalLink(grant,this)||!live()){
            authority.revokePhysicalOrigin(grant)
            return false
        }
        return true
    }

    internal fun markLost(){check(Thread.holdsLock(authority));lost.set(true)}

    fun lose(){authority.losePhysicalLink(this)}
}
