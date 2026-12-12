package online.sanhehuey.app
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
object Cdn {
    data class Info(
        val uuid: String,
        val host: String,
        val sni: String,
        val port: Int,
        val path: String,
        val fp: String,
        val nodes: List<String>
    )
    fun parse(o: JSONObject?): Info? {
        if (o == null) return null
        val uuid = o.optString("uuid")
        val host = o.optString("host")
        val path = o.optString("path")
        if (uuid.isBlank() || host.isBlank() || path.isBlank()) return null
        val nodes = mutableListOf<String>()
        val arr: JSONArray? = o.optJSONArray("nodes")
        if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { nodes.add(it) }
        if (host !in nodes) nodes.add(0, host)
        return Info(
            uuid = uuid,
            host = host,
            sni = o.optString("sni").ifBlank { host },
            port = o.optInt("port", 443),
            path = path,
            fp = o.optString("fp").ifBlank { "chrome" },
            nodes = nodes
        )
    }
    private fun probe(info: Info, node: String): Int? = runCatching {
        val started = System.nanoTime()
        val raw = Socket()
        var ssl: SSLSocket? = null
        try {
            raw.connect(InetSocketAddress(node, info.port), 6000)
            raw.soTimeout = 6000
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            ssl = (factory.createSocket(raw, info.sni, info.port, true) as SSLSocket).apply {
                val params = sslParameters
                params.serverNames = listOf(SNIHostName(info.sni))
                params.applicationProtocols = arrayOf("http/1.1")
                sslParameters = params
                startHandshake()
            }
            val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
            val req = "GET " + info.path + " HTTP/1.1\r\n" +
                "Host: " + info.host + "\r\n" +
                "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n"
            ssl.outputStream.write(req.toByteArray())
            ssl.outputStream.flush()
            val line = BufferedReader(InputStreamReader(ssl.inputStream)).readLine().orEmpty()
            if (line.contains(" 101")) ((System.nanoTime() - started) / 1_000_000L).toInt() else null
        } finally {
            runCatching { ssl?.close() }
            runCatching { raw.close() }
        }
    }.getOrNull()
    suspend fun rank(info: Info, preferred: List<String>): List<Pair<String, Int>> = coroutineScope {
        val all = (preferred + info.nodes).distinct()
        all.map { node -> async(Dispatchers.IO) { node to probe(info, node) } }
            .awaitAll()
            .mapNotNull { (node, ms) -> if (ms != null) node to ms else null }
            .sortedBy { it.second }
    }
    fun xrayConfig(info: Info, node: String, mtu: Int = 1400): String {
        val tun = JSONObject()
            .put("tag", "tun-in")
            .put("protocol", "tun")
            .put(
                "settings",
                JSONObject().put("name", "xray0").put("mtu", mtu).put("userLevel", 0)
            )
        val user = JSONObject().put("id", info.uuid).put("encryption", "none").put("level", 0)
        val vnext = JSONObject()
            .put("address", node)
            .put("port", info.port)
            .put("users", JSONArray().put(user))
        val stream = JSONObject()
            .put("network", "ws")
            .put("security", "tls")
            .put(
                "tlsSettings",
                JSONObject()
                    .put("serverName", info.sni)
                    .put("fingerprint", info.fp)
                    .put("alpn", JSONArray().put("http/1.1"))
            )
            .put(
                "wsSettings",
                JSONObject()
                    .put("path", info.path)
                    .put("host", info.host)
                    .put("headers", JSONObject().put("Host", info.host))
            )
        val proxy = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
            .put("streamSettings", stream)
        val direct = JSONObject().put("tag", "direct").put("protocol", "freedom")
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(tun))
            .put("outbounds", JSONArray().put(proxy).put(direct))
            .toString()
    }
}
