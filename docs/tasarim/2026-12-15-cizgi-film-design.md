# Çizgi Filmim: boyanmış resimlerden 15 saniyelik çizgi film

- **Tarih:** 15 Aralık 2026 (3. taslak: film kendi sunucumuzda, ekran kartı olmadan üretilir)
- **Durum:** Taslak, karar bekliyor (§10)
- **İncelenen kod:** `volkankara` dalı @ `6f38dcf`
- **iOS yapısı:** [2026-12-15-cizgi-film-ios-design.md](2026-12-15-cizgi-film-ios-design.md)
- **İlgili belgeler:** `docs/DAGITIM.md`, `docs/EKSIKLER.md` (U1, U2, K4, K10), `docs/tasarim/2026-12-09-play-store-hazirlik-design.md` (Faz 1 ve 2)

## 1. Fikir

Çocuk fotoğraf çeker, fotoğraf boyama sayfasına dönüşür, çocuk sayfayı boyar. **En az 5 boyama bitince** "Çizgi Filmim" açılır. Çocuk her resim için ne olacağını sesiyle anlatır: "Dedem uçuyor, babam dans ediyor." Uygulama bundan 15 saniyelik bir film yapar.

### Öneri

**Filmi telefon değil, kendi sunucumuz yapsın.** Telefon resimleri ve sesi gönderir, hazır MP4'ü alır.

| İş | Nerede | Neden |
|---|---|---|
| Resimleri saklama, seçme, ses kaydı, izleme | Telefon | Çocuğun çalışmaları kendi cihazında kalır |
| Sesi yazıya çevirme | Kendi sunucumuz | Eski telefonlarda da çalışır; ses başka bir şirkete gitmez |
| Karakteri kesme, hareket ettirme, video yapma | Kendi sunucumuz | **Bir kez yazılır, Android ve iOS birlikte kullanır** |

**Film kâğıt kukla tekniğiyle yapılır.** Boyanan karakter sayfadan kesilir; zıplar, uçar, dans eder. Sunucumuzda ekran kartı yok ve bu yöntem kart istemiyor.

- Çocuk filmde kendi boyadığı resmi birebir görür.
- Film başına dış servis ücreti yoktur.
- Hedef bekleme süresi 1 dakikadan kısadır (sunucuda ölçülecek).

**Yapay zekâ videosu kapsam dışı.** Açık video modelleri güçlü bir ekran kartı istiyor. Gerekçesi ve ileride nasıl eklenebileceği §4.6'da.

## 2. Bugün elimizde ne var

### 2.1 Sunucu

| Bulgu | Nerede | Film için anlamı |
|---|---|---|
| 🟢 Üretim sunucusu tarif edilmiş: Linux, `boyama` kullanıcısı, `systemd --user` servisi, HTTPS 18443 | `docs/DAGITIM.md`, `server/deploy/` | Film aynı dağıtım düzenine eklenir |
| 🟢 Sürümlü dağıtım ve kendiliğinden geri dönüş var | `deploy.sh`, `activate.sh` | Güvenle güncellenir |
| 🟢 Model dosyaları SHA-256 ile doğrulanıp kuruluyor | `setup_instance.py` | Ses modeli de aynı yolla kurulur |
| 🟢 iOS uygulaması dönüştürmeyi zaten sunucudan alıyor | `ServerConverter.swift` | iOS filmi için ayrı motor gerekmez |
| 🟢 Sunucuda ekran kartı yok; yerel çizim modelleri de zaten işlemcide çalışıyor | Ekipten alınan bilgi; `engine.py` | Film de işlemcide yapılır |
| 🟠 İstek bitene kadar bağlantı açık kalıyor, sınır 4 MB | `serve.py` | Film için iş kuyruğu ve parça parça yükleme gerekir |
| 🟠 Günlük sınır bellekte, yeniden başlatınca sıfırlanıyor | `openai_engine.py` | Film sayacı diske yazılmalı |
| 🔴 9 Aralık planının Faz 1'i `server/` klasörünü, `app/src/live/` dizinini ve sunucu hata kodlarını **siliyor** | Play hazırlığı §6.3 | Sunucu kalıyor; o plan güncellenmeli (§7.3) |

