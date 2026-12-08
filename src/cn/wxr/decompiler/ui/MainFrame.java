/**
 * MainFrame —— 主窗口：菜单/树/标签/状态栏/工具栏
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.ArchiveOpener;
import cn.wxr.decompiler.core.ApkInfo;
import cn.wxr.decompiler.core.AxmlDecoder;
import cn.wxr.decompiler.core.ClassInfo;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.FormatDetect;
import cn.wxr.decompiler.core.GradleExporter;
import cn.wxr.decompiler.core.IoUtil;
import cn.wxr.decompiler.core.MappingFile;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.QualityBench;
import cn.wxr.decompiler.core.Recompiler;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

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
import javax.swing.JTextArea;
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
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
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
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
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

    // v3.5.1 wxr 2026-12-04：扩充编码列表（补繁中/日/韩/西欧），普通文本文件(html/xml/txt等)
    // 与反编译 java 一样支持状态栏下拉一键换编码重载，保存也跟随所选编码
    private static final String[] ENCODINGS = {
            I18n.t("MainFrame.s1"), "UTF-8", "GBK", "GB18030", "Big5",
            "Shift_JIS", "EUC-KR", "UTF-16", "UTF-16BE", "UTF-16LE",
            "ISO-8859-1", "windows-1252"};

    private static final Set<String> BINARY_EXTS = new HashSet<String>(Arrays.asList(
            "png", "jpg", "jpeg", "gif", "bmp", "ico", "webp", "tif", "tiff", "woff", "woff2",
            "ttf", "otf", "eot", "so", "dll", "exe", "dylib", "bin", "dat", "pdf", "mp3", "mp4",
            "zip", "jar", "war", "ear", "class", "7z", "rar", "gz", "tgz", "tar", "cab", "msi",
            "apk", "dex", "aab", "xapk", "apks", "ipa", "whl", "nupkg", "hpi", "jpi", "kar",
            "sar", "har",
            "doc", "docx", "docm", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm",
            "odt", "ods", "odp", "vsd", "vsdx", "psd", "ai", "raw", "heic", "mkv", "avi", "mov",
            "wmv", "flv", "iso", "img", "vhd", "vhdx", "db", "sqlite", "pyc", "o", "obj", "lib",
            "pdb", "wasm"));

    /** 文本预览上限：超过只给提示，避免几十 MB 文本把界面卡死 */
    private static final long TEXT_PREVIEW_MAX = 2L * 1024 * 1024;

    /** 浏览器/邮件附件等拖放来源给的是 text/uri-list */
    private static final DataFlavor URI_LIST_FLAVOR = makeUriListFlavor();

    private static DataFlavor makeUriListFlavor() {
        try {
            return new DataFlavor("text/uri-list;class=java.lang.String");
        } catch (Exception e) {
            return null;
        }
    }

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
        String rel;
        File file;
        final boolean isJava;
        final boolean binary;
        Syntax.Mode mode;
        String title;
        boolean dirty;
        TabTitle titleComp;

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
    private final JadxEngine jadxEngine = new JadxEngine();
    private Engine engine = fernflower;

    private Project project;
    /** v3.7.0 wxr：代码导航索引（按 project 惰性构建，避免每次跳转重扫 class） */
    private cn.wxr.decompiler.core.NavIndex navIndex;
    private MappingFile mapping;
    private File mappingFile;
    private static MainFrame current;
    private static File lastInput;

    private final JTree tree = new JTree(new DefaultMutableTreeNode(I18n.t("MainFrame.s2")));
    private final JTabbedPane tabs = new JTabbedPane(JTabbedPane.SCROLL_TAB_LAYOUT);
    private final JTabbedPane leftTabs = new JTabbedPane(JTabbedPane.BOTTOM);
    private final Map<Component, TabRec> recs = new HashMap<Component, TabRec>();
    private final DefaultListModel<OutEntry> outlineModel = new DefaultListModel<OutEntry>();
    private final JList<OutEntry> outlineList = new JList<OutEntry>(outlineModel);
    private final java.util.List<OutEntry> outlineAll = new java.util.ArrayList<OutEntry>();

    private final JLabel statusLabel = new JLabel(I18n.t("MainFrame.s3"));
    private final JLabel posLabel = new JLabel(" ");
    private final JLabel mapLabel = new JLabel(" ");
    private final JLabel engineLabel = new JLabel(" ");
    private final JLabel countLabel = new JLabel(" ");
    private final JProgressBar progressBar = new JProgressBar();
    private final JComboBox<String> encCombo = new JComboBox<String>(ENCODINGS);
    private final JTextField filterField = new JTextField();

    private final JCheckBoxMenuItem miInner = new JCheckBoxMenuItem(I18n.t("MainFrame.s4"));
    private final JCheckBoxMenuItem miWrap = new JCheckBoxMenuItem(I18n.t("MainFrame.s5"));
    private final SearchPanel searchPanel;
    private JRadioButtonMenuItem rbFern, rbCfr, rbJadx;
    private final DefaultListModel<UserData.Bookmark> bookmarkModel = new DefaultListModel<UserData.Bookmark>();
    private final JList<UserData.Bookmark> bookmarkList = new JList<UserData.Bookmark>(bookmarkModel);
    private UserData.Bookmark pendingBookmark;

    private final Timer filterTimer = new Timer(300, new ActionListener() {
        public void actionPerformed(ActionEvent e) {
            rebuildTree();
        }
    });
    private final AtomicInteger clickSeq = new AtomicInteger();
    private final AtomicInteger openSeq = new AtomicInteger();
    private final AtomicInteger openFileSeq = new AtomicInteger();
    private final ExecutorService clickExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "dcn-click");
            t.setDaemon(true);
            return t;
        }
    });
    private volatile boolean firstSourceShown;

    public MainFrame() {
        // wxr 2026-12-04：标题栏带构建号，桌面 exe 新旧一眼可辨
        super(Config.APP_NAME + " v" + Config.VERSION + "  [build " + Config.BUILD_TAG + "]");
        current = this;
        setWindowIcons();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
                autosaveDirty(); // v3.2.0 关闭前把未保存内容快照进历史库，防丢
                if (confirmExit()) System.exit(0);
            }
        });
        startAutosaveTimer(); // v3.2.0 每 60 秒后台快照脏标签，崩溃/断电可找回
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
                    // v3.6.0 wxr 2026-12-04：文件名与扩展名分色——主体深色、后缀珊瑚色（文件夹保持深色）
                    int dot = fn.type == 0 ? -1 : fn.label.lastIndexOf('.');
                    if (dot > 0 && dot < fn.label.length() - 1) {
                        String baseName = fn.label.substring(0, dot);
                        String ext = fn.label.substring(dot);
                        setText("<html><span style='color:#" + hexOf(sel ? Color.WHITE : ModernUI.TEXT)
                                + "'>" + html(baseName) + "</span><span style='color:#"
                                + hexOf(sel ? Color.WHITE : ModernUI.ACCENT) + ";font-weight:bold'>"
                                + html(ext) + "</span></html>");
                    } else {
                        setText(fn.label);
                    }
                    Font base = new Font("Microsoft YaHei UI", fn.type == 0 ? Font.BOLD : Font.PLAIN,
                            ModernUI.scaledFontSize());
                    setFont(base);
                    setForeground(sel ? Color.WHITE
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
        filterField.setToolTipText(I18n.t("MainFrame.s6"));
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
        JPanel center = centerPane = new JPanel(new BorderLayout());
        // 左侧模块 dock：文件 / 大纲 / 搜索
        leftTabs.addTab(I18n.t("MainFrame.s7"), new JScrollPane(tree));
        leftTabs.addTab(I18n.t("MainFrame.s8"), buildOutlinePane());
        leftTabs.addTab(I18n.t("MainFrame.s9"), searchPanel);
        leftTabs.addTab(I18n.t("MainFrame.s10"), buildBookmarkPane());
        leftTabs.addTab(I18n.t("MainFrame.s11"), buildHistoryPane());
        // 切到「历史」页时自动刷新（index 4）
        leftTabs.addChangeListener(new javax.swing.event.ChangeListener() {
            public void stateChanged(javax.swing.event.ChangeEvent e) {
                if (leftTabs.getSelectedIndex() == 4) reloadHistory();
            }
        });
        reloadBookmarks();
        outlineList.setToolTipText(null);
        outlineModel.addElement(new OutEntry(0, I18n.t("MainFrame.s12")));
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
        // v3.8.0 wxr：AI 助手默认关闭。只有用户在设置里显式开启「启动时自动展开」
        // 才恢复上次的展开状态；否则每次启动都保持收起（避免一上来就占掉半屏）。
        if (Config.get().aiDockAutoOpen && Config.get().aiDockVisible) {
            showAiDock(true);
        }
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

    // ---------- v2.9.5 左侧「历史」页：文件版本备份树（HistoryStore） ----------

    private final javax.swing.tree.DefaultMutableTreeNode historyRoot =
            new javax.swing.tree.DefaultMutableTreeNode(I18n.t("MainFrame.s13"));
    private final javax.swing.tree.DefaultTreeModel historyModel =
            new javax.swing.tree.DefaultTreeModel(historyRoot);
    private final JTree historyTree = new JTree(historyModel);

    /**
     * 历史页：组节点（源文件）→ 版本叶子（原版/保存前/还原前/记录）。
     * 双击版本叶子弹操作框（还原/删除/打开位置）；切到此页自动刷新。
     */
    private Container buildHistoryPane() {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton refresh = new JButton(I18n.t("MainFrame.s14"));
        JButton openDir = new JButton(I18n.t("MainFrame.s15"));
        JButton clean = new JButton(I18n.t("MainFrame.s16"));
        tools.add(refresh);
        tools.add(openDir);
        tools.add(clean);
        refresh.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                reloadHistory();
            }
        });
        openDir.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                File dir = cn.wxr.decompiler.core.HistoryStore.root();
                dir.mkdirs();
                openFileLocation(dir);
            }
        });
        clean.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                // v3.2.0 清理菜单：按设置清理 / 清空全部 / 备份设置
                JPopupMenu pm = new JPopupMenu();
                javax.swing.JMenuItem miExp = new javax.swing.JMenuItem(I18n.t("MainFrame.s640"));
                javax.swing.JMenuItem miAll = new javax.swing.JMenuItem(I18n.t("MainFrame.s641"));
                javax.swing.JMenuItem miCfg = new javax.swing.JMenuItem(I18n.t("MainFrame.s642"));
                miExp.addActionListener(new ActionListener() {
                    public void actionPerformed(ActionEvent ev) {
                        long freed = cn.wxr.decompiler.core.HistoryStore.cleanNow();
                        reloadHistory();
                        statusLabel.setText(I18n.t("MainFrame.s643") + fmtMB(freed));
                    }
                });
                miAll.addActionListener(new ActionListener() {
                    public void actionPerformed(ActionEvent ev) {
                        if (JOptionPane.showConfirmDialog(MainFrame.this, I18n.t("MainFrame.s644"),
                                I18n.t("MainFrame.s641"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
                        long freed = cn.wxr.decompiler.core.HistoryStore.wipeAll();
                        reloadHistory();
                        statusLabel.setText(I18n.t("MainFrame.s643") + fmtMB(freed));
                    }
                });
                miCfg.addActionListener(new ActionListener() {
                    public void actionPerformed(ActionEvent ev) {
                        showHistorySettings();
                    }
                });
                pm.add(miExp);
                pm.add(miAll);
                pm.addSeparator();
                pm.add(miCfg);
                pm.show(clean, 0, clean.getHeight());
            }
        });
        historyTree.setRootVisible(false);
        historyTree.setShowsRootHandles(true);
        // v3.1.0 单击=只读预览；双击/右键=处理（还原/删除/打开位置）。单击用短定时器延迟，
        // 等待可能的第二次点击，避免双击时先打开预览再弹处理框。
        /**
         * wxr 2026-12-04 v3.4.2：左键单击/双击/任意次点击历史版本一律只读预览、绝不弹窗
         * （旧版双击弹处理对话框 + 260ms 单双击计时器，快速点击/切换时容易误弹窗，已废弃）；
         * 还原/删除/打开位置等处理只走右键菜单。
         */
        historyTree.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) return;
                TreePath path = historyTree.getPathForLocation(e.getX(), e.getY());
                if (path == null) return;
                historyTree.setSelectionPath(path);
                Object u = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
                if (u instanceof HistoryVersion) {
                    previewHistoryVersion((HistoryVersion) u);
                } else if (u instanceof HistoryGroup) {
                    HistoryGroup g = (HistoryGroup) u;
                    statusLabel.setText(I18n.t("MainFrame.s18") + g.group.source);
                }
            }

            public void mousePressed(MouseEvent e) {
                maybeHistoryPopup(e);
            }

            public void mouseReleased(MouseEvent e) {
                maybeHistoryPopup(e);
            }
        });
        p.add(tools, BorderLayout.NORTH);
        p.add(new JScrollPane(historyTree), BorderLayout.CENTER);
        return p;
    }

    /** 历史树节点包裹类：文件组 */
    private static final class HistoryGroup {
        final cn.wxr.decompiler.core.HistoryStore.Group group;

        HistoryGroup(cn.wxr.decompiler.core.HistoryStore.Group g) {
            group = g;
        }

        public String toString() {
            String name = new File(group.source).getName();
            return name + "（" + group.versions.size() + I18n.t("MainFrame.s19") + group.lastTs() + "）";
        }
    }

    /** 历史树节点包裹类：某个版本 */
    private static final class HistoryVersion {
        final cn.wxr.decompiler.core.HistoryStore.Group group;
        final cn.wxr.decompiler.core.HistoryStore.Version version;

        HistoryVersion(cn.wxr.decompiler.core.HistoryStore.Group g,
                       cn.wxr.decompiler.core.HistoryStore.Version v) {
            group = g;
            version = v;
        }

        public String toString() {
            return version.display();
        }
    }

    /** 重建历史树（EDT 调用） */
    private void reloadHistory() {
        historyRoot.removeAllChildren();
        java.util.List<cn.wxr.decompiler.core.HistoryStore.Group> gs =
                cn.wxr.decompiler.core.HistoryStore.groups();
        for (cn.wxr.decompiler.core.HistoryStore.Group g : gs) {
            HistoryGroup gn = new HistoryGroup(g);
            DefaultMutableTreeNode dn = new DefaultMutableTreeNode(gn);
            for (cn.wxr.decompiler.core.HistoryStore.Version v : g.versions)
                dn.add(new DefaultMutableTreeNode(new HistoryVersion(g, v)));
            historyRoot.add(dn);
        }
        historyModel.reload();
        if (gs.isEmpty())
            statusLabel.setText(I18n.t("MainFrame.s20"));
    }

    /** v3.1.0 单击历史版本：只读预览打开（文本文件；二进制/超限给状态栏提示） */
    private void previewHistoryVersion(HistoryVersion hv) {
        final cn.wxr.decompiler.core.HistoryStore.Version v = hv.version;
        if ("record".equals(v.type)) {
            statusLabel.setText(I18n.t("MainFrame.s21") + v.note);
            return;
        }
        File f = new File(hv.group.dir, v.file);
        if (!f.isFile()) {
            statusLabel.setText(I18n.t("MainFrame.s37") + v.file);
            return;
        }
        String txt = TextLoader.readText(f, TEXT_PREVIEW_MAX, null);
        if (txt == null) {
            statusLabel.setText(I18n.t("MainFrame.s221"));
            return;
        }
        String name = new File(hv.group.source).getName();
        // 版本文件无扩展名，按源文件名探测语法高亮
        Syntax.Mode mode = Syntax.of(name);
        CodeView cv = openTab("hist:" + hv.group.dir.getName() + "/" + v.file, f, false, false,
                mode, I18n.t("MainFrame.s631") + name + "·" + v.display(), txt);
        cv.setEditable(false);
        statusLabel.setText(I18n.t("MainFrame.s632") + v.display() + I18n.t("MainFrame.s633"));
    }

    /** 双击版本：还原 / 删除 / 打开所在位置 / 取消 */
    private void openHistoryVersion(HistoryVersion hv) {
        final cn.wxr.decompiler.core.HistoryStore.Version v = hv.version;
        if ("record".equals(v.type)) {
            statusLabel.setText(I18n.t("MainFrame.s21") + v.note);
            return;
        }
        String[] opts = {I18n.t("MainFrame.s22"), I18n.t("MainFrame.s23"), I18n.t("MainFrame.s24"), I18n.t("MainFrame.s25")};
        int r = JOptionPane.showOptionDialog(this,
                I18n.t("MainFrame.s26") + v.ts + I18n.t("MainFrame.s27") + v.display() + I18n.t("MainFrame.s28") + hv.group.source
                        + I18n.t("MainFrame.s29"),
                I18n.t("MainFrame.s30"), JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, opts, opts[3]);
        if (r == 0) {
            try {
                String source = cn.wxr.decompiler.core.HistoryStore.restore(hv.group.dir, v);
                reloadHistory();
                statusLabel.setText(I18n.t("MainFrame.s31") + source);
                // 还原的是当前打开的输入文件 → 提示重开
                if (lastInput != null && source.equals(lastInput.getAbsolutePath()))
                    JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s32") + source,
                            I18n.t("MainFrame.s33"), JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s34") + ex.getMessage(),
                        I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
            }
        } else if (r == 1) {
            File f = new File(hv.group.dir, v.file);
            if (f.delete()) {
                cn.wxr.decompiler.core.HistoryStore.cleanupAsync();
                reloadHistory();
                statusLabel.setText(I18n.t("MainFrame.s36") + v.file);
            } else {
                statusLabel.setText(I18n.t("MainFrame.s37") + v.file);
            }
        } else if (r == 2) {
            openFileLocation(hv.group.dir);
        }
    }

    /** 历史树右键菜单：与双击操作一致 */
    private void maybeHistoryPopup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        TreePath path = historyTree.getPathForLocation(e.getX(), e.getY());
        if (path == null) return;
        historyTree.setSelectionPath(path);
        Object u = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        JPopupMenu pop = new JPopupMenu();
        if (u instanceof HistoryVersion) {
            final HistoryVersion hv = (HistoryVersion) u;
            JMenuItem miPreview = new JMenuItem(I18n.t("MainFrame.s634"));
            miPreview.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent ev) {
                    previewHistoryVersion(hv);
                }
            });
            JMenuItem miRestore = new JMenuItem(I18n.t("MainFrame.s22"));
            miRestore.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent ev) {
                    openHistoryVersion(hv);
                }
            });
            JMenuItem miDel = new JMenuItem(I18n.t("MainFrame.s23"));
            miDel.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent ev) {
                    File f = new File(hv.group.dir, hv.version.file);
                    if (f.delete()) {
                        reloadHistory();
                        statusLabel.setText(I18n.t("MainFrame.s36") + hv.version.file);
                    }
                }
            });
            JMenuItem miLoc = new JMenuItem(I18n.t("MainFrame.s24"));
            miLoc.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent ev) {
                    openFileLocation(hv.group.dir);
                }
            });
            pop.add(miPreview);
            pop.add(miRestore);
            pop.add(miDel);
            pop.addSeparator();
            pop.add(miLoc);
        } else if (u instanceof HistoryGroup) {
            final HistoryGroup hg = (HistoryGroup) u;
            JMenuItem miLoc = new JMenuItem(I18n.t("MainFrame.s38"));
            miLoc.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent ev) {
                    openFileLocation(new File(hg.group.source));
                }
            });
            pop.add(miLoc);
        }
        if (pop.getComponentCount() > 0) {
            ModernMenuUI.applyPopup(pop);
            pop.show(historyTree, e.getX(), e.getY());
        }
    }

    private Container buildBookmarkPane() {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton add = new JButton(I18n.t("MainFrame.s39"));
        JButton del = new JButton(I18n.t("MainFrame.s40"));
        tools.add(add);
        tools.add(del);
        add.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                addBookmark();
            }
        });
        del.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                deleteBookmark();
            }
        });
        bookmarkList.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean sel, boolean focus) {
                Component c = super.getListCellRendererComponent(list, value, index, sel, focus);
                if (value instanceof UserData.Bookmark) {
                    UserData.Bookmark b = (UserData.Bookmark) value;
                    setText(b.display());
                    setToolTipText("<html>" + new File(b.input).getName() + "<br>"
                            + b.input + "<br>" + b.rel + ":" + b.line + "</html>");
                }
                return c;
            }
        });
        bookmarkList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                int i = bookmarkList.locationToIndex(e.getPoint());
                if (i < 0 || !bookmarkList.getCellBounds(i, i).contains(e.getPoint())) return;
                if (e.getClickCount() >= 2 && e.getButton() == MouseEvent.BUTTON1)
                    openBookmark(bookmarkModel.get(i));
            }

            public void mousePressed(MouseEvent e) {
                maybeBookmarkPopup(e);
            }

            public void mouseReleased(MouseEvent e) {
                maybeBookmarkPopup(e);
            }
        });
        p.add(tools, BorderLayout.NORTH);
        p.add(new JScrollPane(bookmarkList), BorderLayout.CENTER);
        return p;
    }

    private void maybeBookmarkPopup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int i = bookmarkList.locationToIndex(e.getPoint());
        if (i < 0 || !bookmarkList.getCellBounds(i, i).contains(e.getPoint())) return;
        bookmarkList.setSelectedIndex(i);
        JPopupMenu pop = new JPopupMenu();
        JMenuItem miDel = new JMenuItem(I18n.t("MainFrame.s41"));
        miDel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent ev) {
                deleteBookmark();
            }
        });
        pop.add(miDel);
        ModernMenuUI.applyPopup(pop);
        pop.show(bookmarkList, e.getX(), e.getY());
    }

    private void reloadBookmarks() {
        bookmarkModel.clear();
        for (UserData.Bookmark b : UserData.bookmarks()) bookmarkModel.addElement(b);
    }

    private void addBookmark() {
        TabRec r = activeRec();
        CodeView cv = activeCode();
        if (project == null || r == null || cv == null || !r.isJava) {
            statusLabel.setText(I18n.t("MainFrame.s42"));
            return;
        }
        int line = cv.caretLine();
        String note = JOptionPane.showInputDialog(this,
                I18n.t("MainFrame.s43") + r.rel + ":" + line + I18n.t("MainFrame.s44"), "");
        if (note == null) return;
        UserData.Bookmark b = new UserData.Bookmark();
        b.input = project.input.getAbsolutePath();
        b.rel = r.rel;
        b.line = line;
        b.label = r.title;
        b.note = note.trim();
        UserData.addBookmark(b);
        reloadBookmarks();
        statusLabel.setText(I18n.t("MainFrame.s45") + r.rel + ":" + line);
    }

    private void deleteBookmark() {
        UserData.Bookmark b = bookmarkList.getSelectedValue();
        if (b == null || !UserData.removeBookmark(b)) {
            statusLabel.setText(I18n.t("MainFrame.s46"));
            return;
        }
        reloadBookmarks();
        statusLabel.setText(I18n.t("MainFrame.s47"));
    }

    private void openBookmark(final UserData.Bookmark b) {
        if (b == null) return;
        if (project != null && project.input.getAbsolutePath().equals(b.input)) {
            showJavaRelEnsured(b.rel, b.line);
            return;
        }
        pendingBookmark = b;
        File input = new File(b.input);
        if (!input.exists()) {
            pendingBookmark = null;
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s48") + b.input,
                    I18n.t("MainFrame.s49"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        openInput(input);
    }

    /** 打开 .java 相对路径；未反编译时先按需反编译 */
    private void showJavaRelEnsured(String javaRel, int line) {
        if (project == null) return;
        if (!project.javaFile(javaRel).isFile() && javaRel.endsWith(".java")) {
            String classRel = javaRel.substring(0, javaRel.length() - 5) + ".class";
            StringBuilder msg = new StringBuilder();
            if (project.ensureDecompiled(classRel, msg) == null) {
                statusLabel.setText(I18n.t("MainFrame.s50") + msg);
                return;
            }
        }
        showJavaRel(javaRel, line);
    }

    private void openWelcomeTab() {
        String s = I18n.t("MainFrame.s51")
                + I18n.t("MainFrame.s52")
                + I18n.t("MainFrame.s53")
                + I18n.t("MainFrame.s54")
                + I18n.t("MainFrame.s55")
                + I18n.t("MainFrame.s56")
                + I18n.t("MainFrame.s57")
                + I18n.t("MainFrame.s58")
                + I18n.t("MainFrame.s59")
                + I18n.t("MainFrame.s60")
                + I18n.t("MainFrame.s61")
                + I18n.t("MainFrame.s62")
                + I18n.t("MainFrame.s63")
                + I18n.t("MainFrame.s64")
                + I18n.t("MainFrame.s65")
                + I18n.t("MainFrame.s66")
                + I18n.t("MainFrame.s67")
                + I18n.t("MainFrame.s68")
                + I18n.t("MainFrame.s69")
                + I18n.t("MainFrame.s70")
                + I18n.t("MainFrame.s71")
                + I18n.t("MainFrame.s72")
                + I18n.t("MainFrame.s73")
                + I18n.t("MainFrame.s74")
                + I18n.t("MainFrame.s75")
                + I18n.t("MainFrame.s76")
                + I18n.t("MainFrame.s77")
                + I18n.t("MainFrame.s78")
                + I18n.t("MainFrame.s79");
        openTab("welcome", null, false, false, Syntax.Mode.PLAIN, I18n.t("MainFrame.s80"), s);
    }

    private JMenuBar buildMenu() {
        JMenuBar mb = new JMenuBar();

        JMenu mFile = new JMenu(I18n.t("MainFrame.s81"));
        mFile.setMnemonic(KeyEvent.VK_F);
        JMenuItem miNew = new JMenuItem(I18n.t("MainFrame.s82"));
        miNew.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_N, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miNew.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                newFile();
            }
        });
        JMenuItem miOpen = new JMenuItem(I18n.t("MainFrame.s83"));
        miOpen.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_O, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miOpen.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openFile();
            }
        });
        JMenuItem miOpenDir = new JMenuItem(I18n.t("MainFrame.s84"));
        miOpenDir.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openDir();
            }
        });
        JMenuItem miSave = new JMenuItem(I18n.t("MainFrame.s85"));
        miSave.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miSave.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                saveActive(false);
            }
        });
        JMenuItem miSaveAs = new JMenuItem(I18n.t("MainFrame.s86"));
        miSaveAs.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miSaveAs.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                saveActive(true);
            }
        });
        JMenuItem miOpenExternal = new JMenuItem(I18n.t("MainFrame.s87"));
        miOpenExternal.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openActiveExternal();
            }
        });
        // v3.1.0 打印当前文件（wxr）：系统打印对话框 + 页眉文件名/页脚页码，后台线程执行
        JMenuItem miPrint = new JMenuItem(I18n.t("MainFrame.s630"));
        miPrint.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_P, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miPrint.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                printActive();
            }
        });
        JMenuItem miSaveAll = new JMenuItem(I18n.t("MainFrame.s88"));
        miSaveAll.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        miSaveAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                saveAll();
            }
        });
        JMenuItem miClose = new JMenuItem(I18n.t("MainFrame.s89"));
        miClose.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_W, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miClose.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                closeActiveTab();
            }
        });
        JMenuItem miCloseAll = new JMenuItem(I18n.t("MainFrame.s90"));
        miCloseAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                closeAllTabs();
            }
        });
        JMenuItem miExportAll = new JMenuItem(I18n.t("MainFrame.s91"));
        miExportAll.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_E, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miExportAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportAll();
            }
        });
        JMenuItem miExportCur = new JMenuItem(I18n.t("MainFrame.s92"));
        miExportCur.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportCurrent();
            }
        });
        JMenuItem miGradle = new JMenuItem(I18n.t("MainFrame.s93"));
        miGradle.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_E,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miGradle.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportGradle();
            }
        });
        JMenuItem miPatch = new JMenuItem(I18n.t("MainFrame.s94"));
        miPatch.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                patchEdited();
            }
        });
        JMenuItem miExit = new JMenuItem(I18n.t("MainFrame.s95"));
        miExit.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (confirmExit()) System.exit(0);
            }
        });
        final JMenu miRecent = new JMenu(I18n.t("MainFrame.s96"));
        miRecent.addMenuListener(new MenuListener() {
            public void menuSelected(MenuEvent e) {
                rebuildRecentMenu(miRecent);
            }

            public void menuDeselected(MenuEvent e) {
            }

            public void menuCanceled(MenuEvent e) {
            }
        });
        mFile.add(miNew);
        mFile.add(miOpen);
        mFile.add(miOpenDir);
        mFile.add(miRecent);
        mFile.addSeparator();
        mFile.add(miSave);
        mFile.add(miSaveAll);
        mFile.add(miSaveAs);
        mFile.add(miOpenExternal);
        mFile.add(miPrint);
        mFile.addSeparator();
        mFile.add(miClose);
        mFile.add(miCloseAll);
        mFile.addSeparator();
        mFile.add(miExportAll);
        mFile.add(miExportCur);
        mFile.add(miGradle);
        mFile.add(miPatch);
        mFile.addSeparator();
        mFile.add(miExit);

        JMenu mEdit = new JMenu(I18n.t("MainFrame.s97"));
        mEdit.setMnemonic(KeyEvent.VK_E);
        JMenuItem miUndo = new JMenuItem(I18n.t("MainFrame.s98"));
        miUndo.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Z, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miUndo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.undoEdit();
            }
        });
        JMenuItem miRedo = new JMenuItem(I18n.t("MainFrame.s99"));
        miRedo.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Y, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miRedo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.redoEdit();
            }
        });
        JMenuItem miCopy = new JMenuItem(I18n.t("MainFrame.s100"));
        miCopy.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miCopy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.copy();
            }
        });
        JMenuItem miSelAll = new JMenuItem(I18n.t("MainFrame.s101"));
        miSelAll.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_A, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miSelAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.selectAllText();
            }
        });
        mEdit.add(miUndo);
        mEdit.add(miRedo);
        mEdit.addSeparator();
        mEdit.add(miCopy);
        mEdit.add(miSelAll);

        JMenu mView = new JMenu(I18n.t("MainFrame.s102"));
        mView.setMnemonic(KeyEvent.VK_V);
        JMenuItem miExp = new JMenuItem(I18n.t("MainFrame.s103"));
        miExp.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
            }
        });
        JMenuItem miCol = new JMenuItem(I18n.t("MainFrame.s104"));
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

        JMenu mSearch = new JMenu(I18n.t("MainFrame.s105"));
        mSearch.setMnemonic(KeyEvent.VK_S);
        JMenuItem miSearch = new JMenuItem(I18n.t("MainFrame.s106"));
        miSearch.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miSearch.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                leftTabs.setSelectedIndex(2);
                searchPanel.focusInput();
            }
        });
        JMenuItem miFindCur = new JMenuItem(I18n.t("MainFrame.s107"));
        miFindCur.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miFindCur.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                // v3.1.0 改开 Notepad++ 风格大对话框（查找页签）
                openFindDialog(0);
            }
        });
        JMenuItem miFindNext = new JMenuItem(I18n.t("MainFrame.s109"));
        miFindNext.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0));
        miFindNext.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.findNextOrShow();
            }
        });
        JMenuItem miFindPrev = new JMenuItem(I18n.t("MainFrame.s110"));
        miFindPrev.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F3, java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miFindPrev.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                CodeView cv = activeCode();
                if (cv != null) cv.findPrev();
            }
        });
        JMenuItem miGoto = new JMenuItem(I18n.t("MainFrame.s111"));
        miGoto.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_G, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miGoto.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                gotoLine();
            }
        });
        JMenuItem miClearFilter = new JMenuItem(I18n.t("MainFrame.s112"));
        miClearFilter.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                filterField.setText("");
            }
        });
        JMenuItem miReplace = new JMenuItem(I18n.t("MainFrame.s113"));
        miReplace.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miReplace.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                // v3.1.0 改开 Notepad++ 风格大对话框（替换页签）
                openFindDialog(1);
            }
        });
        JMenuItem miReplaceAllFiles = new JMenuItem(I18n.t("MainFrame.s115"));
        miReplaceAllFiles.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_H,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miReplaceAllFiles.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                new ReplaceDialog(MainFrame.this).setVisible(true);
            }
        });
        JMenuItem miHistory = new JMenuItem(I18n.t("MainFrame.s116"));
        miHistory.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showHistoryDialog();
            }
        });
        JMenuItem miBookmark = new JMenuItem(I18n.t("MainFrame.s117"));
        miBookmark.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        miBookmark.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                addBookmark();
            }
        });
        // v3.7.0 wxr：代码导航三项（跳转定义 / 调用者 / 继承层级）
        JMenuItem miNavGoto = new JMenuItem(I18n.t("MainFrame.s680"));
        miNavGoto.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0));
        miNavGoto.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(0); }
        });
        JMenuItem miNavCallers = new JMenuItem(I18n.t("MainFrame.s681"));
        miNavCallers.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_H,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        miNavCallers.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(1); }
        });
        JMenuItem miNavHierarchy = new JMenuItem(I18n.t("MainFrame.s682"));
        miNavHierarchy.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_U,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        miNavHierarchy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { navFromCaret(2); }
        });
        // v3.6.0 wxr：搜索菜单按「查找 → 替换 → 导航 → 工程级」四组归类
        mSearch.add(miFindCur);
        mSearch.add(miFindNext);
        mSearch.add(miFindPrev);
        mSearch.addSeparator();
        mSearch.add(miReplace);
        mSearch.addSeparator();
        mSearch.add(miGoto);
        mSearch.add(miBookmark);
        mSearch.add(miNavGoto);
        mSearch.add(miNavCallers);
        mSearch.add(miNavHierarchy);
        mSearch.add(miHistory);
        mSearch.addSeparator();
        mSearch.add(miSearch);
        mSearch.add(miReplaceAllFiles);
        mSearch.add(miClearFilter);

        JMenu mTools = new JMenu(I18n.t("MainFrame.s118"));
        mTools.setMnemonic(KeyEvent.VK_T);
        JMenuItem miApkInfo = new JMenuItem(I18n.t("MainFrame.s119"));
        miApkInfo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openApkInfo();
            }
        });
        JMenuItem miImportMap = new JMenuItem(I18n.t("MainFrame.s120"));
        miImportMap.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                chooseMapping(true);
            }
        });
        JMenuItem miRetrace = new JMenuItem(I18n.t("MainFrame.s121"));
        miRetrace.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                new RetraceDialog(MainFrame.this).setVisible(true);
            }
        });
        final JMenuItem miClearMap = new JMenuItem(I18n.t("MainFrame.s122"));
        miClearMap.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                mapping = null;
                mappingFile = null;
                updateMapLabel();
                statusLabel.setText(I18n.t("MainFrame.s123"));
            }
        });
        JMenuItem miDiff = new JMenuItem(I18n.t("MainFrame.s124"));
        miDiff.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openDiffDialog();
            }
        });
        JMenuItem miDeps = new JMenuItem(I18n.t("MainFrame.s125"));
        miDeps.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openDepsDialog();
            }
        });
        JMenuItem miBench = new JMenuItem(I18n.t("MainFrame.s126"));
        miBench.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                runBench();
            }
        });
        // v3.1.0 内嵌 AI 助手（wxr）：配 API key，AI 经工具桥操控本工具
        JMenuItem miAiChat = new JMenuItem(I18n.t("MainFrame.s639"));
        miAiChat.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_I,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miAiChat.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                toggleAiDock();
            }
        });
        mTools.add(miAiChat);
        // v3.6.0 wxr：十六进制协议文本识别/转换切换
        JMenuItem miHexText = new JMenuItem(I18n.t("MainFrame.s679"));
        miHexText.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_B,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        miHexText.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { toggleHexProtocolText(); }
        });
        mTools.add(miHexText);
        mTools.add(miApkInfo);
        mTools.add(miDiff);
        mTools.add(miDeps);
        mTools.add(miBench);
        mTools.addSeparator();
        mTools.add(miImportMap);
        mTools.add(miRetrace);
        mTools.addSeparator();
        mTools.add(miClearMap);
        mTools.addMenuListener(new MenuListener() {
            public void menuSelected(MenuEvent e) {
                miClearMap.setEnabled(mapping != null);
                miClearMap.setText(mapping == null ? I18n.t("MainFrame.s127")
                        : I18n.t("MainFrame.s128") + mappingFile.getName() + "）");
            }

            public void menuDeselected(MenuEvent e) {
            }

            public void menuCanceled(MenuEvent e) {
            }
        });

        // wxr 2026-12-04: v3.4.0「设置」独立菜单头——配置类入口归拢（工具菜单只留操作类，界面更精简）
        JMenu mSettings = new JMenu(I18n.t("MainFrame.s670"));
        mSettings.setMnemonic(KeyEvent.VK_S);
        JMenuItem stSettings = new JMenuItem(I18n.t("MainFrame.s660"));
        stSettings.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_COMMA,
                java.awt.event.InputEvent.CTRL_DOWN_MASK));
        stSettings.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openSettings(0);
            }
        });
        mSettings.add(stSettings);
        JMenuItem stAi = new JMenuItem(I18n.t("MainFrame.s671")); // AI 配置…
        stAi.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openSettings(4);
            }
        });
        mSettings.add(stAi);
        JMenuItem stHist = new JMenuItem(I18n.t("MainFrame.s672")); // 备份设置…
        stHist.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openSettings(2);
            }
        });
        mSettings.add(stHist);
        JMenuItem stEditor = new JMenuItem(I18n.t("MainFrame.s673")); // 外部编辑器…
        stEditor.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openSettings(3);
            }
        });
        mSettings.add(stEditor);
        mSettings.addSeparator();
        mSettings.add(buildLanguageMenu());

        JMenu mEngine = new JMenu(I18n.t("MainFrame.s129"));
        mEngine.setMnemonic(KeyEvent.VK_G);
        rbFern = new JRadioButtonMenuItem();
        rbCfr = new JRadioButtonMenuItem();
        rbJadx = new JRadioButtonMenuItem();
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
        rbJadx.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                switchEngine(jadxEngine);
                refreshEngines();
            }
        });
        ButtonGroup bg = new ButtonGroup();
        bg.add(rbFern);
        bg.add(rbCfr);
        bg.add(rbJadx);
        JMenuItem miEngSet = new JMenuItem(I18n.t("MainFrame.s130"));
        miEngSet.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                new EngineDialog(MainFrame.this).setVisible(true);
            }
        });
        mEngine.add(rbFern);
        mEngine.add(rbCfr);
        mEngine.add(rbJadx);
        mEngine.addSeparator();
        mEngine.add(miEngSet);

        JMenu mHelp = new JMenu(I18n.t("MainFrame.s131"));
        mHelp.setMnemonic(KeyEvent.VK_H);
        JMenuItem miHelp = new JMenuItem(I18n.t("MainFrame.s132"));
        miHelp.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0));
        miHelp.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showHelp();
            }
        });
        JMenuItem miAbout = new JMenuItem(I18n.t("MainFrame.s133"));
        miAbout.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                showAbout();
            }
        });
        // v3.3.0 支持开发者（wxr）：直达设置中心「关于/支持」页
        JMenuItem miSupport = new JMenuItem(I18n.t("MainFrame.s664"));
        miSupport.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openSettings(0);
            }
        });
        mHelp.add(miHelp);
        mHelp.add(miAbout);
        mHelp.add(miSupport);
        // v3.7.0 wxr：检查更新（低风险版，只提示不替换文件）
        mHelp.addSeparator();
        JMenuItem miCheckUpdate = new JMenuItem(I18n.t("MainFrame.s690"));
        miCheckUpdate.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                checkUpdateAsync(true);
            }
        });
        mHelp.add(miCheckUpdate);

        mb.add(mFile);
        mb.add(mEdit);
        mb.add(mView);
        mb.add(mSearch);
        mb.add(mTools);
        mb.add(mEngine);
        mb.add(mSettings);
        mb.add(mHelp);
        // v3.6.0 wxr 2026-12-04：全局 Ctrl+F/Ctrl+H —— 菜单加速器在焦点位于树/表格/AI面板时
        // 会被组件自己的输入映射吞掉，这里在根窗格 WHEN_IN_FOCUSED_WINDOW 层再注册一次兜底
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrFind", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(0); }
                });
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "wxrReplace", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { openFindDialog(1); }
                });
        // v3.7.0 wxr：F12 全局跳转定义（焦点在树/表格也可用）
        registerGlobalShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0),
                "wxrNavGoto", new javax.swing.AbstractAction() {
                    public void actionPerformed(ActionEvent e) { navFromCaret(0); }
                });
        mb.setBackground(ModernUI.SURFACE);
        mb.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ModernUI.BORDER));
        return mb;
    }

    /** v3.6.0 wxr：把快捷键注册到根窗格，保证焦点在树/表格/编辑器时都能触发 */
    private void registerGlobalShortcut(KeyStroke ks, String name, javax.swing.Action a) {
        javax.swing.JRootPane rp = getRootPane();
        if (rp == null) return;
        rp.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, name);
        rp.getActionMap().put(name, a);
    }

    /** 视图 → 主题：内置 + 已导入的 IDEA 主题，选中即保存并重建窗口 */
    private JMenu buildThemeMenu() {
        JMenu m = new JMenu(I18n.t("MainFrame.s134"));
        final String cur = ThemeManager.currentId();
        for (final ThemeManager.Palette p : ThemeManager.allThemes()) {
            // 用普通菜单项而不是单选菜单项：自绘菜单下 JRadioButtonMenuItem 的
            // 点击选中行为不可靠，曾出现“选主题没反应”；普通项走成熟的 ItemUI。
            JMenuItem mi = new JMenuItem((p.id.equals(cur) ? "✓  " : "    ") + p.name);
            mi.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    restartWithTheme(p.id);
                }
            });
            m.add(mi);
        }
        m.addSeparator();
        JMenuItem miImport = new JMenuItem(I18n.t("MainFrame.s135"));
        miImport.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                importIdeaTheme();
            }
        });
        JMenuItem miDir = new JMenuItem(I18n.t("MainFrame.s136"));
        miDir.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                try {
                    java.awt.Desktop.getDesktop().open(ThemeManager.themeDir());
                } catch (Exception ex) {
                    statusLabel.setText(I18n.t("MainFrame.s137") + ThemeManager.themeDir().getAbsolutePath());
                }
            }
        });
        m.add(miImport);
        m.add(miDir);
        return m;
    }

    private void importIdeaTheme() {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
        fc.setDialogTitle(I18n.t("MainFrame.s138"));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                I18n.t("MainFrame.s139"), "json"));
        if (fc.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) return;
        final File src = fc.getSelectedFile();
        ThemeManager.Palette p;
        try {
            p = ThemeManager.fromIdeaTheme(src);
            ThemeManager.saveCustom(p);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.t("MainFrame.s140") + ex.getMessage()
                            + I18n.t("MainFrame.s141")
                            + I18n.t("MainFrame.s142"),
                    I18n.t("MainFrame.s143"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        restartWithTheme(p.id);
    }

    /** v3.0.0 语言切换子菜单（v3.4.0 扩展多语言）：菜单项固定显示各语言自称，当前语言打勾 */
    private JMenu buildLanguageMenu() {
        JMenu m = new JMenu(I18n.t("MainFrame.lang.menu"));
        // wxr 2026-12-04: v3.4.0 主流语言扩展（新语言文案缺失的条目自动回落中文，不会出现 key 泄漏）
        String[][] langs = {
                {"zh", "简体中文"}, {"zh-TW", "繁體中文"},
                {"en", "English"}, {"ja", "日本語"}, {"ko", "한국어"},
                {"fr", "Français"}, {"de", "Deutsch"}, {"es", "Español"},
                {"pt", "Português"}, {"it", "Italiano"},
                {"ru", "Русский"}, {"vi", "Tiếng Việt"}};
        final String cur = I18n.lang();
        for (final String[] l : langs) {
            JMenuItem mi = new JMenuItem((l[0].equals(cur) ? "✓  " : "    ") + l[1]);
            mi.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    restartWithLanguage(l[0]);
                }
            });
            m.add(mi);
        }
        return m;
    }

    /** 切换界面语言：写配置 → 重载文案包 → 重建主窗口（与主题切换同款热重建，无需重启进程）；v3.3.0 设置中心也走这里 */
    public void restartWithLanguage(final String lang) {
        if (lang.equals(I18n.lang())) return;
        Config cfg = Config.get();
        cfg.uiLanguage = lang;
        try {
            cfg.save();
        } catch (IOException ignored) {
        }
        I18n.reload();
        javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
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

    /**
     * 应用代码字号到所有已开页签（wxr 2026-12-04 v3.4.1）。
     * 设置中心保存后立即生效，无需重建窗口；新开页签在 CodeView 构造器里读配置。
     */
    public void applyEditorFontSize(int size) {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv != null) cv.applyFontSize(size);
        }
    }

    private JToolBar buildToolbar() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        tb.setBackground(ModernUI.SURFACE);
        tb.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(3, 6, 3, 4)));
        addBtn(tb, I18n.t("MainFrame.s144"), I18n.t("MainFrame.s145"), new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openFile();
            }
        });
        Component last = tb.getComponent(tb.getComponentCount() - 1);
        if (last instanceof JButton) ((JButton) last).putClientProperty("modern.accent", true);
        addBtn(tb, I18n.t("MainFrame.s146"), I18n.t("MainFrame.s147"), new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportAll();
            }
        });
        addBtn(tb, I18n.t("MainFrame.s148"), I18n.t("MainFrame.s149"), new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportGradle();
            }
        });
        addBtn(tb, I18n.t("MainFrame.s150"), I18n.t("MainFrame.s151"), new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                leftTabs.setSelectedIndex(2);
                searchPanel.focusInput();
            }
        });
        tb.addSeparator();
        tb.add(new JLabel(I18n.t("MainFrame.s152")));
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
        mapLabel.setForeground(ModernUI.MUTED);
        countLabel.setForeground(ModernUI.MUTED);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        p.add(statusLabel, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        posLabel.setPreferredSize(new Dimension(110, 18));
        right.add(posLabel);
        encCombo.setPreferredSize(new Dimension(132, 22)); // v3.5.1 wxr: 编码列表扩容后加宽下拉
        encCombo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                applyEncoding();
            }
        });
        encCombo.setToolTipText(I18n.t("MainFrame.s153"));
        right.add(encCombo);
        right.add(mapLabel);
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
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                        || (URI_LIST_FLAVOR != null && s.isDataFlavorSupported(URI_LIST_FLAVOR))
                        || s.isDataFlavorSupported(DataFlavor.stringFlavor);
            }

            public boolean importData(TransferSupport s) {
                java.util.List<File> files = dropFiles(s.getTransferable());
                if (files.isEmpty()) return false;
                openInput(files.get(0));
                if (files.size() > 1)
                    statusLabel.setText(I18n.t("MainFrame.s154") + files.get(0).getName()
                            + I18n.t("MainFrame.s155") + files.size() + I18n.t("MainFrame.s156"));
                return true;
            }
        };
        setTransferHandler(h);
        tree.setTransferHandler(h);
        filterField.setTransferHandler(h);
        // 工具栏/标签条/状态栏等空白区域也接收拖放
        installDropTarget(getContentPane(), h);
    }

    /** 递归给没有拖放处理器的组件挂上文件拖放；文本输入框保持原样 */
    private void installDropTarget(Component c, TransferHandler h) {
        if (c instanceof javax.swing.text.JTextComponent) return;
        if (c instanceof javax.swing.JComponent) {
            javax.swing.JComponent jc = (javax.swing.JComponent) c;
            if (jc.getTransferHandler() == null) jc.setTransferHandler(h);
        }
        if (c instanceof Container) {
            for (Component ch : ((Container) c).getComponents()) installDropTarget(ch, h);
        }
    }

    /** 从各种拖放来源取文件：Java 文件列表、text/uri-list、纯文本路径 */
    private java.util.List<File> dropFiles(Transferable t) {
        java.util.List<File> out = new java.util.ArrayList<File>();
        try {
            if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                Object data = t.getTransferData(DataFlavor.javaFileListFlavor);
                if (data instanceof java.util.List) {
                    for (Object o : (java.util.List<?>) data)
                        if (o instanceof File) out.add((File) o);
                }
            }
        } catch (Exception ignored) {
        }
        if (out.isEmpty() && URI_LIST_FLAVOR != null && t.isDataFlavorSupported(URI_LIST_FLAVOR)) {
            try {
                String s = (String) t.getTransferData(URI_LIST_FLAVOR);
                for (String line : s.split("\\r?\\n")) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    try {
                        java.net.URI uri = new java.net.URI(line);
                        if ("file".equalsIgnoreCase(uri.getScheme())) {
                            File f = new File(uri);
                            if (f.exists()) out.add(f);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (out.isEmpty() && t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
            try {
                String s = ((String) t.getTransferData(DataFlavor.stringFlavor)).trim();
                if (!s.isEmpty() && s.indexOf('\n') < 0) {
                    File f = new File(s);
                    if (f.exists()) out.add(f);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** v3.9.0 wxr：Office/ODF/EPUB 直接打开为只读文本标签（后台抽取，不卡 UI） */
    private void openOfficeTab(final File f) {
        statusLabel.setText("正在抽取文档文本: " + f.getName() + " …");
        new SwingWorker<String, Void>() {
            private String err;
            protected String doInBackground() {
                try {
                    return cn.wxr.decompiler.core.OfficeText.extract(f);
                } catch (Exception e) {
                    err = e.getMessage();
                    return null;
                }
            }
            protected void done() {
                String text = null;
                try { text = get(); } catch (Exception ignored) { }
                if (text == null) {
                    statusLabel.setText("OFFICE_FAIL " + (err == null ? "未知错误" : err));
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "无法抽取文档文本：" + err, "打开失败", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                String head = "// 只读预览：" + f.getName()
                        + " —— 文本由文档容器抽取；要修改请回到原软件。\n\n";
                openTab("office:" + f.getAbsolutePath(), f, false, true,
                        Syntax.Mode.PLAIN, f.getName(), head + text);
                statusLabel.setText("OFFICE_OK " + f.getName() + " — " + text.length() + " 字符");
            }
        }.execute();
    }

    /** v3.9.0 wxr：普通文本直接打开为可编辑标签，保存写回原文件。
     *  32MB 上限的读取必须放后台：在 EDT 里读大日志会假死，用户以为卡死。 */
    private void openStandaloneTextTab(final File f) {
        statusLabel.setText("正在读取文本: " + f.getName() + " …");
        new SwingWorker<String, Void>() {
            private String err;
            protected String doInBackground() {
                try {
                    return cn.wxr.decompiler.core.TextFile.read(f);
                } catch (Exception e) {
                    err = e.getMessage();
                    return null;
                }
            }
            protected void done() {
                String text = null;
                try { text = get(); } catch (Exception ignored) { }
                if (text == null) {
                    statusLabel.setText("OPEN_FAIL " + (err == null ? "未知错误" : err));
                    JOptionPane.showMessageDialog(MainFrame.this, "无法读取文本文件：" + err,
                            "打开失败", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                openTab(f.getAbsolutePath(), f, false, false,
                        Syntax.of(f.getName()), f.getName(), text);
                statusLabel.setText("OPEN_OK " + f.getName() + " — " + text.length() + " 字符");
            }
        }.execute();
    }

    private void openFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18n.t("MainFrame.s157"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            openInput(fc.getSelectedFile());
    }

    private void openDir() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.t("MainFrame.s158"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            openInput(fc.getSelectedFile());
    }

    public void openInput(final File f) {
        if (f == null || !f.exists()) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s159") + f, I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        lastInput = f.getAbsoluteFile();
        UserData.addRecent(f.getAbsolutePath());
        // v3.9.0 wxr：Notepad++ 式直接打开——办公文档/纯文本不再当作"待解包工程"，
        // 直接抽文本进标签页。docx/xlsx/pptx 只读，普通文本可编辑并保存回原文件。
        if (f.isFile() && cn.wxr.decompiler.core.OfficeText.isOffice(f)) {
            openOfficeTab(f);
            return;
        }
        if (f.isFile() && (cn.wxr.decompiler.core.TextFile.isTextExt(f.getName())
                || cn.wxr.decompiler.core.TextFile.looksTextual(f))) {
            openStandaloneTextTab(f);
            return;
        }
        // v2.9.5 文件历史备份：首次打开留原版（后台），防改坏无底可回
        try { cn.wxr.decompiler.core.HistoryStore.onOpen(f); } catch (Exception ignored) {}
        final int seq = openSeq.incrementAndGet();
        statusLabel.setText(I18n.t("MainFrame.s161") + f.getName() + " …");
        progressBar.setIndeterminate(true);
        final Engine eng = engine;
        final FormatDetect.Info fi = FormatDetect.detect(f);
        final java.util.concurrent.atomic.AtomicBoolean cancelled =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        // 立即弹出非模态进度框：拖入大包 UI 秒响应，解包进度可见、可取消
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s162") + f.getName(), false);
        dlg.setCancelAction(new Runnable() {
            public void run() {
                cancelled.set(true);
                statusLabel.setText(I18n.t("MainFrame.s163") + f.getName() + " …");
            }
        });
        final Project.Progress prog = new Project.Progress() {
            public boolean on(final String note, final int done, final int total) {
                if (cancelled.get()) return false;
                if (note != null && !note.isEmpty())
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            dlg.setNote(note);
                            if (total > 0) dlg.setProgress(done, total);
                            statusLabel.setText(note + "（" + done + (total > 0 ? "/" + total : "") + "）");
                        }
                    });
                return true;
            }
        };
        dlg.setVisible(true);
        new SwingWorker<Project, Void>() {
            private String errDetail;

            protected Project doInBackground() {
                try {
                    return Project.open(f, eng, prog, cancelled);
                } catch (Exception e) {
                    errDetail = e.getMessage();
                    return null;
                }
            }

            protected void done() {
                dlg.close();
                if (seq != openSeq.get()) return;
                progressBar.setIndeterminate(false);
                if (cancelled.get()) {
                    statusLabel.setText(I18n.t("MainFrame.s164"));
                    return;
                }
                try {
                    Project p = get();
                    if (p == null) throw new Exception(errDetail);
                    project = p;
                    navIndex = new cn.wxr.decompiler.core.NavIndex(p); // v3.7.0 wxr：新工程重建导航索引
                    autoDetectMapping(p);
                    rebuildTreeAsync(p, seq);
                    statusLabel.setText(I18n.t("MainFrame.s165") + p.input.getName() + " — " + fi.label
                            + " — class " + p.classCount() + I18n.t("MainFrame.s166") + p.relFiles().size() + I18n.t("MainFrame.s167")
                            + (mapping == null ? "" : I18n.t("MainFrame.s168") + mapping.classCount + I18n.t("MainFrame.s169") + mappingFile.getName() + "）")
                            + (fi.kind == FormatDetect.Kind.APK ? I18n.t("MainFrame.s170") : ""));
                    if (!p.warnings.isEmpty()) {
                        StringBuilder sb = new StringBuilder(I18n.t("MainFrame.s171"));
                        for (int i = 0; i < p.warnings.size() && i < 15; i++)
                            sb.append("· ").append(p.warnings.get(i)).append('\n');
                        if (p.warnings.size() > 15) sb.append(I18n.t("MainFrame.s172")).append(p.warnings.size()).append(I18n.t("MainFrame.s173"));
                        JOptionPane.showMessageDialog(MainFrame.this, sb.toString(), I18n.t("MainFrame.s174"), JOptionPane.WARNING_MESSAGE);
                    }
                    if (p.relFiles().size() == 1) selectFirstNodeAny();
                    if (pendingBookmark != null && p.input.getAbsolutePath().equals(pendingBookmark.input)) {
                        final UserData.Bookmark bm = pendingBookmark;
                        pendingBookmark = null;
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                showJavaRelEnsured(bm.rel, bm.line);
                            }
                        });
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s175") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
                    statusLabel.setText(I18n.t("MainFrame.s176"));
                }
            }
        }.execute();
    }

    /** 从后台（单实例请求）把窗口带到前台 */
    public void activateWindow() {
        setExtendedState(getExtendedState() & ~ICONIFIED);
        setAlwaysOnTop(true);
        toFront();
        requestFocus();
        setAlwaysOnTop(false);
    }

    private void rebuildTree() {
        if (project == null) return;
        Object[] m = buildTreeModel(project);
        tree.setModel((DefaultTreeModel) m[0]);
        countLabel.setText((String) m[1]);
    }

    /** 大文件树（>2 万项）后台构建，避免拖入超大包时界面卡顿 */
    private void rebuildTreeAsync(final Project p, final int seq) {
        if (p.relFiles().size() <= 20000) {
            rebuildTree();
            return;
        }
        countLabel.setText(I18n.t("MainFrame.s177"));
        new Thread(new Runnable() {
            public void run() {
                final Object[] m = buildTreeModel(p);
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        if (seq != openSeq.get() || project != p) return;
                        tree.setModel((DefaultTreeModel) m[0]);
                        tree.expandRow(0);
                        countLabel.setText((String) m[1]);
                    }
                });
            }
        }, "dcn-tree").start();
    }

    /** 构建文件树模型（可在后台线程调用；只读 project/filter/菜单状态，不改 Swing 组件） */
    private Object[] buildTreeModel(Project p) {
        String f = filterField.getText().trim().toLowerCase();
        boolean showInner = miInner.isSelected();
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new FileNode("", p.input.getName(), 0));
        Map<String, DefaultMutableTreeNode> dirCache = new HashMap<String, DefaultMutableTreeNode>();
        int classCount = 0, fileCount = 0;
        for (String rel : p.relFiles()) {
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
        return new Object[]{new DefaultTreeModel(root), I18n.t("MainFrame.s178") + classCount + I18n.t("MainFrame.s179") + fileCount};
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
            statusLabel.setText(I18n.t("MainFrame.s180") + (fn.rel.isEmpty() ? "/" : fn.rel));
            return;
        }
        openRel(fn.rel, fn.type);
    }

    private void openRel(String rel, int type) {
        if (rel.equals("AndroidManifest.xml") || rel.endsWith("/AndroidManifest.xml")) {
            if (openDecodedManifest(rel)) return;
        }
        // 嵌套 jar/war/ear（如 Spring Boot BOOT-INF/lib 里的依赖）：作为独立工程打开
        String lower = rel.toLowerCase();
        if (lower.endsWith(".jar") || lower.endsWith(".war") || lower.endsWith(".ear")) {
            File f = project.fileInUnpacked(rel);
            if (f.isFile()) openInput(f);
            return;
        }
        if (type == 1) {
            loadClass(rel);
        } else if (type == 3) {
            openHexTab(rel);
        } else {
            openTextOrHexAsync(rel);
        }
    }

    /** 文本在后台读，二进制自动回退十六进制；避免大文件/误判文本卡住 EDT */
    private void openTextOrHexAsync(final String rel) {
        final Project p = project;
        if (p == null) return;
        final File f = p.fileInUnpacked(rel);
        final int seq = openFileSeq.incrementAndGet();
        final String title = rel.substring(rel.lastIndexOf('/') + 1);
        statusLabel.setText(I18n.t("MainFrame.s181") + title + " …");
        new SwingWorker<String, Void>() {
            protected String doInBackground() {
                return TextLoader.readText(f, TEXT_PREVIEW_MAX);
            }

            protected void done() {
                if (seq != openFileSeq.get()) return;
                try {
                    String txt = get();
                    if (txt == null) {
                        openHexTab(rel);
                        statusLabel.setText(I18n.t("MainFrame.s182") + title);
                    } else {
                        openTextTab(rel, txt);
                        statusLabel.setText(I18n.t("MainFrame.s165") + title);
                    }
                } catch (Exception e) {
                    openHexTab(rel);
                    statusLabel.setText(I18n.t("MainFrame.s183") + title);
                }
            }
        }.execute();
    }

    private void openTextTab(String rel, String txt) {
        String title = rel.substring(rel.lastIndexOf('/') + 1);
        openTab(rel, project.fileInUnpacked(rel), false, false, Syntax.of(title), title, txt);
    }

    /** 二进制 AndroidManifest.xml 解码成可读 XML；不是 AXML 或失败返回 false */
    private boolean openDecodedManifest(String rel) {
        if (project == null) return false;
        File f = project.fileInUnpacked(rel);
        if (!f.isFile()) return false;
        try {
            byte[] b = ApkInfo.readAll(f, 32 * 1024 * 1024);
            if (b.length < 8 || (b[0] & 0xFF) != 0x03 || (b[1] & 0xFF) != 0x00) return false;
            AxmlDecoder.Element root = AxmlDecoder.decode(b);
            String xml = AxmlDecoder.toXml(root);
            openTab("axml:" + rel, f, false, false, Syntax.of(".xml"),
                    I18n.t("MainFrame.s184"), xml);
            return true;
        } catch (Exception e) {
            statusLabel.setText(I18n.t("MainFrame.s185") + e.getMessage());
            return false;
        }
    }

    private void openApkInfo() {
        File apk = null;
        if (project != null && project.input.getName().toLowerCase().endsWith(".apk"))
            apk = project.input;
        if (apk == null) {
            JFileChooser fc = new JFileChooser();
            fc.setDialogTitle(I18n.t("MainFrame.s186"));
            if (project != null && project.input.getParentFile() != null)
                fc.setCurrentDirectory(project.input.getParentFile());
            if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
            apk = fc.getSelectedFile();
        }
        new ApkInfoDialog(this, apk).setVisible(true);
    }

    /**
     * v3.6.0 wxr 2026-12-04：十六进制协议文本 ↔ 可读文本 切换。
     * 当前文本若是 hex 协议串（如 "48 65 6C 6C 6F"）则按状态栏所选编码解码成文本；
     * 否则把当前文本按编码编码成 hex 串。结果写入当前页签（可 Ctrl+S 保存）。
     */
    private void toggleHexProtocolText() {
        CodeView cv = activeCode();
        if (cv == null) {
            statusLabel.setText(I18n.t("MainFrame.s674"));
            return;
        }
        TabRec r = activeRec();
        if (r != null && r.dirty) {
            statusLabel.setText(I18n.t("MainFrame.s675"));
            return;
        }
        String cur = cv.getPlainText();
        int sel = encCombo.getSelectedIndex();
        String enc = sel <= 0 ? "UTF-8" : ENCODINGS[sel];
        if (cn.wxr.decompiler.core.HexText.looksLikeHex(cur)) {
            String text = cn.wxr.decompiler.core.HexText.toText(cur, enc);
            if (text == null) {
                statusLabel.setText(I18n.t("MainFrame.s676"));
                return;
            }
            cv.showText(text, Syntax.Mode.PLAIN);
            statusLabel.setText(I18n.t("MainFrame.s677") + enc + "）");
        } else {
            String hex = cn.wxr.decompiler.core.HexText.toHex(cur, enc, true);
            if (hex == null) {
                statusLabel.setText(I18n.t("MainFrame.s676"));
                return;
            }
            cv.showText(hex, Syntax.Mode.PLAIN);
            statusLabel.setText(I18n.t("MainFrame.s678") + enc + "）");
        }
    }

    /** 把字符串转成 HTML 文本（树节点高亮用），避免文件名里的 < > & 破坏 HTML */
    private static String html(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Color → #RRGGBB */
    private static String hexOf(Color c) {
        return String.format("%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }

    private void openHexTab(String rel) {
        File f = project.fileInUnpacked(rel);
        byte[] b = TextLoader.head(f, 64 * 1024);
        String title = rel.substring(rel.lastIndexOf('/') + 1);
        StringBuilder sb = new StringBuilder();
        sb.append(I18n.t("MainFrame.s187")).append(f.getName()).append(I18n.t("MainFrame.s188"))
                .append(f.length()).append(I18n.t("MainFrame.s189")).append(b.length).append(I18n.t("MainFrame.s190"));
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
        statusLabel.setText(I18n.t("MainFrame.s191") + name + " …");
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
                            statusLabel.setText(I18n.t("MainFrame.s192") + name + ver + " — " + engine.name());
                        } else {
                            openTab("fail:" + rel, null, false, false, Syntax.Mode.PLAIN, name,
                                    "// 反编译失败\n// " + msg);
                            statusLabel.setText(I18n.t("MainFrame.s193") + msg);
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
                    if (!r.dirty) cv.showText(text, mode); // 有未保存修改时不覆盖
                    tabs.setSelectedIndex(i);
                    return cv;
                }
            }
        }
        if (tabs.getTabCount() >= 12) {
            // 先淘汰最早的干净标签；全是脏标签则暂不淘汰，避免丢失修改
            for (int i = 0; i < tabs.getTabCount(); i++) {
                CodeView c = tabAt(i);
                TabRec r = c == null ? null : recs.get(c);
                if (r != null && !r.dirty) {
                    recs.remove(c);
                    tabs.remove(i);
                    break;
                }
            }
        }
        final CodeView cv = new CodeView();
        cv.setDark(Config.get().codeDark);
        cv.setWrap(miWrap.isSelected());
        cv.setFileDrop(getTransferHandler());
        cv.setEditable(!binary && file != null && !rel.startsWith("axml:"));
        cv.setWordAction(new CodeView.WordAction() {
            public void onWord(String word) {
                findReferences(word, 0);
            }
        });
        cv.setMappingAction(new CodeView.WordAction() {
            public void onWord(String word) {
                lookupMappingWord(word, rel);
            }
        });
        // v3.7.0 wxr：代码导航——Ctrl+点击跳定义 / 右键调用者、继承层级
        cv.setNavAction(new CodeView.NavAction() {
            public void navigate(String word, int kind) {
                codeNavigate(word, kind);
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
            // v2.9.4 外部编辑器联动：右键「用 Notepad++ 打开」带当前光标行启动
            cv.setExternalAction(new CodeView.ExternalAction() {
                public void openExternal(int line) {
                    cn.wxr.decompiler.core.ExternalEditor.open(MainFrame.this, ff.getAbsolutePath(), line);
                }
            });
        }
        cv.setPosListener(new CodeView.PosListener() {
            public void onPos(int line, int col) {
                if (tabs.getSelectedComponent() == cv)
                    posLabel.setText(I18n.t("MainFrame.s194") + line + I18n.t("MainFrame.s195") + col);
            }
        });
        cv.showText(text, mode);
        final TabRec rec = new TabRec(rel, file, isJava, binary, mode, title);
        recs.put(cv, rec);
        tabs.addTab(title, cv);
        int i = tabs.indexOfComponent(cv);
        final TabTitle tt = new TabTitle(title, new Runnable() {
            public void run() {
                if (!confirmCloseTab(cv)) return;
                int j = tabs.indexOfComponent(cv);
                if (j >= 0) {
                    recs.remove(cv);
                    tabs.remove(j);
                }
            }
        });
        rec.titleComp = tt;
        tabs.setTabComponentAt(i, tt);
        cv.setDirtyListener(new Runnable() {
            public void run() {
                rec.dirty = cv.isDirty();
                tt.setTitle(rec.title, rec.dirty);
            }
        });
        tabs.setSelectedIndex(i);
        if (isJava) firstSourceShown = true;
        ModernUI.applyTo(cv);
        return cv;
    }

    /** 标签标题（含关闭按钮） */
    private final class TabTitle extends JPanel {
        private final JLabel label;

        TabTitle(String title, final Runnable onClose) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 0));
            setOpaque(false);
            label = new JLabel(title);
            label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
            add(label);
            JButton x = new JButton("×");
            x.setPreferredSize(new Dimension(20, 20));
            x.setMargin(new Insets(0, 0, 0, 0));
            x.setFocusable(false);
            x.setBorderPainted(false);
            x.setOpaque(false);
            x.setToolTipText(I18n.t("MainFrame.s196"));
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

        void setTitle(String t, boolean dirty) {
            label.setText(dirty ? t + " *" : t);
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

    // ---------- v3.1.0 对外辅助（FindReplaceDialog / AiChatDialog 用，wxr） ----------

    /** 当前活动编辑器（无则 null） */
    public CodeView activeEditor() {
        return activeCode();
    }

    /** 当前活动标签的文件实体（预览/纯展示标签可能为 null） */
    public File activeFile() {
        TabRec r = activeRec();
        return r == null ? null : r.file;
    }

    /** 当前活动标签标题 */
    public String activeTitle() {
        TabRec r = activeRec();
        return r == null ? "" : r.title;
    }

    /** 当前活动标签是否二进制/不可文本预览 */
    public boolean activeBinary() {
        TabRec r = activeRec();
        return r == null || r.binary;
    }

    /** 状态栏文本（对话框反馈用） */
    public void status(String s) {
        statusLabel.setText(s);
    }

    /** 打开既有查找替换对话框（全工程替换，带历史快照），可预填查找词 */
    public void showReplaceDialog(String prefill) {
        if (prefill != null && !prefill.isEmpty()) replacePrefill = prefill;
        new ReplaceDialog(this).setVisible(true);
    }

    /** v3.1.0 内嵌 AI 助手对话框（单例复用） */
    private AiChatPanel aiPanel;
    /** v3.4.0 AI 助手停靠面板可见状态（wxr）：默认隐藏，Ctrl+Shift+I 切换 */
    private boolean aiDockVisible;
    /** v3.4.3 主内容容器（wxr 2026-12-04）：AI 停靠分栏需要把它换入/换出 SplitPane */
    private JPanel centerPane;
    /** v3.4.3 AI 停靠容器：主内容 | AI 面板，中间分隔条可拖动调宽（wxr） */
    private javax.swing.JSplitPane aiSplit;
    /** v3.4.3 面板隐藏时右边缘的「AI」标识条包装（贴顶部），点一下重新展开（wxr） */
    private JPanel aiEdgeWrap;
    /** v3.4.3 分隔条拖动防抖落盘（wxr） */
    private javax.swing.Timer aiWidthTimer;

    /**
     * v3.4.3 AI 停靠面板升级（wxr 2026-12-04「优化AI助手」）：
     * - 主内容与 AI 面板之间改为 JSplitPane，分隔条可左右拖动，宽度记忆到配置；
     * - 隐藏后右边缘保留醒目的「AI」标识条，点一下即可重新展开；
     * - 显隐仍以 aiDockVisible 自身字段为准（Swing 组件默认 isVisible()==true，
     *   用 isVisible() 判断会导致首次打开反而隐藏——v3.4.0 教训）。
     */
    public void toggleAiDock() {
        showAiDock(!aiDockVisible);
    }

    /**
     * v3.8.0 wxr 2026-12-04：AI 停靠面板显隐（语义化版本）。
     * 原来只有 toggleAiDock()，启动恢复显隐时调用它会把状态翻转
     * （记住「显示」→ 恢复后变成「隐藏」），且无法精确控制为关闭状态。
     */
    public void showAiDock(final boolean visible) {
        Container cp = getContentPane();
        if (aiPanel == null) {
            aiPanel = new AiChatPanel(this);
            aiPanel.setPreferredSize(new Dimension(Math.max(280, Config.get().aiDockWidth), 480));
            aiSplit = new javax.swing.JSplitPane(
                    javax.swing.JSplitPane.HORIZONTAL_SPLIT, true, centerPane, aiPanel);
            aiSplit.setBorder(null);
            aiSplit.setResizeWeight(1.0); // 拖宽时多余空间给左侧编辑区
            aiSplit.setContinuousLayout(true);
            aiSplit.setDividerSize(6);
            // 拖动分隔条 → 防抖把面板宽度写回配置
            aiWidthTimer = new javax.swing.Timer(700, new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    int w = aiPanel.getWidth();
                    if (w > 280) Config.get().aiDockWidth = w;
                }
            });
            aiWidthTimer.setRepeats(false);
            aiSplit.addPropertyChangeListener(javax.swing.JSplitPane.DIVIDER_LOCATION_PROPERTY,
                    new java.beans.PropertyChangeListener() {
                        public void propertyChange(java.beans.PropertyChangeEvent e) {
                            aiWidthTimer.restart();
                        }
                    });
            // 右边缘标识条：面板隐藏时常驻，点一下恢复
            javax.swing.JButton aiEdgeTab = new javax.swing.JButton("AI");
            aiEdgeTab.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            aiEdgeTab.setToolTipText(I18n.t("AiChatDialog.s59"));
            aiEdgeTab.setMargin(new Insets(8, 3, 8, 3));
            aiEdgeTab.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    toggleAiDock();
                }
            });
            aiEdgeWrap = new JPanel(new BorderLayout());
            aiEdgeWrap.add(aiEdgeTab, BorderLayout.NORTH);
        }
        aiDockVisible = visible;
        if (aiDockVisible) {
            if (aiEdgeWrap != null && aiEdgeWrap.getParent() != null) cp.remove(aiEdgeWrap);
            if (aiSplit.getLeftComponent() == null) aiSplit.setLeftComponent(centerPane);
            if (centerPane.getParent() == cp) cp.remove(centerPane);
            cp.add(aiSplit, BorderLayout.CENTER);
            // 布局完成后按记忆宽度定位分隔条（组件未布局时 setDividerLocation 会失效）
            javax.swing.SwingUtilities.invokeLater(new Runnable() {
                public void run() {
                    int w = getContentPane().getWidth();
                    if (w > 0) aiSplit.setDividerLocation(
                            Math.max(200, w - Math.max(280, Config.get().aiDockWidth)));
                }
            });
        } else {
            int w = aiPanel.getWidth();
            if (w > 280) Config.get().aiDockWidth = w; // 隐藏前记住面板宽度
            cp.remove(aiSplit);
            // centerPane 从 SplitPane 里搬回内容区（add 会自动断开旧父级）
            cp.add(centerPane, BorderLayout.CENTER);
            cp.add(aiEdgeWrap, BorderLayout.EAST);
        }
        cp.revalidate();
        cp.repaint();
        Config.get().aiDockVisible = aiDockVisible;
        try {
            Config.get().save();
        } catch (Exception ignored) {
        }
        if (aiDockVisible) {
            aiPanel.openWith(activeFile() != null ? activeFile() : lastInput);
            aiPanel.requestFocusInWindow();
        }
    }

    // ---------- v3.3.0 设置中心 ----------

    /** 工具菜单「设置...」（Ctrl+,）与帮助菜单「支持开发者...」共用 */
    private void openSettings(int tabIndex) {
        SettingsDialog.open(this, tabIndex);
    }

    /** ReplaceDialog 打开时读取并清空的预填词（一次性消费，防残留影响下次打开） */
    public String replacePrefill() {
        String s = replacePrefill;
        replacePrefill = null;
        return s;
    }

    private String replacePrefill;

    /** v3.1.0 Notepad++ 风格查找/替换大对话框（单例复用，非模态） */
    private FindReplaceDialog findDlg;

    /** 打开大对话框：tabIndex 0=查找 1=替换 2=文件查找 3=工程中查找 4=标记 */
    public void openFindDialog(int tabIndex) {
        if (findDlg == null) findDlg = new FindReplaceDialog(this);
        findDlg.openAt(tabIndex);
    }

    private void closeActiveTab() {
        CodeView cv = activeCode();
        if (cv == null) return;
        if (!confirmCloseTab(cv)) return;
        int i = tabs.indexOfComponent(cv);
        recs.remove(cv);
        if (i >= 0) tabs.remove(i);
    }

    private void closeAllTabs() {
        if (!confirmExit()) return;
        tabs.removeAll();
        recs.clear();
        activeTabChanged();
    }

    // ---------- v3.2.0 未保存内容自动快照（退出 + 定时兜底） ----------

    /**
     * 把所有脏文本标签的当前内容快照进历史库（HistoryStore.autosave，类型"自动保存"）。
     * 退出前与每 60 秒定时调用；内容与最近版本相同自动去重，失败静默。
     */
    private void autosaveDirty() {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv == null) continue;
            TabRec r = recs.get(cv);
            if (r == null || !cv.isDirty() || !cv.docEditable() || r.binary) continue;
            if (r.file == null || r.rel.startsWith("axml:") || r.rel.startsWith("hex:")
                    || r.rel.startsWith("fail:") || r.rel.equals("welcome")) continue;
            try {
                cn.wxr.decompiler.core.HistoryStore.autosave(r.file, cv.currentText());
            } catch (Exception ignored) {
            }
        }
    }

    /** 每 60 秒后台快照脏标签（崩溃/断电也能找回，内容没变自动去重） */
    private void startAutosaveTimer() {
        javax.swing.Timer t = new javax.swing.Timer(60000, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                final MainFrame f = MainFrame.this;
                Thread th = new Thread(new Runnable() {
                    public void run() {
                        f.autosaveDirty();
                    }
                }, "cc-autosave");
                th.setDaemon(true);
                th.start();
            }
        });
        t.setRepeats(true);
        t.start();
    }

    // ---------- v3.2.0 备份设置对话框 ----------

    private static String fmtMB(long bytes) {
        return String.format("%.1fMB", bytes / 1024.0 / 1024.0);
    }

    /** 备份设置：保留版本数 / 全局预算 / 过期天数（0=永不过期）/ 节流秒（0=不节流） */
    private void showHistorySettings() {
        final cn.wxr.decompiler.core.Config c = cn.wxr.decompiler.core.Config.get();
        javax.swing.JPanel p = new javax.swing.JPanel(new java.awt.GridLayout(4, 2, 8, 6));
        javax.swing.JTextField keepF = new javax.swing.JTextField(String.valueOf(c.historyKeep), 8);
        javax.swing.JTextField budgetF = new javax.swing.JTextField(String.valueOf(c.historyBudgetMB), 8);
        javax.swing.JTextField expF = new javax.swing.JTextField(String.valueOf(c.historyExpireDays), 8);
        javax.swing.JTextField thrF = new javax.swing.JTextField(String.valueOf(c.historyThrottleSec), 8);
        p.add(new javax.swing.JLabel(I18n.t("MainFrame.s645")));
        p.add(keepF);
        p.add(new javax.swing.JLabel(I18n.t("MainFrame.s646")));
        p.add(budgetF);
        p.add(new javax.swing.JLabel(I18n.t("MainFrame.s647")));
        p.add(expF);
        p.add(new javax.swing.JLabel(I18n.t("MainFrame.s648")));
        p.add(thrF);
        int o = JOptionPane.showConfirmDialog(this, p, I18n.t("MainFrame.s642"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (o != JOptionPane.OK_OPTION) return;
        try {
            c.historyKeep = Math.max(1, Integer.parseInt(keepF.getText().trim()));
            c.historyBudgetMB = Math.max(10, Integer.parseInt(budgetF.getText().trim()));
            c.historyExpireDays = Math.max(0, Integer.parseInt(expF.getText().trim()));
            c.historyThrottleSec = Math.max(0, Integer.parseInt(thrF.getText().trim()));
            try { c.save(); } catch (Exception ignored) {}
            statusLabel.setText(I18n.t("MainFrame.s649")); // 备份设置已保存
            cn.wxr.decompiler.core.HistoryStore.cleanupAsync();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s650") + ex.getMessage(), // 数值无效：
                    I18n.t("MainFrame.s642"), JOptionPane.ERROR_MESSAGE);
        }
    }

    /** 脏标签关闭前确认；返回 true 表示可以关闭 */
    private boolean confirmCloseTab(CodeView cv) {        TabRec r = recs.get(cv);
        if (r == null || !r.dirty) return true;
        int o = JOptionPane.showConfirmDialog(this,
                "「" + r.title + I18n.t("MainFrame.s197"), I18n.t("MainFrame.s196"),
                JOptionPane.YES_NO_CANCEL_OPTION);
        if (o == JOptionPane.YES_OPTION) return saveTab(cv, false);
        if (o == JOptionPane.NO_OPTION) return true;
        return false;
    }

    /** 退出前逐个确认脏标签；返回 true 表示可以退出 */
    private boolean confirmExit() {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv == null) continue;
            TabRec r = recs.get(cv);
            if (r == null || !r.dirty) continue;
            tabs.setSelectedIndex(i);
            int o = JOptionPane.showConfirmDialog(this,
                    "「" + r.title + I18n.t("MainFrame.s198"), I18n.t("MainFrame.s95"),
                    JOptionPane.YES_NO_CANCEL_OPTION);
            if (o == JOptionPane.YES_OPTION) {
                if (!saveTab(cv, false)) return false;
            } else if (o != JOptionPane.NO_OPTION) {
                return false;
            }
        }
        return true;
    }

    // ---------- 保存 / 新建 ----------

    private boolean saveActive(boolean saveAs) {
        CodeView cv = activeCode();
        if (cv == null) {
            statusLabel.setText(I18n.t("MainFrame.s199"));
            return false;
        }
        return saveTab(cv, saveAs);
    }

    /** Ctrl+Alt+S：保存所有带未保存修改的标签 */
    private void saveAll() {
        int saved = 0, failed = 0;
        int active = tabs.getSelectedIndex();
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv == null || !cv.isDirty()) continue;
            if (saveTab(cv, false)) saved++;
            else failed++;
        }
        if (active >= 0 && active < tabs.getTabCount()) tabs.setSelectedIndex(active);
        if (failed > 0) statusLabel.setText(I18n.t("MainFrame.s200") + saved + I18n.t("MainFrame.s201") + failed + I18n.t("MainFrame.s167"));
        else if (saved == 0) statusLabel.setText(I18n.t("MainFrame.s202"));
        else statusLabel.setText(I18n.t("MainFrame.s203") + saved + I18n.t("MainFrame.s204") + saveCharset().name() + "）");
    }

    private boolean saveTab(CodeView cv, boolean saveAs) {
        final TabRec r = recs.get(cv);
        if (r == null) return false;
        if (!cv.isEditable() || r.file == null || r.binary
                || r.rel.startsWith("axml:") || r.rel.startsWith("hex:")
                || r.rel.startsWith("fail:") || r.rel.equals("welcome")) {
            statusLabel.setText(I18n.t("MainFrame.s205"));
            return false;
        }
        File target = r.file;
        if (saveAs) {
            JFileChooser fc = new JFileChooser(target.getParentFile());
            fc.setSelectedFile(target);
            fc.setDialogTitle(I18n.t("MainFrame.s206"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return false;
            target = fc.getSelectedFile();
            if (target.exists() && !target.equals(r.file)
                    && JOptionPane.showConfirmDialog(this, I18n.t("MainFrame.s207"), I18n.t("MainFrame.s206"),
                    JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
        }
        Charset cs = saveCharset();
        String text = cv.getPlainText();
        try {
            if (target.isFile()) snapshotForSave(target);
            // v2.9.5 文件历史备份：写回前留一版旧内容；项目缓存内文件已有 EditTool 快照，跳过防重复
            boolean inProjectCache = project != null && relUnderStrict(project.workDir, target) != null;
            if (target.isFile() && !inProjectCache) {
                try { cn.wxr.decompiler.core.HistoryStore.beforeWrite(target); } catch (Exception ignored) {}
            }
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs())
                throw new IOException(I18n.t("MainFrame.s208") + parent);
            Writer w = new OutputStreamWriter(new FileOutputStream(target), cs);
            try {
                w.write(text);
            } finally {
                w.close();
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s209") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
            return false;
        }
        boolean newTarget = !target.equals(r.file);
        r.file = target;
        r.title = target.getName();
        r.mode = Syntax.of(r.title);
        if (newTarget) {
            r.rel = relForFile(target);
            if (r.titleComp != null) r.titleComp.setTitle(r.title, cv.isDirty());
        }
        cv.markClean();
        if (project != null) {
            String decRel = relUnderStrict(project.decompiledDir, target);
            if (decRel != null) project.markEdited(decRel);
        }
        if (newTarget && project != null && r.rel != null && !new File(r.rel).isAbsolute()) {
            project.addRel(r.rel);
            rebuildTree();
        }
        statusLabel.setText(I18n.t("MainFrame.s210") + cs.name() + "）: " + target.getAbsolutePath());
        return true;
    }

    private Charset saveCharset() {
        int sel = encCombo.getSelectedIndex();
        if (sel <= 0) return StandardCharsets.UTF_8;
        try {
            return Charset.forName(ENCODINGS[sel]);
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    /** 另存为后重新定位标签对应的项目相对路径；项目外返回绝对路径 */
    private String relForFile(File f) {
        if (project != null) {
            String rel = relUnderStrict(project.decompiledDir, f);
            if (rel != null) return rel;
            rel = relUnderStrict(project.unpackedDir, f);
            if (rel != null) return rel;
        }
        return f.getAbsolutePath();
    }

    private static String relUnderStrict(File root, File f) {
        if (root == null || f == null) return null;
        try {
            String a = root.getCanonicalPath();
            String b = f.getCanonicalPath();
            if (b.startsWith(a + File.separator) && b.length() > a.length() + 1)
                return b.substring(a.length() + 1).replace('\\', '/');
        } catch (IOException ignored) {
        }
        return null;
    }

    /** 保存反编译源码前留快照，可在「改动历史」里还原 */
    private void snapshotForSave(File f) {
        if (project == null) return;
        final String rel = relUnderStrict(project.decompiledDir, f);
        if (rel == null) return;
        try {
            Date now = new Date();
            String id = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS").format(now);
            File opDir = new File(project.workDir, "history/" + id);
            File snap = new File(opDir, "files/" + rel);
            File parent = snap.getParentFile();
            if (parent != null) parent.mkdirs();
            IoUtil.copyFile(f, snap);
            StringBuilder mf = new StringBuilder();
            mf.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(now)).append('\n');
            mf.append(I18n.t("MainFrame.s211"));
            mf.append("replace=\n");
            mf.append("scope=").append(rel).append('\n');
            mf.append(rel).append("\t1\n");
            mf.append("summary=1 files / 1 hits\n");
            Writer w = new OutputStreamWriter(new FileOutputStream(new File(opDir, "manifest.txt")),
                    StandardCharsets.UTF_8);
            try {
                w.write(mf.toString());
            } finally {
                w.close();
            }
            Writer d = new OutputStreamWriter(new FileOutputStream(new File(opDir, "changes.diff")),
                    StandardCharsets.UTF_8);
            try {
                d.write("--- " + rel + "\n+++ " + rel + I18n.t("MainFrame.s212"));
            } finally {
                d.close();
            }
        } catch (Exception ignored) {
        }
    }

    private void gotoLine() {
        CodeView cv = activeCode();
        if (cv == null) return;
        String s = JOptionPane.showInputDialog(this,
                I18n.t("MainFrame.s213") + cv.lineCount() + "）：", String.valueOf(cv.caretLine()));
        if (s == null) return;
        try {
            cv.showLine(Integer.parseInt(s.trim()));
        } catch (Exception e) {
            statusLabel.setText(I18n.t("MainFrame.s214") + s);
        }
    }

    /** 文件 → 新建文件：选目录、类型、模板后写入并打开 */
    private void newFile() {
        File root = project == null ? null : project.unpackedDir;
        String dirRel = "";
        TreePath tp = tree.getSelectionPath();
        if (tp != null) {
            Object o = ((DefaultMutableTreeNode) tp.getLastPathComponent()).getUserObject();
            if (o instanceof FileNode) {
                FileNode fn = (FileNode) o;
                dirRel = fn.type == 0 ? fn.rel : parentRel(fn.rel);
            }
        }
        File defaultDir = root == null ? new File(System.getProperty("user.home"))
                : (dirRel.isEmpty() ? root : new File(root, dirRel));
        boolean archive = project != null && !project.singleFile && !project.input.isDirectory();
        new NewFileDialog(this, project, defaultDir, archive, new NewFileDialog.Created() {
            public void created(File f, String rel) {
                onFileCreated(f, rel);
            }
        }).setVisible(true);
    }

    private static String parentRel(String rel) {
        int i = rel.lastIndexOf('/');
        return i <= 0 ? "" : rel.substring(0, i);
    }

    private void onFileCreated(File f, String rel) {
        if (project != null && rel != null && !rel.isEmpty() && !new File(rel).isAbsolute()) {
            project.addRel(rel);
            rebuildTree();
        }
        String txt = TextLoader.readText(f, TEXT_PREVIEW_MAX);
        String tabRel = rel == null || rel.isEmpty() ? f.getAbsolutePath() : rel;
        openTab(tabRel, f, false, false, Syntax.of(f.getName()), f.getName(), txt == null ? "" : txt);
        statusLabel.setText(I18n.t("MainFrame.s215") + f.getAbsolutePath());
    }

    private void activeTabChanged() {
        TabRec r = activeRec();
        if (r == null) return;
        if (r.isJava) {
            CodeView cv = activeCode();
            if (cv != null) buildOutline(cv.getPlainText());
        } else {
            outlineModel.clear();
            outlineModel.addElement(new OutEntry(0, I18n.t("MainFrame.s216")));
        }
        posLabel.setText(" ");
        encCombo.setSelectedIndex(r.binary ? 0 : encCombo.getSelectedIndex());
    }

    private void buildOutline(String src) {
        outlineModel.clear();
        outlineAll.clear();
        if (src == null || src.isEmpty()) {
            outlineModel.addElement(new OutEntry(0, I18n.t("MainFrame.s217")));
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
                String kind = m.group(1).equals("@interface") ? I18n.t("MainFrame.s218") : m.group(1);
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
        if (outlineModel.isEmpty()) outlineModel.addElement(new OutEntry(0, I18n.t("MainFrame.s219")));
    }

    // ---------- 编码 ----------

    private void applyEncoding() {
        TabRec r = activeRec();
        final CodeView cv = activeCode();
        if (r == null || cv == null) return;
        if (r.rel.startsWith("axml:") || r.rel.startsWith("hex:")
                || r.rel.startsWith("fail:") || r.rel.equals("welcome")) {
            statusLabel.setText(I18n.t("MainFrame.s220"));
            return;
        }
        if (r.binary) {
            statusLabel.setText(I18n.t("MainFrame.s221"));
            return;
        }
        if (r.dirty) {
            statusLabel.setText(I18n.t("MainFrame.s222"));
            return;
        }
        if (r.file == null || !r.file.isFile()) return;
        int sel = encCombo.getSelectedIndex();
        Charset cs = sel <= 0 ? null : Charset.forName(ENCODINGS[sel]);
        String txt = TextLoader.readText(r.file, TEXT_PREVIEW_MAX, cs);
        if (txt == null) txt = I18n.t("MainFrame.s223");
        cv.showText(txt, r.mode);
        statusLabel.setText(I18n.t("MainFrame.s224") + (cs == null ? I18n.t("MainFrame.s1") : cs.name()) + I18n.t("MainFrame.s225") + r.title);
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
                statusLabel.setText(I18n.t("MainFrame.s226") + f.getAbsolutePath());
        } catch (Exception e) {
            statusLabel.setText(I18n.t("MainFrame.s227") + e.getMessage());
        }
    }

    /** v2.9.4：用外部编辑器（Notepad++ 等）打开当前标签页文件并跳到光标行 */
    private void openActiveExternal() {
        CodeView cv = activeCode();
        if (cv == null) return;
        TabRec r = recs.get(cv);
        if (r == null || r.file == null) {
            statusLabel.setText(I18n.t("MainFrame.s228"));
            return;
        }
        cn.wxr.decompiler.core.ExternalEditor.open(this, r.file.getAbsolutePath(), cv.caretLine());
    }

    /** v3.1.0 打印当前文件（wxr）：系统打印对话框，页眉=标签标题，页脚=第 N 页；后台线程防卡界面 */
    private void printActive() {
        final CodeView cv = activeCode();
        if (cv == null) {
            statusLabel.setText(I18n.t("MainFrame.s220"));
            return;
        }
        final TabRec r = recs.get(cv);
        if (r == null || r.binary) {
            statusLabel.setText(I18n.t("MainFrame.s221"));
            return;
        }
        javax.swing.text.JTextComponent tc = cv.textComponent();
        final java.awt.print.Printable printable = tc.getPrintable(
                new java.text.MessageFormat(r.title),
                new java.text.MessageFormat(I18n.t("MainFrame.s635")));
        final java.awt.print.PrinterJob job = java.awt.print.PrinterJob.getPrinterJob();
        job.setJobName(r.title);
        job.setPrintable(printable);
        if (!job.printDialog()) return; // 用户取消
        statusLabel.setText(I18n.t("MainFrame.s636"));
        new Thread(new Runnable() {
            public void run() {
                try {
                    job.print();
                    javax.swing.SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            statusLabel.setText(I18n.t("MainFrame.s637"));
                        }
                    });
                } catch (final Exception ex) {
                    javax.swing.SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            statusLabel.setText(I18n.t("MainFrame.s638") + ex.getMessage());
                        }
                    });
                }
            }
        }, "cc-print").start();
    }

    private void copyFilePath(File f) {
        if (f == null) return;
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(f.getAbsolutePath()), null);
        statusLabel.setText(I18n.t("MainFrame.s229") + f.getAbsolutePath());
    }

    private void exportAll() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (engine == null || !engine.available()) {
            JOptionPane.showMessageDialog(this, engine == null ? I18n.t("MainFrame.s231") : engine.unavailableReason(),
                    I18n.t("MainFrame.s232"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.t("MainFrame.s233"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        final Engine eng = engine;
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s234"));
        final SwingWorker<Integer, String> w = new SwingWorker<Integer, String>() {
            protected Integer doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty()) publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                p.ensureFullDecompiled(log);
                if (isCancelled()) throw new Exception(I18n.t("MainFrame.s235"));
                publish(I18n.t("MainFrame.s236"));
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
                            I18n.t("MainFrame.s237") + n + I18n.t("MainFrame.s238") + target, I18n.t("MainFrame.s146"), JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText(I18n.t("MainFrame.s239") + target + "（" + n + I18n.t("MainFrame.s240"));
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText(I18n.t("MainFrame.s241"));
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s242") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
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
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s243"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        String txt = cv.getPlainText();
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(r.title.endsWith(".java") ? r.title : r.title + ".txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f.exists() && JOptionPane.showConfirmDialog(this, I18n.t("MainFrame.s207"), I18n.t("MainFrame.s244"), JOptionPane.YES_NO_OPTION)
                != JOptionPane.YES_OPTION) return;
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            try {
                w.write(txt);
            } finally {
                w.close();
            }
            statusLabel.setText(I18n.t("MainFrame.s245") + f.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s246") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private void openDiffDialog() {
        DiffDialog d = new DiffDialog(this);
        if (project != null) d.setFiles(project.input, null);
        d.setVisible(true);
    }

    private void openDepsDialog() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (project.classCount() == 0) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s247"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        new DepsDialog(this, project).setVisible(true);
    }

    /** 一键导出默认目录：源文件旁 <名字>_反编译工程，重名自动加序号 */
    private static File suggestExportDir(Project p) {
        File parent = p.input.getParentFile();
        if (parent == null || !p.input.exists() || p.singleFile) return null;
        String base = p.input.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        if (base.isEmpty()) base = "decompiled";
        File d = new File(parent, base + I18n.t("MainFrame.s248"));
        int n = 2;
        while (d.exists() && n < 100) d = new File(parent, base + I18n.t("MainFrame.s249") + n++);
        return d;
    }

    /** 最近打开子菜单：每次展开时按 UserData 重建 */
    private void rebuildRecentMenu(JMenu m) {
        m.removeAll();
        java.util.List<String> recents = UserData.recents();
        if (recents.isEmpty()) {
            JMenuItem none = new JMenuItem(I18n.t("MainFrame.s250"));
            none.setEnabled(false);
            m.add(none);
            return;
        }
        for (final String path : recents) {
            File f = new File(path);
            JMenuItem it = new JMenuItem(f.getName() + (f.isFile() ? "" : I18n.t("MainFrame.s251")));
            it.setEnabled(f.exists());
            it.setToolTipText(path);
            it.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openInput(new File(path));
                }
            });
            m.add(it);
        }
        m.addSeparator();
        JMenuItem clear = new JMenuItem(I18n.t("MainFrame.s252"));
        clear.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                UserData.clearRecents();
                statusLabel.setText(I18n.t("MainFrame.s253"));
            }
        });
        m.add(clear);
    }

    /** 热修补：把 GUI 里修改保存过的源码 javac 编译回 class，重打进 jar 生成补丁包 */
    private void patchEdited() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        final Project p = project;
        if (p.singleFile || p.input.isDirectory()) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s254"),
                    I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        final java.util.List<String> rels = p.editedRels();
        if (rels.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18n.t("MainFrame.s255"),
                    I18n.t("MainFrame.s256"), JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        StringBuilder list = new StringBuilder(I18n.t("MainFrame.s257")).append(rels.size()).append(I18n.t("MainFrame.s258"));
        for (int i = 0; i < rels.size() && i < 12; i++) list.append("· ").append(rels.get(i)).append('\n');
        if (rels.size() > 12) list.append(I18n.t("MainFrame.s172")).append(rels.size()).append(I18n.t("MainFrame.s259"));
        list.append(I18n.t("MainFrame.s260"));
        int ok = JOptionPane.showConfirmDialog(this, list.toString(), I18n.t("MainFrame.s256"),
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (ok != JOptionPane.YES_OPTION) return;
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s261"));
        final Object[] out = new Object[1]; // Recompiler.Result
        final SwingWorker<Object, String> w = new SwingWorker<Object, String>() {
            protected Object doInBackground() {
                publish(I18n.t("MainFrame.s262"));
                StringBuilder msg = new StringBuilder();
                Recompiler.Result r = Recompiler.patchJar(p, rels,
                        new File(p.input.getAbsolutePath()), msg);
                publish(msg.toString().trim());
                return r;
            }

            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) dlg.setNote(chunks.get(chunks.size() - 1));
            }

            protected void done() {
                dlg.close();
                try {
                    Recompiler.Result r = (Recompiler.Result) get();
                    if (!r.errors.isEmpty()) {
                        StringBuilder sb = new StringBuilder(I18n.t("MainFrame.s263"));
                        for (int i = 0; i < r.errors.size() && i < 15; i++)
                            sb.append("· ").append(r.errors.get(i)).append('\n');
                        if (r.errors.size() > 15) sb.append(I18n.t("MainFrame.s172")).append(r.errors.size()).append(I18n.t("MainFrame.s173"));
                        sb.append(I18n.t("MainFrame.s264"));
                        JOptionPane.showMessageDialog(MainFrame.this, sb.toString(),
                                I18n.t("MainFrame.s265"), JOptionPane.ERROR_MESSAGE);
                        statusLabel.setText(I18n.t("MainFrame.s266"));
                        return;
                    }
                    StringBuilder sb = new StringBuilder(I18n.t("MainFrame.s267"))
                            .append(r.outJar.getAbsolutePath())
                            .append(I18n.t("MainFrame.s268")).append(r.ms).append(I18n.t("MainFrame.s269"));
                    for (int i = 0; i < r.replaced.size() && i < 15; i++)
                        sb.append("· ").append(r.replaced.get(i)).append('\n');
                    if (r.replaced.size() > 15)
                        sb.append(I18n.t("MainFrame.s172")).append(r.replaced.size()).append(I18n.t("MainFrame.s259"));
                    JOptionPane.showMessageDialog(MainFrame.this, sb.toString(),
                            I18n.t("MainFrame.s270"), JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText(I18n.t("MainFrame.s271") + r.outJar.getAbsolutePath());
                    // v2.9.5 历史记录：补丁产物位置写进源文件的历史 manifest，方便回溯
                    try { cn.wxr.decompiler.core.HistoryStore.record(p.input,
                            "record", I18n.t("MainFrame.s272") + r.outJar.getName()); } catch (Exception ignored) {}
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText(I18n.t("MainFrame.s273"));
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s274") + ex.getMessage(),
                            I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        dlg.setCancelAction(new Runnable() {
            public void run() {
                w.cancel(true);
            }
        });
        w.execute();
        dlg.setVisible(true);
    }

    /** 三引擎质量对拍：后台跑完出报告，以文本标签页打开 */
    private void runBench() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        final File input = project.input;
        int ok = JOptionPane.showConfirmDialog(this,
                I18n.t("MainFrame.s275")
                        + I18n.t("MainFrame.s276"),
                I18n.t("MainFrame.s277"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (ok != JOptionPane.YES_OPTION) return;
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s278"));
        final SwingWorker<QualityBench.Report, String> w = new SwingWorker<QualityBench.Report, String>() {
            protected QualityBench.Report doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty())
                            publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                return QualityBench.run(input, log);
            }

            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) dlg.setNote(chunks.get(chunks.size() - 1));
            }

            protected void done() {
                dlg.close();
                try {
                    QualityBench.Report rep = get();
                    File out = new File(input.getParentFile(),
                            input.getName().replaceAll("\\.[^.]+$", "") + I18n.t("MainFrame.s279"));
                    Writer wr = new OutputStreamWriter(new FileOutputStream(out),
                            java.nio.charset.StandardCharsets.UTF_8);
                    try {
                        wr.write(rep.report());
                    } finally {
                        wr.close();
                    }
                    openInput(out);
                    statusLabel.setText(I18n.t("MainFrame.s280") + out.getAbsolutePath());
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText(I18n.t("MainFrame.s281"));
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s282") + ex.getMessage(),
                            I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        dlg.setCancelAction(new Runnable() {
            public void run() {
                w.cancel(true);
            }
        });
        w.execute();
        dlg.setVisible(true);
    }

    private void exportGradle() {
        if (project == null) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (engine == null || !engine.available()) {
            JOptionPane.showMessageDialog(this, engine == null ? I18n.t("MainFrame.s231") : engine.unavailableReason(),
                    I18n.t("MainFrame.s232"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.t("MainFrame.s283"));
        File sug = suggestExportDir(project);
        if (sug != null) fc.setSelectedFile(sug);
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        final Engine eng = engine;
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s284"));
        final SwingWorker<GradleExporter.Result, String> w = new SwingWorker<GradleExporter.Result, String>() {
            protected GradleExporter.Result doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty()) publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                return GradleExporter.export(p, target, log);
            }

            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) dlg.setNote(chunks.get(chunks.size() - 1));
            }

            protected void done() {
                dlg.close();
                try {
                    GradleExporter.Result r = get();
                    StringBuilder sb = new StringBuilder();
                    sb.append(I18n.t("MainFrame.s285")).append(r.android ? "Android" : I18n.t("MainFrame.s286")).append("）\n");
                    sb.append(I18n.t("MainFrame.s287")).append(r.root.getAbsolutePath()).append('\n');
                    sb.append(I18n.t("MainFrame.s288")).append(r.javaFiles).append(I18n.t("MainFrame.s289")).append(r.resFiles).append(I18n.t("MainFrame.s259"));
                    sb.append(I18n.t("MainFrame.s290")).append(r.deps.size()).append(I18n.t("MainFrame.s167"));
                    if (!r.deps.isEmpty()) sb.append("：\n");
                    for (int i = 0; i < r.deps.size() && i < 12; i++)
                        sb.append("  · ").append(r.deps.get(i)).append('\n');
                    if (r.deps.size() > 12) sb.append("  …\n");
                    sb.append(I18n.t("MainFrame.s291"));
                    JOptionPane.showMessageDialog(MainFrame.this, sb.toString(), I18n.t("MainFrame.s292"),
                            JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText(I18n.t("MainFrame.s293") + r.root.getAbsolutePath());
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText(I18n.t("MainFrame.s294"));
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s242") + ex.getMessage(),
                            I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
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
            JMenuItem miRef = new JMenuItem(I18n.t("MainFrame.s295") + word + "」");
            miRef.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    findReferences(word, 1);
                }
            });
            JMenuItem miExport = new JMenuItem(I18n.t("MainFrame.s296"));
            miExport.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    exportClass(fn);
                }
            });
            JMenuItem miCopyName = new JMenuItem(I18n.t("MainFrame.s297"));
            miCopyName.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new StringSelection(fn.label), null);
                    statusLabel.setText(I18n.t("MainFrame.s298") + fn.label);
                }
            });
            pop.add(miRef);
            pop.add(miExport);
            pop.addSeparator();
            pop.add(miCopyName);
        } else if (fn.type == 0) {
            JMenuItem miExport = new JMenuItem(I18n.t("MainFrame.s299"));
            miExport.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    exportPackage(fn.rel);
                }
            });
            pop.add(miExport);
        }
        if (fn.type == 0) {
            pop.addSeparator();
            JMenuItem miOpenDir = new JMenuItem(I18n.t("MainFrame.s300"));
            miOpenDir.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openFileLocation(project.fileInUnpacked(fn.rel));
                }
            });
            JMenuItem miCopyDir = new JMenuItem(I18n.t("MainFrame.s301"));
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
            JMenuItem miOpen = new JMenuItem(I18n.t("MainFrame.s302"));
            miOpen.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openFileLocation(src);
                }
            });
            JMenuItem miCopyPath = new JMenuItem(I18n.t("MainFrame.s303"));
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
            statusLabel.setText(I18n.t("MainFrame.s230"));
            return;
        }
        if (engine == null || !engine.available()) {
            JOptionPane.showMessageDialog(this, engine == null ? I18n.t("MainFrame.s231") : engine.unavailableReason(),
                    I18n.t("MainFrame.s232"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        leftTabs.setSelectedIndex(2);
        searchPanel.searchReferences(word, kind);
    }

    private void exportPackage(final String relPrefix) {
        if (project == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.t("MainFrame.s304") + (relPrefix.isEmpty() ? I18n.t("MainFrame.s305") : relPrefix) + "）");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        final Engine eng = engine;
        if (eng == null || !eng.available()) {
            JOptionPane.showMessageDialog(this, eng == null ? I18n.t("MainFrame.s231") : eng.unavailableReason(),
                    I18n.t("MainFrame.s232"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        final ProgressDialog dlg = new ProgressDialog(this, I18n.t("MainFrame.s306") + relPrefix);
        final SwingWorker<Integer, String> w = new SwingWorker<Integer, String>() {
            protected Integer doInBackground() throws Exception {
                cn.wxr.decompiler.engine.EngineLog log = new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) {
                        if (m != null && !m.isEmpty()) publish(m.length() > 130 ? m.substring(0, 130) : m);
                    }
                };
                p.ensureFullDecompiled(log);
                if (isCancelled()) throw new Exception(I18n.t("MainFrame.s235"));
                publish(I18n.t("MainFrame.s236"));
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
                            I18n.t("MainFrame.s237") + n + I18n.t("MainFrame.s307") + target, I18n.t("MainFrame.s308"), JOptionPane.INFORMATION_MESSAGE);
                    statusLabel.setText(I18n.t("MainFrame.s239") + target + "（" + n + I18n.t("MainFrame.s240"));
                } catch (java.util.concurrent.CancellationException ce) {
                    statusLabel.setText(I18n.t("MainFrame.s241"));
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s242") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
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
        fc.setDialogTitle(I18n.t("MainFrame.s309"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File target = fc.getSelectedFile();
        final Project p = project;
        statusLabel.setText(I18n.t("MainFrame.s306") + fn.label + " …");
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
                        JOptionPane.showMessageDialog(MainFrame.this, I18n.t("MainFrame.s242") + err, I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
                        statusLabel.setText(I18n.t("MainFrame.s310"));
                    } else {
                        statusLabel.setText(I18n.t("MainFrame.s245") + java.getName() + " → " + target);
                        JOptionPane.showMessageDialog(MainFrame.this,
                                I18n.t("MainFrame.s311") + java.getName() + I18n.t("MainFrame.s312") + new File(target, relUnder(p.decompiledDir, java)),
                                I18n.t("MainFrame.s313"), JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    statusLabel.setText(I18n.t("MainFrame.s246") + ex.getMessage());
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
            statusLabel.setText(I18n.t("MainFrame.s314") + javaRel);
            return;
        }
        String title = javaRel.substring(javaRel.lastIndexOf('/') + 1);
        CodeView cv = openTab(javaRel, f, true, false, Syntax.Mode.JAVA, title, txt);
        cv.showLine(Math.max(1, line));
        statusLabel.setText(I18n.t("MainFrame.s165") + javaRel);
    }

    // ---------- v3.7.0 wxr：代码导航（方法调用跳转 + 类继承导航） ----------

    /** 从当前光标取单词触发导航 */
    private void navFromCaret(int kind) {
        CodeView cv = activeCode();
        if (cv == null) return;
        cn.wxr.decompiler.core.NavIndex idx = nav();
        if (idx == null) return;
        String word = selectedWordOf(cv);
        if (word == null || word.isEmpty()) {
            statusLabel.setText(I18n.t("MainFrame.s683"));
            return;
        }
        codeNavigate(word, kind);
    }

    /** 获取当前 CodeView 导航索引；未打开工程时给出提示 */
    private cn.wxr.decompiler.core.NavIndex nav() {
        if (navIndex == null && project != null) navIndex = new cn.wxr.decompiler.core.NavIndex(project);
        if (navIndex == null || !navIndex.ready()) {
            if (navIndex != null && navIndex.error() != null)
                statusLabel.setText(I18n.t("MainFrame.s684") + navIndex.error());
            return null;
        }
        return navIndex;
    }

    /** 反射拿 CodeView 光标处单词（selectedWord 为私有，避免改动可见性） */
    private String selectedWordOf(CodeView cv) {
        try {
            java.lang.reflect.Method m = CodeView.class.getDeclaredMethod("selectedWord");
            m.setAccessible(true);
            Object o = m.invoke(cv);
            return o == null ? null : o.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前 java 页签对应的类内部名 */
    private String currentInternal() {
        TabRec r = activeRec();
        if (r == null || r.rel == null) return null;
        return cn.wxr.decompiler.core.NavIndex.internalOfJavaRel(r.rel);
    }

    /**
     * 代码导航：kind 0=跳转定义 1=调用者 2=继承层级
     */
    private void codeNavigate(String word, int kind) {
        cn.wxr.decompiler.core.NavIndex idx = nav();
        if (idx == null) return;
        String cur = currentInternal();

        if (kind == 0) {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> ms = idx.findMethods(word, cur);
            if (ms.isEmpty()) {
                java.util.List<cn.wxr.decompiler.core.NavIndex.Target> cs = idx.findClasses(word, cur);
                showNavResults(I18n.t("MainFrame.s685"), cs);
            } else {
                showNavResults(I18n.tf("MainFrame.s686", new Object[]{word}), ms);
            }
        } else if (kind == 1) {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> all =
                    new java.util.ArrayList<cn.wxr.decompiler.core.NavIndex.Target>();
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> ms = idx.findMethods(word, cur);
            for (cn.wxr.decompiler.core.NavIndex.Target t : ms)
                all.addAll(idx.callersOf(t.internal, t.sig));
            showNavResults(I18n.tf("MainFrame.s687", new Object[]{word}), all);
        } else {
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> cs = idx.findClasses(word, cur);
            String internal = cs.isEmpty() ? cur : cs.get(0).internal;
            java.util.List<cn.wxr.decompiler.core.NavIndex.Target> hs = idx.hierarchy(internal);
            showNavResults(I18n.tf("MainFrame.s688", new Object[]{word}), hs);
        }
    }

    /** 展示导航结果列表；空结果给状态提示 */
    private void showNavResults(String title, java.util.List<cn.wxr.decompiler.core.NavIndex.Target> targets) {
        if (targets == null || targets.isEmpty()) {
            statusLabel.setText(I18n.t("MainFrame.s689"));
            return;
        }
        new NavDialog(this, title, I18n.t("NavDialog.s1"), targets, new NavDialog.JumpAction() {
            public void jump(cn.wxr.decompiler.core.NavIndex.Target t) {
                navJump(t);
            }
        }).setVisible(true);
    }

    /** 跳到目标：ensureDecompiled + 定位方法行 */
    private void navJump(cn.wxr.decompiler.core.NavIndex.Target t) {
        if (t == null || t.internal == null) return;
        String javaRel = t.javaRel();
        int line = t.sig == null ? 1 : 0;
        int sp = t.sig == null ? -1 : t.sig.indexOf(' ');
        String methodName = sp > 0 ? t.sig.substring(0, sp) : null;
        if (methodName != null) {
            File jf = project.javaFile(javaRel);
            if (!jf.isFile()) {
                String classRel = javaRel.substring(0, javaRel.length() - 5) + ".class";
                StringBuilder msg = new StringBuilder();
                project.ensureDecompiled(classRel, msg);
            }
            line = cn.wxr.decompiler.core.NavIndex.methodLine(jf, methodName);
        }
        showJavaRelEnsured(javaRel, Math.max(1, line));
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
        if (u instanceof FileNode) {
            FileNode fn = (FileNode) u;
            if (name == null) {
                if (fn.type == 1) return node;
            } else if (fn.label.equals(name) || fn.rel.equals(name)) {
                return node;
            }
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

    /** v3.3.0 设置中心也直接调用（主题变更热重建） */
    public void restartWithTheme(String id) {
        Config cfg = Config.get();
        ThemeManager.Palette p = ThemeManager.resolve(id);
        cfg.theme = id;
        cfg.codeDark = p.dark;
        try {
            cfg.save();
        } catch (IOException ignored) {
        }
        // 先收起菜单：单选/复选菜单项在自绘 UI 下可能保持弹层打开，
        // 导致随后的重建被菜单选择状态干扰，表现为“点了没反应”
        javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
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
        if (project != null && project.isBusy() && project.engine != e) {
            statusLabel.setText(I18n.t("MainFrame.s315"));
            return;
        }
        if (project != null && e != null && project.engine != e && project.fullDone()) {
            int r = JOptionPane.showConfirmDialog(this,
                    I18n.t("MainFrame.s316"),
                    I18n.t("MainFrame.s317"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r != JOptionPane.YES_OPTION) return;
        }
        if (project != null) project.useEngine(e);
        engine = e;
        if (project != null) project.engine = e;
        engineLabel.setText(I18n.t("MainFrame.s318") + (e == null ? I18n.t("MainFrame.s319") : e.name()));
    }

    public void refreshEngines() {
        boolean fa = fernflower.available(), ca = cfrEngine.available(), ja = jadxEngine.available();
        rbFern.setEnabled(fa);
        rbCfr.setEnabled(ca);
        rbJadx.setEnabled(ja);
        rbFern.setText(fernflower.name() + (fa ? "" : I18n.t("MainFrame.s320")));
        rbCfr.setText(cfrEngine.name() + (ca ? "" : I18n.t("MainFrame.s320")));
        rbJadx.setText(jadxEngine.name() + (ja ? "" : I18n.t("MainFrame.s320")));
        if (engine == fernflower && !fa) engine = ca ? cfrEngine : (ja ? jadxEngine : fernflower);
        if (engine == cfrEngine && !ca) engine = fa ? fernflower : (ja ? jadxEngine : cfrEngine);
        if (engine == jadxEngine && !ja) engine = fa ? fernflower : (ca ? cfrEngine : jadxEngine);
        rbFern.setSelected(engine == fernflower);
        rbCfr.setSelected(engine == cfrEngine);
        rbJadx.setSelected(engine == jadxEngine);
        if (project != null) project.engine = engine;
        engineLabel.setText(I18n.t("MainFrame.s318") + (engine == null ? I18n.t("MainFrame.s319") : engine.name()));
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
        int n = 0, skipped = 0;
        for (int i = 0; i < tabs.getTabCount(); i++) {
            CodeView cv = tabAt(i);
            if (cv == null) continue;
            TabRec r = recs.get(cv);
            if (r == null || !r.isJava) continue;
            if (rel != null && !r.rel.equals(rel)) continue;
            if (r.dirty) { // 手工修改未保存，不能被磁盘内容覆盖
                skipped++;
                continue;
            }
            File f = project.javaFile(r.rel);
            String t = TextLoader.readText(f, 16 * 1024 * 1024);
            if (t != null) {
                cv.showText(t, Syntax.Mode.JAVA);
                n++;
            }
        }
        if (skipped > 0) statusLabel.setText(I18n.t("MainFrame.s321") + n + I18n.t("MainFrame.s322") + skipped + I18n.t("MainFrame.s323"));
        else if (n > 0) statusLabel.setText(I18n.t("MainFrame.s321") + n + I18n.t("MainFrame.s324"));
    }

    public void showHistoryDialog() {
        if (project == null) {
            statusLabel.setText(I18n.t("MainFrame.s230"));
            return;
        }
        new HistoryDialog(this).setVisible(true);
    }

    // ---------- 混淆映射 ----------

    public MappingFile getMapping() {
        return mapping;
    }

    public MappingFile chooseMapping(boolean showStats) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18n.t("MainFrame.s325"));
        if (mappingFile != null && mappingFile.isFile()) fc.setSelectedFile(mappingFile);
        else if (project != null && project.input.getParentFile() != null)
            fc.setCurrentDirectory(project.input.getParentFile());
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return null;
        return loadMapping(fc.getSelectedFile(), showStats);
    }

    public MappingFile loadMapping(File f, boolean showStats) {
        try {
            MappingFile mf = MappingFile.parse(f);
            mapping = mf;
            mappingFile = f;
            updateMapLabel();
            String msg = I18n.t("MainFrame.s326") + f.getName() + I18n.t("MainFrame.s327") + mf.classCount
                    + I18n.t("MainFrame.s328") + mf.methodCount + I18n.t("MainFrame.s329") + mf.fieldCount + "）";
            statusLabel.setText(msg);
            if (showStats)
                JOptionPane.showMessageDialog(this, msg + "\n" + f.getAbsolutePath(),
                        I18n.t("MainFrame.s330"), JOptionPane.INFORMATION_MESSAGE);
            return mf;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s331") + ex.getMessage(),
                    I18n.t("MainFrame.s330"), JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    /** 打开项目时清理旧映射，并尝试自动发现同目录 mapping.txt */
    private void autoDetectMapping(Project p) {
        mapping = null;
        mappingFile = null;
        java.util.List<File> cands = new java.util.ArrayList<File>();
        cands.add(new File(p.unpackedDir, "mapping.txt"));
        File dir = p.input.getParentFile();
        if (dir != null) {
            cands.add(new File(dir, "mapping.txt"));
            String base = p.input.getName();
            int dot = base.lastIndexOf('.');
            if (dot > 0) base = base.substring(0, dot);
            cands.add(new File(dir, base + "-mapping.txt"));
            cands.add(new File(dir, base + ".mapping.txt"));
        }
        for (File c : cands) {
            if (!c.isFile()) continue;
            try {
                mapping = MappingFile.parse(c);
                mappingFile = c;
                break;
            } catch (Exception ignored) {
                // 候选文件不是有效 mapping，继续尝试其他位置
            }
        }
        updateMapLabel();
    }

    private void updateMapLabel() {
        if (mapping == null) {
            mapLabel.setText("");
            mapLabel.setToolTipText(null);
        } else {
            mapLabel.setText(I18n.t("MainFrame.s332") + mappingFile.getName());
            mapLabel.setToolTipText(I18n.t("MainFrame.s178") + mapping.classCount + I18n.t("MainFrame.s328") + mapping.methodCount
                    + I18n.t("MainFrame.s329") + mapping.fieldCount + " — " + mappingFile.getAbsolutePath());
        }
    }

    /** 代码区「查询混淆原名」：优先按当前标签的混淆类上下文查询 */
    void lookupMappingWord(String word, String rel) {
        if (word == null) return;
        if (mapping == null) {
            MappingFile mf = chooseMapping(false);
            if (mf == null) {
                statusLabel.setText(I18n.t("MainFrame.s333"));
                return;
            }
        }
        String text = mapping.describeLookup(word, obfClassFromRel(rel));
        JTextArea ta = new JTextArea(text, 16, 76);
        ta.setEditable(false);
        ta.setFont(new Font("Monospaced", Font.PLAIN, 13));
        ta.setLineWrap(false);
        ta.setCaretPosition(0);
        ta.setBackground(ThemeManager.current().editorBg);
        ta.setForeground(ModernUI.TEXT);
        ta.setCaretColor(ModernUI.ACCENT);
        ta.setSelectionColor(ThemeManager.current().editorSelect);
        JScrollPane sp = new JScrollPane(ta);
        statusLabel.setText(I18n.t("MainFrame.s334") + word);
        JOptionPane.showMessageDialog(this, sp, I18n.t("MainFrame.s335") + word,
                JOptionPane.INFORMATION_MESSAGE);
    }

    /** a/b/C.java → a.b.C；非源码标签返回 null */
    private static String obfClassFromRel(String rel) {
        if (rel == null) return null;
        if (rel.startsWith("hex:") || rel.startsWith("fail:") || rel.startsWith("welcome")) return null;
        String r = rel;
        if (r.endsWith(".java")) r = r.substring(0, r.length() - 5);
        else if (r.endsWith(".class")) r = r.substring(0, r.length() - 6);
        else return null;
        return r.replace('/', '.');
    }

    public void loadMappingAfterOpen(final File f) {
        afterProjectOrTimeout(new Runnable() {
            public void run() {
                loadMapping(f, false);
            }
        });
    }

    /** 测试用：等映射与源码标签就绪后自动查询选中词 */
    public void lookupAfterOpen(final String word) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 40000;
                while (System.currentTimeMillis() < deadline) {
                    if (project != null && mapping != null) {
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                CodeView cv = activeCode();
                                TabRec r = cv == null ? null : recs.get(cv);
                                lookupMappingWord(word, r == null ? null : r.rel);
                            }
                        });
                        return;
                    }
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "dcn-lookup");
        t.setDaemon(true);
        t.start();
    }

    /** 测试用：等 project 就绪后打开 APK 信息对话框 */
    public void openApkInfoAfterOpen(final File apk) {
        afterProjectOrTimeout(new Runnable() {
            public void run() {
                new ApkInfoDialog(MainFrame.this, apk).setVisible(true);
            }
        });
    }

    public void openRetraceAfterOpen(final String mappingPath) {
        afterProjectOrTimeout(new Runnable() {
            public void run() {
                if (mappingPath != null) loadMapping(new File(mappingPath), false);
                new RetraceDialog(MainFrame.this).setVisible(true);
            }
        });
    }

    private void afterProjectOrTimeout(final Runnable r) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 15000;
                while (System.currentTimeMillis() < deadline && project == null) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                SwingUtilities.invokeLater(r);
            }
        }, "dcn-map-after");
        t.setDaemon(true);
        t.start();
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
                    if (c instanceof JMenu && I18n.t("MainFrame.s134").equals(((JMenu) c).getText())) theme = (JMenu) c;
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

    /** 测试用：真实鼠标点击 视图→主题 的第 index 项，再截图（验证菜单切换是否生效） */
    public void clickThemeMenuForShot(final int index, final String shot, final boolean exitAfter) {
        final javax.swing.Timer t = new javax.swing.Timer(1500, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                ((javax.swing.Timer) e.getSource()).stop();
                final JMenuBar bar = getJMenuBar();
                if (bar == null || bar.getMenuCount() <= 2) return;
                final JMenu view = bar.getMenu(2);
                JMenu theme = null;
                for (Component c : view.getPopupMenu().getComponents())
                    if (c instanceof JMenu && I18n.t("MainFrame.s134").equals(((JMenu) c).getText())) theme = (JMenu) c;
                if (theme == null) return;
                java.util.List<javax.swing.MenuElement> path =
                        new java.util.ArrayList<javax.swing.MenuElement>();
                path.add(bar);
                path.add(view);
                path.add(view.getPopupMenu());
                path.add(theme);
                path.add(theme.getPopupMenu());
                javax.swing.MenuSelectionManager.defaultManager()
                        .setSelectedPath(path.toArray(new javax.swing.MenuElement[0]));
                final JMenu ftheme = theme;
                javax.swing.Timer t2 = new javax.swing.Timer(700, new ActionListener() {
                    public void actionPerformed(ActionEvent e2) {
                        ((javax.swing.Timer) e2.getSource()).stop();
                        try {
                            Component c = ftheme.getPopupMenu().getComponent(index);
                            if (c instanceof JMenuItem) ((JMenuItem) c).doClick();
                        } catch (Exception ignored) {
                        }
                        javax.swing.Timer t3 = new javax.swing.Timer(3000, new ActionListener() {
                            public void actionPerformed(ActionEvent e3) {
                                ((javax.swing.Timer) e3.getSource()).stop();
                                MainFrame f = MainFrame.current;
                                if (f != null && shot != null) {
                                    f.firstSourceShown = true;
                                    f.captureScreenshot(shot, exitAfter);
                                } else if (exitAfter) {
                                    System.exit(0);
                                }
                            }
                        });
                        t3.setRepeats(false);
                        t3.start();
                    }
                });
                t2.setRepeats(false);
                t2.start();
            }
        });
        t.setRepeats(false);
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

    /** 把窗口（可选叠加居中对话框）画到 PNG，不抓屏幕，避免遮挡/隐私问题 */
    private void saveWindowPaint(String path, java.awt.Window overlay) {
        try {
            BufferedImage img = new BufferedImage(Math.max(1, getWidth()), Math.max(1, getHeight()),
                    BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = img.createGraphics();
            getRootPane().paintAll(g);
            if (overlay != null && overlay.isShowing()) {
                java.awt.Point f = getLocationOnScreen();
                java.awt.Point d = overlay.getLocationOnScreen();
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.translate(d.x - f.x, d.y - f.y);
                ((javax.swing.RootPaneContainer) overlay).getRootPane().paintAll(g2);
                g2.dispose();
            }
            g.dispose();
            ImageIO.write(img, "png", new File(path));
        } catch (Exception ignored) {
        }
    }

    /** 测试用：打开当前文件查找替换条并预填关键字，然后截图 */
    public void findBarForShot(final String text, final String shot, final boolean exitAfter) {
        javax.swing.Timer t = new javax.swing.Timer(2500, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                ((javax.swing.Timer) e.getSource()).stop();
                CodeView cv = activeCode();
                if (cv == null) return;
                setState(java.awt.Frame.NORMAL);
                setAlwaysOnTop(true);
                toFront();
                cv.showFind(true);
                cv.prefillFind(text);
                javax.swing.Timer t2 = new javax.swing.Timer(800, new ActionListener() {
                    public void actionPerformed(ActionEvent e2) {
                        ((javax.swing.Timer) e2.getSource()).stop();
                        if (shot != null) saveWindowPaint(shot, null);
                        setAlwaysOnTop(false);
                        if (exitAfter) System.exit(0);
                    }
                });
                t2.setRepeats(false);
                t2.start();
            }
        });
        t.setRepeats(false);
        t.start();
    }

    /** 测试用：打开「新建文件」对话框并截图（对话框居中在窗口内，按窗口范围截图） */
    public void newFileDialogForShot(final String shot, final boolean exitAfter) {
        javax.swing.Timer t = new javax.swing.Timer(2000, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                ((javax.swing.Timer) e.getSource()).stop();
                setState(java.awt.Frame.NORMAL);
                setAlwaysOnTop(true);
                toFront();
                File dir = project == null ? new File(System.getProperty("user.home")) : project.unpackedDir;
                final NewFileDialog dlg = new NewFileDialog(MainFrame.this, project, dir,
                        project != null && !project.singleFile && !project.input.isDirectory(),
                        new NewFileDialog.Created() {
                            public void created(File f, String rel) {
                                onFileCreated(f, rel);
                            }
                        });
                javax.swing.Timer t2 = new javax.swing.Timer(1000, new ActionListener() {
                    public void actionPerformed(ActionEvent e2) {
                        ((javax.swing.Timer) e2.getSource()).stop();
                        dlg.toFront();
                        javax.swing.Timer t3 = new javax.swing.Timer(500, new ActionListener() {
                            public void actionPerformed(ActionEvent e3) {
                                ((javax.swing.Timer) e3.getSource()).stop();
                                if (shot != null) saveWindowPaint(shot, dlg);
                                setAlwaysOnTop(false);
                                dlg.dispose();
                                if (exitAfter) System.exit(0);
                            }
                        });
                        t3.setRepeats(false);
                        t3.start();
                    }
                });
                t2.setRepeats(false);
                t2.start();
                dlg.setVisible(true);
            }
        });
        t.setRepeats(false);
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

    /** 测试用：等 project 就绪后打开版本对比对话框 */
    public void openDiffDialogAfterOpen(final File a, final File b) {
        afterProjectOrTimeout(new Runnable() {
            public void run() {
                DiffDialog d = new DiffDialog(MainFrame.this);
                if (a != null) {
                    d.setFiles(a, b);
                    d.autoStart();
                }
                d.setVisible(true);
            }
        });
    }

    /** 测试用：等 project 就绪后打开依赖/调用图对话框 */
    public void openDepsDialogAfterOpen() {
        afterProjectOrTimeout(new Runnable() {
            public void run() {
                if (project != null) new DepsDialog(MainFrame.this, project).setVisible(true);
            }
        });
    }

    /** CLI 自动导出 Gradle 工程：等 project 就绪后执行（测试用） */
    public void exportGradleAfterOpen(final File target, final boolean exitAfter) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 60000;
                while (System.currentTimeMillis() < deadline) {
                    final Project p = project;
                    if (p != null) {
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                statusLabel.setText(I18n.t("MainFrame.s336") + target + " …");
                                progressBar.setIndeterminate(true);
                                new SwingWorker<GradleExporter.Result, Void>() {
                                    protected GradleExporter.Result doInBackground() throws Exception {
                                        return GradleExporter.export(p, target, null);
                                    }

                                    protected void done() {
                                        progressBar.setIndeterminate(false);
                                        try {
                                            GradleExporter.Result r = get();
                                            System.out.println("GRADLE_OK " + (r.android ? "android" : "java")
                                                    + " " + r.javaFiles + " -> " + target);
                                            statusLabel.setText("GRADLE_OK " + r.javaFiles + " -> " + target);
                                        } catch (Exception e) {
                                            System.out.println("GRADLE_FAIL " + e.getMessage());
                                            statusLabel.setText("GRADLE_FAIL " + e.getMessage());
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
                System.out.println("GRADLE_FAIL timeout waiting project");
                if (exitAfter) System.exit(1);
            }
        }, "dcn-gradle");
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
                                statusLabel.setText(I18n.t("MainFrame.s337") + target + " …");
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
            I18n.t("MainFrame.s338")
            + I18n.t("MainFrame.s339")
            + I18n.t("MainFrame.s340")
            + I18n.t("MainFrame.s341")
            + I18n.t("MainFrame.s342")
            + I18n.t("MainFrame.s343")
            + I18n.t("MainFrame.s344")
            + I18n.t("MainFrame.s345")
            + I18n.t("MainFrame.s346")
            + I18n.t("MainFrame.s347")
            + I18n.t("MainFrame.s348")
            + I18n.t("MainFrame.s349")
            + I18n.t("MainFrame.s350")
            + I18n.t("MainFrame.s351")
            + I18n.t("MainFrame.s352")
            + I18n.t("MainFrame.s353")
            + I18n.t("MainFrame.s354")
            + I18n.t("MainFrame.s355");

    private void showHelp() {
        String txt = null;
        File f = new File(Config.get().appDir, I18n.t("MainFrame.s356"));
        if (f.isFile()) txt = TextLoader.readText(f, 512 * 1024);
        if (txt == null || txt.isEmpty()) txt = HELP_FALLBACK;
        javax.swing.JTextArea ta = new javax.swing.JTextArea(txt);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        ta.setColumns(72);
        ta.setRows(28);
        JOptionPane.showMessageDialog(this, new JScrollPane(ta), I18n.t("MainFrame.s132"), JOptionPane.PLAIN_MESSAGE);
    }

    /** v3.7.0 wxr：后台检查更新（低风险版：只检查/只提示/只打开网页，不碰本地文件） */
    public void checkUpdateAsync(final boolean force) {
        if (!cn.wxr.decompiler.core.UpdateChecker.shouldCheck(force)) return;
        Thread t = new Thread(new Runnable() {
            public void run() {
                final cn.wxr.decompiler.core.UpdateChecker.UpdateInfo info =
                        cn.wxr.decompiler.core.UpdateChecker.fetch();
                cn.wxr.decompiler.core.UpdateChecker.markChecked();
                if (info == null) return;
                if (!cn.wxr.decompiler.core.UpdateChecker.isNewer(info.version, cn.wxr.decompiler.core.Config.VERSION)) return;
                if (!force && cn.wxr.decompiler.core.UpdateChecker.isSkipped(info.version)) return;
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        try {
                            new cn.wxr.decompiler.ui.UpdateDialog(MainFrame.this, info).setVisible(true);
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }, "claudechan-update-check");
        t.setDaemon(true);
        t.start();
    }

    private void showAbout() {
        // wxr 2026-12-04: 关于弹窗只留最基本信息（引擎状态/功能清单在设置中心与官网，塞这里会超长）
        String s = Config.APP_NAME + "  v" + Config.VERSION + "  [build " + Config.BUILD_TAG + "]\n\n"
                + I18n.t("SettingsDialog.s9") + "  " + SettingsDialog.GITHUB
                + "\n\n"
                + I18n.t("MainFrame.s661") + SettingsDialog.DEVELOPER
                + I18n.t("MainFrame.s662") + SettingsDialog.EMAIL
                + I18n.t("MainFrame.s663");
        JOptionPane.showMessageDialog(this, s, I18n.t("MainFrame.s133"), JOptionPane.INFORMATION_MESSAGE);
    }
}
