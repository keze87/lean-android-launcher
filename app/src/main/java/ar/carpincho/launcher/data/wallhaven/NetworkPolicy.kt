/**
 * Qué hace: Define la política de conectividad observable y lifecycle-aware distinguiendo red no medida (unmetered) de transporte Wi-Fi.
 * Cómo se usa: Instanciar AndroidNetworkPolicy en LauncherViewModel y conectar startObserving()/stopObserving() al ciclo foreground.
 */
package ar.carpincho.launcher.data.wallhaven

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkStatus(
    val isConnected: Boolean = true,
    val isUnmetered: Boolean = true,
    val isWifi: Boolean = true
) {
    fun isEligibleForAutoOnline(requireUnmeteredOnly: Boolean): Boolean =
        isConnected && (!requireUnmeteredOnly || isUnmetered)
}

fun resolveNetworkStatusFromFlags(
    hasInternet: Boolean,
    isValidated: Boolean = true,
    isNotMetered: Boolean,
    isTemporarilyNotMetered: Boolean,
    isWifiTransport: Boolean
): NetworkStatus {
    val connected = hasInternet && isValidated
    return NetworkStatus(
        isConnected = connected,
        isUnmetered = connected && (isNotMetered || isTemporarilyNotMetered),
        isWifi = isWifiTransport
    )
}

interface NetworkPolicy {
    val status: StateFlow<NetworkStatus>
    fun currentStatus(): NetworkStatus = status.value
    fun startObserving()
    fun stopObserving()
}

class MutableNetworkPolicy(
    initial: NetworkStatus = NetworkStatus()
) : NetworkPolicy {
    private val _status = MutableStateFlow(initial)
    override val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    var startObserveCount: Int = 0
        private set
    var stopObserveCount: Int = 0
        private set

    fun update(next: NetworkStatus) {
        _status.value = next
    }

    override fun startObserving() {
        startObserveCount++
    }

    override fun stopObserving() {
        stopObserveCount++
    }
}

class AndroidNetworkPolicy(context: Context) : NetworkPolicy {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val _status = MutableStateFlow(readCurrentStatus())
    override val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private val lock = Any()
    private var callback: ConnectivityManager.NetworkCallback? = null

    override fun currentStatus(): NetworkStatus {
        val fresh = readCurrentStatus()
        _status.value = fresh
        return fresh
    }

    override fun startObserving() {
        val manager = cm ?: return
        synchronized(lock) {
            _status.value = readCurrentStatus()
            if (callback != null) return
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _status.value = readCurrentStatus()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    _status.value = fromCapabilities(networkCapabilities)
                }

                override fun onLost(network: Network) {
                    _status.value = readCurrentStatus()
                }

                override fun onUnavailable() {
                    _status.value = NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false)
                }
            }
            val registered = runCatching {
                manager.registerDefaultNetworkCallback(cb)
                true
            }.getOrDefault(false)
            if (registered) {
                callback = cb
            }
        }
    }

    override fun stopObserving() {
        val manager = cm ?: return
        synchronized(lock) {
            val existing = callback ?: return
            callback = null
            try {
                manager.unregisterNetworkCallback(existing)
            } catch (_: Throwable) {}
        }
    }

    private fun readCurrentStatus(): NetworkStatus {
        val manager = cm ?: return NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false)
        val active = manager.activeNetwork ?: return NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false)
        val caps = manager.getNetworkCapabilities(active)
            ?: return NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false)
        return fromCapabilities(caps)
    }

    private fun fromCapabilities(caps: NetworkCapabilities): NetworkStatus {
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val tempNotMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        return resolveNetworkStatusFromFlags(
            hasInternet = hasInternet,
            isValidated = isValidated,
            isNotMetered = notMetered,
            isTemporarilyNotMetered = tempNotMetered,
            isWifiTransport = isWifi
        )
    }
}
