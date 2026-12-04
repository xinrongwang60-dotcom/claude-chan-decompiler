import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.SettingsDialog;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;

/**
 * v3.3.0 设置中心截图冒烟（wxr 2026-12-04）：
 * 1) 默认页=关于/支持，收款码缩略图已加载
 * 2) tabIndex 传参生效（构造顺序 bug 回归验证）
 * 3) AI 助手页截图
 * 输出 build/settings_about.png / build/settings_ai.png
 */
public class SettingsSmokeTest {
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

    /** 深度找组件树里的 JTabbedPane */
    private static JTabbedPane findTabs(java.awt.Component c) {
        if (c instanceof JTabbedPane) return (JTabbedPane) c;
        if (c instanceof java.awt.Container) {
            for (java.awt.Component ch : ((java.awt.Container) c).getComponents()) {
                JTabbedPane r = findTabs(ch);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static JLabel findDonateLabel(java.awt.Component c) {
        if (c instanceof JLabel) {
            JLabel lb = (JLabel) c;
            if (lb.getIcon() != null && lb.getIcon().getIconWidth() == 200) return lb;
        }
        if (c instanceof java.awt.Container) {
            for (java.awt.Component ch : ((java.awt.Container) c).getComponents()) {
                JLabel r = findDonateLabel(ch);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** 模态对话框截屏：辅助线程里 setVisible，主线程等待后 Robot 截屏再 dispose 解除模态 */
    private static BufferedImage shot(JDialog d, String png) throws Exception {
        final JDialog dlg = d;
        Thread t = new Thread(new Runnable() {
            public void run() { dlg.setVisible(true); }
        });
        t.start();
        Thread.sleep(1200);
        dlg.toFront(); // 置顶防止被其他窗口遮挡
        Thread.sleep(500);
        Rectangle r = new Rectangle(dlg.getLocationOnScreen(), dlg.getSize());
        BufferedImage img = new Robot().createScreenCapture(r);
        ImageIO.write(img, "png", new File(png));
        System.out.println("shot: " + png);
        dlg.dispose(); // 解除模态，辅助线程返回
        t.join(3000);
        return img;
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("coral-dark"));
        final MainFrame mf = new MainFrame(); // 不显示，仅作 owner

        // 1) 默认页 = 关于/支持
        SettingsDialog d0 = new SettingsDialog(mf, 0);
        JTabbedPane tabs = findTabs(d0.getContentPane());
        check("找到页签容器", tabs != null);
        check("默认页=关于/支持(0)", tabs != null && tabs.getSelectedIndex() == 0);
        JLabel donate = findDonateLabel(d0.getContentPane());
        check("收款码缩略图已加载(200px)", donate != null);
        shot(d0, "build/settings_about.png");

        // 2) tabIndex 传参生效（构造顺序 bug 回归）
        SettingsDialog d2 = new SettingsDialog(mf, 2);
        JTabbedPane t2 = findTabs(d2.getContentPane());
        check("tabIndex=2 选中历史备份页", t2 != null && t2.getSelectedIndex() == 2);
        d2.dispose();

        // 3) AI 助手页截图
        SettingsDialog d4 = new SettingsDialog(mf, 4);
        JTabbedPane t4 = findTabs(d4.getContentPane());
        check("tabIndex=4 选中 AI 助手页", t4 != null && t4.getSelectedIndex() == 4);
        shot(d4, "build/settings_ai.png");

        mf.dispose();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}
