# -*- coding: utf-8 -*-
"""
v3.8.0 wxr 2026-12-04：权威校验 i18n properties 的转义解析结果。

用真实的 java.util.Properties 加载资源包，打印关键 key 的【实际解析值】，
用肉眼可见的转义形式（把真实换行显示成 <LF>、把控制字符显示成 <0xNN>），
这样能直接判断"是不是还残留字面 \n"，不靠猜。

用法：
    java -cp <classes> I18nEscapeProbe <资源目录绝对路径>
"""
import io
import os
import subprocess
import sys

JAVA_PROBE = r'''
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class I18nEscapeProbe {
    static String show(String s) {
        if (s == null) return "<NULL>";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') sb.append("<LF>");
            else if (c == '\r') sb.append("<CR>");
            else if (c == '\t') sb.append("<TAB>");
            else if (c < 32 || c == 127) sb.append(String.format("<0x%02X>", (int) c));
            else sb.append(c);
        }
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        String[] files = {"messages.properties", "messages_en.properties",
                          "messages_ja.properties", "messages_de.properties"};
        String[] keys = {"MainFrame.s51", "MainFrame.s52", "MainFrame.s79",
                         "MainFrame.s27", "MainFrame.s44", "MainFrame.s175",
                         "FindReplaceDialog.s2"};
        for (String f : files) {
            File file = new File(dir, f);
            if (!file.isFile()) { System.out.println("== " + f + " : 缺失"); continue; }
            Properties p = new Properties();
            try (InputStream in = new FileInputStream(file)) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
            System.out.println("== " + f);
            for (String k : keys) {
                String v = p.getProperty(k);
                if (v == null) continue;
                System.out.println("   " + k + " -> " + show(v));
            }
        }
    }
}
'''


def main():
    base = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    i18n = os.path.join(base, 'res', 'i18n')
    tmp = os.path.join(base, 'build', '_probe')
    os.makedirs(tmp, exist_ok=True)
    jf = os.path.join(tmp, 'I18nEscapeProbe.java')
    io.open(jf, 'w', encoding='utf-8').write(JAVA_PROBE)
    r = subprocess.run(['javac', '-encoding', 'UTF-8', '-d', tmp, jf],
                       capture_output=True)
    if r.returncode != 0:
        print('javac 失败：\n' + r.stderr.decode('gbk', errors='replace'))
        sys.exit(2)
    # v3.8.0 wxr：javac/java 在中文 Windows 下输出走本地 GBK，探测脚本按 GBK 解码
    r = subprocess.run(['java', '-Dfile.encoding=GBK', '-cp', tmp,
                        'I18nEscapeProbe', i18n],
                       capture_output=True)
    out = r.stdout.decode('gbk', errors='replace')
    err = r.stderr.decode('gbk', errors='replace')
    print(out)
    if err:
        print('stderr:\n' + err)


if __name__ == '__main__':
    main()
