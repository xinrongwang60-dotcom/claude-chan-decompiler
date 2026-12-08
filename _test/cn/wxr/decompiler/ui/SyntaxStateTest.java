/** v3.9.0 wxr：Notepad++ 式语言识别回归（扩展名 + shebang + 内容嗅探） */
package cn.wxr.decompiler.ui;

public class SyntaxStateTest {
    private static int pass, fail;

    public static void main(String[] args) {
        eq("a.java", Syntax.Mode.JAVA);
        eq("a.py", Syntax.Mode.PYTHON);
        eq("a.js", Syntax.Mode.JAVASCRIPT);
        eq("a.ts", Syntax.Mode.TYPESCRIPT);
        eq("a.cs", Syntax.Mode.CSHARP);
        eq("a.go", Syntax.Mode.GO);
        eq("a.rs", Syntax.Mode.RUST);
        eq("a.kt", Syntax.Mode.KOTLIN);
        eq("a.php", Syntax.Mode.PHP);
        eq("a.rb", Syntax.Mode.RUBY);
        eq("a.sql", Syntax.Mode.SQL);
        eq("a.yml", Syntax.Mode.YAML);
        eq("a.ini", Syntax.Mode.INI);
        eq("a.bat", Syntax.Mode.BATCH);
        eq("a.ps1", Syntax.Mode.POWERSHELL);
        eq("a.csv", Syntax.Mode.CSV);
        eq("a.vue", Syntax.Mode.HTML);
        eq("a.less", Syntax.Mode.LESS);
        eq("Makefile", Syntax.Mode.MAKEFILE);
        eq("Dockerfile", Syntax.Mode.DOCKERFILE);
        eq("readme.unknownext", Syntax.Mode.PLAIN);

        eqSniff("#!/usr/bin/env python3\nprint(1)", Syntax.Mode.PYTHON);
        eqSniff("#!/bin/bash\necho hi", Syntax.Mode.SH);
        eqSniff("<?php echo 1; ?>", Syntax.Mode.PHP);
        eqSniff("name: value\nother: 2", Syntax.Mode.YAML);

        System.out.println("SyntaxStateTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void eq(String name, Syntax.Mode expect) {
        Syntax.Mode got = Syntax.of(name);
        if (got == expect) pass++;
        else { fail++; System.out.println("FAIL " + name + ": " + got + " != " + expect); }
    }
    private static void eqSniff(String text, Syntax.Mode expect) {
        Syntax.Mode got = Syntax.sniff(text);
        if (got == expect) pass++;
        else { fail++; System.out.println("FAIL sniff(" + text.split("\\n")[0] + "): " + got + " != " + expect); }
    }
}
