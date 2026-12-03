#!/usr/bin/env python3
"""Every MaxTech GUI icon in the minimal line style (owner decision 2026-12-03, GUI polish section f): 1 px strokes in
one colour on a 16 x 16 grid inside a centred 14 x 14 area, no outline or shading, at most one small detail in a second,
dimmer tone; symmetric icons are mirrored exactly, and even spacing wins over half-pixel centring.

- ``terminal/rail_*``, ``terminal/tab_*``, ``terminal/view_*`` (Storage) and ``accent/icon_*`` (Lib): white with a grey
  detail, so the screen tints them with the GUI theme's colour.
- ``info/*`` (Storage) and Lib's ``info/energy``: the Jade overlay icons, 8 x 8, drawn untinted, so they carry their
  colour: teal, or the status colour for the status dots, whose colour is their meaning.

An icon is a list of rows: ``x`` is the stroke, ``y`` the detail, anything else is clear. ``--check`` writes nothing and
exits 1 if a drawing breaks the rules above or a committed PNG differs (``TextureKitTest`` runs it); ``--sheet FILE``
writes a contact sheet (needs Pillow).

Usage: python mtx_gui_icons.py [--check] [--list] [--sheet FILE]
"""
import argparse
import sys

from texture_kit import ROOT, TEXTURES, Canvas, matches, write_png

WHITE = (255, 255, 255, 255)
DETAIL = (140, 140, 140, 255)
TEAL = (63, 195, 224, 255)
TEAL_DETAIL = (31, 127, 150, 255)
STATUS = {
    "good": (85, 196, 106, 255),
    "warn": (224, 160, 48, 255),
    "bad": (216, 80, 74, 255),
    "dim": (138, 154, 163, 255),
}


def mirror(rows):
    """The rows mirrored left to right."""
    return [r[::-1] for r in rows]


# ---- 16 x 16 screen icons (terminal rail and tabs) ----

