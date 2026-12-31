"""Renders the places where the signer performs.

    python ml/avatar/scenes.py CMGEN OUT_DIR [--only name] [--draft]

Every place is modeled here with code and rendered with Cycles from the signer's position:
a half cylinder for the backdrop and a small panorama that becomes the light of the app.
"""
import json
import math
import os
import random
import subprocess
import sys

import bpy
import bmesh
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

RADIUS, LOW, HIGH = 6.0, -3.4, 4.6     # of the backdrop, in shoulder widths
M = {}


def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple(x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4 for x in c)


def mat(color, rough=.6, glow=0, metal=0, name=None):
    key = (color, rough, glow, metal)
    if key in M:
        return M[key]
    m = bpy.data.materials.new(name or color)
    m.use_nodes = True
    b = m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (*srgb(color), 1)
    b.inputs['Roughness'].default_value = rough
    b.inputs['Metallic'].default_value = metal
    if glow:
        b.inputs['Emission Color'].default_value = (*srgb(color), 1)
        b.inputs['Emission Strength'].default_value = glow
    M[key] = m
    return m


def add(mesh, material, loc=(0, 0, 0), rot=(0, 0, 0), scale=(1, 1, 1)):
    o = bpy.data.objects.new(mesh.name, mesh)
    if material and not mesh.materials:
        mesh.materials.append(material)
    elif material:
        o.material_slots[0].link = 'OBJECT'
        o.material_slots[0].material = material
    o.location, o.rotation_euler = loc, rot
    o.scale = (scale,) * 3 if isinstance(scale, (int, float)) else scale
    bpy.context.scene.collection.objects.link(o)
    return o


def shape(kind, **k):
    bm = bmesh.new()
    if kind == 'ball':
        bmesh.ops.create_icosphere(bm, subdivisions=k.get('n', 3), radius=1)
    elif kind == 'cone':
        bmesh.ops.create_cone(bm, segments=k.get('n', 24), radius1=k.get('a', 1), radius2=k.get('b', 1), depth=1, cap_ends=True)
    elif kind == 'box':
        bmesh.ops.create_cube(bm, size=1)
        bmesh.ops.bevel(bm, geom=bm.edges, offset=k.get('bevel', .03), segments=2, affect='EDGES')
    m = bpy.data.meshes.new(kind)
    bm.to_mesh(m)
    bm.free()
    for p in m.polygons:
        p.use_smooth = kind != 'box'
    return m


def ground(material, height, size=120, bumps=0.0, seed=1, start=2.0, cells=160):
    from mathutils import noise
    verts, faces = [], []
    for j in range(cells + 1):
        for i in range(cells + 1):
            u, v = i / cells * 2 - 1, j / cells * 2 - 1
            x, y = math.copysign(abs(u) ** 2.2, u) * size, math.copysign(abs(v) ** 2.2, v) * size
            d = math.hypot(x, y)
            z = height + bumps * noise.fractal((x * .06 + seed, y * .06, seed), 1, 2, 4) * min(1, max(0, d - start) / 14)
            verts.append((x, y, z))
    n = cells + 1
    for j in range(cells):
        for i in range(cells):
            faces.append((j * n + i, j * n + i + 1, (j + 1) * n + i + 1, (j + 1) * n + i))
    m = bpy.data.meshes.new('ground')
    m.from_pydata(verts, [], faces)
    for p in m.polygons:
        p.use_smooth = True
    return add(m, material)


def heights(o):
    """Height of the ground at any place, without asking the scene every time."""
    tree = BVHTree.FromPolygons([v.co for v in o.data.vertices], [p.vertices for p in o.data.polygons])
    return lambda x, y: (tree.ray_cast(Vector((x, y, 50)), Vector((0, 0, -1)))[0] or Vector()).z


