import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.ui.FindReplaceDialog;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;

import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.JComboBox;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * v3.4.2 GUI 冒烟（wxr 2026-12-04）：
 * 1. 语言子菜单：韩文/越南语项字体回退到逻辑复合字体 Dialog（修 ????/乱码），其余保持雅黑
 * 2. 查找对话框：全部 5 个页签的 查找/替换/文件类型/目录 输入框首选宽度 ≥ 260（修塌缩成箭头宽）
 * 3. fontFor/needsGlyphFallback 判定正确
 */
public class Gui342SmokeTest {

    static int fail = 0, total = 0;

    static void check(String name, boolean ok, Object detail) {
        total++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) fail++;
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(cn.wxr.decompiler.ui.ThemeManager.builtin("aurora"));
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        MainFrame main = mf[0];

        // ---- 1. fontFor 判定 ----
        check("fontFor 韩文→Dialog", "Dialog".equals(ModernUI.fontFor("한국어").getFamily()),
                ModernUI.fontFor("한국어").getFamily());
        check("fontFor 越南语→Dialog", "Dialog".equals(ModernUI.fontFor("Tiếng Việt").getFamily()),
                ModernUI.fontFor("Tiếng Việt").getFamily());
        check("fontFor 中文→雅黑", "Microsoft YaHei UI".equals(ModernUI.fontFor("简体中文").getFamily()),
                ModernUI.fontFor("简体中文").getFamily());
        check("fontFor 俄语→雅黑", "Microsoft YaHei UI".equals(ModernUI.fontFor("Русский").getFamily()),
                ModernUI.fontFor("Русский").getFamily());
        check("fontFor ASCII→雅黑", "Microsoft YaHei UI".equals(ModernUI.fontFor("English (en)").getFamily()),
                ModernUI.fontFor("English (en)").getFamily());

        // ---- 2. 语言子菜单字体 ----
        JMenu settings = findMenu(main, 2); // 文件 编辑 视图 搜索... 位置不定，遍历找带语言子菜单的
        JMenu langMenu = null;
        for (int i = 0; i < main.getJMenuBar().getMenuCount() && langMenu == null; i++) {
            JMenu m = main.getJMenuBar().getMenu(i);
            for (int j = 0; j < m.getMenuComponentCount(); j++) {
                if (m.getMenuComponent(j) instanceof JMenu) {
                    JMenu sub = (JMenu) m.getMenuComponent(j);
                    if (sub.getItemCount() == 12) { langMenu = sub; break; }
                }
            }
        }
        check("语言子菜单存在(12项)", langMenu != null && langMenu.getItemCount() == 12,
                langMenu == null ? "null" : langMenu.getItemCount());
        if (langMenu != null) {
            int dialogCount = 0;
            String koFont = "", viFont = "", zhFont = "";
            for (int i = 0; i < langMenu.getItemCount(); i++) {
                JMenuItem it = langMenu.getItem(i);
                String t = it == null ? "" : it.getText();
                // 语言项带 "✓  "/"    " 选中标记前缀，用 contains 匹配
                if (t.contains("한국어")) koFont = it.getFont().getFamily();
                if (t.contains("Tiếng")) viFont = it.getFont().getFamily();
                if (t.contains("简体中文")) zhFont = it.getFont().getFamily();
                if ("Dialog".equals(it.getFont().getFamily())) dialogCount++;
            }
            check("韩文项字体=Dialog", "Dialog".equals(koFont), koFont);
            check("越南语项字体=Dialog", "Dialog".equals(viFont), viFont);
            check("中文项字体=雅黑", "Microsoft YaHei UI".equals(zhFont), zhFont);
            check("回退项数量=2(韩文+越南语)", dialogCount == 2, dialogCount);
        }

        // ---- 3. 查找对话框输入框宽度 ----
        final FindReplaceDialog[] fd = new FindReplaceDialog[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { fd[0] = new FindReplaceDialog(main); }
        });
        FindReplaceDialog dlg = fd[0];
        String[] comboFields = {"fFind", "rFind", "rRepl", "dFind", "dRepl", "dDir", "pFind", "mFind"};
        List<String> bad = new ArrayList<String>();
        for (String fname : comboFields) {
            try {
                Field fl = FindReplaceDialog.class.getDeclaredField(fname);
                fl.setAccessible(true);
                @SuppressWarnings("unchecked")
                JComboBox<String> c = (JComboBox<String>) fl.get(dlg);
                int w = c.getPreferredSize().width;
                if (w < 260) bad.add(fname + "=" + w);
            } catch (Exception ex) {
                bad.add(fname + "=ERR " + ex.getMessage());
            }
        }
        check("查找对话框 8 个输入框宽度≥260", bad.isEmpty(), bad);
        Field tfl = FindReplaceDialog.class.getDeclaredField("dType");
        tfl.setAccessible(true);
        @SuppressWarnings("unchecked")
        JComboBox<String> dType = (JComboBox<String>) tfl.get(dlg);
        check("文件类型下拉宽度≥260", dType.getPreferredSize().width >= 260,
                dType.getPreferredSize().width);

        dlg.dispose();
        System.out.println("RESULT total=" + total + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }

    static JMenu findMenu(MainFrame main, int idx) {
        return main.getJMenuBar().getMenu(idx);
    }
}
