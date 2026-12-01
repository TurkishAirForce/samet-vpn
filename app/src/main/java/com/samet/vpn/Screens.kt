package com.samet.vpn

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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

/** Most wanted VPN countries first, like the big apps. */
val POPULAR = listOf("US", "GB", "DE", "NL", "CA", "FR", "JP", "CH", "SE", "IT", "AU", "SG", "ES", "FI", "PL", "RO", "NO", "AT", "BE", "IE")

/** Slides and fades an item in, staggered by its index. */
@Composable
fun Modifier.enter(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(40L * index.coerceAtMost(12)); a.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 70f; scaleX = 0.92f + 0.08f * a.value; scaleY = scaleX }
}

@Composable
fun Header(title: String, sub: String? = null, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = TextMain) }
        }
        Column {
            Text(title, color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Black)
            if (sub != null) Text(sub, color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp))
}

@Composable
fun LocationsScreen(onPicked: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by Prefs.profiles.collectAsState()
    val selId by Prefs.selectedId.collectAsState()
    val countries by Prefs.countries.collectAsState()
    val pings = remember { mutableStateMapOf<String, Long>() }
    var busy by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Profile?>(null) }
    val auto = profiles.firstOrNull { it.isAuto() }
    val mine = profiles.filter { !it.isAuto() }
    val curId = selId ?: profiles.firstOrNull()?.id

    fun choose(p: Profile) {
        if (p.id != curId) {
            Prefs.select(p.id)
            if (VpnState.status.value is VStatus.On) {
                SametVpnService.stop(ctx)
                scope.launch { delay(800); SametVpnService.start(ctx) }
            }
        }
        onPicked()
    }

    fun chooseAuto() {
        if (auto != null) { choose(auto); return }
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { try { Warp.addProfile() } catch (e: Exception) { null } }
            busy = false
            if (r == null) Toast.makeText(ctx, "Otomatik konum alınamadı, tekrar dene", Toast.LENGTH_SHORT).show() else choose(r)
        }
    }

    fun ping(p: Profile) {
        pings[p.id] = -3L
        scope.launch { pings[p.id] = withContext(Dispatchers.IO) { Core.ping(p) } }
    }
    LaunchedEffect(Unit) { profiles.forEach { ping(it) } }
    var query by remember { mutableStateOf("") }
    val shown = mine
        .map { it to countries[it.id] }
        .filter { (p, cc) -> query.isBlank() || p.name.contains(query, true) || countryName(cc).contains(query, true) }
        .sortedBy { (p, cc) -> countryName(cc).ifBlank { "~" + p.name } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Header("Konumlar", "Nereden bağlanacağını seç") }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().enter(0),
                    placeholder = { Text("Ülke ara") }, leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) }, singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Mint, unfocusedBorderColor = GlassLine,
                        focusedContainerColor = Glass, unfocusedContainerColor = Glass,
                    ),
                )
            }
            item {
                LocationRow(
                    flag = "⚡", title = "Akıllı konum", sub = "En hızlı sunucu · otomatik",
                    selected = auto != null && auto.id == curId, ping = auto?.let { pings[it.id] },
                    onDelete = null, modifier = Modifier.enter(1), accent = true,
                ) { chooseAuto() }
            }
            // Every country in the catalog; only those with a real server can be chosen.
            val byCc = mine.groupBy { countries[it.id] }
            val catalog = (POPULAR + Geo.coords.keys.sortedBy { countryName(it) }).distinct()
                .filter { query.isBlank() || countryName(it).contains(query, true) }
            val ready = catalog.filter { byCc[it] != null }
            val missing = catalog.filter { byCc[it] == null }
            val unknown = shown.filter { !Geo.coords.containsKey(it.second ?: "") }.map { it.first }

            if (ready.isNotEmpty() || unknown.isNotEmpty()) item { SectionLabel("Bağlanabileceğin ülkeler") }
            itemsIndexed(ready, key = { _, cc -> "r$cc" }) { i, cc ->
                val list = byCc[cc]!!
                val best = list.minByOrNull { pings[it.id]?.takeIf { p -> p >= 0 } ?: Long.MAX_VALUE } ?: list.first()
                LocationRow(
                    flag = flagOf(cc), title = countryName(cc),
                    sub = if (list.size > 1) "${list.size} sunucu" else best.name,
                    selected = list.any { it.id == curId }, ping = pings[best.id],
                    onDelete = if (list.size == 1) ({ toDelete = best }) else null,
                    modifier = Modifier.enter(i + 2),
                ) { choose(list.firstOrNull { it.id == curId } ?: best) }
            }
            itemsIndexed(unknown, key = { _, p -> p.id }) { i, p ->
                LocationRow(
                    flag = flagOf(countries[p.id]), title = p.name, sub = XrayConfig.parse(p.link)?.label ?: "",
                    selected = p.id == curId, ping = pings[p.id], onDelete = { toDelete = p },
                    modifier = Modifier.enter(i + 2 + ready.size),
                ) { choose(p) }
            }
            item {
                Column {
                    SectionLabel("Tüm ülkeler")
                    Text(
                        "Sunucusu olmayan ülkeye dokununca o ülke için sunucu eklersin. Sunucu eklenmeden oradan çıkış yapılamaz.",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                    )
                }
            }
            itemsIndexed(missing, key = { _, cc -> "m$cc" }) { i, cc ->
                Row(
                    Modifier.fillMaxWidth().enter(i + 3).clip(RoundedCornerShape(20.dp))
                        .clickable { sheet = true }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)), contentAlignment = Alignment.Center) {
                        Text(flagOf(cc), fontSize = 22.sp, modifier = Modifier.graphicsLayer { alpha = 0.55f })
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(countryName(cc), color = TextMain.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold)
                        Text("Sunucu yok · eklemek için dokun", color = Muted.copy(alpha = 0.8f), fontSize = 12.sp)
                    }
                    Icon(Icons.Rounded.Add, null, tint = Muted)
                }
            }
        }

        Fab(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 22.dp, bottom = 100.dp)) { sheet = true }

        if (busy) Box(Modifier.fillMaxSize().background(Bg.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Mint)
        }

        AddSheet(sheet, onClose = { sheet = false })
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
fun PingBars(ping: Long?) {
    val level = when {
        ping == null || ping == -2L || ping == -3L -> -1
        ping < 0 -> 0
        ping < 120 -> 4
        ping < 250 -> 3
        ping < 450 -> 2
        else -> 1
    }
    val col = when (level) { 4, 3 -> Mint; 2 -> Amber; 0, 1 -> Red; else -> Muted }
    val inf = rememberInfiniteTransition(label = "pb")
    val scan by inf.animateFloat(0f, 4f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "scan")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when { level == -1 -> "…"; level == 0 -> "yok"; else -> "$ping ms" },
            color = col, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(8.dp))
        androidx.compose.foundation.Canvas(Modifier.size(22.dp, 16.dp)) {
            val bw = size.width / 6.5f
            for (i in 0 until 4) {
                val h = size.height * (0.3f + i * 0.233f)
                val lit = if (level == -1) (scan.toInt() == i) else i < level
                drawRoundRect(
                    if (lit) col else Muted.copy(alpha = 0.25f),
                    topLeft = androidx.compose.ui.geometry.Offset(i * bw * 1.8f, size.height - h),
                    size = androidx.compose.ui.geometry.Size(bw, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2),
                )
            }
        }
    }
}