def sky(stops, strength=1.0, stars=0, seed=0):
    """Vertical gradient, from the lowest color to the zenith. Stops are (elevation in degrees, color)."""
    w = bpy.data.worlds.new('sky')
    bpy.context.scene.world = w
    w.use_nodes = True
    t = w.node_tree
    n = t.nodes
    geo = n.new('ShaderNodeTexCoord')
    sep = n.new('ShaderNodeSeparateXYZ')
    t.links.new(geo.outputs['Generated'], sep.inputs[0])
    asin = n.new('ShaderNodeMath')
    asin.operation = 'ARCSINE'
    t.links.new(sep.outputs['Z'], asin.inputs[0])
    ramp = n.new('ShaderNodeMapRange')
    ramp.inputs['From Min'].default_value = -math.pi / 2
    ramp.inputs['From Max'].default_value = math.pi / 2
    t.links.new(asin.outputs[0], ramp.inputs[0])
    c = n.new('ShaderNodeValToRGB')
    t.links.new(ramp.outputs[0], c.inputs[0])
    e = c.color_ramp.elements
    while len(e) < len(stops):
        e.new(.5)
    for k, (deg, col) in enumerate(stops):
        e[k].position = (deg + 90) / 180
        e[k].color = (*srgb(col), 1)
    bg = n['Background']
    bg.inputs[1].default_value = strength
    out = c.outputs[0]
    if stars:
        v = n.new('ShaderNodeTexVoronoi')
        v.inputs['Scale'].default_value = 46
        t.links.new(geo.outputs['Generated'], v.inputs['Vector'])
        r = n.new('ShaderNodeMapRange')
        r.inputs['From Min'].default_value = .055
        r.inputs['From Max'].default_value = .01
        t.links.new(v.outputs['Distance'], r.inputs[0])
        mul = n.new('ShaderNodeMath')
        mul.operation = 'MULTIPLY'
        mul.inputs[1].default_value = stars
        t.links.new(r.outputs[0], mul.inputs[0])
        mix = n.new('ShaderNodeMix')
        mix.data_type = 'RGBA'
        mix.blend_type = 'ADD'
        mix.inputs['Factor'].default_value = 1
        t.links.new(c.outputs[0], mix.inputs[6])
        t.links.new(mul.outputs[0], mix.inputs[7])
        out = mix.outputs[2]
    t.links.new(out, bg.inputs[0])


def sun(direction, color, energy, angle=3):
    l = bpy.data.lights.new('sun', 'SUN')
    l.energy, l.color, l.angle = energy, srgb(color), math.radians(angle)
    o = bpy.data.objects.new('sun', l)
    o.rotation_euler = Vector(direction).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.scene.collection.objects.link(o)


def lamp(loc, color, energy, size=1.0):
    l = bpy.data.lights.new('p', 'POINT')
    l.energy, l.color, l.shadow_soft_size = energy, srgb(color), size
    o = bpy.data.objects.new('p', l)
    o.location = loc
    bpy.context.scene.collection.objects.link(o)


def polar(az, d, z=0):
    """Azimuth 0 is behind the signer, where the camera looks."""
    a = math.radians(az)
    return Vector((math.sin(a) * d, math.cos(a) * d, z))


def bunting(a, b, sag, colors, r, size=.34):
    """A string with cut paper flags."""
    a, b = Vector(a), Vector(b)
    n = int((b - a).length / (size * 1.12))
    pts = [a.lerp(b, i / n) - Vector((0, 0, sag * 4 * (i / n) * (1 - i / n))) for i in range(n + 1)]
    for i in range(n):
        p, q = pts[i], pts[i + 1]
        d = (q - p).normalized()
        verts, faces = [], []
        k = 9
        for y in range(k + 1):
            for x in range(k + 1):
                drop = y / k * size * 1.05
                if y == k:
                    drop += .045 * (1 if x % 2 else 0)
                verts.append(p + d * (x / k * size) - Vector((0, 0, drop)))
        for y in range(k):
            for x in range(k):
                cx, cy = x - (k - 1) / 2, y - (k - 1) / 2
                hole = (abs(cx) + abs(cy) in (2, 3) and (x + y) % 2 == 0) or (cx == 0 and cy == 0)
                if not hole or y in (0, k - 1):
                    v = y * (k + 1) + x
                    faces.append((v, v + 1, v + k + 2, v + k + 1))
        m = bpy.data.meshes.new('flag')
        m.from_pydata(verts, [], faces)
        add(m, mat(colors[i % len(colors)], .7, .25))


def leaf(length, width, bend, splits=0):
    verts, faces = [], []
    n = 22
    for i in range(n + 1):
        t = i / n
        w = width * math.sin(math.pi * min(1, .06 + t * .94)) ** .8
        if splits:
            w *= .55 + .45 * abs(math.cos(t * math.pi * splits))
        z = -bend * t * t * length
        for s in (-1, 0, 1):
            verts.append((s * w, t * length, z - abs(s) * w * .25))
    for i in range(n):
        for s in range(2):
            a = i * 3 + s
            faces.append((a, a + 1, a + 4, a + 3))
    m = bpy.data.meshes.new('leaf')
    m.from_pydata(verts, [], faces)
    for p in m.polygons:
        p.use_smooth = True
    return m


# Places. Each returns the light of the app: direction toward the light, color and strength,
# plus the floating particles.

