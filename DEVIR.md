# SametVPN — Devir belgesi (handoff)

Bu belge, projeyi devralacak geliştirici ya da yapay zekâ içindir. Son durum: **v1.12.0** (2026-12-02).

> **Kullanıcıyla iletişim:** Kullanıcı Türk; ona **yalnızca Türkçe** yaz. Kurulum/silme/hesap işlemlerinden önce onay iste. Hesaplara giriş yapma, satın alma yapma, şifre isteme.

---

## 1. Ne bu?

Kullanıcının kendi VPN uygulaması. İki platform, tek repo:

| Platform | Klasör | Teknoloji | Çekirdek |
|---|---|---|---|
| Android | `app/` | Kotlin + Jetpack Compose, `VpnService` | Xray (`2dust/AndroidLibXrayLite` → `libv2ray.aar`, CI'da indirilir) |
| Windows | `pc/` | Electron 33 + electron-builder (NSIS, yönetici izni) | sing-box 1.14.7 (TUN), CI'da `pc/bin/`'e indirilir |

- İndirme sayfası (GitHub Pages): https://turkishairforce.github.io/samet-vpn/ → `docs/index.html`
- Son sürüm doğrudan linkleri:
  - Android: `https://github.com/TurkishAirForce/samet-vpn/releases/latest/download/SametVPN.apk`
  - Windows: `https://github.com/TurkishAirForce/samet-vpn/releases/latest/download/SametVPN-Setup.exe`
- iPhone sürümü **yok** (Apple geliştirici hesabı 99$/yıl, kullanıcı istemedi).

## 2. Sürüm yayınlama

```bash
git tag vX.Y.Z && git push origin vX.Y.Z
```

`.github/workflows/build.yml` bunu yapar:
1. `apk` işi: APK'yı derler ve imzalar, release oluşturur, `SametVPN.apk` yükler.
2. `windows` işi: sing-box'ı indirir, exe'yi derler, `SametVPN-Setup.exe` yükler.
3. `notify` işi: ntfy ile kullanıcının telefonuna "hazır" bildirimi gönderir.

Sürüm numarası tag'den alınır. `pc/package.json` içindeki `"version"` CI'da üzerine yazılır. Android `versionCode` = Actions run numarası.

Commit kimliği (bu makinede global git kimliği yok):
`git -c user.name=TurkishAirForce -c user.email=TurkishAirForce@users.noreply.github.com commit ...`

**Dikkat:** Tag'i commit'ten ÖNCE atma. Bir kere eski commit'e tag atılıp derleme başladı; iptal edilip tag silindi.

## 3. Gizli bilgiler ve erişimler (değerler burada YOK, repo herkese açık)

| Ne | Nerede | Not |
|---|---|---|
| APK imza anahtarı | Kullanıcının PC'si: `C:\SametVPN\imza\samet.p12` + `sifre.txt` (gitignore'da) | **Kaybolursa telefondaki uygulama güncellenemez**, kaldırıp yeniden kurmak gerekir. Asla commitleme. |
| `KS_B64` | GitHub repo secret | p12'nin base64'ü; CI imzalama için kullanır |
| `KS_PASS` | GitHub repo secret | anahtar şifresi |
| `NTFY_TOPIC` | GitHub repo secret | telefon bildirim konusu. Aynı konu PC'de `C:\SametVault\tools\ntfy-topic.txt` |
| GitHub | `gh` CLI kullanıcının PC'sinde oturum açık | repo: `TurkishAirForce/samet-vpn` (public) |

Telefona bildirim gönderme: `POST https://ntfy.sh/<NTFY_TOPIC>` (başlık için `Title`, tıklama için `Click` header).

CI yeniden imzalama için yerel anahtara gerek duymaz; tag atmak yeterli.

## 4. Mimari

