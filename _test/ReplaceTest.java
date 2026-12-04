import cn.wxr.decompiler.core.EditTool;
import java.io.*;
import java.nio.file.*;
public class ReplaceTest {
  static void w(String p,String s) throws Exception { new File(p).getParentFile().mkdirs(); Files.write(Paths.get(p), s.getBytes("UTF-8")); }
  static String r(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)),"UTF-8"); }
  public static void main(String[] a) throws Exception {
    String base="_test/rp/src";
    String o1="class A {\n  String x = \"foo\";\n  String y = \"foo\";\n}\n";
    String o2="class B { void m(){ foo(); } }\n";
    w(base+"/p/A.java",o1); w(base+"/p/B.java",o2);
    EditTool.Preview pv=EditTool.preview(new File(base),"foo","baz",false,true,null,null);
    System.out.println("preview total="+pv.total+" files="+pv.changes.size()+" samples="+pv.samples.size());
    String id=EditTool.apply(new File(base),new File("_test/rp/hist"),"foo","baz",false,true,null,null);
    System.out.println("history id="+id+" entries="+EditTool.history(new File("_test/rp/hist")).size());
    System.out.println("A changed="+r(base+"/p/A.java").contains("baz")+" B changed="+r(base+"/p/B.java").contains("baz"));
    System.out.println("diff="+EditTool.diff(new File("_test/rp/hist"),id).replace("\n"," | "));
    int n=EditTool.restore(new File("_test/rp/hist"),new File(base),id);
    System.out.println("restored="+n+" A ok="+r(base+"/p/A.java").equals(o1)+" B ok="+r(base+"/p/B.java").equals(o2));
    System.out.println("fuzzy MF="+EditTool.fuzzyContains("MainFrame.java","MF")+" fuzzy xyz="+EditTool.fuzzyContains("MainFrame.java","xyz"));
  }
}
