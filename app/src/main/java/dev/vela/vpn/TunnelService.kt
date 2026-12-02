package dev.vela.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.util.concurrent.Executors

class TunnelService : VpnService() {
    companion object {
        const val START = "dev.vela.vpn.CONNECT"
        const val STOP = "dev.vela.vpn.DISCONNECT"
        // Serial across service recreation as the JNI engine is process-wide.
        private val worker = Executors.newSingleThreadExecutor()
        private const val CHANNEL = "connection"
        private const val NOTICE = 17
    }
    private lateinit var cm: ConnectivityManager
    private lateinit var notices: NotificationManager
    private var tun: ParcelFileDescriptor? = null
    private var underlay: Network? = null
    private var callbackRegistered = false
    private var profile: ByteArray? = null
    private var metadata: JSONObject? = null
    private var rules = "[]"
    @Volatile private var destroyed = false
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // The best-matching request already requires NOT_VPN. For older
            // APIs Android supplies capabilities immediately after onAvailable.
            if (Build.VERSION.SDK_INT >= 31) select(network)
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) select(network)
        }
        private fun select(network: Network) {
            worker.execute { if (!destroyed && tun != null) updateNetwork(network) }
        }
        override fun onLost(network: Network) {
            worker.execute { if (!destroyed && tun != null && underlay == network) updateNetwork(null) }
        }
    }
    private fun isPhysical(network: Network) = cm.getNetworkCapabilities(network)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true
    override fun onCreate() {
        super.onCreate()
        cm = getSystemService(ConnectivityManager::class.java)
        notices = getSystemService(NotificationManager::class.java)
        notices.createNotificationChannel(NotificationChannel(CHANNEL, "VPN connection", NotificationManager.IMPORTANCE_LOW))
    }
    private fun notification(state: Status): Notification {
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.sails)
            .setContentTitle("Vela VPN · ${state.phase.title}").setContentIntent(Connection.homeAction(this))
            .setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false)
        if (state.detail.isNotEmpty()) builder.setContentText(state.detail)
        if (state.engaged && state.phase != Phase.STOPPING) {
            val stop = PendingIntent.getService(this, 1, Intent(this, TunnelService::class.java).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(Notification.Action.Builder(null, "Disconnect", stop).build())
        }
        return builder.build()
    }
    private fun report(phase: Phase, message: String = "") {
        if (destroyed) return
        val state = Status(phase, message)
        Connection.publish(this, state)
        notices.notify(NOTICE, notification(state))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val stop = intent?.action == STOP
        startForeground(NOTICE, notification(if (stop) Status(Phase.STOPPING) else
            Connection.status.takeIf { it.engaged } ?: Status(Phase.STARTING)))
        worker.execute {
            if (destroyed) return@execute
            if (stop) finishSession(id)
            else if (tun == null) startSession(id)
        }
        return if (stop) START_NOT_STICKY else START_STICKY
    }
    private fun startSession(id: Int) {
        report(Phase.STARTING)
        val store = Storage(this)
        if (!store.hasProfile || prepare(this) != null) {
            finishSession(id, "Open Vela to import a profile and allow VPN access."); return
        }
        try {
            val bytes = store.read()
            profile = bytes
            val info = JSONObject(Engine.inspect(bytes))
            check(!info.has("error"))
            metadata = info
            rules = store.domainJson
            val builder = Builder().setSession("Vela VPN").setMtu(info.getInt("mtu"))
                .addAddress("172.30.255.1", 30).addAddress("fd7a:7665:6c61::1", 126)
                .addRoute("0.0.0.0", 0).addRoute("::", 0)
                .setConfigureIntent(Connection.homeAction(this)).setBlocking(false).setMetered(false)
            val dns = info.getJSONArray("dns")
            for (i in 0 until dns.length()) builder.addDnsServer(dns.getString(i))
            // The engine is the only network client in our UID. Its outer
            // WireGuard UDP and explicit direct sockets need the physical route.
            builder.addDisallowedApplication(packageName)
            for (pkg in store.apps) {
                try { builder.addDisallowedApplication(pkg) } catch (_: PackageManager.NameNotFoundException) { /* uninstalled */ }
            }
            tun = builder.establish() ?: error("VPN consent revoked")
            if (Build.VERSION.SDK_INT >= 31) {
                val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
                cm.registerBestMatchingNetworkCallback(request, callback, Handler(Looper.getMainLooper()))
            } else cm.registerDefaultNetworkCallback(callback)
            callbackRegistered = true
            updateNetwork(cm.activeNetwork?.takeIf(::isPhysical), force = true)
        } catch (_: Exception) {
            finishSession(id, "Couldn’t open the saved profile or VPN interface. Check permission or import the profile again.")
        }
    }
    private fun updateNetwork(network: Network?, force: Boolean = false) {
        if (!force && network == underlay) return
        // Keep Android's original TUN open throughout handover and all errors.
        Engine.stop()
        underlay = network
        val fd = tun ?: return
        if (network == null) {
            setUnderlyingNetworks(emptyArray())
            report(Phase.WAIT, "Managed traffic is paused."); return
        }
        try {
            setUnderlyingNetworks(arrayOf(network))
            report(Phase.STARTING)
            val endpoint = network.getAllByName(metadata!!.getString("host")).first().hostAddress!!.substringBefore('%')
            if (Engine.start(fd.fd, profile!!, endpoint, rules) == 0) {
                report(Phase.ON, "WireGuard interface is running.")
            } else {
                report(Phase.PAUSED, "The routing engine couldn’t start. Traffic is paused. Disconnect and check the profile.")
            }
        } catch (_: Exception) {
            report(Phase.PAUSED, "Couldn’t open the endpoint. Check the profile, then disconnect and retry.")
        }
    }
    private fun closeSession() {
        if (callbackRegistered) {
            cm.unregisterNetworkCallback(callback)
            callbackRegistered = false
        }
        if (tun != null) Engine.stop()
        tun?.close()
        tun = null
        underlay = null
        profile?.fill(0)
        profile = null
        metadata = null
    }
    private fun finishSession(id: Int, error: String? = null) {
        report(Phase.STOPPING)
        closeSession()
        Connection.publish(this, if (error == null) Status() else Status(Phase.ERROR, error))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelfResult(id)
    }
    override fun onRevoke() {
        worker.execute {
            if (!destroyed) {
                closeSession()
                Connection.publish(this, Status(Phase.OFF, "Android ended VPN access."))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }
    override fun onDestroy() {
        destroyed = true
        worker.execute {
            closeSession()
            if (Connection.status.engaged) Connection.publish(this, Status())
        }
        super.onDestroy()
    }
}
