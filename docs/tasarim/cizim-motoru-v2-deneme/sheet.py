"""usage: python -I sheet.py <photos_dir> <out_dir> <dest.html>  — self-contained comparison page."""
import base64
import sys
from pathlib import Path

import cv2

photos, out, dest = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
COLS = [("photo", "Fotoğraf"), ("mevcut", "Bugünkü motor"),
        ("opensketch+opensketch", "Yeni · Ayrıntılı"), ("anime+anime", "Yeni · Sade")]
ROWS = [("aile-blaha", "Aile · 3 kişi, sarılmış"), ("aile-haise", "Aile · 5 kişi, oturan/ayakta"),
        ("aile-stafford", "Aile portresi"), ("aile-slayton", "Aile portresi"), ("aile-cooper", "Anne ve kızları"),
        ("astronaut", "Tek kişi"), ("grace-hopper", "Tek kişi"), ("ginsburg", "Tek kişi"),
        ("hadfield", "Tek kişi"), ("jemison", "Tek kişi")]


def tile(col: str, stem: str) -> str:
    p = photos / f"{stem}.jpg" if col == "photo" else out / col / f"{stem}.png"
    img = cv2.imread(str(p))
    if img is None:
        err = out / col / f"{stem}-error.png"
        return f'<div class="miss">{"hata verdi" if err.exists() else "yok"}</div>'
    s = 520 / max(img.shape[:2])
    img = cv2.resize(img, (int(img.shape[1] * s), int(img.shape[0] * s)), interpolation=cv2.INTER_AREA)
    ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, 82])
    return f'<img alt="" src="data:image/jpeg;base64,{base64.b64encode(buf).decode()}">'


rows = []
for stem, label in ROWS:
    cells = "".join(f'<figure>{tile(c, stem)}<figcaption>{t}</figcaption></figure>' for c, t in COLS)
    rows.append(f'<section><h2>{label}</h2><div class="grid">{cells}</div></section>')

dest.write_text(f"""<!doctype html><html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Boyama sayfası karşılaştırma</title>
<style>
:root{{--bg:#fffbf5;--fg:#20302b;--muted:#50625a;--card:#fff;--line:#c5cfc5}}
@media (prefers-color-scheme:dark){{:root{{--bg:#151c19;--fg:#e0e8df;--muted:#b9c9bd;--card:#212b25;--line:#46564b}}}}
body{{margin:0;padding:16px;background:var(--bg);color:var(--fg);font:15px/1.5 system-ui,sans-serif}}
h1{{font-size:22px;margin:0 0 4px}} p{{color:var(--muted);margin:0 0 16px;max-width:70ch}}
h2{{font-size:16px;margin:24px 0 8px}}
.grid{{display:grid;grid-template-columns:repeat(4,1fr);gap:10px}}
@media (max-width:760px){{.grid{{grid-template-columns:repeat(2,1fr)}}}}
figure{{margin:0;background:var(--card);border:1px solid var(--line);border-radius:10px;padding:6px}}
img{{width:100%;height:auto;display:block;border-radius:6px;background:#fff}}
figcaption{{font-size:13px;color:var(--muted);padding:4px 2px 0}}
.miss{{aspect-ratio:3/4;display:grid;place-items:center;color:var(--muted)}}
</style></head><body>
<h1>Boyama sayfası karşılaştırması</h1>
<p>Aynı fotoğraf, üç yol. <b>Bugünkü motor</b>: uygulamanın şu anki çıktısı (Orta detay). <b>Yeni · Ayrıntılı</b>: Informative Drawings
opensketch modeli + herkesin yüzü için yakın plan + temizlik. <b>Yeni · Sade</b>: aynı hat, anime stili (daha az çizgi).
Yeni yollar fotoğraftaki herkesi alır, arka planı siler, geniş fotoğraflarda yatay sayfa kullanır. Atılacak bir denemedir.</p>
{''.join(rows)}
</body></html>""")
print(dest, dest.stat().st_size // 1024, "KB")
