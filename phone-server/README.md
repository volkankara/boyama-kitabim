# phone-server: Boyama Sunucusu (eski)

> **Durum:** 1.x döneminden kalma. Play sürümüne girmez. Ana uygulamadaki bağlantısı Play hazırlığının Faz 1'inde kaldırılacak.

## Genel bakış

Ana uygulamayla aynı telefona kurulan ayrı, küçük bir Android uygulaması (`com.boyamakitabim.sunucu`).

1. Bir yetişkin, Gemini gibi bir araçla hazırladığı çizimi bu uygulamada "yayınlar".
2. Çocuk ana uygulamada **Hazır boyamalar → Sunucudaki çizimi boya** yoluyla o sayfayı açar.

## Bileşenler

| Dosya | Görevi |
|---|---|
| `ServerActivity.kt` | Yetişkinin çizim seçtiği ekran |
| `PageStore.kt` | Yayınlanan sayfayı saklar |
| `PageServer.kt` | Yalnızca `127.0.0.1` üzerinde dinleyen küçük HTTP sunucusu (NanoHTTPD) |
| `PageProvider.kt` | Sayfayı ana uygulamaya `content://com.boyamakitabim.sunucu.pages/v1/page` üzerinden verir; yalnızca aynı imzalı uygulamalar okuyabilir |

İki uygulamanın aynı sertifikayla imzalanması gerekir. Play'de uygulamayı Google'ın anahtarı imzalayacağı için bu şart Play sürümünde sağlanamaz. Bağlantının kaldırılmasının bir nedeni de bu.

## Ayrıca bakınız

Kullanım adımları ve protokol: [1.9.0 README arşivi](../docs/arsiv/README-1.9.0.md), "Samsung'da Boyama Sunucusu" bölümü.

Neden kaldırılıyor: [docs/EKSIKLER.md](../docs/EKSIKLER.md) bölüm 2.6 ve [Play hazırlığı](../docs/tasarim/2026-12-09-play-store-hazirlik-design.md) §6.3.
