"""Gives every sign an arm that a person could have, and puts the hands where the text of the catalog says.

A flat recording does not tell how far a hand is from the body, and the elbows of the tracker are a guess. Here two arms
with real lengths look for the pose that is closest to the recording. Wrists and forearms turn as far as real ones, the
elbow hangs, nothing goes through the head, the clothes or the other hand, and moves.py says what touches what.

python body_fit.py fitted.bin ../app/src/main/assets/tres/cuerpo.bin poses.bin [--only=W_esposo,L_M] [--report=file]

Run it after hands_fit.py. It needs PyTorch. Units: the shoulders are 1 apart. Space of the stage: x to the right of the
viewer, y up, z to the viewer. The right hand is number 0 and is at negative x.
"""
import math
import multiprocessing as mp
import struct
import sys

import numpy as np
import torch
from scipy.ndimage import gaussian_filter1d
from scipy.spatial import cKDTree

import hands_fit
import moves

UPPER, FORE = .88, .80
SHOULDER = (.460, .015, -.025)
KNUCKLE = .31
MAGIC = 0x4C534D52                       # letters have an arm too, and every clip has the frame of its picture
FLIP = np.array([1, -1, -1.])
STEP, LOW, SIZE = .025, np.array([-.75, -1.55, -.55]), (60, 82, 62)
CLOTHES = .02                            # a jacket is thicker than the shirts, and the man is wider
SLEEVE = .10
EYE_Y, EYE_Z = .713, .34
RAD = math.pi / 180


# The body as a box of distances

def meshes(path):
    d = open(path, 'rb').read()
    o, out = 8, {}
    for _ in range(struct.unpack_from('<i', d, 4)[0]):
        n = struct.unpack_from('<h', d, o)[0]
        name = d[o + 2:o + 2 + n].decode()
        o += 2 + n
        n, ni, nm = struct.unpack_from('<iii', d, o)
        o += 12
        pos = np.frombuffer(d, '<f4', n * 3, o).reshape(-1, 3).astype(float)
        o += n * 32
        for _ in range(nm):
            c = struct.unpack_from('<i', d, o)[0]
            o += 4 + c * 22
        out[name] = (pos, np.frombuffer(d, '<u2', ni, o).reshape(-1, 3).astype(int))
        o += ni * 2
    return out


def distances(parts, hem=None):
    """Signed distance to the nearest of some surfaces, on a grid. Below the hem the body goes on as it is there."""
    points, normals = [], []
    for pos, tri in parts:
        a, b, c = pos[tri[:, 0]], pos[tri[:, 1]], pos[tri[:, 2]]
        n = np.cross(b - a, c - a)
        ok = np.linalg.norm(n, axis=1) > 1e-9
        a, b, c, n = a[ok], b[ok], c[ok], hands_fit.unit(n[ok])
        for u, v in ((1 / 3, 1 / 3), (.7, .15), (.15, .7), (.15, .15)):
            points.append(a * (1 - u - v) + b * u + c * v)
            normals.append(n)
    points, normals = np.concatenate(points), np.concatenate(normals)
    grid = np.stack(np.meshgrid(*[LOW[k] + STEP * np.arange(SIZE[k]) for k in range(3)], indexing='ij'), -1).reshape(-1, 3)
    if hem is not None:
        grid[:, 1] = np.maximum(grid[:, 1], hem)
    far, near = cKDTree(points).query(grid, k=9)
    side = np.einsum('nkj,nkj->nk', grid[:, None] - points[near], normals[near]).sum(1)
    # Nothing is deeper than half a chest: the sign says nothing far from the skin.
    side[far[:, 0] > .33] = 1
    return torch.tensor((far[:, 0] * np.where(side < 0, -1, 1)).reshape(SIZE), dtype=torch.float32)