@Composable
fun LocationRow(
    flag: String, title: String, sub: String, selected: Boolean, ping: Long?,
    onDelete: (() -> Unit)?, modifier: Modifier, accent: Boolean = false, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.5f), label = "rs")
    val border by animateColorAsState(if (selected) Mint else GlassLine, tween(400), label = "rb")
    val inf = rememberInfiniteTransition(label = "glow")
    val glow by inf.animateFloat(0.15f, 0.35f, infiniteRepeatable(tween(1400), androidx.compose.animation.core.RepeatMode.Reverse), label = "g")
    Row(
        modifier.fillMaxWidth().graphicsLayer { scaleX = sc; scaleY = sc }
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Brush.horizontalGradient(listOf(Mint.copy(alpha = glow), Glass)) else Brush.horizontalGradient(listOf(Glass, Glass)))
            .border(1.5.dp, border, RoundedCornerShape(24.dp))
            .clickable(interaction, indication = null, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(if (accent) Brush.linearGradient(listOf(Mint.copy(alpha = 0.35f), Cyan.copy(alpha = 0.2f))) else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.04f)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(flag, fontSize = 24.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PingBars(ping)
        Spacer(Modifier.width(8.dp))
        AnimatedVisibility(selected, enter = scaleIn(spring(dampingRatio = 0.4f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Mint), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, tint = Bg, modifier = Modifier.size(18.dp))
            }
        }
        if (onDelete != null && !selected) IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Sil", tint = Muted) }
    }
}

@Composable
fun Fab(modifier: Modifier, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "fab")
    val rot by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "fr")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.85f else 1f, spring(dampingRatio = 0.4f), label = "fs")
    Box(modifier.size(62.dp).graphicsLayer { scaleX = sc; scaleY = sc }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(62.dp).graphicsLayer { rotationZ = rot }.clip(CircleShape)
            .background(Brush.sweepGradient(listOf(Mint, Cyan, Violet, Pink, Mint))))
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(Bg)
                .clickable(interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, "Ekle", tint = Mint, modifier = Modifier.size(30.dp)) }
    }
}

