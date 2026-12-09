# Boyama Kitabım — Eksikler ve Geliştirme Listesi

> `sila` branch'i için çalışma notu. Kod `main` @ `a871c2b` (1.9.0) üzerinden incelendi.
> İşaretler: 🔴 önce yapılmalı · 🟠 önemli · 🟢 iyileştirme

## 1. Ürün / kullanım eksikleri (koddan görülen)

| # | Eksik | Nerede | Öncelik |
|---|---|---|---|
| U1 | **Aynı anda tek boyama.** Fotoğraf için tek taslak (`active_painting` prefs), şablon için tek oturum var (`TemplateSessions.open` → `check(active.value == null)`). Çocuk iki sayfayı yarım bırakıp geçiş yapamıyor. | `ui/BookViewModel.kt`, `templates/TemplateCatalog.kt` | 🔴 |
| U2 | **Uygulama içinde "Çalışmalarım" galerisi yok.** "Bitti" sonrası boyama dosyaları siliniyor (`PaintingViewModel.finish` → `deleteRecursively`). Kaydedilen PNG yalnızca telefon galerisinde; tekrar açıp boyamaya devam edilemiyor. | `painting/PaintingViewModel.kt` | 🔴 |
| U3 | **Paylaş düğmesi yok.** Sadece "Galeriye kaydet" ve "Kaydetmeden çık" var. | `ui/FinishScreen.kt` | 🟠 |
| U4 | **Renk seçimi sabit 38 renk.** Özel renk / son kullanılan renkler / desen-simli dolgu yok. | `ui/ColoringScreen.kt` (`palette`) | 🟢 |
| U5 | **Tek dil (Türkçe).** `values-en` vb. yok; metinler sabit `values/strings.xml`. | `res/values` | 🟢 |
| U6 | **Şablonlarda ilerleme bilgisi yok.** Hangi sayfanın boyandığı / tamamlandığı görünmüyor; favori yok. | `ui/TemplateLibraryScreen.kt` | 🟢 |
| U7 | **Ebeveyn kapısı yok.** Ayarlar/silme/kaydetme gibi işlemler çocuk tarafından doğrudan yapılabiliyor; yalnızca ilk açılışta onay ekranı var. | `ui/ConsentGate.kt` | 🟢 |

### 1.1 Emülatörde denenenler (Android 17, Pixel 7, offlineDebug arm64)

