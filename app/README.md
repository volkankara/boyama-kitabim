# app: Android uygulaması

Ana Android uygulaması. Kotlin + Jetpack Compose; minSdk 26, targetSdk 37. Uygulama kimliği `com.boyamakitabim.app`.

Bu dosya "hangi kod nerede, neden orada" sorusuna cevap verir. Nasıl derlenip çalıştırıldığı [kök README](../README.md) dosyasında.

## Kaynak klasörleri

| Klasör | Ne | Hangi sürümde derlenir |
|---|---|---|
| `src/main/` | Ekranlar, kamera, boyama, şablonlar; bütün sürümlerin ortak kodu | hepsi |
| `src/offline/` | Gerçek çizim motoru ve modeller | `offline` |
| `src/demo/` | Sahte motor: her fotoğrafa hazır bir örnek sayfa döner | `demo` |
| `src/live/` | Eski sunuculu sürümün HTTP istemcisi. Yalnızca JVM testleri derliyor | — (silinecek) |
| `src/test/`, `src/testOffline/`, `src/testDemo/` | JVM birim testleri | ilgili sürüm |
| `src/androidTestOffline/` | Cihaz testleri (emülatör ya da telefon ister) | `offline` |

## Ekran akışı

```
MainActivity
 └─ ConsentGate               ilk açılışta bilgilendirme ve onay
     └─ BookNavHost           ekranlar arası geçiş (Navigation Compose)
         ├─ CAMERA            kamera + "Galeriden seç" + fotoğraf önizlemesi   ← başlangıç
         ├─ CONVERSION        "Boyama sayfan hazırlanıyor…" → sonuç ekranı
         ├─ COLORING          fotoğraf sayfasını boyama
         ├─ FINISH            bitiş: galeriye kaydet / kaydetmeden çık
         ├─ LIBRARY           hazır boyamalar: kategoriler
         ├─ CATEGORY          bir kategorinin sayfaları
         ├─ TEMPLATE_PAINT    hazır sayfayı boyama
         └─ TEMPLATE_FINISH   hazır sayfa için bitiş
```

## Paketler (`src/main/`)

| Paket | Sorumluluğu | Önemli dosyalar |
|---|---|---|
| `ui/` | Ekranlar ve ekranlar arası geçiş | `BookNavHost` (rotalar), `BookViewModel` (kamera ve taslak durumu), `CameraScreen`, `ConversionScreen`, `ColoringScreen`, `FinishScreen`, `TemplateLibraryScreen`, `ConsentGate` |
| `camera/` | Canlı kamera, yüz kılavuzu, fotoğrafı hazırlama | `LiveCamera` (CameraX), `FaceGuide` ("yaklaş / ortala" ipuçları), `PhotoProcessor` (yön düzeltme, ≤ 1536 px JPEG) |
| `conversion/` | Fotoğraf → boyama sayfası işinin **arayüzü**; motorun kendisi `src/offline/` altında | `CartoonConverter` (motor arayüzü, hata türleri `ConversionProblem`), `ConversionViewModel`, `DrawingStages` (ara aşama dosyaları, detay seviyeleri) |
| `painting/` | Boyama: bölgeler, dolgu, geri al, kayıt | `PaintRegions` (sayfadaki kapalı bölgeler), `PaintDocument`, `PaintViewport` (çizim ve yakınlaştırma), `PaintingViewModel`, `GalleryStore` (galeriye PNG) |
| `templates/` | Hazır boyama sayfaları | `TemplateCatalog` (200 sayfa, 5 kategori; çizimler `res/drawable/`), `PhonePage` (telefon sunucusundan sayfa; silinecek) |

**Motor nasıl bağlanıyor:**
- Her sürüm kendi `createCartoonConverter(context)` fonksiyonunu verir: `offline` gerçek motoru, `demo` sahte motoru.
- Ekranlar yalnızca `CartoonConverter` arayüzünü tanır.
- Motoru değiştirmek ekranlara dokunmaz.

## Çizim motoru (`src/offline/`)

- **Giriş:** `conversion/ConfiguredConverter.kt` (`PhoneConverter`). Modelleri bir kez yükler, aynı anda tek dönüşüme izin verir.
- **Asıl iş:** `PhoneDrawingEngine.drawVector`.

```
fotoğraf
 → parts.tflite          kişi / saç / ten / kıyafet maskesi; en büyük kişi seçilir
 → PortraitLayout        sayfaya yerleşim (1152 × 1536)
 → face.onnx (YuNet)     yüzü bulur; landmarks.tflite yüz noktalarını ölçer
 → cartoon.onnx          renkli çizgi film hali (AnimeGAN)
 → contour.onnx          çizgiler
 → CloseUpFace           yüze yakın plan
 → VectorColoringPage    bölgeleri ve yüz çizgilerini vektör olarak çizer
 → page-low / medium / high.png   (Az / Orta / Çok detay)
```

- **Dosya sayısı:** 26 dosya, yaklaşık 6.500 satır. Bunun yaklaşık 1.900 satırı kullanılmıyor (`drawLegacy` ve bağlı dosyalar).
- **Bilinen sorunlar** ([EKSIKLER.md](../docs/EKSIKLER.md) K5, K13, 2.3):
  - Aile fotoğraflarında yalnızca en büyük kişi ve tek yüz çiziliyor.
  - Gövde tek leke oluyor.
- **Plan:** Bu motorun yerine küçük, açık lisanslı yeni bir motor geliyor: [Motor v2 tasarımı](../docs/tasarim/2026-12-09-cizim-motoru-v2-design.md).

**Varlıklar (assets):**
- `src/offline/assets/models/`: yapay zekâ modelleri.
- `src/offline/assets/notices/`: lisans metinleri ("Hakkında" ekranında gösterilir).

Model listesi ve SHA-256 değerleri kök README'de.

## Veri depolama

Veritabanı yok. Her şey uygulamanın kendi alanında, dosya olarak.

| Veri | Yer | Not |
|---|---|---|
| Seçilen ya da çekilen fotoğraf, çizim, ara aşamalar, fotoğraf boyaması | `cacheDir/camera/` | ⚠️ Sistem yer açmak için silebilir; yarım boyama kaybolur (K10) |
| Hazır sayfa boyaması | `filesDir/template_paintings/` | Kalıcı |
| Aktif boyama, şablon oturumu, onay, izin, kamera sesi | `SharedPreferences`: `active_painting`, `template_painting`, `photo_consent`, `permissions`, `camera-guide` | Küçük anahtar–değer kayıtları |
| Bitmiş resim | Telefon galerisi, `Pictures/BoyamaKitabim/` (MediaStore) | Uygulama içinden tekrar açılamıyor |

**Plan (Play hazırlığı, Faz 2):**
- Her çalışma `filesDir/artworks/<id>/` altında kendi klasöründe tutulacak: `meta.json` + sayfa + boya + küçük resim.
- Ekranlar bu klasörlere `ArtworkRepository` üzerinden erişecek.

## Testler

| Takım | Nerede | Ne sınar |
|---|---|---|
| JVM birim testleri | `src/test*/` | Görüntü ve geometri yardımcıları, ViewModel akışları, hata eşleme (`demo`'da ekran akışları) |
| Cihaz testleri | `src/androidTestOffline/` | Motorun gerçek portrelerde sayfa üretmesi, bölgelerin doldurulabilmesi, şablonlar, galeri seçimi |

Son durum: birim testleri 57/57 geçiyor. Cihaz testlerinde 1 kırmızı (K15), 5 atlanan. Ayrıntı: [test raporu](../docs/TEST-RAPORU-2026-12-09.md).
