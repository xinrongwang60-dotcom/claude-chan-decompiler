import javax.swing.*;
public class UiCheck3 {
  public static void main(String[] a) throws Exception {
    UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    cn.wxr.decompiler.ui.Theme.applyGlobal(true);
    JPanel p=new JPanel();
    System.out.println("panel bg="+p.getBackground()+" label fg="+UIManager.getColor("Label.foreground"));
    System.out.println("Modern BG="+cn.wxr.decompiler.ui.ModernUI.BG);
    JButton b=new JButton("x");
    cn.wxr.decompiler.ui.ModernUI.applyTo(b);
    System.out.println("btn ui="+b.getUI().getClass().getName());
  }
}
