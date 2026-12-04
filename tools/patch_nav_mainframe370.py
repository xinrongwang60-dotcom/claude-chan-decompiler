# -*- coding: utf-8 -*-
"""v3.7.0 wxr：MainFrame 集成代码导航——索引缓存、NavAction、菜单、快捷键、跳转方法。"""
import io, sys

P = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\MainFrame.java"
s = io.open(P, encoding="utf-8").read()
orig = s

def rep(old, new, tag):
    global s
    n = s.count(old)
    if n != 1:
        print("BAD", tag, "count=", n); sys.exit(2)
    s = s.replace(old, new, 1)
    print("OK", tag)

# 1) 字段：navIndex 缓存
rep(
'''    private Project project;
    private MappingFile mapping;
''',
'''    private Project project;
    /** v3.7.0 wxr：代码导航索引（按 project 惰性构建，避免每次跳转重扫 class） */
    private cn.wxr.decompiler.core.NavIndex navIndex;
    private MappingFile mapping;
''', "navIndex field")

# 2) project 赋值处重建索引
rep(
'''                    project = p;
                    autoDetectMapping(p);
''',
'''                    project = p;
                    navIndex = new cn.wxr.decompiler.core.NavIndex(p); // v3.7.0 wxr：新工程重建导航索引
                    autoDetectMapping(p);
''', "rebuild index on open")

# 3) openTab：给 cv 设 NavAction（放在 mappingAction 之后）
rep(
'''        cv.setMappingAction(new CodeView.WordAction() {
            public void onWord(String word) {
                lookupMappingWord(word, rel);
            }
        });
''',
'''        cv.setMappingAction(new CodeView.WordAction() {
            public void onWord(String word) {
                lookupMappingWord(word, rel);
            }
        });
        // v3.7.0 wxr：代码导航——Ctrl+点击跳定义 / 右键调用者、继承层级
        cv.setNavAction(new CodeView.NavAction() {
            public void navigate(String word, int kind) {
                codeNavigate(word, kind);
            }
        });
''', "setNavAction in openTab")

# 4) 搜索菜单：导航三项（放在 miBookmark 之后），并加进菜单
rep(
'''        JMenuItem miBookmark = new JMenuItem(I18n.t("MainFrame.s117"));
        miBookmark.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miBookmark.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                addBookmark();
            }
        });
''',
'''        JMenuItem miBookmark = new JMenuItem(I18n.t("MainFrame.s117"));
        miBookmark.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miBookmark.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                addBookmark();
            }
        });
        // v3.7.0 wxr：代码导航三项（跳转定义 / 调用者 / 继承层级）
        JMenuItem miNavGoto = new JMenuItem(I18n.t("MainFrame.s680"));
        miNavGoto.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0));
        miNavGoto.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(0); }
        });
        JMenuItem miNavCallers = new JMenuItem(I18n.t("MainFrame.s681"));
        miNavCallers.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_H,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        miNavCallers.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(1); }
        });
        JMenuItem miNavHierarchy = new JMenuItem(I18n.t("MainFrame.s682"));
        miNavHierarchy.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_U,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        miNavHierarchy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(2); }
        });
''', "nav menu items")

rep(
'''        mSearch.add(miGoto);
        mSearch.add(miBookmark);
        mSearch.add(miHistory);
''',
'''        mSearch.add(miGoto);
        mSearch.add(miBookmark);
        mSearch.add(miNavGoto);
        mSearch.add(miNavCallers);
        mSearch.add(miNavHierarchy);
        mSearch.add(miHistory);
''', "nav menu wiring")

# 5) 全局快捷键兜底（F12 跳转定义）
rep(
'''        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrReplace", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(1); }
                });
''',
'''        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrReplace", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(1); }
                });
        // v3.7.0 wxr：F12 全局跳转定义（焦点在树/表格也可用）
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0),
                "wxrNavGoto", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { navFromCaret(0); }
                });
''', "global F12 shortcut")

