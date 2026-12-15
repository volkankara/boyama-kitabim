# Çizgi Filmim: iOS yapısı

- **Tarih:** 15 Aralık 2026
- **Durum:** Taslak, onay bekliyor
- **Ana belge:** [Çizgi Filmim](2026-12-15-cizgi-film-design.md). Akış, sunucu uçları, senaryo biçimi ve saklama süreleri oradadır; burada yalnızca iOS'a özgü olan anlatılır.
- **İncelenen kod:** `ios/`, `volkankara` dalı @ `6f38dcf`

## 1. Özet

Film sunucuda üretildiği için iOS'ta **film motoru yazılmaz**. iOS'un dört işi var:

1. Bitmiş boyamaları kalıcı saklamak (bugün saklanmıyor).
2. Beş resimden sonra film rafını açmak.
3. Resimleri, sesi ve senaryoyu sunucuya göndermek.
4. Filmi indirip oynatmak, isteğe bağlı kaydetmek.

Yeni bir kütüphane eklenmez. SwiftUI, AVFoundation, AVKit ve Photos yeterlidir.

## 2. Bugünkü kod

| Bulgu | Nerede | Anlamı |
|---|---|---|
| 🔴 Boyama yalnızca bellekte. Çıkınca, bitirince ya da uygulama kapanınca kaybolur. | `BookModel.document`, `leavePainting`, `finishPainting` | İlk iş kalıcı depo |
| 🔴 `PaintDocument` yalnızca boş sayfadan açılıyor | `PaintDocument.init(page:)` | Kayıtlı renklerle açma eklenmeli |
| 🟠 Adres, sertifika ve erişim anahtarı dönüştürücünün içinde, dışarıya kapalı | `ServerConverter` | Film istemcisi aynı bağlantıyı kullanabilsin diye ayrılmalı |
| 🟠 Test hedefi yok | `BoyamaKitabim.xcodeproj` | Depo ve istemci için test hedefi eklenmeli |
| 🟠 `NSAllowsArbitraryLoads` açık | `Info.plist` | Sunucuya alan adı verilince kaldırılmalı |
| 🟢 Metinler, şablonlar ve sunucu eşlemesi Android projesinden otomatik geliyor | `sync_android_resources.py` | Yeni metinler iki kez yazılmaz |
| 🟢 Android çizimleri iOS'ta çizilebiliyor | `VectorDrawable.swift` | Hareket simgeleri iki uygulamada aynı olur |
| 🟢 `BoyamaKitabim/` klasörü Xcode ile eşitleniyor | `PBXFileSystemSynchronizedRootGroup` | Yeni Swift dosyaları projeye kendiliğinden girer |
| 🟢 Boya ve çizgi tek resimde birleştirilebiliyor | `PaintDocument.merged()` | Sunucuya gidecek resim hazır |
| 🟢 En düşük sürüm iOS 17 | proje ayarı | Güncel SwiftUI ve mikrofon izni arayüzleri kullanılabilir |

## 3. Katmanlar

```
Ekranlar (SwiftUI)
  Gallery/  Çalışmalarım        Film/  Seç · Anlat · Kontrol · Hazırla · İzle · Filmlerim
        │                             │
Durum   BookModel (var olan)     FilmModel (yeni, @MainActor)
        │                             │
Veri    ArtworkStore             FilmStore · VoiceRecorder · FilmClient
                                      │
Ağ                               ServerConnection ◀── ServerConverter (var olan)
```

`BookModel` büyütülmez. Film kendi modelini kullanır; iki modelin ortak noktası `ArtworkStore` olur.

## 4. Yeni ve değişen dosyalar

