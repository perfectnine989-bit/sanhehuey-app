package online.sanhehuey.app
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.util.concurrent.Executors
class CdnVpnService : VpnService() {
    companion object {
        const val EXTRA_CONFIG = "xray_config"
        const val EXTRA_SMART = "smart"
        const val EXTRA_NODE = "cdn_node"
        const val EXTRA_MTU = "vpn_mtu"
        private const val CHANNEL_ID = "sanhehuey_vpn"
        private const val NOTIF_ID = 1001
        @Volatile var running = false
        @Volatile var lastError: String? = null
        @Volatile var connectedAt: Long = 0L
        @Volatile var activeNode: String? = null
        @Volatile private var instance: CdnVpnService? = null
        fun stop() {
            instance?.stopAll()
        }
    }
    private val executor = Executors.newSingleThreadExecutor()
    private var tun: ParcelFileDescriptor? = null
    private var controller: CoreController? = null
    private val handler = object : CoreCallbackHandler {
        override fun startup(): Long = 0L
        override fun shutdown(): Long = 0L
        override fun onEmitStatus(code: Long, message: String?): Long = 0L
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = intent?.getStringExtra(EXTRA_CONFIG)
        if (config.isNullOrBlank()) {
            stopAll()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        val smart = intent.getBooleanExtra(EXTRA_SMART, true)
        val node = intent.getStringExtra(EXTRA_NODE)
        val mtu = intent.getIntExtra(EXTRA_MTU, Vpn.optimalMtu(this))
        instance = this
        executor.execute { startCore(config, smart, node, mtu) }
        return START_NOT_STICKY
    }
    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "SanHeHuey VPN",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Статус подключения VPN"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SanHeHuey VPN")
            .setContentText("Под защитой Триады")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(openApp)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }
    private fun startCore(config: String, smart: Boolean, node: String?, mtu: Int) {
        try {
            closeCoreOnly()
            lastError = null
            val b = Builder()
                .setSession("SanHeHuey")
                .setMtu(mtu)
                .addAddress("172.19.0.1", 30)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
            if (smart) {
                var added = 0
                for (cidr in Routes.cidrs(this)) {
                    val ip = cidr.substringBefore("/")
                    val prefix = cidr.substringAfter("/", "").toIntOrNull() ?: continue
                    if (runCatching { b.addRoute(ip, prefix) }.isSuccess) added++
                }
                if (added == 0) b.addRoute("0.0.0.0", 0)
            } else {
                b.addRoute("0.0.0.0", 0)
            }
            runCatching { b.addDisallowedApplication(packageName) }
            if (smart) {
                for (pkg in Store.directApps(this)) runCatching { b.addDisallowedApplication(pkg) }
            }
            val pfd = b.establish() ?: throw IllegalStateException("Не удалось создать VPN-интерфейс")
            tun = pfd
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            val ctl = Libv2ray.newCoreController(handler)
            ctl.startLoop(config, pfd.fd)
            controller = ctl
            activeNode = node?.takeIf { it.isNotBlank() }
            connectedAt = System.currentTimeMillis()
            running = true
        } catch (e: Throwable) {
            android.util.Log.e("SanHeHuey", "cdn start failed", e)
            lastError = (e::class.java.simpleName + ": " + (e.message ?: "нет деталей")).take(300)
            stopAll()
        }
    }
    private fun closeCoreOnly() {
        runCatching { controller?.stopLoop() }
        controller = null
        runCatching { tun?.close() }
        tun = null
        running = false
        connectedAt = 0L
        activeNode = null
    }
    fun stopAll() {
        closeCoreOnly()
        if (instance === this) instance = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }
    override fun onRevoke() {
        stopAll()
    }
    override fun onDestroy() {
        closeCoreOnly()
        executor.shutdownNow()
        if (instance === this) instance = null
        super.onDestroy()
    }
}
