import cn.wxr.decompiler.core.HexText;

import java.nio.charset.Charset;

/**
 * v3.6.0「十六进制协议文本识别转换」单测（wxr 2026-12-04）。
 * 覆盖：空格/连字符/0x/连续/带偏移前缀的 hex 识别、非 hex 拒绝、
 * hex→文本（UTF-8/GBK）、文本→hex、奇数位拒绝、空串。
 */
public class HexTextTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, Object detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (ok) pass++; else fail++;
    }

    public static void main(String[] a) {
        // 识别：多种 hex 书写形态
        check("空格分隔 hex", HexText.looksLikeHex("48 65 6C 6C 6F"), null);
        check("连字符 hex", HexText.looksLikeHex("48-65-6C-6C-6F"), null);
        check("0x 前缀 hex", HexText.looksLikeHex("0x48 0x65 0x6C 0x6C 0x6F"), null);
        check("连续 hex", HexText.looksLikeHex("48656C6C6F"), null);
        check("带偏移前缀 hex", HexText.looksLikeHex("0000: 48 65 6C 6C 6F"), null);
        check("逗号分隔 hex", HexText.looksLikeHex("48,65,6C,6C,6F"), null);
        // 拒绝：普通文本/中文/奇数位/太短
        check("拒绝普通英文", !HexText.looksLikeHex("hello world this is text"), null);
        check("拒绝中文", !HexText.looksLikeHex("检验类别报告单样品编号"), null);
        check("拒绝奇数位", !HexText.looksLikeHex("48 6 6C 6C 6F"), null);
        check("拒绝非法字符", !HexText.looksLikeHex("48 65 ZZ 6C 6F"), null);
        check("拒绝太短", !HexText.looksLikeHex("48 65"), null);

        // 解码
        byte[] b = HexText.decode("48 65 6C 6C 6F");
        check("decode 长度=5", b != null && b.length == 5, b == null ? "null" : b.length);
        check("decode 内容=Hello", b != null && "Hello".equals(new String(b, Charset.forName("UTF-8"))),
                b == null ? "null" : new String(b, Charset.forName("UTF-8")));
        check("toText UTF-8", "Hello".equals(HexText.toText("48656C6C6F", "UTF-8")), null);
        // GBK 中文："你好" = C4 E3 BA C3
        check("toText GBK 中文", "你好".equals(HexText.toText("C4 E3 BA C3", "GBK")), null);

        // 编码
        String hex = HexText.toHex("Hello", "UTF-8", true);
        check("toHex Hello", "48 65 6C 6C 6F".equals(hex), hex);
        String hexGbk = HexText.toHex("你好", "GBK", true);
        check("toHex GBK 中文", "C4 E3 BA C3".equals(hexGbk), hexGbk);
        check("toHex 小写", "48 65 6c 6c 6f".equals(HexText.toHex("Hello", "UTF-8", false)), null);

        // 边界
        check("decode null 安全", HexText.decode(null) == null, null);
        check("toText 空串安全", HexText.toText("", "UTF-8") == null, null);
        check("非法字符集回落 UTF-8", "Hello".equals(HexText.toText("48656C6C6F", "NOT_A_CHARSET")), null);

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
