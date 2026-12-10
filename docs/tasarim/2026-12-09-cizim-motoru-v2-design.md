# Çizim motoru v2 ve çocuk için sade fotoğraf akışı — tasarım

- **Tarih:** 9 Aralık 2026
- **Durum:** Onaylandı (Sıla, 10 Aralık 2026). Uygulama planı: [2026-12-10-cizim-motoru-v2-plan.md](2026-12-10-cizim-motoru-v2-plan.md)
- **Branch:** `sila`
- **İlgili belgeler:**
  - [Play Store'a hazırlık tasarımı](2026-12-09-play-store-hazirlik-design.md): bu iş oradaki faz sırasına bir adım ekliyor, bkz. §8.
  - [EKSIKLER.md](../EKSIKLER.md): K5, K6, K9 ve K11–K15.
  - [Test raporu, 9 Aralık](../TEST-RAPORU-2026-12-09.md): bugünkü uygulamanın olumlu ve olumsuz senaryoları (§6.7).

## 1. Amaç ve neden

Uygulamayı 4–8 yaşındaki çocuklar kullanıyor. Çocuk kendini, ailesini, aklına gelen her insanı çekecek. Sıla'nın ifadesiyle: *"detay olmasın, çocuk resmi çeksin ve sonra da resim iyi çıksın; şu an resim kötü çıkıyor."*

Bugünkü durum (1.9.0):

1. **Aile fotoğrafları bozuk çıkıyor.**
   - Motor yalnızca en büyük kişi bloğunu alıyor (`PhoneDrawingEngine.kt:198-231`, `personMask`). Bitişik duranları tek şekil yapıyor, ayrık duranları atıyor.
   - Yüz çizimi yalnızca tek yüze uygulanıyor (`primaryFace`). 5 kişilik bir aile fotoğrafında yalnızca bir yüz çizildi.
2. **Gövde ve kıyafet tek büyük leke oluyor (K5).** Astronot giysisinin yakası, armaları ve kaskı kayboluyor.
3. **Sonuç ekranı çocuğa teknik sorular soruyor (K9).** Detay kaydırıcısı (Az / Orta / Çok), "Çizgi film oranı" anahtarı ve "Sürümleri karşılaştır" düğmesi çocuğa gösteriliyor.
4. **Lisans sorunu var.** Bugünkü motor, ticari kullanıma kapalı lisanslı AnimeGANv3'e (`cartoon.onnx`) dayanıyor. Temiz yüz çizimi de buna bağlı: `CloseUpFace`, AnimeGAN çıktısını kullanıyor. Play'de yayın için yazılı izin gerekiyordu.

**Deneme:** 10 fotoğrafla bir deneme yapıldı: 5 aile, 5 tek kişi, hepsi kamu malı. Sonuçlar `docs/karsilastirma-deneme.html` dosyasında (yerel, commit'lenmiyor), betik [`cizim-motoru-v2-deneme/lineart.py`](cizim-motoru-v2-deneme/lineart.py).

Gözlemler:
- Açık lisanslı Informative Drawings çizgi modelleri, kişi ayırma ve her yüze yakın plan birlikte kullanıldığında herkes sayfaya giriyor ve kıyafet ayrıntısı korunuyor.
- Yüzler bugünkü motordan biraz daha kaba çıkıyor.

## 2. Hedefler

- **H1:** Fotoğraftaki herkes sayfada olur. Her kişinin yüzü tanınır çizgilerle çizilir: göz, ağız, gözlük.
- **H2:** Kıyafet ve eşya ayrıntısı (yaka, kask, arma) korunur. Siyah leke ve tişört baskısı kırıntısı olmaz.
- **H3:** Sayfa boyanabilir olur: bölgeler kapalıdır ve çocuk parmağına göre büyüktür.
- **H4:** Çocuğa hiçbir ayar sorulmaz. Sonuç ekranında büyük çizim ve iki düğme bulunur (§6.1).
- **H5:** Yalnızca açık lisanslı modeller kullanılır. AnimeGAN ve ona bağlı kod uygulamadan çıkar.
- **H6:** Her şey bugünkü gibi telefonda ve internetsiz çalışır.
- **H7:** Bir şey ters giderse çocuk tek kısa cümle ve doğru bir sonraki adımı görür. İşe yaramayacak bir düğme (ör. aynı fotoğrafla "Tekrar dene") gösterilmez (§6.7).

## 3. Kapsam dışı

- **Hayvan ve nesne fotoğrafları.** İnsan bulunamazsa bugünkü "insan bulamadım" mesajı gösterilir.
- **Hazır boyamalar (şablon) akışı.** Değişmez.
- **Çalışmalarım, ana ekran, kalıcı depolama.** Bunlar Play hazırlık belgesinin Faz 2'sinde.
- **Model eğitimi veya ince ayarı.** Hazır ağırlıklar kullanılır.
- **Ebeveyne açık bir detay ayarı.** İstenmedi.

## 4. Kesinlikle istenmeyenler

Bunlardan biri olursa, sistem çalışsa bile iş başarısız sayılır.

- Çocuk uzun bekler: orta seviye bir telefonda 5 kişilik fotoğraf 10 saniyeyi geçer.
- Tek kişilik portrelerde yüzler bugünkü motordan belirgin kötü çıkar. Bunu Sıla gözle değerlendirir (§6.6).
- Fotoğraf cihaz dışına çıkar.
- Uygulamadaki modellerin toplam boyutu büyür.
- Bölgeler açık kalır ve boya taşar.
- Gerçek kişilere ait aile veya çocuk fotoğrafları repoya girer. Test setinde yalnızca kamu malı ya da açık lisanslı fotoğraflar kullanılır.

## 5. Kısıtlar

- **Platform:** minSdk 26.
- **Kütüphaneler:** Yeni kütüphane eklenmez. OpenCV 5.1, ONNX Runtime 1.32 ve LiteRT 1.4.2 zaten bağımlılık.
- **Sayfa boyutu:**
  - Dikey 1152×1536 (bugünkü sayfa).
  - Geniş grup fotoğrafları için yatay 1536×1152.
  - Boyama ekranı farklı boyutlu şablonları zaten açıyor (`PhonePage` her kenarda ≤ 1536 kabul ediyor). Yatay sayfanın boyama, geri alma ve galeriye kayıt akışında sorunsuz çalıştığı doğrulanacak.
- **Modeller:**

| Model | Görev | Lisans | Boyut | Durum |
|---|---|---|---|---|
| `parts.tflite` | Kişi, saç, yüz derisi, kıyafet ayırma (MediaPipe selfie multiclass) | Apache 2.0 | 16,4 MB | var |
| `face.onnx` | Yüz bulma (YuNet) | MIT | 0,2 MB | var |
| `opensketch.onnx` | Çizgi çizimi (Informative Drawings, opensketch stili) | MIT | 8,6 MB | **yeni** |
| `cartoon.onnx` | AnimeGANv3 | ticari olmayan | 7,0 MB | **çıkar** |
| `contour.onnx` | Informative Drawings, contour stili | MIT | 17,2 MB | **çıkar**, ayar sırasında gerekmezse |
| `landmarks.tflite` | Yüz noktaları (yalnızca eski yüz çizimi kullanıyor) | Apache 2.0 | 2,6 MB | **çıkar** |

  - Toplam: bugün 43,3 MB, sonra yaklaşık 25,2 MB.
  - `opensketch.onnx`, `contour.onnx` ile aynı Hugging Face deposundan ve aynı sabit commit'ten (`8b82fc01…`) alınır. Lisans notu `assets/notices/informative-drawings.txt` dosyasına eklenir; `animegan.txt` silinir.

## 6. Yaklaşımlar

| | Yol | Artısı | Eksisi |
|---|---|---|---|
| A | Bugünkü motoru düzeltmek: herkesi almak, yüz çizimini her yüze uygulamak | En az değişiklik; tek kişide en temiz yüzler | Gövde leke kalır; AnimeGAN kalır, lisans izni gerekir |
| **B** | **Yeni yol:** açık lisanslı çizgi modeli + kişi ayırma + her yüze yakın plan | Aile fotoğrafları ve kıyafetler çalışır; tamamen MIT ve Apache; model boyutu küçülür | Yüzler bugünkünden kaba; ek ayar emeği gerekir |
| C | Karışım: gövde B'den, yüzler A'dan | Görsel olarak en iyisi | AnimeGAN kalır; en çok iş; iki çizim stilinin birleşim yeri riskli |

**Seçilen: B** (Sıla, 9 Aralık). Neden:
- Lisans sorunu tamamen kalkar.
- Çocuğun asıl çekeceği aile fotoğrafları çalışır.

### 6.1 Çocuğun akışı (Sıla onayladı)

```
Deklanşör / Galeriden seçim → "Boyama sayfan hazırlanıyor…" → Sonuç ekranı → Boyama
```

Sonuç ekranı:

```
┌──────────────────────────┐
│ ←                        │
│     [ büyük çizim ]      │
│  ┌────────────────────┐  │
│  │     Boyayalım!     │  │
│  └────────────────────┘  │
│  ┌────────────────────┐  │
│  │     Tekrar çek     │  │   ← galeriden geldiyse "Başka fotoğraf seç"
│  └────────────────────┘  │
└──────────────────────────┘
```

- **Kalkanlar:**
  - detay kaydırıcısı;
  - "Çizgi film oranı" anahtarı;
  - "Sürümleri karşılaştır" düğmesi;
  - fotoğrafın küçük önizlemesi.
- **Ara aşama ekranı:** Başlığa uzun basınca açılan ekran (`StageScreen`) yalnızca `BuildConfig.DEBUG` olduğunda çalışır.
- **Ekran neden atlanmıyor:** Biri göz kırptıysa ya da fotoğraf kesik çıktıysa, çocuk bunu boyamaya başlamadan görür ve tek dokunuşla yeniden çeker.
- **Bekleme ve hata ekranları:** Bugünkü haliyle kalır.
- **Fotoğraf onay ekranı kalkar (Sıla, 9 Aralık).** Bugün çekimden sonra "Çizgi filme çevir" / "Tekrar çek" soran `CameraScreen.PhotoReview` var. Çocuk böylece iki kez onay veriyordu. Artık deklanşöre basınca ya da galeriden fotoğraf seçince dönüşüm hemen başlar. Kötü fotoğrafı yakalama işi sonuç ekranına geçer. Bu, `BookViewModel`'deki taslak/geri yığını mantığını ve `testDemo` akış testlerini etkiler.

### 6.2 Kamera kılavuzu

Bugünkü durum:
- Kılavuz tek yüze bakıyor.
- Yüz kare yüksekliğinin %24'ünden küçükse sesli olarak "yaklaş" diyor (`FaceGuide.kt:22-28`).
- Bu, aile fotoğrafında çocuğu tek kişiye yaklaştırıyor.

Yeni davranış:

| Kadrajda | İpucu |
|---|---|
| Yüz yok | "Yüzü bul" (bugünkü gibi) |
| 1 yüz | Bugünkü kurallar |
| 2 veya daha fazla yüz | "Yaklaş" ve "ortala" denmez. Bütün yüzler kadrajın içindeyse "Hazır" |

Deklanşör bugünkü gibi hiçbir zaman kilitlenmez.

### 6.3 Motor hattı

Değerler denemeden alındı ([`lineart.py`](cizim-motoru-v2-deneme/lineart.py), Python başvuru uygulaması). Kodda sabitler tek yerde toplanır ve test setiyle ayarlanır.

1. **Girdi:** `PhotoProcessor` çıktısı kullanılır (uzun kenar ≤ 1536). Geçersiz veya tek renkli fotoğraf için bugünkü hatalar korunur.
2. **Kişi ayırma:**
   - `parts.tflite` modeli 256×256 girdiyle çalışır ve 6 sınıflık bir etiket haritası üretir: 0 arka plan, 1 saç, 2 gövde derisi, 3 yüz derisi, 4 kıyafet, 5 diğer.
   - Kişi maskesi sıfır olmayan sınıflardan oluşur.
   - Alanı en büyük parçanın **%4'ünden büyük olan bütün parçalar** tutulur. Bugün yalnızca en büyük parça tutuluyor.
   - Kişi bulunamazsa `NO_PERSON` döner.
3. **Kırpma:** Bütün kişileri içine alan kutu %6 payla kesilir. Kişi dışındaki her şey beyaza boyanır.
4. **Sayfa yönü:** Kırpılan alanın genişliği yüksekliğinin 1,05 katından büyükse sayfa yatay (1536×1152), değilse dikey (1152×1536) olur. Kenar boşluğu 56 px.
5. **Çizgi modeli:**
   - Model `opensketch.onnx`.
   - Girdi: uzun kenar 1024 px ve kenarlar 8'in katı; NCHW biçiminde, [0,1] aralığında RGB.
   - Çıktı `lines`; beyaz kâğıt demek. Değeri 0,55'in altında kalan pikseller mürekkep sayılır.
6. **Yüz yakın planı:**
   - YuNet **bütün** yüzleri bulur (eşik 0,7).
   - Her yüz kutusu genişletilir: yanlardan %25, üstten %35, alttan %20.
   - Kutu 512 px'e büyütülüp aynı modelden geçirilir. Mürekkep eşiği 0,45.
   - Kalın kütleler oyulur ve 40 px altı kırıntılar silinir.
   - Sonuç sayfadaki boyutuna küçültülür ve bir elips içinde gövde çiziminin yerine konur.
   - En büyük 6 yüze yakın plan yapılır; geri kalanlar gövde çizimiyle kalır (süre sınırı).
7. **Temizlik:**
   - Kalın siyah kütleler (saç, koyu tişört, gözlük camı) kontura çevrilir: 9×9 aşındırmadan sağ kalan çekirdek oyulur.
   - Tamamen kıyafet bölgesinde (sınıf 4) kalan 90–600 px'lik parçalar silinir. Bunlar tişört baskısı ve logolar.
   - 90 px altındaki kırıntılar silinir.
8. **Kapalı bölgeler:**
   - Kişi ayırma sınırları çizgiye eklenir: dış hat kalın (7×7), iç sınırlar ince (3×3). Böylece her bölge kapanır.
   - 260 px altındaki kâğıt adacıkları mürekkeple doldurulur.
9. **Çıktı:**
   - Kenarları yumuşatılmış siyah-beyaz PNG.
   - Boyama bölgelerini bugünkü `PaintRegions` çıkarır.
   - İptal kontrolü (`checkActive`) her adım arasında yapılır.

### 6.4 Kod yapısı

**Yeni motor:**
- `offline/conversion/` altına küçük bir hat yazılır. Önerilen parçalar:
  - kişi ayırıcı;
  - yüz bulucu;
  - ONNX çizgi modeli;
  - sayfayı kuran sınıf (adım 3–9).
- Hepsi bugünkü `CartoonConverter` arayüzünün arkasında kalır. Ekranlar ve ViewModel'ler motoru tanımaz.
- Saf görüntü adımları (yön seçimi, kırpma, temizlik, bölge kontrolü) model gerektirmez. Bunlar JVM birim testleriyle sınanır.

**Sadeleşen durum:**
- `ConversionState.Ready` alanlarından `detail`, `version`, `versions`, `preparingVariant` ve `variantProblem` kalkar. Tek bir sayfa dosyası kalır.
- `DrawingDetail`, `PortraitVersion` ve `ComparableCartoonConverter` kalkar.

**Kalanlar:**
- Ara aşama dosyaları yalnızca debug derlemede yazılır.
- `ConversionProblem` eşlemesi korunur.

**Eski motor:**
- Silinenler:
  - `PhoneDrawingEngine`;
  - yalnızca onun kullandığı dosyalar (`Portrait*`, `CharacterFace`, `CloseUpFace`, `VectorColoringPage`, `VectorPaths`, `HairLocks`, `BeardContour` vb.);
  - eski motorun cihaz testleri: `PortraitAcceptanceDeviceTest`, `PortraitExpressionTest`, `VectorInkDeviceTest`, `VersionComparisonDeviceTest` ve bağlılarsa `StudioDeviceTest`, `LayerGuideDeviceTest`.
- Kesin liste referans taramasıyla çıkarılır.
- `CameraGuideDetector` kalır; YuNet'i kullanmaya devam eder.

**`demo` sürümü:** Yeni `ConversionState` biçimine uyarlanır.

### 6.4.1 Boyama ekranında fotoğraf sayfaları

- **"Örnek resim"** bugün AnimeGAN'ın renkli çizgi film halini (`cartoon.png`) gösteriyor. AnimeGAN çıkınca yerine **kırpılmış fotoğrafın kendisi** gösterilir: çocuk annesinin kazağının gerçek rengini görür.
- **"Göz akı ve dişler beyaz kalsın"** anahtarı kalkar. Hem çocuğa sorulan bir ayar, hem de yüz noktalarına (`landmarks.tflite`) dayanıyor. Yalnızca bu özelliğe hizmet eden bölme/süs yolu (`partition.bin`, `SelectedPaintLayers` vb.) PR 3'te silinir; kesin liste referans taramasıyla çıkarılır.

### 6.5 Test seti ve otomatik kalite kontrolleri

**Test seti:**
- Denemedeki 10 kamu malı fotoğraf.
- Çocuk içeren en az 5 kamu malı ya da açık lisanslı fotoğraf daha.
- Fotoğraflar `app/src/androidTestOffline/assets/portraits/` altında durur; kaynak ve lisans yanında bir `KAYNAKLAR.md` dosyasında yazılır.
- Denemedeki 10 fotoğrafın kaynakları: [`cizim-motoru-v2-deneme/KAYNAKLAR.md`](cizim-motoru-v2-deneme/KAYNAKLAR.md). Aile fotoğrafları oradaki Commons sayfalarından 1536 px olarak yeniden indirilir.
- Bu adım, Play belgesindeki "fixture'ları `server/`'dan taşıma" işinin motor kısmını da karşılar.

**Cihaz kabul testi** her fotoğraf için şunları kontrol eder:

| Kontrol | Ölçüt |
|---|---|
| Her yüz çizili | YuNet'in fotoğrafta bulduğu her yüzün sayfadaki kutusunda mürekkep oranı %3–%35 arasında: ne boş ne leke |
| Leke yok | Sayfada 9×9 aşındırmadan sağ kalan mürekkep alanı < 200 px |
| Bölgeler kapalı ve uygun | 1500 px'den büyük bölge sayısı 6 ile 60 arasında; arka plan kâğıdı tek parça |
| Süre | Ölçülür ve test çıktısına yazılır. Gerçek telefon hedefi: orta seviye telefonda tek kişi ≤ 5 sn, 5 kişi (`aile-haise`) ≤ 10 sn. Geliştirme sırasında emülatör ölçütü: aynı emülatörde eski motorun en fazla 1,5 katı süre |

Eşikler başlangıç değerleridir; test setiyle ayarlanır.

**Süre ile kalite çatışırsa:**
- Önce donanım hızlandırma denenir: ONNX Runtime'ın XNNPACK veya NNAPI arka ucu ya da modeli TFLite'a çevirip uygulamada zaten olan LiteRT GPU desteği. Yeni kütüphane eklenmez.
- Sonra yakın plan yapılan yüz sayısı azaltılır, en son çizgi modelinin girdi boyutu düşürülür.
- Kalitenin tabanı Sıla'nın göz kontrolüdür (§6.6); onu geçemeyen bir hızlandırma kabul edilmez. O durumda süre tavanı ölçüm telefonunda **15 sn**'dir.
- Cihaza göre otomatik kalite kademesi yapılmaz; bugünkü 60 sn zaman aşımı korunur.
- **Ölçüm telefonu (Sıla, 9 Aralık):** Şimdilik gerçek telefon yok. Geliştirme emülatörde (Boyama_API37) eski motora göre göreli ölçümle yürür. Gerçek telefon ölçümü PR 2'nin sonunda, göz kontrolüyle birlikte yapılır. Telefon orta seviye değil de üst seviyeyse (ör. Galaxy Z Fold7) hedef yarıya iner: 5 kişi ≤ 5 sn.

### 6.6 Göz kontrolü (Sıla)

- Yeni motor eklendiğinde (§7, PR 2) test setinin her fotoğrafı için eski ve yeni sayfa yan yana bir karşılaştırma sayfasında üretilir; denemedeki [`sheet.py`](cizim-motoru-v2-deneme/sheet.py) gibi.
- Sıla bu sayfaya bakıp onay verir. Özellikle tek kişilik portrelerde yüzlerin bugünkünden kötü olmadığına bakılır.
- Eski motor ancak bu onaydan sonra silinir (§7, PR 3).
- **Onay çıkmazsa:** B ayarlanmaya devam eder; eski motor kodda kalır ve PR 3 açılmaz. Birkaç tur ayardan sonra hâlâ olmuyorsa karar Sıla'ya geri döner (C yolu = AnimeGAN için yazılı izin). Eski motor bu arada yalnızca debug karşılaştırma için kalır; çocuğa giden sürüm yeni motoru kullanır.

### 6.7 Hata durumları ve test bulguları

9 Aralık test raporundan gelen bulgular ve bu işte nasıl kapandıkları. Metinler ve eşikler başlangıç değerleridir; uygulayıcı ince ayar yapabilir.

**Hata ekranı kuralı (K12):**

| Hatanın kaynağı | Hata türleri | Gösterilen düğmeler |
|---|---|---|
| Fotoğrafın kendisi; aynı fotoğrafla tekrar denemek işe yaramaz | `NO_PERSON`, `INVALID_IMAGE`, yeni `TOO_DARK` | Yalnızca "Tekrar çek" (galeriden geldiyse "Başka fotoğraf seç") |
| Telefon ya da yarıda kalma; tekrar denemek işe yarayabilir | `DEVICE`, `INTERRUPTED`, `STORAGE` | "Tekrar dene" + "Tekrar çek" |

Her mesaj tek kısa cümle ve yanında bir simgedir.

**Bulgular:**

| Bulgu | Ne yapılır | PR |
|---|---|---|
| **K11:** 30×36 px fotoğrafta "Gelen çizim açılamadı…" çıkıyor (sunucu döneminden kalan metin) | `INVALID_IMAGE` yeni metne bağlanır: "Bu fotoğraf çok küçük. Daha yakından çek ya da başka fotoğraf seç." Eski `conversion_image` metni silinir. | 1 |
| **K12:** Fotoğraf kaynaklı hatalarda anlamsız "Tekrar dene" | Yukarıdaki hata ekranı kuralı uygulanır. | 1 |
| **K15:** `StudioDeviceTest`, "Az" ve "Çok" detayın farklı olmasını bekliyor ve `main`'de kırmızı | Detay seçimi kalktığı için bu doğrulama silinir; cihaz testleri yeniden yeşile döner. | 1 |
| **K13:** Çok karanlık fotoğrafta "Boyama sayfan hazır" deniyor ama sayfa neredeyse boş | Yeni motor sayfayı kurmadan önce kişi bölgesinin ortalama parlaklığına bakar. 0–255 ölçeğinde 40'ın altındaysa yeni `TOO_DARK` hatası verir: "Fotoğraf çok karanlık. Aydınlık bir yerde tekrar çek." | 2 |
| **N7:** 12 kişilik kolaj anlamsız dağınık şekiller verdi | Test setine en az bir 8+ kişilik kamu malı grup fotoğrafı eklenir. Ölçüt: en büyük 6 yüz çizili ve sayfa Sıla'nın göz kontrolünden geçer. | 2 |
| **Raporun olumsuz senaryoları** (manzara, düz renk, küçük, bozuk, karanlık) | Her biri cihaz testine dönüşür ve beklenen hata türünü sınar. | 2 |
| **K10:** Sistem önbelleği temizleyince yarım fotoğraf boyaması siliniyor | Bu belgenin kapsamında değil: Play belgesi Faz 2'deki kalıcı çalışma deposu çözer. | — |
| **K14:** Onayda "Şimdi değil" bütün uygulamayı kapatıyor | Bu belgenin kapsamında değil: Play belgesi Faz 2'de onay yalnızca fotoğraf yoluna taşınır. | — |

## 7. Teslim: üç küçük PR

Her PR `sila`'dan açılan kısa ömürlü bir branch'te yapılır ve `sila`'ya PR olarak açılır. Play belgesindeki branch düzeni aynen geçerlidir.

1. **`sila/motor-v2-1-sade-ekran`:** Sonuç ekranı §6.1'e göre sadeleşir, fotoğraf onay ekranı kalkar ve kamera kılavuzu çok yüzlü olur (§6.2).
   - Eski motorla çalışır: detay sabit "Orta", çizgi film oranı kapalı (doğal sürüm).
   - Hata ekranı kuralı, K11 metni ve K15 test düzeltmesi de bu PR'dadır (§6.7).
   - Hemen fayda sağlar ve motordan bağımsızdır.
2. **`sila/motor-v2-2-yeni-motor`:**
   - Yeni motor, test seti ve kabul testleri eklenir. Karanlık fotoğraf kontrolü (K13), kalabalık fotoğraf ve olumsuz senaryo testleri de bu PR'dadır (§6.7).
   - `ConfiguredConverter` yeni motoru kullanmaya başlar.
   - Eski motor yalnızca karşılaştırma sayfasını üretmek için kodda kalır.
   - Bu PR'ın sonunda Sıla'nın göz kontrolü yapılır (§6.6).
   - **İlk iş** emülatörde süre ölçümüdür (eski motorla göreli). Tutmazsa §6.5'teki sıra izlenir. Gerçek telefon ölçümü bu PR'ın sonunda yapılır.
3. **`sila/motor-v2-3-eski-motoru-sil`:**
   - Eski motor ve testleri silinir.
   - `cartoon.onnx`, `landmarks.tflite` ve gerekmiyorsa `contour.onnx` silinir.
   - `animegan.txt` notu silinir.
   - Ölçüt: CI ve kalan cihaz testleri yeşil; APK boyutu düşmüş.

## 8. Play hazırlık belgesine etkisi

**Yeni sıra:** Faz 0 (CI) → **Motor v2 (bu belge)** → Faz 1 (kalanlar) → Faz 2 → Faz 3 → Faz 4.

Neden: Faz 1'deki eski motor işleri (sızıntılar, ölü kod, `fitToPhoto` dalları) eski motor silinince kendiliğinden kapanıyor. Önce onları düzeltmek boşa emek olur.

Play belgesinde değişenler:
- "K5 kalite" ve "AnimeGAN değiştirilmeyecek" maddeleri hedef dışı olmaktan çıkar.
- "Çizgi film oranı kalır" kararı değişir: anahtar tamamen kalkar.
- AnimeGAN için yazılı izin gereksinimi motor v2 yayına girerse ortadan kalkar.

## 9. Riskler

| Risk | Önlem |
|---|---|
| Tek kişilik portrelerde yüz kalitesi gerileyebilir. Denemede bir fotoğrafta gözler eksik, bazı ağızlar siyah dolguydu | Yakın plan ayarları; ağız içini oyma; Sıla'nın göz kontrolü kapısı (§6.6) |
| Telefonda süre bilinmiyor | PR 2'nin ilk işi gerçek cihazda ölçmek; gerekirse girdi boyutunu düşürmek |
| Test setinde çocuk fotoğrafı az | Kamu malı çocuk fotoğrafı aranır. Sıla kendi aile fotoğraflarını yerelde deneyebilir, ama bunlar repoya girmez |
| Yatay sayfa boyama veya kayıtta bir varsayımı bozabilir | PR 2'de yatay sayfa için cihaz testi yazılır |

## 10. Uygulayıcıya bırakılanlar

- Sınıf ve dosya adları, iş parçacığı düzeni.
- Eşiklerin test setiyle ince ayarı (yukarıdaki sayılar başlangıç değerleri).
- Silinecek eski dosyaların kesin listesi.
- Karşılaştırma sayfasını üretme yöntemi: cihaz testi çıktısı ya da betik.
- Çocuk fotoğraflarının hangi kamu malı kaynaklardan seçileceği.
