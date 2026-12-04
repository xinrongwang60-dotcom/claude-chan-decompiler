import cn.wxr.decompiler.ui.ModernUI;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/** 探针 2：完全复刻 FindReplaceDialog 的布局结构，定位可编辑下拉框塌陷 */
public class ComboProbe2 {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                JFrame f = new JFrame();
                JPanel p = new JPanel(new BorderLayout(6, 6));

                JComboBox<String> c = new JComboBox<String>();
                c.setEditable(true);
                c.setPreferredSize(new Dimension(420, 28));

                JPanel top = new JPanel(new GridBagLayout());
                GridBagConstraints gc = new GridBagConstraints();
                gc.insets = new Insets(3, 6, 3, 6);
                gc.anchor = GridBagConstraints.WEST;
                gc.fill = GridBagConstraints.HORIZONTAL;
                gc.weightx = 1;
                gc.gridx = 0;
                gc.gridy = 0;
                JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
                r1.add(new JLabel("查找目标(E):"));
                r1.add(c);
                top.add(r1, gc);
                p.add(top, BorderLayout.NORTH);

                f.getContentPane().add(p);
                f.setSize(660, 200);
                f.setVisible(true);
                f.validate();

                System.out.println("--- before applyTo ---");
                dump(c);

                ModernUI.applyTo(f.getContentPane());
                f.validate();
                f.repaint();
                System.out.println("--- after applyTo ---");
                dump(c);
                System.out.println("combo children:");
                for (Component ch : c.getComponents()) {
                    System.out.println("   " + ch.getClass().getName()
                            + " bounds=" + ch.getBounds()
                            + " pref=" + ch.getPreferredSize());
                }
                f.dispose();
                System.exit(0);
            }
        });
    }

    static void dump(JComboBox<String> c) {
        System.out.println("combo bounds=" + c.getBounds() + " pref=" + c.getPreferredSize());
        javax.swing.ComboBoxEditor ed = c.getEditor();
        if (ed == null) {
            System.out.println("  editor=null");
            return;
        }
        Component comp = ed.getEditorComponent();
        System.out.println("  editorComp=" + (comp == null ? "null" : comp.getClass().getName())
                + " bounds=" + (comp == null ? "-" : comp.getBounds().toString())
                + " pref=" + (comp == null ? "-" : comp.getPreferredSize().toString()));
    }
}
