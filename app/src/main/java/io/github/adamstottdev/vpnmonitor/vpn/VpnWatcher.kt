package io.github.adamstottdev.vpnmonitor.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper

/**
 * Reports whether any VPN is connected on this device. It only looks at the list of
 * networks Android keeps; it makes no connections of its own.
 *
 * Android's callbacks give an instant answer for most VPNs. They leave out a VPN that is
 * set to skip this app (split tunnelling), so the network list is also read every few
 * seconds while [polling] is on.
 */
class VpnWatcher(context: Context, private val onChange: (VpnState) -> Unit) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    /** VPNs reported lost, which Android can keep listing for a moment afterwards. */
    private val lost = mutableSetOf<Network>()
    private var last: VpnState? = null

    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            lost -= network
            check()
        }

        override fun onLost(network: Network) {
            lost += network
            check()
        }
    }

    /** A VPN starting or stopping usually changes the default network too. */
    private val defaultCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = check()
        override fun onLost(network: Network) = check()
    }

    private val poll = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, POLL_MS)
        }
    }

    var polling = false
        set(value) {
            if (field == value) return
            field = value
            handler.removeCallbacks(poll)
            if (value) handler.post(poll)
        }

    fun start() {
        val vpn = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm.registerNetworkCallback(vpn, vpnCallback, handler)
        cm.registerDefaultNetworkCallback(defaultCallback, handler)
        check()
    }

    fun stop() {
        polling = false
        cm.unregisterNetworkCallback(vpnCallback)
        cm.unregisterNetworkCallback(defaultCallback)
    }

    private fun check() {
        @Suppress("DEPRECATION") // the only way to see VPNs that skip this app
        val networks = cm.allNetworks
        lost.retainAll(networks.toSet())
        val connected = networks.any {
            it !in lost && cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        val state = if (connected) VpnState.CONNECTED else VpnState.DISCONNECTED
        if (state != last) {
            last = state
            onChange(state)
        }
    }

    private companion object {
        const val POLL_MS = 5_000L
    }
}