def look_up(box, p):
    """Distance at any points. Outside the box it is the one of the edge, plus the way to it."""
    low, size = torch.tensor(LOW, dtype=p.dtype), torch.tensor(SIZE, dtype=p.dtype)
    g = (p - low) / STEP
    inside = torch.minimum(torch.maximum(g, torch.zeros(3)), size - 1.001)
    out = ((g - inside).pow(2).sum(-1) + 1e-12).sqrt() * STEP
    i = inside.detach().floor().long()
    f = inside - i
    total = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[..., 0] if dx else 1 - f[..., 0]) * (f[..., 1] if dy else 1 - f[..., 1]) * (f[..., 2] if dz else 1 - f[..., 2])
                total = total + w * box[i[..., 0] + dx, i[..., 1] + dy, i[..., 2] + dz]
    return total + out - 1e-6


# Small geometry

def unit(v):
    return v / (v.pow(2).sum(-1, keepdim=True) + 1e-10).sqrt()


def dot(a, b):
    return (a * b).sum(-1)


def turn(v):
    a = (v.pow(2).sum(-1) + 1e-12).sqrt()[..., None, None]
    x, y, z = v.unbind(-1)
    o = torch.zeros_like(x)
    K = torch.stack([o, -z, y, z, o, -x, -y, x, o], -1).reshape(v.shape[:-1] + (3, 3))
    return torch.eye(3) + torch.sin(a) / a * K + (1 - torch.cos(a)) / a ** 2 * (K @ K)


def euler(y, x, z):
    cy, sy, cx, sx, cz, sz = math.cos(y), math.sin(y), math.cos(x), math.sin(x), math.cos(z), math.sin(z)
    return np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]) @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]]) @ np.array(
        [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])


def stand(b):
    """Places of head and torso, exactly as Pose.body and Signer.pose have them."""
    lim = lambda v, m: max(-m, min(m, v))
    eyes = (b[27] + b[30]) / 2, -(b[28] + b[31]) / 2
    ears, ears_y = (b[33] + b[36]) / 2, (b[34] + b[37]) / 2
    R = euler(lim((b[0] - ears) / .32, .6) * .9, lim((b[1] - ears_y - .053) / .32, .4), math.atan2(b[31] - b[28], b[27] - b[30]))
    e = R @ np.array([0, .1182, .2895])
    roll = math.atan2(b[7] - b[4], b[3] - b[6]) * .7
    T = np.array([[math.cos(roll), -math.sin(roll), 0], [math.sin(roll), math.cos(roll), 0], [0, 0, 1]])
    return R, np.array([eyes[0] - e[0], eyes[1] - e[1], .0501]), T, np.array([(b[3] + b[6]) / 2 * .8, -(b[4] + b[7]) / 2 * .8, 0])


# Points inside the hand that must not touch: 12 for every finger, and the palm
RADIUS = np.concatenate([np.repeat(hands_fit.THICK, 4, axis=1).ravel(), np.full(9, .16)]) * KNUCKLE


def inside(p):
    """p: n x 21 x 3"""
    out = []
    for k in (1, 5, 9, 13, 17):
        for i in range(3):
            for t in ((.15, .4, .65, .9) if i < 2 else (.1, .35, .6, .85)):
                out.append(p[:, k + i] * (1 - t) + p[:, k + i + 1] * t)
    for k in (5, 9, 17):
        for t in (.25, .55, .85):
            out.append(p[:, 0] * (1 - t) + p[:, k] * t)
    return torch.stack(out, 1)


