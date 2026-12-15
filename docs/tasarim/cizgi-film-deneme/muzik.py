"""Filmin muzigi ve efektleri: hazir kayit kullanmadan, notalardan uretilir (telif sorunu yok).

160 vurus/dk secildi: 3 saniyelik her sahne tam 8 vurus, yani 2 olcu eder.
"""
import wave

import numpy as np

SR = 44100
BEAT = 60 / 160
rng = np.random.default_rng(7)


def hz(midi):
    return 440 * 2 ** ((midi - 69) / 12)


def pluck(midi, length, bright=.5):
    """Ukulele benzeri tel sesi (Karplus-Strong)."""
    n = int(SR / hz(midi))
    buf = rng.uniform(-1, 1, n)
    for _ in range(2):
        buf = bright * buf + (1 - bright) * np.roll(buf, 1)
    out = []
    for _ in range(int(length * SR / n) + 1):
        out.append(buf)
        buf = .996 * .5 * (buf + np.roll(buf, 1))
    y = np.concatenate(out)[:int(length * SR)]
    return y * np.linspace(1, 0, len(y)) ** .5


def bell(midi, length=.9):
    t = np.arange(int(length * SR)) / SR
    f = hz(midi)
    y = np.sin(2 * np.pi * f * t) * np.exp(-5 * t) + .35 * np.sin(2 * np.pi * f * 3.01 * t) * np.exp(-11 * t)
    return y * np.minimum(1, t / .003)


def bass(midi, length=.34):
    t = np.arange(int(length * SR)) / SR
    y = np.sin(2 * np.pi * hz(midi) * t) + .25 * np.sin(4 * np.pi * hz(midi) * t)
    return y * np.exp(-5 * t) * np.minimum(1, t / .005) * np.minimum(1, (length - t) / .02)


def sweep(f0, f1, length, decay):
    t = np.arange(int(length * SR)) / SR
    f = f0 * (f1 / f0) ** (t / length)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-decay * t) * np.minimum(1, t / .004) * np.minimum(1, (length - t) / .01)


def hiss(length, decay, smooth=1):
    n = int(length * SR)
    y = rng.uniform(-1, 1, n)
    y = np.convolve(y, np.ones(smooth) / smooth, "same") if smooth > 1 else np.diff(y, prepend=0) / 2
    return y * np.exp(-decay * np.arange(n) / SR)


# Olcu basina akor (bas, ukulele notalari): her satir bir sahne.
CHORDS = [
    (48, (60, 64, 67, 72)), (43, (59, 62, 67, 71)),  # C  G
    (45, (60, 64, 69, 72)), (41, (60, 65, 69, 72)),  # Am F
    (48, (60, 64, 67, 72)), (43, (59, 62, 67, 71)),  # C  G
    (41, (60, 65, 69, 72)), (43, (59, 62, 67, 74)),  # F  G
    (48, (60, 64, 67, 72)), (43, (59, 62, 67, 71)),  # C  G, sonra final C
]
# (vurus, nota) - olcunun basindan itibaren
TUNE = [
    [(0, 79), (1, 76), (1.5, 77), (2, 79), (3, 84)], [(0, 83), (1, 79), (2, 81), (2.5, 79), (3, 74)],
    [(0, 76), (.5, 76), (1, 81), (2, 79), (2.5, 76), (3, 72)], [(0, 77), (.5, 77), (1, 81), (2, 84), (3, 81)],
    [(0, 79), (1, 84), (2, 79), (3, 84)], [(0, 83), (1, 79), (2, 83), (3, 86)],
    [(0, 84), (1.5, 81), (2, 77), (3, 81)], [(0, 83), (1.5, 86), (2, 91)],
    [(0, 79), (.5, 79), (1, 76), (1.5, 77), (2, 79), (2.5, 81), (3, 79)], [(0, 83), (.5, 81), (1, 79), (1.5, 74)],
]


def soundtrack(path, seconds, scenes):
    """scenes: senaryodaki hareketler; efektler bunlara gore yerlesir."""
    music, fx = np.zeros(int(seconds * SR)), np.zeros(int(seconds * SR))

    def put(track, at, sound, gain):
        i = int(at * SR)
        sound = sound[:max(0, len(track) - i)]
        track[i:i + len(sound)] += gain * sound

    for bar, (root, notes) in enumerate(CHORDS):
        start = bar * 4 * BEAT
        calm = bar in (6, 7)  # Uzay sahnesi: vurmali yok, daha hafif.
        ending = bar == 9
        for b in range(2 if ending else 4):
            at = start + b * BEAT
            if b % 2 == 0:
                put(music, at, bass(root if b == 0 else root + 7 - (12 if root > 44 else 0)), .34)
            for strum in ((0, .5) if not calm else (0,)):
                for i, n in enumerate(notes if strum == 0 else notes[::-1]):
                    put(music, at + strum * BEAT + i * .011, pluck(n, .55), .10 if strum == 0 else .065)
            if not calm:
                put(music, at, sweep(140, 48, .12, 22), .42 if b % 2 == 0 else 0)
                put(music, at + BEAT / 2, hiss(.05, 70), .10)
                if b % 2 == 1:
                    put(music, at, hiss(.09, 45, 3), .16)
        for beat, note in TUNE[bar]:
            put(music, start + beat * BEAT, bell(note, 1.6 if calm else .9), .15)
    last = (9 * 4 + 2) * BEAT  # 14,25. saniye: kapanis akoru
    put(music, last, bass(36, .7), .34)
    for i, n in enumerate((60, 64, 67, 72, 76, 84)):
        put(music, last + i * .02, pluck(n, .74), .13)
    put(music, last, bell(84, .74), .16)

    length = seconds / len(scenes)
    for k, motion in enumerate(scenes):
        at = k * length
        if motion == "FLY":
            n = int(1.5 * SR)
            whoosh = np.convolve(rng.uniform(-1, 1, n), np.ones(14) / 14, "same") * np.sin(np.pi * np.linspace(0, 1, n)) ** 1.5
            put(fx, at + .05, whoosh, .55)
            put(fx, at + .15, sweep(220, 900, .9, 2.2), .07)
        else:
            put(fx, at + .18, sweep(300, 950, .13, 9), .24)  # Karakter "pop" diye cikar.
        if motion == "JUMP":
            for j in range(3):
                put(fx, at + .5 + .95 * j, sweep(240, 620, .28, 6), .20)
                if at + .5 + .95 * j + .684 < at + length:
                    put(fx, at + .5 + .95 * j + .684, sweep(170, 70, .14, 16), .34)
    for i in range(3):  # Finalde uc misafir sirayla gelir.
        put(fx, (len(scenes) - 1) * length + .5 + .16 * i, sweep(360 + 90 * i, 1000 + 160 * i, .12, 9), .18)

    mix = music + fx
    echo = int(.11 * SR)
    mix[echo:] += .16 * mix[:-echo]
    mix = np.tanh(1.5 * mix / np.abs(mix).max()) * .8
    fade = int(.25 * SR)
    mix[-fade:] *= np.linspace(1, 0, fade)
    with wave.open(str(path), "wb") as f:
        f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR)
        f.writeframes((mix * 32767).astype("<i2").tobytes())
