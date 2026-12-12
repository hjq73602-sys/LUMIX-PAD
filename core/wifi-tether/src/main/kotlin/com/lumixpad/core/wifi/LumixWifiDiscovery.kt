package com.lumixpad.core.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

data class DiscoveredLumixCamera(
    val hostIp: String,
    val upnpLocationUrl: String?,
    val upnpPort: Int = 60606
)

/**
 * 通过 SSDP / UPnP 组播发现松下 LUMIX S5 相机（兼容直连相机热点 192.168.54.1 与同局域网模式），
 * 并提供 Wi-Fi 网络绑定工具，避免平板连入无外网相机热点时 HTTP 请求被蜂窝网络劫持。
 */
class LumixWifiDiscovery(private val context: Context) {

    companion object {
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val DEFAULT_LUMIX_AP_IP = "192.168.54.1"
    }

    fun bindSocketToWifiNetwork(): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifiNet = cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (wifiNet != null) {
            cm.bindProcessToNetwork(wifiNet)
        }
        return wifiNet
    }

    suspend fun discoverCamera(timeoutMs: Int = 2500): DiscoveredLumixCamera = withContext(Dispatchers.IO) {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicastLock = wifiMgr.createMulticastLock("LumixSsdpLock").apply {
            setReferenceCounted(false)
            acquire()
        }
        try {
            val query = buildString {
                append("M-SEARCH * HTTP/1.1\r\n")
                append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
                append("MAN: \"ssdp:discover\"\r\n")
                append("MX: 2\r\n")
                append("ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n")
            }.toByteArray()

            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val group = InetAddress.getByName(SSDP_ADDRESS)
                socket.send(DatagramPacket(query, query.size, group, SSDP_PORT))

                val buf = ByteArray(2048)
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                    val response = String(packet.data, 0, packet.length)
                    val location = response.lines()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()
                    val ip = packet.address.hostAddress ?: DEFAULT_LUMIX_AP_IP
                    return@withContext DiscoveredLumixCamera(hostIp = ip, upnpLocationUrl = location)
                } catch (_: SocketTimeoutException) {
                    return@withContext DiscoveredLumixCamera(hostIp = DEFAULT_LUMIX_AP_IP, upnpLocationUrl = null)
                }
            }
        } finally {
            if (multicastLock.isHeld) multicastLock.release()
        }
    }
}