class Hands:
    """All the frames of all the clips where one side is seen, one after the other."""

    def __init__(self, side, clips):
        self.side, self.sign = side, -1. if side == 0 else 1.
        self.rows = [(c, i) for c, k in enumerate(clips) for i in range(len(k[4])) if k[3][i][side]]
        self.index = {r: n for n, r in enumerate(self.rows)}
        p = np.array([clips[c][4][i, side * 63:side * 63 + 63].reshape(21, 3) * FLIP for c, i in self.rows]).reshape(-1, 21, 3)
        b = np.array([clips[c][4][i, 126:] for c, i in self.rows]).reshape(-1, 45)
        e = (4 if side == 0 else 3) * 3
        self.elbow0 = torch.tensor(b[:, e:e + 3] * FLIP, dtype=torch.float32)
        self.has_elbow = torch.tensor([clips[c][0][0] != 'L' for c, _ in self.rows], dtype=torch.float32)
        w = p[:, 0].copy()
        w[:, 2] *= .62
        self.w0 = torch.tensor(w, dtype=torch.float32)
        # The hand as seen from its own palm, and how the recording turns it.
        ahead = hands_fit.unit(p[:, 9] - p[:, 0])
        palm = hands_fit.unit(np.cross(ahead, p[:, 17] - p[:, 5])) * -self.sign
        frame = np.stack([ahead, palm, np.cross(palm, ahead) * self.sign], 1)
        self.shape = torch.tensor(np.einsum('nij,nkj->nki', frame, p - p[:, :1]), dtype=torch.float32)
        self.frame0 = torch.tensor(frame, dtype=torch.float32)
        stands = [stand(x) for x in b]
        self.HR, self.Ht, self.TR, self.Tt = (torch.tensor(np.array([s[k] for s in stands]), dtype=torch.float32) for k in range(4))
        shoulder = np.array([self.sign * SHOULDER[0], SHOULDER[1], SHOULDER[2]])
        self.shoulder = torch.tensor(np.array([s[2] @ shoulder + s[3] for s in stands]), dtype=torch.float32)
        n = len(self.rows)
        # Neighbours in time.
        self.pairs = torch.tensor([(a, a + 1) for a in range(n - 1) if self.rows[a + 1] == (self.rows[a][0], self.rows[a][1] + 1)]).reshape(-1, 2)
        self.trios = torch.tensor([(a, a + 1, a + 2) for a in range(n - 2) if self.rows[a + 2] == (self.rows[a][0], self.rows[a][1] + 2)]).reshape(-1, 3)
        self.w = self.w0.clone().requires_grad_()
        self.f = torch.zeros(n, requires_grad=True)
        # Turn of the forearm (0 with the thumb up, + with the palm down), fold toward the palm and to the thumb, in radians.
        self.a = torch.zeros(n, 3, requires_grad=True)

    def begin(self, rules, boxes):
        """The best start for every clip. A grid of poses, and the path through them that turns little: a search that begins
        with the forearm turned to the wrong side never comes back."""
        grid = torch.cartesian_prod(torch.arange(-84., 85, 21) * RAD, torch.tensor([-48., -24, 0, 26, 52]) * RAD, torch.tensor([-.8, -.4, 0, .4, .8, 1.2]))
        price = []
        with torch.no_grad():
            for t, fold, f in grid:
                self.a[:] = torch.stack([t, fold, torch.tensor(0.)])
                self.f[:] = f
                state = self.pose()
                p, elbow, ahead, palm, thumb, _ = state
                off = ((torch.stack([ahead, palm, thumb], 1) - self.frame0).pow(2).sum((1, 2)) + 1e-6).sqrt()
                cost = soft(off / .42) * rules.free[self.side]['turn'] * .5 + (fold / RAD) ** 2 * .0002
                cost = cost + torch.relu(elbow[:, 1] - self.shoulder[:, 1] + .35).pow(2) * 10 + soft(f / .8) * .3
                ts = torch.linspace(0, .9, 4)[None, :, None]
                q = torch.cat([elbow[:, None] * (1 - ts) + p[:, :1] * ts, p[:, [9, 8, 12, 20]]], 1)
                a, b = body_gap(self, boxes, q)
                cost = cost + torch.relu(.09 - torch.minimum(a, b)).clamp(max=.25).sum(1) * 25
                cost = cost + torch.relu(.50 - elbow[:, 0] * self.sign - .35 * torch.relu(elbow[:, 2] - .15)) * 6 + torch.relu(-.38 - elbow[:, 2]) * 6
                cost = cost + lean(self, p, elbow) * 14
                price.append(cost + rules.aims(self, state))
            price = torch.stack(price, 1).numpy()
            g = (grid / torch.tensor([26 * RAD, 24 * RAD, .4])).numpy()
            step = .5 * ((g[:, None] - g[None]) ** 2).sum(-1)
            best = np.zeros(len(self.rows), int)
            starts = [k for k in range(len(self.rows)) if k == 0 or self.rows[k][0] != self.rows[k - 1][0] or self.rows[k][1] != self.rows[k - 1][1] + 1] + [len(self.rows)]
            for k, end in zip(starts, starts[1:]):
                total, came = price[k], []
                for i in range(k + 1, end):
                    way = total[:, None] + step
                    came.append(way.argmin(0))
                    total = way.min(0) + price[i]
                best[end - 1] = total.argmin()
                for i in range(end - 2, k - 1, -1):
                    best[i] = came[i - k][best[i + 1]]
            found = grid[best].numpy()
            for k, end in zip(starts, starts[1:]):
                if end - k > 4:
                    found[k:end] = gaussian_filter1d(found[k:end], 1.2, axis=0, mode='nearest')
            self.a[:, :2] = torch.tensor(found[:, :2])
            self.a[:, 2] = 0
            self.f[:] = torch.tensor(found[:, 2])

    def arm(self):
        """The arm has fixed lengths. What is out of reach is brought near."""
        v = self.w - self.shoulder
        far = (v.pow(2).sum(-1) + 1e-9).sqrt()
        reach = torch.clamp(far, .30, UPPER + FORE - .01)
        a = unit(v)
        along = (UPPER ** 2 - FORE ** 2 + reach ** 2) / (2 * reach)
        circle = (torch.clamp(UPPER ** 2 - along ** 2, min=1e-5)).sqrt()
        down = torch.tensor([self.sign * .30, -1., -.22]).expand_as(a)
        e1 = unit(down - a * dot(a, down)[:, None])
        e2 = torch.cross(a, e1, dim=-1) * self.sign
        out = e1 * torch.cos(self.f)[:, None] + e2 * torch.sin(self.f)[:, None]
        elbow = self.shoulder + a * along[:, None] + out * circle[:, None]
        fore = unit(self.w - elbow)
        hinge = torch.cross(out, a, dim=-1) * self.sign
        up = torch.cross(fore, hinge, dim=-1) * -self.sign
        return elbow, fore, hinge, up, far

    def pose(self):
        """Points of the hand, elbow, and the frame of the palm: ahead, out of the palm, toward the thumb."""
        elbow, fore, hinge, up, far = self.arm()
        (ct, cf, cs), (st, sf, ss) = (g(self.a)[:, :, None].unbind(1) for g in (torch.cos, torch.sin))
        thumb = up * ct + hinge * st
        palm = torch.cross(fore, thumb, dim=-1) * self.sign
        ahead, palm = fore * cf + palm * sf, palm * cf - fore * sf
        ahead, thumb = ahead * cs + thumb * ss, thumb * cs - ahead * ss
        p = torch.einsum('nki,nij->nkj', self.shape, torch.stack([ahead, palm, thumb], 1)) + self.w[:, None]
        return p, elbow, ahead, palm, thumb, far


