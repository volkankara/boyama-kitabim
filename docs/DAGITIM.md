# Dağıtım ve güncelleme

Bu belge, internetteki dönüştürme sunucusunun nasıl kurulduğunu, nasıl güncellendiğini ve bir güncelleme sorun çıkarırsa nasıl geri dönüldüğünü anlatır. Sunucudaki hiçbir güncelleme adımı root yetkisi istemez.

## Ortamlar

| Ortam | Çizimi kim yapar | Eşleme dosyası | Uygulama derlemesi |
|---|---|---|---|
| Geliştirme | Geliştiricinin bilgisayarındaki sunucu (yerel ağ) | `server/connection.properties` | `live` sürümü, varsayılan eşleme |
| Test | Sunucu yok; örnek çizim ya da cihazdaki modeller | — | `demo` ve `offline` sürümleri |
| Üretim | İnternetteki sunucu, OpenAI görsel modeli | `server/production.properties` | `live` sürümü, üretim eşlemesi |

Eşleme dosyalarını sunucu kurulumu üretir. Uygulamaya gömülen erişim anahtarını içerdikleri için depoya girmezler. Alanları `server/connection.example.properties` açıklar. OpenAI anahtarı yalnızca sunucudaki `~/boyama/openai.key` dosyasında durur.

## Sunucunun bir kerelik hazırlığı

Yalnızca bu adımlar root ister. `SUNUCU` yerine sunucunun IP adresini, `anahtar.pub` yerine deploy için kullanılacak SSH açık anahtarını yazın.

```sh
useradd -m -s /bin/bash boyama
install -d -m 700 -o boyama -g boyama /home/boyama/.ssh
install -m 600 -o boyama -g boyama anahtar.pub /home/boyama/.ssh/authorized_keys
loginctl enable-linger boyama
```

Kullanıcının parolası ve sudo yetkisi yoktur; yalnızca SSH anahtarıyla girilir. `enable-linger`, kullanıcı servisinin oturum açılmadan ve yeniden başlatmadan sonra da çalışmasını sağlar. Sunucuda bir güvenlik duvarı varsa 18443 numaralı TCP bağlantı noktası açılmalıdır.

Sunucu Python 3.13 ister. Sistemde yoksa `boyama` kullanıcısı kendi ev dizinine kurar:

```sh
python3 -m venv ~/.uv && ~/.uv/bin/pip install uv
```

OpenAI anahtarı, sunucuda `boyama` kullanıcısıyla bir kez yazılır:

```sh
(umask 077; read -rsp "OpenAI anahtarı: " k && printf '%s\n' "$k" > ~/boyama/openai.key)
```

## Standart güncelleme

1. Testleri çalıştırın (aşağıda).
2. Değişikliği commit edin ve uzak depoya gönderin.
3. Aynı commit'i sunucuya kurun:

   ```sh
   server/deploy/deploy.sh boyama@SUNUCU
   ```

4. Üç yerin aynı commit'te olduğunu doğrulayın:

   ```sh
   git rev-parse HEAD
   git ls-remote origin "$(git branch --show-current)"
   ssh boyama@SUNUCU 'basename "$(readlink boyama/current)"'
   ```

5. Sunucu eşlemesi değiştiyse (ilk kurulum, yeni sertifika) uygulamaları yeniden derleyin.

Betik yalnızca commit edilmiş dosyaları gönderir; çalışma dizinindeki kaydedilmemiş değişiklikler sunucuya gitmez. Yeni sürüm önce içe aktarma ve kurulum denetiminden geçer; geçemezse çalışan sürüme dokunulmaz. Geçerse servis yeniden başlatılır (birkaç saniyelik kesinti) ve `/health` yanıtı beklenir. Yanıt gelmezse betik kendiliğinden bir önceki sürüme döner ve hata koduyla çıkar.

## Geri dönüş

Sunucu son beş sürümü saklar. Eski bir commit'e dönmek, onu yeniden kurmaktır; dosyaları sunucuda durduğu için yükleme yapılmaz:

```sh
ssh boyama@SUNUCU 'ls -t boyama/releases'
server/deploy/deploy.sh -c ESKI_COMMIT boyama@SUNUCU
```

## Sunucudaki düzen

```
~/boyama/
  current -> releases/<commit>   çalışan sürüm
  releases/<commit>/server/      o commit'teki server/ dizini
  venvs/<özet>/                  requirements.txt içeriğine göre Python ortamı
  identity/                      sertifika yetkilisi, sunucu sertifikası, erişim anahtarı
  models/                        yerel çizim modelleri (OpenAI anahtarı yoksa kullanılır)
  openai.key                     OpenAI anahtarı
  production.properties          uygulamaların eşlemesi
```

Servis `systemctl --user status boyama`, günlükler `journalctl --user -u boyama` ile görülür.

## Testler

```sh
cd server && LOCALAPPDATA="$HOME/Library/Application Support" "$LOCALAPPDATA/BoyamaKitabim/Server/venv/bin/python" -m unittest tests/test_service.py
./gradlew :app:testLiveReleaseUnitTest :app:testOfflineReleaseUnitTest :app:testDemoReleaseUnitTest -PpersonalReleaseTest=true
```

## Uygulamaları üretim sunucusuyla derlemek

```sh
./gradlew :app:assembleLiveRelease -PtargetAbi=arm64-v8a -PpersonalReleaseTest=true -Pconnection=server/production.properties
xcodebuild -project ios/BoyamaKitabim.xcodeproj -scheme BoyamaKitabim -configuration Release \
    -destination 'generic/platform=iOS' -allowProvisioningUpdates DEVELOPMENT_TEAM=EKIP_KIMLIGI \
    BOYAMA_CONNECTION=server/production.properties build
```

`personalReleaseTest=true`, release paketini bu bilgisayarın kişisel geliştirme sertifikasıyla imzalar. Bu paket test için elden dağıtılabilir; mağaza yayını ayrı bir yayın anahtarı ister. Dağıtılan APK'lar depoya girmeyen `outputs/` klasöründe, `BoyamaKitabim-<sürüm>-<derleme>-live-<commit>.apk` adıyla tutulur.
