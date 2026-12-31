"""Fits an anatomical hand to every recorded hand of poses.bin.

The tracker knows nothing about anatomy: in a fist it bends fingers 150 degrees at one joint, changes the length of the
bones and lets fingers go through each other. Here a hand with the bones of the 3D model, joints that bend like real
ones and fingers with thickness looks for the closest pose. What the recording says stays: where the hand is, how it
is turned, which fingers are open and what touches what.

python hands_fit.py grabadas.bin huesos.bin poses.bin [--only=L_,W_gato] [--camera=camara.bin]

Run it after words.py pack. The camera of the app sees hands as the tracker does, so it needs letters and numbers
as they were recorded: --camera writes them apart. Units: 1 is the distance from the wrist to the middle knuckle.
"""
import multiprocessing as mp
import struct
import sys

import numpy as np
from scipy.ndimage import gaussian_filter1d, maximum_filter1d, median_filter
from scipy.spatial.transform import Rotation

import shapes

POINT = [0, 1, 2, 3, 4, -1, 5, 6, 7, 8, -1, 9, 10, 11, 12, -1, 13, 14, 15, 16, -1, 17, 18, 19, 20]
THICK = np.array([[.150, .109, .102], [.113, .084, .075], [.115, .085, .078], [.102, .080, .073], [.092, .072, .066]])
SOFT = .012                              # how much the skin gives way
PALM = .20                               # from the joints of the knuckles to the skin of the palm
END = .20                                # from the last joint to the end of the finger
WORD_SIZE = .31                          # the same as Pose.KNUCKLE
Z = .45                                  # the tracker guesses depth, so it counts less
D = np.pi / 180

# Parameters: turn (3), place (3), thumb base (2) and its twist, thumb joints (2), four for every finger (bend, spread,
# middle joint, last joint), and the size.
P = 6 + 5 + 16 + 1
LOW = np.array([-9] * 6 + [-60 * D, -60 * D, -35 * D, -12 * D, -15 * D] + [-22 * D, -16 * D, 0, 0] * 4 + [-.3], float)
HIGH = np.array([9] * 6 + [60 * D, 60 * D, 35 * D, 58 * D, 80 * D] + [94 * D, 16 * D, 112 * D, 70 * D] * 4 + [.3], float)
HIGH[-4] = 20 * D
LOW[12] = -20 * D

# Degrees of the three joints for every letter of a shape, and how much each one counts. See shapes.py.
BEND = {'s': ((4, 4, 3), (.10, .45, .30)), 'c': ((88, 106, 48), (.45, .45, .25)), 'n': ((86, 110, 12), (.45, .45, .40)),
        'g': ((28, 62, 42), (.20, .45, .35)), 'v': ((22, 36, 22), (.12, .30, .25)), 'f': ((66, 10, 6), (.40, .45, .30)),
        'o': ((48, 74, 38), (.25, .35, .20)), 't': ((74, 92, 40), (.45, .45, .25)), 'e': ((52, 104, 56), (.40, .45, .35)),
        'b': ((52, 40, 18), (.25, .35, .25)), 'd': ((46, 10, 6), (.55, .45, .30)), 'h': ((38, 44, 26), (.45, .45, .35)),
        'k': ((30, 14, 8), (.60, .45, .30)), 'q': ((30, 14, 8), (.60, .45, .30))}
THUMB = {'s': ((0, 0), (.25, .25)), 'g': ((22, 45), (.35, .45))}


