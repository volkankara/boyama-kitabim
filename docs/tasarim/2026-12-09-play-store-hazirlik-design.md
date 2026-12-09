# Boyama Kitabım 2.0 — Play Store'a hazırlık tasarımı

- **Tarih:** 2026-12-09
- **Branch:** `sila` (temel: `main` @ `a871c2b`, sürüm 1.9.0)
- **Durum:** Taslak, onay bekliyor
- **İlgili:** [docs/EKSIKLER.md](../EKSIKLER.md) — bu belgedeki kodlar (U1, K3, …) oradaki maddelere karşılık gelir.

## 1. Amaç ve neden

Uygulama Google Play'de **ücretsiz** yayınlanacak. **Reklam ve uygulama içi satın alma olmayacak.** Yayın **Volkan Kara'nın geliştirici hesabından** yapılacak. 2.0 ile birlikte **tek dağıtım kanalı Play** olacak; GitHub APK yayınları 1.9.0'da durur (Sila, 2026-12-09). Hedef kitle 4–8 yaş, bu yüzden Play'in Families (aile) politikası geçerli.

Sila, geliştirmelerin profesyonel ve yayına hazır bir standartta yapılmasını istiyor: test edilmiş, otomatik kontrolden geçen, küçük ve incelenebilir değişiklikler.

Şu an uygulama GitHub üzerinden, kişisel sertifikayla imzalı APK olarak dağıtılıyor. Mağazaya çıkmayı engelleyen veya bir çocuğun deneyimini bozan eksikler var:

- Tek boyama sınırı ve geri tuşunun boyamayı silmesi (U1, U2, K1)
- Geliştirici ekranlarının açık olması (K6)
- Yedeklemenin açık olması: çocuk fotoğrafları buluta gidebilir (bölüm 6.4)
- Debug anahtarıyla imzalanan release, R8 kapalı, CI yok (EKSIKLER 2.4)

## 2. Hedefler

1. **Birden çok çalışma.** Çocuk istediği kadar sayfayı yarım bırakıp sonra devam edebilir. Geri tuşu çalışmayı silmez, kaydeder. Uygulama içinde **"Çalışmalarım"** bölümü olur (U1, U2, K1).
2. **Çocuğa uygun giriş.** Açılış ekranı kamera değil, büyük düğmeli bir ana sayfa olur. Kamera izni yalnızca fotoğraf yolu seçildiğinde istenir (K3).
3. **Mağaza uyumu.**
   - Hiçbir veri cihazdan çıkmaz: internet izni yok, bulut yedeği kapalı.
   - Geliştirici özellikleri release'te gizlidir.
   - Dış paylaşım ebeveyn kapısının arkasındadır.
4. **Yayın altyapısı.**
   - AAB (Android App Bundle) üretilir, R8 açık.
   - Release imzası Volkan'ın upload anahtarıyla, depoya girmeden yapılır.
   - Her PR'da CI testleri ve lint çalışır.
5. **Kararlılık.** Bilinen native bellek sızıntıları kapanır. Dönüştürme hataları kullanıcıya anlamlı mesajla döner. Ölü kod temizlenir.

## 3. Hedef dışı (bu sürümde yapılmayacaklar)

- Çok dilli destek: ilk sürüm yalnızca Türkçe.
- Boyama performansı: artımlı geri alma, donanım hızlandırmalı çizim. Önce gerçek düşük seviye bir cihazda ölçülecek.
- ~~Dönüştürme kalitesinin iyileştirilmesi (K5) ve AnimeGANv3'ün değiştirilmesi.~~ **9 Aralık'ta kapsama alındı:** ayrı belge [Çizim motoru v2](2026-12-09-cizim-motoru-v2-design.md), Faz 0'dan hemen sonra yapılır.
- Modüllere bölme, Git LFS'e geçiş, Play Asset Delivery.
- Telefon sunucusu (`phone-server/` modülü) mağazaya çıkmaz ve bu çalışmada değiştirilmez. Ana uygulamadaki **bağlantısı ise kaldırılır** (Faz 1). Play sürümü Google'ın anahtarıyla imzalanacağı için iki uygulamanın aynı imzayı taşıma şartı zaten sağlanamaz.
- GitHub APK yayınları ve 1.9 → 2.0 veri taşıma.
- Emülatörlü cihaz testlerinin CI'da çalıştırılması.

## 4. Kesinlikle istenmeyenler

Teknik olarak çalışsa bile aşağıdakiler başarısızlık sayılır:

