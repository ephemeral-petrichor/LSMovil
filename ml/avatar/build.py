"""Builds the 3D signer: head, eyes, brows, hair, clothes and hands.

    python ml/avatar/build.py HUMAN_BASE_MESHES.blend WEBXR_GENERIC_HAND_DIR OUT_DIR [--only cuerpo|peinados|manos]

The three files do not depend on each other, so they can be built at the same time.

Runs with the `bpy` module (pip install bpy). Sources, both free to reuse:
  - Human Base Meshes, Blender Studio, CC0: a real woman and a real man, for the head and the trunk.
  - WebXR generic hand, MIT, copyright Amazon: the hands with their weights.

Units are the ones of poses.bin: the shoulders are 1 apart and their middle is the origin.
One unit is a third of a meter.
Blender works with X right, -Y toward the viewer, Z up. The app uses X, Z, -Y.
"""
import math
import os
import pickle
import random
import struct
import subprocess
import sys

import bpy
import bmesh
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree
from mathutils.kdtree import KDTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import detail
from anatomy import Body, Face, EYE, EYE_R, PIVOT_UP, SCALE, SKULL, folds, local, smooth, to_body

MAGIC = 0x4C534D34                       # LSM4
BODY = None                              # both figures, see anatomy.py


# Mesh helpers

def new_object(name, verts, faces):
    m = bpy.data.meshes.new(name)
    m.from_pydata([tuple(v) for v in verts], [], faces)
    m.validate()
    o = bpy.data.objects.new(name, m)
    bpy.context.scene.collection.objects.link(o)
    return o


def apply(o, kind, **options):
    m = o.modifiers.new('m', kind)
    for k, v in options.items():
        setattr(m, k, v)
    dg = bpy.context.evaluated_depsgraph_get()
    mesh = bpy.data.meshes.new_from_object(o.evaluated_get(dg))
    o.modifiers.clear()
    o.data = mesh
    return o


def join(objects, name):
    verts, faces = [], []
    for o in objects:
        base = len(verts)
        verts += [o.matrix_world @ v.co for v in o.data.vertices]
        faces += [[base + i for i in p.vertices] for p in o.data.polygons]
        bpy.data.objects.remove(o)
    o = new_object(name, verts, faces)
    bm = bmesh.new()
    bm.from_mesh(o.data)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(o.data)
    bm.free()
    return o


def tris(o):
    return sum(len(p.vertices) - 2 for p in o.data.polygons)


def clay(o, voxel, rounds, target):
    """Melts parts into a single soft volume, then keeps it light."""
    apply(o, 'REMESH', mode='VOXEL', voxel_size=voxel)
    apply(o, 'SMOOTH', factor=0.5, iterations=rounds)
    if tris(o) > target:
        apply(o, 'DECIMATE', ratio=target / tris(o))
    return o


def coords(o):
    a = np.empty(len(o.data.vertices) * 3)
    o.data.vertices.foreach_get('co', a)
    return a.reshape(-1, 3)


def set_coords(o, a):
    o.data.vertices.foreach_set('co', np.asarray(a, float).ravel())
    o.data.update()


# For every tube made since it was emptied: center, direction, axes, size and flatness of its rings.
COMBED = []
CROWN = 0                                # the hair under the locks


class Comb:
    """Knows which lock each point belongs to, where it goes and the place around it."""

    def __init__(self):
        rows, owner = [], []
        for k, rings in enumerate(COMBED):
            for a, b in zip(rings, rings[1:]):
                n = max(1, math.ceil((b[0] - a[0]).length / .02))
                for i in range(n):
                    f = i / n
                    rows.append([*a[0].lerp(b[0], f), *a[1].lerp(b[1], f), *a[2].lerp(b[2], f), *a[3].lerp(b[3], f),
                                 a[4] + (b[4] - a[4]) * f, a[5]])
                    owner.append(k + 1)
        self.rows, self.owner = np.array(rows, 'f4'), np.array(owner)
        self.of = {k: np.nonzero(self.owner == k)[0] for k in set(owner)}
        self.center = np.array(local(SKULL))

    def far(self, pos, rows):
        """Distance to the surface of every sample, less than zero inside."""
        q = pos[:, None].astype('f4') - rows[None, :, :3]
        d, s, o = (np.einsum('ijk,jk->ij', q, rows[:, i:i + 3]) for i in (3, 6, 9))
        r, flat = rows[:, 12], rows[:, 13]
        return (np.hypot(s / r, o / (r * flat)) - 1) * r * flat + .5 * np.abs(d)

    def owners(self, pos):
        out = np.empty(len(pos), int)
        for i in range(0, len(pos), 600):
            e = self.far(pos[i:i + 600], self.rows)
            k = e.argmin(axis=1)
            out[i:i + 600] = np.where(e[np.arange(len(k)), k] < .014, self.owner[k], CROWN)
        return out

    def at(self, pos, lock):
        """Direction, and place around the lock from 0 to 1 and back, for points of one lock."""
        if lock == CROWN:
            d = pos - self.center
            d /= np.linalg.norm(d, axis=1, keepdims=True)
            down = d * d[:, 2:] - [0, 0, 1]
            turn = np.arctan2(d[:, 0], -d[:, 1]) / math.radians(24)
            return down / np.maximum(np.linalg.norm(down, axis=1, keepdims=True), 1e-6), np.abs(turn % 2 - 1)
        rows = self.rows[self.of[lock]]
        r = rows[self.far(pos, rows).argmin(axis=1)]
        q = pos - r[:, :3]
        s, o = (q * r[:, 6:9]).sum(axis=1), (q * r[:, 9:12]).sum(axis=1) / r[:, 13]
        return r[:, 3:6], np.abs(np.arctan2(o, s)) / math.pi

    def all(self, pos, owner):
        flow, around = np.zeros((len(pos), 3)), np.zeros(len(pos))
        for k in set(owner):
            on = owner == k
            flow[on], around[on] = self.at(pos[on], k)
        return flow, around


def part_locks(p, comb):
    """Separates the vertices between two locks, so that no hair crosses from one to the other."""
    owner = comb.owners(p.pos)
    three = owner[p.tri]
    mine = np.where(three[:, 1] == three[:, 2], three[:, 1], three[:, 0])
    new, src, own = {}, [], []
    tri = np.empty_like(p.tri)
    for i, (t, k) in enumerate(zip(p.tri, mine)):
        for c in range(3):
            key = (int(t[c]), int(k))
            if key not in new:
                new[key] = len(src)
                src.append(key[0])
                own.append(key[1])
            tri[i, c] = new[key]
    src = np.array(src)
    p.tri, p.weld = tri, src
    for name in ('pos', 'nor', 'mask', 'bones', 'weights', 'ao'):
        setattr(p, name, getattr(p, name)[src])
    p.morphs = [m[src] for m in p.morphs]
    p.flow, p.extra = comb.all(p.pos, np.array(own))


def tube(points, radii, sides=8, flat=1.0, up=Vector((0, 0, 1))):
    """A closed tube through the points. `flat` squeezes it along the outward direction, which can change."""
    points = [Vector(p) for p in points]
    verts, faces, rings = [], [], []
    n = len(points)
    for i, p in enumerate(points):
        d = (points[min(i + 1, n - 1)] - points[max(i - 1, 0)]).normalized()
        side = d.cross(up[i] if isinstance(up, list) else up)
        if side.length < 1e-3:
            side = d.cross(Vector((0, 1, 0)))
        side.normalize()
        out = side.cross(d).normalized()
        rings.append((p, d, side, out, radii[i], flat))
        for k in range(sides):
            a = 2 * math.pi * k / sides
            verts.append(p + side * math.cos(a) * radii[i] + out * math.sin(a) * radii[i] * flat)
    for i in range(n - 1):
        for k in range(sides):
            a, b = i * sides + k, i * sides + (k + 1) % sides
            faces.append((a, b, b + sides, a + sides))
    COMBED.append(rings)
    verts += [points[0], points[-1]]
    for k in range(sides):
        faces.append((n * sides, (k + 1) % sides, k))
        faces.append((n * sides + 1, (n - 1) * sides + k, (n - 1) * sides + (k + 1) % sides))
    return new_object('tube', verts, faces)


def ball(center, radius, scale=(1, 1, 1), seg=20):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=seg, v_segments=seg // 2 + 2, radius=radius)
    m = bpy.data.meshes.new('ball')
    bm.to_mesh(m)
    o = bpy.data.objects.new('ball', m)
    bpy.context.scene.collection.objects.link(o)
    set_coords(o, coords(o) * np.array(scale) + np.array(center))
    return o


def torus(center, big, small, squash=(1, 1, 1), tilt=0.0, seg=48):
    pts = []
    rot = Matrix.Rotation(tilt, 3, 'X')
    for i in range(seg):
        a = 2 * math.pi * i / seg
        pts.append(rot @ Vector((math.cos(a) * big * squash[0], math.sin(a) * big * squash[1], 0)) + Vector(center))
    verts, faces = [], []
    for i in range(seg):
        d = (pts[(i + 1) % seg] - pts[i - 1]).normalized()
        out = (pts[i] - Vector(center)).normalized()
        up = d.cross(out)
        for k in range(12):
            t = 2 * math.pi * k / 12
            verts.append(pts[i] + out * math.cos(t) * small + up * math.sin(t) * small * squash[2])
    for i in range(seg):
        for k in range(12):
            faces.append((i * 12 + k, i * 12 + (k + 1) % 12, ((i + 1) % seg) * 12 + (k + 1) % 12, ((i + 1) % seg) * 12 + k))
    return new_object('torus', verts, faces)


# Exported parts

