"""Checks that the signs of the app do what the texts of the catalog say.

python check.py ../app/src/main/assets/senas/poses.bin ../app/src/main/assets/tres/cuerpo.bin [W_yo,L_M]

Every claim of a text that can be measured is a line of SIGNS: which fingers are straight, what touches what, where the
palm looks, how the hand moves. It reads only the finished file and shares nothing with the rules of moves.py, so an
error there does not hide here. Units: the shoulders are 1 apart. x goes to the right of the viewer, y up, z to the viewer.
"""
import math
import struct
import sys

import numpy as np

import body_fit

T, I, M, R, P = range(5)
BASE = (1, 5, 9, 13, 17)
L = .31                                   # from the wrist to the middle knuckle
WAY = {'front': (0, 0, 1), 'back': (0, 0, -1), 'up': (0, 1, 0), 'down': (0, -1, 0), 'in': (1, 0, 0), 'out': (-1, 0, 0)}
HEAD = {'chin': (0, -.185, .34), 'mouth': (0, -.055, .39), 'cheek': (-.155, -.03, .30), 'temple': (-.215, .17, .20), 'ear': (-.29, .06, -.02)}


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


def read(path):
    d, o, out = open(path, 'rb').read(), 8, {}
    for _ in range(struct.unpack_from('<i', d, 4)[0]):
        n = struct.unpack_from('<h', d, o)[0]
        name = d[o + 2:o + 2 + n].decode()
        flags, count, fps, cover = struct.unpack_from('<bhhh', d, o + 2 + n)
        o += 9 + n
        rows, seen = [], []
        for _ in range(count):
            seen.append((d[o], d[o + 1]))
            rows.append(np.frombuffer(d, '<i2', 171, o + 2) / 4096)
            o += 344
        out[name] = (fps / 10, np.array(seen, bool), np.array(rows), cover)
    return out


class Hand:
    def __init__(self, p, side):
        self.p, self.side, self.sign = p, side, 1 if side == 0 else -1
        seg = [unit(p[:, b + 1:b + 4] - p[:, b:b + 3]) for b in BASE]
        bend = lambda a, b: np.degrees(np.arccos(np.clip((a * b).sum(-1), -1, 1)))
        self.curl = np.stack([(bend(s[:, 0], s[:, 1]) + bend(s[:, 1], s[:, 2])) / 150 for s in seg], 1)
        self.point = np.stack([unit(p[:, b + 3] - p[:, b + (b == 1)]) for b in BASE], 1)
        self.ahead = unit(p[:, 9] - p[:, 0])
        self.palm = unit(np.cross(self.ahead, p[:, 17] - p[:, 5])) * self.sign
        self.fold = np.degrees(np.arccos(np.clip((unit(p[:, [5, 9, 13, 17]] - p[:, :1]) * self.point[:, 1:]).sum(-1), -1, 1)))
        self.middle = p[:, [0, 5, 9, 17]].mean(1)

    def way(self, where):
        v = np.zeros(3)
        for w in where.split():
            v = v + np.array(WAY[w.strip('~')], float) * (.5 if w[0] == '~' else 1)
        return unit(v * [self.sign, 1, 1])

    def tip(self, f):
        return self.p[:, BASE[f] + 3]

    def away(self, a, b):
        """Between two points of the hand, in palm lengths."""
        return np.linalg.norm(self.p[:, a] - self.p[:, b], axis=1) / L


class Sign:
    def __init__(self, data, boxes):
        self.fps, seen, v, self.cover = data
        self.n = len(v)
        self.h = [Hand(v[:, k * 63:k * 63 + 63].reshape(-1, 21, 3) * [1, -1, -1], k) if seen[:, k].all() else None for k in (0, 1)]
        self.seen, self.boxes = seen, boxes
        self.part = [Hand(v[:, k * 63:k * 63 + 63].reshape(-1, 21, 3) * [1, -1, -1], k) for k in (0, 1)]
        stands = [body_fit.stand(b) for b in v[:, 126:]]
        self.HR, self.Ht, self.TR, self.Tt = (np.array([s[k] for s in stands]) for k in range(4))
        self.body = v[:, 126:].reshape(-1, 15, 3) * [1, -1, -1]

    def place(self, name, side=0):
        return np.einsum('nij,j->ni', self.HR, np.array(HEAD[name]) * [1 if side == 0 else -1, 1, 1]) + self.Ht

    def skin(self, q):
        """Distance to the head and to the clothes."""
        import torch
        head = np.einsum('nji,nj->ni', self.HR, q - self.Ht)
        body = np.einsum('nji,nj->ni', self.TR, q - self.Tt)
        return (body_fit.look_up(b, torch.tensor(x, dtype=torch.float32)).numpy() for b, x in zip(self.boxes, (head, body)))


