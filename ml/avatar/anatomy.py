"""The body of the signer: a real woman and a real man with the same mesh, and what a face can do.

Source: Human Base Meshes, Blender Studio, CC0. Both bodies have the same faces, so a man is a morph of the
woman, vertex by vertex. Nothing about the figures is invented here.

Places are in meters, with zero at the height of the eyes, X to the left of the signer and -Y to the front.
"""
import math

import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree
from mathutils.kdtree import KDTree

SCALE = 3.0                              # units of the app in a meter: the shoulders are 1 apart
EYES = {'female': 1.53444, 'male': 1.57371}
ORIGIN = np.array([0, -.0083, -.713 / 3])        # middle of the shoulders
PIVOT = np.array([0, -.0250, -.0394])            # joint of the skull and the neck
PIVOT_UP = float((PIVOT - ORIGIN)[2] * SCALE)
EYE = np.array([.0329, -.1215, 0])
EYE_R = .01224
SKULL = np.array([0, -.040, .011])               # from here hair is measured
JAW = np.array([0, -.035, -.015])                # where the jaw turns
CORNER = .0245                                   # half of the mouth


def smooth(a, b, x):
    t = np.clip((np.asarray(x, float) - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def bell(x, middle, width):
    return np.exp(-((x - middle) / width) ** 2 / 2)


def local(v):
    """From meters to the units of the head, with the pivot at the origin."""
    return (np.asarray(v, float) - PIVOT) * SCALE


def to_body(v):
    """From meters to the units of the body, with the shoulders at the origin."""
    return (np.asarray(v, float) - ORIGIN) * SCALE


def coords(me):
    a = np.empty(len(me.vertices) * 3)
    me.vertices.foreach_get('co', a)
    return a.reshape(-1, 3)


def mouth_line(x):
    """Height where the lips touch."""
    return np.interp(np.abs(x), [0, .012, .018, .021, .0245, .030], [-.0676, -.0676, -.0682, -.0689, -.0694, -.0700])


class Body:
    """Both figures, whole."""

    def __init__(self, blend):
        names = {k: 'GEO-body_%s_realistic' % k for k in EYES}
        with bpy.data.libraries.load(blend) as (src, dst):
            dst.objects = list(names.values())
        got = {}
        for k, n in names.items():
            o = bpy.data.objects[n]
            o.parent = None
            o.matrix_world.identity()
            bpy.context.scene.collection.objects.link(o)
            o.modifiers[0].levels = 1
            me = bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get()))
            a = coords(me)
            a[:, 2] -= EYES[k]
            got[k] = a, [tuple(p.vertices) for p in me.polygons]
            bpy.data.objects.remove(o)
        self.woman, self.faces = got['female']
        self.man, _ = got['male']
        # The trunk without arms, to dress it and to know how clothes change.
        z = self.woman[:, 2]
        self.trunk = np.nonzero((z < -.095) & (z > -.80) & (np.abs(self.woman[:, 0]) < .24))[0]
        self.tree = KDTree(len(self.trunk))
        for i, v in enumerate(self.trunk):
            self.tree.insert(to_body(self.woman[v]), i)
        self.tree.balance()
        self.change = (self.man - self.woman)[self.trunk] * SCALE
        self.hang = {k: self.drape(to_body(a)) for k, a in (('woman', self.woman), ('man', self.man))}

    # Loose clothes: distance from the axis of the trunk for every height and direction.
    HEIGHTS = np.arange(.06, -1.52, -.02)
    TURNS = np.linspace(-math.pi, math.pi, 72, False)
    AXIS = -.045

    def drape(self, p):
        """Cloth goes straight from one high place to the next, and falls from the widest one."""
        out = []
        arm = np.abs(p[:, 0]) > np.interp(p[:, 2], [-1.6, -.75, -.25, .1], [.62, .47, .47, .50])
        p = p[~arm]
        way = np.column_stack([np.sin(self.TURNS), -np.cos(self.TURNS)])
        for z in self.HEIGHTS:
            s = p[np.abs(p[:, 2] - z) < .022][:, :2] - [0, self.AXIS]
            # The smallest straight wrap around the slice: for each direction, the closest of its tangents.
            far = (s @ way.T).max(axis=0)
            c = way @ way.T
            out.append(np.where(c > .02, far[None] / np.maximum(c, .02), 9).min(axis=1))
        out = np.array(out)
        for i in range(1, len(out)):
            out[i] = np.maximum(out[i], out[i - 1] - .0030)
        for _ in range(4):
            out = (np.roll(out, 1, 1) + 2 * out + np.roll(out, -1, 1)) / 4
            q = np.pad(out, ((1, 1), (0, 0)), mode='edge')
            out = (q[:-2] + 2 * q[1:-1] + q[2:]) / 4
        return out

    def hanging(self, p, who):
        """Distance from the axis to the cloth in the direction of each point, and that direction."""
        d = p[:, :2] - [0, self.AXIS]
        r = np.maximum(np.linalg.norm(d, axis=1), 1e-6)
        i = np.clip((self.HEIGHTS[0] - p[:, 2]) / .02, 0, len(self.HEIGHTS) - 1.001)
        j = (np.arctan2(d[:, 0], -d[:, 1]) + math.pi) / (2 * math.pi) * 72 % 72
        i0, j0 = i.astype(int), j.astype(int)
        a, b, h = i - i0, j - j0, self.hang[who]
        j1 = (j0 + 1) % 72
        j0 %= 72
        v = (h[i0, j0] * (1 - b) + h[i0, j1] * b) * (1 - a) + (h[i0 + 1, j0] * (1 - b) + h[i0 + 1, j1] * b) * a
        return v, r, d / r[:, None]

    @staticmethod
    def loose(p):
        """Where the cloth hangs. Above, it rests on the shoulders."""
        return smooth(.03, -.20, p[:, 2]) * smooth(.52, .40, np.abs(p[:, 0]))

    def to_man(self, p, around=24):
        """How much every point near the body of the woman moves on the one of the man. In units."""
        out = np.zeros_like(p)
        for i, v in enumerate(p):
            near = self.tree.find_n(v, around)
            d = np.array([q[2] for q in near])
            w = 1 / (d - d.min() + .03) ** 2
            out[i] = (self.change[[q[1] for q in near]] * w[:, None]).sum(axis=0) / w.sum()
        a, _, way = self.hanging(p, 'woman')
        b = self.hanging(p, 'man')[0]
        w = self.loose(p)[:, None]
        return out * (1 - w) + np.column_stack([way * (b - a)[:, None], np.zeros(len(p))]) * w

    def piece(self, use, man=False):
        """The faces whose vertices are all in use, as (positions, faces, indices of the vertices)."""
        index = -np.ones(len(use), int)
        faces = [f for f in self.faces if all(use[i] for i in f)]
        kept = np.unique(np.array(faces).ravel())
        index[kept] = np.arange(len(kept))
        return (self.man if man else self.woman)[kept], [tuple(int(index[i]) for i in f) for f in faces], kept


