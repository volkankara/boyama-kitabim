# Çizim motoru v2: uygulama planı

> Görevler sırayla uygulanır. Her görev kendi testiyle gelir ve ayrı commit'lenir. Adımlar `- [ ]` ile işaretlenir.

**Hedef:**
- Çocuğa hiçbir şey sormayan sade bir fotoğraf akışı.
- Fotoğraftaki herkesi çizen, yalnızca açık lisanslı modeller kullanan yeni bir çizim motoru.
- Eski motorun silinmesi.

**Mimari:**
- İş üç PR'a bölünür:
  1. Ekranları sadeleştirir; eski motorla çalışır.
  2. Yeni motoru `CartoonConverter` arayüzünün arkasına ekler.
  3. Eski motoru siler.
- Yeni motor dört parçadan oluşur: kişi ayırma (`parts.tflite`), yüz bulma (YuNet), çizgi modeli (`opensketch.onnx`) ve sayfayı kuran temizlik adımları.
- Sayfa geometrisi saf Kotlin'dir ve JVM'de test edilir. Piksel adımları OpenCV kullanır ve emülatörde test edilir.

**Teknoloji:** Kotlin, Jetpack Compose, OpenCV 5.1, ONNX Runtime 1.32, LiteRT 1.4.2.

**Tasarım:** [2026-12-09-cizim-motoru-v2-design.md](2026-12-09-cizim-motoru-v2-design.md). Plan bu belgeye dayanır; uygulayıcı ikisini birlikte okur.

## Genel kısıtlar

**Platform ve bağımlılıklar:**
- minSdk 26.
- Yeni kütüphane eklenmez; test bağımlılıkları da buna dahildir.

**Modeller:**
- Yalnızca MIT ya da Apache lisanslı modeller kullanılır.
- `opensketch.onnx` şu adresten alınır: `https://huggingface.co/ipsilondev/informative-drawings-onnx/resolve/8b82fc0163faed5e4e2c002c51cfa9cdaddee1cc/opensketch.onnx`.
  - Boyut: 8 602 686 bayt.
  - SHA-256: `e4abb6849fc3f3e47ab07dcdc44ee93a7b2b60cb3a841b77c95483633d812cad`.
- PR 3 sonunda `models/` klasöründe yalnızca `parts.tflite`, `face.onnx` ve `opensketch.onnx` kalır; toplam yaklaşık 25,2 MB.

**Gizlilik ve test fotoğrafları:**
- Uygulamanın internet izni yoktur. Fotoğraf cihazdan çıkmaz.
- Test fotoğrafları yalnızca kamu malı ya da açık lisanslıdır. Her birinin kaynağı `KAYNAKLAR.md` dosyasına yazılır.
- Gerçek kişilere ait aile ya da çocuk fotoğrafı repoya girmez.

**Sayfa ve motor ayarları:**
- Sayfa boyutu dikey 1152×1536 ya da yatay 1536×1152'dir.
- Motor sabitleri yalnızca `SketchSettings` nesnesinde durur (Görev 7).
- Ara aşama dosyaları ve `StageScreen` yalnızca `BuildConfig.DEBUG` iken çalışır.

**Davranış:**
- Bugünkü 60 sn zaman aşımı korunur.
- Cihaza göre otomatik kalite kademesi yapılmaz.
- Deklanşör hiçbir zaman kilitlenmez.

**Arayüz metinleri** birebir şöyledir:

| Yer | Metin |
|---|---|
| Boyama düğmesi | "Boyayalım!" |
| Yeniden çekme | "Tekrar çek" |
| Galeriden gelen fotoğraf için | "Başka fotoğraf seç" |
| Bekleme ekranı | "Boyama sayfan hazırlanıyor…" |
| K11 (`INVALID_IMAGE`) | "Bu fotoğraf çok küçük. Daha yakından çek ya da başka fotoğraf seç." |
| K13 (`TOO_DARK`) | "Fotoğraf çok karanlık. Aydınlık bir yerde tekrar çek." |

**Çalışma düzeni:**
- Her PR `sila`'dan açılan kendi dalında yapılır ve `sila`'ya PR olarak açılır.
- Commit mesajları Türkçe ve `tür: özet` biçimindedir; ek imza satırı yoktur.
- Komutlar repo kökünden ve `export JAVA_HOME=/opt/homebrew/opt/openjdk@17` ile çalışır.
- Cihaz testleri `Boyama_API37` emülatöründe koşar.
- Her görevin sonunda bütün kaynak kümeleri derlenir ve JVM testleri yeşildir: `./gradlew :app:testOfflineDebugUnitTest :app:testDemoDebugUnitTest :app:assembleOfflineDebugAndroidTest`. Bir görev bir metni, sınıfı ya da fonksiyonu silerse, ona atıf yapan testleri de (bütün kaynak kümelerinde) aynı görevde günceller ya da siler.
- `connected…AndroidTest` uygulamayı cihazdan kaldırır. Elle denemeden önce `./gradlew :app:installOfflineDebug` çalıştırılır.

## İnceleme odağı

Testlerin doğrudan sınamadığı ama kullanıcının en çok karşılaşacağı beş durum:

1. **Sonuç ekranından geri dönüş.** Geri tuşu (sistem ya da üst çubuk) kameraya döner, fotoğraf silinir ve ekran kendiliğinden yeniden sonuca atlamaz. Test: Görev 3, `systemBackFromResultReturnsToCameraAndDeletesThePhoto`.
2. **Dönüşüm yarıda kesilir.** Geride iş klasörü kalmaz ve sonraki dönüşüm normal çalışır. Test: Görev 12, `cancellingMidConversionLeavesNoWorkFiles`.
3. **Yüz fotoğrafın kenarında kesik.** Yakın plan kutusu kırpılır ve çökme olmaz. Test: Görev 7, `faceAtPhotoEdgeIsClippedToTheCrop`.
4. **Boydan, dar bir kişi fotoğrafı.** Sayfa dikey olur ve kenar boşlukları korunur. Test: Görev 7, `tallFullBodyGetsAPortraitPageWithinMargins`.
5. **Yatay sayfa.** Açılır, doldurulur ve birleştirilmiş resim 1536×1152 kalır. Test: Görev 13, `landscapePageOpensFillsAndMerges`.

---

# PR 1: `motor-v2/1-sade-ekran`

Ekranlar sadeleşir; motor değişmez. Başlangıç:

```bash
git switch sila && git pull && git switch -c motor-v2/1-sade-ekran
```

### Görev 1: Tek sayfalı sonuç ve sade sonuç ekranı (H4, K9)

**Dosyalar:**
- Değişen:
  - `app/src/main/java/com/boyamakitabim/app/conversion/ConversionViewModel.kt`
  - `app/src/main/java/com/boyamakitabim/app/ui/ConversionScreen.kt`
  - `app/src/main/java/com/boyamakitabim/app/ui/StepScreen.kt` (`ConversionPreview`)
  - `app/src/main/java/com/boyamakitabim/app/ui/DrawingInformation.kt`
  - `app/src/main/res/values/strings.xml`
  - Silinen metinlere ya da kaldırılan ekranlara atıf yapan testler: `BookNavigationTest` (yalnızca fotoğraf ile çizimin yan yana olduğunu doğrulayan kısım), `OfflineDrawingTest` (detay kaydırıcısı bölümü).
- Silinen: `app/src/androidTestOffline/java/com/boyamakitabim/app/VersionComparisonDeviceTest.kt`. Sınadığı ekran bu görevde kalkıyor.
- Test: `app/src/test/java/com/boyamakitabim/app/conversion/ConversionTest.kt`

**Arayüzler:**
- Üretir: `ConversionState.Ready(file: File, stages: File? = null)`. Başka alan yoktur.
- Üretir: `ConversionViewModel.resultUnavailable(file)` artık `Failed(ConversionProblem.STORAGE)` verir. Sayfa bizim çıktımızdır; yeniden üretmek işe yarar.
- Üretir:

  ```kotlin
  ConversionPreview(
      drawing: ImageBitmap?,
      onContinue: () -> Unit,
      onNewPhoto: () -> Unit,
      @StringRes newPhotoLabel: Int,
      onBack: () -> Unit,
      onInspect: (() -> Unit)?,
  )
  ```

- [ ] **Adım 1: Başarısız testleri yazın** (`ConversionTest`)

