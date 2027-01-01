package br.com.mundomagia.app

import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority

/**
 * The steps of one request, each with its own permission. Ending a permission renews the session,
 * so the next step follows that renewal. A stop from outside, or another profile, ends them all.
 */
internal class RequestSteps(private val authority: ProtectedSessionAuthority) {
    private var expected = authority.generation()

    fun issue(access: ProtectedScope, target: String, verified: Boolean = false) =
        authority.issue(expected, access, target, explicit = true, deviceVerified = verified)

    fun finish(grant: ProtectedSessionAuthority.Grant) {
        val untouched = authority.generation() == expected
        authority.revoke(grant)
        expected = if (untouched) authority.generation() else STOPPED
    }

    private companion object { const val STOPPED = -1 }
}
