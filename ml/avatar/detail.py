"""Fine shapes of the hands: creases, palm lines, knuckles, tendons and nails.

Lengths are the ones of the hand mesh: from the wrist to the middle knuckle there is 1, about 9 cm.
"""
import math

import numpy as np
from mathutils import Vector

FINGERS = ('thumb', 'index-finger', 'middle-finger', 'ring-finger', 'pinky-finger')


def smooth(a, b, x):
    t = np.clip((np.asarray(x, float) - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def unit(v):
    return v / max(np.linalg.norm(v), 1e-9)


def bell(x, s):
    return np.exp(-(x / s) ** 2 / 2)


def curve(points, steps=24):
    """A smooth line through the points."""
    p = [np.asarray(q, float) for q in points]
    out = []
    for i in range(len(p) - 1):
        a, b, c, d = p[max(i - 1, 0)], p[i], p[i + 1], p[min(i + 2, len(p) - 1)]
        for t in np.linspace(0, 1, steps, endpoint=False):
            out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    out.append(p[-1])
    return np.array(out)


def away(xy, line):
    """Distance from every point to a line, and how far along it (0 to 1) the closest place is."""
    best, where = np.full(len(xy), 9.0), np.zeros(len(xy))
    n = len(line) - 1
    for i in range(n):
        a, d = line[i], line[i + 1] - line[i]
        t = np.clip(((xy - a) @ d) / max(d @ d, 1e-12), 0, 1)
        dist = np.linalg.norm(xy - a - t[:, None] * d, axis=1)
        near = dist < best
        best[near], where[near] = dist[near], ((i + t) / n)[near]
    return best, where


class Anatomy:
    """Directions of a hand at rest, found from its joints."""

    def __init__(self, joints, names):
        self.j = {n: joints[i] for i, n in enumerate(names)}
        j = self.j
        self.ahead = j['middle-finger-phalanx-proximal'] - j['wrist']
        self.across = j['pinky-finger-phalanx-proximal'] - j['index-finger-phalanx-proximal']
        back = np.cross(self.across, self.ahead)
        back = unit(back)
        # Relaxed fingers curl toward the palm.
        if (j['middle-finger-tip'] - j['middle-finger-phalanx-proximal']) @ back > 0:
            back = -back
        self.back = back

    def up(self, finger, d):
        """Direction of the nail side of a bone that goes along d."""
        up = unit(self.back - d * (self.back @ d))
        if finger == 'thumb':
            # Its nail looks away from the other fingers, almost at a right angle from theirs.
            side = np.cross(d, up)
            side = side if side @ self.ahead < 0 else -side
            up = side * .96 + up * .28
        return unit(up)

    def knuckles(self, finger):
        """Joints that fold, each one with the direction of the bones around it."""
        chain = ['metacarpal', 'phalanx-proximal'] + ([] if finger == 'thumb' else ['phalanx-intermediate']) + ['phalanx-distal', 'tip']
        p = [self.j[finger + '-' + c] for c in chain]
        return [(p[i], unit(unit(p[i] - p[i - 1]) + unit(p[i + 1] - p[i])), np.linalg.norm(p[i + 1] - p[i])) for i in range(1, len(p) - 1)]


def relief(a, pos, nor, belong):
    """How much every point goes out or in, and how deep it is inside a crease (0 to 1)."""
    out, deep = np.zeros(len(pos)), np.zeros(len(pos))

    def groove(amount, strength):
        nonlocal out, deep
        out = out - amount * strength
        deep = np.maximum(deep, strength)

    for f, finger in enumerate(FINGERS):
        on = smooth(.35, .75, belong[:, f])
        folds = a.knuckles(finger)
        for i, (joint, d, after) in enumerate(folds):
            up = a.up(finger, d)
            side = np.cross(d, up)
            v = pos - joint
            along, across, face = v @ d, v @ side, nor @ up
            near = on * smooth(.16, .09, np.abs(along))
            palm, top = smooth(-.05, -.55, face), smooth(.15, .60, face)
            first, last = i == 0, i == len(folds) - 1
            if not first:
                # The skin of the palm side folds in one or two lines.
                bent = along + across ** 2 * 1.2
                for at, amount in (((-.012, .010), (.016, .008)) if not last else ((0, .009),)):
                    groove(amount, bell(bent - at, .0075) * palm * near)
                # On the other side it is loose, and it gathers.
                size = .013 if not last else .007
                out += size * bell(along, .050) * top * near
                for at, k in (((-.046, .5), (-.027, .8), (-.009, 1), (.010, 1), (.028, .75), (.045, .45)) if not last
                              else ((-.018, .7), (0, 1), (.017, .7))):
                    # Curved lines that close around the knuckle.
                    c = along - at + np.sign(at + 1e-9) * across ** 2 * 2.6
                    groove(.0050 * k, bell(c, .0048) * top * near * smooth(.085, .045, np.abs(across)) * k)
            elif finger == 'thumb':
                groove(.009, bell(along - .02 + across ** 2, .009) * palm * near)
            else:
                # Where the finger leaves the palm.
                far = smooth(.10, .30, belong[:, f])
                for at, amount in ((.44, .012), (.49, .007)):
                    groove(amount, bell(along - after * at, .0085) * palm * far)
            # Soft pads between the folds.
            pad = bell(along - after * .52, after * .26) * palm * on
            out += (.010 if not first else .004) * pad
    # The palm, on a map: x goes from the index knuckle (0) to the pinky (1), y from the wrist (0) to the knuckles (1).
    ax, ay = unit(a.across - unit(a.ahead) * (a.across @ unit(a.ahead))), unit(a.ahead)
    w = a.across @ ax
    zero = a.j['index-finger-phalanx-proximal'] @ ax - a.j['wrist'] @ ax
    v = pos - a.j['wrist']
    m = np.column_stack([v @ ax - zero, v @ ay])
    face = nor @ a.back
    palm, top = smooth(-.10, -.55, face), smooth(.10, .55, face)
    rest = 1 - smooth(.45, .80, belong[:, 1:].max(axis=1))
    at = lambda *points: curve([(x * w, y) for x, y in points])
    for line, amount, wide in ((at((-.16, .80), (.10, .77), (.34, .60), (.43, .36), (.36, .10)), .013, .0110),
                               (at((-.12, .82), (.18, .76), (.55, .62), (.90, .44)), .010, .0095),
                               (at((1.12, .70), (.84, .74), (.55, .82), (.33, .95)), .011, .0100)):
        d, t = away(m, line)
        groove(amount, bell(d, wide) * smooth(0, .10, t) * smooth(1, .86, t) * palm * rest)
    for y, amount in ((-.030, .009), (-.075, .007)):
        groove(amount, bell(m[:, 1] - y - .10 * (m[:, 0] - .5 * w) ** 2, .0080) * palm)
    spot = lambda x, y, r: np.exp(-((m[:, 0] - x * w) ** 2 + (m[:, 1] - y) ** 2) / (2 * r * r))
    out += palm * rest * (.026 * spot(-.02, .36, .17) + .018 * spot(.92, .36, .18) - .020 * spot(.48, .52, .15))
    for x in (.02, .36, .68, .98):
        out += palm * .009 * spot(x, .92, .07)
    # The back: tendons that fan out, knuckles with a valley between them, and two veins.
    knuckle = [a.j[f + '-phalanx-proximal'] - a.j['wrist'] for f in FINGERS[1:]]
    spots = [(k @ ax - zero, k @ ay) for k in knuckle]
    for i, (x, y) in enumerate(spots):
        d, t = away(m, np.array([(w * (.36 + .10 * i), .12), (x, y - .02)]))
        out += .0085 * bell(d, .020) * smooth(.05, .45, t) * top
        out += .020 * np.exp(-((m[:, 0] - x) ** 2 / .046 ** 2 + (m[:, 1] - y) ** 2 / .060 ** 2) / 2) * top
        if i:
            px, py = spots[i - 1]
            out -= .012 * np.exp(-((m[:, 0] - (x + px) / 2) ** 2 / .024 ** 2 + (m[:, 1] - (y + py) / 2) ** 2 / .070 ** 2) / 2) * top
    for line in (at((.30, .08), (.42, .30), (.30, .52), (.50, .74)), at((.80, .10), (.66, .34), (.82, .56), (.84, .78)), at((.42, .30), (.66, .34))):
        d, t = away(m, line)
        out += .0052 * bell(d, .013) * smooth(0, .15, t) * smooth(1, .80, t) * top * rest
    return out, np.clip(deep, 0, 1), palm


def nail(a, finger, tree, pos, belong):
    """A plate that comes out of the skin, bends with the finger and ends in a free edge."""
    last, tip = a.j[finger + '-phalanx-distal'], a.j[finger + '-tip']
    d = unit(tip - last)
    up = a.up(finger, d)
    side = np.cross(d, up)
    f = FINGERS.index(finger)
    reach = ((pos - last) @ d)[belong[:, f] > .6].max()
    length = reach * (.50 if finger != 'thumb' else .52)
    start = reach - length * 1.02
    nu, nv = 17, 19
    wide = math.radians(62)
    us, vs = np.linspace(-1, 1, nu), np.linspace(0, 1, nv)
    radius = np.zeros((nv, nu))
    for i, v in enumerate(vs):
        for k, u in enumerate(us):
            way = up * math.cos(u * wide) + side * math.sin(u * wide)
            o = last + d * (start + length * v)
            hit = tree.ray_cast(Vector(o + way * .4), Vector(-way), .4)[0]
            radius[i, k] = (np.array(hit) - o) @ way if hit is not None else np.nan
    # Near the tip the finger goes down, but a nail goes on almost straight.
    hold = int(nv * .62)
    for k in range(nu):
        col = radius[:, k]
        good = ~np.isnan(col)
        col[:] = np.interp(vs, vs[good], col[good])
    slope = (radius[hold] - radius[hold - 5]) / 5
    for i in range(hold + 1, nv):
        radius[i] = radius[hold] + np.clip(slope, -.0016, 0) * (i - hold) - .00016 * (i - hold) ** 2
    for _ in range(3):
        radius[1:-1] = (radius[:-2] + 2 * radius[1:-1] + radius[2:]) / 4
        radius[:, 1:-1] = (radius[:, :-2] + 2 * radius[:, 1:-1] + radius[:, 2:]) / 4
    verts, shade = [], []
    for i, v in enumerate(vs):
        # Round at the root, almost straight at the sides, and a soft arc at the free edge.
        w = math.sqrt(max(0, 1 - (1 - min(1, v / .30)) ** 2.4)) * (.90 + .10 * v) if v < .30 else .90 + .10 * v
        w = max(w, .30)
        for k, u in enumerate(us):
            t = u * wide * w
            edge = max(abs(u), 1 - v * 6 if v < 1 / 6 else 0)
            # The sides and the root go under the skin, also at the corners of the free edge.
            lift = .0042 - .0150 * float(smooth(.72, 1.0, edge)) - .0060 * float(smooth(.75, 1, v)) * u * u
            r = np.interp(u * w, us, radius[i]) + lift
            way = up * math.cos(t) + side * math.sin(t)
            verts.append(last + d * (start + length * (v - .10 * v * u * u * float(smooth(.6, 1, v)))) + way * r)
            shade.append(.88 if v > .90 else 1.0 if v + u * u * .10 < .20 else .94)
    faces = []
    for i in range(nv - 1):
        for k in range(nu - 1):
            q = i * nu + k
            faces += [(q, q + 1, q + nu + 1), (q, q + nu + 1, q + nu)]
    # The thickness of the free edge.
    base = len(verts)
    for k in range(nu):
        verts.append(verts[(nv - 1) * nu + k] - up * .013 - d * .004)
        shade.append(.88)
    for k in range(nu - 1):
        q = (nv - 1) * nu + k
        faces += [(q, q + 1, base + k + 1), (q, base + k + 1, base + k)]
    verts, faces = np.array(verts), np.array(faces)
    n = np.cross(verts[faces[:, 1]] - verts[faces[:, 0]], verts[faces[:, 2]] - verts[faces[:, 0]])
    if n.sum(axis=0) @ up < 0:
        faces = faces[:, ::-1]
        n = -n
    nor = np.zeros_like(verts)
    for c in range(3):
        np.add.at(nor, faces[:, c], n)
    nor /= np.maximum(np.linalg.norm(nor, axis=1, keepdims=True), 1e-12)
    return verts, nor, faces, np.array(shade)