def rules(name, side, n):
    """The shapes as numbers for every frame: goal and weight of the parameters, over (5 fingers), under, tuck, meet (21
    points), joined (4 pairs), crossed and apart (3 pairs)."""
    g, w, rule = np.zeros((n, P)), np.zeros((n, P)), np.zeros((n, 36))
    for shape, much in shapes.weights(name, side, n):
        much, r = np.array(much), shapes.parse(shape)
        on = much > 0
        for f, state in enumerate(r['fingers']):
            at = [9, 10] if f == 0 else [7 + f * 4, 9 + f * 4, 10 + f * 4]
            table = THUMB if f == 0 else BEND
            if state not in table:
                continue
            goal = np.tile(np.array(table[state][0], float), (n, 1))
            if state in 'kq':
                # Two legs that take turns.
                goal[:, 0] += (24 if state == 'k' else -24) * np.sin(np.arange(n) * 2 * np.pi / 10)
            g[np.ix_(on, at)] = goal[on] * D
            # The depth of a moving hand is poor, so in words the text counts more.
            w[np.ix_(on, at)] = np.array(table[state][1]) * much[on, None] * (2.4 if name[0] == 'W' else 1)
            if f and state == 's' and name[0] == 'W':
                w[on, at[0]] = .7 * much[on]
        if r['over']:
            rule[:, r['over']] += much
        rule[:, 5] += much * r['under']
        rule[:, 6] += much * r['tuck']
        for k in r['meet']:
            rule[:, 7 + k] += much
        for k in r['join']:
            rule[:, 28 + k] += much
        rule[:, 32] += much * r['cross']
        if r['apart']:
            for k in range(1, 4):
                if r['fingers'][k] == r['fingers'][k + 1] and r['fingers'][k] in 'sv':
                    rule[:, 32 + k] += much
    return g, w, np.minimum(rule, 1) * (1.7 if name[0] == 'W' else 1)


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


def turn(v):
    """Rotation matrices from vectors whose length is the angle."""
    a = np.linalg.norm(v, axis=-1)[..., None, None]
    k = v / np.maximum(a[..., 0], 1e-9)
    K = np.zeros(v.shape[:-1] + (3, 3))
    K[..., 0, 1], K[..., 0, 2], K[..., 1, 0] = -k[..., 2], k[..., 1], k[..., 2]
    K[..., 1, 2], K[..., 2, 0], K[..., 2, 1] = -k[..., 0], -k[..., 1], k[..., 0]
    return np.eye(3) + np.sin(a) * K + (1 - np.cos(a)) * (K @ K)


class Hand:
    """The bones of one side at rest and the way they bend."""

    def __init__(self, rest):
        j = np.zeros((21, 3))
        for b, k in enumerate(POINT):
            if k >= 0:
                j[k] = rest[b]
        self.j = j
        ahead, across = unit(j[9]), j[17] - j[5]
        back = unit(np.cross(across, ahead))
        if (j[12] - j[9]) @ back > 0:
            back = -back
        self.back = back
        self.palm = -back
        self.ahead, self.side = ahead, unit(across - ahead * (across @ ahead))
        self.wide = across @ self.side
        # Fingers: straight direction, and lengths.
        self.first = np.array([unit((j[k + 1] - j[k]) - back * ((j[k + 1] - j[k]) @ back)) for k in (5, 9, 13, 17)])
        self.length = np.array([[np.linalg.norm(j[k + i + 1] - j[k + i]) for i in range(2)] + [END] for k in (5, 9, 13, 17)])
        # Thumb: it bends across its nail.
        self.thumb = [j[2] - j[1], j[3] - j[2], unit(j[4] - j[3]) * END]
        d = unit(j[3] - j[2])
        up = unit(back - d * (back @ d))
        away = np.cross(d, up)
        away = away if away @ ahead < 0 else -away
        self.hinge = unit(np.cross(d, -unit(away * .96 + up * .28)))
        # The base swings around two axes and twists around itself.
        self.axis = unit(self.thumb[0])
        one = unit(np.cross(self.axis, back))
        self.swing = np.stack([one, np.cross(self.axis, one)])

    def points(self, q):
        """The 21 points for every row of parameters, as seen from the palm."""
        n = len(q)
        p = np.zeros((n, 21, 3))
        for k in (0, 1, 5, 9, 13, 17):
            p[:, k] = self.j[k]
        base = turn(q[:, 6:8] @ self.swing) @ turn(self.axis * q[:, 8:9])
        a, b = turn(self.hinge * q[:, 9:10]), turn(self.hinge * q[:, 10:11])
        p[:, 2] = p[:, 1] + np.einsum('nij,j->ni', base, self.thumb[0])
        p[:, 3] = p[:, 2] + np.einsum('nij,j->ni', base @ a, self.thumb[1])
        p[:, 4] = p[:, 3] + np.einsum('nij,j->ni', base @ a @ b, self.thumb[2])
        for f, k in enumerate((5, 9, 13, 17)):
            t = q[:, 11 + f * 4:15 + f * 4]
            spread = turn(self.back * t[:, 1:2])
            total = np.cumsum(t[:, [0, 2, 3]], axis=1)
            for i in range(3):
                d = np.cos(total[:, i:i + 1]) * self.first[f] + np.sin(total[:, i:i + 1]) * self.palm
                p[:, k + i + 1] = p[:, k + i] + np.einsum('nij,nj->ni', spread, d) * self.length[f, i]
        return p * np.exp(q[:, 27])[:, None, None]