- Cihazdan veri çıkaran **her şey**: analitik, çökme raporu SDK'sı, reklam SDK'sı, `INTERNET` izni.
- Bir çocuğun yarım boyamasının uyarısız kaybolması (güncelleme dahil).
- Volkan'ın inceleyemeyeceği kadar büyük, "her şeyi bir anda" değiştiren PR'lar.
- Fotoğraftan dönüşüm kalitesinin bugünkü sürüme göre gerilemesi. Mevcut cihaz kabul testleri yeşil kalmalı.

## 5. Yaklaşımlar

| | Yaklaşım | Artısı | Eksisi |
|---|---|---|---|
| **A** ✅ | **Adım adım sağlamlaştırma.** Mevcut tek `:app` modülü korunur; her faz ayrı, testli değişiklik setidir. | Uygulama her adımda çalışır; 59 birim testi + cihaz testleri korur; Volkan küçük parçaları inceler. | Eski kod stili bir süre yer yer kalır. |
| B | Modüllere bölme (`:core:*`, `:feature:*`, `:engine`). | Net sınırlar, hızlı derleme. | Başta büyük taşıma; başkasının reposunda inceleme zor; fayda büyük ekiplerde. |
| C | Baştan yazma. | — | İnce ayarlı dönüşüm motorunu ve testleri çöpe atar. |

**Seçilen: A** (Sila, 2026-12-09). 6.000 satırlık dönüşüm motoru gerekirse ileride ayrı modüle alınabilir; bu sürümün kapsamında değil.

## 6. Tasarım

### 6.1 Fazlar

**Branch düzeni:**
- `sila`, Sila'nın birleştirme branch'idir.
- Her faz `sila`'dan açılan kısa ömürlü bir branch'te yapılır (ör. `sila/faz-1-kararlilik`). PR'ı `sila`'ya açılır; orada CI ve inceleme yapılır.
- Faz `sila`'ya girince `sila → main` PR'ı açılır veya güncellenir ve Volkan'dan inceleme istenir.
- Volkan birleştirmeden sonraki faza geçilebilir. Bu durumda `sila → main` PR'ı faz başına ayrı birleştirme commit'leri içerir ve açıklaması fazları ayrı ayrı listeler. Böylece Volkan fazları tek tek inceleyebilir; PR tek parça bir dev değişikliğe dönüşmez.

Fazlar sırayla yapılır, çünkü her biri bir öncekinin üzerine kurulur. Sıra: Faz 0 → Motor v2 → Faz 1 → Faz 2 → Faz 3 → Faz 4.

| Faz | İçerik | Kapanan maddeler |
|---|---|---|
| **0. Temel** | GitHub Actions CI; `EKSIKLER.md` ve bu belge commit'lenir. | 2.4 (CI) |
| **Motor v2** | Yeni çizim motoru, sade sonuç ekranı, çok yüzlü kamera kılavuzu; eski motor ve AnimeGAN silinir. Ayrıntı: [Çizim motoru v2](2026-12-09-cizim-motoru-v2-design.md). | K5, K9, K6'nın sonuç ekranı kısmı, 2.3'ün motor kısmı |
| **1. Kararlılık + temizlik** | Native sızıntılar, hata eşleme, ölü kod, telefon sunucusu bağlantısının kaldırılması. | 2.3, 2.5, 2.6 |
| **2. Çalışmalar** | Kalıcı çalışma deposu, ana sayfa, Çalışmalarım, geri = kaydet, şablon rozetleri. | U1, U2, U6, K1, K2, K3 |
| **3. Mağaza uyumu** | Yedek kapatma, debug özelliklerini gizleme, paylaş + ebeveyn kapısı, küçük UI düzeltmeleri. | U3, K6, K7, K8, 6.4 |
| **4. Yayın derlemesi** | R8, AAB, release imzası, sürüm 2.0.0. | 2.4 |

### 6.2 Faz 0 — CI

`.github/workflows/android.yml`:

- **Ne zaman çalışır:** `main` ve `sila`'ya yapılan push'larda ve PR'larda.
- **Ortam:** JDK 17 + Gradle önbelleği.
- **Çalıştırılanlar:**
  - `:app:testOfflineDebugUnitTest`
  - `:app:testDemoDebugUnitTest`
  - `:phone-server:testDebugUnitTest`
  - `:app:lintOfflineRelease`