Son madde bir zamanlama farkı gibi görünüyor. Plan 9 Aralık'ta, eski Windows sunucusu için yazılmış; internetteki sunucu 14 Aralık'ta eklenmiş. `server/README.md` de hâlâ "silinecek" diyor.

### 2.2 Uygulama

| Bulgu | Nerede | Film için anlamı |
|---|---|---|
| 🔴 Biten boyama siliniyor. "Galeriye kaydet" de "Kaydetmeden çık" da klasörü siler. | `PaintingViewModel.kt:126`, `BookNavHost.kt:66` | **5 bitmiş resim bugün birikemez.** Telefondaki ilk iş bu. |
| 🔴 Fotoğraf boyamaları `cacheDir` içinde | `BookViewModel.kt:42` | Android yer açmak için silebilir (K10) |
| 🔴 iOS'ta boyama yalnızca bellekte | `BookModel.swift` | iOS'ta kalıcı depo sıfırdan yazılmalı |
| 🟢 Boya ve çizgi tek resimde birleştirilebiliyor | `PaintDocument.merged()` | Sunucuya gönderilecek resim hazır |

İlk iki madde yol haritasında zaten var: Faz 2, `ArtworkRepository`. Film onun üzerine kurulur.

## 3. Çocuğun göreceği akış

```
Boyamayı bitir → rafa bir resim eklenir  ★★★☆☆
        ↓ 5 resim tamam
1. SEÇ       Filmde kimler olsun? (5–8 resim)
2. ANLAT     Resim ekranda. Mikrofona bas: "Bu kim? Ne yapıyor?"
             (çocuk sıradaki resmi anlatırken önceki ses sunucuda çözülür)
3. KONTROL   Her resmin altında anlaşılan hareketin simgesi. Yanlışsa dokun, değiştir.
4. HAZIRLA   Karakterler sahneye yürür; film sunucuda hazırlanır
5. İZLE      15 saniyelik film (telefona iner, sonra internetsiz de oynar)
6. SESLENDİR (isteğe bağlı) Film oynarken çocuk üstüne konuşur
        ↓
   Filmlerim'e kaydet · Galeriye / paylaş (ebeveyn kapısı)
```

Kurallar:

- **Okuma gerekmez.** Her adım sesle okunur, simge ve tek büyük düğme taşır.
- **Sayılan resim:** Fotoğraftan yapılmış, "Bitti" denmiş ve en az bir kez boyanmış sayfa.
- **Sınır ayarlanabilir:** `MIN_ARTWORKS = 5`, `MAX_ARTWORKS = 8`. Film hep 5 sahne × 3 saniyedir. Fazladan karakterler sahnelere konuk olur; sahneler kısalmaz.
- **Resimler harcanmaz.** Aynı resimlerle yeni film yapılabilir.
- **Ses iki ayrı işe yarar.** Tarif (resim başına en fazla 10 saniye) hareketi belirler. Seslendirme (15 saniye) filmin sesi olur. Seslendirme kaydedilirken film sessiz oynar; yoksa müzik mikrofona da girer.
- **Konuşmak zorunlu değil.** Yalnızca simgelerle de film yapılabilir.
- **İnternet yoksa** resimler rafta bekler, düğme "internet gelince yapalım" der. Hiçbir şey kaybolmaz.

## 4. Sunucu tasarımı

### 4.1 İki ayrı servis

```
Telefon ──HTTPS──▶ serve.py (bugünkü servis)
                     ├─ /v1/convert   bugünkü gibi
                     └─ /v1/films     işi diske yazar, hemen yanıtlar
                                          │
                                    ~/boyama/films/<id>/
                                          │
                   film_worker.py (yeni servis) ◀─ sırayla, birer birer
                     ses → yazı → senaryo → kukla → MP4
```

