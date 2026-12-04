import java.awt.*;
public class FontCheck {
  public static void main(String[] a) {
    for (String f : new String[]{"Consolas","NSimSun","SimSun","Microsoft YaHei UI","Microsoft YaHei"}) {
      Font ft = new Font(f, Font.PLAIN, 15);
      System.out.println(f+" -> "+ft.getFamily()+" can中="+ft.canDisplay('中')+" canA="+ft.canDisplay('A'));
    }
    for (String f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
      if (f.toLowerCase().contains("sun")||f.toLowerCase().contains("yahei")||f.toLowerCase().contains("deng")) System.out.println("FAMILY: "+f);
  }
}