# Claims. Each one gives a value for every frame that is good when it is under 1, or one value for the whole sign.

def fingers(want, side=0):
    """From the index to the pinky: s straight, c closed, v curved or bent, o not straight."""
    def f(s):
        c, fold, worst = s.part[side].curl[:, 1:], s.part[side].fold, np.zeros(s.n)
        for k, w in enumerate(want):
            x = c[:, k]
            all_ = x + np.maximum(fold[:, k] - 20, 0) / 90
            e = {'s': x / .40, 'c': .62 / np.maximum(all_, .01), 'o': .35 / np.maximum(all_, .01), 'v': np.maximum(.10 / np.maximum(all_, .01), x / .95), '-': x * 0}[w]
            worst = np.maximum(worst, e)
        return worst
    return f


def looks(where, side=0, most=48):
    """Where the palm looks."""
    return lambda s: np.degrees(np.arccos(np.clip(s.part[side].palm @ s.part[side].way(where), -1, 1))) / most


def points(finger, where, side=0, most=42):
    def f(s):
        h = s.part[side]
        v = h.ahead if finger == 'hand' else h.point[:, finger]
        return np.degrees(np.arccos(np.clip(v @ h.way(where), -1, 1))) / most
    return f


def meet(a, b, most=.34, side=0):
    """Two points of the hand touch: fingers are about .2 palms thick."""
    return lambda s: s.part[side].away(a, b) / most


def apart(a, b, least, side=0):
    return lambda s: least / np.maximum(s.part[side].away(a, b), 1e-6)


def thumb_over(side=0):
    """The thumb crosses in front of the closed fingers."""
    def f(s):
        h = s.part[side]
        ahead = ((h.p[:, 4] - h.p[:, 6]) * h.palm).sum(-1)
        reach = np.minimum(h.away(4, 10), np.minimum(h.away(4, 7), h.away(4, 11)))
        return np.maximum(reach / .52, -ahead / .02)
    return f


def tucked(side=0):
    """The tip of the thumb is under the tips of the fingers and in front of the palm."""
    return lambda s: np.maximum(np.minimum(s.part[side].away(4, 8), s.part[side].away(4, 12)) / .34, s.part[side].away(4, 9) / .75)


def inside_fist(side=0):
    """The closed fingers cover the thumb."""
    def f(s):
        h = s.part[side]
        return np.maximum(1 - (((h.p[:, 10] + h.p[:, 11]) / 2 - h.p[:, 4]) * h.palm).sum(-1) / .03 + .5, h.away(4, 13) / .75)
    return f


def crossed(side=0):
    """The tips of the index and the middle finger are in the opposite order of their knuckles."""
    def f(s):
        p = s.part[side].p[:, :, 0]
        return np.where((p[:, 8] - p[:, 12]) * (p[:, 5] - p[:, 9]) < 0, 0, 2)
    return f


def at(point, name, most=.13, side=0):
    """A point of the hand is on a place of the head: near it and on the skin."""
    def f(s):
        q = s.part[side].p[:, point] if isinstance(point, int) else s.part[side].p[:, list(point)].mean(1)
        head, _ = s.skin(q)
        return np.maximum(np.linalg.norm(q - s.place(name, side), axis=1) / most, head / .062)
    return f


def near(point, name, most, side=0):
    def f(s):
        q = s.part[side].p[:, point] if isinstance(point, int) else s.part[side].p[:, list(point)].mean(1)
        return np.linalg.norm(q - s.place(name, side), axis=1) / most
    return f


def chest(point, most=.062, side=0):
    return lambda s: list(s.skin(s.part[side].p[:, point]))[1] / most


def zone(x=None, y=None, z=None, side=0):
    """The middle of the hand is between some limits. x is negative on the side of the hand."""
    def f(s):
        m, e = s.part[side].middle * [s.part[side].sign, 1, 1], np.zeros(s.n)
        for k, lim in enumerate((x, y, z)):
            if lim:
                e = np.maximum(e, 1 + np.maximum(lim[0] - m[:, k], m[:, k] - lim[1]) * 10)
        return np.maximum(e, 0)
    return f


def hands(a, b, most):
    """A point of the right hand and one of the left hand are near."""
    return lambda s: np.linalg.norm(s.part[0].p[:, a] - s.part[1].p[:, b], axis=1) / most


def knuckles_back(side=1):
    return lambda s: np.linalg.norm(s.part[0].p[:, 12] - (s.part[1].p[:, 9] * .7 + s.part[1].p[:, 0] * .3 - s.part[1].palm * .045), axis=1)