- Faz 4'ten sonra buna `:app:bundleOfflineRelease` (imzasız) ve paket boyutu raporu eklenir.
- **Cihaz testleri** (`androidTestOffline`) CI'da çalışmaz. Her `sila → main` PR'ından önce yerelde emülatörde (Boyama_API37) çalıştırılır; sonuç PR açıklamasına yazılır.

### 6.3 Faz 1 — Kararlılık ve temizlik

> **9 Aralık notu:** Motor v2 eski motoru sildiği için aşağıdaki eski motor maddeleri (`PhoneDrawingEngine.close()`, `drawLegacy` ve bağlı dosyalar, `fitToPhoto=false` dalları, `PortraitModels.parts`) orada kendiliğinden kapanır; Faz 1'de yalnızca kalanlar yapılır. Cihaz testi fotoğrafları da Motor v2'de `app/src/androidTestOffline/assets/portraits/` altına taşınır.

**Native sızıntılar:**
- `PhoneDrawingEngine.close()` → `FaceDetectorYN` da serbest bırakılır.
- `ConfiguredConverter.loadModels`: `faces` try bloğunun içine alınır, hata durumunda kapatılır.
- `CameraGuideDetector` → `close()` uygulanır.

**Hata eşleme** (`ConfiguredConverter.kt:46-54`):

| Hata | Eşlendiği değer |
|---|---|
| Model dosyası `IOException` | `ConversionProblem.DEVICE` |
| `IllegalArgumentException` | `INVALID_IMAGE` |
| `OutOfMemoryError` | `DEVICE` |

Her eşleme için JVM veya cihaz testi yazılır.

**Ölü kodun silinmesi:**
- `drawLegacy` ve yalnızca onun kullandığı dosyalar: `InkCleanup.kt`, `CharacterFace.kt`, `PhotoStrokes.kt`, `PortraitProportions.kt`, `PortraitModels.parts`.
- `VectorColoringPage` içindeki `fitToPhoto=false` dalları: `PortraitExpression` ve testi, `hairLocks()`, ilgili `drawFace` dalı.
- `app/src/live/` ve ona bağlı JVM testleri (`ConversionTest.kt:104-131`).
- Kullanılmayan `ConversionProblem` değerleri (`OFFLINE`, `CONNECTION`, `BUSY`, `SERVER`, `CONFIGURATION`) ve string'leri.
- Ana uygulamadaki telefon sunucusu bağlantısı:
  - `READ_PAGE` izni ve `<queries>` içindeki provider kaydı (`app/src/main/AndroidManifest.xml`)
  - `templates/PhonePage.kt`
  - Kütüphane ekranındaki "Sunucudaki çizimi boya" düğmesi ve `TemplateSessions`/`BookNavHost` içindeki `PhonePage.KEY` yolu
  - `phone_page*` string'leri ve `PhonePageDeviceTest`
- `server/` (Windows sunucusu) silinir. Önce:
  1. `server/tests/fixtures/*.jpg` → `app/src/androidTestOffline/assets/` altına taşınır.
  2. `app/build.gradle.kts:42` güncellenir.
  3. Volkan'dan onay alınır.
  4. Volkan `a871c2b` commit'ine `arsiv/1.9.0` etiketi atar.

**Kabul ölçütü:** Silme işlemlerinden sonra cihaz kabul testleri (`PortraitAcceptanceDeviceTest` vb.) emülatörde yeşil kalır.

### 6.4 Faz 2 — Çalışmalar (ana iş)

#### Depolama modeli

**Karar:** Room yerine dosya tabanlı bir depo kullanılacak. Neden: çalışma sayısı en fazla birkaç yüz olur, ve her çalışmanın meta verisi kendi klasöründe durursa "veritabanında kayıt var ama dosya yok" türü tutarsızlıklar hiç oluşmaz. KSP ve şema geçişi ihtiyacı da ortadan kalkar.

```
filesDir/artworks/<uuid>/
  meta.json      ← { id, kind: TEMPLATE|PHOTO, template?: "FISH",
                     status: IN_PROGRESS|DONE, createdAt, updatedAt, version: 1 }
  thumb.png      ← en fazla 384 px önizleme; boyamadan her çıkışta güncellenir
  <ad>.jpg / <ad>.page.png / <ad>.stages/ / <ad>.painting/ …
```