def studio(r):
    sky([(-90, '#06223E'), (-20, '#0C3A63'), (15, '#155A8A'), (60, '#1C6C9C'), (90, '#2A83AE')], .9)
    ball, disc = shape('ball', n=5), shape('cone', n=96)
    ground(mat('#0E3F69', .5), -3.2)
    for az, d, s, z, c in ((-34, 13, 4.6, .4, '#17699B'), (30, 15, 5.6, -.6, '#0F7F8B'), (3, 20, 7.0, 1.0, '#14527F'),
                           (-72, 14, 5, 0, '#1E8F6B'), (76, 14, 5, .5, '#17699B')):
        p = polar(az, d, z)
        add(disc, mat(c, .45), p, (math.pi / 2, 0, -math.radians(az)), (s, s, .8))
        add(disc, mat('#8FE3D0', .4, .7), polar(az, d + .55, z), (math.pi / 2, 0, -math.radians(az)), (s * 1.035, s * 1.035, .3))
    for az, d, s, z, c in ((-20, 9.5, .55, 2.6, '#54C7A5'), (23, 9, .40, -1.2, '#F2B84B'), (28, 11, .85, 3.0, '#2C9ACB'),
                           (-27, 10, .75, -1.7, '#2C9ACB'), (-52, 9, .5, 1.2, '#F07B62'), (55, 10, .7, 1.4, '#54C7A5'),
                           (13, 13, .32, 3.7, '#F07B62'), (-11, 12, .26, -2.0, '#F2B84B')):
        add(ball, mat(c, .28), polar(az, d, z), scale=s)
    sun((-.5, .5, -.8), '#FFF3E0', 2.2, 12)
    lamp((-5, -6, 6), '#FFE9CF', 1500, 2)
    lamp((8, 6, 4), '#58E0C8', 1400, 2)
    return dict(light=(-.45, .75, .75), color='#FFF2E2', power=1.0, fill='#7FD8FF', particles='polvo')


def marigold(r):
    sky([(-90, '#7A3A1C'), (-4, '#F7A95B'), (4, '#FFCB7D'), (16, '#F59A74'), (40, '#9A6AA6'), (90, '#3F4C8F')], 1.0)
    g = ground(mat('#4B5A1E', .9), -2.6, bumps=4.2, seed=3, start=7)
    high = heights(g)
    petals = []
    for c in ('#F28C0F', '#F7A41B', '#E8650A'):
        parts = bmesh.new()
        for ring, n, tilt in ((1.0, 11, .25), (.72, 9, .65), (.42, 6, 1.05), (0, 1, 1.5)):
            for k in range(n):
                a = 2 * math.pi * k / n + ring
                m = Matrix.Rotation(a, 4, 'Z') @ Matrix.Translation((ring * .55, 0, math.sin(tilt) * .35)) @ Matrix.Rotation(-tilt, 4, 'Y') @ Matrix.Diagonal((.42, .36, .16, 1))
                bmesh.ops.create_icosphere(parts, subdivisions=1, radius=1, matrix=m)
        me = bpy.data.meshes.new('flower')
        parts.to_mesh(me)
        for p in me.polygons:
            p.use_smooth = True
        me.materials.append(mat(c, .65))
        petals.append(me)
    for i in range(5200):
        az, d = r.uniform(-100, 100), 5.5 + 42 * r.random() ** 1.7
        p = polar(az, d)
        p.z = high(p.x, p.y) + .28
        add(petals[i % 3], None, p, (r.uniform(-.3, .3), r.uniform(-.3, .3), r.uniform(0, 6)), r.uniform(.24, .42) * (1 + d / 60))
    add(shape('ball', n=5), mat('#FFE9B0', 1, 9), polar(17, 90, 9), scale=6.5)
    papers = ['#D6246E', '#7B3FA0', '#1F9E8F', '#F2B705', '#E4572E']
    bunting(polar(-50, 11, 5.2), polar(20, 13, 6.2), .9, papers, r, .75)
    bunting(polar(-16, 14, 6.6), polar(58, 11, 5.4), .9, papers[::-1], r, .75)
    sun(-polar(17, 1, .32), '#FFC27A', 4.0, 4)
    lamp((-4, -7, 4), '#FFD9B0', 900, 2)
    return dict(light=(-.4, .7, .8), color='#FFE1BC', power=1.0, fill='#FF9E54', particles='petalos')


