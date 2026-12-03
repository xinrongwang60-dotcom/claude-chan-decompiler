package cn.wxr.decompiler.core;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 外部编辑器（Notepad++ 等）调用：探测、选择与启动（支持跳行） */
public final class ExternalEditor {
    private ExternalEditor() {}

    /** 探测可用编辑器：优先用户配置，再扫 Notepad++ 常见安装位置 */
    public static File detect() {
        Config c = Config.get();
        if (c.externalEditor != null && c.externalEditor.isFile()) return c.externalEditor;
        String[] candidates = {
                "C:\\Program Files\\Notepad++\\notepad++.exe",
                "C:\\Program Files (x86)\\Notepad++\\notepad++.exe",
                "D:\\Program Files\\Notepad++\\notepad++.exe",
                "D:\\Notepad++\\notepad++.exe",
                "E:\\Program Files\\Notepad++\\notepad++.exe",
        };
        for (String s : candidates) {
            File f = new File(s);
            if (f.isFile()) return f;
        }
        String lad = System.getenv("LOCALAPPDATA");
        if (lad != null) {
            File f = new File(lad, "Programs\\Notepad++\\notepad++.exe");
            if (f.isFile()) return f;
        }
        return null;
    }

    /** 用外部编辑器打开文件并跳到指定行（1 起）。找不到可执行文件时引导用户选择 */
    public static void open(final java.awt.Component parent, final String path, final int line) {
        File exe = detect();
        if (exe == null) {
            SwingUtilities.invokeLater(new Runnable() {
                public void run() {
                    File f = choose(parent);
                    if (f != null) launch(f, path, line);
                }
            });
            return;
        }
        launch(exe, path, line);
    }

    private static File choose(java.awt.Component parent) {
        String msg = "未找到 Notepad++，可手动指定编辑器路径（也支持其他编辑器，如 VS Code / Sublime）";
        JOptionPane.showMessageDialog(parent, msg, "外部编辑器", JOptionPane.INFORMATION_MESSAGE);
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("选择编辑器可执行文件");
        fc.setFileFilter(new FileNameExtensionFilter("可执行文件 (exe)", "exe"));
        if (fc.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        File f = fc.getSelectedFile();
        if (f == null || !f.isFile()) return null;
        Config.get().externalEditor = f;
        try {
            Config.get().save();
        } catch (Exception ignored) {
        }
        return f;
    }

    private static void launch(File exe, String path, int line) {
        List<String> cmd = new ArrayList<String>();
        cmd.add(exe.getAbsolutePath());
        cmd.add(path);
        if (line > 0) {
            // Notepad++ 语法 -n<行>；VS Code -g 行:列；Sublime 用 file:line 无法通用，仅 N++ 加跳行
            String name = exe.getName().toLowerCase();
            if (name.contains("notepad")) cmd.add("-n" + line);
            else if (name.contains("code")) cmd.add("-g");
            else if (name.contains("sublime")) cmd.add("--line");
            if (name.contains("code") || name.contains("sublime")) cmd.add(String.valueOf(line));
        }
        try {
            new ProcessBuilder(cmd).start();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "启动外部编辑器失败：" + e.getMessage(),
                    "外部编辑器", JOptionPane.WARNING_MESSAGE);
        }
    }
}