class Part:
    """Arrays ready for the app. Masks: x and y depend on the material, see Avatar.java."""

    def __init__(self, name, o, mask=None, bones=None, weights=None, morphs=None):
        me = o.data
        me.calc_loop_triangles()
        self.name = name
        self.pos = coords(o)
        n = np.empty(len(me.vertices) * 3)
        me.vertex_normals.foreach_get('vector', n)
        self.nor = n.reshape(-1, 3)
        t = np.empty(len(me.loop_triangles) * 3, int)
        me.loop_triangles.foreach_get('vertices', t)
        self.tri = t.reshape(-1, 3)
        self.mask = np.zeros((len(self.pos), 2)) if mask is None else mask
        self.bones = np.zeros((len(self.pos), 4), int) if bones is None else bones
        self.weights = np.tile([1.0, 0, 0, 0], (len(self.pos), 1)) if weights is None else weights
        self.morphs = morphs or []
        self.ao = np.ones(len(self.pos))
        # A fourth mask. In hands, the side of the palm.
        self.extra = np.zeros(len(self.pos))
        self.flow = None
        # Vertices with the same number are the same point of the surface.
        self.weld = None

    def add(self, pos, nor, tri, mask, bones, weights, morphs=(), extra=0.0):
        """Puts more geometry in the same part. It is not joined to the rest."""
        n = len(pos)
        self.tri = np.vstack([self.tri, np.asarray(tri) + len(self.pos)])
        self.pos, self.nor = np.vstack([self.pos, pos]), np.vstack([self.nor, nor])
        self.mask, self.bones = np.vstack([self.mask, mask]), np.vstack([self.bones, bones])
        self.weights = np.vstack([self.weights, weights])
        assert len(morphs) == len(self.morphs)
        self.morphs = [np.vstack([a, b]) for a, b in zip(self.morphs, morphs)]
        self.ao, self.extra = np.append(self.ao, np.ones(n)), np.append(self.extra, np.full(n, extra))

    def morph_normals(self, moved):
        a, b, c = (moved[self.tri[:, i]] for i in range(3))
        face = np.cross(b - a, c - a)
        out = np.zeros_like(moved)
        for i in range(3):
            np.add.at(out, self.tri[:, i] if self.weld is None else self.weld[self.tri[:, i]], face)
        if self.weld is not None:
            out = out[self.weld]
        return out / np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-12)


def occlusion(parts, reach=0.55, rays=56, solid=None):
    """How much open sky each vertex sees, among the given parts together."""
    verts, faces = [], []
    for p in (solid or parts):
        base = len(verts)
        verts += [Vector(v) for v in p.pos]
        faces += [tuple(int(base + i) for i in t) for t in p.tri]
    tree = BVHTree.FromPolygons(verts, faces)
    golden = math.pi * (3 - math.sqrt(5))
    local = []
    for i in range(rays):
        z = math.sqrt((i + 0.5) / rays)
        r = math.sqrt(1 - z * z)
        local.append((r * math.cos(golden * i), r * math.sin(golden * i), z))
    for p in parts:
        for i, (v, n) in enumerate(zip(p.pos, p.nor)):
            n = Vector(n)
            q = n.to_track_quat('Z', 'Y')
            start = Vector(v) + n * 0.006
            hit = 0.0
            for d in local:
                dist = tree.ray_cast(start, q @ Vector(d), reach)[3]
                if dist is not None:
                    hit += 1 - 0.7 * dist / reach
            p.ao[i] = 1 - hit / rays


def quats(normals, along=None):
    """Tangent frames the way Filament packs them: quaternions of 4 shorts. Hair says where it goes."""
    size = np.linalg.norm(normals, axis=1, keepdims=True)
    n = np.where(size > 1e-6, normals / np.maximum(size, 1e-9), [[0.0, 0, 1]])
    helper = np.where(np.abs(n[:, 1:2]) < 0.95, [[0.0, 1, 0]], [[1.0, 0, 0]])
    t = np.cross(helper, n)
    if along is not None:
        flat = along - n * (along * n).sum(axis=1, keepdims=True)
        t = np.where(np.linalg.norm(flat, axis=1, keepdims=True) > .05, flat, t)
    t /= np.maximum(np.linalg.norm(t, axis=1, keepdims=True), 1e-9)
    b = np.cross(n, t)
    m = np.stack([t, b, n], axis=2)
    out = np.empty((len(n), 4))
    tr = m[:, 0, 0] + m[:, 1, 1] + m[:, 2, 2]
    for i in range(len(n)):
        a = m[i]
        if tr[i] > 0:
            s = math.sqrt(tr[i] + 1) * 2
            q = ((a[2, 1] - a[1, 2]) / s, (a[0, 2] - a[2, 0]) / s, (a[1, 0] - a[0, 1]) / s, s / 4)
        elif a[0, 0] > a[1, 1] and a[0, 0] > a[2, 2]:
            s = math.sqrt(1 + a[0, 0] - a[1, 1] - a[2, 2]) * 2
            q = (s / 4, (a[0, 1] + a[1, 0]) / s, (a[0, 2] + a[2, 0]) / s, (a[2, 1] - a[1, 2]) / s)
        elif a[1, 1] > a[2, 2]:
            s = math.sqrt(1 + a[1, 1] - a[0, 0] - a[2, 2]) * 2
            q = ((a[0, 1] + a[1, 0]) / s, s / 4, (a[1, 2] + a[2, 1]) / s, (a[0, 2] - a[2, 0]) / s)
        else:
            s = math.sqrt(1 + a[2, 2] - a[0, 0] - a[1, 1]) * 2
            q = ((a[0, 2] + a[2, 0]) / s, (a[1, 2] + a[2, 1]) / s, s / 4, (a[1, 0] - a[0, 1]) / s)
        out[i] = q
    # The sign of w tells Filament the handedness, so it must stay positive and not be zero.
    out[out[:, 3] < 0] *= -1
    out[:, 3] = np.maximum(out[:, 3], 1 / 32767)
    return np.round(out * 32767).astype('<i2')


def to_app(a):
    return np.stack([a[:, 0], a[:, 2], -a[:, 1]], axis=1)


def write(path, parts):
    """Header, then every part: name, counts, then the arrays one after another."""
    with open(path, 'wb') as f:
        f.write(struct.pack('<ii', MAGIC, len(parts)))
        for p in parts:
            name = p.name.encode()
            f.write(struct.pack('<h', len(name)) + name)
            assert len(p.pos) < 65536, p.name
            f.write(struct.pack('<iii', len(p.pos), len(p.tri) * 3, len(p.morphs)))
            f.write(to_app(p.pos).astype('<f4').tobytes())
            f.write(quats(to_app(p.nor), None if p.flow is None else to_app(p.flow)).tobytes())
            extra = np.column_stack([p.mask, p.ao, p.extra])
            f.write(np.round(np.clip(extra, 0, 1) * 255).astype('u1').tobytes())
            f.write(p.bones.astype('u1').tobytes())
            w = np.round(p.weights / p.weights.sum(axis=1, keepdims=True) * 255).astype(int)
            w[:, 0] += 255 - w.sum(axis=1)
            f.write(w.astype('u1').tobytes())
            still = p.morph_normals(p.pos) if p.morphs else None
            for moved in p.morphs:
                # Most of the head does not move, so only the rest is written.
                now = p.morph_normals(moved)
                use = np.nonzero((np.abs(moved - p.pos).max(axis=1) > 1e-5) | ((now * still).sum(axis=1) < .99995))[0]
                # The normals can be finer than the mesh, so only their change is taken from it.
                turned = p.nor + now - still
                turned /= np.maximum(np.linalg.norm(turned, axis=1, keepdims=True), 1e-9)
                f.write(struct.pack('<i', len(use)))
                f.write(use.astype('<u2').tobytes())
                f.write(to_app(moved[use]).astype('<f4').tobytes())
                f.write(quats(to_app(turned[use]), None if p.flow is None else to_app(p.flow[use])).tobytes())
            f.write(p.tri.astype('<u2').tobytes())
    print(os.path.basename(path), os.path.getsize(path) // 1024, 'KB',
          {p.name: (len(p.pos), len(p.tri)) for p in parts})


# Head

