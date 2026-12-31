"""Extract MediaPipe hand landmarks from the two Zenodo datasets.

python extract.py static  MSL-ABC/                 -> landmarks/static.pkl
python extract.py motion  MSL-dynamic-signs-*/     -> landmarks/motion.pkl
"""
import glob
import os
import pickle
import re
import sys
from multiprocessing import Pool

STATIC_STEP = 11  # consecutive images are near duplicates
MODEL = os.environ.get("HAND_MODEL", "../app/src/main/assets/modelo/hand_landmarker.task")
_detector = None


def detector(video):
    from mediapipe.tasks import python as mp_python
    from mediapipe.tasks.python import vision
    with open(MODEL, "rb") as f:
        base = mp_python.BaseOptions(model_asset_buffer=f.read())
    mode = vision.RunningMode.VIDEO if video else vision.RunningMode.IMAGE
    return vision.HandLandmarker.create_from_options(vision.HandLandmarkerOptions(
        base_options=base, running_mode=mode, num_hands=1, min_hand_detection_confidence=0.4))


def to_pixels(result, w, h):
    if not result.hand_landmarks:
        return None
    points = [[p.x * w, p.y * h, p.z * w] for p in result.hand_landmarks[0]]
    return points, result.handedness[0][0].category_name


def wrap(bgr):
    import cv2
    import mediapipe as mp
    return mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB))


def static_one(path):
    global _detector
    import cv2
    import numpy as np
    _detector = _detector or detector(False)
    image = cv2.imdecode(np.fromfile(path, np.uint8), 1)
    h, w = image.shape[:2]
    found = to_pixels(_detector.detect(wrap(image)), w, h)
    parts = path.replace("\\", "/").split("/")
    subject = int(re.match(r"S(\d+)", parts[-1]).group(1))
    return parts[-2], subject, parts[-4][-1], found


def motion_one(path):
    import cv2
    det, cap = detector(True), cv2.VideoCapture(path)
    fps, frames, k = cap.get(cv2.CAP_PROP_FPS) or 30, [], 0
    while True:
        ok, image = cap.read()
        if not ok:
            break
        h, w = image.shape[:2]
        if max(h, w) > 960:
            f = 960 / max(h, w)
            image = cv2.resize(image, None, fx=f, fy=f)
            h, w = image.shape[:2]
        found = to_pixels(det.detect_for_video(wrap(image), int(k * 1000 / fps)), w, h)
        if found:
            frames.append((k / fps, *found))
        k += 1
    subject, letter, view = re.match(r"S(\d+)-([^-]+)-([^-]+)-", os.path.basename(path)).groups()
    return letter, int(subject), view, frames


def main():
    kind, roots = sys.argv[1], sys.argv[2:]
    ext = "*.jpg" if kind == "static" else "*.mp4"
    files = sorted(f for r in roots for f in glob.glob(os.path.join(r, "**", ext), recursive=True))
    files = files[::STATIC_STEP] if kind == "static" else files
    print(len(files), "files")
    with Pool() as pool:
        rows = pool.map(static_one if kind == "static" else motion_one, files, chunksize=8)
    os.makedirs("landmarks", exist_ok=True)
    with open(f"landmarks/{kind}.pkl", "wb") as f:
        pickle.dump([r for r in rows if r[3]], f)


if __name__ == "__main__":
    main()
