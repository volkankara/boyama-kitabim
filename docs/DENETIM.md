# Denetim ve hedefler

| | |
|---|---|
| **Tarih** | 9 Aralık 2026 |
| **İncelenen** | Boyama Kitabım 1.9.0 (`main` @ `a871c2b`) |
| **Hazırlayan** | Sıla |
| **Durum** | Hedefler onaylandı (Sıla, 10 Aralık 2026) |

Bu belge iki soruya cevap verir:
1. **Bugün neredeyiz?**
2. **Google Play'de yayına çıkmak için nereye varmalıyız?**

Ayrıntılı kanıtlar ilgili belgelerde; burası özet ve hedef listesi.

## 1. Kapsam ve yöntem

| Yöntem | Ne yapıldı | Belge |
|---|---|---|
| Kod incelemesi | `app/`, `phone-server/`, `server/`, derleme ayarları, manifest | [EKSIKLER.md](EKSIKLER.md) bölüm 2 |
| Kullanım denemesi | Uygulama emülatörde baştan sona kullanıldı | [EKSIKLER.md](EKSIKLER.md) bölüm 1.1 (K1–K9) |
| Senaryo testi | 12 olumlu ve 14 olumsuz senaryo; birim ve cihaz testleri | [TEST-RAPORU-2026-12-09.md](TEST-RAPORU-2026-12-09.md) |
| Çizim denemesi | 10 kamu malı fotoğrafla üç farklı çizim yolu karşılaştırıldı | [Motor v2 tasarımı](tasarim/2026-12-09-cizim-motoru-v2-design.md) §1 |

## 2. Karne

Her alan için bugünkü durum, hedef ve hedefe varıldığını gösteren ölçüt. "Nerede" sütunu işin yapılacağı fazı gösterir (§3).

