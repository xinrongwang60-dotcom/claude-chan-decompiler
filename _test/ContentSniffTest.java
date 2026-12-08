/** v3.10.2 wxr：无扩展名文件按内容识别回归（代码 / XML / JSON / 二进制） */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class ContentSniffTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-sniff-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            // 无扩展名文件：只靠内容识别语言
            lang(dir, "xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><root xmlns:x=\"urn:x\"><x:a>1</x:a></root>", "xml", "XML");
            lang(dir, "json", "{\"name\":\"test\",\"items\":[1,2,3]}", "json", "JSON");
            lang(dir, "python", "#!/usr/bin/env python3\nimport os\n\ndef main():\n    print('hi')\n", "python", "Python");
            lang(dir, "java", "package com.demo;\npublic class Demo {\n  @Override public String toString() { return \"x\"; }\n}\n", "java", "Java");
            lang(dir, "go", "package main\n\nfunc main() {\n}\n", "go", "Go");
            lang(dir, "rust", "use std::io;\n\nfn main() {\n    let mut x = 1;\n}\n", "rust", "Rust");
            lang(dir, "sql", "SELECT id, name FROM users WHERE id = 1;\n", "sql", "SQL");
            lang(dir, "yaml", "---\nname: test\nversion: 1\n", "yaml", "YAML");
            lang(dir, "html", "<!DOCTYPE html><html><head></head><body>hi</body></html>", "html", "HTML");
            lang(dir, "css", "body { color: red; margin: 0; }\n", "css", "CSS");
            lang(dir, "markdown", "# Title\n\n- item one\n- item two\n", "markdown", "Markdown");
            lang(dir, "ini", "[section]\nkey=value\n# comment\n", "ini", "INI / Properties");
            lang(dir, "shell", "#!/bin/bash\nset -e\necho hi\n", "shell", "Shell");
            lang(dir, "dockerfile", "FROM node:20\nRUN npm install\nCOPY . /app\n", "dockerfile", "Dockerfile");
            lang(dir, "js", "const add = (a, b) => a + b;\nexport default add;\n", "javascript", "JavaScript");
            lang(dir, "ts", "export interface Foo { a: string }\nexport type Bar = Foo;\n", "typescript", "TypeScript");

            // 特殊文件
            File empty = new File(dir, "empty");
            write(empty, new byte[0]);
            ContentSniff.Result er = ContentSniff.sniff(empty);
            check("空文件是文本", er.binary, false);
            check("空文件语言", er.lang, "plaintext");

            File binary = new File(dir, "blob");
            write(binary, new byte[]{0x00, 0x01, 0x02, 0x03});
            ContentSniff.Result br = ContentSniff.sniff(binary);
            check("NUL 判二进制", br.binary, true);
            check("二进制 kind", br.kind, "binary");

            File clazz = new File(dir, "mystery");
            write(clazz, new byte[]{(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 52});
            ContentSniff.Result cr = ContentSniff.sniff(clazz);
            check("无扩展名 class 识别", cr.kind, "class");
            check("class 判二进制", cr.binary, true);

            File pdf = new File(dir, "report");
            write(pdf, "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".getBytes("UTF-8"));
            check("无扩展名 PDF 识别", ContentSniff.sniff(pdf).kind, "pdf");

            // 大文件只扫头部，不因尾部内容改变判定
            File big = new File(dir, "bigxml");
            StringBuilder sb = new StringBuilder("<?xml version=\"1.0\"?><root>");
            for (int i = 0; i < 20000; i++) sb.append("<item>").append(i).append("</item>");
            sb.append("</root>");
            write(big, sb.toString().getBytes("UTF-8"));
            check("大 XML 只扫头部", ContentSniff.sniff(big).lang, "xml");

            // 纯文本入口（压缩包内条目）
            check("sniffText JS", ContentSniff.sniffText("const x = () => 1;\n").lang, "javascript");
            check("sniffText 未知", ContentSniff.sniffText("hello world").lang, "plaintext");
        } finally {
            del(dir);
        }
        System.out.println("ContentSniffTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void lang(File dir, String name, String content, String expectLang, String expectLabel) throws IOException {
        File f = new File(dir, name); // 故意无扩展名
        write(f, content.getBytes("UTF-8"));
        ContentSniff.Result r = ContentSniff.sniff(f);
        check(name + " 是文本", r.binary, false);
        check(name + " 语言", r.lang, expectLang);
        check(name + " 标签", r.label, expectLabel);
    }

    private static void write(File f, byte[] data) throws IOException {
        FileOutputStream fo = new FileOutputStream(f);
        fo.write(data);
        fo.close();
    }

    private static void check(String name, Object actual, Object expect) {
        boolean ok = String.valueOf(expect).equals(String.valueOf(actual));
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + name + ": expected=" + expect + " actual=" + actual); }
    }

    private static void del(File f) {
        File[] cs = f.listFiles();
        if (cs != null) for (File c : cs) c.delete();
        f.delete();
    }
}