```kotlin
@Test fun readyStateCarriesOnlyTheMediumPageAndIgnoresSavedChoices() = runBlocking {
    // StagedCartoonConverter: her DrawingDetail için page(directory).writeText(detail.name)
    // SavedStateHandle(mapOf("detail" to 2, "character" to true)) ile open(photo)
    assertEquals("MEDIUM", ready.file.readText())
    assertEquals(stagesDirectory(photo), ready.stages)
    // Aynı dosyalar üzerinde ikinci bir ViewModel (geri yükleme yolu): yine "MEDIUM"
}
@Test fun unreadableResultIsRetryable() = runBlocking {
    // Ready sonrası model.resultUnavailable(ready.file)
    assertEquals(ConversionState.Failed(ConversionProblem.STORAGE), model.state.value)
}
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:testOfflineDebugUnitTest --tests 'com.boyamakitabim.app.conversion.ConversionTest'`
  - Beklenen: derleme hatası ya da FAIL.

- [ ] **Adım 3: `ConversionViewModel`'i sadeleştirin**
  - `selectDetail`, `prepareVariants` ve `variantFailed` silinir.
  - `open()` her zaman `DrawingDetail.MEDIUM.page(stages)` sayfasını açar. Kayıtlı `"detail"` ve `"character"` anahtarları okunmaz ve yazılmaz.
  - Geri yükleme koşulu yalnızca `MEDIUM` sayfasının boş olmamasını ister; diğer detay sayfaları aranmaz. (PR 2'deki yeni motor yalnızca bu sayfayı yazar.)
  - `startPainting`, `bindPaintLayers(photo, PortraitVersion.NATURAL, DrawingDetail.MEDIUM)` çağırır ve `reference-character` işaretini yazmaz.
  - Dosya `ComparableCartoonConverter`'ı artık hiç anmaz.

- [ ] **Adım 4: Sonuç ekranını sadeleştirin**
  - `ConversionPreview` şu sırayla gösterir:
    1. üst çubuk;
    2. başlık (`comparison_ready`); `onInspect` boş değilse uzun basış onu çağırır;
    3. büyük çizim (`ContentScale.Fit`, açıklama `line_art`, kalan yüksekliğin tamamı);
    4. dolu düğme `open_coloring`;
    5. çerçeveli düğme `newPhotoLabel`.
  - İki düğme de en az 56 dp yüksekliktedir.
  - `ConversionScreen`:
    - `onInspect = if (BuildConfig.DEBUG && result.stages != null) {{ inspect = true }} else null`;
    - `StageScreen(photo, result.stages, DrawingDetail.MEDIUM)`;
    - `newPhotoLabel = if (fromGallery) R.string.pick_another_photo else R.string.retake`.
  - Silinenler: `VersionComparison`, `ComparisonPanel`, `extra` bloğu.
  - Değişen metinler:
    - `open_coloring` → "Boyayalım!";
    - `conversion_loading` → "Boyama sayfan hazırlanıyor…".
  - Kullanılmaz hale gelen metinler silinir: `comparison_original`, `comparison_drawing`, `drawing_detail`, `current_drawing_detail`, `character_proportions`, `compare_versions`, `variant_error`, `no_head_scale`, `previous_drawing`, `natural_drawing`, `character_drawing`.
  - `back_to_photo_selection` hata ekranında kullanıldığı için Görev 2'de silinir.
  - `detail_*` metinleri PR 3'e kadar kalır, çünkü `DrawingDetail.label` onları kullanıyor.

- [ ] **Adım 5: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut ve ardından `./gradlew :app:testDemoDebugUnitTest :app:assembleOfflineDebug :app:assembleDemoDebug :app:assembleOfflineDebugAndroidTest`.
  - Beklenen: PASS ve bütün derlemeler başarılı.

- [ ] **Adım 6: Commit**
  - Mesaj: `feat: sonuç ekranını tek çizim ve iki düğmeye indir`

### Görev 2: Hata ekranı kuralı (K11, K12)

**Dosyalar:**
- Değişen:
  - `app/src/main/java/com/boyamakitabim/app/conversion/CartoonConverter.kt`
  - `app/src/main/java/com/boyamakitabim/app/ui/ConversionScreen.kt`
  - `strings.xml`
- Test (yeni):
  - `app/src/test/java/com/boyamakitabim/app/conversion/ConversionProblemTest.kt`
  - `app/src/test/java/com/boyamakitabim/app/ui/FailureViewTest.kt`

**Arayüzler:**
- Üretir: `internal val ConversionProblem.retryable: Boolean`. Değeri `NO_PERSON`, `INVALID_IMAGE` ve `MISSING_PHOTO` için `false`, diğerleri için `true`. PR 2'de `TOO_DARK` da `false` olur.
- Üretir:

  ```kotlin
  internal data class FailureView(
      @StringRes val message: Int,
      val canRetry: Boolean,
      @StringRes val replace: Int,
      @DrawableRes val icon: Int,
  )

  internal fun failureView(problem: ConversionProblem, fromGallery: Boolean): FailureView
  ```

- [ ] **Adım 1: Başarısız testleri yazın**

```kotlin
@Test fun photoProblemsAreNotRetryable() {
    listOf(NO_PERSON, INVALID_IMAGE, MISSING_PHOTO).forEach { assertFalse(it.retryable) }
    listOf(DEVICE, INTERRUPTED, STORAGE, TIMEOUT).forEach { assertTrue(it.retryable) }
}
@Test fun smallPhotoShowsTheNewMessageAndOnlyRetake() {
    val v = failureView(ConversionProblem.INVALID_IMAGE, fromGallery = false)
    assertEquals(R.string.conversion_small_photo, v.message); assertFalse(v.canRetry)
    assertEquals(R.string.retake, v.replace)
}
@Test fun galleryPhotoOffersAnotherPhoto() =
    assertEquals(R.string.pick_another_photo, failureView(ConversionProblem.NO_PERSON, true).replace)
@Test fun deviceProblemOffersRetry() = assertTrue(failureView(ConversionProblem.DEVICE, false).canRetry)
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:testOfflineDebugUnitTest --tests '*ConversionProblemTest' --tests '*FailureViewTest'`
  - Beklenen: derleme hatası.

- [ ] **Adım 3: Kuralı uygulayın**
  - `failureView` bugünkü `when` eşlemesini taşır. Tek fark: `INVALID_IMAGE` yeni `conversion_small_photo` metnine bağlanır ve `conversion_image` silinir.
  - Hata ekranındaki eski `back_to_photo_selection` / `new_photo` düğmesinin yerini `replace` alır; `back_to_photo_selection` metni silinir. `new_photo` kalır (`LocalServerPermission.kt` kullanıyor).
  - Simge:
    - tekrar denenebilir hatalarda `R.drawable.ic_conversion`;
    - fotoğraf kaynaklı hatalarda `R.drawable.ic_camera`.
  - Hata ekranında simge mesajın yanında durur.
  - Düğmeler:
    - "Tekrar dene" dolu düğmesi yalnızca `canRetry` ise görünür.
    - `replace` düğmesi, "Tekrar dene" yoksa dolu, varsa çerçeveli çizilir.

- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut.
  - Beklenen: PASS.

- [ ] **Adım 5: Commit**
  - Mesaj: `fix: fotoğraf kaynaklı hatalarda yalnızca yeniden çekmeyi göster`

### Görev 3: Fotoğraf onay ekranı kalkar

**Dosyalar:**
- Değişen:
  - `app/src/main/java/com/boyamakitabim/app/ui/CameraScreen.kt`
  - `app/src/main/java/com/boyamakitabim/app/ui/BookNavHost.kt`
  - `strings.xml`
- Test: `app/src/testDemo/java/com/boyamakitabim/app/BookNavigationTest.kt`

**Arayüzler:**
- Üretir: `CameraScreen(book: BookViewModel, onTemplates: () -> Unit)`; `onConvert` parametresi kalkar.
- Üretir: `GalleryPicker` artık `internal`.

- [ ] **Adım 1: Demo akış testlerini yeni akışa göre değiştirin**
  - `preparePhoto()`: çekimden sonra `open_coloring` düğmesinin etkinleşmesini bekler.
  - `openColoring()`:
    - `convert_photo`'ya tıklamaz;
    - `line_art` görünür;
    - "Çekilen fotoğrafın önizlemesi" açıklamalı düğüm sayısı 0 olur.
  - `leavingATemplateReturnsToItsCategoryAndPreservesTheSelectedPhoto` silinir; bu akış artık yok.
  - `skippingSave…`, `recreation…` ve `failedCapture…` testlerinde "Tekrar çek"e basmak yerine geri tuşu kullanılır. Beklenen sonuç: `open_settings` görünür ve fotoğraf dosyası yoktur.
  - `unreadablePage…` testi `unreadableResultCanBeRetriedOrReplaced` adını alır:
    1. Sonuç hazırken `coloringPageFile(photo)` dosyasına `"invalid"` yazılır.
    2. `scenario.recreate()`.
    3. `conversion_storage` ile "Tekrar dene" ve "Tekrar çek" görünür.
    4. "Tekrar dene" sonrası `open_coloring` görünür.
    5. Aynı bozma tekrarlanır ve "Tekrar çek"e basılınca fotoğraf silinir.
  - Yeni test:

```kotlin
@Test fun systemBackFromResultReturnsToCameraAndDeletesThePhoto() {
    val photo = preparePhoto()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    awaitEnabled(R.string.open_settings)
    assertFalse(photo.exists())
    compose.waitForIdle(); label(R.string.open_coloring).assertDoesNotExist()
}
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:testDemoDebugUnitTest --tests 'com.boyamakitabim.app.BookNavigationTest'`
  - Beklenen: FAIL.

- [ ] **Adım 3: Akışı değiştirin**
  - `CameraScreen`:
    - `PhotoReview` ve `photo != null` dalı silinir;
    - ekran yalnızca kamerayı ya da izin ekranını çizer.
  - `BookNavHost` içinde, `CAMERA` hedefinde (`val camera by book.camera.collectAsStateWithLifecycle()` ile):

```kotlin
val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
LaunchedEffect(camera.photo, resumed) {
    if (camera.photo != null && resumed && book.draftScreen() !in setOf(Routes.COLORING, Routes.FINISH))
        navigation.navigate(Routes.CONVERSION)
}
```

  - Neden böyle: kamera yalnızca fotoğraf yokken görünür. Tek istisnalar şunlardır:
    - çekimden hemen sonraki an (o zaman sonuca gidilir);
    - taslağın geri yüklenmesi (o işi `LaunchedEffect(navigation)` yapar).
  - `CONVERSION` hedefi:
    - `back` ve kameradan gelen `newPhoto` aynı işi yapar: `model.cancel()`, `book.discardPhoto()`, `popBackStack(Routes.CAMERA, false)`.
    - Sistem geri tuşu da bunu çağırır: `BackHandler(onBack = back)`.
    - Galeriden gelen `newPhoto`, `rememberLauncherForActivityResult(GalleryPicker)` ile seçiciyi açar. Seçim gelirse `model.cancel(); book.importPhoto(uri)` çağrılır. Mevcut `LaunchedEffect(photo) { model.open(photo) }` yeni fotoğrafı dönüştürür. Seçim iptal edilirse sonuç ekranı kalır.
  - `onTemplates` içindeki `rememberDraft(Routes.CAMERA)` dalı silinir.
  - Silinen metinler: `convert_photo`, `photo_preview`, `picked_photo_preview`. `androidTestOffline` içindeki atıfları (`OfflineDrawingTest`) derlenecek kadar güncellenir; akış beklentilerinin geri kalanı Görev 5'te.

- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut.
  - Beklenen: PASS.

- [ ] **Adım 5: Commit**
  - Mesaj: `feat: çekim ya da seçimden sonra dönüşüm hemen başlasın`

### Görev 4: Çok yüzlü kamera kılavuzu (§6.2)

**Dosyalar:**
- Değişen:
  - `app/src/main/java/com/boyamakitabim/app/camera/FaceGuide.kt`
  - `app/src/offline/java/com/boyamakitabim/app/conversion/CameraGuideDetector.kt`
  - `app/src/androidTestOffline/java/com/boyamakitabim/app/LayerGuideDeviceTest.kt` (yalnızca çağrı imzası)
- Test (yeni): `app/src/test/java/com/boyamakitabim/app/camera/FaceGuideTest.kt` (Robolectric, `ConversionTest` ile aynı ek açıklamalar)

**Arayüzler:**
- Üretir: `GuideDetector.locate(gray: ByteArray, w: Int, h: Int): List<RectF>`. Bulunan bütün yüzleri döner, kare boyutuna göre 0–1 aralığında.
- Üretir: `framingHint(faces: List<RectF>): GuideHint`.

- [ ] **Adım 1: Başarısız testleri yazın**

```kotlin
@Test fun noFaceAsksToFind() = assertEquals(GuideHint.FIND, framingHint(emptyList()))
@Test fun singleFaceKeepsTodaysRules() {
    assertEquals(GuideHint.CLOSER, framingHint(listOf(RectF(.45f, .35f, .55f, .55f))))   // yükseklik .20
    assertEquals(GuideHint.READY, framingHint(listOf(RectF(.35f, .25f, .65f, .65f))))
}
@Test fun groupIsReadyWhenEveryFaceIsInside() = assertEquals(GuideHint.READY,
    framingHint(listOf(RectF(.10f, .30f, .20f, .42f), RectF(.70f, .32f, .80f, .44f))))
@Test fun groupWithACutFaceKeepsLooking() = assertEquals(GuideHint.FIND,
    framingHint(listOf(RectF(.10f, .30f, .20f, .42f), RectF(.92f, .32f, 1.05f, .44f))))
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:testOfflineDebugUnitTest --tests '*FaceGuideTest'`
  - Beklenen: derleme hatası.

- [ ] **Adım 3: Uygulayın**
  - `framingHint` kuralı:
    - 0 yüz → `FIND`;
    - 1 yüz → bugünkü kurallar;
    - 2 veya daha fazla yüz → her yüz `0 ≤ left, 0 ≤ top, right ≤ 1, bottom ≤ 1` sağlıyorsa `READY`, değilse `FIND`. "Yaklaş" ve "ortala" denmez.
  - YuNet (`cameraGuideFaces`) ve `PlatformGuideDetector` bütün satırları ya da yüzleri döner. Eşik bugünkü gibi 0,64.
  - `GuideAnalyzer`'a dokunulmaz; yalnızca `framingHint(engine.locate(...))` derlenir.

- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut ve ardından `./gradlew :app:assembleOfflineDebugAndroidTest`.
  - Beklenen: PASS.

- [ ] **Adım 5: Commit**
  - Mesaj: `feat: kamera kılavuzu grup fotoğrafında yaklaş demesin`

### Görev 5: Eski arayüz testleri, K15 ve PR 1 doğrulaması

**Dosyalar:**
- Değişen:
  - `app/src/androidTestOffline/java/com/boyamakitabim/app/StudioDeviceTest.kt`
  - `app/src/androidTestOffline/java/com/boyamakitabim/app/OfflineDrawingTest.kt`

- [ ] **Adım 1: Testleri güncelleyin**
  - `StudioDeviceTest.kt:131-135`: `LOW` ve `HIGH` sayfalarının farklı olmasını bekleyen `assertFalse` silinir (K15).
  - `OfflineDrawingTest`:
    - `paintSelectedPhoto` `convert_photo`'ya tıklamaz.
    - Detay kaydırıcısı bölümünün Görev 1'de silindiği doğrulanır.
    - Başlığa uzun basış ve `stage_mask` kontrolü kalır; testler debug derlemede koşuyor.
    - Deklanşör ve galeri akışlarında "Tekrar çek" ya da "Başka fotoğraf seç" artık sonuç ekranında beklenir.
    - Kaldırılan metin kimliklerine atıf kalmadığı doğrulanır: `rg "convert_photo|photo_preview|drawing_detail|compare_versions" app/src` boş döner.

- [ ] **Adım 2: Bütün testleri çalıştırın**
  - Komutlar:
    - `./gradlew :app:testOfflineDebugUnitTest :app:testDemoDebugUnitTest :app:lintOfflineRelease`
    - `./gradlew :app:connectedOfflineDebugAndroidTest`
  - Beklenen: birim testleri ve lint yeşil. Cihaz testlerinde, bilerek atlananlar dışında 0 kırmızı.

- [ ] **Adım 3: Emülatörde elle bakın**
  - Komut: `./gradlew :app:installOfflineDebug`
  - Beklenen:
    1. Çekimden sonra doğrudan "Boyama sayfan hazırlanıyor…" ekranı geliyor.
    2. Sonuç ekranında yalnızca çizim, "Boyayalım!" ve "Tekrar çek" var.
    3. Geri tuşu kameraya dönüyor.

- [ ] **Adım 4: Commit ve PR**
  - Commit mesajı: `test: kaldırılan ekranların testlerini güncelle (K15)`
  - PR: `gh pr create --base sila --title "Sade fotoğraf akışı (Motor v2, 1/3)"`
  - PR açıklaması:
    - kapanan maddeler: K9, K11, K12, K15, K6'nın ara aşama kısmı;
    - test sonuçları.

---

# PR 2: `motor-v2/2-yeni-motor`

PR 1 `sila`'ya girdikten sonra başlanır. Başlangıç:

```bash
git switch sila && git pull && git switch -c motor-v2/2-yeni-motor
```

### Görev 6: Test seti ve eski motor için süre tabanı

**Dosyalar:**
- Yeni klasör: `app/src/androidTestOffline/assets/portraits/`. İçeriği:
  - `server/tests/fixtures/*.jpg` dosyalarının kopyası: `astronaut`, `ginsburg`, `grace-hopper`, `hadfield`, `jemison`.
  - 5 aile fotoğrafı: `aile-blaha`, `aile-stafford`, `aile-haise`, `aile-slayton`, `aile-cooper`. Kaynaklar [`KAYNAKLAR.md`](cizim-motoru-v2-deneme/KAYNAKLAR.md) dosyasındaki Commons sayfaları; uzun kenar 1536 px.
  - En az 5 çocuk fotoğrafı: `cocuk-1.jpg` … `cocuk-5.jpg`.
  - 8 ya da daha fazla kişilik bir grup fotoğrafı: `kalabalik.jpg`.
  - İnsansız bir manzara: `manzara.jpg`.
  - Bütün yeni fotoğraflar kamu malı ya da açık lisanslı olur.
- Yeni dosyalar:
  - `app/src/androidTestOffline/assets/portraits/KAYNAKLAR.md`: dosya, kaynak adresi, yazar, lisans.
  - `app/src/androidTestOffline/java/com/boyamakitabim/app/TestPortraits.kt`
  - `app/src/androidTestOffline/java/com/boyamakitabim/app/EngineTimingDeviceTest.kt`
- Değişen:
  - `app/build.gradle.kts`: satır 42'deki `server/tests/fixtures` `srcDir` satırı silinir.
  - Eski adlarla fotoğraf açan testler.

**Arayüzler:**
- Üretir (`TestPortraits.kt`):

  ```kotlin
  internal object TestPortraits {
      val names: List<String>            // portraits/*.jpg; "manzara" hariç, alfabetik
      fun copy(name: String): File       // test APK'sından targetContext.cacheDir'e kopya
      fun outputDir(name: String): File  // targetContext.getExternalFilesDir(name), boşaltılmış
  }
  ```

- [ ] **Adım 1:** Fotoğrafları ve `KAYNAKLAR.md` dosyasını ekleyin.
- [ ] **Adım 2:** `build.gradle.kts` satırını silin. Eski fotoğraf açan testlerde `assets.open("$name.jpg")` çağrısını `"portraits/$name.jpg"` yapın (`rg 'assets.open\(' app/src/androidTestOffline`).
- [ ] **Adım 3: `EngineTimingDeviceTest.timesBothEngines` testini yazın**
  - Her fotoğraf için eski motor şöyle ölçülür: `(createCartoonConverter(ctx) as ComparableCartoonConverter).prepareVersion(photo, dir, PortraitVersion.NATURAL)`.
  - Sonuç `outputDir("timing")/timing.tsv` dosyasına `old\t<ad>\t<ms>` satırları olarak yazılır.
- [ ] **Adım 4: Çalıştırıp sonucu çekin**
  - Komutlar:

    ```bash
    ./gradlew :app:installOfflineDebug :app:installOfflineDebugAndroidTest
    adb shell am instrument -w -e class com.boyamakitabim.app.EngineTimingDeviceTest com.boyamakitabim.app.test/androidx.test.runner.AndroidJUnitRunner
    adb pull /sdcard/Android/data/com.boyamakitabim.app/files/timing app/build/olcum
    ```

  - Beklenen: `OK (1 test)` ve `app/build/olcum/timing.tsv` içinde her fotoğraf için bir `old` satırı.
- [ ] **Adım 5:** `./gradlew :app:connectedOfflineDebugAndroidTest` yeşil olur; eski testler yeni yoldan fotoğraf okuyor.
- [ ] **Adım 6: Commit**
  - Mesaj: `test: motor test setini ve süre ölçümünü ekle`

### Görev 7: Sayfa geometrisi ve sabitler

**Dosyalar:**
- Yeni: `app/src/offline/java/com/boyamakitabim/app/conversion/SketchGeometry.kt`
- Test (yeni): `app/src/testOffline/java/com/boyamakitabim/app/conversion/SketchGeometryTest.kt` (düz JUnit, OpenCV yok)

**Arayüzler:**
- Üretir:

```kotlin
internal object SketchSettings {
    const val PAGE_SHORT = 1152; const val PAGE_LONG = 1536; const val PAGE_MARGIN = 56
    const val LANDSCAPE_RATIO = 1.05; const val CROP_MARGIN = 0.06
    const val PERSON_KEEP_RATIO = 0.04; const val PERSON_MIN_SHARE = 0.018
    const val WORK_LONG = 1024; const val BODY_INK = 0.55f
    const val FACE_SCORE = 0.7f; const val FACE_SIDE = 0.25; const val FACE_TOP = 0.35; const val FACE_BOTTOM = 0.20
    const val CLOSE_UP_LONG = 512; const val FACE_INK = 0.45f; const val FACE_SPECK = 40; const val MAX_CLOSE_UPS = 6
    const val HOLLOW = 9; const val SPECK = 90; const val CLOTHES_CLUTTER = 600
    const val OUTLINE = 7; const val INNER = 3; const val PAPER_ISLAND = 260; const val BIG_REGION = 1500
    const val DARK_MEAN = 40.0
}
internal data class PixelBox(val left: Int, val top: Int, val right: Int, val bottom: Int)  // right/bottom hariç
internal data class PageLayout(val width: Int, val height: Int, val scale: Double,
    val left: Int, val top: Int, val drawnWidth: Int, val drawnHeight: Int)
internal fun cropAround(person: PixelBox, imageWidth: Int, imageHeight: Int): PixelBox
internal fun pageLayout(cropWidth: Int, cropHeight: Int): PageLayout
internal fun workSize(width: Int, height: Int, longSide: Int): Pair<Int, Int>  // kenarlar 8'in katı, en az 8
internal fun closeUpBox(face: PixelBox, crop: PixelBox): PixelBox?            // kırpıntıyla kesişmiyorsa null
internal fun largestFaces(faces: List<PixelBox>): List<PixelBox>             // alana göre en büyük MAX_CLOSE_UPS
internal fun keptPeople(areas: List<Int>): List<Int>                          // en büyüğün ≥ %4'ü olan indeksler
```

- [ ] **Adım 1: Başarısız testleri yazın** (değerler `lineart.py`'den)

```kotlin
@Test fun cropAddsSixPercentAndStaysInsideThePhoto() {
    assertEquals(PixelBox(88, 176, 312, 624), cropAround(PixelBox(100, 200, 300, 600), 1000, 1000))
    assertEquals(PixelBox(0, 0, 530, 530), cropAround(PixelBox(0, 0, 500, 500), 1000, 1000))
}
@Test fun wideGroupGetsALandscapePage() {
    assertEquals(PageLayout(1536, 1152, 1.04, 196, 56, 1144, 1040), pageLayout(1100, 1000))
    assertEquals(1152, pageLayout(1050, 1000).width)            // 1,05 sınırı dikey kalır
}
@Test fun tallFullBodyGetsAPortraitPageWithinMargins() {
    val p = pageLayout(300, 2000)
    assertEquals(listOf(1152, 1536, 469, 56, 1424), listOf(p.width, p.height, p.left, p.top, p.drawnHeight))
}
@Test fun workSizeIsAMultipleOfEight() = assertEquals(680 to 1024, workSize(1000, 1500, 1024))
@Test fun faceBoxGrowsByTheDesignRatios() =
    assertEquals(PixelBox(75, 65, 225, 220), closeUpBox(PixelBox(100, 100, 200, 200), PixelBox(0, 0, 1000, 1000)))
@Test fun faceAtPhotoEdgeIsClippedToTheCrop() =
    assertEquals(PixelBox(0, 0, 65, 77), closeUpBox(PixelBox(-10, 5, 50, 65), PixelBox(0, 0, 400, 400)))
@Test fun onlyTheSixLargestFacesGetCloseUps() // kenarları 10, 20 … 80 olan 8 kare → kenarlar 80, 70, 60, 50, 40, 30
@Test fun smallPeopleAreDropped() = assertEquals(listOf(0, 1), keptPeople(listOf(10_000, 500, 300)))
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:testOfflineDebugUnitTest --tests '*SketchGeometryTest'`
  - Beklenen: derleme hatası.
- [ ] **Adım 3: Fonksiyonları uygulayın**
  - Hesaplar `lineart.py` ile birebir aynıdır: tamsayıya kesme ve ortalamada tamsayı bölme.
  - `PageLayout.scale` değeri `min((W-112)/w, (H-112)/h)` olur.
- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut.
  - Beklenen: PASS.
- [ ] **Adım 5: Commit**
  - Mesaj: `feat: yeni motor için sayfa geometrisi`

### Görev 8: Model sarmalayıcıları ve `opensketch.onnx`

**Dosyalar:**
- Yeni:
  - `app/src/offline/assets/models/opensketch.onnx`
  - `app/src/offline/java/com/boyamakitabim/app/conversion/LineModel.kt`
  - `app/src/offline/java/com/boyamakitabim/app/conversion/PeopleSegmenter.kt`
  - `app/src/offline/java/com/boyamakitabim/app/conversion/FaceFinder.kt`
- Değişen:
  - `app/src/offline/assets/notices/informative-drawings.txt`: opensketch satırı ve sabit commit.
  - Kök `README.md`: model tablosuna `opensketch.onnx` satırı.
- Test (yeni): `app/src/androidTestOffline/java/com/boyamakitabim/app/SketchPartsDeviceTest.kt`

**Arayüzler:**
- Tüketir: `PixelBox`, `SketchSettings`, `keptPeople` (Görev 7).
- Tüketir: `NativeImages` ve `PortraitModels(assets).partScores(bgr)` (mevcut).
- Üretir:

```kotlin
internal class LineModel(path: String) : AutoCloseable {
    fun paper(bgr: Mat, images: NativeImages): Mat   // girdi kenarları 8'in katı; çıktı CV_32F, 1 = kâğıt
}
internal class PeopleSegmenter(private val assets: AssetManager) {
    fun labels(bgr: Mat, images: NativeImages): Mat  // CV_8U, 0..5, fotoğraf boyutunda
    fun people(labels: Mat, images: NativeImages): Mat // CV_8U 0/255; kimse yoksa ConversionException(NO_PERSON)
}
internal class FaceFinder(path: String) : AutoCloseable {
    fun find(bgr: Mat): List<PixelBox>               // skor ≥ FACE_SCORE, alana göre büyükten küçüğe
}
```

- [ ] **Adım 1: Modeli indirip doğrulayın**
  - Komut: `curl -L -o app/src/offline/assets/models/opensketch.onnx <Genel kısıtlardaki adres>` ve ardından `shasum -a 256` ile karşılaştırma.
  - Beklenen: `e4abb684…812cad`.
- [ ] **Adım 2: Başarısız cihaz testlerini yazın**
  - Modeller `targetContext.assets` içinden `cacheDir`'e kopyalanıp yoldan açılır.

```kotlin
@Test fun blankImageIsAllPaper()          // 64×64 beyaz → Core.mean(paper) > 0.9
@Test fun portraitGetsSomeInk()           // astronaut, workSize(…, 1024): paper < 0.55 oranı 0.01..0.40
@Test fun everyFamilyFaceIsInsideThePeopleMask() // aile-haise: find() ≥ 5 yüz; her yüzün merkezinde mask == 255
@Test fun landscapeHasNobody()            // manzara: people() → ConversionException, problem == NO_PERSON
```

- [ ] **Adım 3: Testlerin başarısız olduğunu görün**
  - Komut: `./gradlew :app:connectedOfflineDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.boyamakitabim.app.SketchPartsDeviceTest`
  - Beklenen: derleme hatası.
- [ ] **Adım 4: Sarmalayıcıları uygulayın**
  - `LineModel`:
    - `ContourModel` gibi çalışır, ama boyutu girdiden alır;
    - girdi BGR'den RGB'ye çevrilir, NCHW biçiminde ve [0,1] aralığında.
  - `labels`:
    - 6 sınıf puanının her biri fotoğraf boyutuna `INTER_LINEAR` ile büyütülür;
    - her piksel en yüksek puanlı sınıfı alır.
  - `people`, şu sırayla:
    1. sıfır olmayan sınıflar alınır;
    2. 5×5 dikdörtgen çekirdekle açma yapılır;
    3. bağlı bileşenler bulunur; `keptPeople` ile süzülür;
    4. 9×9 kapama yapılır.
    - En büyük bileşen görüntünün `PERSON_MIN_SHARE` oranından küçükse ya da hiç bileşen yoksa `NO_PERSON` atılır.
  - `FaceFinder`: `FaceDetectorYN.create(path, "", Size(320.0, 320.0), FACE_SCORE)`; her çağrıda `setInputSize(bgr.size())`.
- [ ] **Adım 5: Testlerin geçtiğini görün**
  - Komut: Adım 3'teki komut.
  - Beklenen: PASS.
- [ ] **Adım 6: Commit**
  - Mesaj: `feat: opensketch çizgi modeli, kişi ayırıcı ve yüz bulucu`

### Görev 9: Temizlik ve kapalı bölge adımları

**Dosyalar:**
- Yeni: `app/src/offline/java/com/boyamakitabim/app/conversion/SketchCleanup.kt`
- Test (yeni): `app/src/androidTestOffline/java/com/boyamakitabim/app/SketchCleanupDeviceTest.kt`

**Arayüzler:**
- Mürekkep gösterimi: CV_8U, 255 = mürekkep, 0 = kâğıt. Bütün fonksiyonlar girdiyi yerinde değiştirir.

```kotlin
internal fun NativeImages.box(size: Int): Mat                       // MORPH_RECT çekirdek
internal fun NativeImages.hollow(ink: Mat, kernel: Int)              // ink &= ~dilate(erode(ink, k), 3×3)
internal fun NativeImages.dropSpecks(ink: Mat, minArea: Int)         // 8-bağlı bileşen
internal fun NativeImages.dropClothesClutter(ink: Mat, clothes: Mat) // clothes 9×9 aşındırılır; < SPECK silinir;
                                                                     // < CLOTHES_CLUTTER ve tamamı kıyafette olan silinir
internal fun NativeImages.closeRegions(ink: Mat, pageLabels: Mat)    // median 9; iç sınır 3×3, dış hat gradyan + 7×7
internal fun NativeImages.fillPaperIslands(ink: Mat): Int            // 4-bağlı kâğıt < PAPER_ISLAND → mürekkep;
                                                                     // dönüş: ≥ BIG_REGION kâğıt bölgesi sayısı
```

- [ ] **Adım 1: Yapay görüntülerle başarısız testleri yazın**

```kotlin
@Test fun hollowLeavesAnOutline()       // 100×100, (30,30)-(70,70) dolu → (50,50) = 0, (30,50) = 255
@Test fun specksAndShirtPrintsGo()      // tamamen kıyafet maskesinde: 10×10 blok silinir, 5×5 silinir, 30×30 kalır;
                                        // maskenin yarısı kıyafet olan 10×10 blok kalır
@Test fun tinyPaperIslandsAreFilled()   // tam mürekkep içinde 15×15 delik dolar, 20×20 delik kalır; 50×50 delik → dönüş 1
@Test fun regionsAreClosedBetweenParts()// etiket: sol yarı 1, sağ yarı 4, kenar 0 → x = 50 sütunu ve dış halka mürekkep
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `…-Pandroid.testInstrumentationRunnerArguments.class=com.boyamakitabim.app.SketchCleanupDeviceTest`
  - Beklenen: derleme hatası.
- [ ] **Adım 3: Uygulayın**
  - Sıra ve çekirdekler `lineart.py` ile aynıdır.
  - `dropClothesClutter` sonunda `dilate 3×3` ve `close 5×5` uygulanır.
- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut.
  - Beklenen: PASS.
- [ ] **Adım 5: Commit**
  - Mesaj: `feat: yeni motorun temizlik ve bölge kapatma adımları`

### Görev 10: `SketchEngine` (tasarımın §6.3 hattı)

**Dosyalar:**
- Yeni: `app/src/offline/java/com/boyamakitabim/app/conversion/SketchEngine.kt`
- Değişen:
  - `app/src/main/java/com/boyamakitabim/app/conversion/DrawingStages.kt`
  - `app/src/offline/java/com/boyamakitabim/app/conversion/ConfiguredConverter.kt`: `modelFile`, `Context` alan özel bir üst düzey fonksiyon olur ve `PhoneConverter` onu çağırır.
- Test (yeni): `app/src/androidTestOffline/java/com/boyamakitabim/app/SketchEngineDeviceTest.kt`

**Arayüzler:**
- Tüketir: Görev 7, 8 ve 9; `writeStage` (mevcut).
- Üretir (`DrawingStages.kt` içinde): `internal fun referenceFile(stages: File) = File(stages, "reference.jpg")`.
- Üretir (`ConfiguredConverter.kt` içinde): `internal fun createSketchEngine(context: Context): SketchEngine`. Model dosyaları `modelFile("opensketch", "e4abb684", 8602686)` ve `modelFile("face", "8f2383e4", 232589)` ile açılır; testler motoru bununla kurar.
- Üretir:

```kotlin
internal data class SketchResult(val layout: PageLayout, val crop: PixelBox, val faces: List<PixelBox>) // faces: yakın planı yapılanlar
internal class SketchEngine(segmenter: PeopleSegmenter, faces: FaceFinder, lines: LineModel) : AutoCloseable {
    fun draw(photo: File, directory: File, debugStages: Boolean, checkActive: () -> Unit): SketchResult
}
```

`draw` şu dosyaları yazar:
- `DrawingDetail.MEDIUM.page(directory)`: sayfa PNG'si;
- `referenceFile(directory)`: kişi dışı beyaza boyanmış kırpıntı, sayfa boyutunda ve sayfayla hizalı;
- yalnızca `debugStages` ise ara aşamalar: `MASK`, `CLASSES`, `SUBJECT`, `CONTOURS`, `FACE`, `CLEAN`, `BOUNDARIES`.

- [ ] **Adım 1: Başarısız testleri yazın**

```kotlin
@Test fun singlePortraitGivesAPortraitPage()    // astronaut: 1152×1536; (0,0) beyaz; 1..254 gri piksel var; referans 1152×1536
@Test fun wideFamilyGivesALandscapePage()       // aile-blaha: 1536×1152; result.faces.size ≥ 3
@Test fun cancellationStopsBetweenSteps()       // checkActive 3. çağrıda CancellationException → draw onu atar; sayfa dosyası yok
@Test fun stagesAreWrittenOnlyWhenAsked()       // debugStages=false → klasörde yalnızca sayfa ve referans
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: `…class=com.boyamakitabim.app.SketchEngineDeviceTest`
  - Beklenen: derleme hatası.
- [ ] **Adım 3: Hattı uygulayın**
  - Adım sırası `lineart.py`'deki `page()` ile aynıdır:
    1. **Girdi doğrulama** (bugünkü kurallar):
       - boş görüntü, kısa kenarı 40 px'ten küçük ya da uzun kenarı 2048 px'ten büyük → `INVALID_IMAGE`;
       - standart sapma 3'ten küçük → `NO_PERSON`.
    2. **Kişi ayırma:** `labels` → `people`.
    3. **Kırpma:** `cropAround`; kişi dışı beyaza boyanır.
    4. **Yerleşim:** `pageLayout`.
    5. **Gövde çizgileri:** `workSize` boyutunda `paper`; çizim boyutuna `INTER_CUBIC` ile büyütülür; `BODY_INK` eşiği.
    6. **Yüz yakın planları:** `largestFaces(find(bgr))` → `closeUpBox`.
       - Sayfadaki kutusu 12 px'ten küçük olan yüz atlanır.
       - Kalan her yüz şu sırayla çizilir:
         1. kırpıntı (kişi dışı beyaz), uzun kenarı `CLOSE_UP_LONG`, kenarlar 8'in katı;
         2. `FACE_INK` eşiği;
         3. `hollow(…, 9)`;
         4. `dropSpecks(FACE_SPECK)`;
         5. `dilate 3×3`;
         6. sayfa kutusuna `INTER_AREA` ile küçültme, 0,3 eşiği;
         7. elips içine yapıştırma.
    7. **Kalın kütleler:** `hollow(HOLLOW)`.
    8. **Kapalı bölgeler:** `closeRegions`.
    9. **Kırıntılar:** `dropClothesClutter`.
    10. **Kâğıt adacıkları:** `fillPaperIslands`.
    11. **Çıktı:** `255 − ink`, `GaussianBlur(σ = 1.1)`, PNG.
  - Her numaralı adım arasında `checkActive()` çağrılır.
  - Bütün `Mat`'ler bir `NativeImages().use {}` içinde tutulur.
- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komut.
  - Beklenen: PASS.
- [ ] **Adım 5: Commit**
  - Mesaj: `feat: herkesi çizen yeni sayfa hattı`

### Görev 11: Uygulamaya bağlama

**Dosyalar:**
- Değişen:
  - `app/src/offline/java/com/boyamakitabim/app/conversion/ConfiguredConverter.kt`
  - `app/src/main/java/com/boyamakitabim/app/conversion/ConversionViewModel.kt`
  - `app/src/main/java/com/boyamakitabim/app/ui/ColoringScreen.kt`
  - `OfflineDrawingTest.kt`

**Arayüzler:**
- Tüketir: `createSketchEngine(context)` (Görev 10).
- Üretir: `PhoneConverter.prepare(photo, directory)` yeni motoru kullanır.
- `prepareVersion(…)` eski motoru kullanmaya devam eder; yalnızca karşılaştırma ve süre ölçümü içindir.

- [ ] **Adım 1: `PhoneConverter`'ı değiştirin**
  - `ComparableCartoonConverter`'ın varsayılan `prepare`'ı geçersiz kılınır. Yeni `prepare` şunları yapar:
    - aynı `inference` kilidini ve aynı hata eşlemesini kullanır (`CvException`, `OrtException`, `IllegalStateException`, `UnsatisfiedLinkError` → `DEVICE`);
    - `sketch ?: createSketchEngine(app)` motorunu kullanır;
    - `draw(photo, directory, BuildConfig.DEBUG, job::ensureActive)` çağırır.
  - `releaseIdle` iki motoru da kapatır.
- [ ] **Adım 2: Önbelleği ve örnek resmi güncelleyin**
  - `DRAWING_REVISION = "sketch-1"`: eski önbellekli sayfalar yeniden üretilir.
  - `ColoringScreen` örnek resmi `referenceFile(stagesDirectory(photo)).takeIf { it.isFile }` olur. `reference-character` ve `CARTOON` okuması silinir.
- [ ] **Adım 3: Eski motora özgü beklentileri silin**
  - Görev 5'teki tam cihaz testi koşusu yapılır.
  - `OfflineDrawingTest` içinde yeni motorla kırmızıya dönen eski motor beklentileri silinir; örneğin sabit bölge sayıları. Bunların yerini Görev 13'teki kabul testleri alır.
  - Silinen her doğrulama PR açıklamasında listelenir.
- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komutlar:
    - `./gradlew :app:testOfflineDebugUnitTest :app:connectedOfflineDebugAndroidTest`
    - `./gradlew :app:installOfflineDebug` ve emülatörde bir fotoğraf.
  - Beklenen:
    - testler yeşil;
    - sayfa yeni motorla geliyor;
    - boyamada "Örnek resim" fotoğrafın kendisini gösteriyor;
    - "Göz akı ve dişler beyaz kalsın" anahtarı görünmüyor (yeni motor `partition.bin` yazmıyor).
- [ ] **Adım 5: Commit**
  - Mesaj: `feat: uygulama yeni çizim motorunu kullansın`

### Görev 12: Karanlık fotoğraf (K13), olumsuz senaryolar ve yarıda kesme

**Dosyalar:**
- Değişen:
  - `CartoonConverter.kt`: `TOO_DARK`.
  - `ConversionScreen.kt`: `failureView`.
  - `strings.xml`: `conversion_too_dark`.
  - `SketchEngine.kt`
  - `ConversionProblemTest.kt` ve `FailureViewTest.kt`
- Test (yeni): `app/src/androidTestOffline/java/com/boyamakitabim/app/NegativePhotosDeviceTest.kt`

**Arayüzler:**
- Üretir: `ConversionProblem.TOO_DARK`, `retryable == false`.
- Kural: `people` maskesi içindeki gri ortalama `DARK_MEAN` değerinden küçükse `TOO_DARK` atılır.

- [ ] **Adım 1: Başarısız testleri yazın**
  - JVM: `assertFalse(TOO_DARK.retryable)` ve `failureView(TOO_DARK, false).message == R.string.conversion_too_dark`.
  - Cihaz testleri `createCartoonConverter(ctx) as StagedCartoonConverter` üzerinden `prepare` çağırır:

```kotlin
@Test fun landscapeHasNoPerson()      // manzara → NO_PERSON
@Test fun flatColourHasNoPerson()     // 800×600 düz gri JPEG → NO_PERSON
@Test fun tinyPhotoIsInvalid()        // 30×36 → INVALID_IMAGE
@Test fun brokenFileIsInvalid()       // rastgele 2 KB, .jpg → INVALID_IMAGE
@Test fun darkPhotoIsTooDark()        // astronaut, pikseller × 0.12 → TOO_DARK
@Test fun cancellingMidConversionLeavesNoWorkFiles() // ConversionViewModel + gerçek dönüştürücü: open(astronaut),
    // 300 ms sonra cancel(); photo.parentFile'da "*-work-*" yok; ikinci open() → Ready
```

- [ ] **Adım 2: Testlerin başarısız olduğunu görün**
  - Komut: JVM ve `…class=com.boyamakitabim.app.NegativePhotosDeviceTest`.
  - Beklenen: FAIL.
- [ ] **Adım 3: Uygulayın**
  - Karanlık kontrolü, sayfa kurulmadan önce (Görev 10, 2. adımdan sonra) yapılır.
- [ ] **Adım 4: Testlerin geçtiğini görün**
  - Komut: Adım 2'deki komutlar.
  - Beklenen: PASS.
- [ ] **Adım 5: Commit**
  - Mesaj: `feat: karanlık fotoğrafta boş sayfa yerine uyarı (K13)`

### Görev 13: Kabul testleri, yatay sayfa ve süre karşılaştırması

**Dosyalar:**
- Yeni: `app/src/androidTestOffline/java/com/boyamakitabim/app/SketchAcceptanceDeviceTest.kt`
- Değişen:
  - `EngineTimingDeviceTest.kt`
  - `app/src/test/java/com/boyamakitabim/app/painting/PaintDocumentTest.kt`

- [ ] **Adım 1: Kabul testini yazın** (`everyPortraitPassesTheChecks`)
  - `TestPortraits.names` listesindeki her fotoğraf için `createSketchEngine(ctx).draw(…)` çalıştırılır.
  - Hatalar fotoğraf adıyla toplanır ve tek bir `fail` mesajında verilir.

| Kontrol | Ölçüt |
|---|---|
| Her yüz çizili | Her `result.faces` kutusu sayfaya taşınır: `left + (x − crop.left) × scale`. Mürekkep oranı %3–%35 |
| Leke yok | Mürekkep 9×9 aşındırıldıktan sonra kalan alan < 200 px |
| Bölgeler | 4-bağlı kâğıt bileşenlerinde ≥ 1500 px olanların sayısı 6–60. Sayfa kenarına değen kâğıt bileşeni tam 1 tane |
| Kalabalık (N7) | `kalabalik.jpg` için `result.faces.size == 6` |

- [ ] **Adım 2: Yatay sayfa testini yazın** (inceleme odağı 5)

```kotlin
@Test fun landscapePageOpensFillsAndMerges() = runBlocking {
    // 1536×1152 beyaz sayfa, x = 768'de siyah dikey çizgi → coloringPageFile(photo)
    val doc = PaintDocument.open(photo)
    assertEquals(1536, doc.width); assertEquals(1152, doc.height)
    doc.edit(PaintEdit.Fill(10, 10, Color.RED))
    val merged = doc.merged()
    assertEquals(1536, merged.width); assertEquals(Color.RED, merged.getPixel(10, 10))
    assertEquals(Color.WHITE, merged.getPixel(1000, 10))
}
```

- [ ] **Adım 3: Süre karşılaştırmasını ekleyin**
  - `EngineTimingDeviceTest` aynı fotoğraf için yeni motoru da ölçer (`prepare`) ve `new` satırları yazar.
  - Her fotoğrafta `new ≤ 1.5 × old` doğrulanır.
- [ ] **Adım 4: Çalıştırın**
  - Komutlar:
    - `./gradlew :app:testOfflineDebugUnitTest --tests '*PaintDocumentTest'`
    - Görev 6, Adım 4'teki `am instrument` komutu; sınıf `SketchAcceptanceDeviceTest`, sonra `EngineTimingDeviceTest`.
  - Beklenen: PASS.
  - Süre ölçütü tutmazsa tasarımın §6.5 sırası izlenir. Her değişiklikten sonra kabul ve süre testleri yeniden koşar.
    1. `LineModel` oturumunda `SessionOptions.addXnnpack(mapOf("intra_op_num_threads" to "4"))`;
    2. `MAX_CLOSE_UPS` düşürülür;
    3. `WORK_LONG` 896'ya, sonra 768'e indirilir.
- [ ] **Adım 5: Commit**
  - Mesaj: `test: yeni motor kabul testleri ve süre karşılaştırması`

### Görev 14: Karşılaştırma sayfası ve göz kontrolü (kapı)

**Dosyalar:**
- Yeni: `app/src/androidTestOffline/java/com/boyamakitabim/app/ComparisonSheetDeviceTest.kt`
- Değişen: `docs/tasarim/cizim-motoru-v2-deneme/sheet.py`

- [ ] **Adım 1: Karşılaştırma testini yazın**
  - Test yalnızca `-e sheet 1` argümanıyla çalışır; yoksa `assumeTrue` ile atlanır.
  - Her fotoğraf için eski sayfa (`prepareVersion(NATURAL)`) `outputDir("comparison")/mevcut/<ad>.png` dosyasına, yeni sayfa (`prepare`) `…/yeni/<ad>.png` dosyasına yazılır.
- [ ] **Adım 2: `sheet.py`'yi uyarlayın**
  - Sütunlar: `photo` / `mevcut` "Bugünkü motor" / `yeni` "Yeni motor".
  - Satırlar: fotoğraf klasöründeki bütün `.jpg` dosyaları, `manzara` hariç, alfabetik.
- [ ] **Adım 3: Sayfayı üretin**

```bash
adb shell am instrument -w -e sheet 1 -e class com.boyamakitabim.app.ComparisonSheetDeviceTest com.boyamakitabim.app.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/com.boyamakitabim.app/files/comparison app/build/karsilastirma
python3 -I docs/tasarim/cizim-motoru-v2-deneme/sheet.py app/src/androidTestOffline/assets/portraits app/build/karsilastirma app/build/karsilastirma/index.html
```

- [ ] **Adım 4: Kapı: Sıla'nın göz kontrolü**
  - Sıla `index.html` dosyasına bakar. Onay ya da ret `docs/DENETIM.md` §5'e tarihle yazılır.
  - **Ret:** Tasarımın §6.6'sı izlenir. Ayar yapılır, Adım 3 tekrarlanır. PR 3 açılmaz.
- [ ] **Adım 5: Gerçek telefon ölçümü**
  - Telefon bulunduğunda `EngineTimingDeviceTest` o telefonda koşar.
  - Hedefler: tek kişi ≤ 5 sn, `aile-haise` ≤ 10 sn. Üst seviye telefonda hedef yarıya iner.
  - Sonuç DENETIM'e yazılır.
  - Göz kontrolünü geçen bir ayarla hedefler tutmuyorsa, ölçüm telefonundaki tavan 15 sn'dir (tasarım §6.5).
  - Telefon yoksa bu adım "yayına hazır" listesinde açık kalır ve PR 2'yi bekletmez.
- [ ] **Adım 6: Commit ve PR**
  - Commit mesajı: `test: eski ve yeni motor karşılaştırma sayfası`
  - EKSIKLER'de K5 ve K13 "PR 2 ile kapandı" olarak işaretlenir.
  - PR: `gh pr create --base sila --title "Yeni çizim motoru (Motor v2, 2/3)"`

---

# PR 3: `motor-v2/3-eski-motoru-sil`

Yalnızca Görev 14'teki göz kontrolü onaylandıktan sonra başlanır. Başlangıç:

```bash
git switch sila && git pull && git switch -c motor-v2/3-eski-motoru-sil
```

### Görev 15: Ortak yardımcıları taşıma

Bu görev yalnızca dosya taşır; davranış değişmez.

**Dosyalar:**
- Yeni:
  - `app/src/offline/java/com/boyamakitabim/app/conversion/NativeImages.kt`: `NativeImages` (`CharacterContours.kt`'den) ve `writeStage` (`PhoneDrawingEngine.kt`'den).
  - `app/src/offline/java/com/boyamakitabim/app/conversion/LiteModels.kt`: `LocalLiteModel` ve `modelWeights` (`StudioModels.kt`'den).
- Değişen: `PeopleSegmenter.kt`. `PortraitModels.run` gövdesi ve `partScores` buraya taşınır; `PeopleSegmenter` artık `PortraitModels`'ı kullanmaz.

- [ ] **Adım 1:** Taşıyın. `emptyPage()` ve `PAPER`'a bağlı üyeler yalnızca eski motorda kullanılıyorsa taşınmaz.
- [ ] **Adım 2:** Görev 8, 9, 10 ve 12'nin cihaz testleri yeşil kalır.
- [ ] **Adım 3: Commit**
  - Mesaj: `refactor: yeni motorun kullandığı yardımcıları ayrı dosyalara taşı`

### Görev 16: Eski motoru, modelleri ve testlerini silme

**Dosyalar:**
- **Silme sonrası** `app/src/offline/java/com/boyamakitabim/app/conversion/` klasöründe yalnızca şunlar kalır:
  - `ConfiguredConverter.kt`, `CameraGuideDetector.kt`;
  - `NativeImages.kt`, `LiteModels.kt`;
  - `LineModel.kt`, `PeopleSegmenter.kt`, `FaceFinder.kt`;
  - `SketchGeometry.kt`, `SketchCleanup.kt`, `SketchEngine.kt`.
- **Silinen modeller ve notlar:**
  - `models/cartoon.onnx`, `models/contour.onnx`, `models/landmarks.tflite`;
  - `notices/animegan.txt`.
- **Silinen testler:**
  - `PortraitAcceptanceDeviceTest`, `PortraitExpressionTest`, `VectorInkDeviceTest`, `StudioDeviceTest`, `ComparisonSheetDeviceTest`;
  - `testOffline/.../FacePoseTest`;
  - `LayerGuideDeviceTest.precisePaintingOnTheSevenPages`, eski motora ya da `partition.bin`'e bağlıysa. `actualGuideAndCameraPreviews` kalır.
- **Değişen:**
  - `ConfiguredConverter.kt`: `PhoneConverter : StagedCartoonConverter`; `loadModels` ve `prepareVersion` silinir.
  - `EngineTimingDeviceTest.kt`: yalnızca `new` ölçülür.
  - `DrawingInformation.kt` (`AboutModels` listesi):
    - "AnimeGANv3" satırı silinir;
    - MediaPipe satırı "MediaPipe · SelfieMulticlass (256 × 256)" olur.

- [ ] **Adım 1:** Silin. Kalan dosyalarda eski sınıflara atıf kalmadığını `rg` ile doğrulayın.
- [ ] **Adım 2: Doğrulayın**
  - Komutlar:
    - `./gradlew :app:testOfflineDebugUnitTest :app:connectedOfflineDebugAndroidTest`
    - `du -ch app/src/offline/assets/models/*`
  - Beklenen: yeşil ve toplam ≈ 25 MB.
- [ ] **Adım 3: Commit**
  - Mesaj: `refactor: eski çizim motorunu ve AnimeGAN'ı kaldır`

### Görev 17: `main` tarafını sadeleştirme

**Dosyalar:**
- Değişen:
  - `DrawingStages.kt`, `ConversionViewModel.kt`;
  - `PaintDocument.kt`, `PaintRegions.kt`;
  - `ColoringScreen.kt`, `DrawingInformation.kt` (`StageScreen`);
  - `strings.xml`.
- Silinen: `app/src/main/java/com/boyamakitabim/app/conversion/SelectedPaintLayers.kt`.
- Test: `ConversionTest`, `PaintDocumentTest`, `PaintRegionsTest`.

**Arayüzler:**
- Üretir: `internal fun pageFile(directory: File) = File(directory, "page.png")`. Bunu kullananlar:
  - `SketchEngine`;
  - `StagedCartoonConverter.convert`;
  - `ConversionViewModel`.
- Üretir: `DrawingStage` yalnızca `MASK`, `CLASSES`, `SUBJECT`, `CONTOURS`, `FACE`, `CLEAN`, `BOUNDARIES`, `PAGE` değerlerini içerir. `perDetail` kalkar ve imza `file(directory)` olur.
- Üretir: `StageScreen(photo: File, directory: File, close: () -> Unit)`.
- Silinenler: `DrawingDetail`, `PortraitVersion`, `ComparableCartoonConverter`, `bindPaintLayers`, `selectedPaintLayers`.

- [ ] **Adım 1: Testleri güncelleyin**
  - `ConversionTest` `pageFile` kullanır.
  - `PaintRegionsTest`'teki `load` gidiş-dönüş testi, `PaintRegions.load` silinirse kalkar.
- [ ] **Adım 2: Kodu sadeleştirin**
  - `PaintDocument.open` içinden `selected` dalı silinir: bölme topolojisi, süs katmanı, beyaz kilidi.
  - `lockWhites`, `whitesLocked` ve `hasWhiteFeatures` silinir; `ColoringScreen` anahtarı da.
  - `DRAWING_REVISION = "sketch-2"`.
  - Kullanılmaz hale gelen metinler silinir: `detail_*`, `white_features`, silinen aşamaların `stage_*` metinleri.
- [ ] **Adım 3: Bütün testler**
  - Komut: `./gradlew :app:testOfflineDebugUnitTest :app:testDemoDebugUnitTest :app:lintOfflineRelease :app:connectedOfflineDebugAndroidTest`
  - Beklenen: yeşil.
- [ ] **Adım 4: Commit**
  - Mesaj: `refactor: detay, sürüm ve bölme katmanı kodunu kaldır`

### Görev 18: Belgeler ve son doğrulama

- [ ] **Adım 1: APK boyutunu ölçün**
  - PR 3'ten önce `sila` dalında ve PR 3 sonrasında `./gradlew :app:assembleOfflineRelease -PpersonalReleaseTest=true` çalıştırılır; boyut `ls -l app/build/outputs/apk/offline/release/` ile ölçülür.
  - İki sayı PR açıklamasına yazılır.
- [ ] **Adım 2: Belgeleri güncelleyin**
  - `README.md` model tablosu: 3 model.
  - `app/README.md`: "Çizim motoru" bölümü yeni hatla değişir.
  - `docs/EKSIKLER.md`: K6'nın ara aşama kısmı, K9, K11, K12 ve K15 "PR 1 ile kapandı"; K5 ve K13 "PR 2 ile kapandı".
  - `docs/DENETIM.md` karnesi:
    - "Çizim kalitesi" ve "Kod sağlığı" satırları güncellenir;
    - "Gizlilik" satırındaki AnimeGAN maddesi kapanır.
- [ ] **Adım 3: Commit ve PR**
  - Commit mesajı: `docs: motor v2 sonrası belgeleri güncelle`
  - PR: `gh pr create --base sila --title "Eski motoru kaldır (Motor v2, 3/3)"`
  - Ölçüt: CI ve cihaz testleri yeşil; APK küçülmüş.
