public class CfgCheck {
  public static void main(String[] a) {
    cn.wxr.decompiler.core.Config c=cn.wxr.decompiler.core.Config.get();
    System.out.println("appDir="+c.appDir+" dark="+c.codeDark);
  }
}
