# Test raporu: 9 Aralık 2026

| | |
|---|---|
| **Sürüm** | Boyama Kitabım 1.9.0, `offlineDebug` (`sila` = `main` @ `a871c2b`, kodda değişiklik yok) |
| **Ortam** | Emülatör Boyama_API37 (Android 17, Pixel 7, arm64), Mac M5 |
| **Yöntem** | adb + uiautomator betikleriyle otomatik yürütüldü; her adımda ekran görüntüsü alındı |
| **Çökme** | **Hiç yok.** Çökme kaydı (`logcat -b crash`) bütün oturum boyunca boş kaldı |

Bulguların öncelikli listesi [EKSIKLER.md](EKSIKLER.md) içinde K10–K15 olarak yer alıyor.

## 1. Otomatik testler

| Takım | Sonuç |
|---|---|
| JVM birim testleri, `offline` | 22 / 22 geçti |
| JVM birim testleri, `demo` | 35 / 35 geçti |
| Cihaz testleri (`connectedOfflineDebugAndroidTest`) | 19 test: **13 geçti, 1 başarısız, 5 atlandı** |

**Başarısız test:** `StudioDeviceTest.allStagesAndDetailLevelsAreProducedOffline`
- Test, "Az" ve "Çok" detay sayfalarının birbirinden farklı olmasını bekliyor.
- En az bir portrede iki sayfa bayt bayt aynı çıktı.
- Bu, `main`'de zaten var olan bir hata (K15).

**Atlanan 5 test:** Bunlar özel bir parametre ya da ortam istiyor; normal çalıştırmada kendiliğinden atlanıyorlar.
- `LayerGuideDeviceTest` (2 test)
- `PhonePageDeviceTest` (telefon sunucusu gerekiyor)
- `PortraitAcceptanceDeviceTest.measureDrawingAndFillEveryCell`
- `StudioDeviceTest.budgetOnTwoCores`

Cihaz testleri bittiğinde Gradle uygulamayı kaldırdığı için uygulama yeniden yüklendi. İlk açılıştaki onay ekranı bu yüzden yeniden görünecek.

## 2. Olumlu senaryolar (beklenen: çalışması)

| # | Senaryo | Sonuç | Süre |
|---|---|---|---|
| P1 | Galeriden tek kişilik portre (JPEG) → çizim | ✅ | 5–6 sn |
| P2 | Galeriden 5 kişilik aile fotoğrafı → çizim | ✅ Açılıyor; kalite sorunu Motor v2'de (K5) | 5 sn |
| P3 | Aynı portre WEBP biçiminde | ✅ | 6 sn |
| P4 | EXIF'te "90° döndür" etiketi olan yatık fotoğraf | ✅ Önizleme ve çizim doğru yönde | 5 sn |
| P5 | Kenarları şeffaf PNG | ✅ | 6 sn |
| P6 | Çok büyük fotoğraf (6400×8000 px) | ✅ Küçültülüp işlendi | 5 sn |
| P7 | Fotoğraf sayfasını boya → geri al → Bitti → Galeriye kaydet | ✅ Galeride 1 dosya oluştu, "Galeriye kaydedildi" bildirimi çıktı, kamera ekranına dönüldü (K2) | — |
| P8 | Hazır boyamalar → Hayvanlar → Minik balık → boya | ✅ | — |
| P9 | Boyarken ana ekrana çık → geri gel | ✅ Boya korundu | — |
| P10 | Boyarken ekranı yatay çevir → geri dikey yap | ✅ Yatay düzen doğru, boya korundu | — |
| P11 | Boyarken arka planda sistem uygulamayı kapatsın → yeniden aç | ✅ Şablon boyaması aynen geri geldi | — |
| P12 | Onay ekranında "Onayla ve başla" | ✅ Kamera açıldı | — |

## 3. Olumsuz senaryolar (beklenen: düzgün hata, çökme yok)