def plaza(r):
    sky([(-90, '#2A1F2E'), (-2, '#F2A07B'), (10, '#C77A9B'), (30, '#5B5A9E'), (90, '#1E2A5E')], .75)
    ground(mat('#6B4A45', .75), -2.8)
    box = shape('box', bevel=.01)
    walls = ['#D98A2B', '#B8443A', '#2F7F8F', '#E0B04C', '#8E4B7D', '#3E7D5A', '#D46A4F', '#2C6A9B', '#E8A33D']
    az = -104
    i = 0
    while az < 104:
        width = r.uniform(3.4, 4.8)
        d = 15.5
        step = math.degrees(width / d)
        c = az + step / 2
        h = r.uniform(5.0, 7.2)
        rot = (0, 0, -math.radians(c))
        add(box, mat(walls[i % len(walls)], .85), polar(c, d, -2.8 + h / 2), rot, (width * .99, 1.6, h))
        add(box, mat('#F4E6CF', .8), polar(c, d - .1, -2.8 + h), rot, (width * 1.02, 1.8, .26))
        add(box, mat('#5B2E28', .8), polar(c, d - .75, -2.35), rot, (width * .99, .3, .9))
        for lvl in range(2):
            for s in (-.26, .26):
                q = polar(c, d - .84, -1.0 + lvl * 2.7) + Matrix.Rotation(-math.radians(c), 3, 'Z') @ Vector((s * width, 0, 0))
                lit = r.random() < .62
                add(box, mat('#F4E6CF', .8), q, rot, (1.02, .14, 1.86))
                add(box, mat('#FFB554', .5, 1.5) if lit else mat('#22324A', .2), q - polar(c, .06), rot, (.78, .14, 1.6))
                if lvl:
                    add(box, mat('#2A1D1A', .5), q - polar(c, .28) - Vector((0, 0, .9)), rot, (1.2, .5, .08))
                    for k in range(7):
                        add(box, mat('#2A1D1A', .5), q - polar(c, .5) + Matrix.Rotation(-math.radians(c), 3, 'Z') @ Vector(((k - 3) * .19, 0, -.62)), rot, (.035, .035, .55))
        az += step
        i += 1
    papers = ['#D6246E', '#F2B705', '#1F9E8F', '#E4572E', '#6D4BB5', '#F6F1E4']
    bunting(polar(-46, 9.5, 3.3), polar(40, 10.5, 4.6), 1.0, papers, r, .62)
    bunting(polar(-60, 12, 5.4), polar(28, 11.5, 4.0), .9, papers[::-1], r, .62)
    bunting(polar(-14, 12, 5.8), polar(66, 10, 3.4), .9, papers, r, .62)
    bulb = shape('ball', n=2)
    for a0, a1, z in ((-70, 10, 4.4), (-8, 74, 4.6)):
        for k in range(34):
            t = k / 33
            add(bulb, mat('#FFC25E', .4, 5), polar(a0 + (a1 - a0) * t, 11.8, z - 1.6 * 4 * t * (1 - t) * .5), scale=.065)
    lamp((0, 9, 2.0), '#FFC27A', 1500, 1)
    lamp((-9, 8, 1.5), '#FFB05C', 1200, 1)
    lamp((9, 8, 1.5), '#FFB05C', 1200, 1)
    lamp((-4, -7, 4), '#FFDDBB', 800, 2)
    return dict(light=(-.5, .7, .75), color='#FFE0C0', power=1.0, fill='#B08CFF', particles='luces')


def jungle(r):
    sky([(-90, '#04211C'), (-5, '#0E5A4C'), (20, '#3FA07C'), (50, '#BFE8B0'), (90, '#F3FFE0')], .9)
    ground(mat('#0F4E57', .06), -2.9)
    trunk = shape('cone', n=20, a=1.0, b=.62)
    rock = shape('ball', n=4)
    for i in range(16):
        az, d = r.uniform(-105, 105), r.uniform(13, 24)
        s = r.uniform(.5, 1.1)
        add(trunk, mat('#3B2C20', .9), polar(az, d, 5), (r.uniform(-.08, .08), r.uniform(-.08, .08), 0), (s, s, 18))
    for i in range(46):
        az, d = r.uniform(-105, 105), r.uniform(9, 16)
        s = r.uniform(.5, 1.5)
        add(rock, mat(r.choice(['#41574A', '#35493F', '#50664F']), .95), polar(az, d, -2.9), (r.random(), r.random(), 0), (s * 1.3, s, s * .7))
    kinds = [leaf(3.4, .62, .22), leaf(2.6, .95, .16, 6), leaf(4.2, .40, .30, 11), leaf(1.9, .55, .10)]
    greens = ['#1D7A3E', '#2E9C4B', '#0F5C3A', '#58B14A', '#147A5C']
    for i in range(150):
        az = r.choice((-1, 1)) * r.uniform(16, 100)
        d = r.uniform(7.0, 15)
        base = polar(az, d, r.choice((-2.7, -2.7, -1.6)))
        for k in range(r.randint(6, 10)):
            add(kinds[i % 4], mat(greens[(i + k) % 5], .42), base, (r.uniform(.35, 1.25), 0, k * 2.4 + r.random()), r.uniform(.6, 1.0))
    for i in range(70):
        az, d = r.uniform(-100, 100), r.uniform(10, 17)
        z = r.uniform(4.6, 7.5)
        for k in range(6):
            add(kinds[(i + k) % 4], mat(greens[(i + k) % 5], .42), polar(az, d, z), (r.uniform(-.9, .1), 0, k * 1.05 + r.random()), r.uniform(.7, 1.1))
    for i in range(26):
        az, d = r.uniform(-100, 100), r.uniform(10, 16)
        length = r.uniform(2, 5)
        add(shape('cone', n=6), mat('#2F6B35', .8), polar(az, d, 7.5 - length / 2), scale=(.035, .035, length))
    sun((.35, -.25, -1), '#FFF6CC', 6, 5)
    lamp(polar(4, 15, 3), '#D8FFB8', 3500, 2)
    lamp((-4, -7, 4), '#EFFFD8', 900, 2)
    return dict(light=(-.35, .9, .6), color='#F6FFDF', power=1.0, fill='#4DE0A8', particles='luciernagas')


