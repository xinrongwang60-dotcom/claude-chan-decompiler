# -*- coding: utf-8 -*-
# wxr 2026-12-04: v3.4.0 补齐 zh/en/ja/ko 资源缺失 key（设置菜单头/AI 协议行/语言菜单）
import io, os

RES = r"D:\wxr-tools\decompiler-cn\res\i18n"

# 每个文件需要追加的 key=value（保持项目惯例：值内前导/尾随空格用 \u0020）
ADD = {
    "messages.properties": {
        "MainFrame.lang.menu": "语言",
        "MainFrame.s670": "设置",
        "MainFrame.s671": "AI 助手…",
        "MainFrame.s672": "备份设置…",
        "MainFrame.s673": "外部编辑器…",
        "AiChatDialog.s55": "API 协议",
        "AiChatDialog.s56": "隐藏面板",
    },
    "messages_en.properties": {
        "MainFrame.s670": "Settings",
        "MainFrame.s671": "AI Assistant…",
        "MainFrame.s672": "Backup settings…",
        "MainFrame.s673": "External editor…",
        "AiChatDialog.s55": "API protocol",
        "AiChatDialog.s56": "Hide panel",
    },
    "messages_ja.properties": {
        "MainFrame.lang.menu": "言語(\\u0020",
        "MainFrame.s670": "設定",
        "MainFrame.s671": "AIアシスタント…",
        "MainFrame.s672": "バックアップ設定…",
        "MainFrame.s673": "外部エディター…",
        "AiChatDialog.s55": "APIプロトコル",
        "AiChatDialog.s56": "パネルを隠す",
    },
    "messages_ko.properties": {
        "MainFrame.lang.menu": "언어",
        "MainFrame.s670": "설정",
        "MainFrame.s671": "AI 어시스턴트…",
        "MainFrame.s672": "백업 설정…",
        "MainFrame.s673": "외부 편집기…",
        "AiChatDialog.s55": "API 프로토콜",
        "AiChatDialog.s56": "패널 숨기기",
    },
}

def existing_keys(path):
    ks = set()
    if not os.path.isfile(path):
        return ks
    for line in io.open(path, encoding="utf-8", errors="ignore"):
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            ks.add(line.split("=", 1)[0].strip())
    return ks

report = []
for fname, kv in ADD.items():
    path = os.path.join(RES, fname)
    have = existing_keys(path)
    newlines = []
    for k, v in kv.items():
        if k in have:
            report.append("%s: %s already exists, skip" % (fname, k))
            continue
        newlines.append("%s=%s" % (k, v))
    if newlines:
        with io.open(path, "a", encoding="utf-8") as f:
            f.write("\n# ---- v3.4.0 (wxr) ----\n")
            for nl in newlines:
                f.write(nl + "\n")
        report.append("%s: + %d keys" % (fname, len(newlines)))

io.open(r"D:\wxr-tools\decompiler-cn\build\_i18n_fix.txt", "w", encoding="utf-8").write("\n".join(report))
print("done")