### Android (`app/src/main/java/com/samet/vpn/`)
- `Data.kt`: Profil modeli, `Prefs` (profiller, mod, otomatik bağlanma, abonelikler...), `Repo` (link/.conf ekleme, abonelik yenileme).
- `XrayConfig.kt`: vless/trojan/wireguard link ayrıştırma ve Xray JSON üretimi. `buildDiscord()` sunucusuz Discord modunu kurar: DoH 1.1.1.1 ve freedom `fragment {packets:"tlshello"}`.
- `SametVpnService.kt`: VpnService. Discord modunda yalnız Discord paketleri tünele girer. İstatistik ve çıkış IP'si `Trace` üzerinden alınır.
- `Warp.kt`: Cloudflare WARP kaydı (kendi X25519 uygulaması) → ücretsiz WireGuard profili.
- `Updater.kt` + `App.kt`: GitHub releases'ten kendini güncelleme (PackageInstaller), WorkManager kontrolü, ntfy, açılışta/güncellemede bağlanma.
- UI: `MainActivity.kt` (tema, dokunmaya tepki veren arka plan), `Home.kt` (bağlan, hız, konum kartı; başlığa 7 dokunuş = UFO + konfeti), `Globe.kt` (küre, konum iğnesi, kuyruklu yıldız/UFO sürprizleri), `Screens.kt` (konumlar, ekleme, ayarlar), `Splash.kt`.

### Windows (`pc/src/`)
- `config.js`: sing-box config üretici.
  - `buildBypassConfig({all})`: **sunucusuz engel aşıcı**. DoH + `tls_record_fragment` + QUIC reddi kullanır, trafik doğrudan gider.
    - `all:false` = yalnız Discord (Discord modu).
    - `all:true` = bütün siteler.
  - `buildConfig({mode:'full'})`: Seçili sunucu (WARP/WireGuard/vless/trojan) üzerinden tam tünel.
- `main.js`: Electron ana süreç.
  - `connect()`:
    - Discord modu doğrudan TUN ile başlar.
    - Tam modda önce sunucu **TUN olmadan** yerel bir proxy portunda sınanır (`probeServer`). Çalışırsa tam tünel kurulur; çalışmazsa otomatik olarak "Engel aşıcı" (`all:true`) başlar ve Windows bildirimi gösterilir.
  - Diğer işler: ping ölçümü (1.1.1.1:443 TCP), 3 saatte bir güncelleme kontrolü + bildirim, kaldırma (`Uninstall SametVPN.exe`), log yazma.
  - **Log dosyası:** `%APPDATA%\SametVPN\sametvpn.log`. Sorun bildirilince ilk buraya bak. `run.json` o an çalışan config'tir.
- `ui/`: `index.html`, `style.css`, `app.js` (Electron dışında tarayıcıda açılırsa sahte backend ile çalışır, önizleme için), `globe.js` (fareyle etkileşen arka plan + küre), `flags/` (flag-icons SVG, MIT).

## 5. Kullanıcının ağı hakkında ÖNEMLİ bulgular

