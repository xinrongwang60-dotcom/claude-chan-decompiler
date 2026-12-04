# -*- coding: utf-8 -*-
# wxr 2026-12-04: restore the single desktop icon ClaudeChan.lnk -> Vue/Electron build.
# Visual contract (user requirement, do not change):
#   - icon file stays icons/claude_chan_v2.ico (same as legacy)
#   - double click plays the Swing-equivalent splash, then opens Vue UI.
# Pure Python .lnk builder with LinkInfo (no COM / pywin32).
# The earlier 396-byte lnk lacked LinkInfo, so Windows could not resolve target.
import os
import struct
from pathlib import Path

DESKTOP = Path(os.environ["USERPROFILE"]) / "Desktop"
EXE = r"D:\wxr-tools\decompiler-cn\web\release\win-unpacked\ClaudeChan.exe"
ICON = r"D:\wxr-tools\decompiler-cn\icons\claude_chan_v2.ico"
WORKDIR = os.path.dirname(EXE)
NAME = "Claude \u5927\u5c0f\u59d0\u53cd\u7f16\u8bd1\u5de5\u574a"
LNK = DESKTOP / "ClaudeChan.lnk"

CLSID = bytes.fromhex("0114020000000000c000000000000046")


def u16s(s):
    b = s.encode("utf-16-le")
    return struct.pack("<H", len(s)) + b


def build_linkinfo(target_ansi):
    vol = struct.pack("<IIII", 0x10, 3, 0, 0x10)
    vol_size = len(vol) + 1
    vol = struct.pack("<I", vol_size) + vol[4:] + b"\x00"
    lbp = target_ansi.encode("mbcs", "replace") + b"\x00"
    suffix = b"\x00"
    header_size = 0x1C
    vol_off = header_size
    lbp_off = vol_off + len(vol)
    suffix_off = lbp_off + len(lbp)
    total = suffix_off + len(suffix)
    li = struct.pack(
        "<IIIIIII",
        total, header_size, 1,
        vol_off, lbp_off, 0, suffix_off,
    )
    return li + vol + lbp + suffix


def build_lnk():
    flags = 0x02 | 0x04 | 0x10 | 0x40 | 0x80
    hdr = bytearray()
    hdr += struct.pack("<I", 0x4C)
    hdr += CLSID
    hdr += struct.pack("<I", flags)
    hdr += struct.pack("<I", 0)
    hdr += struct.pack("<QQQ", 0, 0, 0)
    hdr += struct.pack("<I", 0)
    hdr += struct.pack("<i", 0)
    hdr += struct.pack("<I", 1)
    hdr += struct.pack("<H", 0)
    hdr += struct.pack("<HII", 0, 0, 0)
    assert len(hdr) == 0x4C, len(hdr)
    li = build_linkinfo(EXE)
    return bytes(hdr) + li + u16s(NAME) + u16s(WORKDIR) + u16s(ICON)


data = build_lnk()
LNK.write_bytes(data)
print("written", LNK, len(data), "bytes")
print("  target:", EXE)
print("  icon  :", ICON)