class Head(Face):
    def part(self):
        o = bpy.data.objects.new('head', self.mesh)
        bpy.context.scene.collection.objects.link(o)
        n = len(self.raw)
        w = self.neck()
        p = Part('head', o, self.masks(), np.tile([0, 1, 0, 0], (n, 1)), np.column_stack([1 - w, w, np.zeros((n, 2))]),
                 [self.blink(), self.smile(), self.brows_up(), self.frown(), self.open(), self.puff(), self.corners_down(),
                  self.rounded(), local(self.man)])
        self.mouth(p)
        self.lashes(p)
        return p

    def add(self, part, o, mask, extra, moved):
        """Puts an object in the head. `moved` has the places for some of the nine shapes."""
        p = Part('more', o)
        n = len(p.pos)
        part.add(p.pos, p.nor, p.tri, np.tile(mask, (n, 1)), np.tile([0, 1, 0, 0], (n, 1)), np.tile([1.0, 0, 0, 0], (n, 1)),
                 [moved.get(i, p.pos) for i in range(9)], extra)
        bpy.data.objects.remove(o)

    def mouth(self, part):
        """Teeth and tongue. They only show when the mouth opens."""
        change = np.array([0, .0035, -.0033])            # from the mouth of the woman to the one of the man
        widths = [.0043, .0034, .0039, .0036, .0034, .0050, .0050]
        for low in (False, True):
            along, teeth = 0.0, []
            for i, w in enumerate(widths):
                w *= .72 if low and i < 2 else .94
                x = along + w
                along += 2 * w
                for side in (1, -1):
                    # Walk along the arch by its length, not by x.
                    t = x * (1 - 5.5 * x)
                    y = (-.1425 if low else -.1447) + 19 * t * t
                    turn = math.atan(38 * t) * side
                    h = (.0052 if i < 2 else .0056 if i == 2 else .0046) * (.92 if low else 1)
                    z = (-.0700 - h) if low else (-.0692 + h)
                    b = ball((0, 0, 0), 1, (w * 1.02, .0030 if i < 3 else .0046, h), 14)
                    a = coords(b)
                    # Square, with a flat edge.
                    s = np.array([w * 1.02, .0030 if i < 3 else .0046, h])
                    q = np.abs(a / s)
                    a *= ((q ** 2).sum(axis=1) ** .5 / np.maximum((q ** 4).sum(axis=1) ** .25, 1e-9))[:, None]
                    c_, s_ = math.cos(turn), math.sin(turn)
                    a = np.column_stack([a[:, 0] * c_ - a[:, 1] * s_ + t * side, a[:, 0] * s_ + a[:, 1] * c_ + y, a[:, 2] + z])
                    set_coords(b, a)
                    teeth.append(b)
            o = join(teeth, 'teeth')
            raw = coords(o)
            set_coords(o, local(raw))
            self.add(part, o, [0.0, 0.0], 1.0, {8: local(raw + change), **({4: local(self.turned(raw, self.OPEN))} if low else {})})
        o = ball((0, -.112, -.0835), 1, (.0195, .0290, .0085), 26)
        raw = coords(o)
        raw[:, 2] -= .0022 * np.exp(-(raw[:, 0] / .0035) ** 2) * (raw[:, 2] > -.083)
        set_coords(o, local(raw))
        self.add(part, o, [0.0, 0.0], 0.5, {4: local(self.turned(raw, self.OPEN)), 8: local(raw + change)})

    def lashes(self, part):
        """Hairs on the edges of the lids. They go with them in a blink."""
        r = random.Random(5)
        for side in (1, -1):
            c = EYE * [side, 1, 1]
            top, bottom = self.rims(self.raw, side)[3:]
            man_top, man_bottom = self.rims(self.man, side)[3:]
            for low in (False, True):
                count = 30 if low else 58
                for i in range(count):
                    x = -.98 + 2.10 * i / (count - 1) + r.uniform(-.015, .015)
                    wide = 1 - float(smooth(1.20, 1.55, abs(x)))
                    hi, lo = float(top(x)), float(bottom(x))
                    meet = lo + (hi - lo) * .14
                    size = (.0036 if low else .0058 + .0034 * float(smooth(-.7, .8, x))) * r.uniform(.82, 1.1) * (1 - .4 * float(smooth(.95, 1.12, x)))

                    def hair(e, lift, curl, z=0.0, size=size):
                        q = math.cos(e)
                        root = c + np.array([math.sin(x) * q * side, -math.cos(x) * q, math.sin(e)]) * EYE_R * 1.075 + (0, 0, z)
                        out = np.array([math.sin(x * 1.12) * side, -math.cos(x * 1.12), 0])
                        return [root + out * size * (s - .30 * s * s) + np.array([0, 0, 1]) * size * (lift * s + curl * s * s)
                                for s in (0, .3, .65, 1)]
                    if low:
                        shapes = {None: hair(lo, -.55, .15), 0: hair(lo + (meet - lo) * wide, -.55, .15), 8: hair(float(man_bottom(x)), -.55, .15, size=size * .8)}
                    else:
                        shapes = {None: hair(hi, .06, .56), 0: hair(hi - (hi - meet) * wide, -.55, .28), 2: hair(hi, .10, .58, .0014),
                                  8: hair(float(man_top(x)), .0, .36, size=size * .72)}
                    made = {}
                    for k, pts in shapes.items():
                        o = tube([Vector(q) for q in local(np.array(pts))], [.0013, .0012, .0008, .0002], 3, 1, Vector((0, .2, 1)))
                        made[k] = coords(o)
                        if k is None:
                            keep = o
                        else:
                            bpy.data.objects.remove(o)
                    made.pop(None)
                    self.add(part, keep, [0.0, 1.0], 0.0, made)


def eyes():
    parts = []
    for side, name in ((1, 'eye_l'), (-1, 'eye_r')):
        r = EYE_R * SCALE
        o = ball((0, 0, 0), r, seg=48)
        a = coords(o)
        # The cornea is rounder than the rest and comes out.
        front = np.clip(-a[:, 1] / r, 0, 1)
        a *= (1 + 0.045 * smooth(0.86, 0.985, front))[:, None]
        set_coords(o, a)
        parts.append(Part(name, o))
    return parts


def brows(head):
    """Two eyebrows, hair by hair over a thin shade."""
    def middle(t, up, frown, man):
        inner = (1 - t) ** 1.5
        x = .0105 + .0385 * t - .0036 * frown * inner
        z = .0186 + .0072 * float(smooth(-.10, .66, t)) - .0050 * float(smooth(.62, 1.05, t))
        z += up * (.0068 + .0020 * math.sin(math.pi * min(1, t * 1.2)))
        z += frown * (.0022 * t - .0062 * inner)
        # The ones of men are lower and straight.
        z -= man * (.0022 + .0038 * float(smooth(-.10, .66, t)) - .0026 * float(smooth(.62, 1.05, t)))
        return x, z

    def thick(t):
        return (0.72 + 0.5 * math.sin(math.pi * (0.15 + 0.6 * (1 - t)))) * (1 - 0.72 * t ** 3) * (.55 + .45 * float(smooth(0, .22, t)))

    def shape(up=0.0, frown=0.0, man=0.0):
        pieces, tree, wide = [], head.man_tree if man else head.tree, 1 + .28 * man
        for side in (1, -1):
            r = random.Random(11)
            pts, radii = [], []
            for i in range(13):
                x, z = middle(i / 12, up, frown, man)
                pts.append(head.front(x * side, z, -.0012, tree))
                radii.append(.0070 * thick(i / 12) * wide)
            mine = [tube(pts, radii, 10, 0.20, Vector((0, -1, 0)))]
            for i in range(170):
                t = r.uniform(0, .97)
                h = r.uniform(-1, 1) * .0031 * thick(t) * wide
                x, z = middle(t, up, frown, man)
                x2, z2 = middle(min(1, t + .05), up, frown, man)
                along = math.atan2(z2 - z, x2 - x)
                # Near the nose the hairs stand up, and then they lie toward the temple.
                rise = .80 * (1 - t) ** 3 + .24 - .85 * h / (.0031 * wide) * (.35 + .65 * t) + r.uniform(-.16, .16)
                size = (.0088 - .0026 * t) * r.uniform(.8, 1.1)
                a = along + rise
                q = []
                for s in (0, .35, .7, 1):
                    b = a - .55 * rise * s
                    q.append(head.front((x + math.cos(b) * size * s) * side, z + h + math.sin(b) * size * s, -.0006 + .0040 * math.sin(math.pi * min(1, .25 + s * .6)), tree))
                mine.append(tube(q, [.0011, .0013, .0010, .0003], 3, 1, Vector((0, -1, 0))))
            pieces.append(mine)
        counts = [sum(len(o.data.vertices) for o in mine) for mine in pieces]
        return join(pieces[0] + pieces[1], 'brows'), counts

    morphs = []
    for kind in ('up', 'frown', 'man'):
        o, _ = shape(**{kind: 1.0})
        morphs.append(coords(o))
        bpy.data.objects.remove(o)
    o, counts = shape()
    b = np.zeros((len(o.data.vertices), 4), int)
    b[:, 0] = [2] * counts[0] + [3] * counts[1]
    return Part('brows', o, bones=b, morphs=morphs)


# Hair. Every style is a cap plus locks, melted like clay.

def cap(head, hairline, lift, step=6):
    """A shell over the skull that ends at the hairline, an elevation for each azimuth."""
    verts, faces, index = [], [], {}
    cols = 360 // step
    rows = 16
    for inner in (0, 1):
        for i in range(cols):
            az = i * step
            low = hairline(az if az <= 180 else az - 360)
            for j in range(rows + 1):
                e = low + (90 - low) * j / rows
                thick = lift * (0.06 + 0.94 * float(smooth(0, 0.26, j / rows)))
                index[inner, i, j] = len(verts)
                verts.append(head.on(az, min(e, 89.5), thick if not inner else -0.05))
    for i in range(cols):
        k = (i + 1) % cols
        for j in range(rows):
            faces.append((index[0, i, j], index[0, k, j], index[0, k, j + 1], index[0, i, j + 1]))
            faces.append((index[1, i, j + 1], index[1, k, j + 1], index[1, k, j], index[1, i, j]))
        faces.append((index[1, i, 0], index[1, k, 0], index[0, k, 0], index[0, i, 0]))
        faces.append((index[0, i, rows], index[0, k, rows], index[1, k, rows], index[1, i, rows]))
    return new_object('cap', verts, faces)


def hairline(more=0.0):
    """Where hair starts to grow: forehead, temples, in front of the ear, over it and down to the nape."""
    at = [0, 26, 42, 53, 60, 69, 76, 84, 106, 114, 124, 142, 180]
    el = [35, 35, 32, 20, -8, -13, -6, -3, -3, -20, -37, -46, -50]
    return lambda az: float(np.interp(abs(az), at, el)) + more


