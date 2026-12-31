"""Hand features shared by training and by the Java app (vision/ package).

Any change here must be mirrored in the Java feature extractor and the parity
fixtures must be regenerated with `python train.py export`.
"""
import numpy as np

STEPS = 16
TRIPLES = [(0, 1, 2), (1, 2, 3), (2, 3, 4), (0, 5, 6), (5, 6, 7), (6, 7, 8), (0, 9, 10), (9, 10, 11),
           (10, 11, 12), (0, 13, 14), (13, 14, 15), (14, 15, 16), (0, 17, 18), (17, 18, 19), (18, 19, 20)]
PAIRS = [(4, 5), (4, 6), (4, 9), (4, 10), (4, 13), (4, 14), (4, 17), (4, 8), (4, 12), (4, 16), (4, 20), (8, 12),
         (12, 16), (16, 20), (7, 11), (6, 10), (8, 5), (12, 9), (16, 13), (20, 17), (8, 0), (12, 0), (16, 0), (20, 0)]
EPS = 1e-6


def canonical(points, handedness):
    """Mirror left hands so that every sample looks like a right hand."""
    points = np.array(points, np.float32)
    if handedness == "Left":
        points[..., 0] *= -1
    return points


def static_features(points):
    """139 values from one frame of 21 landmarks in pixels."""
    p = points - points[0]
    p = p / max(EPS, np.linalg.norm(p[:, :2], axis=1).max())
    angles = []
    for i, j, k in TRIPLES:
        u, v = p[i] - p[j], p[k] - p[j]
        angles.append(u @ v / (np.linalg.norm(u) * np.linalg.norm(v) + EPS))
    dist3 = [np.linalg.norm(p[i] - p[j]) for i, j in PAIRS]
    dist2 = [np.linalg.norm(p[i, :2] - p[j, :2]) for i, j in PAIRS]
    axis = (p[17] - p[5])[:2]
    axis = axis / (np.linalg.norm(axis) + EPS)
    across = [(p[a] - p[b])[:2] @ axis for a, b in ((12, 8), (11, 7), (10, 6), (9, 5), (4, 5), (4, 9))]
    depth = [p[a, 2] - p[b, 2] for a, b in ((12, 8), (11, 7), (4, 6), (4, 10))]
    normal = np.cross(p[5], p[17])
    normal = normal / (np.linalg.norm(normal) + EPS)
    return np.concatenate([p.reshape(-1), angles, dist3, dist2, across, depth, normal]).astype(np.float32)


def resample(times, frames, steps=STEPS):
    """Uniform linear resampling in time, endpoints included."""
    target = np.linspace(times[0], times[-1], steps)
    frames = np.asarray(frames)
    flat = frames.reshape(len(frames), -1)
    out = np.stack([np.interp(target, times, flat[:, i]) for i in range(flat.shape[1])], 1)
    return out.reshape(steps, *frames.shape[1:])


def motion_features(window):
    """629 values from a window already resampled to STEPS frames."""
    scale = max(EPS, np.median(np.linalg.norm(window[..., :2] - window[:, :1, :2], axis=-1).max(1)))
    shape = ((window - window[:, :1]) / scale).reshape(len(window), -1)
    angles = []
    for a, b, c in TRIPLES:
        u, v = window[:, a] - window[:, b], window[:, c] - window[:, b]
        angles.append((u * v).sum(-1) / (np.linalg.norm(u, axis=-1) * np.linalg.norm(v, axis=-1) + EPS))
    angles = np.stack(angles, 1)
    path = ((window[:, 0] - window[:, 0].mean(0)) / scale)[:, :2]
    return np.concatenate([shape.mean(0), shape.std(0) * 3, np.abs(np.diff(shape, axis=0)).mean(0) * 8,
                           angles.mean(0), angles.std(0) * 3, path.reshape(-1) * 2,
                           (shape[::3] - shape.mean(0)).reshape(-1)])