def beach(r):
    sky([(-90, '#0C4A63'), (-1, '#FFC48A'), (7, '#FF9E80'), (22, '#E37FA0'), (50, '#6F79C4'), (90, '#35509E')], 1.0)
    w = mat('#0E6F86', .12)
    sea = ground(w, -1.5, bumps=0)
    t = w.node_tree
    b = t.nodes['Principled BSDF']
    n = t.nodes.new('ShaderNodeTexNoise')
    n.inputs['Scale'].default_value = 1.1
    n.inputs['Detail'].default_value = 5
    geo = t.nodes.new('ShaderNodeNewGeometry')
    t.links.new(geo.outputs['Position'], n.inputs['Vector'])
    bump = t.nodes.new('ShaderNodeBump')
    bump.inputs['Strength'].default_value = .5
    bump.inputs['Distance'].default_value = .5
    t.links.new(n.outputs[0], bump.inputs['Height'])
    t.links.new(bump.outputs[0], b.inputs['Normal'])
    s = shape('ball', n=5)
    add(s, mat('#F2D3A0', .95), (0, 0, -3.6), scale=(17, 9.5, 2.6))
    add(s, mat('#FFF0C2', 1, 10), polar(-15, 95, 8), scale=7)
    for az, d, k in ((36, 60, 1.0), (52, 66, 1.5), (-58, 62, 1.2), (70, 58, 1)):
        add(s, mat('#5B6BA8', .9), polar(az, d, -2), scale=(15 * k, 6, 5.5 * k))
    frond = leaf(3.6, .42, .42, 13)
    for az, d, h, lean in ((27, 11, 6.2, .22), (35, 12.5, 7.4, -.10), (-36, 11.5, 6.8, -.20), (-47, 13, 5.6, .12), (68, 11, 6.4, .1), (-78, 11, 6.6, .1)):
        base = polar(az, d, -2)
        for k in range(16):
            q = k / 16
            add(shape('cone', n=12, a=1.12, b=.9), mat('#7A5638', .9), base + Vector((math.sin(q * 1.4) * lean * h, 0, q * h)), (0, lean * .9 * q, 0), (.24 - .10 * q, .24 - .10 * q, h / 15))
        top = base + Vector((math.sin(1.4) * lean * h, 0, h))
        for k in range(15):
            add(frond, mat(r.choice(['#1E6B45', '#2C8450', '#174F3C']), .5), top, (r.uniform(-.25, .45), 0, k * 2.4), r.uniform(.85, 1.1))
        for k in range(4):
            add(s, mat('#5A3B22', .8), top + Vector((math.sin(k * 1.6) * .28, math.cos(k * 1.6) * .28, -.25)), scale=.2)
    for i in range(24):
        c = polar(r.uniform(-100, 100), r.uniform(70, 85), r.uniform(12, 30))
        for k in range(7):
            add(s, mat('#FFD9CB', 1, .15), c + Vector((r.uniform(-7, 7), 0, r.uniform(-.8, .8))), scale=(r.uniform(2.5, 5), 2, r.uniform(.5, 1.1)))
    sun(-polar(-15, 1, .30), '#FFBE85', 3.5, 4)
    lamp((-4, -7, 4), '#FFE0C4', 900, 2)
    return dict(light=(-.45, .7, .8), color='#FFE3C9', power=1.0, fill='#FF9FB0', particles='polvo')


