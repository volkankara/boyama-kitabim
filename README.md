# Boyama Kitabım

Android 8.0 (API 26) ve üzeri için CameraX ve Jetpack Compose uygulaması. Hedef SDK 37’dir. Varsayılan **çevrimdışı sürüm** fotoğrafı doğrudan telefonda boyama sayfasına dönüştürür.

## Telefonda kullanım

1. [Samsung için Boyama Kitabım 1.9.0](https://github.com/volkankara79-maker/boyama-kitabim/releases/download/v1.9.0/Boyama-Kitabim-Cevrimdisi-1.9.0.apk) uygulamasını kurun. Bu paket 64 bit ARM işlemcili telefonlar içindir. İndirme tamamlandığında APK dosyasını açıp **Yükle** düğmesine dokunun.
2. İlk açılışta bilgilendirmeyi onaylayın. Kamerayla çekim yapmak için kameraya izin verin. Telefonda kayıtlı bir fotoğrafı kullanmak için kamera ekranında **Galeriden seç** düğmesine dokunun. Fotoğrafı işaretleyin ve Samsung’un seçicisinde **Bitti** düğmesine dokunun. Kamera erişimi kapalıyken de galeriden seçim yapabilirsiniz.
3. Önizlemeyi kontrol edip **Çizgi filme çevir** düğmesine dokunun. Galeriden geldiyseniz **Başka fotoğraf seç** ile seçiminizi değiştirebilirsiniz. İlk kullanım dâhil bütün dönüşümler bilgisayar ve internet kapalıyken çalışır.
4. Dönüşüm bitince **Detay** kaydırıcısıyla Az, Orta veya Çok seçin. **Bu çizimi boya** ile çizimi açın. Üstteki renkli küçük resme dokunarak örneği büyütebilirsiniz. **Bitti** ve **Galeriye kaydet** boyamayı PNG olarak `Pictures/BoyamaKitabim` klasörüne yazar.

**Hazır boyamalar** kamera ekranından ve fotoğraf önizlemesinden açılır. Hayvanlar, Doğa, Dinozorlar, Uzay ve Taşıtlar kategorilerinin her birinde 20 **Az parçalı** ve 20 **Daha ayrıntılı** çizim vardır. Bir kategoriye dokunup üstteki iki sekmeden birini seçerek 200 şablona göz atabilirsiniz. Şablonlar APK ile gelir ve kamera izni gerektirmez. Boyamaya ara verildiğinde renkler korunur. Bir şablonu bitirdikten sonra önceki fotoğraf seçimine geri dönülebilir. [Şablonların çizim dosyaları](app/src/main/res/drawable)

Android’in sistem seçicisi uygulamaya yalnızca seçilen görsel için erişim verir. Uygulama fotoğrafın yönünü düzelterek uzun kenarı en fazla 1536 piksel olan bir JPEG kopyasını özel önbelleğe yazar. Galerideki özgün fotoğraf korunur. Çevrimdışı paket ağ izni istemez. Boyama tamamlanınca telefon geçici kopyayı, çizimi ve boyama oturumunu temizler.

1.3.2 sürümünde belirgin profiller için telefon yüz bölgesini ikinci kez, yakın planda işler. Burun kenarı, gülümseme, saçın yönü ve görünen sakal sınırı fotoğraftan ölçülür. Gülümserken görünen dişler tek bir boyama alanı oluşturur.

1.3.1 sürümünde yana dönük yüzlerde yanak dış çizgisi fotoğraftaki silüeti izler. Göz kapakları, bakış yönü ve dudak köşeleri yüzde ölçülen noktalardan çizilir. Uzun saçtaki belirgin dalgalar geniş boyama alanları oluşturur. Kadrajın kenarına giren parmaklar da kişi maskesi ve ten bölgesi örtüştüğünde korunur.

**1.3.0 cihaz testi.** Samsung SM-F966B üzerinde Wi-Fi kapalıyken beş portre 1,6–2,1 saniyede dönüştürüldü. Çıktı başına en az 2.400 piksel içeren 7–18 ayrı kapalı alan ölçüldü. Dokunarak doldurma testi yüz, saç, gözlük camları ve kıyafette seçilen alanları birbirinden bağımsız boyadı. Sistem galerisinden seçme, boyama, PNG kaydı ve kamera deklanşörü de cihazda sınandı. Önceki bir çizimi yeni stille oluşturmak için aynı fotoğrafı galeriden yeniden seçebilirsiniz.

1.2.0 sürümü fiziksel Samsung SM-F966B üzerinde Wi-Fi kapalıyken sınandı. Kamera izni kapalıyken sistem galerisinden bir portre seçildi, EXIF yönü ve 1024 piksel sınırı denetlendi, çizim boyanıp galeriye kaydedildi. Seçimi iptal etme, başka fotoğraf seçme, kamera izni açıkken çekim yapma ve kaynak görselin korunması da doğrulandı.

## Samsung’da Boyama Sunucusu

1. Aynı telefona [Boyama Sunucusu 1.0.0](https://github.com/volkankara79-maker/boyama-kitabim/releases/download/v1.9.0/Boyama-Sunucusu-1.0.0.apk) uygulamasını kurun. Çizimi bir yetişkin hazırlar.
2. **Gemini ile çizim hazırla** düğmesinden bir fotoğraf seçin. Gemini’de kendi hesabınızla fotoğrafı ve boyama tarifini kontrol edip gönderin. Tarif görünmezse mesaj alanına yapıştırın. Görsel üretimi Gemini’nin internet bağlantısını ve hesabın kullanım hakkını kullanır. [Google’ın görsel düzenleme yardımı](https://support.google.com/gemini/answer/14286560?hl=tr&co=GENIE.Platform%3DAndroid)
3. Sonuç görselini **Paylaş → Boyama Sunucusu → Çizimi kullan** ile yayınlayın. Paylaşım bir sohbet bağlantısı veriyorsa görseli indirip sunucuda **Çizim seç** düğmesini kullanın. Önceden hazırladığınız PNG, JPEG veya WebP çizimleri de seçebilirsiniz.
4. Çocuk **Boyama Kitabım → Hazır boyamalar → Sunucudaki çizimi boya** yoluyla sayfayı açar. Seçili çizim, değiştirilene veya kaldırılana kadar telefonda kalır. Başlanmış boyamanın kendi kopyası vardır.

Telefon sunucusu aynı cihazdaki istekler için gerektiğinde açılır. Çizimin aktarımı ve boyama bilgisayarsız ve çevrimdışı çalışır. Kişisel Gemini oturumu sunucuya otomatik görsel üretim erişimi sağlamaz. Gemini API koşulları 18 yaş altına yönelik istemcileri kapsam dışında bırakır. [Gemini API koşulları](https://ai.google.dev/gemini-api/terms#age-requirements)

Sunucu yalnızca `127.0.0.1` üzerinde işletim sisteminin ayırdığı portu dinler. `GET /health` çalışma modunu, kimlik doğrulamalı `GET /v1/page` son yayınlanan PNG’yi verir. `POST /v1/convert` için otomatik üretimin kullanılamadığını bildiren 503 döner. Çevrimdışı uygulama, Android imzasıyla korunan `content://com.boyamakitabim.sunucu.pages/v1/page` üzerinden okur. Sunucu kendi yerel HTTP uç noktasını çağırır. İki APK aynı sertifikayla imzalanmalıdır.

## Dönüştürme

1.7.10, fotoğrafı telefonda işler. MediaPipe SelfieMulticlass (256 × 256, FP32) arka plan, saç, vücut teni, yüz teni, giysi ve aksesuar sınıflarını tahmin eder. Kaynak fotoğrafın renkleri sınıf sınırlarını konumlandırır. YuNet ve Face Landmarker, yüzün yönünü ve 478 noktayı ölçer. AnimeGANv3 renkli örneği üretir. Informative Drawings çıktısı test ekranında görülebilir.

Boyama sayfası 1152 × 1536 pikseldir. Ortak bölge sınırları bu çözünürlükte izlenir, eğrilere dönüştürülür ve kenar yumuşatmayla çizilir. Figürün dış çizgisi boyunun yaklaşık yüzde biridir. Yüz kutusunda bu çizgi incelir. Giyside renk kümeleri ve komşu kumaş panelleri kullanılır. **Çizgi film oranı** başı boyundan yüzde 18 büyütür. Yeni fotoğraflarda anahtar kapalı başlar. Geniş pozlarda elleri ve omuzları korumak için yan kenar boşlukları da kadrajı sınırlar.

**Sürümleri karşılaştır** aynı fotoğrafın 1.7.2 sonucunu ve 1.7.10’un iki oranını yan yana açar. Bir çizime dokunup iki parmakla yakınlaştırabilirsiniz. **Boyama sayfan hazır** başlığına uzun basınca seçili oranın sınıfları, kadrajı, saç, sakal, eller, giysi, yüz çizgileri ve yumuşatma öncesi ile sonrası görünür. Karşılaştırma görselleri ilk açılışta cihazda hesaplanır ve o boyama oturumu boyunca kullanılır.

1.7.10, yüze ikinci bir yakın plan uygular. Fotoğraftaki göz kapakları, bakış yönü, dudak köşeleri ve fotoğrafta seçilebilen dişler çizimin yüz hatlarına yön verir. İki işlemci çekirdeğiyle sınırlı cihazlarda yakın plan yerine fotoğraf ve yüz noktaları kullanılır. Giysideki tekrarlı, belirgin renk şeritleri aynı kumaş üzerindeyse tek bir boyama alanı oluşturabilir. Önceki sürümden gelen ve henüz boyanmamış bir fotoğraf önizlemesi açıldığında çizim yenilenir. Başlanmış boyama kendi çizimiyle devam eder.

Kamera ekranındaki **Hakkında** bölümünde modellerin lisans metinleri bulunur. AnimeGANv3 geliştiricisinin koşulları bu ücretsiz, ticari olmayan dağıtım için geçerlidir. [AnimeGANv3 koşulları](https://github.com/TachibanaYoshino/AnimeGANv3#scroll-license) · [Informative Drawings lisansı](https://github.com/carolineec/informative-drawings/blob/main/LICENSE)

| APK varlığı | Kaynak | SHA-256 |
| --- | --- | --- |
| `cartoon.onnx` | [AnimeGANv3 Portrait Ghibli c1 e299](https://github.com/TachibanaYoshino/AnimeGANv3_Portrait_Inference/releases/download/1.0/AnimeGANv3_large_Ghibli_c1_e299.onnx) | `ad950eabe2a556424b1cacf0f4b7847777ea44033482e673771da878054c1e37` |
| `contour.onnx` | [Informative Drawings kontur modeli](https://huggingface.co/ipsilondev/informative-drawings-onnx/resolve/8b82fc0163faed5e4e2c002c51cfa9cdaddee1cc/contour_fp32.onnx) | `ad2afcd1c5df459e2ff8e23dee888fc68b8b7b22dd3752f9e36f94acd19622a4` |
| `face.onnx` | [OpenCV YuNet](https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet) | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` |
| `landmarks.tflite` | [Face Landmarker v1 paketindeki face_landmarks_detector.tflite](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task) | `c7d54204ce0448474c7f3fa9af494787c0965cbdd6f20fc72867e43046bd43d5` |
| `parts.tflite` | [Selfie Multiclass 256 × 256 v1](https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite) | `c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0` |

## Önceki yerel ağ sürümünün Windows sunucusu

Kurulum Python 3.13 ile doğrulandı. Proje kökünde PowerShell ile çalıştırın.

```powershell
.\server\Install-Server.ps1
```

Kurucu, kullanıcıya ait `%LOCALAPPDATA%\BoyamaKitabim\Server` dizinine Python ortamını, modelleri ve HTTPS kimliğini kurar. Sunucuyu hemen başlatır ve Windows oturumu açıldığında çalıştırmak için **Boyama Kitabim Sunucu** başlangıç kısayolunu oluşturur. Elle başlatmak için `.\server\Start-Server.ps1` kullanılabilir. Sunucunun açılış hataları aynı dizinde `server-error.log` dosyasına yazılır.

Sunucu 18443 numaralı bağlantı noktasında yerel alt ağdan ve bilgisayarın kendisinden istek kabul eder. APK, kendisine eşlenmiş sunucu adını ve sertifikasını doğrular. Sunucu adı mDNS ile duyurulur. Uygulama, adı çözemeyen ağlarda kurulum sırasındaki yerel IP adresini de kullanır. Özel anahtarlar bilgisayardaki kullanıcıya özel `identity` dizinindedir. Kurucu, Android derlemesi için gereken genel sertifikayı, adı ve son IP adresini `server/connection.properties` dosyasına yazar. Yeni bir bilgisayarla eşleme için orada kurulumu çalıştırıp canlı APK’yı yeniden derleyin.

## Depo yapısı

| Dizin | İçerik |
|---|---|
| `app/` | Android uygulaması. `offline` (cihazdaki modeller), `demo` (örnek çizim) ve `live` (sunucu) sürümleri |
| `ios/` | iOS uygulaması (SwiftUI). Şablon çizimlerini, metinleri ve sunucu eşlemesini derleme sırasında `app/` ve `server/` altından alır |
| `phone-server/` | Aynı telefonda çalışan Boyama Sunucusu uygulaması |
| `server/` | Dönüştürme sunucusu (Python), testleri ve `deploy/` altında dağıtım betikleri |
| `docs/` | Teknik belgeler. Dağıtım ve güncelleme: [docs/DAGITIM.md](docs/DAGITIM.md) |

## İnternetteki sunucu ve OpenAI

Aynı sunucu, `--public` ile yerel ağ yerine internete hizmet verir. Bu kipte her dönüştürme isteği uygulamaya gömülü erişim anahtarını `Authorization: Bearer` başlığında taşımalıdır. Sunucu dizininde `openai.key` dosyası varsa çizimi OpenAI görsel modeli hazırlar, yoksa bilgisayardaki modeller kullanılır. Model adı ve günlük çizim sınırı `server/openai_engine.py` içindedir.

```sh
server/deploy/deploy.sh boyama@SUNUCU_IP
```

Betik, o anki commit'i sudo yetkisi olmayan kullanıcının ev dizinine kurar, servisi yeniden başlatır ve eşlemeyi `server/production.properties` dosyasına indirir. Yeni sürüm yanıt vermezse bir önceki sürüme kendiliğinden döner. Kurulum, güncelleme ve geri dönüş adımları [docs/DAGITIM.md](docs/DAGITIM.md) içindedir. Sertifika sunucunun IP adresi içindir ve uygulamalar yalnızca bu sunucunun sertifika yetkilisine güvenir.

Bu sürümde fotoğraf OpenAI’a iletilir ve onay ekranı bunu söyler. Çocuk fotoğrafları göndermeden önce OpenAI kullanım koşullarındaki yaş sınırlarını kontrol edin.

## Android derlemesi ve testler

Android SDK Platform 37 ve JDK 17 kullanılır. Android Studio’da `offlineDebug` cihazdaki modelleri, `demoDebug` test çizimini kullanır. `targetAbi` verilmediğinde çevrimdışı derleme desteklenen işlemci mimarilerini içerir.

```powershell
.\gradlew.bat :app:assembleOfflineDebug :app:testOfflineDebugUnitTest
.\gradlew.bat :app:assembleOfflineRelease :app:assembleOfflineReleaseAndroidTest :app:testOfflineReleaseUnitTest :app:lintOfflineRelease -PtargetAbi=arm64-v8a -PpersonalReleaseTest=true
.\gradlew.bat :app:testDemoReleaseUnitTest -PpersonalReleaseTest=true
```

`personalReleaseTest=true`, release paketini ve cihaz testini aynı kişisel geliştirme sertifikasıyla imzalar. `outputs` altındaki kurulabilir APK’lar aynı uygulama kimliğini ve sertifikayı kullanır.

İmzalı 1.0.0 sürümü Android 17 emülatöründe iki farklı portreyle sınandı. Ön ve arka CameraX çekimlerinin her biri dönüştürüldü, boyandı ve galeriye kaydedildi. Bağlantı kesilip geri geldiğinde aynı fotoğrafla yeniden deneme de doğrulandı. Fiziksel Samsung telefondan aynı Wi-Fi üzerinden gönderilen test portresi, sunucunun doğrulama çıktısıyla bire bir eşleşti.

## Arşivdeki 1.0 sürümünün HTTPS sözleşmesi

Uygulama, `BuildConfig.CARTOON_SERVER_URL` adresine `multipart/form-data` ile `POST` gönderir. `photo` alanında EXIF yönü düzeltilmiş JPEG, `prompt` alanında `CartoonPrompt.kt` içindeki stil tanımı bulunur. Bu sunucu `prompt` alanını kullanmaz ve tek bir boyama stili uygular. OpenAI ile çizerken stil `server/openai_engine.py` içindeki tariftir; fotoğrafta ne varsa (kişi, hayvan, nesne) onu çizer. Yerel modellerde stil, model ve çizgi işleme ayarlarıyla belirlenir ve fotoğrafta kişi aranır.

Başarı yanıtı ham `image/png` verisidir. `422` kişi seçilemediğini, `429` sunucunun meşgul olduğunu bildirir. Mobil istemcinin zaman aşımı 2 dakikadır. `GET /health` modeller yüklendikten sonra hazır durumunu döndürür. Sistem tarafından güvenilen bir sertifika kullanan başka bir HTTPS sunucusu, Gradle özelliği veya ortam değişkeni olarak `CARTOON_SERVER_URL` ile seçilebilir.

Çevrimdışı cihaz testleri beş kamuya açık portre kullanır. JPEG dosyaları Android test APK’sına eklenir. Ruth Bader Ginsburg portresini ABD Yüksek Mahkemesi için Steve Petteway çekmiştir. [Astronot portresi](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut) · [Grace Hopper](https://github.com/matplotlib/matplotlib/blob/v3.10.3/lib/matplotlib/mpl-data/sample_data/grace_hopper.jpg) · [Ruth Bader Ginsburg](https://commons.wikimedia.org/wiki/File:Ruth_Bader_Ginsburg_2016_portrait.jpg) · [Chris Hadfield](https://commons.wikimedia.org/wiki/File:Chris_Hadfield_2011.jpg) · [Mae Jemison](https://www.nasa.gov/former-astronaut-mae-c-jemison/)