# 6) 插入导航方法实现（放在 showJavaRel 之后、树选择之前）
rep(
'''    // ---------- 树选择（测试/自动） ----------
''',
'''    // ---------- v3.7.0 wxr：代码导航（方法调用跳转 + 类继承导航） ----------

    /** 从当前光标取单词触发导航 */
    private void navFromCaret(int kind) {
        CodeView cv = activeCode();
        if (cv == null) return;
        cn.wxr.decompiler.core.NavIndex idx = nav();
        if (idx == null) return;
        String word = selectedWordOf(cv);
        if (word == null || word.isEmpty()) {
            statusLabel.setText(I18n.t("MainFrame.s683"));
            return;
        }
        codeNavigate(word, kind);
    }

    /** 获取当前 CodeView 导航索引；未打开工程时给出提示 */
    private cn.wxr.decompiler.core.NavIndex nav() {
        if (navIndex == null && project != null) navIndex = new cn.wxr.decompiler.core.NavIndex(project);
        if (navIndex == null || !navIndex.ready()) {
            if (navIndex != null && navIndex.error() != null)
                statusLabel.setText(I18n.t("MainFrame.s684") + navIndex.error());
            return null;
        }
        return navIndex;
    }

    /** 反射拿 CodeView 光标处单词（selectedWord 为私有，避免改动可见性） */
    private String selectedWordOf(CodeView cv) {
        try {
            java.lang.reflect.Method m = CodeView.class.getDeclaredMethod("selectedWord");
            m.setAccessible(true);
            Object o = m.invoke(cv);
            return o == null ? null : o.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前 java 页签对应的类内部名 */
    private String currentInternal() {
        TabRec r = activeRec();
        if (r == null || r.rel == null) return null;
        return cn.wxr.decompiler.core.NavIndex.internalOfJavaRel(r.rel);
    }

    /**
     * 代码导航：kind 0=跳转定义 1=调用者 2=继承层级
     */
    private void codeNavigate(String word, int kind) {
        cn.wxr.decompiler.core.NavIndex idx = nav();
        if (idx == null) return;
        String cur = currentInternal();

        if (kind == 0) {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> ms = idx.findMethods(word, cur);
            if (ms.isEmpty()) {
                java.util.List<cn.wxr.decompiler.core.NavIndex.Target> cs = idx.findClasses(word, cur);
                showNavResults(I18n.t("MainFrame.s685"), cs);
            } else {
                showNavResults(I18n.tf("MainFrame.s686", new Object[]{word}), ms);
            }
        } else if (kind == 1) {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> all =
                    new java.util.ArrayList<cn.wxr.decompiler.core.NavIndex.Target>();
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> ms = idx.findMethods(word, cur);
            for (cn.wxr.decompiler.core.NavIndex.Target t : ms)
                all.addAll(idx.callersOf(t.internal, t.sig));
            showNavResults(I18n.tf("MainFrame.s687", new Object[]{word}), all);
        } else {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> cs = idx.findClasses(word, cur);
            String internal = cs.isEmpty() ? cur : cs.get(0).internal;
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> hs = idx.hierarchy(internal);
            showNavResults(I18n.tf("MainFrame.s688", new Object[]{word}), hs);
        }
    }

    /** 展示导航结果列表；空结果给状态提示 */
    private void showNavResults(String title, java.util.List<cn.wxr.decompiler.core.NavIndex.Target> targets) {
        if (targets == null || targets.isEmpty()) {
            statusLabel.setText(I18n.t("MainFrame.s689"));
            return;
        }
        new NavDialog(this, title, I18n.t("NavDialog.s1"), targets, new NavDialog.JumpAction() {
            public void jump(cn.wxr.decompiler.core.NavIndex.Target t) {
                navJump(t);
            }
        }).setVisible(true);
    }

    /** 跳到目标：ensureDecompiled + 定位方法行 */
    private void navJump(cn.wxr.decompiler.core.NavIndex.Target t) {
        if (t == null || t.internal == null) return;
        String javaRel = t.javaRel();
        int line = t.sig == null ? 1 : 0;
        int sp = t.sig == null ? -1 : t.sig.indexOf(' ');
        String methodName = sp > 0 ? t.sig.substring(0, sp) : null;
        if (methodName != null) {
            File jf = project.javaFile(javaRel);
            if (!jf.isFile()) {
                String classRel = javaRel.substring(0, javaRel.length() - 5) + ".class";
                StringBuilder msg = new StringBuilder();
                project.ensureDecompiled(classRel, msg);
            }
            line = cn.wxr.decompiler.core.NavIndex.methodLine(jf, methodName);
        }
        showJavaRelEnsured(javaRel, Math.max(1, line));
    }

    // ---------- 树选择（测试/自动） ----------
''', "nav methods")

assert s != orig
io.open(P, "w", encoding="utf-8").write(s)
print("DONE MainFrame patched")
