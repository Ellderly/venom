"""Check the shipped geometry/material contract without Minecraft (Python + Pillow + NumPy)."""
from pathlib import Path
from collections import Counter
import json
import sys

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools'))
from venomgen.models import venom_model

assets = ROOT / 'src/main/resources/assets/venom'
geo = json.loads((assets / 'geo/venom.json').read_text())
textures = assets / 'textures/entity'
parts = {p['name']: p for p in geo['parts']}
assert len(parts) == len(geo['parts'])
m = venom_model()
assert m.to_json() == geo, 'Geometry JSON must match generator'
tx = m.texels()
position, normals = m.world(tx)
assert np.isfinite(position).all() and np.isfinite(normals).all()

# The vanilla pose layer, jaws, tongue and wisp chains keep the same attachment points.
for name in ('head','body','right_arm','left_arm','right_leg','left_leg'):
    assert parts[name]['parent'] is None
    assert parts[name]['pivot'] == {
        'head':[0,0,0], 'body':[0,0,0], 'right_arm':[-5,2,0], 'left_arm':[5,2,0],
        'right_leg':[-1.9,12,0],'left_leg':[1.9,12,0],
    }[name]
assert parts['jaw']['parent'] == 'head' and parts['jaw']['pivot'] == [0,-1,3.5]
for i in range(5):
    assert parts[f'tongue{i}']['parent'] == (f'tongue{i-1}' if i else 'head')
    for j in range(3):
        assert parts[f'wisp{i}_{j}']['parent'] == (f'wisp{i}_{j-1}' if j else 'body')
for i in range(2):
    assert parts[f'head_fang_{i}']['parent'] == 'head'
    assert parts[f'jaw_fang_{i}']['parent'] == 'jaw'

cubes = [cube for part in geo['parts'] for cube in part['cubes']]
assert len(cubes) <= 96  # no new full-pass quad load
w, h = geo['texture']
for cube in cubes:
    x,y = cube['uv']
    a,b,d = cube['s']
    assert 0 <= x < x+2*(a+d) <= w and 0 <= y < y+b+d <= h
    assert all(size+2*inflation > 0 for size,inflation in zip(cube['s'],cube['inf']))

def read(path):
    with Image.open(path) as im:
        assert im.mode == 'RGBA' and im.size == (w*m.px,h*m.px)
        return np.array(im)

base, normals_map, specular_map, glow = [read(textures/f'venom{s}.png') for s in ('','_n','_s','_eyes')]
paint = (tx['py'],tx['px'])
assert (base[paint][:,3] == 255).all()
assert (normals_map[paint][:,3] == 255).all()
assert (specular_map[paint][:,1] != 0).all()
prev = np.zeros_like(base[:,:,3], dtype=bool)
for i in range(1,12):
    mask = read(textures/'transition'/f'venom_{i:02d}.png')[:,:,3] > 0
    assert np.all(~prev | mask) and np.any(mask & ~prev), f'Dissolve wave at {i}'
    prev = mask
assert np.all(~prev | (base[:,:,3] > 0)) and np.any((base[:,:,3]>0)&~prev)

# Eye-mask coordinates are those of the first cranium cube only and span both eyes.
cranium = tx['mat'] == tx['mats'].index('cranium')
eye = np.zeros_like(prev)
eye[tx['py'][cranium],tx['px'][cranium]]=True
mask = glow[:,:,3] > 0
assert np.all(~mask | eye) and np.count_nonzero(mask) > 100
eye_texels = mask[paint] & cranium
assert np.count_nonzero(position[eye_texels,0] < 0) > 75
assert np.count_nonzero(position[eye_texels,0] > 0) > 75
mats = Counter(tx['mats'][i] for i in tx['mat'])
assert mats['fang_tip'] > 0 and mats['fang_tip_up'] > 0 and mats['muscle'] > 0
print(f'OK: {len(parts)} parts / {len(cubes)} cubes; vanilla pivots, bilateral eye mask, {len(tx["px"])} UV samples and 15 aligned texture sheets.')
