# -*- coding: utf-8 -*-
# wxr 2026-12-04: v3.4.1 补 SettingsDialog.s34/s35（代码字号）到 zh/en/ja/ko
# 西语系走 en 回退链，无需逐个补
import io

BASE = r"D:\wxr-tools\decompiler-cn\res\i18n\messages"

ADD = {
    "":      [("SettingsDialog.s34", "代码字号"),
              ("SettingsDialog.s35", "调整代码区文字大小（11~30），保存后立即生效")],
    "_en":   [("SettingsDialog.s34", "Code font size"),
              ("SettingsDialog.s35", "Adjust code editor text size (11-30); applies immediately after saving")],
    "_ja":   [("SettingsDialog.s34", "コードフォントサイズ"),
              ("SettingsDialog.s35", "コード領域の文字サイズを調整（11〜30）、保存後すぐに反映されます")],
    "_ko":   [("SettingsDialog.s34", "코드 글꼴 크기"),
              ("SettingsDialog.s35", "코드 영역 글자 크기 조정(11~30), 저장 후 즉시 적용됩니다")],
}

for suffix, pairs in ADD.items():
    path = BASE + suffix + ".properties"
    with io.open(path, "r", encoding="utf-8") as f:
        content = f.read()
    if "SettingsDialog.s34=" in content:
        print("skip (already present):", path)
        continue
    if not content.endswith("\n"):
        content += "\n"
    for k, v in pairs:
        content += k + "=" + v + "\n"
    with io.open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(content)
    print("updated:", path)
