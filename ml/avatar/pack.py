"""Copies the 3D content to the app: meshes, places and the light of each place.

python pack.py CMGEN MESHES PLACES ASSETS
"""
import json
import os
import shutil
import subprocess
import sys


def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return [round(v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4, 4) for v in c]


cmgen, meshes, places, assets = map(os.path.abspath, sys.argv[1:5])
os.makedirs(assets, exist_ok=True)
for name in ('cuerpo.bin', 'peinados.bin', 'manos.bin', 'huesos.bin'):
    shutil.copy(os.path.join(meshes, name), assets)
out = {}
for name, info in json.load(open(os.path.join(places, 'escenarios.json'))).items():
    shutil.copy(os.path.join(places, name + '.webp'), assets)
    light = os.path.join(places, 'luz', name)
    subprocess.run([cmgen, '-q', '--format=ktx', '--size=64', '--clamp', '-x', light, os.path.join(places, name + '.hdr')], check=True)
    shutil.copy(os.path.join(light, name + '_ibl.ktx'), os.path.join(assets, name + '.ktx'))
    sh = []
    for line in open(os.path.join(light, 'sh.txt')):
        # ( r, g, b); // name
        sh += [float(v) for v in line[line.index('(') + 1:line.index(')')].split(',')]
    # Colored places should not paint the skin: half of the color stays in the backdrop.
    for i in range(0, len(sh), 3):
        grey = sh[i] * .30 + sh[i + 1] * .55 + sh[i + 2] * .15
        sh[i:i + 3] = [round(v + (grey - v) * .5, 5) for v in sh[i:i + 3]]
    n = sum(v * v for v in info['light']) ** .5
    out[name] = dict(light=[round(v / n, 4) for v in info['light']], color=srgb(info['color']), fill=srgb(info['fill']),
                     particles=info['particles'], sh=sh)
json.dump(out, open(os.path.join(assets, 'lugares.json'), 'w'), separators=(',', ':'))
print({f: os.path.getsize(os.path.join(assets, f)) // 1024 for f in sorted(os.listdir(assets))})
