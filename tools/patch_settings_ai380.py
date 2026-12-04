# -*- coding: utf-8 -*-
r"""
v3.8.0 wxr 2026-12-04：设置中心 AI 页新增「启动时自动展开 AI 助手」开关。

背景：用户 v3.8.0 要求「AI 助手默认是关闭状态」。
Config.aiDockAutoOpen 已在 v3.8.0 A 批次落地（默认 false），但设置中心没有入口，
用户只能改配置文件。这里补一个开关，让"默认关闭"这件事可见可控。

同时补 12 语言文案 key：SettingsDialog.s41 / s42。
"""
import io
import os
import re
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'ui', 'SettingsDialog.java')
I18N = os.path.join(BASE, 'res', 'i18n')


def read(p):
    return io.open(p, encoding='utf-8').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8').write(s)


def rep(s, old, new, tag):
    if s.count(old) != 1:
        print('FAIL[%s] count=%d' % (tag, s.count(old)))
        sys.exit(2)
    print('OK ' + tag)
    return s.replace(old, new, 1)


s = read(P)

# 1) 声明复选框字段
s = rep(s,
"""    // AI 助手""",
"""    // v3.8.0 wxr：启动时自动展开 AI 助手（默认关闭，用户可在此开启）
    private final JCheckBox aiAutoOpenBox = new JCheckBox(I18n.t("SettingsDialog.s42"));
    // AI 助手""",
'field')

# 2) AI 页加一行开关
s = rep(s,
"""            } else {
                p.add(aiScope, gc);
            }
        }
        return p;
    }""",
"""            } else {
                p.add(aiScope, gc);
            }
        }
        // v3.8.0 wxr：AI 助手默认关闭，这里给一个可见开关
        gc.gridx = 0; gc.gridy = labels.length; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
        p.add(new JLabel(""), gc);
        gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
        p.add(aiAutoOpenBox, gc);
        return p;
    }""",
'aiPaneRow')

# 3) loadValues 回填
s = rep(s,
"""        // v3.7.0 wxr：更新检查开关
        updateEnabledBox.setSelected(c.updateCheckEnabled);""",
"""        // v3.7.0 wxr：更新检查开关
        updateEnabledBox.setSelected(c.updateCheckEnabled);
        // v3.8.0 wxr：AI 助手启动时自动展开开关
        aiAutoOpenBox.setSelected(c.aiDockAutoOpen);""",
'loadValue')

write(P, s)

# ---------- i18n 文案 ----------
TXT = {
    'messages.properties': ('启动时自动展开 AI 助手面板', 'AI 助手'),
    'messages_en.properties': ('Auto-expand AI assistant panel on startup', 'AI Assistant'),
    'messages_zh-TW.properties': ('啟動時自動展開 AI 助手面板', 'AI 助手'),
    'messages_ja.properties': ('起動時に AI アシスタントパネルを自動展開', 'AI アシスタント'),
    'messages_ko.properties': ('시작 시 AI 어시스턴트 패널 자동 펼치기', 'AI 어시스턴트'),
    'messages_de.properties': ('KI-Assistenten-Panel beim Start automatisch ausklappen', 'KI-Assistent'),
    'messages_es.properties': ('Expandir el panel del asistente de IA al iniciar', 'Asistente de IA'),
    'messages_fr.properties': ('Déplier automatiquement le panneau de l\'assistant IA au démarrage', 'Assistant IA'),
    'messages_it.properties': ('Espandi automaticamente il pannello dell\'assistente IA all\'avvio', 'Assistente IA'),
    'messages_pt.properties': ('Expandir o painel do assistente de IA na inicialização', 'Assistente de IA'),
    'messages_ru.properties': ('Автоматически раскрывать панель ИИ-помощника при запуске', 'ИИ-помощник'),
    'messages_vi.properties': ('Tự động mở bảng trợ lý AI khi khởi động', 'Trợ lý AI'),
}

for name, (s41, s42) in TXT.items():
    path = os.path.join(I18N, name)
    if not os.path.isfile(path):
        print('SKIP (缺文件) ' + name)
        continue
    txt = read(path)
    add = []
    if 'SettingsDialog.s41=' not in txt:
        add.append('SettingsDialog.s41=' + s41)
    if 'SettingsDialog.s42=' not in txt:
        add.append('SettingsDialog.s42=' + s42)
    if add:
        # 追加到文件末尾（properties 顺序无关）
        if not txt.endswith('\n'):
            txt += '\n'
        txt += '\n'.join(add) + '\n'
        write(path, txt)
        print('OK i18n %s (+%d)' % (name, len(add)))
    else:
        print('OK i18n %s (已存在)' % name)
