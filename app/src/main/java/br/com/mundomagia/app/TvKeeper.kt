package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class TvOrder(val scope: ProtectedScope) {
    MEET(ProtectedScope.TV_PAIR), READ(ProtectedScope.TV_READ), OFF(ProtectedScope.TV_POWER), ON(ProtectedScope.TV_POWER), FORGET(ProtectedScope.TV_REVOKE)
}

/** What happened, in the words of the child, and the television as it is saved now. */
internal data class TvAnswer(val text: String, val done: Boolean = false)

/** One conversation with one television, always inside the permission that the tap opened. */
internal class TvKeeper(private val context: Context) {
    private val book = TvBook(context)
    private val vault = TvCredentialVault(context)

    /** First time: keeps the identity, asks the television to accept and saves it. [code] is what the television with Google shows. */
    suspend fun meet(found: FoundTv, gate: VersionedOperationGate, code: suspend () -> String): TvAnswer = withContext(Dispatchers.IO) {
        val identity = TvFirstMeeting.read(found.brand, found.ip, gate::allowed)
            ?: return@withContext TvAnswer("A TV não respondeu. Ela está ligada e no mesmo Wi-Fi?")
        if (book.all().any { it.brand == found.brand && it.ip == found.ip && it.fingerprint != identity.fingerprint }) return@withContext TvAnswer(CHANGED)
        var tv = KnownTv(found.brand, found.name, found.ip, identity.fingerprint, identity.certificate)
        val target = tv.target ?: return@withContext TvAnswer("O número da TV não serve.")
        val trust = PinnedTvTrust.parse(target, tv.certificate)
            ?: return@withContext TvAnswer("O documento desta TV está vencido. Confira a data do celular e da TV.")
        val accepted = when (found.brand) {
            NativeTvBrand.ANDROID_TV -> AtvNative.pair(context, target, trust, gate::allowed, code)
            NativeTvBrand.SAMSUNG -> {
                val key = SamsungRemote.pair(target, trust, gate::allowed, gate::dispatch, gate::watch)
                try { key != null && keep(target, key, gate) } finally { key?.fill('\u0000') }
            }
            NativeTvBrand.LG_WEBOS -> LgNativeRemote.run(target, trust, CharArray(0), false, true, { key -> keep(target, key, gate) },
                gate::allowed, gate::dispatch, gate::watch) { tv = tv.copy(macs = it) } == LgResult.ACTIVE_REPORTED
        }
        if (!accepted) return@withContext TvAnswer(if (found.brand == NativeTvBrand.ANDROID_TV) "A TV não aceitou o código. Tente de novo." else "A TV não aceitou. Toque de novo e escolha Permitir na TV.")
        if (found.brand == NativeTvBrand.SAMSUNG) SamsungRemote.device(target, trust, gate::allowed)?.let { tv = tv.copy(macs = SamsungRemote.addresses(it)) }
        if (gate.dispatch { book.save(tv) }) TvAnswer("Pronto! A TV agora é nossa amiga.", true) else TvAnswer("Não deu para guardar a TV. Tente de novo.")
    }

    suspend fun order(tv: KnownTv, order: TvOrder, gate: VersionedOperationGate): TvAnswer = withContext(Dispatchers.IO) {
        val target = tv.target
        val trust = target?.let { PinnedTvTrust.parse(it, tv.certificate) }
        if (target == null || trust == null) return@withContext TvAnswer("Esta TV precisa ser procurada de novo.")
        val answer = when (order) {
            TvOrder.MEET -> null
            TvOrder.FORGET -> return@withContext forget(tv, target, gate)
            TvOrder.READ -> read(target, trust, gate)
            TvOrder.OFF -> off(target, trust, gate)
            TvOrder.ON -> on(tv, target, trust, gate)
        }
        // Silence may be a television that is off, or another device answering in its place.
        answer ?: TvAnswer(if (gate.allowed() && TvFirstMeeting.read(tv.brand, tv.ip, gate::allowed)?.let { it.fingerprint != tv.fingerprint } == true) CHANGED
            else if (order == TvOrder.READ) "A TV não respondeu. Ela pode estar desligada." else "A TV não respondeu. Nada mudou.")
    }

    private fun keep(target: NativeTvEndpoint, key: CharArray, gate: VersionedOperationGate) =
        vault.saveWithDispatch(target, key, vault.generation(target), gate::allowed, gate::dispatch)

    private fun forget(tv: KnownTv, target: NativeTvEndpoint, gate: VersionedOperationGate): TvAnswer {
        val key = if (tv.brand == NativeTvBrand.ANDROID_TV) AtvNative.revoke(context, target, gate.allowed()) else vault.revoke(target, gate.allowed())
        return if (key && gate.dispatch { book.forget(tv) }) TvAnswer("Esqueci esta TV. Na TV, remova também o aplicativo.", true) else TvAnswer("Não deu para esquecer a TV. Tente de novo.")
    }