```
ios/BoyamaKitabim/
  Store/
    ArtworkStore.swift       boyamaları diske yazar, listeler, siler
    FilmStore.swift          filmleri ve süren işin kimliğini saklar
  Server/
    ServerConnection.swift   adres, sertifika, anahtar, URLSession (ServerConverter'dan çıkar)
    FilmClient.swift         /v1/films uçları
  Film/
    Storyboard.swift         senaryo modeli (Codable)
    FilmRules.swift          film_rules.json okuyucusu
    FilmModel.swift          akışın durumu
    VoiceRecorder.swift      tarif ve seslendirme kaydı
    FilmPickScreen.swift · FilmTellScreen.swift · FilmReviewScreen.swift
    FilmWaitScreen.swift · FilmPlayerScreen.swift · FilmShelfScreen.swift
  Gallery/
    ArtworksScreen.swift     Çalışmalarım
  ParentGate.swift           ebeveyn kapısı
ios/BoyamaKitabimTests/
    ArtworkStoreTests.swift · StoryboardTests.swift · FilmClientTests.swift

app/src/main/assets/film_rules.json   iki uygulamanın ortak kuralları
```

| Değişen dosya | Ne değişir |
|---|---|
| `BookModel.swift` | `Route`'a yeni ekranlar; `paint`, `leavePainting` ve `finishPainting` depoya yazar, silmez |
| `PaintDocument.swift` | Kayıtlı renk katmanıyla açan `init(page:colors:)` |
| `ColoringScreen.swift` | Geri düğmesi artık "sil" değil "kaydet ve çık" |
| `CameraScreen.swift` | Çalışmalarım ve film rafına giriş |
| `ServerConverter.swift` | Bağlantı bilgisini `ServerConnection`'dan alır; davranışı değişmez |
| `sync_android_resources.py` | `film_rules.json` ve hareket simgelerini de kopyalar |
| `project.pbxproj` | Mikrofon açıklaması (`NSMicrophoneUsageDescription`), test hedefi, film kaydını da anlatan galeri izni metni |

`film_rules.json` iki uygulamada ayrı ayrı yazılacak kuralları tek yerde toplar: en az ve en çok resim sayısı, hareket listesi, her hareketin simgesi ve adı.

## 5. Kalıcı depo

```
Application Support/
  artworks/<uuid>/
    meta.json      { id, kind, status, painted, createdAt, updatedAt, version }
    lines.png      çizgi sayfası
    colors.png     renk katmanı
    thumb.png      raf için küçük resim
    finished.png   "Bitti" denince birleşik resim
  films/<uuid>/
    meta.json      { id, artworks, storyboard, state, createdAt, version }
    film.mp4
    poster.jpg
```

- `meta.json` alanları Android'deki `ArtworkRepository` ile aynı anlamı taşır. `kind` `PHOTO` ya da `TEMPLATE`, `status` `IN_PROGRESS` ya da `DONE` olur.
- **Özgün fotoğraf saklanmaz.** Boyama için gerekmez; tutulmayan fotoğraf sızamaz.
- Klasörler iCloud yedeğine girmez (`isExcludedFromBackup`). Android'deki `allowBackup=false` kararıyla uyumlu.
- Dosyalar önce geçici ada yazılır, sonra taşınır. Yarım yazılan çalışma oluşmaz.
- Geri alma geçmişi saklanmaz; son hâl saklanır.
- Film için sayılan çalışma: `kind == PHOTO`, `status == DONE`, `painted == true`.

```swift
actor ArtworkStore {
    func list() throws -> [Artwork]
    func create(kind: ArtworkKind, page: ColoringPage) throws -> Artwork
    func save(_ id: UUID, colors: CGImage, painted: Bool) throws
    func finish(_ id: UUID, merged: UIImage) throws
    func delete(_ id: UUID) throws
}
```

`PaintDocument` ekrana bağlı olduğu için resim ana iş parçacığında alınır, yalnızca sıkıştırma ve dosyaya yazma depoda yapılır. Kayıt; geri dönünce, "Bitti" denince ve uygulama arka plana geçince olur.

## 6. Film akışı

