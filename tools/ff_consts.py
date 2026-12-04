# -*- coding: utf-8 -*-
"""从 Fernflower class 常量池里抽参数名（不依赖 javap）"""
import zipfile, struct, re

JAR = r"D:\wxr-workspace\IntelliJ IDEA 2026.1\plugins\java-decompiler\lib\java-decompiler.jar"
TARGETS = [
    "org/jetbrains/java/decompiler/main/extern/IFernflowerPreferences.class",
    "org/jetbrains/java/decompiler/main/decompiler/ConsoleDecompiler.class",
]


def utf8s(data):
    """遍历 class 常量池，取 CONSTANT_Utf8 字符串"""
    assert data[:4] == b"\xca\xfe\xba\xbe"
    n = struct.unpack_from(">H", data, 8)[0]
    i = 10
    out = []
    k = 1
    while k < n:
        tag = data[i]
        i += 1
        if tag == 1:  # Utf8
            ln = struct.unpack_from(">H", data, i)[0]
            i += 2
            s = data[i:i + ln]
            i += ln
            try:
                out.append(s.decode("utf-8"))
            except Exception:
                pass
        elif tag in (3, 4):  # Integer / Float
            i += 4
        elif tag in (5, 6):  # Long / Double
            i += 8
            k += 1
        elif tag in (7, 8, 16, 19, 20):  # Class/String/MethodType/Module/Package
            i += 2
        elif tag in (9, 10, 11, 12, 17, 18):  # Field/Method/NameAndType/InvokeDynamic
            i += 4
        elif tag == 15:  # MethodHandle
            i += 3
        else:
            break
        k += 1
    return out


with zipfile.ZipFile(JAR) as z:
    for t in TARGETS:
        print("=====", t)
        strs = utf8s(z.read(t))
        # 参数名形态：2~4 个小写字母，或大写常量名
        seen = set()
        for s in strs:
            if s in seen: continue
            seen.add(s)
            if re.fullmatch(r"[a-z]{2,5}", s) or re.fullmatch(r"[A-Z][A-Z0-9_]{4,}", s):
                print(" ", s)