BONES = [(k + i, k + i + 1) for k in (1, 5, 9, 13, 17) for i in range(3)]
WEIGHT = np.array([1.6, .7, .8, .8, 1.0] + [1.4, .8, .7, 1.0] * 4)
PAIRS = [(a, b) for a in range(5) for b in range(a + 1, 5)]
TOUCH = [(4, 8), (4, 12), (4, 16), (4, 20), (4, 6), (4, 10), (4, 14), (4, 7), (4, 11), (8, 12)]


def samples(p):
    """Points inside every finger: hand, finger, 12 places."""
    out = []
    for k in (1, 5, 9, 13, 17):
        row = []
        for i in range(3):
            for t in (0.15, .4, .65, .9) if i < 2 else (.1, .35, .6, .85):
                row.append(p[:, k + i] * (1 - t) + p[:, k + i + 1] * t)
        out.append(np.stack(row, 1))
    return np.stack(out, 1)


def residuals(hand, q, start, data, near, goal, goal_w, rule):
    local = hand.points(q)
    R = turn(q[:, :3]) @ start
    p = np.einsum('nij,nkj->nki', R, local) + q[:, None, 3:6]
    s = np.array([1, 1, Z])
    out = [((p - data) * s * WEIGHT[:, None]).reshape(len(q), -1)]
    a, b = np.array(BONES).T
    out.append(((unit(p[:, b] - p[:, a]) - unit(data[:, b] - data[:, a])) * s * .28).reshape(len(q), -1))
    a, b = np.array(TOUCH).T
    out.append((((p[:, a] - p[:, b]) - (data[:, a] - data[:, b])) * [1, 1, .7] * near[..., None]).reshape(len(q), -1))
    # Joints do not go farther than this.
    out.append(np.maximum(0, LOW - q)[:, 6:] * 4 + np.maximum(0, q - HIGH)[:, 6:] * 4)
    # The last joint follows the one before, nothing is spread for free and the base of the thumb likes its place.
    f = q[:, 11:27].reshape(-1, 4, 4)
    out.append((f[..., 3] - .58 * f[..., 2]) * .16)
    out.append(f[..., 1] * (.10 + .5 * np.clip(f[..., 0], 0, 1.4)))
    out.append(np.diff(f[..., 0], axis=1) * .05)
    out.append(q[:, 6:9] * [.05, .05, .15])
    # The palm is the part that the tracker sees best.
    out.append(q[:, :3] * .45)
    out.append(q[:, 27:] * .6)
    out.append((q - goal) * goal_w)
    # Fingers have thickness.
    c = samples(local)
    thick = np.repeat(THICK, 4, axis=1)
    height = c @ hand.palm
    over, under = rule[:, :5], rule[:, 5]
    crossed = over.max(axis=1) + under
    for a, b in PAIRS:
        v = c[:, a, :, None] - c[:, b, None]
        need = thick[a][:, None] + thick[b][None] - SOFT
        gap = need - np.linalg.norm(v, axis=-1)
        if a:
            gap[:, :4, :4] = -9
        gap = np.maximum(0, gap.reshape(len(q), -1).max(axis=1))
        if a == 0:
            # A thumb that crosses knows on which side of the finger it goes.
            up = v @ hand.palm
            flat = np.linalg.norm(v - up[..., None] * hand.palm, axis=-1)
            way = np.where(under > 0, -1.0 if b == 1 else 1.0, 1.0)[:, None, None]
            lift = np.sqrt(np.maximum(0, need ** 2 - flat ** 2)) - way * up
            lift = np.maximum(0, np.where(flat < need, lift, -9)[:, 4:, 4:].reshape(len(q), -1).max(axis=1))
            fold = np.clip((q[:, 9 + 4 * b] - .9) / .4, 0, 1)
            use = (crossed > 0) * fold
            gap = gap * (1 - use) + lift * use
        out.append(gap[:, None] * 3.5)
    # And the palm too.
    x, y, h = c @ hand.side - hand.j[5] @ hand.side, c @ hand.ahead, height - hand.j[9] @ hand.palm
    inside = np.clip((x + .12) / .1, 0, 1) * np.clip((hand.wide + .12 - x) / .1, 0, 1) * np.clip((.93 - y) / .12, 0, 1) * np.clip((y + .05) / .1, 0, 1)
    out.append((np.maximum(0, PALM + thick - SOFT - h) * inside * 2.5)[:, 1:].reshape(len(q), -1))
    out.append((np.maximum(0, PALM + thick[0, 4:] - SOFT - h[:, 0, 4:]) * inside[:, 0, 4:] * 2.5))
    # Where the catalog says that the thumb goes.
    tip = local[:, 4]
    for b in (2, 3, 4):
        k = 1 + 4 * b
        out.append((tip - (local[:, k + 1] * .6 + local[:, k + 2] * .4) - hand.palm * .18) * over[:, b:b + 1] * .8)
    out.append((tip - (local[:, 6] + local[:, 10]) / 2 - hand.ahead * .10) * under[:, None] * .9)
    out.append((h[:, 0, -1:] - PALM - .10) * rule[:, 6:7] * .9)
    out.append((np.linalg.norm(tip[:, None] - local, axis=-1) - .12) * rule[:, 7:28] * 2)
    for b in (1, 2, 3):
        k = 1 + 4 * b
        gap = np.stack([np.linalg.norm(local[:, k + i] - local[:, k + 4 + i], axis=1) for i in (2, 3)], 1)
        out.append((gap - thick[b, 8] - thick[b + 1, 8] - .012) * rule[:, 28 + b:29 + b] * .8)
        out.append(np.maximum(0, .34 - np.linalg.norm(local[:, k + 3] - local[:, k + 7], axis=1))[:, None] * rule[:, 32 + b:33 + b] * .6)
    # The tip of the index passes in front of the middle finger and beyond it.
    v = local[:, 8] - local[:, 12]
    out.append(np.stack([v @ hand.side - .16, v @ hand.palm - .15], 1) * rule[:, 32:33] * 1.5)
    return np.concatenate(out, 1)


