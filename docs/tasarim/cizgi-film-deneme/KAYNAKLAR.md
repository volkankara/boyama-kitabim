# Çizgi film denemesi

Beş boyanmış sayfadan ve `senaryo.json` dosyasından 15 saniyelik müzikli film üretir. Ekran kartı kullanmaz, uygulamadan bağımsızdır.

```sh
pip install numpy pillow imageio-ffmpeg==0.8.2
python docs/tasarim/cizgi-film-deneme/kukla_film.py
```

Çıktı `kukla-film.mp4` bu klasöre yazılır ve git'e girmez.

## Sayfaların kaynağı

| Dosya | Kaynak |
|---|---|
| `child-*` | `app/src/demo/assets/sample_coloring_page.png` |
| `cat-*`, `penguin-*`, `rocket-*`, `longneck-*` | Uygulamanın hazır şablonları (`app/src/main/res/drawable/template_*.xml`) |

`-cizgi` çizgi sayfası, `-boyali` boyanmış hâlidir. Boyamaları bir çocuk değil, deneme betiği yaptı. Gerçek kişilere ait fotoğraf ya da boyama yoktur.

Müzik ve efektler `muzik.py` içinde notalardan üretilir; hazır ses kaydı kullanılmaz.
