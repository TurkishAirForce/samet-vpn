package com.samet.vpn

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import java.io.File
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class App : Application() {
    companion object {
        lateinit var ctx: App
        /** Previous version name if this launch is the first after an update ("" on first install). */
        var justUpdatedFrom: String? = null
    }

    override fun onCreate() {
        super.onCreate()
        ctx = this
        Prefs.init(this)
        Notifs.channels(this)
        if (Prefs.lastVersion != BuildConfig.VERSION_NAME) {
            // Fresh version: drop leftovers of the previous one.
            File(cacheDir, "updates").deleteRecursively()
            File(cacheDir, "image_manager_disk_cache").deleteRecursively()
            justUpdatedFrom = Prefs.lastVersion
            Prefs.lastVersion = BuildConfig.VERSION_NAME
            Prefs.notifiedVersion = ""
        }
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("update", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

object Notifs {
    const val VPN = "vpn"
    const val UPD = "update"

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(VPN, "VPN durumu", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(UPD, "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(c: Context) =
        PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    fun vpn(c: Context, title: String, text: String): Notification {
        val stop = PendingIntent.getService(
            c, 1, Intent(c, SametVpnService::class.java).setAction(SametVpnService.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(c, VPN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(0xFF2EE6A6.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openApp(c))
            .addAction(0, "Bağlantıyı kes", stop)
            .build()
    }

    fun update(c: Context, version: String) {
        val n = NotificationCompat.Builder(c, UPD)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("SametVPN $version hazır")
            .setContentText("Güncellemek için dokun")
            .setAutoCancel(true)
            .setContentIntent(openApp(c))
            .build()
        try { c.getSystemService(NotificationManager::class.java).notify(2, n) } catch (_: Exception) { }
    }
}

class UpdateWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        try { Repo.refreshSubs() } catch (_: Exception) { }
        val rel = try { Updater.check() } catch (e: Exception) { return Result.retry() }
        if (rel != null && rel.version != Prefs.notifiedVersion) {
            Notifs.update(applicationContext, rel.version)
            Prefs.notifiedVersion = rel.version
        }
        return Result.success()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val canStart = Prefs.selected() != null && VpnService.prepare(c) == null
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED -> if (Prefs.autoConnect && canStart) {
                try { SametVpnService.start(c) } catch (_: Exception) { }
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // The update closed the app: bring the VPN back if it was on, and say so.
                if ((Prefs.wasConnected || Prefs.autoConnect) && canStart) {
                    try { SametVpnService.start(c) } catch (_: Exception) { }
                }
                val n = NotificationCompat.Builder(c, Notifs.UPD)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle("SametVPN ${BuildConfig.VERSION_NAME} kuruldu")
                    .setContentText("Güncelleme tamam. Açmak için dokun.")
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 3, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                    .build()
                try { c.getSystemService(NotificationManager::class.java).notify(2, n) } catch (_: Exception) { }
            }
        }
    }
}

class QsTile : TileService() {
    override fun onStartListening() {
        val t = qsTile ?: return
        val s = VpnState.status.value
        t.state = if (s is VStatus.On || s == VStatus.Connecting) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.icon = Icon.createWithResource(this, R.drawable.ic_stat)
        t.label = "SametVPN"
        t.updateTile()
    }

    override fun onClick() {
        val s = VpnState.status.value
        if (s is VStatus.On || s == VStatus.Connecting) {
            SametVpnService.stop(this)
        } else if (VpnService.prepare(this) == null && Prefs.selected() != null) {
            SametVpnService.start(this)
        } else {
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(i)
            }
        }
        qsTile?.let {
            it.state = if (it.state == Tile.STATE_ACTIVE) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            it.updateTile()
        }
    }
}
