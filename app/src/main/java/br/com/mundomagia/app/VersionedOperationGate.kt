package br.com.mundomagia.app

import br.com.mundomagia.domain.PolicyDecision
import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority
import br.com.mundomagia.domain.SecurityContext

/** A single consumer operation bound to the original, versioned security context.
 * Retain this object across asynchronous PIN verification and transport callbacks.
 * The authority, not a copied Boolean or a refreshed context, controls the grant. */
internal class VersionedOperationGate(
    private val authority: ProtectedSessionAuthority,
    private val grant: ProtectedSessionAuthority.Grant?,
    private val security: SecurityContext?,
    private val scope: ProtectedScope,
    private val target: String,
    private val active: () -> Boolean = { true },
) {
    @Volatile private var started = false

    fun begin(): Boolean {
        if (started || !active() || !authority.beginOnceForContext(grant, scope, target, security)) return false
        started = true
        return true
    }

    fun allowed(): Boolean = started && active() &&
        authority.decisionForContext(grant, scope, target, security) == PolicyDecision.ALLOW

    fun dispatch(send: () -> Boolean): Boolean =
        started && active() && authority.dispatchForContext(grant, scope, target, security, send)

    fun watch(cancel: () -> Unit): AutoCloseable? =
        if (started && active()) authority.watchForContext(grant, scope, target, security, cancel) else null
}
