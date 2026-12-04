# -*- coding: utf-8 -*-
"""把 ClaudeChan.jar 拼进 launch4j 引导器（取 JD-GUI 原版 exe 的 PE 前缀），
并原位替换图标与版本信息，产出单文件 ClaudeChan.exe（lib 目录仍放在 exe 同级）。

用法:
  python build_exe.py <原版jd-gui.exe> <ClaudeChan.jar> <输出exe>

原理:
  - launch4j 引导器把 jar 以 zip 形式追加在 PE 最后一节之后（patch_jd.py 已验证）
  - 图标/版本资源都在 .rsrc 段内，新数据长度不超过旧槽位即可原位覆盖
  - 引导器按 jar 清单 Main-Class 启动，不写死主类
"""
import io
import os
import struct
import sys

from PIL import Image

ICONS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'icons')
VERSION = (3, 8, 0, 0)


def u16(b, o):
    return struct.unpack('<H', b[o:o + 2])[0]


def u32(b, o):
    return struct.unpack('<I', b[o:o + 4])[0]


def pe_sections(exe):
    pe = u32(exe, 0x3c)
    assert exe[pe:pe + 4] == b'PE\0\0', 'not PE'
    nsec = u16(exe, pe + 6)
    optsize = u16(exe, pe + 20)
    opt = pe + 24
    magic = u16(exe, opt)
    dd = opt + (96 if magic == 0x10b else 112)
    rsrc_rva, rsrc_size = u32(exe, dd + 2 * 8), u32(exe, dd + 2 * 8 + 4)
    assert rsrc_rva and rsrc_size, 'no .rsrc'
    sec = opt + optsize
    sections = []
    for i in range(nsec):
        o = sec + i * 40
        vsize, vaddr, rawsize, rawptr = struct.unpack('<IIII', exe[o + 8:o + 24])
        sections.append((vsize, vaddr, rawsize, rawptr))
    raw = None
    rawsz = 0
    for vsize, vaddr, rawsize, rawptr in sections:
        if vaddr <= rsrc_rva < vaddr + max(vsize, rawsize):
            raw = rawptr + (rsrc_rva - vaddr)
            rawsz = rawsize
            break
    assert raw is not None, 'rsrc section not found'
    return rsrc_rva, rsrc_size, raw, rawsz, sections, sec, i_end(exe, sec, nsec)


def i_end(exe, sec, nsec):
    end = 0
    for i in range(nsec):
        off = sec + i * 40
        rawsize, rawoff = struct.unpack('<II', exe[off + 16:off + 24])
        if rawoff and rawoff + rawsize > end:
            end = rawoff + rawsize
    return end


def rva_to_off(rva, rsrc_rva, sections):
    for vsize, vaddr, rawsize, rawptr in sections:
        if vaddr <= rva < vaddr + max(vsize, rawsize):
            return rawptr + (rva - vaddr)
    raise ValueError('rva %x not mapped' % rva)


def parse_resources(exe, rsrc_raw):
    """返回 {(type,id,lang): (dataentry_off_in_file, rva, size)}"""
    res = {}

    def walk(off, path):
        named = u16(exe, off + 12)
        ids = u16(exe, off + 14)
        for i in range(named + ids):
            e = off + 16 + i * 8
            nameid, off2 = struct.unpack('<II', exe[e:e + 8])
            if off2 & 0x80000000:
                walk(rsrc_raw + (off2 & 0x7fffffff), path + (nameid,))
            else:
                do = rsrc_raw + off2
                rva, size = struct.unpack('<II', exe[do:do + 8])
                res[path + (nameid,)] = (do, rva, size)

    walk(rsrc_raw, ())
    return res


def ico_entries():
    master = Image.open(os.path.join(ICONS, 'icon_master.png'))
    entries = []
    for s in (16, 32, 48, 64):
        im = master.resize((s, s), Image.LANCZOS)
        buf = io.BytesIO()
        im.save(buf, format='ICO', sizes=[(s, s)], bitmap_format='bmp')
        data = buf.getvalue()
        size = u32(data, 14)
        off = u32(data, 18)
        entries.append((s, s, 32, data[off:off + size]))
    buf = io.BytesIO()
    # 照片类插画直接存 RGBA PNG 会超过原槽位（67,624B），量化到 256 色（P 模式带 tRNS 透明）
    master.resize((256, 256), Image.LANCZOS).quantize(colors=256, method=Image.FASTOCTREE).save(
        buf, format='PNG', optimize=True)
    entries.append((0, 0, 32, buf.getvalue()))
    entries.sort(key=lambda e: {0: 0, 64: 1, 48: 2, 32: 3, 16: 4}[e[0]])
    return entries