1. **IPv6 yok.** TUN bağdaştırıcısına IPv6 adresi verilirse Windows/tarayıcılar önce IPv6 dener ve hiçbir site açılmaz. Bu, v1.12.0'a kadar "Google bile açılmıyor" şikâyetinin sebebiydi.
   - Çözüm: TUN yalnız IPv4, DNS `strategy: ipv4_only`.
   - Bağdaştırıcı adı `SametVPN Tunnel` (eski adda Windows'un hatırladığı bayat IPv6 DNS vardı).
2. **WARP (Cloudflare WireGuard) bu ağda veri geçirmiyor.** El sıkışma oluyor ama veri düşüyor. Tüm portlar, MTU'lar ve uç noktalar denendi, hem sing-box hem Xray ile. Bu yüzden tam mod bu ağda otomatik olarak sunucusuz engel aşıcıya düşüyor.
3. **Discord Türkiye'de DNS + SNI ile engelli.**
   - DoH + TLS ClientHello bölme bu engeli aşıyor.
   - sing-box'ta `tls_fragment` çalışmadı, `tls_record_fragment` çalıştı.
   - Tarayıcılar QUIC (UDP 443) kullandığı için QUIC reddediliyor; tarayıcı TCP/TLS'e düşüyor.
4. Kullanıcı CGNAT arkasında, PC'de dışarıdan erişilen sunucu barındırılamaz. Gerçek ülke sunucuları için VPS gerekir (Oracle ücretsiz kayıt başarısız oldu, kullanıcı para ödemek istemiyor).
5. Sunucu kurulumu betiği hazır: `server/kurulum.sh` (Ubuntu, Xray Reality, BBR, oto-güncelleme). Henüz kullanılmadı.

## 6. Test

### PC, gerçek TUN ile (en güvenilir test)
```powershell
node tools/make-test-config.js discord C:\temp\t.json     # veya: bypass
powershell -File tools\test-tun.ps1 -SingBox <sing-box.exe yolu> -Config C:\temp\t.json -Seconds 90
# UAC penceresine kullanıcı "Evet" der; 90 sn içinde başka bir kabukta:
curl.exe -s -m 12 https://discord.com/app -o NUL -w "%{http_code} %{time_total}s"
curl.exe -s -m 12 "https://www.google.com/search?q=test" -o NUL -w "%{http_code}"
```
sing-box 1.14.7 windows-amd64: https://github.com/SagerNet/sing-box/releases/tag/v1.14.7

v1.12.0 bu yöntemle doğrulandı: Discord, Google araması, YouTube, X, Instagram, Wikipedia ve GitHub açıldı, hız 3,8 MB/s, ping 43 ms.

### PC, yönetici izni olmadan
`node tools/make-test-config.js bypass t.json proxy` → `sing-box run -c t.json` → `curl -x http://127.0.0.1:50191 https://discord.com`

### PC arayüzü
`pc/src/ui/` klasörünü herhangi bir statik sunucuyla aç (svg MIME türü olmalı). Sahte backend devreye girer.

### Android
Gerçek cihazda kullanıcı test ediyor (ekran görüntüsü gönderiyor). Yeni arayüz (küre iğnesi, UFO, yeni hız göstergesi) gerçek cihazda görülmedi.

## 7. Açık işler / bilinen eksikler

- [ ] Android'de de IPv6 konusu kontrol edilmeli. Android tam modda WARP aynı ağda (evde Wi-Fi) aynı şekilde çalışmayabilir; Android'e de "sunucu sınama → sunucusuz engel aşıcıya düşme" eklenmeli.
- [ ] Android hız bölümü: kullanıcıya 18 tasarım örneği gösterildi, seçim yapmadı. PC'de "hiper uzay" (#13) tasarımı uygulandı; beğenirse Android'e de taşınabilir.
- [ ] Discord **sesli** kanalları gerçek kurulumda test edilmedi.
- [ ] Ülke listesi: yalnız gerçek sunucusu (.conf / link) olan ülkeler seçilebilir. Ücretsiz WireGuard .conf kaynağı olarak Proton Free önerildi (kullanıcı kendi hesabından indirir).
- [ ] PC sürümünde Android'deki bazı özellikler yok: QR ile ekleme, abonelik, uygulama hariç tutma, kill switch.
- [ ] Kullanıcı PC sürümünü "çok kötü" bulmuştu. v1.12.0 sonrası geri bildirimi henüz gelmedi.

## 8. Tasarım tercihleri (kullanıcının seçimleri)

- **Logo:** İlk logo, yani gradyan kalkan + onay işareti (`docs/logo.svg`, `app/src/main/res/drawable/ic_fg.xml`). Başka logolar denendi, geri dönüldü.
- **Açılış animasyonu:** v1.3.1'deki "yıldızlar toplanıp küre olur" animasyonu. Kullanıcı bunu seviyor, değiştirme.
- **Genel tarz:** Bol, akıcı animasyon. Renk paleti: Mint `#34F5B5`, Cyan `#22D3EE`, Violet `#8B5CF6`, Pink `#F472B6`, Amber `#FFB547`, arka plan `#04050D`.
- **Davranış:** Kullanıcı sonucu görmek ister. "Yaptım" deme; gerçek ortamda test et ve kanıt göster.
