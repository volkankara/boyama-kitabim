"""Throwaway spike: photo -> kid coloring page via a learned line model + segmentation cleanup.

usage: python -I lineart.py <models_dir> <photos_dir> <out_dir> <model...>
"""
import sys
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter

PAGE_W, PAGE_H, MARGIN = 1152, 1536, 56
WORK_LONG = 1024  # line-model working resolution (long side)


def segment(models: Path, bgr: np.ndarray) -> np.ndarray:
    """Selfie-multiclass labels at photo size: 0 bg, 1 hair, 2 body skin, 3 face skin, 4 clothes, 5 other."""
    it = Interpreter(str(models / "parts.tflite"))
    it.allocate_tensors()
    rgb = cv2.cvtColor(cv2.resize(bgr, (256, 256), interpolation=cv2.INTER_AREA), cv2.COLOR_BGR2RGB)
    it.set_tensor(it.get_input_details()[0]["index"], ((rgb.astype(np.float32) - 127.5) / 127.5)[None])
    it.invoke()
    scores = it.get_tensor(it.get_output_details()[0]["index"])[0]
    h, w = bgr.shape[:2]
    up = np.stack([cv2.resize(scores[..., c], (w, h), interpolation=cv2.INTER_LINEAR) for c in range(6)], -1)
    return up.argmax(-1).astype(np.uint8)


def people_mask(labels: np.ndarray) -> np.ndarray:
    person = (labels != 0).astype(np.uint8)
    person = cv2.morphologyEx(person, cv2.MORPH_OPEN, np.ones((5, 5), np.uint8))
    n, cc, stats, _ = cv2.connectedComponentsWithStats(person)
    if n <= 1:
        return person
    largest = stats[1:, cv2.CC_STAT_AREA].max()
    keep = np.zeros_like(person)
    for i in range(1, n):  # keep every sizeable person, not just the biggest
        if stats[i, cv2.CC_STAT_AREA] >= largest * 0.04:
            keep[cc == i] = 1
    return cv2.morphologyEx(keep, cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8))


def lines(session: ort.InferenceSession, rgb01: np.ndarray) -> np.ndarray:
    out = session.run(None, {"image": rgb01.transpose(2, 0, 1)[None].astype(np.float32)})[0][0, 0]
    return np.clip(out, 0, 1)  # white = paper


def faces(models: Path, bgr: np.ndarray) -> list[tuple[int, int, int, int]]:
    h, w = bgr.shape[:2]
    det = cv2.FaceDetectorYN.create(str(models / "face.onnx"), "", (w, h), 0.7)
    _, found = det.detect(bgr)
    return [] if found is None else [tuple(int(v) for v in f[:4]) for f in found]