Film işçisi ayrı bir `systemd --user` servisi olur (`boyama-film.service`). Düşük öncelik ve bellek sınırıyla çalışır. Böylece film hazırlanırken fotoğraf dönüştürme yavaşlamaz, işçi çökerse dönüştürme ayakta kalır.

İşler diskte durur. `deploy.sh` servisi yeniden başlattığında yarım kalan film baştan alınır.

### 4.2 Uçlar

```
POST   /v1/films                        → 201 {id, secret}
PUT    /v1/films/{id}/scenes/{n}/page   boyanmış resim (PNG)
PUT    /v1/films/{id}/scenes/{n}/lines  çizgi sayfası (PNG), kesim için
PUT    /v1/films/{id}/scenes/{n}/voice  ses → 200 {transcript, motion}
POST   /v1/films/{id}/start             onaylanmış senaryo → 202
GET    /v1/films/{id}                   draft | queued | running | ready | failed
GET    /v1/films/{id}/video
POST   /v1/films/{id}/narration         seslendirme; görüntü yeniden çizilmez
DELETE /v1/films/{id}
```

- Resimler tek tek yüklenir. Bağlantı koparsa yalnızca o resim yeniden gönderilir.
- **`secret` filme özeldir.** Bugünkü erişim anahtarı bütün uygulamalarda aynı ve uygulama dosyasından çıkarılabilir. Tek başına kullanılırsa, anahtarı bilen biri başka bir çocuğun filmini isteyebilir. Her istek hem ortak anahtarı hem filmin gizli kodunu taşır.
- Cihaz ve gün başına film sınırı diske yazılır.

### 4.3 Sesten senaryoya

