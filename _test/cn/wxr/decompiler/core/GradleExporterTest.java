package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * GradleExporterTest —— 导出 Gradle 工程冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：这是"一条龙"的最后一步，导出错了用户拿到的是打不开的工程。
 * 这个类 348 行、要处理 jar / apk / 目录三种输入、还要生成 build.gradle 与 README，
 * 此前零测试。
 *
 * 做法：不依赖仓库里的二进制样本——从 classpath 取一个已经编译好的 .class
 * （就是本工程自己的类），放进临时目录当作"已解包的输入"，再用真实引擎跑一次
 * 完整导出，最后断言产物结构与内容。
 *
 * 覆盖重点：
 *  - null / 没有 class 的输入必须抛 IOException 并给出可读原因
 *  - 普通（非 Android）工程：src/main/java + src/main/resources + build.gradle
 *    + settings.gradle + README.md
 *  - 生成的 build.gradle 必须带 java 插件与推断出的源码目录
 *  - README 必须写明打开方式与"源码可能无法编译"的预期
 */
public final class GradleExporterTest {

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<String>();

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else failures.add(name);
    }

    private static void eq(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("    [x] " + name + " 期望=" + expected + " 实际=" + actual);
        check(name, ok);
    }

    private static String read(File f) throws Exception {
        if (!f.isFile()) return "";
        InputStream in = new java.io.FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    private static void copy(InputStream in, File dst) throws Exception {
        dst.getParentFile().mkdirs();
        OutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            out.close();
        }
    }

    /** 造一个临时"已解包"目录，里面放一个真实 .class。 */
    private static File makeUnpacked(String name) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), name);
        deleteRec(dir);
        File cls = new File(dir, "cn/wxr/decompiler/core/MediaTypes.class");
        cls.getParentFile().mkdirs();
        InputStream in = GradleExporterTest.class.getClassLoader()
                .getResourceAsStream("cn/wxr/decompiler/core/MediaTypes.class");
        if (in == null) throw new IllegalStateException("classpath 里找不到 MediaTypes.class");
        try {
            copy(in, cls);
        } finally {
            in.close();
        }
        // 顺带放一个非 class 资源，验证 resources 复制
        File res = new File(dir, "app.properties");
        OutputStream ro = new FileOutputStream(res);
        try {
            ro.write("demo=1\n".getBytes("UTF-8"));
        } finally {
            ro.close();
        }
        return dir;
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) deleteRec(c);
        f.delete();
    }

    /**
     * 挑一个当前 JVM 上真能用的引擎。
     *
     * Fernflower 内核要 Java 21+（推荐 JBR），而 CI 的测试跑在 Java 8 上，
     * 所以这里不能写死——否则测试会因"环境不满足"而不是"逻辑错误"失败。
     */
    private static Engine pickEngine() {
        // 顺序刻意把 CFR 放最前：它随仓库分发（lib/cfr-bcv.jar）、Java 8 就能跑，
        // 是 CI 上唯一"必然可用"的引擎。Fernflower 要 Java 21+，在 Java 8 的
        // 测试 JVM 上会报不可用；即使偶尔被判定为可用，子进程也会以退出码 1 结束。
        // 本测试关心的是 GradleExporter 的产物结构，不关心具体用哪个引擎反编译。
        Engine[] all = {new CfrEngine(), new FernflowerEngine(), new JadxEngine()};
        for (Engine e : all) {
            if (e.available()) return e;
        }
        throw new IllegalStateException("当前 JVM 上没有任何可用反编译引擎，测试无法进行");
    }

    private static EngineLog quiet() {
        return new EngineLog() {
            public void info(String msg) {
                // 静默：测试只关心产物
            }
        };
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== GradleExporterTest ==");

        // ---------- 1) 空输入必须抛可读异常 ----------
        boolean threwNull = false;
        String nullMsg = "";
        try {
            GradleExporter.export(null, new File(System.getProperty("java.io.tmpdir"), "cc-gradle-null"), quiet());
        } catch (Exception e) {
            threwNull = true;
            nullMsg = e.getMessage() == null ? "" : e.getMessage();
        }
        check("export(null) 抛异常", threwNull);
        check("异常信息可读", nullMsg.contains("请先打开"));

        // 没有 class 的目录：Project 能打开但 classCount=0，导出必须拒绝
        File empty = new File(System.getProperty("java.io.tmpdir"), "cc-gradle-empty");
        deleteRec(empty);
        empty.mkdirs();
        boolean threwEmpty = false;
        try {
            Project p0 = Project.open(empty, pickEngine());
            GradleExporter.export(p0, new File(empty, "out"), quiet());
        } catch (Exception e) {
            threwEmpty = true;
        }
        check("无 class 输入抛异常", threwEmpty);

        // ---------- 2) 正常导出 ----------
        File src = makeUnpacked("cc-gradle-src");
        File target = new File(System.getProperty("java.io.tmpdir"), "cc-gradle-out");
        deleteRec(target);

        Engine engine = pickEngine();
        System.out.println("  使用引擎: " + engine.name());
        Project p = Project.open(src, engine);
        check("Project 能打开目录输入", p != null);
        check("识别到 class", p.classCount() > 0);

        GradleExporter.Result r = GradleExporter.export(p, target, quiet());
        check("导出返回结果", r != null);

        // 顶层产物
        File buildGradle = new File(target, "build.gradle");
        File settings = new File(target, "settings.gradle");
        File readme = new File(target, "README.md");
        check("生成 build.gradle", buildGradle.isFile());
        check("生成 settings.gradle", settings.isFile());
        check("生成 README.md", readme.isFile());

        // 非 Android 输入不应产生 app/ 模块
        check("非 Android 不建 app 模块", !new File(target, "app").isDirectory());
        check("Android 标记为 false", !r.android);

        // 源码目录
        File javaDir = new File(target, "src/main/java");
        check("生成 src/main/java", javaDir.isDirectory());
        check("导出了 .java 文件", r.javaFiles > 0);
        check("落盘了 .java", countJava(javaDir) > 0);

        // 资源
        check("复制了资源", r.resFiles > 0);
        check("资源落到 src/main/resources", new File(target, "src/main/resources/app.properties").isFile());

        // ---------- 3) build.gradle 内容 ----------
        String bg = read(buildGradle);
        check("build.gradle 非空", bg.length() > 0);
        check("build.gradle 含 java 插件", bg.contains("java"));
        check("build.gradle 含 repositories", bg.contains("repositories"));
        check("build.gradle 含 dependencies", bg.contains("dependencies"));

        String st = read(settings);
        check("settings.gradle 含 rootProject", st.contains("rootProject.name"));

        // ---------- 4) README 内容 ----------
        String rm = read(readme);
        check("README 含打开方式", rm.contains("打开"));
        check("README 含 Gradle 版本建议", rm.contains("Gradle"));
        check("README 含「无法编译」的预期提示", rm.contains("编译"));

        // ---------- 5) 包名兜底（没有 manifest 时不能是空串） ----------
        check("packageName 非空", r.packageName != null && !r.packageName.isEmpty());
        check("packageName 合法", r.packageName.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*"));

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] GradleExporterTest");
    }

    private static int countJava(File dir) {
        int n = 0;
        File[] fs = dir.listFiles();
        if (fs == null) return 0;
        for (File f : fs) {
            if (f.isDirectory()) n += countJava(f);
            else if (f.getName().endsWith(".java")) n++;
        }
        return n;
    }
}