| # | Gözlem | Öncelik |
|---|---|---|
| K1 | **Geri = silme.** Boyama ekranında geri okuna basınca tek seçenek "Boyaman silinecek, emin misin? → Boyamayı sil". "Sonra devam et" yok. (U1/U2 ile aynı kök neden.) | 🔴 |
| K2 | **Kaydettikten sonra en başa dönüyor.** "Galeriye kaydet" sonrası seçilen kategoriye değil kamera ekranına gidiyor; çocuk her yeni sayfa için Hazır boyamalar → kategori → sayfa yolunu baştan yürüyor. | 🟠 |
| K3 | **Açılış ekranı doğrudan kamera.** Onaydan hemen sonra, açıklama olmadan kamera izni isteniyor; 4–8 yaş için ana menü yok, "Hazır boyamalar" köşede küçük bir düğme. Play politikası da izinlerin kullanım anında, gerekçesiyle istenmesini bekliyor. | 🟠 |
| K4 | **Bitiş anı sade.** Kutlama/ödül (ses, animasyon) yok; Paylaş yok (U3). | 🟢 |
| K5 | **Fotoğraf dönüşüm kalitesi.** Astronot portresinde yüz tanınır ama gövde tek büyük leke; kıyafet ayrıntıları kayboluyor. "Az / Orta / Çok" detay bu fotoğrafta görsel olarak aynı sonucu verdi. Süre ~6 sn (emülatör, M5). | 🟠 |
| K6 | **Geliştirici özellikleri çocuğa açık.** "Sürümleri karşılaştır" (1.7.2 ↔ 1.7.10), başlığa uzun basınca ara aşamalar, "Çizgi film oranı" anahtarı son kullanıcı ekranında. Release'te debug bayrağı arkasına alınmalı. | 🟠 |
| K7 | Şablon ızgarasında başlık iki satıra taşınca ("Pamuk kuyruklu tavşan") kart yükseklikleri kayıyor. | 🟢 |
| K8 | Fotoğraf önizleme ekranında kameraya dönüş düğmesi yok (yalnızca sistem geri hareketi). → Motor v2'de bu ekran kalkıyor. | 🟢 |
| K9 | **Sonuç ekranı çocuğa karar sorduruyor** (Sıla'nın geri bildirimi). "Boyama sayfan hazır" ekranında Detay (Az / Orta / Çok) kaydırıcısı, "Çizgi film oranı" anahtarı ve "Sürümleri karşılaştır" düğmesi var. 4–8 yaşındaki bir çocuk bunları anlayamaz. Ayarı uygulama kendisi seçmeli; çocuğa yalnızca "Boya" ve "Tekrar çek" kalmalı. | 🔴 |
| K10 | **Yarım fotoğraf boyaması sistem önbelleği temizleyince kayboluyor** (test raporu N8). Telefonun yeri azaldığında Android `cacheDir`'i siler. `pm trim-caches` ile yeniden üretildi: boyama silindi, açılışta "Fotoğrafa artık erişilemiyor" çıktı. Bölüm 2.1'deki riskin kanıtı; çözümü Play belgesi Faz 2'deki kalıcı çalışma deposu. | 🔴 |
| K11 | **Çok küçük fotoğrafta yanlış mesaj** (test raporu N4). 30×36 px fotoğrafta "Gelen çizim açılamadı. Yeni bir çizim almak için tekrar dene." çıkıyor. Bu, sunucu döneminden kalan bir metin (`INVALID_IMAGE` → `conversion_image`). "Tekrar dene" her seferinde aynı hatayı veriyor. | 🟠 |
| K12 | **Hata ekranlarında anlamsız "Tekrar dene"** (test raporu N1–N4). "Kişi seçilemedi" ve "küçük fotoğraf" hatalarında aynı fotoğrafı yeniden denemek aynı sonucu verir; çocuğa tek doğru seçenek "Başka fotoğraf" olmalı. Mesajlar da okuma bilmeyen çocuk için uzun. | 🟢 |
| K13 | **Karanlık fotoğraf uyarısız kötü sayfa veriyor** (test raporu N6). Çok karanlık portrede "Boyama sayfan hazır" deniyor ama çizim neredeyse boş bir çan şekli. Motor v2'nin kalite kontrolleri (her yüz çizili mi) bunu yakalamalı ve çocuğa "daha aydınlık yerde çek" demeli. | 🟠 |
| K14 | **Onayda "Şimdi değil" bütün uygulamayı kapatıyor** (test raporu N11). Fotoğraf kullanmayan hazır boyamalara da girilemiyor. Play belgesi Faz 2'de onay yalnızca fotoğraf yoluna taşınıyor. | 🟠 |
| K15 | **Cihaz testi `StudioDeviceTest.allStagesAndDetailLevelsAreProducedOffline` `main`'de kırmızı** (test raporu, cihaz testleri). Test, "Az" ve "Çok" detay sayfalarının farklı olmasını bekliyor; en az bir portrede ikisi bayt bayt aynı çıkıyor. K5'teki "detay seviyeleri aynı görünüyor" gözleminin otomatik kanıtı. Detay seçimi Motor v2'de kalkacağı için bu test de onunla birlikte kalkar. | 🟢 |
| ✅ | Dolgu hızlı ve isabetli; sistem fotoğraf seçici yalnızca seçilen fotoğrafa izin veriyor; galeriye PNG kaydı çalışıyor. | — |

## 2. Mimari eksikler

### 2.1 Katmanlama ve durum yönetimi
- 🔴 **Kalıcı veri katmanı yok.** Durum `SharedPreferences` + önbellek klasöründeki dosya adları + `SavedStateHandle` arasında dağınık (`active_painting`, `template_painting`, `photo_consent`). Birden çok boyama (U1/U2) için Room tabanlı bir `Artwork` tablosu + depo (repository) katmanı gerekiyor.
- 🔴 **Fotoğraf boyamaları `cacheDir` içinde.** `BookViewModel` → `File(cacheDir, "camera")`. Android depolama azaldığında önbelleği silebilir; yarım boyama kaybolur. Kalıcı işler `filesDir`'e taşınmalı (şablonlar zaten `filesDir`'de).
- 🟠 **Navigasyon string rotalar + elle yeniden kurulan back stack.** `BookNavHost` açılışta taslağa göre ekranları tek tek `navigate` ediyor; kırılgan. Navigation 2.8+ tip güvenli rotalar (`@Serializable`) ve tek bir "oturum durumu" kaynağı kullanılmalı.
- 🟠 **ViewModel'ler arası sıkı bağ.** `BookNavHost`, `PaintingViewModel.exit` olayını izleyip `BookViewModel`'i ve şablon oturumunu yönetiyor; tek seferlik olaylar state içinde tutulup `consumeExit()` ile sıfırlanıyor.
- 🟢 **Bağımlılık enjeksiyonu yok.** `ConversionViewModel` lambda fabrika ile, `TemplateSessions` doğrudan `BookViewModel` içinde oluşturuluyor. Test edilebilirlik için Hilt/Koin veya basit bir `AppContainer`.

