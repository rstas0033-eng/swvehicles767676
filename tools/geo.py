"""Читает Bedrock .geo.json в список костей того же вида, что load() из bake_clones."""
import json
import numpy as np
from bake_clones import quads, rot

def load_geo(path):
    g = json.load(open(path))['minecraft:geometry'][0]
    uw, uh = g['description']['texture_width'], g['description']['texture_height']
    flip = lambda p: [-p[0], p[1], p[2]]
    turn = lambda r: [-r[0], -r[1], r[2]]
    out = {}
    for b in g['bones']:
        qs = []
        for c in b.get('cubes', []):
            o, s = c['origin'], c['size']
            faces = {}
            for name, f in c['uv'].items():
                u, v = f['uv']; w, h = f['uv_size']
                uv = [u, v, u + w, v + h]
                if name in ('up', 'down'): uv = [u + w, v + h, u, v]
                faces[name] = {'uv': uv, 'texture': 0, 'rotation': f.get('uv_rotation', 0)}
            cube = {'from': [-(o[0] + s[0]), o[1], o[2]], 'to': [-o[0], o[1] + s[1], o[2] + s[2]], 'faces': faces,
                    'inflate': c.get('inflate', 0), 'rotation': turn(c.get('rotation', [0, 0, 0])),
                    'origin': flip(c.get('pivot', [0, 0, 0]))}
            qs += list(quads(cube, uw, uh))
        out[b['name']] = (b.get('parent'), flip(b.get('pivot', [0, 0, 0])), turn(b.get('rotation', [0, 0, 0])), qs)
    return out

def flatten(bones, root):
    """Все грани кости root и потомков в одной системе координат. Поворот самой root отбрасывается:
    он нужен только для крепления attachable в Bedrock."""
    def matrix(name):
        if name == root: return np.eye(4)
        parent, pivot, r, _ = bones[name]
        m = np.eye(4); m[:3, :3] = rot(r); m[:3, 3] = np.array(pivot) - rot(r) @ pivot
        return matrix(parent) @ m
    def inside(name):
        return name == root or (bones[name][0] in bones and inside(bones[name][0]))
    out = []
    for name in bones:
        if not inside(name): continue
        m = matrix(name)
        for q in bones[name][3]:
            v = np.array(q[:20]).reshape(4, 5)
            v[:, :3] = v[:, :3] @ m[:3, :3].T + m[:3, 3]
            out.append(list(v.ravel()) + list(m[:3, :3] @ q[20:]))
    return out
