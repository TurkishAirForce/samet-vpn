package com.samet.vpn

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.UUID

data class Profile(val id: String, val name: String, val link: String, val sub: String? = null)

sealed interface VStatus {
    data object Off : VStatus
    data object Connecting : VStatus
    data class On(val since: Long) : VStatus
    data class Error(val msg: String) : VStatus
}

data class ExitInfo(val ip: String, val cc: String)

object VpnState {
    val status = MutableStateFlow<VStatus>(VStatus.Off)
    val down = MutableStateFlow(0L)
    val up = MutableStateFlow(0L)
    val totalDown = MutableStateFlow(0L)
    val totalUp = MutableStateFlow(0L)
    val histDown = MutableStateFlow(List(40) { 0L })
    val histUp = MutableStateFlow(List(40) { 0L })
    val exit = MutableStateFlow<ExitInfo?>(null)

    fun push(u: Long, d: Long) {
        up.value = u; down.value = d
        totalUp.value += u; totalDown.value += d
        histUp.value = (histUp.value + u).takeLast(40)
        histDown.value = (histDown.value + d).takeLast(40)
    }

    fun reset() {
        down.value = 0; up.value = 0; totalDown.value = 0; totalUp.value = 0
        histDown.value = List(40) { 0L }; histUp.value = List(40) { 0L }
        exit.value = null
    }
}

fun flagOf(cc: String?): String {
    if (cc == null || cc.length != 2 || !cc.all { it.isLetter() }) return "🌐"
    val sb = StringBuilder()
    cc.uppercase().forEach { sb.appendCodePoint(0x1F1E6 + (it - 'A')) }
    return sb.toString()
}

fun countryName(cc: String?): String =
    if (cc.isNullOrBlank()) "" else java.util.Locale("", cc).getDisplayCountry(java.util.Locale("tr", "TR"))

const val AUTO_NAME = "Otomatik · En yakın"
fun Profile.isAuto() = link.startsWith("wireguard://") && (name == AUTO_NAME || name.contains("WARP"))

object Prefs {
    private lateinit var sp: SharedPreferences
    val profiles = MutableStateFlow<List<Profile>>(emptyList())
    val selectedId = MutableStateFlow<String?>(null)
    val excluded = MutableStateFlow<Set<String>>(emptySet())
    val countries = MutableStateFlow<Map<String, String>>(emptyMap())

    fun init(c: Context) {
        sp = c.getSharedPreferences("samet", Context.MODE_PRIVATE)
        profiles.value = readProfiles()
        selectedId.value = sp.getString("sel", null)
        excluded.value = sp.getStringSet("excluded", emptySet())!!.toSet()
        loadAppMode()
        countries.value = try {
            val o = JSONObject(sp.getString("countries", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) { emptyMap() }
        if (profiles.value.any { it.isAuto() && it.name != AUTO_NAME }) {
            setProfiles(profiles.value.map { if (it.isAuto()) it.copy(name = AUTO_NAME) else it })
        }
    }

    fun setCountry(id: String, cc: String) {
        countries.value = countries.value + (id to cc)
        sp.edit().putString("countries", JSONObject(countries.value).toString()).apply()
    }

    private fun readProfiles(): List<Profile> = try {
        val a = JSONArray(sp.getString("profiles", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Profile(o.getString("id"), o.getString("name"), o.getString("link"), o.optString("sub").ifEmpty { null })
        }
    } catch (e: Exception) { emptyList() }

    fun setProfiles(list: List<Profile>) {
        profiles.value = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("link", it.link).put("sub", it.sub ?: "")) }
        sp.edit().putString("profiles", a.toString()).apply()
        if (list.none { it.id == selectedId.value }) select(list.firstOrNull()?.id)
    }

    fun select(id: String?) {
        selectedId.value = id
        sp.edit().putString("sel", id).apply()
    }

    fun selected(): Profile? = profiles.value.firstOrNull { it.id == selectedId.value } ?: profiles.value.firstOrNull()

    fun setExcluded(s: Set<String>) {
        excluded.value = s
        sp.edit().putStringSet("excluded", s).apply()
    }

    var autoConnect: Boolean
        get() = sp.getBoolean("auto", false)
        set(v) { sp.edit().putBoolean("auto", v).apply() }

    var subs: List<String>
        get() = sp.getString("subs", "")!!.split('\n').filter { it.isNotBlank() }
        set(v) { sp.edit().putString("subs", v.joinToString("\n")).apply() }

    /** "all" = every app through the tunnel, "discord" = only Discord (games and the rest stay direct). */
    val appMode = MutableStateFlow("all")
    fun setAppMode(m: String) { appMode.value = m; sp.edit().putString("appMode", m).apply() }
    fun loadAppMode() { appMode.value = sp.getString("appMode", "all")!! }

    var lastVersion: String
        get() = sp.getString("lastVersion", "")!!
        set(v) { sp.edit().putString("lastVersion", v).apply() }

    var wasConnected: Boolean
        get() = sp.getBoolean("wasConnected", false)
        set(v) { sp.edit().putBoolean("wasConnected", v).apply() }

    fun resetAll() {
        setProfiles(emptyList())
        subs = emptyList()
        countries.value = emptyMap()
        setExcluded(emptySet())
        sp.edit().remove("countries").remove("notified").apply()
    }

    var notifiedVersion: String
        get() = sp.getString("notified", "")!!
        set(v) { sp.edit().putString("notified", v).apply() }

    fun xudpKey(): String {
        sp.getString("xudp", null)?.let { return it }
        val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val k = Base64.encodeToString(b, Base64.NO_PADDING or Base64.URL_SAFE or Base64.NO_WRAP)
        sp.edit().putString("xudp", k).apply()
        return k
    }
}

object Repo {
    fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "SametVPN")
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    private fun extractLinks(body: String): List<String> {
        var text = body.trim()
        if (!text.contains("://")) {
            text = try {
                String(Base64.decode(text, Base64.DEFAULT))
            } catch (e: Exception) {
                try { String(Base64.decode(text, Base64.URL_SAFE)) } catch (e2: Exception) { "" }
            }
        }
        return text.split('\n', '\r', ' ').map { it.trim() }.filter { XrayConfig.parse(it) != null }
    }

