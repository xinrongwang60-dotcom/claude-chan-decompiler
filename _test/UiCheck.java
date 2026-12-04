import javax.swing.*;
public class UiCheck {
  public static void main(String[] a) throws Exception {
    UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    cn.wxr.decompiler.ui.Theme.applyGlobal(false);
    System.out.println("ButtonUI value="+UIManager.get("ButtonUI"));
    JButton b=new JButton("x");
    System.out.println("button ui="+b.getUI().getClass().getName());
    JTabbedPane t=new JTabbedPane(); t.addTab("a", new JPanel());
    System.out.println("tab ui="+t.getUI().getClass().getName());
    JScrollBar s=new JScrollBar();
    System.out.println("scroll ui="+s.getUI().getClass().getName());
  }
}