def solve(job):
    """Levenberg and Marquardt for many hands at the same time. The ones that are ready leave."""
    rest, q, steps, *more = job
    hand = Hand(rest)
    q = q.copy()
    lam, still = np.full(len(q), 1e-2), np.zeros(len(q), int)
    r = residuals(hand, q, *more)
    cost = (r ** 2).sum(1)
    for _ in range(steps):
        on = np.nonzero(still < 3)[0]
        if not len(on):
            break
        now, args = q[on], [m[on] for m in more]
        J = np.empty((len(on), r.shape[1], P))
        for k in range(P):
            w = now.copy()
            w[:, k] += 1e-4
            J[:, :, k] = (residuals(hand, w, *args) - r[on]) / 1e-4
        T = J.transpose(0, 2, 1)
        A, g = T @ J, T @ r[on][..., None]
        A[:, range(P), range(P)] *= 1 + lam[on][:, None]
        A[:, range(P), range(P)] += 1e-6
        new = now - np.clip(np.linalg.solve(A, g)[..., 0], -.35, .35)
        r2 = residuals(hand, new, *args)
        c2 = (r2 ** 2).sum(1)
        ok = c2 < cost[on]
        still[on] = np.where(ok & (cost[on] - c2 > 1e-3 * cost[on]), 0, still[on] + 1)
        yes = on[ok]
        q[yes], r[yes], cost[yes] = new[ok], r2[ok], c2[ok]
        lam[on] = np.clip(np.where(ok, lam[on] * .4, lam[on] * 5), 1e-6, 1e4)
    return q, cost


