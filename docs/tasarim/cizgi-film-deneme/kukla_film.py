"""Kagit kukla filmi denemesi: boyanmis sayfalar + senaryo -> 15 saniyelik MP4.

Kullanim: python kukla_film.py [cikti.mp4]
Gerekenler: numpy, pillow, imageio-ffmpeg. Ekran karti kullanmaz.
"""
import json
import math
import random
import subprocess
import sys
import time
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from muzik import soundtrack

HERE = Path(__file__).resolve().parent
OUT_W, OUT_H, FPS = 1280, 720, 24
W, H = 1440, 810  # Sahne cikti karesinden genis; kamera bunun icinde gezer.
GROUND = 690
INK = (38, 34, 46)


# ---------- Sayfadan karakter kesme ----------

def cut(name):
    """Cizgi sayfasinda kenara baglanan bosluk arka plandir; kalan karakterdir."""
    lines = Image.open(HERE / f"sayfalar/{name}-cizgi.png").convert("L")
    paint = Image.open(HERE / f"sayfalar/{name}-boyali.png").convert("RGB")
    padded = Image.new("L", (lines.width + 2, lines.height + 2), 255)
    padded.paste(lines.point(lambda v: 255 if v > 140 else 0), (1, 1))
    ImageDraw.floodfill(padded, (0, 0), 128)
    mask = padded.crop((1, 1, lines.width + 1, lines.height + 1)).point(lambda v: 0 if v == 128 else 255)
    share = np.asarray(mask).mean() / 255
    backdrop = np.asarray(paint)[np.asarray(mask) == 0]
    color = tuple(int(v) for v in np.median(backdrop, axis=0))
    framed = not .03 < share < .9  # Kesilemeyen resim cerceveli kart olarak oynar.
    if framed:
        mask = Image.new("L", lines.size, 255)
    border = 8
    big = Image.new("L", (lines.width + 40, lines.height + 40), 0)
    big.paste(mask, (20, 20))
    sticker = big.filter(ImageFilter.MaxFilter(2 * border + 1)).filter(ImageFilter.GaussianBlur(1.6))
    sticker = sticker.point(lambda v: max(0, min(255, (v - 90) * 3)))
    inner = big.filter(ImageFilter.GaussianBlur(.8))
    rgb = Image.new("RGB", big.size, "white")
    colored = Image.new("RGB", big.size, "white")
    colored.paste(paint, (20, 20))
    rgb.paste(colored, mask=inner)
    rgb.putalpha(sticker)
    box = sticker.getbbox()
    return rgb.crop(box), share, (None if min(color) > 245 else color), framed


# ---------- Kukla: konum, donme, esneme, bukulme ----------

def pose(x=0., y=0., rot=0., sx=1., sy=1., bend=0.):
    return dict(x=x, y=y, rot=rot, sx=sx, sy=sy, bend=bend)


