package br.com.mundomagia.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper

/** Listens to the names that [types] of devices announce on the Wi-Fi. It never connects to them nor sends a command,
 * and what it finds only fills the address: an adult still has to accept. */
internal class ServiceFinder(context: Context, private val types: List<String>, private val onFound: (NsdServiceInfo, String) -> Unit) : AutoCloseable {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    // Android resolves one service at a time.
    private val waiting = ArrayDeque<Pair<NsdServiceInfo, String>>()
    private var resolving = false
    private var closed = false

    fun start(): Boolean {
        val manager = nsd ?: return false
        for (type in types) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) { main.post { if (!closed && waiting.size < 32) { waiting.add(info to type); next() } } }
                override fun onServiceLost(info: NsdServiceInfo) = Unit
                override fun onDiscoveryStarted(kind: String) = Unit
                override fun onDiscoveryStopped(kind: String) = Unit
                override fun onStartDiscoveryFailed(kind: String, code: Int) { main.post { listeners.remove(this) } }
                override fun onStopDiscoveryFailed(kind: String, code: Int) = Unit
            }
            if (runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess) listeners += listener
        }
        return listeners.isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun next() {
        if (closed || resolving) return
        val (info, type) = waiting.removeFirstOrNull() ?: return
        resolving = true
        fun done(resolved: NsdServiceInfo?) = main.post {
            resolving = false
            if (!closed) { resolved?.let { onFound(it, type) }; next() }
        }
        try {
            nsd?.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(failed: NsdServiceInfo, code: Int) { done(null) }
                override fun onServiceResolved(resolved: NsdServiceInfo) { done(resolved) }
            })
        } catch (_: RuntimeException) { done(null) }
    }

    override fun close() {
        closed = true; waiting.clear()
        listeners.forEach { listener -> runCatching { nsd?.stopServiceDiscovery(listener) } }
        listeners.clear()
    }
}