def folds(p):
    """Height of the folds of a loose cloth on the trunk. In units."""
    x, y, z = p.T
    side, turn = np.abs(x), np.arctan2(x, -y)
    # From the armpits to the middle.
    s = np.sin((z * .85 + side * 1.35) * 24 + 1.4 * np.sin(x * 6 + 1))
    out = s * smooth(.10, .24, side) * smooth(.46, .38, side) * bell(z, -.28, .14) * .8
    # Around the waist, where the cloth rests.
    w = np.sin(z * 34 + 1.7 * np.sin(turn * 2 + .6) + .9 * np.sin(turn * 5))
    out += w * bell(z, -.72, .17) * (.55 + .45 * np.sin(turn * 3 + 1))
    # Long ones that hang down.
    out += .55 * np.sin(turn * 11 + 1.2 * np.sin(z * 5)) * smooth(-.42, -.75, z)
    return out


class Face:
    """The head, and its gestures. Every gesture is the list of places of its vertices, in units."""

    def __init__(self, body):
        a = body.woman
        use = (a[:, 2] > -.205) & (np.abs(a[:, 0]) < .098)
        self.raw, self.faces, kept = body.piece(use)
        self.man = body.man[kept]
        me = bpy.data.meshes.new('head')
        me.from_pydata([tuple(v) for v in local(self.raw)], [], self.faces)
        me.update()
        self.mesh = me
        n = np.empty(len(me.vertices) * 3)
        me.vertex_normals.foreach_get('vector', n)
        self.nor = n.reshape(-1, 3)
        self.tree = self.solid(self.raw)
        self.man_tree = self.solid(self.man)
        # Hair goes over a skull without ears.
        bare = self.raw.copy()
        ear = (bare[:, 1] > -.072) & (bare[:, 1] < .004) & (bare[:, 2] > -.058) & (bare[:, 2] < .012)
        bare[ear, 0] = np.clip(bare[ear, 0], -.0745, .0745)
        self.skull = self.solid(bare)
        self.is_ear = ear & (np.abs(self.raw[:, 0]) > .0745)
        self.lower = self.find_lower()
        self.inside = self.find_inside()

    def solid(self, raw):
        return BVHTree.FromPolygons([Vector(v) for v in local(raw)], self.faces)

    def find_lower(self):
        """The side of the lower lip, also inside the mouth. The lips touch, but their normals disagree."""
        line = mouth_line(self.raw[:, 0])
        z = self.raw[:, 2]
        return (z < line - .0014) | ((z < line + .0014) & (self.nor[:, 2] > 0))

    def find_inside(self):
        """Vertices of the mouth that nobody can see from outside."""
        a = self.raw
        near = (np.abs(a[:, 0]) < .036) & (a[:, 2] < -.045) & (a[:, 2] > -.100) & (a[:, 1] < -.052)
        out = np.zeros(len(a), bool)
        p = local(a)
        for i in np.nonzero(near)[0]:
            seen = False
            for x in np.linspace(-.9, .9, 7):
                for z in np.linspace(-.9, .9, 7):
                    d = Vector((x, -1, z)).normalized()
                    if self.tree.ray_cast(Vector(p[i]) + Vector(self.nor[i]) * .0016 + d * .0008, d)[0] is None:
                        seen = True
                        break
                if seen:
                    break
            out[i] = not seen
        assert 100 < out.sum() < 3000, 'the mouth was not found: %d' % out.sum()
        return out

    def rims(self, raw, side):
        """Angles of the edges of the lids over the eyeball, as functions of the angle across it."""
        d = raw - EYE * [side, 1, 1]
        r = np.linalg.norm(d, axis=1)
        across = np.arctan2(d[:, 0] * side, -d[:, 1])
        up = np.arcsin(np.clip(d[:, 2] / np.maximum(r, 1e-9), -1, 1))
        rim = (r < EYE_R * 1.10) & (d[:, 1] < -.0005)
        grid = np.linspace(-1.35, 1.35, 28)

        def edge(which, pick):
            v = [pick(up[which][np.abs(across[which] - g) < .11]) if np.any(np.abs(across[which] - g) < .11) else np.nan for g in grid]
            v = np.array(v)
            ok = ~np.isnan(v)
            v = np.interp(grid, grid[ok], v[ok])
            return np.convolve(np.pad(v, 1, mode='edge'), [.25, .5, .25], 'valid')
        hi, lo = edge(rim & (up > .01), np.min), edge(rim & (up < -.01), np.max)
        return r, across, up, (lambda x: np.interp(x, grid, hi)), (lambda x: np.interp(x, grid, lo))

    # Gestures. The amounts are for the strongest version, the app decides how much to use.

    def blink(self):
        """Upper lids slide over the eyeball until they meet the lower ones."""
        out = self.raw.copy()
        for side in (1, -1):
            c = EYE * [side, 1, 1]
            r, across, up, top, bottom = self.rims(self.raw, side)
            near = (r < .030) & (self.raw[:, 1] < EYE[1] + .003)
            hi, lo = top(across), bottom(across)
            meet = lo + (hi - lo) * .14
            wide = 1 - smooth(1.20, 1.55, np.abs(across))
            above = near & (up > (hi + lo) / 2)
            target = np.where(above, up - (hi - meet) * (1 - smooth(0, .80, up - hi)) * wide, up)
            below = near & ~above
            target = np.where(below, up + (meet - lo) * (1 - smooth(0, .45, lo - up)) * wide, target)
            # The skin turns around the eyeball. Farther from it, it only slides.
            use = near & (np.abs(target - up) > 1e-5)
            radius = np.maximum(r, EYE_R * 1.03)
            flat = np.cos(target) * radius
            moved = c + np.column_stack([np.sin(across) * flat * side, -np.cos(across) * flat, np.sin(target) * radius])
            keep = smooth(.030, .021, r)[:, None]
            out[use] = (self.raw + (moved - self.raw) * keep)[use]
        return local(out)

    def smile(self):
        a = self.raw
        out = a.copy()
        for side in (1, -1):
            w = np.exp(-np.sum((a - [CORNER * side, -.140, -.069]) ** 2, axis=1) / (2 * .0125 ** 2))
            out += w[:, None] * [.0040 * side, .0022, .0050]
            w = np.exp(-np.sum((a - [.038 * side, -.128, -.040]) ** 2, axis=1) / (2 * .0140 ** 2))
            out += w[:, None] * [.0010 * side, -.0026, .0030]
            w = np.exp(-np.sum((a - [.033 * side, -.133, -.017]) ** 2, axis=1) / (2 * .0065 ** 2))
            out += w[:, None] * [0, 0, .0013]
        return local(out)

    def slide(self, dz):
        """Moves the skin of the forehead up or down without leaving the skull."""
        out = self.raw.copy()
        for i in np.nonzero(np.abs(dz) > 1e-5)[0]:
            x, y, z = self.raw[i]
            here, there = self.front(x, z)[1], self.front(x, z + dz[i])[1]
            out[i] += (0, np.clip((there - here) / SCALE, -.004, .004), dz[i])
        return out

    def bump(self, x, z, sx, sz):
        a = self.raw
        return bell(a[:, 0], x, sx) * bell(a[:, 2], z, sz) * smooth(-.080, -.105, a[:, 1])

    def brows_up(self):
        a, dz = self.raw, np.zeros(len(self.raw))
        for side in (1, -1):
            dz = np.maximum(dz, .0080 * self.bump(.030 * side, .026, .019, .0125))
            # The upper lids follow a little and the eyes look open.
            r = np.linalg.norm(a - EYE * [side, 1, 1], axis=1)
            dz = np.maximum(dz, .0016 * smooth(.024, EYE_R * 1.05, r) * smooth(.0020, .0060, a[:, 2]))
        return local(self.slide(np.where(dz > 1e-4, dz, 0)))

    def frown(self):
        a, dz = self.raw, np.zeros(len(self.raw))
        for side in (1, -1):
            dz -= .0052 * self.bump(.014 * side, .021, .0095, .0085)
        out = self.slide(np.where(dz < -1e-4, np.maximum(dz, -.0055), 0))
        for side in (1, -1):
            out[:, 0] -= .0030 * side * self.bump(.016 * side, .020, .0085, .0095)
            # The skin gathers over the nose and leaves a fold at each side.
            out[:, 1] -= .0017 * self.bump(.0068 * side, .017, .0034, .0085)
        out[:, 1] += .0016 * self.bump(0, .019, .0024, .0085)
        return local(out)

    @staticmethod
    def turned(p, angle):
        """Places after the jaw opens."""
        y, z = p[:, 1] - JAW[1], p[:, 2] - JAW[2]
        c, s = math.cos(angle), math.sin(angle)
        return np.column_stack([p[:, 0], JAW[1] + y * c - z * s, JAW[2] + z * c + y * s])

    OPEN = math.radians(9.5)

    def open(self):
        """The jaw turns around its joints, in front of the ears."""
        a, x = self.raw, np.abs(self.raw[:, 0])
        under = np.maximum(mouth_line(a[:, 0]) - a[:, 2], 0)
        wide = smooth(.001, .030, under)
        limit = CORNER + .042 * wide
        w = self.lower * (1 - smooth(.30, 1.0, x / limit))
        # Neither the neck nor the back of the jaw follows.
        w = w * smooth(-.030, -.080, a[:, 1]) * smooth(-.160, -.116, a[:, 2])
        out = a + (self.turned(a, self.OPEN) - a) * w[:, None]
        lip = (1 - smooth(.004, .023, x)) * smooth(-.046, -.060, a[:, 2]) * smooth(-.130, -.143, a[:, 1]) * ~self.lower
        out[:, 2] += lip * .0022
        return local(out)

    def puff(self):
        a, out = self.raw, self.raw.copy()
        for side in (1, -1):
            d = a - [.043 * side, -.116, -.061]
            w = np.exp(-(d[:, 0] / .015) ** 2 / 2 - (d[:, 1] / .021) ** 2 / 2 - (d[:, 2] / .0155) ** 2 / 2)
            way = np.array([.80 * side, -.60, 0.0])
            # The inside of the mouth looks the other way and stays.
            out += (w * (self.nor @ way > -.1) * .0125)[:, None] * way
            corner = np.exp(-np.sum((a - [.023 * side, -.141, -.069]) ** 2, axis=1) / (2 * .0070 ** 2))
            out += corner[:, None] * [-.0026 * side, -.0012, 0]
        return local(out)

    def corners_down(self):
        a, out = self.raw, self.raw.copy()
        for side in (1, -1):
            w = np.exp(-np.sum((a - [.0240 * side, -.140, -.070]) ** 2, axis=1) / (2 * .0085 ** 2))
            out += w[:, None] * [.0012 * side, .0006, -.0052]
        w = (1 - smooth(.003, .018, np.abs(a[:, 0]))) * bell(a[:, 2], -.071, .0070)
        out[:, 2] += w * smooth(-.125, -.140, a[:, 1]) * .0016
        return local(out)

    def rounded(self):
        """Lips of a vowel: the corners come together and forward."""
        a, out, x = self.raw, self.raw.copy(), np.abs(self.raw[:, 0])
        near = smooth(-.108, -.138, a[:, 1]) * smooth(-.104, -.082, a[:, 2]) * smooth(-.036, -.060, a[:, 2])
        w = near * (1 - smooth(.020, .052, x))
        out[:, 0] -= a[:, 0] * w * .38
        out[:, 1] -= w * (.0042 + .0036 * smooth(.008, .024, x))
        out[:, 2] += w * (1 - smooth(.002, .021, x)) * np.where(self.lower, -.0036, .0020)
        return local(out)

    # Masks

    def masks(self):
        """x: where the blood is close to the skin. y: lips up to .45, and the edge of the lids over .5."""
        a = self.raw
        warm = np.zeros(len(a))
        for c, s, k in (((.040, -.122, -.036), .0165, .8), ((0, -.165, -.032), .0115, .75), ((.086, -.034, -.022), .022, .5),
                        ((0, -.140, -.100), .013, .3)):
            for side in (1, -1):
                warm = np.maximum(warm, k * np.exp(-np.sum((a - [c[0] * side, c[1], c[2]]) ** 2, axis=1) / (2 * s * s)))
        x = np.clip(np.abs(a[:, 0]) / .0250, 0, 1)
        line = mouth_line(a[:, 0])
        # The upper lip has two peaks with a valley between them.
        top = line + .0089 * (1 - x ** 2.2) ** .85 - .0016 * bell(a[:, 0], 0, .0032)
        low = line - .0112 * (1 - x ** 2.6) ** .85
        lips = smooth(top + .0007, top - .0009, a[:, 2]) * smooth(low - .0008, low + .0012, a[:, 2]) * (a[:, 1] < -.128) * (np.abs(a[:, 0]) < .0255)
        lash = np.zeros(len(a))
        for side in (1, -1):
            r, across, up, hi, _ = self.rims(self.raw, side)
            edge = (np.abs(across) < 1.35) & (r < EYE_R * 1.22) & (self.raw[:, 1] < EYE[1])
            lash = np.maximum(lash, edge * smooth(.16, .03, np.abs(up - hi(across))) * .55)
        mask = np.column_stack([warm, np.where(lash > .05, .5 + .5 * lash, .45 * lips)])
        # Both at once mean the inside of the mouth.
        mask[self.inside] = 1
        return mask

    def neck(self):
        """How much each vertex belongs to the body and not to the head."""
        y, z = self.raw[:, 1], self.raw[:, 2]
        f = np.clip((y + .090) / .120, 0, 1)
        low, high = -.180 + .060 * f, -.120 + .072 * f
        w = 1 - smooth(low, high, z)
        # The chin is never part of the neck.
        return w * (1 - smooth(-.098, -.108, y) * smooth(-.128, -.120, z))

    # Finding places

    def _hit(self, tree, c, d):
        p = tree.ray_cast(c + d * 1.2, -d)[0]
        return p if p is not None else c + d * .3

    def toward(self, d, lift):
        """Point of the skull in this direction from its middle."""
        c = Vector(local(SKULL))
        return self._hit(self.skull, c, d) + d * lift

    def on(self, azimuth, elevation, lift=0.0):
        """Azimuth 0 is the face, 90 the left ear."""
        a, e = math.radians(azimuth), math.radians(elevation)
        return self.toward(Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e))), lift)

    def front(self, x, z, lift=0.0, tree=None):
        p = Vector(local((x, -.5, z)))
        hit = (tree or self.tree).ray_cast(p, Vector((0, 1, 0)))
        return hit[0] + Vector((0, -lift, 0)) if hit[0] is not None else p
