package com.samet.vpn

import android.util.Base64
import org.json.JSONObject
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Curve25519 key agreement (RFC 7748), used only to make a WireGuard key pair. */
object X25519 {
    private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24 = BigInteger.valueOf(121665)
    private val TWO = BigInteger.valueOf(2)

    private fun le(b: ByteArray) = BigInteger(1, b.reversedArray())
    private fun toLe(x: BigInteger): ByteArray {
        val be = x.toByteArray()
        return ByteArray(32) { i -> val j = be.size - 1 - i; if (j >= 0) be[j] else 0 }
    }

    fun clamp(k: ByteArray): ByteArray = k.copyOf().also {
        it[0] = (it[0].toInt() and 248).toByte()
        it[31] = ((it[31].toInt() and 127) or 64).toByte()
    }

    fun mult(k: ByteArray, u: ByteArray): ByteArray {
        val kk = le(clamp(k))
        val uu = le(u.copyOf().also { it[31] = (it[31].toInt() and 127).toByte() }).mod(P)
        var x2 = BigInteger.ONE; var z2 = BigInteger.ZERO; var x3 = uu; var z3 = BigInteger.ONE
        var swap = false
        for (t in 254 downTo 0) {
            val kt = kk.testBit(t)
            if (swap xor kt) { val a = x2; x2 = x3; x3 = a; val b = z2; z2 = z3; z3 = b }
            swap = kt
            val a = x2.add(z2).mod(P); val aa = a.multiply(a).mod(P)
            val b = x2.subtract(z2).mod(P); val bb = b.multiply(b).mod(P)
            val e = aa.subtract(bb).mod(P)
            val c = x3.add(z3).mod(P); val d = x3.subtract(z3).mod(P)
            val da = d.multiply(a).mod(P); val cb = c.multiply(b).mod(P)
            x3 = da.add(cb).pow(2).mod(P)
            z3 = uu.multiply(da.subtract(cb).pow(2)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e))).mod(P)
        }
        if (swap) { val a = x2; x2 = x3; x3 = a; val b = z2; z2 = z3; z3 = b }
        return toLe(x2.multiply(z2.modPow(P.subtract(TWO), P)).mod(P))
    }

    /** Returns (private, public) as standard base64. */
    fun keyPair(): Pair<String, String> {
        val priv = clamp(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val base = ByteArray(32).also { it[0] = 9 }
        val pub = mult(priv, base)
        return Base64.encodeToString(priv, Base64.NO_WRAP) to Base64.encodeToString(pub, Base64.NO_WRAP)
    }
}

/** Free mode: registers a device on Cloudflare WARP and returns a wireguard:// link for it. */
object Warp {
    private const val API = "https://api.cloudflareclient.com/v0a5641/reg"
    private const val FALLBACK_IP = "162.159.192.1"

    /** Same TLS 1.2 handshake the official Android client uses. */
    private class Tls12(private val d: SSLSocketFactory) : SSLSocketFactory() {
        private fun s(x: Socket) = x.also { (it as? SSLSocket)?.enabledProtocols = arrayOf("TLSv1.2") }
        override fun getDefaultCipherSuites(): Array<String> = d.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = d.supportedCipherSuites
        override fun createSocket(a: Socket?, b: String?, c: Int, e: Boolean) = s(d.createSocket(a, b, c, e))
        override fun createSocket(a: String?, b: Int) = s(d.createSocket(a, b))
        override fun createSocket(a: String?, b: Int, c: InetAddress?, e: Int) = s(d.createSocket(a, b, c, e))
        override fun createSocket(a: InetAddress?, b: Int) = s(d.createSocket(a, b))
        override fun createSocket(a: InetAddress?, b: Int, c: InetAddress?, e: Int) = s(d.createSocket(a, b, c, e))
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun register(): String {
        val (priv, pub) = X25519.keyPair()
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val body = JSONObject()
            .put("key", pub).put("install_id", "").put("fcm_token", "")
            .put("tos", fmt.format(Date())).put("model", "Android").put("serial_number", "")
            .put("locale", "en_US").put("os_version", "16.0.0")
            .put("key_type", "curve25519").put("tunnel_type", "wireguard")

        val c = URL(API).openConnection() as HttpsURLConnection
        c.sslSocketFactory = Tls12(HttpsURLConnection.getDefaultSSLSocketFactory())
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "1.1.1.1/6.38.9-5641 (Android 16.0.0)")
        c.setRequestProperty("CF-Client-Version", "a-6.38.9-5641")
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        val resp = try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw IllegalStateException("Cloudflare kaydı reddetti (HTTP ${c.responseCode})")
            c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }

        val cfg = JSONObject(resp).getJSONObject("config")
        val peer = cfg.getJSONArray("peers").getJSONObject(0)
        val ip = peer.optJSONObject("endpoint")?.optString("v4").orEmpty().substringBeforeLast(':').ifBlank { FALLBACK_IP }
        val addr = cfg.getJSONObject("interface").getJSONObject("addresses")
        val addresses = listOfNotNull(
            addr.optString("v4").takeIf { it.isNotBlank() }?.let { "$it/32" },
            addr.optString("v6").takeIf { it.isNotBlank() }?.let { "$it/128" },
        ).joinToString(",")
        val reserved = Base64.decode(cfg.optString("client_id"), Base64.DEFAULT).take(3)
            .joinToString(",") { (it.toInt() and 255).toString() }

        val sb = StringBuilder("wireguard://${enc(priv)}@$ip:2408?publickey=${enc(peer.getString("public_key"))}")
            .append("&address=${enc(addresses)}&mtu=1280")
        if (reserved.isNotBlank()) sb.append("&reserved=${enc(reserved)}")
        sb.append("#${enc("Ücretsiz · WARP")}")
        return sb.toString()
    }

    /** Registers and adds the free profile, selecting it. */
    fun addProfile(): Profile {
        val link = register()
        val p = Profile(java.util.UUID.randomUUID().toString(), "Ücretsiz · WARP", link)
        Prefs.setProfiles(Prefs.profiles.value.filter { !it.link.startsWith("wireguard://") || it.name != p.name } + p)
        Prefs.select(p.id)
        return p
    }
}
