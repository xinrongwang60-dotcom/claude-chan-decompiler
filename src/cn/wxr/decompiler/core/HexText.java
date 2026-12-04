package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;

/**
 * HexText —— 十六进制协议文本识别与转换
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */

/**
 * 十六进制协议文本识别与转换（wxr 2026-12-04 v3.6.0）。
 *
 * 场景：串口调试助手 / 网络抓包 / 协议文档里的「16进制显示」内容——
 * 形如 "48 65 6C 6C 6F"、"48-65-6C"、"48656C6C6F"、"0x48 0x65 ..."、
 * 带偏移前缀 "0000: 48 65 ..." / "00000000  48 65 ..." 的报文，
 * 本身是文本，但内容是十六进制字节串，需要一键转成可读文本（ASCII/GBK/UTF-8），也能切回十六进制。
 *
 * 设计：
 * - 纯静态工具，无状态、可被单测直接调用；
 * - 识别保守：至少 4 个字节且解析成功才判定，避免把普通英文单词（如 "deadbeef"
 *   恰好合法）误判成协议；
 * - 转换不破坏原文：hex→文本生成新字符串由调用方决定是否替换，文本→hex 同理。
 */
public final class HexText {

    private HexText() {
    }

    /** 识别结果：最小可判定样本大小（字节数） */
    private static final int MIN_BYTES = 4;

    /**
     * 判断给定文本是否「看起来是十六进制协议串」。
     * 支持：空格/逗号/分号/短横线分隔的两位 hex、连续 hex 串、
     * 0x 前缀、行首偏移 "0000:" / "00000000  " 前缀。
     */
    public static boolean looksLikeHex(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.length() < MIN_BYTES * 2) return false;
        byte[] b = decode(t);
        return b != null && b.length >= MIN_BYTES;
    }

    /**
     * 把十六进制协议文本解码成字节数组（逐行处理，先剥离行首偏移前缀）。
     * 解析失败（存在非法字符/奇数位）返回 null。
     */
    public static byte[] decode(String text) {
        if (text == null) return null;
        String s = text.trim();
        if (s.isEmpty()) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String[] lines = s.split("\\r\\n|\\n|\\r");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            // v3.6.0 wxr：剥离行首偏移前缀——"0000:" / "00000000:" / "00000000  "
            // 形如连续 4/8 个 hex 后紧跟冒号或 ≥2 空格，后面才是真正的字节串
            int off = offsetPrefixEnd(line);
            if (off > 0) line = line.substring(off);
            if (!decodeLine(line, out)) return null;
        }
        return out.size() == 0 ? null : out.toByteArray();
    }

    /** 返回行首偏移前缀之后的起始下标；没有前缀返回 0 */
    private static int offsetPrefixEnd(String line) {
        int n = 0;
        while (n < line.length() && isHex(line.charAt(n))) n++;
        if (n != 4 && n != 8) return 0; // 常见偏移宽度 4/8 位
        if (n < line.length() && line.charAt(n) == ':') return n + 1;
        if (n < line.length() && line.charAt(n) == ' ' && n + 1 < line.length() && line.charAt(n + 1) == ' ')
            return n;
        return 0;
    }

    /** 解析单行 hex 字节串到 out；合法返回 true */
    private static boolean decodeLine(String line, ByteArrayOutputStream out) {
        StringBuilder pair = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '0' && i + 1 < line.length() && (line.charAt(i + 1) == 'x' || line.charAt(i + 1) == 'X')) {
                i++; // 跳过 0x 前缀
                continue;
            }
            if (isHex(c)) {
                pair.append(c);
                if (pair.length() == 2) {
                    out.write((hexVal(pair.charAt(0)) << 4) | hexVal(pair.charAt(1)));
                    pair.setLength(0);
                }
                continue;
            }
            if (c == ' ' || c == ',' || c == ';' || c == '-' || c == '\t' || c == '|') {
                if (pair.length() != 0) return false; // 奇数位
                continue;
            }
            return false; // 非法字符
        }
        return pair.length() == 0; // 奇数位返回 false
    }

    /**
     * 十六进制协议文本 → 可读文本。
     * @param text 原始 hex 文本
     * @param charsetName 目标字符集（UTF-8 / GBK / ISO-8859-1...），null 或非法时按 UTF-8
     * @return 转换后的文本，识别失败返回 null
     */
    public static String toText(String text, String charsetName) {
        byte[] b = decode(text);
        if (b == null) return null;
        Charset cs = charset(charsetName);
        return new String(b, cs);
    }

    /**
     * 可读文本 → 十六进制协议串（空格分隔两位大写 hex）。
     * @param text 原始文本
     * @param charsetName 源字符集，null/非法时按 UTF-8
     * @param upper 是否大写
     */
    public static String toHex(String text, String charsetName, boolean upper) {
        if (text == null) return null;
        byte[] b = text.getBytes(charset(charsetName));
        StringBuilder sb = new StringBuilder(b.length * 3);
        String fmt = upper ? "%02X " : "%02x ";
        for (int i = 0; i < b.length; i++) sb.append(String.format(fmt, b[i]));
        return sb.toString().trim();
    }

    private static Charset charset(String name) {
        if (name != null && !name.trim().isEmpty()) {
            try {
                return Charset.forName(name.trim());
            } catch (Exception ignored) {
            }
        }
        return Charset.forName("UTF-8");
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static int hexVal(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        return c - 'A' + 10;
    }
}
