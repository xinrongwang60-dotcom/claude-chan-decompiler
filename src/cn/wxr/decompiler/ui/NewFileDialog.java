/**
 * NewFileDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.Project;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 新建文件：选择名称、类型（自动套模板）与目录；jar/apk 项目写入解包缓存 */
public final class NewFileDialog extends JDialog {

    public interface Created {
        void created(File file, String rel);
    }

    private static final class Type {
        final String label;
        final String ext;
        final String kind;

        Type(String label, String ext, String kind) {
            this.label = label;
            this.ext = ext;
            this.kind = kind;
        }

        public String toString() {
            return label;
        }
    }

    private static List<Type> types() {
        List<Type> t = new ArrayList<Type>();
        t.add(new Type(I18n.t("NewFileDialog.s475"), ".java", "java"));
        t.add(new Type("XML (*.xml)", ".xml", "xml"));
        t.add(new Type("HTML (*.html)", ".html", "html"));
        t.add(new Type("JSON (*.json)", ".json", "json"));
        t.add(new Type("YAML (*.yml)", ".yml", "yml"));
        t.add(new Type("Properties (*.properties)", ".properties", "prop"));
        t.add(new Type("SQL (*.sql)", ".sql", "sql"));
        t.add(new Type("JavaScript (*.js)", ".js", "js"));
        t.add(new Type("TypeScript (*.ts)", ".ts", "js"));
        t.add(new Type("CSS (*.css)", ".css", "css"));
        t.add(new Type("Markdown (*.md)", ".md", "md"));
        t.add(new Type("Python (*.py)", ".py", "py"));
        t.add(new Type("Kotlin (*.kt)", ".kt", "js"));
        t.add(new Type("Go (*.go)", ".go", "go"));
        t.add(new Type(I18n.t("NewFileDialog.s476"), ".bat", "bat"));
        t.add(new Type("Shell (*.sh)", ".sh", "sh"));
        t.add(new Type(I18n.t("NewFileDialog.s477"), ".txt", "txt"));
        return t;
    }

    private final Project project;
    private final boolean archiveProject;
    private final Created listener;
    private final JTextField nameField = new JTextField("Untitled.java", 26);
    private final JComboBox<Type> typeBox = new JComboBox<Type>();
    private final JTextField dirField = new JTextField();
    private File dir;
    private boolean applyingType;