def lock(head, path, radius, lift, sides=8, flat=0.6, tip=0.15, end=None):
    """A lock that follows (azimuth, elevation) points on the skull. Its lift can change toward the end."""
    pts, rad = [], []
    n = 9
    for i in range(n):
        t = i / (n - 1) * (len(path) - 1)
        k = min(int(t), len(path) - 2)
        f = t - k
        az = path[k][0] + (path[k + 1][0] - path[k][0]) * f
        el = path[k][1] + (path[k + 1][1] - path[k][1]) * f
        s = i / (n - 1)
        pts.append(head.on(az, el, lift if end is None else lift + (end - lift) * s ** 1.6))
        rad.append(radius * (0.55 + 0.45 * math.sin(math.pi * min(1, s * 1.5 + 0.1)) if s < 0.6 else 1 - (1 - tip) * ((s - 0.6) / 0.4) ** 1.5))
    c = Vector(local(SKULL))
    return tube(pts, rad, sides, flat, (pts[4] - c).normalized())


def strand(points, radii, sides=10, flat=0.8):
    """A free lock through points, with a smooth curve between them."""
    p = [Vector(q) for q in points]
    out, rad = [], []
    for i in range(len(p) - 1):
        a, b, c, d = p[max(i - 1, 0)], p[i], p[i + 1], p[min(i + 2, len(p) - 1)]
        for k in range(6):
            t = k / 6
            out.append(0.5 * ((2 * b) + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
            rad.append(radii[i] + (radii[i + 1] - radii[i]) * t)
    out.append(p[-1])
    rad.append(radii[-1])
    return tube(out, rad, sides, flat, Vector((0, -1, 0)))


def way(az, el):
    a, e = math.radians(az), math.radians(el)
    return Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e)))


def combed(h, path, radius, lifts, free=(), flat=.5, tip=.3, root=.5):
    """A lock that lies on the skull through (azimuth, elevation) points, and then hangs through the free ones."""
    c = Vector(local(SKULL))
    dirs = [way(*p) for p in path]
    keys = [(d, l) for d, l in zip(dirs, lifts)]
    pts = []
    for i in range(len(keys) - 1):
        a, b, e, f = (keys[max(0, min(len(keys) - 1, i + k))] for k in (-1, 0, 1, 2))
        for k in range(7):
            t = k / 7
            w = [-.5 * t + t * t - .5 * t ** 3, 1 - 2.5 * t * t + 1.5 * t ** 3, .5 * t + 2 * t * t - 1.5 * t ** 3, -.5 * t * t + .5 * t ** 3]
            d = (a[0] * w[0] + b[0] * w[1] + e[0] * w[2] + f[0] * w[3]).normalized()
            pts.append(h.toward(d, b[1] + (e[1] - b[1]) * t))
    pts.append(h.toward(*keys[-1]))
    if free:
        line_ = [pts[-3], pts[-1], *map(Vector, free)]
        for i in range(1, len(line_) - 1):
            a, b, e, f = line_[i - 1], line_[i], line_[i + 1], line_[min(i + 2, len(line_) - 1)]
            for k in range(1, 9):
                t = k / 8
                pts.append(.5 * ((2 * b) + (e - a) * t + (2 * a - 5 * b + 4 * e - f) * t * t + (3 * b - a - 3 * e + f) * t ** 3))
    n = len(pts)
    ups = []
    for p in pts:
        # Below the head, the outside is the way out of the neck.
        q = p - c
        q.z *= float(smooth(-.45, -.05, p.z))
        ups.append(q.normalized())
    rad = [radius * min(root + (1 - root) * float(smooth(0, .18, i / (n - 1))), tip + (1 - tip) * float(smooth(1, .72, i / (n - 1)))) for i in range(n)]
    return tube(pts, rad, 10, flat, ups)


def hair_short(h, r):
    """Short on the sides, combed to one side on top."""
    o = [cap(h, hairline(8), 0.020)]
    # Sides and back, short and straight down.
    for i in range(44):
        az = 52 + i * 256 / 43
        low = hairline()(az if az <= 180 else az - 360) + r.uniform(-1.5, 1.5)
        o.append(combed(h, [(az, 70), (az, max(50, low + 14)), (az, (max(50, low + 14) + low) / 2), (az, low)], 0.036, [.026, .022, .014, .004], tip=.35))
    # The top goes from the part to the other side, higher in front. No two locks are alike.
    for i in range(26):
        u = i / 25
        phi = 33 + u * 104 + r.uniform(-1.5, 1.5)
        up = (.096 - .050 * u) * r.uniform(.78, 1.12)
        path = []
        for k in (-42, -22, 4, 32, 54 + r.uniform(-7, 5)):
            p, s = math.radians(phi + (4 + 5 * (1 - u)) * math.sin(math.radians(k + 20))), math.radians(k)
            d = Vector((math.sin(s), -math.cos(s) * math.cos(p), math.cos(s) * math.sin(p)))
            path.append((math.degrees(math.atan2(d.x, -d.y)), math.degrees(math.asin(d.z))))
        o.append(combed(h, path, 0.040 + r.uniform(-.006, .006), [.016, up * .8, up, up * .74, .020 + r.uniform(0, .02)], flat=.62, tip=.12))
    # A few in front stand out of the forehead.
    for i in range(7):
        az = -24 + i * 9
        o.append(combed(h, [(az - 22, 62), (az - 8, 48), (az + 8, 38), (az + 20, 33)], 0.040, [.080, .112, .100, .052 + r.uniform(0, .03)], tip=.08))
    return o, 0.0085


def curl(h, c, size, r, turns=1.7, thick=.40):
    """A lock that turns like a spring around a random axis."""
    out = (c - Vector(local(SKULL))).normalized()
    axis = (out.cross(Vector((r.uniform(-1, 1), r.uniform(-1, 1), r.uniform(-1, 1)))) + out * r.uniform(-.3, .8)).normalized()
    u = axis.orthogonal().normalized()
    v = axis.cross(u)
    n, start = 16, r.uniform(0, 6.28)
    pts = [c + (u * math.cos(start + turns * 6.28 * i / (n - 1)) + v * math.sin(start + turns * 6.28 * i / (n - 1))) * size
           + axis * size * 1.5 * (i / (n - 1) - .5) for i in range(n)]
    return tube(pts, [size * thick * (.45 + .55 * math.sin(math.pi * min(1, .12 + i / (n - 1) * .85))) for i in range(n)], 7, 1, axis)


def hair_curly(h, r):
    o = [cap(h, hairline(4), 0.05)]
    for i in range(330):
        az, el = r.uniform(-180, 180), math.degrees(math.asin(r.uniform(-0.45, 1)))
        low = hairline(2)(az)
        if el > low:
            o.append(curl(h, h.on(az, el, 0.062 + r.uniform(-0.03, 0.045)), r.uniform(0.040, 0.056), r))
    return o, 0.0085


def hair_afro(h, r):
    o = [cap(h, hairline(4), 0.08)]
    for i in range(420):
        az, el = r.uniform(-180, 180), math.degrees(math.asin(r.uniform(-0.5, 1)))
        if el > hairline(3)(az):
            o.append(ball(h.on(az, el, 0.135 + r.uniform(-0.02, 0.02)), r.uniform(0.050, 0.070), seg=8))
            o.append(ball(h.on(az, el, 0.10), 0.09, seg=8))
    for i in range(980):
        az, el = r.uniform(-180, 180), math.degrees(math.asin(r.uniform(-0.45, 1)))
        if el > hairline(5)(az):
            o.append(curl(h, h.on(az, el, 0.205 + r.uniform(-0.03, 0.035)), r.uniform(.024, .034), r, 1.4, .46))
    return o, 0.0095


def parted(h, side, u, r):
    """Azimuth and elevation of the start of a lock, along a line from the forehead to the nape."""
    phi = 35 + u * 128
    return (side * 2.5, phi) if phi <= 88 else (side * (180 - 2.5), 180 - phi)


def hair_long(h, r):
    """Middle part, down to the back of the shoulders."""
    o = [cap(h, hairline(8), 0.022)]
    n = 17
    for side in (1, -1):
        for i in range(n):
            u = i / (n - 1)
            start = parted(h, side, u, r)
            az = 62 + 114 * u ** .9
            j = r.uniform(-.012, .012)
            hang = Vector((side * (.285 * math.cos(1.45 * u ** 1.3) + .012), .225 + .130 * math.sin(1.45 * u), -.40))
            mid = [(side * (32 + 102 * u), 39 + 8 * u), (side * (az + 3), 10 + 16 * u), (side * (az + 18 * (1 - u)), -14 + 8 * u)]
            o.append(combed(h, [start, *mid], .050, [.030, .046, .052, .070],
                            [hang + Vector((side * -.010, -.055, .20)), hang, hang + Vector((side * (-.030 + j), .035, -.30 + 2 * j))], flat=.52, tip=.25))
    # The inside, so that nothing can be seen through.
    for i in range(9):
        az = 112 + i * 17
        s = math.sin(math.radians(az))
        o.append(combed(h, [(az, 30), (az, 0), (az, -24)], .062, [.02, .02, .03],
                        [(s * .19, .22 + .05 * abs(math.cos(math.radians(az))), -.38), (s * .18, .29, -.62)], flat=.5, tip=.5))
    return o, 0.0085


def hair_bob(h, r):
    """To the jaw, with a fringe."""
    o = [cap(h, hairline(8), 0.026)]
    for i in range(35):
        az = 60 + i * 240 / 34
        s, b = math.sin(math.radians(az)), -math.cos(math.radians(az))
        low = Vector((s * .285, b * .285 - .035, -.17 + r.uniform(-.010, .010)))
        o.append(combed(h, [(180, 80), (az, 62), (az, 36), (az, 8)], .050, [.030, .046, .056, .076],
                        [low, low + Vector((-s * .045, -b * .04, -.085))], flat=.55, tip=.4))
    for i in range(14):
        az = -50 + i * 100 / 13
        o.append(combed(h, [(az * .3 + 180 * (abs(az) > 200), 86), (az * .75, 66), (az, 42), (az * 1.02, 19 + r.uniform(-1.2, 1.2) - abs(az) * .06)],
                        .047, [.036, .062, .066, .040], flat=.55, tip=.45))
    return o, 0.0085