def closeup_ink(face_session: ort.InferenceSession, crop: np.ndarray, size: tuple[int, int]) -> np.ndarray:
    """Draw a face crop at 512px, then shrink to its page size keeping thin strokes."""
    s = 512 / max(crop.shape[:2])
    cw, ch = max(8, (int(crop.shape[1] * s) // 8) * 8), max(8, (int(crop.shape[0] * s) // 8) * 8)
    big = cv2.resize(crop, (cw, ch), interpolation=cv2.INTER_CUBIC)
    raw = lines(face_session, cv2.cvtColor(big, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0)
    ink = (raw < 0.45).astype(np.uint8)
    # outlines, not shading: hollow every mass thicker than ~8px at close-up scale
    core = cv2.erode(ink, np.ones((9, 9), np.uint8))
    ink &= 1 - cv2.dilate(core, np.ones((3, 3), np.uint8))
    n, cc, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
    for i in range(1, n):
        if st[i, cv2.CC_STAT_AREA] < 40:
            ink[cc == i] = 0
    ink = cv2.dilate(ink, np.ones((3, 3), np.uint8)).astype(np.float32)
    return (cv2.resize(ink, size, interpolation=cv2.INTER_AREA) > 0.3).astype(np.uint8)


def page(models: Path, session: ort.InferenceSession, bgr: np.ndarray,
         face_session: ort.InferenceSession | None = None) -> tuple[np.ndarray, int]:
    face_boxes = faces(models, bgr) if face_session is not None else []
    labels = segment(models, bgr)
    person = people_mask(labels)
    labels[person == 0] = 0
    ys, xs = np.nonzero(person)
    if len(xs):
        x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
        px, py = int((x1 - x0) * 0.06), int((y1 - y0) * 0.06)
        x0, y0 = max(0, x0 - px), max(0, y0 - py)
        x1, y1 = min(bgr.shape[1], x1 + px), min(bgr.shape[0], y1 + py)
    else:
        x0, y0, x1, y1 = 0, 0, bgr.shape[1], bgr.shape[0]
    crop, lab, msk = bgr[y0:y1, x0:x1], labels[y0:y1, x0:x1], person[y0:y1, x0:x1]

    # fit the crop into the page; wide group photos get a landscape page
    PW, PH = (PAGE_H, PAGE_W) if crop.shape[1] > crop.shape[0] * 1.05 else (PAGE_W, PAGE_H)
    s = min((PW - 2 * MARGIN) / crop.shape[1], (PH - 2 * MARGIN) / crop.shape[0])
    w, h = int(crop.shape[1] * s), int(crop.shape[0] * s)
    ox, oy = (PW - w) // 2, (PH - h) // 2

    # line model on a background-free photo
    ws = WORK_LONG / max(crop.shape[:2])
    ww, wh = (int(crop.shape[1] * ws) // 8) * 8, (int(crop.shape[0] * ws) // 8) * 8
    small = cv2.resize(crop, (ww, wh), interpolation=cv2.INTER_AREA)
    m_small = cv2.resize(msk, (ww, wh), interpolation=cv2.INTER_NEAREST)
    small[m_small == 0] = 255
    raw = lines(session, cv2.cvtColor(small, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0)
    raw = cv2.resize(raw, (w, h), interpolation=cv2.INTER_CUBIC)

    ink = np.zeros((PH, PW), np.uint8)
    ink[oy:oy + h, ox:ox + w] = (raw < 0.55).astype(np.uint8)

    # redraw every face from a close-up so small faces in group photos stay readable
    for fx, fy, fw, fh in face_boxes:
        bx0, by0 = max(0, fx - int(fw * 0.25)), max(0, fy - int(fh * 0.35))
        bx1, by1 = min(bgr.shape[1], fx + int(fw * 1.25)), min(bgr.shape[0], fy + int(fh * 1.2))
        if bx1 <= x0 or by1 <= y0 or bx0 >= x1 or by0 >= y1:
            continue
        bx0, by0, bx1, by1 = max(bx0, x0), max(by0, y0), min(bx1, x1), min(by1, y1)
        px0, py0 = ox + int((bx0 - x0) * s), oy + int((by0 - y0) * s)
        px1, py1 = ox + int((bx1 - x0) * s), oy + int((by1 - y0) * s)
        if px1 - px0 < 12 or py1 - py0 < 12:
            continue
        face_crop = bgr[by0:by1, bx0:bx1].copy()
        face_crop[person[by0:by1, bx0:bx1] == 0] = 255
        new = closeup_ink(face_session, face_crop, (px1 - px0, py1 - py0))
        # replace inside an ellipse so the seam is invisible
        region = np.zeros((py1 - py0, px1 - px0), np.uint8)
        cv2.ellipse(region, ((px1 - px0) // 2, (py1 - py0) // 2), ((px1 - px0) // 2, (py1 - py0) // 2), 0, 0, 360, 1, -1)
        old = ink[py0:py1, px0:px1]
        ink[py0:py1, px0:px1] = np.where(region == 1, new, old)

    # hollow out solid dark masses (black hair, glasses, dark shirts) into outlines
    core = cv2.erode(ink, np.ones((9, 9), np.uint8))
    ink &= 1 - cv2.dilate(core, np.ones((3, 3), np.uint8))

    # segmentation boundaries -> guaranteed closed regions (outline thicker than inner parts)
    lab_p = np.zeros((PH, PW), np.uint8)
    lab_p[oy:oy + h, ox:ox + w] = cv2.resize(lab, (w, h), interpolation=cv2.INTER_NEAREST)
    lab_p = cv2.medianBlur(lab_p, 9)
    inner = np.zeros_like(ink)
    inner[:, 1:] |= (lab_p[:, 1:] != lab_p[:, :-1])
    inner[1:, :] |= (lab_p[1:, :] != lab_p[:-1, :])
    outline = ((lab_p > 0).astype(np.uint8))
    outline = cv2.morphologyEx(outline, cv2.MORPH_GRADIENT, np.ones((3, 3), np.uint8))
    ink |= cv2.dilate(inner, np.ones((3, 3), np.uint8))
    ink |= cv2.dilate(outline, np.ones((7, 7), np.uint8))

    # kid-friendly cleanup: drop specks, thicken, close gaps
    clothes = cv2.erode((lab_p == 4).astype(np.uint8), np.ones((9, 9), np.uint8))
    n, cc, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
    for i in range(1, n):
        a = st[i, cv2.CC_STAT_AREA]
        if a < 90:
            ink[cc == i] = 0
        elif a < 600:  # shirt prints / logos: drop small clutter that sits wholly on clothes
            x, y, bw, bh = st[i, :4]
            piece = cc[y:y + bh, x:x + bw] == i
            if clothes[y:y + bh, x:x + bw][piece].all():
                ink[y:y + bh, x:x + bw][piece] = 0
    ink = cv2.dilate(ink, np.ones((3, 3), np.uint8))
    ink = cv2.morphologyEx(ink, cv2.MORPH_CLOSE, np.ones((5, 5), np.uint8))
    # swallow tiny paper islands into the ink so nothing is too small to tap
    paper = (1 - ink).astype(np.uint8)
    n, cc, st, _ = cv2.connectedComponentsWithStats(paper, connectivity=4)
    regions = 0
    for i in range(1, n):
        a = st[i, cv2.CC_STAT_AREA]
        if a < 260:
            ink[cc == i] = 1
        elif a >= 1500:
            regions += 1
    out = (255 * (1 - ink)).astype(np.uint8)
    out = cv2.GaussianBlur(out, (0, 0), 1.1)  # soft anti-aliased edge
    return out, regions


def main() -> None:
    """variant spec: <body_model>[+<face_model>], e.g. 'anime+contour'"""
    models, photos, out = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    for spec in sys.argv[4:]:
        body, _, face = spec.partition("+")
        session = ort.InferenceSession(str(models / f"{body}.onnx"))
        face_session = ort.InferenceSession(str(models / f"{face}.onnx")) if face else None
        (out / spec).mkdir(parents=True, exist_ok=True)
        for p in sorted(photos.glob("*.jpg")):
            img, regions = page(models, session, cv2.imread(str(p)), face_session)
            cv2.imwrite(str(out / spec / f"{p.stem}.png"), img)
            print(f"{spec:18s} {p.stem:14s} regions>=1500px: {regions}")


if __name__ == "__main__":
    main()
