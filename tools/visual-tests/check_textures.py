"""Asset invariants for the optimized eye draw and braided vanilla/LabPBR material."""
from pathlib import Path
import json
from PIL import Image

assets = Path(__file__).resolve().parents[2] / "src/main/resources/assets/venom"
tex = assets / "textures/entity"
geo = json.loads((assets / "geo/venom.json").read_text())
cranium = next(p for p in geo["parts"] if p["name"] == "head")["cubes"][0]
count = sum(len(p["cubes"]) for p in geo["parts"])
with Image.open(tex / "venom_eyes.png") as eye:
    x, y = cranium["uv"]
    w, h, d = cranium["s"]
    sx, sy = (n/a for n, a in zip(eye.size, geo["texture"]))
    x0, y0, x1, y1 = eye.getchannel("A").getbbox()
    assert x*sx <= x0 < x1 <= (x+2*(w+d))*sx
    assert y*sy <= y0 < y1 <= (y+d+h)*sy
for suffix in ("", "_n", "_s"):
    with Image.open(tex / f"tendril{suffix}.png") as asset:
        assert asset.size == (64,256) and asset.mode == "RGBA"
        assert asset.getchannel("A").getextrema() == (255,255)
print(f"OK: eye mask contained in single cranium cube out of {count}; all 3 tendril maps matched.")
