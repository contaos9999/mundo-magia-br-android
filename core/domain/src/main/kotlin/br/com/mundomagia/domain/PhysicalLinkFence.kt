package br.com.mundomagia.domain

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One object per observed GATT connection. It cannot be reset or rebound.
 * Loss before, during or after grant installation is fail closed.
 * The authority remains the only place that admits a protected dispatch.
 */
class PhysicalLinkFence(private val authority:ProtectedSessionAuthority){
    private val lost=AtomicBoolean(false)
    private val origin=AtomicReference<ProtectedSessionAuthority.Grant?>(null)
    fun live()=!lost.get()

    fun bind(grant:ProtectedSessionAuthority.Grant):Boolean{
        if(!origin.compareAndSet(null,grant))return false
        if(!authority.bindPhysicalLink(grant,this)||!live()){
            authority.revokePhysicalOrigin(grant)
            return false
        }
        return true
    }

    internal fun markLost(){check(Thread.holdsLock(authority));lost.set(true)}

    fun lose(){authority.losePhysicalLink(this)}
}
