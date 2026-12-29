#!/usr/bin/env python3
"""Cut the reciter portraits out of their photos and print them alike.

    python3 tools/artwork/reciter_portraits.py ORIGINALS MODELS OUT

ORIGINALS holds the unedited originals named <key>.img: Wikimedia Commons files,
or single frames of YouTube videos their makers released as CC BY (sources, times
and licences: AcknowledgementsScreen.kt). Never an AI-altered picture: it is still
the photographer's, and it is no longer the man. MODELS holds birefnet.onnx (rembg's
BiRefNet-general swin-tiny) and yunet.onnx (OpenCV zoo's face detector).

Nothing is drawn or invented: the background is masked away, the crop puts
every face at one size, each bust stands centred, and one tone curve per photo brings the
prints to a like exposure. The app tints the grey result with its own ink.
"""
import sys
from pathlib import Path

import cv2
import numpy as np

SIZE = 256
FACE_HEIGHT = 0.49   # of the canvas, brow to chin as the detector boxes it
FACE_CENTRE = (0.5, 0.52)  # while cut and toned; `centred` then moves it
FACE_TONE = 0.60     # median luminance of a face, unless TONE has its own
# Whites stop short of the paper so a white headdress keeps its outline.
BLACK, WHITE = 0.10, 0.88

# Per photo: detector boxes corrected by eye, as (cx, cy, height) in pixels.
FACES = {"abbad": (347, 238, 212)}

# A head seen from the side reaches further behind its face than before it: how
# far, in canvases, the face stands left of the middle so the whole head fits.
ASIDE = {"abbad": 0.10}

# Where the matte takes in more than the sitter, the outline to keep.
KEEP = {
    # His cap, below the staple that holds the photo to its card.
    "husary": [
        (36, 60), (43, 42), (52, 32), (68, 27), (95, 25), (122, 26), (142, 28), (156, 34),
        (166, 46), (187, 60), (187, 300), (0, 300), (0, 60),
    ],
    # Up to the left edge of his microphone, not the men behind it.
    "siddique": [
        (480, 100), (480, 284), (482, 340), (478, 356), (480, 366), (477, 386), (465, 418), (440, 464),
        (414, 516), (398, 546), (398, 719), (1000, 719), (1000, 100),
    ],
}

# What the matte left out and the portrait wants.
ADD = {
    # His dark shoulder, along its edge against a dark backdrop.
    "abdul_basit": [
        (300, 330), (322, 319), (365, 329), (395, 337), (420, 347), (450, 360), (490, 378), (490, 579),
        (300, 579),
    ],
    # The head of his microphone.
    "siddique": [
        (516, 299), (536, 299), (554, 306), (564, 320), (568, 336), (568, 352), (575, 360), (578, 372),
        (574, 386), (564, 396), (552, 402), (528, 405), (484, 396), (478, 380), (480, 366), (479, 356),
        (482, 342), (490, 323), (502, 307),
    ],
}

# Things beside the sitter that the matte took for part of them: x0, y0, x1, y1.
DROP = {"maher": (0, 85, 122, 160)}

# Skin this dark must stay so: the shared tone would bleach him.
TONE = {"siddique": 0.45}

# Newspaper halftone: blur, in source pixels, that melts its dots.
SCREEN = {"abdul_basit": 1.7}

# Cropped close over the cap, but not into it: no fade where the photo ends above.
HEADROOM = {"abdul_basit"}


def matte(session, bgr):
    side = 1024
    x = cv2.resize(cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB), (side, side), interpolation=cv2.INTER_AREA)
    x = (x.astype(np.float32) / 255 - (0.485, 0.456, 0.406)) / (0.229, 0.224, 0.225)
    y = session.run(None, {session.get_inputs()[0].name: x.transpose(2, 0, 1)[None].astype(np.float32)})[-1]
    y = 1 / (1 + np.exp(-np.squeeze(y)))
    y = np.clip((y - y.min()) / (y.max() - y.min() + 1e-6), 0, 1)
    return cv2.resize(y, (bgr.shape[1], bgr.shape[0]), interpolation=cv2.INTER_CUBIC).clip(0, 1)


def outline(points, shape):
    inside = np.zeros(shape, np.uint8)
    cv2.fillPoly(inside, [np.int32(points)], 255, cv2.LINE_AA)
    return cv2.GaussianBlur(inside, (0, 0), 1.2).astype(np.float32) / 255


def face_box(models, key, bgr):
    if key in FACES:
        return FACES[key]
    h, w = bgr.shape[:2]
    k = 640 / max(h, w)
    small = cv2.resize(bgr, None, fx=k, fy=k)
    finder = cv2.FaceDetectorYN.create(str(models / "yunet.onnx"), "", small.shape[1::-1], 0.5)
    _, faces = finder.detect(small)
    if faces is None:
        raise SystemExit(f"{key}: no face found, add it to FACES")
    x, y, fw, fh = max(faces, key=lambda f: f[2] * f[3])[:4] / k
    return x + fw / 2, y + fh / 2, fh