```swift
enum FilmStep {
    case pick, tell(Int), review
    case uploading(Double), waiting(position: Int?)
    case ready(URL), failed(FilmProblem)
}
```

1. **Seç.** En az 5, en çok 8 resim. Beşten azsa film düğmesi kapalıdır, yıldızlar kaç resim kaldığını gösterir.
2. **Anlat.** Film taslağı sunucuda açılır. Çocuk sıradaki resmi anlatırken önceki resim ve ses yüklenir.
3. **Kontrol.** Sunucunun anladığı hareket simge olarak görünür; dokununca değişir. Ses gelmediyse ya da anlaşılmadıysa hazır bir hareket seçilidir.
4. **Hazırla.** Uygulama durumu 2 saniyede bir sorar. Film kimliği ve gizli kodu başlamadan önce `FilmStore`'a yazılır. Uygulama kapansa bile açılınca kaldığı yerden sorar.
5. **İzle.** Film önce diske iner, sonra `AVPlayer` ile oynar; internetsiz yeniden izlenir.

İlk sürümde arka plan indirmesi yoktur. İş sunucuda sürdüğü için uygulama kapalıyken telefonun çalışması gerekmez. Film 24 saat içinde indirilmezse sunucudan silinir; uygulama bunu "filmi yeniden yapalım" diye gösterir, resimler telefonda durur.

```swift
struct FilmClient {
    func create() async throws -> FilmTicket                         // id + secret
    func upload(page: Data, lines: Data, scene: Int, to: FilmTicket) async throws
    func describe(voice: URL, scene: Int, in: FilmTicket) async throws -> SceneGuess
    func start(_ storyboard: Storyboard, _ ticket: FilmTicket) async throws
    func status(_ ticket: FilmTicket) async throws -> FilmStatus
    func download(_ ticket: FilmTicket, to: URL) async throws
    func narrate(_ audio: URL, _ ticket: FilmTicket) async throws
    func delete(_ ticket: FilmTicket) async throws
}
```

`ServerConnection` bugünkü güvenlik davranışını korur: yalnızca HTTPS, yalnızca eşlenen sertifika, `ephemeral` oturum. Alan adına geçilince sistem sertifikası kullanılır ve `NSAllowsArbitraryLoads` kaldırılır.

## 7. Ses kaydı

- **Biçim:** AAC, `.m4a`, tek kanal. Android de aynı biçimi gönderir; sunucu tek biçim bekler.
- **Tarif:** Resim başına en fazla 10 saniye. Düğmeye basınca başlar, yeniden basınca ya da süre dolunca biter.
- **Seslendirme:** 15 saniye. Kayıt sırasında film **sessiz** oynar. Yoksa hoparlörden çıkan müzik mikrofona girer ve filmde iki kez duyulur. Müziği sunucu sonradan ekler.
- **Kesinti:** Telefon çalarsa kayıt iptal olur, çocuk yeniden dener.
- **Silme:** Yükleme bitince ya da ekrandan çıkınca telefondaki ses dosyası silinir.
- **İzin:** Ebeveyn onayından sonra, yalnızca Anlat ekranında istenir. Reddedilirse akış simgelerle sürer.

## 8. Ebeveyn kapısı ve onay

| Yer | Kapı |
|---|---|
| Film için ilk kullanım: resim ve sesin sunucuya gideceği bilgisi | Onay ekranı + kapı |
| Mikrofon izni | Onaydan sonra |
| Filmi Fotoğraflar'a kaydetme, paylaşma | Kapı |
| iOS Ayarları'nı açma | Kapı |

Film onayı bugünkü fotoğraf onayından ayrı tutulur (`film_consent.v1`). Eski onay yalnızca fotoğrafı anlatıyordu. Film onayı verilmezse boyama etkilenmez.

## 9. App Store için önemli engel

Apple'ın [inceleme kuralları](https://developer.apple.com/app-store/review/guidelines/) (16 Ekim 2026 sürümü) iki şey söylüyor:

