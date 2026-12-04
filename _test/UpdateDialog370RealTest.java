/**
 * UpdateDialog370RealTest —— 真实构造更新提示框，验证布局/按钮/文本不抛异常
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.ui.UpdateDialog;
import cn.wxr.decompiler.core.UpdateChecker;
import javax.swing.SwingUtilities;
import javax.swing.JButton;
import javax.swing.JTextArea;
import java.awt.Frame;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

public class UpdateDialog370RealTest {
    static int pass = 0, fail = 0;
    static void check(String n, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + n); }
        else { fail++; System.out.println("FAIL " + n); }
    }
    static List<Component> all(Container c) {
        List<Component> out = new ArrayList<Component>();
        for (Component x : c.getComponents()) {
            out.add(x);
            if (x instanceof Container) out.addAll(all((Container) x));
        }
        return out;
    }
    public static void main(String[] args) throws Exception {
        final UpdateChecker.UpdateInfo info = new UpdateChecker.UpdateInfo(
                "v9.9.9", "## 测试更新\n- 新增功能 A\n- 修复问题 B", "https://github.com/example/releases");
        final UpdateDialog[] d = new UpdateDialog[1];
        final Throwable[] err = new Throwable[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                try {
                    d[0] = new UpdateDialog(new Frame(), info);
                } catch (Throwable t) { err[0] = t; }
            }
        });
        check("dialog constructs without exception", err[0] == null);
        if (err[0] != null) { err[0].printStackTrace(); }
        if (d[0] != null) {
            check("dialog title set", d[0].getTitle() != null && !d[0].getTitle().isEmpty());
            check("dialog size reasonable", d[0].getWidth() >= 400 && d[0].getHeight() >= 300);
            List<Component> cs = all(d[0].getContentPane());
            int textButtons = 0, textareas = 0;
            boolean hasDownload = false, hasLater = false, hasSkip = false;
            for (Component c : cs) {
                if (c instanceof JButton) {
                    JButton b = (JButton) c;
                    String t = b.getText();
                    if (t != null && !t.trim().isEmpty()) {
                        textButtons++;
                        if (t.contains("下载")) hasDownload = true;
                        if (t.contains("稍后")) hasLater = true;
                        if (t.contains("跳过")) hasSkip = true;
                    }
                    // ModernUI.applyDialog 会加几个自绘的无文本窗口按钮（最小化/关闭），忽略
                }
                if (c instanceof JTextArea) {
                    textareas++;
                    JTextArea ta = (JTextArea) c;
                    check("notes shown in textarea", ta.getText() != null && ta.getText().contains("新增功能 A"));
                }
            }
            check("3 labeled buttons present", textButtons == 3);
            check("later + skip + download all present", hasLater && hasSkip && hasDownload);
            check("download button exists", hasDownload);
            check("notes textarea exists", textareas == 1);
            final UpdateDialog dd = d[0];
            SwingUtilities.invokeAndWait(new Runnable() {
                public void run() { dd.dispose(); }
            });
        }
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
