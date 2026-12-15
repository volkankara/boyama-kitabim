"""CPU inference for the private Boyama Kitabım conversion service."""
from io import BytesIO
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort
from PIL import Image, ImageOps, UnidentifiedImageError


class InvalidPhoto(ValueError):
    pass


class NoPerson(ValueError):
    pass


def decode_photo(data: bytes) -> np.ndarray:
    try:
        with Image.open(BytesIO(data)) as image:
            if image.format != "JPEG" or image.width * image.height > 8_000_000 or min(image.size) < 40:
                raise InvalidPhoto()
            image.draft("RGB", (1024, 1024))
            upright = ImageOps.exif_transpose(image).convert("RGB")
            upright.thumbnail((1024, 1024), Image.Resampling.LANCZOS)
            return np.asarray(upright)
    except (UnidentifiedImageError, OSError, Image.DecompressionBombError) as error:
        raise InvalidPhoto() from error


def largest_region(mask: np.ndarray) -> np.ndarray:
    count, labels, stats, _ = cv2.connectedComponentsWithStats(mask)
    if count < 2:
        raise NoPerson()
    label = 1 + np.argmax(stats[1:, cv2.CC_STAT_AREA])
    if stats[label, cv2.CC_STAT_AREA] < mask.size * 0.018:
        raise NoPerson()
    return (labels == label).astype(np.uint8)


def face_shape(ink: np.ndarray, face: np.ndarray) -> np.ndarray:
    # Smooth inverse mapping keeps glasses, hair and facial features attached to the face.
    h, w = ink.shape
    yy, xx = np.mgrid[:h, :w].astype(np.float32)
    bx, by, fw, fh = face[:4]
    def enlarge(cx: float, cy: float, rx: float, ry: float, amount: float) -> None:
        dx, dy = xx - cx, yy - cy
        gain = 1 - amount * np.maximum(0, 1 - (dx / rx) ** 2 - (dy / ry) ** 2) ** 2
        xx[:] = cx + dx * gain
        yy[:] = cy + dy * gain
    enlarge(bx + fw * .5, by + fh * .36, fw * .94, fh * .96, .13)
    for ex, ey in [face[4:6], face[6:8]]:
        enlarge(ex, ey, fw * .20, fh * .13, .17)
    return cv2.remap(ink, xx, yy, cv2.INTER_NEAREST, borderMode=cv2.BORDER_CONSTANT)


class DrawingEngine:
    model = "informative-drawings"

    def __init__(self, models: Path):
        options = ort.SessionOptions()
        options.intra_op_num_threads = 4
        options.inter_op_num_threads = 1
        cv2.setNumThreads(2)
        def session(name):
            return ort.InferenceSession(str(models / name), options, providers=["CPUExecutionProvider"])
        self.person = session("person.onnx")
        self.lines = session("contour.onnx")
        self.faces = cv2.FaceDetectorYN.create(str(models / "face.onnx"), "", (320, 320), 0.75)

    def segment(self, rgb: np.ndarray) -> np.ndarray:
        small = cv2.resize(rgb, (192, 192), interpolation=cv2.INTER_AREA)
        tensor = ((small.astype(np.float32) / 127.5) - 1).transpose(2, 0, 1)[None]
        prob = self.person.run(None, {self.person.get_inputs()[0].name: tensor})[0][0, 1]
        score = cv2.resize(prob, (rgb.shape[1], rgb.shape[0]), interpolation=cv2.INTER_LINEAR)
        mask = largest_region((score > .52).astype(np.uint8))
        kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (5, 5))
        return cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel)

    def render(self, jpeg: bytes, _prompt: str = "") -> bytes:
        rgb = decode_photo(jpeg)
        if cv2.meanStdDev(rgb)[1].max() < 3:
            raise NoPerson()
        mask = self.segment(rgb)
        x, y, width, height = cv2.boundingRect(mask)
        if min(width, height) < 24:
            raise NoPerson()
        crop = rgb[y:y+height, x:x+width]
        part = mask[y:y+height, x:x+width]
        # The model sees the entire subject at once, including white around all four edges.
        factor = min(536 / width, 720 / height)
        sw, sh = max(2, round(width * factor)), max(2, round(height * factor))
        target_w, target_h = 576, 768
        left, top = (target_w - sw) // 2, (target_h - sh) // 2
        shape = np.zeros((target_h, target_w), np.uint8)
        shape[top:top+sh, left:left+sw] = cv2.resize(part, (sw, sh), interpolation=cv2.INTER_NEAREST)
        paper = np.full((target_h, target_w, 3), 255, np.uint8)
        cutout = np.where(part[..., None] > 0, crop, 255).astype(np.uint8)
        paper[top:top+sh, left:left+sw] = cv2.resize(cutout, (sw, sh), interpolation=cv2.INTER_AREA)
        paper = cv2.bilateralFilter(paper, 7, 38, 6)
        simplified = cv2.resize(paper, (432, 576), interpolation=cv2.INTER_AREA)
        tensor = (simplified.astype(np.float32) / 255).transpose(2, 0, 1)[None]
        response = self.lines.run(None, {self.lines.get_inputs()[0].name: tensor})[0][0, 0]
        response = cv2.resize(response, (target_w, target_h), interpolation=cv2.INTER_CUBIC)
        ink = ((response < .64) & (shape != 0)).astype(np.uint8) * 255
        pen = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (3, 3))
        ink = cv2.morphologyEx(ink, cv2.MORPH_CLOSE, pen)
        _, labels, stats, _ = cv2.connectedComponentsWithStats(ink)
        keep = np.where(stats[:, cv2.CC_STAT_AREA] >= 12, 255, 0).astype(np.uint8)
        keep[0] = 0
        ink = keep[labels]
        contours, _ = cv2.findContours(shape, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        for contour in contours:
            curve = cv2.approxPolyDP(contour, .85, True)
            cv2.drawContours(ink, [curve], 0, 255, 3)
        self.faces.setInputSize((target_w, target_h))
        _, faces = self.faces.detect(cv2.cvtColor(paper, cv2.COLOR_RGB2BGR))
        if faces is not None and len(faces):
            ink = face_shape(ink, max(faces, key=lambda f: f[2] * f[3]))
        ink = cv2.dilate(ink, pen)
        full = cv2.resize(ink, (768, 1024), interpolation=cv2.INTER_LINEAR)
        page = Image.fromarray(np.where(full >= 127, 0, 255).astype(np.uint8)).convert("1", dither=Image.Dither.NONE)
        output = BytesIO()
        page.save(output, format="PNG")
        return output.getvalue()
