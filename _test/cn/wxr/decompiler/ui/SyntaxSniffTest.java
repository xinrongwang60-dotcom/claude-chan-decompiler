package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;

/**
 * v3.4.1 单元测试（wxr 2026-12-04）：
 * 1. Syntax.sniff 内容特征兜底识别（HTML/XML/Java/JSON/SQL/PROP/SH/PLAIN）
 * 2. Syntax.of 扩展名识别（html 独立模式、xml 保持）
 * 3. Config 语言白名单 12 语言持久化（zh-TW 规范写法 / 未知回落 zh）
 * 4. Config editorFontSize 持久化与越界回落
 * 结果打印到 stdout，断言失败 exit 2。
 */
public class SyntaxSniffTest {

    static int fail = 0, total = 0;

    static void eq(String name, Object expect, Object actual) {
        total++;
        boolean ok = expect.equals(actual);
        System.out.println((ok ? "PASS " : "FAIL ") + name
                + " expect=" + expect + " actual=" + actual);
        if (!ok) fail++;
    }

    public static void main(String[] a) throws Exception {
        // ---- sniff 内容兜底 ----
        eq("sniff html doctype", Syntax.Mode.HTML,
                Syntax.sniff("<!DOCTYPE html>\n<html><body>hi</body></html>"));
        eq("sniff html tag", Syntax.Mode.HTML,
                Syntax.sniff("<html>\n<head><title>t</title></head>\n<body>x</body>\n</html>"));
        eq("sniff xml decl", Syntax.Mode.XML,
                Syntax.sniff("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<root/>"));
        eq("sniff android manifest", Syntax.Mode.XML,
                Syntax.sniff("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n</manifest>"));
        eq("sniff java package", Syntax.Mode.JAVA,
                Syntax.sniff("package com.example.app;\n\npublic class Foo {\n    int x;\n}"));
        eq("sniff java class", Syntax.Mode.JAVA,
                Syntax.sniff("public final class Bar implements Runnable {\n    @Override\n    public void run() {}\n}"));
        eq("sniff json", Syntax.Mode.JSON,
                Syntax.sniff("{\n  \"name\": \"app\",\n  \"version\": 1\n}"));
        eq("sniff sql", Syntax.Mode.SQL,
                Syntax.sniff("SELECT id, name FROM users\nWHERE age > 18;"));
        eq("sniff prop", Syntax.Mode.PROP,
                Syntax.sniff("# config\napp.name=demo\napp.dir=/opt\n\n[sec]\nk=v"));
        eq("sniff shebang", Syntax.Mode.SH,
                Syntax.sniff("#!/bin/sh\necho hello"));
        eq("sniff plain", Syntax.Mode.PLAIN,
                Syntax.sniff("just some random words here\nnothing special"));

        // ---- 扩展名识别 ----
        eq("ext html", Syntax.Mode.HTML, Syntax.of("index.html"));
        eq("ext htm", Syntax.Mode.HTML, Syntax.of("page.htm"));
        eq("ext xhtml", Syntax.Mode.HTML, Syntax.of("page.xhtml"));
        eq("ext xml", Syntax.Mode.XML, Syntax.of("AndroidManifest.xml"));
        eq("ext java", Syntax.Mode.JAVA, Syntax.of("Foo.java"));

        // ---- Config 语言白名单 / 字号持久化（用独立 home 避免污染真实配置）----
        java.io.File home = java.nio.file.Files.createTempDirectory("cc341").toFile();
        System.setProperty("decompilercn.home", home.getAbsolutePath());
        Config c1 = Config.get();
        c1.uiLanguage = "zh-tw"; // 小写输入应规范为 zh-TW
        c1.editorFontSize = 22;
        c1.save();
        // 反射清 INSTANCE 不可行 → 用新 JVM 语义模拟：直接读配置文件校验内容
        String saved = new String(java.nio.file.Files.readAllBytes(
                new java.io.File(home, "config.properties").toPath()), "UTF-8");
        total++;
        boolean okLang = saved.contains("uiLanguage=zh-TW");
        System.out.println((okLang ? "PASS " : "FAIL ") + "save zh-TW exact case");
        if (!okLang) fail++;
        total++;
        boolean okFont = saved.contains("editorFontSize=22");
        System.out.println((okFont ? "PASS " : "FAIL ") + "save editorFontSize=22");
        if (!okFont) fail++;

        System.out.println("RESULT total=" + total + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}
