/**
 * FormGrid —— 对话框表单栅格布局辅助
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * v3.8.0 wxr 2026-12-04：查找/替换对话框的表单布局辅助。
 *
 * 解决旧布局的三个观感问题：
 * 1) 旧写法是「每行一个 FlowLayout 面板」，标签宽度随文字长度变化 → 输入框左边缘参差不齐；
 *    这里改成固定标签列 + 拉伸输入列，所有页签的输入框左边缘严格对齐。
 * 2) 旧写法用 GridBagLayout 把整个行面板横向拉伸，行内 FlowLayout 组件不参与拉伸 →
 *    下拉框与标签挤在一起；这里输入控件统一 weightx=1 占满剩余宽度。
 * 3) 旧写法输入框高度只有一行且无边框，看起来像「一条细缝」；
 *    这里统一 28px 高、带圆角边框的输入样式。
 */
public final class FormGrid {
    /** 标签列统一宽度（对齐所有页签的输入框左边缘） */
    private static final int LABEL_COL = 96;
    /** 输入列最小高度 */
    public static final int INPUT_H = 28;

    private final JPanel panel = new JPanel(new GridBagLayout());
    private final GridBagConstraints gc = new GridBagConstraints();
    private int row = 0;

    public FormGrid() {
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 10));
        gc.insets = new Insets(3, 4, 3, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
    }

    /** 标签 + 输入控件（输入控件横向拉伸占满剩余宽度） */
    public FormGrid add(String labelText, JComponent field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.gridwidth = 1;
        JLabel l = new JLabel(labelText);
        l.setPreferredSize(new Dimension(LABEL_COL, INPUT_H));
        l.setHorizontalAlignment(JLabel.RIGHT);
        panel.add(l, gc);

        gc.gridx = 1;
        gc.weightx = 1;
        field.setPreferredSize(new Dimension(field.getPreferredSize().width, INPUT_H));
        if (field.getMaximumSize().width < 1) {
            field.setMaximumSize(new Dimension(Integer.MAX_VALUE, INPUT_H));
        }
        panel.add(field, gc);
        row++;
        return this;
    }

    /** 标签 + 多个输入控件（第一个拉伸，其余按首选宽） */
    public FormGrid addMulti(String labelText, JComponent... fields) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.gridwidth = 1;
        JLabel l = new JLabel(labelText);
        l.setPreferredSize(new Dimension(LABEL_COL, INPUT_H));
        l.setHorizontalAlignment(JLabel.RIGHT);
        panel.add(l, gc);

        gc.gridx = 1;
        gc.weightx = 1;
        JPanel box = new JPanel(new GridBagLayout());
        GridBagConstraints bgc = new GridBagConstraints();
        bgc.insets = new Insets(0, 0, 0, 6);
        bgc.anchor = GridBagConstraints.WEST;
        bgc.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < fields.length; i++) {
            JComponent f = fields[i];
            bgc.gridx = i;
            bgc.weightx = (i == 0 && fields.length > 1) ? 1 : 0;
            f.setPreferredSize(new Dimension(f.getPreferredSize().width, INPUT_H));
            box.add(f, bgc);
        }
        panel.add(box, gc);
        row++;
        return this;
    }

    /** 独占一行的控件组（选项区 / 模式区），整行拉伸 */
    public FormGrid addFull(JComponent comp) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 1;
        gc.gridwidth = 2;
        panel.add(comp, gc);
        gc.gridwidth = 1;
        row++;
        return this;
    }

    /** 独占一行的标签+控件组（标签在左，控件紧随，不做列对齐） */
    public FormGrid addInline(JComponent comp) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 1;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        panel.add(comp, gc);
        gc.gridwidth = 1;
        return this;
    }

    /** 垂直撑开占位（把下方内容推到顶部） */
    public FormGrid addFiller() {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 1;
        gc.weighty = 1;
        gc.gridwidth = 2;
        panel.add(Box.createVerticalGlue(), gc);
        gc.gridwidth = 1;
        gc.weighty = 0;
        row++;
        return this;
    }

    public JPanel panel() {
        return panel;
    }

    /** 水平排布的一组选项（复选框 / 单选按钮），统一间距 */
    public static JPanel optionsRow(Component... comps) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        for (int i = 0; i < comps.length; i++) {
            p.add((Component) comps[i]);
            if (i < comps.length - 1) p.add(Box.createHorizontalStrut(14));
        }
        p.add(Box.createHorizontalGlue());
        return p;
    }
}
