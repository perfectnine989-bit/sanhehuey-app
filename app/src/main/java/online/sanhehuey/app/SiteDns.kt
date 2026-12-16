package online.sanhehuey.app

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Resolve only the account site. Keep the logical hostname for TLS and HTTP. */
internal object SiteDns : Dns {
    private const val HOST = "sanhehuey.online"
    private val pool = Executors.newFixedThreadPool(6)
    private val probe = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(2, TimeUnit.SECONDS).callTimeout(3, TimeUnit.SECONDS)
        .build()
    private val check = Request.Builder().url("https://$HOST/").head().build()

    private fun fallback(): List<InetAddress> = runCatching {
        val req = Request.Builder()
            .url("https://dns.google/resolve?name=$HOST&type=A&edns_client_subnet=0.0.0.0/0")
            .build()
        probe.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@use emptyList<InetAddress>()
            val answers = JSONObject(r.body?.string().orEmpty()).optJSONArray("Answer")
                ?: return@use emptyList<InetAddress>()
            (0 until answers.length()).mapNotNull { i ->
                val row = answers.getJSONObject(i)
                if (row.optInt("type") != 1 || !row.optString("name").trimEnd('.').equals(HOST, true)) return@mapNotNull null
                val parts = row.optString("data").split('.').map { it.toIntOrNull() ?: -1 }
                if (parts.size != 4 || parts.any { it !in 0..255 }) return@mapNotNull null
                InetAddress.getByAddress(parts.map { it.toByte() }.toByteArray())
            }.filterNot { it.isLoopbackAddress || it.isLinkLocalAddress || it.isSiteLocalAddress || it.isAnyLocalAddress || it.isMulticastAddress }
        }
    }.getOrDefault(emptyList())

    private fun race(ips: List<InetAddress>): InetAddress? {
        val results = ExecutorCompletionService<InetAddress?>(pool)
        val calls = ips.take(6).map { ip ->
            probe.newBuilder().dns(object : Dns {
                override fun lookup(hostname: String) = listOf(ip)
            }).connectionPool(okhttp3.ConnectionPool()).build().newCall(check)
        }
        val futures = calls.mapIndexed { i, call ->
            results.submit(java.util.concurrent.Callable<InetAddress?> {
                runCatching {
                    call.execute().use { if (it.code in 200..399 || it.code == 405) ips[i] else null }
                }.getOrNull()
            })
        }
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3200)
        try {
            repeat(calls.size) {
                val next = results.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS) ?: return null
                next.get()?.let { return it }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            calls.forEach { it.cancel() }
            futures.forEach { it.cancel(true) }
        }
        return null
    }

    override fun lookup(hostname: String): List<InetAddress> {
        if (!hostname.equals(HOST, true)) return Dns.SYSTEM.lookup(hostname)
        val ips = try { Dns.SYSTEM.lookup(hostname).distinct() } catch (_: UnknownHostException) { emptyList() }
        val best = race(ips)
        if (best != null) return listOf(best) + (ips - best)
        val extra = fallback().distinct() - ips.toSet()
        val alternative = race(extra)
        val ordered = (listOfNotNull(alternative) + extra + ips).distinct()
        if (ordered.isEmpty()) throw UnknownHostException(hostname)
        return ordered
    }
}