def desert(r):
    sky([(-90, '#1C1230'), (-2, '#6A4C8C'), (8, '#3F4A92'), (30, '#1B2A63'), (90, '#0A1236')], .9, 9)
    g = ground(mat('#7B5A73', .95), -2.6, bumps=2.4, seed=9, start=6)
    high = heights(g)
    s = shape('ball', n=4)
    add(shape('ball', n=5), mat('#F4F1DC', 1, 5), polar(20, 90, 27), scale=5.2)
    pipe = shape('cone', n=24)
    green = [mat(c, .75) for c in ('#2F6B5C', '#3B7D62', '#28584F')]

    def column(p, h, k, c):
        o = bmesh.new()
        n, rows = 44, 26
        rings = []
        for j in range(rows + 1):
            t = j / rows
            w = .5 * k * (1 if t < .86 else math.sqrt(max(0, 1 - ((t - .86) / .14) ** 2)) * .98 + .02) * (.86 + .14 * min(1, t * 5))
            rings.append([o.verts.new((math.cos(a := 2 * math.pi * i / n) * w * (1 + .085 * math.cos(a * 11)), math.sin(a) * w * (1 + .085 * math.cos(a * 11)), t * h)) for i in range(n)])
        for j in range(rows):
            for i in range(n):
                o.faces.new((rings[j][i], rings[j][(i + 1) % n], rings[j + 1][(i + 1) % n], rings[j + 1][i]))
        m = bpy.data.meshes.new('cactus')
        o.to_mesh(m)
        for q in m.polygons:
            q.use_smooth = True
        add(m, c, p)
    for az, d, h in ((-27, 11, 5.6), (30, 12.5, 6.6), (46, 10, 4.0), (-46, 13, 7.0), (15, 24, 6.0), (-12, 28, 6.5), (70, 12, 5), (-74, 11, 6), (58, 18, 6), (-60, 20, 6)):
        p = polar(az, d)
        p.z = high(p.x, p.y) - .2
        c = r.choice(green)
        column(p, h, 1.15, c)
        for side in (-1, 1):
            if r.random() < .85:
                up = r.uniform(.34, .52) * h
                a = p + Vector((side * .95, 0, up))
                add(pipe, c, p + Vector((side * .5, 0, up + .1)), (0, math.pi / 2, 0), (.27, .27, 1.0))
                add(s, c, a + Vector((0, 0, .1)), scale=.28)
                column(a, r.uniform(1.2, 2.2), .56, c)
    for i in range(26):
        p = polar(r.choice((-1, 1)) * r.uniform(14, 100), r.uniform(7.5, 13))
        p.z = high(p.x, p.y)
        c = r.choice(green)
        base = p + Vector((0, 0, .45))
        for k in range(8):
            q = base + Vector((r.uniform(-.8, .8), r.uniform(-.2, .2), r.uniform(0, 1.3)))
            add(s, c, q, (r.uniform(-.2, .2), r.uniform(-.6, .6), r.uniform(-.4, .4)), (.44, .11, .56))
            if r.random() < .6:
                add(s, mat('#D6246E', .5, .5), q + Vector((0, 0, .60)), scale=(.12, .12, .15))
    for i in range(9):
        az = -96 + i * 24
        add(shape('cone', n=7, a=1, b=.45), mat('#4B3A6B', .95), polar(az, 62, -1), (0, 0, r.random()), (r.uniform(8, 15), 8, r.uniform(6, 12)))
    sun((-.35, -.55, -.7), '#B9C6FF', 2.4, 2)
    lamp((-4, -7, 4), '#CFD6FF', 700, 2)
    lamp(polar(2, 9, -1.5), '#FF9E5C', 500, .6)
    return dict(light=(-.5, .75, .7), color='#E4E8FF', power=1.0, fill='#7C8CFF', particles='luciernagas')