def hair_braids(h, r):
    """Two braids over the shoulders."""
    o = [cap(h, hairline(8), 0.018)]
    for side in (1, -1):
        for i in range(16):
            u = i / 15
            start = parted(h, side, u * 1.38, r)
            if u * 1.38 * 128 + 35 > 180:
                start = (side * 177, 180 - (35 + u * 1.38 * 128))
            mid = (side * (46 + 106 * u), 30 - 34 * u), (side * (86 + 56 * u), 6 - 24 * u)
            o.append(combed(h, [start, *mid, (side * 118, -20)], .044, [.018, .030, .030, .034], flat=.5, tip=.6))
        a = h.on(side * 118, -22, 0.03)
        path = [a, a + Vector((side * .012, -.015, -.11)), Vector((side * .245, .02, -.235))]
        for x, z in ((.265, .19), (.255, -.06), (.245, -.32)):
            path.append(on_trunk(side * x, z, .085) - Vector((0, -.050, PIVOT_UP)))
        # A real braid: three strands that take turns to cross in front.
        n, turns = 120, 5.2
        rings = [[], [], []]
        sizes = []
        for i in range(n):
            t = i / (n - 1) * (len(path) - 1)
            k = min(int(t), len(path) - 2)
            q = [path[max(k - 1, 0)], path[k], path[k + 1], path[min(k + 2, len(path) - 1)]]
            f = t - k
            p = 0.5 * ((2 * q[1]) + (q[2] - q[0]) * f + (2 * q[0] - 5 * q[1] + 4 * q[2] - q[3]) * f * f
                       + (3 * q[1] - q[0] - 3 * q[2] + q[3]) * f ** 3)
            size = (0.082 - 0.024 * i / n) * (.55 + .45 * float(smooth(0, .06, i / n)))
            sizes.append(size * .60 * (1 - .45 * float(smooth(.955, 1, i / n))))
            pinch = 1 - .75 * float(smooth(.95, 1, i / n))
            for s in range(3):
                w = 2 * math.pi * (turns * i / n + s / 3)
                rings[s].append(p + Vector((math.sin(w) * size * .66 * pinch, math.sin(2 * w) * size * .46 * pinch, 0)))
        for s in range(3):
            o.append(tube(rings[s], sizes, 12, .82, Vector((0, -1, 0))))
        end = path[-1]
        for i in range(3):
            o.append(torus(end + Vector((0, 0, .012 - .013 * i)), .036, .0085, seg=20))
        for i in range(7):
            a = 2 * math.pi * i / 7
            v = Vector((math.cos(a), math.sin(a), 0))
            o.append(strand([end + v * .012, end + v * .034 + Vector((0, 0, -.06)), end + v * (.020 + .016 * (i % 2)) + Vector((0, 0, -.145 - .02 * (i % 3)))],
                            [0.022, 0.024, 0.004], 8))
    return o, 0.0085


def hair_bun(h, r):
    o = [cap(h, hairline(8), 0.018)]
    top = h.on(180, 58, 0.03)
    edge = hairline(.5)
    for i in range(44):
        az = -180 + (i + .5) * 360 / 44
        path = [(az, edge(az) + r.uniform(-.6, .6))]
        # Over the head for the ones in front, around it for the rest.
        a, b = way(*path[0]), way(180, 60)
        for f in (.3, .62, 1):
            d = (a * (1 - f) + b * f + Vector((0, 0, .55 * math.sin(math.pi * f) * float(smooth(120, 40, abs(az)))))).normalized()
            path.append((math.degrees(math.atan2(d.x, -d.y)), math.degrees(math.asin(d.z))))
        o.append(combed(h, path, .042, [.006, .026, .030, .040], flat=.5, tip=.75, root=.7))
    c = top + Vector((0, 0.055, 0.070))
    for i in range(5):
        pts = []
        for k in range(13):
            a = i * 1.25 + k / 12 * 2.4 * math.pi
            e = -0.9 + 1.9 * k / 12
            pts.append(c + Vector((math.cos(a) * math.cos(e), math.sin(a) * math.cos(e), math.sin(e))) * 0.115)
        o.append(tube(pts, [0.052] * 13, 8, 0.8, Vector((0, 0, 1))))
    o.append(ball(c, 0.115))
    return o, 0.0095


def hair_mohawk(h, r):
    # Shaved sides.
    o = [cap(h, hairline(1), 0.0225)]
    for i in range(15):
        t = i / 14
        el = 40 + t * 150
        az, e = (0, el) if el <= 90 else (180, 180 - el)
        for s in (-1, 0, 1):
            p = h.on(az, min(e, 89), 0.0) + Vector((s * 0.045, 0, 0))
            d = (h.on(az, min(e, 89), 0.2) - h.on(az, min(e, 89), 0)).normalized()
            size = 0.23 * (0.55 + 0.45 * math.sin(math.pi * (0.15 + 0.75 * t)))
            o.append(strand([p, p + d * size * 0.6 + Vector((s * 0.012, 0.015, 0)), p + d * size + Vector((s * -0.01, 0.06 + r.uniform(-0.01, 0.02), 0))],
                            [0.055, 0.050, 0.010]))
    return o, 0.0095


HAIR = {'corto': hair_short, 'rizos': hair_curly, 'afro': hair_afro, 'largo': hair_long, 'melena': hair_bob,
        'trenzas': hair_braids, 'chongo': hair_bun, 'cresta': hair_mohawk}


HAIR_TRIS = 22000


def hair(head, name):
    COMBED.clear()
    pieces, voxel = HAIR[name](head, random.Random(7))
    combing = Comb()
    o = clay(join(pieces, 'hair'), voxel, 2, 10 ** 7)

    def normals():
        n = np.empty(len(o.data.vertices) * 3)
        o.data.vertex_normals.foreach_get('vector', n)
        return n.reshape(-1, 3)
    if name not in ('rizos', 'afro'):
        # The comb leaves furrows along every lock.
        a = coords(o)
        _, around = combing.all(a, combing.owners(a))
        set_coords(o, a + normals() * (np.cos(around * math.pi * 6) * .0042)[:, None])
    fine, fine_n = coords(o), normals()
    apply(o, 'DECIMATE', ratio=min(1, HAIR_TRIS / tris(o)))
    a = coords(o)
    # x: darker roots. y: long hair that rests on the body and must not turn with the head.
    c = local(SKULL)
    under = a.copy()
    d = a - c
    size = np.linalg.norm(d, axis=1)
    for i in np.nonzero(d[:, 2] / size > 0.10)[0]:
        n = Vector(d[i] / size[i])
        hit = head.tree.ray_cast(Vector(c) + n * 1.4, -n)[0]
        if hit is not None:
            skull = (hit - Vector(c)).length
            room = skull + 0.045 + 0.10 * float(smooth(0.45, 0.10, d[i, 2] / size[i]))
            if size[i] > room:
                under[i] = c + np.array(n) * (room - 0.01 + 0.01 * skull / size[i])
    depth = smooth(0.24, 0.42, np.linalg.norm(a - c, axis=1))
    loose = smooth(-0.14, -0.40, a[:, 2])
    # Hair over the shoulders rests on another chest. The head has its zero behind the one of the body.
    on_man = a.copy()
    down = np.nonzero(loose > 0)[0]
    on_man[down] += BODY.to_man(a[down] + [0, .050, PIVOT_UP]) * loose[down][:, None]
    bones = np.tile([0, 1, 0, 0], (len(a), 1))
    p = Part('hair_' + name, o, np.column_stack([depth, loose]), bones,
             np.column_stack([1 - 0.85 * loose, 0.85 * loose, np.zeros((len(a), 2))]), [under, on_man])
    tree = KDTree(len(fine))
    for i, v in enumerate(fine):
        tree.insert(v, i)
    tree.balance()
    p.nor = np.array([fine_n[tree.find(v)[1]] for v in p.pos])
    return p, combing


# Accessories that ride on the head

def glasses(h, round_ones):
    """The frame, and the lenses apart because they are made of glass."""
    o, lenses = [], []
    y, z = local((0, -.1475, 0))[1], local((0, 0, -.0025))[2]
    big, high, thin = .0232 * SCALE, (.0232 if round_ones else .0185) * SCALE, .0062
    for side in (1, -1):
        c = Vector((local((.0345, 0, 0))[0] * side, y, z))
        pts = []
        for i in range(28):
            a = 2 * math.pi * i / 28
            p = 2 if round_ones else 3.4
            ca, sa = math.cos(a), math.sin(a)
            q = (abs(ca) ** p + abs(sa) ** p) ** (-1 / p)
            pts.append(c + Vector((ca * q * big, .010 * (ca * side + 1), sa * q * high)))
        verts, faces = [c + Vector((0, -.010, 0))], []
        for ring in (.35, .7, 1.0):
            verts += [c + (p - c) * ring + Vector((0, -.010 * (1 - ring * ring), 0)) for p in pts]
        for k in range(28):
            faces.append((0, 1 + (k + 1) % 28, 1 + k))
            for q in (0, 28):
                faces.append((1 + q + k, 1 + q + (k + 1) % 28, 29 + q + (k + 1) % 28, 29 + q + k))
        lenses.append(new_object('lens', verts, faces))
        pts += pts[:1]
        o.append(tube(pts, [thin] * len(pts), 8, 1, Vector((0, -1, 0))))
        a = c + Vector((side * big, .020, high * .35))
        ear = Vector(local((.0785 * side, -.042, .0055)))
        o.append(strand([a, a + Vector((side * .016, .016, .002)), a.lerp(ear, .5) + Vector((side * .010, 0, .004)), ear, ear + Vector((side * -.006, .050, -.030)),
                         ear + Vector((side * -.010, .085, -.085))], [thin] * 6))
        # A pad on each side of the nose.
        o.append(ball(c + Vector((-side * big * .86, .012, -high * .30)), .012, (.45, .8, 1.2), 10))
    inner = local((.0345, 0, 0))[0] - big
    o.append(strand([Vector((-inner, y, z + .020)), Vector((0, y - .008, z + .030)), Vector((inner, y, z + .020))], [thin] * 3))
    glass = join(lenses, 'lenses')
    a = Part('lenses', glass)
    if a.nor[0][1] > 0:
        glass.data.flip_normals()
    return join(o, 'glasses'), glass


