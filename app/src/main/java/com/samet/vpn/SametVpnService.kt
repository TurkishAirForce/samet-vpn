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
        val p = Prefs.selected() ?: return fail("Önce bir sunucu ekle")
        val link = XrayConfig.parse(p.link) ?: return fail("Sunucu bağlantısı okunamadı")
        VpnState.status.value = VStatus.Connecting
        try {
            val b = Builder()
                .setSession(p.name)
                .setMtu(MTU)
                .addAddress("10.111.0.2", 30)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd6e:a51c:5a3e::2", 126)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
            b.addDisallowedApplication(packageName)
            Prefs.excluded.value.forEach { runCatching { b.addDisallowedApplication(it) } }
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
            b.setConfigureIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            val fd = b.establish() ?: return fail("VPN izni verilmedi")
            tun = fd
            Core.controller.startLoop(XrayConfig.build(link, true, MTU), fd.fd)
            if (!Core.running) throw IllegalStateException("Çekirdek başlamadı")
            VpnState.reset()
            VpnState.status.value = VStatus.On(System.currentTimeMillis())
            startStats(p.name)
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
                        if (a.size == 3 && a[0] == "proxy") {
                            val v = a[2].toLongOrNull() ?: 0L
                            if (a[1] == "uplink") up += v else if (a[1] == "downlink") down += v
                        }
                    }
                } catch (_: Exception) { }
                VpnState.up.value = up; VpnState.down.value = down
                VpnState.totalUp.value += up; VpnState.totalDown.value += down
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
        exec.execute { shutdown() }
    }

    override fun onDestroy() {
        if (tun != null) exec.execute { shutdown() }
        exec.shutdown()
        super.onDestroy()
    }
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
