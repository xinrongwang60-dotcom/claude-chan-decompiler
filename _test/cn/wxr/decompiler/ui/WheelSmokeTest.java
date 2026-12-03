package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.SwingUtilities;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.MouseWheelEvent;
import javax.swing.JFrame;
import javax.swing.JScrollPane;

/**
 * v3.4.1 滚轮 bug 复现测试（wxr 2026-12-04）：
 * CodeView 装长文本，Robot 在代码区中心发真实 MouseWheelEvent，
 * 断言视口 Y 变化（下滚/上滚/系统事件队列直发）。
 */
public class WheelSmokeTest {

    static JScrollPane scrollForTest(CodeView cv) throws Exception {
        java.lang.reflect.Field fl = CodeView.class.getDeclaredField("scroll");
        fl.setAccessible(true);
        return (JScrollPane) fl.get(cv);
    }

    static int viewY(final JScrollPane sp) throws Exception {
        final int[] y = {-1};
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { y[0] = sp.getViewport().getViewPosition().y; }
        });
        return y[0];
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("coral-dark"));
        final CodeView cv = new CodeView();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3000; i++) sb.append("line ").append(i).append("  value=").append(i * 7).append("\n");
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { cv.showText(sb.toString(), Syntax.Mode.JAVA); }
        });
        final JFrame f = new JFrame("wheel-test");
        f.getContentPane().add(cv);
        f.setSize(900, 600);
        f.setLocation(60, 60);
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { f.setVisible(true); }
        });
        Thread.sleep(1200);

        final JScrollPane sp = scrollForTest(cv);
        int y0 = viewY(sp);

        Robot robot = new Robot();
        Point loc = f.getLocationOnScreen();
        int cx = loc.x + f.getWidth() / 2;
        int cy = loc.y + f.getHeight() / 2;
        robot.mouseMove(cx, cy);
        Thread.sleep(300);
        for (int i = 0; i < 5; i++) {
            robot.mouseWheel(1);
            Thread.sleep(120);
        }
        int y1 = viewY(sp);
        System.out.println("wheel DOWN: y0=" + y0 + " y1=" + y1);

        for (int i = 0; i < 20; i++) {
            robot.mouseWheel(-1);
            Thread.sleep(60);
        }
        int y2 = viewY(sp);
        System.out.println("wheel UP: y2=" + y2);

        // 不经过系统鼠标、直接往 EventQueue 投 MouseWheelEvent（区分系统层 vs 分发层）
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                Rectangle vr = sp.getViewport().getBounds();
                java.awt.Rectangle scr = javax.swing.SwingUtilities.convertRectangle(sp, vr, null);
                MouseWheelEvent mwe = new MouseWheelEvent(sp.getViewport(),
                        MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
                        scr.x + scr.width / 2, scr.y + scr.height / 2, 0, false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 5);
                java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(mwe);
            }
        });
        Thread.sleep(600);
        int y3 = viewY(sp);
        System.out.println("direct event: y3=" + y3);

        // 定向到 pane（RSyntaxTextArea，真实滚轮的最深目标组件）
        final javax.swing.JComponent paneC = paneOf(cv);
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                Rectangle r = paneC.getBounds();
                MouseWheelEvent mwe = new MouseWheelEvent(paneC,
                        MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
                        r.width / 2, r.height / 2, 0, false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 5);
                java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(mwe);
            }
        });
        Thread.sleep(600);
        int y4 = viewY(sp);
        System.out.println("direct to pane: y4=" + y4);

        // 定向到 RTextScrollPane 本体
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                Rectangle r = sp.getBounds();
                MouseWheelEvent mwe = new MouseWheelEvent(sp,
                        MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
                        r.width / 2, r.height / 2, 0, false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 5);
                java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(mwe);
            }
        });
        Thread.sleep(600);
        int y5 = viewY(sp);
        System.out.println("direct to scrollpane: y5=" + y5);

        f.dispose();
        boolean downOk = y1 > y0, upOk = y2 < y1, directOk = y3 > y2; // 各阶段相对上一阶段
        System.out.println("RESULT down=" + downOk + " up=" + upOk + " direct=" + directOk
                + " pane=" + (y4 > y3) + " scrollpane=" + (y5 > y4));
        System.exit((downOk && upOk && directOk && y4 > y3 && y5 > y4) ? 0 : 2);
    }

    static javax.swing.JComponent paneOf(CodeView cv) throws Exception {
        java.lang.reflect.Field fl = CodeView.class.getDeclaredField("pane");
        fl.setAccessible(true);
        return (javax.swing.JComponent) fl.get(cv);
    }
}
