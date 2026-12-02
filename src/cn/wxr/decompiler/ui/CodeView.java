package cn.wxr.decompiler.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.TransferHandler;
import javax.swing.event.CaretListener;
import javax.swing.text.DefaultCaret;
import javax.swing.text.Element;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;

/** 代码显示区：行号 + 多语言着色 + 夜间 + Ctrl 滚轮缩放 + 自动换行 + 行列回调 */
final class CodeView extends JPanel {
    private static final int HL_LIMIT = 600000;

    public interface PosListener {
        void onPos(int line, int col);
    }

    /** 选中单词后的动作（查找引用等） */
    public interface WordAction {
        void onWord(String word);
    }

    /** 当前文件动作：打开所在位置 / 复制路径 */
    public interface FileAction {
        void openLocation();

        void copyPath();
    }

    private final JTextPane pane = new JTextPane() {
        public boolean getScrollableTracksViewportWidth() {
            return wrap;
        }
    };
    private final Gutter gutter = new Gutter();
    private final JScrollPane scroll = new JScrollPane(pane);

    private boolean dark;
    private boolean wrap;
    private int fontSize = 15;
    private Font font;
    private String currentText = "";
    private Syntax.Mode currentMode = Syntax.Mode.PLAIN;
    private PosListener posListener;
    private WordAction wordAction;
    private WordAction mappingAction;
    private FileAction fileAction;

