package br.com.mundomagia.domain

/** Foreground scan policy; independent of Android so timing can be tested. */
class ScanGuard {
    private var lastStart: Long? = null
    private var retried = false
    fun begin(now: Long): Boolean {
        val last = lastStart
        if(last != null && (now < last || now-last < 15000)) return false
        lastStart=now;retried=false;return true
    }
    fun shouldRetry(code: Int): Boolean {
        if(code != 2 || retried) return false
        retried=true;return true
    }
    companion object {
        fun message(code: Int) = when(code) {
            1 -> "Busca já iniciada (1). Aguarde ou desconecte."
            2 -> "Falha de registro Bluetooth do Android (2). Force a parada do app, desligue e reative o Bluetooth; se persistir, reinicie o celular."
            3 -> "Erro interno Bluetooth (3). Desligue e reative o Bluetooth."
            4 -> "Busca BLE não suportada (4)."
            5 -> "Recursos Bluetooth insuficientes (5). Feche outros aplicativos BLE."
            6 -> "Buscas muito frequentes (6). Aguarde pelo menos 30 segundos."
            else -> "Busca Bluetooth falhou ($code)."
        }
    }
}
