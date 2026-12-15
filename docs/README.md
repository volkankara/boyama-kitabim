# docs: proje belgeleri

Projeye yeni gelen biri için okuma sırası:

1. **[DENETIM.md](DENETIM.md)**: Bugün neredeyiz, nereye gidiyoruz? Karne, yol haritası, "yayına hazır" tanımı ve alınan kararlar. **Önce bunu okuyun.**
2. **[EKSIKLER.md](EKSIKLER.md)**: Bulunan her eksik, numarasıyla.
   - **U:** ürün eksikleri.
   - **K:** kullanırken ve testte görülenler.
   - **Bölüm 2:** mimari eksikler.

   Diğer belgeler bu numaralara atıf yapar (ör. "K10").
3. **[TEST-RAPORU-2026-12-09.md](TEST-RAPORU-2026-12-09.md)**: Bugünkü uygulamanın emülatörde olumlu ve olumsuz senaryolarla testi ve otomatik testlerin sonuçları.
4. **Tasarım belgeleri:** Kod yazılmadan önce ne yapılacağını ve neden yapılacağını anlatırlar.

| Belge | Konu | Durum |
|---|---|---|
| [Play Store'a hazırlık](tasarim/2026-12-09-play-store-hazirlik-design.md) | Faz 0–4: CI, kararlılık, kalıcı çalışmalar, mağaza uyumu, yayın paketi | Onay bekliyor |
| [Çizim motoru v2](tasarim/2026-12-09-cizim-motoru-v2-design.md) | Yeni, açık lisanslı çizim motoru ve çocuk için sade fotoğraf akışı | Onaylandı, 10 Aralık 2026 |
| [Çizgi Filmim](tasarim/2026-12-15-cizgi-film-design.md) | Beş boyamadan, çocuğun sesli tarifiyle 15 saniyelik film; sunucu ve Android | Onay bekliyor |
| [Çizgi Filmim: iOS yapısı](tasarim/2026-12-15-cizgi-film-ios-design.md) | Aynı özelliğin iOS dosyaları, deposu ve adımları | Onay bekliyor |

## Klasörler

| Klasör | İçerik |
|---|---|
| `tasarim/` | Tasarım belgeleri. Ad biçimi: `YYYY-AA-GG-konu-design.md` |
| `tasarim/cizim-motoru-v2-deneme/` | Motor v2 denemesinin Python betikleri (`lineart.py`: başvuru uygulaması, `sheet.py`: karşılaştırma sayfası) ve fotoğraf kaynakları (`KAYNAKLAR.md`) |
| `tasarim/cizgi-film-deneme/` | Örnek kukla filmini üreten Python betikleri, senaryo ve örnek sayfalar (`KAYNAKLAR.md`) |
| `arsiv/` | Değiştirilmeden saklanan eski belgeler. Örneğin 1.9.0 README'si |

## Yazım kuralları

- **Dil:** Belgeler Türkçe yazılır.
- **Tarih:** Belgede tarih gün ay yıl olarak yazılır. Bulgu ya da karar eklerken tarihi ve kaynağını (test, kullanıcı geri bildirimi, kod incelemesi) belirtin.
- **Tamamlanan maddeler:** Biten bir madde EKSIKLER'den silinmez. Yanına hangi PR ile kapandığı yazılır. Böylece geçmiş izlenebilir kalır.
- **Repoya girmeyenler:** `karsilastirma-deneme.html` yerel bir deneme çıktısıdır ve git'e girmez. Gerçek kişilere ait aile ya da çocuk fotoğrafları da repoya girmez.
