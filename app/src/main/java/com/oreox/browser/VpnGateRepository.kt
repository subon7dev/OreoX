package com.oreox.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class VpnServer(
    val hostName: String,
    val ip: String,
    val score: Long,
    val pingMs: Int,
    val speedMbps: Long,
    val countryLong: String,
    val countryShort: String,
    val ovpnConfigBase64: String
)

/**
 * Fetches live free public VPN servers from VPNGate API.
 */
object VpnGateRepository {

    private const val VPNGATE_API_URL = "https://www.vpngate.net/api/iphone/"

    suspend fun fetchFreeServers(limit: Int = 30): Result<List<VpnServer>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(VPNGATE_API_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "OreoX-Browser/1.0")
            }

            conn.inputStream.use { stream ->
                val reader = BufferedReader(InputStreamReader(stream))
                val servers = mutableListOf<VpnServer>()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val row = line ?: continue
                    if (row.startsWith("*") || row.startsWith("#") || row.isBlank()) continue
                    val cols = row.split(",")
                    if (cols.size < 15) continue

                    val configBase64 = cols[14].trim()
                    if (configBase64.isEmpty()) continue

                    val speedBps = cols[4].toLongOrNull() ?: 0L
                    servers.add(
                        VpnServer(
                            hostName = cols[0],
                            ip = cols[1],
                            score = cols[2].toLongOrNull() ?: 0L,
                            pingMs = cols[3].toIntOrNull() ?: 999,
                            speedMbps = speedBps / 1_000_000L,
                            countryLong = cols[5],
                            countryShort = cols[6],
                            ovpnConfigBase64 = configBase64
                        )
                    )
                }
                servers.sortedByDescending { it.score }.take(limit)
            }
        }
    }
}
