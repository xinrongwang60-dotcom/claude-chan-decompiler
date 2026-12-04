/**
 * Gui370SmokeTest —— v3.7.0 代码导航 GUI 冒烟
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.NavDialog;

import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** 验证 v3.7.0 导航：F12 全局绑定、菜单三项、NavIndex 字段、NavAction 接口、Target.javaRel */
public class Gui370SmokeTest {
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
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        MainFrame main = mf[0];

        // 1) F12 全局绑定
        JRootPane rp = main.getRootPane();
        KeyStroke f12 = KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0);
        Object navF12 = rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(f12);
        check("F12 全局绑定", navF12 != null, navF12);
        check("F12 有对应 Action", navF12 != null && rp.getActionMap().get(navF12) != null, navF12);

        // 2) 搜索菜单含三个导航入口（F12 / Ctrl+Alt+H / Ctrl+Alt+U）
        JMenu search = null;
        javax.swing.JMenuBar mb = main.getJMenuBar();
        for (int i = 0; i < mb.getMenuCount(); i++) {
            JMenu m = mb.getMenu(i);
            if (m.getItemCount() >= 0 && m.getText() != null && m.getText().contains("\u641c\u7d22")) {
                search = m; break;
            }
        }
        // 兼容英文语言：按 accelerator 找，不依赖文本
        boolean hasGoto = false, hasCallers = false, hasHierarchy = false;
        KeyStroke ksH = KeyStroke.getKeyStroke(KeyEvent.VK_H,
                InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK);
        KeyStroke ksU = KeyStroke.getKeyStroke(KeyEvent.VK_U,
                InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK);
        for (int i = 0; i < mb.getMenuCount(); i++) {
            JMenu m = mb.getMenu(i);
            for (int j = 0; j < m.getItemCount(); j++) {
                JMenuItem it = m.getItem(j);
                if (it == null || it.getAccelerator() == null) continue;
                KeyStroke ks = it.getAccelerator();
                if (f12.equals(ks)) hasGoto = true;
                if (ksH.equals(ks)) hasCallers = true;
                if (ksU.equals(ks)) hasHierarchy = true;
            }
        }
        check("菜单含跳转定义(F12)", hasGoto, hasGoto);
        check("菜单含查找调用者(Ctrl+Alt+H)", hasCallers, hasCallers);
        check("菜单含继承层级(Ctrl+Alt+U)", hasHierarchy, hasHierarchy);

        // 3) MainFrame 有 navIndex 字段且导航方法齐全
        check("navIndex 字段存在", fld(main, "navIndex") != null || fieldExists(main, "navIndex"), "field");
        check("codeNavigate 方法存在", methodExists(MainFrame.class, "codeNavigate"), "method");
        check("navJump 方法存在", methodExists(MainFrame.class, "navJump"), "method");

        // 4) NavIndex.Target.javaRel 路径映射
        java.lang.reflect.Constructor<?> ctor = null;
        for (java.lang.reflect.Constructor<?> c : NavIndex.Target.class.getDeclaredConstructors()) {
            c.setAccessible(true);
            ctor = c;
        }
        check("Target 构造器存在", ctor != null, ctor);
        Object target = ctor.newInstance("method", "cn/wxr/decompiler/core/NavIndex", "foo ()V", "test");
        Method javaRel = NavIndex.Target.class.getDeclaredMethod("javaRel");
        javaRel.setAccessible(true);
        String rel = (String) javaRel.invoke(target);
        check("Target.javaRel 映射", "cn/wxr/decompiler/core/NavIndex.java".equals(rel), rel);
        Object classTarget = ctor.newInstance("class", "a/b/Foo$Inner", null, "test");
        String rel2 = (String) javaRel.invoke(classTarget);
        check("Target.javaRel 内部类映射", "a/b/Foo.java".equals(rel2), rel2);

        // 5) NavDialog 类可加载、JumpAction 接口存在
        check("NavDialog 可加载", NavDialog.class != null, NavDialog.class);
        boolean hasJumpAction = false;
        for (Class<?> in : NavDialog.class.getDeclaredClasses())
            if ("JumpAction".equals(in.getSimpleName())) hasJumpAction = true;
        check("NavDialog.JumpAction 接口", hasJumpAction, hasJumpAction);

        // 6) CodeView.NavAction 接口存在
        Class<?> cvClass = Class.forName("cn.wxr.decompiler.ui.CodeView");
        boolean hasNavAction = false;
        for (Class<?> in : cvClass.getDeclaredClasses())
            if ("NavAction".equals(in.getSimpleName())) hasNavAction = true;
        check("CodeView.NavAction 接口", hasNavAction, hasNavAction);

        main.dispose();
        System.out.println("RESULT total=" + total + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }

    static boolean fieldExists(Object o, String name) {
        Class<?> c = o.getClass();
        while (c != null) {
            try { c.getDeclaredField(name); return true; }
            catch (NoSuchFieldException e) { c = c.getSuperclass(); }
        }
        return false;
    }

    static boolean methodExists(Class<?> c, String name) {
        for (java.lang.reflect.Method m : c.getDeclaredMethods())
            if (m.getName().equals(name)) return true;
        return false;
    }
}