### 2.2 Boyama motoru (painting/)
- 🟠 **Her dokunuşta tam sayfa PNG yazılıyor.** `PaintDocument.edit` her dolgu/fırçada 1152×1536 bitmap kopyalayıp PNG kodluyor; UI bu sırada `busy`. Düşük cihazlarda dokunuş başına gecikme. Geri alma geçmişi değişen bölge (dirty rect) veya işlem listesi olarak tutulabilir; diske yazma arka planda toplu yapılabilir.
- 🟠 **`PaintViewport` yazılım katmanında çiziyor** (`setLayerType(LAYER_TYPE_SOFTWARE)`). Yakınlaştırınca büyük bitmap her karede CPU'da ölçekleniyor. Compose `Canvas` + donanım hızlandırma veya döşemeli (tiled) çizim düşünülmeli.
- 🟢 Kod stili tutarsız: bazı dosyalar sıkıştırılmış tek satırlar (`PaintDocument`, `PaintViewport`, `ColoringScreen` kısmen). Okunabilirlik ve diff kalitesi için ktlint/spotless.

### 2.3 Dönüştürme motoru (offline/)
Akış: `createCartoonConverter` → tekil `PhoneConverter` (Mutex + `Dispatchers.Default`, modeller tembel yüklenir) → `PhoneDrawingEngine.drawVector`: kişi bölütleme (LiteRT) → `PortraitLayout` → YuNet + 478 yüz noktası → ONNX renk modeli → ONNX kontur modeli → isteğe bağlı `CloseUpFace` (iki ONNX modeli ikinci kez) → `VectorColoringPage.render` (~20 ara görsel × 3 detay seviyesi PNG).

