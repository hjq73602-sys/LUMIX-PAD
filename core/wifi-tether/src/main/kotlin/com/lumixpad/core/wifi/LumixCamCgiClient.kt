package com.lumixpad.core.wifi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

data class UpnpMediaEntry(
    val objectId: String,
    val title: String,
    val previewUrl: String,
    val fullUrl: String
)

/**
 * 松下 S5 Wi-Fi 通信协议客户端（cam.cgi 控制心跳 + UPnP ContentDirectory 媒体拉取）。
 */
class LumixCamCgiClient(
    private val hostIp: String,
    private val upnpPort: Int = 60606
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun pingAndKeepAlive(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$hostIp/cam.cgi?mode=getstate")
                .get()
                .build()
            http.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun browseRecentShots(startIndex: Int = 0, count: Int = 20): List<UpnpMediaEntry> = withContext(Dispatchers.IO) {
        val soapXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
                  <ObjectID>0</ObjectID>
                  <BrowseFlag>BrowseDirectChildren</BrowseFlag>
                  <Filter>*</Filter>
                  <StartingIndex>$startIndex</StartingIndex>
                  <RequestedCount>$count</RequestedCount>
                  <SortCriteria></SortCriteria>
                </u:Browse>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        val req = Request.Builder()
            .url("http://$hostIp:$upnpPort/Server0/CDS_control")
            .header("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
            .post(soapXml.toRequestBody("text/xml; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseUpnpItems(body)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun downloadPreview(url: String, targetFile: File): File? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                targetFile.parentFile?.mkdirs()
                val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
                resp.body?.byteStream()?.use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                }
                if (targetFile.exists()) targetFile.delete()
                tmp.renameTo(targetFile)
                targetFile
            }
        }.getOrNull()
    }

    private fun parseUpnpItems(soapBody: String): List<UpnpMediaEntry> {
        val unescaped = soapBody
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
        val itemRegex = Regex("<item[^>]*id=\"([^\"]+)\"[^>]*>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        val titleRegex = Regex("<dc:title>(.*?)</dc:title>")
        val resRegex = Regex("<res[^>]*>(http://[^<]+)</res>")

        return itemRegex.findAll(unescaped).mapNotNull { match ->
            val objId = match.groupValues[1]
            val inner = match.groupValues[2]
            val title = titleRegex.find(inner)?.groupValues?.get(1) ?: objId
            val urls = resRegex.findAll(inner).map { it.groupValues[1] }.toList()
            if (urls.isEmpty()) return@mapNotNull null
            UpnpMediaEntry(
                objectId = objId,
                title = title,
                previewUrl = urls.last(),
                fullUrl = urls.first()
            )
        }.toList()
    }
}