def smooth(x):
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def vignette(move, shape, headroom=False):
    """The bust dies away in an oval, and wherever its photo runs out."""
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    oval = np.hypot((xx / SIZE - 0.5) / 0.5, (yy / SIZE - 0.46) / np.where(yy / SIZE < 0.46, 0.49, 0.53))
    h, w = shape[:2]
    k, left, top = move[0, 0], move[0, 2], move[1, 2]
    above = np.full_like(yy, SIZE) if headroom else yy - top
    margin = np.minimum.reduce([xx - left, left + w * k - xx, above, top + h * k - yy])
    return smooth((1 - oval) / 0.26) * smooth(margin / (SIZE * 0.12))


def centred(print_):
    """Slides the finished bust so what shows of it stands mid-canvas.

    A tall cap reaches higher over the face than a photo cropped at the brow, so
    faces set at one height left every bust low in its row by a different amount.
    """
    rows = np.flatnonzero((print_[..., 3] > 0.35 * 255).any(axis=1))
    shift = round((SIZE - 1 - rows[0] - rows[-1]) / 2)
    return cv2.warpAffine(print_, np.float32([[1, 0, 0], [0, 1, shift]]), (SIZE, SIZE), borderValue=0)


def main():
    originals, models, out = map(Path, sys.argv[1:4])
    out.mkdir(parents=True, exist_ok=True)
    cache = out / "mattes"
    cache.mkdir(exist_ok=True)
    session = None
    for path in sorted(originals.glob("*.img")):
        key = path.stem
        bgr = cv2.imread(str(path), cv2.IMREAD_COLOR)
        saved = cache / f"{key}.png"
        if not saved.exists():
            if session is None:
                import onnxruntime
                options = onnxruntime.SessionOptions()
                options.intra_op_num_threads = 6
                session = onnxruntime.InferenceSession(
                    str(models / "birefnet.onnx"), options, providers=["CPUExecutionProvider"])
            cv2.imwrite(str(saved), (matte(session, bgr) * 255).round().astype(np.uint8))
        alpha = cv2.imread(str(saved), cv2.IMREAD_GRAYSCALE).astype(np.float32) / 255
        if key in ADD:
            alpha = np.maximum(alpha, outline(ADD[key], alpha.shape))
        if key in KEEP:
            alpha = np.minimum(alpha, outline(KEEP[key], alpha.shape))
        if key in DROP:
            x0, y0, x1, y1 = DROP[key]
            alpha[y0:y1, x0:x1] = 0
        if key in SCREEN:
            bgr = cv2.GaussianBlur(bgr, (0, 0), SCREEN[key])
        cx, cy, fh = face_box(models, key, bgr)
        print(f"{key}: {bgr.shape[1]}x{bgr.shape[0]} face ({cx:.0f},{cy:.0f}) h{fh:.0f}")

        k = SIZE * FACE_HEIGHT / fh
        across = FACE_CENTRE[0] - ASIDE.get(key, 0)
        move = np.float32([[k, 0, SIZE * across - cx * k], [0, k, SIZE * FACE_CENTRE[1] - cy * k]])
        if k < 0.5:  # warpAffine has no area filter: blur first
            bgr = cv2.GaussianBlur(bgr, (0, 0), 0.45 / k)
            alpha = cv2.GaussianBlur(alpha, (0, 0), 0.45 / k)
        grey = cv2.cvtColor(bgr, cv2.COLOR_BGR2GRAY).astype(np.float32) / 255
        how = cv2.INTER_LINEAR if k < 1 else cv2.INTER_CUBIC
        grey = cv2.warpAffine(grey, move, (SIZE, SIZE), flags=how, borderMode=cv2.BORDER_REPLICATE).clip(0, 1)
        alpha = cv2.warpAffine(alpha, move, (SIZE, SIZE), flags=how, borderValue=0).clip(0, 1)

        body = alpha > 0.9
        alpha *= vignette(move, bgr.shape, key in HEADROOM)
        low, high = np.percentile(grey[body], (1.5, 98.5))
        grey = ((grey - low) / (high - low)).clip(0, 1)
        yy, xx = np.mgrid[0:SIZE, 0:SIZE] / SIZE
        face = (((xx - across) / 0.13) ** 2 + ((yy - 0.49) / 0.16) ** 2 < 1) & body
        mid = float(np.median(grey[face]))
        gamma = np.clip(np.log(TONE.get(key, FACE_TONE)) / np.log(np.clip(mid, 0.05, 0.95)), 0.5, 1.9)
        grey = BLACK + grey ** gamma * (WHITE - BLACK)
        bust = np.dstack([(grey * 255).round()] * 3 + [(alpha * 255).round()]).astype(np.uint8)
        cv2.imwrite(str(out / f"reciter_{key}.webp"), centred(bust), [cv2.IMWRITE_WEBP_QUALITY, 92])


if __name__ == "__main__":
    main()
