# server: Windows sunucusu (eski)

> **Durum:** 1.x döneminden kalma. Bugünkü uygulama bu sunucuyu kullanmıyor. Play hazırlığının Faz 1'inde silinecek.
>
> Silinmeden önce:
> 1. `tests/fixtures/` altındaki test portreleri `app/src/androidTestOffline/assets/` altına taşınacak (bugün cihaz testleri buradan okuyor, `app/build.gradle.kts`).
> 2. Volkan `a871c2b` commit'ine `arsiv/1.9.0` etiketini atacak.

## Genel bakış

1.x sürümlerinde fotoğraf telefonda değil, aynı Wi-Fi'deki bir Windows bilgisayarda çiziliyordu. Bu klasör o bilgisayarda çalışan sunucudur.

| Dosya | Görevi |
|---|---|
| `Install-Server.ps1` | Python ortamını, modelleri ve HTTPS kimliğini kurar; oturum açılışında başlatır |
| `Start-Server.ps1` | Sunucuyu elle başlatır |
| `serve.py` | HTTPS sunucusu (port 18443) |
| `engine.py` | Fotoğrafı boyama sayfasına çeviren motor |
| `setup_instance.py` | Model dosyalarını SHA-256 ile doğrulayıp kurar; Android uygulamasını bu sunucunun sertifikasıyla eşler |
| `tests/` | Sunucu testleri ve test portreleri |

## Ayrıca bakınız

Kurulum ve HTTPS sözleşmesi: [1.9.0 README arşivi](../docs/arsiv/README-1.9.0.md), "Önceki yerel ağ sürümünün Windows sunucusu" ve "Arşivdeki 1.0 sürümünün HTTPS sözleşmesi" bölümleri.
