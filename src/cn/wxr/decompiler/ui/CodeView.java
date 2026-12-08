/**
 * CodeView —— 代码显示区（RSyntaxTextArea 高亮/折叠/查找）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.Style;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rtextarea.Gutter;
import org.fife.ui.rtextarea.RTextScrollPane;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.Highlighter;
import javax.swing.undo.UndoManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.util.ArrayList;
import java.util.List;

/**
 * 代码显示区（v2.9.4 起 RSyntaxTextArea 内核）
 * 功能：多语言语法高亮（40+ 语言）、代码折叠、括号匹配、行号、极光主题分词配色、
 *       Ctrl 滚轮缩放、自动换行、行列回调、当前文件查找替换条、撤销/重做/脏标记、
 *       外部编辑器右键联动。对外接口与旧版完全一致（MainFrame 无感知替换）。
 * 作者：wxr
 * 日期：2026-12-03
 */
final class CodeView extends JPanel {
    private static final int HL_LIMIT = 600000;

    public interface PosListener {
        void onPos(int line, int col);
    }

    /** 选中单词后的动作（查找引用等） */
    public interface WordAction {
        void onWord(String word);
    }

    /** 代码导航动作（v3.7.0 wxr）：kind 0=跳转定义 1=调用者 2=继承层级 */
    public interface NavAction {
        void navigate(String word, int kind);
    }

    /** 当前文件动作：打开所在位置 / 复制路径 */
    public interface FileAction {
        void openLocation();

        void copyPath();
    }

    /** 外部编辑器动作（v2.9.4）：传当前光标行（1 起），MainFrame 负责拼文件路径启动 */
    public interface ExternalAction {
        void openExternal(int line);
    }

    /** 编辑器主体：RSyntaxTextArea（自带分词高亮/折叠），字段名保留 pane 供测试反射取用 */
    private final RSyntaxTextArea pane = new RSyntaxTextArea();
    /** 滚动容器：RTextScrollPane 自带行号槽与折叠图标（替代旧版手绘 Gutter） */
    private final RTextScrollPane scroll = new RTextScrollPane(pane);

    private boolean dark;
    private boolean wrap;
    private int fontSize = 15;
    private Font font;
    private String currentText = "";
    private Syntax.Mode currentMode = Syntax.Mode.PLAIN;
    private PosListener posListener;
    private WordAction wordAction;
    private WordAction mappingAction;
    private NavAction navAction;
    private FileAction fileAction;
    private ExternalAction externalAction;

    // 编辑状态：可编辑标签支持撤销/重做，document 变动通知外部（标题加 *）
    private final UndoManager undo = new UndoManager();
    private boolean editable;
    private boolean dirty;
    private boolean suppressDirty;
    private Runnable dirtyListener;

    // 当前文件查找/替换条
    private final JPanel findBar = new JPanel(new BorderLayout(0, 2));
    private final JPanel replaceRow = new JPanel(new BorderLayout(6, 0));
    private final JTextField findField = new JTextField();
    private final JTextField replaceField = new JTextField();
    private final JCheckBox caseBox = new JCheckBox("Aa");
    private final JLabel findInfo = new JLabel(" ");
    private boolean replaceMode;

    // 查找结果高亮：全部命中淡色标出，当前命中用选区显示
    private static final int FIND_HL_MAX = 2000;
    private final java.util.List<Object> findMarks = new ArrayList<Object>();
    private final Timer findHlTimer = new Timer(220, new ActionListener() {
        public void actionPerformed(ActionEvent e) {
            refreshFindHighlights();
        }
    });