ITEMS = [
    "................",
    "................",
    ".xxxxxxxxxxxxxx.",
    ".x............x.",
    ".x............x.",
    ".x............x.",
    ".xxxxxxxxxxxxxx.",
    ".x.....yy.....x.",
    ".x.....yy.....x.",
    ".x............x.",
    ".x............x.",
    ".x............x.",
    ".x............x.",
    ".xxxxxxxxxxxxxx.",
    "................",
    "................",
]
CRAFTING = [
    "................",
    ".xxxxxxxxxxxxxx.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".xxxxxxxxxxxxxx.",
    ".x...x....x...x.",
    ".x...x.yy.x...x.",
    ".x...x.yy.x...x.",
    ".x...x....x...x.",
    ".xxxxxxxxxxxxxx.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".xxxxxxxxxxxxxx.",
    "................",
]
NETWORK = [
    "................",
    ".....xxxxxx.....",
    ".....x....x.....",
    ".....x.yy.x.....",
    ".....xxxxxx.....",
    "......x..x......",
    "......x..x......",
    "...xxxx..xxxx...",
    "...x........x...",
    "...x........x...",
    ".xxxxx....xxxxx.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".x...x....x...x.",
    ".xxxxx....xxxxx.",
    "................",
]
AUTOMATION = [
    "................",
    "......xxxx......",
    "..xx.x....x.xx..",
    ".x..xx....xx..x.",
    ".x............x.",
    "..x..........x..",
    ".x.....xx.....x.",
    ".x....x..x....x.",
    ".x....x..x....x.",
    ".x.....xx.....x.",
    "..x..........x..",
    ".x............x.",
    ".x..xx....xx..x.",
    "..xx.x....x.xx..",
    "......xxxx......",
    "................",
]
# Owner pick A: three narrowing lines, 4 px apart (even spacing wins over centring by half a pixel).
FILTER = [
    "................",
    "................",
    "................",
    ".xxxxxxxxxxxxxx.",
    "................",
    "................",
    "................",
    "...xxxxxxxxxx...",
    "................",
    "................",
    "................",
    ".....xxxxxx.....",
    "................",
    "................",
    "................",
    "................",
]
SEARCH = [
    "................",
    ".....xxx........",
    "...xx...xx......",
    "..x..y....x.....",
    "..x.y.....x.....",
    ".x.y.......x....",
    ".x.........x....",
    ".x.........x....",
    "..x.......x.....",
    "..x.......x.....",
    "...xx...xxx.....",
    ".....xxx...xx...",
    "............xx..",
    ".............xx.",
    "..............x.",
    "................",
]
# The lens with a plus in the detail tone: save the current search.
SAVE_SEARCH = [
    "................",
    ".....xxx........",
    "...xx...xx......",
    "..x.......x.....",
    "..x...y...x.....",
    ".x....y....x....",
    ".x..yyyyy..x....",
    ".x....y....x....",
    "..x...y...x.....",
    "..x.......x.....",
    "...xx...xxx.....",
    ".....xxx...xx...",
    "............xx..",
    ".............xx.",
    "..............x.",
    "................",
]
# Three sliders 5 px apart with knobs of one size.
SETTINGS = [
    "................",
    "...xxx..........",
    ".xxxxxxxxxxxxxx.",
    "...xxx..........",
    "................",
    "................",
    "..........xxx...",
    ".xxxxxxxxxxxxxx.",
    "..........xxx...",
    "................",
    "................",
    "......xxx.......",
    ".xxxxxxxxxxxxxx.",
    "......xxx.......",
    "................",
    "................",
]
RECIPE = [
    "................",
    "................",
    ".xxxxx....xxxxx.",
    ".x....xxxx....x.",
    ".x.....yy.....x.",
    ".x.....yy.....x.",
    ".x.xxx.yy.xxx.x.",
    ".x.....yy.....x.",
    ".x.....yy.....x.",
    ".x.xxx.yy.xxx.x.",
    ".x.....yy.....x.",
    ".x.....yy.....x.",
    ".xxxxx.yy.xxxxx.",
    "......xxxx......",
    "................",
    "................",
]
JOBS = [
    "................",
    "......xxxx......",
    "....xx....xx....",
    "...x........x...",
    "..x....x.....x..",
    "..x....x.....x..",
    ".x.....x......x.",
    ".x.....xx.....x.",
    ".x.....xxxx...x.",
    ".x............x.",
    "..x..........x..",
    "..x..........x..",
    "...x........x...",
    "....xx....xx....",
    "......xxxx......",
    "................",
]
# The clock with its top left open and an arrow turning back: the network's history.
HISTORY = [
    "................",
    "......xxxx......",
    "..y.......xx....",
    "..yy........x...",
    "..yyy..x.....x..",
    "..yyyy.x.....x..",
    ".x.....x......x.",
    ".x.....xx.....x.",
    ".x.....xxxx...x.",
    ".x............x.",
    "..x..........x..",
    "..x..........x..",
    "...x........x...",
    "....xx....xx....",
    "......xxxx......",
    "................",
]
# A 3 x 3 field of slots, one holding something: the terminal's grid.
GRID = [
    "................",
    ".xxxx.xxxx.xxxx.",
    ".x..x.x..x.x..x.",
    ".x..x.x..x.x..x.",
    ".xxxx.xxxx.xxxx.",
    "................",
    ".xxxx.xxxx.xxxx.",
    ".x..x.xyyx.x..x.",
    ".x..x.xyyx.x..x.",
    ".xxxx.xxxx.xxxx.",
    "................",
    ".xxxx.xxxx.xxxx.",
    ".x..x.x..x.x..x.",
    ".x..x.x..x.x..x.",
    ".xxxx.xxxx.xxxx.",
    "................",
]
# Lines with a dot each: the network log.
LOG = [
    "................",
    "................",
    "................",
    ".yy..xxxxxxxxxx.",
    "................",
    "................",
    ".yy..xxxxxxxxxx.",
    "................",
    "................",
    ".yy..xxxxxxxxxx.",
    "................",
    "................",
    ".yy..xxxxxxx....",
    "................",
    "................",
    "................",
]
# Three crates stacked: what stock keepers keep.
STOCK = [
    "................",
    "....xxxxxxxx....",
    "....x......x....",
    "....x..yy..x....",
    "....x......x....",
    "....xxxxxxxx....",
    "................",
    ".xxxxxx..xxxxxx.",
    ".x....x..x....x.",
    ".x....x..x....x.",
    ".x....x..x....x.",
    ".x....x..x....x.",
    ".x....x..x....x.",
    ".xxxxxx..xxxxxx.",
    "................",
    "................",
]
# A clipboard with lines: the order list.
ORDER = [
    "................",
    ".....xxxxxx.....",
    "..xxxx....xxxx..",
    "..x..xxxxxx..x..",
    "..x..........x..",
    "..x..........x..",
    "..x..yyyyyy..x..",
    "..x..........x..",
    "..x..yyyyyy..x..",
    "..x..........x..",
    "..x..yyyyyy..x..",
    "..x..........x..",
    "..x..........x..",
    "..xxxxxxxxxxxx..",
    "................",
    "................",
]
# A crate with an arrow rising out of it: export.
EXPORT = [
    "................",
    ".......xx.......",
    "......xxxx......",
    ".....x.xx.x.....",
    "....x..xx..x....",
    ".......xx.......",
    ".......xx.......",
    ".xxxxx.xx.xxxxx.",
    ".x............x.",
    ".x............x.",
    ".x....yyyy....x.",
    ".x............x.",
    ".x............x.",
    ".xxxxxxxxxxxxxx.",
    "................",
    "................",
]
# Collapse: a bar on the left and an arrow pointing at it; expand is its mirror.
COLLAPSE = [
    "................",
    "................",
    "................",
    "..x....x........",
    "..x...x.........",
    "..x..x..........",
    "..x.x...........",
    "..xxxxxxxxxxxx..",
    "..x.x...........",
    "..x..x..........",
    "..x...x.........",
    "..x....x........",
    "................",
    "................",
    "................",
    "................",
]

