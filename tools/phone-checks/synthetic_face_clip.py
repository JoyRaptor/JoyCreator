"""PTK-12/13/18 test clip: a made-up, drawn face (nobody's likeness, no owner media) that drifts and tilts like a
handheld phone shot, with a tone for sound. The app's own MediaPipe face model must find it in every frame.

Usage: python -B tools/phone-checks/synthetic_face_clip.py <face_landmarker.task> <out.mp4>
Writes app/src/debug/assets/ptk/synthetic-face.mp4 when given that path (the debug bench files it in the folder).
"""
import math
import os
import subprocess
import sys
import tempfile
import numpy as np
import cv2
import mediapipe as mp
from mediapipe.tasks import python as mpt
from mediapipe.tasks.python import vision

MODEL = sys.argv[1]
OUT = sys.argv[2]
W, H, FPS, SECS = 960, 540, 30, 8


def face(w=W, h=H, cx=W / 2, cy=H / 2, tilt=0.0, s=0.75):
    img = np.zeros((h, w, 3), np.float32)
    # soft background gradient (a room wall)
    for y in range(h):
        img[y, :] = (70 + 40 * y / h, 90 + 30 * y / h, 110)
    layer = np.zeros_like(img)
    mask = np.zeros((h, w), np.float32)

    def ell(c, ax, col, ang=0, thick=-1, target=None):
        cv2.ellipse(target if target is not None else layer, (int(c[0]), int(c[1])), (int(ax[0]), int(ax[1])), ang + tilt, 0, 360, col, thick, cv2.LINE_AA)

    def P(dx, dy):
        a = np.radians(tilt)
        return cx + s * (dx * np.cos(a) - dy * np.sin(a)), cy + s * (dx * np.sin(a) + dy * np.cos(a))

    skin = (120, 160, 215)  # BGR, a warm skin tone
    # neck + shoulders
    cv2.rectangle(layer, (int(cx - 55 * s), int(cy + 120 * s)), (int(cx + 55 * s), int(cy + 260 * s)), (105, 140, 195), -1)
    ell(P(0, 330), (260 * s, 110 * s), (90, 60, 50))
    # hair behind
    ell(P(0, -40), (150 * s, 175 * s), (30, 40, 55))
    # face
    ell(P(0, 0), (120 * s, 160 * s), skin)
    # cheeks shading: darker at the sides
    shade = np.zeros((h, w), np.float32)
    cv2.ellipse(shade, (int(P(0, 0)[0]), int(P(0, 0)[1])), (int(120 * s), int(160 * s)), tilt, 0, 360, 1.0, -1)
    inner = np.zeros((h, w), np.float32)
    cv2.ellipse(inner, (int(P(0, 10)[0]), int(P(0, 10)[1])), (int(85 * s), int(125 * s)), tilt, 0, 360, 1.0, -1)
    inner = cv2.GaussianBlur(inner, (0, 0), 25 * s)
    # hair fringe
    ell(P(0, -125), (125 * s, 55 * s), (30, 40, 55))
    # brows
    for sx in (-1, 1):
        ell(P(sx * 45, -50), (30 * s, 7 * s), (40, 50, 70), ang=sx * -8)
    # eyes: white, iris, pupil, lids
    for sx in (-1, 1):
        ex, ey = P(sx * 45, -20)
        ell((ex, ey), (24 * s, 11 * s), (235, 235, 240))
        cv2.circle(layer, (int(ex), int(ey)), int(9 * s), (60, 80, 50), -1, cv2.LINE_AA)
        cv2.circle(layer, (int(ex), int(ey)), int(4 * s), (10, 10, 10), -1, cv2.LINE_AA)
        cv2.circle(layer, (int(ex + 3 * s), int(ey - 3 * s)), int(2 * s), (255, 255, 255), -1, cv2.LINE_AA)
        cv2.ellipse(layer, (int(ex), int(ey)), (int(25 * s), int(12 * s)), tilt, 190, 350, (60, 70, 100), 2, cv2.LINE_AA)
    # nose: shadow line and nostrils
    nx, ny = P(0, 35)
    cv2.line(layer, (int(P(-6, -5)[0]), int(P(-6, -5)[1])), (int(P(-12, 35)[0]), int(P(-12, 35)[1])), (95, 125, 175), 3, cv2.LINE_AA)
    for sx in (-1, 1):
        ell(P(sx * 11, 40), (6 * s, 4 * s), (70, 90, 130))
    ell(P(0, 30), (16 * s, 14 * s), (130, 172, 228))
    # mouth
    ell(P(0, 80), (36 * s, 10 * s), (80, 80, 160))
    cv2.line(layer, (int(P(-34, 80)[0]), int(P(-34, 80)[1])), (int(P(34, 80)[0]), int(P(34, 80)[1])), (50, 40, 90), 2, cv2.LINE_AA)
    # ears
    for sx in (-1, 1):
        ell(P(sx * 120, -5), (14 * s, 30 * s), (110, 150, 205))
    out = layer.copy()
    m = (layer.sum(axis=2) > 0)[..., None]
    res = np.where(m, out, img)
    # darken face edges for a rounded look
    dark = shade * (1 - inner)
    res = res * (1 - 0.35 * dark[..., None])
    res = cv2.GaussianBlur(res, (0, 0), 1.2)
    noise = np.random.default_rng(int(cx * 7 + cy)).normal(0, 3, res.shape)
    return np.clip(res + noise, 0, 255).astype(np.uint8)




def wander(t):
    """Where the face is at t seconds: a slow drift, a handheld wobble and a head tilt."""
    cx = W / 2 + 110 * math.sin(0.9 * t) + 25 * math.sin(3.7 * t)
    cy = H / 2 - 10 + 35 * math.sin(1.3 * t + 1) + 12 * math.sin(4.3 * t)
    return cx, cy, 9 * math.sin(1.1 * t)


det = vision.FaceLandmarker.create_from_options(
    vision.FaceLandmarkerOptions(base_options=mpt.BaseOptions(model_asset_path=MODEL), num_faces=1))
tmp = tempfile.mkdtemp(prefix="ptkface")
found = 0
n = FPS * SECS
for i in range(n):
    cx, cy, tilt = wander(i / FPS)
    img = face(cx=cx, cy=cy, tilt=tilt)
    if i % 10 == 0:
        r = det.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(img, cv2.COLOR_BGR2RGB)))
        found += 1 if r.face_landmarks else 0
    cv2.imwrite(os.path.join(tmp, "f%04d.png" % i), img)
checked = (n + 9) // 10
print("face found in %d of %d checked frames" % (found, checked))
if found < checked:
    sys.exit("the face model missed the drawn face")
os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", os.path.join(tmp, "f%04d.png"),
                "-f", "lavfi", "-i", "sine=frequency=330:duration=%d" % SECS, "-c:v", "libx264", "-pix_fmt", "yuv420p",
                "-crf", "26", "-g", str(FPS), "-c:a", "aac", "-b:a", "64k", "-shortest", "-movflags", "+faststart", OUT],
               check=True)
for f in os.listdir(tmp):
    os.remove(os.path.join(tmp, f))
os.rmdir(tmp)
print("wrote", OUT, os.path.getsize(OUT), "bytes")