@Composable
fun AddSheet(open: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var busy by remember { mutableStateOf(false) }

    fun addInput(text: String?) {
        if (text.isNullOrBlank()) { Toast.makeText(ctx, "Pano boş", Toast.LENGTH_SHORT).show(); return }
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { try { Repo.add(text) } catch (e: Exception) { -1 } }
            busy = false
            Toast.makeText(ctx, when { n > 0 -> "$n sunucu eklendi"; n == 0 -> "Geçerli bağlantı bulunamadı"; else -> "Abonelik indirilemedi" }, Toast.LENGTH_SHORT).show()
            if (n > 0) onClose()
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { addInput(it) } }
    val files = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                uris.sumOf { uri ->
                    try {
                        var name = "WireGuard"
                        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) name = c.getString(0) ?: name
                        }
                        val text = ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: ""
                        if (text.contains("[Interface]", true)) Repo.addConf(text, name) else Repo.add(text).coerceAtLeast(0)
                    } catch (e: Exception) { 0 }
                }
            }
            busy = false
            Toast.makeText(ctx, if (n > 0) "$n konum eklendi" else "Dosya okunamadı", Toast.LENGTH_SHORT).show()
            if (n > 0) onClose()
        }
    }

    AnimatedVisibility(open, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose))
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            open,
            enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 300f)) { it } + fadeIn(),
            exit = slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it } + fadeOut(),
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(Brush.verticalGradient(listOf(Card2, Bg)))
                    .border(1.dp, GlassLine, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .navigationBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).clip(RoundedCornerShape(50)).background(Muted.copy(alpha = 0.5f)))
                Text("Sunucu ekle", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Black)
                SheetButton(Icons.Rounded.QrCodeScanner, "QR kod okut", "Sunucu kurulumunda çıkan kodu tara", Mint, Modifier.enter(0)) {
                    scan.launch(ScanOptions().setPrompt("Sunucu QR kodunu okut").setBeepEnabled(false).setOrientationLocked(false))
                }
                SheetButton(Icons.Rounded.Public, "WireGuard dosyası (.conf)", "Birden fazla ülke dosyasını aynı anda seç", Pink, Modifier.enter(1)) {
                    files.launch(arrayOf("*/*"))
                }
                SheetButton(Icons.Rounded.ContentPaste, "Panodan yapıştır", "vless:// trojan:// wireguard:// ya da abonelik linki", Cyan, Modifier.enter(2)) {
                    addInput(clipboard.getText()?.text)
                }
                SheetButton(Icons.Rounded.Dns, "Kendi sunucunu kur", "Adım adım rehber", Violet, Modifier.enter(3)) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://turkishairforce.github.io/samet-vpn/")))
                }
                if (busy) CircularProgressIndicator(color = Mint, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun SheetButton(icon: ImageVector, title: String, sub: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.5f), label = "sb")
    Row(
        modifier.fillMaxWidth().graphicsLayer { scaleX = sc; scaleY = sc }.glass(22.dp)
            .clickable(interaction, indication = null, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold)
            Text(sub, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun SettingRow(icon: ImageVector, title: String, sub: String, modifier: Modifier = Modifier, tint: Color = Mint, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.5f), label = "sr")
    Row(
        modifier.fillMaxWidth().graphicsLayer { scaleX = sc; scaleY = sc }.glass(22.dp)
            .let { if (onClick != null) it.clickable(interaction, indication = null, onClick = onClick) else it }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold)
            Text(sub, color = Muted, fontSize = 13.sp)
        }
        trailing?.invoke()
    }
}

