import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v3.6.0 GUI 冒烟（wxr 2026-12-04）：
 * 1. 全局字号/缩放：ModernUI.scaledFontSize 按 Config.uiFontSize/uiScale 计算
 * 2. 全局快捷键：根窗格 WHEN_IN_FOCUSED_WINDOW 绑定 Ctrl+F/Ctrl+H
 * 3. 文件名/后缀高亮：树节点 HTML 文本含 span 颜色（构造 FileNode 走渲染器）
 * 4. 十六进制协议转换：菜单入口存在、HexText 已单测
 */
public class Gui360SmokeTest {
    static int fail = 0, total = 0;

    static void check(String name, boolean ok, Object detail) {
        total++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) fail++;
    }

    static Object fld(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        Config c = Config.get();
        c.uiFontSize = 14;
        c.uiScale = 120;
        ModernUI.apply(ThemeManager.builtin("aurora"));
        check("scaledFontSize=14*120%=16", ModernUI.scaledFontSize() == 16, ModernUI.scaledFontSize());
        c.uiScale = 80;
        check("scaledFontSize=14*80%=11", ModernUI.scaledFontSize() == 11, ModernUI.scaledFontSize());
        c.uiFontSize = 13;
        c.uiScale = 100;

        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        MainFrame main = mf[0];
        JRootPane rp = main.getRootPane();
        KeyStroke ctrlF = KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK);
        KeyStroke ctrlH = KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK);
        Object mapF = rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ctrlF);
        Object mapH = rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ctrlH);
        check("Ctrl+F 全局绑定", mapF != null, mapF);
        check("Ctrl+H 全局绑定", mapH != null, mapH);
        check("Ctrl+F 有对应 Action", rp.getActionMap().get(mapF) != null, mapF);
        check("Ctrl+H 有对应 Action", rp.getActionMap().get(mapH) != null, mapH);

        // 树渲染器：构造 FileNode 样本，验证渲染文本含 HTML span
        Class<?> fnCls = Class.forName("cn.wxr.decompiler.ui.MainFrame$FileNode");
        java.lang.reflect.Constructor<?> ctor = fnCls.getDeclaredConstructor(String.class, String.class, int.class);
        ctor.setAccessible(true);
        Object fn = ctor.newInstance("a/b.html", "报告单.html", 2);
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(fn);
        javax.swing.JTree tree = (javax.swing.JTree) fld(main, "tree");
        javax.swing.tree.TreeCellRenderer renderer = tree.getCellRenderer();
        java.awt.Component comp = renderer.getTreeCellRendererComponent(tree, node, false, false, true, 0, false);
        String html = ((javax.swing.JLabel) comp).getText();
        check("树节点文件名主体高亮", html != null && html.contains("<html>") && html.contains("报告单"), html);
        check("树节点后缀高亮(.html)", html != null && html.contains(".html"), html);
        check("树节点用 HTML span 分色", html != null && html.contains("span style"), html);

        // 菜单归类：菜单条 8 个顶级菜单齐全
        javax.swing.JMenuBar mb = main.getJMenuBar();
        check("顶部菜单 8 项", mb != null && mb.getMenuCount() == 8, mb == null ? "null" : mb.getMenuCount());

        // 工具菜单含 hex 转换入口（Ctrl+Shift+B）
        boolean hasHex = false;
        for (int i = 0; i < mb.getMenuCount(); i++) {
            javax.swing.JMenu menu = mb.getMenu(i);
            for (int j = 0; j < menu.getItemCount(); j++) {
                javax.swing.JMenuItem it = menu.getItem(j);
                if (it != null && it.getAccelerator() != null
                        && it.getAccelerator().equals(KeyStroke.getKeyStroke(KeyEvent.VK_B,
                        InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK))) {
                    hasHex = true;
                }
            }
        }
        check("工具菜单含 Hex 转换(Ctrl+Shift+B)", hasHex, false);

        System.out.println("RESULT total=" + total + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
