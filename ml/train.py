"""Train and validate the letter classifiers.

python train.py validate   5-fold validation grouped by signer (nobody in test was seen in training)
python train.py export     fit on everything and write the .bin files used by the app
python train.py references choose one real recording per letter for the animations (letters_ref.json)
"""
import collections
import json
import pickle
import struct
import sys
import warnings

import numpy as np
from joblib import Parallel, delayed
from sklearn.metrics import confusion_matrix
from sklearn.neural_network import MLPClassifier

from features import STEPS, canonical, motion_features, resample, static_features

warnings.filterwarnings("ignore")
MAGIC, NONE, FOLDS, HIDDEN = 0x4C534D31, "_", 5, (96, 48)


def load_static():
    with open("landmarks/static.pkl", "rb") as f:
        return [(letter, subject, group, canonical(*found)) for letter, subject, group, found in pickle.load(f)]


def load_motion():
    rows = []
    with open("landmarks/motion.pkl", "rb") as f:
        for letter, subject, view, frames in pickle.load(f):
            if len(frames) < 8:
                continue
            hand = collections.Counter(x[2] for x in frames).most_common(1)[0][0]
            rows.append((letter, subject, view, np.array([x[0] for x in frames]),
                         canonical(np.array([x[1] for x in frames]), hand)))
    return rows


def augment(points, rng, roll):
    """Small 3D rotation, shear, aspect change and landmark noise."""
    p = points - points.reshape(-1, 21, 3)[:, 0].mean(0)
    y, x = np.deg2rad(rng.normal(0, 8)), np.deg2rad(rng.normal(0, 8))
    ry = np.array([[np.cos(y), 0, np.sin(y)], [0, 1, 0], [-np.sin(y), 0, np.cos(y)]])
    rx = np.array([[1, 0, 0], [0, np.cos(x), -np.sin(x)], [0, np.sin(x), np.cos(x)]])
    p = p @ (ry @ rx).T
    t = np.deg2rad(rng.normal(0, roll))
    flat = np.array([[np.cos(t), -np.sin(t)], [np.sin(t), np.cos(t)]])
    flat = flat @ np.array([[rng.uniform(.93, 1.07), rng.normal(0, .05)], [0, 1]])
    p[..., :2] = p[..., :2] @ flat.T
    size = np.linalg.norm(p[..., :2], axis=-1).max()
    return (p + rng.normal(0, .008, p.shape) * size).astype(np.float32)


def static_set(rows, copies, rng):
    x, y = [], []
    for letter, _, _, points in rows:
        x.append(static_features(points))
        y.append(letter)
        for _ in range(copies):
            x.append(static_features(augment(points, rng, 14)))
            y.append(letter)
    return np.array(x, np.float32), np.array(y)


def negatives(by_subject, subjects, count, rng):
    """Still hands, drifting hands and transitions between letters: none of them is a motion letter."""
    out, t = [], np.linspace(0, 1, STEPS)[:, None, None]
    unit = lambda a: (a - a[0]) / np.linalg.norm((a - a[0])[:, :2], axis=1).max()
    subjects = [s for s in subjects if by_subject[s]]
    for _ in range(count):
        poses = by_subject[subjects[rng.integers(len(subjects))]]
        a, b = (unit(poses[rng.integers(len(poses))]) for _ in range(2))
        kind = rng.random()
        if kind < .4:
            z = np.repeat(a[None], STEPS, 0)
        elif kind < .6:
            z = a + t * np.r_[rng.normal(0, 1.2, 2), 0]
        else:
            w = 1 / (1 + np.exp(-(t - rng.uniform(.25, .75)) * rng.uniform(10, 30)))
            z = a * (1 - w) + b * w + w * np.r_[rng.normal(0, .3, 2), 0]
        z = z + np.cumsum(rng.normal(0, .012, (STEPS, 1, 3)), 0) + rng.normal(0, .006, (STEPS, 21, 3))
        out.append(motion_features(augment(z, rng, 8)))
    return out


def motion_set(rows, copies, by_subject, ratio, rng):
    x, y = [], []
    for letter, _, _, times, frames in rows:
        for j in range(copies):
            a, b = times[0], times[-1]
            if j:
                a, b = a + rng.uniform(0, .2) * (b - a), b - rng.uniform(0, .2) * (b - a)
            keep = (times >= a) & (times <= b)
            if keep.sum() < 6:
                continue
            window = resample(times[keep], frames[keep])
            x.append(motion_features(augment(window, rng, 9) if j else window))
            y.append(letter)
    extra = negatives(by_subject, sorted({r[1] for r in rows}), int(len(y) * ratio), rng)
    return np.array(x + extra, np.float32), np.array(y + [NONE] * len(extra))


def fit(x, y, alpha, epochs):
    mean, std = x.mean(0), x.std(0) + 1e-3
    model = MLPClassifier(HIDDEN, alpha=alpha, max_iter=epochs, batch_size=256, learning_rate_init=1.5e-3, random_state=3)
    return mean, std, model.fit((x - mean) / std, y)


