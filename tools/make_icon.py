"""Optic Music launcher icon in the Black Glass style.
Reuses the owner's Black Glass generator (~/build/icon-glass/gen.py: same glass tile, palette and
glyph shading as the icon pack) with a hand-drawn play-button glyph in Lawnicons line weight.
Writes res/drawable-nodpi/ic_bg.png, ic_fg.png, ic_mono.png and icon-512.png (preview)."""
import os, sys
import numpy as np
from PIL import Image, ImageDraw
GLASS = os.path.expanduser("~/build/icon-glass")
sys.path.insert(0, GLASS)
import gen

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(HERE, "res", "drawable-nodpi")
S, SS = 432, 4


def play_glyph():
    """Ring + outlined play triangle, 13 px strokes at 432 (the pack's outline weight), round joins."""
    B = S * SS
    im = Image.new("L", (B, B), 0)
    d = ImageDraw.Draw(im)
    c, w = B / 2, 13 * SS
    r = 82 * SS
    d.ellipse([c - r, c - r, c + r, c + r], outline=255, width=w)
    # triangle, optically centred (shifted right), drawn as round-joined polyline
    tx = c + 6 * SS
    pts = [(tx - 27 * SS, c - 37 * SS), (tx + 35 * SS, c), (tx - 27 * SS, c + 37 * SS)]
    for i in range(3):
        d.line([pts[i], pts[(i + 1) % 3]], fill=255, width=w)
    for x, y in pts:
        d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=255)
    return np.asarray(im.resize((S, S), Image.LANCZOS), np.float32) / 255


def main():
    gen.PAL = gen.wallpaper_palette(os.path.join(GLASS, "wall.png"))
    tile, mask = gen.glass_tile()
    g = play_glyph()
    fg = gen.glyph_render(g)
    # the pack's tile is translucent (wallpaper shows through); an app's own adaptive background
    # must be opaque and full-bleed, so lay the same glass shading over black across the whole layer
    dark, deep = gen.PAL[0], gen.PAL[1]
    yy = np.mgrid[0:S, 0:S][0].astype(np.float32)
    v = np.clip((yy - 72) / 288, 0, 1)[..., None]
    base = (deep[None, None] * (1 - v) + dark[None, None] * v) * 0.55
    bg = Image.fromarray(np.dstack([base, np.full((S, S), 255)]).astype(np.uint8), "RGBA")
    bg.alpha_composite(tile)
    bg.convert("RGB").save(os.path.join(OUT, "ic_bg.png"))
    fg.save(os.path.join(OUT, "ic_fg.png"))
    mono = np.dstack([np.full((S, S, 3), 255, np.uint8), (g * 255).astype(np.uint8)])
    Image.fromarray(mono, "RGBA").save(os.path.join(OUT, "ic_mono.png"))
    # 512 px preview: masked squircle on the launcher's dark backdrop
    flat = bg.copy(); flat.alpha_composite(fg)
    a = np.asarray(flat).copy(); a[..., 3] = np.asarray(mask)
    icon = Image.fromarray(a, "RGBA").crop((72, 72, 360, 360)).resize((512, 512), Image.LANCZOS)
    prev = Image.new("RGBA", (512, 512), (0, 0, 0, 0)); prev.alpha_composite(icon)
    prev.save(os.path.join(HERE, "icon-512.png"))
    print("icon ->", os.path.join(HERE, "icon-512.png"))


if __name__ == "__main__":
    main()
