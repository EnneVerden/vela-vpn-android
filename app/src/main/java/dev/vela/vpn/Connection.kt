package dev.vela.vpn

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.CopyOnWriteArraySet

enum class Phase(val title: String) {
    OFF("VPN off"), STARTING("Connecting…"), ON("VPN active"), WAIT("Waiting for a network"),
    PAUSED("VPN paused"), STOPPING("Disconnecting…"), ERROR("Couldn’t start VPN")
}
data class Status(val phase: Phase = Phase.OFF, val detail: String = "") {
    val engaged get() = phase in setOf(Phase.ON, Phase.WAIT, Phase.PAUSED, Phase.STARTING, Phase.STOPPING)
}
object Connection {
    @Volatile var status = Status()
        private set
    private val main = Handler(Looper.getMainLooper())
    val listeners = CopyOnWriteArraySet<() -> Unit>()
    fun publish(context: Context, next: Status) {
        if (next == status) return
        status = next
        main.post {
            listeners.forEach { it() }
            TileService.requestListeningState(context, ComponentName(context, VelaTile::class.java))
        }
    }
    fun command(context: Context, stop: Boolean = false) {
        val intent = Intent(context, TunnelService::class.java).setAction(if (stop) TunnelService.STOP else TunnelService.START)
        try { context.startForegroundService(intent) } catch (_: RuntimeException) {
            publish(context, Status(Phase.ERROR, "Open Vela VPN to start the service."))
        }
    }
    fun home(context: Context) = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    fun homeAction(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, home(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

class VelaTile : TileService() {
    private val refresh: () -> Unit = { update() }
    override fun onStartListening() { super.onStartListening(); Connection.listeners.add(refresh); update() }
    override fun onStopListening() { Connection.listeners.remove(refresh); super.onStopListening() }
    override fun onDestroy() { Connection.listeners.remove(refresh); super.onDestroy() }
    private fun update() {
        val state = Connection.status
        val tile = qsTile ?: return
        tile.label = "Vela VPN"
        tile.subtitle = when {
            !Storage(this).hasProfile -> "Import a profile"
            VpnService.prepare(this) != null -> "Allow VPN"
            else -> state.phase.title
        }
        tile.state = if (!Storage(this).hasProfile || VpnService.prepare(this) != null) Tile.STATE_INACTIVE else when (state.phase) {
            Phase.ON -> Tile.STATE_ACTIVE
            Phase.STARTING, Phase.STOPPING -> Tile.STATE_UNAVAILABLE
            else -> Tile.STATE_INACTIVE
        }
        tile.contentDescription = "Vela VPN, ${tile.subtitle}"
        tile.updateTile()
    }
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        if (!Storage(this).hasProfile || VpnService.prepare(this) != null) {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(Connection.homeAction(this))
            else startActivityAndCollapse(Connection.home(this))
            return
        }
        when (Connection.status.phase) {
            Phase.ON, Phase.WAIT, Phase.PAUSED -> Connection.command(this, true)
            Phase.OFF, Phase.ERROR -> Connection.command(this)
            else -> Unit
        }
    }
}
