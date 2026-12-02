package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.ArchiveOpener;
import cn.wxr.decompiler.core.ClassInfo;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.IoUtil;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.FernflowerEngine;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TreeSelectionEvent;
import javax.swing.event.TreeSelectionListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeNode;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainFrame extends JFrame {

    private static final String[] ENCODINGS = {
            "自动检测", "UTF-8", "GBK", "GB18030", "UTF-16", "UTF-16BE", "UTF-16LE", "ISO-8859-1"};

    private static final Set<String> BINARY_EXTS = new HashSet<String>(Arrays.asList(
            "png", "jpg", "jpeg", "gif", "bmp", "ico", "webp", "tif", "tiff", "woff", "woff2",
            "ttf", "otf", "eot", "so", "dll", "exe", "dylib", "bin", "dat", "pdf", "mp3", "mp4",
            "zip", "jar", "war", "ear", "class", "7z", "rar", "gz", "cab", "msi", "apk", "dex"));

    static final class FileNode {
        final String rel;
        final String label;
        final int type; // 0 目录 1 class 2 文本 3 二进制

        FileNode(String rel, String label, int type) {
            this.rel = rel;
            this.label = label;
            this.type = type;
        }

        public String toString() {
            return label;
        }
    }

    private static final class TabRec {
        final String rel;
        final File file;
        final boolean isJava;
        final boolean binary;
        final Syntax.Mode mode;
        final String title;

        TabRec(String rel, File file, boolean isJava, boolean binary, Syntax.Mode mode, String title) {
            this.rel = rel;
            this.file = file;
            this.isJava = isJava;
            this.binary = binary;
            this.mode = mode;
            this.title = title;
        }
    }

    private static final class OutEntry {
        final int line;
        final String label;

        OutEntry(int line, String label) {
            this.line = line;
            this.label = label;
        }

        public String toString() {
            return label;
        }
    }

    private final FernflowerEngine fernflower = new FernflowerEngine();
    private final CfrEngine cfrEngine = new CfrEngine();
    private Engine engine = fernflower;

    private Project project;
    private static MainFrame current;
    private static File lastInput;

    private final JTree tree = new JTree(new DefaultMutableTreeNode("（未打开）"));
    private final JTabbedPane tabs = new JTabbedPane(JTabbedPane.SCROLL_TAB_LAYOUT);
    private final JTabbedPane leftTabs = new JTabbedPane(JTabbedPane.BOTTOM);
    private final Map<Component, TabRec> recs = new HashMap<Component, TabRec>();
    private final DefaultListModel<OutEntry> outlineModel = new DefaultListModel<OutEntry>();
    private final JList<OutEntry> outlineList = new JList<OutEntry>(outlineModel);
    private final java.util.List<OutEntry> outlineAll = new java.util.ArrayList<OutEntry>();

    private final JLabel statusLabel = new JLabel("就绪 —— 拖入或打开文件（class / jar / war / zip / apk / dex / 任意文本）");
    private final JLabel posLabel = new JLabel(" ");
    private final JLabel engineLabel = new JLabel(" ");
    private final JLabel countLabel = new JLabel(" ");
    private final JProgressBar progressBar = new JProgressBar();
    private final JComboBox<String> encCombo = new JComboBox<String>(ENCODINGS);
    private final JTextField filterField = new JTextField();

    private final JCheckBoxMenuItem miInner = new JCheckBoxMenuItem("显示内部类（Xxx$Yyy）");
    private final JCheckBoxMenuItem miWrap = new JCheckBoxMenuItem("自动换行");
    private final SearchPanel searchPanel;
    private JRadioButtonMenuItem rbFern, rbCfr;

    private final Timer filterTimer = new Timer(300, new ActionListener() {
        public void actionPerformed(ActionEvent e) {
            rebuildTree();
        }
    });
    private final AtomicInteger clickSeq = new AtomicInteger();
    private final ExecutorService clickExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "dcn-click");
            t.setDaemon(true);
            return t;
        }
    });
    private volatile boolean firstSourceShown;

    public MainFrame() {
        super(Config.APP_NAME + " v" + Config.VERSION);
        current = this;
        setWindowIcons();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1366, 850);
        setMinimumSize(new Dimension(1024, 660));
        setLocationRelativeTo(null);
        searchPanel = new SearchPanel(this);
        tabs.addChangeListener(new javax.swing.event.ChangeListener() {
            public void stateChanged(javax.swing.event.ChangeEvent e) {
                activeTabChanged();
            }
        });
        outlineList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                CodeView cv = activeCode();
                int i = outlineList.locationToIndex(e.getPoint());
                if (cv != null && i >= 0 && outlineList.getCellBounds(i, i).contains(e.getPoint())) {
                    cv.showLine(outlineModel.get(i).line);
                }
            }
        });
        tree.setRowHeight(24);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
                setOpaque(false);
                setIcon(null);
                Object u = value;
                if (value instanceof DefaultMutableTreeNode)
                    u = ((DefaultMutableTreeNode) value).getUserObject();
                if (u instanceof FileNode) {
                    FileNode fn = (FileNode) u;
                    setIcon(ModernUI.treeIcon(fn.type));
                    setText(fn.label);
                    Font base = new Font("Microsoft YaHei UI", fn.type == 0 ? Font.BOLD : Font.PLAIN, 13);
                    setFont(base);
                    setForeground(sel ? ModernUI.TEXT
                            : fn.type == 0 ? ModernUI.TEXT
                            : fn.type == 1 ? ModernUI.TEXT : ModernUI.MUTED);
                }
                return this;
            }
        });
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.addTreeSelectionListener(new TreeSelectionListener() {
            public void valueChanged(TreeSelectionEvent e) {
                onTreeSelect();
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                maybeShowTreePopup(e);
            }

            public void mouseReleased(MouseEvent e) {
                maybeShowTreePopup(e);
            }
        });
        filterTimer.setRepeats(false);
        filterField.setToolTipText("按类名/文件名过滤左侧树（回车立即应用）");
        filterField.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                filterTimer.stop();
                rebuildTree();
            }
        });
        filterField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                filterTimer.restart();
            }

            public void removeUpdate(DocumentEvent e) {
                filterTimer.restart();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        JMenuBar bar = buildMenu();
        setJMenuBar(bar);
        ModernMenuUI.apply(bar);
        Container cp = getContentPane();
        cp.setLayout(new BorderLayout());
        cp.add(buildToolbar(), BorderLayout.NORTH);
        JPanel center = new JPanel(new BorderLayout());
        // 左侧模块 dock：文件 / 大纲 / 搜索
        leftTabs.addTab("文件", new JScrollPane(tree));
        leftTabs.addTab("大纲", buildOutlinePane());
        leftTabs.addTab("搜索", searchPanel);
        outlineList.setToolTipText(null);
        outlineModel.addElement(new OutEntry(0, "（打开 Java 源码后显示结构）"));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftTabs, tabs);
        split.setResizeWeight(0.26);
        split.setDividerLocation(300);
        split.setBorder(null);
        center.add(split, BorderLayout.CENTER);
        cp.add(center, BorderLayout.CENTER);
        cp.add(buildStatusBar(), BorderLayout.SOUTH);
        setupDragDrop();
        openWelcomeTab();
        refreshEngines();
        ModernUI.applyTabs(tabs);
        ModernUI.applyTabs(leftTabs);
        ModernUI.applyTo(getContentPane());
        if (lastInput != null) openInput(lastInput);
    }

    private void setWindowIcons() {
        java.util.List<Image> imgs = new java.util.ArrayList<Image>();
        int[] sizes = {256, 128, 64, 48, 32, 16};
        for (int s : sizes) {
            java.io.InputStream in = MainFrame.class.getResourceAsStream("/res/claude_chan_" + s + ".png");
            if (in == null) continue;
            try {
                Image img = ImageIO.read(in);
                if (img != null) imgs.add(img);
            } catch (Exception ignored) {
            } finally {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
        if (imgs.isEmpty()) {
            File f = new File(Config.get().appDir, "icons/claude_chan_256.png");
            if (f.isFile()) {
                try {
                    Image img = ImageIO.read(f);
                    if (img != null) imgs.add(img);
                } catch (Exception ignored) {
                }
            }
        }
        if (!imgs.isEmpty()) setIconImages(imgs);
    }

    private Container buildOutlinePane() {
        JPanel p = new JPanel(new BorderLayout());
        p.add(new JScrollPane(outlineList), BorderLayout.CENTER);
        return p;
    }

    private void openWelcomeTab() {
        String s = "欢迎使用 Claude 大小姐反编译工坊\n\n"
                + "支持打开：class / jar / war / ear / zip / apk / dex / 文件夹，以及任意普通文件\n"
                + "  ·  class 自动反编译（Fernflower / CFR 双引擎，引擎菜单切换）\n"
                + "  ·  apk / dex 先用 dex2jar 转成 class 再反编译（APK 资源同时可浏览）\n"
                + "  ·  文本类全部可看：java xml json yml properties sql js css md bat log…（多语言着色）\n"
                + "  ·  二进制文件给十六进制预览\n"
                + "  ·  中文文件名 / GBK 编码自动兼容\n\n"
                + "操作\n"
                + "  ·  左侧「文件」树单击打开；顶部多标签，标签可关闭\n"
                + "  ·  左侧「大纲」显示当前 Java 类的结构（类/字段/方法），点击跳行\n"
                + "  ·  左侧「搜索」跨全部反编译源码全文检索：支持正则、模糊关键字、模糊文件名、按类型过滤\n"
                + "  ·  搜索 → 查找替换（Ctrl+H）：预览差异后全局/单文件替换，自动快照，可到改动历史还原\n"
                + "  ·  右键类名或代码选中词：查找引用；右键包/类：导出此包/此类\n"
                + "  ·  Ctrl+滚轮 缩放代码字号；视图菜单切主题/自动换行\n"
                + "  ·  状态栏可切换当前文件编码（UTF-8 / GBK / UTF-16…）\n"
                + "  ·  文件 → 导出全部源码（按包结构）\n\n"
                + "将文件拖进窗口即可开始。";
        openTab("welcome", null, false, false, Syntax.Mode.PLAIN, "欢迎使用", s);
    }

    private JMenuBar buildMenu() {
        JMenuBar mb = new JMenuBar();

        JMenu mFile = new JMenu("文件(F)");
        mFile.setMnemonic(KeyEvent.VK_F);
        JMenuItem miOpen = new JMenuItem("打开文件…");
        miOpen.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_O, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miOpen.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openFile();
            }
        });
        JMenuItem miOpenDir = new JMenuItem("打开文件夹…");
        miOpenDir.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openDir();
            }
        });
        JMenuItem miClose = new JMenuItem("关闭当前标签");
        miClose.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_W, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miClose.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                closeActiveTab();
            }
        });
        JMenuItem miCloseAll = new JMenuItem("关闭全部标签");
        miCloseAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                tabs.removeAll();
                recs.clear();
                activeTabChanged();
            }
        });
        JMenuItem miExportAll = new JMenuItem("导出全部源码…");
        miExportAll.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_E, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miExportAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportAll();
            }
        });
        JMenuItem miExportCur = new JMenuItem("导出当前文件…");
        miExportCur.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportCurrent();
            }
        });
        JMenuItem miExit = new JMenuItem("退出");
        miExit.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                System.exit(0);
            }
        });
        mFile.add(miOpen);
        mFile.add(miOpenDir);
        mFile.addSeparator();
        mFile.add(miClose);
        mFile.add(miCloseAll);
        mFile.addSeparator();
        mFile.add(miExportAll);
        mFile.add(miExportCur);
        mFile.addSeparator();
        mFile.add(miExit);

        JMenu mEdit = new JMenu("编辑(E)");
        mEdit.setMnemonic(KeyEvent.VK_E);
        JMenuItem miCopy = new JMenuItem("复制");
        miCopy.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miCopy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.copy();
            }
        });
        JMenuItem miSelAll = new JMenuItem("全选");
        miSelAll.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_A, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miSelAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.selectAllText();
            }
        });
        mEdit.add(miCopy);
        mEdit.add(miSelAll);

        JMenu mView = new JMenu("视图(V)");
        mView.setMnemonic(KeyEvent.VK_V);
        JMenuItem miExp = new JMenuItem("展开全部");
        miExp.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
            }
        });
        JMenuItem miCol = new JMenuItem("折叠全部");
        miCol.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                for (int i = tree.getRowCount() - 1; i >= 0; i--) tree.collapseRow(i);
                tree.expandRow(0);
            }
        });
        miInner.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                rebuildTree();
            }
        });
        miWrap.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                for (int i = 0; i < tabs.getTabCount(); i++) {
                    CodeView cv = tabAt(i);
                    if (cv != null) cv.setWrap(miWrap.isSelected());
                }
            }
        });
        mView.add(miExp);
        mView.add(miCol);
        mView.addSeparator();
        mView.add(miInner);
        mView.add(miWrap);
        mView.addSeparator();
        mView.add(buildThemeMenu());

        JMenu mSearch = new JMenu("搜索(S)");
        mSearch.setMnemonic(KeyEvent.VK_S);
        JMenuItem miSearch = new JMenuItem("全文搜索…");
        miSearch.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miSearch.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                leftTabs.setSelectedIndex(2);
                searchPanel.focusInput();
            }
        });
        JMenuItem miClearFilter = new JMenuItem("清除文件过滤");
        miClearFilter.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                filterField.setText("");
            }
        });
        JMenuItem miReplace = new JMenuItem("查找替换…");
        miReplace.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miReplace.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                new ReplaceDialog(MainFrame.this).setVisible(true);
            }
        });
        JMenuItem miHistory = new JMenuItem("改动历史…");
        miHistory.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showHistoryDialog();
            }
        });
        mSearch.add(miSearch);
        mSearch.add(miReplace);
        mSearch.add(miHistory);
        mSearch.add(miClearFilter);

        JMenu mEngine = new JMenu("引擎(G)");
        mEngine.setMnemonic(KeyEvent.VK_G);
        rbFern = new JRadioButtonMenuItem();
        rbCfr = new JRadioButtonMenuItem();
        rbFern.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                switchEngine(fernflower);
                refreshEngines();
            }
        });
        rbCfr.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                switchEngine(cfrEngine);
                refreshEngines();
            }
        });
        ButtonGroup bg = new ButtonGroup();
        bg.add(rbFern);
        bg.add(rbCfr);
        JMenuItem miEngSet = new JMenuItem("引擎设置…");
        miEngSet.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                new EngineDialog(MainFrame.this).setVisible(true);
            }
        });
        mEngine.add(rbFern);
        mEngine.add(rbCfr);
        mEngine.addSeparator();
        mEngine.add(miEngSet);

        JMenu mHelp = new JMenu("帮助(H)");
        mHelp.setMnemonic(KeyEvent.VK_H);
        JMenuItem miHelp = new JMenuItem("使用说明");
        miHelp.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0));
        miHelp.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showHelp();
            }
        });
        JMenuItem miAbout = new JMenuItem("关于");
        miAbout.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showAbout();
            }
        });
        mHelp.add(miHelp);
        mHelp.add(miAbout);

        mb.add(mFile);
        mb.add(mEdit);
        mb.add(mView);
        mb.add(mSearch);
        mb.add(mEngine);
        mb.add(mHelp);
        mb.setBackground(ModernUI.SURFACE);
        mb.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ModernUI.BORDER));
        return mb;
    }

    /** 视图 → 主题：内置 + 已导入的 IDEA 主题，选中即保存并重建窗口 */
    private JMenu buildThemeMenu() {
        JMenu m = new JMenu("主题");
        ButtonGroup group = new ButtonGroup();
        final String cur = ThemeManager.currentId();
        for (final ThemeManager.Palette p : ThemeManager.allThemes()) {
            JRadioButtonMenuItem mi = new JRadioButtonMenuItem(p.name, p.id.equals(cur));
            mi.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    restartWithTheme(p.id);
                }
            });
            group.add(mi);
            m.add(mi);
        }
        m.addSeparator();
        JMenuItem miImport = new JMenuItem("导入 IDEA 主题 JSON…");
        miImport.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                importIdeaTheme();
            }
        });
        JMenuItem miDir = new JMenuItem("打开主题目录");
        miDir.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                try {
                    java.awt.Desktop.getDesktop().open(ThemeManager.themeDir());
                } catch (Exception ex) {
                    statusLabel.setText("主题目录：" + ThemeManager.themeDir().getAbsolutePath());
                }
            }
        });
        m.add(miImport);
        m.add(miDir);
        return m;
    }

    private void importIdeaTheme() {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
        fc.setDialogTitle("导入 IDEA 主题（.theme.json）");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "IntelliJ 主题 (*.theme.json, *.json)", "json"));
        if (fc.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) return;
        final File src = fc.getSelectedFile();
        ThemeManager.Palette p;
        try {
            p = ThemeManager.fromIdeaTheme(src);
            ThemeManager.saveCustom(p);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "导入失败：" + ex.getMessage()
                            + "\n\n只支持 IntelliJ 系颜色主题 JSON（.theme.json / .json）。"
                            + "\n插件 jar 里的主题不是颜色文件，无法直接使用。",
                    "导入 IDEA 主题", JOptionPane.WARNING_MESSAGE);
            return;
        }
        restartWithTheme(p.id);
    }

    private JToolBar buildToolbar() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        tb.setBackground(ModernUI.SURFACE);
        tb.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(3, 6, 3, 4)));
        addBtn(tb, "打开", "打开文件（Ctrl+O）", new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openFile();
            }
        });
        Component last = tb.getComponent(tb.getComponentCount() - 1);
        if (last instanceof JButton) ((JButton) last).putClientProperty("modern.accent", true);
        addBtn(tb, "导出全部源码", "全量反编译并按包结构导出（Ctrl+E）", new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportAll();
            }
        });
        addBtn(tb, "全文搜索", "跨全部反编译源码搜索（Ctrl+Shift+F）", new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                leftTabs.setSelectedIndex(2);
                searchPanel.focusInput();
            }
        });
        tb.addSeparator();
        tb.add(new JLabel(" 过滤:"));
        filterField.setPreferredSize(new Dimension(190, 27));
        filterField.setMaximumSize(new Dimension(260, 27));
        tb.add(filterField);
        return tb;
    }

    private static void addBtn(JToolBar tb, String text, String tip, ActionListener a) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new Insets(2, 10, 2, 10));
        b.addActionListener(a);
        tb.add(b);
    }

    private Container buildStatusBar() {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setBackground(ModernUI.SURFACE);
        engineLabel.setForeground(ModernUI.ACCENT);
        countLabel.setForeground(ModernUI.MUTED);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        p.add(statusLabel, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        posLabel.setPreferredSize(new Dimension(110, 18));
        right.add(posLabel);
        encCombo.setPreferredSize(new Dimension(110, 22));
        encCombo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                applyEncoding();
            }
        });
        encCombo.setToolTipText("切换当前文件编码");
        right.add(encCombo);
        right.add(engineLabel);
        right.add(countLabel);
        progressBar.setPreferredSize(new Dimension(140, 14));
        right.add(progressBar);
        p.add(right, BorderLayout.EAST);
        return p;
    }

    private void setupDragDrop() {
        TransferHandler h = new TransferHandler() {
            public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            public boolean importData(TransferSupport s) {
                try {
                    Transferable t = s.getTransferable();
                    Object data = t.getTransferData(DataFlavor.javaFileListFlavor);
                    if (data instanceof java.util.List && !((java.util.List<?>) data).isEmpty()) {
                        Object o = ((java.util.List<?>) data).get(0);
                        if (o instanceof File) {
                            openInput((File) o);
                            return true;
                        }
                    }
                } catch (Exception ignored) {
                }
                return false;
            }
        };
        setTransferHandler(h);
        tree.setTransferHandler(h);
        filterField.setTransferHandler(h);
    }

    private void openFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("打开文件（class / jar / war / zip / apk / dex / 任意文件）");
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            openInput(fc.getSelectedFile());
    }

    private void openDir() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("打开文件夹");
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            openInput(fc.getSelectedFile());
    }

    public void openInput(final File f) {
        if (f == null || !f.exists()) {
            JOptionPane.showMessageDialog(this, "路径不存在: " + f, "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        lastInput = f.getAbsoluteFile();
        statusLabel.setText("正在解析: " + f.getName() + " …");
        progressBar.setIndeterminate(true);
        final Engine eng = engine;
        new SwingWorker<Project, Void>() {
            private String errDetail;

            protected Project doInBackground() {
                try {
                    return Project.open(f, eng);
                } catch (Exception e) {
                    errDetail = e.getMessage();
                    return null;
                }
            }

            protected void done() {
                progressBar.setIndeterminate(false);
                try {
                    Project p = get();
                    if (p == null) throw new Exception(errDetail);
                    project = p;
                    rebuildTree();
                    statusLabel.setText("已打开: " + p.input.getName() + " — class " + p.classCount()
                            + " 个 / 文件 " + p.relFiles().size() + " 个");
                    if (!p.warnings.isEmpty()) {
                        StringBuilder sb = new StringBuilder("解析时出现以下警告：\n");
                        for (int i = 0; i < p.warnings.size() && i < 15; i++)
                            sb.append("· ").append(p.warnings.get(i)).append('\n');
                        if (p.warnings.size() > 15) sb.append("…共 ").append(p.warnings.size()).append(" 条");
                        JOptionPane.showMessageDialog(MainFrame.this, sb.toString(), "警告", JOptionPane.WARNING_MESSAGE);
                    }
                    if (p.relFiles().size() == 1) selectFirstNodeAny();
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, "打开失败：\n" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                    statusLabel.setText("打开失败");
                }
            }
        }.execute();
    }

    private void rebuildTree() {
        if (project == null) return;
        String f = filterField.getText().trim().toLowerCase();
        boolean showInner = miInner.isSelected();
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new FileNode("", project.input.getName(), 0));
        Map<String, DefaultMutableTreeNode> dirCache = new HashMap<String, DefaultMutableTreeNode>();
        int classCount = 0, fileCount = 0;
        for (String rel : project.relFiles()) {
            boolean isClass = rel.endsWith(".class");
            if (isClass && !showInner && isInnerRel(rel)) continue;
            if (!f.isEmpty() && !rel.toLowerCase().contains(f)) continue;
            String[] seg = rel.split("/");
            DefaultMutableTreeNode parent = root;
            StringBuilder acc = new StringBuilder();
            for (int i = 0; i < seg.length - 1; i++) {
                if (acc.length() > 0) acc.append('/');
                acc.append(seg[i]);
                String key = acc.toString();
                DefaultMutableTreeNode d = dirCache.get(key);
                if (d == null) {
                    d = new DefaultMutableTreeNode(new FileNode(key, seg[i], 0));
                    parent.add(d);
                    dirCache.put(key, d);
                }
                parent = d;
            }
            String last = seg[seg.length - 1];
            FileNode leaf;
            if (isClass) {
                classCount++;
                leaf = new FileNode(rel, last.substring(0, last.length() - 6), 1);
            } else {
                fileCount++;
                leaf = new FileNode(rel, last, classify(rel));
            }
            parent.add(new DefaultMutableTreeNode(leaf));
        }
        tree.setModel(new DefaultTreeModel(root));
        tree.expandRow(0);
        countLabel.setText("类 " + classCount + " 文件 " + fileCount);
    }

    private static int classify(String rel) {
        int i = rel.lastIndexOf('.');
        String ext = i < 0 ? "" : rel.substring(i + 1).toLowerCase(Locale.ROOT);
        return BINARY_EXTS.contains(ext) ? 3 : 2;
    }

    private static boolean isInnerRel(String rel) {
        int i = rel.lastIndexOf('/');
        String name = i < 0 ? rel : rel.substring(i + 1);
        int dollar = name.indexOf('$');
        return dollar > 0 && dollar < name.length() - 6;
    }

    private void onTreeSelect() {
        TreePath p = tree.getSelectionPath();
        if (p == null) return;
        Object o = p.getLastPathComponent();
        if (!(o instanceof DefaultMutableTreeNode)) return;
        Object u = ((DefaultMutableTreeNode) o).getUserObject();
        if (!(u instanceof FileNode) || project == null) return;
        FileNode fn = (FileNode) u;
        if (fn.type == 0) {
            statusLabel.setText("目录: " + (fn.rel.isEmpty() ? "/" : fn.rel));
            return;
        }
        openRel(fn.rel, fn.type);
    }

    private void openRel(String rel, int type) {
        if (type == 1) {
            loadClass(rel);
        } else if (type == 3) {
            openHexTab(rel);
        } else {
            String txt = TextLoader.readText(project.fileInUnpacked(rel), 16 * 1024 * 1024);
            if (txt == null) openHexTab(rel);
            else openTextTab(rel, txt);
        }
    }

    private void openTextTab(String rel, String txt) {
        String title = rel.substring(rel.lastIndexOf('/') + 1);
        openTab(rel, project.fileInUnpacked(rel), false, false, Syntax.of(title), title, txt);
    }

    private void openHexTab(String rel) {
        File f = project.fileInUnpacked(rel);
        byte[] b = TextLoader.head(f, 64 * 1024);
        String title = rel.substring(rel.lastIndexOf('/') + 1);
        StringBuilder sb = new StringBuilder();
        sb.append("【十六进制预览 — ").append(f.getName()).append("，共 ")
                .append(f.length()).append(" 字节，显示前 ").append(b.length).append(" 字节】\n\n");
        for (int i = 0; i < b.length; i += 16) {
            sb.append(String.format("%08X  ", i));
            for (int j = 0; j < 16; j++) {
                if (i + j < b.length) sb.append(String.format("%02X ", b[i + j]));
                else sb.append("   ");
                if (j == 7) sb.append(' ');
            }
            sb.append(' ');
            for (int j = 0; j < 16 && i + j < b.length; j++) {
                int c = b[i + j] & 0xFF;
                sb.append(c >= 0x20 && c < 0x7F ? (char) c : '.');
            }
            sb.append('\n');
        }
        openTab("hex:" + rel, f, false, true, Syntax.Mode.PLAIN, title, sb.toString());
    }

    private void loadClass(final String rel) {
        final Project p = project;
        if (p == null) return;
        final String outer = Project.outerRel(rel);
        final int seq = clickSeq.incrementAndGet();
        final String name = outer.substring(outer.lastIndexOf('/') + 1);
        statusLabel.setText("正在反编译: " + name + " …");
        progressBar.setIndeterminate(true);
        clickExecutor.submit(new Runnable() {
            public void run() {
                final StringBuilder msg = new StringBuilder();
                final File java = p.ensureDecompiled(outer, msg);
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        if (seq != clickSeq.get()) return;
                        progressBar.setIndeterminate(false);
                        if (java != null) {
                            String txt = TextLoader.readText(java, 16 * 1024 * 1024);
                            if (txt == null) txt = "// 反编译产物不可读";
                            String javaRel = outer.substring(0, outer.length() - 6) + ".java";
                            CodeView cv = openTab(javaRel, java, true, false, Syntax.Mode.JAVA, java.getName(), txt);
                            ClassInfo ci = ClassInfo.parse(p.fileInUnpacked(outer));
                            String ver = ci == null ? "" : " — " + ClassInfo.javaVersionOf(ci.major);
                            statusLabel.setText("完成: " + name + ver + " — " + engine.name());
                        } else {
                            openTab("fail:" + rel, null, false, false, Syntax.Mode.PLAIN, name,
                                    "// 反编译失败\n// " + msg);
                            statusLabel.setText("失败: " + msg);
                        }
                    }
                });
            }
        });
    }

    // ---------- 标签页管理 ----------

    private CodeView openTab(String rel, File file, boolean isJava, boolean binary,
                            Syntax.Mode mode, String title, String text) {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv != null) {
                TabRec r = recs.get(cv);
                if (r != null && r.rel.equals(rel)) {
                    cv.showText(text, mode);
                    tabs.setSelectedIndex(i);
                    return cv;
                }
            }
        }
        if (tabs.getTabCount() >= 12) {
            Component c0 = tabs.getComponentAt(0);
            recs.remove(c0);
            tabs.remove(0);
        }
        final CodeView cv = new CodeView();
        cv.setDark(Config.get().codeDark);
        cv.setWrap(miWrap.isSelected());
        cv.setFileDrop(getTransferHandler());
        cv.setWordAction(new CodeView.WordAction() {
            public void onWord(String word) {
                findReferences(word, 0);
            }
        });
        if (file != null) {
            final File ff = file;
            cv.setFileAction(new CodeView.FileAction() {
                public void openLocation() {
                    openFileLocation(ff);
                }

                public void copyPath() {
                    copyFilePath(ff);
                }
            });
        }
        cv.setPosListener(new CodeView.PosListener() {
            public void onPos(int line, int col) {
                if (tabs.getSelectedComponent() == cv)
                    posLabel.setText("行 " + line + "，列 " + col);
            }
        });
        cv.showText(text, mode);
        recs.put(cv, new TabRec(rel, file, isJava, binary, mode, title));
        tabs.addTab(title, cv);
        int i = tabs.indexOfComponent(cv);
        tabs.setTabComponentAt(i, new TabTitle(title, new Runnable() {
            public void run() {
                int j = tabs.indexOfComponent(cv);
                if (j >= 0) {
                    recs.remove(cv);
                    tabs.remove(j);
                }
            }
        }));
        tabs.setSelectedIndex(i);
        if (isJava) firstSourceShown = true;
        ModernUI.applyTo(cv);
        return cv;
    }

    /** 标签标题（含关闭按钮） */
    private final class TabTitle extends JPanel {
        TabTitle(String title, final Runnable onClose) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 0));
            setOpaque(false);
            JLabel l = new JLabel(title);
            l.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
            add(l);
            JButton x = new JButton("×");
            x.setPreferredSize(new Dimension(20, 20));
            x.setMargin(new Insets(0, 0, 0, 0));
            x.setFocusable(false);
            x.setBorderPainted(false);
            x.setOpaque(false);
            x.setToolTipText("关闭标签");
            x.putClientProperty("modern.flat", true);
            x.setUI(new ModernUI.RoundedButtonUI());
            x.setBorder(BorderFactory.createEmptyBorder());
            x.setContentAreaFilled(false);
            x.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    onClose.run();
                }
            });
            add(x);
        }
    }

    private CodeView tabAt(int i) {
        Component c = tabs.getComponentAt(i);
        return c instanceof CodeView ? (CodeView) c : null;
    }

    private CodeView activeCode() {
        return tabs.getSelectedComponent() instanceof CodeView ? (CodeView) tabs.getSelectedComponent() : null;
    }

    private TabRec activeRec() {
        CodeView cv = activeCode();
        return cv == null ? null : recs.get(cv);
    }

    private void closeActiveTab() {
        CodeView cv = activeCode();
        if (cv == null) return;
        int i = tabs.indexOfComponent(cv);
        recs.remove(cv);
        if (i >= 0) tabs.remove(i);
    }

    private void activeTabChanged() {
        TabRec r = activeRec();
        if (r == null) return;
        if (r.isJava) {
            CodeView cv = activeCode();
            if (cv != null) buildOutline(cv.getPlainText());
        } else {
            outlineModel.clear();
            outlineModel.addElement(new OutEntry(0, "（当前非 Java 源码）"));
        }
        posLabel.setText(" ");
        encCombo.setSelectedIndex(r.binary ? 0 : encCombo.getSelectedIndex());
    }

    private void buildOutline(String src) {
        outlineModel.clear();
        outlineAll.clear();
        if (src == null || src.isEmpty()) {
            outlineModel.addElement(new OutEntry(0, "（无内容）"));
            return;
        }
        Pattern pType = Pattern.compile(
                "^\\s*(?:public\\s+|private\\s+|protected\\s+)?(?:static\\s+|final\\s+|abstract\\s+|sealed\\s+|non-sealed\\s+)*"
                + "(class|interface|enum|record|@interface)\\s+([\\w$]+)");
        String[] ctrl = {"if", "for", "while", "switch", "catch", "synchronized", "return",
                "new", "else", "do", "try", "throw", "case", "assert"};
        String[] lines = src.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.isEmpty() || t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) continue;
            Matcher m = pType.matcher(t);
            if (m.find()) {
                String kind = m.group(1).equals("@interface") ? "注解" : m.group(1);
                String kw = m.group(1).equals("@interface") ? "@interface" : m.group(1);
                outlineModel.addElement(new OutEntry(i + 1, "◈ " + kind + "  " + m.group(2)));
                continue;
            }
            if (t.endsWith("{") && t.contains("(")) {
                boolean isCtrl = false;
                for (String c : ctrl) {
                    if (t.startsWith(c + " ") || t.startsWith(c + "(")) {
                        isCtrl = true;
                        break;
                    }
                }
                if (!isCtrl) {
                    String s = t.length() > 70 ? t.substring(0, 70) + "…" : t;
                    outlineModel.addElement(new OutEntry(i + 1, "· " + s));
                }
            } else if (t.endsWith(";") && !t.contains("(")
                    && (t.startsWith("private ") || t.startsWith("public ") || t.startsWith("protected "))) {
                String s = t.length() > 70 ? t.substring(0, 70) + "…" : t;
                outlineModel.addElement(new OutEntry(i + 1, "  " + s));
            }
        }
        if (outlineModel.isEmpty()) outlineModel.addElement(new OutEntry(0, "（未识别到结构）"));
    }

    // ---------- 编码 ----------

    private void applyEncoding() {
        TabRec r = activeRec();
        final CodeView cv = activeCode();
        if (r == null || cv == null) return;
        if (r.binary) {
            statusLabel.setText("二进制文件不支持切换编码");
            return;
        }
        if (r.file == null || !r.file.isFile()) return;
        int sel = encCombo.getSelectedIndex();
        Charset cs = sel <= 0 ? null : Charset.forName(ENCODINGS[sel]);
        String txt = TextLoader.readText(r.file, 16 * 1024 * 1024, cs);
        if (txt == null) txt = "（该编码下无法解码）";
        cv.showText(txt, r.mode);
        statusLabel.setText("已按 " + (cs == null ? "自动检测" : cs.name()) + " 重新载入: " + r.title);
    }

    // ---------- 导出 ----------

    // ---------- 文件位置 ----------

    private void openFileLocation(File f) {
        if (f == null) return;
        try {
            if (f.isFile())
                new ProcessBuilder("explorer.exe", "/select," + f.getAbsolutePath()).start();
            else if (f.isDirectory())
                java.awt.Desktop.getDesktop().open(f);
            else
                statusLabel.setText("文件不存在: " + f.getAbsolutePath());
        } catch (Exception e) {
            statusLabel.setText("打开位置失败: " + e.getMessage());
        }
    }

    private void copyFilePath(File f) {
        if (f == null) return;
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(f.getAbsolutePath()), null);
        statusLabel.setText("已复制路径: " + f.getAbsolutePath());
    }

    private void exportAll() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, "请先打开文件", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (engine == null || !engine.available()) {
            JOptionPane.showMessageDialog(this, engine == null ? "未选择引擎" : engine.unavailableReason(),
                    "引擎不可用", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("选择导出目录（源码按包结构导出到该目录下）");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        final Engine eng = engine;
        final ProgressDialog dlg = new ProgressDialog(this, "正在导出全部源码");
        final SwingWorker<Integer, String> w = new SwingWorker<Integer, String>() {
            protected Integer doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty()) publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                p.ensureFullDecompiled(log);
                if (isCancelled()) throw new Exception("已取消");
                publish("正在复制文件 …");
                return IoUtil.copyDir(p.decompiledDir, target);
            }

            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) dlg.setNote(chunks.get(chunks.size() - 1));
            }

            protected void done() {
                dlg.close();
                try {
                    int n = get();
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "导出完成：共 " + n + " 个文件\n位置：" + target, "导出全部源码", JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText("导出完成: " + target + "（" + n + " 文件）");
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText("已取消导出");
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, "导出失败：\n" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        dlg.setCancelAction(new Runnable() {
            public void run() {
                w.cancel(true);
                eng.destroy();
            }
        });
        w.execute();
        dlg.setVisible(true);
    }

    private void exportCurrent() {
        CodeView cv = activeCode();
        TabRec r = activeRec();
        if (cv == null || r == null) {
            JOptionPane.showMessageDialog(this, "当前没有可导出的内容", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String txt = cv.getPlainText();
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(r.title.endsWith(".java") ? r.title : r.title + ".txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f.exists() && JOptionPane.showConfirmDialog(this, "文件已存在，覆盖？", "确认", JOptionPane.YES_NO_OPTION)
                != JOptionPane.YES_OPTION) return;
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            try {
                w.write(txt);
            } finally {
                w.close();
            }
            statusLabel.setText("已导出: " + f.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "导出失败: " + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ---------- 右键菜单：查找引用 / 导出包 / 导出类 ----------

    private void maybeShowTreePopup(MouseEvent e) {
        if (!e.isPopupTrigger() || project == null) return;
        TreePath tp = tree.getPathForLocation(e.getX(), e.getY());
        if (tp == null) return;
        Object c = tp.getLastPathComponent();
        if (!(c instanceof DefaultMutableTreeNode)) return;
        Object u = ((DefaultMutableTreeNode) c).getUserObject();
        if (!(u instanceof FileNode)) return;
        tree.setSelectionPath(tp);
        final FileNode fn = (FileNode) u;
        JPopupMenu pop = new JPopupMenu();
        if (fn.type == 1) {
            final String word = fn.label.indexOf('$') > 0
                    ? fn.label.substring(0, fn.label.indexOf('$')) : fn.label;
            JMenuItem miRef = new JMenuItem("查找引用「" + word + "」");
            miRef.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    findReferences(word, 1);
                }
            });
            JMenuItem miExport = new JMenuItem("导出此类…");
            miExport.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    exportClass(fn);
                }
            });
            JMenuItem miCopyName = new JMenuItem("复制类名");
            miCopyName.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new StringSelection(fn.label), null);
                    statusLabel.setText("已复制类名: " + fn.label);
                }
            });
            pop.add(miRef);
            pop.add(miExport);
            pop.addSeparator();
            pop.add(miCopyName);
        } else if (fn.type == 0) {
            JMenuItem miExport = new JMenuItem("导出此包（含子包）…");
            miExport.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    exportPackage(fn.rel);
                }
            });
            pop.add(miExport);
        }
        if (fn.type == 0) {
            pop.addSeparator();
            JMenuItem miOpenDir = new JMenuItem("打开此目录");
            miOpenDir.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openFileLocation(project.fileInUnpacked(fn.rel));
                }
            });
            JMenuItem miCopyDir = new JMenuItem("复制目录路径");
            miCopyDir.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    copyFilePath(project.fileInUnpacked(fn.rel));
                }
            });
            pop.add(miOpenDir);
            pop.add(miCopyDir);
        } else {
            final File src = project.fileInUnpacked(fn.rel);
            pop.addSeparator();
            JMenuItem miOpen = new JMenuItem("打开文件所在位置");
            miOpen.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openFileLocation(src);
                }
            });
            JMenuItem miCopyPath = new JMenuItem("复制完整路径");
            miCopyPath.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    copyFilePath(src);
                }
            });
            pop.add(miOpen);
            pop.add(miCopyPath);
        }
        if (pop.getComponentCount() > 0) {
            ModernMenuUI.applyPopup(pop);
            pop.show(tree, e.getX(), e.getY());
        }
    }

    /** kind 0 自动（方法/字段） 1 类名 */
    private void findReferences(String word, int kind) {
        if (project == null) {
            statusLabel.setText("请先打开文件");
            return;
        }
        if (engine == null || !engine.available()) {
            JOptionPane.showMessageDialog(this, engine == null ? "未选择引擎" : engine.unavailableReason(),
                    "引擎不可用", JOptionPane.WARNING_MESSAGE);
            return;
        }
        leftTabs.setSelectedIndex(2);
        searchPanel.searchReferences(word, kind);
    }

    private void exportPackage(final String relPrefix) {
        if (project == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("选择导出目录（保持包结构，导出 " + (relPrefix.isEmpty() ? "全部" : relPrefix) + "）");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        final Engine eng = engine;
        if (eng == null || !eng.available()) {
            JOptionPane.showMessageDialog(this, eng == null ? "未选择引擎" : eng.unavailableReason(),
                    "引擎不可用", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final ProgressDialog dlg = new ProgressDialog(this, "正在导出 " + relPrefix);
        final SwingWorker<Integer, String> w = new SwingWorker<Integer, String>() {
            protected Integer doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty()) publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                p.ensureFullDecompiled(log);
                if (isCancelled()) throw new Exception("已取消");
                publish("正在复制文件 …");
                return IoUtil.copyJavaFiltered(p.decompiledDir, target, relPrefix);
            }

            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) dlg.setNote(chunks.get(chunks.size() - 1));
            }

            protected void done() {
                dlg.close();
                try {
                    int n = get();
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "导出完成：共 " + n + " 个 .java\n位置：" + target, "导出包", JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText("导出完成: " + target + "（" + n + " 文件）");
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText("已取消导出");
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, "导出失败：\n" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        dlg.setCancelAction(new Runnable() {
            public void run() {
                w.cancel(true);
                eng.destroy();
            }
        });
        w.execute();
        dlg.setVisible(true);
    }

    private void exportClass(final FileNode fn) {
        if (project == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("选择导出目录（保持包结构）");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        statusLabel.setText("正在导出 " + fn.label + " …");
        progressBar.setIndeterminate(true);
        new SwingWorker<File, Void>() {
            private String err;

            protected File doInBackground() {
                StringBuilder msg = new StringBuilder();
                File java = p.ensureDecompiled(fn.rel, msg);
                if (java == null) {
                    err = msg.toString();
                    return null;
                }
                try {
                    String rel = relUnder(p.decompiledDir, java);
                    IoUtil.copyFile(java, new File(target, rel));
                    return java;
                } catch (Exception e) {
                    err = e.getMessage();
                    return null;
                }
            }

            protected void done() {
                progressBar.setIndeterminate(false);
                try {
                    File java = get();
                    if (java == null) {
                        JOptionPane.showMessageDialog(MainFrame.this, "导出失败：\n" + err, "错误", JOptionPane.ERROR_MESSAGE);
                        statusLabel.setText("导出失败");
                    } else {
                        statusLabel.setText("已导出: " + java.getName() + " → " + target);
                        JOptionPane.showMessageDialog(MainFrame.this,
                                "已导出 " + java.getName() + "\n位置：" + new File(target, relUnder(p.decompiledDir, java)),
                                "导出类", JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    statusLabel.setText("导出失败: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private static String relUnder(File root, File f) {
        String a = root.getAbsolutePath();
        String b = f.getAbsolutePath();
        if (b.startsWith(a) && b.length() > a.length())
            return b.substring(a.length() + 1);
        return f.getName();
    }

    // ---------- 搜索跳转 ----------

    public void showJavaRel(String javaRel, int line) {
        if (project == null) return;
        File f = project.javaFile(javaRel);
        String txt = TextLoader.readText(f, 16 * 1024 * 1024);
        if (txt == null) {
            statusLabel.setText("读取失败: " + javaRel);
            return;
        }
        String title = javaRel.substring(javaRel.lastIndexOf('/') + 1);
        CodeView cv = openTab(javaRel, f, true, false, Syntax.Mode.JAVA, title, txt);
        cv.showLine(Math.max(1, line));
        statusLabel.setText("已打开: " + javaRel);
    }

    // ---------- 树选择（测试/自动） ----------

    private int selectRetry;
    private String pendingSelectName;

    public void selectFirstClass() {
        pendingSelectName = null;
        trySelect();
    }

    public void selectByName(String name) {
        pendingSelectName = name;
        trySelect();
    }

    private void selectFirstNodeAny() {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        for (int i = 0; i < root.getChildCount(); i++) {
            Object c = root.getChildAt(i);
            if (c instanceof DefaultMutableTreeNode) {
                selectNode((DefaultMutableTreeNode) c);
                return;
            }
        }
    }

    private void trySelect() {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        DefaultMutableTreeNode n = findClassNode(root, pendingSelectName);
        if (n != null) {
            selectNode(n);
            selectRetry = 0;
            return;
        }
        if (selectRetry++ < 120) {
            Timer t = new Timer(500, new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    trySelect();
                }
            });
            t.setRepeats(false);
            t.start();
        }
    }

    private void selectNode(DefaultMutableTreeNode n) {
        TreeNode[] path = n.getPath();
        TreePath tp = new TreePath(path);
        TreePath parent = tp.getParentPath();
        if (parent != null) tree.expandPath(parent);
        tree.setSelectionPath(tp);
        tree.scrollPathToVisible(tp);
    }

    private DefaultMutableTreeNode findClassNode(DefaultMutableTreeNode node, String name) {
        Object u = node.getUserObject();
        if (u instanceof FileNode && ((FileNode) u).type == 1) {
            if (name == null) return node;
            FileNode fn = (FileNode) u;
            if (fn.label.equals(name) || fn.rel.equals(name)) return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            Object c = node.getChildAt(i);
            if (c instanceof DefaultMutableTreeNode) {
                DefaultMutableTreeNode r = findClassNode((DefaultMutableTreeNode) c, name);
                if (r != null) return r;
            }
        }
        return null;
    }

    // ---------- 主题 ----------

    private void restartWithTheme(String id) {
        Config cfg = Config.get();
        ThemeManager.Palette p = ThemeManager.resolve(id);
        cfg.theme = id;
        cfg.codeDark = p.dark;
        try {
            cfg.save();
        } catch (IOException ignored) {
        }
        final File reopen = lastInput;
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                current.dispose();
                ThemeManager.applyStartup();
                MainFrame f = new MainFrame();
                current = f;
                f.setVisible(true);
                if (reopen != null && lastInput == null) f.openInput(reopen);
            }
        });
    }

    // ---------- 进度回调（SearchPanel 用） ----------

    void progressIndeterminate(boolean b) {
        progressBar.setIndeterminate(b);
        if (!b) progressBar.setValue(0);
    }

    void progressValue(int done, int total) {
        progressBar.setIndeterminate(false);
        progressBar.setMaximum(Math.max(total, 1));
        progressBar.setValue(Math.min(done, total));
    }

    // ---------- 引擎 ----------

    private void switchEngine(Engine e) {
        engine = e;
        if (project != null) project.engine = e;
        engineLabel.setText("引擎: " + (e == null ? "无" : e.name()));
    }

    public void refreshEngines() {
        boolean fa = fernflower.available(), ca = cfrEngine.available();
        rbFern.setEnabled(fa);
        rbCfr.setEnabled(ca);
        rbFern.setText(fernflower.name() + (fa ? "" : "（不可用）"));
        rbCfr.setText(cfrEngine.name() + (ca ? "" : "（不可用）"));
        if (engine == fernflower && !fa) engine = ca ? cfrEngine : fernflower;
        if (engine == cfrEngine && !ca) engine = fa ? fernflower : cfrEngine;
        rbFern.setSelected(engine == fernflower);
        rbCfr.setSelected(engine == cfrEngine);
        if (project != null) project.engine = engine;
        engineLabel.setText("引擎: " + (engine == null ? "无" : engine.name()));
    }

    public Project getProject() {
        return project;
    }

    /** 测试用：切换左侧模块 0 文件 1 大纲 2 搜索 */
    public void selectLeftTab(int i) {
        if (i >= 0 && i < leftTabs.getTabCount()) leftTabs.setSelectedIndex(i);
    }

    public Engine getEngine() {
        return engine;
    }

    /** 当前标签若是反编译出来的 .java，返回其相对路径，否则 null */
    public String activeJavaRel() {
        TabRec r = activeRec();
        if (r != null && r.isJava && project != null) {
            File f = project.javaFile(r.rel);
            if (f.isFile()) return r.rel;
        }
        return null;
    }

    /** 替换/还原后刷新已打开的 Java 标签；rel 为 null 时刷新全部 */
    public void refreshAfterEdit(String rel) {
        if (project == null) return;
        int n = 0;
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv == null) continue;
            TabRec r = recs.get(cv);
            if (r == null || !r.isJava) continue;
            if (rel != null && !r.rel.equals(rel)) continue;
            File f = project.javaFile(r.rel);
            String t = TextLoader.readText(f, 16 * 1024 * 1024);
            if (t != null) {
                cv.showText(t, Syntax.Mode.JAVA);
                n++;
            }
        }
        if (n > 0) statusLabel.setText("已刷新编辑结果（" + n + " 个标签）");
    }

    public void showHistoryDialog() {
        if (project == null) {
            statusLabel.setText("请先打开文件");
            return;
        }
        new HistoryDialog(this).setVisible(true);
    }

    // ---------- 截图（测试用） ----------

    /** 截图 EDT 任务（命名成员类：匿名套匿名会触发 Fernflower NPE） */
    private class ShotTask implements Runnable {
        private final String path;
        private final boolean exitAfter;

        ShotTask(String path, boolean exitAfter) {
            this.path = path;
            this.exitAfter = exitAfter;
        }

        public void run() {
            try {
                if (!GraphicsEnvironment.isHeadless()) {
                    setAlwaysOnTop(true);
                    setState(java.awt.Frame.NORMAL);
                    toFront();
                    try {
                        Thread.sleep(400);
                    } catch (InterruptedException ignored) {
                    }
                    Robot r = new Robot();
                    Rectangle b = getBounds();
                    BufferedImage img = r.createScreenCapture(b);
                    ImageIO.write(img, "png", new File(path));
                    setAlwaysOnTop(false);
                }
            } catch (Exception ignored) {
            }
            if (exitAfter) System.exit(0);
        }
    }

    /** 测试用：启动后走一遍菜单切主题流程（含保存配置与重建窗口），再截图 */
    public void switchThemeAfterOpen(final String id, final String shot, final boolean exitAfter) {
        final javax.swing.Timer t = new javax.swing.Timer(1500, null);
        t.addActionListener(new ActionListener() {
            private int step;

            public void actionPerformed(ActionEvent e) {
                step++;
                if (step == 1) {
                    restartWithTheme(id);
                    return;
                }
                MainFrame f = current;
                if (f != null && f != MainFrame.this) {
                    t.stop();
                    if (shot != null) f.captureScreenshot(shot, exitAfter);
                }
            }
        });
        t.start();
    }

    /** 测试用：程序化打开 视图 → 主题 两级菜单后截图 */
    public void openViewMenuForShot(final int index, final String shot, final boolean exitAfter) {
        final javax.swing.Timer t = new javax.swing.Timer(1500, null);
        t.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                t.stop();
                JMenuBar bar = getJMenuBar();
                if (bar == null || index < 0 || index >= bar.getMenuCount()) return;
                JMenu view = bar.getMenu(index);
                java.util.List<javax.swing.MenuElement> path = new java.util.ArrayList<javax.swing.MenuElement>();
                path.add(bar);
                path.add(view);
                path.add(view.getPopupMenu());
                JMenu theme = null;
                for (Component c : view.getPopupMenu().getComponents()) {
                    if (c instanceof JMenu && "主题".equals(((JMenu) c).getText())) theme = (JMenu) c;
                }
                if (theme != null) {
                    path.add(theme);
                    path.add(theme.getPopupMenu());
                }
                javax.swing.MenuSelectionManager.defaultManager().setSelectedPath(
                        path.toArray(new javax.swing.MenuElement[0]));
                final javax.swing.Timer t2 = new javax.swing.Timer(900, null);
                t2.addActionListener(new ActionListener() {
                    public void actionPerformed(ActionEvent e2) {
                        t2.stop();
                        if (shot != null) captureScreenshot(shot, exitAfter);
                    }
                });
                t2.start();
            }
        });
        t.start();
    }

    /** 测试用：打开状态栏编码下拉后截图 */
    public void openComboForShot(final String shot, final boolean exitAfter) {
        javax.swing.Timer t = new javax.swing.Timer(1500, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                ((javax.swing.Timer) e.getSource()).stop();
                encCombo.showPopup();
                javax.swing.Timer t2 = new javax.swing.Timer(900, new ActionListener() {
                    public void actionPerformed(ActionEvent e2) {
                        ((javax.swing.Timer) e2.getSource()).stop();
                        if (shot != null) captureScreenshot(shot, exitAfter);
                    }
                });
                t2.start();
            }
        });
        t.start();
    }

    public void captureScreenshot(final String path, final boolean exitAfter) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 40000;
                while (System.currentTimeMillis() < deadline) {
                    if (firstSourceShown) break;
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                }
                EventQueue.invokeLater(new ShotTask(path, exitAfter));
            }
        }, "dcn-shot");
        t.setDaemon(true);
        t.start();
    }

    public void openReplaceAfterOpen() {
        afterProject(new Runnable() {
            public void run() {
                new ReplaceDialog(MainFrame.this).setVisible(true);
            }
        });
    }

    public void openHistoryAfterOpen() {
        afterProject(new Runnable() {
            public void run() {
                showHistoryDialog();
            }
        });
    }

    private void afterProject(final Runnable r) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 60000;
                while (System.currentTimeMillis() < deadline) {
                    if (project != null) {
                        SwingUtilities.invokeLater(r);
                        return;
                    }
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "dcn-after");
        t.setDaemon(true);
        t.start();
    }

    /** 测试用：等 project 就绪后自动执行查找引用 */
    public void refsAfterOpen(final String word) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 60000;
                while (System.currentTimeMillis() < deadline) {
                    final Project p = project;
                    if (p != null) {
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                findReferences(word, 0);
                            }
                        });
                        return;
                    }
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "dcn-refs");
        t.setDaemon(true);
        t.start();
    }

    /** CLI 自动导出：等 project 就绪后全量反编译并复制（测试用） */
    public void exportToDirAfterOpen(final File target, final boolean exitAfter) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 60000;
                while (System.currentTimeMillis() < deadline) {
                    final Project p = project;
                    if (p != null) {
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                statusLabel.setText("正在全量反编译并导出到: " + target + " …");
                                progressBar.setIndeterminate(true);
                                new SwingWorker<Integer, Void>() {
                                    protected Integer doInBackground() throws Exception {
                                        p.ensureFullDecompiled(null);
                                        return IoUtil.copyDir(p.decompiledDir, target);
                                    }

                                    protected void done() {
                                        progressBar.setIndeterminate(false);
                                        try {
                                            int n = get();
                                            System.out.println("EXPORT_OK " + n + " -> " + target);
                                            statusLabel.setText("EXPORT_OK " + n + " -> " + target);
                                        } catch (Exception e) {
                                            System.out.println("EXPORT_FAIL " + e.getMessage());
                                            statusLabel.setText("EXPORT_FAIL " + e.getMessage());
                                        } finally {
                                            if (exitAfter) System.exit(0);
                                        }
                                    }
                                }.execute();
                            }
                        });
                        return;
                    }
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                System.out.println("EXPORT_FAIL timeout waiting project");
                if (exitAfter) System.exit(1);
            }
        }, "dcn-export");
        t.setDaemon(true);
        t.start();
    }

    // ---------- 帮助 ----------

    private static final String HELP_FALLBACK =
            "Claude 大小姐反编译工坊 使用说明\n\n"
            + "1. 拖入或【文件-打开】：class/jar/war/ear/zip/apk/dex/文件夹，或任意普通文件\n"
            + "2. 左侧「文件」树单击打开，顶部多标签浏览；「大纲」看类结构可跳行；「搜索」全文检索\n"
            + "3. 搜索支持正则、忽略大小写、模糊关键字、模糊文件名，可按类声明/方法/字段/字符串/注释过滤\n"
            + "4. 搜索 → 查找替换（Ctrl+H）：预览差异后替换，自动快照到历史；改动历史可看 diff、一键还原\n"
            + "5. 右键类名：查找引用 / 导出此类 / 复制类名；右键包：导出此包（含子包）\n"
            + "6. 代码区右键：复制 / 全选 / 查找选中词（或光标词）的引用\n"
            + "7. 文本全格式支持（java/xml/json/yml/properties/sql/js/css/md/bat/log…自动着色）\n"
            + "8. 二进制文件十六进制预览；状态栏可切换编码；Ctrl+滚轮缩放；视图菜单换行/主题（可导入 IDEA 主题 JSON）\n"
            + "9. 【文件-导出全部源码】按包结构导出 .java\n"
            + "10. 引擎：Fernflower（需 JBR/Java 21+）或 CFR（JDK8 可跑）；apk/dex 由 dex2jar 转换\n\n"
            + "完整说明见程序目录下 使用说明.md";

    private void showHelp() {
        String txt = null;
        File f = new File(Config.get().appDir, "使用说明.md");
        if (f.isFile()) txt = TextLoader.readText(f, 512 * 1024);
        if (txt == null || txt.isEmpty()) txt = HELP_FALLBACK;
        javax.swing.JTextArea ta = new javax.swing.JTextArea(txt);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        ta.setColumns(72);
        ta.setRows(28);
        JOptionPane.showMessageDialog(this, new JScrollPane(ta), "使用说明", JOptionPane.PLAIN_MESSAGE);
    }

    private void showAbout() {
        String s = Config.APP_NAME + " v" + Config.VERSION + "\n\n"
                + "引擎：\n  " + fernflower.name() + " — " + (fernflower.available() ? "可用" : fernflower.unavailableReason()) + "\n"
                + "  " + cfrEngine.name() + " — " + (cfrEngine.available() ? "可用" : cfrEngine.unavailableReason()) + "\n"
                + "  apk/dex 转换：dex2jar" + (Config.get().dex2jarJar != null ? "（已就绪）" : "（未找到 lib\\dex2jar-bcv.jar）") + "\n\n"
                + "能力：class 反编译 / jar war ear zip 解包（含嵌套）/ apk dex 转换 / 任意文本多语言着色\n"
                + "      十六进制预览 / GBK 中文文件名与编码兼容 / 全文搜索（正则+类型）/ 查找引用\n"
                + "      大纲导航 / 按包结构导出 / 导出单包单类\n"
                + "      4 套内置主题 + 导入 IntelliJ IDEA .theme.json 配色\n\n"
                + "轻量：单 exe + lib，无第三方依赖。源码随包交付，扩展点见 使用说明.md";
        JOptionPane.showMessageDialog(this, s, "关于", JOptionPane.INFORMATION_MESSAGE);
    }
}
