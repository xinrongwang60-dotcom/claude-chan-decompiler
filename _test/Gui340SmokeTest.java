import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.ui.AiChatPanel;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.SettingsDialog;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JMenu;
import javax.swing.MenuElement;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v3.4.0 GUI 冒烟（wxr 2026-12-04）：
 * 1) 主菜单栏存在独立「设置」菜单头，且语言子菜单有 12 项
 * 2) 帮助→关于弹窗高度恢复正常（不再超长）
 * 3) AI 停靠面板：toggleAiDock 显示/隐藏 + Config.aiDockVisible 持久化
 * 4) AI 面板协议下拉 2 项、端点/模型预设数量
 * 5) 设置中心语言下拉 12 项
 */
public class Gui340SmokeTest {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++;
        else fail++;
    }

    private static Object field(Class<?> c, Object o, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static JMenu findMenu(Container c, String title) {
        for (Component ch : c.getComponents()) {
            if (ch instanceof JMenu && ((JMenu) ch).getText().equals(title)) return (JMenu) ch;
            if (ch instanceof Container) {
                JMenu r = findMenu((Container) ch, title);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** 递归在菜单里找语言子菜单 */
    private static JMenu findLangMenu(MenuElement e, String title) {
        Component comp = e.getComponent();
        if (comp instanceof JMenu && ((JMenu) comp).getText().equals(title)) return (JMenu) comp;
        for (MenuElement sub : e.getSubElements()) {
            JMenu r = findLangMenu(sub, title);
            if (r != null) return r;
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("coral-dark"));
        Config.get().aiDockVisible = false; // 先关掉自动恢复，测试自己控制
        final MainFrame mf = new MainFrame();
        mf.setVisible(true);
        Thread.sleep(800);

        // 1) 设置菜单头 + 语言子菜单
        JMenu mSettings = findMenu(mf.getJMenuBar(), "设置");
        check("设置菜单头存在", mSettings != null);
        JMenu langMenu = mSettings != null ? findLangMenu(mSettings, "语言") : null;
        check("语言子菜单存在", langMenu != null);
        check("语言子菜单=12 项", langMenu != null && langMenu.getItemCount() == 12);

        // 2) 关于弹窗高度
        final Method showAbout = MainFrame.class.getDeclaredMethod("showAbout");
        showAbout.setAccessible(true);
        final int[] dlgHeight = {-1};
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    showAbout.invoke(mf);
                } catch (Exception ignored) {
                }
            }
        });
        t.start();
        Thread.sleep(1500);
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog && w.isShowing()) {
                JDialog d = (JDialog) w;
                if (d.getTitle() != null && d.getTitle().contains("关于")) {
                    dlgHeight[0] = d.getHeight();
                    System.out.println("DEBUG about dialog: title=" + d.getTitle() + " size=" + d.getSize());
                    d.dispose();
                }
            }
        }
        t.join(3000);
        check("关于弹窗已弹出", dlgHeight[0] > 0);
        check("关于弹窗不再超长(高度<340)", dlgHeight[0] > 0 && dlgHeight[0] < 340);

        // 3) AI 停靠面板 显隐 + 持久化
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf.toggleAiDock(); }
        });
        Thread.sleep(600);
        final Component[] east = {null};
        for (Component c : mf.getContentPane().getComponents()) {
            if (c instanceof AiChatPanel) east[0] = c;
        }
        check("AI 面板已加入主窗", east[0] != null);
        check("AI 面板可见", east[0] != null && east[0].isVisible());
        check("aiDockVisible=true 已持久化", Config.get().aiDockVisible);
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf.toggleAiDock(); }
        });
        Thread.sleep(300);
        check("AI 面板已隐藏", east[0] != null && !east[0].isVisible());
        check("aiDockVisible=false 已持久化", !Config.get().aiDockVisible);

        // 4) AI 面板预设（重新打开面板检查内部组件）
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf.toggleAiDock(); }
        });
        Thread.sleep(400);
        JComboBox<?> baseUrl = (JComboBox<?>) field(AiChatPanel.class, east[0], "baseUrl");
        JComboBox<?> model = (JComboBox<?>) field(AiChatPanel.class, east[0], "model");
        JComboBox<?> protoBox = (JComboBox<?>) field(AiChatPanel.class, east[0], "protoBox");
        check("端点预设≥11 项", baseUrl.getItemCount() >= 11);
        check("模型预设≥10 项", model.getItemCount() >= 10);
        check("协议下拉=2 项(OpenAI/Anthropic)", protoBox.getItemCount() == 2);
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf.toggleAiDock(); }
        });

        // 5) 设置中心语言下拉 12 项
        SettingsDialog sd = new SettingsDialog(mf, 1);
        JComboBox<?> langBox = (JComboBox<?>) field(SettingsDialog.class, sd, "langBox");
        check("设置中心语言下拉=12 项", langBox.getItemCount() == 12);
        sd.dispose();

        mf.dispose();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}
