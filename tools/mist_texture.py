"""Draws the mist puffs a fall raises: four soft white billows in a 2x2 sheet.

    python tools/mist_texture.py

Each puff is white throughout, so the game can tint it with the light it stands in; only its opacity varies, as
layered noise inside a round falloff, cut to three steps with a ragged outline. The game draws no particle fainter
than a tenth, which would shear a smooth gradient off at a hard round edge: stepped, the puff keeps its own outline
and dissolves a step at a time as it thins. A puff two blocks across has the pixels of a 32-pixel block.
The result is the same every run.
"""
import math
import random
from pathlib import Path

from PIL import Image

SIDE = 64
OUT = Path(__file__).resolve().parent.parent / "civilization-mod/src/main/resources/assets/civilization/textures/particle/mist.png"


def noise(rng, cells):
    """Smooth noise SIDE pixels square from a grid of this many random cells a side."""
    grid = Image.new("L", (cells, cells))
    grid.putdata([rng.randrange(256) for _ in range(cells * cells)])
    return grid.resize((SIDE, SIDE), Image.BICUBIC).load()


def puff(seed):
    rng = random.Random(seed)
    layers = [(noise(rng, cells), weight) for cells, weight in ((3, .4), (6, .25), (12, .2), (32, .15))]
    alpha = Image.new("L", (SIDE, SIDE))
    pixels = alpha.load()
    for y in range(SIDE):
        for x in range(SIDE):
            billow = sum(layer[x, y] / 255 * weight for layer, weight in layers)
            # The noise pushes the puff's edge in and out, so no two are the same round
            away = math.hypot(x + .5 - SIDE / 2, y + .5 - SIDE / 2) / (SIDE * .4) + (.5 - billow) * .9
            thick = min(1, max(0, (1 - away) / .5)) * (.5 + .5 * billow)
            pixels[x, y] = round(255 * next(step for least, step in ((.62, 1), (.4, .72), (.2, .45), (0, 0)) if thick >= least))
    return alpha


sheet = Image.new("RGBA", (SIDE * 2, SIDE * 2), (255, 255, 255, 0))
for k in range(4):
    sheet.paste(Image.merge("RGBA", (*[Image.new("L", (SIDE, SIDE), 255)] * 3, puff(k))), (k % 2 * SIDE, k // 2 * SIDE))
OUT.parent.mkdir(parents=True, exist_ok=True)
sheet.save(OUT)
print(OUT)