| Alan | Bugün | Hedef (2.0) | Ölçüt | Nerede |
|---|---|---|---|---|
| **Çocuk deneyimi** | 🔴 Sonuç ekranında detay ve oran soruluyor (K9). Fotoğraf iki kez onaylanıyor. Geri tuşu boyamayı siliyor (K1). Uygulama doğrudan kamerayla açılıyor (K3). | Çocuğa hiçbir ayar sorulmaz. Tek onay. Geri tuşu kaydeder. Ana ekran: Fotoğraf çek · Hazır boyamalar · Çalışmalarım. | Sonuç ekranında yalnızca 2 düğme var. Geri tuşu sonrası çalışma Çalışmalarım'da duruyor. | Motor v2, Faz 2 |
| **Çizim kalitesi** | 🔴 Aile fotoğraflarında kişiler kayboluyor, gövde tek leke (K5). Karanlık fotoğrafta boş sayfa (K13). | Fotoğraftaki herkes ve yüzleri çizili. Kıyafet ayrıntısı korunuyor. Kötü fotoğrafta çocuğa doğru uyarı. | Cihaz kabul testleri yeşil (her yüz çizili, leke yok, bölgeler kapalı). Sıla'nın göz kontrolü onaylı. | Motor v2 |
| **Çalışmaların güvenliği** | 🔴 Fotoğraf boyamaları sistemin silebildiği önbellekte. Yer azalınca yarım boyama siliniyor; testte yeniden üretildi (K10). Aynı anda tek boyama (U1). Bitenler uygulamada görünmüyor (U2). | Her çalışma kalıcı klasörde (`filesDir/artworks/<id>/`). Birden fazla yarım çalışma. | Önbellek temizliği ve uygulama kapanması sonrası çalışma korunuyor (cihaz testi). | Faz 2 |
| **Gizlilik ve mağaza uyumu** | 🟠 İnternet izni yok ✅. Yedekleme açık. Onay reddedilince bütün uygulama kapanıyor (K14). Geliştirici özellikleri çocuğa açık (K6). AnimeGAN modeli ticari olmayan lisanslı. | Veri cihazdan çıkmaz, yedeklenmez. Onay yalnızca fotoğraf yolunda. Yalnızca açık lisanslı modeller. Paylaşma ebeveyn kapısı arkasında. | Birleşik manifestte `INTERNET` yok ve `allowBackup=false`. Veri güvenliği formu: "veri toplanmıyor". | Motor v2, Faz 2, Faz 3 |
| **Kararlılık** | 🟢 26 senaryoda hiç çökme yok ✅. Native bellek sızıntıları var. Küçük fotoğrafta yanlış hata mesajı (K11). Hata ekranında işe yaramayan "Tekrar dene" (K12). | Her hata doğru ve kısa mesajla, doğru bir sonraki adımla gösterilir. Sızıntı yok. | Olumsuz senaryoların her biri beklenen hata türünü veren bir cihaz testiyle korunuyor. | Motor v2, Faz 1 |
| **Kod sağlığı** | 🟠 Yaklaşık 1.900 satır ölü kod. Kullanılmayan `live` sürümü. Ana uygulamada telefon sunucusu bağlantısı. Eski Windows sunucusu repoda. | Kullanılmayan her şey silinmiş. Eski motor yerine küçük, test edilen yeni motor. | Silme sonrası bütün testler yeşil; model dosyaları 43 MB'tan yaklaşık 25 MB'a iniyor. | Motor v2, Faz 1 |
| **Testler** | 🟠 Birim testleri 57/57 ✅. Cihaz testlerinde 1 kırmızı (K15), 5 atlanan. CI yok. | Her PR'da CI çalışıyor. Motor için test seti ve kabul testleri var. | GitHub Actions yeşil. Cihaz testleri her `sila → main` PR'ından önce emülatörde yeşil. | Faz 0, Motor v2 |
| **Yayın altyapısı** | 🔴 Yayın sürümü debug imzalı. Küçültme (R8) yok; APK 130 MB. Dağıtım GitHub'dan APK ile. | Play App Signing ile imzalı AAB. R8 açık. Sürüm 2.0.0. | Play iç test kanalına yüklenen AAB'de çökme ve politika uyarısı yok. Cihaz başına indirme 150 MB'ın altında. | Faz 4 |
| **Hız** | 🟢 Emülatörde dönüşüm 5–6 sn. Gerçek telefonda ölçülmedi. | Orta seviye telefonda tek kişi ≤ 5 sn, 5 kişi ≤ 10 sn. | Gerçek telefonda ölçüm, Motor v2 PR 2 sonunda. | Motor v2 |

🔴 yayını engeller · 🟠 yayından önce düzelmeli · 🟢 iyi durumda, korunmalı

## 3. Yol haritası

Sıra önemli: her adım bir öncekinin üzerine kurulur. Her adım `sila`'dan açılan kısa bir branch'te yapılır, PR ile `sila`'ya girer, sonra Volkan'ın incelemesiyle `main`'e gider.

| Sıra | Adım | Kapattığı maddeler | Tasarım |
|---|---|---|---|
| 0 | **CI:** her PR'da derleme, birim testleri, lint | Testler | [Play hazırlığı](tasarim/2026-12-09-play-store-hazirlik-design.md) §6.2 |
| 1 | **Motor v2:** sade ekranlar, yeni çizim motoru, eski motorun silinmesi (3 PR) | K5, K6 (kısmen), K9, K11–K13, K15 | [Motor v2](tasarim/2026-12-09-cizim-motoru-v2-design.md) |
| 2 | **Faz 1, kararlılık:** sızıntılar, hata eşleme, eski sunucuların ve `live` sürümünün silinmesi | Bölüm 2.3–2.6 | Play hazırlığı §6.3 |
| 3 | **Faz 2, çalışmalar:** kalıcı depo, ana ekran, Çalışmalarım, geri = kaydet, onay yalnızca fotoğraf yolunda | U1, U2, U6, K1–K3, K10, K14 | Play hazırlığı §6.4 |
| 4 | **Faz 3, mağaza uyumu:** yedeklemeyi kapatma, ebeveyn kapısı arkasında paylaş, küçük düzeltmeler | U3, K6, K7 | Play hazırlığı §6.5 |
| 5 | **Faz 4, yayın paketi:** R8, AAB, imzalama, 2.0.0 | Yayın altyapısı | Play hazırlığı §6.6 |

