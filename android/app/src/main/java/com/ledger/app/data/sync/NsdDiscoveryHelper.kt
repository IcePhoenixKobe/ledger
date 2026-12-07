package com.ledger.app.data.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DiscoveredServer(
    val serviceName: String,
    val host: String,
    val port: Int
) {
    val baseUrl: String get() = "http://$host:$port"
}

/**
 * Discovers Ledger FastAPI server advertised via mDNS (`_ledger._tcp.`).
 */
class NsdDiscoveryHelper(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _servers = MutableStateFlow<List<DiscoveredServer>>(emptyList())
    val servers: StateFlow<List<DiscoveredServer>> = _servers.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var activeListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery() {
        stopDiscovery()
        _servers.value = emptyList()
        _errorMessage.value = null

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType.contains("_ledger._tcp")) {
                    resolveService(service)
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _servers.update { list ->
                    list.filterNot { it.serviceName == service.serviceName }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
                _errorMessage.value = "區網探索啟動失敗（錯誤碼 $errorCode）"
                runCatching { nsdManager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }

        activeListener = listener
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            _isScanning.value = false
            _errorMessage.value = "無法啟動 mDNS 探索：${err.message}"
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveService(serviceInfo: NsdServiceInfo) {
        nsdManager.resolveService(
            serviceInfo,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    // Ignore transient resolve failures.
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val hostAddress = resolved.host?.hostAddress ?: return
                    val port = resolved.port
                    if (port <= 0) return
                    val server = DiscoveredServer(
                        serviceName = resolved.serviceName,
                        host = hostAddress,
                        port = port
                    )
                    _servers.update { current ->
                        (current.filterNot { it.baseUrl == server.baseUrl } + server)
                            .sortedBy { it.serviceName }
                    }
                }
            }
        )
    }

    fun stopDiscovery() {
        val listener = activeListener ?: return
        activeListener = null
        runCatching {
            nsdManager.stopServiceDiscovery(listener)
        }
        _isScanning.value = false
    }

    companion object {
        const val SERVICE_TYPE = "_ledger._tcp."
    }
}
