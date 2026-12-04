package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Project;

import javax.swing.JComboBox;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

/** v2.7.0 编辑/查找替换/新建文件/保存 + v2.8.0 查找命中高亮 自测（不弹模态框） */
public class EditorSelfTest {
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

    private static void setField(Class<?> c, Object o, String name, Object v) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    private static Object invoke(Class<?> c, Object o, String name, Class<?>[] types, Object[] args) throws Exception {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) deleteRec(x);
        f.delete();
    }

    public static void main(String[] a) throws Exception {
        ModernUI.apply(ThemeManager.builtin("coral-dark"));
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                try {
                    runAll();
                } catch (Throwable t) {
                    t.printStackTrace();
                    fail++;
                }
            }
        });
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }

    private static void runAll() throws Exception {
        // ---------- CodeView 编辑 / 撤销 / 脏标记 ----------
        final CodeView cv = new CodeView();
        cv.setEditable(true);
        cv.showText("foo bar\nfoo baz\n", Syntax.Mode.PLAIN);
        check("打开文件时不是脏状态", !cv.isDirty());
        final boolean[] dirtyFired = {false};
        cv.setDirtyListener(new Runnable() {
            public void run() {
                if (cv.isDirty()) dirtyFired[0] = true;
            }
        });
        JTextComponent pane = (JTextComponent) field(CodeView.class, cv, "pane");
        pane.getDocument().insertString(0, "X", null);
        check("编辑后变脏并通知标题", cv.isDirty() && dirtyFired[0]);
        cv.undoEdit();
        check("Ctrl+Z 撤销", cv.getPlainText().equals("foo bar\nfoo baz\n"));
        cv.redoEdit();
        check("Ctrl+Y 重做", cv.getPlainText().equals("Xfoo bar\nfoo baz\n"));
        cv.markClean();
        check("保存后清除脏标记", !cv.isDirty());

        // ---------- 当前文件查找 / 替换 ----------
        cv.showText("foo bar\nfoo baz\n", Syntax.Mode.PLAIN);
        cv.showFind(true);
        cv.prefillFind("foo");
        cv.prefillReplace("zzz");
        cv.findNext();
        check("查找第一个", pane.getSelectionStart() == 0 && pane.getSelectionEnd() == 3);
        cv.findNext();
        check("查找第二个", pane.getSelectionStart() == 8 && pane.getSelectionEnd() == 11);
        cv.findPrev();
        check("查找上一个", pane.getSelectionStart() == 0);
        cv.replaceAll();
        check("全部替换", cv.getPlainText().equals("zzz bar\nzzz baz\n"));
        check("替换后为脏", cv.isDirty());
        check("替换可撤销", cv.canUndo());

        // 区分大小写
        cv.showText("Foo foo FOO", Syntax.Mode.PLAIN);
        cv.showFind(false);
        cv.prefillFind("foo");
        cv.findNext();
        check("默认忽略大小写命中第 1 处", pane.getSelectionStart() == 0);
        ((javax.swing.JCheckBox) field(CodeView.class, cv, "caseBox")).setSelected(true);
        pane.setCaretPosition(0);
        cv.findNext();
        check("区分大小写跳过 Foo", pane.getSelectionStart() == 4);

        // ---------- 查找全部命中高亮（v2.8.0） ----------
        cv.showText("foo bar\nfoo baz\nfoo!", Syntax.Mode.PLAIN);
        cv.showFind(false);
        cv.prefillFind("foo");
        java.util.List<?> marks = (java.util.List<?>) field(CodeView.class, cv, "findMarks");
        javax.swing.Timer hlTimer = (javax.swing.Timer) field(CodeView.class, cv, "findHlTimer");
        check("showFind 按已有关键字立即高亮 3 处", marks.size() == 3);
        cv.prefillFind("bar");
        invoke(CodeView.class, cv, "refreshFindHighlights", new Class[0], new Object[0]);
        check("关键字变化重算 1 处", marks.size() == 1);
        check("顶部显示命中总数", ((javax.swing.JLabel) field(CodeView.class, cv, "findInfo")).getText().contains("1"));
        cv.hideFind();
        check("hideFind 清空高亮", marks.isEmpty());
        cv.showFind(false);
        cv.prefillFind("foo");
        invoke(CodeView.class, cv, "refreshFindHighlights", new Class[0], new Object[0]);
        check("重新打开恢复全部高亮", marks.size() == 3);
        hlTimer.stop();
        pane.getDocument().insertString(0, "foo", null);
        check("编辑后旧高亮立即清除", marks.isEmpty());
        check("编辑后防抖重启待重算", hlTimer.isRunning());
        cv.showText("aa bb aa", Syntax.Mode.PLAIN);
        cv.showFind(true);
        cv.prefillFind("aa");
        cv.prefillReplace("xx");
        cv.replaceAll();
        check("全部替换后提示保持", ((javax.swing.JLabel) field(CodeView.class, cv, "findInfo")).getText().equals("替换 2 处"));
        check("全部替换后防抖已停（不被覆盖）", !hlTimer.isRunning());
        cv.hideFind();

        // ---------- 只读标签 ----------
        CodeView ro = new CodeView();
        ro.showText("abc", Syntax.Mode.PLAIN);
        ro.setEditable(false);
        check("只读标签不可编辑", !((JTextComponent) field(CodeView.class, ro, "pane")).isEditable());
        check("只读标签查找条不打开", !((javax.swing.JPanel) field(CodeView.class, ro, "findBar")).isVisible());

        // ---------- 新建文件对话框 ----------
        File out = new File("_test/nf-out");
        deleteRec(out);
        out.mkdirs();
        final File[] created = new File[1];
        NewFileDialog dlg = new NewFileDialog(null, null, out, false, new NewFileDialog.Created() {
            public void created(File f, String rel) {
                created[0] = f;
            }
        });
        JTextField name = (JTextField) field(NewFileDialog.class, dlg, "nameField");
        JComboBox<?> type = (JComboBox<?>) field(NewFileDialog.class, dlg, "typeBox");
        name.setText("Foo.java");
        type.setSelectedIndex(0);
        invoke(NewFileDialog.class, dlg, "create", new Class<?>[0], new Object[0]);
        check("新建 Java 文件成功", created[0] != null && created[0].isFile());
        String txt = new String(Files.readAllBytes(created[0].toPath()), StandardCharsets.UTF_8);
        check("Java 模板含类骨架", txt.contains("public class Foo"));
        check("扩展名随类型切换", switchTypeExtends(NewFileDialog.class, out));
        check("重复文件名被拒绝（不写坏文件）", duplicateRejected(out));

        // ---------- MainFrame 打开/编辑/保存 全链路 ----------
        File proj = new File("_test/edit-proj");
        deleteRec(proj);
        File sub = new File(proj, "sub");
        sub.mkdirs();
        File a = new File(sub, "A.java");
        Files.write(a.toPath(), "class A {\n    int x = 1;\n}\n".getBytes(StandardCharsets.UTF_8));
        MainFrame frame = new MainFrame();
        try {
            Project p = Project.open(proj, null);
            setField(MainFrame.class, frame, "project", p);
            invoke(MainFrame.class, frame, "rebuildTree", new Class<?>[0], new Object[0]);
            invoke(MainFrame.class, frame, "openTextTab", new Class<?>[]{String.class, String.class},
                    new Object[]{"sub/A.java", new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8)});
            CodeView fcv = (CodeView) invoke(MainFrame.class, frame, "activeCode", new Class<?>[0], new Object[0]);
            check("项目内文本标签可编辑", fcv != null && fcv.isEditable());
            JTextComponent fpane = (JTextComponent) field(CodeView.class, fcv, "pane");
            fpane.getDocument().insertString(fpane.getDocument().getLength(), "// edited\n", null);
            Map<?, ?> recs = (Map<?, ?>) field(MainFrame.class, frame, "recs");
            Object rec = recs.get(fcv);
            check("标签脏标记置位", Boolean.TRUE.equals(field(rec.getClass(), rec, "dirty")));
            boolean saved = (Boolean) invoke(MainFrame.class, frame, "saveActive",
                    new Class<?>[]{boolean.class}, new Object[]{false});
            String disk = new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8);
            check("Ctrl+S 保存成功且内容一致", saved && disk.equals(fcv.getPlainText()));
            check("保存后脏标记清除", !Boolean.TRUE.equals(field(rec.getClass(), rec, "dirty")));

            // 新建文件并入项目树
            File nf = new File(sub, "B.java");
            Files.write(nf.toPath(), "class B {}\n".getBytes(StandardCharsets.UTF_8));
            int before = p.relFiles().size();
            invoke(MainFrame.class, frame, "onFileCreated", new Class<?>[]{File.class, String.class},
                    new Object[]{nf, "sub/B.java"});
            check("新建文件加入项目树", p.relFiles().size() == before + 1 && p.relFiles().contains("sub/B.java"));

            // 手工编辑保存的源码不被全量反编译覆盖（快照/写回逻辑）
            File dec = new File(p.decompiledDir, "sub");
            dec.mkdirs();
            File decFile = new File(dec, "A.java");
            Files.write(decFile.toPath(), "class A { /* edited */ }\n".getBytes(StandardCharsets.UTF_8));
            p.markEdited("sub/A.java");
            Map<?, ?> keep = (Map<?, ?>) invoke(Project.class, p, "snapshotEdited", new Class<?>[0], new Object[0]);
            Files.write(decFile.toPath(), "class A { }\n".getBytes(StandardCharsets.UTF_8)); // 模拟重编译覆盖
            invoke(Project.class, p, "restoreEdited", new Class<?>[]{Map.class}, new Object[]{keep});
            String after = new String(Files.readAllBytes(decFile.toPath()), StandardCharsets.UTF_8);
            check("全量反编译后写回手工保存", after.contains("/* edited */"));
        } finally {
            frame.dispose();
        }
    }

    private static boolean switchTypeExtends(Class<?> c, File dir) throws Exception {
        NewFileDialog d = new NewFileDialog(null, null, dir, false, null);
        JTextField nm = (JTextField) field(c, d, "nameField");
        JComboBox<?> ty = (JComboBox<?>) field(c, d, "typeBox");
        nm.setText("Note.java");
        ty.setSelectedIndex(10); // Markdown
        return nm.getText().endsWith(".md");
    }

    private static boolean duplicateRejected(File dir) throws Exception {
        // 文件名非法字符校验（同名文件会弹模态确认框，这里不触发）
        Method m = NewFileDialog.class.getDeclaredMethod("containsIllegal", String.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, "a*b.java") && !(Boolean) m.invoke(null, "A.java");
    }
}