def cap_hat(h):
    """A baseball cap."""
    o = cap(h, lambda az: float(np.interp(abs(az), [0, 50, 75, 110, 135, 180], [33, 30, 22, 18, 4, 0])), 0.095)
    brim = []
    for i in range(15):
        az = -58 + i * 116 / 14
        # The sides of the bill go down, as when somebody has bent it.
        a = h.on(az, 36 - 13 * (az / 58) ** 2, 0.070)
        k = max(math.cos(math.radians(az) * 1.35), 0)
        b = a + Vector((math.sin(math.radians(az)) * 0.03, -0.29 * k ** 0.6 - 0.01, -0.035 - 0.030 * (1 - k)))
        brim.append((a, b))
    verts, faces = [], []
    for t in (0.012, -0.012):
        for a, b in brim:
            for j in range(5):
                verts.append(a.lerp(b, j / 4) + Vector((0, 0, t + 0.03 * math.sin(math.pi * j / 8))))
    n = len(brim) * 5
    for i in range(len(brim) - 1):
        for j in range(4):
            q = (i * 5 + j, i * 5 + j + 1, i * 5 + 6 + j, i * 5 + 5 + j)
            faces += [q, tuple(n + v for v in reversed(q))]
        faces += [(i * 5 + 4, n + i * 5 + 4, n + i * 5 + 9, i * 5 + 9), (i * 5, i * 5 + 5, n + i * 5 + 5, n + i * 5)]
    e = (len(brim) - 1) * 5
    for j in range(4):
        faces += [(j, n + j, n + j + 1, j + 1), (e + j, e + j + 1, n + e + j + 1, n + e + j)]
    o = join([o, new_object('brim', verts, faces), ball(h.on(0, 89, 0.08), 0.022, seg=12)], 'cap')
    clay(o, 0.0085, 3, 10 ** 7)
    # Six panels sewn together, and rows of stitches on the bill.
    a = coords(o)
    c = np.array(local(SKULL))
    turn = np.arctan2(a[:, 0] - c[0], -(a[:, 1] - c[1])) * 3 / math.pi
    size = np.hypot(a[:, 0] - c[0], a[:, 1] - c[1])
    seam = np.abs(turn - np.round(turn)) * math.pi / 3 * size
    crown = smooth(h.on(0, 40, .05).z, h.on(0, 50, .05).z, a[:, 2])
    n = np.empty(len(a) * 3)
    o.data.vertex_normals.foreach_get('vector', n)
    set_coords(o, a - n.reshape(-1, 3) * (.0085 * np.exp(-(seam / .009) ** 2) * crown)[:, None])
    return apply(o, 'DECIMATE', ratio=9000 / tris(o))


def flower_crown(h):
    """Marigolds in an arc over the forehead."""
    r = random.Random(3)
    o = []
    for i in range(9):
        az = -84 + i * 21
        c = h.on(az, 46 - abs(az) * 0.22, 0.080)
        out = (c - Vector(local(SKULL))).normalized()
        size = 0.118 * (1 - abs(az) / 260) * r.uniform(0.9, 1.08)
        q = out.to_track_quat('Z', 'Y')
        for ring, count, tilt in ((1.0, 9, 0.20), (0.72, 8, 0.60), (0.42, 5, 1.0), (0.05, 1, 1.45)):
            for k in range(count):
                a = 2 * math.pi * (k + 0.5 * (ring < 1)) / count
                d = Vector((math.cos(a) * ring, math.sin(a) * ring, math.sin(tilt) * 0.55))
                b = ball((0, 0, 0), size * 0.40, (1, 0.86, 0.34), 14)
                # The edge of every petal is wavy.
                v = coords(b)
                w = np.arctan2(v[:, 1], v[:, 0])
                far = np.hypot(v[:, 0], v[:, 1]) / (size * .40)
                v[:, 2] += size * .055 * np.sin(w * 6 + k) * far ** 2
                set_coords(b, v)
                b.matrix_world = Matrix.Translation(c + q @ (d * size)) @ q.to_matrix().to_4x4() @ \
                    Matrix.Rotation(a, 4, 'Z') @ Matrix.Rotation(-tilt, 4, 'Y')
                o.append(b)
    bpy.context.view_layer.update()
    return apply(join(o, 'flowers'), 'DECIMATE', ratio=.34)


def headphones(h):
    o = []
    # The band presses the hair and ends inside the cups.
    ends = [Vector(local((.0890 * side, -.034, -.022))) + Vector((side * 0.004, 0, 0.08)) for side in (-1, 1)]
    top = [h.on(s * 90, e, up) for s, e, up in ((-1, 34, 0.105), (-1, 62, 0.085), (1, 88, 0.078), (1, 62, 0.085), (1, 34, 0.105))]
    o.append(strand([ends[0], *top, ends[1]], [0.036, 0.036, 0.042, 0.046, 0.042, 0.036, 0.036], 12, 0.55))
    for side in (1, -1):
        c = Vector(local((.0890 * side, -.034, -.022)))
        o.append(ball(c, 0.122, (0.52, 1, 1.12), 24))
        o.append(ball(c + Vector((side * 0.044, 0, 0)), 0.092, (0.46, 1, 1.12), 28))
        for x, big, small in ((-.040, .092, .030), (.066, .068, .006)):
            t = torus((0, 0, 0), big, small, (1.12, 1, 1), 0, 40)
            t.matrix_world = Matrix.Translation(c + Vector((side * x, 0, 0))) @ Matrix.Rotation(math.pi / 2, 4, 'Y')
            o.append(t)
    bpy.context.view_layer.update()
    return join(o, 'headphones')


def earrings(h):
    o = []
    for side in (1, -1):
        lobe = h.raw[h.is_ear & (h.raw[:, 0] * side > 0)]
        c = Vector(local(lobe[lobe[:, 2].argmin()] + [0, 0, .003]))
        o.append(ball(c + Vector((side * .010, 0, 0)), .0095, seg=12))
        t = torus((0, 0, 0), .036, .0055, seg=44)
        t.matrix_world = Matrix.Translation(c + Vector((side * .010, 0, -.036))) @ Matrix.Rotation(math.pi / 2, 4, 'X') @ Matrix.Rotation(0.9 * side, 4, 'Y')
        o.append(t)
    bpy.context.view_layer.update()
    return join(o, 'earrings')


# Clothes. They are made over the trunk of the woman, and BODY knows how it changes in a man.

NECK = dict(center=(0, -.045, .278), big=.190, squash=(1.0, .92, 1.0), tilt=.50)
FOUND = {}
HEM = -1.42                              # where shirts end


def trunk(k):
    """The trunk without arms, neck or legs, bigger by k and smooth like a cloth over it."""
    a = BODY.woman
    joint, way = np.array([.165, -.224]), np.array([.415, -.910])
    arm = (np.abs(a[:, 0]) - joint[0]) * way[0] + (a[:, 2] - joint[1]) * way[1]
    out = (arm > -.004) & (np.abs(a[:, 0]) > .130)
    # The neck goes out through a hole that is higher at the back.
    hole = a[:, 2] > -.1500 + .62 * a[:, 1]
    raw, faces, _ = BODY.piece(~out & ~hole & (a[:, 2] > -.735))
    o = new_object('trunk', to_body(raw), faces)
    bm = bmesh.new()
    bm.from_mesh(o.data)
    bmesh.ops.holes_fill(bm, edges=bm.edges, sides=0)
    bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 4])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(o.data)
    bm.free()
    apply(o, 'REMESH', mode='VOXEL', voxel_size=.022)
    apply(o, 'SMOOTH', factor=.5, iterations=8)
    a = coords(o)
    n = np.empty(len(a) * 3)
    o.data.vertex_normals.foreach_get('vector', n)
    # Thin where the sleeve begins, so that both look like one piece.
    a = a + n.reshape(-1, 3) * ((k + .012) * (1 - .75 * smooth(.34, .50, np.abs(a[:, 0]))))[:, None]
    # On the chest and below it hangs, and does not follow every shape.
    r, now, way_ = BODY.hanging(a, 'woman')
    a[:, :2] += way_ * ((r + k + .004 - now) * BODY.loose(a) * (now > .10))[:, None]
    # The bodies have their arms half raised. With the arms down, shoulders fall and end inside the sleeves.
    far = np.abs(a[:, 0])
    a[:, 2] -= (.085 * smooth(.24, .50, far) + .05 * smooth(.46, .56, far)) * smooth(-.12, .06, a[:, 2])
    a[:, 0] = np.sign(a[:, 0]) * np.where(far > .36, .36 + (far - .36) * .50, far)
    set_coords(o, a)
    apply(o, 'REMESH', mode='VOXEL', voxel_size=.020)
    apply(o, 'SMOOTH', factor=.5, iterations=14)
    # A straight hem.
    bm = bmesh.new()
    bm.from_mesh(o.data)
    cut = bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(0, 0, HEM), plane_no=(0, 0, 1), clear_inner=True)
    bmesh.ops.holes_fill(bm, edges=[e for e in cut['geom_cut'] if isinstance(e, bmesh.types.BMEdge)], sides=0)
    bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 4])
    bm.to_mesh(o.data)
    bm.free()
    return o


