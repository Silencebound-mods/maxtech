# Farms texture generators

`materials.py` draws Farms' material textures in style B of the material-texture pick (owner decision 2026-12-14):
own 16 x 16 art in vanilla's conventions, every pixel placed by hand in its grids, 5-shade hue-shifted ramps, no noise.
It writes the mineral, crystal and dust items and the ore overlays (cutout layers over the vanilla host block the ore
models name, so no Mojang pixels ship) and overwrites the PNGs under
`farms/common/src/main/resources/assets/maxtech_farms/textures`. Metals (ingots, nuggets, raw ores) have no textures:
their models draw vanilla's iron textures tinted per item (`MetalLooks`). Outside the jar: this folder is not a
resource directory.

    pip install pillow
    python farms/neoforge/src/textures/materials.py [--out DIR]
