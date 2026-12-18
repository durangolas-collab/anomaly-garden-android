#!/usr/bin/env python3
"""Генерирует пиксельную иконку приложения без внешних библиотек."""
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# 16x16 pixel art: anomalous eye-mushroom
ART = [
    "................",
    ".....222222.....",
    "...2244444422...",
    "..244455554442..",
    ".24455555555442.",
    ".24555111555542.",
    "2445510001555542",
    "2455100000155542",
    "2455100660155542",
    "2455100000155542",
    "2445510001555542",
    ".24555111555542.",
    ".24455555555442.",
    "..333444444333..",
    "...3333333333...",
    "................",
]

# palette index -> RGBA
PAL = {
    ".": (0, 0, 0, 0),
    "0": (11, 15, 26, 255),
    "1": (107, 229, 133, 255),
    "2": (36, 48, 86, 255),
    "3": (255, 200, 87, 255),
    "4": (255, 91, 127, 255),
    "5": (232, 240, 255, 255),
    "6": (255, 255, 255, 255),
}


def png_chunk(tag, data):
    return (struct.pack(">I", len(data)) + tag + data +
            struct.pack(">I", zlib.crc32(tag + data) & 0xffffffff))


def make(size):
    scale = size // 16
    rows = bytearray()
    for y in range(16):
        row = bytearray()
        for rep in range(scale):
            for x in range(16):
                rgba = PAL[ART[y][x]]
                row += bytes(rgba) * scale
        rows += b"\x00" + bytes(row)
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + png_chunk(b"IHDR", header) +
            png_chunk(b"IDAT", zlib.compress(bytes(rows), 9)) +
            png_chunk(b"IEND", b""))


for folder, size in (("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                     ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144)):
    d = ROOT / "app/src/main/res" / folder
    d.mkdir(parents=True, exist_ok=True)
    (d / "ic_launcher.png").write_bytes(make(size))
    print("created", d / "ic_launcher.png", size)
