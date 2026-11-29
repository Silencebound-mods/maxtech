#!/usr/bin/env python3
"""Lib's accent tooltip style (``maxtech_lib:accent``): transparent 1 x 1 ``tooltip/accent_background`` and
``tooltip/accent_frame`` sprites. Lib draws the accent frame itself with fills in the mod's theme colours before
vanilla blits these, so the sprites only have to hide vanilla's purple frame; one style serves every theme.

Output lands in Lib's ``textures/gui/sprites/tooltip/`` (no ``.mcmeta``: stretched). ``--check`` writes nothing and
exits 1 if a committed PNG differs (``TextureKitTest`` runs it).

Usage: python mtx_tooltip.py [--check] [--list]
"""
import argparse
import sys

from texture_kit import ROOT, Canvas, matches, write_png

LIB_TEXTURES = ROOT.parent / "lib/common/src/main/resources/assets/maxtech_lib/textures"


def outputs():
    """(path relative to Lib's textures/, canvas) for every texture this script writes."""
    return [(f"gui/sprites/tooltip/accent_{part}", Canvas(1, 1)) for part in ("background", "frame")]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="compare the committed PNGs, write nothing")
    ap.add_argument("--list", action="store_true", help="print the texture paths this script owns, write nothing")
    args = ap.parse_args()
    items = outputs()
    if args.list:
        for item in items:
            print("lib/" + item[0])
        return 0
    if args.check:
        bad = [path for path, c in items
               if not (LIB_TEXTURES / (path + ".png")).is_file() or not matches(LIB_TEXTURES / (path + ".png"), c)]
        for path in bad:
            print("differs from mtx_tooltip.py:", path)
        if bad:
            print("regenerate with: python storage/neoforge/src/textures/mtx_tooltip.py")
            return 1
        print(len(items), "tooltip sprites match")
        return 0
    for path, c in items:
        write_png(LIB_TEXTURES / (path + ".png"), c)
    print(len(items), "tooltip sprites")
    return 0


if __name__ == "__main__":
    sys.exit(main())