1. [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (MIT) sesi sunucuda yazıya çevirir. Ekran kartı gerektirmez.

   | Model | Disk | Bellek |
   |---|---|---|
   | small | 466 MiB | ~852 MB |
   | medium | 1,5 GiB | ~2,1 GB |
   | large | 2,9 GiB | ~3,9 GB |

2. Yazıdaki fiil bir harekete eşlenir: "uçuyor", "uçtu", "uçsun" → `FLY`. Bulunamazsa neşeli bir hareket seçilir. Çocuğa hata gösterilmez.
3. Ses dosyası yazıya çevrilince hemen silinir.

**Doğruluk riski:** [Türkçe ses tanıma üzerine bir makalenin ölçümünde](https://arxiv.org/html/2611.03605) Whisper large-v3 okunan Türkçe metinde yaklaşık her 100 kelimenin 6–8'ini yanlış yazmış. Küçük çocuk konuşması için Türkçe bir ölçüm bulamadım; daha kötü olması beklenir. Kontrol ekranı bu yüzden zorunlu, modeli Adım 1'de seçeriz.

Hareketler: zıpla, uç, dans et, dön, sallan, koş, saklan–çık, büyü–küçül, el salla, uyu.

```json
{
  "version": 1,
  "durationMs": 15000,
  "engine": "puppet",
  "scenes": [
    { "pages": [0], "motion": "FLY", "background": "SKY", "transcript": "Dedem gökyüzünde uçuyor" }
  ]
}
```

### 4.4 Kâğıt kukla motoru

1. Sayfa kenarına değen beyaz bölge arka plan sayılır ve saydamlaştırılır. Geriye boyanmış karakter kalır. Sunucudaki OpenCV bunun için yeterli.
2. Kesim çok küçük ya da sayfanın tamamıysa resim çerçeveli kart olarak oynar. Film yarıda kalmaz.
3. Çocuk arka planı boyadıysa o renk sahnenin rengi olur. Bunun için çizgi sayfası da gönderilir; kesim boyaya değil çizgiye bakar.
4. Kareler OpenCV ile çizilir, FFmpeg ile müzik ve sesle birleştirilir: MP4, 1280 × 720, 24 kare/sn, 15 saniye.

Fotoğrafların çoğu portre olacak, bacaklar görünmeyecek. Bu yüzden yürüyen iskelet değil **çubuk kukla** düşünülmeli: karakter tepenin arkasından çıkar, zıplar, esner, sallanır.

**Örnek film (15 Aralık 2026):** Beş örnek sayfadan, elle yazılmış senaryoyla 15 saniyelik müzikli bir film üretildi. Dosyalar [`cizgi-film-deneme/`](cizgi-film-deneme/) klasöründe: senaryo, sayfalar ve üreten betikler. Film dosyası depoya konmadı; betik yeniden üretir.

| Ölçüm | Sonuç |
|---|---|
| Doğru kesilen karakter | 5 / 5; biri arka planı da boyanmış sayfaydı |
| Toplam süre (ekran kartı kullanılmadı, Intel Core Ultra 9 285H) | Üç ölçümde 24–53 saniye |
| Bunun kesme payı | 5–11 saniye |
| Dosya | 1280 × 720, 24 kare/sn, 360 kare, ~4,5 MB |

- Süre aynı bilgisayarda bile iki kat oynadı; kesin rakam ancak sunucuda alınır. Bu hızlı bir işlemci, sunucu muhtemelen daha yavaş olur. Betik saf Python ve Pillow kullanıyor. Sunucuda zaten kurulu olan OpenCV'ye geçmek ve sahneleri ayrı çekirdeklerde çizmek ilk denenecek hızlandırmalar.
- Sayfalar temiz ve tam gövdeliydi: biri `demo` sürümündeki örnek, dördü uygulamanın hazır çizimi. Boyamaları çocuk değil betik yaptı. **Gerçek fotoğraftan gelen, kenarı kesik portreler henüz denenmedi.**
- Müzik ve efektler `muzik.py` içinde notalardan üretiliyor; hazır kayıt kullanılmadığı için ayrıca müzik lisansı gerekmiyor. Her sahne tam 8 vuruş sürüyor, efektler senaryodaki harekete göre yerleşiyor. Çocuğun seslendirmesi henüz yok.
- Yalnızca bütün gövde hareket ediyor. El sallamada kol ayrı oynamıyor, karakter sallanıyor.

### 4.5 Kuklayı çizgi filme yaklaştıran dokunuşlar

Yapay zekâ videosu olmayınca filmin canlılığı bu ayrıntılardan gelir. Hepsi işlemcide çizilir. Öncelik sırasıyla:

| Dokunuş | Ne yapar | Ne zaman |
|---|---|---|
| Esneme ve bükülme | Karakter zıplarken uzar, yere inince basılır; sert bir kart gibi durmaz | İlk sürüm |
| Katmanlı arka plan | Gökyüzü, tepe ve çimen farklı hızda kayar; derinlik verir | İlk sürüm |
| Kamera | Yavaş yakınlaşma ve sahne geçişleri | İlk sürüm |
| Efekt sesleri | Zıplama, uçma ve dansa uygun kısa sesler | Adım 7 |
| Ortak final | Son sahnede bütün karakterler birlikte dans eder | Adım 7 |
| Göz kırpma, ağız oynatma | Karakter canlı görünür; çizimde yüzün bulunabilmesi gerekir | Denenecek |

Göz ve ağız hareketi en riskli olanı. Sunucudaki yüz bulma modeli fotoğraflar için kullanılıyor; boyanmış çizimde çalışıp çalışmadığı bilinmiyor. Yüz bulunamazsa bu dokunuş atlanır, film etkilenmez.

### 4.6 Yapay zekâ videosu neden kapsam dışı?

- Baktığımız açık model [Wan 2.2 TI2V-5B](https://github.com/Wan-Video/Wan2.2), kendi belgesine göre en az 24 GB bellekli ekran kartı istiyor.
- Dış servisler de uygun değil: [Google](https://aistudio.google.com/docs/terms) 18 yaş altının erişebileceği uygulamaları, [fal.ai](https://fal.ai/legal/terms-of-service) 18 yaş altı son kullanıcıyı kabul etmiyor. OpenAI'ın video API'si [24 Eylül 2026'da kapandı](https://developers.openai.com/api/docs/deprecations).

Senaryodaki `engine` alanı kapıyı açık bırakır. İleride ekran kartı gelirse sunucuya ikinci bir motor eklenir, uygulama değişmez.

### 4.7 Yeni dosyalar

```
server/
  films.py              /v1/films uçları, kayıt düzeni, sınırlar
  film_worker.py        sıradaki filmi yapan servis
  speech.py             ses → yazı
  motion_words.py       Türkçe fiil → hareket
  puppet.py             kesme ve kareleri çizme
  deploy/boyama-film.service
  tests/test_films.py · test_motion_words.py · test_puppet.py

app/src/main/java/com/boyamakitabim/app/film/
  Storyboard.kt · FilmClient.kt · VoiceRecorder.kt · FilmRepository.kt · FilmViewModel.kt
app/src/main/java/com/boyamakitabim/app/ui/
  FilmPickScreen.kt · FilmTellScreen.kt · FilmReviewScreen.kt · FilmPlayerScreen.kt
app/src/main/assets/
  film_rules.json       iki uygulamanın ortak kuralları: sınırlar, hareketler, simgeler
```

Değişecekler: `serve.py` (uçların bağlanması), `activate.sh` (ikinci servis), `setup_instance.py` (ses modeli), `requirements.txt`, `AndroidManifest.xml` (`RECORD_AUDIO`), `BookNavHost.kt`, `GalleryStore.kt` (video kaydı).

FFmpeg ve whisper.cpp sunucuya kurulmalı. Sistem paketi root ister; `boyama` kullanıcısının ev dizinine konursa bugünkü "root'suz güncelleme" düzeni korunur.

## 5. Gizlilik ve mağaza

Kendi sunucumuz üçüncü taraf sorununu azaltır ama bizi **veriyi işleyen taraf** yapar.

| Veri | Sunucuda ne kadar kalır |
|---|---|
| Ses tarifi | Yazıya çevrilene kadar |
| Boyanmış resimler, çizgi sayfaları, senaryo, seslendirme | Film telefona inene kadar, en fazla 24 saat |
| Film | Telefona inene kadar, en fazla 24 saat |
| Özgün fotoğraf | Film için hiç gönderilmez |

- **Film hattı OpenAI'a hiçbir şey göndermez.** Ses, yazı ve resim kendi sunucumuzda kalır.
- **Kural değişiyor:** `serve.py` bugün hiçbir şeyi diske yazmıyor. Film bunu değiştirir; gizlilik metni de değişmeli. Günlüklere yazıya çevrilmiş söz yazılmaz.
- **Ebeveyn onayı gerekir.** ABD'nin çocuk gizliliği kuralı COPPA'daki [ses istisnası](https://www.law.cornell.edu/cfr/text/16/312.5), ses dışında başka kişisel bilgi toplanmıyorsa geçerli. Uygulama çocuğun fotoğrafını da sunucuya gönderdiği için bu istisnaya güvenmemeliyiz.
- **KVKK** incelenmedi. Sunucunun hangi ülkede olduğu bu konuda önemli olabilir; yayından önce bir hukukçuya sorulmalı.
- **Seslendirilmiş film çocuğun sesini taşır.** Galeriye kayıt ve paylaşma ebeveyn kapısının arkasında olur.

> **Bugünkü dönüştürme için ayrı uyarı:** Sunucuda `openai.key` varsa çocuğun fotoğrafı OpenAI'a gidiyor. OpenAI, 13 yaş altının kişisel verisi için [sıfır veri saklama](https://developers.openai.com/api/docs/guides/safety-checks/under-18-api-guidance) istiyor. Hesapta açık olup olmadığı kontrol edilmeli. Anahtar kaldırılırsa sunucu kendi çizim modeline döner; o modelin kalitesi ayrıca değerlendirilmeli.

## 6. Adım adım yapım planı

Her adım ayrı bir PR'dır ve uygulamayı çalışır bırakır. Adım 2–3 (telefon) ile Adım 4 (sunucu) birbirini beklemeden yürüyebilir.

### Adım 1: Sunucuyu tanı ve dene (uygulamaya dokunmadan)
- İşlemci, bellek ve disk bilgisini al.
- ✅ Örnek sayfalarla, esneme, katmanlı arka plan ve kamera hareketi olan 15 saniyelik film (§4.4).
- Aynı filmi 5 gerçek çocuk boyamasıyla üret.
- Süreyi sunucuda ölç.
- Birkaç çocuğun tarifini, ebeveyn izniyle, farklı Whisper boyutlarıyla çöz. Kayıtlar depoya girmez.
- **Bitti sayılır:** Çocuklar filmde kendi resmini tanıyor ve yeniden izlemek istiyor. Sunucudaki toplam süre ve kullanılacak ses modeli belli.

### Adım 2: Kalıcı çalışmalar (Play hazırlığı Faz 2)
- `ArtworkRepository`, `filesDir/artworks/<uuid>/`, Çalışmalarım ekranı, geri = kaydet. "Bitti" denince birleşik resim ve çizgi sayfası saklanır.
- **Bitti sayılır:** 5 resim boyanıp uygulama kapatılınca ve önbellek temizlenince beşi de duruyor.

### Adım 3: Film rafı
- Yıldızlı sayaç, "Çizgi Filmim" düğmesi, resim seçme ekranı.
- **Bitti sayılır:** 4 resimde kapalı, 5 resimde açık; boş sayfa sayılmıyor.

### Adım 4: Sunucuda film
- Uçlar, kuyruk, film işçisi, kukla motoru, sınırlar, otomatik silme.
- **Bitti sayılır:** Komut satırından gönderilen 5 resim 15 saniyelik MP4 döndürüyor. Sunucu film ortasında yeniden başlatılınca film yine bitiyor. Yanlış `secret` ile film alınamıyor. 24 saatlik silme testle kanıtlı.

### Adım 5: Android'de simgelerle film
- `FilmClient`, kontrol ve izleme ekranları. Mikrofon henüz yok.
- **Bitti sayılır:** Uygulama kapatılıp açılınca hazırlanan film bulunuyor; inen film internetsiz oynuyor.

### Adım 6: Sesli tarif
- Ebeveyn onayı, mikrofon izni, kayıt, sunucuda yazıya çevirme, hareket eşleme.
- **Bitti sayılır:** İzin verilmediğinde ya da ses anlaşılmadığında film yine yapılabiliyor. Ses dosyası yanıttan sonra sunucuda yok.

### Adım 7: Seslendirme, müzik, kaydetme
- Film üstüne konuşma, örnek filmdeki müzik ve efekt sesleri (konuşma sırasında kısılır), ortak final, Filmlerim, ebeveyn kapısı arkasında galeri ve paylaşma.

### Adım 8: iOS
- Kalıcı depo ve aynı ekranlar. Film motoru sunucuda olduğu için yeniden yazılmaz.
- Dosyalar, depo düzeni ve altı alt adım (i1–i6) [iOS belgesinde](2026-12-15-cizgi-film-ios-design.md). i1–i3 sunucuyu beklemeden yapılabilir.

## 7. Karar: Play'e sunuculu sürüm çıkar

Play sürümü internet izni alır ve film sunucuda yapılır. Bu karar 9 Aralık'taki "Sunucu yok; her şey telefonda" kararının yerini alır. Etkilediği üç konu var.

### 7.1 Fotoğrafı kim boyama sayfasına çevirsin?

Sunuculu olmak, fotoğrafın da sunucuya gitmesini gerektirmez. Film yalnızca boyanmış resimlere ve sese ihtiyaç duyar.

| | A. Telefon çevirir, film sunucuda | B. Her ikisi sunucuda (bugünkü `live`) |
|---|---|---|
| Çocuğun fotoğrafı | Telefondan çıkmaz | Sunucuya, oradan OpenAI'a gider |
| OpenAI'ın 13 yaş altı koşulu | Android'de konu dışı kalır | Sıfır veri saklama ayarı gerekir |
| Dönüştürme başına ücret | Yok | Var |
| İnternet yokken | Boyama çalışır, yalnızca film bekler | Fotoğraftan yeni sayfa yapılamaz |
| Motor v2 çalışması | Kullanılır | Android'de boşa gider |
| Çizim kalitesi | Motor v2'ye bağlı | OpenAI modeline bağlı; ikisi karşılaştırılmadı |

**Önerim A.** Çocuğun fotoğrafı telefonda kalır, boyama internetsiz de çalışır. Karar vermeden önce iki yöntem aynı fotoğraflarla yan yana karşılaştırılmalı. iOS'ta telefonda çalışan motor yok; iOS bugünkü gibi sunucuyu kullanır. Oradaki OpenAI koşulu geçerli kalır ve Apple'ın Kids kategorisi kuralıyla çelişir; seçenekler [iOS belgesinin](2026-12-15-cizgi-film-ios-design.md) 9. bölümünde.

Teknik karşılığı: bugünkü `offline` sürümün motoru + internet izni + film istemcisi. Sürüm adı da değişmeli, çünkü `offline` artık doğru olmaz.

### 7.2 Yayından önce sunucuda gerekenler

- **Alan adı.** Uygulamanın içine bugün sunucunun IP adresi ve özel sertifikası gömülüyor. Sunucu taşınır ve IP değişirse, Play'den yüklenmiş bütün uygulamalar güncellenene kadar sunucuya bağlanamaz. Alan adı ve telefonların zaten güvendiği bir sertifika bunu çözer. `build.gradle.kts` özel adres verildiğinde erişim anahtarını boş bırakıyor; bu da düzeltilmeli.
- **İzleme ve yedek.** Sunucu durursa haber veren basit bir kontrol.
- **Sınırlar.** Erişim anahtarı uygulamadan çıkarılabildiği için cihaz ve gün sınırları yayından önce hazır olmalı.

### 7.3 Depodaki belgelerde değişecekler

Aşağıdakiler yalnızca listedir; depoda henüz hiçbir şey değiştirilmedi.

| Yer | Bugün yazan | Olması gereken |
|---|---|---|
| `docs/DENETIM.md:82` | "Sunucu yok; her şey telefonda" | Yeni karar, tarihi ve gerekçesiyle |
| `docs/DENETIM.md:63` | Manifestte `INTERNET` yok | Yalnızca gerekli izinler var; trafik yalnızca bizim sunucumuza |
| `docs/DENETIM.md:51` | Faz 1'de eski sunucular ve `live` silinir | `server/` ve sunucu istemcisi kalır |
| Play hazırlığı, satır 26 ve 49 | Veri cihazdan çıkmaz; internet izni kapsam dışı | Film için ebeveyn onayıyla boyama ve ses gönderilir |
| Play hazırlığı, satır 121–122 | `app/src/live/` ve sunucu hata kodları silinir | Madde çıkar; film istemcisi bunları kullanır |
| Play hazırlığı, satır 128 | `server/` silinir | Yalnızca eski Windows betikleri silinir |
| Play hazırlığı, satır 274 ve 297 | CI, `INTERNET` olmadığını denetler | CI, beklenmeyen izin olmadığını denetler |
| Play hazırlığı, satır 279 | Veri güvenliği formu: "veri toplanmıyor" | Resim ve ses için gerçeğe uygun beyan |
| Play hazırlığı, satır 280 | Gizlilik politikası: yalnızca cihazda işlenir | §5'teki saklama süreleri ve silme |
| `docs/EKSIKLER.md:74`, `76`, `91` | `live` tanımlı değil, derlenmiyor, silinecek | Güncel değil; `live` artık Gradle'da tanımlı |
| `server/README.md` | Eski Windows sunucusu, silinecek | Üretim sunucusunu anlatmalı |
| `strings.xml` `consent_*` | Yalnızca fotoğrafı anlatıyor | Film için boyama ve ses onayı eklenmeli |

Telefon sunucusunun (`phone-server/`) ana uygulamadan ayrılması bu karardan etkilenmez.

## 8. Riskler

| Risk | Önlem |
|---|---|
| Sunucu kapalıyken film yapılamaz | Resimler telefonda kalır; düğme bekler, sonra yeniden dener |
| Film hazırlığı fotoğraf dönüştürmeyi yavaşlatır | Ayrı servis, düşük öncelik, aynı anda tek film |
| Çok kullanıcıda kuyruk uzar | Cihaz başına günlük sınır; çocuğa sıra durumu gösterilir |
| Sunucuya sızılırsa çocuk verisi açığa çıkar | Kısa saklama süresi, filme özel gizli kod, günlüklerde içerik yok |
| Kukla "çizgi film" gibi hissettirmez | §4.5'teki dokunuşlar; Adım 1'de çocuklarla denenir, sonra yatırım yapılır |
| Çocuğun konuşması anlaşılmaz | Simge kartları her zaman var |
| Faz 1 `server/` klasörünü siler | §7.3'teki değişiklikler Faz 1 başlamadan 9 Aralık planına işlenir |
| Sunucunun adresi değişir, yüklü uygulamalar bağlanamaz | Yayından önce alan adı (§7.2) |

## 9. Sunucu ne kadar güçlü olmalı?

| Sunucu | Ne yapılabilir |
|---|---|
| 2 çekirdek, 2 GB bellek | Simgelerle kukla filmi. Ses için small model denenir; bellek dar kalabilir. |
| 4+ çekirdek, 8 GB bellek | Kukla filmi ve sesli tarif (medium ya da large). **Önerilen başlangıç.** |

Bu tablo model belleklerine dayanan bir tahmindir; Adım 1'de gerçek sunucuda ölçülür.

## 10. Karar bekleyenler

1. **Sunucunun işlemcisi ve belleği:** Ses modelinin boyutunu ve aynı anda kaç film yapılabileceğini belirler.
2. **Fotoğrafı telefon mu, sunucu mu çevirsin?** Önerim: telefon (§7.1, A seçeneği).
3. **Sürüm:** Film 2.0'a mı girsin, 2.1'e mi kalsın? Önerim: 2.1. Adım 2 zaten 2.0'ın parçası; Adım 1 şimdi yapılabilir.
4. **Hazır sayfalar:** 5 resim sayısına girsin mi? Önerim: hayır; filmde konuk olarak seçilebilsin.

**Verilen kararlar (15 Aralık 2026):**

- Sunucuda ekran kartı yok. Film kâğıt kukla tekniğiyle yapılır; yapay zekâ videosu kapsam dışı.
- Play'e sunuculu sürüm çıkar (§7). Ekibin 9 Aralık kararını değiştirdiği için Sila ve Volkan'ın da onaylaması gerekir.
- Filmin müziği örnek filmdeki gibi kalır: `muzik.py` ile notalardan üretilir, hazır kayıt kullanılmaz.

## 11. Doğrulama notları

- Sunucuya bağlanılmadı. Bilgiler depodaki belgelerden ve koddan okundu; gerçek sunucu farklı olabilir.
- Uygulama ve sunucu kodu derlenmedi ya da çalıştırılmadı. §4.4'teki film, uygulamadan bağımsız bir deneme betiğiyle üretildi ve filmden alınan örnek kareler gözle kontrol edildi.
- Whisper ve Wan hiç çalıştırılmadı; rakamlar kendi belgelerinden ve bağlantısı verilen makaleden.
- Dış servislerin koşullarına 15 Aralık 2026'da bakıldı. COPPA metni resmî eCFR yerine Cornell'in kopyasından okundu.
