/**
 * NavDialog —— 导航结果对话框（方法调用跳转 / 类继承导航）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.NavIndex;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** 导航结果列表：按分类展示类/方法候选，双击或回车跳转到对应源码行 */
public class NavDialog extends JDialog {
    /** 跳转回调：由 MainFrame 实现，负责 ensureDecompiled + showJavaRel(line) */
    public interface JumpAction {
        void jump(NavIndex.Target target);
    }

    private final DefaultListModel<Item> model = new DefaultListModel<Item>();
    private final JList<Item> list = new JList<Item>(model);
    private final JTextField filter = new JTextField();
    private final JumpAction jump;
    private List<NavIndex.Target> all;
    private final JLabel countLabel = new JLabel();

    private static final class Item {
        final NavIndex.Target target;
        final String text;

        Item(NavIndex.Target t) {
            this.target = t;
            this.text = kindLabel(t.kind) + "  " + t.display;
        }

        public String toString() {
            return text;
        }

        static String kindLabel(String kind) {
            if (kind == null) return "·";
            if ("caller".equals(kind)) return "\u2190";   // ←
            if ("callee".equals(kind)) return "\u2192";   // →
            if ("super".equals(kind)) return "\u2191";    // ↑
            if ("iface".equals(kind)) return "\u25c7";     // ◇
            if ("subclass".equals(kind) || "impl".equals(kind)) return "\u2193"; // ↓
            if ("method".equals(kind)) return "\u25b8";    // ▸
            return "\u25a0";                               // ■
        }
    }

    public NavDialog(java.awt.Frame owner, String title, String hint,
                     List<NavIndex.Target> targets, JumpAction jump) {
        super(owner, title, ModalityType.MODELESS);
        this.jump = jump;
        this.all = targets;

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Font f = list.getFont();
        if (f != null) list.setFont(f.deriveFont(f.getSize2D() + 1f));
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        add(sp, BorderLayout.CENTER);

        JPanel top = new JPanel(new BorderLayout(6, 4));
        top.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        top.add(new JLabel(hint), BorderLayout.NORTH);
        filter.setToolTipText(I18n.t("NavDialog.s3"));
        top.add(filter, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        JPanel bottom = new JPanel(new BorderLayout(6, 4));
        bottom.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
        JButton btnJump = new JButton(I18n.t("NavDialog.s4"));
        JButton btnClose = new JButton(I18n.t("NavDialog.s5"));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.add(btnJump);
        btns.add(btnClose);
        bottom.add(countLabel, BorderLayout.WEST);
        bottom.add(btns, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        applyList(null);

        filter.addKeyListener(new KeyAdapter() {
            public void keyReleased(KeyEvent e) {
                applyList(filter.getText().trim());
            }
        });
        ActionListener doJump = new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                jumpSelected();
            }
        };
        btnJump.addActionListener(doJump);
        btnClose.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        list.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) jumpSelected();
            }
        });
        list.addKeyListener(new KeyAdapter() {
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) jumpSelected();
            }
        });

        setSize(620, 460);
        setMinimumSize(new Dimension(420, 300));
        setLocationRelativeTo(owner);
        ModernUI.applyTo(this);
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                filter.requestFocusInWindow();
            }
        });
    }

    private void jumpSelected() {
        Item it = list.getSelectedValue();
        if (it == null || jump == null) return;
        jump.jump(it.target);
        dispose();
    }

    private void applyList(String kw) {
        model.clear();
        if (all == null) {
            countLabel.setText("");
            return;
        }
        int n = 0;
        for (NavIndex.Target t : all) {
            if (kw != null && !kw.isEmpty() && t.display.toLowerCase().indexOf(kw.toLowerCase()) < 0)
                continue;
            model.addElement(new Item(t));
            n++;
        }
        countLabel.setText(I18n.tf("NavDialog.s6", new Object[]{Integer.valueOf(n)}));
        if (!model.isEmpty()) list.setSelectedIndex(0);
    }
}
