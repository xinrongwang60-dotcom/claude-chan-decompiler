# -*- coding: utf-8 -*-
"""wxr 2026-12-04: v3.4.0 多语言资源生成器（fr/de/es/pt/it/ru/vi）。

数据在各 lang 模块的 T 字典（key → 解码后的界面文案）。
写出规则与项目现有 properties 一致：
  - backslash → \\  ；换行 → \\n ；tab → \\t
  - 值首/尾空格 → \\u0020（JDK8 Properties.load 会剥掉未转义的首尾空格）
  - 值若以 = 或 : 开头则转义
未收录的 key 不写入文件，运行期由 I18n 回退链回落英文包（usesEnglishFallback）。
"""
import io, os, sys, traceback

HERE = os.path.dirname(os.path.abspath(__file__))
RES = r"D:\wxr-tools\decompiler-cn\res\i18n"
OUT = r"D:\wxr-tools\decompiler-cn\build\_genlangs.txt"

LANGS = ["fr", "de", "es", "pt", "it", "ru", "vi"]
HEADER = {
    "fr": "French UI texts (v3.4.0) - subset; missing keys fall back to English",
    "de": "German UI texts (v3.4.0) - subset; missing keys fall back to English",
    "es": "Spanish UI texts (v3.4.0) - subset; missing keys fall back to English",
    "pt": "Portuguese UI texts (v3.4.0) - subset; missing keys fall back to English",
    "it": "Italian UI texts (v3.4.0) - subset; missing keys fall back to English",
    "ru": "Russian UI texts (v3.4.0) - subset; missing keys fall back to English",
    "vi": "Vietnamese UI texts (v3.4.0) - subset; missing keys fall back to English",
}

def esc(v):
    s = v.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
    if s.startswith("=") or s.startswith(":"):
        s = "\\" + s
    # 首尾空格转义
    lead = len(s) - len(s.lstrip(" "))
    trail = len(s) - len(s.rstrip(" "))
    if lead:
        s = "\\u0020" * lead + s[lead:]
    if trail:
        s = s[:len(s) - trail] + "\\u0020" * trail
    return s

def main():
    rep = []
    for lang in LANGS:
        mod = __import__(lang)
        T = mod.T
        lines = ["# " + HEADER[lang] + " (wxr 2026-12-04)"]
        for k in sorted(T):
            lines.append(k + "=" + esc(T[k]))
        path = os.path.join(RES, "messages_%s.properties" % lang)
        io.open(path, "w", encoding="utf-8", newline="\n").write("\n".join(lines) + "\n")
        rep.append("%s: %d keys -> %s" % (lang, len(T), path))
    io.open(OUT, "w", encoding="utf-8").write("\n".join(rep))

if __name__ == "__main__":
    try:
        sys.path.insert(0, HERE)
        main()
        print("ok")
    except Exception:
        io.open(OUT, "w", encoding="utf-8").write("FAIL\n" + traceback.format_exc())
        print("fail")
