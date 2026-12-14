"""Farms' material textures: minerals, crystals, nitrate dust and the ore overlays.

Style B of the material-texture pick (owner decision 2026-12-14): own 16 x 16 art in vanilla's conventions, every pixel
placed by hand in the grids below. Items use a 5-shade hue-shifted ramp (o outline, d dark, m mid, l light, h highlight),
light from the top left, no dithering or noise. Ore overlays are cutout layers over the vanilla host block (the model
names minecraft:block/stone and the like, so no Mojang pixels ship): irregular clusters in 4 shades (1 dark .. 4
highlight). Metals (ingots, nuggets, raw ores) have no textures here: they are vanilla's tinted per item.

    pip install pillow
    python farms/neoforge/src/textures/materials.py [--out DIR]
"""
import argparse
import os

from PIL import Image

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../../common/src/main/resources/assets/maxtech_farms/textures"))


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


# A powder heap with a second, smaller mound on its right (nitrate dust).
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

# Three pointed spikes on one foot (the mineral vat's crystals; tiers differ by colour).
CLUSTER = [
    "................",
    ".........o......",
    "........oho.....",
    "........ohlo....",
    ".......ohlmo....",
    ".......ohlmdo...",
    ".......ohlmdo...",
    "..o....ohlmdo...",
    ".oho..ohllmdo...",
    ".ohmo.ohlmmdo.o.",
    "..ohmoohlmmdooho",
    "..ohlmohlmddomdo",
    "...ohlmhlmdmmdo.",
    "...ohmmlmmddddo.",
    "....oddddddddo..",
    ".....oooooooo...",
]

# Three salt cubes (void salt).
SALT = [
    "................",
    "................",
    "................",
    "......oooo......",
    ".....ohhllo.....",
    "....ohhllllo....",
    "....ommlllddo...",
    "...oommmmdddo...",
    "..ohhllomdddoo..",
    ".ohhllllooddhlo.",
    ".ommlllddoohllmo",
    ".ommmmddddommdd.",
    ".ommmmdddoommddo",
    "..oommdddoommddo",
    "....oooooooooo..",
    "................",
]

# A rough rock lump (phosphorite).
NODULE = [
    "................",
    "................",
    "................",
    ".....ooo........",
    "....ohhlo.ooo...",
    "...ohhhllohllo..",
    "..ohhhllllllmmo.",
    "..ohllllllmmmdo.",
    ".ohllllmmmmmddo.",
    ".ollllmmmmmdddo.",
    ".olmmmmmmdmddo..",
    "..ommmmmmdddddo.",
    "..oodmmdddddoo..",
    "....oodddooo....",
    "......ooo.......",
    "................",
]

# Metal ores: rounded lumps of different sizes, as vanilla's iron.
ORE_BLOB = [
    "................",
    "................",
    "..233.......23..",
    ".23432.....2431.",
    "..1221....231...",
    "..........11....",
    "................",
    "......32........",
    "......2312......",
    ".......121......",
    "............233.",
    ".23........24321",
    "2431........11..",
    ".12.33..........",
    "....2431........",
    ".....11.........",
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
    "nitrate_dust": ("#6d6a78", "#a9a6b4", "#cfcdd6", "#e8e8ee", "#fbfbff"),
    "dull_crystal": ("#3a4842", "#5e706a", "#82948c", "#a7b6ae", "#cfdad4"),
    "clear_crystal": ("#1c5a5a", "#2f9290", "#52c4bc", "#8ce6dc", "#d6fff8"),
    "radiant_crystal": ("#4a2470", "#7c46b0", "#a873da", "#cca4f0", "#f4e4ff"),
    "void_salt": ("#2a1446", "#55307e", "#7a4ea8", "#a47ad0", "#d2b4f0"),
    "phosphorite": ("#5c5a2a", "#959044", "#bdb864", "#dbd78e", "#f2f0c2"),
}

ORE_RAMPS = {
    "zinc": ("#46525f", "#7890a6", "#a8c2d4", "#e0eef6"),
    "phosphorite": ("#7e6a2e", "#bca24c", "#ddc878", "#f6ecb2"),
    "cinderite": ("#6a200c", "#c04c18", "#f08a30", "#ffd070"),
    "vitrium": ("#164e34", "#2a8f56", "#4fc982", "#a6f4c4"),
    "void_salt": ("#3a1e5c", "#673c9c", "#9a6ad0", "#cdaaf0"),
}


def glow(overlay, ramp):
    """Vitrium's full-bright layer: only its overlay's light and highlight pixels."""
    keep = {hx(ramp[2]), hx(ramp[3])}
    out = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            p = overlay.getpixel((x, y))
            if p[3] and p[:3] in keep:
                out.putpixel((x, y), p)
    return out


def outputs():
    r = ITEM_RAMPS
    o = {"item/nitrate_dust": item(DUST, r["nitrate_dust"]), "item/void_salt": item(SALT, r["void_salt"]),
         "item/phosphorite": item(NODULE, r["phosphorite"])}
    for name in ("dull_crystal", "clear_crystal", "radiant_crystal"):
        o["item/" + name] = item(CLUSTER, r[name])
    # Deepslate variants are the stone layout mirrored, as vanilla shifts its deepslate ores.
    o["block/zinc_ore_overlay"] = ore(ORE_BLOB, ORE_RAMPS["zinc"])
    o["block/deepslate_zinc_ore_overlay"] = ore(ORE_BLOB, ORE_RAMPS["zinc"], mirror=True)
    o["block/phosphorite_ore_overlay"] = ore(ORE_NODULE, ORE_RAMPS["phosphorite"])
    o["block/deepslate_phosphorite_ore_overlay"] = ore(ORE_NODULE, ORE_RAMPS["phosphorite"], mirror=True)
    o["block/cinderite_ore_overlay"] = ore(ORE_BLOB, ORE_RAMPS["cinderite"], mirror=True)
    o["block/void_salt_ore_overlay"] = ore(ORE_NODULE, ORE_RAMPS["void_salt"], mirror=True)
    vitrium = ore(ORE_STREAK, ORE_RAMPS["vitrium"])
    o["block/deepslate_vitrium_ore_overlay"] = vitrium
    o["block/deepslate_vitrium_ore_glow"] = glow(vitrium, ORE_RAMPS["vitrium"])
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