- Klasörün içi, kodun bugün beklediği kardeş dosya düzeniyle aynıdır (`coloringPageFile`, `stagesDirectory`, `paintingDirectory`, `selectedPaintLayers`). Böylece `PaintDocument` ve dönüşüm kodu değişmeden çalışır.
- `meta.json` geçici dosya + atomik taşıma ile yazılır. Mevcut kodda zaten kullanılan desen budur.
- Fotoğraf boyamaları artık `cacheDir` yerine `filesDir` altında durur.

#### Yeni sınıflar

- `ArtworkRepository`:
  - `artworks: StateFlow<List<Artwork>>`
  - `create(kind, template?)`, `touch(id)`, `markDone(id)`, `delete(id)`, `find(template)`
  - Açılışta klasörleri tarar. `meta.json` okunamayan klasörleri atlar ve loglar; silmez.
- Basit bir `AppContainer`. Bunun için `Application` alt sınıfı eklenir ve depoyu tutar. Hilt kullanılmaz.

#### Akışlar

- **Şablon açma:**
  - Aynı şablonun `IN_PROGRESS` bir çalışması varsa o açılır.
  - Yoksa (veya yalnızca `DONE` olanlar varsa) yeni çalışma oluşturulur.
- **Fotoğraf:** Çekim/seçim ve dönüşüm bugünkü gibi `cacheDir/camera` altında, geçici olarak yapılır. **"Bu çizimi boya"** anında yeni bir çalışma oluşturulur ve fotoğrafın kardeş dosyaları onun klasörüne taşınır. Boyamaya başlanmayan dönüşümler bugünkü gibi silinir.
  - **Karar:** Detay ve sürüm seçimi boyama başlayınca kesinleşir. (Motor v2 bu seçimleri tamamen kaldırıyor; sayfa tek.) Dönüşüm ekranı yalnızca `cacheDir/camera` üzerinde çalışmaya devam eder; çalışma klasörünü bilmesi gerekmez. Çalışmalarım'dan açılan bir fotoğraf çalışması doğrudan boyama ekranına gider.
  - Gerekçe: farklı bir detay seviyesi farklı boyama bölgeleri üretir, yani renkler zaten taşınamaz. Bugün de boyamadan geri dönmek renkleri siliyor (`PaintingViewModel.finish` → `paintingDirectory(...).deleteRecursively()`). Başka detay isteyen çocuk aynı fotoğrafla yeni bir çalışma başlatır.
  - Çalışma klasöründe boyama için gerekenler kalır: seçili sayfa, boyama katmanları (sınır, bölüm, süs) ve boyama ekranındaki örnek resim (`cartoon.png`, karakter sürümü seçildiyse onunki). Gerisi `DONE` olunca sıkıştırmada silinir.
- **Geri (boyama ekranı):** Silme onayı kalkar. Küçük resim yazılır. Şablonda kategoriye, fotoğrafta ana sayfaya dönülür. `PaintExit.BACK` bundan sonra "kaydet ve çık" anlamına gelir.
- **Bitti → Galeriye kaydet / Kaydetmeden bitir:**
  - Çalışma `DONE` olarak işaretlenir ve **silinmez**.
  - Geri alma geçmişi sıkıştırılır: yalnızca son renk katmanı kalır.
  - Fotoğraf çalışmalarında seçilmeyen ara aşama görselleri silinir.
  - Kullanıcı geldiği yere döner: şablonsa kategoriye, fotoğrafsa ana sayfaya (K2).
- **Silme:** Yalnızca Çalışmalarım'dan yapılır: uzun basma veya silme simgesi → onay.
- **Yeniden açma:** `DONE` bir çalışma açılırsa boyamaya devam edilebilir. Durumu `IN_PROGRESS`'e döner.

#### Ana sayfa (yeni başlangıç ekranı)

```
┌──────────────────────────────┐
│  Boyama Kitabım      (Hakkında)│
│ ┌──────────────────────────┐ │
│ │  📖  Hazır boyamalar      │ │  ← en büyük düğme
│ └──────────────────────────┘ │
│ ┌────────────┐┌────────────┐ │
│ │ 📷 Fotoğraf ││ 🖼 Çalışma- │ │
│ │  tan boya   ││   larım (3) │ │
│ └────────────┘└────────────┘ │
│  Devam et: [küçük resim] [..] │  ← son 1–3 yarım çalışma
└──────────────────────────────┘
```

