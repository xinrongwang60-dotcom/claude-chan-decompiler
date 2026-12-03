import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.ui.AiChatPanel;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JSplitPane;
import javax.swing.Timer;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionListener;
import java.lang.reflect.Field;

/**
 * v3.4.3「优化AI助手」GUI 冒烟（wxr 2026-12-04）：
 * 1. AI 停靠面板改为可拖宽 JSplitPane，宽度记忆到 Config.aiDockWidth
 * 2. 隐藏后右边缘有「AI」标识条，点击恢复；二次打开不丢组件
 * 3. AI 面板内部：参数面板默认折叠、麦克风按钮、权限档常驻、对话/输入垂直分栏可拖
 * 4. 输入区高度记忆 Config.aiInputHeight
 */
public class Gui343SmokeTest {

    static int fail = 0, total = 0;

    static void check(String name, boolean ok, Object detail) {
        total++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) fail++;
    }

    /** 沿类层次找私有字段（MainFrame/AiChatPanel 均可直接走本类声明） */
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
        // 测试前置：显隐关、宽度/高度给已知值（Config 走真实读写路径）
        Config.get().aiDockVisible = false;
        Config.get().aiDockWidth = 500;
        Config.get().aiInputHeight = 150;

        ModernUI.apply(ThemeManager.builtin("aurora"));
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        final MainFrame main = mf[0];
        final Container cp = main.getContentPane();

        // ---- 1. 打开 AI 停靠面板：CENTER 换成 SplitPane ----
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { main.toggleAiDock(); }
        });
        check("打开后 aiDockVisible=true", Boolean.TRUE.equals(fld(main, "aiDockVisible")),
                fld(main, "aiDockVisible"));
        final JSplitPane[] sp = new JSplitPane[1];
        sp[0] = (JSplitPane) fld(main, "aiSplit");
        check("aiSplit 是水平分栏", sp[0] != null
                && sp[0].getOrientation() == JSplitPane.HORIZONTAL_SPLIT,
                sp[0] == null ? "null" : String.valueOf(sp[0].getOrientation()));
        Component centerComp = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.CENTER);
        check("打开后 CENTER=SplitPane", centerComp == sp[0], centerComp);
        Component eastOn = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.EAST);
        check("打开时 EAST 无标识条", eastOn == null, eastOn);

        // ---- 2. AI 面板内部组件 ----
        AiChatPanel p = (AiChatPanel) fld(main, "aiPanel");
        JButton mic = (JButton) fld(p, "micBtn");
        check("麦克风按钮存在", mic != null, mic);
        check("麦克风 tooltip=s58", mic != null && I18n.t("AiChatDialog.s58").equals(mic.getToolTipText()),
                mic == null ? "null" : mic.getToolTipText());
        JComboBox<?> scope = (JComboBox<?>) fld(p, "scope");
        check("权限档下拉 2 项(当前软件目录/完全访问权限)", scope != null && scope.getItemCount() == 2,
                scope == null ? "null" : scope.getItemCount());
        JSplitPane io = (JSplitPane) fld(p, "ioSplit");
        check("对话/输入垂直分栏存在", io != null && io.getOrientation() == JSplitPane.VERTICAL_SPLIT,
                io == null ? "null" : String.valueOf(io == null ? 0 : io.getOrientation()));
        Component cfg = (Component) fld(p, "cfgPanel");
        check("参数面板默认折叠", cfg != null && !cfg.isVisible(), cfg == null ? "null" : cfg.isVisible());

        // ---- 3. 拖宽记忆：设分隔条 → 触发防抖保存 → 配置里宽度≈面板宽 ----
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { main.setSize(1200, 800); }
        });
        SwingUtilities.invokeAndWait(new Runnable() { public void run() { } }); // 等一轮布局
        SwingUtilities.invokeAndWait(new Runnable() { public void run() { } });
        final int targetW = 500;
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                sp[0].setDividerLocation(cp.getWidth() - targetW);
            }
        });
        fireTimer((Timer) fld(main, "aiWidthTimer"));
        int savedW = Config.get().aiDockWidth;
        check("拖宽写回配置(≈500)", savedW >= 470 && savedW <= 530, savedW);

        // ---- 4. 隐藏：EAST 出现「AI」标识条，CENTER 换回主内容 ----
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { main.toggleAiDock(); }
        });
        check("隐藏后 aiDockVisible=false", Boolean.FALSE.equals(fld(main, "aiDockVisible")),
                fld(main, "aiDockVisible"));
        Component eastOff = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.EAST);
        String edgeText = "";
        if (eastOff instanceof Container && ((Container) eastOff).getComponentCount() > 0) {
            Component c0 = ((Container) eastOff).getComponent(0);
            if (c0 instanceof JButton) edgeText = ((JButton) c0).getText();
        }
        check("隐藏后 EAST=AI 标识条", "AI".equals(edgeText), edgeText);
        Component centerOff = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.CENTER);
        check("隐藏后 CENTER=主内容", centerOff == fld(main, "centerPane"), centerOff);

        // ---- 5. 二次打开：组件不丢（SplitPane 左组件自动复位）----
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { main.toggleAiDock(); }
        });
        check("二次打开 aiDockVisible=true", Boolean.TRUE.equals(fld(main, "aiDockVisible")),
                fld(main, "aiDockVisible"));
        Component center2 = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.CENTER);
        check("二次打开 CENTER=SplitPane", center2 == sp[0], center2);
        check("二次打开 SplitPane 左组件已复位", sp[0].getLeftComponent() != null,
                sp[0].getLeftComponent());
        Component east2 = ((BorderLayout) cp.getLayout()).getLayoutComponent(cp, BorderLayout.EAST);
        check("二次打开 EAST 无标识条", east2 == null, east2);

        // ---- 6. 输入区高度记忆 ----
        fireTimer((Timer) fld(p, "splitSaveTimer"));
        int savedH = Config.get().aiInputHeight;
        check("输入区高度写回配置(>64)", savedH > 64, savedH);

        System.out.println("RESULT total=" + total + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }

    /** 直接触发 Timer 的动作监听（跳过 700ms 真实等待） */
    static void fireTimer(Timer t) {
        if (t == null) return;
        for (ActionListener al : t.getActionListeners()) al.actionPerformed(null);
    }
}