- **1.3:** Kids kategorisindeki uygulamalar, kimliği belli eden bilgiyi ya da cihaz bilgisini üçüncü taraflara gönderemez.
- **5.1.4:** Çocuktan fotoğraf, video, çizim gibi kişisel bilgi toplayan uygulama gizlilik politikası taşımalı ve çocuk gizliliği yasalarına uymalıdır.

**Film hattı** resimleri ve sesi yalnızca kendi sunucumuza gönderir. Gizlilik politikası ve onay yine gerekir.

**Bugünkü fotoğraf dönüştürme** ise sunucuda `openai.key` varsa çocuğun fotoğrafını OpenAI'a iletiyor. Kids kategorisinde yayın için bu çözülmeli. Seçenekler:

| Seçenek | Fotoğraf nereye gider | Durum |
|---|---|---|
| Sunucunun kendi modeli (`engine.py`) | Yalnızca kendi sunucumuza | Kod hazır; çizim kalitesi değerlendirilmeli. **İlk denenecek.** |
| Motor v2'nin iOS'a taşınması | Telefonda kalır | En iyi gizlilik; ayrı ve büyük bir iş |
| OpenAI ile devam | OpenAI'a | Kids kategorisi kuralıyla çelişiyor |

Bu konu filmi beklemez ve film de onu beklemez; yayından önce karara bağlanmalıdır.

## 10. Yapım adımları

Her adım ayrı PR'dır ve uygulamayı çalışır bırakır.

| Adım | İçerik | Bitti sayılır |
|---|---|---|
| **i1** | `ServerConnection` ayrılır, test hedefi eklenir | Fotoğraf dönüştürme eskisi gibi çalışıyor |
| **i2** | `ArtworkStore`, Çalışmalarım, geri = kaydet | 5 resim boyanıp uygulama kapatılınca beşi de duruyor ve boyamaya devam edilebiliyor |
| **i3** | `film_rules.json`, raf, resim seçme | 4 resimde kapalı, 5 resimde açık; boş sayfa sayılmıyor |
| **i4** | Ebeveyn kapısı ve film onayı, `FilmClient`, kontrol, bekleme, izleme | Simgelerle film yapılıyor; beklerken kapatılan uygulama filmi buluyor; film internetsiz oynuyor |
| **i5** | Mikrofon, sesli tarif | İzin verilmeyince film yine yapılıyor; ses dosyası telefonda kalmıyor |
| **i6** | Seslendirme, kaydetme, paylaşma | Kayıtta müzik yankısı yok; kaydetme kapının arkasında |

- **i1, i2 ve i3** sunucuyu beklemeden yapılabilir.
- **i4** ana belgedeki Adım 4'ü (sunucuda film) bekler.
- `film_rules.json` ve `meta.json` alanları Android ile birlikte kararlaştırılır; önce yazan taraf diğerini de bağlar.

## 11. Testler

- **Otomatik:** Depo geçici klasörde (yaz, oku, yarım yazma, bozuk `meta.json`), senaryo JSON'u Android ile ortak örnek dosyayla, istemci `URLProtocol` sahtesiyle (kopan bağlantı, 401, 429, süresi dolmuş film).
- **Gerçek iPhone'da elle:** Mikrofon, telefon araması kesintisi, sessiz mod, düşük depolama, uygulamayı beklerken kapatma.

## 12. Doğrulama notları

- iOS kodu okundu; bu belge Windows'ta hazırlandığı için derlenmedi ve çalıştırılmadı. Buradaki Swift parçaları arayüz taslağıdır.
- Apple kuralları 15 Aralık 2026'da kendi sayfasından okundu.
- Uygulama yalnızca iPhone ve dikey ekran için. Film yatay olduğundan dikey ekranda küçük görünür; tam ekran yatay izleme i4'te denenmeli.