def once(f, first=0., last=1.):
    """It happens at some moment of that part of the sign."""
    return lambda s: np.array([np.min(f(s)[int(first * (s.n - 1)):int(math.ceil(last * (s.n - 1))) + 1])])


def during(f, first, last):
    return lambda s: f(s)[int(round(first * (s.n - 1))):int(round(last * (s.n - 1))) + 1]


def track(what, side=0):
    if what == 'wrist':
        return lambda s: s.part[side].p[:, 0]
    return lambda s: s.part[side].p[:, what]


def circle(side=0, least=.07):
    """The hand goes around at least once."""
    def f(s):
        q = s.part[side].middle
        q = q - q.mean(0)
        u, d, w = np.linalg.svd(q, full_matrices=False)
        xy = q @ w[:2].T
        a = np.unwrap(np.arctan2(xy[:, 1], xy[:, 0]))
        around = abs(a[-1] - a[0]) / (2 * math.pi)
        return np.array([max(.85 / max(around, 1e-6), least / max(np.ptp(xy[:, 1]), 1e-6))])
    return f


def swings(v, least):
    """How many times a value goes and comes back by at least that much."""
    n, low, high, way = 0, v[0], v[0], 0
    for x in v:
        low, high = min(low, x), max(high, x)
        if way >= 0 and high - x >= least:
            n, way, low = n + 1, -1, x
        elif way <= 0 and x - low >= least:
            n, way, high = n + 1, 1, x
    return n


def twists(least=45, times=2, side=0):
    """The forearm turns from one side to the other."""
    def f(s):
        h = s.part[side]
        a = np.degrees(np.unwrap(np.arctan2(h.palm[:, 0], h.palm[:, 2])))
        return np.array([max(least / max(np.ptp(a), 1e-6), times / max(swings(a, least * .6), 1e-6))])
    return f


def beats(value, least, times):
    """A number goes and comes back."""
    return lambda s: np.array([times / max(swings(value(s), least), 1e-6)])


def goes(what, way, least, first=0., last=1., side=0):
    """From one moment to another the hand moves that way."""
    def f(s):
        q = track(what, side)(s)
        a, b = int(round(first * (s.n - 1))), int(round(last * (s.n - 1)))
        return np.array([least / max(float((q[b] - q[a]) @ s.part[side].way(way)), 1e-6)])
    return f


def travels(what, way, least, side=0):
    return lambda s: np.array([least / max(float(np.ptp(track(what, side)(s) @ s.part[side].way(way))), 1e-6)])


def still(side=0, most=.10):
    return lambda s: np.array([np.linalg.norm(np.ptp(s.part[side].p[:, 0], axis=0)) / most])


def by_turns(way='up', least=.06):
    """One hand goes up while the other goes down."""
    def f(s):
        a, b = ((s.part[k].p[:, 0] @ np.array(WAY[way], float)) for k in (0, 1))
        c = np.corrcoef(a, b)[0, 1]
        return np.array([max(least / max(min(np.ptp(a), np.ptp(b)), 1e-6), (c + 1.3) / 1.2)])
    return f


def mirrored(most=.2):
    def f(s):
        a, b = s.part[0].middle, s.part[1].middle * [-1, 1, 1]
        d = (a - a.mean(0)) - (b - b.mean(0))
        return np.array([np.abs(d).max() / most])
    return f


def height(side=0):
    return lambda s: s.part[side].p[:, 0, 1]


def open_(side=0):
    return lambda s: s.part[side].curl[:, 1:].mean(1) + np.maximum(s.part[side].fold.mean(1) - 20, 0) / 90


def clear():
    """Nothing goes through the head, the clothes or the other hand by more than what skin and cloth give."""
    def f(s):
        import torch
        worst = np.zeros(s.n)
        radius = body_fit.RADIUS
        q = [body_fit.inside(torch.tensor(s.part[k].p, dtype=torch.float32)).numpy() for k in (0, 1)]
        for k in (0, 1):
            if s.seen[:, k].all():
                for j in range(q[k].shape[1]):
                    worst = np.maximum(worst, (radius[j] - np.minimum(*s.skin(q[k][:, j]))) / .035)
        if s.seen.all():
            gap = np.linalg.norm(q[0][:, :, None] - q[1][:, None], axis=-1)
            worst = np.maximum(worst, (radius[None, :, None] + radius[None, None] - gap).max((1, 2)) / .045)
        return worst
    return f


