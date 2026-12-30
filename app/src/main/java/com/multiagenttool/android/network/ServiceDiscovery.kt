package com.multiagenttool.android.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.multiagenttool.android.protocol.LocalHostValidator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Finds addresses where the desktop app may be. What is found is not trusted: every address still has
 * to show the certificate of the pairing before anything is sent to it.
 */
fun interface ServiceDiscovery {
    suspend fun discover(port: Int): List<String>

    companion object {
        val None = ServiceDiscovery { emptyList() }
    }
}

/** Searches the local network with mDNS for the service the desktop app announces. */
class NsdDiscovery(context: Context) : ServiceDiscovery {

    private val manager = context.applicationContext.getSystemService(NsdManager::class.java)

    override suspend fun discover(port: Int): List<String> {
        val nsd = manager ?: return emptyList()
        val found = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                found.trySend(serviceInfo)
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                found.close()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        val hosts = LinkedHashSet<String>()
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: RuntimeException) {
            return emptyList()
        }

        try {
            withTimeoutOrNull(SEARCH_MILLIS) {
                // One at a time: older Android versions refuse to resolve several services at once.
                for (service in found) {
                    val resolved = resolve(nsd, service) ?: continue
                    if (resolved.port == port) {
                        hosts.addAll(addressesOf(resolved).filter(LocalHostValidator::isPrivateIpv4))
                    }
                    if (hosts.size >= MAX_HOSTS) break
                }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }

        return hosts.take(MAX_HOSTS)
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, service: NsdServiceInfo): NsdServiceInfo? =
        suspendCancellableCoroutine { continuation ->
            val listener = object : NsdManager.ResolveListener {
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(serviceInfo)
                }

                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            try {
                nsd.resolveService(service, listener)
            } catch (_: RuntimeException) {
                continuation.resume(null)
            }
        }

    @Suppress("DEPRECATION")
    private fun addressesOf(service: NsdServiceInfo): List<String> {
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            service.hostAddresses
        } else {
            listOfNotNull(service.host)
        }
        return addresses.mapNotNull { it.hostAddress }
    }

    private companion object {
        const val SERVICE_TYPE = "_multiagenttool._tcp"
        const val SEARCH_MILLIS = 4_000L
        const val MAX_HOSTS = 8
    }
}
