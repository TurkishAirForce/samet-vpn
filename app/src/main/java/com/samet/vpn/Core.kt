package com.samet.vpn

import android.content.Context
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

/** Thin wrapper around the Xray core (AndroidLibXrayLite). */
object Core {
    private const val TEST_URL = "https://www.gstatic.com/generate_204"
    @Volatile private var ready = false

    private fun init(c: Context) = synchronized(this) {
        if (ready) return@synchronized
        Seq.setContext(c.applicationContext)
        Libv2ray.initCoreEnv(c.filesDir.absolutePath, Prefs.xudpKey())
        ready = true
    }

    val controller: CoreController by lazy {
        init(App.ctx)
        Libv2ray.newCoreController(object : CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        })
    }

    val running: Boolean get() = ready && controller.isRunning

    fun version(): String = try { init(App.ctx); Libv2ray.checkVersionX() } catch (e: Exception) { "?" }

    /** Blocking. Returns delay in ms or -1. */
    fun ping(p: Profile): Long {
        val l = XrayConfig.parse(p.link) ?: return -1
        return try {
            init(App.ctx)
            if (running && Prefs.selected()?.id == p.id) controller.measureDelay(TEST_URL)
            else Libv2ray.measureOutboundDelay(XrayConfig.build(l, false, 1500), TEST_URL)
        } catch (e: Exception) { -1 }
    }
}