| # | Senaryo | Beklenen | Gerçekleşen | Durum |
|---|---|---|---|---|
| N1 | İnsan olmayan manzara fotoğrafı | "Kişi bulunamadı" | "Fotoğrafta kişi seçilemedi…" | ✅ (ama "Tekrar dene" anlamsız, K12) |
| N2 | Tek renk, düz görüntü | "Kişi bulunamadı" | Aynı mesaj | ✅ (K12) |
| N3 | Kameradan insansız çekim (emülatörün sanal sahnesi) | "Kişi bulunamadı" | Aynı mesaj | ✅ (K12) |
| N4 | Çok küçük fotoğraf (30×36 px) | "Fotoğraf çok küçük" | **"Gelen çizim açılamadı. Yeni bir çizim almak için tekrar dene."** Yanlış ve yanıltıcı | ❌ K11 |
| N5 | Bozuk dosya (.jpg adlı rastgele veri) | "Açılamadı" | "Bu fotoğraf açılamadı. Telefonunda kayıtlı başka bir fotoğraf seçebilirsin." | ✅ |
| N6 | Çok karanlık portre | Uyarı ya da makul sayfa | "Boyama sayfan hazır" ama çizim neredeyse boş | ❌ K13 |
| N7 | 12 kişilik kolaj (kalabalık) | Herkes ya da anlamlı sayfa | Dağınık, anlamsız şekiller | ❌ Motor v2 kapsamında |
| N8 | Fotoğraf boyarken telefonun yeri azalır (sistem önbelleği temizler) ve uygulama kapanır | Boyama korunur | **Boyama silindi**; "Fotoğrafa artık erişilemiyor" | ❌ K10 |
| N9 | Kamera izni geri alınmış | Açıklama + alternatif | "Kamera izni gerekli"; Hazır boyamalar, Galeriden seç, Ayarları aç düğmeleri; "Ayarları aç" doğru sayfayı açtı | ✅ |
| N10 | Galeri seçicisini seçim yapmadan kapat | Kameraya dön | Kameraya döndü | ✅ |
| N11 | Onay ekranında "Şimdi değil" | Uygulama kısıtlı da olsa kullanılabilir | Uygulama kapandı; hazır boyamalara da girilemiyor | ❌ K14 |
| N12 | Dönüşüm sürerken geri tuşu | İptal, çökme yok | Önizlemeye döndü; tekrar dönüştürme çalıştı | ✅ |
| N13 | "Çizgi filme çevir"e çift dokunma | Tek dönüşüm | Tek dönüşüm; geri yığını temiz (iki geri tuşu → önizleme → kamera) | ✅ |
| N14 | Dönüşüm sürerken uygulamayı zorla kapat → yeniden aç | Çökme yok | Kamera ekranından açıldı, seçilen fotoğraf düştü | ✅ Kabul edilebilir |

## 4. Test edilemeyenler

- **Gerçek kamerayla gerçek bir kişi çekimi.** Emülatörün kamerası sanal bir sahne gösteriyor. Kamera yolu yalnızca olumsuz senaryoda (N3) denendi; olumlu yol galeri ve cihaz testleri (`OfflineDrawingTest.cameraAndTwoDifferentOfflinePaintings`) üzerinden doğrulandı.
- **Gerçek telefonda süre.** Emülatör süreleri (5–6 sn) gerçek bir orta seviye telefonu temsil etmiyor.
- **Depolama tamamen dolu olduğunda kayıt hatası.**
- **Android 8 (minSdk 26) cihazlar.**
- **TalkBack ile erişilebilirlik.**

## 5. Yeniden çalıştırma

Betikler geçici klasörde duruyor (`gallery_case.sh`, `flows.sh`, `make_test_images.py`); repoya alınmadı. Motor v2'de bu senaryolar repodaki cihaz testlerine dönüştürülecek: test seti, kalite kontrolleri ve hata mesajı testleri (tasarım belgesi §6.5).