def body_gap(h, boxes, q):
    """Distance from points (n x k x 3) to the head and the clothes."""
    head = torch.einsum('nji,nkj->nki', h.HR, q - h.Ht[:, None])
    body = torch.einsum('nji,nkj->nki', h.TR, q - h.Tt[:, None])
    return look_up(boxes[0], head), look_up(boxes[1], body) - CLOTHES


def lean(h, p, elbow):
    """A raised forearm does not lean outward."""
    out = (p[:, 0, 0] - elbow[:, 0]) * h.sign - .06
    return torch.relu(out).pow(2) * torch.clamp((p[:, 0, 1] - elbow[:, 1]) / .5 - .2, 0, 1)


def soft(x):
    """Grows as a square and then as a line, so that a few bad frames do not rule."""
    return torch.where(x.abs() < 1, .5 * x * x, x.abs() - .5)


def fit(clips, boxes, steps=340, quiet=False):
    hands = [Hands(s, clips) for s in (0, 1)]
    radius = torch.tensor(RADIUS, dtype=torch.float32)
    both = torch.tensor([(n, hands[1].index[r]) for r, n in hands[0].index.items() if r in hands[1].index]).reshape(-1, 2)
    rules = moves.compile_rules(clips, hands)
    for h in hands:
        if len(h.rows):
            h.begin(rules, boxes)
    opt = torch.optim.Adam([{'params': [getattr(h, k) for h in hands]} for k in 'waf'])
    info = {}
    for step in range(steps):
        late = min(1, step / (steps * .55))
        for g, lr in zip(opt.param_groups, (.014, .05, .05)):
            g['lr'] = lr * (1 if step < steps * .7 else .5 * (1 + math.cos(math.pi * (step / steps - .7) / .3)) + .02)
        opt.zero_grad()
        loss, state = 0, []
        for h in hands:
            if not len(h.rows):
                state.append(None)
                continue
            p, elbow, ahead, palm, thumb, far = h.pose()
            state.append((p, elbow, ahead, palm, thumb))
            twist, fold, aside = (h.a / RAD).unbind(1)
            free = rules.free[h.side]
            d = h.w - h.w0
            loss = loss + (soft(d[:, :2] / .05).sum(-1) * free['place'] + soft(d[:, 2] / .22) * free['depth']).sum() * .5
            # Turns are compared by where the palm and the hand point. Every 17 degrees cost the same as a palm width.
            off = ((torch.stack([ahead, palm, thumb], 1) - h.frame0).pow(2).sum((1, 2)) + 1e-6).sqrt()
            loss = loss + (soft(off / .42) * free['turn']).sum() * .5
            loss = loss + (soft((elbow - h.elbow0)[:, :2] / .35).sum(-1) * h.has_elbow).sum() * .08
            loss = loss + torch.relu(far - (UPPER + FORE - .05)).pow(2).sum() * 900 + torch.relu(.34 - far).pow(2).sum() * 900
            # Real joints, comfortable ones if possible.
            over = torch.relu(fold - 62).pow(2) + torch.relu(-52 - fold).pow(2) + torch.relu(aside - 14).pow(2) * 1.5 + torch.relu(-26 - aside).pow(2) * 1.5
            over = over + torch.relu(twist.abs() - 86).pow(2)
            loss = loss + over.sum() * .010 + (fold.pow(2) + 2 * aside.pow(2)).sum() * .00012 + torch.relu(twist.abs() - 55).pow(2).sum() * .0001
            # The elbow hangs, in front of the back and not inside the ribs.
            low = elbow[:, 1] - h.shoulder[:, 1]
            loss = loss + torch.relu(low + .35).pow(2).sum() * 12 + soft(h.f / .8).sum() * .12
            loss = loss + torch.relu(-.38 - elbow[:, 2]).pow(2).sum() * 40 + torch.relu(.50 - elbow[:, 0] * h.sign - .35 * torch.relu(elbow[:, 2] - .15)).pow(2).sum() * 60
            loss = loss + lean(h, p, elbow).sum() * 14
            # Nothing goes through the body.
            q = inside(p)
            a, b = body_gap(h, boxes, q)
            bad = torch.relu(radius - torch.minimum(a, b))
            ts = torch.linspace(.25, .97, 7)[None, :, None]
            arm = elbow[:, None] * (1 - ts) + p[:, :1] * ts
            c, e = body_gap(h, boxes, arm)
            size = torch.linspace(SLEEVE + .03, .075, 7)
            bad_arm = torch.relu(size + .01 - torch.minimum(c, e))
            loss = loss + (bad.pow(2).sum(-1) * 260 + bad.max(-1).values * 3).sum() * (.15 + .85 * late) + (bad_arm.pow(2).sum(-1) * 160).sum() * (.15 + .85 * late)
            # Steady in time: it keeps the rhythm of the recording and takes the noise away.
            if len(h.trios):
                x, y, z = h.trios.T
                loss = loss + soft((d[x] - 2 * d[y] + d[z]) / .02).sum() * .20 + (h.a[x] - 2 * h.a[y] + h.a[z]).pow(2).sum() * 8
                loss = loss + (h.f[x] - 2 * h.f[y] + h.f[z]).pow(2).sum() * 10 + (h.f[x] - h.f[y]).pow(2).sum() * 2
                loss = loss + (h.w[x] - 2 * h.w[y] + h.w[z]).pow(2).sum() * 16
        if len(both):
            (a, ea), (b, eb) = ((state[s][0][both[:, s]], state[s][1][both[:, s]]) for s in (0, 1))
            qa, qb = inside(a), inside(b)
            gap = ((qa[:, :, None] - qb[:, None]).pow(2).sum(-1) + 1e-9).sqrt()
            hit = torch.relu(radius[:, None] + radius[None] - rules.squeeze[both[:, 0]][:, None, None] - gap)
            loss = loss + (hit.pow(2).sum((1, 2)) * 60 + hit.amax((1, 2)) * 3).sum() * (.1 + .9 * late)
            ts = torch.linspace(.3, .94, 7)[None, :, None]
            for q, el, w in ((qa, eb, b), (qb, ea, a)):
                arm = el[:, None] * (1 - ts) + w[:, :1] * ts
                gap = ((q[:, :, None] - arm[:, None]).pow(2).sum(-1) + 1e-9).sqrt()
                loss = loss + torch.relu(radius[:, None] + torch.linspace(.115, .075, 7)[None] - gap).pow(2).sum() * 60 * late
            aa, ab = (el[:, None] * (1 - ts) + w[:, :1] * ts for el, w in ((ea, a), (eb, b)))
            gap = ((aa[:, :, None] - ab[:, None]).pow(2).sum(-1) + 1e-9).sqrt()
            size = torch.linspace(.115, .075, 7)
            loss = loss + torch.relu(size[:, None] + size[None] - gap).pow(2).sum() * 80 * late
        loss = loss + rules.cost(hands, state, boxes, body_gap, late)
        loss.backward()
        opt.step()
        if not quiet and step % 100 == 0:
            print('step', step, 'cost %.1f' % loss.item(), flush=True)
    with torch.no_grad():
        for h, s in zip(hands, state):
            if s is None:
                continue
            p, elbow, ahead, palm, thumb, far = h.pose()
            twist, fold, aside = (h.a / RAD).unbind(1)
            a, b = body_gap(h, boxes, inside(p))
            ts = torch.linspace(.25, .97, 7)[None, :, None]
            c, e = body_gap(h, boxes, elbow[:, None] * (1 - ts) + p[:, :1] * ts)
            info[h.side] = dict(p=p.numpy(), elbow=elbow.numpy(), fold=fold.numpy(), aside=aside.numpy(), twist=twist.numpy(),
                                body=torch.relu(radius - torch.minimum(a, b)).max(-1).values.numpy(), arm=torch.relu(torch.linspace(SLEEVE + .03, .075, 7) - torch.minimum(c, e)).max(-1).values.numpy(),
                                moved=(h.w - h.w0).numpy(), turned=torch.maximum(*(torch.acos(dot(x, h.frame0[:, k]).clamp(-1, 1)) / RAD for k, x in ((0, ahead), (1, palm)))).numpy(), hit=np.zeros(len(h.rows)))
        if len(both):
            qa, qb = (inside(hands[s].pose()[0][both[:, s]]) for s in (0, 1))
            gap = ((qa[:, :, None] - qb[:, None]).pow(2).sum(-1)).sqrt()
            info[0]['hit'][both[:, 0].numpy()] = torch.relu(radius[:, None] + radius[None] - gap).amax((1, 2)).numpy()
        rules.report(hands, info, boxes, body_gap)
    return hands, info