# ---- 10 x 10 view buttons ----

VIEW_ALL = [
    "..........",
    ".xxxx.xxxx",
    ".x..x.x..x",
    ".x..x.x..x",
    ".xxxx.xxxx",
    "..........",
    ".xxxx.xxxx",
    ".x..x.xyyx",
    ".x..x.xyyx",
    ".xxxx.xxxx",
]
VIEW_ITEMS = [
    "..........",
    "xxxxxxxxxx",
    "x........x",
    "xxxxxxxxxx",
    "x...yy...x",
    "x........x",
    "x........x",
    "x........x",
    "xxxxxxxxxx",
    "..........",
]
VIEW_FLUIDS = [
    "....xx....",
    "....xx....",
    "...x..x...",
    "...x..x...",
    "..x....x..",
    ".x......x.",
    ".x.y....x.",
    ".x..y...x.",
    "..x....x..",
    "...xxxx...",
]

# ---- 7 x 7 Lib demo icons ----

BOLT = [
    "....x..",
    "...x...",
    "..x....",
    ".xxxxx.",
    "....x..",
    "...x...",
    "..x....",
]
CHIP = [
    ".x.x.x.",
    "xxxxxxx",
    ".x...x.",
    "xx.y.xx",
    ".x...x.",
    "xxxxxxx",
    ".x.x.x.",
]
CLOCK = [
    "..xxx..",
    ".x...x.",
    "x..x..x",
    "x..xx.x",
    "x.....x",
    ".x...x.",
    "..xxx..",
]
EYE = [
    ".......",
    "..xxx..",
    ".x...x.",
    "x..y..x",
    ".x...x.",
    "..xxx..",
    ".......",
]

# ---- 8 x 8 Jade overlay icons (untinted) ----

