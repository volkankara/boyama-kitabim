# Boyama Kitabım

4–8 yaş arası çocuklar için bir Android boyama uygulaması.

Çocuk kendinin ya da ailesinin fotoğrafını çeker. Uygulama fotoğrafı **cihazın içinde, internet kullanmadan** bir boyama sayfasına çevirir. Çocuk bu sayfayı parmağıyla boyar.

> **Durum (9 Aralık 2026)**
> - Son sürüm **1.9.0**; GitHub'dan APK olarak dağıtılıyor.
> - `sila` dalında **2.0.0'ın Google Play'e hazırlığı** sürüyor. Şu ana kadar tasarım ve denetim belgeleri yazıldı; uygulama kodu henüz değişmedi.
> - Ayrıntılar: [docs/DENETIM.md](docs/DENETIM.md).

## İçindekiler

- [Özellikler](#özellikler)
- [Mimari](#mimari)
- [Teknolojiler](#teknolojiler)
- [Proje yapısı](#proje-yapısı)
- [Başlarken](#başlarken)
- [Testler](#testler)
- [Yapay zekâ modelleri](#yapay-zekâ-modelleri)
- [Belgeler](#belgeler)
- [Katkı](#katkı)
- [Lisans](#lisans)

## Özellikler

- **Fotoğraftan boyama sayfası:**
  - Kameradan ya da galeriden gelen fotoğraf, siyah-beyaz bir boyama sayfasına çevrilir.
  - İşlem tamamen cihazda yapılır.
- **Hazır sayfalar:** 5 kategoride 200 boyama sayfası.
- **Boyama araçları:** dokun-doldur, fırça, silgi, geri al, yakınlaştırma.
- **Kaydetme:** Bitmiş resim galeriye PNG olarak kaydedilir (`Pictures/BoyamaKitabim`).
- **Gizlilik:**
  - Uygulamanın internet izni yok.
  - Hiçbir veri toplanmaz ve cihaz dışına gönderilmez.

## Mimari

```
Kamera / galeri
   │  yön düzeltme, uzun kenar ≤ 1536 px
   ▼
Çizim motoru (cihaz içi)
   │  kişi ayırma → yüz bulma → çizgi çıkarma → boyama bölgelerini kapatma
   ▼
Boyama sayfası (1152 × 1536 px, siyah-beyaz PNG)
   ▼
Boyama ekranı
   ▼
Galeriye kayıt (MediaStore)
```

- Hazır sayfalar doğrudan boyama ekranını kullanır; çizim motoruna uğramaz.
- Sunucu ve veritabanı yoktur. Çalışmalar uygulamanın kendi depolama alanında dosya olarak tutulur.
- Ekranlar çizim motorunu yalnızca `CartoonConverter` arayüzü üzerinden tanır. Bu yüzden motor değişse de ekran kodu değişmez.

Paket düzeyinde ayrıntı: [app/README.md](app/README.md).

## Teknolojiler

| Alan | Kullanılan |
|---|---|
| Dil | Kotlin 2.2, JVM 17 |
| Arayüz | Jetpack Compose (BOM 2026.01.01), Material 3, Navigation Compose 2.9 |
| Kamera | CameraX 1.7 |
| Görüntü işleme | OpenCV 5.1 |
| Model çalıştırma | ONNX Runtime 1.32, LiteRT 1.4.2 |
| Derleme | Android Gradle Plugin 9.2.1, Gradle 9.4.1 |
| Test | JUnit 4, Robolectric 4.18, AndroidX Test |
| Platform | Android 8.0+ (API 26), hedef API 37 |

## Proje yapısı

```
boyama-kitabim/
├── app/             Android uygulaması            → app/README.md
├── docs/            denetim, eksikler, test raporu, tasarımlar → docs/README.md
├── phone-server/    Boyama Sunucusu (1.x, kaldırılacak) → phone-server/README.md
├── server/          Windows sunucusu (1.x, silinecek)   → server/README.md
├── gradle/wrapper/  Gradle sarmalayıcısı
├── build.gradle.kts
└── settings.gradle.kts
```

## Başlarken

### Gereksinimler

| Araç | Sürüm | Not |
|---|---|---|
| JDK | 17 | Derleme bu sürümü bekler |
| Android SDK | Platform 37 | Android Studio'nun SDK Manager'ından kurulur |
| Android Studio | Güncel kararlı sürüm | Önerilir, zorunlu değil |

### Kurulum

1. Repoyu klonlayın ve `sila` dalına geçin:

   ```bash
   git clone git@github.com:volkankara79-maker/boyama-kitabim.git && cd boyama-kitabim && git checkout sila
   ```

2. Projeyi Android Studio ile açın. Android Studio, SDK yolunu içeren `local.properties` dosyasını kendisi oluşturur. Bu dosya git'e eklenmez.

3. Komut satırından derleyecekseniz `JAVA_HOME` değişkenini JDK 17'ye yöneltin. macOS ve Homebrew için:

   ```bash
   brew install openjdk@17
   ```

   ```bash
   export JAVA_HOME=/opt/homebrew/opt/openjdk@17
   ```

Windows'ta aşağıdaki komutlarda `./gradlew` yerine `.\gradlew.bat` kullanılır.

### Derleme varyantları

| Varyant | Açıklama | Kullanım |
|---|---|---|
| `offline` (varsayılan) | Gerçek çizim motoru; modeller APK'nın içinde | Geliştirme ve yayın |
| `demo` | Çizim motoru yok; her fotoğrafa sabit bir örnek sayfa döner. Ayrı uygulama kimliğiyle (`.demo`) kurulur | Arayüz çalışması, hızlı test |

`app/src/live/` eski sunucu sürümünden kalmadır. Derlemeye girmez ve silinecektir.

### Derleme ve çalıştırma

APK üretmek için:

```bash
./gradlew :app:assembleOfflineDebug
```

Çıktı `app/build/outputs/apk/offline/debug/` altına yazılır. Bağlı cihaza ya da açık emülatöre kurmak için:

```bash
./gradlew :app:installOfflineDebug
```

> **Yayın derlemesi:** Bugünkü yayın derlemesi yalnızca kişisel deneme içindir. `-PpersonalReleaseTest=true` ile debug anahtarıyla imzalanır ve Play'e yüklenemez. Play App Signing ile imzalama Faz 4'te eklenecek ([Play hazırlığı](docs/tasarim/2026-12-09-play-store-hazirlik-design.md)).

## Testler

| Takım | Komut | Süre | Not |
|---|---|---|---|
| Birim testleri (JVM) | `./gradlew :app:testOfflineDebugUnitTest :app:testDemoDebugUnitTest` | ~1 dk | Cihaz gerekmez |
| Cihaz testleri | `./gradlew :app:connectedOfflineDebugAndroidTest` | ~3 dk | Çalışan bir emülatör gerekir. Bitince uygulamayı cihazdan kaldırır |
| Lint | `./gradlew :app:lintOfflineRelease` | ~1 dk | |

- **Referans emülatör:** `Boyama_API37` (Android 17, Pixel 7, arm64). Android Studio → Device Manager'dan oluşturulur.
- **Son sonuçlar:** [docs/TEST-RAPORU-2026-12-09.md](docs/TEST-RAPORU-2026-12-09.md).

## Yapay zekâ modelleri

- **Model dosyaları:** `app/src/offline/assets/models/`
- **Lisans metinleri:** `app/src/offline/assets/notices/`. Uygulamada "Hakkında" ekranında gösterilir.

| Dosya | Görevi | Kaynak | Lisans | SHA-256 |
|---|---|---|---|---|
| `parts.tflite` | Kişi, saç, ten ve kıyafet ayırma | [MediaPipe Selfie Multiclass 256×256 v1](https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite) | Apache 2.0 | `c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0` |
| `face.onnx` | Yüz bulma | [OpenCV YuNet](https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet) | MIT | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` |
| `landmarks.tflite` | Yüzde 478 nokta | [MediaPipe Face Landmarker v1](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task) | Apache 2.0 | `c7d54204ce0448474c7f3fa9af494787c0965cbdd6f20fc72867e43046bd43d5` |
| `contour.onnx` | Çizgi çıkarma | [Informative Drawings, contour](https://huggingface.co/ipsilondev/informative-drawings-onnx/resolve/8b82fc0163faed5e4e2c002c51cfa9cdaddee1cc/contour_fp32.onnx) | MIT | `ad2afcd1c5df459e2ff8e23dee888fc68b8b7b22dd3752f9e36f94acd19622a4` |
| `cartoon.onnx` | Renkli çizgi film hali | [AnimeGANv3 Portrait Ghibli](https://github.com/TachibanaYoshino/AnimeGANv3_Portrait_Inference/releases/download/1.0/AnimeGANv3_large_Ghibli_c1_e299.onnx) | ⚠️ Ticari olmayan | `ad950eabe2a556424b1cacf0f4b7847777ea44033482e673771da878054c1e37` |

**Planlanan değişiklik (Motor v2):**
- Çıkacaklar: `cartoon.onnx`, `landmarks.tflite` ve büyük olasılıkla `contour.onnx`.
- Gelecek olan: `opensketch.onnx` (Informative Drawings, MIT).
- Böylece AnimeGAN'ın ticari olmayan lisansı uygulamadan çıkar.
- Ayrıntı: [Motor v2 tasarımı](docs/tasarim/2026-12-09-cizim-motoru-v2-design.md).

### Test fotoğrafları

Cihaz testleri kamuya açık beş portre kullanır. Dosyalar `server/tests/fixtures/` altındadır ve Motor v2 ile `app/src/androidTestOffline/assets/` altına taşınacaktır.

Kaynaklar: [Astronot](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut) · [Grace Hopper](https://github.com/matplotlib/matplotlib/blob/v3.10.3/lib/matplotlib/mpl-data/sample_data/grace_hopper.jpg) · [Ruth Bader Ginsburg](https://commons.wikimedia.org/wiki/File:Ruth_Bader_Ginsburg_2016_portrait.jpg) (Steve Petteway, ABD Yüksek Mahkemesi) · [Chris Hadfield](https://commons.wikimedia.org/wiki/File:Chris_Hadfield_2011.jpg) · [Mae Jemison](https://www.nasa.gov/former-astronaut-mae-c-jemison/)

Çizim denemesinde kullanılan aile fotoğraflarının kaynakları: [KAYNAKLAR.md](docs/tasarim/cizim-motoru-v2-deneme/KAYNAKLAR.md).

## Belgeler

| Belge | İçerik |
|---|---|
| [DENETIM.md](docs/DENETIM.md) | Mevcut durum, hedefler, yol haritası, "yayına hazır" tanımı, karar kaydı. **Önce bunu okuyun.** |
| [EKSIKLER.md](docs/EKSIKLER.md) | Numaralı eksik listesi (U, K, bölüm 2) |
| [TEST-RAPORU-2026-12-09.md](docs/TEST-RAPORU-2026-12-09.md) | Olumlu ve olumsuz senaryo testleri, otomatik test sonuçları |
| [docs/tasarim/](docs/tasarim/) | Tasarım belgeleri (Play hazırlığı, Motor v2) |
| [docs/README.md](docs/README.md) | Belge dizini ve yazım kuralları |

## Katkı

- **Dallar:**
  - `main`: yayın dalı. Bakımcısı Volkan Kara.
  - `sila`: 2.0 çalışmalarının toplandığı dal.
  - Her iş `sila`'dan açılan kısa ömürlü bir dalda yapılır (ör. `sila/motor-v2-1-sade-ekran`). Dal PR ile önce `sila`'ya, inceleme sonrası `main`'e birleştirilir.
- **Önce tasarım:** Büyük işlerden önce `docs/tasarim/` altına bir tasarım belgesi yazılır. Kod, belge onaylandıktan sonra yazılır.
- **PR kapsamı:** Her PR tek bir değişiklik yapar ve kendi testleriyle gelir.
- **Dil:** Arayüz metinleri ve belgeler Türkçe; kod tanımlayıcıları İngilizce.

## Lisans

Repoda henüz bir `LICENSE` dosyası yok. Bu yüzden kod, sahibinin izni olmadan yeniden kullanılamaz. Lisans kararı açık konular arasında ([DENETIM.md](docs/DENETIM.md) §6).

Üçüncü taraf modellerin lisansları [Yapay zekâ modelleri](#yapay-zekâ-modelleri) bölümünde.

---

1.9.0 sürümüne ait şu bilgiler [docs/arsiv/README-1.9.0.md](docs/arsiv/README-1.9.0.md) dosyasında değiştirilmeden saklanıyor:
- kullanım adımları;
- Boyama Sunucusu protokolü;
- Windows sunucusu kurulumu;
- eski sürüm notları.