def load(path):
    """Letters get a body at rest, and the size and the place of the hands of the stage."""
    _, clips = hands_fit.read(path)
    out = []
    for name, flags, fps, seen, v in clips:
        if not flags & 1:
            p = v[:, :63].reshape(-1, 21, 3)
            size = np.linalg.norm(p[:, 9] - p[:, 0], axis=1).mean()
            p = p * KNUCKLE / size
            p = p - (p.reshape(-1, 3).max(0) + p.reshape(-1, 3).min(0)) / 2 + np.array(moves.place(name)) * FLIP / [1, 1, .62]
            b = np.zeros(45)
            b[[0, 1]] = 0, -EYE_Y + .068
            b[[27, 28, 30, 31]] = .0987, -EYE_Y, -.0987, -EYE_Y
            b[[33, 34, 36, 37]] = .25, -EYE_Y + .015, -.25, -EYE_Y + .015
            b[[3, 6]] = .5, -.5
            v = np.concatenate([p.reshape(-1, 63), np.zeros((len(p), 63)), np.tile(b, (len(p), 1))], 1)
        out.append([name, flags, fps, seen, v.copy()])
    return out


def work(job):
    clips, boxes = job
    torch.set_num_threads(1)
    torch.manual_seed(1)
    hands, info = fit(clips, boxes, quiet=True)
    lines = []
    for c, (name, flags, fps, seen, v) in enumerate(clips):
        for h in hands:
            e, w = ((4, 6), (3, 5))[h.side]
            for i in range(len(v)):
                n = h.index.get((c, i))
                if n is None:
                    # An arm at rest hangs.
                    v[i, 126 + e * 3:129 + e * 3] = np.array([h.sign * .64, -.78, -.10]) * FLIP
                    v[i, 126 + w * 3:129 + w * 3] = np.array([h.sign * .62, -1.50, .06]) * FLIP
                    continue
                v[i, h.side * 63:h.side * 63 + 63] = (info[h.side]['p'][n] * FLIP).ravel()
                v[i, 126 + e * 3:129 + e * 3] = info[h.side]['elbow'][n] * FLIP
                v[i, 126 + w * 3:129 + w * 3] = info[h.side]['p'][n][0] * FLIP
            # What is still not right.
            rows = [n for r, n in h.index.items() if r[0] == c]
            if rows:
                i = {k: x[rows] for k, x in info[h.side].items()}
                lines.append('%-14s %d body %.3f arm %.3f hands %.3f fold %4.0f %4.0f aside %4.0f %4.0f twist %4.0f %4.0f moved %.2f %.2f turned %3.0f %s' % (
                    name, h.side, i['body'].max(), i['arm'].max(), i['hit'].max(), i['fold'].min(), i['fold'].max(), i['aside'].min(), i['aside'].max(),
                    i['twist'].min(), i['twist'].max(), np.linalg.norm(i['moved'][:, :2], axis=1).max(), np.abs(i['moved'][:, 2]).max(),
                    np.percentile(i['turned'], 80), ' '.join(info['rules'].get((c, h.side), []))))
    return [k[0] for k in clips], clips, lines


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    only = next((a[7:].split(',') for a in sys.argv if a.startswith('--only=')), None)
    clips = moves.prepare(load(args[0]))
    order = [c[0] for c in clips]
    todo = [c for c in clips if not only or c[0] in only or c[0][2:] in only]
    parts = meshes(args[1])
    hem = parts['playera'][0][:, 1].min() + .1
    boxes = distances([parts['head']]), distances([parts['playera'], parts['sudadera']], hem)
    # Long clips first, so that all the processes end together.
    todo.sort(key=lambda c: -len(c[4]) * sum(c[3][0]))
    count = min(len(todo), max(1, mp.cpu_count() - 2), 6)
    done, lines = {}, []
    with mp.Pool(count) as pool:
        for names, some, text in pool.imap_unordered(work, [(todo[k::count * 2], boxes) for k in range(count * 2) if todo[k::count * 2]], 1):
            done.update(zip(names, some))
            lines += text
    out = [struct.pack('<ii', MAGIC, len(done))]
    for name in order:
        if name in done:
            _, flags, fps, seen, v = done[name]
            n = name.encode()
            out.append(struct.pack('<h', len(n)) + n + struct.pack('<bhhh', flags, len(v), fps, moves.cover(name, len(v))))
            for (a, b), row in zip(seen, v):
                out.append(bytes((a, b)) + np.clip(np.round(row * 4096), -32768, 32767).astype('<i2').tobytes())
    with open(args[2], 'wb') as f:
        f.write(b''.join(out))
    print('\n'.join(sorted(lines)))


if __name__ == '__main__':
    main()
