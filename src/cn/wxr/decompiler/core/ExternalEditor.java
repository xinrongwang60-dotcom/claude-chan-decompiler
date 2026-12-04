/**
 * ExternalEditor —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 外部编辑器调用（v2.9.4 新增）
 * 功能：用 Notepad++ / VS Code / Sublime 等外部编辑器打开文件并跳到指定行；
 *       探测顺序 = 用户配置(config.properties) → Notepad++ 常见安装位置 →
 *       LOCALAPPDATA；找不到时弹文件选择器让用户指定一次并记住。
 *       某些格式内置打不开/大文件时，用外部编辑器秒开是兜底方案。
 * 作者：wxr
 * 日期：2026-12-03
 */
public final class ExternalEditor {
    private ExternalEditor() {}

    /**
     * 探测可用编辑器可执行文件。
     * @return 找到的 exe（用户配置优先，再扫 Notepad++ 常见安装位置）；找不到返回 null
     */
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
            // v3.8.0 wxr：改用 File 分段拼路径，不再写死反斜杠。
            // 反斜杠在非 Windows 平台不是分隔符，会拼出找不到的路径。
            File f = new File(new File(new File(lad, "Programs"), "Notepad++"), "notepad++.exe");
            if (f.isFile()) return f;
        }
        return null;
    }

    /**
     * 用外部编辑器打开文件并跳到指定行（1 起）。
     * 找不到可执行文件时切换到 EDT 弹选择框，用户选定后保存配置再启动。
     * @param parent 父组件（弹窗定位用），可为 null
     * @param path   要打开的文件绝对路径
     * @param line   跳转行号（1 起），<=0 不跳行
     */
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

    /** 弹文件选择器让用户指定编辑器 exe，选定后持久化到 config.properties */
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

    /**
     * 启动编辑器进程并带跳行参数。
     * 跳行语法按 exe 名自动分支：Notepad++ 用 -n<行>，VS Code 用 -g <行>，Sublime 用 --line <行>；
     * 其他编辑器不带跳行参数（只打开文件）。
     */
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
