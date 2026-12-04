import cn.wxr.decompiler.ui.ModernComboBoxUI;

import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;

/** 探针：确认可编辑 JComboBox 在 ModernComboBoxUI 下的编辑器实际尺寸 */
public class ComboProbe {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                JFrame f = new JFrame();
                JComboBox<String> c = new JComboBox<String>();
                c.setEditable(true);
                c.addItem("hello world");
                f.getContentPane().add(c);
                f.setSize(500, 200);
                f.setVisible(true);

                System.out.println("--- before ModernComboBoxUI ---");
                dump(c, "default L&F");

                ModernComboBoxUI.apply(c);
                f.validate();
                System.out.println("--- after ModernComboBoxUI ---");
                dump(c, "modern");

                // 试验：给编辑器设置列数
                javax.swing.ComboBoxEditor ed = c.getEditor();
                if (ed != null && ed.getEditorComponent() instanceof javax.swing.JTextField) {
                    javax.swing.JTextField tf = (javax.swing.JTextField) ed.getEditorComponent();
                    System.out.println("editor comp class=" + tf.getClass().getName()
                            + " columns=" + tf.getColumns());
                    tf.setColumns(20);
                    f.validate();
                    dump(c, "modern + columns20");
                }
                f.dispose();
                System.exit(0);
            }
        });
    }

    static void dump(JComboBox<String> c, String tag) {
        System.out.println("[tag=" + tag + "] combo pref=" + c.getPreferredSize()
                + " size=" + c.getSize());
        javax.swing.ComboBoxEditor ed = c.getEditor();
        if (ed == null) {
            System.out.println("  editor=null");
            return;
        }
        Component comp = ed.getEditorComponent();
        System.out.println("  editorComp=" + (comp == null ? "null" : comp.getClass().getName())
                + " pref=" + (comp == null ? "-" : comp.getPreferredSize().toString())
                + " bounds=" + (comp == null ? "-" : comp.getBounds().toString())
                + " min=" + (comp == null ? "-" : comp.getMinimumSize().toString()));
    }
}