    CodeView() {
        super(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder());
        setFontMono(15);
        pane.setEditable(false);
        pane.setMargin(new Insets(4, 8, 4, 8));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getHorizontalScrollBar().setUnitIncrement(36);
        scroll.setRowHeaderView(gutter);
        add(scroll, BorderLayout.CENTER);
        pane.addCaretListener(new javax.swing.event.CaretListener() {
            public void caretUpdate(javax.swing.event.CaretEvent e) {
                firePos();
            }
        });
        pane.addMouseWheelListener(new MouseWheelListener() {
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (e.isControlDown()) {
                    setFontMono(fontSize - e.getWheelRotation());
                    e.consume();
                }
            }
        });
        setupPopup();
        setDark(false);
    }

    private void setupPopup() {
        final JPopupMenu pop = new JPopupMenu();
        JMenuItem miCopy = new JMenuItem("复制");
        miCopy.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                pane.copy();
            }
        });
        JMenuItem miSelAll = new JMenuItem("全选");
        miSelAll.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                pane.selectAll();
            }
        });
        final JMenuItem miRef = new JMenuItem("查找引用（选中词/光标词）");
        miRef.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                String w = selectedWord();
                if (w != null && wordAction != null) wordAction.onWord(w);
            }
        });
        final JMenuItem miMap = new JMenuItem("查询混淆原名（选中词）");
        miMap.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                String w = selectedWord();
                if (w != null && mappingAction != null) mappingAction.onWord(w);
            }
        });
        final JMenuItem miLoc = new JMenuItem("打开文件所在位置");
        miLoc.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (fileAction != null) fileAction.openLocation();
            }
        });
        final JMenuItem miPath = new JMenuItem("复制完整路径");
        miPath.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (fileAction != null) fileAction.copyPath();
            }
        });
        pop.add(miCopy);
        pop.add(miSelAll);
        pop.addSeparator();
        pop.add(miRef);
        pop.add(miMap);
        pop.addSeparator();
        pop.add(miLoc);
        pop.add(miPath);
        ModernMenuUI.applyPopup(pop);
        pane.addMouseListener(new MouseAdapter() {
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
                miRef.setText(w == null ? "查找引用（先选中标识符）" : "查找引用「" + w + "」");
                miMap.setEnabled(mappingAction != null && w != null);
                miMap.setText(w == null ? "查询混淆原名（先选中标识符）" : "查询混淆原名「" + w + "」");
                miLoc.setEnabled(fileAction != null);
                miPath.setEnabled(fileAction != null);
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
        gutter.revalidate();
        gutter.repaint();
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

    void setPosListener(PosListener l) {
        posListener = l;
    }

    private void firePos() {
        if (posListener == null) return;
        try {
            StyledDocument d = pane.getStyledDocument();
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
        ThemeManager.Palette p = ThemeManager.current();
        pane.setBackground(p.editorBg);
        pane.setSelectionColor(p.editorSelect);
        pane.setSelectedTextColor(ThemeManager.luminance(p.editorSelect) > 0.45 ? Color.BLACK : Color.WHITE);
        pane.setCaretColor(ModernUI.ACCENT);
        render();
        gutter.repaint();
    }

    void setWrap(boolean w) {
        wrap = w;
        pane.revalidate();
        scroll.repaint();
    }

    boolean isWrap() {
        return wrap;
    }

    void showText(String text, Syntax.Mode mode) {
        currentText = text == null ? "" : text;
        currentMode = mode == null ? Syntax.Mode.PLAIN : mode;
        render();
        scroll.getHorizontalScrollBar().setValue(0);
        scroll.getVerticalScrollBar().setValue(0);
        pane.setCaretPosition(0);
        gutter.revalidate();
        firePos();
    }

    Syntax.Mode mode() {
        return currentMode;
    }

    private void render() {
        StyledDocument doc = pane.getStyledDocument();
        if (currentText.length() <= HL_LIMIT && currentMode != Syntax.Mode.PLAIN) {
            Syntax.colorize(doc, currentText, dark, currentMode);
        } else {
            try {
                doc.remove(0, doc.getLength());
                MutableAttributeSet a = new SimpleAttributeSet();
                StyleConstants.setForeground(a, Syntax.plain(dark));
                doc.insertString(0, currentText, a);
            } catch (Exception ignored) {
            }
        }
    }

    void copy() {
        pane.copy();
    }

    String getPlainText() {
        try {
            return pane.getStyledDocument().getText(0, pane.getStyledDocument().getLength());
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
            Element root = pane.getStyledDocument().getDefaultRootElement();
            return root.getElementIndex(pane.getCaretPosition()) + 1;
        } catch (Exception e) {
            return 1;
        }
    }

    /** 定位并选中指定行（1 起） */
    void showLine(int line) {
        try {
            Element root = pane.getStyledDocument().getDefaultRootElement();
            int n = root.getElementCount();
            int ln = Math.max(1, Math.min(line, n));
            Element el = root.getElement(ln - 1);
            pane.setCaretPosition(el.getStartOffset());
            int end = Math.min(el.getEndOffset(), pane.getStyledDocument().getLength());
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

    /** 行号槽：随主视口同步滚动 */
    private final class Gutter extends JComponent {
        Gutter() {
            setOpaque(true);
            setFocusable(false);
            addMouseWheelListener(new MouseWheelListener() {
                public void mouseWheelMoved(MouseWheelEvent e) {
                    if (e.isControlDown()) {
                        setFontMono(fontSize - e.getWheelRotation());
                        e.consume();
                    }
                }
            });
        }

        protected void paintComponent(Graphics g) {
            int lineH = pane.getFontMetrics(font).getHeight();
            g.setColor(ModernUI.SURFACE);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(font);
            g.setColor(ModernUI.MUTED);
            java.awt.FontMetrics fm = g.getFontMetrics(font);
            int total = pane.getStyledDocument().getDefaultRootElement().getElementCount();
            Rectangle view = scroll.getViewport().getViewRect();
            int y0 = view.y - pane.getInsets().top;
            int first = Math.max(0, y0 / lineH);
            int last = Math.min(total - 1, (y0 + view.height) / lineH + 1);
            for (int i = first; i <= last; i++) {
                String s = String.valueOf(i + 1);
                int x = getWidth() - fm.stringWidth(s) - 8;
                int y = i * lineH + lineH - fm.getDescent();
                y += pane.getInsets().top;
                g.drawString(s, x, y);
            }
            g.setColor(ModernUI.BORDER);
            g.fillRect(getWidth() - 1, 0, 1, getHeight());
        }

        public Dimension getPreferredSize() {
            int lineH = pane.getFontMetrics(font).getHeight();
            int total = pane.getStyledDocument().getDefaultRootElement().getElementCount();
            String s = String.valueOf(Math.max(1, total));
            int w = pane.getFontMetrics(font).stringWidth("8") * s.length() + 14;
            return new Dimension(w, Math.max(lineH * total, 40));
        }
    }
}