def read(path):
    d = open(path, 'rb').read()
    o, clips = 8, []
    for _ in range(struct.unpack_from('<i', d, 4)[0]):
        n = struct.unpack_from('<h', d, o)[0]
        name = d[o + 2:o + 2 + n].decode()
        o += 2 + n
        flags, frames, fps = struct.unpack_from('<bhh', d, o)
        o += 5
        count = 126 + (45 if flags & 1 else 0)
        rows = []
        for _ in range(frames):
            rows.append(((d[o], d[o + 1]), np.frombuffer(d, '<i2', count, o + 2) / 4096.0))
            o += 2 + 2 * count
        clips.append((name, flags, fps, [r[0] for r in rows], np.array([r[1] for r in rows])))
    return d[:4], clips


def write(path, magic, clips):
    out = [magic, struct.pack('<i', len(clips))]
    for name, flags, fps, seen, v in clips:
        n = name.encode()
        out.append(struct.pack('<h', len(n)) + n + struct.pack('<bhh', flags, len(v), fps))
        for (a, b), row in zip(seen, v):
            out.append(bytes((a, b)) + np.clip(np.round(row * 4096), -32768, 32767).astype('<i2').tobytes())
    with open(path, 'wb') as f:
        f.write(b''.join(out))


FLIP = np.array([1, -1, -1])


def right_depth(hand, h):
    """The tracker sometimes takes the front for the back. Closed fingers then go to the wrong side of the hand, and the
    same picture with the depth turned around is a real hand. The best choice for the whole movement also turns little."""
    side = np.sign(np.cross(hand.j[17] - hand.j[5], hand.ahead) @ hand.back)
    size = np.linalg.norm(h[:, 9] - h[:, 0], axis=1)
    centre = h.mean(axis=1, keepdims=True)
    both = [h, (h - centre) * [1, 1, -1] + centre]
    price, frames = [], []
    for g in both:
        ahead = unit(g[:, 9] - g[:, 0])
        back = unit(np.cross(g[:, 17] - g[:, 5], ahead)) * side
        votes = np.zeros(len(g))
        for k in (5, 9, 13, 17):
            way = np.linalg.norm(np.diff(g[:, k:k + 4], axis=1), axis=2).sum(axis=1)
            bent = np.linalg.norm(g[:, k + 3] - g[:, k], axis=1) < .75 * way
            votes += bent * np.einsum('ij,ij->i', (g[:, k + 1] + g[:, k + 2]) / 2 - g[:, k], back) / size
        price.append(np.maximum(0, votes) * 3)
        frames.append(np.stack([ahead, np.cross(back, ahead), back], 2))
    # Without a reason, the recording is right.
    price[1] = price[1] + .6
    angle = lambda a, b: np.arccos(np.clip((np.einsum('ij,ij', a, b) - 1) / 2, -1, 1))
    total, came = [price[0][0], price[1][0]], []
    for i in range(1, len(h)):
        step = [[total[a] + angle(frames[a][i - 1], frames[b][i]) for a in (0, 1)] for b in (0, 1)]
        came.append([int(np.argmin(x)) for x in step])
        total = [min(step[b]) + price[b][i] for b in (0, 1)]
    state = [int(np.argmin(total))]
    for x in reversed(came):
        state.append(x[state[-1]])
    wrong = np.array(state[::-1]) > 0
    h = h.copy()
    h[wrong] = both[1][wrong]
    return h, int(wrong.sum())


