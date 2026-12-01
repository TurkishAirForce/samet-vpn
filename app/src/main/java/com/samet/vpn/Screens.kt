package com.samet.vpn

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = TextMain) }
        Text(title, color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ServersScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val profiles by Prefs.profiles.collectAsState()
    val selId by Prefs.selectedId.collectAsState()
    val pings = remember { mutableStateMapOf<String, Long>() }
    var busy by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Profile?>(null) }

    fun addInput(text: String?) {
        if (text.isNullOrBlank()) { Toast.makeText(ctx, "Pano boş", Toast.LENGTH_SHORT).show(); return }
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { try { Repo.add(text) } catch (e: Exception) { -1 } }
            busy = false
            Toast.makeText(
                ctx, when { n > 0 -> "$n sunucu eklendi"; n == 0 -> "Geçerli bağlantı bulunamadı"; else -> "Abonelik indirilemedi" },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { addInput(it) } }

    fun addWarp() {
        busy = true
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                try { Warp.addProfile(); null } catch (e: Exception) { e.message ?: "Bağlantı hatası" }
            }
            busy = false
            Toast.makeText(ctx, err ?: "Ücretsiz sunucu eklendi", Toast.LENGTH_SHORT).show()
        }
    }

    fun choose(p: Profile) {
        if (p.id == selId) return
        Prefs.select(p.id)
        val s = VpnState.status.value
        if (s is VStatus.On) {
            SametVpnService.stop(ctx)
            scope.launch { delay(800); SametVpnService.start(ctx) }
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        TopBar("Sunucular", onBack)
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            if (profiles.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Lock, null, tint = Muted, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Henüz sunucu yok", color = TextMain, fontWeight = FontWeight.SemiBold)
                    Text("Ücretsiz modu ekle ya da kendi sunucunun QR kodunu okut.", color = Muted, fontSize = 14.sp)
                }
            }
            if (profiles.none { it.link.startsWith("wireguard://") && it.name.contains("WARP") }) item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Green.copy(alpha = 0.22f), Card)))
                        .clickable(enabled = !busy) { addWarp() }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Green.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Bolt, null, tint = Green)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Ücretsiz bağlan", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("Sunucu gerekmez · Cloudflare WARP ağı", color = Muted, fontSize = 13.sp)
                    }
                    Text("Ekle", color = Green, fontWeight = FontWeight.Bold)
                }
            }
            items(profiles, key = { it.id }) { p ->
                val selected = p.id == (selId ?: profiles.firstOrNull()?.id)
                val border by animateColorAsState(if (selected) Green else Color.Transparent, tween(350), label = "b")
                val link = remember(p.link) { XrayConfig.parse(p.link) }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card)
                        .border(1.5.dp, border, RoundedCornerShape(20.dp))
                        .clickable { choose(p) }.padding(14.dp).animateContentSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape).background(if (selected) Green else Card2)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (link?.label ?: "") + if (p.sub != null) " · abonelik" else "",
                            color = Muted, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                    PingChip(pings[p.id] ?: -2L) {
                        pings[p.id] = -3L
                        scope.launch { pings[p.id] = withContext(Dispatchers.IO) { Core.ping(p) } }
                    }
                    IconButton(onClick = { toDelete = p }) { Icon(Icons.Rounded.Delete, "Sil", tint = Muted) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton(Icons.Rounded.QrCodeScanner, "QR tara", Green, Modifier.weight(1f)) {
                scan.launch(ScanOptions().setPrompt("Sunucu QR kodunu okut").setBeepEnabled(false).setOrientationLocked(false))
            }
            BigButton(Icons.Rounded.ContentPaste, "Yapıştır", Blue, Modifier.weight(1f)) {
                addInput(clipboard.getText()?.text)
            }
        }
        if (busy) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Green)
        }
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Sunucu silinsin mi?") },
            text = { Text(p.name) },
            confirmButton = { TextButton(onClick = { Repo.remove(p); toDelete = null }) { Text("Sil", color = Red) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Vazgeç") } },
            containerColor = Card,
        )
    }
}

