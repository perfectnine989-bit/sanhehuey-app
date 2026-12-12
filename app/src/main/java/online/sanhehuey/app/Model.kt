package online.sanhehuey.app
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.net.Uri
import android.net.VpnService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
enum class Screen { Loading, Login, Gate, Keys, Main }
data class KeyItem(val id: String, val name: String, val inUse: Boolean, val mine: Boolean, val by: String)
class AppModel(private val ctx: Context, private val scope: CoroutineScope) {
    var screen by mutableStateOf(Screen.Loading)
    var status by mutableStateOf(VpnStatus.Off)
    var state by mutableStateOf<JSONObject?>(null)
    var mode by mutableStateOf(Store.mode(ctx))
    var error by mutableStateOf<String?>(null)
    var loginWaiting by mutableStateOf(false)
    var loginError by mutableStateOf<String?>(null)
    var connectedAt by mutableStateOf(0L)
    var busy by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var keys by mutableStateOf<List<KeyItem>>(emptyList())
    var selectedKey by mutableStateOf(Store.keyId(ctx))
    var keyBusy by mutableStateOf(false)
    var keyTakeover by mutableStateOf<KeyItem?>(null)
    var keysError by mutableStateOf<String?>(null)
    var keysFromProfile by mutableStateOf(false)
    private var keysSupported = false
    var appsPage by mutableStateOf(false)
    var directApps by mutableStateOf(Store.directApps(ctx))
    private var appliedApps: Set<String> = emptySet()
    val keyType: String get() = state?.optString("key_type").orEmpty().ifBlank { "awg" }
    var down by mutableStateOf(0.0)
    var up by mutableStateOf(0.0)
    var ping by mutableStateOf<Int?>(null)
    var requestVpnPermission: ((Intent) -> Unit)? = null
    private var pendingConfig: String? = null
    private var pendingCdn: JSONObject? = null
    private var cdnNode: String? = null
    private var loginJob: Job? = null
    private var lastRefreshAt: Long = 0L
    private var lastNetErr: String? = null
    private fun describe(e: Throwable): String =
        (e::class.java.simpleName + ": " + (e.message ?: "")).take(120)
    private fun errSuffix(): String = lastNetErr?.let { " ($it)" } ?: ""
    var tvName by mutableStateOf(Store.tvName(ctx))
        private set

    fun registerTv(name: String) {
        if (loginWaiting) return
        val nick = name.trim()
        if (nick.isEmpty() || nick.length > 48 || nick.any { it.isISOControl() }) {
            loginError = "Введите никнейм (1–48 символов)"
            return
        }
        scope.launch {
            loginWaiting = true
            loginError = null
            val result = fetchTvConfig(nick)
            loginWaiting = false
            if (result != null) {
                Store.saveTvName(ctx, nick)
                tvName = nick
                screen = Screen.Main
            } else {
                loginError = error ?: "Не удалось создать ключ"
            }
        }
    }

    private suspend fun fetchTvConfig(name: String): JSONObject? {
        error = null
        val secret = runCatching {
            ctx.assets.open("tv_provisioning.txt").bufferedReader().use { it.readText().trim() }
        }.getOrNull().orEmpty().ifBlank { BuildConfig.TV_SECRET }
        if (secret.isBlank()) {
            error = "Эта сборка не настроена владельцем VPN"
            return null
        }
        val r = withContext(Dispatchers.IO) {
            runCatching { Api.tvConnect(secret, Store.tvDeviceId(ctx), name) }.getOrNull()
        }
        if (r == null) {
            error = "Нет связи с сервером"
            return null
        }
        if (!r.optBoolean("ok")) {
            error = when (r.optString("reason")) {
                "limit" -> "Сервер: достигнут лимит устройств"
                "disabled" -> "Сервер: доступ отключён"
                "bad_secret" -> "Сборка не авторизована на сервере"
                else -> "Сервер не выдал ключ"
            }
            return null
        }
        val cdn = r.optJSONObject("cdn")
        if (Cdn.parse(cdn) == null) {
            error = "Сервер вернул некорректный VPN-ключ"
            return null
        }
        return cdn
    }