def steady(R):
    """No wrist turns a quarter in one frame. Where the recording does, the turn is shared with the frames around."""
    if len(R) < 5:
        return R
    step = np.arccos(np.clip((np.einsum('nij,nij->n', R[1:], R[:-1]) - 1) / 2, -1, 1)) / D
    step = maximum_filter1d(np.maximum(np.r_[step, 0], np.r_[0, step]), 5)
    q = Rotation.from_matrix(R).as_quat()
    for i in range(1, len(q)):
        q[i] *= 1 if q[i] @ q[i - 1] >= 0 else -1
    calm = Rotation.from_quat(gaussian_filter1d(q, 1.4, axis=0, mode='nearest'))
    part = np.clip((step - 25) / 30, 0, 1)[:, None]
    return (Rotation.from_rotvec((calm * Rotation.from_quat(q).inv()).as_rotvec() * part) * Rotation.from_quat(q)).as_matrix()


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    only = next((a[7:].split(',') for a in sys.argv if a.startswith('--only=')), None)
    source, bones, target = args[:3]
    magic, clips = read(source)
    for a in sys.argv:
        if a.startswith('--camera='):
            write(a[9:], magic, [c for c in clips if c[0][0] in 'LN'])
    if only:
        clips = [c for c in clips if c[0].startswith(tuple(only))]
    rests = np.fromfile(bones, '<f4').reshape(2, 25, 3).astype(float)
    # Every run of frames where a hand is seen.
    runs = []
    for c, (name, flags, fps, seen, v) in enumerate(clips):
        for side in (0, 1):
            on = [i for i in range(len(v)) if seen[i][side]]
            if on:
                runs.append((c, side, on, v[on, side * 63:side * 63 + 63].reshape(-1, 21, 3) * FLIP))
    report = []
    pool = mp.Pool(max(1, mp.cpu_count() - 1))
    for side in (0, 1):
        hand = Hand(rests[side])
        mine = [r for r in runs if r[1] == side]
        if not mine:
            continue
        data, sizes, goal, goal_w, rule, cut = [], [], [], [], [], []
        for n, (c, _, on, h) in enumerate(mine):
            h, turned = right_depth(hand, h)
            if turned:
                print(clips[c][0], 'side', side, 'depth turned around in', turned, 'frames')
            mine[n] = (c, side, on, h)
            # The size comes from the whole palm. The middle of the hand is kept.
            ends = np.array([(0, 5), (0, 9), (0, 13), (0, 17), (5, 17)]).T
            real = np.linalg.norm(hand.j[ends[0]] - hand.j[ends[1]], axis=1)
            each = np.median(np.linalg.norm(h[:, ends[0]] - h[:, ends[1]], axis=2) / real, axis=1)
            each = gaussian_filter1d(each, 3, mode='nearest') if len(h) > 6 else each
            middle = h[:, [0, 5, 9, 13, 17]].mean(axis=1, keepdims=True)
            data.append((h - middle) / each[:, None, None])
            sizes.append((each, middle))
            g, w, extra = rules(clips[c][0], side, len(h))
            goal.append(g)
            goal_w.append(w)
            rule.append(extra)
            cut.append(len(h))
        data, goal, goal_w, rule = map(np.concatenate, (data, goal, goal_w, rule))
        ahead = unit(data[:, 9] - data[:, 0])
        across = data[:, 17] - data[:, 5]
        back = unit(np.cross(across, ahead)) * np.sign(np.cross(hand.j[17] - hand.j[5], hand.ahead) @ hand.back)
        now = np.stack([ahead, np.cross(back, ahead), back], 2)
        was = np.stack([hand.ahead, np.cross(hand.back, hand.ahead), hand.back], 1)
        start = now @ was.T
        near = np.stack([np.exp(-(np.linalg.norm(data[:, a] - data[:, b], axis=1) / .30) ** 2) for a, b in TOUCH], 1) * .9
        # What the catalog says about the thumb is better than a contact in a poor recording.
        near *= 1 - .9 * (rule[:, :28].max(axis=1, keepdims=True) > 0)
        q = np.zeros((len(data), P))
        q[:, 3:6] = data[:, 0]
        # Begin with the recorded bend, shared between joints as a real hand does. It is also a hint of what the depth hides.
        for f, k in enumerate((5, 9, 13, 17)):
            v = np.einsum('nij,nki->nkj', start, unit(data[:, k + 1:k + 4] - data[:, k:k + 3]))
            whole = np.arctan2(v @ hand.palm, v @ hand.first[f])
            # No joint bends back a lot. One that seems to is bent as much to the other side.
            bend = (np.diff(whole, axis=1, prepend=0) + np.pi) % (2 * np.pi) - np.pi
            whole = np.cumsum(np.where(bend < -25 * D, -bend, bend), axis=1)
            total = np.clip(whole[:, 1], 0, 200 * D)
            middle = np.clip(whole[:, 1] - whole[:, 0], 0, 104 * D)
            at = [11 + f * 4, 13 + f * 4, 14 + f * 4]
            q[:, at] = np.stack([np.clip(total - middle, -15 * D, 90 * D), middle, np.clip(whole[:, 2] - whole[:, 1], .4 * middle, .7 * middle)], 1)
            free = goal_w[:, at].max(axis=1) == 0
            goal[np.ix_(free, at)], goal_w[np.ix_(free, at)] = q[np.ix_(free, at)], [.08, .20, .10]
        q = np.where(goal_w > .20, goal, q)

        def run(q, goal, goal_w, steps):
            parts = [i for i in np.array_split(np.arange(len(q)), 1 + len(q) // 80) if len(i)]
            got = pool.map(solve, [(rests[side], q[i], steps, *(m[i] for m in (start, data, near, goal, goal_w, rule))) for i in parts], 1)
            return np.concatenate([g[0] for g in got]), np.concatenate([g[1] for g in got])
        q, cost = run(q, goal, goal_w, 40)
        # Every frame also tries the pose of the best frame near it, because some starts end in a wrong place.
        for _ in range(2):
            other, at = q.copy(), 0
            for n in cut:
                for i in range(n):
                    low = max(0, i - 5)
                    best = at + low + int(np.argmin(cost[at + low:at + min(n, i + 6)]))
                    other[at + i, 6:] = q[best, 6:]
                    other[at + i, :3] = 0
                at += n
            other, less = run(other, goal, goal_w, 25)
            better = less < cost * .98
            q[better], cost[better] = other[better], less[better]
        # In a movement every frame looks at the ones beside it.
        still = np.concatenate([np.full(n, n > 4) for n in cut])
        if still.any():
            calm = np.concatenate([gaussian_filter1d(median_filter(x, (5, 1), mode='nearest'), 1.3, axis=0, mode='nearest') if len(x) > 4 else x
                                   for x in np.split(q, np.cumsum(cut)[:-1])])
            extra = np.where(still[:, None], .45, 0) * np.r_[np.zeros(6), np.ones(P - 6)]
            both = np.sqrt(goal_w ** 2 + extra ** 2)
            mixed = np.where(both > 0, (goal * goal_w ** 2 + calm * extra ** 2) / np.maximum(both ** 2, 1e-9), 0)
            q[still] = calm[still]
            q, cost = run(q, mixed, both, 14)
        plain = q.copy()
        plain[:, 27] = 0
        R = np.concatenate([steady(x) for x in np.split(turn(q[:, :3]) @ start, np.cumsum(cut)[:-1])])
        p = np.einsum('nij,nkj->nki', R, hand.points(plain))
        seen_p = np.einsum('nij,nkj->nki', turn(q[:, :3]) @ start, hand.points(q)) + q[:, None, 3:6]
        at = 0
        for (c, _, on, h), (each, middle), n in zip(mine, sizes, cut):
            part = slice(at, at + n)
            # Every hand has the size of the model: in the app for words, and one for the whole clip for letters.
            size = WORD_SIZE if clips[c][1] & 1 else each.mean()
            now = p[part] - p[part][:, [0, 5, 9, 13, 17]].mean(axis=1, keepdims=True)
            clips[c][4][on, side * 63:side * 63 + 63] = ((now * size + middle) * FLIP).reshape(n, 63)
            report.append((clips[c][0], side, q[part], cost[part], np.linalg.norm((seen_p[part] - data[part])[..., :2], axis=-1).mean()))
            at += n
    pool.close()
    write(target, magic, clips)
    np.set_printoptions(precision=0, suppress=True, linewidth=200)
    for name, side, q, cost, far in report:
        if name[0] in 'LN' and side == 0:
            i = len(q) // 2
            print(name, 'error %.3f cost %.2f size %.2f' % (far, cost[i], np.exp(q[i, 27])), 'thumb', q[i, 6:11] / D,
                  *(q[i, 11 + 4 * f:15 + 4 * f] / D for f in range(4)))
    words = [(round(float(far), 3), name, side) for name, side, q, cost, far in report if name[0] == 'W']
    if words:
        print('words: mean error %.3f, worst' % np.mean([w[0] for w in words]), sorted(words, reverse=True)[:8])


if __name__ == '__main__':
    main()
