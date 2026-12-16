package com.soundly.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

internal enum class CloudConnection { OFFLINE, WIFI, MOBILE, OTHER }

internal class CloudConnectionMonitor(context: Context) {
    private val connectivity = requireNotNull(context.getSystemService(ConnectivityManager::class.java))

    fun current(): CloudConnection =
        connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities).toCloudConnection()

    val changes = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(capabilities.toCloudConnection())
            }

            override fun onLost(network: Network) {
                trySend(CloudConnection.OFFLINE)
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        trySend(current())
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }
}

private fun NetworkCapabilities?.toCloudConnection(): CloudConnection = when {
    this == null || !hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> CloudConnection.OFFLINE
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> CloudConnection.WIFI
    hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> CloudConnection.MOBILE
    else -> CloudConnection.OTHER
}
