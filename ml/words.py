"""Download single-signer word animations from MSL-150 (Zenodo 17783312) and pack grabadas.bin.

python words.py download mama papa 1 2 ...   -> words/<term>.csv (about 200 KB each, not the full 13 GB file)
python words.py pack letters_ref.json        -> grabadas.bin (letters + every word in words/)

hands_fit.py turns it into the poses.bin of the app.

The CSV is sorted by class and sample, and sample 1 is the original recording, so HTTP range requests find it quickly.
letters_ref.json holds one reference recording per letter, chosen by `python train.py references`.
"""
import json
import os
import struct
import sys
import time
import urllib.request

import numpy as np

URL = "https://zenodo.org/api/records/17783312/files/MSL-150_Mexican_Sign_Language_Dataset.csv/content"
TERMS = ("https://raw.githubusercontent.com/armandobecerril/MSL-150-Dataset/main/data/dictionary/terms.txt")
SAMPLES, MAGIC, FPS, WIDTH, HEIGHT = 800, 0x4C534D51, 25, 1920, 1080
# Nose, shoulders, elbows, wrists, hips, eyes, ears and corners of the mouth; left before right.
BODY = [0, 11, 12, 13, 14, 15, 16, 23, 24, 2, 5, 7, 8, 9, 10]
# In shoulder widths: length of the upper arm and of the forearm, and how far the face comes forward.
LIMB, FACE_DEPTH = 0.98, -0.22
# Signs of one hand where the tracker also reported a second hand or a raised arm.
ONE_HAND = {"abril", "camaron", "dolor"}
# Closer than this, in palm lengths, two hands are the same hand seen twice.
SAME_HAND = 0.17


def fetch(url, start=None, end=None):
    headers = {"User-Agent": "lsmovil-ml"}
    if start is not None:
        headers["Range"] = f"bytes={max(start, 0)}-{end}"
    for attempt in range(6):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as r:
                return r.read(), r.headers
        except OSError:
            time.sleep(4 * (attempt + 1))
    raise SystemExit("network error")


def download(words):
    terms = fetch(TERMS)[0].decode().split()
    index = {t: i for i, t in enumerate(terms)}
    size = int(fetch(URL, 0, 0)[1]["Content-Range"].split("/")[1])

    def position(offset):
        for line in fetch(URL, offset, offset + 9500)[0].decode("utf8", "replace").split("\n")[1:]:
            f = line.split(",")
            if len(f) > 3 and f[1] in index:
                return index[f[1]] + (float(f[0]) - 1) / SAMPLES
        return None

    os.makedirs("words", exist_ok=True)
    for word in words:
        low, high = (0.0, 0), (float(len(terms)), size)
        for step in range(18):
            if high[1] - low[1] < 900_000:
                break
            ratio = (index[word] - low[0]) / max(high[0] - low[0], 1e-9)
            guess = int(low[1] + (high[1] - low[1]) * ratio) + (250_000 if step % 2 else -250_000)
            guess = min(max(guess, low[1] + 100_000), high[1] - 100_000)
            found = position(guess)
            if found is None:
                continue
            if found < index[word]:
                low = (found, guess)
            else:
                high = (found, guess)
        lines = fetch(URL, low[1], high[1] + 500_000)[0].decode("utf8", "replace").split("\n")
        rows = [x for x in lines if x.startswith(f"1,{word},") and x.count(",") == 229]
        print(word, len(rows), "frames")
        with open(f"words/{word}.csv", "w") as f:
            f.write("\n".join(rows))


def bridge(a, known):
    """Fills unseen frames by interpolating between the seen ones."""
    a, index = a.copy(), np.where(known)[0]
    flat = a.reshape(len(a), -1)
    for i in range(flat.shape[1]):
        flat[:, i] = np.interp(np.arange(len(a)), index, flat[index, i])
    return flat.reshape(a.shape)


def smooth(a):
    p = np.pad(a, ((1, 1),) + ((0, 0),) * (a.ndim - 1), "edge")
    return (p[:-2] + 2 * p[1:-1] + p[2:]) / 4


def quantize(a):
    return np.clip(np.round(a * 4096), -32768, 32767).astype("<i2").tobytes()


def record(name, flags, fps, hands, shown, joints=None):
    raw = name.encode()
    data = struct.pack("<h", len(raw)) + raw + struct.pack("<Bhh", flags, len(hands[0]), int(fps * 10))
    for k in range(len(hands[0])):
        data += struct.pack("<BB", int(shown[0]), int(shown[1])) + quantize(hands[0][k]) + quantize(hands[1][k])
        if joints is not None:
            data += quantize(joints[k])
    return data