    private fun lg(target: NativeTvEndpoint, trust: PinnedTvTrust, off: Boolean, gate: VersionedOperationGate): LgResult {
        val key = vault.readWhileAuthorized(target, gate::allowed) ?: return LgResult.BLOCKED
        return try { LgNativeRemote.run(target, trust, key, off, true, { true }, gate::allowed, gate::dispatch, gate::watch) } finally { key.fill('\u0000') }
    }

    private fun read(target: NativeTvEndpoint, trust: PinnedTvTrust, gate: VersionedOperationGate): TvAnswer? = when (target.brand) {
        NativeTvBrand.SAMSUNG -> when (NativeTvProbe.probe(target, trust, gate::allowed)) {
            NativeTvObservation.ON -> TvAnswer(IS_ON, true)
            NativeTvObservation.OFF, NativeTvObservation.STANDBY -> TvAnswer(IS_OFF, true)
            NativeTvObservation.UNKNOWN -> TvAnswer("A TV respondeu, mas não conta se está ligada.")
            else -> null
        }
        NativeTvBrand.LG_WEBOS -> if (lg(target, trust, false, gate) == LgResult.ACTIVE_REPORTED) TvAnswer(IS_ON, true) else null
        NativeTvBrand.ANDROID_TV -> when (AtvNative.operate(context, target, trust, AtvAction.READ, gate::allowed)) {
            AtvResult.ON -> TvAnswer(IS_ON, true)
            AtvResult.OFF -> TvAnswer(IS_OFF, true)
            else -> null
        }
    }

    private fun off(target: NativeTvEndpoint, trust: PinnedTvTrust, gate: VersionedOperationGate): TvAnswer? = when (target.brand) {
        NativeTvBrand.SAMSUNG -> {
            val key = vault.readWhileAuthorized(target, gate::allowed) ?: return TvAnswer(NO_KEY)
            when (try { SamsungRemote.off(target, trust, key, true, gate::allowed, gate::dispatch, gate::watch) } finally { key.fill('\u0000') }) {
                SamsungCommandResult.OFF_REPORTED -> TvAnswer("A TV desligou.", true)
                SamsungCommandResult.SENT_UNCONFIRMED -> TvAnswer(UNSURE)
                SamsungCommandResult.NOT_SENT -> if (NativeTvProbe.probe(target, trust, gate::allowed).let { it == NativeTvObservation.OFF || it == NativeTvObservation.STANDBY }) TvAnswer("A TV já está desligada.", true) else null
                SamsungCommandResult.BLOCKED -> TvAnswer(BLOCKED)
            }
        }
        NativeTvBrand.LG_WEBOS -> when (lg(target, trust, true, gate)) {
            LgResult.OFF_REQUEST_ACKNOWLEDGED -> TvAnswer("A TV aceitou. Olhe se ela desligou.", true)
            LgResult.OFF_REQUEST_UNCERTAIN -> TvAnswer(UNSURE)
            LgResult.BLOCKED -> TvAnswer(if (gate.allowed()) NO_KEY else BLOCKED)
            else -> null
        }
        NativeTvBrand.ANDROID_TV -> google(target, trust, AtvAction.SLEEP, gate)
    }

    private fun on(tv: KnownTv, target: NativeTvEndpoint, trust: PinnedTvTrust, gate: VersionedOperationGate): TvAnswer? {
        if (target.brand == NativeTvBrand.ANDROID_TV) return google(target, trust, AtvAction.WAKE, gate)
        if (tv.macs.isEmpty()) return TvAnswer("Esta TV não contou como se acorda. Ligue pelo controle dela.")
        val called = tv.macs.count { TvWake.send(context, tv.ip, it, true, gate::allowed, gate::dispatch) }
        return if (called > 0) TvAnswer("Chamei a TV. Espere um pouco e olhe se ela acordou.", true)
            else TvAnswer("Não deu para chamar a TV. O celular está no Wi-Fi de casa?")
    }

    private fun google(target: NativeTvEndpoint, trust: PinnedTvTrust, action: AtvAction, gate: VersionedOperationGate): TvAnswer? = when (AtvNative.operate(context, target, trust, action, gate::allowed)) {
        AtvResult.STATE_CONFIRMED -> TvAnswer(if (action == AtvAction.WAKE) "A TV ligou." else "A TV desligou.", true)
        AtvResult.REQUEST_UNCONFIRMED -> TvAnswer(UNSURE)
        AtvResult.BLOCKED -> TvAnswer(if (gate.allowed()) "Esta TV não aceita esse pedido." else BLOCKED)
        else -> null
    }

    companion object {
        const val CHANGED = "Atenção: esta TV não é a mesma de antes. Não mandei nada. Se a TV é nova ou foi reiniciada, toque em Esquecer e procure de novo."
        private const val IS_ON = "A TV está ligada."
        private const val IS_OFF = "A TV está desligada."
        private const val UNSURE = "Não sei se funcionou. Olhe a TV."
        private const val BLOCKED = "O pedido parou. Nada mudou."
        private const val NO_KEY = "A TV precisa aceitar de novo. Toque em Esquecer e procure a TV."
    }
}
