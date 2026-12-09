package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * MappingFileTest —— ProGuard / R8 mapping.txt 解析冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：混淆还原（retrace）错一位，用户就会照着错误的行号去改
 * 一个根本不存在的位置。这个类 503 行、分支密集，此前零测试。
 *
 * 覆盖重点：
 *  - 标准 ProGuard 格式：类行 `orig -> obf:`、字段行、带行号区间的方法行
 *  - R8 省略行号的方法行（`void foo() -> a`）
 *  - 注释行 / 空行 / BOM 前缀
 *  - 行号映射的边界（区间外、负偏移、未声明原始行号）
 *  - 非 mapping 文件必须抛 IOException，而不是静默返回空对象
 */
public final class MappingFileTest {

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

    /** 写一个临时文件（UTF-8），返回文件对象。 */
    private static File tmp(String name, String content) throws Exception {
        File f = new File(System.getProperty("java.io.tmpdir"), name);
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(content);
        } finally {
            w.close();
        }
        f.deleteOnExit();
        return f;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== MappingFileTest ==");

        // ---------- 1) 标准 mapping ----------
        String mapping =
                "# compiler: R8\n"
                + "com.demo.User -> a.b.c:\n"
                + "    int id -> a\n"
                + "    java.lang.String name -> b\n"
                + "    12:34:void doLogin(java.lang.String,int):56:60 -> a\n"
                + "    40:40:boolean isAdmin():70:70 -> b\n"
                + "\n"
                + "com.demo.net.Api -> a.b.d:\n"
                + "    100:120:java.lang.String get(java.lang.String):10:30 -> a\n";
        File mf = tmp("cc-mapping-ok.txt", mapping);
        MappingFile m = MappingFile.parse(mf);

        eq("类映射数", m.classCount, 2);
        eq("originalClass 正向", m.originalClass("a.b.c"), "com.demo.User");
        // 未知类返回 null（调用方据此判断"没命中"，不能当成原名直接展示）
        eq("originalClass 未知返回 null", m.originalClass("x.y.z"), null);
        // 内部类在 mapping 里常独立成条；缺失时回退到外部类并拼回 $ 后缀
        eq("内部类回退到外部类", m.originalClass("a.b.c$Inner"), "com.demo.User$Inner");
        eq("classByObf 命中", m.classByObf("a.b.c") == null ? null : m.classByObf("a.b.c").original, "com.demo.User");
        eq("classByObf 未命中为 null", m.classByObf("nope"), null);
        eq("classByObf null 入参", m.classByObf(null), null);

        // 字段
        eq("字段数", m.fieldCount >= 2, true);
        MappingFile.ClassMapping cm = m.classByObf("a.b.c");
        eq("字段 id 原名", cm.field("a") == null ? null : cm.field("a").origName, "id");
        eq("字段 b 原名", cm.field("b") == null ? null : cm.field("b").origName, "name");
        eq("字段不存在为 null", cm.field("zzz"), null);
        eq("方法数", cm.methodCount(), 2);

        // 行号映射：12:34 -> 56:60，偏移线性映射且被夹在区间内
        eq("行号 12 -> 56", m.originalLine("a.b.c", "a", 12), 56);
        // 原始区间只有 56..60 四行，偏移超出的部分必须被夹到 60，不能越界外推
        eq("行号 20 夹到 60", m.originalLine("a.b.c", "a", 20), 60);
        eq("行号 34 -> 60（区间上界）", m.originalLine("a.b.c", "a", 34), 60);
        eq("行号 999 被夹到 60", m.originalLine("a.b.c", "a", 999), 60);
        eq("行号 0 被夹到 56", m.originalLine("a.b.c", "a", 0), 56);

        // 单行方法 40:40 -> 70:70
        eq("单行方法 40 -> 70", m.originalLine("a.b.c", "b", 40), 70);

        // 未知类 / 未知方法
        eq("未知类行号 -1", m.originalLine("no.such.Class", "a", 10), -1);
        eq("未知方法行号 -1", m.originalLine("a.b.c", "zzz", 10), -1);

        // 第二个类
        eq("第二类 originalClass", m.originalClass("a.b.d"), "com.demo.net.Api");
        eq("第二类行号 110 -> 20", m.originalLine("a.b.d", "a", 110), 20);

        // ---------- 2) R8 省略行号的方法行 ----------
        String r8 =
                "com.demo.Slim -> x.y:\n"
                + "    void run() -> a\n"
                + "    java.lang.String title -> b\n";
        MappingFile m2 = MappingFile.parse(tmp("cc-mapping-r8.txt", r8));
        eq("R8 类数", m2.classCount, 1);
        eq("R8 方法数", m2.classByObf("x.y").methodCount(), 1);
        // 没有原始行号区间时，mapLine 必须返回 -1 而不是瞎猜
        eq("R8 无行号 -> -1", m2.originalLine("x.y", "a", 5), -1);

        // ---------- 3) BOM + 注释 + 空行 ----------
        String bom =
                "\uFEFF# 带 BOM 的 mapping\n"
                + "\n"
                + "com.demo.Bom -> p.q:\n"
                + "    int v -> a\n";
        MappingFile m3 = MappingFile.parse(tmp("cc-mapping-bom.txt", bom));
        eq("BOM 文件类数", m3.classCount, 1);
        eq("BOM 文件 originalClass", m3.originalClass("p.q"), "com.demo.Bom");

        // ---------- 4) 错误输入必须抛异常 ----------
        boolean threwNull = false;
        try {
            MappingFile.parse(null);
        } catch (Exception e) {
            threwNull = true;
        }
        check("parse(null) 抛异常", threwNull);

        boolean threwMissing = false;
        try {
            MappingFile.parse(new File(System.getProperty("java.io.tmpdir"), "cc-mapping-not-exist-xyz.txt"));
        } catch (Exception e) {
            threwMissing = true;
        }
        check("不存在的文件抛异常", threwMissing);

        boolean threwNotMapping = false;
        try {
            MappingFile.parse(tmp("cc-mapping-bad.txt", "hello world\nthis is not a mapping\n"));
        } catch (Exception e) {
            threwNotMapping = true;
        }
        check("非 mapping 文件抛异常（不静默返回空）", threwNotMapping);

        // ---------- 5) retrace 堆栈还原 ----------
        String trace =
                "java.lang.NullPointerException\n"
                + "\tat a.b.c.a(SourceFile:20)\n"
                + "\tat a.b.d.a(SourceFile:110)\n"
                + "\tat com.demo.Real.main(Real.java:5)\n";
        String out = m.retrace(trace);
        check("retrace 保留原异常行", out.contains("java.lang.NullPointerException"));
        check("retrace 还原类名", out.contains("com.demo.User"));
        check("retrace 还原方法名", out.contains("doLogin"));
        check("retrace 保留真实帧", out.contains("com.demo.Real.main"));

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] MappingFileTest");
    }
}