    CodeView() {
        super(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder());
        setFontMono(15);
        pane.setEditable(false);
        pane.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_NONE);
        pane.setCodeFoldingEnabled(true);
        pane.setAntiAliasingEnabled(true);
        pane.setAnimateBracketMatching(false);
        pane.setBracketMatchingEnabled(true);
        pane.setMarkOccurrences(false);
        pane.setMargin(new Insets(4, 8, 4, 8));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getHorizontalScrollBar().setUnitIncrement(36);
        scroll.setFoldIndicatorEnabled(true);
        add(scroll, BorderLayout.CENTER);
        pane.getDocument().addUndoableEditListener(undo);
        pane.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                onDocumentEdit();
            }

            public void removeUpdate(DocumentEvent e) {
                onDocumentEdit();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        pane.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "hideFind");
        pane.getActionMap().put("hideFind", new javax.swing.AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                hideFind();
            }
        });
        buildFindBar();
        add(findBar, BorderLayout.NORTH);
        pane.addCaretListener(new javax.swing.event.CaretListener() {
            public void caretUpdate(javax.swing.event.CaretEvent e) {
                firePos();
            }
        });
        /**
         * 滚轮处理（wxr 2026-12-04 v3.4.1 修复滚动失效大 bug）：
         * 实测真实滚轮事件以最深组件 pane 为源时不会冒泡到 scrollpane 的 WheelHandler，
         * 导致代码区滚动条无反应；这里非 Ctrl 情况显式驱动滚动条（Shift=横向），
         * Ctrl+滚轮保留字号缩放。
         */
        pane.addMouseWheelListener(new MouseWheelListener() {
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (e.isControlDown()) {
                    setFontMono(fontSize - e.getWheelRotation());
                    e.consume();
                    return;
                }
                if (e.getScrollType() == MouseWheelEvent.WHEEL_UNIT_SCROLL) {
                    javax.swing.JScrollBar bar = e.isShiftDown()
                            ? scroll.getHorizontalScrollBar() : scroll.getVerticalScrollBar();
                    int delta = e.getUnitsToScroll() * bar.getUnitIncrement();
                    if (delta != 0) bar.setValue(bar.getValue() + delta);
                    e.consume();
                }
            }
        });
        setupPopup();
        setDark(false);
    }

    private void setupPopup() {
        final JPopupMenu pop = new JPopupMenu();
        JMenuItem miCopy = new JMenuItem(I18n.t("MainFrame.s100"));
        miCopy.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                pane.copy();
            }
        });
        JMenuItem miSelAll = new JMenuItem(I18n.t("MainFrame.s101"));
        miSelAll.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                pane.selectAll();
            }
        });
        final JMenuItem miRef = new JMenuItem(I18n.t("CodeView.s370"));
        miRef.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                String w = selectedWord();
                if (w != null && wordAction != null) wordAction.onWord(w);
            }
        });
        final JMenuItem miMap = new JMenuItem(I18n.t("CodeView.s371"));
        miMap.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                String w = selectedWord();
                if (w != null && mappingAction != null) mappingAction.onWord(w);
            }
        });
        final JMenuItem miLoc = new JMenuItem(I18n.t("MainFrame.s302"));
        miLoc.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (fileAction != null) fileAction.openLocation();
            }
        });
        final JMenuItem miPath = new JMenuItem(I18n.t("MainFrame.s303"));
        miPath.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (fileAction != null) fileAction.copyPath();
            }
        });
        final JMenuItem miExt = new JMenuItem(I18n.t("CodeView.s372"));
        miExt.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (externalAction != null) externalAction.openExternal(caretLine());
            }
        });
        pop.add(miCopy);
        pop.add(miSelAll);
        pop.addSeparator();
        pop.add(miRef);
        pop.add(miMap);
        pop.addSeparator();
        final JMenuItem miGoto = new JMenuItem(I18n.t("CodeView.s391"));
        miGoto.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(0); }
        });
        final JMenuItem miCallers = new JMenuItem(I18n.t("CodeView.s392"));
        miCallers.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(1); }
        });
        final JMenuItem miHierarchy = new JMenuItem(I18n.t("CodeView.s393"));
        miHierarchy.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(2); }
        });
        pop.add(miGoto);
        pop.add(miCallers);
        pop.add(miHierarchy);
        pop.addSeparator();
        pop.add(miLoc);
        pop.add(miPath);
        pop.add(miExt);
        ModernMenuUI.applyPopup(pop);
        pane.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                // v3.7.0 wxr：Ctrl+左键点击方法名直接跳转定义
                if (navAction != null && e.isControlDown() && !e.isPopupTrigger()
                        && e.getButton() == MouseEvent.BUTTON1) {
                    try {
                        int off = pane.viewToModel(e.getPoint());
                        if (off >= 0) {
                            String text = pane.getText();
                            int a = off, b = off;
                            if (a < text.length() && isIdent(text.charAt(a))) {
                                while (a > 0 && isIdent(text.charAt(a - 1))) a--;
                                while (b < text.length() && isIdent(text.charAt(b))) b++;
                                String w = text.substring(a, b);
                                if (!w.isEmpty()) navAction.navigate(w, 0);
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }

            public void mouseReleased(MouseEvent e) {
                maybeShow(e);
            }

            private void maybeShow(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                String w = selectedWord();
                miRef.setEnabled(wordAction != null && w != null);
                miRef.setText(w == null ? I18n.t("CodeView.s373") : I18n.t("MainFrame.s295") + w + "」");
                miMap.setEnabled(mappingAction != null && w != null);
                miMap.setText(w == null ? I18n.t("CodeView.s374") : I18n.t("CodeView.s375") + w + "」");
                miGoto.setEnabled(navAction != null && w != null);
                miCallers.setEnabled(navAction != null && w != null);
                miHierarchy.setEnabled(navAction != null && w != null);
                miLoc.setEnabled(fileAction != null);
                miPath.setEnabled(fileAction != null);
                miExt.setEnabled(externalAction != null);
                pop.show(pane, e.getX(), e.getY());
            }
        });
    }

    void setFileAction(FileAction a) {
        fileAction = a;
    }

    void setWordAction(WordAction a) {
        wordAction = a;
    }

    void setMappingAction(WordAction a) {
        mappingAction = a;
    }

    /** 注册代码导航动作（v3.7.0）：Ctrl+点击跳定义 / 右键调用者与继承 */
    void setNavAction(NavAction a) {
        navAction = a;
    }

    /** 注册外部编辑器动作（v2.9.4）：MainFrame 传入当前文件路径，右键菜单直接启动 */
    void setExternalAction(ExternalAction a) {
        externalAction = a;
    }

    /** 触发导航动作（v3.7.0 wxr） */
    private void fireNav(int kind) {
        String w = selectedWord();
        if (w != null && navAction != null) navAction.navigate(w, kind);
    }

    /** 取选中文本；没有选区则取光标附近的标识符（字母数字 _$） */
    private String selectedWord() {
        String sel = pane.getSelectedText();
        if (sel != null) {
            sel = sel.trim();
            if (sel.matches("[A-Za-z0-9_$]+")) return sel;
            String[] parts = sel.split("[^A-Za-z0-9_$]+");
            for (String p : parts)
                if (p.length() > 0) return p;
        }
        try {
            String text = pane.getText();
            int dot = Math.min(pane.getCaretPosition(), text.length());
            if (dot > 0 && dot < text.length()) {
                int a = dot, b = dot;
                while (a > 0 && isIdent(text.charAt(a - 1))) a--;
                while (b < text.length() && isIdent(text.charAt(b))) b++;
                if (b > a) return text.substring(a, b);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean isIdent(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    private void setFontMono(int size) {
        fontSize = Math.max(11, Math.min(30, size));
        // Java 8 没有字体回退：Consolas 缺中文会变方框，改用新宋体（等宽且含中文）
        String family = javaMajor() >= 9 ? "Consolas" : "NSimSun";
        font = new Font(family, Font.PLAIN, fontSize);
        pane.setFont(font);
        Gutter g = scroll.getGutter();
        if (g != null) g.setLineNumberFont(font);
    }

    private static int javaMajor() {
        try {
            String v = System.getProperty("java.version", "8");
            if (v.startsWith("1.")) v = v.substring(2);
            int i = 0;
            while (i < v.length() && Character.isDigit(v.charAt(i))) i++;
            return i == 0 ? 8 : Integer.parseInt(v.substring(0, i));
        } catch (Exception e) {
            return 8;
        }
    }

    int fontSize() {
        return fontSize;
    }

    /** 外部应用字号（设置中心 v3.4.1 wxr）：立即刷新正文与行号槽字体 */
    void applyFontSize(int size) {
        setFontMono(size);
        pane.revalidate();
        pane.repaint();
    }

    void setPosListener(PosListener l) {
        posListener = l;
    }

    private void firePos() {
        if (posListener == null) return;
        try {
            Document d = pane.getDocument();
            int dot = pane.getCaretPosition();
            Element root = d.getDefaultRootElement();
            int line = root.getElementIndex(dot) + 1;
            int col = dot - root.getElement(line - 1).getStartOffset() + 1;
            posListener.onPos(line, col);
        } catch (Exception ignored) {
        }
    }

    boolean isDark() {
        return dark;
    }

    void setDark(boolean d) {
        dark = d;
        applyTheme();
        render();
        if (findBar.isVisible()) refreshFindHighlights();
    }

    /**
     * 极光主题映射到 RSyntaxTextArea（v2.9.4）。
     * 昼/夜两套分词配色：关键字蓝、类型紫、字符串琥珀、数字粉、函数青、注释灰；
     * 同时刷新行号槽底色/行号色、折叠图标背景、匹配括号色与当前行高亮。
     */
    private void applyTheme() {
        ThemeManager.Palette p = ThemeManager.current();
        Color text = p.text, muted = p.muted, accent = p.accent, accentSoft = p.accentSoft;
        pane.setBackground(p.editorBg);
        pane.setForeground(text);
        pane.setCaretColor(accent);
        pane.setSelectionColor(p.editorSelect);
        pane.setSelectedTextColor(ThemeManager.luminance(p.editorSelect) > 0.45 ? Color.BLACK : Color.WHITE);
        pane.setCurrentLineHighlightColor(mix(p.editorBg, accent, dark ? 40 : 22));
        pane.setMatchedBracketBGColor(mix(p.editorBg, accent, dark ? 90 : 55));
        pane.setMatchedBracketBorderColor(mix(p.editorBg, accent, dark ? 200 : 150));
        findBar.setBackground(ModernUI.SURFACE);

        SyntaxScheme s = pane.getSyntaxScheme();
        Color comment = muted, kw, type, str, num, fn, ann;
        // v3.5.1 wxr 2026-12-04：错误 token 红色（ERROR_* 分词），html/xml 标签缺色修复配套
        Color err = dark ? new Color(0xE0, 0x6C, 0x75) : new Color(0xC4, 0x1D, 0x15);
        if (dark) {
            kw = mix(p.editorBg, new Color(0x85B7EB), 235); // 蓝
            type = mix(p.editorBg, new Color(0xAFA9EC), 235); // 紫
            str = mix(p.editorBg, new Color(0xFAC775), 235); // 琥珀
            num = mix(p.editorBg, new Color(0xED93B1), 235); // 粉
            fn = mix(p.editorBg, new Color(0x5DCAA5), 235); // 青
            ann = mix(p.editorBg, new Color(0xF0997B), 235); // 珊瑚
        } else {
            kw = new Color(0x185FA5);
            type = new Color(0x534AB7);
            str = new Color(0x854F0B);
            num = new Color(0xD4537E);
            fn = new Color(0x0F6E56);
            ann = new Color(0x993C1D);
        }
        // 逐 Token 类型上色：未知类型回落正文色，注释类统一灰色
        for (int i = 0; i < s.getStyleCount(); i++) {
            Style st = s.getStyle(i);
            if (st == null) continue;
            st.foreground = text;
            st.background = null;
            switch (i) {
                case Token.RESERVED_WORD:
                case Token.RESERVED_WORD_2:
                case Token.LITERAL_BOOLEAN:
                    st.foreground = kw;
                    break;
                case Token.DATA_TYPE:
                case Token.VARIABLE:
                    st.foreground = type;
                    break;
                case Token.FUNCTION:
                    st.foreground = fn;
                    break;
                case Token.LITERAL_NUMBER_DECIMAL_INT:
                case Token.LITERAL_NUMBER_FLOAT:
                case Token.LITERAL_NUMBER_HEXADECIMAL:
                    st.foreground = num;
                    break;
                case Token.LITERAL_STRING_DOUBLE_QUOTE:
                case Token.LITERAL_CHAR:
                case Token.LITERAL_BACKQUOTE:
                    st.foreground = str;
                    break;
                case Token.ANNOTATION:
                    st.foreground = ann;
                    break;
                // v3.5.1 wxr 2026-12-04：补齐 HTML/XML/MD 的 MARKUP_* 与其他基础 token 分色。
                // 此前 MARKUP 系列全部落 default 正文色，导致 html/xml 页签整页黑、标签无高亮。
                case Token.MARKUP_TAG_DELIMITER: // < > </> 定界
                    st.foreground = kw;
                    break;
                case Token.MARKUP_TAG_NAME: // div/span 等标签名
                    st.foreground = type;
                    break;
                case Token.MARKUP_TAG_ATTRIBUTE: // class/id 等属性名
                    st.foreground = fn;
                    break;
                case Token.MARKUP_TAG_ATTRIBUTE_VALUE: // "xxx" 属性值
                case Token.MARKUP_CDATA:
                case Token.REGEX:
                    st.foreground = str;
                    break;
                case Token.MARKUP_COMMENT:
                    st.foreground = comment;
                    break;
                case Token.MARKUP_DTD: // <!DOCTYPE ...>
                case Token.MARKUP_PROCESSING_INSTRUCTION: // <?xml ... ?>
                case Token.MARKUP_CDATA_DELIMITER:
                case Token.PREPROCESSOR: // C 系 #include/#define
                    st.foreground = ann;
                    break;
                case Token.MARKUP_ENTITY_REFERENCE: // &nbsp; 等实体
                    st.foreground = num;
                    break;
                case Token.SEPARATOR: // 括号等分隔符
                    st.foreground = kw;
                    break;
                case Token.ERROR_IDENTIFIER:
                case Token.ERROR_NUMBER_FORMAT:
                case Token.ERROR_STRING_DOUBLE:
                case Token.ERROR_CHAR:
                    st.foreground = err;
                    break;
                default:
                    if (isCommentToken(i)) st.foreground = comment;
                    break;
            }
        }
        Gutter g = scroll.getGutter();
        if (g != null) {
            g.setBackground(ModernUI.SURFACE);
            g.setLineNumberColor(muted);
            g.setCurrentLineNumberColor(accent);
            g.setBorderColor(ModernUI.BORDER);
            g.setActiveLineRangeColor(accent);
            g.setFoldBackground(accentSoft);
        }
    }

    /** 判定是否注释类 Token（分词配色用）；v3.5.1 补 MARKUP_COMMENT 并去掉重复 COMMENT_EOL */
    private static boolean isCommentToken(int i) {
        return i == Token.COMMENT_EOL || i == Token.COMMENT_MULTILINE
                || i == Token.COMMENT_DOCUMENTATION || i == Token.COMMENT_KEYWORD
                || i == Token.COMMENT_MARKUP || i == Token.MARKUP_COMMENT;
    }

    /** 混色工具：base 向 tint 按 alpha(0~255) 过渡，用于从主色派生高亮底色 */
    private static Color mix(Color base, Color tint, int alpha) {
        return new Color(
                base.getRed() + (tint.getRed() - base.getRed()) * alpha / 255,
                base.getGreen() + (tint.getGreen() - base.getGreen()) * alpha / 255,
                base.getBlue() + (tint.getBlue() - base.getBlue()) * alpha / 255);
    }

    void setWrap(boolean w) {
        wrap = w;
        pane.setLineWrap(w);
        pane.setWrapStyleWord(w);
    }

    boolean isWrap() {
        return wrap;
    }

    // ---------- 编辑 / 撤销 / 脏标记 ----------

    void setEditable(boolean e) {
        editable = e;
        pane.setEditable(e);
        pane.setCursor(Cursor.getPredefinedCursor(e ? Cursor.TEXT_CURSOR : Cursor.DEFAULT_CURSOR));
        if (!e) hideFind();
    }

    boolean isEditable() {
        return editable;
    }

    boolean isDirty() {
        return dirty;
    }

    void setDirtyListener(Runnable l) {
        dirtyListener = l;
    }

    void markClean() {
        dirty = false;
        fireDirty();
    }

    private void onDocumentEdit() {
        if (suppressDirty || !editable) return;
        clearFindHighlights();
        if (findBar.isVisible()) findHlTimer.restart();
        if (!dirty) {
            dirty = true;
            fireDirty();
        }
    }

    private void fireDirty() {
        if (dirtyListener != null) dirtyListener.run();
    }

    void undoEdit() {
        if (undo.canUndo()) {
            try {
                undo.undo();
            } catch (Exception ignored) {
            }
        }
    }

    void redoEdit() {
        if (undo.canRedo()) {
            try {
                undo.redo();
            } catch (Exception ignored) {
            }
        }
    }

    boolean canUndo() {
        return undo.canUndo();
    }

    boolean canRedo() {
        return undo.canRedo();
    }

    // ---------- 当前文件查找 / 替换 ----------

    private void buildFindBar() {
        findBar.setOpaque(true);
        findBar.setVisible(false);
        findBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ModernUI.BORDER),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));

        JPanel row1 = new JPanel(new BorderLayout(6, 0));
        row1.setOpaque(false);
        JPanel findLeft = new JPanel(new BorderLayout(4, 0));
        findLeft.setOpaque(false);
        findLeft.add(new JLabel(I18n.t("CodeView.s376")), BorderLayout.WEST);
        findField.setPreferredSize(new Dimension(220, 24));
        findField.setToolTipText(I18n.t("CodeView.s377"));
        findLeft.add(findField, BorderLayout.CENTER);
        row1.add(findLeft, BorderLayout.CENTER);
        JPanel row1Btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        row1Btns.setOpaque(false);
        JButton prev = smallButton(I18n.t("CodeView.s378"));
        JButton next = smallButton(I18n.t("CodeView.s379"));
        JButton close = smallButton("×");
        close.setToolTipText(I18n.t("CodeView.s380"));
        caseBox.setOpaque(false);
        caseBox.setToolTipText(I18n.t("CodeView.s381"));
        row1Btns.add(prev);
        row1Btns.add(next);
        row1Btns.add(caseBox);
        row1Btns.add(close);
        row1Btns.add(findInfo);
        row1.add(row1Btns, BorderLayout.EAST);

        replaceRow.setOpaque(false);
        JPanel repLeft = new JPanel(new BorderLayout(4, 0));
        repLeft.setOpaque(false);
        repLeft.add(new JLabel(I18n.t("CodeView.s382")), BorderLayout.WEST);
        replaceField.setPreferredSize(new Dimension(220, 24));
        repLeft.add(replaceField, BorderLayout.CENTER);
        replaceRow.add(repLeft, BorderLayout.CENTER);
        JPanel repBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        repBtns.setOpaque(false);
        JButton rep = smallButton(I18n.t("CodeView.s383"));
        JButton repAll = smallButton(I18n.t("CodeView.s384"));
        repBtns.add(rep);
        repBtns.add(repAll);
        replaceRow.add(repBtns, BorderLayout.EAST);
        replaceRow.setVisible(false);

        JPanel rows = new JPanel(new BorderLayout(0, 2));
        rows.setOpaque(false);
        rows.add(row1, BorderLayout.NORTH);
        rows.add(replaceRow, BorderLayout.CENTER);
        findBar.add(rows, BorderLayout.CENTER);

        findField.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if ((e.getModifiers() & ActionEvent.SHIFT_MASK) != 0) findPrev();
                else findNext();
            }
        });
        replaceField.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                replaceCurrent();
            }
        });
        next.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                findNext();
            }
        });
        prev.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                findPrev();
            }
        });
        close.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                hideFind();
            }
        });
        rep.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                replaceCurrent();
            }
        });
        repAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                replaceAll();
            }
        });
        findField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "hideFind");
        findField.getActionMap().put("hideFind", new javax.swing.AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                hideFind();
            }
        });
        findHlTimer.setRepeats(false);
        findField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                findHlTimer.restart();
            }

            public void removeUpdate(DocumentEvent e) {
                findHlTimer.restart();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        caseBox.addItemListener(new java.awt.event.ItemListener() {
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                findHlTimer.restart();
            }
        });
    }

    /** 查找关键字/大小写变化后刷新全部命中高亮（防抖 220ms） */
    private void refreshFindHighlights() {
        clearFindHighlights();
        if (!findBar.isVisible()) return;
        String needle = findField.getText();
        if (needle.isEmpty()) {
            findInfo.setText(" ");
            return;
        }
        int total = highlightAll(needle, caseBox.isSelected(), -1, -1);
        findInfo.setText(total == 0 ? I18n.t("CodeView.s385")
                : I18n.t("CodeView.s386") + (total > FIND_HL_MAX ? FIND_HL_MAX + "+" : String.valueOf(total)) + I18n.t("CodeView.s387"));
    }

    /** 标出全部命中；skipA/skipB 为不标出的区间（当前选区），无则传 -1 */
    private int highlightAll(String needle, boolean cs, int skipA, int skipB) {
        clearFindHighlights();
        if (needle == null || needle.isEmpty()) return 0;
        String hay = getPlainText();
        int i = 0, hits = 0;
        while (true) {
            int idx = indexOf(hay, needle, i, true, cs);
            if (idx < 0) break;
            hits++;
            boolean skip = skipA >= 0 && idx == skipA && idx + needle.length() == skipB;
            if (!skip && hits <= FIND_HL_MAX) {
                try {
                    findMarks.add(pane.getHighlighter()
                            .addHighlight(idx, idx + needle.length(), findPainter()));
                } catch (Exception ignored) {
                }
            }
            i = idx + Math.max(1, needle.length());
        }
        return hits;
    }

    private Highlighter.HighlightPainter findPainter() {
        Color accent = ThemeManager.current().accent;
        return new DefaultHighlighter.DefaultHighlightPainter(
                new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), dark ? 110 : 70));
    }

    private void clearFindHighlights() {
        if (findMarks.isEmpty()) return;
        Highlighter h = pane.getHighlighter();
        for (Object tag : findMarks) h.removeHighlight(tag);
        findMarks.clear();
    }

    private static JButton smallButton(String text) {
        JButton b = new JButton(text);
        b.setMargin(new Insets(2, 8, 2, 8));
        b.setFocusable(false);
        return b;
    }

    void showFind(boolean withReplace) {
        if (!editable) return;
        replaceMode = withReplace;
        replaceRow.setVisible(withReplace);
        String sel = pane.getSelectedText();
        if (sel != null && sel.length() > 0 && sel.length() < 200 && sel.indexOf('\n') < 0)
            findField.setText(sel);
        findInfo.setText(" ");
        findBar.setVisible(true);
        revalidate();
        repaint();
        refreshFindHighlights();
        findField.requestFocusInWindow();
        findField.selectAll();
    }

    /** 预填查找关键字（截图/测试用） */
    void prefillFind(String text) {
        findField.setText(text == null ? "" : text);
        findField.selectAll();
    }

    /** 预填替换内容（截图/测试用） */
    void prefillReplace(String text) {
        replaceField.setText(text == null ? "" : text);
    }

    void hideFind() {
        if (!findBar.isVisible()) return;
        findHlTimer.stop();
        clearFindHighlights();
        findBar.setVisible(false);
        revalidate();
        repaint();
        pane.requestFocusInWindow();
    }

    /** Ctrl+F / F3：已有查找内容则直接找下一个，否则打开查找条 */
    void findNextOrShow() {
        if (findBar.isVisible() && !findField.getText().isEmpty()) findNext();
        else showFind(replaceMode);
    }

    void findNext() {
        findFrom(true);
    }

    void findPrev() {
        findFrom(false);
    }

    private void findFrom(boolean forward) {
        if (!editable) return;
        if (!findBar.isVisible()) {
            showFind(replaceMode);
            return;
        }
        String needle = findField.getText();
        if (needle.isEmpty()) {
            findInfo.setText(I18n.t("CodeView.s388"));
            findField.requestFocusInWindow();
            return;
        }
        boolean cs = caseBox.isSelected();
        String hay = getPlainText();
        int from;
        int ss = pane.getSelectionStart(), se = pane.getSelectionEnd();
        if (forward) from = se > ss ? se : pane.getCaretPosition();
        else from = ss < se ? ss - 1 : pane.getCaretPosition() - 1;
        if (forward && from > hay.length()) from = 0;
        if (!forward && from > hay.length()) from = hay.length();
        int idx = indexOf(hay, needle, from, forward, cs);
        if (idx < 0) idx = indexOf(hay, needle, forward ? 0 : hay.length(), forward, cs); // 回绕
        if (idx < 0) {
            clearFindHighlights();
            findInfo.setText(I18n.t("CodeView.s385"));
            return;
        }
        selectRange(idx, idx + needle.length());
        int total = highlightAll(needle, cs, idx, idx + needle.length());
        findInfo.setText(total > FIND_HL_MAX ? I18n.t("CodeView.s386") + FIND_HL_MAX + I18n.t("CodeView.s389") : I18n.t("CodeView.s386") + total + I18n.t("CodeView.s387"));
    }

    private static int indexOf(String hay, String needle, int from, boolean forward, boolean caseSensitive) {
        int max = hay.length() - needle.length();
        if (max < 0) return -1;
        if (forward) {
            for (int i = Math.max(0, from); i <= max; i++)
                if (matchAt(hay, needle, i, caseSensitive)) return i;
        } else {
            for (int i = Math.min(Math.max(0, from), max); i >= 0; i--)
                if (matchAt(hay, needle, i, caseSensitive)) return i;
        }
        return -1;
    }

    private static boolean matchAt(String hay, String needle, int at, boolean cs) {
        return cs ? hay.startsWith(needle, at) : hay.regionMatches(true, at, needle, 0, needle.length());
    }

    private void selectRange(int a, int b) {
        try {
            pane.setCaretPosition(Math.max(0, a));
            pane.moveCaretPosition(Math.min(b, pane.getDocument().getLength()));
            Rectangle r = pane.modelToView(a);
            if (r != null) {
                int lineH = pane.getFontMetrics(font).getHeight();
                scroll.getVerticalScrollBar().setValue(Math.max(0, r.y - lineH * 3));
            }
            pane.requestFocusInWindow();
        } catch (Exception ignored) {
        }
    }

    void replaceCurrent() {
        if (!editable) return;
        String needle = findField.getText();
        if (needle.isEmpty()) {
            findInfo.setText(I18n.t("CodeView.s388"));
            return;
        }
        String sel = pane.getSelectedText();
        boolean hit = sel != null && (caseBox.isSelected() ? sel.equals(needle) : sel.equalsIgnoreCase(needle));
        if (hit) {
            try {
                Document d = pane.getDocument();
                int s = pane.getSelectionStart();
                d.remove(s, sel.length());
                d.insertString(s, replaceField.getText(), null);
            } catch (Exception ignored) {
            }
        }
        findNext();
    }

    void replaceAll() {
        if (!editable) return;
        String needle = findField.getText();
        if (needle.isEmpty()) {
            findInfo.setText(I18n.t("CodeView.s388"));
            return;
        }
        boolean cs = caseBox.isSelected();
        String repl = replaceField.getText();
        String hay = getPlainText();
        List<Integer> hits = new ArrayList<Integer>();
        int i = 0;
        while (true) {
            int idx = indexOf(hay, needle, i, true, cs);
            if (idx < 0) break;
            hits.add(idx);
            i = idx + needle.length();
        }
        if (hits.isEmpty()) {
            findInfo.setText(I18n.t("CodeView.s385"));
            return;
        }
        try {
            Document d = pane.getDocument();
            for (int k = hits.size() - 1; k >= 0; k--) {
                int s = hits.get(k);
                d.remove(s, needle.length());
                d.insertString(s, repl, null);
            }
        } catch (Exception ignored) {
        }
        findHlTimer.stop();
        highlightAll(needle, cs, -1, -1);
        findInfo.setText(I18n.t("CodeView.s390") + hits.size() + I18n.t("CodeView.s387"));
    }

    // ================= v3.1.0 对外辅助：查找替换大对话框 / 打印 / 标记（wxr） =================

    /** 编辑组件暴露（打印 getPrintable、查找对话框直接操作 Document；只读用途） */
    public javax.swing.text.JTextComponent textComponent() {
        return pane;
    }

    /** 当前纯文本（查找对话框同步扫描当前文件用，毫秒级） */
    public String currentText() {
        return getPlainText();
    }

    /** 当前文档是否可编辑（替换前判断） */
    public boolean docEditable() {
        return editable;
    }

    /** 定位并滚动到指定区间（查找结果跳转） */
    public void reveal(int start, int end) {
        selectRange(start, end);
    }

    /** 跳到指定行（1-based，文件查找结果跳转用；行号越界按最后一行处理） */
    public void revealLine(int line) {
        try {
            Element root = pane.getDocument().getDefaultRootElement();
            int idx = Math.max(0, Math.min(line - 1, root.getElementCount() - 1));
            Element el = root.getElement(idx);
            if (el == null) return;
            selectRange(el.getStartOffset(), Math.max(el.getStartOffset(), el.getEndOffset() - 1));
        } catch (Exception ignored) {
        }
    }

    /** 小红旗图标（标记用，8x8 圆点，按主题色绘制） */
    private javax.swing.Icon markIcon() {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(10, 10,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(new java.awt.Color(0xE0, 0x4F, 0x4F));
        g2.fillOval(1, 1, 8, 8);
        g2.setColor(new java.awt.Color(0x8F, 0x2B, 0x2B));
        g2.drawOval(1, 1, 7, 7);
        g2.dispose();
        return new javax.swing.ImageIcon(img);
    }

    /**
     * 标记指定行（1-based；查找对话框「标记」页签）。
     * 基于 RSTA Gutter 书签图标：先清旧标记，再逐行 toggle（清空后 toggle 恒为新增）。
     */
    public void setLineMarks(java.util.List<Integer> lines) {
        clearLineMarks();
        if (lines == null || lines.isEmpty()) return;
        try {
            Gutter g = scroll.getGutter();
            if (g == null) return;
            g.setBookmarkingEnabled(true);
            g.setBookmarkIcon(markIcon());
            g.setIconRowHeaderEnabled(true);
            Document d = pane.getDocument();
            Element root = d.getDefaultRootElement();
            java.util.Set<Integer> done = new java.util.HashSet<Integer>();
            for (Integer ln0 : lines) {
                if (ln0 == null) continue;
                int ln = ln0.intValue();
                if (ln < 1 || ln > root.getElementCount() || !done.add(ln)) continue;
                g.toggleBookmark(ln - 1);
            }
        } catch (Exception ignored) {
        }
    }

    /** 清除全部行标记 */
    public void clearLineMarks() {
        try {
            Gutter g = scroll.getGutter();
            if (g != null) g.removeAllTrackingIcons();
        } catch (Exception ignored) {
        }
    }

    /** 取当前标记行号列表（1-based） */
    public java.util.List<Integer> markedLines() {
        java.util.List<Integer> out = new java.util.ArrayList<Integer>();
        try {
            Gutter g = scroll.getGutter();
            if (g == null) return out;
            org.fife.ui.rtextarea.GutterIconInfo[] infos = g.getBookmarks();
            Document d = pane.getDocument();
            Element root = d.getDefaultRootElement();
            for (org.fife.ui.rtextarea.GutterIconInfo info : infos) {
                int ln = root.getElementIndex(info.getMarkedOffset()) + 1;
                if (ln >= 1) out.add(ln);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    void showText(String text, Syntax.Mode mode) {
        clearFindHighlights();
        currentText = text == null ? "" : text;
        currentMode = mode == null ? Syntax.Mode.PLAIN : mode;
        // v3.4.1 wxr：扩展名判不出（PLAIN）时按内容特征兜底识别，覆盖无扩展名/生僻扩展名文件
        if (currentMode == Syntax.Mode.PLAIN && currentText.length() <= HL_LIMIT) {
            Syntax.Mode sniffed = Syntax.sniff(currentText);
            if (sniffed != Syntax.Mode.PLAIN) currentMode = sniffed;
        }
        suppressDirty = true;
        try {
            render();
        } finally {
            suppressDirty = false;
        }
        undo.discardAllEdits();
        dirty = false;
        fireDirty();
        scroll.getHorizontalScrollBar().setValue(0);
        scroll.getVerticalScrollBar().setValue(0);
        pane.setCaretPosition(0);
        firePos();
    }

    Syntax.Mode mode() {
        return currentMode;
    }

    private void render() {
        pane.setSyntaxEditingStyle(styleOf(currentMode, currentText.length()));
        pane.setText(currentText);
        pane.setCaretPosition(0);
    }

    /** Syntax.Mode → RSyntaxTextArea 分词器映射；超大文件退回纯文本，避免全量分词卡顿 */
    private static String styleOf(Syntax.Mode m, int len) {
        if (len > HL_LIMIT) return SyntaxConstants.SYNTAX_STYLE_NONE;
        switch (m) {
            case JAVA: return SyntaxConstants.SYNTAX_STYLE_JAVA;
            case JSP: return SyntaxConstants.SYNTAX_STYLE_JSP;
            case HTML: return SyntaxConstants.SYNTAX_STYLE_HTML;
            case XML: return SyntaxConstants.SYNTAX_STYLE_XML;
            case DTD: return SyntaxConstants.SYNTAX_STYLE_DTD;
            case MXML: return SyntaxConstants.SYNTAX_STYLE_MXML;
            case HANDLEBARS: return SyntaxConstants.SYNTAX_STYLE_HANDLEBARS;
            case BBCODE: return SyntaxConstants.SYNTAX_STYLE_BBCODE;
            case JSON: return SyntaxConstants.SYNTAX_STYLE_JSON;
            case JSONC: return SyntaxConstants.SYNTAX_STYLE_JSON_WITH_COMMENTS;
            case PROP: return SyntaxConstants.SYNTAX_STYLE_PROPERTIES_FILE;
            case INI: return SyntaxConstants.SYNTAX_STYLE_INI;
            case HOSTS: return SyntaxConstants.SYNTAX_STYLE_HOSTS;
            case HTACCESS: return SyntaxConstants.SYNTAX_STYLE_HTACCESS;
            case YAML: return SyntaxConstants.SYNTAX_STYLE_YAML;
            case SQL: return SyntaxConstants.SYNTAX_STYLE_SQL;
            case CSV: return SyntaxConstants.SYNTAX_STYLE_CSV;
            case CLIKE: return SyntaxConstants.SYNTAX_STYLE_CPLUSPLUS;
            case C: return SyntaxConstants.SYNTAX_STYLE_C;
            case CPP: return SyntaxConstants.SYNTAX_STYLE_CPLUSPLUS;
            case CSHARP: return SyntaxConstants.SYNTAX_STYLE_CSHARP;
            case PYTHON: return SyntaxConstants.SYNTAX_STYLE_PYTHON;
            case JAVASCRIPT: return SyntaxConstants.SYNTAX_STYLE_JAVASCRIPT;
            case TYPESCRIPT: return SyntaxConstants.SYNTAX_STYLE_TYPESCRIPT;
            case PHP: return SyntaxConstants.SYNTAX_STYLE_PHP;
            case RUBY: return SyntaxConstants.SYNTAX_STYLE_RUBY;
            case GO: return SyntaxConstants.SYNTAX_STYLE_GO;
            case RUST: return SyntaxConstants.SYNTAX_STYLE_RUST;
            case KOTLIN: return SyntaxConstants.SYNTAX_STYLE_KOTLIN;
            case SCALA: return SyntaxConstants.SYNTAX_STYLE_SCALA;
            case GROOVY: return SyntaxConstants.SYNTAX_STYLE_GROOVY;
            case PERL: return SyntaxConstants.SYNTAX_STYLE_PERL;
            case LUA: return SyntaxConstants.SYNTAX_STYLE_LUA;
            case CLOJURE: return SyntaxConstants.SYNTAX_STYLE_CLOJURE;
            case LISP: return SyntaxConstants.SYNTAX_STYLE_LISP;
            case TCL: return SyntaxConstants.SYNTAX_STYLE_TCL;
            case D: return SyntaxConstants.SYNTAX_STYLE_D;
            case DART: return SyntaxConstants.SYNTAX_STYLE_DART;
            case DELPHI: return SyntaxConstants.SYNTAX_STYLE_DELPHI;
            case ASM: return SyntaxConstants.SYNTAX_STYLE_ASSEMBLER_X86;
            case FORTRAN: return SyntaxConstants.SYNTAX_STYLE_FORTRAN;
            case VHDL: return SyntaxConstants.SYNTAX_STYLE_VHDL;
            case LATEX: return SyntaxConstants.SYNTAX_STYLE_LATEX;
            case VISUAL_BASIC: return SyntaxConstants.SYNTAX_STYLE_VISUAL_BASIC;
            case VB: return SyntaxConstants.SYNTAX_STYLE_VISUAL_BASIC;
            case PROTO: return SyntaxConstants.SYNTAX_STYLE_PROTO;
            case SAS: return SyntaxConstants.SYNTAX_STYLE_SAS;
            case NSIS: return SyntaxConstants.SYNTAX_STYLE_NSIS;
            case SH: return SyntaxConstants.SYNTAX_STYLE_UNIX_SHELL;
            case BATCH: return SyntaxConstants.SYNTAX_STYLE_WINDOWS_BATCH;
            case POWERSHELL: return SyntaxConstants.SYNTAX_STYLE_POWERSHELL;
            case MAKEFILE: return SyntaxConstants.SYNTAX_STYLE_MAKEFILE;
            case DOCKERFILE: return SyntaxConstants.SYNTAX_STYLE_DOCKERFILE;
            case CSS: return SyntaxConstants.SYNTAX_STYLE_CSS;
            case LESS: return SyntaxConstants.SYNTAX_STYLE_LESS;
            case MD: return SyntaxConstants.SYNTAX_STYLE_MARKDOWN;
            case ACTIONSCRIPT: return SyntaxConstants.SYNTAX_STYLE_ACTIONSCRIPT;
            // RSTA 无专用分词器：退回最接近的 C 系，仍比纯文本强
            case SWIFT: return SyntaxConstants.SYNTAX_STYLE_CPLUSPLUS;
            default: return SyntaxConstants.SYNTAX_STYLE_NONE;
        }
    }

    void copy() {
        pane.copy();
    }

    String getPlainText() {
        try {
            return pane.getDocument().getText(0, pane.getDocument().getLength());
        } catch (Exception e) {
            return "";
        }
    }

    void selectAllText() {
        pane.requestFocusInWindow();
        pane.selectAll();
    }

    void setFileDrop(TransferHandler h) {
        pane.setTransferHandler(h);
    }

    /** 当前光标所在行（1 起） */
    int caretLine() {
        try {
            Element root = pane.getDocument().getDefaultRootElement();
            return root.getElementIndex(pane.getCaretPosition()) + 1;
        } catch (Exception e) {
            return 1;
        }
    }

    /** 总行数 */
    int lineCount() {
        try {
            return pane.getDocument().getDefaultRootElement().getElementCount();
        } catch (Exception e) {
            return 1;
        }
    }

    /** 定位并选中指定行（1 起） */
    void showLine(int line) {
        try {
            Element root = pane.getDocument().getDefaultRootElement();
            int n = root.getElementCount();
            int ln = Math.max(1, Math.min(line, n));
            Element el = root.getElement(ln - 1);
            pane.setCaretPosition(el.getStartOffset());
            int end = Math.min(el.getEndOffset(), pane.getDocument().getLength());
            pane.moveCaretPosition(Math.max(el.getStartOffset(), end));
            Rectangle r = pane.modelToView(el.getStartOffset());
            if (r != null) {
                int lineH = pane.getFontMetrics(font).getHeight();
                scroll.getVerticalScrollBar().setValue(Math.max(0, r.y - lineH * 3));
            }
            pane.requestFocusInWindow();
        } catch (Exception ignored) {
        }
    }
}
