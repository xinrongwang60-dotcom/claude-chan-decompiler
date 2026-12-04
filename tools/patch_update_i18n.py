# -*- coding: utf-8 -*-
"""v3.7.0 wxr 2026-12-04：12 语言补更新检查相关 i18n key（中文=中文，其余英文兜底）"""
import io, os

DIR = 'res/i18n'
files = sorted(f for f in os.listdir(DIR) if f.startswith('messages') and f.endswith('.properties'))

ZH = {
    'MainFrame.s690': '检查更新...',
    'UpdateDialog.s1': '发现新版本',
    'UpdateDialog.s2': '当前版本 v{0}  →  最新版本 v{1}',
    'UpdateDialog.s3': '本次更新内容',
    'UpdateDialog.s4': '「去下载」将打开浏览器前往 Release 页；本程序不会自动替换任何本地文件。',
    'UpdateDialog.s5': '稍后',
    'UpdateDialog.s6': '跳过此版',
    'UpdateDialog.s7': '去下载',
    'UpdateDialog.s8': '无法打开浏览器，下载链接已复制到剪贴板。',
    'SettingsDialog.s39': '启动时自动检查更新',
    'SettingsDialog.s40': '立即检查',
}
EN = {
    'MainFrame.s690': 'Check for updates...',
    'UpdateDialog.s1': 'New version available',
    'UpdateDialog.s2': 'Current v{0}  →  Latest v{1}',
    'UpdateDialog.s3': "What's new",
    'UpdateDialog.s4': '"Download" opens the Release page in your browser; this app never replaces local files automatically.',
    'UpdateDialog.s5': 'Later',
    'UpdateDialog.s6': 'Skip this version',
    'UpdateDialog.s7': 'Download',
    'UpdateDialog.s8': 'Cannot open browser; the download link was copied to clipboard.',
    'SettingsDialog.s39': 'Check for updates on startup',
    'SettingsDialog.s40': 'Check now',
}

for f in files:
    path = os.path.join(DIR, f)
    s = io.open(path, encoding='utf-8').read()
    is_zh = f in ('messages.properties', 'messages_zh.properties')
    table = ZH if is_zh else EN
    added = []
    for k, v in table.items():
        if any(line.startswith(k + '=') for line in s.split('\n')):
            continue
        if not s.endswith('\n'):
            s += '\n'
        s += '%s=%s\n' % (k, v)
        added.append(k)
    io.open(path, 'w', encoding='utf-8').write(s)
    print(f, 'added', len(added))
print('OK i18n update keys done')
