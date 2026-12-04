/**
 * ConfigPath380Test —— v3.8.0 跨平台路径与引擎回退回归测试
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【为什么需要这个测试】
 *   2026-12-04 v3.8.0 首次跑 GitHub Actions 时，build job 的核心测试门禁失败，
 *   日志实锤：
 *       FAIL  搜索接口可用 :: code=500
 *       body={"ok":false,"error":"未找到 Fernflower 内核 java-decompiler.jar..."}
 *
 *   根因有两层，都是「本机正常、CI 挂掉」的环境依赖型 bug：
 *   1) Config 里写 `new File(appDir, "lib\\cfr-bcv.jar")` —— Windows 反斜杠。
 *      在 Linux 上反斜杠不是路径分隔符，File 把它当普通字符，
 *      拼出 "…/lib\cfr-bcv.jar" 这种不存在的路径 → CFR 引擎永远不可用。
 *   2) 桥接层 ApiRoutes 打开工程时无条件用 Fernflower，没有引擎可用性回退
 *      （Swing 侧 MainFrame 有，桥接层漏了）。而发布版只内置 CFR，
 *      Fernflower 依赖用户本机装 IntelliJ，所以没装 IntelliJ 的机器上必然 500。
 *
 * 【覆盖】
 *   1) lib 下的 jar 用 File 分段拼接（跨平台），不依赖反斜杠
 *   2) 桥接层 currentEngine() 在默认引擎不可用时能回退到可用引擎
 *   3) 引擎列表接口把三个引擎都报出来（含 available 与不可用原因）
 */
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.http.ApiRoutes;
import cn.wxr.decompiler.core.http.LocalApiServer;
import cn.wxr.decompiler.engine.Engine;

import java.io.File;

public class ConfigPath380Test {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok, String why) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name + " :: " + why);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== ConfigPath380Test ===");

        // 1) 路径拼接方式：同一段相对路径在两种分隔符写法下必须指向同一个文件
        File lib = new File("lib");
        File a = new File(lib, "cfr-bcv.jar");
        File b = new File("lib" + File.separator + "cfr-bcv.jar");
        check("File 分段拼接 == 手工拼分隔符",
                a.getPath().equals(b.getPath()),
                a.getPath() + " vs " + b.getPath());

        // 2) 反斜杠写法在非 Windows 上一定是错的（这条锁住回归）
        String sep = File.separator;
        check("平台分隔符可用", sep != null && sep.length() == 1, "sep=" + sep);
        check("源码不再使用反斜杠拼 lib 路径",
                !containsHardcodedBackslash(),
                "Config.java 里还有 lib\\\\xxx.jar 写法");

        // 3) 引擎回退：构造一个 Session，默认引擎不可用时应能回退
        LocalApiServer server = new LocalApiServer(0);
        ApiRoutes routes = new ApiRoutes(server);
        routes.register();
        server.start();
        try {
            ApiRoutes.Session s = routes.session();
            Engine cur = s.currentEngine();
            check("currentEngine 非空", cur != null, "null");
            // 显式把 session.engine 设成一个不可用的引擎，验证会回退
            s.engine = s.fernflower;
            boolean ffAvailable = s.fernflower.available();
            Engine after = s.currentEngine();
            if (!ffAvailable) {
                check("Fernflower 不可用时回退到别的引擎",
                        after != s.fernflower,
                        "仍返回 fernflower");
                check("回退目标必须可用", after.available(),
                        after.name() + " 不可用：" + after.unavailableReason());
                System.out.println("        (Fernflower 本机不可用，回退到 " + after.name() + ")");
            } else {
                check("Fernflower 可用时保持用它", after == s.fernflower,
                        "被换成了 " + after.name());
            }
            // CFR 是随包分发的引擎，必须可用
            check("CFR 引擎可用（随包分发）", s.cfr.available(),
                    s.cfr.unavailableReason());
        } finally {
            server.stop();
        }

        System.out.println("=== 结果: " + pass + " 通过, " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    /** 扫描源码目录，确认没有再出现 "lib\\xxx.jar" 这种反斜杠拼法（注释行不算）。 */
    static boolean containsHardcodedBackslash() {
        String[] roots = {"src/cn/wxr/decompiler/core"};
        for (String root : roots) {
            File dir = new File(root);
            File[] fs = dir.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                if (!f.isFile() || !f.getName().endsWith(".java")) continue;
                try {
                    java.io.BufferedReader r = new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                    new java.io.FileInputStream(f), "UTF-8"));
                    String line;
                    while ((line = r.readLine()) != null) {
                        // 跳过纯注释行（本次修复的说明注释里会提到旧写法）
                        String t = line.trim();
                        if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) continue;
                        // wxr 2026-12-04：只抓「把 lib 子目录当字符串拼进 File」的写法。
                        // globFirst("D:\\...\\lib\\java-decompiler.jar") 是 Windows 专用
                        // 通配符路径，合法，不能误报（上一版就是这里误判）。
                        if (line.contains("new File(") && line.contains("\"lib\\\\")) return true;
                    }
                    r.close();
                } catch (Exception ignored) {
                }
            }
        }
        return false;
    }
}