def tree_of(o):
    return BVHTree.FromPolygons([v.co.copy() for v in o.data.vertices], [tuple(p.vertices) for p in o.data.polygons])


def on_trunk(x, z, lift=0.0, back=False, tree=None):
    """A place over the shirt, in units of the body."""
    if tree is None:
        if 'shirt' not in FOUND:
            o = trunk(.030)
            FOUND['shirt'] = tree_of(o)
            bpy.data.objects.remove(o)
        tree = FOUND['shirt']
    s = 1 if back else -1
    hit = tree.ray_cast(Vector((x, s * 1.5, z)), Vector((0, -s, 0)))[0]
    return (hit if hit is not None else Vector((x, s * .2, z))) + Vector((0, s * lift, 0))


def neck_ring(small, wider=0.0, up=0.0, flat=1.0, tilt=0.0):
    """A ring around the base of the neck."""
    x, y, z = NECK['center']
    s = NECK['squash']
    t = NECK['tilt'] + tilt
    return (x, y - math.sin(t) * up, z + math.cos(t) * up), NECK['big'] + wider, small, (s[0], s[1], flat), t


def shirt():
    ring = neck_ring(.030)
    return clay(join([trunk(.030), torus(*ring)], 'shirt'), .0125, 2, 16000), ring


def hoodie():
    o = [trunk(.052)]
    body = tree_of(o[0])
    # The hood rests behind the neck.
    for i in range(6):
        u = i / 5
        o.append(torus(*neck_ring(.046, .010 + .062 * math.sin(math.pi * (.15 + .6 * u)), -.030 + .075 * u, .9, -.10 + .22 * u)))
    back = []
    for i in range(9):
        a = math.pi * (i / 8 - .5)
        back.append((math.sin(a) * .235, .13 + .125 * math.cos(a), .20 + .10 * math.cos(a)))
    o.append(strand(back, [.05, .07, .085, .095, .10, .095, .085, .07, .05], 14, .8))
    pocket = [on_trunk(x, -.86, -.055, tree=body) for x in (-.21, 0, .21)]
    o.append(tube(pocket, [.13, .16, .13], 14, .42, Vector((0, -1, 0))))
    o = clay(join(o, 'hoodie'), .0125, 3, 16000)
    skin = tree_of(o)
    cords = []
    for side in (1, -1):
        x = side * .070
        pts = [on_trunk(x * (1 + .05 * i), z, .010, tree=skin) for i, z in enumerate((.085, .02, -.06, -.15, -.23))]
        cords.append(strand(pts, [.0095] * 5))
        cords.append(ball(pts[-1] + Vector((0, 0, -.012)), .0145, (1, 1, 1.6), 12))
    return o, join(cords, 'cords')


def edge_of_jacket(z):
    return .075 + .085 * float(smooth(-1.2, .1, z))


def jacket():
    """An open jacket. The shirt shows in the middle."""
    o = trunk(.066)
    body = tree_of(o)
    bm = bmesh.new()
    bm.from_mesh(o.data)

    def gone(f):
        c = f.calc_center_median()
        return (c.y < -.02 and abs(c.x) < edge_of_jacket(c.z)) or (c.z > .16 and abs(c.x) < .19) or c.z < HEM + .02
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if gone(f)], context='FACES')
    bm.to_mesh(o.data)
    bm.free()
    apply(o, 'SOLIDIFY', thickness=.028, offset=0)
    pieces = [o]
    for side in (1, -1):
        pts = [on_trunk(side * edge_of_jacket(z), z, .004, tree=body) for z in np.linspace(-1.44, .14, 16)]
        pieces.append(tube(pts, [.019] * 16, 10, .8, Vector((0, -1, 0))))
    ring = neck_ring(.036, .040, -.012, 1.3)
    pieces.append(torus(*ring))
    return clay(join(pieces, 'jacket'), .0115, 2, 16000), ring


def scarf():
    """A wide woven scarf around the neck that leaves the chest free."""
    o = [torus(*neck_ring(.052, .034 - .014 * i, .010 + .066 * i, .95, -.04 * i)) for i in range(3)]
    hang = [on_trunk(x, z, d) for x, z, d in ((.090, .10, .040), (.120, -.06, .034), (.130, -.30, .028), (.130, -.52, .026))]
    o.append(strand(hang, [.056, .072, .080, .076], 14, .30))
    o = [clay(join(o, 'scarf'), .0115, 2, 8000)]
    for i in range(11):
        x = .060 + .0140 * i
        p = on_trunk(x, -.52, .026)
        o.append(tube([p, p + Vector((.003, -.004, -.055)), p + Vector((-.002, .002, -.110))], [.0085, .0075, .0055], 6, 1, Vector((0, -1, 0))))
    return join(o, 'scarf')


def collar(pos, center, big, small, squash, tilt):
    """One on the knitted ring around the neck."""
    rot = Matrix.Rotation(tilt, 3, 'X')
    ring = np.array([rot @ Vector((math.cos(a) * big * squash[0], math.sin(a) * big * squash[1], 0)) + Vector(center)
                     for a in np.linspace(0, 2 * math.pi, 72, False)])
    far = np.linalg.norm(pos[:, None] - ring[None], axis=2).min(axis=1)
    return smooth(small + .016, small + .006, far)


def garment(name, o, fold=.0115, ring=None):
    """A piece of clothing for both figures. x: ribbed edges."""
    p = Part(name, o)
    if ring:
        p.mask = np.column_stack([collar(p.pos, *ring), np.zeros(len(p.pos))])
        # The hem has ribs too, except in the jacket, which ends before it.
        band = smooth(HEM + .085, HEM + .070, p.pos[:, 2])
        p.mask[:, 0] = np.maximum(p.mask[:, 0], band)
        p.pos[:, :2] *= (1 - .030 * band)[:, None]
    p.pos = p.pos + p.nor * (folds(p.pos) * fold * (1 - p.mask[:, 0]))[:, None]
    p.nor = p.morph_normals(p.pos)
    # Neighbors move alike, so the cloth of the man is as smooth as the one of the woman.
    change = BODY.to_man(p.pos)
    count = np.zeros(len(p.pos))
    np.add.at(count, p.tri.ravel(), 2)
    for _ in range(10):
        near = np.zeros_like(change)
        for a, b in ((0, 1), (1, 2), (2, 0)):
            np.add.at(near, p.tri[:, a], change[p.tri[:, b]])
            np.add.at(near, p.tri[:, b], change[p.tri[:, a]])
        change = .5 * change + .5 * near / np.maximum(count, 1)[:, None]
    p.morphs = [p.pos + change]
    return p


def dungarees():
    low = trunk(.050)
    bm = bmesh.new()
    bm.from_mesh(low.data)
    cut = bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(0, 0, -.60), plane_no=(0, 0, 1), clear_outer=True)
    bmesh.ops.holes_fill(bm, edges=[e for e in cut['geom_cut'] if isinstance(e, bmesh.types.BMEdge)], sides=0)
    bm.to_mesh(low.data)
    bm.free()
    o = [low]
    for i in range(9):
        x = -.20 + i * .05
        o.append(tube([on_trunk(x, z, .012) for z in (-.80, -.66, -.55, -.44, -.36)], [.034] * 5, 8, .6, Vector((0, -1, 0))))
    o.append(tube([on_trunk(x, -.345, .012) for x in np.linspace(-.215, .215, 9)], [.025] * 9, 8, .8, Vector((0, 0, 1))))
    for side in (1, -1):
        pts = [on_trunk(side * .185, z, .016) for z in (-.36, -.20, -.05, .08)]
        pts += [on_trunk(side * .20, .14, .016), on_trunk(side * .20, .16, .016, True)]
        pts += [on_trunk(side * x, z, .014, True) for x, z in ((.19, .04), (.17, -.12), (.13, -.36), (.10, -.60))]
        # Over the shoulder.
        top = max(pts[4].z, pts[5].z) + .070
        pts.insert(5, Vector((side * .20, (pts[4].y + pts[5].y) / 2, top)))
        o.append(strand(pts, [.030] * len(pts), 10, .42))
        o.append(ball(on_trunk(side * .185, -.375, .030), .027, (1, .5, 1), 14))
    return clay(join(o, 'dungarees'), .0115, 2, 16000)


def pedestal():
    """A turned base for the pieces of the collection. Its top is at zero."""
    profile = [(0, 0), (.30, 0), (.335, -.012), (.345, -.035), (.330, -.058), (.285, -.075), (.275, -.10), (.295, -.13),
               (.36, -.165), (.40, -.19), (.415, -.225), (.415, -.27), (.40, -.285), (0, -.285)]
    seg = 64
    verts, faces = [], []
    for rad, z in profile:
        for i in range(seg):
            a = 2 * math.pi * i / seg
            verts.append((max(rad, 1e-4) * math.cos(a), max(rad, 1e-4) * math.sin(a), z))
    for j in range(len(profile) - 1):
        for i in range(seg):
            k = (i + 1) % seg
            faces.append((j * seg + k, j * seg + i, (j + 1) * seg + i, (j + 1) * seg + k))
    o = new_object('pedestal', verts, faces)
    return apply(o, 'SUBSURF', levels=1, render_levels=1)


# Hands. Their fine shapes are in detail.py.

