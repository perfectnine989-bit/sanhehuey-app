package online.sanhehuey.app
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.backend.TunnelActionHandler
import org.amnezia.awg.config.Config
import java.io.ByteArrayInputStream
class AppTunnel(private val tunnelName: String) : Tunnel {
    var state: Tunnel.State = Tunnel.State.DOWN
    override fun getName(): String = tunnelName
    override fun onStateChange(newState: Tunnel.State) {
        state = newState
    }
    override fun isIpv4ResolutionPreferred(): Boolean = true
    override fun isMetered(): Boolean = false
}
class NoopActions : TunnelActionHandler {
    override fun runPreUp(scripts: MutableCollection<String>) {}
    override fun runPostUp(scripts: MutableCollection<String>) {}
    override fun runPreDown(scripts: MutableCollection<String>) {}
    override fun runPostDown(scripts: MutableCollection<String>) {}
}
object Vpn {
    private var backend: GoBackend? = null
    private val tunnel = AppTunnel("sanhehuey")
    private fun backend(ctx: Context): GoBackend {
        if (backend == null) {
            backend = GoBackend(ctx.applicationContext, NoopActions())
        }
        return backend!!
    }
    fun isCellularNetwork(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (activeCaps != null && activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
            val isWifi = activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            return !isWifi
        }
        return false
    }
    fun optimalMtu(ctx: Context): Int = 1400
    fun isUp(ctx: Context): Boolean =
        CdnVpnService.running ||
        try {
            backend(ctx).getState(tunnel) == Tunnel.State.UP
        } catch (e: Exception) {
            tunnel.state == Tunnel.State.UP
        }
    fun connect(ctx: Context, configText: String) {
        val cfg = Config.parse(
            ByteArrayInputStream(configText.toByteArray())
        )
        backend(ctx).setState(tunnel, Tunnel.State.UP, cfg)
    }
    fun connectCdn(
        ctx: Context,
        xrayConfig: String,
        smart: Boolean,
        node: String = "",
        mtu: Int = optimalMtu(ctx)
    ) {
        CdnVpnService.lastError = null
        ContextCompat.startForegroundService(
            ctx,
            Intent(ctx, CdnVpnService::class.java)
                .putExtra(CdnVpnService.EXTRA_CONFIG, xrayConfig)
                .putExtra(CdnVpnService.EXTRA_SMART, smart)
                .putExtra(CdnVpnService.EXTRA_NODE, node)
                .putExtra(CdnVpnService.EXTRA_MTU, mtu)
        )
        val end = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < end) {
            if (CdnVpnService.running) return
            CdnVpnService.lastError?.let { throw IllegalStateException(it) }
            Thread.sleep(150)
        }
        CdnVpnService.stop()
        throw IllegalStateException("VPN не запустился за 15 секунд")
    }
    fun disconnect(ctx: Context) {
        if (CdnVpnService.running) CdnVpnService.stop()
        runCatching { backend(ctx).setState(tunnel, Tunnel.State.DOWN, null) }
    }
}