def datasets():
    static, by_subject = load_static(), collections.defaultdict(list)
    for _, subject, _, points in static:
        by_subject[subject].append(points)
    motion = load_motion()
    return {
        "static": (static, lambda rows, test, rng: static_set(rows, 0 if test else 2, rng), .1, 12),
        "motion": (motion, lambda rows, test, rng: motion_set(rows, 1 if test else 7, by_subject, 1 if test else .8, rng), .3, 16),
    }


def fold(rows, build, alpha, epochs, k):
    rng = np.random.default_rng(k)
    subjects = sorted({r[1] for r in rows})
    test = {s for i, s in enumerate(subjects) if i % FOLDS == k}
    mean, std, model = fit(*build([r for r in rows if r[1] not in test], False, rng), alpha, epochs)
    x, y = build([r for r in rows if r[1] in test], True, rng)
    return y, model.predict_proba((x - mean) / std), model.classes_


def validate():
    report = {}
    for name, (rows, build, alpha, epochs) in datasets().items():
        parts = Parallel(FOLDS)(delayed(fold)(rows, build, alpha, epochs, k) for k in range(FOLDS))
        y, p, classes = np.concatenate([q[0] for q in parts]), np.concatenate([q[1] for q in parts]), parts[0][2]
        hit, conf, real = classes[p.argmax(1)] == y, p.max(1), y != NONE
        report[name] = {
            "samples": int(real.sum()), "signers": len({r[1] for r in rows}), "accuracy": round(float(hit[real].mean()), 4),
            "coverage_at_0.9": round(float((conf > .9)[real].mean()), 4),
            "precision_at_0.9": round(float(hit[real & (conf > .9)].mean()), 4),
            "per_class": {str(c): round(float(hit[y == c].mean()), 3) for c in classes},
            "classes": [str(c) for c in classes],
            "confusion": confusion_matrix(y, classes[p.argmax(1)], labels=classes).tolist()}
        print(name, {k: v for k, v in report[name].items() if k not in ("confusion", "classes")})
    with open("metrics.json", "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)


def write_model(path, mean, std, model):
    data = struct.pack("<ii", MAGIC, len(model.classes_))
    for name in model.classes_:
        raw = name.encode()
        data += struct.pack("<h", len(raw)) + raw
    data += struct.pack("<i", len(mean)) + mean.astype("<f4").tobytes() + std.astype("<f4").tobytes()
    data += struct.pack("<i", len(model.coefs_))
    for w, b in zip(model.coefs_, model.intercepts_):
        data += struct.pack("<ii", *w.shape) + w.astype("<f4").tobytes() + b.astype("<f4").tobytes()
    with open(path, "wb") as f:
        f.write(data)


def export():
    names = {"static": "letras_estaticas.bin", "motion": "letras_movimiento.bin"}
    for name, (rows, build, alpha, epochs) in datasets().items():
        write_model(names[name], *fit(*build(rows, False, np.random.default_rng(1)), alpha, epochs))
        print("wrote", names[name])


def references():
    """Per letter, the confident and steady recording closest to the median of its class."""
    out = {}
    for name, (rows, build, alpha, epochs) in datasets().items():
        mean, std, model = fit(*build(rows, False, np.random.default_rng(1)), alpha, epochs)
        for column, letter in enumerate(model.classes_):
            if letter == NONE:
                continue
            if name == "static":
                pool = [(r[3][None], None) for r in rows if r[0] == letter and r[2] == "A"]
                x = np.array([static_features(p[0]) for p, _ in pool])
                steady = np.ones(len(pool), bool)
            else:
                pool = [(r[4], r[3]) for r in rows if r[0] == letter and r[2] == "frontal"]
                x = np.array([motion_features(resample(t, p)) for p, t in pool])
                jitter = np.array([np.abs(np.diff(p[..., :2], 2, axis=0)).mean() / np.ptp(p[..., :2]) for p, _ in pool])
                length = np.array([t[-1] - t[0] for _, t in pool])
                steady = (jitter <= np.quantile(jitter, .6)) & (length > 1.1) & (length < 2.6)
            z = (x - mean) / std
            good = np.where(steady & (model.predict_proba(z)[:, column] > .95))[0]
            best = good[np.linalg.norm(z[good] - np.median(z[good], 0), axis=1).argmin()]
            points, times = pool[best]
            if times is not None:
                points = resample(times, points, int((times[-1] - times[0]) * 25) + 1)
                p = np.pad(points, ((1, 1), (0, 0), (0, 0)), "edge")
                points = (p[:-2] + 2 * p[1:-1] + p[2:]) / 4
            out["L_NN" if letter == "Ñ" else f"L_{letter}"] = {"fps": 25, "frames": np.round(points, 2).tolist()}
    with open("letters_ref.json", "w", encoding="utf-8") as f:
        json.dump(out, f, separators=(",", ":"))
    print(len(out), "letters")


if __name__ == "__main__":
    {"validate": validate, "export": export, "references": references}[sys.argv[1]]()