- Kamera izni yalnızca "Fotoğraftan boya"ya dokununca, kamera ekranında istenir (K3).
- **İlk açılış onay ekranı (`ConsentGate`):** Artık tüm uygulamayı kapatmaz. Yalnızca fotoğraf yoluna girerken gösterilir: "Fotoğraftan boya"ya ilk dokunuşta, kamera izninden önce. "Şimdi değil" uygulamayı kapatmak yerine ana sayfaya döner. Hazır boyamalar ve Çalışmalarım onaysız kullanılır. Onay anahtarı (`photo_consent` / `device.v1`) aynen kalır; onaylamış kullanıcı yeniden görmez.
- **Çalışmalarım:** küçük resimli bir ızgara. Üstte iki sekme: "Devam edenler" ve "Bitenler". Sıralama son değişikliğe göre.
- **Şablon kartlarında rozet** (U6): ✏️ devam ediyor, ✅ bitti.

#### Navigasyon

- `BookNavHost` yeniden yazılır. Ana sayfa başlangıç ekranı olur. Rotalar Navigation 2.9'un tip güvenli `@Serializable` rotalarına taşınır; kotlinx-serialization eklentisi eklenir.
- Açılışta back stack'i taslağa göre elle yeniden kuran kod (`BookNavHost.kt` sonundaki `LaunchedEffect`) kalkar. Yarım işler ana sayfadan tek dokunuşla açılır.
- `active_painting` ve `template_painting` SharedPreferences anahtarları kullanılmaz hale gelir.

#### Eski sürüm kullanıcıları

Veri taşıma kodu **yazılmaz**. Play sürümü farklı imzayla geldiği için GitHub 1.9 kurulumu Play sürümüne güncellenemez; kullanıcı eski uygulamayı kaldırıp Play'den kurar. Kaybedilecek olan en fazla bir yarım boyamadır (1.9 bitmiş boyamaları zaten saklamıyor; galeriye kaydedilenler telefonun galerisinde kalır).

Bunun için README'nin "Telefonda kullanım" bölümü Play bağlantısıyla değiştirilir ve şu not eklenir: "1.9 kullanıcıları: yarım boyamanızı bitirip galeriye kaydedin, sonra eski uygulamayı kaldırıp Play'den kurun." Bu iş Faz 4'te yapılır.

`active_painting` ve `template_painting` anahtarları 2.0'da hiç okunmaz.

#### Testler

- `ArtworkRepository` için JVM testleri (Robolectric): oluşturma, tarama, bozuk meta, silme, sıkıştırma.
- `testDemo` akış testleri yeni akışa göre güncellenir:
  - Geri basınca çalışma kalır.
  - İki çalışma arasında geçiş yapılabilir.
  - "Bitti"den sonra kullanıcı kategoriye döner.
  - Çalışmalarım'dan silme çalışır.

### 6.5 Faz 3 — Mağaza uyumu

**Yedekleme:** `android:allowBackup="false"` ve `android:dataExtractionRules` eklenir (API 31+ için bulut yedeği ve cihazdan cihaza aktarım kapalı). Neden: çocuk fotoğrafları ve çizimleri cihazdan çıkmamalı.

**Geliştirici özellikleri** yalnızca `BuildConfig.DEBUG` olduğunda görünür:
- "Sürümleri karşılaştır"
- Başlığa uzun basınca açılan ara aşama ekranı

~~"Çizgi film oranı" anahtarı kalır.~~ **9 Aralık:** Sıla'nın kararıyla anahtar tamamen kalkar; sonuç ekranında çocuğa hiçbir ayar sorulmaz (K9). Bu iş Motor v2'nin ilk PR'ında yapılır.

**Paylaş (U3):**
- Bitiş ekranına ve Çalışmalarım'a eklenir.
- `FileProvider` + `ACTION_SEND` ile yapılır.
- Önce bir **ebeveyn kapısı** gösterilir: rastgele iki basamaklı toplama sorusu.
- Yeni bir izin gerekmez.

**Küçük UI düzeltmeleri:**
- K7: Şablon kartlarında başlık alanı sabit iki satır yüksekliğinde olur.
- ~~K8: Fotoğraf önizleme ekranına geri düğmesi eklenir.~~ **9 Aralık:** Bu ekran Motor v2'de tamamen kalkıyor; K8 kendiliğinden kapanır.

**Bitiş kutlaması (K4)** bu sürümde yok; hedef dışı.

### 6.6 Faz 4 — Yayın derlemesi

**R8:** `release` için `isMinifyEnabled = true` ve `isShrinkResources = true`. ONNX Runtime, LiteRT ve OpenCV JNI sınıfları için keep kuralları `app/proguard-rules.pro` dosyasına yazılır.

