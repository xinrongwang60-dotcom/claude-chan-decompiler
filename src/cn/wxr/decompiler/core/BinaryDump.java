/**
 * BinaryDump —— 原生二进制文件十六进制查看（v3.13.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08
 *
 * 场景：拖进来的文件夹里常有 dll / exe / so / dylib / o / a 等原生二进制。
 * 之前这类文件被当文本读成「0 个字符」的空白编辑器——用户以为打不开。
 * 本类提供分页字节读取 + 三列 hex/ASCII + 可打印字符串 + PE/ELF/Mach-O 头信息，
 * 让任何二进制都能"打开查看"，且严格限量，避免大文件把界面拖死。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BinaryDump {
    private BinaryDump() {}

    /** 单页最多返回的字节数：16 字节/行 × 512 行，足以覆盖一屏多页，又不会撑爆 HTTP/前端。 */
    public static final int MAX_PAGE_BYTES = 8192;
    /** 一次字符串扫描最多读取的字节数。 */
    private static final int STRING_SCAN_BYTES = 256 * 1024;

    /** 十六进制字符表（小写）。 */
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /** 二进制格式族。 */
    public enum Format {
        PE, PE_DLL, ELF, MACHO, CLASS, DEX, ZIP, PDF, OTHER
    }

    /** 文件头信息。 */
    public static final class Header {
        public final Format format;
        public final String label;
        public final String arch;
        public final String detail;
        public final long size;

        Header(Format format, String label, String arch, String detail, long size) {
            this.format = format;
            this.label = label;
            this.arch = arch;
            this.detail = detail;
            this.size = size;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("format", format.name());
            m.put("label", label);
            m.put("arch", arch == null ? "" : arch);
            m.put("detail", detail == null ? "" : detail);
            m.put("size", size);
            return m;
        }
    }

    /** 读取文件头若干字节（最多 512），不足返回实际长度。 */
    private static byte[] head(File f, int n) throws IOException {
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        try {
            int len = (int) Math.min(n, raf.length());
            byte[] b = new byte[len];
            raf.readFully(b);
            return b;
        } finally {
            raf.close();
        }
    }

    private static int u16(byte[] b, int off) {
        if (off + 2 > b.length) return 0;
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int u32(byte[] b, int off) {
        if (off + 4 > b.length) return 0;
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }

    private static boolean starts(byte[] b, byte... sig) {
        if (b.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if (b[i] != sig[i]) return false;
        return true;
    }

    /** 解析文件头，给出可读的格式/架构/节区信息（只读前 512 字节，极快）。 */
    public static Header header(File f) throws IOException {
        byte[] b = head(f, 512);
        long size = f.length();

        // PE / DLL：MZ 开头，0x3C 处 e_lfanew 指向 "PE\0\0"
        if (starts(b, (byte) 'M', (byte) 'Z')) {
            int pe = u32(b, 0x3C);
            if (pe > 0 && pe + 24 <= b.length && starts(java.util.Arrays.copyOfRange(b, pe, b.length),
                    (byte) 'P', (byte) 'E', (byte) 0, (byte) 0)) {
                int machine = u16(b, pe + 4);
                int sections = u16(b, pe + 6);
                int optMagic = u16(b, pe + 24);
                int characteristics = u16(b, pe + 22);
                String arch = machine == 0x8664 ? "x86-64"
                        : machine == 0x14c ? "x86 (32-bit)"
                        : machine == 0xaa64 ? "ARM64"
                        : machine == 0x1c4 ? "ARM" : "Machine 0x" + Integer.toHexString(machine);
                boolean dll = (characteristics & 0x2000) != 0;
                String bits = optMagic == 0x20b ? "PE32+" : optMagic == 0x10b ? "PE32" : "";
                String label = dll ? "Windows 动态链接库 (DLL)" : "Windows 可执行文件 (EXE)";
                String detail = bits + "，" + sections + " 个节区";
                return new Header(dll ? Format.PE_DLL : Format.PE, label, arch, detail, size);
            }
            return new Header(Format.OTHER, "MS-DOS 可执行 / 非标准 PE", "", "", size);
        }

        // ELF：0x7f ELF
        if (starts(b, (byte) 0x7f, (byte) 'E', (byte) 'L', (byte) 'F')) {
            int cls = b[4] & 0xFF;
            int endian = b[5] & 0xFF;
            int eType = u16(b, 16);
            String arch = cls == 2 ? "64-bit" : cls == 1 ? "32-bit" : "class " + cls;
            String end = endian == 2 ? "big-endian" : "little-endian";
            String type = eType == 3 ? "共享库 (.so)" : eType == 2 ? "可执行文件" : eType == 1 ? "可重定位目标" : "type " + eType;
            return new Header(Format.ELF, "ELF " + type, arch, end, size);
        }

        // Mach-O：多种魔数（32/64，大/小端）
        if (starts(b, (byte) 0xcf, (byte) 0xfa, (byte) 0xed, (byte) 0xfe)
                || starts(b, (byte) 0xfe, (byte) 0xed, (byte) 0xfa, (byte) 0xcf)) {
            return new Header(Format.MACHO, "macOS Mach-O 可执行文件", "64-bit", "", size);
        }
        if (starts(b, (byte) 0xce, (byte) 0xfa, (byte) 0xed, (byte) 0xfe)
                || starts(b, (byte) 0xfe, (byte) 0xed, (byte) 0xfa, (byte) 0xce)) {
            return new Header(Format.MACHO, "macOS Mach-O 可执行文件", "32-bit", "", size);
        }
        if (starts(b, (byte) 0xca, (byte) 0xfe, (byte) 0xba, (byte) 0xbe)) {
            return new Header(Format.MACHO, "macOS Mach-O (Fat/通用二进制)", "", "", size);
        }
        if (starts(b, (byte) 0xde, (byte) 0xc0, (byte) 0x17, (byte) 0x0b)) {
            return new Header(Format.CLASS, "Java class 字节码", "", "", size);
        }
        if (starts(b, (byte) 0x64, (byte) 0x65, (byte) 0x78, (byte) 0x0a)) {
            return new Header(Format.DEX, "Android dex 字节码", "", "", size);
        }
        if (starts(b, (byte) 'P', (byte) 'K', (byte) 3, (byte) 4)) {
            return new Header(Format.ZIP, "ZIP / JAR 压缩包", "", "", size);
        }
        if (starts(b, (byte) '%', (byte) 'P', (byte) 'D', (byte) 'F')) {
            return new Header(Format.PDF, "PDF 文档", "", "", size);
        }
        return new Header(Format.OTHER, "二进制文件", "", "", size);
    }

    /** 一页 hex 数据。 */
    public static final class Page {
        public final long offset;
        public final int count;
        public final long total;
        public final List<Object> rows;

        Page(long offset, int count, long total, List<Object> rows) {
            this.offset = offset;
            this.count = count;
            this.total = total;
            this.rows = rows;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("ok", true);
            m.put("offset", offset);
            m.put("count", count);
            m.put("total", total);
            m.put("rows", new ArrayList<Object>(rows));
            return m;
        }
    }

    /**
     * 读取一页并组成三列。offset 自动向下对齐到 16 字节边界；
     * length 限制在 [1, MAX_PAGE_BYTES]，大文件只能逐页看，绝不整读。
     */
    public static Page dump(File f, long offset, int length) throws IOException {
        long total = f.length();
        if (total == 0) return new Page(0, 0, 0, new ArrayList<Object>());
        if (offset < 0) offset = 0;
        if (offset >= total) offset = Math.max(0, (total - 1) / 16 * 16);
        offset = offset / 16 * 16; // 对齐到行首
        int len = Math.max(16, Math.min(length <= 0 ? 512 : length, MAX_PAGE_BYTES));
        len = (int) Math.min(len, total - offset);
        byte[] buf = new byte[len];
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        try {
            raf.seek(offset);
            raf.readFully(buf);
        } finally {
            raf.close();
        }

        List<Object> rows = new ArrayList<Object>();
        for (int i = 0; i < buf.length; i += 16) {
            int n = Math.min(16, buf.length - i);
            StringBuilder hex = new StringBuilder(48);
            for (int j = 0; j < 16; j++) {
                if (j > 0) hex.append(j == 8 ? ' ' : ' ');
                if (j < n) {
                    int v = buf[i + j] & 0xFF;
                    hex.append(HEX[v >>> 4]).append(HEX[v & 0x0F]);
                } else {
                    hex.append("  ");
                }
            }
            StringBuilder ascii = new StringBuilder(16);
            for (int j = 0; j < n; j++) {
                int v = buf[i + j] & 0xFF;
                ascii.append(v >= 32 && v < 127 ? (char) v : '.');
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("offset", String.format("%08x", offset + i));
            row.put("hex", hex.toString());
            row.put("ascii", ascii.toString());
            rows.add(row);
        }
        return new Page(offset, buf.length, total, rows);
    }

    /**
     * 提取可打印字符串（类似 strings）。只扫前 STRING_SCAN_BYTES 字节，
     * 连续 >=4 个可打印字符算一个字符串，最多返回 500 条，防止大文件卡死。
     */
    public static List<String> strings(File f, int minLen) throws IOException {
        byte[] b = head(f, STRING_SCAN_BYTES);
        int min = Math.max(3, Math.min(minLen <= 0 ? 5 : minLen, 64));
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (byte value : b) {
            int v = value & 0xFF;
            if (v >= 32 && v < 127) {
                cur.append((char) v);
            } else {
                flush(cur, min, out);
            }
            if (out.size() >= 500) break;
        }
        flush(cur, min, out);
        return out;
    }

    private static void flush(StringBuilder cur, int min, List<String> out) {
        if (cur.length() >= min && out.size() < 500) out.add(cur.toString());
        cur.setLength(0);
    }
}
