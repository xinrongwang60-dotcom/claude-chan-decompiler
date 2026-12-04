# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：MainFrame 大补丁
#  1) 树节点文件名/后缀分色高亮
#  2) Ctrl+F/Ctrl+H 全局快捷键（根窗格绑定，任意焦点都能触发）
#  3) 十六进制协议识别/转换入口（工具菜单 + 自动识别提示）
#  4) 顶部菜单按功能重新归类（加分隔线，顺序微调）
import io

P = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\MainFrame.java'
s = io.open(P, encoding='utf-8').read()
n = 0


def rep(old, new, cnt=1):
    global s, n
    assert old in s, 'ANCHOR NOT FOUND:\n' + old[:200]
    s = s.replace(old, new, cnt)
    n += 1


# ---------- 1. 树渲染：文件名主体 + .后缀 分色 ----------
rep('''                if (u instanceof FileNode) {
                    FileNode fn = (FileNode) u;
                    setIcon(ModernUI.treeIcon(fn.type));
                    setText(fn.label);
                    Font base = new Font("Microsoft YaHei UI", fn.type == 0 ? Font.BOLD : Font.PLAIN, 13);
                    setFont(base);
                    setForeground(sel ? ModernUI.TEXT
                            : fn.type == 0 ? ModernUI.TEXT
                            : fn.type == 1 ? ModernUI.TEXT : ModernUI.MUTED);
                }''',
'''                if (u instanceof FileNode) {
                    FileNode fn = (FileNode) u;
                    setIcon(ModernUI.treeIcon(fn.type));
                    // v3.6.0 wxr 2026-12-04：文件名与扩展名分色——主体深色、后缀珊瑚色（文件夹保持深色）
                    int dot = fn.type == 0 ? -1 : fn.label.lastIndexOf('.');
                    if (dot > 0 && dot < fn.label.length() - 1) {
                        String baseName = fn.label.substring(0, dot);
                        String ext = fn.label.substring(dot);
                        setText("<html><span style='color:#" + hexOf(sel ? Color.WHITE : ModernUI.TEXT)
                                + "'>" + html(baseName) + "</span><span style='color:#"
                                + hexOf(sel ? Color.WHITE : ModernUI.ACCENT) + ";font-weight:bold'>"
                                + html(ext) + "</span></html>");
                    } else {
                        setText(fn.label);
                    }
                    Font base = new Font("Microsoft YaHei UI", fn.type == 0 ? Font.BOLD : Font.PLAIN,
                            ModernUI.scaledFontSize());
                    setFont(base);
                    setForeground(sel ? Color.WHITE
                            : fn.type == 0 ? ModernUI.TEXT
                            : fn.type == 1 ? ModernUI.TEXT : ModernUI.MUTED);
                }''')

# ---------- 2. hex 工具方法（插在 openHexTab 前） ----------
rep('''    private void openHexTab(String rel) {''',
'''    /**
     * v3.6.0 wxr 2026-12-04：十六进制协议文本 ↔ 可读文本 切换。
     * 当前文本若是 hex 协议串（如 "48 65 6C 6C 6F"）则按状态栏所选编码解码成文本；
     * 否则把当前文本按编码编码成 hex 串。结果写入当前页签（可 Ctrl+S 保存）。
     */
    private void toggleHexProtocolText() {
        CodeView cv = activeCode();
        if (cv == null) {
            statusLabel.setText(I18n.t("MainFrame.s674"));
            return;
        }
        TabRec r = activeRec();
        if (r != null && r.dirty) {
            statusLabel.setText(I18n.t("MainFrame.s675"));
            return;
        }
        String cur = cv.getPlainText();
        int sel = encCombo.getSelectedIndex();
        String enc = sel <= 0 ? "UTF-8" : ENCODINGS[sel];
        if (cn.wxr.decompiler.core.HexText.looksLikeHex(cur)) {
            String text = cn.wxr.decompiler.core.HexText.toText(cur, enc);
            if (text == null) {
                statusLabel.setText(I18n.t("MainFrame.s676"));
                return;
            }
            cv.showText(text, Syntax.Mode.PLAIN);
            statusLabel.setText(I18n.t("MainFrame.s677") + enc + "）");
        } else {
            String hex = cn.wxr.decompiler.core.HexText.toHex(cur, enc, true);
            if (hex == null) {
                statusLabel.setText(I18n.t("MainFrame.s676"));
                return;
            }
            cv.showText(hex, Syntax.Mode.PLAIN);
            statusLabel.setText(I18n.t("MainFrame.s678") + enc + "）");
        }
    }

    /** 把字符串转成 HTML 文本（树节点高亮用），避免文件名里的 < > & 破坏 HTML */
    private static String html(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Color → #RRGGBB */
    private static String hexOf(Color c) {
        return String.format("%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }

    private void openHexTab(String rel) {''')

# ---------- 3. 工具菜单加入 hex 转换入口（归类：放在 AI 之后、分隔线之前） ----------
rep('''        mTools.add(miAiChat);
        mTools.add(miApkInfo);''',
'''        mTools.add(miAiChat);
        // v3.6.0 wxr：十六进制协议文本识别/转换切换
        JMenuItem miHexText = new JMenuItem(I18n.t("MainFrame.s679"));
        miHexText.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_B,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miHexText.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { toggleHexProtocolText(); }
        });
        mTools.add(miHexText);
        mTools.add(miApkInfo);''')

# ---------- 4. 全局快捷键：根窗格绑定 Ctrl+F / Ctrl+H（任意焦点生效） ----------
rep('''        mb.setBackground(ModernUI.SURFACE);''',
'''        // v3.6.0 wxr 2026-12-04：全局 Ctrl+F/Ctrl+H —— 菜单加速器在焦点位于树/表格/AI面板时
        // 会被组件自己的输入映射吞掉，这里在根窗格 WHEN_IN_FOCUSED_WINDOW 层再注册一次兜底
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrFind", new AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(0); }
                });
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrReplace", new AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(1); }
                });
        mb.setBackground(ModernUI.SURFACE);''')

# 注册全局快捷键的辅助方法（插在 buildMenuBar 之后）
rep('''    /** 视图 → 主题：内置 + 已导入的 IDEA 主题，选中即保存并重建窗口 */''',
'''    /** v3.6.0 wxr：把快捷键注册到根窗格，保证焦点在树/表格/编辑器时都能触发 */
    private void registerGlobalShortcut(KeyStroke ks, String name, Action a) {
        javax.swing.JRootPane rp = getRootPane();
        if (rp == null) return;
        rp.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, name);
        rp.getActionMap().put(name, a);
    }

    /** 视图 → 主题：内置 + 已导入的 IDEA 主题，选中即保存并重建窗口 */''')

io.open(P, 'w', encoding='utf-8', newline='\n').write(s)
print('MainFrame.java patched, replacements:', n)
