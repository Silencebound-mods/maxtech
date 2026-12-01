#!/usr/bin/env python3
"""Converts a rail icon set (JSON: palette plus 16 strings of 16 characters per icon, "." transparent) into 16x16 RGBA
PNGs named rail_<icon>.png under Storage's GUI sprite folder (sprite id maxtech_storage:terminal/rail_<icon>).

Usage: python3 tools/rail_icons_to_png.py SET.json [--out DIR]"""
import argparse
import json
import struct
import zlib
from pathlib import Path

DEFAULT_OUT = (Path(__file__).resolve().parent.parent
               / "storage/common/src/main/resources/assets/maxtech_storage/textures/gui/sprites/terminal")


def png(rows):
    raw = b"".join(b"\0" + bytes(c for px in row for c in px) for row in rows)

    def chunk(tag, data):
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def colour(value):
    if value is None:
        return (0, 0, 0, 0)
    return (int(value[1:3], 16), int(value[3:5], 16), int(value[5:7], 16), 255)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("source")
    ap.add_argument("--out", default=str(DEFAULT_OUT))
    args = ap.parse_args()
    data = json.loads(Path(args.source).read_text())
    palette = {k: colour(v) for k, v in data["palette"].items()}
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, art in data["icons"].items():
        assert len(art) == 16 and all(len(r) == 16 for r in art), name
        (out / f"rail_{name}.png").write_bytes(png([[palette[ch] for ch in row] for row in art]))


if __name__ == "__main__":
    main()
