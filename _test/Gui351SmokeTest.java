import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.ModernUI;
import cn.wxr.decompiler.ui.ThemeManager;

import javax.swing.SwingUtilities;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v3.5.1「高亮分色与编码扩容」GUI 冒烟（wxr 2026-12-04）：
 * 1. HTML/XML 的 MARKUP_* token 在极光主题下不再整页黑（标签名/定界/属性/属性值/注释/实体各有专属色）
 * 2. ERROR 系列 / SEPARATOR 等基础 token 也有配色，不再是正文黑
 * 3. 状态栏编码下拉扩容到 12 项（补 Big5/Shift_JIS/EUC-KR/windows-1252）
 * 4. 中文文件名 .html 打开后走 HTML 高亮模式（Syntax.of 扩展名识别）
 */
public class Gui351SmokeTest {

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

    public static void main(String[] args) throws Exception {
        ModernUI.apply(ThemeManager.builtin("aurora"));
        final MainFrame[] mf = new MainFrame[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() { mf[0] = new MainFrame(); }
        });
        final Object main = mf[0];

        // ---- 1. 编码列表扩容 ----
        Field fe = MainFrame.class.getDeclaredField("ENCODINGS");
        fe.setAccessible(true);
        String[] encs = (String[]) fe.get(null);
        check("编码列表扩到12项", encs.length == 12, encs.length);
        boolean hasBig5 = false, hasSJ = false, hasKr = false, has1252 = false;
        for (String s : encs) {
            if ("Big5".equals(s)) hasBig5 = true;
            if ("Shift_JIS".equals(s)) hasSJ = true;
            if ("EUC-KR".equals(s)) hasKr = true;
            if ("windows-1252".equals(s)) has1252 = true;
        }
        check("补 Big5", hasBig5, false);
        check("补 Shift_JIS", hasSJ, false);
        check("补 EUC-KR", hasKr, false);
        check("补 windows-1252", has1252, false);

        // ---- 2. 打开中文文件名 HTML 页签 ----
        File f = new File("build/_t351_sample.html");
        java.io.PrintStream ps = new java.io.PrintStream(f, "UTF-8");
        ps.println("<!DOCTYPE html>");
        ps.println("<!-- 报告单模板 -->");
        ps.println("<html><head><meta charset=\"utf-8\"></head><body>");
        ps.println("<div class=\"page\"><span>检验类别</span><input value=\"Z26060501\">&nbsp;</div>");
        ps.println("</body></html>");
        ps.close();
        String html = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");

        final Class<?> modeCls = Class.forName("cn.wxr.decompiler.ui.Syntax$Mode");
        @SuppressWarnings({"unchecked", "rawtypes"})
        Object modeHtml = Enum.valueOf((Class<? extends Enum>) modeCls.asSubclass(Enum.class), "HTML");
        Method open = MainFrame.class.getDeclaredMethod("openTab",
                String.class, File.class, boolean.class, boolean.class, modeCls, String.class, String.class);
        open.setAccessible(true);
        open.invoke(main, "preview-按样品报告单.html", f, false, false, modeHtml,
                "preview-按样品报告单.html", html);

        Method ac = MainFrame.class.getDeclaredMethod("activeCode");
        ac.setAccessible(true);
        final Object cv = ac.invoke(main);
        check("HTML页签已打开且为CodeView", cv != null, cv);
        if (cv != null) {
            Method md = cv.getClass().getDeclaredMethod("mode");
            md.setAccessible(true);
            check("中文.html模式=HTML", "HTML".equals(String.valueOf(md.invoke(cv))), md.invoke(cv));

            // ---- 3. MARKUP_* / 基础 token 分色断言（修复前全落正文色=整页黑） ----
            Object pane = fld(cv, "pane");
            javax.swing.text.JTextComponent tc = (javax.swing.text.JTextComponent) pane;
            java.awt.Color body = tc.getForeground();
            org.fife.ui.rsyntaxtextarea.SyntaxScheme s =
                    (org.fife.ui.rsyntaxtextarea.SyntaxScheme) pane.getClass()
                            .getMethod("getSyntaxScheme").invoke(pane);
            int[] marks = {
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_DELIMITER,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_NAME,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_ATTRIBUTE,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_ATTRIBUTE_VALUE,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_COMMENT,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_DTD,
                    org.fife.ui.rsyntaxtextarea.Token.MARKUP_ENTITY_REFERENCE,
                    org.fife.ui.rsyntaxtextarea.Token.ERROR_IDENTIFIER,
                    org.fife.ui.rsyntaxtextarea.Token.SEPARATOR};
            String[] names = {
                    "定界<>", "标签名", "属性名", "属性值", "标签注释",
                    "DOCTYPE", "HTML实体", "错误token", "分隔符"};
            for (int i = 0; i < marks.length; i++) {
                java.awt.Color fg = s.getStyle(marks[i]).foreground;
                check(names[i] + "不再是正文色", fg != null && !fg.equals(body), fg);
            }

            // ---- 4. 关键四色互异（标签名/属性名/属性值/定界符） ----
            java.awt.Color nameC = s.getStyle(org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_NAME).foreground;
            java.awt.Color attrC = s.getStyle(org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_ATTRIBUTE).foreground;
            java.awt.Color valC = s.getStyle(org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_ATTRIBUTE_VALUE).foreground;
            java.awt.Color delC = s.getStyle(org.fife.ui.rsyntaxtextarea.Token.MARKUP_TAG_DELIMITER).foreground;
            boolean distinct = !nameC.equals(attrC) && !nameC.equals(valC) && !nameC.equals(delC)
                    && !attrC.equals(valC) && !attrC.equals(delC) && !valC.equals(delC);
            check("标签名/属性/值/定界四色互异", distinct,
                    nameC + "/" + attrC + "/" + valC + "/" + delC);
        }

        System.out.println("RESULT total=" + total + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
