/**
 * NavIndex370Test —— v3.7.0 代码导航核心逻辑单测
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.BytecodeRefs;
import cn.wxr.decompiler.core.DependencyAnalyzer;
import cn.wxr.decompiler.core.Descriptors;
import cn.wxr.decompiler.core.NavIndex;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Set;

/** 用临时 class 字节码验证 NavIndex 的方法查找/调用者/继承/行号定位（不依赖 GUI） */
public class NavIndex370Test {
    static int pass = 0, fail = 0;

    static void ok(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        // 1) Descriptors 显示
        ok("prettyMethod", Descriptors.prettyMethod("foo", "(Ljava/lang/String;I)V")
                .contains("String"));
        ok("javaName", "a.b.C".equals(Descriptors.javaName("a/b/C")));

        // 2) internalOfJavaRel
        ok("internal basic", "com/x/Foo".equals(NavIndex.internalOfJavaRel("com/x/Foo.java")));
        ok("inner class", "com/x/Foo".equals(NavIndex.internalOfJavaRel("com/x/Foo$Inner.java")));
        ok("null rel", NavIndex.internalOfJavaRel(null) == null);

        // 3) methodLine 定位（构造临时 java 文本）
        File tmp = File.createTempFile("navtest", ".java");
        StringBuilder sb = new StringBuilder();
        sb.append("package com.x;\n");
        sb.append("public class Foo {\n");
        sb.append("  public Foo() { bar(); }\n");
        sb.append("  public void bar() { obj.baz(); }\n");
        sb.append("  private int baz(int n) { return n; }\n");
        sb.append("}\n");
        FileOutputStream fos = new FileOutputStream(tmp);
        fos.write(sb.toString().getBytes("UTF-8"));
        fos.close();
        ok("methodLine bar=4", NavIndex.methodLine(tmp, "bar") == 4);
        ok("methodLine baz=5", NavIndex.methodLine(tmp, "baz") == 5);
        ok("methodLine missing=0", NavIndex.methodLine(tmp, "missing") == 0);
        tmp.delete();

        // 4) BytecodeRefs 解析真实 class（用 build 里现成的类）
        File cls = new File("build/cn/wxr/decompiler/core/NavIndex.class");
        if (cls.isFile()) {
            byte[] b = readAll(cls);
            BytecodeRefs r = BytecodeRefs.parse(b);
            ok("parse class", r != null);
            if (r != null) {
                ok("class name", "cn/wxr/decompiler/core/NavIndex".equals(r.name));
                ok("has hierarchy", r.superName != null);
                boolean hasHierarchyMethod = false;
                for (String mk : r.methodNames)
                    if (mk.startsWith("hierarchy ")) hasHierarchyMethod = true;
                ok("method hierarchy", hasHierarchyMethod);
                boolean hasFindMethodsCall = false;
                for (Set<String> calls : r.methodCalls.values())
                    for (String c : calls)
                        if (c.contains("DependencyAnalyzer") || c.contains("sortByPrefer"))
                            hasFindMethodsCall = true;
                ok("methodCalls present", hasFindMethodsCall);
            }
        } else {
            System.out.println("SKIP bytecode parse: build class not found");
        }

        // 5) DependencyAnalyzer 扫描真实工程 class
        File unpacked = new File("build");
        if (unpacked.isDirectory()) {
            DependencyAnalyzer da = DependencyAnalyzer.scan(unpacked);
            ok("scan classes>0", da.classes.size() > 0);
            List<DependencyAnalyzer.Edge> edges = da.packageEdges();
            ok("package edges", edges != null);
            // NavIndex 通过 scanProject 需要 Project.workRoot 结构，这里直接验证 DependencyAnalyzer 能扫
            ok("classDepText", da.classDepText("cn/wxr/decompiler/core/NavIndex").contains("NavIndex"));
        }

        System.out.println("RESULT total=" + (pass + fail) + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }

    static byte[] readAll(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }
}
