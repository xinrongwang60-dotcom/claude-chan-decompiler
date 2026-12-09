package t;
import java.io.*; import java.lang.reflect.Method;
public class Danger {
    public void run(String cmd) throws Exception {
        Runtime.getRuntime().exec(cmd);
        new ProcessBuilder(cmd).start();
        Class<?> c = Class.forName("java.lang.Runtime");
        Method m = c.getMethod("getRuntime");
        m.invoke(null);
        new ObjectInputStream(new ByteArrayInputStream(new byte[0])).readObject();
        new java.net.URLClassLoader(new java.net.URL[0]).loadClass("x");
    }
}