- 🔴 **Native bellek sızıntıları.** `PhoneDrawingEngine.close()` (`PhoneDrawingEngine.kt:287`) `FaceDetectorYN`'i bırakmıyor; uygulama arka plana her gittiğinde modeller boşaltılıp yeniden yükleniyor → her seferinde bir dedektör sızıyor. `loadModels` içinde `ColorModel` hata verirse `faces` da sızıyor (`ConfiguredConverter.kt:82-99`). `CameraGuideDetector` `close()`'u hiç uygulamıyor.
- 🟠 **İptal edilemeyen uzun işler.** İptal yalnızca ~8 noktada kontrol ediliyor; ONNX çalıştırmaları ve `CloseUpFace` kesilemiyor. 60 sn zaman aşımı dolsa da native iş Mutex'i tutmaya devam ediyor, "Tekrar dene" bunun arkasında bekliyor (çıkarım).
- 🟠 **Hata eşleme eksik** (`ConfiguredConverter.kt:46-54`): model dosyası IOException'ı, `IllegalArgumentException`, `OutOfMemoryError` kullanıcıya anlamlı bir `ConversionProblem` olarak dönmüyor.
- 🟠 **~1.900 satır ölü kod.** `drawLegacy` (`PhoneDrawingEngine.kt:22-126`) hiç çağrılmıyor; yalnızca onun kullandığı `InkCleanup.kt`, `CharacterFace.kt`, `PhotoStrokes.kt`, `PortraitProportions.kt` de ölü. `VectorColoringPage` hep `fitToPhoto=true` ile kuruluyor → `!fitToPhoto` dalları (ör. `PortraitExpression`, `hairLocks()`) ölü; `PortraitExpression` sadece kendi testiyle yaşıyor.
- 🟢 **LiteRT her çıkarımda yeni Interpreter + GpuDelegate oluşturuyor** (`StudioModels.kt:31-45`, `PortraitModels.kt:35`) → her çağrıda ek süre (çıkarım).
- 🟢 **Dosya işaretleriyle haberleşme.** Motor sonuçları `"no-face"`, `"no-beard"`, `"no-hair-locks"` gibi boş dosyalarla bildiriyor; ana modül bunları 5 yerde string adıyla okuyor. Tipli bir sonuç nesnesi (`DrawingResult`) olmalı.
- 🟢 **Bakım zorluğu.** 150+ satırlık fonksiyonlar (`VectorColoringPage.render`, `PortraitLayout.frame`, `PortraitRegions.facialHair`, `PortraitLikeness.mouth`), yüzlerce isimsiz sayı (landmark indeksleri, kalem/epsilon tabloları), birebir kopyalanmış landmark tabloları ve iki ayrı `roundCutEdge`.
- 🟢 Motor doğrudan OpenCV/ONNX tiplerine bağlı; saf Kotlin kısımları (CPU çekirdek ayrıştırma, spline/sadeleştirme matematiği, maske mantığı) JVM testine alınabilir.

### 2.4 Derleme, sürüm ve dağıtım
- 🔴 **Gerçek release imzası yok.** Release paketleri `personalReleaseTest` ile **debug anahtarıyla** imzalanıyor (`app/build.gradle.kts:46`, `phone-server/build.gradle.kts:23`). Play Store'a çıkılamaz; güncellemelerde imza sürekliliği riskli.
- 🟠 **R8/küçültme kapalı.** `isMinifyEnabled` yok → APK büyük (modeller ~41 MB + OpenCV + ONNX Runtime + LiteRT). Ölçüm: yalnızca arm64 için `offlineDebug` APK **130 MB**, `demoDebug` 17 MB. Play için AAB + ABI bölme + R8 şart.
- 🟠 **Modeller düz git'te** (~41 MB, Git LFS yok). Her model güncellemesi repo boyutunu kalıcı büyütür. LFS veya ilk açılışta indirme / Play Asset Delivery.
- 🟠 **CI yok** (`.github/workflows` yok). Birim testleri, lint ve derleme her push'ta çalışmıyor.
- 🟢 **Sürüm kataloğu yok** (`gradle/libs.versions.toml`); sürümler `build.gradle.kts` içinde sabit.
- 🟢 Belgeler Windows/PowerShell odaklı; macOS/Linux için `./gradlew` komutları yok.

### 2.5 Ölü / arşiv kod
- 🟠 **`live` flavor tanımlı değil** ama `app/src/live/` duruyor; sadece JVM testlerine ekleniyor. `server/` (Windows Python sunucusu) README'de "önceki sürüm". Bunlara ait string'ler (`lan_permission_*`, `allow_lan`, `consent_local`, `consent_server`, `conversion_lan`) ana `strings.xml`'de. Arşiv branch'ine/etiketine taşınıp ana koddan çıkarılabilir.