def fair(r):
    sky([(-90, '#0B0820'), (-2, '#4B2A6B'), (10, '#2B2260'), (40, '#141643'), (90, '#080A24')], .8, 4)
    ground(mat('#241A38', .35), -2.8)
    bulb, bar = shape('ball', n=2), shape('cone', n=10)
    colors = ['#FF5C8A', '#FFC94D', '#4DE3FF', '#8CFF7A', '#B98CFF', '#FF8A4D']
    c = polar(19, 24, 5.0)
    look = Matrix.Rotation(-math.radians(19), 4, 'Z')
    R = 7.4
    for k in range(96):
        a = 2 * math.pi * k / 96
        for rr, col in ((R, colors[(k // 4) % 6]), (R * .72, '#FFF2C9')):
            add(bulb, mat(col, .4, 3.2), c + look @ Vector((math.cos(a) * rr, 0, math.sin(a) * rr)), scale=.115 if rr == R else .07)
    for k in range(16):
        a = 2 * math.pi * k / 16
        o = add(bar, mat('#D9D3F2', .3, .3), c + look @ Vector((math.cos(a) * R / 2, .1, math.sin(a) * R / 2)), scale=(.05, .05, R))
        o.rotation_euler = (look @ Vector((math.cos(a), 0, math.sin(a)))).to_track_quat('Z', 'Y').to_euler()
        for j in range(1, 9):
            add(bulb, mat(colors[k % 6], .4, 2.6), c + look @ Vector((math.cos(a) * R * j / 9, -.05, math.sin(a) * R * j / 9)), scale=.06)
        g = c + look @ Vector((math.cos(a) * R, 0, math.sin(a) * R - .7))
        add(shape('ball', n=3), mat(colors[(k + 2) % 6], .35, .5), g, scale=(.55, .5, .45))
    for s in (-1, 1):
        o = add(bar, mat('#B9A9E8', .4), c + look @ Vector((s * 2.2, .4, -3.9)), scale=(.16, .16, 8.9))
        o.rotation_euler = (look @ Vector((-s * 2.2, 0, 3.9))).to_track_quat('Z', 'Y').to_euler()
    tent = shape('cone', n=16, a=1, b=.02)
    for az, d, k, a, b in ((-24, 17, 1.25, '#D62F5F', '#F6EBD8'), (-44, 15, 1.0, '#1F7FB8', '#F6EBD8'), (47, 15, 1.1, '#E08A1E', '#F6EBD8'),
                           (-68, 15, 1.2, '#7B3FA0', '#F6EBD8'), (70, 15, 1.2, '#1F9E8F', '#F6EBD8'), (-6, 22, 1.2, '#1F9E8F', '#F6EBD8')):
        for part, z, h, r1 in ((shape('cone', n=32, a=1, b=1), -1.4, 2.8, 2.3), (shape('cone', n=32, a=1.12, b=.03), 1.05, 2.1, 2.4)):
            part.materials.append(mat(a, .7, .18))
            part.materials.append(mat(b, .7, .18))
            for q in part.polygons:
                q.material_index = int((math.atan2(q.center.y, q.center.x) + math.pi) / (2 * math.pi) * 16) % 2
            add(part, None, polar(az, d, z), scale=(r1 * k, r1 * k, h))
        for j in range(26):
            t = 2 * math.pi * j / 26
            add(bulb, mat('#FFE1A0', .4, 3.5), polar(az, d, .02) + Vector((math.cos(t), math.sin(t), 0)) * 2.62 * k, scale=.075)
    for a0, a1 in ((-74, -4), (-14, 44), (34, 84)):
        for k in range(30):
            t = k / 29
            add(bulb, mat(colors[k % 6], .4, 3.5), polar(a0 + (a1 - a0) * t, 10.5, 4.4 - 4.4 * t * (1 - t)), scale=.075)
    lamp((-4, -7, 4), '#FFD6F0', 900, 2)
    lamp((7, 5, 3), '#4DE3FF', 1200, 2)
    lamp((-7, 5, 3), '#FF5C8A', 1200, 2)
    return dict(light=(-.45, .7, .8), color='#FFE9F2', power=1.0, fill='#FF6FB0', particles='luces')


def space(r):
    sky([(-90, '#05030F'), (-25, '#1A1145'), (5, '#3A2380'), (30, '#16225F'), (90, '#050818')], 1.0, 16)
    s = shape('ball', n=6)
    planet = mat('#E07A5F', .8)
    t = planet.node_tree
    wave = t.nodes.new('ShaderNodeTexWave')
    wave.bands_direction = 'Z'
    wave.inputs['Scale'].default_value = .9
    wave.inputs['Distortion'].default_value = 5
    wave.inputs['Detail'].default_value = 3
    ramp = t.nodes.new('ShaderNodeValToRGB')
    ramp.color_ramp.elements[0].color = (*srgb('#C4497A'), 1)
    ramp.color_ramp.elements[1].color = (*srgb('#FFC07A'), 1)
    coord = t.nodes.new('ShaderNodeTexCoord')
    t.links.new(coord.outputs['Object'], wave.inputs['Vector'])
    t.links.new(wave.outputs[0], ramp.inputs[0])
    t.links.new(ramp.outputs[0], t.nodes['Principled BSDF'].inputs['Base Color'])
    p = polar(24, 30, 6.5)
    add(s, planet, p, (.35, .3, 0), 5.0)
    for k, (a, b, c) in enumerate(((1.35, 1.62, '#FFD9A8'), (1.66, 1.95, '#D98AB0'), (2.0, 2.12, '#8FA0FF'))):
        verts, faces = [], []
        for i in range(128):
            q = 2 * math.pi * i / 128
            verts += [(math.cos(q) * a * 5, math.sin(q) * a * 5, 0), (math.cos(q) * b * 5, math.sin(q) * b * 5, 0)]
        for i in range(128):
            j = (i + 1) % 128
            faces.append((i * 2, i * 2 + 1, j * 2 + 1, j * 2))
        m = bpy.data.meshes.new('ring')
        m.from_pydata(verts, [], faces)
        add(m, mat(c, .6, .25), p, (.42, .36, 0))
    add(s, mat('#3FB8AF', .7), polar(-29, 24, 1.2), scale=1.9)
    add(s, mat('#8C7BE8', .8), polar(-52, 26, 7), scale=2.8)
    add(s, mat('#F2B84B', .8), polar(64, 22, 0), scale=1.8)
    rock = shape('ball', n=3)
    for i in range(70):
        k = r.uniform(.08, .42)
        add(rock, mat(r.choice(['#6E5FA8', '#54488A', '#8473BF']), .9), polar(r.uniform(-100, 100), r.uniform(9, 18), r.uniform(-4.5, 6.5)),
            (r.random() * 6, r.random() * 6, 0), (k, k * r.uniform(.6, 1), k * r.uniform(.6, 1)))
    sun((-.6, .45, -.45), '#FFE7D1', 3.6, 1)
    lamp((-4, -7, 4), '#E3DAFF', 900, 2)
    lamp((7, 5, 2), '#6E8CFF', 1400, 2)
    return dict(light=(-.5, .7, .75), color='#F4ECFF', power=1.0, fill='#8C6BFF', particles='estrellas')


PLACES = {'estudio': studio, 'cempasuchil': marigold, 'plaza': plaza, 'selva': jungle, 'playa': beach,
          'desierto': desert, 'feria': fair, 'cosmos': space}


def main():
    args = sys.argv[1:]
    cmgen, out = map(os.path.abspath, args[:2])
    only = args[args.index('--only') + 1].split(',') if '--only' in args else list(PLACES)
    draft = '--draft' in args
    os.makedirs(out, exist_ok=True)
    index = os.path.join(out, 'escenarios.json')
    info = json.load(open(index)) if os.path.exists(index) else {}
    for name in only:
        bpy.ops.wm.read_factory_settings(use_empty=True)
        M.clear()
        info[name] = PLACES[name](random.Random(11))
        s = bpy.context.scene
        s.render.engine = 'CYCLES'
        s.cycles.use_denoising = True
        s.cycles.max_bounces = 5
        p = bpy.context.preferences.addons['cycles'].preferences
        for kind in ('OPTIX', 'CUDA'):
            try:
                p.compute_device_type = kind
                p.get_devices()
                for d in p.devices:
                    d.use = True
                s.cycles.device = 'GPU'
                break
            except TypeError:
                continue
        cam = bpy.data.cameras.new('c')
        o = bpy.data.objects.new('c', cam)
        s.collection.objects.link(o)
        s.camera = o
        cam.type = 'PANO'
        o.rotation_euler = (math.pi / 2, 0, 0)
        s.view_settings.view_transform = 'Standard'
        s.render.resolution_percentage = 100
        # Backdrop, seen from the middle of the signer.
        cam.panorama_type = 'CENTRAL_CYLINDRICAL'
        cam.central_cylindrical_radius = 1
        cam.central_cylindrical_range_u_min, cam.central_cylindrical_range_u_max = -math.pi / 2, math.pi / 2
        cam.central_cylindrical_range_v_min, cam.central_cylindrical_range_v_max = LOW / RADIUS, HIGH / RADIUS
        w = 1024 if draft else 2816
        s.render.resolution_x, s.render.resolution_y = w, round(w * (HIGH - LOW) / (RADIUS * math.pi))
        s.cycles.samples = 24 if draft else 160
        s.render.image_settings.file_format = 'PNG'
        s.render.filepath = os.path.join(out, name + '.png')
        bpy.ops.render.render(write_still=True)
        if not draft:
            from PIL import Image, ImageFilter
            im = Image.open(s.render.filepath).convert('RGB').filter(ImageFilter.GaussianBlur(2.4))
            im.save(os.path.join(out, name + '.webp'), quality=92, method=6)
        # The light: the full panorama.
        cam.panorama_type = 'EQUIRECTANGULAR'
        s.render.resolution_x, s.render.resolution_y = 512, 256
        s.cycles.samples = 64 if draft else 256
        s.render.image_settings.file_format = 'HDR'
        hdr = os.path.join(out, name + '.hdr')
        s.render.filepath = hdr
        bpy.ops.render.render(write_still=True)
        subprocess.run([cmgen, '-q', '--format=ktx', '--size=64', '--clamp', '-x', os.path.join(out, 'luz', name), hdr], check=True)
        print('done', name)
    json.dump(info, open(index, 'w'), indent=1)


main()