ENERGY = [
    "....x...",
    "...x....",
    "..x.....",
    ".xxxxxx.",
    ".....x..",
    "....x...",
    "...x....",
    "........",
]
CHANNELS = [
    "........",
    "xxxxxxxx",
    "........",
    "xxxxxxxx",
    "........",
    "xxxxyyyy",
    "........",
    "........",
]
PORT_IMPORT = [
    "...xx...",
    "...xx...",
    "...xx...",
    ".x.xx.x.",
    "..xxxx..",
    "...xx...",
    "........",
    "xxxxxxxx",
]
PORT_EXPORT = [
    "...xx...",
    "..xxxx..",
    ".x.xx.x.",
    "...xx...",
    "...xx...",
    "...xx...",
    "........",
    "xxxxxxxx",
]
PORT_STORAGE = [
    "xxxxxxxx",
    "x......x",
    "x.xxxx.x",
    "x.x..x.x",
    "x.x..x.x",
    "x.xxxx.x",
    "x......x",
    "xxxxxxxx",
]
STATUS_DOT = [
    "..xxxx..",
    ".x....x.",
    "x..xx..x",
    "x.xxxx.x",
    "x.xxxx.x",
    "x..xx..x",
    ".x....x.",
    "..xxxx..",
]
SWITCH_ON = [
    "........",
    "........",
    "xxxxxxxx",
    "x...xxxx",
    "x...xxxx",
    "xxxxxxxx",
    "........",
    "........",
]
SWITCH_OFF = [
    "........",
    "........",
    "xxxxxxxx",
    "xxxx...x",
    "xxxx...x",
    "xxxxxxxx",
    "........",
    "........",
]

# Every icon: (path relative to textures/, rows, stroke colour, detail colour, mirrored left to right); ``lib/`` paths
# go to Lib's textures.
SCREEN = (WHITE, DETAIL)
ICONS = [
    ("gui/sprites/terminal/rail_items", ITEMS, *SCREEN, True),
    ("gui/sprites/terminal/rail_crafting", CRAFTING, *SCREEN, True),
    ("gui/sprites/terminal/rail_network", NETWORK, *SCREEN, True),
    ("gui/sprites/terminal/rail_automation", AUTOMATION, *SCREEN, True),
    ("gui/sprites/terminal/rail_filter", FILTER, *SCREEN, True),
    ("gui/sprites/terminal/rail_searches", SEARCH, *SCREEN, False),
    ("gui/sprites/terminal/rail_save_search", SAVE_SEARCH, *SCREEN, False),
    ("gui/sprites/terminal/rail_collapse", COLLAPSE, *SCREEN, False),
    ("gui/sprites/terminal/rail_expand", mirror(COLLAPSE), *SCREEN, False),
    ("gui/sprites/terminal/tab_book", RECIPE, *SCREEN, True),
    ("gui/sprites/terminal/tab_export", EXPORT, *SCREEN, True),
    ("gui/sprites/terminal/tab_grid", GRID, *SCREEN, True),
    ("gui/sprites/terminal/tab_history", HISTORY, *SCREEN, False),
    ("gui/sprites/terminal/tab_jobs", JOBS, *SCREEN, False),
    ("gui/sprites/terminal/tab_log", LOG, *SCREEN, False),
    ("gui/sprites/terminal/tab_order", ORDER, *SCREEN, True),
    ("gui/sprites/terminal/tab_stock", STOCK, *SCREEN, True),
    ("gui/sprites/terminal/view_all", VIEW_ALL, *SCREEN, False),
    ("gui/sprites/terminal/view_items", VIEW_ITEMS, *SCREEN, True),
    ("gui/sprites/terminal/view_fluids", VIEW_FLUIDS, *SCREEN, False),
    ("lib/gui/sprites/accent/icon_bolt", BOLT, *SCREEN, False),
    ("lib/gui/sprites/accent/icon_chip", CHIP, *SCREEN, True),
    ("lib/gui/sprites/accent/icon_clock", CLOCK, *SCREEN, False),
    ("lib/gui/sprites/accent/icon_eye", EYE, *SCREEN, True),
    ("lib/gui/sprites/info/energy", ENERGY, TEAL, TEAL_DETAIL, False),
    ("gui/sprites/info/channels", CHANNELS, TEAL, TEAL_DETAIL, False),
    ("gui/sprites/info/port_import", PORT_IMPORT, TEAL, TEAL_DETAIL, True),
    ("gui/sprites/info/port_export", PORT_EXPORT, TEAL, TEAL_DETAIL, True),
    ("gui/sprites/info/port_storage", PORT_STORAGE, TEAL, TEAL_DETAIL, True),
    ("gui/sprites/info/switch_on", SWITCH_ON, TEAL, TEAL_DETAIL, False),
    ("gui/sprites/info/switch_off", SWITCH_OFF, STATUS["dim"], STATUS["dim"], False),
] + [(f"gui/sprites/info/status_{tone}", STATUS_DOT, colour, colour, True) for tone, colour in STATUS.items()]