- 🟢 `live/ConfiguredConverter.kt` hiçbir Gradle dosyasında tanımlı olmayan `BuildConfig.LOCAL_SERVER`, `SERVER_CA`, `CARTOON_SERVER_URL`, `SERVER_LAN_IP` alanlarını kullanıyor → derlenemez durumda. `ConversionProblem` içindeki `OFFLINE`, `CONNECTION`, `BUSY`, `SERVER`, `CONFIGURATION` yalnızca bu yol için var.
- ⚠️ `server/` silinmeden önce `server/tests/fixtures/*.jpg` başka yere taşınmalı: cihaz testleri bu klasörü asset olarak kullanıyor (`app/build.gradle.kts:42`). Silmeden önce `a871c2b`'ye etiket atılmalı.

### 2.6 Telefon sunucusu (phone-server/)
- 🟠 **Gereksiz HTTP katmanı.** `PageProvider` ve `PageServer` aynı süreçte; token süreçten hiç çıkmıyor. Provider sayfa dosyasını doğrudan açabilir — NanoHTTPD bağımlılığı tamamen kalkar.
- 🟠 **NanoHTTPD 2.3.1** (2016) bakımı durmuş bir kütüphane (çıkarım).
- 🟠 **Sunucu hiç durdurulmuyor** (`PhoneHost`'ta `stop()` yok); her ViewModel işlemi yeniden başlatıyor. Hatalar log'suz yutuluyor (`ServerActivity.kt:107`).
- 🟠 **İzin sırası riski (cihazda doğrulanmalı).** İmza seviyesinde izni yalnızca sunucu APK'sı tanımlıyor; ana uygulama sadece istiyor. Ana uygulama önce kurulursa izin verilmemiş olabilir → ana uygulamaya da aynı `<permission>` tanımı eklenmeli.
- 🟢 `/health` token istemiyor; cihazdaki başka uygulamalar sunucunun varlığını görebilir (düşük risk).
- ✅ İyi tarafı: `PageStore` boyut sınırı, yalnızca PNG/JPEG/WebP, EXIF döndürme; paylaşım akışı kullanıcı onaylı ve sadece `content:` URI kabul ediyor. Ana uygulama da imza eşleşmesini kontrol ediyor.

### 2.7 Önerilen sıra
1. Native sızıntılar + hata eşleme (küçük, güvenli düzeltmeler).
2. Fotoğraf boyamalarını `filesDir`'e taşıma + Room ile `Artwork` deposu → **çoklu boyama ve "Çalışmalarım"** (U1, U2).
3. Paylaş düğmesi (U3).
4. Ölü kodu temizleme (`drawLegacy` ağacı, `live/`, `server/` → etiket + arşiv).
5. CI (GitHub Actions: `testDemoDebugUnitTest`, `testOfflineDebugUnitTest`, lint) + gerçek release imzası + R8.
6. Boyama performansı (artımlı geri alma, donanım çizimi).

## 3. Test durumu
- JVM testleri: `PaintDocument`, `PaintPixels`, `PaintRegions`, `PhotoProcessor`, dönüşüm ViewModel'i.
- Compose + Robolectric akış testleri (`testDemo/BookNavigationTest.kt`): şablon açma/geri yükleme, geri tuşu, kaydetmeden çıkma, hatalı sayfa, başarısız çekim — yalnızca **demo** flavor'da.
- Cihaz testleri (`androidTestOffline`) portre kabulü, şablon sayfaları vb. — fiziksel cihaz/emülatör gerektiriyor, CI'da çalışmıyor.
- Eksik: boyama ekranı etkileşim testleri (dolgu/fırça/geri al), çoklu boyama senaryoları (U1/U2 yapılınca), CI'da otomatik çalıştırma.
