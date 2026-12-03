import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.ui.EngineDialog;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.JComboBox;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.lang.reflect.Field;

/** v3.5.0 GUI 冒烟：引擎参数面板（wxr 2026-12-04） */
public class Gui350SmokeTest {
    static int fail = 0, total = 0;

    static void check(String name, boolean ok, Object detail) {
        total++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) fail++;
    }

    static Object fld(Object o, String n) throws Exception {
        Field f = o.getClass().getDeclaredField(n);
        f.setAccessible(true);
        return f.get(o);
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("aurora"));
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        final EngineDialog[] ed = new EngineDialog[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { ed[0] = new EngineDialog(mf[0]); }
        });
        EngineDialog d = ed[0];
        check("参数面板构造成功", d != null, d);

        JComboBox<?> preset = (JComboBox<?>) fld(d, "presetBox");
        check("预设下拉 5 项", preset.getItemCount() == 5, preset.getItemCount());
        JComboBox<?> threads = (JComboBox<?>) fld(d, "threadsBox");
        check("线程下拉 1自动+16档", threads.getItemCount() == 17, threads.getItemCount());
        JTextField custom = (JTextField) fld(d, "ffCustom");
        check("高级参数串输入框存在", custom != null, custom);
        JTextField cfr = (JTextField) fld(d, "cfrOpt");
        check("CFR 参数输入框存在", cfr != null, cfr);

        // 预设切换不炸、指纹确实改变
        Config c = Config.get();
        String fp0 = EngineOptions.fingerprint(c);
        EngineOptions.applyPreset(c, EngineOptions.PRESET_FAST);
        String fp1 = EngineOptions.fingerprint(c);
        check("切预设后缓存指纹改变", !fp0.equals(fp1), fp0 + " / " + fp1);
        EngineOptions.applyPreset(c, EngineOptions.PRESET_DEFAULT);

        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { d.dispose(); }
        });
        System.out.println("RESULT total=" + total + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}
