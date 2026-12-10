/**
 * ArchiveDecompileTest —— 包内单 class 直接反编译（v3.20.0）
 *
 * 用户反馈「jar 包或者 war 包里没法看」：以前包内点 .class 只显示
 * 「二进制条目，请点作为工程打开」。本测试守住新接口 /api/archive/decompile
 * 背后的实现：给一个 jar + 条目路径，直接拿到 Java 源码。
 *
 * 同时锁住一个实现细节：不能走 Project.open(裸.class)，
 * 那条路会因工程相对路径匹配失败报「找不到 class 文件」。
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.engine.CfrEngine;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

public class ArchiveDecompileTest {

    static int pass = 0;

    static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
        pass++;
    }

    public static void main(String[] args) throws Exception {
        CfrEngine cfr = new CfrEngine();
        check(cfr.available(), "CFR 引擎不可用: " + cfr.unavailableReason());

        // 把本测试类自己打成一个最小 jar——不依赖任何外部样本文件，CI 上也能跑
        String rel = "cn/wxr/decompiler/core/http/ArchiveDecompileTest.class";
        File self = new File("build/_test", rel);
        check(self.isFile(), "找不到编译后的测试类: " + self);

        File jar = File.createTempFile("cc-archive-decompile-", ".jar");
        jar.deleteOnExit();
        try (JarOutputStream z = new JarOutputStream(new FileOutputStream(jar))) {
            z.putNextEntry(new JarEntry(rel));
            java.nio.file.Files.copy(self.toPath(), z);
            z.closeEntry();
        }

        Map<String, Object> r = FileRoutes.decompileEntry(jar, new ArrayList<String>(), rel, cfr);
        check(Boolean.TRUE.equals(r.get("ok")), "接口应返回 ok=true");
        String src = String.valueOf(r.get("source"));
        check(src.contains("package cn.wxr.decompiler.core.http;"), "源码缺少 package 声明");
        check(src.contains("class ArchiveDecompileTest"), "源码缺少类声明");
        check(src.length() > 100, "源码过短，疑似反编译失败: " + src.length());
        check("CFR".equals(String.valueOf(r.get("engine")).substring(0, 3)), "engine 字段应为 CFR");

        // 非 class 条目必须明确拒绝，而不是返回一堆乱码
        boolean rejected = false;
        try {
            FileRoutes.decompileEntry(jar, new ArrayList<String>(), "README.txt", cfr);
        } catch (IllegalArgumentException expected) {
            rejected = expected.getMessage().contains("只支持 .class");
        }
        check(rejected, "非 .class 条目应被拒绝");

        System.out.println("ArchiveDecompileTest PASS (" + pass + " checks, source=" + src.length() + " chars)");
    }
}
