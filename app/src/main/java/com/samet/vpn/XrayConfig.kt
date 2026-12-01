package com.samet.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

data class Link(
    val proto: String,
    val id: String,
    val host: String,
    val port: Int,
    val q: Map<String, String>,
    val name: String,
) {
    val label: String
        get() {
            if (proto == "wireguard") return if (name == AUTO_NAME || name.contains("WARP")) "Cloudflare ağı · WireGuard" else "WireGuard"
            val sec = q["security"] ?: if (proto == "trojan") "tls" else "none"
            val net = q["type"] ?: "tcp"
            return "${proto.uppercase()} · ${sec.replaceFirstChar { it.uppercase() }} · $net"
        }
}

object XrayConfig {
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    fun parse(raw: String): Link? {
        return try {
            var s = raw.trim()
            var name = ""
            val hash = s.indexOf('#')
            if (hash >= 0) {
                name = dec(s.substring(hash + 1)); s = s.substring(0, hash)
            }
            val u = URI(s)
            val proto = u.scheme?.lowercase() ?: return null
            if (proto != "vless" && proto != "trojan" && proto != "wireguard") return null
            val id = u.rawUserInfo?.let { dec(it) } ?: return null
            val host = u.host?.trim('[', ']') ?: return null
            val q = u.rawQuery?.split('&')?.mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else dec(it.substring(0, i)) to dec(it.substring(i + 1))
            }?.toMap() ?: emptyMap()
            Link(proto, id, host, if (u.port > 0) u.port else 443, q, name.ifBlank { host })
        } catch (e: Exception) {
            null
        }
    }

    private fun wireguard(l: Link): JSONObject {
        val q = l.q
        val host = if (l.host.contains(':')) "[${l.host}]" else l.host
        val peer = JSONObject()
            .put("publicKey", (q["publickey"] ?: q["publicKey"] ?: "").replace(' ', '+'))
            .put("endpoint", "$host:${l.port}")
            .put("keepAlive", 25)
            .put("allowedIPs", JSONArray(listOf("0.0.0.0/0", "::/0")))
        q["presharedkey"]?.takeIf { it.isNotBlank() }?.let { peer.put("preSharedKey", it) }
        val s = JSONObject()
            .put("secretKey", l.id.replace(' ', '+'))
            .put("address", JSONArray((q["address"] ?: "172.16.0.2/32").split(',').map { it.trim() }.filter { it.isNotEmpty() }))
            .put("peers", JSONArray().put(peer))
            .put("mtu", q["mtu"]?.toIntOrNull() ?: 1280)
            .put("noKernelTun", true)
        q["reserved"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 3 }?.let {
            s.put("reserved", JSONArray(it))
        }
        return JSONObject().put("tag", "proxy").put("protocol", "wireguard").put("settings", s)
    }

    private fun outbound(l: Link): JSONObject {
        if (l.proto == "wireguard") return wireguard(l)
        val q = l.q
        val o = JSONObject().put("tag", "proxy").put("protocol", l.proto)
        if (l.proto == "vless") {
            val user = JSONObject().put("id", l.id).put("encryption", q["encryption"] ?: "none").put("level", 8)
            q["flow"]?.takeIf { it.isNotBlank() }?.let { user.put("flow", it) }
            o.put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", l.host).put("port", l.port).put("users", JSONArray().put(user))
            )))
        } else {
            o.put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", l.host).put("port", l.port).put("password", l.id).put("level", 8)
            )))
        }

        var net = (q["type"] ?: "tcp").lowercase()
        if (net == "raw") net = "tcp"
        if (net == "splithttp") net = "xhttp"
        val sec = (q["security"] ?: if (l.proto == "trojan") "tls" else "none").lowercase()
        val ss = JSONObject().put("network", net).put("security", sec)
        val path = q["path"] ?: "/"
        val hostHdr = q["host"] ?: ""
        when (net) {
            "ws" -> ss.put("wsSettings", JSONObject().put("path", path).put("host", hostHdr))
            "httpupgrade" -> ss.put("httpupgradeSettings", JSONObject().put("path", path).put("host", hostHdr))
            "xhttp" -> ss.put("xhttpSettings", JSONObject().put("path", path).put("host", hostHdr).put("mode", q["mode"] ?: "auto"))
            "grpc" -> ss.put("grpcSettings", JSONObject().put("serviceName", q["serviceName"] ?: "").put("multiMode", q["mode"] == "multi"))
        }
        val sni = q["sni"] ?: q["peer"] ?: ""
        val fp = q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome"
        when (sec) {
            "reality" -> {
                val r = JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", fp)
                    .put("publicKey", q["pbk"] ?: "")
                    .put("shortId", q["sid"] ?: "")
                    .put("spiderX", q["spx"] ?: "")
                q["pqv"]?.takeIf { it.isNotBlank() }?.let { r.put("mldsa65Verify", it) }
                ss.put("realitySettings", r)
            }
            "tls" -> {
                val t = JSONObject().put("serverName", sni.ifBlank { l.host }).put("fingerprint", fp).put("allowInsecure", false)
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { a -> t.put("alpn", JSONArray(a.split(','))) }
                ss.put("tlsSettings", t)
            }
        }
        o.put("streamSettings", ss)
        o.put("mux", JSONObject().put("enabled", false))
        return o
    }

    /**
     * Discord mode, no server: Discord's DNS goes over encrypted DoH and its TLS hello is split
     * into fragments, which gets past the SNI filter. Traffic stays direct, so speed and ping are unchanged.
     */
    fun buildDiscord(mtu: Int): String {
        val sniff = JSONObject().put("enabled", true).put("routeOnly", true)
            .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
        val inbounds = JSONArray().put(JSONObject().put("tag", "tun").put("protocol", "tun")
            .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 8))
            .put("sniffing", sniff))
        val outbounds = JSONArray()
            .put(JSONObject().put("tag", "bypass").put("protocol", "freedom").put("settings", JSONObject()
                .put("domainStrategy", "UseIPv4")
                .put("fragment", JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20"))))
            .put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))
        val rules = JSONArray()
            .put(JSONObject().put("type", "field").put("port", "53").put("outboundTag", "dns-out"))
            .put(JSONObject().put("type", "field").put("network", "tcp,udp").put("outboundTag", "bypass"))
        val policy = JSONObject()
            .put("levels", JSONObject().put("8", JSONObject().put("handshake", 4).put("connIdle", 300).put("uplinkOnly", 1).put("downlinkOnly", 1)))
            .put("system", JSONObject().put("statsOutboundUplink", true).put("statsOutboundDownlink", true))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("stats", JSONObject())
            .put("policy", policy)
            .put("dns", JSONObject().put("servers", JSONArray(listOf("https://1.1.1.1/dns-query"))).put("queryStrategy", "UseIPv4"))
            .put("inbounds", inbounds)
            .put("outbounds", outbounds)
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
            .toString()
    }

    fun build(l: Link, withTun: Boolean, mtu: Int, tracePort: Int = 0): String {
        val sniff = JSONObject().put("enabled", true).put("routeOnly", true)
            .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
        val inbounds = JSONArray()
        if (withTun) {
            inbounds.put(JSONObject().put("tag", "tun").put("protocol", "tun")
                .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 8))
                .put("sniffing", sniff))
        }
        if (tracePort > 0) {
            // Fixed forward to 1.1.1.1:443 only, used to learn the exit IP and country.
            inbounds.put(JSONObject().put("tag", "trace").put("protocol", "dokodemo-door")
                .put("listen", "127.0.0.1").put("port", tracePort)
                .put("settings", JSONObject().put("address", "1.1.1.1").put("port", 443).put("network", "tcp")))
        }
        val outbounds = JSONArray()
            .put(outbound(l))
            .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
            .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        val rules = JSONArray()
            .put(JSONObject().put("type", "field").put("outboundTag", "direct")
                .put("ip", JSONArray(listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16", "fc00::/7", "fe80::/10"))))
            .put(JSONObject().put("type", "field").put("outboundTag", "proxy").put("network", "tcp,udp"))
        val policy = JSONObject()
            .put("levels", JSONObject().put("8", JSONObject().put("handshake", 4).put("connIdle", 300).put("uplinkOnly", 1).put("downlinkOnly", 1)))
            .put("system", JSONObject().put("statsOutboundUplink", true).put("statsOutboundDownlink", true))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("stats", JSONObject())
            .put("policy", policy)
            .put("inbounds", inbounds)
            .put("outbounds", outbounds)
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
            .toString()
    }
}