## 4. "Yayına hazır" tanımı

2.0.0, aşağıdakilerin hepsi doğru olduğunda yayına hazırdır:

- [ ] Karnedeki bütün 🔴 ve 🟠 alanlar hedefe ulaşmış.
- [ ] CI yeşil; cihaz testleri emülatörde ve bir gerçek telefonda yeşil.
- [ ] Sıla'nın göz kontrolü yeni motorla onaylı.
- [ ] Birleşik manifestte `INTERNET` izni yok, `allowBackup=false`.
- [ ] Uygulamada yalnızca açık lisanslı modeller var; lisans notları "Hakkında" ekranında.
- [ ] Gizlilik politikası sayfası yayında.
- [ ] Play Console formları dolu: hedef kitle 4–8 yaş, veri güvenliği, içerik derecelendirmesi.
- [ ] Kapalı test tamamlanmış: yeni kişisel hesapsa en az 12 test kullanıcısı, 14 gün.

## 5. Alınan kararlar

| Tarih | Karar | Neden |
|---|---|---|
| 9 Ara | Çalışma `sila` branch'inde yapılır | Proje Volkan'ın; değişiklikler ayrı ve incelenebilir kalmalı |
| 9 Ara | Uygulama Play'de **ücretsiz**, **Volkan Kara'nın** hesabından yayınlanır | Sıla'nın kararı |
| 9 Ara | Dağıtım yalnızca Play; GitHub APK'ları 1.9.0'da durur | Tek kanal; eski sürümden veri taşıma gerekmez |
| 9 Ara | Adım adım ilerlenir (yaklaşım A) | Küçük, incelenebilir PR'lar |
| 9 Ara | Çocuğa hiçbir ayar sorulmaz; sonuç ekranında yalnızca "Boyayalım!" ve "Tekrar çek" var | 4–8 yaş bu seçenekleri anlayamaz (K9) |
| 9 Ara | Fotoğraf onay ekranı kalkar | Çocuk iki kez onay veriyordu |
| 9 Ara | Çizim motoru açık lisanslı yeni yolla yeniden yazılır (Informative Drawings + kişi ayırma + yüz yakın planı) | Aile fotoğrafları çalışır; AnimeGAN lisans sorunu kalkar |
| 9 Ara | Kotlin'de kalınır, Flutter'a geçilmez | Kod hazır ve çalışıyor; motor Android kütüphanelerine bağlı; hedef yalnızca Android |
| 9 Ara | Veritabanı yok; her çalışma kendi klasöründe | Asıl veri resim; kayıt az; dosya modeli daha basit ve tutarlı |
| 9 Ara | Sunucu yok; her şey telefonda | Maliyet ve bakım yok; çocuk fotoğrafları cihazdan çıkmaz |
| 9 Ara | Şimdilik gerçek test telefonu yok; hız ölçümü emülatörde eski motora göre yapılır | Gerçek ölçüm Motor v2 PR 2 sonunda |
| 10 Ara | Motor v2 tasarımı ve bu belgedeki hedefler onaylandı | Uygulama planına geçilebilir |

## 6. Açık konular

| Konu | Kimde |
|---|---|
| Play hazırlığı tasarımının onayı | Sıla |
| Play Console formları, gizlilik politikası sayfasının barındırılması, mağaza görselleri | Volkan |
| `server/` silinmeden önce `arsiv/1.9.0` etiketi | Volkan |
| Gerçek bir Android test telefonu (tercihen orta seviye) | Sıla / Volkan |
| Proje lisansı (repoda `LICENSE` dosyası yok) | Volkan |