def draw_puppet(stage, sprite, height, p, shadow=True):
    """Sprite'i ayak noktasindan tutup tek seferde esnetir, buker, dondurur ve yerlestirir."""
    k = height / sprite.height
    w, h = sprite.width * k * p["sx"], height * p["sy"]
    c, s = math.cos(math.radians(p["rot"])), math.sin(math.radians(p["rot"]))
    u, v = np.meshgrid(np.linspace(0, 1, 5), np.linspace(0, 1, 9))  # v: 0 ayak, 1 bas
    lx = (u - .5) * w + p["bend"] * height * v ** 2
    ly = -v * h
    xs, ys = p["x"] + lx * c - ly * s, p["y"] + lx * s + ly * c
    x0, y0 = max(0, int(xs.min()) - 3), max(0, int(ys.min()) - 3)
    x1, y1 = min(W, int(xs.max()) + 4), min(H, int(ys.max()) + 4)
    if x1 - x0 < 2 or y1 - y0 < 2:
        return
    # Ters esleme: her hedef izgara noktasi sprite'in hangi noktasindan gelir?
    step = 24
    gx = np.unique(np.append(np.arange(0, x1 - x0, step), x1 - x0))
    gy = np.unique(np.append(np.arange(0, y1 - y0, step), y1 - y0))
    X, Y = np.meshgrid(gx + x0 - p["x"], gy + y0 - p["y"])
    ux, uy = X * c + Y * s, -X * s + Y * c
    vv = -uy / h
    sxs = ((ux - p["bend"] * height * np.clip(vv, 0, 1.2) ** 2) / w + .5) * sprite.width
    sys_ = (1 - vv) * sprite.height
    mesh = []
    for j in range(len(gy) - 1):
        for i in range(len(gx) - 1):
            mesh.append(((int(gx[i]), int(gy[j]), int(gx[i + 1]), int(gy[j + 1])),
                         (sxs[j, i], sys_[j, i], sxs[j + 1, i], sys_[j + 1, i],
                          sxs[j + 1, i + 1], sys_[j + 1, i + 1], sxs[j, i + 1], sys_[j, i + 1])))
    img = sprite.transform((x1 - x0, y1 - y0), Image.Transform.MESH, mesh, Image.Resampling.BILINEAR)
    if shadow:
        a = img.getchannel("A").point(lambda q: q * 70 // 255)
        stage.paste((20, 20, 50), (x0 + 9, y0 + 11), a)
    stage.paste(img, (x0, y0), img)


# ---------- Hareketler ----------

def back_out(t):
    t = min(1., max(0., t)) - 1
    return 1 + 2.7 * t ** 3 + 1.7 * t ** 2


def hop(t, period, height):
    """Ziplama: havada uzar, yere inince basilir."""
    f = (t % period) / period
    air = max(0., math.sin(math.pi * min(1., f / .72)))
    land = max(0., math.sin(math.pi * (f - .72) / .28)) if f > .72 else 0.
    return height * air, 1 + .07 * air - .17 * land


def move(motion, t, x, ground, phase=0., sway=46):
    if motion == "WAVE":
        b = math.sin(2 * math.pi * t * 1.35 + phase)
        y, sy = hop(t + phase, 1.1, 26)
        return pose(x + 10 * b, ground - y, 5 * b, 1 / sy, sy, .07 * b)
    if motion == "DANCE":
        b = math.sin(2 * math.pi * t * 1.0 + phase)
        sy = 1 - .08 * abs(math.cos(2 * math.pi * t + phase))
        return pose(x + sway * b, ground - 18 * abs(b), -9 * b, 1 / sy, sy, .13 * math.sin(2 * math.pi * t + phase - .6))
    if motion == "JUMP":
        y, sy = hop(t + phase, .95, 190)
        return pose(x, ground - y, 7 * math.sin(2 * math.pi * t / 1.9), 1 / sy, sy, .04 * math.sin(2 * math.pi * t * 1.05))
    if motion == "FLY":
        return pose(x, ground, 8 * math.sin(2 * math.pi * t * .55), 1, 1, .035 * math.sin(2 * math.pi * t * 1.1))
    return pose(x, ground)


# ---------- Arka planlar: her biri farkli hizda kayan kagit katmanlar ----------

def layer():
    return Image.new("RGBA", (W + 400, H), (0, 0, 0, 0))


def sky(top, bottom):
    ramp = np.linspace(0, 1, H)[:, None, None]
    a = np.array(top) * (1 - ramp) + np.array(bottom) * ramp
    return Image.fromarray(np.broadcast_to(a, (H, W + 400, 3)).astype(np.uint8)).convert("RGBA")


def hills(color, base, amp, wave, phase=0.):
    im = layer()
    pts = [(x, base + amp * math.sin(x / wave + phase) + amp * .4 * math.sin(x / wave * 2.3 + phase)) for x in range(0, W + 408, 8)]
    d = ImageDraw.Draw(im)
    shade = tuple(int(v * .82) for v in color)
    d.polygon([(0, H)] + [(x, y - 7) for x, y in pts] + [(W + 400, H)], fill=shade + (255,))
    d.polygon([(0, H)] + pts + [(W + 400, H)], fill=color + (255,))
    return im


def cloud(d, x, y, s, color=(255, 255, 255, 255)):
    for dx, dy, r in ((-60, 8, 38), (-18, -14, 52), (34, -4, 44), (72, 12, 30)):
        d.ellipse((x + (dx - r) * s, y + (dy - r) * s, x + (dx + r) * s, y + (dy + r) * s), fill=color)


def meadow():
    r = random.Random(3)
    far = layer(); d = ImageDraw.Draw(far)
    d.ellipse((1190, 70, 1330, 210), fill=(255, 214, 92, 255))
    for x, y, s in ((230, 150, 1.1), (760, 110, .8), (1560, 210, 1.2)):
        cloud(d, x, y, s)
    front = hills((104, 184, 96), 662, 10, 260, 1)
    d = ImageDraw.Draw(front)
    for _ in range(46):
        x, y = r.randrange(0, W + 400), r.randrange(706, H - 8)
        c = r.choice(((255, 255, 255), (255, 170, 200), (255, 225, 110)))
        for a in range(5):
            q = a * 2 * math.pi / 5
            d.ellipse((x + 7 * math.cos(q) - 5, y + 7 * math.sin(q) - 5, x + 7 * math.cos(q) + 5, y + 7 * math.sin(q) + 5), fill=c)
        d.ellipse((x - 4, y - 4, x + 4, y + 4), fill=(240, 160, 50))
    return [(sky((150, 214, 250), (226, 246, 255)), 0), (far, .25), (hills((164, 214, 150), 520, 42, 210), .5),
            (hills((132, 200, 122), 600, 26, 170, 2), .75), (front, 1)]


def party():
    r = random.Random(8)
    flags = layer(); d = ImageDraw.Draw(flags)
    cols = ((240, 92, 92), (255, 205, 74), (92, 178, 240), (130, 208, 120), (200, 130, 230))
    for row, (y0, sag) in enumerate(((40, 70), (150, 80))):
        y = lambda x: y0 + sag * math.sin(math.pi * ((x + row * 180) % 460) / 460)
        d.line([(x, y(x)) for x in range(0, W + 400, 6)], fill=INK, width=4)
        for i, x in enumerate(range(8, W + 360, 58)):
            d.polygon([(x, y(x)), (x + 44, y(x + 44)), (x + 22, y(x + 22) + 52)], fill=cols[(i + row) % 5])
    floor = layer(); d = ImageDraw.Draw(floor)
    d.rectangle((0, 610, W + 400, H), fill=(196, 134, 92))
    d.rectangle((0, 602, W + 400, 612), fill=(160, 104, 70))
    for x in range(0, W + 400, 130):
        d.line((x, 612, x - 60, H), fill=(172, 114, 78), width=4)
    dots = layer(); d = ImageDraw.Draw(dots)
    for _ in range(60):
        x, y, q = r.randrange(W + 400), r.randrange(590), r.randrange(8, 20)
        d.ellipse((x - q, y - q, x + q, y + q), fill=(255, 255, 255, 60))
    return [(sky((122, 92, 190), (238, 150, 190)), 0), (dots, .3), (flags, .6), (floor, 1)]


def ice(tint):
    top = tint or (170, 215, 245)
    far = layer(); d = ImageDraw.Draw(far)
    for x, h, w in ((120, 260, 210), (480, 190, 180), (900, 300, 240), (1330, 220, 200), (1680, 270, 220)):
        d.polygon([(x - w, 600), (x - w * .3, 600 - h * .8), (x, 600 - h), (x + w * .5, 600 - h * .55), (x + w, 600)], fill=(232, 246, 255, 255))
        d.polygon([(x, 600 - h), (x + w * .5, 600 - h * .55), (x + w, 600), (x + w * .1, 600)], fill=(196, 224, 244, 255))
    return [(sky(top, (240, 249, 255)), 0), (far, .4), (hills((214, 236, 250), 610, 14, 230), .7), (hills((246, 251, 255), 660, 8, 300, 1), 1)]


def space():
    r = random.Random(5)
    stars = layer(); d = ImageDraw.Draw(stars)
    for _ in range(170):
        x, y, q = r.randrange(W + 400), r.randrange(H), r.choice((1, 2, 2, 3, 4))
        d.ellipse((x - q, y - q, x + q, y + q), fill=(255, 246, 205, 255))
    planets = layer(); d = ImageDraw.Draw(planets)
    d.ellipse((1260, 110, 1480, 330), fill=(240, 150, 110)); d.ellipse((1300, 160, 1350, 205), fill=(218, 124, 90)); d.ellipse((1390, 230, 1425, 262), fill=(218, 124, 90))
    d.ellipse((190, 470, 330, 610), fill=(140, 200, 220)); d.arc((140, 500, 380, 580), -20, 200, fill=(250, 226, 150), width=13)
    return [(sky((28, 26, 74), (78, 52, 128)), 0), (stars, .5), (planets, .9)]


# ---------- Film ----------

def star(d, x, y, r, color):
    d.polygon([(x + (r if i % 2 == 0 else r * .45) * math.sin(i * math.pi / 5), y - (r if i % 2 == 0 else r * .45) * math.cos(i * math.pi / 5)) for i in range(10)], fill=color)


def extras(stage, kind, t):
    d = ImageDraw.Draw(stage)
    r = random.Random(11)
    if kind == "PARTY":
        for _ in range(60):
            x, y0, v, q = r.randrange(W), r.randrange(-H, H), r.randrange(130, 260), r.random() * 6
            y = (y0 + v * t) % (H + 40) - 20
            c = r.choice(((255, 205, 74), (92, 208, 240), (240, 92, 120), (150, 220, 130)))
            w = 4 + 8 * abs(math.sin(q + 5 * t))
            d.rectangle((x + 18 * math.sin(q + 2 * t) - w, y - 5, x + 18 * math.sin(q + 2 * t) + w, y + 5), fill=c)
    if kind == "ICE":
        for _ in range(70):
            x, y0, v, q = r.randrange(W), r.randrange(H), r.randrange(50, 120), r.randrange(3, 8)
            y = (y0 + v * t) % H
            d.ellipse((x + 20 * math.sin(t + q) - q, y - q, x + 20 * math.sin(t + q) + q, y + q), fill=(255, 255, 255))


def iris(frame, t, length):
    """Eski cizgi filmlerdeki gibi daire seklinde acilip kapanan gecis."""
    edge = .32
    k = min(1., t / edge, (length - t) / edge)
    if k >= 1:
        return frame
    m = Image.new("L", (OUT_W // 2, OUT_H // 2), 0)
    q = max(0., k) ** 1.4 * 380
    ImageDraw.Draw(m).ellipse((OUT_W / 4 - q, OUT_H / 4 - q, OUT_W / 4 + q, OUT_H / 4 + q), fill=255)
    return Image.composite(frame, Image.new("RGB", frame.size, INK), m.filter(ImageFilter.GaussianBlur(1)).resize(frame.size, Image.Resampling.BICUBIC))


def compose(scene, kind, layers, cast, t, length, last):
    stage = Image.new("RGB", (W, H))
    pan = (130 * t) if kind == "SPACE" else (34 * t)
    for im, depth in layers:
        x = int(round(pan * depth)) % 400
        stage.paste(im.crop((x, 0, x + W, H)), (0, 0), im.crop((x, 0, x + W, H)) if depth else None)
    if kind != "SPACE":
        extras(stage, kind, t)
    hero = cast[scene["pages"][0]]
    if scene["motion"] == "FLY":
        k = back_out(t / .9)
        x, y = -160 + 820 * k + 30 * math.sin(t * 2), 860 - 200 * k + 30 * math.sin(t * 2.6)
        p = move("FLY", t, x, y)
        p["rot"] += 22
        d = ImageDraw.Draw(stage)
        for i in range(12):
            age = (t * 1.6 + i / 12) % 1
            if age > t * 1.6: continue
            q = 10 + 34 * age
            a = math.radians(p["rot"] + 14)
            far = 10 + 300 * age
            cx = p["x"] - 30 - math.sin(a) * far + 16 * math.sin(i * 5) * age
            cy = p["y"] - 10 + math.cos(a) * far
            g = int(255 - 90 * age)
            d.ellipse((cx - q, cy - q, cx + q, cy + q), fill=(g, int(g * .93), min(255, int(g * .9 + 30))))
        draw_puppet(stage, hero, 560, p, shadow=False)
    else:
        if scene["motion"] == "WAVE":
            d = ImageDraw.Draw(stage)
            for i in range(5):
                a = t * 1.4 + i * 2 * math.pi / 5
                star(d, W / 2 + 330 * math.cos(a), 360 + 170 * math.sin(a), 15 + 5 * math.sin(t * 6 + i), (255, 214, 92))
        guests = scene["pages"][1:]
        spots = ((432, 400), (1190, 290), (205, 270))
        for i, name in enumerate(guests):
            x, size = spots[i]
            rise = back_out((t - .45 - .16 * i) / .5)
            p = move(scene["motion"], t, x, GROUND + 26 + (1 - rise) * 560, phase=1.3 * (i + 1), sway=16)
            draw_puppet(stage, cast[name], size, p)
        rise = back_out((t - .12) / .55)
        size = {"WAVE": 560, "JUMP": 400}.get(scene["motion"], 470)
        p = move(scene["motion"], max(0., t - .5), W / 2 + (70 if guests else 0), GROUND + 30 + (1 - rise) * 640, sway=16 if guests else 46)
        if scene["motion"] == "JUMP":  # Yerdeki golge, ziplayinca kuculur.
            q = 150 - .45 * (GROUND + 30 - min(GROUND + 30, p["y"]))
            ImageDraw.Draw(stage).ellipse((p["x"] - q, GROUND + 20, p["x"] + q, GROUND + 46), fill=(206, 224, 240))
        draw_puppet(stage, hero, size, p)
    # Kamera: yavas yakinlasma, hafif gezinme.
    zoom = 1 + .10 * (t / length) * (-1 if last else 1) + (.10 if last else 0)
    vw, vh = W / zoom, H / zoom
    cx = (W - vw) / 2 + 8 * math.sin(t * .9)
    cy = (H - vh) * .62
    cx = min(W - vw, max(0, cx))
    return stage.transform((OUT_W, OUT_H), Image.Transform.AFFINE, (vw / OUT_W, 0, cx, 0, vh / OUT_H, cy), Image.Resampling.BILINEAR)


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / "kukla-film.mp4"
    story = json.loads((HERE / "senaryo.json").read_text(encoding="utf-8"))
    clock = time.perf_counter()
    cast, tints = {}, {}
    for name in dict.fromkeys(p for s in story["scenes"] for p in s["pages"]):
        cast[name], share, tints[name], framed = cut(name)
        print(f"kesildi {name}: sayfanin %{share * 100:.0f}'i, arka plan rengi {tints[name]}, {'kart' if framed else 'kukla'}")
    cut_time = time.perf_counter() - clock
    length = story["durationMs"] / 1000 / len(story["scenes"])
    per_scene = round(length * FPS)
    sound = out.with_suffix(".wav")
    soundtrack(sound, story["durationMs"] / 1000, [s["motion"] for s in story["scenes"]])
    encoder = subprocess.Popen(
        [imageio_ffmpeg.get_ffmpeg_exe(), "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{OUT_W}x{OUT_H}",
         "-r", str(FPS), "-i", "-", "-i", str(sound), "-c:a", "aac", "-b:a", "160k", "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(out)],
        stdin=subprocess.PIPE)
    draw_time = 0.
    for n, scene in enumerate(story["scenes"]):
        kind = scene["background"]
        layers = {"MEADOW": meadow, "PARTY": party, "SPACE": space}[kind]() if kind != "ICE" else ice(tints[scene["pages"][0]])
        for f in range(per_scene):
            t = f / FPS
            began = time.perf_counter()
            frame = compose(scene, kind, layers, cast, t, length, n == len(story["scenes"]) - 1)
            raw = iris(frame, t, length).tobytes()
            draw_time += time.perf_counter() - began
            encoder.stdin.write(raw)
    encoder.stdin.close()
    if encoder.wait():
        raise SystemExit("Video sikistirilamadi")
    sound.unlink()
    print(f"kesme {cut_time:.1f} sn, cizim {draw_time:.1f} sn, toplam {time.perf_counter() - clock:.1f} sn, {out.stat().st_size / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