def comfortable():
    """Wrists that a person can hold, and elbows that hang instead of opening like a wing."""
    def f(s):
        worst = np.zeros(s.n)
        for k in (0, 1):
            if not s.seen[:, k].all():
                continue
            e, w, sh = s.body[:, 4 - k], s.part[k].p[:, 0], s.body[:, 2 - k]
            bend = np.degrees(np.arccos(np.clip((unit(w - e) * s.part[k].ahead).sum(-1), -1, 1)))
            worst = np.maximum(worst, np.maximum(bend / 72, 1 + (e[:, 1] - sh[:, 1] + .12) * 4))
        return worst
    return f


U = points('hand', 'up')
FRONT = looks('front')
BACK = looks('back')
MONTH = [zone(x=(-1.1, -.25), y=(-.35, .75)), twists()]
DAY = [U, zone(x=(-1.1, -.2), y=(-.4, .75)), circle()]
SIGNS = {
    'L_A': [fingers('cccc'), FRONT, apart(4, 5, .45), points(T, 'up in', most=60)],
    'L_B': [fingers('ssss'), FRONT, U, meet(8, 12), meet(12, 16), meet(16, 20, .55), points(I, 'up'), once(near(4, 'chin', 9))],
    'L_C': [fingers('vvvv'), looks('in ~front'), apart(4, 8, .5)],
    'L_D': [fingers('sooo'), points(I, 'up'), meet(4, 12), FRONT],
    'L_E': [fingers('cccc'), FRONT, tucked()],
    'L_F': [fingers('osss'), meet(4, 7, .42), looks('front in', most=60), points(M, 'up')],
    'L_G': [fingers('sccc'), BACK, points(I, 'in'), points(T, 'up')],
    'L_H': [fingers('sscc'), BACK, points(I, 'in'), points(M, 'in'), meet(8, 12), points(T, 'up')],
    'L_I': [fingers('cccs'), points(P, 'up')],
    'L_J': [fingers('cccs'), during(points(P, 'up'), 0, .6), goes(20, 'down', .3, 0, .75), travels(20, 'in', .12)],
    'L_K': [fingers('sscc'), lambda s: np.minimum(s.part[0].away(4, 10), s.part[0].away(4, 6)) / .42, once(points(I, 'up')), once(lambda s: np.array([30 / max(np.degrees(np.arccos(np.clip(s.part[0].palm @ s.part[0].palm[0], -1, 1))).max(), np.degrees(np.arccos(np.clip(s.part[0].ahead @ s.part[0].ahead[0], -1, 1))).max(), 1e-6)]))],
    'L_L': [fingers('sccc'), FRONT, points(I, 'up'), points(T, 'in')],
    'L_M': [fingers('---c'), points(I, 'down'), points(M, 'down'), points(R, 'down'), lambda s: np.minimum(s.part[0].away(4, 10), s.part[0].away(4, 14)) / .55],
    'L_N': [fingers('--cc'), points(I, 'down'), points(M, 'down'), lambda s: np.minimum(s.part[0].away(4, 6), s.part[0].away(4, 10)) / .55],
    'L_NN': [fingers('--cc'), points(I, 'down'), points(M, 'down'), beats(lambda s: s.part[0].p[:, 8, 0], .12, 2)],
    'L_O': [fingers('vvvv'), meet(4, 8), meet(4, 12), meet(4, 16, .5)],
    'L_P': [fingers('sscc'), lambda s: np.minimum(s.part[0].away(4, 10), s.part[0].away(4, 6)) / .42, still()],
    'L_Q': [fingers('-ccc'), looks('down'), beats(lambda s: s.part[0].ahead[:, 0], .2, 2)],
    'L_R': [fingers('sscc'), FRONT, U, meet(8, 12), crossed()],
    'L_S': [fingers('cccc'), FRONT, thumb_over()],
    'L_T': [fingers('cccc'), FRONT, lambda s: np.minimum(s.part[0].away(4, 6), s.part[0].away(4, 10)) / .42],
    'L_U': [fingers('sscc'), FRONT, points(I, 'up'), points(M, 'up'), meet(8, 12)],
    'L_V': [fingers('sscc'), FRONT, points(I, 'up'), points(M, 'up'), apart(8, 12, .42)],
    'L_W': [fingers('sssc'), FRONT, points(M, 'up'), apart(8, 12, .35), apart(12, 16, .35), meet(4, 19, .6)],
    'L_X': [fingers('vccc'), looks('in', most=55), travels('wrist', 'front', .10), beats(lambda s: s.part[0].p[:, 0, 2], .06, 1)],
    'L_Y': [fingers('cccs'), BACK, apart(4, 5, .5), points(P, 'up', most=50)],
    'L_Z': [fingers('sccc'), FRONT, beats(lambda s: s.part[0].p[:, 8, 0], .12, 2), travels(8, 'down', .15)],
    'N_1': [fingers('sccc'), FRONT, points(I, 'up')],
    'N_2': [fingers('sscc'), FRONT, points(I, 'up'), apart(8, 12, .42)],
    'N_3': [fingers('sssc'), FRONT, points(M, 'up')],
    'N_4': [fingers('ssss'), FRONT, points(M, 'up'), apart(8, 12, .3), lambda s: s.part[0].away(4, 13) / .75],
    'N_5': [fingers('ssss'), FRONT, points(M, 'up'), apart(8, 12, .3), apart(16, 20, .3), apart(4, 5, .6), still(most=.12)],
    'N_6': [fingers('cccc'), points(T, 'up'), apart(4, 6, .35)],
    'N_7': [fingers('sccc'), BACK, points(T, 'up'), apart(4, 5, .5)],
    'N_8': [fingers('sscc'), BACK, apart(4, 5, .5), apart(8, 12, .35)],
    'N_9': [during(fingers('ssss'), 0, .2), during(fingers('cccc'), .7, 1), during(inside_fist(), .7, 1), BACK],
    'N_10': [fingers('ssss'), during(looks('up'), 0, .1), during(looks('down'), .9, 1)],
    'W_yo': [fingers('sccc'), looks('back ~down', most=55), once(chest(8, .05), .2)],
    'W_nosotros': [fingers('sccc'), travels(8, 'in', .45), beats(lambda s: s.part[0].p[:, 8, 0], .3, 1)],
    'W_mama': [fingers('sscc'), meet(8, 12), FRONT, points(I, 'up'), once(at((7, 11), 'chin', .17), 0, .5), once(at((7, 11), 'chin', .17), .5, 1), beats(lambda s: s.part[0].p[:, 8, 2], .025, 3)],
    'W_papa': [fingers('sscc'), lambda s: np.minimum(s.part[0].away(4, 10), s.part[0].away(4, 6)) / .5, points(I, 'up', most=50), once(lambda s: np.min([at(k, 'chin', .2)(s) for k in (4, 6, 7, 8, 10, 11, 12)], 0))],
    'W_hijo': [during(fingers('ssss'), 0, .2), during(BACK, 0, .55), goes('wrist', 'down', .25), during(meet(4, 8, .4), .85, 1), during(meet(4, 12, .4), .85, 1), during(meet(4, 20, .6), .85, 1), during(zone(x=(-.2, .45)), 0, .3)],
    'W_hija': [during(fingers('ssss'), 0, .1), once(meet(4, 12, .45), .2, .6), during(fingers('sccc'), .75, 1), once(at(8, 'cheek', .15), .5, 1), goes(8, 'down', .06, .72, 1)],
    'W_esposo': [during(hands(9, 9, .34), .25, .85), zone(x=(-.45, .45), y=(-.9, -.1)), during(lambda s: ((s.part[0].palm * s.part[1].palm).sum(-1) + 1.45), .25, .85)],
    'W_esposa': [during(hands(9, 9, .34), 0, .25), during(fingers('sccc'), .6, 1), once(at(8, 'cheek', .16), .4, .85), goes(8, 'down', .05, .6, 1)],
    'W_si': [during(fingers('ccc-'), 0, 1), FRONT, U, still(most=.06), beats(lambda s: s.part[0].curl[:, 4], .25, 3)],
    'W_no': [fingers('--cc'), beats(lambda s: s.part[0].away(4, 8), .25, 1), once(meet(4, 8)), once(meet(4, 12)), once(apart(4, 8, .55))],
    'W_bien': [fingers('ssss'), during(BACK, 0, .5), once(at((8, 12, 16), 'chin', .15), 0, .3), goes('wrist', 'front', .15), goes('wrist', 'down', .12)],
    'W_mal': [fingers('ssss'), during(looks('down'), 0, .1), during(FRONT, .9, 1), goes('wrist', 'up', .25), goes('wrist', 'out', .25), during(zone(y=(.3, 1.3)), .9, 1)],
    'W_pregunta': [fingers('sscc'), lambda s: np.minimum(s.part[0].away(4, 10), s.part[0].away(4, 6)) / .5, circle(), zone(x=(-1.1, -.2)), travels('wrist', 'front', .08)],
    'W_duda': [fingers('sooo'), fingers('sooo', 1), meet(4, 12), meet(4, 12, side=1), points(I, 'up'), points(I, 'up', 1), by_turns(), zone(y=(.1, 1.2)), zone(y=(.1, 1.2), side=1)],
    'W_como': [points(M, 'down', most=60), points(M, 'down', 1, 60), once(lambda s: np.min([np.linalg.norm(s.part[0].p[:, k] - s.part[1].p[:, k], axis=1) for k in (7, 8, 11, 12, 15, 16)], 0) / .12), mirrored()],
    'W_cuantos': [once(fingers('cccc'), 0, .15), once(fingers('ssss')), once(fingers('cccc'), .85, 1), travels('wrist', 'up', .45), once(zone(y=(-1.4, -.5)), 0, .15), once(zone(y=(0, 1)), .3, 1), BACK],
    'W_por_que': [fingers('cccc', 1), still(1), once(hands(9, 9, .42)), during(fingers('sccc'), .75, 1), during(points(I, 'up'), .8, 1), during(fingers('ssss'), 0, .2)],
    'W_para_que': [fingers('sccc'), once(at(8, 'temple', .15), 0, .25), once(points(I, 'down', most=50), .2, .75), during(points(I, 'up'), .9, 1)],
    'W_hoy': [fingers('cccc'), points(T, 'down'), beats(height(), .06, 1), zone(x=(-1.1, -.15))],
    'W_ahora': [fingers('ssss'), fingers('ssss', 1), BACK, looks('back', 1), during(lambda s: 1 - (s.part[0].middle[:, 0] - s.part[1].middle[:, 0]) * 5, 0, .05), beats(lambda s: s.part[0].middle[:, 0], .3, 1), mirrored(.3)],
    'W_ayer': [fingers('cccc'), apart(4, 6, .3), once(at(4, 'cheek', .15), 0, .5), beats(lambda s: s.part[0].p[:, 4, 2], .10, 2)],
    'W_manana': [fingers('-ccc'), FRONT, at(4, 'cheek', .17), beats(lambda s: s.part[0].curl[:, 1] + s.part[0].fold[:, 0] / 90, .35, 3)],
    'W_siempre': [fingers('cccc'), points(T, 'up', most=50), during(zone(x=(0, .8)), 0, .05), once(near(4, 'cheek', .24)), goes('wrist', 'down', .06, .5, 1), goes('wrist', 'front', .06, .5, 1)],
    'W_nunca': [fingers('sscc'), meet(8, 12), once(near(8, 'mouth', .3), 0, .3), beats(lambda s: s.part[0].p[:, 8, 0], .2, 2), during(points(I, 'down'), .92, 1)],
    'W_lunes': [fingers('sccc'), points(I, 'up'), points(T, 'in', most=60), FRONT] + DAY,
    'W_martes': [fingers('sscc'), meet(8, 12), apart(4, 5, .45)] + DAY,
    'W_miercoles': [fingers('sssc'), meet(8, 12), meet(12, 16), lambda s: s.part[0].away(4, 13) / .8] + DAY,
    'W_jueves': [fingers('cccs'), points(P, 'up')] + DAY,
    'W_viernes': [fingers('sscc'), apart(8, 12, .42)] + DAY,
    'W_sabado': [fingers('cccc'), thumb_over()] + DAY,
    'W_domingo': [fingers('sooo'), meet(4, 12), points(I, 'up')] + DAY,
    'W_comer': [meet(4, 8, .45), meet(4, 12, .4), BACK, beats(lambda s: np.linalg.norm(s.part[0].tip(M) - s.place('mouth'), axis=1), .04, 3), once(near(12, 'mouth', .16))],
    'W_beber': [fingers('cccs'), apart(4, 5, .5), once(near(4, 'mouth', .16)), beats(lambda s: np.degrees(np.arcsin(np.clip(s.part[0].point[:, T, 1], -1, 1))), 10, 2)],
    'W_cocinar': [points(T, 'up', most=50), points(T, 'up', 1, 50), beats(open_(), .3, 3), lambda s: np.array([np.linalg.norm(np.ptp(s.part[1].p[:, 9], axis=0)) / .1])],
    'W_dormir': [fingers('sccc'), once(near(8, 'temple', .22), 0, .4), goes('wrist', 'down', .06), once(lambda s: 8 / np.maximum(np.degrees(np.arccos(np.clip(s.HR[:, 1, 1], -1, 1))), .1), .5, 1)],
    'W_descansar': [during(zone(y=(.2, 1.3)), 0, .1), looks('up', 1, 55), goes('wrist', 'down', .4), during(looks('up', most=60), .9, 1), during(zone(y=(-1.3, -.2)), .9, 1), during(hands(9, 9, .4), .9, 1)],
    'W_caminar': [fingers('--cc'), points(I, 'down', most=55), points(M, 'down', most=55), goes('wrist', 'in', .2), beats(lambda s: s.part[0].p[:, 8, 2] - s.part[0].p[:, 12, 2], .06, 3)],
    'W_correr': [fingers('cccc'), fingers('cccc', 1), by_turns('front', .08), zone(x=(-1.1, -.3)), zone(x=(-1.1, -.3), side=1)],
    'W_ir': [fingers('ssss'), fingers('ssss', 1), goes('wrist', 'down', .3, 0, .5), goes('wrist', 'up', .3, 0, .5, side=1), by_turns()],
    'W_estudiar': [fingers('ssss'), fingers('ssss', 1), BACK, looks('back', 1), meet(8, 12), meet(12, 16), by_turns(), zone(y=(.2, 1.3)), zone(y=(.2, 1.3), side=1)],
    'W_trabajar': [fingers('cccc'), fingers('cccc', 1), looks('down'), looks('down', 1), zone(x=(-.55, .3)), beats(lambda s: s.part[0].middle[:, 0] - s.part[1].middle[:, 0], .04, 2), lambda s: np.array([np.linalg.norm(s.part[0].middle - s.part[1].middle, axis=1).min() / .32])],
    'W_recibir': [fingers('sccc'), fingers('sccc', 1), looks('back', most=60), looks('back', 1, 60), beats(lambda s: s.part[0].p[:, 0, 2], .06, 2), beats(lambda s: s.part[1].p[:, 0, 2], .06, 2)],
    'W_interpretar': [fingers('cccs'), fingers('cccs', 1), points(P, 'up'), points(P, 'up', 1), beats(lambda s: np.linalg.norm(s.part[0].p[:, 0] - s.part[1].p[:, 0], axis=1), .05, 3), once(near(20, 'mouth', .5))],
    'W_perro': [once(meet(4, 12, .4)), beats(lambda s: s.part[0].away(4, 12), .1, 1), zone(x=(-1.1, -.15), y=(-.25, .4))],
    'W_gato': [apart(8, 12, .3), apart(12, 16, .3), fingers('vvvv'), near(9, 'cheek', .6), beats(lambda s: s.part[0].p[:, 9, 0], .05, 2)],
    'W_pollo': [fingers('-ccc'), once(lambda s: np.min([near(k, 'mouth', .2)(s) for k in (0, 5, 9, 6, 13)], 0)), beats(lambda s: s.part[0].away(4, 8), .2, 3), looks('front', most=55)],
    'W_abeja': [during(fingers('sscc'), 0, .5), once(at((8, 12), 'mouth', .12), .45, 1), beats(lambda s: s.part[0].p[:, 8, 1], .05, 2), goes('wrist', 'down', .1, .75, 1)],
    'W_camaron': [fingers('-sss'), zone(x=(-.05, .8)), beats(lambda s: s.part[0].away(4, 8), .2, 2)],
    'W_frio': [fingers('v---'), fingers('v---', 1), beats(lambda s: s.part[0].p[:, 0, 0], .012, 3), zone(x=(-1.1, -.2)), zone(x=(-1.1, -.2), side=1)],
    'W_caliente': [fingers('vvvv'), apart(4, 8, .4), once(near((4, 8), 'mouth', .3)), beats(height(), .06, 1)],
    'W_cansado': [fingers('ssss'), fingers('ssss', 1), BACK, looks('back', 1), by_turns(), zone(y=(-1.1, .25))],
    'W_confundido': [fingers('ssss'), fingers('ssss', 1), BACK, looks('back', 1), apart(8, 12, .3), circle(), circle(1), zone(y=(.2, 1.3)), zone(y=(.2, 1.3), side=1)],
    'W_enfermo': [fingers('sccc'), fingers('cccc', 1), looks('down', 1, 60), once(at(8, 'temple', .15), 0, .3), once(lambda s: np.linalg.norm(s.part[0].p[:, 8] - (s.part[1].p[:, 9] * .7 + s.part[1].p[:, 0] * .3 - s.part[1].palm * .045), axis=1) / .12, .3, 1), still(1), apart(4, 5, .4)],
    'W_dolor': [meet(4, 8), zone(x=(-.05, .8)), beats(height(), .015, 3)],
    'W_rapido': [fingers('sscc'), meet(8, 12), lambda s: np.where(np.einsum('nk,nk->n', s.part[0].p[:, 8] - s.part[0].p[:, 12], s.part[0].p[:, 5] - s.part[0].p[:, 9]) < 0, 0, 2), travels('wrist', 'out', .10), once(near(8, 'chin', .45))],
    'W_lento': [fingers('sccc'), fingers('sccc', 1), apart(4, 5, .5), apart(4, 5, .5, 1), circle(), circle(1)],
    'W_enero': [fingers('cccc'), tucked()] + MONTH,
    'W_febrero': [fingers('osss'), meet(4, 7, .45)] + MONTH,
    'W_marzo': [fingers('sssc'), meet(8, 12), meet(12, 16), circle(), near(8, 'ear', .5), points(M, 'in', most=75)],
    'W_abril': [fingers('cccc'), apart(4, 6, .3), circle(), near(6, 'ear', .6)],
    'W_mayo': [fingers('sssc'), meet(8, 12), meet(12, 16), points(M, 'up')] + MONTH,
    'W_junio': [fingers('cccs'), points(P, 'up')] + MONTH,
    'W_julio': [fingers('sccs'), apart(4, 5, .5), points(P, 'up')] + MONTH,
    'W_agosto': [fingers('cccc'), apart(4, 5, .45), apart(4, 6, .35)] + MONTH,
    'W_septiembre': [fingers('cccc'), thumb_over()] + MONTH,
    'W_octubre': [fingers('vvvv'), meet(4, 8), meet(4, 12)] + MONTH,
    'W_noviembre': [fingers('sscc'), meet(8, 12), points(I, 'up')] + MONTH,
    'W_diciembre': [fingers('sooo'), meet(4, 12), points(I, 'up')] + MONTH,
    'W_doctor': [fingers('cccc', 1), looks('down', 1, 60), still(1), once(lambda s: knuckles_back()(s) / .11, 0, .75), beats(lambda s: knuckles_back()(s), .04, 3), travels('wrist', 'down', .3)],
    'W_hospital': [fingers('sscc'), meet(8, 12), fingers('cccc', 1), still(1), once(near(8, 'temple', .25), 0, .6), once(hands(9, 9, .42), .6, 1)],
    'W_farmacia': [fingers('osss'), meet(4, 7, .45), fingers('cccc', 1), still(1), travels('wrist', 'down', .3), beats(height(), .04, 2), lambda s: np.array([np.linalg.norm(s.part[0].middle - s.part[1].middle, axis=1).min() / .5])],
    'W_ambulancia': [fingers('ssss'), zone(y=(.15, 1.2)),  points(T, 'up', most=55), fingers('sccc', 1), points(I, 'up', 1), lambda s: np.array([np.abs((s.part[0].p[:, 0] - s.part[1].p[:, 0]) - (s.part[0].p[:, 0] - s.part[1].p[:, 0]).mean(0)).max() / .1]), beats(lambda s: s.part[0].p[:, 0, 0], .08, 2), lambda s: .8 + (s.part[1].middle[:, 1] - s.part[0].middle[:, 1])],
    'W_emergencia': [fingers('cccc'), fingers('cccc', 1), tucked(), tucked(1), during(zone(y=(.35, 1.4), side=1), 0, .05), during(zone(y=(.35, 1.4)), 0, .05), FRONT, looks('front', 1), travels('wrist', 'down', .4), mirrored(.3), once(lambda s: 1 - (s.part[0].middle[:, 0] - s.part[1].middle[:, 0]) * 5), goes('wrist', 'up', .2, .5, 1)],
}