@Composable
fun ModeCard(emoji: String, title: String, sub: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.45f), label = "mc")
    val border by animateColorAsState(if (selected) Mint else GlassLine, tween(350), label = "mb")
    Column(
        modifier.graphicsLayer { scaleX = sc; scaleY = sc }.clip(RoundedCornerShape(20.dp))
            .background(if (selected) Brush.linearGradient(listOf(Mint.copy(alpha = 0.2f), Cyan.copy(alpha = 0.06f))) else Brush.linearGradient(listOf(Glass, Glass)))
            .border(1.5.dp, border, RoundedCornerShape(20.dp))
            .clickable(interaction, indication = null, onClick = onClick).padding(14.dp),
    ) {
        Text(emoji, fontSize = 24.sp)
        Spacer(Modifier.height(6.dp))
        Text(title, color = TextMain, fontWeight = FontWeight.Bold)
        Text(sub, color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun SettingsScreen(onApps: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Prefs.autoConnect) }
    val excluded by Prefs.excluded.collectAsState()
    var updText by remember { mutableStateOf("Şu an: ${BuildConfig.VERSION_NAME}") }
    var rel by remember { mutableStateOf<Updater.Rel?>(null) }
    var core by remember { mutableStateOf("…") }
    var askReset by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { core = withContext(Dispatchers.IO) { Core.version() } }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Header("Ayarlar", "SametVPN'i kendine göre ayarla") }
        item { SectionLabel("Mod") }
        item {
            val m by Prefs.appMode.collectAsState()
            fun pick(v: String) {
                if (v == m) return
                Prefs.setAppMode(v)
                if (VpnState.status.value is VStatus.On) {
                    SametVpnService.stop(ctx)
                    scope.launch { delay(800); SametVpnService.start(ctx) }
                }
            }
            Row(Modifier.fillMaxWidth().enter(0), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard("🎮", "Discord modu", "Sunucusuz Discord açıcı · oyun pingi etkilenmez", m == "discord", Modifier.weight(1f)) { pick("discord") }
                ModeCard("🛡️", "Tam koruma", "Bütün uygulamalar tünelden", m == "all", Modifier.weight(1f)) { pick("all") }
            }
        }
        item { SectionLabel("Bağlantı") }
        item {
            SettingRow(Icons.Rounded.PowerSettingsNew, "Otomatik bağlan", "Telefon açılınca kendiliğinden bağlansın", Modifier.enter(0), onClick = {
                auto = !auto; Prefs.autoConnect = auto
            }) {
                Switch(checked = auto, onCheckedChange = { auto = it; Prefs.autoConnect = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Bg, uncheckedTrackColor = Card2))
            }
        }
        item {
            SettingRow(Icons.Rounded.Lock, "Kill switch", "VPN koparsa interneti keser. Açılan ekranda SametVPN → 'Her zaman açık' ve 'VPN olmadan bağlantıları engelle'.",
                Modifier.enter(1), tint = Pink, onClick = { try { ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } catch (_: Exception) { } })
        }
        item {
            SettingRow(Icons.Rounded.Apps, "Uygulamaları hariç tut",
                if (excluded.isEmpty()) "Tüm uygulamalar VPN'den geçiyor" else "${excluded.size} uygulama VPN dışında",
                Modifier.enter(2), tint = Cyan, onClick = onApps)
        }
        item { SectionLabel("Uygulama") }
        item {
            SettingRow(Icons.Rounded.SystemUpdate, "Güncellemeleri denetle", updText, Modifier.enter(3), tint = Violet, onClick = {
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
        }
        item { SettingRow(Icons.Rounded.Info, "Hakkında", "SametVPN ${BuildConfig.VERSION_NAME} · Xray $core", Modifier.enter(4), tint = Amber) }
        item {
            SettingRow(Icons.Rounded.Delete, "Her şeyi sıfırla", "Sunucuları, konumları ve ayarları temizler", Modifier.enter(5), tint = Red,
                onClick = { askReset = true })
        }
    }

    if (askReset) {
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text("Her şey sıfırlansın mı?") },
            text = { Text("Eklediğin sunucular ve ayarlar silinir. Bu geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    if (VpnState.status.value is VStatus.On) SametVpnService.stop(ctx)
                    Prefs.resetAll(); auto = false; Prefs.autoConnect = false; askReset = false
                    Toast.makeText(ctx, "Sıfırlandı", Toast.LENGTH_SHORT).show()
                }) { Text("Sıfırla", color = Red) }
            },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text("Vazgeç") } },
            containerColor = Card,
        )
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
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Header("Uygulamalar", "İşaretlenenler VPN'i kullanmaz", onBack)
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ara") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Mint, unfocusedBorderColor = GlassLine),
        )
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Mint) }
        } else {
            val shown = list.filter { query.isBlank() || it.label.contains(query, true) }.sortedByDescending { it.pkg in excluded }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(shown, key = { _, a -> a.pkg }) { idx, a ->
                    val checked = a.pkg in excluded
                    Row(
                        Modifier.fillMaxWidth().enter(idx).clip(RoundedCornerShape(16.dp)).clickable {
                            Prefs.setExcluded(if (checked) excluded - a.pkg else excluded + a.pkg)
                        }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(a.icon, null, Modifier.size(38.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(a.label, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { Prefs.setExcluded(if (it) excluded + a.pkg else excluded - a.pkg) },
                            colors = CheckboxDefaults.colors(checkedColor = Mint, checkmarkColor = Bg),
                        )
                    }
                }
            }
        }
    }
}
