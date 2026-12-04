import javax.swing.*;
public class UiCheck2 {
  public static void main(String[] a) throws Exception {
    UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    String n="cn.wxr.decompiler.ui.ModernUI$RoundedButtonUI";
    Class<?> c=Class.forName(n);
    System.out.println("loaded="+c+" super="+c.getSuperclass()+" public="+java.lang.reflect.Modifier.isPublic(c.getModifiers()));
    try { Object o=c.newInstance(); System.out.println("new="+o.getClass()); }
    catch(Throwable t){ System.out.println("new fail "+t); }
    UIManager.put("ButtonUI", n);
    System.out.println("value="+UIManager.get("ButtonUI"));
    System.out.println("ui after put="+new JButton("x").getUI().getClass().getName());
    UIManager.put("ButtonUI", new javax.swing.plaf.basic.BasicButtonUI());
    System.out.println("instance ui="+new JButton("y").getUI().getClass().getName());
  }
}
