"""Запекает оружие клонов (.bin для правой и левой руки, текстуры, иконки). python3 tools/bake_weapons.py"""
import json, os, sys, shutil
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(__file__))
from bake_clones import write, rot, RES, ANIMS
from geo import load_geo, flatten

SRC = 'tools/weapons/'
# id: (geo, корневая кость, текстура, точка хвата {x, y, z}, два ствола)
WEAPONS = {'dc15a': ('dc15a', 'dc15a', 'dc15a', [0.4, 17.8, 4.0], False),
           'westarm5': ('westarm5', 'westarm5', 'westarm5', [-0.15, 21.4, -1.3], False),
           'dc17': ('dc17', 'dc17', 'dc17', [-5.85, 10.2, -1.7], False),
           'dc17_dual': ('dc17', 'dc17', 'dc17', [-5.85, 10.2, -1.7], True),
           'westar35': ('westar35', 'westar35_right', 'westar35', [-5.9, 8.1, 2.4], False),
           'westar35_dual': ('westar35', 'westar35_right', 'westar35', [-5.9, 8.1, 2.4], True)}
PALM = {'right': np.array([6.1, 12.6, -0.3]), 'left': np.array([-6.1, 12.6, -0.3])}
R = rot([-90, 0, 0])  # ствол вдоль предплечья

def icon(wid, quads, tex, dual):
    im = np.array(Image.open(RES + f'textures/entity/{tex}.png').convert('RGBA'))
    P = np.array(quads)[:, :20].reshape(-1, 4, 5)
    lo, hi = P[:, :, :3].reshape(-1, 3).min(0), P[:, :, :3].reshape(-1, 3).max(0)
    s = 60 / max(hi[2] - lo[2], hi[1] - lo[1])
    big = Image.new('RGBA', (64, 64)); d = ImageDraw.Draw(big)
    for q in P[np.argsort(-P[:, :, 0].mean(1))]:
        c = im[int(min(q[:, 4].mean(), .999) * im.shape[0]), int(min(q[:, 3].mean(), .999) * im.shape[1])]
        if c[3] > 30:
            d.polygon([(32 + (z - (lo[2] + hi[2]) / 2) * s, 32 - (y - (lo[1] + hi[1]) / 2) * s) for _, y, z, _, _ in q],
                      fill=tuple(int(min(255, a * 1.6 + 30)) for a in c[:3]) + (255,))
    small = big.resize((32, 32))
    if dual:
        two = Image.new('RGBA', (32, 32)); two.alpha_composite(small, (0, -6)); two.alpha_composite(small, (0, 6)); small = two
    small.save(RES + f'textures/item/{wid}.png')
    json.dump({'parent': 'item/handheld', 'textures': {'layer0': 'swvehicles:item/' + wid}},
              open(RES + f'models/item/{wid}.json', 'w'))

for wid, (geo, root, tex, grip, dual) in WEAPONS.items():
    raw = flatten(load_geo(SRC + geo + '_geo.json'), root)
    shutil.copy(SRC + tex + '.png', RES + f'textures/entity/{tex}.png')
    for hand in ('right', 'left') if dual else ('right',):
        out = []
        for q in raw:
            v = np.array(q[:20]).reshape(4, 5)
            v[:, :3] = (v[:, :3] - grip) @ R.T + PALM[hand]
            out.append(list(v.ravel()) + list(R @ q[20:]))
        name = wid + ('_left' if hand == 'left' else '')
        write(name, [[hand + 'forearm', -1, [0, 0, 0], [0, 0, 0], []], ['gun', 0, [0, 0, 0], [0, 0, 0], out]])
    icon(wid, raw, tex, dual)
    print(wid, len(raw), 'граней')
# иконка DC-15S из его готовой модели не строится - берём уменьшенную копию DC-15A
shutil.copy(RES + 'textures/item/dc15a.png', RES + 'textures/item/dc15s.png')
Image.open(RES + 'textures/item/dc15s.png').crop((4, 4, 28, 28)).resize((32, 32), 0).save(RES + 'textures/item/dc15s.png')
json.dump({'parent': 'item/handheld', 'textures': {'layer0': 'swvehicles:item/dc15s'}}, open(RES + 'models/item/dc15s.json', 'w'))