    private fun toProfiles(links: List<String>, sub: String?) = links.map {
        Profile(UUID.randomUUID().toString(), XrayConfig.parse(it)!!.name, it, sub)
    }

    /** Guesses a country code from names like "NL-FREE#12", "DE#5", "us-ny-01". */
    fun guessCc(name: String): String? {
        val m = Regex("^([A-Za-z]{2})(?:[-#_ .]|$)").find(name.trim()) ?: return null
        val cc = m.groupValues[1].uppercase()
        return cc.takeIf { java.util.Locale.getISOCountries().contains(it) }
    }

    /** Converts a WireGuard .conf text into a wireguard:// link. */
    fun confToLink(text: String, name: String): String? {
        var priv: String? = null; var addr: String? = null; var pub: String? = null; var psk: String? = null; var ep: String? = null; var mtu: String? = null
        text.lines().forEach { raw ->
            val l = raw.substringBefore('#').trim()
            val i = l.indexOf('=')
            if (i <= 0) return@forEach
            val k = l.substring(0, i).trim().lowercase(); val v = l.substring(i + 1).trim()
            when (k) {
                "privatekey" -> priv = v
                "address" -> addr = v.replace(" ", "")
                "publickey" -> pub = v
                "presharedkey" -> psk = v
                "endpoint" -> ep = v
                "mtu" -> mtu = v
            }
        }
        val e = ep ?: return null
        if (priv == null || pub == null) return null
        val host = e.substringBeforeLast(':'); val port = e.substringAfterLast(':').toIntOrNull() ?: 51820
        fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
        val sb = StringBuilder("wireguard://${enc(priv!!)}@$host:$port?publickey=${enc(pub!!)}")
        addr?.let { sb.append("&address=${enc(it)}") }
        psk?.let { sb.append("&presharedkey=${enc(it)}") }
        sb.append("&mtu=${mtu ?: "1280"}")
        sb.append("#${enc(name)}")
        return sb.toString()
    }

    /** Adds a WireGuard .conf file. Returns 1 on success, 0 if unreadable. */
    fun addConf(text: String, fileName: String): Int {
        val name = fileName.substringBeforeLast(".conf").ifBlank { "WireGuard" }
        val link = confToLink(text, name) ?: return 0
        val p = Profile(UUID.randomUUID().toString(), name, link)
        Prefs.setProfiles(Prefs.profiles.value + p)
        guessCc(name)?.let { Prefs.setCountry(p.id, it) }
        return 1
    }

    /** Adds a link, several links, or a subscription URL. Returns how many servers were added. */
    fun add(input: String): Int {
        val t = input.trim()
        if (t.contains("[Interface]", ignoreCase = true)) return addConf(t, "WireGuard")
        if (t.startsWith("http://") || t.startsWith("https://")) {
            val links = extractLinks(httpGet(t))
            if (links.isEmpty()) return 0
            if (t !in Prefs.subs) Prefs.subs = Prefs.subs + t
            Prefs.setProfiles(Prefs.profiles.value.filter { it.sub != t } + toProfiles(links, t))
            return links.size
        }
        val links = extractLinks(t)
        if (links.isEmpty()) return 0
        val added = toProfiles(links, null)
        Prefs.setProfiles(Prefs.profiles.value + added)
        added.forEach { p -> guessCc(p.name)?.let { Prefs.setCountry(p.id, it) } }
        if (Prefs.profiles.value.size == added.size) Prefs.select(added.first().id)
        return links.size
    }

    /** Pulls fresh server settings from every subscription, quietly. */
    fun refreshSubs() {
        for (s in Prefs.subs) {
            try {
                val links = extractLinks(httpGet(s))
                if (links.isEmpty()) continue
                val cur = Prefs.profiles.value
                val old = cur.filter { it.sub == s }
                val selName = Prefs.selected()?.takeIf { it.sub == s }?.name
                val fresh = links.map { l ->
                    val name = XrayConfig.parse(l)!!.name
                    Profile(old.firstOrNull { it.name == name }?.id ?: UUID.randomUUID().toString(), name, l, s)
                }
                Prefs.setProfiles(cur.filter { it.sub != s } + fresh)
                if (selName != null) fresh.firstOrNull { it.name == selName }?.let { Prefs.select(it.id) }
            } catch (_: Exception) { }
        }
    }

    fun remove(p: Profile) {
        Prefs.setProfiles(Prefs.profiles.value.filter { it.id != p.id })
        if (p.sub != null && Prefs.profiles.value.none { it.sub == p.sub }) Prefs.subs = Prefs.subs - p.sub
    }
}