R8 doğrulaması:
- `-PpersonalReleaseTest=true` ile `androidTestOffline` testleri release derlemesine karşı emülatörde çalıştırılır. Bu mekanizma projede zaten var.
- Uygulama fiziksel bir telefonda bir kez elle denenir.

**AAB:** `bundleOfflineRelease`. ABI filtresi uygulanmaz; Play cihaza göre böler. Hedef: cihaz başına indirme boyutu **150 MB altı** (Play sınırı 200 MB). `bundletool get-size total` ile ölçülüp PR'a yazılır.

**İmza:**
- `signingConfigs.release` şu Gradle özelliklerinden veya ortam değişkenlerinden okunur:
  - `BOYAMA_UPLOAD_STORE_FILE`
  - `BOYAMA_UPLOAD_STORE_PASSWORD`
  - `BOYAMA_UPLOAD_KEY_ALIAS`
  - `BOYAMA_UPLOAD_KEY_PASSWORD`
- Bunlar yoksa release paketi imzasız üretilir (CI'da da böyle olur).
- Anahtar dosyası depoya **asla** girmez. Upload anahtarı Volkan'dadır; Play App Signing açılır.
- Mevcut `personalReleaseTest` yolu yalnızca yerel cihaz testi için kalır; bu yolla üretilen paket hiçbir yerde dağıtılmaz.

**README:** "Telefonda kullanım" bölümü Play bağlantısıyla değiştirilir ve 1.9 kullanıcılarına yönelik not eklenir (bkz. 6.4 Eski sürüm kullanıcıları).

**Sürüm:** `versionName = "2.0.0"`, `versionCode = 200`. Kural: `major*100 + minor*10 + patch`; tek basamaklı minor ve patch varsayılır.

## 7. Kısıtlar

- **Sürümler:** minSdk 26, targetSdk/compileSdk 37 korunur. AGP 9.2.1, Gradle 9.4.1, JDK 17.
- **Paket adı** `com.boyamakitabim.app` korunur. Volkan Play'de uygunluğunu kontrol eder.
- **Ağ:** Uygulama `INTERNET` izni almaz. Birleştirilmiş manifestte bu izin olmadığı CI'da kontrol edilir (basit bir Gradle görevi veya lint kuralı).
- **Kod stili:** Değiştirilen dosyalarda yalnızca dokunulan satırlar düzenlenir; toplu biçimlendirme yapılmaz.

## 8. Sila ve Volkan'ın yapacakları (kod dışı)

- Play Console: uygulama oluşturma, hedef kitle (4–8, Families), veri güvenliği formu ("veri toplanmıyor"), içerik derecelendirmesi.
- Gizlilik politikası sayfası. İçeriği: fotoğrafların yalnızca cihazda işlendiği ve saklandığı, çalışma silinince silindiği, hiçbir verinin toplanmadığı. Taslağı Sıla hazırlar, barındırma Volkan'da.
- Hesap yeni bir kişisel hesapsa, üretime çıkmadan önce kapalı test (güncel kural: en az 12 test kullanıcısı, 14 gün; Play Console'da doğrulanmalı).
- ~~AnimeGANv3 geliştiricisinden ücretsiz dağıtım için yazılı onay.~~ Motor v2 yayına girerse gerekmez; AnimeGAN uygulamadan çıkar.
- Mağaza görselleri: 512 px simge, öne çıkan görsel, ekran görüntüleri. Ekran görüntüleri emülatörden alınabilir.

## 9. Başarı ölçütü

- Play iç test kanalına AAB yüklenir, ön lansman raporunda çökme ve politika uyarısı yoktur.
- CI yeşildir. Cihaz kabul testleri emülatörde yeşildir.
- Elle kontrol listesi emülatörde ve bir gerçek telefonda tamamlanır: iki yarım çalışma arasında geçiş, geri tuşunda kaybolmama, güncelleme sonrası çalışmaların korunması, paylaşımın kapı arkasında olması.

## 10. Uygulayıcıya bırakılanlar

- Ana sayfa ve Çalışmalarım'ın görsel ayrıntıları: mevcut `BookTheme` renkleri ve kart dili korunur.
- Ebeveyn kapısının tam biçimi.
- Küçük resim boyutu ve sıkıştırma ayrıntıları.
- Keep kurallarının tam içeriği.
- CI'da `INTERNET` izni kontrolünün nasıl yapılacağı.
- Her fazın commit'lere bölünmesi.
