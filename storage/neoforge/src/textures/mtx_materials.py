"""Storage's material textures: gems, dusts and ore overlays (lumen quartz, ember quartz, data and void crystal, tantalite).

Style B of the material-texture pick (owner decision 2026-12-14): own 16 x 16 art in vanilla's conventions, every pixel
placed by hand in the grids below. Items use a 5-shade hue-shifted ramp (o outline, d dark, m mid, l light, h highlight),
light from the top left, no dithering or noise. Ore overlays are cutout layers over the vanilla host block (the model
names minecraft:block/stone and the like, so no Mojang pixels ship): irregular clusters in 4 shades (1 dark .. 4
highlight). Metals (ingots, nuggets, raw ores) have no textures here: they are vanilla's tinted per item.

    pip install pillow
    python storage/neoforge/src/textures/mtx_materials.py [--out DIR]
"""
import argparse
import os

from PIL import Image

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../../common/src/main/resources/assets/maxtech_storage/textures"))


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5))


def paint(rows, palette):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows)
    im = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), hx(palette[ch]) + (255,))
    return im


def item(rows, ramp):
    return paint(rows, dict(zip("odmlh", ramp)))


def ore(rows, ramp, mirror=False):
    im = paint(rows, dict(zip("1234", ramp)))
    return im.transpose(Image.FLIP_LEFT_RIGHT) if mirror else im


# A powder heap with a second, smaller mound on its right.
DUST = [
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
    ".......oo.......",
    "......ohho......",
    ".....ohlllo.....",
    "....ohlhllmo....",
    "...ohllllmlmo...",
    "..ohhllmllmmdo..",
    ".ohllllmmmdmddo.",
    ".olmllmmdmmdddo.",
    ".ommmmmdddddddo.",
    "..ooooooooooooo.",
]

# Three quartz prisms with slanted tops (lumen and ember quartz).
QUARTZ = [
    "................",
    "..........oo....",
    ".........ohho...",
    "........ohlmdo..",
    ".......ohllmdo..",
    ".oo....ohlmdo...",
    "ohho..ohllmdo...",
    "ohlmo.ohlmdo..o.",
    ".ohmo.ohlmdo.oho",
    ".ohlmoohlmdoohlo",
    ".ohlmoohlmdoohmo",
    "..ohlmohlmdohmdo",
    "..ohlmhlmdohmdo.",
    "..ohmmhlmdommdo.",
    "...oooooooooooo.",
    "................",
]

# One leaning prism with a chisel tip (data and void crystal).
SHARD = [
    "................",
    "..........oo....",
    ".........ohho...",
    "........ohhlmo..",
    "........ohllmdo.",
    ".......ohhlmmdo.",
    ".......ohllmddo.",
    "......ohhlmmdo..",
    "......ohllmddo..",
    ".....ohhlmmdo...",
    ".....ohllmddo...",
    "....ohhlmmdo....",
    "....ohllmddo....",
    "....ommmddo.....",
    ".....ooooo......",
    "................",
]

# Quartz-like ores: short diagonal streaks.
ORE_STREAK = [
    "................",
    ".........34.....",
    "........341.....",
    ".3.....231......",
    ".43....11.......",
    "..31............",
    "..21.......4....",
    "..........431...",
    "....43....321...",
    ".....431...1....",
    ".....221........",
    "...........3....",
    ".3........443...",
    ".43........21...",
    "..21............",
    "................",
]

# Mineral ores: nodules.
ORE_NODULE = [
    "................",
    ".......2332.....",
    "......244321....",
    "..2....1322.....",
    ".231....11......",
    ".12..........23.",
    "............2431",
    "............131.",
    "...233..........",
    "..24331.........",
    "..23321....32...",
    "...111....2442..",
    "..........1331..",
    "...........11...",
    "..23............",
    "..121...........",
]

ITEM_RAMPS = {
    "lumen_quartz_dust": ("#1b5a6e", "#3a98b4", "#68cde2", "#9be8f4", "#d8fcff"),
    "silicon_kerf": ("#3f4656", "#6d7889", "#97a3b3", "#bcc6d2", "#e2e8ee"),
    "tantalum_dust": ("#2c303c", "#535a6c", "#767e92", "#9aa2b4", "#c3c9d6"),
    "niobium_dust": ("#46406e", "#7a74a8", "#a29ed0", "#c6c2e8", "#ebe8ff"),
    "lumen_quartz": ("#1b5a6e", "#3a98b4", "#68cde2", "#a4ecf6", "#e4feff"),
    "ember_quartz": ("#6e2c0e", "#b85a1c", "#e88a38", "#f8b868", "#fff0c4"),
    "data_crystal": ("#1f3478", "#3a62bc", "#5e8ce6", "#90b6f8", "#d4e6ff"),
    "void_crystal": ("#2e1650", "#5a3092", "#8458c4", "#ad88e2", "#e0ccff"),
}

ORE_RAMPS = {
    "lumen_quartz": ("#1b6274", "#38a6c0", "#7fe0f0", "#d2fbff"),
    "tantalite": ("#3e2620", "#6e4538", "#9c6a56", "#c99a82"),
    "ember_quartz": ("#7a3410", "#c8661e", "#f5a050", "#ffe3a8"),
}


def outputs():
    r = ITEM_RAMPS
    o = {}
    for name in ("lumen_quartz_dust", "silicon_kerf", "tantalum_dust", "niobium_dust"):
        o["item/" + name] = item(DUST, r[name])
    o["item/lumen_quartz"] = item(QUARTZ, r["lumen_quartz"])
    o["item/ember_quartz"] = item(QUARTZ, r["ember_quartz"])
    o["item/data_crystal"] = item(SHARD, r["data_crystal"])
    o["item/void_crystal"] = item(SHARD, r["void_crystal"])
    # One overlay serves the stone and the deepslate lumen quartz ore.
    o["block/lumen_quartz_ore_overlay"] = ore(ORE_STREAK, ORE_RAMPS["lumen_quartz"])
    o["block/ember_quartz_ore_overlay"] = ore(ORE_STREAK, ORE_RAMPS["ember_quartz"], mirror=True)
    o["block/tantalite_ore_overlay"] = ore(ORE_NODULE, ORE_RAMPS["tantalite"])
    return o


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=ROOT, help="the mod's textures folder (default: the repository's)")
    out = parser.parse_args().out
    for path, img in outputs().items():
        target = os.path.join(out, path + ".png")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        img.save(target)
    print("wrote", len(outputs()), "textures to", out)


if __name__ == "__main__":
    main()