    fun start() {
        if (Vpn.isUp(ctx)) {
            status = VpnStatus.On
            connectedAt = CdnVpnService.connectedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
            cdnNode = CdnVpnService.activeNode
        }
        mode = Mode.Global
        screen = if (tvName.isBlank()) Screen.Login else Screen.Main
        scope.launch { trafficLoop() }
    }
    fun refresh() { /* TV does not use subscriber sessions. */ }
    fun login() { /* Telegram login is disabled in this build. */ }
    private fun looksActive(s: JSONObject): Boolean {
        val days = s.optInt("days_left", 0)
        val exp = s.optString("expires_at")
        val lifetime = days > 3000 || exp.startsWith("01.01.2099")
        return s.optBoolean("active", lifetime || days > 0)
    }
    fun loadState() {
        scope.launch {
            lastRefreshAt = System.currentTimeMillis()
            val token = Store.token(ctx)
            val s = withContext(Dispatchers.IO) {
                runCatching { Api.state(token) }.onFailure { lastNetErr = describe(it) }.getOrNull()
            }
            if (s == null) {
                if (screen == Screen.Loading) {
                    notice = "Нет связи с сервером" + errSuffix()
                    screen = Screen.Main
                }
                return@launch
            }
            if (!s.optBoolean("ok")) {
                Store.clearToken(ctx)
                state = null
                selectedKey = ""
                screen = Screen.Login
                return@launch
            }
            state = s
            notice = null
            var active = looksActive(s)
            if (!active) {
                val c = withContext(Dispatchers.IO) {
                    runCatching { Api.config(token) }.onFailure { lastNetErr = describe(it) }.getOrNull()
                }
                if (c == null) {
                    notice = "Нет связи с сервером" + errSuffix()
                    if (screen == Screen.Loading) screen = Screen.Main
                    return@launch
                }
                active = c.optBoolean("ok")
            }
            if (active) {
                refreshKeys(token)
                screen = if (keysSupported && selectedKey.isBlank()) Screen.Keys else Screen.Main
            } else {
                if (status == VpnStatus.On) disconnectNow()
                screen = Screen.Gate
            }
        }
    }
    fun renew() {
        if (busy) return
        scope.launch {
            busy = true
            val r = withContext(Dispatchers.IO) { runCatching { Api.renew(Store.token(ctx)) }.getOrNull() }
            busy = false
            if (r == null) {
                notice = "Нет связи с сервером"
            } else if (r.optBoolean("ok")) {
                notice = "Продлено до " + r.optString("expires_at")
                loadState()
            } else {
                notice = r.optString("message").ifBlank { "Не удалось продлить" }
            }
        }
    }
    fun logout() {
        scope.launch {
            val token = Store.token(ctx)
            if (status == VpnStatus.On) disconnectNow()
            withContext(Dispatchers.IO) { runCatching { Api.logout(token) } }
            Store.clearToken(ctx)
            state = null
            notice = null
            error = null
            loginError = null
            keys = emptyList()
            selectedKey = ""
            keysSupported = false
            keysFromProfile = false
            appsPage = false
            screen = Screen.Login
        }
    }
    fun open(url: String) {
        val target = url.ifBlank { "https://sanhehuey.online" }
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    fun openFromState(key: String) = open(state?.optString(key).orEmpty())
    fun toggleDirectApp(pkg: String) {
        val next = directApps.toMutableSet()
        if (!next.add(pkg)) next.remove(pkg)
        directApps = next
        Store.saveDirectApps(ctx, next)
    }
    fun clearDirectApps() {
        directApps = emptySet()
        Store.saveDirectApps(ctx, emptySet())
    }
    fun closeApps() {
        appsPage = false
        if (status == VpnStatus.On && mode == Mode.Smart && directApps != appliedApps) {
            scope.launch {
                disconnectNow()
                connect()
            }
        }
    }
    private suspend fun refreshKeys(token: String) {
        val r = withContext(Dispatchers.IO) {
            runCatching { Api.keys(token, Store.deviceId(ctx)) }.getOrNull()
        } ?: return
        if (!r.optBoolean("ok")) {
            keysSupported = false
            return
        }
        val arr = r.optJSONArray("keys")
        val list = mutableListOf<KeyItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val k = arr.optJSONObject(i) ?: continue
                val id = k.optString("id")
                if (id.isBlank()) continue
                list.add(
                    KeyItem(
                        id = id,
                        name = k.optString("name").ifBlank { "Ключ " + (i + 1) },
                        inUse = k.optBoolean("in_use"),
                        mine = k.optBoolean("mine"),
                        by = k.optString("by")
                    )
                )
            }
        }
        keys = list
        keysSupported = list.isNotEmpty()
        if (!keysSupported) return
        var server = r.optString("selected").ifBlank { list.firstOrNull { it.mine }?.id.orEmpty() }
        if (server.isBlank() && list.size == 1 && !list[0].inUse) {
            val sel = withContext(Dispatchers.IO) {
                runCatching {
                    Api.selectKey(token, Store.deviceId(ctx), deviceName(), list[0].id, false)
                }.getOrNull()
            }
            if (sel?.optBoolean("ok") == true) server = list[0].id
        }
        val local = Store.keyId(ctx)
        if (server != local) {
            Store.saveKeyId(ctx, server)
            selectedKey = server
            if (status == VpnStatus.On) {
                disconnectNow()
                if (server.isBlank()) {
                    notice = "Твой ключ заняли на другом устройстве. Выбери ключ заново."
                } else {
                    connect()
                }
            }
        }
    }
    private fun deviceName(): String =
        (android.os.Build.MANUFACTURER.orEmpty() + " " + android.os.Build.MODEL.orEmpty()).trim().ifBlank { "Android" }
    fun openKeys() {
        keysFromProfile = true
        keysError = null
        keyTakeover = null
        scope.launch {
            refreshKeys(Store.token(ctx))
            screen = Screen.Keys
        }
    }
    fun closeKeys() {
        keyTakeover = null
        keysFromProfile = false
        if (selectedKey.isNotBlank()) screen = Screen.Main
    }
    fun pickKey(item: KeyItem, force: Boolean = false) {
        if (keyBusy) return
        if (item.inUse && !item.mine && !force) {
            keyTakeover = item
            return
        }
        scope.launch {
            keyBusy = true
            keysError = null
            keyTakeover = null
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    Api.selectKey(Store.token(ctx), Store.deviceId(ctx), deviceName(), item.id, force)
                }.getOrNull()
            }
            keyBusy = false
            if (r == null) {
                keysError = "Нет связи с сервером"
                return@launch
            }
            if (!r.optBoolean("ok")) {
                if (r.optBoolean("busy")) {
                    keyTakeover = item.copy(inUse = true, by = r.optString("by").ifBlank { item.by })
                } else {
                    keysError = r.optString("message").ifBlank { "Не удалось выбрать ключ" }
                }
                return@launch
            }
            val changed = Store.keyId(ctx) != item.id
            Store.saveKeyId(ctx, item.id)
            selectedKey = item.id
            keysFromProfile = false
            screen = Screen.Main
            val wasOn = status == VpnStatus.On
            refreshKeys(Store.token(ctx))
            if (wasOn && changed) {
                disconnectNow()
                connect()
            }
        }
    }
    fun toggle() {
        when (status) {
            VpnStatus.On -> scope.launch { disconnectNow() }
            VpnStatus.Off -> connect()
            else -> {}
        }
    }
    fun selectMode(m: Mode) {
        if (m == mode) return
        mode = m
        Store.saveMode(ctx, m)
        if (status == VpnStatus.On) {
            scope.launch {
                disconnectNow()
                connect()
            }
        }
    }
    private suspend fun disconnectNow() {
        status = VpnStatus.Disconnecting
        withContext(Dispatchers.IO) { runCatching { Vpn.disconnect(ctx) } }
        status = VpnStatus.Off
        connectedAt = 0L
        cdnNode = null
    }
    private fun connect() {
        if (status != VpnStatus.Off || tvName.isBlank()) return
        scope.launch {
            error = null
            status = VpnStatus.Connecting
            pendingCdn = null
            pendingConfig = null
            val cdn = fetchTvConfig(tvName)
            if (cdn == null) {
                status = VpnStatus.Off
                return@launch
            }
            pendingCdn = cdn
            val prepare = VpnService.prepare(ctx)
            if (prepare != null) {
                val ask = requestVpnPermission
                if (ask != null) ask(prepare) else status = VpnStatus.Off
            } else {
                startTunnel()
            }
        }
    }
    fun onVpnPermission(granted: Boolean) {
        if (granted) {
            startTunnel()
        } else {
            status = VpnStatus.Off
            error = "Нужно разрешение на VPN"
        }
    }
    private fun startTunnel() {
        val raw = pendingConfig
        val cdn = pendingCdn
        if (raw == null && cdn == null) {
            status = VpnStatus.Off
            return
        }
        scope.launch {
            status = VpnStatus.Connecting
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    if (cdn != null) {
                        val info = Cdn.parse(cdn) ?: throw IllegalStateException("Некорректный CDN-ключ с сервера")
                        val ranked = Cdn.rank(info, Store.cdnNodes(ctx))
                        val candidates = if (ranked.isNotEmpty()) {
                            ranked.take(3).map { it.first }
                        } else {
                            (Store.cdnNodes(ctx) + listOf(info.host)).distinct().take(3)
                        }
                        var started: String? = null
                        var lastFail: Throwable? = null
                        val mtu = Vpn.optimalMtu(ctx)
                        for (node in candidates) {
                            try {
                                Vpn.connectCdn(ctx, Cdn.xrayConfig(info, node, mtu), mode == Mode.Smart, node, mtu)
                                started = node
                                break
                            } catch (e: Throwable) {
                                lastFail = e
                            }
                        }
                        if (started == null) throw (lastFail ?: IllegalStateException("не удалось подключиться"))
                        cdnNode = started
                        if (ranked.isNotEmpty()) Store.saveCdnNodes(ctx, ranked.take(3).map { it.first })
                    } else {
                        cdnNode = null
                        Vpn.connect(ctx, Routes.apply(ctx, raw!!, mode))
                    }
                }
            }
            val failure = res.exceptionOrNull()
            if (failure == null) {
                appliedApps = Store.directApps(ctx)
                status = VpnStatus.On
                connectedAt = CdnVpnService.connectedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
            } else {
                android.util.Log.e("SanHeHuey", "connect failed", failure)
                status = VpnStatus.Off
                error = "Ошибка: " + failure::class.java.simpleName + " — " +
                    (failure.message ?: failure.cause?.message ?: "нет деталей")
            }
        }
    }
    private suspend fun trafficLoop() {
        var rx = TrafficStats.getTotalRxBytes()
        var tx = TrafficStats.getTotalTxBytes()
        var tick = 0
        while (true) {
            delay(1000)
            if (status == VpnStatus.On && !Vpn.isUp(ctx)) {
                status = VpnStatus.Off
                connectedAt = 0L
                cdnNode = null
                ping = null
                tick = 0
            }
            val r = TrafficStats.getTotalRxBytes()
            val t = TrafficStats.getTotalTxBytes()
            down = ((r - rx).coerceAtLeast(0L) * 8).toDouble() / 1_000_000.0
            up = ((t - tx).coerceAtLeast(0L) * 8).toDouble() / 1_000_000.0
            rx = r
            tx = t
            if (status == VpnStatus.On) {
                if (tick % 5 == 0) ping = withContext(Dispatchers.IO) { measurePing() }
                tick++
            } else {
                ping = null
                tick = 0
            }
        }
    }
    private fun measurePing(): Int? = runCatching {
        val started = System.nanoTime()
        val target = cdnNode ?: CdnVpnService.activeNode ?: "1.1.1.1"
        Socket().use { it.connect(InetSocketAddress(target, 443), 2500) }
        ((System.nanoTime() - started) / 1_000_000L).toInt()
    }.getOrNull()
}
