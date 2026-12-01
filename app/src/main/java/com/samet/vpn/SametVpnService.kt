package com.samet.vpn

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class SametVpnService : VpnService() {

    companion object {
        const val ACTION_STOP = "com.samet.vpn.STOP"
        val DISCORD_PACKAGES = listOf("com.discord", "com.discord.ptb", "com.discord.canary")
        private const val MTU = 1500
        private const val NID = 1

        fun start(c: Context) {
            VpnState.status.value = VStatus.Connecting
            ContextCompat.startForegroundService(c, Intent(c, SametVpnService::class.java))
        }

        fun stop(c: Context) {
            try {
                c.startService(Intent(c, SametVpnService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                VpnState.status.value = VStatus.Off
            }
        }
    }

    private val exec = Executors.newSingleThreadExecutor()
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var stats: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.wasConnected = false
            exec.execute { shutdown() }
            return START_NOT_STICKY
        }
        foreground(Notifs.vpn(this, getString(R.string.app_name), "Bağlanıyor…"))
        exec.execute { connect() }
        return START_STICKY
    }

    private fun foreground(n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NID, n)
    }

    private fun connect() {
        if (Core.running) {
            if (VpnState.status.value !is VStatus.On) VpnState.status.value = VStatus.On(System.currentTimeMillis())
            return
        }
        val discord = Prefs.appMode.value == "discord"
        val p = Prefs.selected()
        if (!discord && p == null) return fail("Önce bir sunucu ekle")
        val link = if (discord) null else (XrayConfig.parse(p!!.link) ?: return fail("Sunucu bağlantısı okunamadı"))
        val name = if (discord) "Discord modu" else p!!.name
        VpnState.status.value = VStatus.Connecting
        try {
            val b = Builder()
                .setSession(name)
                .setMtu(MTU)
                .addAddress("10.111.0.2", 30)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd6e:a51c:5a3e::2", 126)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
            if (Prefs.appMode.value == "discord") {
                // Only Discord goes through the tunnel; games keep their normal, direct route.
                val found = DISCORD_PACKAGES.count { runCatching { b.addAllowedApplication(it) }.isSuccess }
                if (found == 0) return fail("Discord yüklü değil")
            } else {
                b.addDisallowedApplication(packageName)
                Prefs.excluded.value.forEach { runCatching { b.addDisallowedApplication(it) } }
            }
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
            b.setConfigureIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            val fd = b.establish() ?: return fail("VPN izni verilmedi")
            tun = fd
            val tracePort = if (discord) 0 else try { java.net.ServerSocket(0).use { it.localPort } } catch (e: Exception) { 0 }
            val config = if (link == null) XrayConfig.buildDiscord(MTU) else XrayConfig.build(link, true, MTU, tracePort)
            Core.controller.startLoop(config, fd.fd)
            if (!Core.running) throw IllegalStateException("Çekirdek başlamadı")
            VpnState.reset()
            VpnState.status.value = VStatus.On(System.currentTimeMillis())
            Prefs.wasConnected = true
            startStats(name)
            if (tracePort > 0 && p != null) thread(isDaemon = true, name = "trace") {
                for (i in 0 until 4) {
                    try { Thread.sleep(if (i == 0) 800L else 2500L) } catch (e: InterruptedException) { return@thread }
                    if (!Core.running) return@thread
                    val info = Trace.fetch(tracePort) ?: continue
                    VpnState.exit.value = info
                    Prefs.setCountry(p.id, info.cc)
                    return@thread
                }
            }
        } catch (e: Exception) {
            closeTun()
            fail(e.message?.take(160) ?: "Bağlantı hatası")
        }
    }

    private fun startStats(name: String) {
        stats?.interrupt()
        stats = thread(isDaemon = true, name = "stats") {
            val nm = getSystemService(NotificationManager::class.java)
            var tick = 0
            while (!Thread.currentThread().isInterrupted && Core.running) {
                try { Thread.sleep(1000) } catch (e: InterruptedException) { break }
                var up = 0L; var down = 0L
                try {
                    Core.controller.queryAllOutboundTrafficStats().split(';').forEach {
                        val a = it.split(',')
                        if (a.size == 3 && (a[0] == "proxy" || a[0] == "bypass")) {
                            val v = a[2].toLongOrNull() ?: 0L
                            if (a[1] == "uplink") up += v else if (a[1] == "downlink") down += v
                        }
                    }
                } catch (_: Exception) { }
                VpnState.push(up, down)
                if (tick++ % 2 == 0) {
                    try {
                        nm.notify(NID, Notifs.vpn(this, name, "↓ ${fmtSpeed(down)}   ↑ ${fmtSpeed(up)}"))
                    } catch (_: Exception) { }
                }
            }
        }
    }

    private fun closeTun() {
        try { tun?.close() } catch (_: Exception) { }
        tun = null
    }

    private fun fail(msg: String) {
        VpnState.status.value = VStatus.Error(msg)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun shutdown() {
        stats?.interrupt(); stats = null
        try { if (Core.running) Core.controller.stopLoop() } catch (_: Exception) { }
        closeTun()
        VpnState.reset()
        VpnState.status.value = VStatus.Off
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        Prefs.wasConnected = false
        exec.execute { shutdown() }
    }

    override fun onDestroy() {
        if (tun != null) exec.execute { shutdown() }
        exec.shutdown()
        super.onDestroy()
    }
}

/** Asks Cloudflare (through the tunnel) which IP and country we exit from. */
object Trace {
    private const val HOST = "one.one.one.one"

    fun fetch(port: Int): ExitInfo? = try {
        val raw = java.net.Socket()
        raw.connect(java.net.InetSocketAddress("127.0.0.1", port), 5000)
        raw.soTimeout = 8000
        val ssl = (javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory)
            .createSocket(raw, HOST, 443, true) as javax.net.ssl.SSLSocket
        ssl.use { s ->
            s.startHandshake()
            if (!javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(HOST, s.session)) {
                throw IllegalStateException("bad cert")
            }
            s.outputStream.write("GET /cdn-cgi/trace HTTP/1.1\r\nHost: $HOST\r\nUser-Agent: SametVPN\r\nConnection: close\r\n\r\n".toByteArray())
            s.outputStream.flush()
            val text = s.inputStream.bufferedReader().readText()
            val kv = text.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1).trim() } }.toMap()
            val ip = kv["ip"]; val cc = kv["loc"]
            if (ip != null && cc != null) ExitInfo(ip, cc) else null
        }
    } catch (e: Exception) { null }
}

fun fmtSpeed(b: Long): String = when {
    b < 1024 -> "$b B/s"
    b < 1024 * 1024 -> String.format("%.1f KB/s", b / 1024f)
    else -> String.format("%.2f MB/s", b / 1048576f)
}

fun fmtBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format("%.1f KB", b / 1024f)
    b < 1024L * 1024 * 1024 -> String.format("%.1f MB", b / 1048576f)
    else -> String.format("%.2f GB", b / 1073741824f)
}