def patch_resources(exe, rsrc_rva, rsrc_size, rsrc_raw, rsrc_rawsize, sections):
    res = parse_resources(exe, rsrc_raw)
    sec = bytearray(exe[rsrc_raw:rsrc_raw + rsrc_rawsize])

    def off_of(rva):
        return rva_to_off(rva, rsrc_rva, sections) - rsrc_raw

    # ---- 图标 ----
    icons = ico_entries()
    icon_paths = sorted([p for p in res if p[0] == 3], key=lambda p: p[1])
    assert len(icon_paths) == len(icons) == 5, (len(icon_paths), len(icons))
    for p, entry in zip(icon_paths, icons):
        _w, _h, _bpp, blob = entry
        do, rva, old_size = res[p]
        assert len(blob) <= old_size, ('icon too big', p, len(blob), old_size)
        o = off_of(rva)
        sec[o:o + len(blob)] = blob
        sec[o + len(blob):o + old_size] = b'\x00' * (old_size - len(blob))
        struct.pack_into('<I', sec, do - rsrc_raw + 4, len(blob))

    # 组图标信息
    grp = bytearray(struct.pack('<HHH', 0, 1, 5))
    for p, entry in zip(icon_paths, icons):
        w, h, bpp, blob = entry
        grp += struct.pack('<BBBBHHIH', w, h, 0, 0, 1, bpp, len(blob), p[1])
    for p in [x for x in res if x[0] == 14]:
        do, rva, old_size = res[p]
        assert len(grp) == old_size, (len(grp), old_size)
        o = off_of(rva)
        sec[o:o + old_size] = grp

    # ---- 版本信息（UTF-16 原位替换，短的补 0） ----
    def repl_utf16(buf, old, new):
        ob = old.encode('utf-16le')
        nb = new.encode('utf-16le')
        assert len(nb) <= len(ob), (old, new)
        n = 0
        while True:
            i = bytes(buf).find(ob)
            if i < 0:
                return n
            buf[i:i + len(nb)] = nb
            buf[i + len(nb):i + len(ob)] = b'\x00' * (len(ob) - len(nb))
            n += 1

    repl_utf16(sec, 'JD-GUI (C)', 'ClaudeChan')
    repl_utf16(sec, 'JD-GUI\x00', '大小姐反编译\x00')
    repl_utf16(sec, 'jd-gui.exe\x00', 'CChan.exe\x00')
    repl_utf16(sec, '1.6.6\x00', ('%d.%d.%d' % VERSION[:3]) + '\x00')

    # 包装器名称（ASCII）
    old = b'JD-GUI Windows Wrapper\x00'
    new = b'ClaudeChan Wrapper\x00'
    i = bytes(sec).find(old)
    if i >= 0 and len(new) <= len(old):
        sec[i:i + len(new)] = new
        sec[i + len(new):i + len(old)] = b'\x00' * (len(old) - len(new))

    # VS_FIXEDFILEINFO 版本号（签名 0xFEEF04BD）：FileVersion/ProductVersion 全部改成 2.0.0.0
    sig = b'\xbd\x04\xef\xfe'
    j = bytes(sec).find(sig)
    if j >= 0:
        ms = (VERSION[0] << 16) | VERSION[1]
        ls = (VERSION[2] << 16) | VERSION[3]
        for k in (8, 12, 16, 20):
            struct.pack_into('<I', sec, j + k, ms if k in (8, 16) else ls)

    return sec


def main():
    stub, jar_path, out_exe = sys.argv[1], sys.argv[2], sys.argv[3]
    exe = open(stub, 'rb').read()
    rsrc_rva, rsrc_size, rsrc_raw, rsrc_rawsize, sections, sec0, jar_off = pe_sections(exe)
    assert exe[jar_off:jar_off + 4] == b'PK\x03\x04', 'jar not found after PE'
    assert jar_off == rsrc_raw + rsrc_rawsize, 'rsrc 不是最后一节，拼接方式需调整'
    jar = open(jar_path, 'rb').read()

    sec = patch_resources(exe, rsrc_rva, rsrc_size, rsrc_raw, rsrc_rawsize, sections)
    prefix = bytearray(exe[:rsrc_raw + rsrc_rawsize])
    prefix[rsrc_raw:rsrc_raw + rsrc_rawsize] = sec
    out = bytes(prefix) + jar
    open(out_exe, 'wb').write(out)
    print('exe: %d bytes (stub %d + rsrc patched + jar %d)' % (len(out), len(exe), len(jar)))


if __name__ == '__main__':
    main()