def limb_depth(pose, joints, a, b):
    """Depth of a limb from its known length: the estimated z of the pose model is far too large."""
    flat = np.linalg.norm(joints[:, b, :2] - joints[:, a, :2], axis=1)
    lean = np.tanh((pose[:, b, 2] - pose[:, a, 2]) / 0.6)
    return joints[:, a, 2] + np.sqrt(np.maximum(0, LIMB ** 2 - flat ** 2)) * lean


def same_hand(a):
    """Frames where the tracker gave one hand both names."""
    xy = (a[:, :126].reshape(-1, 2, 21, 3) * [WIDTH, HEIGHT, 0])[..., :2]
    gap = np.linalg.norm(xy[:, 0] - xy[:, 1], axis=2).mean(1)
    palm = np.linalg.norm(xy[:, 0, 0] - xy[:, 0, 9], axis=1)
    return (palm > 0) & (gap < SAME_HAND * palm)


def word_record(word):
    with open(f"words/{word}.csv") as f:
        a = np.array([[float(v or 0) for v in line.strip().split(",")[4:]] for line in f])
    scale = np.array([WIDTH, HEIGHT, WIDTH])
    pose = a[:, 126:].reshape(-1, 25, 4)[:, BODY, :3] * scale
    origin = ((pose[:, 1] + pose[:, 2]) / 2).mean(0)
    unit = np.linalg.norm(pose[:, 1, :2] - pose[:, 2, :2], axis=1).mean()
    pose = smooth((pose - origin) / unit)
    joints = pose.copy()
    joints[..., 2] = 0
    for shoulder, elbow, wrist in ((1, 3, 5), (2, 4, 6)):
        joints[:, elbow, 2] = limb_depth(pose, joints, shoulder, elbow)
        joints[:, wrist, 2] = limb_depth(pose, joints, elbow, wrist)
    joints[:, [0, 9, 10, 13, 14], 2] = FACE_DEPTH
    if word in ONE_HAND:
        # The arm of the hand that is not there hangs at rest.
        shoulder = joints[:, 1].copy()
        joints[:, 3] = shoulder + [0.14, 0.95, 0]
        joints[:, 5] = shoulder + [0.18, 1.86, -0.18]
    twice = same_hand(a)
    hands, shown = [], []
    for start, wrist in ((0, 6), (63, 5)):
        h = a[:, start:start + 63].reshape(-1, 21, 3)
        seen = np.abs(h).sum((1, 2)) > 0
        # A few stray detections are not a second hand. A hand that is really there never blinks.
        real = seen.mean() >= 0.35 and word not in ONE_HAND or start == 0
        shown.append(bool(real))
        if not real:
            hands.append(np.zeros((len(a), 21, 3)))
            continue
        if start and twice.any() and not twice.all():
            seen &= ~twice
        h = h * scale
        h[..., :2] = (h[..., :2] - origin[:2]) / unit
        h[..., 2] /= unit
        # Unseen frames follow the wrist of the body, which is always tracked.
        anchor = np.zeros((len(a), 1, 3))
        anchor[:, 0, :2] = joints[:, wrist, :2]
        h = bridge(h - anchor, seen) + anchor
        h = smooth(h)
        h[..., 2] += joints[:, wrist, 2][:, None] - h[:, :1, 2]
        joints[:, wrist, :2] = h[:, 0, :2]
        hands.append(h)
    return record(("N_" if word.isdigit() else "W_") + word, 3, FPS, hands, shown, joints)


def pack(letters_path):
    out = []
    with open(letters_path, encoding="utf-8") as f:
        for name, item in sorted(json.load(f).items()):
            a, fps = np.array(item["frames"], float), item["fps"]
            low, high = a[..., :2].min((0, 1)), a[..., :2].max((0, 1))
            half = (high - low).max() / 2
            a[..., :2] = (a[..., :2] - (low + high) / 2) / half
            a[..., 2] /= half
            n = len(a)
            out.append(record(name, 2 if n > 1 else 0, fps, [a, a * 0], [True, False]))
    for name in sorted(os.listdir("words"), key=lambda x: (not x[0].isdigit(), x)):
        out.append(word_record(name[:-4]))
    with open("grabadas.bin", "wb") as f:
        f.write(struct.pack("<ii", MAGIC, len(out)) + b"".join(out))
    print(len(out), "signs")


if __name__ == "__main__":
    download(sys.argv[2:]) if sys.argv[1] == "download" else pack(sys.argv[2])