FINGERS = detail.FINGERS
HAND_TRIS = 34000


def hand(path, name):
    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=path)
    added = [o for o in bpy.data.objects if o not in before]
    mesh = next(o for o in added if o.type == 'MESH' and o.vertex_groups)
    rig = next(o for o in added if o.type == 'ARMATURE')
    groups = [g.name for g in mesh.vertex_groups]
    # Both files list the bones in a different order. The app expects this one.
    names = ['wrist', *(f + '-' + b for f in FINGERS for b in
                        (('metacarpal', 'phalanx-proximal', 'phalanx-distal', 'tip') if f == 'thumb' else
                         ('metacarpal', 'phalanx-proximal', 'phalanx-intermediate', 'phalanx-distal', 'tip')))]
    order = [names.index(n) for n in groups]
    joints = np.array([list(rig.matrix_world @ rig.data.bones[n].head_local) for n in names])
    for m in list(mesh.modifiers):
        mesh.modifiers.remove(m)
    # Join the seams of the UV map, then round the surface.
    bm = bmesh.new()
    bm.from_mesh(mesh.data)
    bm.transform(mesh.matrix_world)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5)
    layer = bm.verts.layers.deform.verify()
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bmesh.ops.join_triangles(bm, faces=bm.faces, angle_face_threshold=.6, angle_shape_threshold=.8)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    o = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(o)
    for n in groups:
        o.vertex_groups.new(name=n)
    for a in added:
        bpy.data.objects.remove(a)
    apply(o, 'SUBSURF', levels=3, render_levels=3)
    wrist = joints[names.index('wrist')].copy()
    size = np.linalg.norm(joints[names.index('middle-finger-phalanx-proximal')] - wrist)
    # The rest pose is kept in units of the app: wrist at zero, one knuckle length equal to 1.
    joints = (joints - wrist) / size
    set_coords(o, (coords(o) - wrist) / size)
    anatomy = detail.Anatomy(joints, names)

    def skin():
        """Bones and weights of every vertex, and how much of it belongs to each finger."""
        n = len(o.data.vertices)
        bones, weights = np.zeros((n, 4), int), np.zeros((n, 4))
        for v in o.data.vertices:
            g = sorted(((e.weight, order[e.group]) for e in v.groups), reverse=True)[:4]
            for k, (w, i) in enumerate(g):
                bones[v.index, k], weights[v.index, k] = i, w
        belong = np.stack([np.where(np.isin(bones, [i for i, m in enumerate(names) if m.startswith(f) and 'metacarpal' not in m]),
                                    weights, 0).sum(axis=1) for f in FINGERS], axis=1)
        return bones, weights, belong

    def normals():
        a = np.empty(len(o.data.vertices) * 3)
        o.data.vertex_normals.foreach_get('vector', a)
        return a.reshape(-1, 3)

    # The creases are carved in a very fine mesh. A lighter one keeps its shape and its normals.
    bones, weights, belong = skin()
    pos, nor = coords(o), normals()
    out_, _, _ = detail.relief(anatomy, pos, nor, belong)
    set_coords(o, pos + nor * out_[:, None])
    fine = coords(o)
    fine_n = normals()
    apply(o, 'DECIMATE', ratio=HAND_TRIS / tris(o))
    bones, weights, belong = skin()
    pos = coords(o)
    tree = KDTree(len(fine))
    for i, v in enumerate(fine):
        tree.insert(v, i)
    tree.balance()
    nor = np.array([fine_n[tree.find(v)[1]] for v in pos])
    _, deep, palm = detail.relief(anatomy, pos, nor, belong)
    # x: finger (0 palm, then thumb to pinky, in fifths). y: along the finger, and the nail above 0.85.
    mask = np.zeros((len(pos), 2))
    index = {n: i for i, n in enumerate(names)}
    for f, finger in enumerate(FINGERS):
        a, b = joints[index[finger + '-phalanx-proximal']], joints[index[finger + '-tip']]
        t = (pos - a) @ (b - a) / ((b - a) @ (b - a))
        on = belong[:, f] > .5
        mask[on, 0] = (f + 1) / 5
        mask[on, 1] = np.clip(t[on], 0, 1) * .8 * smooth(.5, .8, belong[on, f])
    ahead = anatomy.ahead
    # The beginning of the forearm follows the arm, so that wrists bend like wrists.
    arm = smooth(.10, -.14, pos @ ahead)
    for i in np.nonzero(arm > 0)[0]:
        w = weights[i] * (1 - arm[i])
        k = int(np.argmin(w))
        w[k] = arm[i]
        bones[i, k], weights[i] = len(names), w / w.sum()
    p = Part(name, o, mask, bones, weights)
    p.nor = nor
    p.extra = palm
    points, faces = [Vector(v) for v in pos], p.tri.copy()
    for f, finger in enumerate(FINGERS):
        # Only its own finger, because a ray could find the one beside it.
        own = faces[(belong[faces, f] > .3).all(axis=1)]
        body = BVHTree.FromPolygons(points, [tuple(int(k) for k in q) for q in own])
        v, n, q, shade = detail.nail(anatomy, finger, body, pos, belong)
        b = np.zeros((len(v), 4), int)
        b[:, 0] = index[finger + '-phalanx-distal']
        w = np.zeros((len(v), 4))
        w[:, 0] = 1
        p.add(v, n, q, np.column_stack([np.full(len(v), (f + 1) / 5), shade]), b, w)
    p.deep = np.append(deep, np.zeros(len(p.pos) - len(deep)))
    return p, names, to_app(joints)


def body(blend, out):
    global BODY
    BODY = Body(blend)
    head = Head(BODY)
    head_part, brow = head.part(), brows(head)
    hood, cords = hoodie()
    (top, top_ring), (coat, coat_ring) = shirt(), jacket()
    clothes = [garment('playera', top, ring=top_ring), garment('sudadera', hood),
               garment('cordones', cords, 0), garment('chamarra', coat, ring=coat_ring),
               garment('bufanda', scarf(), 0), garment('overol', dungarees(), .004)]
    balls = eyes()
    placed = []
    for p, side in zip(balls, (1, -1)):
        q = Part(p.name, bpy.data.objects.new('x', bpy.data.meshes.new('x')))
        q.pos, q.nor, q.tri = p.pos + local(EYE * [side, 1, 1]), p.nor, p.tri
        placed.append(q)
    occlusion([head_part, brow], solid=[head_part, *placed])
    for p in clothes:
        occlusion([p], reach=.40)
    write(os.path.join(out, 'cuerpo.bin'), [head_part, *balls, brow, *clothes])


GROUPS = [['corto', 'rizos'], ['afro', 'chongo'], ['largo', 'melena'], ['trenzas', 'cresta'], []]


def hairs(blend, folder, out):
    """Every group is made by its own Blender, all at the same time."""
    jobs = [subprocess.Popen([sys.executable, os.path.abspath(__file__), blend, folder, out, '--only', 'grupo%d' % i])
            for i in range(len(GROUPS))]
    assert not any([j.wait() for j in jobs]), 'a group of hair failed'
    parts = {}
    for i in range(len(GROUPS)):
        file = os.path.join(out, 'grupo%d.pickle' % i)
        with open(file, 'rb') as f:
            parts.update({p.name: p for p in pickle.load(f)})
        os.remove(file)
    write(os.path.join(out, 'peinados.bin'), [parts[k] for k in sorted(parts)])


def group(i, blend, out):
    global BODY
    BODY = Body(blend)
    head = Head(BODY)
    skull = Part('skull', bpy.data.objects.new('skull', head.mesh))
    parts, combs, glass = [], {}, []
    for n in GROUPS[i]:
        p, comb = hair(head, n)
        combs[p.name] = comb
        parts.append(p)
    if not GROUPS[i]:
        round_, round_glass = glasses(head, True)
        square, square_glass = glasses(head, False)
        parts = [Part(n, o) for n, o in (('lentes', round_), ('lentes_cuadrados', square), ('gorra', cap_hat(head)), ('flores', flower_crown(head)),
                                         ('audifonos', headphones(head)), ('aretes', earrings(head)))]
        glass = [Part('cristales', round_glass), Part('cristales_cuadrados', square_glass)]
    for p in parts:
        occlusion([p], reach=.30, rays=44, solid=[p, skull])
        if p.name in combs:
            part_locks(p, combs[p.name])
    with open(os.path.join(out, 'grupo%d.pickle' % i), 'wb') as f:
        pickle.dump(parts + glass, f)


def hands(folder, out):
    parts, rests = [], []
    for side in ('right', 'left'):
        p, names, rest = hand(os.path.join(folder, side + '.glb'), 'hand_' + side)
        occlusion([p], reach=.8, rays=40)
        # Rays are too few to notice a line of the palm.
        p.ao *= 1 - .38 * p.deep
        parts.append(p)
        rests.append(rest)
    with open(os.path.join(out, 'huesos.bin'), 'wb') as f:
        f.write(np.array(rests).astype('<f4').tobytes())
    base = Part('pedestal', pedestal())
    occlusion([base], reach=.4)
    write(os.path.join(out, 'manos.bin'), parts + [base])


def main():
    args = sys.argv[1:]
    blend, folder, out = map(os.path.abspath, args[:3])
    only = args[args.index('--only') + 1] if '--only' in args else None
    os.makedirs(out, exist_ok=True)
    if only and only.startswith('grupo'):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        group(int(only[5:]), blend, out)
        return
    for name, build in (('cuerpo', lambda: body(blend, out)), ('peinados', lambda: hairs(blend, folder, out)), ('manos', lambda: hands(folder, out))):
        if only in (None, name):
            bpy.ops.wm.read_factory_settings(use_empty=True)
            build()


main()
