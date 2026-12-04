# -*- coding: utf-8 -*-
"""v3.7.0 wxr 2026-12-04：MainFrame 加「检查更新」菜单 + 后台检查方法（低风险版）"""
import io, sys

p = 'src/cn/wxr/decompiler/ui/MainFrame.java'
s = io.open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global s
    if s.count(old) != 1:
        print('BAD %s count=%d' % (tag, s.count(old))); sys.exit(2)
    s = s.replace(old, new, 1)

METHOD = '''    /** v3.7.0 wxr：后台检查更新（低风险版：只检查/只提示/只打开网页，不碰本地文件） */
    public void checkUpdateAsync(final boolean force) {
        if (!cn.wxr.decompiler.core.UpdateChecker.shouldCheck(force)) return;
        Thread t = new Thread(new Runnable() {
            public void run() {
                final cn.wxr.decompiler.core.UpdateChecker.UpdateInfo info =
                        cn.wxr.decompiler.core.UpdateChecker.fetch();
                cn.wxr.decompiler.core.UpdateChecker.markChecked();
                if (info == null) return;
                if (!cn.wxr.decompiler.core.UpdateChecker.isNewer(info.version, cn.wxr.decompiler.core.Config.VERSION)) return;
                if (!force && cn.wxr.decompiler.core.UpdateChecker.isSkipped(info.version)) return;
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        try {
                            new cn.wxr.decompiler.ui.UpdateDialog(MainFrame.this, info).setVisible(true);
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }, "claudechan-update-check");
        t.setDaemon(true);
        t.start();
    }

'''

# 1) 帮助菜单
rep(
'''        mHelp.add(miHelp);
        mHelp.add(miAbout);
        mHelp.add(miSupport);
''',
'''        mHelp.add(miHelp);
        mHelp.add(miAbout);
        mHelp.add(miSupport);
        // v3.7.0 wxr：检查更新（低风险版，只提示不替换文件）
        mHelp.addSeparator();
        JMenuItem miCheckUpdate = new JMenuItem(I18n.t("MainFrame.s690"));
        miCheckUpdate.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                checkUpdateAsync(true);
            }
        });
        mHelp.add(miCheckUpdate);
''', 'help-menu')

# 2) 在 showAbout 方法定义前插入（精确锚点：方法签名整行）
rep(
'''    private void showAbout() {
''',
METHOD + '''    private void showAbout() {
''', 'checkUpdate-method')

io.open(p, 'w', encoding='utf-8').write(s)
print('OK MainFrame update patch applied')