@Composable
fun BigButton(icon: ImageVector, label: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.16f)).clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(8.dp))
        Text(label, color = tint, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SettingRow(icon: ImageVector, title: String, sub: String, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Green, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Muted, fontSize = 13.sp)
        }
        trailing?.invoke()
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onApps: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Prefs.autoConnect) }
    val excluded by Prefs.excluded.collectAsState()
    var updText by remember { mutableStateOf("Şu an: ${BuildConfig.VERSION_NAME}") }
    var rel by remember { mutableStateOf<Updater.Rel?>(null) }
    var core by remember { mutableStateOf("…") }
    LaunchedEffect(Unit) { core = withContext(Dispatchers.IO) { Core.version() } }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopBar("Ayarlar", onBack)
        SettingRow(Icons.Rounded.PowerSettingsNew, "Otomatik bağlan", "Telefon açılınca VPN kendiliğinden bağlansın", onClick = {
            auto = !auto; Prefs.autoConnect = auto
        }) {
            Switch(checked = auto, onCheckedChange = { auto = it; Prefs.autoConnect = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Bg))
        }
        SettingRow(Icons.Rounded.Lock, "Kill switch", "VPN koparsa interneti keser. Açılan ekranda SametVPN → 'Her zaman açık' ve 'VPN olmadan bağlantıları engelle' seçeneklerini aç.", onClick = {
            try { ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } catch (_: Exception) { }
        })
        SettingRow(Icons.Rounded.Apps, "Uygulamaları hariç tut", if (excluded.isEmpty()) "Tüm uygulamalar VPN'den geçiyor" else "${excluded.size} uygulama VPN dışında", onClick = onApps)
        SettingRow(Icons.Rounded.SystemUpdate, "Güncellemeleri denetle", updText, onClick = {
            val r = rel
            if (r != null) {
                updText = "İndiriliyor…"
                scope.launch {
                    try {
                        val f = withContext(Dispatchers.IO) { Updater.download(ctx, r) { p -> updText = "İndiriliyor… %${(p * 100).toInt()}" } }
                        updText = if (Updater.install(ctx, f)) "Kurulum açıldı" else "İzin verip tekrar dokun"
                    } catch (e: Exception) { updText = "İndirme başarısız" }
                }
            } else {
                updText = "Denetleniyor…"
                scope.launch {
                    rel = withContext(Dispatchers.IO) { try { Updater.check() } catch (e: Exception) { null } }
                    updText = rel?.let { "Yeni sürüm ${it.version} — indirmek için dokun" } ?: "En güncel sürümdesin (${BuildConfig.VERSION_NAME})"
                }
            }
        })
        SettingRow(Icons.Rounded.Info, "Hakkında", "SametVPN ${BuildConfig.VERSION_NAME} · Xray $core")
    }
}

data class AppItem(val label: String, val pkg: String, val icon: ImageBitmap)

@Composable
fun AppsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val excluded by Prefs.excluded.collectAsState()
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != ctx.packageName }
                .map { AppItem(it.loadLabel(pm).toString(), it.packageName, it.loadIcon(pm).toBitmap(96, 96).asImageBitmap()) }
                .sortedBy { it.label.lowercase() }
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        TopBar("Uygulamaları hariç tut", onBack)
        Text("İşaretlediğin uygulamalar VPN'i kullanmaz. Değişiklik bir sonraki bağlantıda geçerli olur.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ara") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, unfocusedBorderColor = Card2),
        )
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
        } else {
            val shown = list.filter { query.isBlank() || it.label.contains(query, true) }
                .sortedByDescending { it.pkg in excluded }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(shown, key = { it.pkg }) { a ->
                    val checked = a.pkg in excluded
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                            Prefs.setExcluded(if (checked) excluded - a.pkg else excluded + a.pkg)
                        }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(a.icon, null, Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(a.label, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { Prefs.setExcluded(if (it) excluded + a.pkg else excluded - a.pkg) },
                            colors = CheckboxDefaults.colors(checkedColor = Green, checkmarkColor = Bg),
                        )
                    }
                }
            }
        }
    }
}