def main():
    parts = body_fit.meshes(sys.argv[2])
    hem = parts['playera'][0][:, 1].min() + .1
    boxes = body_fit.distances([parts['head']]), body_fit.distances([parts['playera'], parts['sudadera']], hem)
    clips = read(sys.argv[1])
    only = sys.argv[3].split(',') if len(sys.argv) > 3 else clips
    missing, wrong, claims = set(clips) - set(SIGNS), 0, 0
    for name in only:
        s, bad = Sign(clips[name], boxes), []
        for k, claim in enumerate(SIGNS[name] + [clear(), comfortable()]):
            v = np.asarray(claim(s), float)
            claims += 1
            # One frame in ten may be on its way to the next pose.
            share, typical = float((v > 1).mean()), float(np.percentile(v, 90))
            if share > .1:
                bad.append(f'{["clear", "comfortable"][k - len(SIGNS[name])] if k >= len(SIGNS[name]) else "claim %d" % (k + 1)}: {typical:.2f} ({share * 100:.0f}% of the time)')
        wrong += len(bad)
        if bad:
            print(name, '|', '; '.join(bad))
    print(f'{len(only)} signs, {claims} claims, {wrong} not met', 'without claims: %s' % sorted(missing) if missing else '')
    return wrong or missing


if __name__ == '__main__':
    sys.exit(1 if main() else 0)