    public NewFileDialog(MainFrame owner, Project project, File defaultDir, boolean archiveProject,
                         Created listener) {
        super(owner, I18n.t("NewFileDialog.s478"), true);
        this.project = project;
        this.archiveProject = archiveProject;
        this.listener = listener;
        this.dir = defaultDir;

        for (Type t : types()) typeBox.addItem(t);
        typeBox.setSelectedIndex(0);
        nameField.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        dirField.setEditable(false);
        dirField.setText(dir.getAbsolutePath());
        dirField.setToolTipText(I18n.t("NewFileDialog.s479"));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 14, 4, 14));
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 8);
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0;
        form.add(new JLabel(I18n.t("NewFileDialog.s480")), c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(nameField, c);
        c.gridx = 2;
        c.weightx = 0;
        form.add(new JLabel(I18n.t("NewFileDialog.s481")), c);
        c.gridx = 3;
        c.weightx = 0;
        typeBox.setPreferredSize(new Dimension(190, 26));
        form.add(typeBox, c);

        c.gridx = 0;
        c.gridy = 1;
        c.weightx = 0;
        form.add(new JLabel(I18n.t("NewFileDialog.s482")), c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.weightx = 1;
        form.add(dirField, c);
        c.gridx = 3;
        c.gridwidth = 1;
        c.weightx = 0;
        JButton browse = new JButton(I18n.t("DiffDialog.s431"));
        form.add(browse, c);

        String noteText = archiveProject
                ? I18n.t("NewFileDialog.s483")
                : project != null ? I18n.t("NewFileDialog.s484") : I18n.t("NewFileDialog.s485");
        JLabel note = new JLabel(noteText);
        note.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        note.setForeground(ModernUI.MUTED);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 4;
        c.insets = new Insets(0, 0, 4, 0);
        form.add(note, c);

        add(form, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton ok = new JButton(I18n.t("NewFileDialog.s486"));
        JButton cancel = new JButton(I18n.t("MainFrame.s25"));
        bottom.add(ok);
        bottom.add(cancel);
        add(bottom, BorderLayout.SOUTH);

        typeBox.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                applyTypeToName();
            }
        });
        browse.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser(dir);
                fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                fc.setDialogTitle(I18n.t("NewFileDialog.s487"));
                if (fc.showOpenDialog(NewFileDialog.this) == JFileChooser.APPROVE_OPTION) {
                    dir = fc.getSelectedFile();
                    dirField.setText(dir.getAbsolutePath());
                }
            }
        });
        ok.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                create();
            }
        });
        cancel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        nameField.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                create();
            }
        });

        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        setSize(680, 250);
        setLocationRelativeTo(owner);
    }

    /** 切换类型时把默认文件名/已知扩展名换成新扩展名 */
    private void applyTypeToName() {
        if (applyingType) return;
        Type t = (Type) typeBox.getSelectedItem();
        if (t == null) return;
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            nameField.setText("Untitled" + t.ext);
            return;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        nameField.setText(base + t.ext);
        nameField.selectAll();
    }

    private void create() {
        Type t = (Type) typeBox.getSelectedItem();
        if (t == null) return;
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            warn(I18n.t("NewFileDialog.s488"));
            return;
        }
        if (name.equals(".") || name.equals("..") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || containsIllegal(name)) {
            warn(I18n.t("NewFileDialog.s489"));
            return;
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(t.ext)) name += t.ext;
        File target = new File(dir, name);
        if (target.isDirectory()) {
            warn(I18n.t("NewFileDialog.s490") + target.getAbsolutePath());
            return;
        }
        if (target.exists()) {
            warn(I18n.t("NewFileDialog.s491") + target.getAbsolutePath());
            return;
        }
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            warn(I18n.t("NewFileDialog.s492") + parent);
            return;
        }
        String text = template(t.kind, name, packageFor(target));
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8);
            try {
                w.write(text);
            } finally {
                w.close();
            }
        } catch (Exception ex) {
            warn(I18n.t("NewFileDialog.s493") + ex.getMessage());
            return;
        }
        String rel = relOf(target);
        dispose();
        if (listener != null) listener.created(target, rel);
    }

    private String relOf(File f) {
        if (project != null) {
            String rel = strictRel(project.unpackedDir, f);
            if (rel != null) return rel;
            rel = strictRel(project.decompiledDir, f);
            if (rel != null) return rel;
        }
        return f.getAbsolutePath();
    }

    private static String strictRel(File root, File f) {
        if (root == null || f == null) return null;
        try {
            String a = root.getCanonicalPath();
            String b = f.getCanonicalPath();
            if (b.startsWith(a + File.separator) && b.length() > a.length() + 1)
                return b.substring(a.length() + 1).replace('\\', '/');
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean containsIllegal(String s) {
        String bad = "\\:*?\"<>|";
        for (int i = 0; i < s.length(); i++)
            if (bad.indexOf(s.charAt(i)) >= 0 || s.charAt(i) < 0x20) return true;
        return false;
    }

    private void warn(String msg) {
        JOptionPane.showMessageDialog(this, msg, I18n.t("NewFileDialog.s478"), JOptionPane.WARNING_MESSAGE);
    }

    /** 由目标目录反推 Java 包名：优先去掉 src/main/java、src/ 前缀 */
    private String packageFor(File target) {
        if (project == null) return "";
        String rel = strictRel(project.unpackedDir, target.getParentFile());
        if (rel == null) return "";
        String p = rel.replace('\\', '/');
        if (p.startsWith("src/main/java/")) p = p.substring("src/main/java/".length());
        else if (p.equals("src/main/java")) p = "";
        else if (p.startsWith("src/")) p = p.substring(4);
        if (p.isEmpty()) return "";
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || !isJavaIdentifier(seg)) return "";
        }
        return p.replace('/', '.');
    }

    private static boolean isJavaIdentifier(String s) {
        if (s.isEmpty() || !Character.isJavaIdentifierStart(s.charAt(0))) return false;
        for (int i = 1; i < s.length(); i++)
            if (!Character.isJavaIdentifierPart(s.charAt(i))) return false;
        return true;
    }

    private static String template(String kind, String fileName, String pkg) {
        String base = fileName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        if ("java".equals(kind)) {
            StringBuilder sb = new StringBuilder();
            if (!pkg.isEmpty()) sb.append("package ").append(pkg).append(";\n\n");
            if (isJavaIdentifier(base) && Character.isJavaIdentifierStart(base.charAt(0))) {
                sb.append("public class ").append(base).append(" {\n\n}\n");
            } else {
                sb.append("// 文件名不是合法的 Java 类名，可自行修改类名\n")
                        .append("public class Main {\n\n}\n");
            }
            return sb.toString();
        }
        if ("xml".equals(kind)) return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<root>\n</root>\n";
        if ("html".equals(kind))
            return "<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n    <meta charset=\"UTF-8\">\n"
                    + "    <title>" + base + "</title>\n</head>\n<body>\n\n</body>\n</html>\n";
        if ("json".equals(kind)) return "{\n}\n";
        if ("yml".equals(kind)) return "# " + base + "\n";
        if ("prop".equals(kind)) return "# " + base + "\n";
        if ("sql".equals(kind)) return "-- " + base + "\n";
        if ("js".equals(kind)) return "// " + base + "\n";
        if ("css".equals(kind)) return "/* " + base + " */\n";
        if ("md".equals(kind)) return "# " + base + "\n\n";
        if ("py".equals(kind)) return "# -*- coding: utf-8 -*-\n";
        if ("go".equals(kind)) return "package main\n\nfunc main() {\n}\n";
        if ("bat".equals(kind)) return "@echo off\nchcp 65001 >nul\n";
        if ("sh".equals(kind)) return "#!/usr/bin/env bash\nset -e\n";
        return "";
    }
}