LIB_TEXTURES = ROOT.parent / "lib/common/src/main/resources/assets/maxtech_lib/textures"


def target(path):
    """The PNG file of ``path``: Lib's textures for ``lib/`` paths, else Storage's."""
    if path.startswith("lib/"):
        return LIB_TEXTURES / (path[len("lib/"):] + ".png")
    return TEXTURES / (path + ".png")


def problems():
    """What is wrong with the drawings: ragged rows, unknown characters, broken mirror symmetry, a 16 x 16 icon
    leaving the centred 14 x 14 area."""
    out = []
    for path, rows, _, _, symmetric in ICONS:
        width = len(rows[0])
        if any(len(r) != width for r in rows):
            out.append(f"{path}: rows of different lengths")
        if any(c not in ".xy" for r in rows for c in r):
            out.append(f"{path}: characters other than . x y")
        if symmetric and rows != mirror(rows):
            out.append(f"{path}: not mirrored exactly")
        if width == 16 and len(rows) == 16 and (any(r[0] != "." or r[-1] != "." for r in rows)
                                                 or rows[0].strip(".") or rows[-1].strip(".")):
            out.append(f"{path}: leaves the centred 14 x 14 area")
    return out


def canvas(rows, stroke, detail):
    c = Canvas(len(rows[0]), len(rows))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == "x":
                c.put(x, y, stroke, stroke[3])
            elif ch == "y":
                c.put(x, y, detail, detail[3])
    return c


def sheet(path):
    """A contact sheet (needs Pillow): every icon at 4x, screen icons tinted teal on the dark panel above and dark
    teal on the light grey panel below."""
    from PIL import Image

    scale, cell = 4, 72
    rows_of_icons = (len(ICONS) + 7) // 8
    out = Image.new("RGBA", (cell * 8, cell * rows_of_icons * 2), (34, 39, 43, 255))
    for i, (_, rows, stroke, detail, _) in enumerate(ICONS):
        for band, (bg, tint) in enumerate(((None, TEAL), ((198, 198, 198, 255), (10, 117, 144, 255)))):
            img = Image.new("RGBA", (len(rows[0]), len(rows)), (0, 0, 0, 0))
            for y, row in enumerate(rows):
                for x, ch in enumerate(row):
                    colour = stroke if ch == "x" else detail if ch == "y" else None
                    if colour is None:
                        continue
                    if stroke == WHITE:
                        colour = tuple(v * t // 255 for v, t in zip(colour[:3], tint[:3])) + (255,)
                    img.putpixel((x, y), colour)
            x0 = (i % 8) * cell
            y0 = ((i // 8) * 2 + band) * cell
            if bg:
                out.paste(bg, (x0, y0, x0 + cell, y0 + cell))
            out.alpha_composite(img.resize((img.width * scale, img.height * scale), Image.NEAREST), (x0 + 4, y0 + 4))
    out.save(path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="compare the committed PNGs, write nothing")
    ap.add_argument("--sheet", help="write a contact sheet to this file instead (needs Pillow)")
    ap.add_argument("--list", action="store_true", help="print the texture paths this script owns, write nothing")
    args = ap.parse_args()
    if args.list:
        for item in ICONS:
            print(item[0])
        return 0
    found = problems()
    for line in found:
        print(line)
    if found:
        return 1
    if args.sheet:
        sheet(args.sheet)
        return 0
    if args.check:
        bad = [path for path, rows, stroke, detail, _ in ICONS
               if not target(path).is_file() or not matches(target(path), canvas(rows, stroke, detail))]
        for path in bad:
            print("differs from mtx_gui_icons.py:", path)
        if bad:
            print("regenerate with: python storage/neoforge/src/textures/mtx_gui_icons.py")
            return 1
        print(len(ICONS), "GUI icons match")
        return 0
    for path, rows, stroke, detail, _ in ICONS:
        write_png(target(path), canvas(rows, stroke, detail))
    print(len(ICONS), "GUI icons")
    return 0


if __name__ == "__main__":
    sys.exit(main())
