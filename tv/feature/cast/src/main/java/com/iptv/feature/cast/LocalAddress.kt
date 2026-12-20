package com.iptv.feature.cast

import android.util.Log
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Picks the local IPv4 that routes to [target] (the Cast device), so the
 * advertised address is always on a subnet the Chromecast can reach.
 * Falls back to the first usable interface when no route is known.
 */
internal fun selectLocalAddress(target: InetAddress?): String? {
    if (target != null) {
        val routed = runCatching {
            DatagramSocket().use { socket ->
                socket.connect(target, 9)
                socket.localAddress
            }
        }.getOrNull()
        if (routed != null && !routed.isAnyLocalAddress && !routed.isLoopbackAddress) {
            return routed.hostAddress
        }
    }
    return firstAvailableIpv4()
}

private fun firstAvailableIpv4(): String? {
    return try {
        NetworkInterface.getNetworkInterfaces()
            .toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLinkLocalAddress }
            ?.hostAddress
    } catch (e: Exception) {
        Log.e("CastProxy", "Failed to get local IP", e)
        null
    }
}
