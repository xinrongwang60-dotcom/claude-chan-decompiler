import cn.wxr.decompiler.core.HexText;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.SwingUtilities;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v3.6.0 十六进制协议转换 E2E（wxr 2026-12-04）：
 * 通过反射调用 MainFrame.toggleHexProtocolText，验证 hex 文本 → 可读文本 → 再切回 hex 的完整往返。
 */
public class HexConvert360Test {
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
            } catch (NoSuchFieldException e) { c = c.getSuperclass(); }
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("aurora"));
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() { public void run() { mf[0] = new MainFrame(); } });
        final MainFrame main = mf[0];

        // 用 openTab 打开 hex 文本（走正常 tab 流程）
        final Class<?> modeCls = Class.forName("cn.wxr.decompiler.ui.Syntax$Mode");
        @SuppressWarnings({"unchecked", "rawtypes"})
        Object plain = Enum.valueOf((Class<? extends Enum>) modeCls.asSubclass(Enum.class), "PLAIN");
        File f = new File("build/_protocol_sample.txt");
        String hex = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        Method open = MainFrame.class.getDeclaredMethod("openTab",
                String.class, File.class, boolean.class, boolean.class, modeCls, String.class, String.class);
        open.setAccessible(true);
        open.invoke(main, "_protocol_sample.txt", f, false, false, plain, "_protocol_sample.txt", hex);
        Method ac = MainFrame.class.getDeclaredMethod("activeCode");
        ac.setAccessible(true);
        final Object cv = ac.invoke(main);
        check("hex 样本 tab 打开", cv != null, cv);
        if (cv == null) { System.out.println("RESULT total=" + total + " fail=" + fail); System.exit(1); }

        final String hexText = hex;
        // 第一次切换：hex → 文本
        final Method toggle = MainFrame.class.getDeclaredMethod("toggleHexProtocolText");
        toggle.setAccessible(true);
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { try { toggle.invoke(main); } catch (Exception e) { throw new RuntimeException(e); } }
        });
        Method getText = cv.getClass().getDeclaredMethod("getPlainText");
        getText.setAccessible(true);
        String decoded = (String) getText.invoke(cv);
        check("hex→文本 含 HELLO", decoded != null && decoded.contains("HELLO"), decoded);
        check("hex→文本 含 2026", decoded != null && decoded.contains("2026"), decoded);

        // 第二次切换：文本 → hex
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { try { toggle.invoke(main); } catch (Exception e) { throw new RuntimeException(e); } }
        });
        String reHex = (String) getText.invoke(cv);
        check("文本→hex 重新是 hex", reHex != null && reHex.trim().startsWith("48 45"), reHex);
        check("往返后仍可解回 HELLO", "HELLO".equals(HexText.toText(reHex, "UTF-8").substring(0, 5)),
                HexText.toText(reHex, "UTF-8"));

        System.out.println("RESULT total=" + total + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
